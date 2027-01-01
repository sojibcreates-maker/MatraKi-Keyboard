/*
 *  MatraKi Keyboard — Offline voice typing (tinyasr)
 *  Copyright (C) 2027 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "OfflineAsr.h"

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QRegularExpression>
#include <QStandardPaths>
#include <QThread>
#include <QTimer>

#include "tinyasr.h"

extern "C" int matraki_asr_gunzip(const char *src, const char *dst, char *err, size_t err_len);

/* ------------------------------------------------------------------ model */

namespace OfflineAsrModel {

namespace {
#define MK_HF "https://huggingface.co/TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models/"
const QVector<FileSpec> kFiles = {
    {"bn.tzf", MK_HF "bn.tzf.gz", 35834382, "acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791",
     40115488},
    {"silero_vad.onnx", MK_HF "silero_vad.onnx.gz", 1936861,
     "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13", 2204103},
};
#undef MK_HF
} // namespace

const QVector<FileSpec> &files() { return kFiles; }

qint64 downloadBytes() {
  qint64 n = 0;
  for (const FileSpec &f : kFiles) n += f.gzSize;
  return n;
}

qint64 installedBytes() {
  qint64 n = 0;
  for (const FileSpec &f : kFiles) n += f.size;
  return n;
}

QString directory() {
  const QString env = qEnvironmentVariable("MATRAKI_ASR_DIR");
  if (!env.isEmpty()) return QDir::cleanPath(env);
  QString base = QStandardPaths::writableLocation(QStandardPaths::AppLocalDataLocation);
  if (base.isEmpty()) base = QDir::homePath() + QStringLiteral("/.matraki");
  return QDir::cleanPath(base + QStringLiteral("/voice/tinyasr-bn-0b8ad96"));
}

QString modelPath() { return directory() + QLatin1Char('/') + QString::fromLatin1(kFiles.at(0).name); }
QString vadPath() { return directory() + QLatin1Char('/') + QString::fromLatin1(kFiles.at(1).name); }

bool isInstalled() {
  for (const FileSpec &f : kFiles) {
    const QFileInfo fi(directory() + QLatin1Char('/') + QString::fromLatin1(f.name));
    if (!fi.isFile() || fi.size() != f.size) return false;
  }
  return true;
}

bool remove() {
  OfflineAsrEngine::instance().unload();
  QDir dir(directory());
  if (!dir.exists()) return true;
  return dir.removeRecursively();
}

bool supportsLanguage(const QString &code) {
  return code.startsWith(QLatin1String("bn"), Qt::CaseInsensitive);
}

QString sizeLabel(qint64 bytes) {
  QString n = QString::number(qRound(double(bytes) / (1024.0 * 1024.0)));  // MiB, as tinyasr states sizes
  for (QChar &c : n) {
    if (c.isDigit()) c = QChar(0x09E6 + (c.unicode() - '0'));
  }
  return n + QStringLiteral(" MB");
}

} // namespace OfflineAsrModel

namespace OfflineAsrChoice {
Engine resolve(const QString &setting, const QString &language) {
  if (setting == QLatin1String("online")) return Online;
  const bool lang = OfflineAsrModel::supportsLanguage(language);
  if (setting == QLatin1String("offline")) {
    if (!lang) return OfflineUnsupportedLanguage;
    return OfflineAsrModel::isInstalled() ? Offline : OfflineNeedsModel;
  }
  /* auto */
  return (lang && OfflineAsrModel::isInstalled()) ? Offline : Online;
}
} // namespace OfflineAsrChoice

/* ------------------------------------------------------------- download */

OfflineAsrDownloader &OfflineAsrDownloader::instance() {
  static OfflineAsrDownloader *d = new OfflineAsrDownloader(QCoreApplication::instance());
  return *d;
}

OfflineAsrDownloader::OfflineAsrDownloader(QObject *parent) : QObject(parent) {
  nam_ = new QNetworkAccessManager(this);
}

int OfflineAsrDownloader::percent() const {
  const qint64 t = total();
  return t > 0 ? int(qBound<qint64>(0, received() * 100 / t, 100)) : 0;
}

void OfflineAsrDownloader::start() {
  if (running_) return;
  if (OfflineAsrModel::isInstalled()) {
    emit finished(true, QString());
    return;
  }
  if (!QDir().mkpath(OfflineAsrModel::directory())) {
    emit finished(false, QStringLiteral("মডেল রাখার ফোল্ডার তৈরি করা যায়নি।"));
    return;
  }
  running_ = true;
  index_ = 0;
  doneBytes_ = 0;
  curBytes_ = 0;
  emit stateChanged();
  startFile();
}

void OfflineAsrDownloader::startFile() {
  const QVector<OfflineAsrModel::FileSpec> &files = OfflineAsrModel::files();
  /* Skip files already unpacked by an earlier, interrupted download. */
  while (index_ < files.size()) {
    const OfflineAsrModel::FileSpec &f = files.at(index_);
    const QFileInfo fi(OfflineAsrModel::directory() + QLatin1Char('/') + QString::fromLatin1(f.name));
    if (!(fi.isFile() && fi.size() == f.size)) break;
    doneBytes_ += f.gzSize;
    ++index_;
  }
  if (index_ >= files.size()) {
    running_ = false;
    emit progress(total(), total());
    emit stateChanged();
    emit finished(true, QString());
    return;
  }
  const OfflineAsrModel::FileSpec &f = files.at(index_);
  curBytes_ = 0;
  hash_.reset();
  delete out_;
  out_ = new QFile(OfflineAsrModel::directory() + QLatin1Char('/') + QString::fromLatin1(f.name) +
                   QStringLiteral(".gz.part"));
  if (!out_->open(QIODevice::WriteOnly | QIODevice::Truncate)) {
    fail(QStringLiteral("মডেল ফাইল লেখা যায়নি — ডিস্কে জায়গা আছে কি না দেখুন।"));
    return;
  }
  QNetworkRequest req(QUrl(QString::fromLatin1(f.url)));
  req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
  req.setHeader(QNetworkRequest::UserAgentHeader,
                QStringLiteral("MatraKi-Keyboard/%1 (offline voice model)").arg(QStringLiteral(PROJECT_VERSION)));
#if QT_VERSION >= QT_VERSION_CHECK(5, 15, 0)
  req.setTransferTimeout(60000);  // stalled for a minute
#endif
  reply_ = nam_->get(req);
  connect(reply_, &QNetworkReply::readyRead, this, &OfflineAsrDownloader::onReadyRead);
  connect(reply_, &QNetworkReply::finished, this, &OfflineAsrDownloader::onFinished);
}

void OfflineAsrDownloader::onReadyRead() {
  if (!reply_ || !out_) return;
  const QByteArray chunk = reply_->readAll();
  if (chunk.isEmpty()) return;
  if (out_->write(chunk) != chunk.size()) {
    fail(QStringLiteral("মডেল ফাইল লেখা যায়নি — ডিস্কে জায়গা আছে কি না দেখুন।"));
    return;
  }
  hash_.addData(chunk);
  curBytes_ += chunk.size();
  emit progress(received(), total());
}

void OfflineAsrDownloader::onFinished() {
  QNetworkReply *r = reply_;
  if (!r) return;
  reply_ = nullptr;
  r->deleteLater();
  if (!running_) return;  // cancelled
  if (r->error() != QNetworkReply::NoError) {
    const QNetworkReply::NetworkError e = r->error();
    const bool offline = e == QNetworkReply::HostNotFoundError || e == QNetworkReply::ConnectionRefusedError ||
                         e == QNetworkReply::TimeoutError || e == QNetworkReply::TemporaryNetworkFailureError ||
                         e == QNetworkReply::NetworkSessionFailedError || e == QNetworkReply::UnknownNetworkError ||
                         e == QNetworkReply::OperationCanceledError;
    fail(offline ? QStringLiteral("মডেল নামানো যায়নি — ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।")
                 : QStringLiteral("মডেল নামানো যায়নি (সার্ভার কোড %1)।")
                       .arg(r->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt()));
    return;
  }
  const QByteArray rest = r->readAll();
  if (!rest.isEmpty()) {
    out_->write(rest);
    hash_.addData(rest);
    curBytes_ += rest.size();
  }
  out_->flush();
  const QString gzPath = out_->fileName();
  out_->close();
  delete out_;
  out_ = nullptr;

  const OfflineAsrModel::FileSpec &f = OfflineAsrModel::files().at(index_);
  if (curBytes_ != f.gzSize || hash_.result().toHex() != QByteArray(f.gzSha256)) {
    QFile::remove(gzPath);
    fail(QStringLiteral("নামানো মডেল ফাইল মেলেনি (আকার/SHA-256) — আবার চেষ্টা করুন।"));
    return;
  }
  const QString finalPath = OfflineAsrModel::directory() + QLatin1Char('/') + QString::fromLatin1(f.name);
  const QString tmp = finalPath + QStringLiteral(".part");
  char err[512] = {0};
  const int ok = matraki_asr_gunzip(gzPath.toUtf8().constData(), tmp.toUtf8().constData(), err, sizeof err);
  QFile::remove(gzPath);
  if (!ok || QFileInfo(tmp).size() != f.size) {
    QFile::remove(tmp);
    fail(QStringLiteral("মডেল খোলা যায়নি: %1").arg(QString::fromUtf8(err)));
    return;
  }
  QFile::remove(finalPath);
  if (!QFile::rename(tmp, finalPath)) {
    QFile::remove(tmp);
    fail(QStringLiteral("মডেল ফাইল রাখা যায়নি।"));
    return;
  }
  doneBytes_ += f.gzSize;
  curBytes_ = 0;
  ++index_;
  emit progress(received(), total());
  startFile();
}

void OfflineAsrDownloader::fail(const QString &error) {
  if (reply_) {
    QNetworkReply *r = reply_;
    reply_ = nullptr;
    r->abort();
    r->deleteLater();
  }
  if (out_) {
    const QString p = out_->fileName();
    out_->close();
    delete out_;
    out_ = nullptr;
    QFile::remove(p);
  }
  running_ = false;
  emit stateChanged();
  emit finished(false, error);
}

void OfflineAsrDownloader::cancel() {
  if (!running_) return;
  running_ = false;
  if (reply_) {
    QNetworkReply *r = reply_;
    reply_ = nullptr;
    r->abort();
    r->deleteLater();
  }
  if (out_) {
    const QString p = out_->fileName();
    out_->close();
    delete out_;
    out_ = nullptr;
    QFile::remove(p);
  }
  emit stateChanged();
  emit finished(false, QStringLiteral("মডেল নামানো বাতিল হয়েছে।"));
}

/* --------------------------------------------------------------- engine */

/* Lives on the engine thread; every member is touched only there. */
class OfflineAsrWorker : public QObject {
public:
  explicit OfflineAsrWorker(OfflineAsrEngine *engine) : engine_(engine) {}
  ~OfflineAsrWorker() override { release(); }

  bool ensureLoaded(QString *error) {
    if (models_) return true;
    char err[512] = {0};
    models_ = tinyasr_load_file(OfflineAsrModel::modelPath().toUtf8().constData(),
                                OfflineAsrModel::vadPath().toUtf8().constData(), err, sizeof err);
    if (!models_) {
      *error = QStringLiteral("অফলাইন মডেল চালু হয়নি: %1").arg(QString::fromUtf8(err));
      emit engine_->modelLoaded(false, *error);
      return false;
    }
    const int threads = qBound(1, QThread::idealThreadCount() / 2, 4);
    tinyasr_set_threads(models_, uint32_t(threads));
    emit engine_->modelLoaded(true, QString());
    return true;
  }

  void begin(int id, const QString &language) {
    endSession();
    if (unloadTimer_) unloadTimer_->stop();
    QString error;
    if (!ensureLoaded(&error)) {
      emit engine_->failed(id, error);
      return;
    }
    const QByteArray lang = language.left(2).toLower().toLatin1();
    char err[512] = {0};
    session_ = tinyasr_session_new(models_, lang.constData(), nullptr, 0, 0, err, sizeof err);
    if (!session_) {
      emit engine_->failed(id, QStringLiteral("অফলাইন স্পিচ সেশন চালু হয়নি: %1").arg(QString::fromUtf8(err)));
      return;
    }
    id_ = id;
  }

  void push(int id, const QVector<float> &pcm) {
    if (!session_ || id != id_ || pcm.isEmpty()) return;
    handle(tinyasr_session_push(session_, pcm.constData(), size_t(pcm.size())), false);
  }

  void finish(int id) {
    if (!session_ || id != id_) {
      emit engine_->finished(id);
      return;
    }
    handle(tinyasr_session_finish(session_), true);
    endSession();
    emit engine_->finished(id);
    scheduleUnload();
  }

  void cancel(int id) {
    if (id == id_) endSession();
    scheduleUnload();
  }

  void release() {
    endSession();
    if (models_) {
      tinyasr_free(models_);
      models_ = nullptr;
    }
  }

private:
  void endSession() {
    if (session_) tinyasr_session_free(session_);
    session_ = nullptr;
    id_ = 0;
  }

  /* The model takes ~120 MB of RAM: let it go after 5 idle minutes. */
  void scheduleUnload() {
    if (!unloadTimer_) {
      unloadTimer_ = new QTimer(this);
      unloadTimer_->setSingleShot(true);
      unloadTimer_->setInterval(5 * 60 * 1000);
      QObject::connect(unloadTimer_, &QTimer::timeout, this, [this]() {
        if (!session_) release();
      });
    }
    unloadTimer_->start();
  }

  void handle(const char *json, bool atFinish) {
    if (!json || !*json) return;
    const QString events = QString::fromUtf8(json);
    bool has = false;
    QString text = OfflineAsrEngine::joinWords(events, QStringLiteral("commit"), &has);
    if (has) {
      if (atFinish) {
        /* A sentence cut off by Stop ends in "..." (tinyasr's mark). */
        if (text.endsWith(QStringLiteral("..."))) text.chop(3);
        else if (text.endsWith(QChar(0x2026))) text.chop(1);
        text = text.trimmed();
      }
      if (!text.isEmpty()) emit engine_->committed(id_, text);
    }
    bool hasPartial = false;
    const QString part = OfflineAsrEngine::joinWords(events, QStringLiteral("partial"), &hasPartial);
    if (hasPartial) emit engine_->partial(id_, part);
    const QJsonArray arr = QJsonDocument::fromJson(json).array();
    for (const QJsonValue &v : arr) {
      const QJsonObject o = v.toObject();
      if (o.value(QStringLiteral("type")).toString() == QLatin1String("eou") &&
          o.value(QStringLiteral("p")).toDouble() > 0.5) {
        emit engine_->turnEnded(id_);
      }
    }
  }

  OfflineAsrEngine *engine_;
  tinyasr_models *models_ = nullptr;
  tinyasr_session *session_ = nullptr;
  int id_ = 0;
  QTimer *unloadTimer_ = nullptr;
};

OfflineAsrEngine &OfflineAsrEngine::instance() {
  static OfflineAsrEngine *e = new OfflineAsrEngine(QCoreApplication::instance());
  return *e;
}

OfflineAsrEngine::OfflineAsrEngine(QObject *parent) : QObject(parent) {
  qRegisterMetaType<QVector<float>>("QVector<float>");
  thread_ = new QThread(this);
  thread_->setObjectName(QStringLiteral("MatraKi offline ASR"));
  worker_ = new OfflineAsrWorker(this);
  worker_->moveToThread(thread_);
  connect(thread_, &QThread::finished, worker_, &QObject::deleteLater);
  thread_->start(QThread::HighPriority);
}

OfflineAsrEngine::~OfflineAsrEngine() {
  thread_->quit();
  thread_->wait(3000);
}

int OfflineAsrEngine::begin(const QString &language) {
  const int id = nextId_++;
  OfflineAsrWorker *w = worker_;
  QMetaObject::invokeMethod(w, [w, id, language]() { w->begin(id, language); }, Qt::QueuedConnection);
  return id;
}

void OfflineAsrEngine::push(int session, const QVector<float> &pcm) {
  OfflineAsrWorker *w = worker_;
  QMetaObject::invokeMethod(w, [w, session, pcm]() { w->push(session, pcm); }, Qt::QueuedConnection);
}

void OfflineAsrEngine::finish(int session) {
  OfflineAsrWorker *w = worker_;
  QMetaObject::invokeMethod(w, [w, session]() { w->finish(session); }, Qt::QueuedConnection);
}

void OfflineAsrEngine::cancel(int session) {
  OfflineAsrWorker *w = worker_;
  QMetaObject::invokeMethod(w, [w, session]() { w->cancel(session); }, Qt::QueuedConnection);
}

void OfflineAsrEngine::unload() {
  OfflineAsrWorker *w = worker_;
  QMetaObject::invokeMethod(w, [w]() { w->release(); }, Qt::BlockingQueuedConnection);
}

QString OfflineAsrEngine::joinWords(const QString &eventsJson, const QString &type, bool *found) {
  if (found) *found = false;
  const QJsonArray arr = QJsonDocument::fromJson(eventsJson.toUtf8()).array();
  QString out;
  auto addWords = [&out](const QJsonArray &words) {
    for (const QJsonValue &wv : words) {
      const QJsonObject w = wv.toObject();
      const QString t = w.value(QStringLiteral("text")).toString();
      if (t.isEmpty()) continue;
      if (t.trimmed().isEmpty()) {  // "\n" / "\n\n" from paragraphing
        out += t;
        continue;
      }
      if (!out.isEmpty() && !out.endsWith(QLatin1Char('\n')) && !w.value(QStringLiteral("join")).toBool())
        out += QLatin1Char(' ');
      out += t;
    }
  };
  for (const QJsonValue &v : arr) {
    const QJsonObject o = v.toObject();
    if (o.value(QStringLiteral("type")).toString() != type) continue;
    if (found) *found = true;
    if (type == QLatin1String("partial")) {
      /* Only the latest partial counts. */
      out.clear();
      addWords(o.value(QStringLiteral("open")).toArray());
      addWords(o.value(QStringLiteral("tail")).toArray());
    } else {
      addWords(o.value(QStringLiteral("words")).toArray());
    }
  }
  return tidy(out);
}

QString OfflineAsrEngine::tidy(const QString &text) {
  QString s = text;
  /* "হবে।." → "হবে।" (Bangla dari followed by a Latin full stop). */
  static const QRegularExpression dariDot(QStringLiteral("\u0964\\s*\\.(?!\\.)"));
  s.replace(dariDot, QStringLiteral("\u0964"));
  static const QRegularExpression doubleDari(QStringLiteral("\u0964{2,}"));
  s.replace(doubleDari, QStringLiteral("\u0964"));
  static const QRegularExpression spaceBeforePunct(QStringLiteral(" +([,\u0964?!])"));
  s.replace(spaceBeforePunct, QStringLiteral("\\1"));
  return s.trimmed();
}
