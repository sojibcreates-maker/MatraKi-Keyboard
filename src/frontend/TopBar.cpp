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
#include "PlatformBridge.h"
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
#include "TopBarConfig.h"
#include "TopBarView.h"
#include "TopBarSettings.h"
#include "OskPaint.h"
#include <QContextMenuEvent>
#include <QLabel>
#include <QPainterPath>
#include <functional>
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
  /* 1.6.3: Linux/macOS switch the system input method (fcitx5 / IBus /
     macOS Input Sources) from the bar when it can be controlled. */
  buttonMode->setVisible(PlatformBridge::imeControlAvailable() || !qEnvironmentVariableIsEmpty("MATRAKI_UI_SHOTS") ||
                         !qEnvironmentVariableIsEmpty("MATRAKI_V160_SHOTS"));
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
#else
  /* 1.6.3 Linux / macOS: the typing engine is fcitx5 / IBus / MatraKiIM.
     The bar follows its state (Bangla = MatraKi is the active input
     method) and switches it; shortcuts use X11 grabs / Carbon hot keys. */
  imePoll_ = new QTimer(this);
  imePoll_->setInterval(900);
  connect(imePoll_, &QTimer::timeout, this, &TopBar::pollImeState);
  if (PlatformBridge::imeControlAvailable() && qEnvironmentVariableIsEmpty("MATRAKI_V163_SHOTS")) {
    imePoll_->start();
    pollImeState();
  }
  voiceHotkey = new GlobalHotkey(this);
  connect(voiceHotkey, &GlobalHotkey::activated, this, &TopBar::toggleVoiceTypingHotkey);
  QTimer::singleShot(4000, this, [this]() {
    const QString hint = PlatformBridge::setupHint();
    if (!hint.isEmpty() && tray && qEnvironmentVariableIsEmpty("MATRAKI_V163_SHOTS"))
      tray->showMessage(QStringLiteral("MatraKi"), hint, QSystemTrayIcon::Information, 10000);
  });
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
#ifndef _WIN32
  /* 1.6.3: X11 sticky / no-focus hints, macOS non-activating NSPanel on
     every Space. After show(), when the native window exists. */
  QTimer::singleShot(0, this, [this]() { WinIntegration::makeNonActivating(this); });
#endif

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
  /* 1.6.2: docked / auto-hide placement starts from here. */
  this->setWindowFlag(Qt::WindowStaysOnTopHint, cfg_.onTop);
  homePos_ = pos();
  if (cfg_.dock != QLatin1String("float")) placeBar(gSettings->getTopBarWindowPosition() == QPoint(0, 0));
  if (cfg_.mode == QLatin1String("autohide") && collapseTimer_) collapseTimer_->start();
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
  /* 1.6.2: the painted bar view draws its own background. */
  barStyle += QStringLiteral("#centralwidget { background: transparent; border: none; }");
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

int TopBar::dpiPercent() const { return qRound(barDpr_ * 100); }

void TopBar::syncBarState() {
  if (!bar_) return;
  BarState s;
  s.bangla = modeBangla_;
  s.paused = paused_;
  s.voiceActive = directVoice && directVoice->isActive();
  s.pulse = voicePulseOn;
  s.brandText = gSettings && gSettings->getShowBrandText();
  s.modeAvailable = buttonMode != nullptr && modeAvailable_;
  QString name = gSettings ? gSettings->getLayoutName() : QString();
  if (name.isEmpty()) name = QStringLiteral("Avro Phonetic");
  s.layoutName = name;
  s.shortcut = FeatureSettings::languageToggleLabel();
  BarModel &m = bar_->model();
  m.setState(s);
  m.setConfig(cfg_);
  m.setDark(ThemeManager::instance().palette().dark);
  m.setOskTheme(Appearance::oskTheme());
  m.setScale(barScale_, barDpr_);
}

void TopBar::applyMetrics() {
  /* 1.6.2: the bar is one painted view (TopBarView); its size comes from
     the size preset (22–48 px at 100 %) divided by the display scale, so
     it keeps the same physical size at 100–200 % (see updateBarScale). */
  ui->lblBrand->setVisible(false);
  ui->lblBrandSub->setVisible(false);
  syncBarState();
  setExpandProgress(compactMode_ ? expand_ : 1.0);
}

void TopBar::setupCompactBar() {
  cfg_ = TopBarConfig::load(VoiceSettings::store(), dpiPercent());
  compactMode_ = cfg_.mode == QLatin1String("compact");
#ifndef _WIN32
  modeAvailable_ = PlatformBridge::imeControlAvailable() || !qEnvironmentVariableIsEmpty("MATRAKI_UI_SHOTS") ||
                   !qEnvironmentVariableIsEmpty("MATRAKI_V160_SHOTS") || !qEnvironmentVariableIsEmpty("MATRAKI_V162_SHOTS") ||
                   !qEnvironmentVariableIsEmpty("MATRAKI_V163_SHOTS");
#endif
  auto *root = qobject_cast<QBoxLayout *>(ui->centralwidget->layout());
  if (!root) return;
  /* The old child buttons stay (hidden) for their auto-connected slots;
     the painted view replaces them. */
  for (QWidget *w : ui->centralwidget->findChildren<QWidget *>(QString(), Qt::FindDirectChildrenOnly)) {
    root->removeWidget(w);
    w->setVisible(false);
  }
  root->removeItem(ui->brandTextLayout);
  root->setContentsMargins(0, 0, 0, 0);
  root->setSpacing(0);
  bar_ = new BarView(ui->centralwidget);
  bar_->setObjectName(QStringLiteral("barView"));
  root->addWidget(bar_);
  bar_->installEventFilter(this);
  connect(bar_, &BarView::clicked, this, &TopBar::barClicked);

  expandAnim_ = new QVariantAnimation(this);
  expandAnim_->setDuration(180);
  expandAnim_->setEasingCurve(QEasingCurve::OutCubic);
  connect(expandAnim_, &QVariantAnimation::valueChanged, this, [this](const QVariant &v) { setExpandProgress(v.toReal()); });
  hideAnim_ = new QVariantAnimation(this);
  hideAnim_->setEasingCurve(QEasingCurve::OutCubic);
  connect(hideAnim_, &QVariantAnimation::valueChanged, this, [this](const QVariant &v) { setHiddenProgress(v.toReal()); });
  collapseTimer_ = new QTimer(this);
  collapseTimer_->setSingleShot(true);
  collapseTimer_->setInterval(cfg_.closeDelay);
  connect(collapseTimer_, &QTimer::timeout, this, &TopBar::maybeCollapse);
  openTimer_ = new QTimer(this);
  openTimer_->setSingleShot(true);
  connect(openTimer_, &QTimer::timeout, this, [this]() {
    if (!geometry().contains(QCursor::pos())) return;
    if (cfg_.mode == QLatin1String("autohide")) animateHidden(false);
    animateExpand(true);
  });
  setWindowOpacity(cfg_.opacity / 100.0);
}

void TopBar::barClicked(const QString &id) {
  if (id == QLatin1String("voice")) toggleVoice();
  else if (id == QLatin1String("mode")) toggleLanguage();
  else if (id == QLatin1String("layout")) on_buttonSetLayout_clicked();
  else if (id == QLatin1String("pause")) togglePause();
  else if (id == QLatin1String("clip")) QTimer::singleShot(60, this, &TopBar::openClipboardHistory);
  else if (id == QLatin1String("osk")) toggleOnScreenKeyboard();
  else if (id == QLatin1String("notes")) openVoiceTyping();
  else if (id == QLatin1String("settings")) on_buttonSettings_clicked();
  else if (id == QLatin1String("close")) on_buttonShutdown_clicked();
}

void TopBar::setExpandProgress(qreal p) {
  if (!compactMode_) p = 1.0;
  expand_ = qBound<qreal>(0.0, p, 1.0);
  if (!bar_) return;
  bar_->model().setExpand(expand_);
  bar_->refresh();
  const QSize want = bar_->size();
  if (size() != want || minimumSize() != want || maximumSize() != want) {
    setFixedSize(want);
    /* Docked bars stay centred on their edge (and a right / bottom dock
       grows inwards). */
    if (cfg_.dock != QLatin1String("float") && isVisible() && !canMoveTopbar) placeBar(false);
  }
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
  return (layoutMenu && layoutMenu->isVisible()) || (iconMenu && iconMenu->isVisible()) || (barMenu_ && barMenu_->isVisible());
}

void TopBar::maybeCollapse() {
  if (menuOpen() || canMoveTopbar || geometry().contains(QCursor::pos())) {
    collapseTimer_->start();
    return;
  }
  if (cfg_.mode == QLatin1String("autohide")) animateHidden(true);
  if (compactMode_) animateExpand(false);
}

void TopBar::enterEvent(QEvent *event) {
  QMainWindow::enterEvent(event);
  if (collapseTimer_) collapseTimer_->stop();
  if (openTimer_ && cfg_.openDelay > 0) {
    openTimer_->start(cfg_.openDelay);
    return;
  }
  if (cfg_.mode == QLatin1String("autohide")) animateHidden(false);
  animateExpand(true);
}

void TopBar::leaveEvent(QEvent *event) {
  QMainWindow::leaveEvent(event);
  if (openTimer_) openTimer_->stop();
  if (collapseTimer_ && (compactMode_ || cfg_.mode == QLatin1String("autohide"))) collapseTimer_->start();
}

/* ---- 1.6.2 placement: floating, docked to an edge, auto-hide ------- */

QRect TopBar::screenRect() const {
  QScreen *scr = windowHandle() ? windowHandle()->screen() : nullptr;
  if (QScreen *at = QGuiApplication::screenAt(QRect(homePos_, size()).center())) scr = at;
  if (!scr) scr = QGuiApplication::primaryScreen();
  return scr ? scr->availableGeometry() : QRect(0, 0, 1280, 720);
}

QString TopBar::hideEdge() const {
  if (cfg_.dock != QLatin1String("float")) return cfg_.dock;
  const QRect geo = screenRect();
  const QRect r(homePos_, size());
  const int dt = r.top() - geo.top(), db = geo.bottom() - r.bottom(), dl = r.left() - geo.left(), dr = geo.right() - r.right();
  const int m = qMin(qMin(dt, db), qMin(dl, dr));
  if (m == dt) return QStringLiteral("top");
  if (m == db) return QStringLiteral("bottom");
  if (m == dl) return QStringLiteral("left");
  return QStringLiteral("right");
}

void TopBar::placeBar(bool center) {
  const QRect geo = screenRect();
  const int gap = qMax(1, qRound(2 * barScale_));
  QPoint p = homePos_;
  const QSize s = size();
  const QString d = cfg_.dock;
  if (d == QLatin1String("top") || d == QLatin1String("bottom")) {
    int x = center ? geo.center().x() - s.width() / 2 : homePos_.x();
    if (!center && dockAnchor_ > 0) x = qRound(geo.left() + dockAnchor_ * geo.width() - s.width() / 2.0);
    p.setX(qBound(geo.left(), x, qMax(geo.left(), geo.right() + 1 - s.width())));
    p.setY(d == QLatin1String("top") ? geo.top() + gap : geo.bottom() + 1 - s.height() - gap);
  } else if (d == QLatin1String("left") || d == QLatin1String("right")) {
    int y = center ? geo.center().y() - s.height() / 2 : homePos_.y();
    if (!center && dockAnchor_ > 0) y = qRound(geo.top() + dockAnchor_ * geo.height() - s.height() / 2.0);
    p.setY(qBound(geo.top(), y, qMax(geo.top(), geo.bottom() + 1 - s.height())));
    p.setX(d == QLatin1String("left") ? geo.left() + gap : geo.right() + 1 - s.width() - gap);
  } else {
    p.setX(qBound(geo.left(), p.x(), qMax(geo.left(), geo.right() + 1 - s.width())));
    p.setY(qBound(geo.top(), p.y(), qMax(geo.top(), geo.bottom() + 1 - s.height())));
  }
  if (d == QLatin1String("top") || d == QLatin1String("bottom"))
    dockAnchor_ = (p.x() + s.width() / 2.0 - geo.left()) / qMax(1, geo.width());
  else if (d != QLatin1String("float"))
    dockAnchor_ = (p.y() + s.height() / 2.0 - geo.top()) / qMax(1, geo.height());
  homePos_ = p;
  setHiddenProgress(hidden_);
}

void TopBar::setHiddenProgress(qreal h) {
  hidden_ = qBound<qreal>(0.0, h, 1.0);
  QPoint p = homePos_;
  if (hidden_ > 0) {
    const QRect geo = screenRect();
    const int peek = qMax(3, qRound(4 * barScale_));
    const QString e = hideEdge();
    QPoint away = p;
    if (e == QLatin1String("top")) away.setY(geo.top() - height() + peek);
    else if (e == QLatin1String("bottom")) away.setY(geo.bottom() + 1 - peek);
    else if (e == QLatin1String("left")) away.setX(geo.left() - width() + peek);
    else away.setX(geo.right() + 1 - peek);
    p = QPoint(qRound(p.x() + (away.x() - p.x()) * hidden_), qRound(p.y() + (away.y() - p.y()) * hidden_));
  }
  if (pos() != p) move(p);
}

void TopBar::animateHidden(bool hide) {
  if (!hideAnim_) return;
  const qreal target = hide ? 1.0 : 0.0;
  if (qFuzzyCompare(hidden_ + 1.0, target + 1.0) && hideAnim_->state() != QAbstractAnimation::Running) return;
  hideAnim_->stop();
  hideAnim_->setStartValue(hidden_);
  hideAnim_->setEndValue(target);
  hideAnim_->setDuration(hide ? 260 : 160);
  hideAnim_->start();
}

void TopBar::applyTopBarConfig(const TopBarConfig::Config &c, bool persist) {
  const TopBarConfig::Config old = cfg_;
  cfg_ = c;
  if (persist) TopBarConfig::save(VoiceSettings::store(), cfg_, dpiPercent());
  compactMode_ = cfg_.mode == QLatin1String("compact");
  if (collapseTimer_) collapseTimer_->setInterval(cfg_.closeDelay);
  setWindowOpacity(cfg_.opacity / 100.0);
  if (old.onTop != cfg_.onTop) {
    const bool vis = isVisible();
    setWindowFlag(Qt::WindowStaysOnTopHint, cfg_.onTop);
    if (vis) show();
  }
  if (compactMode_) expand_ = geometry().contains(QCursor::pos()) ? 1.0 : 0.0;
  if (cfg_.mode != QLatin1String("autohide") && hidden_ > 0) {
    if (hideAnim_) hideAnim_->stop();
    hidden_ = 0;
  }
  applyMetrics();
  if (old.dock != cfg_.dock) {
    dockAnchor_ = -1;
    placeBar(true);
  } else if (old.size != cfg_.size || old.items != cfg_.items || old.labels != cfg_.labels) {
    placeBar(false);
  }
  if (cfg_.mode == QLatin1String("autohide") && !geometry().contains(QCursor::pos()) && collapseTimer_) collapseTimer_->start();
  if (persist) gSettings->setTopBarWindowPosition(homePos_);
}

void TopBar::reloadTopBarMode() {
  applyTopBarConfig(TopBarConfig::load(VoiceSettings::store(), dpiPercent()), false);
}

void TopBar::showEvent(QShowEvent *event) {
  QMainWindow::showEvent(event);
  if (!screenHooked_ && windowHandle()) {
    screenHooked_ = true;
    /* Moving the bar to a monitor with another scale factor re-applies
       the metrics for that monitor, with the size remembered for it. */
    connect(windowHandle(), &QWindow::screenChanged, this, [this](QScreen *) {
      const qreal before = barDpr_;
      updateBarScale();
      if (!qFuzzyCompare(before, barDpr_)) cfg_.size = TopBarConfig::load(VoiceSettings::store(), dpiPercent()).size;
      applyTheme();
    });
  }
  const qreal before = barDpr_;
  updateBarScale();
  if (!qFuzzyCompare(before, barDpr_)) {
    cfg_.size = TopBarConfig::load(VoiceSettings::store(), dpiPercent()).size;
    applyTheme();
  }
}

/* ---- right-click menu: size, theme, mode --------------------------- */

namespace {
/* Five mini bars in a row, one per size preset (QWidgetAction). */
class SizeChips : public QWidget {
public:
  SizeChips(const TopBarConfig::Config &cfg, bool dark, std::function<void(const QString &)> pick, QWidget *parent)
      : QWidget(parent), cfg_(cfg), dark_(dark), pick_(std::move(pick)) {
    setMouseTracking(true);
    setMinimumSize(5 * 80 + 16, 84);
  }

protected:
  QRectF cell(int i) const { return QRectF(8 + i * 80, 4, 76, 76); }
  void paintEvent(QPaintEvent *) override {
    QPainter g(this);
    g.setRenderHint(QPainter::Antialiasing);
    const MatraKiPalette p = ThemeManager::instance().palette();
    for (int i = 0; i < TopBarConfig::sizes().size(); ++i) {
      const TopBarConfig::SizePreset &s = TopBarConfig::sizes().at(i);
      const QRectF r = cell(i);
      const bool cur = cfg_.size == QLatin1String(s.id);
      g.setPen(QPen(QColor(cur ? p.accent : p.border), cur ? 2 : 1));
      g.setBrush(cur ? QColor(p.accentSoft) : i == hover_ ? QColor(p.surfaceAlt) : QColor(Qt::transparent));
      g.drawRoundedRect(r.adjusted(1, 1, -1, -1), 8, 8);
      /* the mini bar (mic · logo) at this preset's height, same scale for
         every card so the sizes compare */
      BarModel m;
      TopBarConfig::Config c = cfg_;
      c.size = QString::fromLatin1(s.id);
      c.mode = QStringLiteral("full");
      c.dock = QStringLiteral("float");
      c.labels = false;
      c.items = {{QStringLiteral("voice"), TopBarConfig::Show::Pinned}, {QStringLiteral("menu"), TopBarConfig::Show::Pinned}};
      m.setConfig(c);
      m.setDark(dark_);
      m.setOskTheme(Appearance::oskTheme());
      m.setScale(0.66, devicePixelRatioF());
      const QPixmap pm = m.render();
      const QSizeF ps = QSizeF(pm.size()) / pm.devicePixelRatio();
      g.drawPixmap(QPointF(r.center().x() - ps.width() / 2, r.top() + 6 + (34 - ps.height()) / 2), pm);
      g.setPen(QColor(p.text));
      g.setFont(OskPaint::tiro(13));
      g.drawText(QRectF(r.left(), r.top() + 41, r.width(), 18), Qt::AlignCenter, QString::fromUtf8(s.bn));
      g.setPen(QColor(p.textMuted));
      g.setFont(OskPaint::ui(10));
      g.drawText(QRectF(r.left(), r.top() + 58, r.width(), 14), Qt::AlignCenter, QStringLiteral("%1 px").arg(s.height));
    }
  }
  int at(const QPoint &pt) const {
    for (int i = 0; i < TopBarConfig::sizes().size(); ++i)
      if (cell(i).contains(pt)) return i;
    return -1;
  }
  void mouseMoveEvent(QMouseEvent *e) override {
    const int h = at(e->pos());
    if (h != hover_) {
      hover_ = h;
      update();
      if (h >= 0) {
        const TopBarConfig::SizePreset &s = TopBarConfig::sizes().at(h);
        setToolTip(QStringLiteral("%1 (%2, %3 px)").arg(QString::fromUtf8(s.bn), QString::fromLatin1(s.en)).arg(s.height));
      }
    }
  }
  void leaveEvent(QEvent *) override {
    hover_ = -1;
    update();
  }
  void mouseReleaseEvent(QMouseEvent *e) override {
    const int i = at(e->pos());
    if (i >= 0) pick_(QString::fromLatin1(TopBarConfig::sizes().at(i).id));
  }

private:
  TopBarConfig::Config cfg_;
  bool dark_;
  std::function<void(const QString &)> pick_;
  int hover_ = -1;
};
}  // namespace

QIcon TopBar::themeSwatch(const QString &id) const {
  const MatraKiPalette p = ThemeManager::instance().palette();
  const OskTheme::Theme *t = TopBarConfig::resolveTheme(id, Appearance::oskTheme(), p.dark);
  const qreal dpr = qMax<qreal>(1.0, devicePixelRatioF());
  QPixmap pm(QSize(16, 16) * dpr);
  pm.setDevicePixelRatio(dpr);
  pm.fill(Qt::transparent);
  QPainter g(&pm);
  g.setRenderHint(QPainter::Antialiasing);
  QPainterPath clip;
  clip.addRoundedRect(QRectF(0.5, 0.5, 15, 15), 4, 4);
  if (t) OskPaint::background(g, QRectF(0, 0, 16, 16), *t, clip);
  else g.fillPath(clip, QColor(p.surface));
  g.setPen(QPen(t ? QColor::fromRgba(t->border | 0x60000000) : QColor(p.border), 1));
  g.drawPath(clip);
  const QColor acc = t ? QColor::fromRgba(t->accent) : QColor(p.accent);
  g.setPen(Qt::NoPen);
  g.setBrush(acc);
  g.drawRoundedRect(QRectF(3.5, 9, 9, 4), 2, 2);
  return QIcon(pm);
}

void TopBar::showBarMenu(const QPoint &global) {
  delete barMenu_;
  barMenu_ = new QMenu(this);
  barMenu_->setStyleSheet(ThemeManager::instance().popupMenuStyle());
  barMenu_->setAttribute(Qt::WA_TranslucentBackground);
  auto set = [this](std::function<void(TopBarConfig::Config &)> f) {
    TopBarConfig::Config c = cfg_;
    f(c);
    applyTopBarConfig(c, true);
  };
  QWidgetAction *title = new QWidgetAction(barMenu_);
  QLabel *tl = new QLabel(QStringLiteral("টপবারের আকার"), barMenu_);
  tl->setContentsMargins(14, 6, 14, 0);
  tl->setStyleSheet(QStringLiteral("color:%1; font-size:12px; background:transparent;").arg(ThemeManager::instance().palette().textMuted));
  title->setDefaultWidget(tl);
  barMenu_->addAction(title);
  QWidgetAction *chips = new QWidgetAction(barMenu_);
  chips->setDefaultWidget(new SizeChips(cfg_, ThemeManager::instance().palette().dark, [this, set](const QString &id) {
    set([id](TopBarConfig::Config &c) { c.size = id; });
    if (barMenu_) barMenu_->close();
  }, barMenu_));
  barMenu_->addAction(chips);
  barMenu_->addSeparator();

  QMenu *theme = barMenu_->addMenu(QStringLiteral("থিম"));
  theme->setStyleSheet(ThemeManager::instance().popupMenuStyle());
  auto *tg = new QActionGroup(theme);
  auto addTheme = [&](const QString &id) {
    QAction *a = theme->addAction(themeSwatch(id), TopBarConfig::themeLabel(id));
    a->setCheckable(true);
    a->setChecked(cfg_.theme == id);
    tg->addAction(a);
    connect(a, &QAction::triggered, this, [set, id]() { set([id](TopBarConfig::Config &c) { c.theme = id; }); });
  };
  for (const QString &id : TopBarConfig::specialThemes()) addTheme(id);
  OskTheme::Group last = OskTheme::Group::Photo;
  bool firstGroup = true;
  for (const OskTheme::Theme &t : OskTheme::all()) {
    if (firstGroup || t.group != last) {
      theme->addSection(QString::fromUtf8(OskTheme::groupName(t.group)));
      last = t.group;
      firstGroup = false;
    }
    addTheme(QString::fromLatin1(t.id));
  }

  QMenu *mode = barMenu_->addMenu(QStringLiteral("মোড ও অবস্থান"));
  mode->setStyleSheet(ThemeManager::instance().popupMenuStyle());
  auto *mg = new QActionGroup(mode);
  for (const QString &m : TopBarConfig::modes()) {
    QAction *a = mode->addAction(TopBarConfig::modeLabel(m));
    a->setCheckable(true);
    a->setChecked(cfg_.mode == m);
    mg->addAction(a);
    connect(a, &QAction::triggered, this, [set, m]() { set([m](TopBarConfig::Config &c) { c.mode = m; }); });
  }
  mode->addSeparator();
  auto *dg = new QActionGroup(mode);
  for (const QString &d : TopBarConfig::docks()) {
    QAction *a = mode->addAction(TopBarConfig::dockLabel(d));
    a->setCheckable(true);
    a->setChecked(cfg_.dock == d);
    dg->addAction(a);
    connect(a, &QAction::triggered, this, [set, d]() { set([d](TopBarConfig::Config &c) { c.dock = d; }); });
  }

  barMenu_->addSeparator();
  QAction *labels = barMenu_->addAction(QStringLiteral("আইকনের পাশে লেখা"));
  labels->setCheckable(true);
  labels->setChecked(cfg_.labels);
  connect(labels, &QAction::toggled, this, [set](bool on) { set([on](TopBarConfig::Config &c) { c.labels = on; }); });
  QAction *lock = barMenu_->addAction(QStringLiteral("অবস্থান লক"));
  lock->setCheckable(true);
  lock->setChecked(cfg_.locked);
  connect(lock, &QAction::toggled, this, [set](bool on) { set([on](TopBarConfig::Config &c) { c.locked = on; }); });
  QAction *top = barMenu_->addAction(QStringLiteral("সবসময় সবার উপরে"));
  top->setCheckable(true);
  top->setChecked(cfg_.onTop);
  connect(top, &QAction::toggled, this, [set](bool on) { set([on](TopBarConfig::Config &c) { c.onTop = on; }); });
  barMenu_->addSeparator();
  QAction *more = barMenu_->addAction(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Settings, QColor(ThemeManager::instance().palette().icon), 16)),
                                      QStringLiteral("টপবার সেটিংস…"));
  connect(more, &QAction::triggered, this, &TopBar::openTopBarSettings);
  if (collapseTimer_) collapseTimer_->stop();
  barMenu_->exec(global);
  if (collapseTimer_ && (compactMode_ || cfg_.mode == QLatin1String("autohide"))) collapseTimer_->start();
}

void TopBar::contextMenuEvent(QContextMenuEvent *event) {
  const QString id = bar_ ? bar_->itemAt(bar_->mapFromGlobal(event->globalPos())) : QString();
  if (id == QLatin1String("mode") || id == QLatin1String("layout")) {
    on_buttonSetLayout_clicked();
  } else {
    showBarMenu(event->globalPos());
  }
  event->accept();
}

void TopBar::openTopBarSettings() {
  auto *d = new TopBarSettingsDialog(cfg_, nullptr);
  d->setAttribute(Qt::WA_DeleteOnClose);
  connect(d, &TopBarSettingsDialog::previewChanged, this, [this](const TopBarConfig::Config &c) { applyTopBarConfig(c, false); });
  connect(d, &TopBarSettingsDialog::saved, this, [this](const TopBarConfig::Config &c) { applyTopBarConfig(c, true); });
  connect(d, &TopBarSettingsDialog::cancelled, this, [this](const TopBarConfig::Config &c) { applyTopBarConfig(c, false); });
  d->setDpiPercent(dpiPercent());
  showDialog(d);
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
#else
  if (PlatformBridge::imeControlAvailable()) {
    trayMenuBangla = trayMenu->addAction(QStringLiteral("বাংলা টাইপিং (মাত্রা-কী)"));
    trayMenuBangla->setCheckable(true);
    connect(trayMenuBangla, &QAction::triggered, this, [this](bool on) {
      if (on != modeBangla_) toggleLanguage();
    });
    trayMenu->removeAction(trayMenuBangla);
    trayMenu->insertAction(trayMenuRestore, trayMenuBangla);
  }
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
#else
  if (WinIntegration::autoStartSupported()) {
    trayMenuAutoStart = trayMenu->addAction(QStringLiteral("লগইন করলে মাত্রা-কী চালু করুন"));
    trayMenuAutoStart->setCheckable(true);
    connect(trayMenuAutoStart, &QAction::triggered, this, [this](bool on) {
      WinIntegration::setAutoStart(on);
      updateTrayState();
    });
  }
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
#else
  if (trayMenuBangla) trayMenuBangla->setChecked(modeBangla_);
  if (trayMenuAutoStart) trayMenuAutoStart->setChecked(WinIntegration::isAutoStartEnabled());
  if (PlatformBridge::imeControlAvailable()) mode = modeBangla_ ? QStringLiteral("বাংলা") : QStringLiteral("English");
#endif
  const bool direct = directVoice && directVoice->isActive();
  const bool listening = direct || (voiceDialog && voiceDialog->isRecording());
  if (trayMenuVoice) {
    QString label = direct ? QStringLiteral("ভয়েস টাইপিং থামান") : QStringLiteral("ভয়েস টাইপিং");
    if (voiceHotkey && voiceHotkey->isRegistered()) label += QStringLiteral("  (%1)").arg(VoiceSettings::hotkey());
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
  if (voiceHotkey) {
    unsigned int mods = 0, vk = 0;
    if (!VoiceSettings::parseHotkey(VoiceSettings::hotkey(), &mods, &vk)) {
      mods = GlobalHotkey::Control | GlobalHotkey::Shift;
      vk = 0x20;
    }
    if (!voiceHotkey->registerHotkey(mods, vk)) {
      qWarning("MatraKi: the voice typing shortcut is already used by another application (or the session has no global shortcuts)");
    }
  }
  const QString tip = QStringLiteral("ভয়েস টাইপিং — কার্সরের জায়গায় বলে লিখুন");
  if (voiceHotkey && voiceHotkey->isRegistered())
    ui->buttonVoice->setToolTip(tip + QStringLiteral(" (%1)").arg(VoiceSettings::hotkey()));
  else
    ui->buttonVoice->setToolTip(tip);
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
  syncBarState();
  if (bar_) bar_->update();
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
#endif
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
#ifndef _WIN32
  /* Wayland has no global shortcuts for apps: nothing "failed", the
     desktop's keyboard settings run `matraki-gui --voice` etc. instead. */
  if (!PlatformBridge::hotkeysSupported()) failed.clear();
#endif
  if (!failed.isEmpty() && tray) {
    tray->showMessage(QStringLiteral("MatraKi"),
                      QStringLiteral("এই শর্টকাট অন্য প্রোগ্রাম নিয়ে রেখেছে: %1 — সেটিংসে বদলে নিন।")
                          .arg(failed.join(QStringLiteral(", "))),
                      QSystemTrayIcon::Warning, 8000);
  }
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
      /* 1.6.3: the key goes to the focused app as a real key press, so
         fcitx5 / IBus / MatraKiIM turn it into Bangla with the chosen
         layout; AltGr characters are pasted as text. */
      if (!text.isEmpty()) WinIntegration::typeUnicodeText(text);
      else if (!PlatformBridge::sendKey(vk, shift))
        Toast::show(QStringLiteral("অন-স্ক্রিন কীবোর্ড চাপ পাঠাতে পারছে না — %1")
                        .arg(PlatformBridge::isWayland() ? QStringLiteral("Wayland-এ wtype বা ydotool ইনস্টল করুন")
                                                         : QStringLiteral("macOS: Accessibility অনুমতি দিন")));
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
  const bool want = !modeBangla_;
  if (PlatformBridge::imeControlAvailable() && qEnvironmentVariableIsEmpty("MATRAKI_V163_SHOTS")) {
    if (!PlatformBridge::setImeActive(want)) {
      const QString hint = PlatformBridge::setupHint();
      Toast::show(hint.isEmpty() ? QStringLiteral("ইনপুট মেথড বদলানো গেল না") : hint);
      return;
    }
    /* The real state comes back with the next poll. */
    QTimer::singleShot(350, this, &TopBar::pollImeState);
  }
  updateModeUi(want);
  updateTrayState();
#endif
}

void TopBar::handleCommand(const QString &command) {
  const QString c = command.trimmed().toLower();
  if (c == QLatin1String("voice")) toggleVoiceTypingHotkey();
  else if (c == QLatin1String("osk")) toggleOnScreenKeyboard();
  else if (c == QLatin1String("settings")) on_buttonSettings_clicked();
  else if (c == QLatin1String("toggle")) toggleLanguage();
  else if (c == QLatin1String("bangla")) { if (!modeBangla_) toggleLanguage(); }
  else if (c == QLatin1String("english")) { if (modeBangla_) toggleLanguage(); }
  else if (c == QLatin1String("clipboard")) openClipboardHistory();
  else if (c == QLatin1String("symbols")) openSymbolPicker();
  else if (c == QLatin1String("hide")) setVisible(false);
  else if (c == QLatin1String("quit")) on_buttonShutdown_clicked();
  else restoreFromTray();
}

void TopBar::pollImeState() {
#ifndef _WIN32
  PlatformBridge::queryImeActive(this, [this](int st) {
    if (st < 0 || (st == 1) == modeBangla_) return;
    updateModeUi(st == 1);
    updateTrayState();
  });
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
  syncBarState();
  if (bar_) bar_->update();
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
    const QRect r = bar_ ? bar_->itemRect(QStringLiteral("menu")) : QRect();
    QPoint point = bar_ && r.isValid() ? bar_->mapToGlobal(QPoint(r.left(), r.bottom() + 4))
                                       : ui->buttonIcon->mapToGlobal(QPoint(0, ui->buttonIcon->height() + 4));
    if (collapseTimer_) collapseTimer_->stop();
    iconMenu->exec(point);
    if (collapseTimer_ && (compactMode_ || cfg_.mode == QLatin1String("autohide"))) collapseTimer_->start();
  }
}

void TopBar::closeEvent(QCloseEvent *event) {
  gSettings->setTopBarWindowPosition(homePos_.isNull() ? this->pos() : homePos_);
  event->accept();
}

void TopBar::mousePressEvent(QMouseEvent *event) { event->accept(); }
void TopBar::mouseMoveEvent(QMouseEvent *event) { event->accept(); }
void TopBar::mouseReleaseEvent(QMouseEvent *event) { event->accept(); }

bool TopBar::eventFilter(QObject *object, QEvent *event) {
  /* 1.6.2: drag the bar by its menu button or any empty part of it; a
     click on the menu button opens the menu. Locked bars only click. */
  if (object == bar_) {
    if (event->type() == QEvent::MouseButtonPress) {
      QMouseEvent *e = static_cast<QMouseEvent *>(event);
      const QString id = bar_->itemAt(e->pos());
      if (e->button() == Qt::LeftButton && (id.isEmpty() || id == QLatin1String("menu"))) {
        canMoveTopbar = true;
        positionChanged = false;
        dragOnMenu_ = id == QLatin1String("menu");
        dragStartGlobal = e->globalPos();
        dragWindowStart = pos();
        if (hideAnim_) hideAnim_->stop();
      }
    } else if (event->type() == QEvent::MouseMove) {
      if (canMoveTopbar) {
        QMouseEvent *e = static_cast<QMouseEvent *>(event);
        const QPoint delta = e->globalPos() - dragStartGlobal;
        if (!positionChanged && delta.manhattanLength() > 3 && !cfg_.locked) {
          positionChanged = true;
          bar_->setCursor(Qt::ClosedHandCursor);
        }
        if (positionChanged) move(dragWindowStart + delta);
      }
    } else if (event->type() == QEvent::MouseButtonRelease) {
      QMouseEvent *e = static_cast<QMouseEvent *>(event);
      if (e->button() == Qt::LeftButton && canMoveTopbar) {
        canMoveTopbar = false;
        bar_->setCursor(Qt::ArrowCursor);
        if (!positionChanged) {
          if (dragOnMenu_) on_buttonIcon_clicked();
        } else {
          homePos_ = pos();
          hidden_ = 0;
          dockAnchor_ = -1;
          if (cfg_.dock != QLatin1String("float")) placeBar(false);
          gSettings->setTopBarWindowPosition(homePos_);
        }
        positionChanged = false;
      }
    }
    return false;
  }
  return QObject::eventFilter(object, event);
}

void TopBar::on_buttonSetLayout_clicked() {
  QRect r;
  if (bar_) {
    r = bar_->itemRect(QStringLiteral("layout"));
    if (!r.isValid() || r.width() < 8) r = bar_->itemRect(QStringLiteral("mode"));
    if (!r.isValid() || r.width() < 8) r = bar_->itemRect(QStringLiteral("menu"));
  }
  QPoint point = bar_ && r.isValid() ? bar_->mapToGlobal(QPoint(r.left(), r.bottom() + 4))
                                     : mapToGlobal(QPoint(0, height() + 4));
  if (collapseTimer_) collapseTimer_->stop();
  layoutMenu->exec(point);
  if (collapseTimer_ && (compactMode_ || cfg_.mode == QLatin1String("autohide"))) collapseTimer_->start();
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
    connect(settingsDialog, &SettingsDialog::topBarSettingsRequested, this, &TopBar::openTopBarSettings);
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
