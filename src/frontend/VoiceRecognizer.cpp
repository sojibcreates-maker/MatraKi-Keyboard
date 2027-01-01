/*
 *  MatraKi Keyboard — Native speech capture + recognition engine
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "VoiceRecognizer.h"
#include "OfflineAsr.h"
#include "VoiceSettings.h"
#include "WinIntegration.h"

#ifdef MATRAKI_HAVE_QTMULTIMEDIA
#include <QAudioDeviceInfo>
#include <QAudioInput>
#endif
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QProcess>
#include <QStandardPaths>
#include <QTimer>
#include <QUrl>
#include <QUrlQuery>
#include <QtEndian>

#include <cmath>
#include <cstring>
#include <memory>

namespace {
constexpr int kRate = 16000;
constexpr int kFrameSamples = 1600;      // 0.1 s
constexpr int kMaxUtteranceFrames = 120;  // 12 s hard cap per request
constexpr int kMinSpeechFrames = 3;       // ignore clicks shorter than 0.3 s
constexpr double kMinThreshold = 220.0;
constexpr double kMaxThreshold = 2200.0;

/* HTTPS (1.4.0): speech audio is personal data and must be encrypted in
   transit (Microsoft Store policy 10.5.4). */
const char *kSpeechUrl = "https://www.google.com/speech-api/v2/recognize";
const char *kSpeechKey = "AIzaSyBOti4mM-6x9WDnZIjIeyEU21OpBXqWBgw";
} // namespace

VoiceRecognizer::VoiceRecognizer(QObject *parent) : QObject(parent) {
  nam_ = new QNetworkAccessManager(this);
  connect(nam_, &QNetworkAccessManager::finished, this, &VoiceRecognizer::onReplyFinished);
  tick_ = new QTimer(this);
  tick_->setInterval(1000);
  connect(tick_, &QTimer::timeout, this, &VoiceRecognizer::onTick);

  /* 1.7.0 offline engine: results are tagged with the session id. */
  OfflineAsrEngine &asr = OfflineAsrEngine::instance();
  connect(&asr, &OfflineAsrEngine::committed, this, [this](int id, const QString &text) {
    if (!id || (id != asrSession_ && id != finishingSession_)) return;
    emit partialText(QString());
    if (!text.isEmpty()) emit textReady(text);
  });
  connect(&asr, &OfflineAsrEngine::partial, this, [this](int id, const QString &text) {
    if (!id || id != asrSession_) return;
    emit partialText(text);
  });
  connect(&asr, &OfflineAsrEngine::finished, this, [this](int id) {
    if (!id || id != finishingSession_) return;
    finishingSession_ = 0;
    if (pending_ > 0) --pending_;
    emit partialText(QString());
    if (!listening_ && pending_ == 0) emit idle();
  });
  connect(&asr, &OfflineAsrEngine::failed, this, [this](int id, const QString &error) {
    if (!id || (id != asrSession_ && id != finishingSession_)) return;
    if (id == finishingSession_) {
      finishingSession_ = 0;
      if (pending_ > 0) --pending_;
    } else {
      asrSession_ = 0;
    }
    emit errorOccurred(error, false);
    if (listening_) stop();
    else if (pending_ == 0) emit idle();
  });
}

VoiceRecognizer::~VoiceRecognizer() {
  blockSignals(true);
  stop();
}

void VoiceRecognizer::setPhraseEndMs(int ms) {
  quietFramesToEnd_ = qBound(3, (ms + 50) / 100, 20);
}

void VoiceRecognizer::resetState() {
  networkErrorShown_ = false;
  monoIn_.clear();
  resamplePos_ = 0.0;
  pcm16_.clear();
  utterance_.clear();
  preRoll_.clear();
  speaking_ = false;
  quietFrames_ = 0;
  utterFrames_ = 0;
  noiseFloor_ = 120.0;
  capturedSamples_ = 0;
  peakSinceStart_ = 0;
  elapsedSec_ = 0;
  floatBuf_.clear();
  preparing_ = false;
}

/* Developer hook: MATRAKI_VOICE_TEST_PCM=/path/to/16k-mono-s16le.raw feeds a
   recording through the whole pipeline in real time, without a microphone. */
bool VoiceRecognizer::startTestFeed() {
  const QString testPcm = qEnvironmentVariable("MATRAKI_VOICE_TEST_PCM");
  if (testPcm.isEmpty()) return false;
  QFile f(testPcm);
  if (!f.open(QIODevice::ReadOnly)) return false;
  auto data = std::make_shared<QByteArray>(f.readAll() + QByteArray(kRate * 2 * 2, '\0'));
  auto offset = std::make_shared<int>(0);
  inRate_ = kRate; inChannels_ = 1; inKind_ = S16; inBigEndian_ = false; fastPath_ = true;
  feeder_ = new QTimer(this);
  feeder_->setInterval(100);
  connect(feeder_, &QTimer::timeout, this, [this, data, offset]() {
    if (!listening_ || *offset >= data->size()) { stop(); return; }
    const QByteArray chunk = data->mid(*offset, kRate / 10 * 2);
    *offset += chunk.size();
    convertAndProcess(chunk);
  });
  feeder_->start();
  return true;
}

bool VoiceRecognizer::start() {
  if (listening_) return true;
  resetState();

  /* 1.7.0: which engine. */
  const OfflineAsrChoice::Engine choice = OfflineAsrChoice::resolve(VoiceSettings::engine(), language_);
  if (choice == OfflineAsrChoice::OfflineUnsupportedLanguage) {
    emit errorOccurred(QStringLiteral("অফলাইন ভয়েস টাইপিং এখন শুধু বাংলায় — ইংরেজির জন্য সেটিংসে ইঞ্জিন «অটো» বা «অনলাইন» বেছে নিন।"),
                       false);
    return false;
  }
  offline_ = choice == OfflineAsrChoice::Offline || choice == OfflineAsrChoice::OfflineNeedsModel;
  if (choice == OfflineAsrChoice::OfflineNeedsModel) {
    /* First offline use: download the model, then start listening. */
    OfflineAsrDownloader &dl = OfflineAsrDownloader::instance();
    dropDownloadWatch();
    dlConns_ << connect(&dl, &OfflineAsrDownloader::progress, this, [this](qint64 received, qint64 total) {
      if (preparing_) emit modelProgress(total > 0 ? int(qBound<qint64>(0, received * 100 / total, 100)) : 0);
    });
    dlConns_ << connect(&dl, &OfflineAsrDownloader::finished, this,
                        [this](bool ok, const QString &error) { onModelReady(ok, error); });
    preparing_ = true;
    listening_ = true;
    emit started();
    emit modelProgress(dl.percent());
    dl.start();  // may finish at once when the files are already there
    return listening_;
  }
  return beginCapture(true);
}

void VoiceRecognizer::dropDownloadWatch() {
  for (const QMetaObject::Connection &c : dlConns_) disconnect(c);
  dlConns_.clear();
}

void VoiceRecognizer::onModelReady(bool ok, const QString &error) {
  dropDownloadWatch();
  if (!preparing_) return;
  preparing_ = false;
  if (!listening_) return;
  listening_ = false;
  if (!ok) {
    emit errorOccurred(error, false);
    emit stopped();
    emit idle();
    return;
  }
  if (!beginCapture(false)) {
    emit stopped();
    emit idle();
  }
}

bool VoiceRecognizer::beginCapture(bool announce) {
  if (!startTestFeed()) {
#ifdef MATRAKI_HAVE_QTMULTIMEDIA
    const QAudioDeviceInfo dev = QAudioDeviceInfo::defaultInputDevice();
    if (dev.isNull()) {
      emit errorOccurred(QStringLiteral("কোনো মাইক্রোফোন পাওয়া যায়নি — মাইক/হেডসেট লাগিয়ে আবার চেষ্টা করুন।"), true);
      return false;
    }
    QAudioFormat want;
    want.setSampleRate(kRate);
    want.setChannelCount(1);
    want.setSampleSize(16);
    want.setSampleType(QAudioFormat::SignedInt);
    want.setByteOrder(QAudioFormat::LittleEndian);
    want.setCodec(QStringLiteral("audio/pcm"));

    const QAudioFormat fmt = dev.isFormatSupported(want) ? want : dev.nearestFormat(want);
    bool usable = fmt.isValid() && fmt.channelCount() > 0 && fmt.sampleRate() > 0;
    if (fmt.sampleType() == QAudioFormat::SignedInt && fmt.sampleSize() == 16) inKind_ = S16;
    else if (fmt.sampleType() == QAudioFormat::SignedInt && fmt.sampleSize() == 32) inKind_ = S32;
    else if (fmt.sampleType() == QAudioFormat::Float && fmt.sampleSize() == 32) inKind_ = F32;
    else if (fmt.sampleType() == QAudioFormat::UnSignedInt && fmt.sampleSize() == 8) inKind_ = U8;
    else usable = false;
    if (!usable) {
      emit errorOccurred(QStringLiteral("এই মাইক্রোফোনের অডিও ফরম্যাট সমর্থিত নয়।"), false);
      return false;
    }
    inRate_ = fmt.sampleRate();
    inChannels_ = fmt.channelCount();
    inBigEndian_ = fmt.byteOrder() == QAudioFormat::BigEndian;
    fastPath_ = inRate_ == kRate && inChannels_ == 1 && inKind_ == S16 && !inBigEndian_;

    audio_ = new QAudioInput(dev, fmt, this);
    audio_->setBufferSize(fmt.bytesForDuration(100000));
    connect(audio_, &QAudioInput::stateChanged, this, [this](QAudio::State state) {
      if (!audio_ || !listening_) return;
      if (state == QAudio::StoppedState && audio_->error() != QAudio::NoError) {
        failAudio(audio_->error() == QAudio::OpenError);
      }
    });
    audioDev_ = audio_->start();
    if (!audioDev_ || audio_->error() != QAudio::NoError) {
      const QAudio::Error err = audio_->error();
      audio_->deleteLater();
      audio_ = nullptr;
      audioDev_ = nullptr;
      emit errorOccurred(err == QAudio::OpenError
                             ? QStringLiteral("মাইক্রোফোন চালু হয়নি — অন্য অ্যাপ ব্যবহার করছে, বা Windows-এ মাইক্রোফোনের অনুমতি বন্ধ।")
                             : QStringLiteral("মাইক্রোফোন চালু করা যায়নি। সংযোগ পরীক্ষা করুন।"),
                         true);
      return false;
    }
#else
    const QString arecord = QStandardPaths::findExecutable(QStringLiteral("arecord"));
    if (arecord.isEmpty()) {
      emit errorOccurred(QStringLiteral("মাইক্রোফোন রেকর্ডার (arecord / alsa-utils) পাওয়া যায়নি।"), false);
      return false;
    }
    inRate_ = kRate; inChannels_ = 1; inKind_ = S16; inBigEndian_ = false; fastPath_ = true;
    recorder_ = new QProcess(this);
    recorder_->setReadChannel(QProcess::StandardOutput);
    connect(recorder_, &QProcess::errorOccurred, this, [this](QProcess::ProcessError e) {
      if (listening_ && e == QProcess::FailedToStart) failAudio(false);
    });
    connect(recorder_, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished), this,
            [this](int, QProcess::ExitStatus) { if (listening_) failAudio(false); });
    recorder_->start(arecord, {QStringLiteral("-q"), QStringLiteral("-f"), QStringLiteral("S16_LE"),
                               QStringLiteral("-r"), QString::number(kRate), QStringLiteral("-c"),
                               QStringLiteral("1"), QStringLiteral("-t"), QStringLiteral("raw")});
    audioDev_ = recorder_;
#endif
    connect(audioDev_, &QIODevice::readyRead, this, &VoiceRecognizer::onAudioReady);
  }

  listening_ = true;
  if (offline_) asrSession_ = OfflineAsrEngine::instance().begin(language_);
  tick_->start();
  if (announce) emit started();
  if (WinIntegration::microphoneBlockedByPrivacy()) {
    emit errorOccurred(QStringLiteral("Windows-এ মাইক্রোফোনের অনুমতি বন্ধ — Settings → Privacy → Microphone চালু করুন।"), true);
  }
  return true;
}

void VoiceRecognizer::stop() {
  const bool was = listening_;
  listening_ = false;
  if (preparing_) {
    /* Stopped while the model downloads: the download goes on in the
       background (Settings shows it); this session just ends. */
    dropDownloadWatch();
    preparing_ = false;
    if (was) {
      emit levelChanged(0);
      emit stopped();
      if (pending_ == 0) emit idle();
    }
    return;
  }
  if (tick_) tick_->stop();
  if (feeder_) {
    feeder_->stop();
    feeder_->deleteLater();
    feeder_ = nullptr;
  }
  if (audioDev_) {
    disconnect(audioDev_, nullptr, this, nullptr);
    const QByteArray tail = audioDev_->readAll();  // keep the last words
    audioDev_ = nullptr;
    if (!tail.isEmpty()) convertAndProcess(tail);
  }
#ifdef MATRAKI_HAVE_QTMULTIMEDIA
  if (audio_) {
    disconnect(audio_, nullptr, this, nullptr);
    audio_->stop();
    audio_->deleteLater();
    audio_ = nullptr;
  }
#endif
  if (recorder_) {
    disconnect(recorder_, nullptr, this, nullptr);
    recorder_->kill();
    connect(recorder_, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished), recorder_,
            &QObject::deleteLater);
    recorder_ = nullptr;
  }
  if (speaking_ && utterFrames_ - quietFrames_ >= kMinSpeechFrames) submitUtterance();
  speaking_ = false;
  utterance_.clear();
  if (offline_ && asrSession_) {
    OfflineAsrEngine &asr = OfflineAsrEngine::instance();
    if (!floatBuf_.isEmpty()) asr.push(asrSession_, floatBuf_);
    floatBuf_.clear();
    if (was) {
      /* The last sentence arrives with finished(). An older session still
         finishing is simply let go (its words were committed already). */
      if (finishingSession_ && pending_ > 0) --pending_;
      asr.finish(asrSession_);
      finishingSession_ = asrSession_;
      asrSession_ = 0;
      ++pending_;
    } else {
      asr.cancel(asrSession_);
      asrSession_ = 0;
    }
  }
  if (was) {
    emit levelChanged(0);
    emit stopped();
    if (pending_ == 0) emit idle();
  }
}

void VoiceRecognizer::failAudio(bool permissionLike) {
  stop();
  emit errorOccurred(permissionLike
                         ? QStringLiteral("মাইক্রোফোন ব্যবহারের অনুমতি নেই — Windows Settings → Privacy → Microphone।")
                         : QStringLiteral("মাইক্রোফোন বিচ্ছিন্ন হয়েছে বা কাজ করছে না।"),
                     true);
}

void VoiceRecognizer::onTick() {
  ++elapsedSec_;
  /* Digital silence for seconds = privacy switch or muted mic. */
  if (listening_ && elapsedSec_ == 4 && capturedSamples_ > kRate && peakSinceStart_ == 0) {
    emit errorOccurred(QStringLiteral("মাইক থেকে কোনো শব্দ আসছে না — মিউট বা অনুমতি বন্ধ কি না দেখুন।"), true);
  }
}

void VoiceRecognizer::onAudioReady() {
  if (!audioDev_) return;
  const QByteArray raw = audioDev_->readAll();
  if (!raw.isEmpty()) convertAndProcess(raw);
}

void VoiceRecognizer::convertAndProcess(const QByteArray &raw) {
  if (fastPath_) {
    const int count = raw.size() / 2;
    QVector<qint16> tmp(count);
    std::memcpy(tmp.data(), raw.constData(), size_t(count) * 2);
    processPcm16(tmp.constData(), count);
    return;
  }
  const int ch = inChannels_;
  const int bytesPerSample = (inKind_ == S16) ? 2 : (inKind_ == U8 ? 1 : 4);
  const int frameBytes = bytesPerSample * ch;
  if (frameBytes <= 0) return;
  const int frames = raw.size() / frameBytes;
  const bool be = inBigEndian_;
  const uchar *src = reinterpret_cast<const uchar *>(raw.constData());

  monoIn_.reserve(monoIn_.size() + frames);
  for (int f = 0; f < frames; ++f) {
    double acc = 0.0;
    for (int c = 0; c < ch; ++c) {
      const uchar *s = src + (f * ch + c) * bytesPerSample;
      double v = 0.0;
      if (inKind_ == S16) {
        v = be ? qFromBigEndian<qint16>(s) : qFromLittleEndian<qint16>(s);
      } else if (inKind_ == S32) {
        v = (be ? qFromBigEndian<qint32>(s) : qFromLittleEndian<qint32>(s)) / 65536.0;
      } else if (inKind_ == F32) {
        quint32 bits = be ? qFromBigEndian<quint32>(s) : qFromLittleEndian<quint32>(s);
        float fv;
        std::memcpy(&fv, &bits, sizeof(fv));
        v = double(fv) * 32767.0;
      } else if (inKind_ == U8) {
        v = (int(*s) - 128) * 256.0;
      }
      acc += v;
    }
    monoIn_.append(float(acc / ch));
  }

  const double ratio = double(inRate_) / kRate;
  QVector<qint16> out;
  out.reserve(int(monoIn_.size() / ratio) + 2);
  while (resamplePos_ + 1.0 < monoIn_.size()) {
    const int i = int(resamplePos_);
    const double frac = resamplePos_ - i;
    const double v = monoIn_[i] * (1.0 - frac) + monoIn_[i + 1] * frac;
    out.append(qint16(qBound(-32768.0, v, 32767.0)));
    resamplePos_ += ratio;
  }
  const int consumed = qMin(int(resamplePos_), monoIn_.size());
  if (consumed > 0) {
    monoIn_.remove(0, consumed);
    resamplePos_ -= consumed;
  }
  if (!out.isEmpty()) processPcm16(out.constData(), out.size());
}

void VoiceRecognizer::processPcm16(const qint16 *samples, int count) {
  capturedSamples_ += count;
  if (offline_ && asrSession_) {
    /* tinyasr: 16 kHz mono float in [-1, 1]; sent in ~100 ms pieces. */
    floatBuf_.reserve(floatBuf_.size() + count);
    for (int i = 0; i < count; ++i) floatBuf_.append(float(samples[i]) / 32768.0f);
    if (floatBuf_.size() >= kFrameSamples) {
      OfflineAsrEngine::instance().push(asrSession_, floatBuf_);
      floatBuf_.clear();
    }
  }
  pcm16_.reserve(pcm16_.size() + count);
  for (int i = 0; i < count; ++i) pcm16_.append(samples[i]);
  int offset = 0;
  while (pcm16_.size() - offset >= kFrameSamples) {
    handleFrame(pcm16_.constData() + offset, kFrameSamples);
    offset += kFrameSamples;
  }
  if (offset > 0) pcm16_.remove(0, offset);
}

void VoiceRecognizer::handleFrame(const qint16 *frame, int count) {
  double sum = 0.0;
  int peak = 0;
  for (int i = 0; i < count; ++i) {
    const int s = frame[i];
    sum += double(s) * s;
    peak = qMax(peak, qAbs(s));
  }
  const double rms = std::sqrt(sum / qMax(1, count));
  peakSinceStart_ = qMax(peakSinceStart_, peak);

  const double db = rms > 1.0 ? 20.0 * std::log10(rms / 32768.0) : -90.0;
  emit levelChanged(qBound(0, int((db + 60.0) * 100.0 / 60.0), 100));

  const double threshold = qBound(kMinThreshold, noiseFloor_ * 2.5, kMaxThreshold);
  const QByteArray bytes(reinterpret_cast<const char *>(frame), count * int(sizeof(qint16)));

  if (rms > threshold) {
    if (!speaking_) {
      speaking_ = true;
      utterance_ = preRoll_;  // keep the syllable that triggered detection
      utterFrames_ = preRoll_.size() / (kFrameSamples * 2);
      emit speechStarted();
    }
    utterance_.append(bytes);
    ++utterFrames_;
    quietFrames_ = 0;
  } else {
    if (speaking_) {
      utterance_.append(bytes);
      ++utterFrames_;
      ++quietFrames_;
    } else {
      noiseFloor_ = noiseFloor_ * 0.95 + rms * 0.05;
    }
    /* 0.2 s pre-roll */
    preRoll_.append(bytes);
    if (preRoll_.size() > kFrameSamples * 2 * 2) preRoll_.remove(0, preRoll_.size() - kFrameSamples * 2 * 2);
  }

  if (speaking_ && (quietFrames_ >= quietFramesToEnd_ || utterFrames_ >= kMaxUtteranceFrames)) {
    if (utterFrames_ - quietFrames_ >= kMinSpeechFrames || utterFrames_ >= kMaxUtteranceFrames) {
      submitUtterance();
    }
    speaking_ = false;
    quietFrames_ = 0;
    utterFrames_ = 0;
    utterance_.clear();
    preRoll_.clear();
  }
}

void VoiceRecognizer::submitUtterance() {
  if (utterance_.isEmpty()) return;
  if (offline_) {
    /* Offline: tinyasr already has every sample and finds sentence ends
       itself; this only moves the pill to «লিখছি…». */
    utterance_.clear();
    emit phraseSubmitted();
    return;
  }
  QUrl url(QString::fromLatin1(kSpeechUrl));
  QUrlQuery q;
  q.addQueryItem(QStringLiteral("client"), QStringLiteral("chromium"));
  q.addQueryItem(QStringLiteral("lang"), language_);
  q.addQueryItem(QStringLiteral("key"), QString::fromLatin1(kSpeechKey));
  url.setQuery(q);

  QNetworkRequest req(url);
  req.setHeader(QNetworkRequest::ContentTypeHeader, QStringLiteral("audio/l16; rate=16000"));
  req.setHeader(QNetworkRequest::UserAgentHeader,
                QStringLiteral("Mozilla/5.0 (Windows NT 10.0; Win64; x64) MatraKi/%1").arg(QStringLiteral(PROJECT_VERSION)));
#if QT_VERSION >= QT_VERSION_CHECK(5, 15, 0)
  req.setTransferTimeout(20000);
#endif
  const int seq = nextSeq_++;
  req.setAttribute(QNetworkRequest::User, seq);
  ++pending_;
  nam_->post(req, utterance_);
  utterance_.clear();
  emit phraseSubmitted();
}

void VoiceRecognizer::onReplyFinished(QNetworkReply *reply) {
  reply->deleteLater();
  --pending_;
  const int seq = reply->request().attribute(QNetworkRequest::User).toInt();
  QString text;

  if (reply->error() != QNetworkReply::NoError) {
    const QNetworkReply::NetworkError e = reply->error();
    const bool offline = e == QNetworkReply::HostNotFoundError || e == QNetworkReply::ConnectionRefusedError ||
                         e == QNetworkReply::TimeoutError || e == QNetworkReply::TemporaryNetworkFailureError ||
                         e == QNetworkReply::NetworkSessionFailedError || e == QNetworkReply::UnknownNetworkError ||
                         e == QNetworkReply::OperationCanceledError;
    if (!networkErrorShown_) {
      networkErrorShown_ = true;
      if (offline) {
        emit networkError(QStringLiteral("ইন্টারনেট সংযোগ নেই — ভয়েস টাইপিংয়ে ইন্টারনেট লাগে।"));
      } else {
        const int http = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
        emit networkError(QStringLiteral("স্পিচ সার্ভার সাড়া দেয়নি (কোড %1) — একটু পরে আবার বলুন।").arg(http));
      }
    }
  } else {
    networkErrorShown_ = false;
    const QList<QByteArray> lines = reply->readAll().split('\n');
    for (const QByteArray &line : lines) {
      const QByteArray trimmed = line.trimmed();
      if (trimmed.isEmpty()) continue;
      const QJsonArray result = QJsonDocument::fromJson(trimmed).object().value(QStringLiteral("result")).toArray();
      if (result.isEmpty()) continue;
      const QJsonArray alts = result.at(0).toObject().value(QStringLiteral("alternative")).toArray();
      if (alts.isEmpty()) continue;
      text = alts.at(0).toObject().value(QStringLiteral("transcript")).toString().trimmed();
      if (!text.isEmpty()) break;
    }
  }

  results_.insert(seq, text);
  flushResultsInOrder();
  if (!listening_ && pending_ == 0) emit idle();
}

void VoiceRecognizer::flushResultsInOrder() {
  while (results_.contains(nextToEmit_)) {
    const QString text = results_.take(nextToEmit_);
    ++nextToEmit_;
    if (!text.isEmpty()) emit textReady(text);
  }
}
