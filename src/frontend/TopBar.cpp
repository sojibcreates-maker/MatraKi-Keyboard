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
#include "ThemeManager.h"
#include "ui_TopBar.h"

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

#ifdef _WIN32
  WinInputEngine::instance().start(DatabasePath(), gSettings->getLayoutPath());
  WinInputEngine::instance().setBanglaMode(true);
  connect(&WinInputEngine::instance(), &WinInputEngine::modeChanged, this, [this](bool) { updateTrayState(); });

  /* Remember which app the user is typing in, for voice typing auto-paste. */
  WinIntegration::startForegroundTracking();

  /* Ctrl+Shift+Space: start / stop voice typing from any application. */
  voiceHotkey = new GlobalHotkey(this);
  connect(voiceHotkey, &GlobalHotkey::activated, this, &TopBar::toggleVoiceTypingHotkey);
  if (!voiceHotkey->registerHotkey(GlobalHotkey::Control | GlobalHotkey::Shift, 0x20 /* VK_SPACE */)) {
    qWarning("MatraKi: Ctrl+Shift+Space is already used by another application");
  }
#endif
  updateTrayState();

  // Automatic background update check linked with GitHub Releases & GitHub Pages
  QTimer::singleShot(3500, this, [=]() {
    if (gSettings->getUpdateCheck()) {
      checkForUpdate(true);
    }
  });
  QTimer *periodicUpdateTimer = new QTimer(this);
  connect(periodicUpdateTimer, &QTimer::timeout, this, [=]() {
    if (gSettings->getUpdateCheck()) {
      checkForUpdate(true);
    }
  });
  periodicUpdateTimer->start(4 * 60 * 60 * 1000); // Check every 4 hours
}

TopBar::~TopBar() {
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
  if (updater) {
    updater->setModuleVersion(QStringLiteral("https://sojibcreates-maker.github.io/MatraKi-Keyboard/updates.json"),
                              PROJECT_VERSION);
  }
  MatraKiUpdater::check(this, silent);
}

/* ------------------------------------------------------------------ */
/*  Theme                                                             */
/* ------------------------------------------------------------------ */

void TopBar::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();

  updateBarScale();
  const qreal k = barScale_;
  const qreal dpr = barDpr_;

  this->setStyleSheet(ThemeManager::instance().topBarStyle(k));

  /* Brand mark on the leading button. Icons are rendered at exactly the
     logical size of their button's iconSize (no implicit rescaling) and in
     device pixels, so they are complete and sharp at any scale. */
  ui->buttonIcon->setIcon(QIcon(MatraKiLogo::render(34 * k, p.brand, p.danger, QColor(), 0, dpr)));

  /* Toolbar icons. */
  const QColor iconColor = p.icon;
  ui->buttonVoice->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Mic, p.accent, 20 * k, dpr)));
  ui->buttonSettings->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Settings, iconColor, 20 * k, dpr)));
  ui->buttonViewLayout->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::KeyboardShow, iconColor, 20 * k, dpr)));
  ui->buttonSetLayout->setIcon(QIcon(MatraKiIcons::combined(
      {{MatraKiIcons::Keyboard, 20}, {MatraKiIcons::ChevronDown, 12}}, iconColor, 2, k, dpr)));
  ui->buttonShutdown->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, iconColor, 18 * k, dpr)));

  applyMetrics();

  /* Hairlines between the toolbar groups. */
  const QString line = QStringLiteral("background-color: %1; border: none;").arg(p.border);
  ui->separator1Line->setStyleSheet(line);
  ui->separator2Line->setStyleSheet(line);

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
  const qreal k = barScale_;
  auto S = [k](int v) { return qMax(1, qRound(v * k)); };
  auto fix = [&](QWidget *w, int width, int height) {
    if (w) w->setFixedSize(S(width), S(height));
  };

  if (QBoxLayout *root = qobject_cast<QBoxLayout *>(centralWidget()->layout())) {
    root->setContentsMargins(S(12), S(8), S(12), S(8));
    root->setSpacing(S(4));
  }
  if (ui->brandTextLayout) ui->brandTextLayout->setContentsMargins(S(2), 0, 0, 0);

  fix(ui->buttonIcon, 40, 40);
  ui->buttonIcon->setIconSize(QSize(S(34), S(34)));

  QPushButton *buttons[] = {ui->buttonSetLayout, ui->buttonViewLayout, ui->buttonVoice,
                            ui->buttonSettings, ui->buttonShutdown};
  for (QPushButton *b : buttons) {
    fix(b, 46, 40);
    b->setIconSize(QSize(S(20), S(20)));
  }
  /* Keyboard + chevron artwork: (20 + 2 + 12) x 20. */
  ui->buttonSetLayout->setIconSize(QSize(qCeil(34 * k), S(20)));
  ui->buttonShutdown->setIconSize(QSize(S(18), S(18)));

  QFrame *separators[] = {ui->separator1, ui->separator2};
  QFrame *lines[] = {ui->separator1Line, ui->separator2Line};
  for (int i = 0; i < 2; ++i) {
    fix(separators[i], 17, 22);
    if (lines[i]) lines[i]->setFixedSize(1, S(22));
    if (QLayout *l = separators[i]->layout()) {
      for (int j = 0; j < l->count(); ++j) {
        if (QSpacerItem *sp = l->itemAt(j)->spacerItem()) {
          sp->changeSize(S(8), S(20), QSizePolicy::Fixed, QSizePolicy::Minimum);
        }
      }
      l->invalidate();
    }
  }

  ui->lblBrand->setMinimumWidth(S(84));
  ui->lblBrandSub->setMinimumWidth(S(84));

  /* Fixed bar size: the designed 434 x 56 physical pixels. (The layout is
     deliberately not measured here: doing so polishes the labels before the
     new style sheet reaches them and left the title in the old colour.) */
  const QSize want(S(434), S(56));
  if (size() != want || minimumSize() != want || maximumSize() != want) setFixedSize(want);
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
  layoutMenu->setRowWidth(268);
  layoutMenu->setStyleSheet(ThemeManager::instance().popupMenuStyle());

  /* ---- Logo menu ---- */
  iconMenu = new MatraKiMenu(QStringLiteral("মাত্রা-কী"), this);
  iconMenu->setRowWidth(288);
  iconMenu->setStyleSheet(ThemeManager::instance().iconMenuStyle());

  iconMenuLayout = iconMenu->addRow(
      QStringLiteral("বর্তমান কীবোর্ড লেআউট সম্পর্কে"),
      MatraKiIcons::pixmap(MatraKiIcons::Keyboard, p.icon, 18));
  connect(iconMenuLayout, &QAction::triggered, this, &TopBar::iconMenuLayout_clicked);

  iconMenuAbout = iconMenu->addRow(
      QStringLiteral("মাত্রা-কী সম্পর্কে"),
      MatraKiIcons::pixmap(MatraKiIcons::Info, p.icon, 18));
  connect(iconMenuAbout, &QAction::triggered, this, &TopBar::iconMenuAbout_clicked);

  iconMenu->addSeparatorRow();

  iconMenuWebsite = iconMenu->addRow(
      QStringLiteral("অফিসিয়াল ওয়েবসাইট"),
      MatraKiIcons::pixmap(MatraKiIcons::World, p.icon, 18),
      QStringLiteral("লাইভ কীবোর্ড"));
  connect(iconMenuWebsite, &QAction::triggered, this, [=]() {
    QDesktopServices::openUrl(QUrl(WEBSITE_URL));
  });

  iconMenuHarper = iconMenu->addToggleRow(
      QStringLiteral("হার্পার ব্যাকরণ ও বানান যাচাই"),
      MatraKiIcons::pixmap(MatraKiIcons::SpellCheck, p.icon, 18), harperToggle);
  connect(harperToggle, &MatraKiToggle::toggled, this, [this](bool on) {
    harperDialog->setHarperEnabled(on);
  });

  QAction *iconMenuBijoy = iconMenu->addRow(
      QStringLiteral("বিজয় ↔ ইউনিকোড কনভার্টার"),
      MatraKiIcons::pixmap(MatraKiIcons::Keyboard, p.accent, 18),
      QStringLiteral("নতুন"));
  connect(iconMenuBijoy, &QAction::triggered, this, [this]() {
    if (!bijoyDialog) {
      bijoyDialog = new BijoyConverterDialog(this);
    }
    bijoyDialog->show();
    bijoyDialog->raise();
    bijoyDialog->activateWindow();
  });

  QAction *iconMenuVoice = iconMenu->addRow(
      QStringLiteral("ভয়েস টাইপিং (Voice Typing)"),
      MatraKiIcons::pixmap(MatraKiIcons::Mic, p.accent, 18),
      QStringLiteral("🎤 বাংলা/ইংরেজি"));
  connect(iconMenuVoice, &QAction::triggered, this, &TopBar::openVoiceTyping);

  iconMenuOnTray = iconMenu->addRow(
      QStringLiteral("সিস্টেম ট্রেতে লুকান"),
      MatraKiIcons::pixmap(MatraKiIcons::ChevronDown, p.icon, 18),
      QStringLiteral("Hide to tray"));
  connect(iconMenuOnTray, &QAction::triggered, this, &TopBar::iconMenuOnTray_clicked);

  iconMenu->addSeparatorRow();

  iconMenuDonate = iconMenu->addRow(
      QStringLiteral("সহায়তা ও ডোনেশন"),
      MatraKiIcons::pixmap(MatraKiIcons::Heart, p.danger, 18));
  connect(iconMenuDonate, &QAction::triggered, this, &TopBar::iconMenuDonate_clicked);

  iconMenuUpdate = iconMenu->addRow(
      QStringLiteral("আপডেট চেক করুন"),
      MatraKiIcons::pixmap(MatraKiIcons::Refresh, p.icon, 18));
  connect(iconMenuUpdate, &QAction::triggered, this, [=]() {
    checkForUpdate(false);
  });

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
#endif

  trayMenuVoice = trayMenu->addAction(QStringLiteral("ভয়েস টাইপিং"));
#ifdef _WIN32
  trayMenuVoice->setText(QStringLiteral("ভয়েস টাইপিং (Ctrl+Shift+Space)"));
#endif
  connect(trayMenuVoice, &QAction::triggered, this, &TopBar::openVoiceTyping);

  QAction *traySettings = trayMenu->addAction(QStringLiteral("সেটিংস"));
  connect(traySettings, &QAction::triggered, this, &TopBar::on_buttonSettings_clicked);

#ifdef _WIN32
  trayMenuAutoStart = trayMenu->addAction(QStringLiteral("Windows চালু হলে মাত্রা-কী চালু করুন"));
  trayMenuAutoStart->setCheckable(true);
  connect(trayMenuAutoStart, &QAction::triggered, this, [this](bool on) {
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
  connect(tray, &QSystemTrayIcon::activated, this, [this](QSystemTrayIcon::ActivationReason reason) {
    if (reason == QSystemTrayIcon::Trigger) {
      if (isVisible()) iconMenuOnTray_clicked();
      else restoreFromTray();
    } else if (reason == QSystemTrayIcon::DoubleClick) {
      openVoiceTyping();
    }
  });
  tray->show();
}

void TopBar::updateTrayState() {
  QString mode;
#ifdef _WIN32
  const bool bangla = WinInputEngine::instance().isBanglaMode();
  mode = bangla ? QStringLiteral("বাংলা") : QStringLiteral("English");
  if (trayMenuBangla) trayMenuBangla->setChecked(bangla);
  if (trayMenuAutoStart) trayMenuAutoStart->setChecked(WinIntegration::isAutoStartEnabled());
#endif
  const bool listening = voiceDialog && voiceDialog->isRecording();
  if (trayMenuVoice) {
    QString label = listening ? QStringLiteral("ভয়েস টাইপিং থামান") : QStringLiteral("ভয়েস টাইপিং");
#ifdef _WIN32
    label += QStringLiteral(" (Ctrl+Shift+Space)");
#endif
    trayMenuVoice->setText(label);
  }
  if (tray) {
    QString tip = QStringLiteral("MatraKi Keyboard v%1").arg(QStringLiteral(PROJECT_VERSION));
    if (!mode.isEmpty()) tip += QStringLiteral("\n") + mode;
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
  VoiceTypingDialog *dlg = ensureVoiceDialog();
  /* The toolbar never takes focus, so the foreground window is still the
     app the user was typing in. */
  dlg->setTargetWindow(WinIntegration::lastExternalWindow());
  showDialog(dlg);
}

void TopBar::toggleVoiceTypingHotkey() {
  VoiceTypingDialog *dlg = ensureVoiceDialog();
  quintptr target = WinIntegration::foregroundWindow();
  if (!target || WinIntegration::isOwnWindow(target)) target = WinIntegration::lastExternalWindow();
  dlg->toggleHotkeySession(target);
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
      MatraKiIcons::pixmap(MatraKiIcons::Download, p.icon, 18));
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
        name, MatraKiIcons::pixmap(MatraKiIcons::Keyboard, p.icon, 18));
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
      if (layoutViewer) layoutViewer->refreshLayoutViewer();
    });
  }
}

void TopBar::selectLayout(const QString &name) {
  gLayout->setLayout(name);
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
  QPoint point = ui->buttonSetLayout->mapToGlobal(QPoint(0, ui->buttonSetLayout->height() + 4));
  layoutMenu->exec(point);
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
  openVoiceTyping();
}

void TopBar::on_buttonSettings_clicked() {
  if (!settingsDialog) {
    settingsDialog = new SettingsDialog(Q_NULLPTR);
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
