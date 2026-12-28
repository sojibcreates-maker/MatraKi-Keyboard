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
    UpdateDialog updateDlg;
    updateDlg.setUpdateInfo(false, QStringLiteral(PROJECT_VERSION), QString(), QString(), QString());

    shots << Shot{"about", &about};
    shots << Shot{"about-layout", &aboutLayout};
    shots << Shot{"settings", &settings};
    shots << Shot{"autocorrect", &autoCorrect};
    shots << Shot{"harper", &harper};
    shots << Shot{"layout-viewer", &viewer};
    shots << Shot{"update", &updateDlg};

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

  /* Interface font. Windows ships "Segoe UI" (Latin) and "Nirmala UI"
     (Bengali); other systems usually have Inter/Noto. Fonts without
     Bengali glyphs fall back through the substitution table below, so
     Bangla text never renders as empty boxes, blank rows or a synthetic
     bold face (the v1.3.0 layout menu on Windows). */
#ifdef _WIN32
  const QStringList uiFamilies = {QStringLiteral("Segoe UI"), QStringLiteral("Nirmala UI"), tiro};
  const QStringList bengaliFallback = {QStringLiteral("Nirmala UI"), QStringLiteral("Vrinda"), tiro};
#else
  const QStringList uiFamilies = {QStringLiteral("Inter"), QStringLiteral("Noto Sans"),
                                  QStringLiteral("Noto Sans Bengali"), QStringLiteral("Hind Siliguri"),
                                  QStringLiteral("DejaVu Sans"), tiro};
  const QStringList bengaliFallback = {QStringLiteral("Noto Sans Bengali"), QStringLiteral("Hind Siliguri"),
                                       QStringLiteral("Nirmala UI"), tiro};
#endif
  const QStringList latinFaces = {QStringLiteral("Inter"), QStringLiteral("SF Pro Text"),
                                  QStringLiteral("Segoe UI"), QStringLiteral("Noto Sans"),
                                  QStringLiteral("DejaVu Sans"), QStringLiteral("Georgia"),
                                  QStringLiteral("Times New Roman"), QStringLiteral("Arial"),
                                  QStringLiteral("Consolas"), QStringLiteral("Sans Serif"),
                                  QStringLiteral("MS Shell Dlg 2")};
  for (const QString &face : latinFaces) {
    QFont::insertSubstitutions(face, bengaliFallback);
  }

  QFont defaultFont;
  defaultFont.setFamily(uiFamilies.first());
  defaultFont.setFamilies(uiFamilies);
  defaultFont.setStyleHint(QFont::SansSerif);
  defaultFont.setHintingPreference(QFont::PreferNoHinting);
  defaultFont.setPixelSize(13);
  app.setFont(defaultFont);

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
