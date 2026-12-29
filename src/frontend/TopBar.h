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

#ifndef TOPBAR_H
#define TOPBAR_H

#include <QMainWindow>
#include "MatraKiUpdater.h"

namespace Ui {
class TopBar;
}

class QActionGroup;

class QAction;
class AutoUpdater;
class QPushButton;
class QTimer;

class MatraKiMenu;

class MatraKiToggle;

class QSystemTrayIcon;

class LayoutViewer;

class AboutDialog;

class AboutFile;

class SettingsDialog;

class AutoCorrectDialog;

class HarperDialog;

class BijoyConverterDialog;

class VoiceTypingDialog;

class QSimpleUpdater;

class GlobalHotkey;

class DirectVoiceTyping;

class QTimer;

class ClipboardPanel;

class SymbolPicker;

class SelectionConverter;

class ShortcutsDialog;

class TopBar : public QMainWindow {
Q_OBJECT

public:
  explicit TopBar(QWidget *parent = nullptr);

  ~TopBar() override;

  /* Developer UI previews (MATRAKI_UI_SHOTS) grab the real layout picker. */
  MatraKiMenu *previewLayoutMenu() const { return layoutMenu; }

  /* Developer previews only. */
  void previewToggleLanguage() { toggleLanguage(); }

public slots:
  /* Show the toolbar again (tray click, second launch). */
  void restoreFromTray();

  /* Open the voice typing panel / start-stop it from the global hotkey. */
  void openVoiceTyping();
  void toggleVoiceTypingHotkey();
  /* Mic button / shortcut: direct typing at the cursor (default) or the
     notepad, as chosen in Settings. */
  void toggleVoice();
  /* Re-read the voice settings (shortcut, mode) after Settings saved. */
  void reloadVoiceSettings();
  /* Show / hide the "MatraKi · বাংলা কীবোর্ড" text next to the logo. */
  void setBrandTextVisible(bool visible);

  /* 1.4.0 tools. */
  void openClipboardHistory();
  void openSymbolPicker();
  void openShortcuts();
  void openWelcome();
  void convertSelection(int mode);  // SelectionConverter::Mode
  /* Re-register the tool shortcuts / apply switches after Settings saved. */
  void reloadToolSettings();

protected:
  void closeEvent(QCloseEvent *event) override;

  bool eventFilter(QObject *object, QEvent *event) override;

  void mousePressEvent(QMouseEvent *event) override;

  void mouseMoveEvent(QMouseEvent *event) override;

  void mouseReleaseEvent(QMouseEvent *event) override;

  void showEvent(QShowEvent *event) override;

private slots:

  void layoutMenuInstall_clicked();

  void iconMenuLayout_clicked();

  void iconMenuHarper_clicked();

  void iconMenuAbout_clicked();

  void iconMenuDonate_clicked();

  void iconMenuOnTray_clicked();

  void trayMenuRestore_clicked();

  void on_buttonIcon_clicked();

  void on_buttonSetLayout_clicked();

  void on_buttonShutdown_clicked();

  void on_buttonViewLayout_clicked();

  void on_buttonVoice_clicked();

  void on_buttonSettings_clicked();

  void applyTheme();

private:
  Ui::TopBar *ui;
  bool canMoveTopbar = false;
  bool positionChanged = false;
  int pressedMouseX = 0, pressedMouseY = 0;
  QPoint dragStartGlobal;
  QPoint dragWindowStart;
  QSystemTrayIcon *tray = nullptr;
  QSimpleUpdater *updater = nullptr;
  GlobalHotkey *voiceHotkey = nullptr;
  QList<GlobalHotkey *> toolHotkeys;
  ClipboardPanel *clipPanel = nullptr;
  SymbolPicker *symbolPicker = nullptr;
  SelectionConverter *selectionConverter = nullptr;
  ShortcutsDialog *shortcutsDialog = nullptr;
  QAction *iconMenuClipboard = nullptr;
  QAction *iconMenuSymbols = nullptr;
  QAction *trayMenuClipboard = nullptr;
  QAction *trayMenuSymbols = nullptr;
  /* Per-app language memory (Windows). */
  /* 1.5.0: Bangla/English switch on the bar and in the tray. */
  QPushButton *buttonMode = nullptr;
  bool modeBangla_ = true;
  void toggleLanguage();
  void updateModeUi(bool bangla);
  QIcon trayIconFor(bool bangla) const;
  QTimer *updateTimer_ = nullptr;
  QString currentApp_;
  bool autoSwitching_ = false;
  void onForegroundApp(quintptr hwnd);
  void onLanguageModeChanged(bool bangla);

  /* Dialogs (heavy ones are created on first use) */
  AboutDialog *aboutDialog = nullptr;
  LayoutViewer *layoutViewer = nullptr;
  SettingsDialog *settingsDialog = nullptr;
  HarperDialog *harperDialog = nullptr;
  BijoyConverterDialog *bijoyDialog = nullptr;
  VoiceTypingDialog *voiceDialog = nullptr;
  DirectVoiceTyping *directVoice = nullptr;
  QTimer *voicePulse = nullptr;
  bool voicePulseOn = false;
  void setVoiceActive(bool active);
  void styleVoiceButton();

  /* Layout Popup Menu */
  MatraKiMenu *layoutMenu = nullptr;
  /* Icon Button Popup Menu */
  MatraKiMenu *iconMenu = nullptr;
  QAction *iconMenuOnTray = nullptr;
  QAction *iconMenuLayout = nullptr;
  QAction *iconMenuAbout = nullptr;
  QAction *iconMenuHarper = nullptr;
  QAction *iconMenuWebsite = nullptr;
  QAction *iconMenuDonate = nullptr;
  QAction *iconMenuUpdate = nullptr;
  MatraKiToggle *harperToggle = nullptr;

  /* Compact toolbar metrics: the bar keeps the physical size it has at
     100 % display scaling, whatever the Windows scale factor is. */
  qreal barScale_ = 1.0;
  qreal barDpr_ = 1.0;
  bool screenHooked_ = false;
  int lastDark_ = -1;
  void updateBarScale();
  void applyMetrics();
  void selectLayout(const QString &name);

  /* Tray Popup Menu */
  QMenu *trayMenu = nullptr;
  QAction *trayMenuRestore = nullptr;
  QAction *trayMenuBangla = nullptr;
  QAction *trayMenuVoice = nullptr;
  QAction *trayMenuNotepad = nullptr;
  QAction *trayMenuAutoStart = nullptr;

  LayoutViewer *ensureLayoutViewer();
  VoiceTypingDialog *ensureVoiceDialog();
  void updateTrayState();
  void showDialog(QWidget *dialog);

  void SetupTopBar();

  void SetupPopupMenus();

  void SetupTrayIcon();

  void checkForUpdate(bool silent = false);
  void backgroundUpdateCheck();
  void openPendingUpdate();
  MatraKiRelease pendingRelease_;
  AutoUpdater *autoUpdater_ = nullptr;

  void RefreshLayouts();

  void DataMigration();

  /* Re-tint every icon of the toolbar and of the logo menu. */
  void refreshMenuIcons();
};

#endif // TOPBAR_H
