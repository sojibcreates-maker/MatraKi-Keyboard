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
#include <QSettings>
#include <QMessageBox>
#include <QDir>
#include <QFile>
#include <QIcon>
#include <QFontDatabase>
#include <QPainter>
#include <QPixmap>
#include <QTimer>
#include <QFrame>

#include "TopBar.h"
#include "SingleInstance.h"
#include "MatraKiSplash.h"
#include "PlatformBridge.h"
#include <QSysInfo>
#include <cstdio>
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
#include "VoiceSettings.h"
#include "VoiceRecognizer.h"
#include "OfflineAsr.h"
#include "VoiceTypingDialog.h"
#include "ClipboardHistory.h"
#include "SymbolPicker.h"
#include "HelpDialogs.h"
#include "PersonalDialogs.h"
#include "FeatureSettings.h"
#include "CandidatePopup.h"
#include "AdvancedDialogs.h"
#include "LayoutEditorDialog.h"
#include "OnScreenKeyboard.h"
#include "OskTheme.h"
#include <QScrollArea>
#include <QScrollBar>
#include "Appearance.h"
#include "SpeechMap.h"
#include "../engine/common/RecentSentences.h"
#include <QJsonDocument>
#include <QScrollArea>
#include <QScrollBar>
#include "../engine/common/UserDictionary.h"
#include <QStandardPaths>
#include <QFileInfo>
#include <QPainterPath>
#include <QVBoxLayout>
#include <QMenu>
#include <QLabel>
#include <QPainter>
#include <QThread>
#include <QComboBox>
#include <QAbstractItemView>
#include "TopBarConfig.h"
#include "TopBarSettings.h"
#include "OskPaint.h"

namespace {

void seedPreviewData(const QString &dirPath) {
  QDir dir(dirPath);
  static bool seeded = false;
  if (!seeded) {
    seeded = true;
    auto &h = ClipboardHistory::instance();
    h.clearAll();
    h.add(QStringLiteral("https://sojib.is-a.dev/MatraKi-Keyboard/"));
    h.add(QStringLiteral("আসসালামু আলাইকুম, কেমন আছেন?"));
    h.add(QStringLiteral("মিটিং আগামীকাল সকাল ১০টায়, অফিসের দ্বিতীয় তলায়।\nসবাইকে সময়মতো আসার অনুরোধ।"));
    h.add(QStringLiteral("Invoice #2026-114 — ৳১২,৫০০ paid"));
    h.add(QStringLiteral("বাড়ি ১২, রোড ৫, ধানমন্ডি, ঢাকা"));
    h.togglePin(0);
    h.add(QStringLiteral("ক্ষুদ্র ঋণ ও স্বাস্থ্যসেবা নিয়ে প্রতিবেদন"));
    auto &d = MatraKi::UserDictionary::instance();
    d.setFilePath((QDir(dirPath).filePath(QStringLiteral(".preview-words.tsv"))).toStdString());
    d.clear();
    const char *words[] = {"আমি", "তুমি", "বাংলাদেশ", "ভালোবাসি", "কেমন", "আছেন", "ধন্যবাদ", "প্রতিবেদন", "স্বাস্থ্য", "ক্ষুদ্র", "অফিস", "আগামীকাল"};
    int c = 64;
    for (const char *w : words) d.setCount(w, c -= 5);
    const QString snip = SnippetsDialog::filePath();
    if (!QFile::exists(snip)) {
      QDir().mkpath(QFileInfo(snip).absolutePath());
      QFile f(snip);
      if (f.open(QIODevice::WriteOnly)) {
        f.write(QStringLiteral("{\n    \"!addr\": \"বাড়ি ১২, রোড ৫, ধানমন্ডি, ঢাকা\",\n"
                               "    \"!mail\": \"hello@example.com\",\n"
                               "    \"!sig\": \"ধন্যবাদান্তে,\\nরহিম উদ্দিন\"\n}\n").toUtf8());
      }
    }
  }
}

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
    /* 1.5.0: the same bar in English mode (one click on বাং). */
    bar->previewToggleLanguage();
    QApplication::processEvents();
    bar->grab().save(dir.filePath(QString("toolbar-en-%1.png").arg(mode)));
    bar->previewToggleLanguage();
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
                  MatraKiIcons::pixmap(MatraKiIcons::Keyboard, p.icon, 16));
      menu.addRow(QStringLiteral("মাত্রা-কী সম্পর্কে"),
                  MatraKiIcons::pixmap(MatraKiIcons::Info, p.icon, 16));
      menu.addSeparatorRow();
      menu.addRow(QStringLiteral("অফিসিয়াল ওয়েবসাইট"),
                  MatraKiIcons::pixmap(MatraKiIcons::World, p.icon, 16),
                  QStringLiteral("লাইভ কীবোর্ড"));
      MatraKiToggle *toggle = new MatraKiToggle(&menu);
      toggle->setChecked(true);
      toggle->setOnColor(p.accent);
      toggle->setOffColor(p.dark ? QColor("#2C3033") : QColor("#D6CFC0"));
      menu.addToggleRow(QStringLiteral("হার্পার ব্যাকরণ ও বানান যাচাই"),
                        MatraKiIcons::pixmap(MatraKiIcons::SpellCheck, p.icon, 16), toggle);
      menu.addSeparatorRow();
      menu.addRow(QStringLiteral("সহায়তা ও ডোনেশন"),
                  MatraKiIcons::pixmap(MatraKiIcons::Heart, p.danger, 16));
      menu.addRow(QStringLiteral("আপডেট চেক করুন"),
                  MatraKiIcons::pixmap(MatraKiIcons::Refresh, p.icon, 16));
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
      QAction *bn = tray.addAction(QStringLiteral("বাংলা টাইপিং  (Ctrl+Space)"));
      bn->setCheckable(true);
      bn->setChecked(true);
      tray.addAction(QStringLiteral("টুলবার দেখান / লুকান"));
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

    /* ---- 1.4.0 tools ---- */
    {
      seedPreviewData(dirPath);
      auto grabPanel = [&](QWidget *w, const QString &name) {
        w->show();
        for (int i = 0; i < 4; ++i) QApplication::processEvents();
        w->grab().save(dir.filePath(QString("%1-%2.png").arg(name, mode)));
        w->hide();
      };
      ClipboardPanel clip;
      clip.popup();
      grabPanel(&clip, QStringLiteral("clipboard"));
      SymbolPicker sym;
      sym.popup();
      grabPanel(&sym, QStringLiteral("symbols"));
      sym.popup();
      sym.setSearch(QStringLiteral("টাকা"));
      grabPanel(&sym, QStringLiteral("symbols-search"));
      sym.popup();
      sym.setCategory(0);
      grabPanel(&sym, QStringLiteral("symbols-bangla"));
      WelcomeDialog welcome;
      grabPanel(&welcome, QStringLiteral("welcome"));
      ShortcutsDialog sheet;
      grabPanel(&sheet, QStringLiteral("shortcuts"));
      sheet.setSearch(QStringLiteral("ভয়েস"));
      grabPanel(&sheet, QStringLiteral("shortcuts-search"));
      MyWordsDialog words;
      grabPanel(&words, QStringLiteral("my-words"));
      SnippetsDialog snippets;
      grabPanel(&snippets, QStringLiteral("snippets"));
      FeatureDialog *consent = createVoiceConsentDialog(nullptr);
      grabPanel(consent, QStringLiteral("voice-consent"));
      delete consent;
      Toast::show(QStringLiteral("✓ বিজয় → ইউনিকোড"));
      for (QWidget *tw : QApplication::topLevelWidgets()) {
        if (tw->isVisible() && tw->inherits("Toast")) {
          QApplication::processEvents();
          tw->grab().save(dir.filePath(QString("toast-%1.png").arg(mode)));
          tw->hide();
        }
      }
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


/**
 * Microsoft Store screenshots (1920 x 1080): the real widgets of the app
 * composed over a neutral desktop with a mock document window.
 *
 * Usage:  QT_SCALE_FACTOR=1.5 MATRAKI_STORE_SHOTS=/tmp/store ./matraki-gui
 */
void renderStoreShots(const QString &dirPath) {
  QDir dir(dirPath);
  if (!dir.exists()) dir.mkpath(".");
  TopBar *bar = new TopBar();
  seedPreviewData(dirPath);
  gSettings->setThemeMode(QStringLiteral("light"));
  ThemeManager::instance().setModeString(QStringLiteral("light"));
  const QString tiro = QStringLiteral("Tiro Bangla");

  auto settle = []() {
    for (int i = 0; i < 6; ++i) {
      QApplication::processEvents();
      QThread::msleep(30);
    }
  };
  auto grabShown = [&](QWidget *w) {
    w->show();
    settle();
    QPixmap pm = w->grab();
    w->hide();
    return pm;
  };

  const qreal dpr = 1920.0 / 1280.0;
  const int W = 1280, H = 720;  // logical canvas

  auto newCanvas = [&](bool dark) {
    QPixmap pm(QSize(1920, 1080));
    pm.setDevicePixelRatio(dpr);
    QPainter p(&pm);
    QLinearGradient g(0, 0, W, H);
    if (dark) {
      g.setColorAt(0, QColor("#1B1F24"));
      g.setColorAt(1, QColor("#101215"));
    } else {
      g.setColorAt(0, QColor("#DCE7F3"));
      g.setColorAt(0.55, QColor("#EEF2F7"));
      g.setColorAt(1, QColor("#F6F3EC"));
    }
    p.fillRect(QRect(0, 0, W, H), g);
    p.end();
    return pm;
  };

  auto caption = [&](QPainter &p, const QString &bn, const QString &en, bool dark) {
    p.setRenderHint(QPainter::TextAntialiasing);
    QFont f(tiro);
    f.setPixelSize(34);
    f.setWeight(QFont::Normal);
    p.setFont(f);
    p.setPen(QColor(dark ? "#F3F3F3" : "#1A1A1A"));
    p.drawText(QRect(56, 30, W - 112, 52), Qt::AlignLeft | Qt::AlignVCenter, bn);
    QFont e = QApplication::font();
    e.setPixelSize(17);
    p.setFont(e);
    p.setPen(QColor(dark ? "#A6A6A6" : "#505050"));
    p.drawText(QRect(58, 82, W - 112, 28), Qt::AlignLeft | Qt::AlignVCenter, en);
  };

  auto shadowRect = [](QPainter &p, const QRectF &r, qreal radius) {
    p.setPen(Qt::NoPen);
    for (int i = 8; i >= 1; --i) {
      p.setBrush(QColor(0, 0, 0, 5));
      p.drawRoundedRect(r.adjusted(-i, -i + 4, i, i + 4), radius + i, radius + i);
    }
  };

  auto dropWidget = [&](QPainter &p, const QPixmap &pm, const QPoint &at, qreal radius = 12) {
    const QSizeF sz(pm.width() / pm.devicePixelRatio(), pm.height() / pm.devicePixelRatio());
    p.setRenderHint(QPainter::Antialiasing);
    shadowRect(p, QRectF(at, sz), radius);
    p.drawPixmap(at, pm);
  };

  /* A clean document window with Bangla text; returns the caret point. */
  auto editor = [&](QPainter &p, const QRect &r, const QStringList &lines, const QString &title) {
    p.setRenderHint(QPainter::Antialiasing);
    shadowRect(p, r, 10);
    p.setPen(QPen(QColor("#DADADA"), 1));
    p.setBrush(QColor("#FFFFFF"));
    p.drawRoundedRect(r, 10, 10);
    /* Title bar */
    QRect tb(r.left(), r.top(), r.width(), 40);
    p.setPen(Qt::NoPen);
    p.setBrush(QColor("#F3F3F3"));
    QPainterPath path;
    path.addRoundedRect(tb, 10, 10);
    path.addRect(QRect(tb.left(), tb.top() + 20, tb.width(), 20));
    p.drawPath(path.simplified());
    QFont tf = QApplication::font();
    tf.setPixelSize(13);
    p.setFont(tf);
    p.setPen(QColor("#3B3B3B"));
    p.drawText(tb.adjusted(18, 0, -120, 0), Qt::AlignLeft | Qt::AlignVCenter, title);
    p.setPen(QPen(QColor("#5A5A5A"), 1.2));
    const int cx = tb.right() - 26, cy = tb.center().y();
    p.drawLine(cx - 5, cy - 5, cx + 5, cy + 5);
    p.drawLine(cx - 5, cy + 5, cx + 5, cy - 5);
    p.drawRect(QRect(cx - 50, cy - 5, 10, 10));
    p.drawLine(cx - 95, cy, cx - 85, cy);
    p.setPen(QPen(QColor("#E5E5E5"), 1));
    p.drawLine(r.left(), tb.bottom(), r.right(), tb.bottom());
    /* Text */
    QFont bf(tiro);
    bf.setPixelSize(22);
    p.setFont(bf);
    p.setPen(QColor("#1A1A1A"));
    int y = tb.bottom() + 26;
    QPoint caret;
    const QFontMetrics fm(bf);
    for (const QString &l : lines) {
      p.drawText(QPoint(r.left() + 30, y + fm.ascent()), l);
      caret = QPoint(r.left() + 30 + fm.horizontalAdvance(l) + 2, y);
      y += fm.height() + 10;
    }
    p.setPen(QPen(QColor("#1A1A1A"), 1.6));
    p.drawLine(caret, caret + QPoint(0, fm.height()));
    return QPoint(caret.x(), caret.y() + fm.height());
  };

  /* The real Windows suggestion window (CandidatePopup). */
  auto candidatePopup = [&](const QString &preedit, const QStringList &cands, int sel) {
    CandidatePopup w;
    w.setContent(preedit, cands, sel);
    return grabShown(&w);
  };

  const QPixmap toolbar = grabShown(bar);
  const QStringList doc1 = {QStringLiteral("প্রিয় সবাই,"),
                            QStringLiteral("আগামীকাল সকাল ১০টায় অফিসের দ্বিতীয় তলায় মিটিং।"),
                            QStringLiteral("আমি তোমাকে ভালোবাসি")};
  int n = 0;
  auto save = [&](QPixmap &pm, const QString &name) {
    pm.toImage().save(dir.filePath(QStringLiteral("%1-%2.png").arg(++n, 2, 10, QLatin1Char('0')).arg(name)));
  };

  /* 1 — typing with suggestions + layout menu */
  {
    QPixmap c = newCanvas(false);
    QPainter p(&c);
    caption(p, QStringLiteral("যেকোনো অ্যাপে বাংলা লিখুন"),
            QStringLiteral("Type Bangla in any app — Avro phonetic with smart suggestions, Probhat, National, Bijoy layouts"), false);
    const QRect er(70, 150, 780, 470);
    const QPoint caret = editor(p, er, doc1, QStringLiteral("মিটিং.txt — Notepad"));
    const QPixmap cand = candidatePopup(QStringLiteral("ভালোবাসি"),
                                        {QStringLiteral("ভালোবাসি"), QStringLiteral("ভালবাসি"), QStringLiteral("ভালোবাশি"),
                                         QStringLiteral("valobashi")}, 0);
    dropWidget(p, cand, caret + QPoint(-150, 8), 8);
    const QPoint barAt(900, 150);
    dropWidget(p, toolbar, barAt, 10);
    if (QMenu *layouts = bar->previewLayoutMenu()) {
      /* Grabbed unshown at its full size (the offscreen test screen is
         smaller than the menu). */
      layouts->ensurePolished();
      layouts->resize(layouts->sizeHint());
      settle();
      const QPixmap lm = layouts->grab();
      dropWidget(p, lm, barAt + QPoint(10, 52), 10);
    }
    p.end();
    save(c, QStringLiteral("typing-layouts"));
  }

  /* 2 — voice typing at the cursor */
  {
    QPixmap c = newCanvas(false);
    QPainter p(&c);
    caption(p, QStringLiteral("বলুন, কার্সরেই লেখা হবে"),
            QStringLiteral("Voice typing at the cursor in Bangla or English — “দাঁড়ি”, “নতুন লাইন” voice commands"), false);
    const QRect er(70, 150, 1140, 470);
    const QPoint caret = editor(p, er,
                                {QStringLiteral("আজকের আবহাওয়া খুব সুন্দর।"),
                                 QStringLiteral("বিকেলে আমরা নদীর পাড়ে হাঁটতে যাব")},
                                QStringLiteral("ডায়েরি.docx — Word"));
    VoicePill pill;
    pill.setLanguage(QStringLiteral("bn-BD"));
    pill.setState(VoicePill::Hearing, QString());
    pill.setLevel(78);
    pill.resize(pill.sizeHint());
    pill.show();
    for (int i = 0; i < 8; ++i) { QApplication::processEvents(); QThread::msleep(65); }
    const QPixmap pm = pill.grab();
    pill.hide();
    dropWidget(p, pm, caret + QPoint(-40, 14), 18);
    dropWidget(p, toolbar, QPoint(er.right() - toolbar.width() / dpr - 20, er.bottom() - 70), 10);
    p.end();
    save(c, QStringLiteral("voice-typing"));
  }

  /* 3 — clipboard history */
  {
    QPixmap c = newCanvas(false);
    QPainter p(&c);
    caption(p, QStringLiteral("ক্লিপবোর্ড ইতিহাস — Ctrl+Alt+V"),
            QStringLiteral("Your last 30 copies: search, pin, paste as plain text or converted — private, on this PC only"), false);
    const QRect er(70, 150, 760, 470);
    const QPoint caret = editor(p, er, {QStringLiteral("ঠিকানা: ")}, QStringLiteral("ফর্ম — Edge"));
    ClipboardPanel clip;
    clip.popup();
    const QPixmap pm = grabShown(&clip);
    Q_UNUSED(caret);
    dropWidget(p, pm, QPoint(600, 168), 12);
    p.end();
    save(c, QStringLiteral("clipboard-history"));
  }

  /* 4 — emoji & Bangla symbols */
  {
    QPixmap c = newCanvas(false);
    QPainter p(&c);
    caption(p, QStringLiteral("ইমোজি ও বাংলা চিহ্ন — Ctrl+Alt+E"),
            QStringLiteral("Taka ৳, dari ।, Bangla digits ১২৩ and emoji — search in Bangla or English"), false);
    const QRect er(70, 150, 720, 470);
    const QPoint caret = editor(p, er, {QStringLiteral("মোট দাম ৳১২,৫০০ মাত্র"), QStringLiteral("ধন্যবাদ ")},
                                QStringLiteral("চ্যাট — WhatsApp"));
    Q_UNUSED(caret);
    SymbolPicker sym;
    sym.popup();
    const QPixmap pm = grabShown(&sym);
    dropWidget(p, pm, QPoint(830, 150), 12);
    p.end();
    save(c, QStringLiteral("emoji-symbols"));
  }

  /* 5 — convert selected text + toast */
  {
    QPixmap c = newCanvas(false);
    QPainter p(&c);
    caption(p, QStringLiteral("সিলেক্ট করা লেখা এক চাপে রূপান্তর"),
            QStringLiteral("Ctrl+Alt+B: Bijoy (SutonnyMJ) ↔ Unicode · Ctrl+Alt+P: Banglish → Bangla — right where you are"), false);
    const QRect er(70, 150, 1140, 470);
    /* Before / after rows drawn as a document */
    p.setRenderHint(QPainter::Antialiasing);
    editor(p, er, {}, QStringLiteral("রিপোর্ট.docx — Word"));
    QFont lf = QApplication::font();
    lf.setPixelSize(15);
    QFont bf(tiro);
    bf.setPixelSize(24);
    QFont latin = QApplication::font();
    latin.setPixelSize(22);
    struct Row { QString label, before, after; } rows[] = {
        {QStringLiteral("Bijoy → Unicode"), QStringLiteral("Avwg evsjvq Mvb MvB"), QStringLiteral("আমি বাংলায় গান গাই")},
        {QStringLiteral("Banglish → বাংলা"), QStringLiteral("kemon acho? onek din dekha nai."), QStringLiteral("কেমন আছো? অনেক দিন দেখা নাই।")},
    };
    int y = er.top() + 80;
    for (const Row &r : rows) {
      p.setFont(lf);
      p.setPen(QColor("#0F6CBD"));
      p.drawText(QPoint(er.left() + 40, y), r.label);
      y += 18;
      p.setPen(Qt::NoPen);
      p.setBrush(QColor("#CDE3F7"));
      p.setFont(latin);
      const int wBefore = QFontMetrics(latin).horizontalAdvance(r.before) + 16;
      p.drawRoundedRect(QRect(er.left() + 34, y, wBefore, 36), 4, 4);
      p.setPen(QColor("#1A1A1A"));
      p.drawText(QRect(er.left() + 42, y, wBefore, 36), Qt::AlignVCenter, r.before);
      p.setPen(QPen(QColor("#616161"), 2));
      const int ax = er.left() + 34 + wBefore + 24;
      p.drawLine(ax, y + 18, ax + 40, y + 18);
      p.drawLine(ax + 40, y + 18, ax + 32, y + 12);
      p.drawLine(ax + 40, y + 18, ax + 32, y + 24);
      p.setFont(bf);
      p.setPen(QColor("#1A1A1A"));
      p.drawText(QRect(ax + 60, y - 4, 600, 44), Qt::AlignVCenter, r.after);
      y += 110;
    }
    Toast::show(QStringLiteral("✓ বিজয় → ইউনিকোড"));
    settle();
    for (QWidget *tw : QApplication::topLevelWidgets()) {
      if (tw->isVisible() && tw->inherits("Toast")) {
        const QPixmap pm = tw->grab();
        tw->hide();
        p.drawPixmap(QPoint(er.center().x() - int(pm.width() / dpr) / 2, er.bottom() - 90), pm);
      }
    }
    p.end();
    save(c, QStringLiteral("convert-selection"));
  }

  /* 6 — settings (light) */
  {
    QPixmap c = newCanvas(false);
    QPainter p(&c);
    caption(p, QStringLiteral("সব কিছু আপনার মতো"),
            QStringLiteral("Smart typing, voice, shortcuts — every shortcut configurable, light and dark themes"), false);
    SettingsDialog settings;
    settings.updateSettings();
    QPixmap pm = grabShown(&settings);
    const qreal k = 0.86;
    const QSize target(int(pm.width() / dpr * k), int(pm.height() / dpr * k));
    QPixmap scaled = pm.scaled(target * dpr, Qt::KeepAspectRatio, Qt::SmoothTransformation);
    scaled.setDevicePixelRatio(dpr);
    dropWidget(p, scaled, QPoint((W - target.width()) / 2, 122), 14);
    p.end();
    save(c, QStringLiteral("settings"));
  }

  /* 7 — welcome guide + shortcuts sheet */
  {
    QPixmap c = newCanvas(false);
    QPainter p(&c);
    caption(p, QStringLiteral("সহজ বাংলা গাইড ও শর্টকাট তালিকা"),
            QStringLiteral("A short Bangla guide on first start and a searchable keyboard-shortcuts sheet (Ctrl+Alt+K)"), false);
    WelcomeDialog welcome;
    const QPixmap wp = grabShown(&welcome);
    ShortcutsDialog sheet;
    sheet.resize(560, 560);
    const QPixmap sp = grabShown(&sheet);
    dropWidget(p, wp, QPoint(70, 140), 12);
    dropWidget(p, sp, QPoint(W - int(sp.width() / dpr) - 70, 140), 12);
    p.end();
    save(c, QStringLiteral("guide-shortcuts"));
  }

  /* 8 — dark theme */
  {
    gSettings->setThemeMode(QStringLiteral("dark"));
    ThemeManager::instance().setModeString(QStringLiteral("dark"));
    settle();
    QPixmap c = newCanvas(true);
    QPainter p(&c);
    caption(p, QStringLiteral("ডার্ক থিমেও সুন্দর"),
            QStringLiteral("Dark and Auto (follow Windows) themes — every Bangla letter in Tiro Bangla"), true);
    const QPixmap tb = grabShown(bar);
    ClipboardPanel clip;
    clip.popup();
    const QPixmap cp = grabShown(&clip);
    SymbolPicker sym;
    sym.popup();
    sym.setCategory(0);
    const QPixmap spk = grabShown(&sym);
    dropWidget(p, tb, QPoint(70, 150), 10);
    dropWidget(p, cp, QPoint(70, 220), 12);
    dropWidget(p, spk, QPoint(560, 150), 12);
    p.end();
    save(c, QStringLiteral("dark-theme"));
    gSettings->setThemeMode(QStringLiteral("light"));
    ThemeManager::instance().setModeString(QStringLiteral("light"));
  }
}
} // namespace


/* 1.6.0 windows for review (MATRAKI_V160_SHOTS=<dir>): compact toolbar
   collapsed / expanded, suggestion window with spelling and online marks,
   on-screen keyboard (phonetic and Probhat), and the new dialogs. Seeded
   with placeholder data only. */
void renderV160Shots(const QString &dirPath) {
  QDir dir(dirPath);
  if (!dir.exists()) dir.mkpath(".");
  TopBar *bar = new TopBar();
  seedPreviewData(dirPath);
  SpeechMap::setFilePathForTest(dir.filePath(QStringLiteral(".preview-speech-map.json")));
  SpeechMap::save({{QStringLiteral("আমার ইমেইল"), QStringLiteral("sojib@example.com")},
                   {QStringLiteral("আমার ফোন"), QStringLiteral("+880 1700-000000")},
                   {QStringLiteral("অফিসের ঠিকানা"), QStringLiteral("বাড়ি ১২, রোড ৫, ঢাকা")}});
  auto &rs = MatraKi::RecentSentences::instance();
  rs.setFilePath(dir.filePath(QStringLiteral(".preview-sentences.tsv")).toStdString());
  rs.clear();
  rs.add("আমি আজ অফিসে একটু দেরিতে আসব");
  rs.add("আগামীকাল সকাল দশটায় মিটিং হবে");
  rs.add("ধন্যবাদ, ভালো থাকবেন সবাই");
  const QString suffix = qEnvironmentVariable("MATRAKI_SHOT_SUFFIX");
  auto settle = []() {
    for (int i = 0; i < 6; ++i) {
      QApplication::processEvents();
      QThread::msleep(25);
    }
  };
  auto save = [&](QWidget *w, const QString &name) {
    w->show();
    settle();
    w->grab().save(dir.filePath(name + suffix + QStringLiteral(".png")));
    w->hide();
  };
  QJsonObject probhat;
  {
    QFile f(QDir(DatabasePath()).filePath(QStringLiteral("Probhat.json")));
    if (f.open(QIODevice::ReadOnly)) probhat = QJsonDocument::fromJson(f.readAll()).object();
  }
  for (const QString mode : {QStringLiteral("light"), QStringLiteral("dark")}) {
    gSettings->setThemeMode(mode);
    ThemeManager::instance().setModeString(mode);
    bar->previewSetExpanded(false);
    save(bar, QStringLiteral("topbar-collapsed-") + mode);
    bar->previewSetExpanded(true);
    save(bar, QStringLiteral("topbar-expanded-") + mode);
    bar->previewToggleLanguage();
    bar->previewSetExpanded(false);
    save(bar, QStringLiteral("topbar-collapsed-en-") + mode);
    bar->previewToggleLanguage();
    {
      CandidatePopup w;
      w.setContent(QStringLiteral("বাংলাদেশ"), {QStringLiteral("বাংলাদেশ"), QStringLiteral("বাংলাদেস"), QStringLiteral("বাংলাদেশী"),
                                                QStringLiteral("বাংলাদেশি"), QStringLiteral("বাংলাদেষ")}, 1);
      w.setMarks({0, CandidatePopup::Misspelled, 0, CandidatePopup::Google, CandidatePopup::Correction});
      save(&w, QStringLiteral("popup-spell-") + mode);
      w.setContent(QStringLiteral("পরের শব্দ · Tab / ক্লিক"), {QStringLiteral("অফিসে একটু দেরিতে আসব"), QStringLiteral("ভালো আছি"),
                                                             QStringLiteral("খুব ভালো")}, 0);
      w.setMarks({CandidatePopup::Sentence, CandidatePopup::AI, CandidatePopup::AI});
      save(&w, QStringLiteral("popup-sentence-ai-") + mode);
    }
    OnScreenKeyboard *osk = bar->previewOsk();
    osk->resize(760, 270);
    osk->setLayoutInfo(QStringLiteral("Avro Phonetic"), QJsonObject());
    save(osk, QStringLiteral("osk-phonetic-") + mode);
    osk->setLayoutInfo(QStringLiteral("Probhat"), probhat);
    osk->view()->setShift(true);
    osk->view()->setPressed('K', true);
    save(osk, QStringLiteral("osk-probhat-shift-") + mode);
    osk->view()->setShift(false);
    osk->view()->setPressed('K', false);
    osk->view()->setAltGr(true);
    save(osk, QStringLiteral("osk-probhat-altgr-") + mode);
    osk->view()->setAltGr(false);
    osk->resize(470, 190);
    save(osk, QStringLiteral("osk-small-") + mode);
    {
      SpeechMapDialog d;
      save(&d, QStringLiteral("speech-map-") + mode);
    }
    {
      OnlineSuggestDialog d;
      save(&d, QStringLiteral("online-suggest-") + mode);
    }
    {
      const Appearance::Style keep = Appearance::load();
      AppearanceDialog d;
      save(&d, QStringLiteral("appearance-") + mode);
      Appearance::save(keep);
      CandidatePopup::appearanceChanged();
    }
    {
      RecentSentencesDialog d;
      save(&d, QStringLiteral("recent-sentences-") + mode);
    }
    {
      BackupDialog d;
      save(&d, QStringLiteral("backup-") + mode);
    }
    {
      LayoutEditorDialog d;
      d.loadFrom(QDir(DatabasePath()).filePath(QStringLiteral("Probhat.json")));
      save(&d, QStringLiteral("layout-editor-") + mode);
    }
    {
      MyWordsDialog d;
      save(&d, QStringLiteral("word-manager-") + mode);
    }
    {
      SettingsDialog s;
      s.updateSettings();
      save(&s, QStringLiteral("settings-") + mode);
      s.show();
      settle();
      for (QScrollArea *sa : s.findChildren<QScrollArea *>()) sa->verticalScrollBar()->setValue(sa->verticalScrollBar()->maximum());
      settle();
      s.grab().save(dir.filePath(QStringLiteral("settings-bottom-") + mode + suffix + QStringLiteral(".png")));
      s.hide();
    }
    {
      ShortcutsDialog sh;
      save(&sh, QStringLiteral("shortcuts-") + mode);
    }
  }
  rs.clear();
}

/* The 1.5.1 suggestion window, light and dark, vertical and horizontal,
   as it looks for the "!" snippets and an ordinary word. */
/* 1.6.1 on-screen keyboard review (MATRAKI_V161_SHOTS=<dir>): layouts x
   themes, Shift / AltGr / pressed states, small size, the theme and layout
   pickers and Settings › Appearance. */
void renderV161Shots(const QString &dirPath) {
  QDir dir(dirPath);
  if (!dir.exists()) dir.mkpath(".");
  TopBar *bar = new TopBar();
  auto settle = []() {
    for (int i = 0; i < 6; ++i) {
      QApplication::processEvents();
      QThread::msleep(20);
    }
  };
  auto save = [&](QWidget *w, const QString &name) {
    w->show();
    settle();
    w->grab().save(dir.filePath(name + QStringLiteral(".png")));
  };
  auto load = [](const QString &file) {
    QFile f(QDir(LayoutsFilePath()).filePath(file + QStringLiteral(".json")));
    return f.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(f.readAll()).object() : QJsonObject();
  };
  const QString keepTheme = Appearance::oskTheme(), keepShape = Appearance::oskShape();
  OnScreenKeyboard *osk = bar->previewOsk();
  osk->resize(780, 290);
  osk->resize(780, osk->height());
  struct L { const char *file; const char *path; };
  const QList<L> layouts = {{"Probhat", "Probhat.json"}, {"National_Jatiya", "National_Jatiya.json"},
                            {"Bijoy", "Bijoy.json"}, {"phonetic", "avrophonetic.json"}};
  auto setLayout = [&](const QString &file) {
    if (file == QLatin1String("phonetic")) osk->setActiveLayout(QStringLiteral("avrophonetic.json"), QStringLiteral("Avro Phonetic"), QJsonObject());
    else osk->setActiveLayout(file + QStringLiteral(".json"), file, load(file));
  };
  gSettings->setThemeMode(QStringLiteral("light"));
  ThemeManager::instance().setModeString(QStringLiteral("light"));
  osk->setBanglaMode(true);
  for (const char *theme : {"clean", "onyx", "rose", "neon"}) {
    osk->setShapeId(QString());
    osk->setThemeId(QString::fromLatin1(theme));
    for (const L &l : layouts) {
      setLayout(QString::fromLatin1(l.file));
      save(osk, QStringLiteral("osk-%1-%2").arg(QString::fromLatin1(l.file).toLower(), QString::fromLatin1(theme)));
    }
  }
  /* every theme once (Probhat) */
  setLayout(QStringLiteral("Probhat"));
  for (const OskTheme::Theme &t : OskTheme::all()) {
    osk->setThemeId(QString::fromLatin1(t.id));
    save(osk, QStringLiteral("theme-%1").arg(QString::fromLatin1(t.id)));
  }
  /* states */
  osk->setThemeId(QStringLiteral("rose"));
  osk->view()->setShift(true);
  osk->view()->setPressed('K', true);
  save(osk, QStringLiteral("state-probhat-shift-rose"));
  osk->view()->setShift(false);
  osk->view()->setPressed('K', false);
  osk->view()->setAltGr(true);
  save(osk, QStringLiteral("state-probhat-altgr-rose"));
  osk->view()->setAltGr(false);
  osk->setThemeId(QStringLiteral("onyx"));
  setLayout(QStringLiteral("Bijoy"));
  osk->view()->setPressed(0x10, true);
  save(osk, QStringLiteral("state-bijoy-physical-shift-onyx"));
  osk->view()->setPressed(0x10, false);
  osk->setBanglaMode(false);
  osk->setThemeId(QStringLiteral("clean"));
  save(osk, QStringLiteral("osk-english-clean"));
  osk->setBanglaMode(true);
  for (const char *other : {"Munir_Optima", "Borno", "Avro_Easy", "Unijoy", "InScript"}) {
    setLayout(QString::fromLatin1(other));
    save(osk, QStringLiteral("osk-%1-clean").arg(QString::fromLatin1(other).toLower()));
  }
  /* shapes */
  setLayout(QStringLiteral("Probhat"));
  for (const char *shape : {"rounded", "pill", "cut", "flat"}) {
    osk->setThemeId(QStringLiteral("sky"));
    osk->setShapeId(QString::fromLatin1(shape));
    save(osk, QStringLiteral("shape-%1-sky").arg(QString::fromLatin1(shape)));
  }
  osk->setShapeId(QString());
  /* sizes */
  osk->setThemeId(QStringLiteral("rose"));
  for (int w : {440, 560, 1100}) {
    osk->resize(w, 100);
    osk->resize(w, int(w / KeyboardView::kAspect * 1.0 + 40));
    save(osk, QStringLiteral("size-%1-rose").arg(w));
  }
  osk->resize(780, 290);
  /* pickers */
  for (const char *theme : {"clean", "rose", "neon"}) {
    osk->setThemeId(QString::fromLatin1(theme));
    osk->showPicker(OskPicker::Mode::Themes);
    save(osk, QStringLiteral("picker-themes-%1").arg(QString::fromLatin1(theme)));
    osk->showPicker(OskPicker::Mode::Layouts);
    save(osk, QStringLiteral("picker-layouts-%1").arg(QString::fromLatin1(theme)));
    osk->hidePicker();
  }
  osk->resize(480, 200);
  osk->setThemeId(QStringLiteral("onyx"));
  osk->showPicker(OskPicker::Mode::Themes);
  save(osk, QStringLiteral("picker-themes-small-onyx"));
  osk->hidePicker();
  osk->hide();
  for (const QString mode : {QStringLiteral("light"), QStringLiteral("dark")}) {
    gSettings->setThemeMode(mode);
    ThemeManager::instance().setModeString(mode);
    Appearance::setOskTheme(QStringLiteral("rose"));
    const Appearance::Style keep = Appearance::load();
    AppearanceDialog d;
    save(&d, QStringLiteral("appearance-") + mode);
    if (auto *sa = d.findChild<QScrollArea *>()) {
      sa->verticalScrollBar()->setValue(sa->verticalScrollBar()->maximum());
      save(&d, QStringLiteral("appearance-osk-") + mode);
    }
    d.hide();
    Appearance::save(keep);
  }
  Appearance::setOskTheme(keepTheme);
  Appearance::setOskShape(keepShape);
}

/* 1.6.2 top bar review (MATRAKI_V162_SHOTS=<dir>): sizes, themes, modes,
   labels, docked / auto-hide, Settings › টপবার, the right-click menu, the
   realigned «আরও সুবিধা» card and the dark dropdowns / spin boxes. */
void renderV162Shots(const QString &dirPath) {
  QDir dir(dirPath);
  if (!dir.exists()) dir.mkpath(".");
  TopBar *bar = new TopBar();
  bar->show();
  auto settle = []() {
    for (int i = 0; i < 8; ++i) {
      QApplication::processEvents();
      QThread::msleep(15);
    }
  };
  auto save = [&](QWidget *w, const QString &name) {
    w->show();
    settle();
    w->grab().save(dir.filePath(name + QStringLiteral(".png")));
  };
  /* A sheet: label + bar picture rows on a backdrop like a desktop. */
  auto sheet = [&](const QString &name, bool dark, const QList<QPair<QString, QPixmap>> &rows) {
    const qreal dpr = rows.isEmpty() ? 1.0 : rows.first().second.devicePixelRatio();
    int W = 360, H = 16;
    for (const auto &r : rows) {
      W = qMax(W, int(r.second.width() / dpr) + 48);
      H += int(r.second.height() / dpr) + 40;
    }
    QPixmap out(QSize(qRound(W * dpr), qRound(H * dpr)));
    out.setDevicePixelRatio(dpr);
    out.fill(dark ? QColor(QStringLiteral("#1B1D21")) : QColor(QStringLiteral("#E9EDF2")));
    QPainter g(&out);
    g.setRenderHint(QPainter::Antialiasing);
    int y = 12;
    for (const auto &r : rows) {
      g.setPen(dark ? QColor(QStringLiteral("#AEB4BC")) : QColor(QStringLiteral("#4A5260")));
      QFont f = OskPaint::tiro(13);
      g.setFont(f);
      g.drawText(QRect(24, y, W - 48, 20), Qt::AlignLeft | Qt::AlignVCenter, r.first);
      y += 24;
      g.drawPixmap(24, y, r.second);
      y += int(r.second.height() / dpr) + 16;
    }
    g.end();
    out.save(dir.filePath(name + QStringLiteral(".png")));
  };
  const TopBarConfig::Config keep = bar->topBarConfig();
  auto shot = [&](TopBarConfig::Config c, qreal expand) {
    bar->previewApplyConfig(c);
    bar->previewSetExpanded(expand > 0.5);
    settle();
    return bar->grab();
  };
  for (const QString mode : {QStringLiteral("light"), QStringLiteral("dark")}) {
    gSettings->setThemeMode(mode);
    ThemeManager::instance().setModeString(mode);
    const bool dark = mode == QLatin1String("dark");
    settle();
    /* sizes */
    QList<QPair<QString, QPixmap>> rows;
    for (const TopBarConfig::SizePreset &s : TopBarConfig::sizes()) {
      TopBarConfig::Config c;
      c.size = QString::fromLatin1(s.id);
      rows << qMakePair(QStringLiteral("%1 · %2 px — এমনিতে").arg(QString::fromUtf8(s.bn)).arg(s.height), shot(c, 0));
      rows << qMakePair(QStringLiteral("%1 — মাউস আনলে").arg(QString::fromUtf8(s.bn)), shot(c, 1));
    }
    sheet(QStringLiteral("bar-sizes-") + mode, dark, rows);
    /* themes (expanded, default size) */
    rows.clear();
    for (const QString &id : TopBarConfig::specialThemes()) {
      TopBarConfig::Config c;
      c.theme = id;
      rows << qMakePair(TopBarConfig::themeLabel(id), shot(c, 1));
    }
    for (const OskTheme::Theme &t : OskTheme::all()) {
      TopBarConfig::Config c;
      c.theme = QString::fromLatin1(t.id);
      rows << qMakePair(QStringLiteral("%1 (%2)").arg(QString::fromUtf8(t.bn), QString::fromLatin1(t.en)), shot(c, 1));
    }
    sheet(QStringLiteral("bar-themes-") + mode, dark, rows);
    /* modes / labels / indicators */
    rows.clear();
    {
      TopBarConfig::Config c;
      c.mode = QStringLiteral("full");
      rows << qMakePair(QStringLiteral("সবসময় পুরো খোলা"), shot(c, 1));
      c.labels = true;
      rows << qMakePair(QStringLiteral("আইকন + লেখা"), shot(c, 1));
      c.size = QStringLiteral("cat");
      c.theme = QStringLiteral("ocean");
      rows << qMakePair(QStringLiteral("আইকন + লেখা · বিড়াল · সমুদ্র"), shot(c, 1));
      c = TopBarConfig::Config();
      c.mode = QStringLiteral("full");
      c.showLayoutName = false;
      c.indicator = QStringLiteral("short");
      rows << qMakePair(QStringLiteral("লেআউটের নাম ছাড়া · চিহ্ন: বাং / EN"), shot(c, 1));
      c.indicator = QStringLiteral("letter");
      rows << qMakePair(QStringLiteral("চিহ্ন: অ / A"), shot(c, 1));
      c.indicator = QStringLiteral("dot");
      rows << qMakePair(QStringLiteral("চিহ্ন: রঙের ফোঁটা"), shot(c, 1));
      c = TopBarConfig::Config();
      c.radius = 24;
      c.spacing = 8;
      c.accent = QStringLiteral("#E8590C");
      c.size = QStringLiteral("deer");
      rows << qMakePair(QStringLiteral("হরিণ · পুরো গোল · ফাঁক ৮ · নিজের রং"), shot(c, 1));
      c = TopBarConfig::Config();
      c.radius = 0;
      c.items = TopBarConfig::parseItems(QStringLiteral("menu:pin,mode:pin,voice:pin,osk:pin,clip:hover,settings:hover,layout:hide,pause:hide,notes:hide,close:hide"));
      rows << qMakePair(QStringLiteral("নিজের ক্রম: মেনু · ভাষা · মাইক · কীবোর্ড (চৌকো কোণ) — এমনিতে"), shot(c, 0));
      rows << qMakePair(QStringLiteral("নিজের ক্রম — মাউস আনলে"), shot(c, 1));
    }
    sheet(QStringLiteral("bar-modes-") + mode, dark, rows);
    /* vertical (docked left / right) + auto-hide strip */
    rows.clear();
    {
      TopBarConfig::Config c;
      c.dock = QStringLiteral("left");
      c.mode = QStringLiteral("full");
      const QPixmap v1 = shot(c, 1);
      c.labels = true;
      const QPixmap v2 = shot(c, 1);
      c.labels = false;
      c.theme = QStringLiteral("starry");
      c.size = QStringLiteral("cat");
      const QPixmap v3 = shot(c, 1);
      const qreal dpr = v1.devicePixelRatio();
      const int W = int((v1.width() + v2.width() + v3.width()) / dpr) + 60;
      const int H = int(qMax(v1.height(), qMax(v2.height(), v3.height())) / dpr);
      QPixmap row(QSize(qRound(W * dpr), qRound(H * dpr)));
      row.setDevicePixelRatio(dpr);
      row.fill(Qt::transparent);
      QPainter g(&row);
      int x = 0;
      for (const QPixmap &p : {v1, v2, v3}) {
        g.drawPixmap(x, 0, p);
        x += int(p.width() / dpr) + 30;
      }
      g.end();
      rows << qMakePair(QStringLiteral("বাঁ / ডান কিনারায় (খাড়া): আইকন · আইকন + লেখা · তারার রাত"), row);
      /* auto-hide: what stays on the screen edge */
      c = TopBarConfig::Config();
      c.mode = QStringLiteral("autohide");
      c.dock = QStringLiteral("top");
      const QPixmap full = shot(c, 1);
      const int peek = 4;
      QPixmap strip(QSize(qRound((full.width() / dpr + 120) * dpr), qRound(40 * dpr)));
      strip.setDevicePixelRatio(dpr);
      strip.fill(dark ? QColor(QStringLiteral("#2A2D33")) : QColor(QStringLiteral("#FFFFFF")));
      QPainter s(&strip);
      s.drawPixmap(60, peek - int(full.height() / dpr), full);
      s.setPen(dark ? QColor(QStringLiteral("#AEB4BC")) : QColor(QStringLiteral("#4A5260")));
      s.setFont(OskPaint::tiro(12));
      s.drawText(QRect(0, 10, int(full.width() / dpr) + 120, 26), Qt::AlignCenter, QStringLiteral("↑ স্ক্রিনের উপরের কিনারা — মাউস আনলে নেমে আসে"));
      s.end();
      rows << qMakePair(QStringLiteral("অটো-হাইড (উপরে আটকানো): লুকানো অবস্থায় শুধু সরু দাগ"), strip);
      rows << qMakePair(QStringLiteral("অটো-হাইড — মাউস আনলে"), full);
    }
    sheet(QStringLiteral("bar-dock-") + mode, dark, rows);

    /* right-click menu (+ theme submenu) */
    bar->previewApplyConfig(TopBarConfig::Config());
    bar->previewSetExpanded(false);
    settle();
    QTimer::singleShot(350, [&, mode]() {
      QMenu *m = bar->previewBarMenuWidget();
      if (!m) return;
      m->grab().save(dir.filePath(QStringLiteral("menu-") + mode + QStringLiteral(".png")));
      for (QAction *a : m->actions()) {
        if (a->menu() && a->text() == QStringLiteral("থিম")) {
          m->setActiveAction(a);
          a->menu()->popup(m->mapToGlobal(m->actionGeometry(a).topRight()));
          QTimer::singleShot(300, [&, a, m, mode]() {
            a->menu()->grab().save(dir.filePath(QStringLiteral("menu-themes-") + mode + QStringLiteral(".png")));
            a->menu()->close();
            m->close();
          });
          return;
        }
      }
      m->close();
    });
    bar->previewBarMenu(QPoint(200, 120));
    settle();

    /* Settings › টপবার */
    {
      TopBarConfig::Config c;
      TopBarSettingsDialog d(c);
      d.resize(780, 860);
      save(&d, QStringLiteral("settings-topbar-") + mode);
      for (const QString sec : {QStringLiteral("buttons"), QStringLiteral("mode"), QStringLiteral("look"), QStringLiteral("themes")}) {
        d.previewScrollTo(sec);
        save(&d, QStringLiteral("settings-topbar-%1-").arg(sec) + mode);
      }
      /* a dropdown open (dark contrast check) */
      if (QComboBox *cb = d.findChildren<QComboBox *>().value(1)) {
        d.previewScrollTo(QStringLiteral("mode"));
        settle();
        cb->showPopup();
        settle();
        if (cb->view() && cb->view()->window()) cb->view()->window()->grab().save(dir.filePath(QStringLiteral("dropdown-open-") + mode + QStringLiteral(".png")));
        cb->hidePopup();
      }
      d.hide();
    }
    /* Settings main window (the realigned «আরও সুবিধা» card) */
    {
      SettingsDialog sd;
      sd.updateSettings();
      sd.resize(1000, 900);
      save(&sd, QStringLiteral("settings-main-") + mode);
      for (QLabel *l : sd.findChildren<QLabel *>()) {
        if (l->text() == QStringLiteral("আরও সুবিধা (১.৬)") && l->parentWidget()) {
          l->parentWidget()->grab().save(dir.filePath(QStringLiteral("settings-more-card-") + mode + QStringLiteral(".png")));
        }
      }
      sd.hide();
    }
    /* Appearance: dropdown + spin boxes in the theme colours */
    {
      AppearanceDialog ad;
      save(&ad, QStringLiteral("appearance-") + mode);
      ad.hide();
    }
  }
  bar->previewApplyConfig(keep);
}

/* 1.6.3: Linux / macOS renders of the shipped UI — top bar (resting and
   open), the on-screen keyboard, Settings and Settings › টপবার, plus one
   "desktop" picture with all of them. MATRAKI_V163_SHOTS=<dir>. */
void renderV163Shots(const QString &dirPath) {
  QDir dir(dirPath);
  if (!dir.exists()) dir.mkpath(".");
  TopBar *bar = new TopBar();
  bar->show();
  auto settle = []() {
    for (int i = 0; i < 8; ++i) {
      QApplication::processEvents();
      QThread::msleep(15);
    }
  };
  auto save = [&](QWidget *w, const QString &name) {
    w->show();
    settle();
    const QPixmap p = w->grab();
    p.save(dir.filePath(name + QStringLiteral(".png")));
    return p;
  };
  auto load = [](const QString &file) {
    QFile f(QDir(LayoutsFilePath()).filePath(file + QStringLiteral(".json")));
    return f.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(f.readAll()).object() : QJsonObject();
  };
  const QString platform = QStringLiteral("%1 · %2").arg(QSysInfo::prettyProductName(), PlatformBridge::sessionName());
  for (const QString mode : {QStringLiteral("light"), QStringLiteral("dark")}) {
    const bool dark = mode == QLatin1String("dark");
    gSettings->setThemeMode(mode);
    ThemeManager::instance().setModeString(mode);
    settle();
    TopBarConfig::Config c;
    bar->previewApplyConfig(c);
    bar->previewSetExpanded(false);
    settle();
    const QPixmap resting = save(bar, QStringLiteral("topbar-resting-") + mode);
    bar->previewSetExpanded(true);
    settle();
    const QPixmap open = save(bar, QStringLiteral("topbar-open-") + mode);

    OnScreenKeyboard *osk = bar->previewOsk();
    osk->setBanglaMode(true);
    osk->setThemeId(dark ? QStringLiteral("onyx") : QStringLiteral("clean"));
    osk->setActiveLayout(QStringLiteral("Probhat.json"), QStringLiteral("Probhat"), load(QStringLiteral("Probhat")));
    osk->resize(820, 300);
    const QPixmap keys = save(osk, QStringLiteral("osk-probhat-") + mode);
    osk->hide();

    SettingsDialog sd;
    sd.updateSettings();
    sd.resize(1000, 860);
    const QPixmap settings = save(&sd, QStringLiteral("settings-") + mode);
    /* 1.7.0: the voice card (engine + offline model rows) on its own. */
    if (QFrame *voiceCard = sd.findChild<QFrame *>(QStringLiteral("cardVoice"))) {
      voiceCard->grab().save(dir.filePath(QStringLiteral("settings-voice-card-") + mode + QStringLiteral(".png")));
    }
    sd.hide();
    {
      TopBarSettingsDialog d(c);
      d.resize(780, 860);
      save(&d, QStringLiteral("settings-topbar-") + mode);
      d.hide();
    }

    /* desktop composite */
    const qreal dpr = open.devicePixelRatio();
    const int W = 1440, H = 900;
    QPixmap desk(QSize(qRound(W * dpr), qRound(H * dpr)));
    desk.setDevicePixelRatio(dpr);
    QPainter g(&desk);
    g.setRenderHint(QPainter::Antialiasing);
    QLinearGradient bg(0, 0, W, H);
    bg.setColorAt(0, dark ? QColor(QStringLiteral("#14171C")) : QColor(QStringLiteral("#DCE6F2")));
    bg.setColorAt(1, dark ? QColor(QStringLiteral("#232833")) : QColor(QStringLiteral("#F3F6FA")));
    g.fillRect(QRect(0, 0, W, H), bg);
    /* a text editor the user types in */
    const QRect ed(40, 70, 760, 330);
    g.setPen(Qt::NoPen);
    g.setBrush(dark ? QColor(QStringLiteral("#1E2128")) : QColor(Qt::white));
    g.drawRoundedRect(ed, 10, 10);
    g.setBrush(dark ? QColor(QStringLiteral("#2A2E37")) : QColor(QStringLiteral("#EEF1F5")));
    g.drawRoundedRect(QRect(ed.x(), ed.y(), ed.width(), 34), 10, 10);
    g.setPen(dark ? QColor(QStringLiteral("#C9CED6")) : QColor(QStringLiteral("#2B313A")));
    g.setFont(OskPaint::tiro(13));
    g.drawText(QRect(ed.x() + 16, ed.y(), ed.width() - 32, 34), Qt::AlignVCenter, QStringLiteral("Text Editor — নোট.txt"));
    g.setFont(OskPaint::tiro(22));
    g.drawText(QRect(ed.x() + 24, ed.y() + 56, ed.width() - 48, ed.height() - 70), Qt::AlignLeft | Qt::TextWordWrap,
               QStringLiteral("আমার সোনার বাংলা, আমি তোমায় ভালোবাসি।\nমাত্রা-কী দিয়ে লিখছি — fcitx5 / IBus ইঞ্জিন, টপবার, অন-স্ক্রিন কীবোর্ড।"));
    g.drawPixmap(QPointF(W - open.width() / dpr - 60, 18), open);
    g.drawPixmap(QPointF(40, H - keys.height() / dpr - 40), keys);
    const QPixmap small = settings.scaled(settings.size() * 0.52, Qt::KeepAspectRatio, Qt::SmoothTransformation);
    g.drawPixmap(QPointF(W - small.width() / dpr - 40, 90), small);
    g.setFont(OskPaint::tiro(11));
    g.setPen(dark ? QColor(QStringLiteral("#8B93A0")) : QColor(QStringLiteral("#5B6472")));
    g.drawText(QRect(40, H - 30, W - 80, 24), Qt::AlignRight | Qt::AlignVCenter,
               QStringLiteral("MatraKi %1 render · %2").arg(QStringLiteral(PROJECT_VERSION), platform));
    g.end();
    desk.save(dir.filePath(QStringLiteral("desktop-") + mode + QStringLiteral(".png")));
    Q_UNUSED(resting);
  }
}

void renderPopupShot(const QString &file) {
  if (!gSettings) gSettings = new Settings();
  const QString savedTheme = gSettings->getThemeMode();
  const QStringList snippets = {
      QStringLiteral("আসসালামু আলাইকুম ওয়া রাহমাতুল্লাহি ওয়া বারাকাতুহু (!salam)"),
      QStringLiteral("ওয়া আলাইকুমুস সালাম ওয়া রাহমাতুল্লাহি ওয়া বারাকাতুহু (!olikum)"),
      QStringLiteral("বিসমিল্লাহির রাহমানির রাহিম (!bismillah)"),
      QStringLiteral("আলহামদুলিল্লাহ, আমি ভালো আছি। (!alham)"),
      QStringLiteral("ইনশাআল্লাহ (!insha)")};
  const QStringList words = {QStringLiteral("ভালোবাসি"), QStringLiteral("ভালবাসি"), QStringLiteral("ভালোবাশি"),
                             QStringLiteral("valobashi")};
  auto grab = [](bool dark, bool vertical, const QString &header, const QStringList &c, int sel, int hover) {
    ThemeManager::instance().setModeString(dark ? QStringLiteral("dark") : QStringLiteral("light"));
    CandidatePopup w;
    w.setVertical(vertical);
    w.setContent(header, c, sel);
    w.show();
    for (int i = 0; i < 5; ++i) {
      QApplication::processEvents();
      QThread::msleep(20);
    }
    Q_UNUSED(hover);
    QPixmap pm = w.grab();
    w.hide();
    return pm;
  };
  const QString hint = QStringLiteral("   ·  নম্বর / ক্লিক / ↑↓ Enter");
  QList<QPair<QString, QPixmap>> shots;
  shots << qMakePair(QStringLiteral("Light · vertical (default) · \"!\" snippets, 2nd highlighted with ↓"),
                     grab(false, true, QStringLiteral("!") + hint, snippets, 1, -1));
  shots << qMakePair(QStringLiteral("Light · vertical · word \"valobashi\""),
                     grab(false, true, QStringLiteral("ভালোবাসি"), words, 0, -1));
  shots << qMakePair(QStringLiteral("Dark · vertical · \"!\" snippets"),
                     grab(true, true, QStringLiteral("!") + hint, snippets, 0, -1));
  shots << qMakePair(QStringLiteral("Light · horizontal option"),
                     grab(false, false, QStringLiteral("ভালোবাসি"), words, 0, -1));
  const qreal dpr = shots.first().second.devicePixelRatio();
  int W = 0, H = 16;
  for (const auto &s : shots) {
    W = qMax(W, int(s.second.width() / dpr));
    H += int(s.second.height() / dpr) + 40;
  }
  W += 40;
  QPixmap out(QSize(qRound(W * dpr), qRound(H * dpr)));
  out.setDevicePixelRatio(dpr);
  out.fill(QColor("#E9ECEF"));
  QPainter p(&out);
  p.setRenderHint(QPainter::Antialiasing);
  QFont cf = QApplication::font();
  cf.setPixelSize(12);
  p.setFont(cf);
  int y = 16;
  for (const auto &s : shots) {
    p.setPen(QColor("#444444"));
    p.drawText(QPoint(20, y + 12), s.first);
    y += 20;
    p.drawPixmap(QPoint(20, y), s.second);
    y += int(s.second.height() / dpr) + 20;
  }
  p.end();
  out.toImage().save(file);
  gSettings->setThemeMode(savedTheme);
}

/* 1.6.3: `matraki-gui --voice` … for desktop shortcuts (Wayland has no
   global shortcuts for apps), menus and scripts. */
static QString commandFromArgs(int argc, char *argv[]) {
  static const char *known[] = {"--voice", "--osk", "--settings", "--toggle", "--bangla", "--english",
                                "--clipboard", "--symbols", "--show", "--hide", "--quit"};
  for (int i = 1; i < argc; ++i) {
    for (const char *k : known) {
      if (qstrcmp(argv[i], k) == 0) return QString::fromLatin1(k + 2);
    }
  }
  return QString();
}

/* 1.7.0: matraki-gui --voice-selftest <16 kHz mono s16 .wav/.raw> <out.txt>
   Runs the real voice pipeline (VoiceRecognizer with the recording fed in
   real time, offline tinyasr engine, model downloaded first if missing) and
   writes what it recognised to <out.txt>; exit code 0 when text came out.
   A file, not stdout, so it also works for the Windows GUI build. */
static int voiceSelfTest(int argc, char *argv[], int at) {
  QCoreApplication app(argc, argv);
  app.setApplicationName(QStringLiteral("MatraKi"));
  qputenv("MATRAKI_VOICE_TEST_PCM", QByteArray(argv[at + 1]));
  if (qEnvironmentVariableIsEmpty("MATRAKI_VOICE_ENGINE")) qputenv("MATRAKI_VOICE_ENGINE", "offline");
  QFile log(QString::fromLocal8Bit(argv[at + 2]));
  if (!log.open(QIODevice::WriteOnly | QIODevice::Truncate | QIODevice::Text)) return 4;
  auto say = [&log](const QString &line) {
    log.write(line.toUtf8() + '\n');
    log.flush();
  };
  say(QStringLiteral("MatraKi %1 voice self-test, engine %2, model dir %3")
          .arg(QStringLiteral(PROJECT_VERSION), VoiceSettings::engine(), OfflineAsrModel::directory()));
  VoiceRecognizer rec;
  rec.setLanguage(QStringLiteral("bn-BD"));
  QString text;
  int partials = 0, lastPct = -1, code = 3;
  QObject::connect(&rec, &VoiceRecognizer::textReady, [&](const QString &t) {
    say(QStringLiteral("TEXT ") + t);
    text += (text.isEmpty() ? QString() : QStringLiteral(" ")) + t;
  });
  QObject::connect(&rec, &VoiceRecognizer::partialText, [&](const QString &t) {
    if (!t.isEmpty()) ++partials;
  });
  QObject::connect(&rec, &VoiceRecognizer::modelProgress, [&](int pct) {
    if (pct / 25 != lastPct / 25) say(QStringLiteral("MODEL %1%").arg(pct));
    lastPct = pct;
  });
  QObject::connect(&rec, &VoiceRecognizer::errorOccurred, [&](const QString &m, bool) { say(QStringLiteral("ERROR ") + m); });
  QObject::connect(&rec, &VoiceRecognizer::idle, [&]() {
    say(QStringLiteral("DONE offline=%1 partials=%2 chars=%3").arg(rec.isOffline()).arg(partials).arg(text.size()));
    code = text.isEmpty() ? 1 : 0;
    app.quit();
  });
  QTimer::singleShot(0, &rec, [&]() {
    if (!rec.start()) {
      code = 2;
      app.quit();
    }
  });
  QTimer::singleShot(15 * 60 * 1000, &app, &QCoreApplication::quit);
  app.exec();
  say(QStringLiteral("EXIT %1").arg(code));
  return code;
}

int main(int argc, char *argv[]) {
  for (int i = 1; i < argc; ++i) {
    if (qstrcmp(argv[i], "--voice-selftest") == 0 && i + 2 < argc) return voiceSelfTest(argc, argv, i);
    if (qstrcmp(argv[i], "--help") == 0 || qstrcmp(argv[i], "-h") == 0) {
      fprintf(stdout,
              "MatraKi Keyboard %s\n\n"
              "  matraki-gui              start (or show) the top bar\n"
              "  matraki-gui --voice      start / stop voice typing\n"
              "  matraki-gui --osk        show / hide the on-screen keyboard\n"
              "  matraki-gui --toggle     switch Bangla / English (--bangla, --english)\n"
              "  matraki-gui --settings   open Settings\n"
              "  matraki-gui --clipboard  clipboard history\n"
              "  matraki-gui --symbols    emoji and Bangla symbols\n"
              "  matraki-gui --show | --hide | --quit\n",
              PROJECT_VERSION);
      return 0;
    }
    if (qstrcmp(argv[i], "--version") == 0) {
      fprintf(stdout, "%s\n", PROJECT_VERSION);
      return 0;
    }
  }
#if !defined(_WIN32) && !defined(__APPLE__)
  /* 1.6.3: a floating top bar, an on-screen keyboard that never takes the
     focus and window positions need X11. Under a Wayland session the app
     runs on XWayland unless the user asks otherwise (QT_QPA_PLATFORM, or
     MATRAKI_NATIVE_WAYLAND=1). */
  if (qEnvironmentVariableIsEmpty("QT_QPA_PLATFORM") && qEnvironmentVariableIsEmpty("MATRAKI_NATIVE_WAYLAND") &&
      (qEnvironmentVariable("XDG_SESSION_TYPE") == QLatin1String("wayland") || !qEnvironmentVariableIsEmpty("WAYLAND_DISPLAY")) &&
      !qEnvironmentVariableIsEmpty("DISPLAY")) {
    qputenv("QT_QPA_PLATFORM", "xcb");
  }
#endif
  /* High-DPI: must be configured before the QApplication exists. Scale by
     the exact factor (125 %, 150 %, 175 % …) instead of rounding, so the
     interface is neither tiny nor blurry on modern laptops. */
  QCoreApplication::setAttribute(Qt::AA_EnableHighDpiScaling);
  QCoreApplication::setAttribute(Qt::AA_UseHighDpiPixmaps);
  /* 1.5.0 "window & text size" (Settings): on top of the Windows scale,
     never instead of it. Ignored when QT_SCALE_FACTOR is set already. */
  if (qEnvironmentVariableIsEmpty("QT_SCALE_FACTOR")) {
    const QString uiSize = QSettings(QStringLiteral("MatraKi"), QStringLiteral("Keyboard"))
                               .value(QStringLiteral("ui/size")).toString();
    if (uiSize == QLatin1String("compact")) qputenv("QT_SCALE_FACTOR", "0.9");
    else if (uiSize == QLatin1String("large")) qputenv("QT_SCALE_FACTOR", "1.15");
  }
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
    ScreenFit::install();  // same window sizing as the real app
    renderUiPreviews(shotsDir);
    return 0;
  }
  /* 1.5.1: the suggestion window alone (MATRAKI_POPUP_SHOT=/tmp/p.png). */
  const QString popupShot = qEnvironmentVariable("MATRAKI_POPUP_SHOT");
  if (!popupShot.isEmpty()) {
    renderPopupShot(popupShot);
    return 0;
  }
  const QString v160Dir = qEnvironmentVariable("MATRAKI_V160_SHOTS");
  if (!v160Dir.isEmpty()) {
    ScreenFit::install();
    renderV160Shots(v160Dir);
    return 0;
  }
  const QString v161Dir = qEnvironmentVariable("MATRAKI_V161_SHOTS");
  if (!v161Dir.isEmpty()) {
    ScreenFit::install();
    renderV161Shots(v161Dir);
    return 0;
  }
  const QString v163Dir = qEnvironmentVariable("MATRAKI_V163_SHOTS");
  if (!v163Dir.isEmpty()) {
    ScreenFit::install();
    renderV163Shots(v163Dir);
    return 0;
  }
  const QString v162Dir = qEnvironmentVariable("MATRAKI_V162_SHOTS");
  if (!v162Dir.isEmpty()) {
    ScreenFit::install();
    renderV162Shots(v162Dir);
    return 0;
  }
  /* 1.6.4: the launch splash, frame by frame (MATRAKI_SPLASH_SHOTS=dir). */
  const QString splashDir = qEnvironmentVariable("MATRAKI_SPLASH_SHOTS");
  if (!splashDir.isEmpty()) {
    QDir().mkpath(splashDir);
    fprintf(stdout, "splash: shown %d, reduced motion %d\n", MatraKiSplash::shouldShow({QStringLiteral("x")}) ? 1 : 0,
            MatraKiSplash::reducedMotion() ? 1 : 0);
    for (double t : {0.3, 0.9, 1.5, 2.0, 2.6, 3.3, 4.5})
      MatraKiSplash::renderFrame(540, t, 2.0).save(QDir(splashDir).filePath(QStringLiteral("splash-%1.png").arg(qRound(t * 1000), 4, 10, QChar('0'))));
    return 0;
  }
  const QString storeDir = qEnvironmentVariable("MATRAKI_STORE_SHOTS");
  if (!storeDir.isEmpty()) {
    renderStoreShots(storeDir);
    return 0;
  }

  // Prevent many instances of the app to be launched
  QString name = "com.matraki.keyboard";
  SingleInstance instance;
  const QString command = commandFromArgs(argc, argv);
  if (instance.hasPrevious(name, command)) {
    /* The running copy has been asked to show its toolbar (or to run
       @command). */
    return 0;
  }
  if (command == QLatin1String("quit")) return 0;

  instance.listen(name);

  /* Keep every dialog inside the visible screen area at any scaling. */
  ScreenFit::install();

  TopBar w;
  w.show();

  /* 1.6.4: the shapla logo animation once per start (not for --autostart at
     login or a command). The bar and the typing engine are already up; the
     splash only paints on top and fades out by itself (click / key skips). */
  if (MatraKiSplash::shouldShow(QCoreApplication::arguments()))
    MatraKiSplash::start(MatraKiSplash::reducedMotion());

  /* Launching MatraKi again brings the running toolbar back instead of
     showing an error. */
  QObject::connect(&instance, &SingleInstance::newInstance, &w, &TopBar::restoreFromTray);
  QObject::connect(&instance, &SingleInstance::messageReceived, &w, &TopBar::handleCommand);
  if (!command.isEmpty() && command != QLatin1String("show"))
    QTimer::singleShot(1200, &w, [&w, command]() { w.handleCommand(command); });
  return app.exec();
}
