/*
 *  MatraKi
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

#include <QSystemTrayIcon>
#include <QGuiApplication>
#include <QScreen>
#include <QMessageBox>
#include <QPushButton>
#include <QPainter>
#include <QMouseEvent>
#include <QFileDialog>
#include <QMenu>
#include <QActionGroup>
#include <QDir>
#include <QDesktopServices>
#include <QUrl>
#include <QTimer>
#include <QNetworkAccessManager>
#include <QNetworkRequest>
#include <QNetworkReply>
#include <QJsonDocument>
#include <QJsonObject>
#include "FileSystem.h"
#include "BijoyConverterDialog.h"
#include "VoiceTypingDialog.h"
#include "DirectVoiceTyping.h"
#include "VoiceSettings.h"
#include "WinIntegration.h"
#include <QCloseEvent>
#include <QShowEvent>
#include <QtMath>
#include <QWindow>
#include <QSpacerItem>
#include <QBoxLayout>
#include <QLayout>
#include <QApplication>
#ifdef _WIN32
#include "../engine/windows/WinInputEngine.h"
#endif
#include <QDialog>
#include <QFrame>
#include "TopBar.h"
#include "Layout.h"
#include "Settings.h"
#include "FileSystem.h"
#include "LayoutViewer.h"
#include "AboutDialog.h"
#include "SettingsDialog.h"
#include "LayoutConverter.h"
#include "AutoCorrectDialog.h"
#include "HarperDialog.h"
#include "MatraKiIcons.h"
#include "MatraKiLogo.h"
#include "MatraKiMenu.h"
#include "MatraKiToggle.h"
#include "MatraKiUpdater.h"
#include "QSimpleUpdater.h"
#include "UpdateDialog.h"
#include "AutoUpdater.h"
#include <QDateTime>
#include <QDate>
#include "ThemeManager.h"
#include "ui_TopBar.h"
#include "ClipboardHistory.h"
#include "SymbolPicker.h"
#include "TextTools.h"
#include "HelpDialogs.h"
#include "PersonalDialogs.h"
#include "FeatureSettings.h"
#include "FeatureUi.h"
#include "../engine/common/UserDictionary.h"
#include <QCoreApplication>
#include <QWidgetAction>
#include <QVariantAnimation>
#include <QEasingCurve>
#include <QJsonDocument>
#include <QFile>
#include "OnScreenKeyboard.h"
#include "CandidatePopup.h"
#include "AdvancedDialogs.h"
#include "LayoutEditorDialog.h"
#include "Appearance.h"
#include "OnlineSuggest.h"
#include "BanglaSpellHighlighter.h"
#include "../engine/common/RecentSentences.h"

static const QString WEBSITE_URL = "https://sojibcreates-maker.github.io/MatraKi-Keyboard/";
static const QString UPDATE_PAGE_URL = "https://sojibcreates-maker.github.io/MatraKi-Keyboard/#downloads";
static const QString DEFS_URL = "https://sojibcreates-maker.github.io/MatraKi-Keyboard/updates.json";
static const QString GITHUB_API_LATEST_URL = "https://api.github.com/repos/sojibcreates-maker/MatraKi-Keyboard/releases/latest";
static const QString GITHUB_RELEASES_URL = "https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/latest";

static bool isRemoteVersionNewer(const QString &remoteVer, const QString &localVer) {
  QString r = remoteVer.trimmed();
  QString l = localVer.trimmed();
  if (r.startsWith('v') || r.startsWith('V')) r = r.mid(1);
  if (l.startsWith('v') || l.startsWith('V')) l = l.mid(1);
  QStringList rParts = r.split('.');
  QStringList lParts = l.split('.');
  int count = qMax(rParts.size(), lParts.size());
  for (int i = 0; i < count; ++i) {
    int rv = (i < rParts.size()) ? rParts.at(i).toInt() : 0;
    int lv = (i < lParts.size()) ? lParts.at(i).toInt() : 0;
    if (rv > lv) return true;
    if (rv < lv) return false;
  }
  return false;
}

TopBar::TopBar(QWidget *parent) :
    QMainWindow(parent),
    ui(new Ui::TopBar) {
  ui->setupUi(this);

  /* 1.5.0: one-click Bangla/English switch, right after the logo. */
  buttonMode = new QPushButton(ui->centralwidget);
  buttonMode->setObjectName(QStringLiteral("buttonMode"));
  buttonMode->setCursor(Qt::PointingHandCursor);
  buttonMode->setFocusPolicy(Qt::NoFocus);
  if (auto *box = qobject_cast<QBoxLayout *>(ui->centralwidget->layout())) {
    const int at = box->indexOf(ui->buttonSetLayout);
    box->insertWidget(at >= 0 ? at : 1, buttonMode);
  }
  connect(buttonMode, &QPushButton::clicked, this, &TopBar::toggleLanguage);
#ifndef _WIN32
  /* Linux/macOS switch with the system input method; the button only
     appears in the developer previews there. */
  buttonMode->setVisible(!qEnvironmentVariableIsEmpty("MATRAKI_UI_SHOTS") || !qEnvironmentVariableIsEmpty("MATRAKI_V160_SHOTS"));
#endif
  setupCompactBar();

  gLayout = new Layout();
  gSettings = new Settings();
  updater = QSimpleUpdater::getInstance();

  /* Dialogs. Only the Harper dialog (it owns the grammar on/off state) is
     created up front; About, Settings and the Layout Viewer are built on
     first use, which keeps start-up fast and memory low. */
  harperDialog = new HarperDialog(Q_NULLPTR);

  harperToggle = new MatraKiToggle(this);
  harperToggle->setChecked(true);
  /* toggled() is wired to the Harper dialog once, in SetupPopupMenus(). */

  ui->buttonIcon->installEventFilter(this);

  SetupPopupMenus();
  SetupTrayIcon();
  DataMigration();

  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, &TopBar::applyTheme);
  /* Theme + compact metrics first, so the bar is positioned with its real
     size. */
  SetupTopBar();

  /* 1.4.0: personal data folder (word list, snippets) and the engine
     switches. */
  QDir().mkpath(QString::fromStdString(MatraKi::UserDictionary::dataDir()));
  SnippetsDialog::exportPathToEngine();
  MatraKi::UserDictionary::instance().setLearningEnabled(FeatureSettings::learnWords());
  ClipboardHistory::instance();  // starts listening (memory only)
  selectionConverter = new SelectionConverter(this);
  /* 1.6.0: recent sentences (local file next to the word list) and the
     spelling list, loaded on a worker thread so start-up stays fast. */
  MatraKi::RecentSentences::instance().setFilePath(
      QDir(QString::fromStdString(MatraKi::UserDictionary::dataDir())).filePath(QStringLiteral("recent-sentences.tsv")).toStdString());
  MatraKi::RecentSentences::instance().setEnabled(OnlineSettings::recentSentences());
  QTimer::singleShot(2500, this, []() { BanglaSpellHighlighter::preloadAsync(); });

#ifdef _WIN32
  WinInputEngine::instance().start(DatabasePath(), gSettings->getLayoutPath());
  WinInputEngine::instance().setBanglaMode(true);
  connect(&WinInputEngine::instance(), &WinInputEngine::modeChanged, this, [this](bool on) {
    updateModeUi(on);
    updateTrayState();
    onLanguageModeChanged(on);
  });
  updateModeUi(WinInputEngine::instance().isBanglaMode());
  /* Per-app language memory follows the foreground window. */
  connect(&ForegroundWatcher::instance(), &ForegroundWatcher::foregroundChanged, this, &TopBar::onForegroundApp);

  /* Remember which app the user is typing in, for voice typing auto-paste. */
  WinIntegration::startForegroundTracking();

  /* Ctrl+Shift+Space (configurable): voice typing from any application. */
  voiceHotkey = new GlobalHotkey(this);
  connect(voiceHotkey, &GlobalHotkey::activated, this, &TopBar::toggleVoiceTypingHotkey);
#endif
  /* Direct voice typing: created up front (cheap: no audio until used). */
  directVoice = new DirectVoiceTyping(this);
  connect(directVoice, &DirectVoiceTyping::activeChanged, this, [this](bool on) {
    setVoiceActive(on);
    updateTrayState();
  });
  voicePulse = new QTimer(this);
  voicePulse->setInterval(520);
  connect(voicePulse, &QTimer::timeout, this, [this]() {
    voicePulseOn = !voicePulseOn;
    styleVoiceButton();
  });
  reloadVoiceSettings();
  reloadToolSettings();
  updateTrayState();

  /* 1.6.0: on-screen keyboard at start-up (installer / Settings option). */
  if (Appearance::oskOnStart()) QTimer::singleShot(900, this, [this]() { ensureOsk()->popup(); });

  /* First run of 1.4: a short Bangla guide (not when started by Windows). */
  if (FeatureSettings::welcomeSeenVersion() != QLatin1String("1.6") &&
      !QCoreApplication::arguments().contains(QStringLiteral("--autostart"))) {
    QTimer::singleShot(1200, this, &TopBar::openWelcome);
  }

  /* Automatic update check: once a day (at start-up and, for PCs that stay
     on, re-evaluated every 4 hours), only when enabled in Settings. A newer
     version is announced with a tray notification. */
  QTimer::singleShot(8000, this, [this]() { backgroundUpdateCheck(); });
  /* 1.5.0: every 6 hours while running (not only once a day). */
  updateTimer_ = new QTimer(this);
  connect(updateTimer_, &QTimer::timeout, this, [this]() { backgroundUpdateCheck(); });
  updateTimer_->start(6 * 60 * 60 * 1000);
}

TopBar::~TopBar() {
  delete directVoice;  // releases the microphone and the Esc hook
  directVoice = nullptr;
#ifdef _WIN32
  WinIntegration::stopForegroundTracking();
  /* The engine is a function-local static that would otherwise be torn
     down after QApplication, deleting its candidate popup (a QWidget) too
     late and crashing on exit. Release the hook and the popup now. */
  WinInputEngine::instance().shutdown();
#endif
  if (tray) tray->hide();

  /* Dialogs */
  delete harperDialog;
  delete layoutViewer;
  delete settingsDialog;
  delete aboutDialog;

  delete gLayout;
  delete gSettings;

  delete ui;
}

void TopBar::SetupTopBar() {
  this->setWindowFlags(Qt::Tool | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint | Qt::WindowDoesNotAcceptFocus);
  this->setAttribute(Qt::WA_TranslucentBackground);
  this->setAttribute(Qt::WA_ShowWithoutActivating);

  QScreen *scr = QGuiApplication::screenAt(gSettings->getTopBarWindowPosition());
  if (!scr) scr = QGuiApplication::primaryScreen();
  applyTheme();

  const QRect geo = scr ? scr->availableGeometry() : QRect(0, 0, 1280, 720);

  if (gSettings->getTopBarWindowPosition() == QPoint(0, 0)) {
    const int width = this->frameGeometry().width();
    const int height = this->frameGeometry().height();
    this->setGeometry(geo.x() + (geo.width() / 2) - (width / 2), geo.y() + 40, width, height);
  } else {
    const QPoint pos = gSettings->getTopBarWindowPosition();
    const int x = qBound(geo.left() + 10, pos.x(), qMax(geo.left() + 10, geo.right() - this->width() - 10));
    const int y = qBound(geo.top() + 10, pos.y(), qMax(geo.top() + 10, geo.bottom() - this->height() - 10));
    move(x, y);
  }
}

/* ------------------------------------------------------------------ */
/*  Update dialog                                                     */
/* ------------------------------------------------------------------ */

void TopBar::checkForUpdate(bool silent) {
  if (WinIntegration::isPackaged()) {
    if (!silent) QDesktopServices::openUrl(QUrl(QStringLiteral("ms-windows-store://downloadsandupdates")));
    return;
  }
  MatraKiUpdater::check(this, silent);
}

void TopBar::backgroundUpdateCheck() {
  /* Microsoft Store build: the Store installs updates (policy 10.2.2). */
  if (WinIntegration::isPackaged()) return;
  if (!gSettings || !gSettings->getUpdateCheck()) return;
  if (autoUpdater_ && autoUpdater_->isBusy()) return;
  /* 1.5.0: at start-up and every 6 hours (1.4 checked once a day). */
  const QDateTime last = FeatureSettings::store().value(QStringLiteral("update/lastCheckAt")).toDateTime();
  if (last.isValid() && last.secsTo(QDateTime::currentDateTime()) < 5 * 3600 + 1800) return;
  MatraKiUpdater::fetchLatest(this, [this](bool ok, const MatraKiRelease &rel, const QString &) {
    if (!ok) return;  // try again at the next tick
    FeatureSettings::store().setValue(QStringLiteral("update/lastCheckAt"), QDateTime::currentDateTime());
    gSettings->setLastUpdateCheck(QDate::currentDate().toString(Qt::ISODate));
    if (!MatraKiUpdater::isRemoteVersionNewer(rel.version, QStringLiteral(PROJECT_VERSION))) return;
    pendingRelease_ = rel;
    auto notify = [this, rel]() {
      if (tray && QSystemTrayIcon::supportsMessages()) {
        tray->showMessage(QStringLiteral("MatraKi v%1 এসেছে").arg(rel.version),
                          QStringLiteral("নতুন আপডেট পাওয়া গেছে — এখানে ক্লিক করে এক ক্লিকে আপডেট করুন।"),
                          QSystemTrayIcon::Information, 15000);
      } else {
        openPendingUpdate();
      }
    };
    if (!FeatureSettings::autoInstallUpdates()) {
      notify();
      return;
    }
    if (!autoUpdater_) {
      autoUpdater_ = new AutoUpdater(this);
      connect(autoUpdater_, &AutoUpdater::progress, this, [this](int pct) {
        if (tray && pct >= 0)
          tray->setToolTip(QStringLiteral("MatraKi — আপডেট ডাউনলোড হচ্ছে… %1%").arg(pct));
      });
      connect(autoUpdater_, &AutoUpdater::status, this, [this](const QString &t) {
        if (tray) tray->setToolTip(QStringLiteral("MatraKi — ") + t);
      });
      connect(autoUpdater_, &AutoUpdater::installing, this, [this]() {
        Toast::show(QStringLiteral("আপডেট হচ্ছে… মাত্রা-কী কয়েক সেকেন্ডে আবার চালু হবে"), false, 4000);
      });
      connect(autoUpdater_, &AutoUpdater::failed, this, [this](const QString &) {
        updateTrayState();
        /* Fall back to the one-click notification. */
        if (tray && QSystemTrayIcon::supportsMessages() && pendingRelease_.isValid()) {
          tray->showMessage(QStringLiteral("MatraKi v%1 এসেছে").arg(pendingRelease_.version),
                            QStringLiteral("নতুন আপডেট পাওয়া গেছে — এখানে ক্লিক করে এক ক্লিকে আপডেট করুন।"),
                            QSystemTrayIcon::Information, 15000);
        }
      });
    }
    if (!autoUpdater_->start(rel)) notify();
  });
}

void TopBar::openPendingUpdate() {
  if (!pendingRelease_.isValid()) {
    checkForUpdate(false);
    return;
  }
  auto *dlg = new UpdateDialog(this);
  dlg->setAttribute(Qt::WA_DeleteOnClose);
  dlg->showRelease(pendingRelease_);
  showDialog(dlg);
}

/* ------------------------------------------------------------------ */
/*  Theme                                                             */
/* ------------------------------------------------------------------ */

void TopBar::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();

  updateBarScale();
  const qreal k = barScale_;
  const qreal dpr = barDpr_;

  /* 1.6.0 custom look: own toolbar background (Settings › চেহারা). */
  const Appearance::Style look = Appearance::load();
  QString barStyle = ThemeManager::instance().topBarStyle(k);
  QColor customIcon;
  if (!look.background.isEmpty() && QColor(look.background).isValid()) {
    const QColor bg(look.background);
    const bool darkBg = bg.lightness() < 128;
    customIcon = darkBg ? QColor(QStringLiteral("#E6EDF3")) : QColor(QStringLiteral("#3B3B3B"));
    barStyle += QStringLiteral("#centralwidget { background-color:%1; border:1px solid %2; }"
                               "#buttonSetLayout { color:%3; background-color:transparent; border:1px solid %2; }")
                    .arg(bg.name(), darkBg ? QStringLiteral("#30363D") : QStringLiteral("#D6D9DE"),
                         darkBg ? QStringLiteral("#E6EDF3") : QStringLiteral("#1A1A1A"));
  }
  this->setStyleSheet(barStyle);

  /* Brand mark on the leading button. Icons are rendered at exactly the
     logical size of their button's iconSize (no implicit rescaling) and in
     device pixels, so they are complete and sharp at any scale. */
  ui->buttonIcon->setIcon(QIcon(MatraKiLogo::render(17 * k, p.brand, p.danger, QColor(), 0, dpr)));

  /* Toolbar icons. */
  const QColor iconColor = customIcon.isValid() ? customIcon : QColor(p.icon);
  ui->buttonSettings->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Settings, iconColor, 18 * k, dpr)));
  ui->buttonViewLayout->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::KeyboardShow, iconColor, 18 * k, dpr)));
  ui->buttonSetLayout->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::ChevronDown, p.textMuted, 10 * k, dpr)));
  ui->buttonShutdown->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, iconColor, 14 * k, dpr)));
  ui->buttonSettings->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Settings, iconColor, 16 * k, dpr)));
  if (btnPause)
    btnPause->setIcon(QIcon(MatraKiIcons::pixmap(paused_ ? MatraKiIcons::Play : MatraKiIcons::Pause,
                                                 paused_ ? QColor(p.danger) : iconColor, 16 * k, dpr)));
  if (btnClip) btnClip->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Clipboard, iconColor, 16 * k, dpr)));
  if (btnOsk) btnOsk->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::KeyboardShow, iconColor, 16 * k, dpr)));
  if (btnNotes) btnNotes->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Notes, iconColor, 16 * k, dpr)));

  applyMetrics();
  styleVoiceButton();

  /* Hairlines between the toolbar groups. */

  if (layoutMenu) {
    layoutMenu->setStyleSheet(ThemeManager::instance().popupMenuStyle());
    /* Re-tint the layout icons after a Light/Dark switch. */
    if (lastDark_ != int(p.dark)) {
      if (lastDark_ >= 0) RefreshLayouts();
      lastDark_ = int(p.dark);
    }
  }
  if (iconMenu) {
    iconMenu->setStyleSheet(ThemeManager::instance().iconMenuStyle());
  }
  if (harperToggle) {
    harperToggle->setOnColor(p.accent);
    harperToggle->setOffColor(p.dark ? p.border : p.keyBorder);
    harperToggle->setFocusColor(p.accent);
  }

  refreshMenuIcons();
}

/* ------------------------------------------------------------------ */
/*  Compact, DPI-independent toolbar metrics                           */
/* ------------------------------------------------------------------ */

void TopBar::updateBarScale() {
  QScreen *scr = nullptr;
  if (windowHandle()) scr = windowHandle()->screen();
  if (!scr) scr = QGuiApplication::screenAt(geometry().center());
  if (!scr) scr = QGuiApplication::primaryScreen();
  const qreal dpr = scr ? scr->devicePixelRatio() : 1.0;
  barDpr_ = dpr > 1.0 ? dpr : 1.0;
  /* Qt already scales every logical pixel by the Windows factor. The bar's
     metrics were designed in physical pixels, so they are divided by the
     same factor: the floating bar now has the same compact physical size
     at 100, 125, 150, 175 and 200 % (v1.3.0 grew 1.5–2x). */
  barScale_ = 1.0 / barDpr_;
}

void TopBar::applyMetrics() {
  /* 1.6.0 compact bar (26 px high at 100 %): mic · language pill ·
     [layout · pause · clipboard · on-screen keyboard · notepad · settings ·
     close, revealed on hover] · menu. Metrics are physical-pixel designs
     divided by the display scale, so the bar keeps its small size at
     100–200 % (see updateBarScale). */
  const qreal k = barScale_;
  auto S = [k](int v) { return qMax(1, qRound(v * k)); };
  auto fix = [&](QWidget *w, int width, int height) {
    if (w) w->setFixedSize(S(width), S(height));
  };
  const int btnW = 26, btnH = 20, iconPx = 16;

  if (QBoxLayout *root = qobject_cast<QBoxLayout *>(centralWidget()->layout())) {
    root->setContentsMargins(S(4), S(3), S(4), S(3));
    root->setSpacing(S(3));
  }
  if (toolsBox && toolsBox->layout()) {
    toolsBox->layout()->setContentsMargins(S(2), 0, S(2), 0);
    toolsBox->layout()->setSpacing(S(2));
  }
  const bool brand = gSettings && gSettings->getShowBrandText();
  ui->lblBrand->setVisible(brand);
  ui->lblBrandSub->setVisible(false);
  if (ui->brandTextLayout) ui->brandTextLayout->setContentsMargins(S(2), 0, S(2), 0);
  ui->lblBrand->setMinimumWidth(0);
  ui->lblBrandSub->setMinimumWidth(0);

  fix(ui->buttonIcon, 24, btnH);
  ui->buttonIcon->setIconSize(QSize(S(17), S(17)));

  ui->separator1->setVisible(false);
  ui->separator2->setVisible(false);
  ui->buttonViewLayout->setVisible(false);

  QPushButton *buttons[] = {ui->buttonVoice, ui->buttonSettings, ui->buttonShutdown, btnPause, btnClip, btnOsk, btnNotes};
  for (QPushButton *b : buttons) {
    if (!b) continue;
    fix(b, btnW, btnH);
    b->setIconSize(QSize(S(iconPx), S(iconPx)));
  }
  ui->buttonShutdown->setIconSize(QSize(S(14), S(14)));

  /* Layout chip (inside the hover tools): current layout name + chevron. */
  QFont chipFont = ui->buttonSetLayout->font();
  chipFont.setPixelSize(S(11));
  chipFont.setWeight(QFont::Normal);
  ui->buttonSetLayout->setFont(chipFont);
  ui->buttonSetLayout->setLayoutDirection(Qt::RightToLeft);  // chevron on the right
  ui->buttonSetLayout->setIconSize(QSize(S(9), S(9)));
  const QFontMetrics fm(chipFont);
  QString name = gSettings ? gSettings->getLayoutName() : QString();
  if (name.isEmpty()) name = QStringLiteral("Avro Phonetic");
  const QString shown = fm.elidedText(name, Qt::ElideRight, S(92));
  ui->buttonSetLayout->setText(shown);
  ui->buttonSetLayout->setToolTip(QStringLiteral("কীবোর্ড লেআউট: %1").arg(name));
  const int chipW = fm.horizontalAdvance(shown) + S(8) + S(24);
  ui->buttonSetLayout->setFixedSize(chipW, S(btnH));

  /* Language pill «বাংলা / English». */
  int modeW = 0;
  if (buttonMode && !buttonMode->isHidden()) {
    buttonMode->setFixedSize(S(64), S(btnH));
    modeW = S(64) + S(2);
    updateModeUi(modeBangla_);
  }

  /* Widths: the collapsed part and the hover tools. */
  int toolsW = S(2) * 2 + chipW;
  for (QPushButton *b : {btnPause, btnClip, btnOsk, btnNotes, ui->buttonSettings, ui->buttonShutdown}) {
    if (b) toolsW += S(2) + S(btnW);
  }
  toolsW_ = toolsW;
  int w = S(4) + S(btnW) + S(3) + modeW + S(1) + S(24) + S(4);
  if (brand) w += QFontMetrics(ui->lblBrand->font()).horizontalAdvance(QStringLiteral("MatraKi")) + S(8) + S(2);
  collapsedW_ = w;
  setExpandProgress(compactMode_ ? expand_ : 1.0);
}

void TopBar::setupCompactBar() {
  compactMode_ = Appearance::topBarMode() == QLatin1String("compact");
  auto *root = qobject_cast<QBoxLayout *>(ui->centralwidget->layout());
  if (!root) return;
  auto makeBtn = [this](const QString &name, const QString &tip) {
    auto *b = new QPushButton(ui->centralwidget);
    b->setObjectName(name);
    b->setCursor(Qt::PointingHandCursor);
    b->setFocusPolicy(Qt::NoFocus);
    b->setToolTip(tip);
    b->setFlat(true);
    return b;
  };
  btnPause = makeBtn(QStringLiteral("buttonPause"), QStringLiteral("মাত্রা-কী সাময়িক বন্ধ / চালু (সব কী সরাসরি যাবে)"));
  btnClip = makeBtn(QStringLiteral("buttonClip"), QStringLiteral("ক্লিপবোর্ড ইতিহাস"));
  btnOsk = makeBtn(QStringLiteral("buttonOsk"), QStringLiteral("অন-স্ক্রিন কীবোর্ড"));
  btnNotes = makeBtn(QStringLiteral("buttonNotes"), QStringLiteral("ভয়েস নোটপ্যাড"));
  connect(btnPause, &QPushButton::clicked, this, &TopBar::togglePause);
  connect(btnClip, &QPushButton::clicked, this, [this]() { QTimer::singleShot(60, this, &TopBar::openClipboardHistory); });
  connect(btnOsk, &QPushButton::clicked, this, &TopBar::toggleOnScreenKeyboard);
  connect(btnNotes, &QPushButton::clicked, this, &TopBar::openVoiceTyping);

  toolsBox = new QWidget(ui->centralwidget);
  toolsBox->setObjectName(QStringLiteral("toolsBox"));
  auto *tl = new QHBoxLayout(toolsBox);
  tl->setContentsMargins(0, 0, 0, 0);
  tl->setSpacing(2);
  tl->setSizeConstraint(QLayout::SetNoConstraint);

  /* New order of the bar. */
  QList<QWidget *> keepHidden = {ui->separator1, ui->separator2, ui->buttonViewLayout};
  for (QWidget *w : {static_cast<QWidget *>(ui->buttonIcon), static_cast<QWidget *>(ui->buttonSetLayout), static_cast<QWidget *>(ui->buttonViewLayout),
                     static_cast<QWidget *>(ui->buttonVoice), static_cast<QWidget *>(ui->buttonSettings), static_cast<QWidget *>(ui->separator1),
                     static_cast<QWidget *>(ui->separator2), static_cast<QWidget *>(ui->buttonShutdown), static_cast<QWidget *>(buttonMode)}) {
    if (w) root->removeWidget(w);
  }
  root->removeItem(ui->brandTextLayout);
  for (QWidget *w : keepHidden) w->setVisible(false);
  root->addWidget(ui->buttonVoice);
  if (buttonMode) root->addWidget(buttonMode);
  tl->addWidget(ui->buttonSetLayout);
  tl->addWidget(btnPause);
  tl->addWidget(btnClip);
  tl->addWidget(btnOsk);
  tl->addWidget(btnNotes);
  tl->addWidget(ui->buttonSettings);
  tl->addWidget(ui->buttonShutdown);
  tl->addStretch(1);
  root->addWidget(toolsBox);
  root->addWidget(ui->buttonIcon);
  root->addLayout(ui->brandTextLayout);
  ui->buttonIcon->setToolTip(QStringLiteral("মেনু — টেনে টুলবার সরান"));
  /* The pill's right-click opens the layout list. */
  if (buttonMode) {
    buttonMode->setContextMenuPolicy(Qt::CustomContextMenu);
    connect(buttonMode, &QWidget::customContextMenuRequested, this, [this]() { on_buttonSetLayout_clicked(); });
  }

  expandAnim_ = new QVariantAnimation(this);
  expandAnim_->setDuration(180);
  expandAnim_->setEasingCurve(QEasingCurve::OutCubic);
  connect(expandAnim_, &QVariantAnimation::valueChanged, this, [this](const QVariant &v) { setExpandProgress(v.toReal()); });
  collapseTimer_ = new QTimer(this);
  collapseTimer_->setSingleShot(true);
  collapseTimer_->setInterval(1000);
  connect(collapseTimer_, &QTimer::timeout, this, &TopBar::maybeCollapse);
}

void TopBar::setExpandProgress(qreal p) {
  if (!compactMode_) p = 1.0;
  expand_ = qBound<qreal>(0.0, p, 1.0);
  const int toolsNow = qRound(toolsW_ * expand_);
  if (toolsBox) {
    toolsBox->setFixedWidth(toolsNow);
    toolsBox->setVisible(toolsNow > 0);
  }
  const int spacing = (toolsBox && toolsNow > 0) ? qMax(1, qRound(3 * barScale_)) : 0;
  const QSize want(collapsedW_ + toolsNow + spacing, qMax(1, qRound(26 * barScale_)));
  if (size() != want || minimumSize() != want || maximumSize() != want) setFixedSize(want);
}

void TopBar::animateExpand(bool open) {
  if (!compactMode_ || !expandAnim_) return;
  const qreal target = open ? 1.0 : 0.0;
  if (qFuzzyCompare(expand_ + 1.0, target + 1.0) && expandAnim_->state() != QAbstractAnimation::Running) return;
  expandAnim_->stop();
  expandAnim_->setStartValue(expand_);
  expandAnim_->setEndValue(target);
  expandAnim_->setDuration(open ? 170 : 220);
  expandAnim_->start();
}

bool TopBar::menuOpen() const {
  return (layoutMenu && layoutMenu->isVisible()) || (iconMenu && iconMenu->isVisible());
}

void TopBar::maybeCollapse() {
  if (!compactMode_) return;
  if (menuOpen() || canMoveTopbar || geometry().contains(QCursor::pos())) {
    collapseTimer_->start();
    return;
  }
  animateExpand(false);
}

void TopBar::enterEvent(QEvent *event) {
  QMainWindow::enterEvent(event);
  if (collapseTimer_) collapseTimer_->stop();
  animateExpand(true);
}

void TopBar::leaveEvent(QEvent *event) {
  QMainWindow::leaveEvent(event);
  if (collapseTimer_ && compactMode_) collapseTimer_->start();
}

void TopBar::reloadTopBarMode() {
  compactMode_ = Appearance::topBarMode() == QLatin1String("compact");
  if (compactMode_) {
    expand_ = geometry().contains(QCursor::pos()) ? 1.0 : 0.0;
  }
  applyMetrics();
}

void TopBar::showEvent(QShowEvent *event) {
  QMainWindow::showEvent(event);
  if (!screenHooked_ && windowHandle()) {
    screenHooked_ = true;
    /* Moving the bar to a monitor with another scale factor re-applies
       the compact metrics for that monitor. */
    connect(windowHandle(), &QWindow::screenChanged, this, [this](QScreen *) { applyTheme(); });
  }
  const qreal before = barDpr_;
  updateBarScale();
  if (!qFuzzyCompare(before, barDpr_)) applyTheme();
}

void TopBar::refreshMenuIcons() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  Q_UNUSED(p);
  /* The menu rows paint their own icons, so only the toggle needs a
     re-tint when the theme flips. */
}

/* ------------------------------------------------------------------ */
/*  Popup menus                                                       */
/* ------------------------------------------------------------------ */

void TopBar::SetupPopupMenus() {
  const MatraKiPalette p = ThemeManager::instance().palette();

  /* ---- Layout picker ---- */
  layoutMenu = new MatraKiMenu(QStringLiteral("কীবোর্ড লেআউট নির্বাচন করুন"), this);
  layoutMenu->setRowWidth(236);
  layoutMenu->setStyleSheet(ThemeManager::instance().popupMenuStyle());

  /* ---- Logo menu ---- */
  iconMenu = new MatraKiMenu(QStringLiteral("মাত্রা-কী"), this);
  iconMenu->setRowWidth(288);
  iconMenu->setStyleSheet(ThemeManager::instance().iconMenuStyle());

  iconMenuLayout = iconMenu->addRow(
      QStringLiteral("বর্তমান কীবোর্ড লেআউট সম্পর্কে"),
      MatraKiIcons::pixmap(MatraKiIcons::Keyboard, p.icon, 16));
  connect(iconMenuLayout, &QAction::triggered, this, &TopBar::iconMenuLayout_clicked);

  QAction *iconMenuChart = iconMenu->addRow(
      QStringLiteral("লেআউট চার্ট দেখুন"),
      MatraKiIcons::pixmap(MatraKiIcons::KeyboardShow, p.icon, 16));
  connect(iconMenuChart, &QAction::triggered, this, &TopBar::on_buttonViewLayout_clicked);

  iconMenuAbout = iconMenu->addRow(
      QStringLiteral("মাত্রা-কী সম্পর্কে"),
      MatraKiIcons::pixmap(MatraKiIcons::Info, p.icon, 16));
  connect(iconMenuAbout, &QAction::triggered, this, &TopBar::iconMenuAbout_clicked);

  iconMenu->addSeparatorRow();

  iconMenuWebsite = iconMenu->addRow(
      QStringLiteral("অফিসিয়াল ওয়েবসাইট"),
      MatraKiIcons::pixmap(MatraKiIcons::World, p.icon, 16),
      QStringLiteral("লাইভ কীবোর্ড"));
  connect(iconMenuWebsite, &QAction::triggered, this, [=]() {
    QDesktopServices::openUrl(QUrl(WEBSITE_URL));
  });

  iconMenuHarper = iconMenu->addToggleRow(
      QStringLiteral("হার্পার ব্যাকরণ ও বানান যাচাই"),
      MatraKiIcons::pixmap(MatraKiIcons::SpellCheck, p.icon, 16), harperToggle);
  connect(harperToggle, &MatraKiToggle::toggled, this, [this](bool on) {
    harperDialog->setHarperEnabled(on);
  });

  QAction *iconMenuBijoy = iconMenu->addRow(
      QStringLiteral("বিজয় ↔ ইউনিকোড কনভার্টার"),
      MatraKiIcons::pixmap(MatraKiIcons::Keyboard, p.accent, 16));
  connect(iconMenuBijoy, &QAction::triggered, this, [this]() {
    if (!bijoyDialog) {
      bijoyDialog = new BijoyConverterDialog(this);
    }
    bijoyDialog->show();
    bijoyDialog->raise();
    bijoyDialog->activateWindow();
  });

  QAction *iconMenuVoice = iconMenu->addRow(
      QStringLiteral("ভয়েস টাইপিং"),
      MatraKiIcons::pixmap(MatraKiIcons::Mic, p.accent, 16),
      QStringLiteral("কার্সরে লিখুন"));
  connect(iconMenuVoice, &QAction::triggered, this, [this]() {
    QTimer::singleShot(120, this, &TopBar::toggleVoice);
  });
  QAction *iconMenuNotepad = iconMenu->addRow(
      QStringLiteral("ভয়েস নোটপ্যাড"),
      MatraKiIcons::pixmap(MatraKiIcons::Template, p.icon, 16),
      QStringLiteral("লম্বা লেখা"));
  connect(iconMenuNotepad, &QAction::triggered, this, &TopBar::openVoiceTyping);

  iconMenuClipboard = iconMenu->addRow(
      QStringLiteral("ক্লিপবোর্ড ইতিহাস"),
      MatraKiIcons::pixmap(MatraKiIcons::Clock, p.accent, 16),
      FeatureSettings::hotkey(FeatureSettings::Tool::Clipboard));
  connect(iconMenuClipboard, &QAction::triggered, this, [this]() {
    QTimer::singleShot(120, this, &TopBar::openClipboardHistory);
  });
  iconMenuSymbols = iconMenu->addRow(
      QStringLiteral("ইমোজি ও বাংলা চিহ্ন"),
      MatraKiIcons::pixmap(MatraKiIcons::Sparkles, p.accent, 16),
      FeatureSettings::hotkey(FeatureSettings::Tool::Symbols));
  connect(iconMenuSymbols, &QAction::triggered, this, [this]() {
    QTimer::singleShot(120, this, &TopBar::openSymbolPicker);
  });
  iconMenuOsk = iconMenu->addRow(
      QStringLiteral("অন-স্ক্রিন কীবোর্ড"),
      MatraKiIcons::pixmap(MatraKiIcons::KeyboardShow, p.accent, 16),
      FeatureSettings::hotkey(FeatureSettings::Tool::OnScreenKeyboard));
  connect(iconMenuOsk, &QAction::triggered, this, [this]() { QTimer::singleShot(80, this, &TopBar::toggleOnScreenKeyboard); });
  QAction *iconMenuLayoutEditor = iconMenu->addRow(
      QStringLiteral("লেআউট এডিটর"),
      MatraKiIcons::pixmap(MatraKiIcons::Grid, p.icon, 16), QStringLiteral("নিজের লেআউট"));
  connect(iconMenuLayoutEditor, &QAction::triggered, this, &TopBar::openLayoutEditor);
  QAction *iconMenuBackup = iconMenu->addRow(
      QStringLiteral("ব্যাকআপ ও রিস্টোর"),
      MatraKiIcons::pixmap(MatraKiIcons::Backup, p.icon, 16));
  connect(iconMenuBackup, &QAction::triggered, this, &TopBar::openBackup);
  QAction *iconMenuShortcuts = iconMenu->addRow(
      QStringLiteral("কীবোর্ড শর্টকাট ও গাইড"),
      MatraKiIcons::pixmap(MatraKiIcons::Info, p.icon, 16));
  connect(iconMenuShortcuts, &QAction::triggered, this, &TopBar::openShortcuts);

  iconMenuOnTray = iconMenu->addRow(
      QStringLiteral("সিস্টেম ট্রেতে লুকান"),
      MatraKiIcons::pixmap(MatraKiIcons::ChevronDown, p.icon, 16),
      QStringLiteral("Hide to tray"));
  connect(iconMenuOnTray, &QAction::triggered, this, &TopBar::iconMenuOnTray_clicked);

  iconMenu->addSeparatorRow();

  iconMenuDonate = iconMenu->addRow(
      QStringLiteral("সহায়তা ও ডোনেশন"),
      MatraKiIcons::pixmap(MatraKiIcons::Heart, p.danger, 16));
  connect(iconMenuDonate, &QAction::triggered, this, &TopBar::iconMenuDonate_clicked);

  iconMenuUpdate = iconMenu->addRow(
      QStringLiteral("আপডেট চেক করুন"),
      MatraKiIcons::pixmap(MatraKiIcons::Refresh, p.icon, 16));
  connect(iconMenuUpdate, &QAction::triggered, this, [=]() {
    checkForUpdate(false);
  });
  /* Store build: updates come from the Microsoft Store. */
  if (WinIntegration::isPackaged()) iconMenuUpdate->setVisible(false);

  RefreshLayouts();
}

void TopBar::SetupTrayIcon() {
  if (!QSystemTrayIcon::isSystemTrayAvailable()) {
    return;
  }

  /* Same multi-size MatraKi icon as the exe and the windows (main.cpp). */
  QIcon trayIcon = QApplication::windowIcon();
  if (trayIcon.isNull()) trayIcon = QIcon(QStringLiteral(":/images/MatraKi.png"));
  tray = new QSystemTrayIcon(trayIcon, this);
  tray->setToolTip(QStringLiteral("MatraKi Keyboard"));

  trayMenu = new QMenu(this);

  trayMenuRestore = trayMenu->addAction(QStringLiteral("টুলবার দেখান / লুকান"));
  connect(trayMenuRestore, &QAction::triggered, this, [this]() {
    if (isVisible()) iconMenuOnTray_clicked();
    else restoreFromTray();
  });

#ifdef _WIN32
  trayMenuBangla = trayMenu->addAction(QStringLiteral("বাংলা টাইপিং (Ctrl+Space)"));
  trayMenuBangla->setCheckable(true);
  connect(trayMenuBangla, &QAction::triggered, this, [](bool on) {
    WinInputEngine::instance().setBanglaMode(on);
  });
  /* Bangla/English first in the menu. */
  trayMenu->removeAction(trayMenuBangla);
  trayMenu->insertAction(trayMenuRestore, trayMenuBangla);
#endif

  trayMenuVoice = trayMenu->addAction(QStringLiteral("ভয়েস টাইপিং"));
  connect(trayMenuVoice, &QAction::triggered, this, [this]() {
    /* The tray menu took focus; give the user's app a moment to get it back. */
    QTimer::singleShot(150, this, &TopBar::toggleVoice);
  });
  trayMenuNotepad = trayMenu->addAction(QStringLiteral("ভয়েস নোটপ্যাড"));
  connect(trayMenuNotepad, &QAction::triggered, this, &TopBar::openVoiceTyping);

  trayMenuClipboard = trayMenu->addAction(QStringLiteral("ক্লিপবোর্ড ইতিহাস"));
  connect(trayMenuClipboard, &QAction::triggered, this, [this]() {
    QTimer::singleShot(150, this, &TopBar::openClipboardHistory);
  });
  trayMenuSymbols = trayMenu->addAction(QStringLiteral("ইমোজি ও বাংলা চিহ্ন"));
  connect(trayMenuSymbols, &QAction::triggered, this, [this]() {
    QTimer::singleShot(150, this, &TopBar::openSymbolPicker);
  });
  trayMenuOsk = trayMenu->addAction(QStringLiteral("অন-স্ক্রিন কীবোর্ড"));
  connect(trayMenuOsk, &QAction::triggered, this, [this]() { QTimer::singleShot(150, this, &TopBar::toggleOnScreenKeyboard); });
  QAction *trayShortcuts = trayMenu->addAction(QStringLiteral("কীবোর্ড শর্টকাট"));
  connect(trayShortcuts, &QAction::triggered, this, &TopBar::openShortcuts);

  QAction *traySettings = trayMenu->addAction(QStringLiteral("সেটিংস"));
  connect(traySettings, &QAction::triggered, this, &TopBar::on_buttonSettings_clicked);

#ifdef _WIN32
  trayMenuAutoStart = trayMenu->addAction(QStringLiteral("Windows চালু হলে মাত্রা-কী চালু করুন"));
  trayMenuAutoStart->setCheckable(true);
  connect(trayMenuAutoStart, &QAction::triggered, this, [this](bool on) {
    if (WinIntegration::isPackaged()) {
      /* MSIX: Windows StartupTask (may ask for confirmation). */
      WinIntegration::setStartupTaskEnabled(on, [this](int st) {
        if (trayMenuAutoStart) trayMenuAutoStart->setChecked(st == 2 || st == 4);
        if (st == 1 && tray) {
          tray->showMessage(QStringLiteral("MatraKi"),
                            QStringLiteral("Task Manager → Startup apps থেকে মাত্রা-কী চালু করুন।"),
                            QSystemTrayIcon::Information, 6000);
        }
      });
      return;
    }
    WinIntegration::setAutoStart(on);
    updateTrayState();
  });
#endif

  trayMenu->addSeparator();
  QAction *trayQuit = trayMenu->addAction(QStringLiteral("বন্ধ করুন (Quit)"));
  connect(trayQuit, &QAction::triggered, this, &TopBar::on_buttonShutdown_clicked);

  /* Refresh check marks right before the menu opens. */
  connect(trayMenu, &QMenu::aboutToShow, this, &TopBar::updateTrayState);

  tray->setContextMenu(trayMenu);
  connect(tray, &QSystemTrayIcon::messageClicked, this, &TopBar::openPendingUpdate);
  connect(tray, &QSystemTrayIcon::activated, this, [this](QSystemTrayIcon::ActivationReason reason) {
    /* 1.5.0: a left click switches Bangla/English (like Avro's tray
       icon); the toolbar is shown/hidden from the menu. */
    if (reason == QSystemTrayIcon::Trigger) {
#ifdef _WIN32
      toggleLanguage();
#else
      if (isVisible()) iconMenuOnTray_clicked();
      else restoreFromTray();
#endif
    } else if (reason == QSystemTrayIcon::MiddleClick) {
      if (isVisible()) iconMenuOnTray_clicked();
      else restoreFromTray();
    }
  });
  tray->show();
}

void TopBar::updateTrayState() {
  QString mode;
#ifdef _WIN32
  const bool bangla = WinInputEngine::instance().isBanglaMode();
  mode = bangla ? QStringLiteral("বাংলা") : QStringLiteral("English");
  if (trayMenuBangla) {
    trayMenuBangla->setChecked(bangla);
    trayMenuBangla->setText(QStringLiteral("বাংলা টাইপিং  (%1)").arg(FeatureSettings::languageToggleLabel()));
  }
  if (trayMenuAutoStart) {
    if (WinIntegration::isPackaged()) {
      WinIntegration::startupTaskState([this](int st) {
        if (trayMenuAutoStart) {
          trayMenuAutoStart->setChecked(st == 2 || st == 4);
          trayMenuAutoStart->setEnabled(st == 0 || st == 1 || st == 2);
        }
      });
    } else {
      trayMenuAutoStart->setChecked(WinIntegration::isAutoStartEnabled());
    }
  }
  const auto withKey = [](const QString &label, FeatureSettings::Tool t) {
    const QString k = FeatureSettings::hotkey(t);
    return k.isEmpty() ? label : QStringLiteral("%1  (%2)").arg(label, k);
  };
  if (trayMenuClipboard) trayMenuClipboard->setText(withKey(QStringLiteral("ক্লিপবোর্ড ইতিহাস"), FeatureSettings::Tool::Clipboard));
  if (trayMenuSymbols) trayMenuSymbols->setText(withKey(QStringLiteral("ইমোজি ও বাংলা চিহ্ন"), FeatureSettings::Tool::Symbols));
  if (trayMenuOsk) trayMenuOsk->setText(withKey(QStringLiteral("অন-স্ক্রিন কীবোর্ড"), FeatureSettings::Tool::OnScreenKeyboard));
#endif
  const bool direct = directVoice && directVoice->isActive();
  const bool listening = direct || (voiceDialog && voiceDialog->isRecording());
  if (trayMenuVoice) {
    QString label = direct ? QStringLiteral("ভয়েস টাইপিং থামান") : QStringLiteral("ভয়েস টাইপিং");
#ifdef _WIN32
    label += QStringLiteral("  (%1)").arg(VoiceSettings::hotkey());
#endif
    trayMenuVoice->setText(label);
  }
  if (tray) {
    QString tip = QStringLiteral("MatraKi Keyboard v%1").arg(QStringLiteral(PROJECT_VERSION));
    if (!mode.isEmpty()) tip += QStringLiteral("\n") + mode + QStringLiteral(" — ক্লিক বা %1: বদলান").arg(FeatureSettings::languageToggleLabel());
    if (listening) tip += QStringLiteral("\n● ভয়েস টাইপিং চলছে");
    tray->setToolTip(tip);
  }
}

void TopBar::showDialog(QWidget *dialog) {
  if (!dialog) return;
  dialog->show();
  dialog->raise();
  dialog->activateWindow();
}

LayoutViewer *TopBar::ensureLayoutViewer() {
  if (!layoutViewer) {
    layoutViewer = new LayoutViewer(Q_NULLPTR);
  }
  return layoutViewer;
}

VoiceTypingDialog *TopBar::ensureVoiceDialog() {
  if (!voiceDialog) {
    voiceDialog = new VoiceTypingDialog(this);
    connect(voiceDialog, &VoiceTypingDialog::recordingChanged, this, [this](bool) { updateTrayState(); });
  }
  return voiceDialog;
}

void TopBar::openVoiceTyping() {
  if (!ensureVoiceConsent(nullptr)) return;
  VoiceTypingDialog *dlg = ensureVoiceDialog();
  /* The toolbar never takes focus, so the foreground window is still the
     app the user was typing in. */
  dlg->setTargetWindow(WinIntegration::lastExternalWindow());
  showDialog(dlg);
}

void TopBar::toggleVoice() {
  if (VoiceSettings::directMode()) {
    if (voiceDialog && voiceDialog->isRecording()) voiceDialog->stopRecording();
    /* Starting (not stopping) needs the one-time consent: audio goes to
       Google's speech service. */
    if (!directVoice->isActive() && !ensureVoiceConsent(nullptr)) return;
    directVoice->toggle();
  } else {
    openVoiceTyping();
  }
}

void TopBar::reloadVoiceSettings() {
#ifdef _WIN32
  if (voiceHotkey) {
    unsigned int mods = 0, vk = 0;
    if (!VoiceSettings::parseHotkey(VoiceSettings::hotkey(), &mods, &vk)) {
      mods = GlobalHotkey::Control | GlobalHotkey::Shift;
      vk = 0x20;
    }
    if (!voiceHotkey->registerHotkey(mods, vk)) {
      qWarning("MatraKi: the voice typing shortcut is already used by another application");
    }
  }
#endif
  const QString tip = QStringLiteral("ভয়েস টাইপিং — কার্সরের জায়গায় বলে লিখুন");
#ifdef _WIN32
  ui->buttonVoice->setToolTip(tip + QStringLiteral(" (%1)").arg(VoiceSettings::hotkey()));
#else
  ui->buttonVoice->setToolTip(tip);
#endif
  updateTrayState();
}

void TopBar::setVoiceActive(bool active) {
  if (active) {
    voicePulseOn = true;
    voicePulse->start();
  } else {
    voicePulse->stop();
    voicePulseOn = false;
  }
  styleVoiceButton();
}

void TopBar::styleVoiceButton() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  const bool active = directVoice && directVoice->isActive();
  const qreal k = barScale_;
  if (!active) {
    ui->buttonVoice->setStyleSheet(QString());
    ui->buttonVoice->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Mic, p.icon, 16 * k, barDpr_)));
    return;
  }
  QColor bg(p.danger);
  bg.setAlpha(voicePulseOn ? 46 : 22);
  ui->buttonVoice->setStyleSheet(
      QStringLiteral("QPushButton#buttonVoice { background-color: rgba(%1,%2,%3,%4); border-radius: %5px; }")
          .arg(bg.red()).arg(bg.green()).arg(bg.blue()).arg(bg.alpha())
          .arg(qMax(1, qRound(6 * k))));
  ui->buttonVoice->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Mic, p.danger, 16 * k, barDpr_)));
}

void TopBar::toggleVoiceTypingHotkey() {
  if (VoiceSettings::directMode()) {
    toggleVoice();
    return;
  }
  if (!(voiceDialog && voiceDialog->isRecording()) && !ensureVoiceConsent(nullptr)) return;
  VoiceTypingDialog *dlg = ensureVoiceDialog();
  quintptr target = WinIntegration::foregroundWindow();
  if (!target || WinIntegration::isOwnWindow(target)) target = WinIntegration::lastExternalWindow();
  dlg->toggleHotkeySession(target);
}

/* ------------------------------------------------------------------ */
/*  1.4.0 tools                                                        */
/* ------------------------------------------------------------------ */

void TopBar::reloadToolSettings() {
  MatraKi::UserDictionary::instance().setLearningEnabled(FeatureSettings::learnWords());
  ClipboardHistory::instance().setEnabled(FeatureSettings::clipboardHistory());
#ifdef _WIN32
  {
    QList<QPair<unsigned int, unsigned int>> keys;
    if (FeatureSettings::languageToggleCtrlSpace()) keys.append(qMakePair(0x0002u, 0x20u));  // Ctrl+Space
    if (FeatureSettings::languageToggleF12()) keys.append(qMakePair(0x0000u, 0x7Bu));        // F12
    WinInputEngine::instance().setToggleHotkeys(keys);
    WinInputEngine::instance().setPredictionsEnabled(FeatureSettings::nextWordSuggestions());
    WinInputEngine::instance().setCandidatesVertical(FeatureSettings::candidatesVertical());
  }
  if (buttonMode) updateModeUi(WinInputEngine::instance().isBanglaMode());
  if (toolHotkeys.isEmpty()) {
    for (int i = 0; i < int(FeatureSettings::Tool::Count); ++i) {
      auto *hk = new GlobalHotkey(this);
      connect(hk, &GlobalHotkey::activated, this, [this, i]() {
        switch (FeatureSettings::Tool(i)) {
          case FeatureSettings::Tool::Clipboard: openClipboardHistory(); break;
          case FeatureSettings::Tool::Symbols: openSymbolPicker(); break;
          case FeatureSettings::Tool::ConvertBijoy: convertSelection(SelectionConverter::BijoyUnicode); break;
          case FeatureSettings::Tool::ConvertBanglish: convertSelection(SelectionConverter::BanglishBangla); break;
          case FeatureSettings::Tool::Shortcuts: openShortcuts(); break;
          case FeatureSettings::Tool::OnScreenKeyboard: toggleOnScreenKeyboard(); break;
          case FeatureSettings::Tool::AiRewrite: rewriteSelection(); break;
          default: break;
        }
      });
      toolHotkeys << hk;
    }
  }
  QStringList failed;
  for (int i = 0; i < toolHotkeys.size(); ++i) {
    const QString key = FeatureSettings::hotkey(FeatureSettings::Tool(i));
    unsigned int mods = 0, vk = 0;
    if (key.isEmpty() || !VoiceSettings::parseHotkey(key, &mods, &vk) ||
        key == FeatureSettings::normalizeHotkey(VoiceSettings::hotkey())) {
      toolHotkeys[i]->unregisterHotkey();
      continue;
    }
    if (!toolHotkeys[i]->registerHotkey(mods, vk)) failed << key;
  }
  if (!failed.isEmpty() && tray) {
    tray->showMessage(QStringLiteral("MatraKi"),
                      QStringLiteral("এই শর্টকাট অন্য প্রোগ্রাম নিয়ে রেখেছে: %1 — সেটিংসে বদলে নিন।")
                          .arg(failed.join(QStringLiteral(", "))),
                      QSystemTrayIcon::Warning, 8000);
  }
#endif
  /* The logo menu shows each tool's shortcut as its hint. */
  auto setMeta = [](QAction *a, FeatureSettings::Tool t) {
    if (auto *wa = qobject_cast<QWidgetAction *>(a)) {
      if (auto *row = qobject_cast<MatraKiMenuRow *>(wa->defaultWidget())) row->setMeta(FeatureSettings::hotkey(t));
    }
  };
  setMeta(iconMenuClipboard, FeatureSettings::Tool::Clipboard);
  setMeta(iconMenuSymbols, FeatureSettings::Tool::Symbols);
  setMeta(iconMenuOsk, FeatureSettings::Tool::OnScreenKeyboard);
  if (btnOsk) {
    const QString k = FeatureSettings::hotkey(FeatureSettings::Tool::OnScreenKeyboard);
    btnOsk->setToolTip(k.isEmpty() ? QStringLiteral("অন-স্ক্রিন কীবোর্ড") : QStringLiteral("অন-স্ক্রিন কীবোর্ড (%1)").arg(k));
  }
  if (btnClip) {
    const QString k = FeatureSettings::hotkey(FeatureSettings::Tool::Clipboard);
    btnClip->setToolTip(k.isEmpty() ? QStringLiteral("ক্লিপবোর্ড ইতিহাস") : QStringLiteral("ক্লিপবোর্ড ইতিহাস (%1)").arg(k));
  }
  MatraKi::RecentSentences::instance().setEnabled(OnlineSettings::recentSentences());
  updateTrayState();
}

/* ------------------------------------------------------------------ */
/*  1.6.0 tools                                                        */
/* ------------------------------------------------------------------ */

OnScreenKeyboard *TopBar::ensureOsk() {
  if (!osk_) {
    osk_ = new OnScreenKeyboard(nullptr);
    connect(osk_, &OnScreenKeyboard::languageClicked, this, &TopBar::toggleLanguage);
    /* 1.6.1: a layout picked on the OSK becomes the typing layout too. */
    connect(osk_, &OnScreenKeyboard::layoutRequested, this, [this](const QString &id) {
      if (id == QLatin1String("english")) {
        if (modeBangla_) toggleLanguage();
        return;
      }
      const QString name = OnScreenKeyboard::layoutNameFor(id);
      if (name.isEmpty() || !gLayout) return;
      if (!gLayout->searchLayouts().contains(name)) return;
      selectLayout(name);
      RefreshLayouts();
      if (layoutViewer) layoutViewer->refreshLayoutViewer();
      if (!modeBangla_) toggleLanguage();
#ifdef _WIN32
      WinInputEngine::instance().setBanglaMode(true);
#endif
    });
    connect(osk_, &OnScreenKeyboard::keyClicked, this, [](unsigned int vk, bool shift, const QString &text) {
#ifdef _WIN32
      WinInputEngine::instance().injectKey(vk, shift, text);
#else
      Q_UNUSED(vk);
      Q_UNUSED(shift);
      Q_UNUSED(text);
#endif
    });
    connect(osk_, &OnScreenKeyboard::visibilityChanged, this, [this](bool on) {
#ifdef _WIN32
      WinInputEngine::instance().setKeyEcho(on);
      WinInputEngine::instance().setOverlayWindow(on ? osk_ : nullptr);
#endif
      if (btnOsk) btnOsk->setProperty("active", on);
      if (iconMenuOsk) iconMenuOsk->setChecked(on);
    });
#ifdef _WIN32
    connect(&WinInputEngine::instance(), &WinInputEngine::physicalKey, osk_, &OnScreenKeyboard::physicalKey);
#endif
    osk_->setBanglaMode(modeBangla_);
    updateOskLayout();
  }
  return osk_;
}

void TopBar::updateOskLayout() {
  if (!osk_) return;
  QJsonObject root;
  QFile f(gSettings ? gSettings->getLayoutPath() : QString());
  if (f.open(QIODevice::ReadOnly) && f.size() < 4 * 1024 * 1024) root = QJsonDocument::fromJson(f.readAll()).object();
  osk_->setActiveLayout(gSettings ? gSettings->getLayoutPath() : QString(), gSettings ? gSettings->getLayoutName() : QString(), root);
}

void TopBar::toggleOnScreenKeyboard() {
  OnScreenKeyboard *k = ensureOsk();
  if (k->isVisible()) k->hide();
  else k->popup();
}

void TopBar::togglePause() {
  paused_ = !paused_;
#ifdef _WIN32
  WinInputEngine::instance().setPaused(paused_);
#endif
  applyTheme();
  updateModeUi(modeBangla_);
  Toast::show(paused_ ? QStringLiteral("মাত্রা-কী বিরতিতে — কীবোর্ড সাধারণভাবে চলবে") : QStringLiteral("✓ মাত্রা-কী আবার চালু"));
}

void TopBar::openSpeechMap() {
  auto *d = new SpeechMapDialog(nullptr);
  d->setAttribute(Qt::WA_DeleteOnClose);
  showDialog(d);
}

void TopBar::openOnlineSuggest() {
  auto *d = new OnlineSuggestDialog(nullptr);
  d->setAttribute(Qt::WA_DeleteOnClose);
  showDialog(d);
}

void TopBar::openAppearance() {
  auto *d = new AppearanceDialog(nullptr);
  d->setAttribute(Qt::WA_DeleteOnClose);
  connect(d, &AppearanceDialog::changed, this, [this]() {
    updateModeUi(modeBangla_);
    if (osk_) osk_->setThemeId(QString());
  });
  showDialog(d);
}

void TopBar::openBackup() {
  auto *d = new BackupDialog(nullptr);
  d->setAttribute(Qt::WA_DeleteOnClose);
  connect(d, &BackupDialog::restored, this, [this]() {
    reloadToolSettings();
    reloadVoiceSettings();
    CandidatePopup::appearanceChanged();
    RefreshLayouts();
    reloadTopBarMode();
  });
  showDialog(d);
}

void TopBar::openLayoutEditor() {
  auto *d = new LayoutEditorDialog(nullptr);
  d->setAttribute(Qt::WA_DeleteOnClose);
  if (gSettings && !gSettings->getLayoutPath().contains(QStringLiteral("avrophonetic"), Qt::CaseInsensitive)) {
    QFile f(gSettings->getLayoutPath());
    if (f.exists()) d->loadFrom(gSettings->getLayoutPath());
  }
  connect(d, &LayoutEditorDialog::layoutSaved, this, [this](const QString &) { RefreshLayouts(); });
  showDialog(d);
}

void TopBar::openRecentSentences() {
  auto *d = new RecentSentencesDialog(nullptr);
  d->setAttribute(Qt::WA_DeleteOnClose);
  showDialog(d);
}

void TopBar::rewriteSelection() {
  if (!OnlineSettings::geminiEnabled() || OnlineSettings::geminiKey().isEmpty()) {
    Toast::show(QStringLiteral("Gemini বন্ধ — সেটিংস › অনলাইন সাজেশনে চালু করুন"), true, 3500);
    return;
  }
  if (selectionConverter) selectionConverter->start(SelectionConverter::AiRewrite);
}

void TopBar::openClipboardHistory() {
  if (!FeatureSettings::clipboardHistory()) {
    Toast::show(QStringLiteral("ক্লিপবোর্ড ইতিহাস বন্ধ আছে — সেটিংসে চালু করুন"), true);
    return;
  }
  if (!clipPanel) clipPanel = new ClipboardPanel(nullptr);
  if (clipPanel->isVisible()) {
    clipPanel->hide();
    return;
  }
  clipPanel->popup();
}

void TopBar::openSymbolPicker() {
  if (!symbolPicker) symbolPicker = new SymbolPicker(nullptr);
  if (symbolPicker->isVisible()) {
    symbolPicker->hide();
    return;
  }
  symbolPicker->popup();
}

void TopBar::openShortcuts() {
  if (!shortcutsDialog) shortcutsDialog = new ShortcutsDialog(nullptr);
  showDialog(shortcutsDialog);
}

void TopBar::openWelcome() {
  FeatureSettings::setWelcomeSeenVersion(QStringLiteral("1.6"));
  auto *dlg = new WelcomeDialog(nullptr);
  dlg->setAttribute(Qt::WA_DeleteOnClose);
  connect(dlg, &WelcomeDialog::showShortcutsRequested, this, &TopBar::openShortcuts);
  connect(dlg, &WelcomeDialog::openSettingsRequested, this, &TopBar::on_buttonSettings_clicked);
  showDialog(dlg);
}

void TopBar::convertSelection(int mode) {
  if (selectionConverter) selectionConverter->start(SelectionConverter::Mode(mode));
}

void TopBar::onForegroundApp(quintptr hwnd) {
#ifdef _WIN32
  /* MatraKi's own windows (tray menu, toolbar menus, dialogs) are never
     "the app the user types in": 1.4.0 remembered a switch made from the
     tray menu for matraki.exe, then put the old mode back on returning to
     the real app, so the switch seemed not to work. */
  if (WinIntegration::isOwnWindow(hwnd)) return;
  const QString exe = WinIntegration::processName(hwnd);
  if (exe.isEmpty() || exe == QLatin1String("matraki.exe")) return;
  /* The taskbar, Start, search and the tray are shell windows that become
     foreground in passing (e.g. on the way to MatraKi's tray menu): never
     remember or switch for them. */
  static const QStringList shell = {QStringLiteral("explorer.exe"), QStringLiteral("searchhost.exe"),
                                    QStringLiteral("searchapp.exe"), QStringLiteral("startmenuexperiencehost.exe"),
                                    QStringLiteral("shellexperiencehost.exe"), QStringLiteral("lockapp.exe"),
                                    QStringLiteral("textinputhost.exe")};
  if (shell.contains(exe)) return;
  currentApp_ = exe;
  if (!FeatureSettings::perAppLanguage()) return;
  const QVariant v = FeatureSettings::store().value(QStringLiteral("appLanguage/") + exe);
  if (!v.isValid()) return;  // not chosen in this app yet: keep the mode
  const bool bangla = v.toString() == QLatin1String("bn");
  if (bangla != WinInputEngine::instance().isBanglaMode()) {
    autoSwitching_ = true;
    WinInputEngine::instance().setBanglaMode(bangla);
    autoSwitching_ = false;
  }
#else
  Q_UNUSED(hwnd);
#endif
}

void TopBar::onLanguageModeChanged(bool bangla) {
  /* The user switched (Ctrl+Space / tray) while in an app: remember it. */
  if (autoSwitching_ || currentApp_.isEmpty() || !FeatureSettings::perAppLanguage()) return;
  FeatureSettings::store().setValue(QStringLiteral("appLanguage/") + currentApp_,
                                    bangla ? QStringLiteral("bn") : QStringLiteral("en"));
}

void TopBar::toggleLanguage() {
#ifdef _WIN32
  WinInputEngine::instance().setBanglaMode(!WinInputEngine::instance().isBanglaMode());
#else
  updateModeUi(!modeBangla_);
#endif
}

QIcon TopBar::trayIconFor(bool bangla) const {
  /* App icon with a small mode badge (বা / EN) in the corner. */
  QIcon base = QApplication::windowIcon();
  QIcon out;
  const MatraKiPalette p = ThemeManager::instance().palette();
  for (int sz : {16, 20, 24, 32, 40, 48, 64}) {
    QPixmap pm = base.pixmap(sz, sz);
    if (pm.isNull()) continue;
    pm.setDevicePixelRatio(1.0);
    QPainter painter(&pm);
    painter.setRenderHint(QPainter::Antialiasing);
    const int bh = qMax(8, sz * 11 / 20);
    const QRect badge(sz - bh * 13 / 10, sz - bh, bh * 13 / 10, bh);
    painter.setPen(Qt::NoPen);
    painter.setBrush(bangla ? QColor(p.accent) : QColor(QStringLiteral("#5F6368")));
    painter.drawRoundedRect(badge, bh / 3.0, bh / 3.0);
    QFont f = QApplication::font();
    f.setPixelSize(qMax(6, bh * 3 / 4));
    f.setWeight(QFont::Normal);
    painter.setFont(f);
    painter.setPen(Qt::white);
    painter.drawText(badge, Qt::AlignCenter, bangla ? QStringLiteral("বা") : QStringLiteral("EN"));
    painter.end();
    out.addPixmap(pm);
  }
  return out.isNull() ? base : out;
}

void TopBar::updateModeUi(bool bangla) {
  modeBangla_ = bangla;
  if (buttonMode) {
    const MatraKiPalette p = ThemeManager::instance().palette();
    const Appearance::Style st = Appearance::load();
    const qreal k = barScale_;
    auto S = [k](int v) { return qMax(1, qRound(v * k)); };
    buttonMode->setText(paused_ ? QStringLiteral("বিরতি") : bangla ? QStringLiteral("বাংলা") : QStringLiteral("English"));
    buttonMode->setToolTip(paused_ ? QStringLiteral("মাত্রা-কী বিরতিতে — ⏵ বোতামে আবার চালু")
                           : bangla ? QStringLiteral("এখন বাংলা — ক্লিক বা %1 চাপলে English · ডান-ক্লিকে লেআউট").arg(FeatureSettings::languageToggleLabel())
                                    : QStringLiteral("এখন English — ক্লিক বা %1 চাপলে বাংলা · ডান-ক্লিকে লেআউট").arg(FeatureSettings::languageToggleLabel()));
    const QColor accent = st.accent.isEmpty() ? QColor(p.accent) : QColor(st.accent);
    const bool on = bangla && !paused_;
    const QString bg = on ? accent.name() : (p.dark ? QStringLiteral("#2C3033") : QStringLiteral("#E8EAED"));
    const QString fg = on ? Appearance::contrastOn(accent).name() : (paused_ ? p.textMuted : p.text);
    const QString hover = on ? accent.darker(112).name() : (p.dark ? QStringLiteral("#3A3F43") : QStringLiteral("#DADCE0"));
    /* বাংলা in Tiro Bangla (first family), English in the UI face. */
    const QString family = on || paused_ ? QStringLiteral("'Tiro Bangla'") : QStringLiteral("'Segoe UI', 'Inter', 'Noto Sans'");
    buttonMode->setStyleSheet(QStringLiteral(
        "QPushButton#buttonMode { background-color:%1; color:%2; border:none; border-radius:%3px;"
        " font-family:%6; font-size:%4px; font-weight:400; padding:0px; }"
        "QPushButton#buttonMode:hover { background-color:%5; }")
        .arg(bg, fg).arg(S(st.radius > 0 ? qMin(st.radius, 10) : 0)).arg(S(on || paused_ ? 13 : 12)).arg(hover, family));
  }
  if (tray) tray->setIcon(trayIconFor(bangla));
  if (osk_) osk_->setBanglaMode(bangla);
}

void TopBar::restoreFromTray() {
  setVisible(true);
  raise();
}

void TopBar::RefreshLayouts() {
  LayoutList list = gLayout->searchLayouts();

  QString selectedLayout = gSettings->getLayoutName();
  const MatraKiPalette p = ThemeManager::instance().palette();

  /* Rebuild the layout picker from scratch so repeated refreshes never
     duplicate entries. */
  layoutMenu->clearRows();

  QAction *install = layoutMenu->addRow(
      QStringLiteral("নতুন লেআউট ইনস্টল করুন"),
      MatraKiIcons::pixmap(MatraKiIcons::Download, p.icon, 16));
  connect(install, &QAction::triggered, this, &TopBar::layoutMenuInstall_clicked);

  layoutMenu->addSeparatorRow();

  /* A saved layout that no longer exists (or the bogus empty name v1.3.0
     could store after clicking one of its blank menu rows) falls back to
     Avro Phonetic, so typing never runs on a data file as "layout". */
  if (!list.contains(selectedLayout) && !list.isEmpty()) {
    selectedLayout = list.contains(QStringLiteral("Avro Phonetic")) ? QStringLiteral("Avro Phonetic")
                                                                    : list.first();
  }

  /* One exclusive group, so only the active layout carries a tick. Groups
     of earlier refreshes are empty now and are dropped. */
  qDeleteAll(layoutMenu->findChildren<QActionGroup *>(QString(), Qt::FindDirectChildrenOnly));
  QActionGroup *group = new QActionGroup(layoutMenu);
  group->setExclusive(true);

  for (int k = 0; k < list.count(); ++k) {
    const QString name = list[k];
    QAction *action = layoutMenu->addCheckableRow(
        name, MatraKiIcons::pixmap(MatraKiIcons::Keyboard, p.icon, 16));
    group->addAction(action);
    action->setChecked(name == selectedLayout);
    if (name == selectedLayout) {
      selectLayout(name);
    }
    /* The name is captured directly: action->text() could carry the '&'
       Qt inserts for shortcuts. */
    connect(action, &QAction::triggered, this, [this, action, name]() {
      selectLayout(name);
      action->setChecked(true);
#ifdef _WIN32
      /* Picking a Bangla layout means "type Bangla now". */
      WinInputEngine::instance().setBanglaMode(true);
#endif
      if (layoutViewer) layoutViewer->refreshLayoutViewer();
    });
  }
}

void TopBar::setBrandTextVisible(bool visible) {
  if (gSettings) gSettings->setShowBrandText(visible);
  applyMetrics();
}

void TopBar::selectLayout(const QString &name) {
  gLayout->setLayout(name);
  applyMetrics();  // the chip shows the layout name
  if (osk_) updateOskLayout();
#ifdef _WIN32
  /* v1.3.0 only changed the menu tick: the system-wide engine kept typing
     with the layout it was started with. */
  WinInputEngine::instance().setLayoutFile(gSettings->getLayoutPath());
#endif
}

void TopBar::layoutMenuInstall_clicked() {
  QString fileName = QFileDialog::getOpenFileName(Q_NULLPTR, "Select Keyboard Layout", QDir::homePath(),
                                                  "Avro Keyboard 5 Keyboard Layout (*.avrolayout)");
  LayoutConverter conv;
  if (fileName.contains(".avrolayout") && fileName != "") {
    ConversionResult res = conv.convertAvroLayout(fileName);
    switch (res) {
    case Ok:
      QMessageBox::information(Q_NULLPTR, "MatraKi", "লেআউট সফলভাবে ইনস্টল হয়েছে।",
                               QMessageBox::Ok);
      break;
    case UnsupportedLayout:
      QMessageBox::critical(Q_NULLPTR,
                            "MatraKi",
                            "অসমর্থিত লেআউট ফাইল!\nমাত্রা-কী শুধুমাত্র Avro Keyboard 5 লেআউট সমর্থন করে।",
                            QMessageBox::Ok);
      break;
    case OpenError:
      QMessageBox::critical(Q_NULLPTR, "MatraKi",
                            "লেআউট ফাইল খোলার সময় একটি ত্রুটি হয়েছে!", QMessageBox::Ok);
      break;
    case SaveError:
      QMessageBox::critical(Q_NULLPTR, "MatraKi", "ফাইল সংরক্ষণের সময় ত্রুটি হয়েছে!",
                            QMessageBox::Ok);
      break;
    }
  }
  RefreshLayouts();
}

void TopBar::iconMenuLayout_clicked() {
  ensureLayoutViewer()->showLayoutInfoDialog();
}

void TopBar::iconMenuHarper_clicked() {
  harperDialog->show();
  harperDialog->raise();
  harperDialog->activateWindow();
}

void TopBar::iconMenuAbout_clicked() {
  if (!aboutDialog) {
    aboutDialog = new AboutDialog(Q_NULLPTR);
  }
  showDialog(aboutDialog);
}

void TopBar::iconMenuDonate_clicked() {
  QDesktopServices::openUrl(QUrl("https://www.supportkori.com/sojib"));
}

void TopBar::iconMenuOnTray_clicked() {
  if (!tray) {
    /* No tray on this desktop: hiding would leave no way back. */
    return;
  }
  gSettings->setTopBarWindowPosition(this->pos());
  this->setVisible(false);
  tray->setVisible(true);
  static bool hinted = false;
  if (!hinted) {
    hinted = true;
    tray->showMessage(QStringLiteral("MatraKi"),
                      QStringLiteral("মাত্রা-কী সিস্টেম ট্রেতে চলছে। আইকনে ক্লিক করে টুলবার ফিরিয়ে আনুন।"),
                      QSystemTrayIcon::Information, 4000);
  }
}

void TopBar::trayMenuRestore_clicked() {
  restoreFromTray();
}

void TopBar::on_buttonIcon_clicked() {
  // Check if this is not a position change event. If it is, then ignore it.
  if (!positionChanged) {
    QPoint point = ui->buttonIcon->mapToGlobal(QPoint(0, ui->buttonIcon->height() + 4));
    iconMenu->exec(point);
    if (collapseTimer_ && compactMode_) collapseTimer_->start();
  }
}

void TopBar::closeEvent(QCloseEvent *event) {
  gSettings->setTopBarWindowPosition(this->pos());
  event->accept();
}

void TopBar::mousePressEvent(QMouseEvent *event) {
  if (event->button() == Qt::LeftButton) {
    canMoveTopbar = true;
    positionChanged = false;
    pressedMouseX = event->x();
    pressedMouseY = event->y();
    event->accept();
  }
}

void TopBar::mouseMoveEvent(QMouseEvent *event) {
  if (canMoveTopbar && (event->buttons() & Qt::LeftButton)) {
    this->setCursor(Qt::ClosedHandCursor);
    move(event->globalX() - pressedMouseX, event->globalY() - pressedMouseY);
    positionChanged = true;
    event->accept();
  }
}

void TopBar::mouseReleaseEvent(QMouseEvent *event) {
  if (canMoveTopbar && positionChanged) {
    gSettings->setTopBarWindowPosition(this->pos());
  }
  canMoveTopbar = false;
  this->setCursor(Qt::ArrowCursor);
  event->accept();
}

bool TopBar::eventFilter(QObject *object, QEvent *event) {
  if (object == ui->buttonIcon) {
    if (event->type() == QEvent::MouseButtonPress) {
      QMouseEvent *e = static_cast<QMouseEvent *>(event);
      if (e->button() == Qt::LeftButton) {
        canMoveTopbar = true;
        positionChanged = false; // reset
        dragStartGlobal = e->globalPos();
        dragWindowStart = pos();
        return true;
      }
    } else if (event->type() == QEvent::MouseMove) {
      if (canMoveTopbar) {
        QMouseEvent *e = static_cast<QMouseEvent *>(event);
        const QPoint delta = e->globalPos() - dragStartGlobal;
        if (!positionChanged && delta.manhattanLength() > 3) {
          positionChanged = true;
          ui->buttonIcon->setCursor(Qt::ClosedHandCursor);
        }
        if (positionChanged) {
          move(dragWindowStart + delta);
        }
        return true;
      }
    } else if (event->type() == QEvent::MouseButtonRelease) {
      QMouseEvent *e = static_cast<QMouseEvent *>(event);
      if (e->button() == Qt::LeftButton) {
        canMoveTopbar = false;
        ui->buttonIcon->setCursor(Qt::ArrowCursor);
        /* A click (as opposed to a drag) opens the logo menu; a drag
           remembers the new toolbar position right away. */
        if (!positionChanged) {
          on_buttonIcon_clicked();
        } else {
          gSettings->setTopBarWindowPosition(this->pos());
        }
        return true;
      }
    }
  }

  return QObject::eventFilter(object, event);
}

void TopBar::on_buttonSetLayout_clicked() {
  QWidget *anchor = (ui->buttonSetLayout->isVisible() && expand_ > 0.5) ? static_cast<QWidget *>(ui->buttonSetLayout)
                                                                       : static_cast<QWidget *>(buttonMode ? buttonMode : ui->buttonSetLayout);
  QPoint point = anchor->mapToGlobal(QPoint(0, anchor->height() + 4));
  layoutMenu->exec(point);
  if (collapseTimer_ && compactMode_) collapseTimer_->start();
}

void TopBar::on_buttonShutdown_clicked() {
  gSettings->setTopBarWindowPosition(this->pos());
  QApplication::exit();
}

void TopBar::on_buttonViewLayout_clicked() {
  LayoutViewer *viewer = ensureLayoutViewer();
  viewer->refreshLayoutViewer();
  showDialog(viewer);
}

void TopBar::on_buttonVoice_clicked() {
  toggleVoice();
}

void TopBar::on_buttonSettings_clicked() {
  if (!settingsDialog) {
    settingsDialog = new SettingsDialog(Q_NULLPTR);
    connect(settingsDialog, &SettingsDialog::voiceSettingsChanged, this, &TopBar::reloadVoiceSettings);
    connect(settingsDialog, &SettingsDialog::interfaceSettingsChanged, this, [this]() {
      setBrandTextVisible(gSettings->getShowBrandText());
    });
    connect(settingsDialog, &SettingsDialog::toolSettingsChanged, this, [this]() {
      reloadToolSettings();
      reloadTopBarMode();
    });
    connect(settingsDialog, &SettingsDialog::advancedChanged, this, [this]() {
      CandidatePopup::appearanceChanged();
      applyTheme();
      updateModeUi(modeBangla_);
      RefreshLayouts();
      reloadToolSettings();
      if (osk_) {
        updateOskLayout();
        osk_->update();
      }
    });
    connect(settingsDialog, &SettingsDialog::showShortcutsRequested, this, &TopBar::openShortcuts);
    connect(settingsDialog, &SettingsDialog::checkUpdatesRequested, this, [this]() { checkForUpdate(false); });
  }
  settingsDialog->updateSettings();
  showDialog(settingsDialog);
}

/**
 * OBK from version 2 onwards reads and stores user data in a different directory
 * the following XDG specification.
 * This function checks and migrates data files into the new user data directory.
 **/
void TopBar::DataMigration() {
  UserFolders usr;
  LayoutConverter converter;
  if(gSettings->getPreviousUserDataRemains()) {
    QDir previousUserDataPath = QDir(environmentVariable("HOME", "") + "/.MatraKi-Keyboard");
    if(previousUserDataPath.exists()) {
      // Handle the data files.
      migrateFile("phonetic-candidate-selection.json", previousUserDataPath, usr.dataPath());
      migrateFile("autocorrect.json", previousUserDataPath, usr.dataPath());
      // Convert old layout files if present.
      previousUserDataPath.cd("Layouts");
      QStringList list = previousUserDataPath.entryList(QStringList("*.json"));
      if(!list.empty()) {
        for(auto& file : list) {
          QString path = previousUserDataPath.path() + "/" + file;

          if(converter.convertLayoutFormat(path) != Ok) {
            QMessageBox::critical(Q_NULLPTR, "MatraKi",
                            QString("An error occurred while converting %1 layout!").arg(file), QMessageBox::Ok);
            return;
          }
        }
      }
      QMessageBox::information(Q_NULLPTR, "MatraKi", "User data files has been migrated successfully.",
                               QMessageBox::Ok);
      // Delete the previous user directory.
      previousUserDataPath.cdUp();
      previousUserDataPath.removeRecursively();
      gSettings->setPreviousUserDataRemains(false);
      RefreshLayouts();
    }
  }
}
