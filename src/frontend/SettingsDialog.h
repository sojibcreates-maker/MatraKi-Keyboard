/*
 *  MatraKi Keyboard
 *  Settings — Onyx Design System
 *  Copyright (C) 2016-2018 Muhammad Mominul Huque <mominul2082@gmail.com>
 *  Copyright (C) 2026 Md Sojib Hossain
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

#ifndef SETTINGSDIALOG_H
#define SETTINGSDIALOG_H

#include <QDialog>

class MatraKiToggle;

class AutoCorrectDialog;

class QLabel;
class QProgressBar;
class QPushButton;

namespace Ui {
class SettingsDialog;
}

/**
 * Settings hosts every configurable option of the MatraKi engine, grouped
 * into three onyx cards: phonetic & AI typing, general interface and the
 * fixed keyboard layout behaviour.
 */
class QComboBox;
class QSpinBox;
class QLabel;
class HotkeyEdit;
class MyWordsDialog;
class SnippetsDialog;

class SettingsDialog : public QDialog {
  Q_OBJECT

public:
  explicit SettingsDialog(QWidget *parent = nullptr);
  ~SettingsDialog() override;

  /* Re-read every value from the persistent settings store. */
  void updateSettings();

  /* Cancel live appearance previews when the dialog is dismissed. */
  void reject() override;

public slots:
  void applyTheme();

signals:
  /* Saved: voice shortcut / mode / method changed. */
  void voiceSettingsChanged();
  /* Saved: toolbar appearance options changed. */
  void interfaceSettingsChanged();
  /* Saved: shortcuts / smart tools changed (1.4.0). */
  void toolSettingsChanged();
  /* "সব শর্টকাট" pressed. */
  void showShortcutsRequested();
  /* "এখন চেক করুন" (1.5.0 update card). */
  void checkUpdatesRequested();
  /* 1.6.2: «টপবার» row → Settings › টপবার. */
  void topBarSettingsRequested();
  /* 1.6.0: a tool window changed something the toolbar shows (look,
     restored backup, new layout, online switches). */
  void advancedChanged();

protected:
  void showEvent(QShowEvent *event) override;
  void closeEvent(QCloseEvent *event) override;
  bool eventFilter(QObject *watched, QEvent *event) override;

private slots:

  void on_btnCloseIcon_clicked();
  void handleThemeModeChanged(int index);
  void saveSettings();

private:
  Ui::SettingsDialog *ui;
  AutoCorrectDialog *autoCorrectDialog;

  MatraKiToggle *m_suggestionPhonetic = nullptr;
  MatraKiToggle *m_includeEnglish = nullptr;
  MatraKiToggle *m_enterClose = nullptr;
  MatraKiToggle *m_updateCheck = nullptr;
  MatraKiToggle *m_suggestionFixed = nullptr;
  MatraKiToggle *m_autoVowel = nullptr;
  MatraKiToggle *m_autoChandra = nullptr;
  MatraKiToggle *m_oldReph = nullptr;
  MatraKiToggle *m_karJoining = nullptr;
  MatraKiToggle *m_numberpad = nullptr;
  MatraKiToggle *m_autoStart = nullptr;  // Windows only
  MatraKiToggle *m_brandText = nullptr;

  /* Voice typing card (1.3.2). */
  QComboBox *m_voiceLang = nullptr;
  QComboBox *m_voiceMode = nullptr;
  QComboBox *m_voiceMethod = nullptr;
  QComboBox *m_voiceHotkey = nullptr;
  QComboBox *m_voiceAutoStop = nullptr;
  MatraKiToggle *m_voiceSound = nullptr;
  void buildVoiceCard();
  MatraKiToggle *m_voiceConsent = nullptr;
  /* 1.7.0 offline voice typing (tinyasr): engine + model download. */
  QComboBox *m_voiceEngine = nullptr;
  QLabel *m_asrStatus = nullptr;
  QProgressBar *m_asrProgress = nullptr;
  QPushButton *m_asrDownload = nullptr;
  QPushButton *m_asrDelete = nullptr;
  QString m_asrError;
  void updateAsrUi();

  /* Smart tools card (1.4.0): global shortcuts + switches. */
  QList<HotkeyEdit *> m_hotkeys;
  QLabel *m_hotkeyError = nullptr;
  MatraKiToggle *m_perApp = nullptr;
  MatraKiToggle *m_learnWords = nullptr;
  MatraKiToggle *m_clipboard = nullptr;
  /* 1.5.0 */
  QComboBox *m_toggleKey = nullptr;
  MatraKiToggle *m_nextWord = nullptr;
  MatraKiToggle *m_candVertical = nullptr;
  MatraKiToggle *m_autoInstall = nullptr;
  QComboBox *m_uiSize = nullptr;
  MyWordsDialog *m_myWords = nullptr;
  SnippetsDialog *m_snippets = nullptr;
  bool m_packaged = false;
  int m_startupState = -1;  // packaged build: StartupTask state
  void buildToolsCard();
  /* 1.6.0 card */
  void buildV160Card();
  QComboBox *m_topbarMode = nullptr;
  MatraKiToggle *m_recentSentences = nullptr;
  MatraKiToggle *m_spell = nullptr;
  MatraKiToggle *m_oskOnStart = nullptr;
  bool validateHotkeys();

  /* Build the switch widgets and drop them into their placeholders. */
  void buildToggles();

  /* Attach a switch to a placeholder slot from the designer file. */
  MatraKiToggle *installToggle(QWidget *slot, bool checked);

  void syncToggle(MatraKiToggle *toggle, bool value);
};

#endif // SETTINGSDIALOG_H
