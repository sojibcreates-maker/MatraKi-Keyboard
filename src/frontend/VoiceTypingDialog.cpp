/*
 *  MatraKi Keyboard — Real-Time Live Voice Typing Dialog (Onyx Design System)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  How it works
 *  ------------
 *  1. The default microphone is captured natively with QAudioInput and
 *     converted to 16 kHz / mono / 16-bit PCM (any device format works).
 *  2. A light RMS voice-activity detector with an adaptive noise floor cuts
 *     the stream into utterances (speech followed by ~0.8 s of silence).
 *  3. Each utterance is POSTed asynchronously to Google's speech endpoint
 *     (the one used by the SpeechRecognition library). Replies may come back
 *     in any order; text is appended strictly in the order it was spoken.
 *  Nothing here blocks the UI thread.
 */

#include "VoiceTypingDialog.h"
#include "MatraKiIcons.h"
#include "MatraKiLogo.h"
#include "MatraKiWindowChrome.h"
#include "ThemeManager.h"
#include "WinIntegration.h"

#include <QApplication>
#ifdef MATRAKI_HAVE_QTMULTIMEDIA
#include <QAudioDeviceInfo>
#include <QAudioInput>
#endif
#include <QCheckBox>
#include <QClipboard>
#include <QCloseEvent>
#include <QComboBox>
#include <QDesktopServices>
#include <QFile>
#include <QGuiApplication>
#include <QHBoxLayout>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QLabel>
#include <QMoveEvent>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QPlainTextEdit>
#include <QProcess>
#include <QStandardPaths>
#include <QProgressBar>
#include <QPushButton>
#include <QScreen>
#include <QSettings>
#include <QTimer>
#include <QUrl>
#include <QUrlQuery>
#include <QVBoxLayout>
#include <QtEndian>

#include <cmath>
#include <memory>
#include <cstring>

namespace {
constexpr int kRate = 16000;
constexpr int kFrameSamples = 3200;          // 0.2 s
constexpr int kQuietFramesToEnd = 4;          // 0.8 s of silence ends an utterance
constexpr int kMaxUtteranceFrames = 60;       // 12 s hard cap per request
constexpr int kMinUtteranceFrames = 2;        // ignore clicks shorter than 0.4 s
constexpr double kMinThreshold = 220.0;       // same floor as the old script
constexpr double kMaxThreshold = 2200.0;

const char *kSpeechUrl = "http://www.google.com/speech-api/v2/recognize";
const char *kSpeechKey = "AIzaSyBOti4mM-6x9WDnZIjIeyEU21OpBXqWBgw";

QString hotkeyHint() {
#ifdef _WIN32
  return QStringLiteral("শর্টকাট: Ctrl+Shift+Space — যেকোনো অ্যাপ থেকে ভয়েস টাইপিং চালু/বন্ধ করুন");
#else
  return QString();
#endif
}

QSettings &store() {
  static QSettings s(QStringLiteral("MatraKi"), QStringLiteral("Keyboard"));
  return s;
}
} // namespace

VoiceTypingDialog::VoiceTypingDialog(QWidget *parent) : QDialog(parent) {
  setWindowFlags(Qt::Dialog | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint);
  setAttribute(Qt::WA_TranslucentBackground);
  setWindowTitle(QStringLiteral("MatraKi · লাইভ ভয়েস টাইপিং"));
  setMinimumSize(420, 340);
  resize(580, 460);
  new MatraKiWindowDrag(this);

  elapsedTimer_ = new QTimer(this);
  elapsedTimer_->setInterval(1000);
  connect(elapsedTimer_, &QTimer::timeout, this, &VoiceTypingDialog::onTimerTick);

  nam_ = new QNetworkAccessManager(this);
  connect(nam_, &QNetworkAccessManager::finished, this, &VoiceTypingDialog::onReplyFinished);

  auto *outer = new QVBoxLayout(this);
  outer->setContentsMargins(10, 10, 10, 10);

  card_ = new QWidget(this);
  card_->setObjectName(QStringLiteral("onyxCard"));
  outer->addWidget(card_);

  auto *root = new QVBoxLayout(card_);
  root->setContentsMargins(22, 18, 22, 18);
  root->setSpacing(10);

  /* Header */
  auto *header = new QHBoxLayout();
  header->setSpacing(12);
  logo_ = new MatraKiLogo(card_);
  logo_->setFixedSize(36, 36);
  header->addWidget(logo_);

  auto *titleCol = new QVBoxLayout();
  titleCol->setSpacing(2);
  lblTitle_ = new QLabel(QStringLiteral("লাইভ ভয়েস টাইপিং (Real-Time)"), card_);
  lblSub_ = new QLabel(QStringLiteral("কথা বলার সাথে সাথেই লাইভ বাংলা ও ইংরেজি টেক্সট হবে"), card_);
  lblSub_->setWordWrap(true);
  titleCol->addWidget(lblTitle_);
  titleCol->addWidget(lblSub_);
  header->addLayout(titleCol, 1);

  btnClose_ = new QPushButton(card_);
  btnClose_->setObjectName(QStringLiteral("btnClose"));
  btnClose_->setFixedSize(30, 30);
  btnClose_->setCursor(Qt::PointingHandCursor);
  btnClose_->setToolTip(QStringLiteral("বন্ধ করুন"));
  connect(btnClose_, &QPushButton::clicked, this, &QDialog::close);
  header->addWidget(btnClose_);
  root->addLayout(header);

  /* Controls row */
  auto *ctrlRow = new QHBoxLayout();
  ctrlRow->setSpacing(10);

  comboLang_ = new QComboBox(card_);
  comboLang_->addItem(QStringLiteral("বাংলা (bn-BD)"), QStringLiteral("bn-BD"));
  comboLang_->addItem(QStringLiteral("English (en-US)"), QStringLiteral("en-US"));
  comboLang_->setToolTip(QStringLiteral("কোন ভাষায় কথা বলবেন"));
  connect(comboLang_, QOverload<int>::of(&QComboBox::currentIndexChanged), this, [this](int) { saveState(); });

  btnRecord_ = new QPushButton(QStringLiteral("লাইভ বলা শুরু করুন"), card_);
  btnRecord_->setObjectName(QStringLiteral("btnPrimary"));
  btnRecord_->setCursor(Qt::PointingHandCursor);
  btnRecord_->setMinimumWidth(150);
  connect(btnRecord_, &QPushButton::clicked, this, &VoiceTypingDialog::toggleRecording);

  auto *btnWebVoice = new QPushButton(QStringLiteral("ওয়েব ভয়েস"), card_);
  btnWebVoice->setCursor(Qt::PointingHandCursor);
  btnWebVoice->setToolTip(QStringLiteral("ব্রাউজারে লাইভ ভয়েস টাইপিং খুলুন"));
  connect(btnWebVoice, &QPushButton::clicked, this, []() {
    QDesktopServices::openUrl(QUrl(QStringLiteral("https://sojibcreates-maker.github.io/MatraKi-Keyboard/#studio")));
  });

  ctrlRow->addWidget(comboLang_);
  ctrlRow->addWidget(btnRecord_, 1);
  ctrlRow->addWidget(btnWebVoice);
  root->addLayout(ctrlRow);

  chkAutoType_ = new QCheckBox(QStringLiteral("বলার সাথে সাথে সক্রিয় অ্যাপে অটো-পেস্ট করুন"), card_);
  chkAutoType_->setChecked(false);
  connect(chkAutoType_, &QCheckBox::toggled, this, [this](bool) { saveState(); });
  root->addWidget(chkAutoType_);

  levelBar_ = new QProgressBar(card_);
  levelBar_->setObjectName(QStringLiteral("levelBar"));
  levelBar_->setRange(0, 100);
  levelBar_->setValue(0);
  levelBar_->setTextVisible(false);
  levelBar_->setFixedHeight(6);
  levelBar_->setToolTip(QStringLiteral("মাইক্রোফোনের শব্দের মাত্রা"));
  root->addWidget(levelBar_);

  auto *statusRow = new QHBoxLayout();
  statusRow->setSpacing(8);
  lblStatus_ = new QLabel(QStringLiteral("প্রস্তুত — বাটনে ক্লিক করে কথা বলুন, সাথে সাথেই লেখা হবে"), card_);
  lblStatus_->setWordWrap(true);
  statusRow->addWidget(lblStatus_, 1);
  btnPrivacy_ = new QPushButton(QStringLiteral("মাইক্রোফোন সেটিংস"), card_);
  btnPrivacy_->setCursor(Qt::PointingHandCursor);
  btnPrivacy_->setToolTip(QStringLiteral("Windows Settings → Privacy → Microphone খুলুন"));
  btnPrivacy_->setVisible(false);
  connect(btnPrivacy_, &QPushButton::clicked, this, []() { WinIntegration::openMicrophonePrivacySettings(); });
  statusRow->addWidget(btnPrivacy_, 0, Qt::AlignTop);
  root->addLayout(statusRow);

  editResult_ = new QPlainTextEdit(card_);
  editResult_->setPlaceholderText(QStringLiteral("আপনি কথা বলার সাথে সাথেই লাইভ টেক্সট এখানে যুক্ত হতে থাকবে..."));
  editResult_->setMinimumHeight(90);
  root->addWidget(editResult_, 1);

  lblHotkey_ = new QLabel(hotkeyHint(), card_);
  lblHotkey_->setWordWrap(true);
  lblHotkey_->setVisible(!lblHotkey_->text().isEmpty());
  root->addWidget(lblHotkey_);

  /* Footer */
  auto *footer = new QHBoxLayout();
  footer->setSpacing(8);
  btnClear_ = new QPushButton(QStringLiteral("মুছুন"), card_);
  btnClear_->setCursor(Qt::PointingHandCursor);
  btnCopy_ = new QPushButton(QStringLiteral("কপি করুন"), card_);
  btnCopy_->setCursor(Qt::PointingHandCursor);
  btnPaste_ = new QPushButton(QStringLiteral("অ্যাপে পেস্ট করুন"), card_);
  btnPaste_->setObjectName(QStringLiteral("btnPrimary"));
  btnPaste_->setCursor(Qt::PointingHandCursor);

  connect(btnClear_, &QPushButton::clicked, this, &VoiceTypingDialog::clearText);
  connect(btnCopy_, &QPushButton::clicked, this, &VoiceTypingDialog::copyResult);
  connect(btnPaste_, &QPushButton::clicked, this, &VoiceTypingDialog::pasteToActiveApp);

  footer->addWidget(btnClear_);
  footer->addStretch();
  footer->addWidget(btnCopy_);
  footer->addWidget(btnPaste_);
  root->addLayout(footer);

  /* Restore the last language, auto-paste choice and window position. */
  {
    const QSignalBlocker b1(comboLang_);
    const QSignalBlocker b2(chkAutoType_);
    setLanguage(store().value(QStringLiteral("voice/language"), QStringLiteral("bn-BD")).toString());
    chkAutoType_->setChecked(store().value(QStringLiteral("voice/autoPaste"), false).toBool());
  }
  const QPoint savedPos = store().value(QStringLiteral("voice/position")).toPoint();
  if (!savedPos.isNull()) {
    const QScreen *scr = QGuiApplication::screenAt(savedPos + QPoint(40, 40));
    if (scr) move(savedPos);
  }

  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, &VoiceTypingDialog::applyTheme);
  applyTheme();
}

VoiceTypingDialog::~VoiceTypingDialog() {
  /* No signals while being destroyed: listeners may already be gone. */
  blockSignals(true);
  stopRecording();
}

/* ------------------------------------------------------------------ */
/*  Appearance & state                                                */
/* ------------------------------------------------------------------ */

void VoiceTypingDialog::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  setStyleSheet(QStringLiteral(
      "#onyxCard { background:%1; border:1px solid %2; border-radius:16px; }"
      "QLabel, QCheckBox { color:%3; font-size:13px; }"
      "QComboBox { background:%4; color:%3; border:1px solid %2; border-radius:8px; padding:6px 12px; font-size:13px; }"
      "QPlainTextEdit { background:%4; color:%3; border:1px solid %2; border-radius:10px; padding:10px; font-size:15px; }"
      "QPlainTextEdit:focus { border:1px solid %5; }"
      "QPushButton { background:%6; color:%3; border:1px solid %2; border-radius:999px; padding:8px 16px; font-weight:600; font-size:12.5px; }"
      "QPushButton:hover { border-color:%5; }"
      "QPushButton#btnPrimary { background:%7; color:%8; border:1px solid %7; }"
      "QPushButton#btnPrimary:hover { background:%9; }"
      "QPushButton#btnClose { background:transparent; border:1px solid transparent; border-radius:15px; padding:0; }"
      "QPushButton#btnClose:hover { background:%6; border-color:%2; }"
      "QProgressBar#levelBar { background:%4; border:none; border-radius:3px; }"
      "QProgressBar#levelBar::chunk { background:%5; border-radius:3px; }")
      .arg(p.surface, p.border, p.text, p.bg, p.accent, p.surfaceAlt, p.brand, p.onBrand, p.brandHover));

  lblTitle_->setStyleSheet(QStringLiteral("color:%1; font-size:16px; font-weight:700;").arg(p.text));
  lblSub_->setStyleSheet(QStringLiteral("color:%1; font-size:12px;").arg(p.textMuted));
  lblHotkey_->setStyleSheet(QStringLiteral("color:%1; font-size:11.5px;").arg(p.textMuted));
  lblStatus_->setStyleSheet(QStringLiteral("color:%1; font-size:12.5px; font-weight:600;").arg(p.accent));
  btnClose_->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, p.icon, 16)));
  btnRecord_->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Mic, p.onBrand, 16)));
}

QString VoiceTypingDialog::language() const {
  return comboLang_->currentData().toString();
}

void VoiceTypingDialog::setLanguage(const QString &code) {
  const int idx = comboLang_->findData(code);
  if (idx >= 0) comboLang_->setCurrentIndex(idx);
}

void VoiceTypingDialog::saveState() {
  store().setValue(QStringLiteral("voice/language"), language());
  store().setValue(QStringLiteral("voice/autoPaste"), chkAutoType_->isChecked());
}

void VoiceTypingDialog::setStatus(const QString &text, bool error) {
  const MatraKiPalette p = ThemeManager::instance().palette();
  lblStatus_->setStyleSheet(QStringLiteral("color:%1; font-size:12.5px; font-weight:600;")
                                .arg(error ? p.danger : p.accent));
  lblStatus_->setText(text);
  if (!error) btnPrivacy_->setVisible(false);
}

void VoiceTypingDialog::showError(const QString &text, bool offerPrivacySettings) {
  setStatus(text, true);
#ifdef _WIN32
  btnPrivacy_->setVisible(offerPrivacySettings);
#else
  Q_UNUSED(offerPrivacySettings);
  btnPrivacy_->setVisible(false);
#endif
}

void VoiceTypingDialog::updateRecordButton() {
  if (recording_) {
    btnRecord_->setText(QStringLiteral("থামান  %1:%2")
                            .arg(elapsedSec_ / 60, 2, 10, QLatin1Char('0'))
                            .arg(elapsedSec_ % 60, 2, 10, QLatin1Char('0')));
  } else {
    btnRecord_->setText(QStringLiteral("লাইভ বলা শুরু করুন"));
  }
}

void VoiceTypingDialog::closeEvent(QCloseEvent *event) {
  /* Never keep the microphone open behind a closed window. */
  stopRecording();
  store().setValue(QStringLiteral("voice/position"), pos());
  QDialog::closeEvent(event);
}

void VoiceTypingDialog::moveEvent(QMoveEvent *event) {
  QDialog::moveEvent(event);
  if (isVisible()) store().setValue(QStringLiteral("voice/position"), pos());
}

void VoiceTypingDialog::setTargetWindow(quintptr hwnd) {
  if (hwnd && !WinIntegration::isOwnWindow(hwnd)) targetHwnd_ = hwnd;
}

void VoiceTypingDialog::toggleHotkeySession(quintptr targetHwnd) {
  if (recording_) {
    stopRecording();
    return;
  }
  setTargetWindow(targetHwnd);
  hotkeySession_ = true;
  chkAutoType_->setChecked(true);
  if (!isVisible()) {
    /* Show the panel but leave keyboard focus in the user's app. */
    setAttribute(Qt::WA_ShowWithoutActivating, true);
    show();
    setAttribute(Qt::WA_ShowWithoutActivating, false);
  }
  raise();
  startRecording();
}

/* ------------------------------------------------------------------ */
/*  Capture                                                           */
/* ------------------------------------------------------------------ */

void VoiceTypingDialog::toggleRecording() {
  if (recording_) {
    stopRecording();
  } else {
    hotkeySession_ = false;
    startRecording();
  }
}

void VoiceTypingDialog::startRecording() {
  if (recording_) return;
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

  /* Developer hook: MATRAKI_VOICE_TEST_PCM=/path/to/16k-mono-s16le.raw feeds a
     recording through the whole pipeline (VAD, recognition, paste) in real
     time, without a microphone. */
  const QString testPcm = qEnvironmentVariable("MATRAKI_VOICE_TEST_PCM");
  if (!testPcm.isEmpty()) {
    QFile f(testPcm);
    if (f.open(QIODevice::ReadOnly)) {
      auto data = std::make_shared<QByteArray>(f.readAll() + QByteArray(kRate * 2 * 2, '\0'));
      auto offset = std::make_shared<int>(0);
      inRate_ = kRate; inChannels_ = 1; inKind_ = S16; inBigEndian_ = false; fastPath_ = true;
      auto *feeder = new QTimer(this);
      feeder->setInterval(100);
      connect(feeder, &QTimer::timeout, this, [this, feeder, data, offset]() {
        if (!recording_ || *offset >= data->size()) { feeder->deleteLater(); return; }
        const QByteArray chunk = data->mid(*offset, kRate / 10 * 2);
        *offset += chunk.size();
        convertAndProcess(chunk);
      });
      feeder->start();
      recording_ = true;
      elapsedSec_ = 0;
      elapsedTimer_->start();
      updateRecordButton();
      setStatus(QStringLiteral("● পরীক্ষামূলক অডিও চালানো হচ্ছে..."));
      emit recordingChanged(true);
      return;
    }
  }

#ifdef MATRAKI_HAVE_QTMULTIMEDIA
  const QAudioDeviceInfo dev = QAudioDeviceInfo::defaultInputDevice();
  if (dev.isNull()) {
    showError(QStringLiteral("কোনো মাইক্রোফোন পাওয়া যায়নি। মাইক্রোফোন/হেডসেট সংযুক্ত করে আবার চেষ্টা করুন।"), true);
    return;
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
    showError(QStringLiteral("এই মাইক্রোফোনের অডিও ফরম্যাট সমর্থিত নয়। অন্য মাইক্রোফোন বেছে নিন।"), true);
    return;
  }
  inRate_ = fmt.sampleRate();
  inChannels_ = fmt.channelCount();
  inBigEndian_ = fmt.byteOrder() == QAudioFormat::BigEndian;
  fastPath_ = inRate_ == kRate && inChannels_ == 1 && inKind_ == S16 && !inBigEndian_;

  audio_ = new QAudioInput(dev, fmt, this);
  audio_->setBufferSize(fmt.bytesForDuration(200000));
  connect(audio_, &QAudioInput::stateChanged, this, [this](QAudio::State state) {
    if (!audio_ || !recording_) return;
    if (state == QAudio::StoppedState && audio_->error() != QAudio::NoError) {
      onAudioFailure(audio_->error() == QAudio::OpenError);
    }
  });
  audioDev_ = audio_->start();
  if (!audioDev_ || audio_->error() != QAudio::NoError) {
    const QAudio::Error err = audio_->error();
    audio_->deleteLater();
    audio_ = nullptr;
    audioDev_ = nullptr;
    if (err == QAudio::OpenError) {
      showError(QStringLiteral("মাইক্রোফোন চালু করা যায়নি — অন্য কোনো অ্যাপ হয়তো এটি ব্যবহার করছে, অথবা "
                               "Windows Settings → Privacy → Microphone-এ অনুমতি বন্ধ আছে।"),
                true);
    } else {
      showError(QStringLiteral("মাইক্রোফোন চালু করা যায়নি। মাইক্রোফোন সংযোগ পরীক্ষা করুন।"), true);
    }
    return;
  }
#else
  /* Linux build without Qt Multimedia: stream raw PCM from ALSA's arecord
     asynchronously (no waitFor* calls). */
  const QString arecord = QStandardPaths::findExecutable(QStringLiteral("arecord"));
  if (arecord.isEmpty()) {
    showError(QStringLiteral("মাইক্রোফোন রেকর্ডার (arecord / alsa-utils) পাওয়া যায়নি। alsa-utils ইনস্টল করুন।"), false);
    return;
  }
  inRate_ = kRate;
  inChannels_ = 1;
  inKind_ = S16;
  inBigEndian_ = false;
  fastPath_ = true;
  recorder_ = new QProcess(this);
  recorder_->setReadChannel(QProcess::StandardOutput);
  connect(recorder_, &QProcess::errorOccurred, this, [this](QProcess::ProcessError e) {
    if (recording_ && e == QProcess::FailedToStart) onAudioFailure(false);
  });
  connect(recorder_, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished), this,
          [this](int, QProcess::ExitStatus) {
            if (recording_) onAudioFailure(false);
          });
  recorder_->start(arecord, {QStringLiteral("-q"), QStringLiteral("-f"), QStringLiteral("S16_LE"),
                             QStringLiteral("-r"), QString::number(kRate), QStringLiteral("-c"),
                             QStringLiteral("1"), QStringLiteral("-t"), QStringLiteral("raw")});
  audioDev_ = recorder_;
#endif
  connect(audioDev_, &QIODevice::readyRead, this, &VoiceTypingDialog::onAudioReady);

  recording_ = true;
  elapsedSec_ = 0;
  elapsedTimer_->start();
  updateRecordButton();
  setStatus(hotkeySession_ ? QStringLiteral("● লাইভ শুনছি... কথা বলুন — লেখা আপনার অ্যাপে চলে যাবে")
                           : QStringLiteral("● লাইভ শুনছি... কথা বলুন"));
  if (WinIntegration::microphoneBlockedByPrivacy()) {
    /* Windows still opens the device but feeds silence; tell the user why. */
    showError(QStringLiteral("মাইক্রোফোন ব্যবহারের অনুমতি বন্ধ আছে। Windows Settings → Privacy & security → "
                             "Microphone থেকে \"Let desktop apps access your microphone\" চালু করুন।"),
              true);
  }
  emit recordingChanged(true);
}

void VoiceTypingDialog::stopRecording() {
  const bool wasRecording = recording_;
  recording_ = false;
  if (elapsedTimer_) elapsedTimer_->stop();

  if (audioDev_) {
    /* Drain what is already buffered so the last words are not lost. */
    disconnect(audioDev_, nullptr, this, nullptr);
    const QByteArray tail = audioDev_->readAll();
    if (!tail.isEmpty()) convertAndProcess(tail);
    audioDev_ = nullptr;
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
    recorder_->kill();  // asynchronous; the process object reaps itself
    connect(recorder_, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished), recorder_,
            &QObject::deleteLater);
    recorder_ = nullptr;
  }

  if (speaking_ && utterFrames_ >= kMinUtteranceFrames) {
    submitUtterance();
  }
  speaking_ = false;
  utterance_.clear();
  if (levelBar_) levelBar_->setValue(0);

  if (btnRecord_) updateRecordButton();
  if (wasRecording) {
    if (lblStatus_ && !lblStatus_->text().startsWith(QStringLiteral("✓")) && pending_ == 0) {
      setStatus(QStringLiteral("থামানো হয়েছে।"));
    } else if (pending_ > 0) {
      setStatus(QStringLiteral("শেষ অংশটি লেখায় রূপান্তর হচ্ছে..."));
    }
    hotkeySession_ = false;
    emit recordingChanged(false);
  }
}

void VoiceTypingDialog::onAudioFailure(bool permissionLike) {
  stopRecording();
  if (permissionLike) {
    showError(QStringLiteral("মাইক্রোফোন ব্যবহারের অনুমতি পাওয়া যায়নি। Windows Settings → Privacy → Microphone "
                             "থেকে অনুমতি দিন।"),
              true);
  } else {
    showError(QStringLiteral("মাইক্রোফোন বিচ্ছিন্ন হয়ে গেছে বা কাজ করছে না। সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"), true);
  }
}

void VoiceTypingDialog::onTimerTick() {
  ++elapsedSec_;
  updateRecordButton();

  /* A device that delivers only digital silence for a few seconds is almost
     always blocked by the privacy switch (Windows feeds zeros then). */
  if (recording_ && elapsedSec_ == 4 && capturedSamples_ > kRate && peakSinceStart_ == 0) {
    showError(QStringLiteral("মাইক্রোফোন থেকে কোনো শব্দ আসছে না। মাইক মিউট আছে কি না দেখুন, অথবা "
                             "Windows Settings → Privacy → Microphone-এ অনুমতি দিন।"),
              true);
  }
}

void VoiceTypingDialog::onAudioReady() {
  if (!audioDev_) return;
  const QByteArray raw = audioDev_->readAll();
  if (!raw.isEmpty()) convertAndProcess(raw);
}

void VoiceTypingDialog::convertAndProcess(const QByteArray &raw) {
  if (fastPath_) {
    const int count = raw.size() / 2;
    QVector<qint16> tmp(count);
    std::memcpy(tmp.data(), raw.constData(), size_t(count) * 2);
    processPcm16(tmp.constData(), count);
    return;
  }

  /* Generic path: decode -> downmix to mono float -> linear resample. */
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

void VoiceTypingDialog::processPcm16(const qint16 *samples, int count) {
  capturedSamples_ += count;
  pcm16_.reserve(pcm16_.size() + count);
  for (int i = 0; i < count; ++i) pcm16_.append(samples[i]);

  int offset = 0;
  while (pcm16_.size() - offset >= kFrameSamples) {
    handleFrame(pcm16_.constData() + offset, kFrameSamples);
    offset += kFrameSamples;
  }
  if (offset > 0) pcm16_.remove(0, offset);
}

void VoiceTypingDialog::handleFrame(const qint16 *frame, int count) {
  double sum = 0.0;
  int peak = 0;
  for (int i = 0; i < count; ++i) {
    const int s = frame[i];
    sum += double(s) * s;
    peak = qMax(peak, qAbs(s));
  }
  const double rms = std::sqrt(sum / qMax(1, count));
  peakSinceStart_ = qMax(peakSinceStart_, peak);

  /* Level meter: roughly logarithmic so quiet speech still moves it. */
  if (levelBar_) {
    const double db = rms > 1.0 ? 20.0 * std::log10(rms / 32768.0) : -90.0; // -90..0
    levelBar_->setValue(qBound(0, int((db + 60.0) * 100.0 / 60.0), 100));
  }

  const double threshold = qBound(kMinThreshold, noiseFloor_ * 2.5, kMaxThreshold);
  const QByteArray bytes(reinterpret_cast<const char *>(frame), count * int(sizeof(qint16)));

  if (rms > threshold) {
    if (!speaking_) {
      speaking_ = true;
      utterance_ = preRoll_;  // keep the syllable that triggered detection
      utterFrames_ = preRoll_.isEmpty() ? 0 : 1;
      setStatus(QStringLiteral("● কথা শনাক্ত হচ্ছে..."));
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
      noiseFloor_ = noiseFloor_ * 0.92 + rms * 0.08;
    }
    preRoll_ = bytes;
  }

  if (speaking_ && (quietFrames_ >= kQuietFramesToEnd || utterFrames_ >= kMaxUtteranceFrames)) {
    if (utterFrames_ - quietFrames_ >= kMinUtteranceFrames || utterFrames_ >= kMaxUtteranceFrames) {
      submitUtterance();
    }
    speaking_ = false;
    quietFrames_ = 0;
    utterFrames_ = 0;
    utterance_.clear();
  }
}

/* ------------------------------------------------------------------ */
/*  Recognition                                                       */
/* ------------------------------------------------------------------ */

void VoiceTypingDialog::submitUtterance() {
  if (utterance_.isEmpty()) return;

  QUrl url(QString::fromLatin1(kSpeechUrl));
  QUrlQuery q;
  q.addQueryItem(QStringLiteral("client"), QStringLiteral("chromium"));
  q.addQueryItem(QStringLiteral("lang"), language());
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
}

void VoiceTypingDialog::onReplyFinished(QNetworkReply *reply) {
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
        showError(QStringLiteral("ইন্টারনেট সংযোগ নেই — ভয়েস টাইপিংয়ের জন্য ইন্টারনেট প্রয়োজন। সংযোগ ঠিক করে আবার বলুন।"),
                  false);
      } else {
        const int http = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
        showError(QStringLiteral("স্পিচ সার্ভার সাড়া দেয়নি (কোড %1)। একটু পরে আবার চেষ্টা করুন।").arg(http), false);
      }
    }
  } else {
    networkErrorShown_ = false;
    /* The endpoint answers with one JSON object per line; the first lines
       are usually {"result":[]}. Take the first real transcript. */
    const QList<QByteArray> lines = reply->readAll().split('\n');
    for (const QByteArray &line : lines) {
      const QByteArray trimmed = line.trimmed();
      if (trimmed.isEmpty()) continue;
      const QJsonDocument doc = QJsonDocument::fromJson(trimmed);
      const QJsonArray result = doc.object().value(QStringLiteral("result")).toArray();
      if (result.isEmpty()) continue;
      const QJsonArray alts = result.at(0).toObject().value(QStringLiteral("alternative")).toArray();
      if (alts.isEmpty()) continue;
      text = alts.at(0).toObject().value(QStringLiteral("transcript")).toString().trimmed();
      if (!text.isEmpty()) break;
    }
  }

  results_.insert(seq, text);
  flushResultsInOrder();

  if (!recording_ && pending_ == 0 && !lblStatus_->text().startsWith(QStringLiteral("✓")) &&
      !btnPrivacy_->isVisible() && !networkErrorShown_) {
    setStatus(QStringLiteral("থামানো হয়েছে।"));
  }
}

void VoiceTypingDialog::flushResultsInOrder() {
  while (results_.contains(nextToEmit_)) {
    const QString text = results_.take(nextToEmit_);
    ++nextToEmit_;
    if (!text.isEmpty()) appendRecognizedText(text);
  }
}

void VoiceTypingDialog::appendRecognizedText(const QString &text) {
  if (text.isEmpty()) return;
  editResult_->moveCursor(QTextCursor::End);
  if (!editResult_->document()->isEmpty()) editResult_->insertPlainText(QStringLiteral(" "));
  editResult_->insertPlainText(text);
  editResult_->ensureCursorVisible();

  setStatus(QStringLiteral("✓ লাইভ যুক্ত হয়েছে: \"%1\"").arg(text.left(32)));

  if (chkAutoType_->isChecked()) {
    pasteQueue_.append(text + QLatin1Char(' '));
    pumpPasteQueue();
  } else if (QClipboard *cb = QApplication::clipboard()) {
    cb->setText(editResult_->toPlainText());
  }
}

/* ------------------------------------------------------------------ */
/*  Pasting into the user's app                                       */
/* ------------------------------------------------------------------ */

void VoiceTypingDialog::pumpPasteQueue() {
  if (pasteBusy_ || pasteQueue_.isEmpty()) return;
  pasteBusy_ = true;
  const QString chunk = pasteQueue_.takeFirst();
  if (QClipboard *cb = QApplication::clipboard()) cb->setText(chunk);

  int delay = 60;
#ifdef _WIN32
  const quintptr fg = WinIntegration::foregroundWindow();
  if (WinIntegration::isOwnWindow(fg) || !fg) {
    /* Our own window has focus: hand it back to the app the user came from. */
    if (WinIntegration::isValidWindow(WinIntegration::lastExternalWindow())) targetHwnd_ = WinIntegration::lastExternalWindow();
    if (WinIntegration::isValidWindow(targetHwnd_)) {
      WinIntegration::activateWindow(targetHwnd_);
      delay = 160;
    } else {
      setStatus(QStringLiteral("✓ লেখা ক্লিপবোর্ডে আছে — যে অ্যাপে লিখতে চান সেখানে ক্লিক করে Ctrl+V চাপুন"));
      pasteBusy_ = false;
      QTimer::singleShot(0, this, &VoiceTypingDialog::pumpPasteQueue);
      return;
    }
  } else {
    targetHwnd_ = fg;  // the user moved to another app: follow them
  }
#endif

  QTimer::singleShot(delay, this, [this]() {
    if (!WinIntegration::sendPasteShortcut()) {
#ifndef _WIN32
      setStatus(QStringLiteral("✓ লেখা ক্লিপবোর্ডে আছে — অটো-পেস্টের জন্য xdotool ইনস্টল করুন, অথবা Ctrl+V চাপুন"));
#endif
    }
    /* Give the target app time to read the clipboard before the next chunk. */
    QTimer::singleShot(180, this, [this]() {
      pasteBusy_ = false;
      pumpPasteQueue();
    });
  });
}

void VoiceTypingDialog::copyResult() {
  const QString txt = editResult_->toPlainText().trimmed();
  if (txt.isEmpty()) {
    setStatus(QStringLiteral("কপি করার মতো কোনো টেক্সট নেই।"));
    return;
  }
  if (QClipboard *cb = QApplication::clipboard()) {
    cb->setText(txt);
    setStatus(QStringLiteral("✓ টেক্সট ক্লিপবোর্ডে কপি হয়েছে!"));
  }
}

void VoiceTypingDialog::pasteToActiveApp() {
  const QString txt = editResult_->toPlainText().trimmed();
  if (txt.isEmpty()) {
    setStatus(QStringLiteral("পেস্ট করার মতো কোনো টেক্সট নেই।"));
    return;
  }
  if (QClipboard *cb = QApplication::clipboard()) {
    cb->setText(txt);
  }
  hide();
#ifdef _WIN32
  if (WinIntegration::isValidWindow(WinIntegration::lastExternalWindow())) targetHwnd_ = WinIntegration::lastExternalWindow();
  if (WinIntegration::isValidWindow(targetHwnd_)) {
    WinIntegration::activateWindow(targetHwnd_);
  }
#endif
  QTimer::singleShot(200, this, []() { WinIntegration::sendPasteShortcut(); });
}

void VoiceTypingDialog::clearText() {
  editResult_->clear();
  setStatus(QStringLiteral("পরিষ্কার করা হয়েছে।"));
}
