/*
 *  MatraKi Keyboard — Real-Time Live Voice Typing Dialog (Onyx Design System)
 *  Supports continuous VAD-segmented live Bangla (bn-BD) & English (en-US)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef VOICETYPINGDIALOG_H
#define VOICETYPINGDIALOG_H

#include <QDialog>

class QCheckBox;
class QComboBox;
class QLabel;
class QPlainTextEdit;
class QProcess;
class QPushButton;
class QTimer;
class MatraKiLogo;

class VoiceTypingDialog : public QDialog {
  Q_OBJECT
public:
  explicit VoiceTypingDialog(QWidget *parent = nullptr);
  ~VoiceTypingDialog() override;

private slots:
  void applyTheme();
  void toggleRecording();
  void onTimerTick();
  void onStreamOutput();
  void onStreamFinished(int exitCode);
  void copyResult();
  void pasteToActiveApp();
  void clearText();

private:
  void startLiveStream();
  void stopLiveStream();
  void appendRecognizedText(const QString &text);

  QWidget *card_ = nullptr;
  MatraKiLogo *logo_ = nullptr;
  QLabel *lblTitle_ = nullptr;
  QLabel *lblSub_ = nullptr;
  QPushButton *btnClose_ = nullptr;

  QComboBox *comboLang_ = nullptr;
  QPushButton *btnRecord_ = nullptr;
  QCheckBox *chkAutoType_ = nullptr;
  QLabel *lblStatus_ = nullptr;
  QPlainTextEdit *editResult_ = nullptr;

  QPushButton *btnPaste_ = nullptr;
  QPushButton *btnCopy_ = nullptr;
  QPushButton *btnClear_ = nullptr;

  QProcess *streamProc_ = nullptr;
  QTimer *elapsedTimer_ = nullptr;
  int elapsedSec_ = 0;
  bool recording_ = false;
  QString stdoutBuf_;
};

#endif // VOICETYPINGDIALOG_H
