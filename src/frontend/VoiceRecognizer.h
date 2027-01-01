/*
 *  MatraKi Keyboard — Native speech capture + recognition engine
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Shared by the direct-typing pill and the voice notepad:
 *   1. the default microphone is captured with QAudioInput (or `arecord`
 *      on Linux builds without Qt Multimedia) and converted to
 *      16 kHz / mono / s16;
 *   2. an RMS voice-activity detector with an adaptive noise floor cuts the
 *      stream into phrases (speech followed by ~0.7 s of silence);
 *   3. each phrase is POSTed asynchronously to Google's free speech
 *      endpoint; results are emitted strictly in the order spoken.
 *  1.7.0: or, when the engine resolves to offline (Settings › voice:
 *  «অটো» with the Bangla model downloaded, or «অফলাইন»), all audio streams
 *  to tinyasr on its own thread (OfflineAsr.h): finished sentences come as
 *  textReady(), the open sentence as partialText(). «অফলাইন» without the
 *  model downloads it first (modelProgress), then starts listening.
 *  Nothing blocks the UI thread.
 */

#ifndef VOICERECOGNIZER_H
#define VOICERECOGNIZER_H

#include <QByteArray>
#include <QList>
#include <QMap>
#include <QMetaObject>
#include <QObject>
#include <QVector>

class QAudioInput;
class QIODevice;
class QNetworkAccessManager;
class QNetworkReply;
class QProcess;
class QTimer;

class VoiceRecognizer : public QObject {
  Q_OBJECT
public:
  explicit VoiceRecognizer(QObject *parent = nullptr);
  ~VoiceRecognizer() override;

  bool isListening() const { return listening_; }
  bool isSpeaking() const { return speaking_; }
  int pendingCount() const { return pending_; }
  int elapsedSeconds() const { return elapsedSec_; }
  /* 1.7.0: this session runs on the offline engine. */
  bool isOffline() const { return offline_; }
  /* Waiting for the offline model download before capture starts. */
  bool isPreparing() const { return preparing_; }

  /* "bn-BD" / "en-US"; applies to phrases submitted from now on. */
  void setLanguage(const QString &code) { language_ = code; }
  QString language() const { return language_; }

  /* Silence that ends a phrase, in milliseconds (default 700). */
  void setPhraseEndMs(int ms);

public slots:
  bool start();
  void stop();

signals:
  void started();
  /* Capture stopped; replies for already submitted phrases may follow. */
  void stopped();
  void levelChanged(int percent);       // 0..100, roughly logarithmic
  void speechStarted();                 // VAD detected the start of a phrase
  void phraseSubmitted();               // a phrase was sent for recognition
  void textReady(const QString &text);  // recognised text, in spoken order
  void idle();                          // capture stopped and nothing pending
  /* @privacy: the Windows microphone privacy switch may be the cause. */
  void errorOccurred(const QString &message, bool privacy);
  void networkError(const QString &message);
  /* 1.7.0 offline engine: the open (not final) sentence, replaces the
     previous one; empty when it was committed. */
  void partialText(const QString &text);
  /* Offline model download before the first offline session, 0..100. */
  void modelProgress(int percent);

private slots:
  void onAudioReady();
  void onReplyFinished(QNetworkReply *reply);
  void onTick();

private:
  enum SampleKind { S16, S32, F32, U8 };
  void resetState();
  void failAudio(bool permissionLike);
  void convertAndProcess(const QByteArray &raw);
  void processPcm16(const qint16 *samples, int count);
  void handleFrame(const qint16 *frame, int count);
  void submitUtterance();
  void flushResultsInOrder();
  bool startTestFeed();
  bool beginCapture(bool announce);
  void onModelReady(bool ok, const QString &error);
  void dropDownloadWatch();

  QString language_ = QStringLiteral("bn-BD");

  QAudioInput *audio_ = nullptr;
  QProcess *recorder_ = nullptr;
  QIODevice *audioDev_ = nullptr;
  QTimer *feeder_ = nullptr;
  int inRate_ = 16000;
  int inChannels_ = 1;
  SampleKind inKind_ = S16;
  bool inBigEndian_ = false;
  bool fastPath_ = false;
  QVector<float> monoIn_;
  double resamplePos_ = 0.0;
  QVector<qint16> pcm16_;
  qint64 capturedSamples_ = 0;
  int peakSinceStart_ = 0;

  QByteArray utterance_;
  QByteArray preRoll_;
  bool speaking_ = false;
  int quietFrames_ = 0;
  int utterFrames_ = 0;
  int quietFramesToEnd_ = 7;
  double noiseFloor_ = 120.0;

  QNetworkAccessManager *nam_ = nullptr;
  int nextSeq_ = 0;
  int nextToEmit_ = 0;
  int pending_ = 0;
  QMap<int, QString> results_;
  bool networkErrorShown_ = false;

  /* 1.7.0 offline engine */
  bool offline_ = false;
  bool preparing_ = false;
  int asrSession_ = 0;
  int finishingSession_ = 0;  // stopped, last words still coming
  QVector<float> floatBuf_;
  QList<QMetaObject::Connection> dlConns_;

  QTimer *tick_ = nullptr;
  int elapsedSec_ = 0;
  bool listening_ = false;
};

#endif // VOICERECOGNIZER_H
