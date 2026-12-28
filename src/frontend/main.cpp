/*
 *  MatraKi Keyboard
 *  Copyright (C) 2016-2018 Muhammad Mominul Huque <mominul2082@gmail.com>
 *  Copyright (C) 2026 Md Sojib Hossain — Onyx Design System
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

#include <QApplication>
#include <QMessageBox>
#include <QDir>
#include <QFile>
#include <QIcon>
#include <QFontDatabase>
#include <QPainter>
#include <QPixmap>
#include <QTimer>

#include "TopBar.h"
#include "SingleInstance.h"
#include "AboutDialog.h"
#include "AboutLayoutDialog.h"
#include "SettingsDialog.h"
#include "AutoCorrectDialog.h"
#include "HarperDialog.h"
#include "LayoutViewer.h"
#include "UpdateDialog.h"
#include "Layout.h"
#include "Settings.h"
#include "MatraKiIcons.h"
#include "MatraKiMenu.h"
#include "MatraKiToggle.h"
#include "ThemeManager.h"
#include "ScreenFit.h"
#include "VoicePill.h"
#include "VoiceTypingDialog.h"
#include <QLabel>
#include <QPainter>
#include <QThread>

namespace {

/**
 * Development helper: render every window of the redesigned interface to a
 * PNG file so the artwork can be reviewed without a display server.
 *
 * Usage:  MATRAKI_UI_SHOTS=/tmp/shots ./matraki-gui
 */
void renderUiPreviews(const QString &dirPath) {
  QDir dir(dirPath);
  if (!dir.exists()) dir.mkpath(".");

  /* The toolbar owns the global settings and layout objects, so it is kept
     alive for the whole preview run. */
  TopBar *bar = new TopBar();

  const QStringList modes = {"dark", "light"};

  for (const QString &mode : modes) {
    gSettings->setThemeMode(mode);
    ThemeManager::instance().setModeString(mode);

    const MatraKiPalette p = ThemeManager::instance().palette();

    /* ---- Toolbar ---- */
    bar->show();
    QApplication::processEvents();
    bar->grab().save(dir.filePath(QString("toolbar-%1.png").arg(mode)));
    bar->hide();

    /* ---- Layout picker (the real menu of the toolbar) ---- */
    if (QMenu *layouts = bar->previewLayoutMenu()) {
      layouts->move(0, 0);
      layouts->show();
      QApplication::processEvents();
      layouts->grab().save(dir.filePath(QString("layout-menu-%1.png").arg(mode)));
      layouts->hide();
    }

    /* ---- Logo menu ---- */
    {
      MatraKiMenu menu(QStringLiteral("মাত্রা-কী"));
      menu.setRowWidth(288);
      menu.setStyleSheet(ThemeManager::instance().iconMenuStyle());
      menu.addRow(QStringLiteral("বর্তমান কীবোর্ড লেআউট সম্পর্কে"),
                  MatraKiIcons::pixmap(MatraKiIcons::Keyboard, p.icon, 18));
      menu.addRow(QStringLiteral("মাত্রা-কী সম্পর্কে"),
                  MatraKiIcons::pixmap(MatraKiIcons::Info, p.icon, 18));
      menu.addSeparatorRow();
      menu.addRow(QStringLiteral("অফিসিয়াল ওয়েবসাইট"),
                  MatraKiIcons::pixmap(MatraKiIcons::World, p.icon, 18),
                  QStringLiteral("লাইভ কীবোর্ড"));
      MatraKiToggle *toggle = new MatraKiToggle(&menu);
      toggle->setChecked(true);
      toggle->setOnColor(p.accent);
      toggle->setOffColor(p.dark ? QColor("#2C3033") : QColor("#D6CFC0"));
      menu.addToggleRow(QStringLiteral("হার্পার ব্যাকরণ ও বানান যাচাই"),
                        MatraKiIcons::pixmap(MatraKiIcons::SpellCheck, p.icon, 18), toggle);
      menu.addSeparatorRow();
      menu.addRow(QStringLiteral("সহায়তা ও ডোনেশন"),
                  MatraKiIcons::pixmap(MatraKiIcons::Heart, p.danger, 18));
      menu.addRow(QStringLiteral("আপডেট চেক করুন"),
                  MatraKiIcons::pixmap(MatraKiIcons::Refresh, p.icon, 18));
      menu.show();
      QApplication::processEvents();
      menu.grab().save(dir.filePath(QString("menu-%1.png").arg(mode)));
      menu.hide();
    }

    /* ---- Voice pill (states on a neutral backdrop) ---- */
    {
      VoicePill pill;
      const struct { VoicePill::State st; const char *text; int level; const char *lang; const char *hint; } states[] = {
          {VoicePill::Listening, "", 10, "bn-BD", ""},
          {VoicePill::Hearing, "", 80, "bn-BD", ""},
          {VoicePill::Typed, "✓ আমি ভালো আছি।", 30, "bn-BD", ""},
          {VoicePill::Listening, "শুনছি…", 5, "en-US", "৫ সে."},
          {VoicePill::Error, "ইন্টারনেট সংযোগ নেই — ভয়েস টাইপিংয়ে ইন্টারনেট লাগে।", 0, "bn-BD", ""},
      };
      QList<QPixmap> frames;
      for (const auto &stt : states) {
        pill.setLanguage(QString::fromLatin1(stt.lang));
        pill.setState(stt.st, QString::fromUtf8(stt.text));
        pill.setHint(QString::fromUtf8(stt.hint));
        pill.setLevel(stt.level);
        pill.resize(pill.sizeHint());
        pill.show();
        for (int i = 0; i < 8; ++i) { QApplication::processEvents(); QThread::msleep(65); }
        frames << pill.grab();
        pill.hide();
      }
      int w = 0, h = 0;
      const qreal dpr = frames.first().devicePixelRatio();
      for (const QPixmap &f : frames) { w = qMax(w, int(f.width() / dpr)); h += int(f.height() / dpr) + 6; }
      QPixmap sheet(QSize(w + 40, h + 34) * dpr);
      sheet.setDevicePixelRatio(dpr);
      sheet.fill(QColor(p.bg));
      QPainter painter(&sheet);
      int y = 14;
      for (const QPixmap &f : frames) { painter.drawPixmap(20, y, f); y += int(f.height() / dpr) + 6; }
      painter.end();
      sheet.save(dir.filePath(QString("voice-pill-%1.png").arg(mode)));
    }

    /* ---- Bangla rendering close-up (Tiro Bangla, conjuncts) ---- */
    {
      QLabel sample;
      sample.setStyleSheet(QStringLiteral("QLabel { background:%1; color:%2; padding:18px; font-size:30px; }").arg(p.surface, p.text));
      sample.setText(QStringLiteral("ক্ষ  ন্ত্র  স্ক্র  জ্ঞ  ষ্ণ  দ্ধ  র‍্যাব\nমাত্রা-কী বাংলা কীবোর্ড · Settings\nভয়েস টাইপিং: কার্সরে সরাসরি লিখুন"));
      sample.ensurePolished();
      sample.resize(sample.sizeHint() + QSize(40, 10));
      sample.show();
      QApplication::processEvents();
      sample.grab().save(dir.filePath(QString("bangla-closeup-%1.png").arg(mode)));
      sample.hide();
    }

    /* ---- Tray menu ---- */
    {
      QMenu tray;
      tray.addAction(QStringLiteral("টুলবার দেখান / লুকান"));
      QAction *bn = tray.addAction(QStringLiteral("বাংলা টাইপিং (Ctrl+Space)"));
      bn->setCheckable(true);
      bn->setChecked(true);
      tray.addAction(QStringLiteral("ভয়েস টাইপিং  (Ctrl+Shift+Space)"));
      tray.addAction(QStringLiteral("ভয়েস নোটপ্যাড"));
      tray.addAction(QStringLiteral("সেটিংস"));
      tray.addSeparator();
      tray.addAction(QStringLiteral("বন্ধ করুন (Quit)"));
      tray.setStyleSheet(ThemeManager::instance().popupMenuStyle());
      tray.move(0, 0);
      tray.show();
      QApplication::processEvents();
      tray.grab().save(dir.filePath(QString("tray-menu-%1.png").arg(mode)));
      tray.hide();
    }

    struct Shot {
      QString name;
      QWidget *widget;
    };

    QList<Shot> shots;

    AboutDialog about;
    AboutLayoutDialog aboutLayout;
    SettingsDialog settings;
    AutoCorrectDialog autoCorrect;
    HarperDialog harper;
    LayoutViewer viewer;
    VoiceTypingDialog notepad;
    /* Update dialog previews: "available" (fake next version, real notes
       text from MATRAKI_UI_NOTES if given), "up to date" and "failed". */
    QString notesText = QStringLiteral("## বাংলা\n\n* **সরাসরি ভয়েস টাইপিং** — কার্সরের জায়গায় বলে লিখুন\n* **নতুন হালকা ডিজাইন**\n\n## English\n\n* Direct voice typing at the cursor\n* New light design");
    {
      QFile nf(qEnvironmentVariable("MATRAKI_UI_NOTES"));
      if (nf.open(QIODevice::ReadOnly)) notesText = QString::fromUtf8(nf.readAll());
    }
    QStringList vp = QStringLiteral(PROJECT_VERSION).split('.');
    while (vp.size() < 3) vp << QStringLiteral("0");
    vp[2] = QString::number(vp[2].toInt() + 1);
    MatraKiRelease next;
    next.version = vp.join('.');
    next.notes = notesText;
    next.source = QStringLiteral("GitHub");
    next.assets << MatraKiReleaseAsset{QStringLiteral("MatraKi-Keyboard-%1-windows-setup.exe").arg(next.version),
                                       QStringLiteral("https://example.invalid/setup.exe"), 31 * 1048576};
    UpdateDialog updateDlg;
    updateDlg.showRelease(next);
    MatraKiRelease current = next;
    current.version = QStringLiteral(PROJECT_VERSION);
    UpdateDialog updateLatest;
    updateLatest.showRelease(current);
    UpdateDialog updateFailed;
    updateFailed.showFailure(QStringLiteral("ইন্টারনেট সংযোগ পাওয়া যায়নি"));

    shots << Shot{"about", &about};
    shots << Shot{"about-layout", &aboutLayout};
    shots << Shot{"settings", &settings};
    shots << Shot{"autocorrect", &autoCorrect};
    shots << Shot{"harper", &harper};
    shots << Shot{"layout-viewer", &viewer};
    shots << Shot{"update", &updateDlg};
    shots << Shot{"update-latest", &updateLatest};
    shots << Shot{"update-failed", &updateFailed};
    shots << Shot{"voice-notepad", &notepad};

    for (const Shot &shot : shots) {
      shot.widget->show();
      QApplication::processEvents();
      QApplication::processEvents();
      const QString path = dir.filePath(QString("%1-%2.png").arg(shot.name, mode));
      shot.widget->grab().save(path);
      shot.widget->hide();
    }
  }
}

} // namespace

int main(int argc, char *argv[]) {
  /* High-DPI: must be configured before the QApplication exists. Scale by
     the exact factor (125 %, 150 %, 175 % …) instead of rounding, so the
     interface is neither tiny nor blurry on modern laptops. */
  QCoreApplication::setAttribute(Qt::AA_EnableHighDpiScaling);
  QCoreApplication::setAttribute(Qt::AA_UseHighDpiPixmaps);
#if QT_VERSION >= QT_VERSION_CHECK(5, 14, 0)
  QGuiApplication::setHighDpiScaleFactorRoundingPolicy(Qt::HighDpiScaleFactorRoundingPolicy::PassThrough);
#endif
  QCoreApplication::setAttribute(Qt::AA_DisableWindowContextHelpButton);

  QApplication app(argc, argv);
  /* The toolbar may live in the system tray with no window open. */
  app.setQuitOnLastWindowClosed(false);
  app.setApplicationName("MatraKi");
  app.setApplicationVersion(PROJECT_VERSION);

  /* Bundled Tiro Bangla: guaranteed Bengali glyphs on every PC. */
  const int tiroId = QFontDatabase::addApplicationFont(QStringLiteral(":/fonts/TiroBangla-Regular.ttf"));
  QFontDatabase::addApplicationFont(QStringLiteral(":/fonts/TiroBangla-Italic.ttf"));
  QString tiro = QStringLiteral("Tiro Bangla");
  if (tiroId >= 0) {
    const QStringList fams = QFontDatabase::applicationFontFamilies(tiroId);
    if (!fams.isEmpty()) tiro = fams.first();
  }

  /* Interface font (1.3.2): Latin in Segoe UI (Variable) / the system UI
     face, every Bengali glyph in the bundled Tiro Bangla. Qt takes missing
     glyphs from the next family of the list, and from the substitution
     table for widgets whose style sheet names one family, so Bangla never
     falls back to Nirmala UI or a synthetic bold face. */
#ifdef _WIN32
  const QStringList uiFamilies = {QStringLiteral("Segoe UI Variable Text"), QStringLiteral("Segoe UI"), tiro};
#elif defined(__APPLE__)
  const QStringList uiFamilies = {QStringLiteral(".AppleSystemUIFont"), QStringLiteral("Helvetica Neue"), tiro};
#else
  const QStringList uiFamilies = {QStringLiteral("Inter"), QStringLiteral("Noto Sans"), QStringLiteral("DejaVu Sans"), tiro};
#endif
  const QStringList bengaliFallback = {tiro};
  const QStringList latinFaces = {QStringLiteral("Segoe UI Variable Text"), QStringLiteral("Segoe UI Variable Display"),
                                  QStringLiteral("Segoe UI Variable"), QStringLiteral("Segoe UI"),
                                  QStringLiteral("Inter"), QStringLiteral("SF Pro Text"), QStringLiteral(".AppleSystemUIFont"),
                                  QStringLiteral("Helvetica Neue"), QStringLiteral("Noto Sans"),
                                  QStringLiteral("DejaVu Sans"), QStringLiteral("Georgia"),
                                  QStringLiteral("Times New Roman"), QStringLiteral("Arial"),
                                  QStringLiteral("Tahoma"), QStringLiteral("Consolas"), QStringLiteral("Sans Serif"),
                                  QStringLiteral("MS Shell Dlg 2"), QStringLiteral("MS Shell Dlg")};
  for (const QString &face : latinFaces) {
    QFont::insertSubstitutions(face, bengaliFallback);
  }

  QFont defaultFont;
  defaultFont.setFamily(uiFamilies.first());
  defaultFont.setFamilies(uiFamilies);
  defaultFont.setStyleHint(QFont::SansSerif);
#ifdef _WIN32
  /* ClearType-hinted glyphs are the crispest at 100–150 % on Windows. */
  defaultFont.setHintingPreference(QFont::PreferDefaultHinting);
#else
  defaultFont.setHintingPreference(QFont::PreferNoHinting);
#endif
  defaultFont.setPixelSize(13);
  defaultFont.setWeight(QFont::Normal);
  app.setFont(defaultFont);
  /* Menus, tooltips and message boxes get the same font explicitly. */
  app.setFont(defaultFont, "QMenu");
  app.setFont(defaultFont, "QToolTip");
  app.setFont(defaultFont, "QMessageBox");

  /* Application / taskbar / tray icon (the exe itself carries the same
     icon through matraki.rc on Windows). */
  QIcon appIcon;
  for (int sz : {16, 24, 32, 48, 64, 128, 256}) {
    const QString file = QStringLiteral(":/images/icons/matraki-%1.png").arg(sz);
    if (QFile::exists(file)) appIcon.addFile(file, QSize(sz, sz));
  }
  if (appIcon.isNull()) appIcon = QIcon(QStringLiteral(":/images/MatraKi.png"));
  app.setWindowIcon(appIcon);

  /* The developer preview runs independently of an already running
     instance, so it is handled before the single instance guard. */
  const QString shotsDir = qEnvironmentVariable("MATRAKI_UI_SHOTS");
  if (!shotsDir.isEmpty()) {
    renderUiPreviews(shotsDir);
    return 0;
  }

  // Prevent many instances of the app to be launched
  QString name = "com.matraki.keyboard";
  SingleInstance instance;
  if (instance.hasPrevious(name)) {
    /* The running copy has been asked to show its toolbar. */
    return 0;
  }

  instance.listen(name);

  /* Keep every dialog inside the visible screen area at any scaling. */
  ScreenFit::install();

  TopBar w;
  w.show();

  /* Launching MatraKi again brings the running toolbar back instead of
     showing an error. */
  QObject::connect(&instance, &SingleInstance::newInstance, &w, &TopBar::restoreFromTray);
  return app.exec();
}
