/*
 *  MatraKi Keyboard — Voice Typing Dialog (Onyx Design System)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "VoiceTypingDialog.h"
#include "MatraKiIcons.h"
#include "MatraKiLogo.h"
#include "MatraKiWindowChrome.h"
#include "ThemeManager.h"

#include <QApplication>
#include <QClipboard>
#include <QComboBox>
#include <QDesktopServices>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QHBoxLayout>
#include <QLabel>
#include <QNetworkAccessManager>
#include <QPlainTextEdit>
#include <QProcess>
#include <QPushButton>
#include <QStandardPaths>
#include <QTimer>
#include <QUrl>
#include <QVBoxLayout>

VoiceTypingDialog::VoiceTypingDialog(QWidget *parent) : QDialog(parent) {
  setWindowFlags(Qt::Dialog | Qt::FramelessWindowHint);
  setAttribute(Qt::WA_TranslucentBackground);
  setWindowTitle(QStringLiteral("MatraKi · ভয়েস টাইপিং (Voice Typing)"));
  resize(560, 440);
  new MatraKiWindowDrag(this);

  nam_ = new QNetworkAccessManager(this);
  elapsedTimer_ = new QTimer(this);
  elapsedTimer_->setInterval(1000);
  connect(elapsedTimer_, &QTimer::timeout, this, &VoiceTypingDialog::onTimerTick);

  wavPath_ = QDir(QStandardPaths::writableLocation(QStandardPaths::TempLocation))
                 .filePath(QStringLiteral("matraki_voice.wav"));

  auto *outer = new QVBoxLayout(this);
  outer->setContentsMargins(10, 10, 10, 10);

  card_ = new QWidget(this);
  card_->setObjectName(QStringLiteral("onyxCard"));
  outer->addWidget(card_);

  auto *root = new QVBoxLayout(card_);
  root->setContentsMargins(22, 18, 22, 18);
  root->setSpacing(12);

  /* Header */
  auto *header = new QHBoxLayout();
  header->setSpacing(12);
  logo_ = new MatraKiLogo(card_);
  logo_->setFixedSize(36, 36);
  header->addWidget(logo_);

  auto *titleCol = new QVBoxLayout();
  titleCol->setSpacing(2);
  lblTitle_ = new QLabel(QStringLiteral("ভয়েস টাইপিং (Voice Typing)"), card_);
  lblSub_ = new QLabel(QStringLiteral("কথা বলে বাংলা ও ইংরেজিতে দ্রুত টাইপ করুন"), card_);
  titleCol->addWidget(lblTitle_);
  titleCol->addWidget(lblSub_);
  header->addLayout(titleCol, 1);

  btnClose_ = new QPushButton(card_);
  btnClose_->setObjectName(QStringLiteral("btnClose"));
  btnClose_->setFixedSize(30, 30);
  btnClose_->setCursor(Qt::PointingHandCursor);
  connect(btnClose_, &QPushButton::clicked, this, &QDialog::close);
  header->addWidget(btnClose_);
  root->addLayout(header);

  /* Controls row */
  auto *ctrlRow = new QHBoxLayout();
  ctrlRow->setSpacing(10);

  comboLang_ = new QComboBox(card_);
  comboLang_->addItem(QStringLiteral("বাংলা (bn-BD)"), QStringLiteral("bn-BD"));
  comboLang_->addItem(QStringLiteral("English (en-US)"), QStringLiteral("en-US"));

  btnRecord_ = new QPushButton(QStringLiteral("কথা বলা শুরু করুন"), card_);
  btnRecord_->setObjectName(QStringLiteral("btnPrimary"));
  btnRecord_->setCursor(Qt::PointingHandCursor);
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

  lblStatus_ = new QLabel(QStringLiteral("প্রস্তুত — মাইক্রোফোন বাটনে ক্লিক করে কথা বলুন"), card_);
  root->addWidget(lblStatus_);

  editResult_ = new QPlainTextEdit(card_);
  editResult_->setPlaceholderText(QStringLiteral("আপনার বলা কথা এখানে বাংলা বা ইংরেজি টেক্সট হিসেবে দেখাবে..."));
  root->addWidget(editResult_, 1);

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

  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, &VoiceTypingDialog::applyTheme);
  applyTheme();
}

VoiceTypingDialog::~VoiceTypingDialog() {
  if (recProc_ && recProc_->state() != QProcess::NotRunning) {
    recProc_->terminate();
    recProc_->waitForFinished(500);
  }
}

void VoiceTypingDialog::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  setStyleSheet(QStringLiteral(
      "#onyxCard { background:%1; border:1px solid %2; border-radius:16px; }"
      "QLabel { color:%3; font-size:13px; }"
      "QComboBox { background:%4; color:%3; border:1px solid %2; border-radius:8px; padding:6px 12px; font-size:13px; }"
      "QPlainTextEdit { background:%4; color:%3; border:1px solid %2; border-radius:10px; padding:10px; font-size:15px; }"
      "QPlainTextEdit:focus { border:1px solid %5; }"
      "QPushButton { background:%6; color:%3; border:1px solid %2; border-radius:999px; padding:8px 16px; font-weight:600; font-size:12.5px; }"
      "QPushButton:hover { border-color:%5; }"
      "QPushButton#btnPrimary { background:%7; color:%8; border:1px solid %7; }"
      "QPushButton#btnPrimary:hover { background:%9; }"
      "QPushButton#btnClose { background:transparent; border:1px solid transparent; border-radius:15px; padding:0; }"
      "QPushButton#btnClose:hover { background:%6; border-color:%2; }")
      .arg(p.surface, p.border, p.text, p.bg, p.accent, p.surfaceAlt, p.brand, p.onBrand, p.brandHover));

  lblTitle_->setStyleSheet(QStringLiteral("color:%1; font-size:16px; font-weight:700;").arg(p.text));
  lblSub_->setStyleSheet(QStringLiteral("color:%1; font-size:12px;").arg(p.textMuted));
  lblStatus_->setStyleSheet(QStringLiteral("color:%1; font-size:12.5px; font-weight:600;").arg(p.accent));
  btnClose_->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, p.icon, 16)));
  btnRecord_->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Mic, p.onBrand, 16)));
}

void VoiceTypingDialog::toggleRecording() {
  if (recording_) {
    stopRecording();
  } else {
    startRecording();
  }
}

void VoiceTypingDialog::startRecording() {
  QFile::remove(wavPath_);
  if (recProc_) {
    recProc_->deleteLater();
  }
  recProc_ = new QProcess(this);

#ifdef _WIN32
  recProc_->start(QStringLiteral("ffmpeg"),
                  {QStringLiteral("-y"), QStringLiteral("-f"), QStringLiteral("dshow"),
                   QStringLiteral("-i"), QStringLiteral("audio=default"),
                   QStringLiteral("-ar"), QStringLiteral("16000"),
                   QStringLiteral("-ac"), QStringLiteral("1"), wavPath_});
#elif defined(__APPLE__)
  recProc_->start(QStringLiteral("ffmpeg"),
                  {QStringLiteral("-y"), QStringLiteral("-f"), QStringLiteral("avfoundation"),
                   QStringLiteral("-i"), QStringLiteral(":0"),
                   QStringLiteral("-ar"), QStringLiteral("16000"),
                   QStringLiteral("-ac"), QStringLiteral("1"), wavPath_});
#else
  if (!QStandardPaths::findExecutable(QStringLiteral("arecord")).isEmpty()) {
    recProc_->start(QStringLiteral("arecord"),
                    {QStringLiteral("-f"), QStringLiteral("S16_LE"),
                     QStringLiteral("-r"), QStringLiteral("16000"),
                     QStringLiteral("-c"), QStringLiteral("1"),
                     QStringLiteral("-t"), QStringLiteral("wav"), wavPath_});
  } else {
    recProc_->start(QStringLiteral("ffmpeg"),
                    {QStringLiteral("-y"), QStringLiteral("-f"), QStringLiteral("pulse"),
                     QStringLiteral("-i"), QStringLiteral("default"),
                     QStringLiteral("-ar"), QStringLiteral("16000"),
                     QStringLiteral("-ac"), QStringLiteral("1"), wavPath_});
  }
#endif

  if (!recProc_->waitForStarted(1200)) {
    lblStatus_->setText(QStringLiteral("মাইক্রোফোন চালু করা যায়নি (arecord/ffmpeg প্রয়োজন)।"));
    return;
  }

  recording_ = true;
  elapsedSec_ = 0;
  elapsedTimer_->start();
  btnRecord_->setText(QStringLiteral("থামুন ও রূপান্তর করুন (00:00)"));
  lblStatus_->setText(QStringLiteral("● শুনছি... এখন বাংলা বা ইংরেজিতে কথা বলুন"));
}

void VoiceTypingDialog::onTimerTick() {
  ++elapsedSec_;
  btnRecord_->setText(QStringLiteral("থামুন ও রূপান্তর করুন (%1:%2)")
                          .arg(elapsedSec_ / 60, 2, 10, QLatin1Char('0'))
                          .arg(elapsedSec_ % 60, 2, 10, QLatin1Char('0')));
}

void VoiceTypingDialog::stopRecording() {
  recording_ = false;
  elapsedTimer_->stop();
  btnRecord_->setText(QStringLiteral("কথা বলা শুরু করুন"));

  if (recProc_ && recProc_->state() != QProcess::NotRunning) {
    recProc_->terminate();
    if (!recProc_->waitForFinished(1500)) {
      recProc_->kill();
      recProc_->waitForFinished(500);
    }
  }

  if (!QFileInfo::exists(wavPath_) || QFileInfo(wavPath_).size() < 2048) {
    lblStatus_->setText(QStringLiteral("কোনো অডিও রেকর্ড হয়নি, অনুগ্রহ করে আবার চেষ্টা করুন।"));
    return;
  }

  lblStatus_->setText(QStringLiteral("ভয়েস প্রসেস করা হচ্ছে..."));
  btnRecord_->setEnabled(false);
  transcribeAudio(wavPath_);
}

QString VoiceTypingDialog::findWhisperBinary() const {
  for (const QString &name : {QStringLiteral("whisper-cli"), QStringLiteral("whisper")}) {
    const QString found = QStandardPaths::findExecutable(name);
    if (!found.isEmpty()) return found;
  }
  return QString();
}

QString VoiceTypingDialog::findWhisperModel() const {
  const QString home = QDir::homePath();
  const QStringList candidates = {
      home + QStringLiteral("/.local/share/matraki-keyboard/whisper/ggml-base.bin"),
      home + QStringLiteral("/.local/share/matraki-keyboard/whisper/ggml-small.bin"),
      home + QStringLiteral("/.local/share/whisper/ggml-base.bin")};
  for (const QString &p : candidates) {
    if (QFileInfo::exists(p)) return p;
  }
  return QString();
}

void VoiceTypingDialog::transcribeAudio(const QString &wavPath) {
  const QString lang = comboLang_->currentData().toString();
  const QString shortLang = lang.left(2);

  // 1. Offline Whisper CLI if available with a local model
  const QString whisperBin = findWhisperBinary();
  const QString whisperModel = findWhisperModel();
  if (!whisperBin.isEmpty() && !whisperModel.isEmpty()) {
    auto *proc = new QProcess(this);
    connect(proc, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished), this,
            [this, proc](int exitCode, QProcess::ExitStatus) {
              btnRecord_->setEnabled(true);
              const QString text = QString::fromUtf8(proc->readAllStandardOutput()).trimmed();
              proc->deleteLater();
              if (exitCode == 0 && !text.isEmpty()) {
                if (!editResult_->toPlainText().isEmpty()) editResult_->appendPlainText(text);
                else editResult_->setPlainText(text);
                if (QClipboard *cb = QApplication::clipboard()) cb->setText(editResult_->toPlainText());
                lblStatus_->setText(QStringLiteral("✓ অফলাইন Whisper AI দিয়ে রূপান্তর সম্পন্ন ও কপি হয়েছে!"));
              } else {
                lblStatus_->setText(QStringLiteral("Whisper কথাটি বুঝতে পারেনি, আবার চেষ্টা করুন।"));
              }
            });
    proc->start(whisperBin, {QStringLiteral("-m"), whisperModel, QStringLiteral("-l"), shortLang,
                             QStringLiteral("-nt"), QStringLiteral("-f"), wavPath});
    return;
  }

  // 2. Async Python SpeechRecognition (non-blocking UI)
  const QString pyScript = QStringLiteral(
      "import sys\n"
      "try:\n"
      "    import speech_recognition as sr\n"
      "except ImportError:\n"
      "    print('ERR:NO_SR'); sys.exit(2)\n"
      "r = sr.Recognizer()\n"
      "try:\n"
      "    with sr.AudioFile(sys.argv[1]) as s:\n"
      "        a = r.record(s)\n"
      "    print(r.recognize_google(a, language=sys.argv[2]))\n"
      "except sr.UnknownValueError:\n"
      "    print('ERR:UNKNOWN'); sys.exit(3)\n"
      "except sr.RequestError as e:\n"
      "    print('ERR:NET:' + str(e)); sys.exit(4)\n"
      "except Exception as e:\n"
      "    print('ERR:OTHER:' + str(e)); sys.exit(5)\n");

  auto *pyProc = new QProcess(this);
  connect(pyProc, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished), this,
          [this, pyProc](int exitCode, QProcess::ExitStatus) {
            btnRecord_->setEnabled(true);
            const QString out = QString::fromUtf8(pyProc->readAllStandardOutput()).trimmed();
            const QString err = QString::fromUtf8(pyProc->readAllStandardError()).trimmed();
            pyProc->deleteLater();

            if (exitCode == 0 && !out.isEmpty() && !out.startsWith(QStringLiteral("ERR:"))) {
              if (!editResult_->toPlainText().isEmpty()) editResult_->appendPlainText(out);
              else editResult_->setPlainText(out);
              if (QClipboard *cb = QApplication::clipboard()) cb->setText(editResult_->toPlainText());
              lblStatus_->setText(QStringLiteral("✓ ভয়েস রূপান্তর সম্পন্ন ও ক্লিপবোর্ডে কপি হয়েছে!"));
            } else if (out.startsWith(QStringLiteral("ERR:UNKNOWN"))) {
              lblStatus_->setText(QStringLiteral("কথা পরিষ্কার বোঝা যায়নি — মাইক্রোফোনের কাছে স্পষ্টভাবে বলুন।"));
            } else if (out.startsWith(QStringLiteral("ERR:NET:"))) {
              lblStatus_->setText(QStringLiteral("ইন্টারনেট/স্পিচ সার্ভারে সংযোগ সমস্যা — নেট চেক করুন।"));
            } else if (out.startsWith(QStringLiteral("ERR:NO_SR"))) {
              lblStatus_->setText(QStringLiteral("SpeechRecognition ইনস্টল নেই — 'ওয়েব ভয়েস' ব্যবহার করুন।"));
            } else {
              lblStatus_->setText(QStringLiteral("ভয়েস রূপান্তর ব্যর্থ হয়েছে (%1)").arg(err.isEmpty() ? out : err));
            }
          });
  pyProc->start(QStringLiteral("python3"), {QStringLiteral("-c"), pyScript, wavPath, lang});
}

void VoiceTypingDialog::copyResult() {
  const QString txt = editResult_->toPlainText().trimmed();
  if (txt.isEmpty()) {
    lblStatus_->setText(QStringLiteral("কপি করার মতো কোনো টেক্সট নেই।"));
    return;
  }
  if (QClipboard *cb = QApplication::clipboard()) {
    cb->setText(txt);
    lblStatus_->setText(QStringLiteral("✓ টেক্সট ক্লিপবোর্ডে কপি হয়েছে!"));
  }
}

void VoiceTypingDialog::pasteToActiveApp() {
  const QString txt = editResult_->toPlainText().trimmed();
  if (txt.isEmpty()) return;
  if (QClipboard *cb = QApplication::clipboard()) {
    cb->setText(txt);
  }
  hide();
#ifndef _WIN32
  QTimer::singleShot(180, this, []() {
    QProcess::startDetached(QStringLiteral("xdotool"),
                            {QStringLiteral("key"), QStringLiteral("--clearmodifiers"), QStringLiteral("ctrl+v")});
  });
#endif
}

void VoiceTypingDialog::clearText() {
  editResult_->clear();
  lblStatus_->setText(QStringLiteral("পরিষ্কার করা হয়েছে।"));
}
