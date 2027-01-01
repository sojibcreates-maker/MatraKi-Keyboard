/*
 *  MatraKi Keyboard — Offline voice typing (tinyasr)
 *  Copyright (C) 2027 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  1.7.0: speech recognition on this computer, no internet, with tinyasr
 *  (https://github.com/dkaraush/tinyasr, Apache-2.0; models trained on
 *  YODAS v3, CC BY 3.0; Silero VAD, MIT).
 *
 *   - OfflineAsrModel: where the Bangla model lives, whether it is
 *     installed, and removing it. The model is not bundled: it is downloaded
 *     on first offline use or from Settings (~36 MB), its size and SHA-256
 *     checked, unpacked (tinyasr reads uncompressed files) and kept in the
 *     app's data folder.
 *   - OfflineAsrDownloader: that download, with progress (one shared
 *     instance, so Settings and the voice pill see the same progress).
 *   - OfflineAsrEngine: the recognizer on its own thread. Audio goes in as
 *     16 kHz mono float in [-1, 1]; finished sentences ("commit") and the
 *     open sentence ("partial") come back as signals, tagged with the
 *     session id so late results of an old session are ignored.
 *
 *  Only Qt Core + Network (no widgets), so the unit test links it directly.
 */

#ifndef OFFLINEASR_H
#define OFFLINEASR_H

#include <QByteArray>
#include <QCryptographicHash>
#include <QObject>
#include <QPointer>
#include <QString>
#include <QVector>

class QFile;
class QNetworkAccessManager;
class QNetworkReply;
class QThread;
class QTimer;

namespace OfflineAsrModel {

struct FileSpec {
  const char *name;       // file name after unpacking
  const char *url;        // pinned download (gzip)
  qint64 gzSize;          // bytes of the download
  const char *gzSha256;   // SHA-256 of the download
  qint64 size;            // bytes after unpacking
};

/* The pinned Bangla model + Silero VAD (HuggingFace TelegramMessenger/TinyASR
   revision 0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239). */
const QVector<FileSpec> &files();
qint64 downloadBytes();   // ~35.9 MB
qint64 installedBytes();  // ~40.3 MB on disk

/* <AppLocalData>/voice/tinyasr-bn-0b8ad96 (env MATRAKI_ASR_DIR overrides,
   for tests). */
QString directory();
QString modelPath();
QString vadPath();
bool isInstalled();
/* Deletes the model files (and a half-finished download). */
bool remove();

/* Language codes tinyasr can do offline with the pinned model. */
bool supportsLanguage(const QString &code);  // "bn-BD" → true

/* Human readable size in Bangla digits, e.g. "৩৬ MB". */
QString sizeLabel(qint64 bytes);

} // namespace OfflineAsrModel

/* Which engine a voice session uses, from the setting + what is installed:
   "auto" = offline when the Bangla model is downloaded and the language is
   Bangla, else online; "offline" = always offline (download first);
   "online" = Google. */
namespace OfflineAsrChoice {
enum Engine { Online, Offline, OfflineNeedsModel, OfflineUnsupportedLanguage };
Engine resolve(const QString &setting, const QString &language);
}

class OfflineAsrDownloader : public QObject {
  Q_OBJECT
public:
  static OfflineAsrDownloader &instance();

  bool isRunning() const { return running_; }
  qint64 received() const { return doneBytes_ + curBytes_; }
  qint64 total() const { return OfflineAsrModel::downloadBytes(); }
  int percent() const;

public slots:
  void start();
  void cancel();

signals:
  void progress(qint64 received, qint64 total);
  /* ok=false: error is a Bangla sentence for the user. */
  void finished(bool ok, const QString &error);
  void stateChanged();

private:
  explicit OfflineAsrDownloader(QObject *parent = nullptr);
  void startFile();
  void fail(const QString &error);
  void onReadyRead();
  void onFinished();

  QNetworkAccessManager *nam_ = nullptr;
  QPointer<QNetworkReply> reply_;
  QFile *out_ = nullptr;
  QCryptographicHash hash_{QCryptographicHash::Sha256};
  int index_ = 0;
  qint64 doneBytes_ = 0;
  qint64 curBytes_ = 0;
  bool running_ = false;
};

class OfflineAsrWorker;

class OfflineAsrEngine : public QObject {
  Q_OBJECT
public:
  static OfflineAsrEngine &instance();
  ~OfflineAsrEngine() override;

  /* Starts a session in @language ("bn-BD"); returns its id. Loads the model
     on the worker thread the first time (about a second). */
  int begin(const QString &language);
  /* 16 kHz mono float audio, any chunk size. */
  void push(int session, const QVector<float> &pcm);
  /* End of audio: the last words come as committed(), then finished(). */
  void finish(int session);
  /* Drop a session without waiting for its words. */
  void cancel(int session);
  /* Frees the model (~120 MB RAM) after the model files were deleted. */
  void unload();

  /* Text tidy-up shared with the tests: joins tinyasr words, removes the
     doubled sentence end it sometimes gives ("।." → "।"). */
  static QString joinWords(const QString &eventsJson, const QString &type, bool *found = nullptr);
  static QString tidy(const QString &text);

signals:
  void committed(int session, const QString &text);   // final sentence(s)
  void partial(int session, const QString &text);     // open sentence, replaces the previous partial
  void turnEnded(int session);                        // a pause ended a sentence
  void finished(int session);
  void failed(int session, const QString &error);
  void modelLoaded(bool ok, const QString &error);

private:
  explicit OfflineAsrEngine(QObject *parent = nullptr);
  QThread *thread_ = nullptr;
  OfflineAsrWorker *worker_ = nullptr;
  int nextId_ = 1;
};

#endif // OFFLINEASR_H
