/*
 *  MatraKi Keyboard — Real-Time Live Voice Typing Dialog (Onyx Design System)
 *  Supports continuous VAD-segmented live Bangla (bn-BD) & English (en-US)
 *  Native capture (Qt Multimedia) + asynchronous recognition (Qt Network),
 *  no Python, no ffmpeg.
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef VOICETYPINGDIALOG_H
#define VOICETYPINGDIALOG_H

#include <QByteArray>
#include <QDialog>
#include <QMap>
#include <QStringList>
#include <QVector>

class QAudioInput;
class QProcess;
class QCheckBox;
class QComboBox;
class QIODevice;
class QLabel;
class QNetworkAccessManager;
class QNetworkReply;
class QPlainTextEdit;
class QProgressBar;
class QPushButton;
class QTimer;
class MatraKiLogo;

class VoiceTypingDialog : public QDialog {
  Q_OBJECT
public:
  explicit VoiceTypingDialog(QWidget *parent = nullptr);
  ~VoiceTypingDialog() override;

  bool isRecording() const { return recording_; }

  /* Remember the window the user was typing in (Windows HWND as integer),
     so auto-paste and "paste to app" go back to it. */
  void setTargetWindow(quintptr hwnd);

  /* Global hotkey entry point: start listening without stealing focus from
     the current app, with auto-paste on; a second call stops. */
  void toggleHotkeySession(quintptr targetHwnd);

  /* Language code ("bn-BD" / "en-US"). */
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
  void onTimerTick();
  void onAudioReady();
  void onReplyFinished(QNetworkReply *reply);
  void copyResult();
  void pasteToActiveApp();
  void clearText();
  void pumpPasteQueue();

private:
  void appendRecognizedText(const QString &text);
  void processPcm16(const qint16 *samples, int count);
  void convertAndProcess(const QByteArray &raw);
  void handleFrame(const qint16 *frame, int count);
  void submitUtterance();
  void flushResultsInOrder();
  void setStatus(const QString &text, bool error = false);
  void showError(const QString &text, bool offerPrivacySettings);
  void updateRecordButton();
  void saveState();

  QWidget *card_ = nullptr;
  MatraKiLogo *logo_ = nullptr;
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

  /* Capture: Qt Multimedia when available, `arecord` on Linux builds
     without it. The device format is normalised to 16 kHz mono s16. */
  enum SampleKind { S16, S32, F32, U8 };
  void onAudioFailure(bool permissionLike);
  QAudioInput *audio_ = nullptr;
  QProcess *recorder_ = nullptr;
  QIODevice *audioDev_ = nullptr;
  int inRate_ = 16000;
  int inChannels_ = 1;
  SampleKind inKind_ = S16;
  bool inBigEndian_ = false;
  bool fastPath_ = false;
  QVector<float> monoIn_;
  double resamplePos_ = 0.0;
  QVector<qint16> pcm16_;     // 16 kHz mono samples waiting to form a frame
  qint64 capturedSamples_ = 0;
  int peakSinceStart_ = 0;

  /* Voice activity detection */
  QByteArray utterance_;
  QByteArray preRoll_;
  bool speaking_ = false;
  int quietFrames_ = 0;
  int utterFrames_ = 0;
  double noiseFloor_ = 120.0;

  /* Recognition */
  QNetworkAccessManager *nam_ = nullptr;
  int nextSeq_ = 0;
  int nextToEmit_ = 0;
  int pending_ = 0;
  QMap<int, QString> results_;
  bool networkErrorShown_ = false;

  /* Auto paste */
  quintptr targetHwnd_ = 0;
  QStringList pasteQueue_;
  bool pasteBusy_ = false;

  QTimer *elapsedTimer_ = nullptr;
  int elapsedSec_ = 0;
  bool recording_ = false;
  bool hotkeySession_ = false;
};

#endif // VOICETYPINGDIALOG_H
