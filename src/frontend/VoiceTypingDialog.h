/*
 *  MatraKi Keyboard — Voice Notepad (long dictation window)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Since 1.3.2 everyday voice typing happens directly at the cursor
 *  (DirectVoiceTyping). This window stays for long dictation: text is
 *  collected in an editor and, with auto-paste on (default), also sent to
 *  the app the user came from.
 */

#ifndef VOICETYPINGDIALOG_H
#define VOICETYPINGDIALOG_H

#include <QDialog>
#include <QStringList>

class QCheckBox;
class QComboBox;
class QLabel;
class QPlainTextEdit;
class QProgressBar;
class QPushButton;
class QTimer;
class MatraKiLogo;
class VoiceRecognizer;

class VoiceTypingDialog : public QDialog {
  Q_OBJECT
public:
  explicit VoiceTypingDialog(QWidget *parent = nullptr);
  ~VoiceTypingDialog() override;

  bool isRecording() const;

  /* Remember the window the user was typing in (Windows HWND as integer). */
  void setTargetWindow(quintptr hwnd);

  /* Start listening without stealing focus, with auto-paste; again stops. */
  void toggleHotkeySession(quintptr targetHwnd);

  QString language() const;
  void setLanguage(const QString &code);

public slots:
  void startRecording();
  void stopRecording();
  void toggleRecording();

signals:
  void recordingChanged(bool recording);

protected:
  void closeEvent(QCloseEvent *event) override;
  void moveEvent(QMoveEvent *event) override;

private slots:
  void applyTheme();
  void copyResult();
  void pasteToActiveApp();
  void clearText();
  void pumpPasteQueue();

private:
  void appendRecognizedText(const QString &text);
  void setStatus(const QString &text, bool error = false);
  void showError(const QString &text, bool offerPrivacySettings);
  void updateRecordButton();
  void saveState();

  VoiceRecognizer *rec_ = nullptr;

  QWidget *card_ = nullptr;
  QLabel *logoLabel_ = nullptr;
  QLabel *lblTitle_ = nullptr;
  QLabel *lblSub_ = nullptr;
  QPushButton *btnClose_ = nullptr;
  QComboBox *comboLang_ = nullptr;
  QPushButton *btnRecord_ = nullptr;
  QCheckBox *chkAutoType_ = nullptr;
  QLabel *lblStatus_ = nullptr;
  QPushButton *btnPrivacy_ = nullptr;
  QProgressBar *levelBar_ = nullptr;
  QLabel *lblHotkey_ = nullptr;
  QPlainTextEdit *editResult_ = nullptr;
  QPushButton *btnPaste_ = nullptr;
  QPushButton *btnCopy_ = nullptr;
  QPushButton *btnClear_ = nullptr;

  quintptr targetHwnd_ = 0;
  QStringList pasteQueue_;
  bool pasteBusy_ = false;
  QTimer *elapsedTimer_ = nullptr;
  int elapsedSec_ = 0;
  bool hotkeySession_ = false;
  bool errorShown_ = false;
};

#endif // VOICETYPINGDIALOG_H
