/*
 *  MatraKi Keyboard — Real-Time Live Voice Typing Dialog (Onyx Design System)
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
#include <QCheckBox>
#include <QClipboard>
#include <QComboBox>
#include <QDesktopServices>
#include <QHBoxLayout>
#include <QLabel>
#include <QPlainTextEdit>
#include <QProcess>
#include <QPushButton>
#include <QTimer>
#include <QUrl>
#include <QVBoxLayout>

VoiceTypingDialog::VoiceTypingDialog(QWidget *parent) : QDialog(parent) {
  setWindowFlags(Qt::Dialog | Qt::FramelessWindowHint);
  setAttribute(Qt::WA_TranslucentBackground);
  setWindowTitle(QStringLiteral("MatraKi · লাইভ ভয়েস টাইপিং"));
  resize(580, 460);
  new MatraKiWindowDrag(this);

  elapsedTimer_ = new QTimer(this);
  elapsedTimer_->setInterval(1000);
  connect(elapsedTimer_, &QTimer::timeout, this, &VoiceTypingDialog::onTimerTick);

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
  lblTitle_ = new QLabel(QStringLiteral("লাইভ ভয়েস টাইপিং (Real-Time)"), card_);
  lblSub_ = new QLabel(QStringLiteral("কথা বলার সাথে সাথেই লাইভ বাংলা ও ইংরেজি টেক্সট হবে"), card_);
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

  btnRecord_ = new QPushButton(QStringLiteral("লাইভ বলা শুরু করুন"), card_);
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

  chkAutoType_ = new QCheckBox(QStringLiteral("বলার সাথে সাথে সক্রিয় অ্যাপে অটো-পেস্ট করুন"), card_);
  chkAutoType_->setChecked(false);
  root->addWidget(chkAutoType_);

  lblStatus_ = new QLabel(QStringLiteral("প্রস্তুত — বাটনে ক্লিক করে কথা বলুন, সাথে সাথেই লেখা হবে"), card_);
  root->addWidget(lblStatus_);

  editResult_ = new QPlainTextEdit(card_);
  editResult_->setPlaceholderText(QStringLiteral("আপনি কথা বলার সাথে সাথেই লাইভ টেক্সট এখানে যুক্ত হতে থাকবে..."));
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
  stopLiveStream();
}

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
    stopLiveStream();
  } else {
    startLiveStream();
  }
}

void VoiceTypingDialog::startLiveStream() {
  stopLiveStream();
  stdoutBuf_.clear();

  const QString lang = comboLang_->currentData().toString();

  // Real-time VAD-segmented streaming speech recognition worker
  const QString workerPy = QStringLiteral(
      "import array, concurrent.futures, math, signal, subprocess, sys\n"
      "try:\n"
      "    import speech_recognition as sr\n"
      "except ImportError:\n"
      "    print('ERR:NO_SR', flush=True); sys.exit(2)\n"
      "lang = sys.argv[1]\n"
      "r = sr.Recognizer()\n"
      "pool = concurrent.futures.ThreadPoolExecutor(max_workers=2)\n"
      "if sys.platform.startswith('win'):\n"
      "    cmd = ['ffmpeg', '-loglevel', 'quiet', '-f', 'dshow', '-i', 'audio=default', '-ar', '16000', '-ac', '1', '-f', 's16le', '-']\n"
      "elif sys.platform == 'darwin':\n"
      "    cmd = ['ffmpeg', '-loglevel', 'quiet', '-f', 'avfoundation', '-i', ':0', '-ar', '16000', '-ac', '1', '-f', 's16le', '-']\n"
      "else:\n"
      "    cmd = ['arecord', '-q', '-f', 'S16_LE', '-r', '16000', '-c', '1', '-t', 'raw']\n"
      "try:\n"
      "    cap = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)\n"
      "except Exception as e:\n"
      "    print('ERR:MIC:' + str(e), flush=True); sys.exit(3)\n"
      "running = True\n"
      "def stop_handler(*_): \n"
      "    global running\n"
      "    running = False\n"
      "    try: cap.terminate()\n"
      "    except Exception: pass\n"
      "signal.signal(signal.SIGTERM, stop_handler)\n"
      "signal.signal(signal.SIGINT, stop_handler)\n"
      "def recognize_chunk(pcm_bytes):\n"
      "    try:\n"
      "        audio = sr.AudioData(pcm_bytes, 16000, 2)\n"
      "        txt = r.recognize_google(audio, language=lang)\n"
      "        if txt and txt.strip():\n"
      "            print('TEXT:' + txt.strip(), flush=True)\n"
      "    except sr.UnknownValueError:\n"
      "        pass\n"
      "    except sr.RequestError as e:\n"
      "        print('STATUS:নেটওয়ার্ক সমস্যা — ' + str(e), flush=True)\n"
      "    except Exception:\n"
      "        pass\n"
      "FRAME_BYTES = 6400  # 0.2s @ 16kHz 16-bit mono\n"
      "buf = bytearray()\n"
      "speaking = False\n"
      "quiet_frames = 0\n"
      "print('STATUS:● লাইভ শুনছি... কথা বলুন', flush=True)\n"
      "while running:\n"
      "    chunk = cap.stdout.read(FRAME_BYTES)\n"
      "    if not chunk:\n"
      "        break\n"
      "    samples = array.array('h')\n"
      "    samples.frombytes(chunk[:len(chunk) - (len(chunk) % 2)])\n"
      "    rms = math.sqrt(sum(s * s for s in samples) / max(1, len(samples)))\n"
      "    if rms > 220:\n"
      "        if not speaking:\n"
      "            speaking = True\n"
      "            print('STATUS:● কথা শনাক্ত হচ্ছে...', flush=True)\n"
      "        buf.extend(chunk)\n"
      "        quiet_frames = 0\n"
      "    elif speaking:\n"
      "        buf.extend(chunk)\n"
      "        quiet_frames += 1\n"
      "    if speaking and (quiet_frames >= 3 or len(buf) >= FRAME_BYTES * 20):\n"
      "        pcm = bytes(buf)\n"
      "        buf.clear()\n"
      "        speaking = False\n"
      "        quiet_frames = 0\n"
      "        pool.submit(recognize_chunk, pcm)\n"
      "if len(buf) >= FRAME_BYTES * 2:\n"
      "    pool.submit(recognize_chunk, bytes(buf))\n"
      "pool.shutdown(wait=True)\n");

  streamProc_ = new QProcess(this);
  connect(streamProc_, &QProcess::readyReadStandardOutput, this, &VoiceTypingDialog::onStreamOutput);
  connect(streamProc_, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished),
          this, &VoiceTypingDialog::onStreamFinished);
  streamProc_->start(QStringLiteral("python3"), {QStringLiteral("-u"), QStringLiteral("-c"), workerPy, lang});

  if (!streamProc_->waitForStarted(1200)) {
    lblStatus_->setText(QStringLiteral("লাইভ ভয়েস ইঞ্জিন চালু করা যায়নি।"));
    return;
  }

  recording_ = true;
  elapsedSec_ = 0;
  elapsedTimer_->start();
  btnRecord_->setText(QStringLiteral("লাইভ থামান (00:00)"));
  lblStatus_->setText(QStringLiteral("● লাইভ শুনছি... কথা বলুন"));
}

void VoiceTypingDialog::onTimerTick() {
  ++elapsedSec_;
  btnRecord_->setText(QStringLiteral("লাইভ থামান (%1:%2)")
                          .arg(elapsedSec_ / 60, 2, 10, QLatin1Char('0'))
                          .arg(elapsedSec_ % 60, 2, 10, QLatin1Char('0')));
}

void VoiceTypingDialog::stopLiveStream() {
  recording_ = false;
  elapsedTimer_->stop();
  btnRecord_->setText(QStringLiteral("লাইভ বলা শুরু করুন"));

  if (streamProc_) {
    if (streamProc_->state() != QProcess::NotRunning) {
      streamProc_->terminate();
      if (!streamProc_->waitForFinished(1200)) {
        streamProc_->kill();
        streamProc_->waitForFinished(400);
      }
    }
    streamProc_->deleteLater();
    streamProc_ = nullptr;
  }
}

void VoiceTypingDialog::onStreamOutput() {
  if (!streamProc_) return;
  stdoutBuf_ += QString::fromUtf8(streamProc_->readAllStandardOutput());
  int nl = -1;
  while ((nl = stdoutBuf_.indexOf(QLatin1Char('\n'))) != -1) {
    const QString line = stdoutBuf_.left(nl).trimmed();
    stdoutBuf_.remove(0, nl + 1);
    if (line.startsWith(QStringLiteral("TEXT:"))) {
      appendRecognizedText(line.mid(5).trimmed());
    } else if (line.startsWith(QStringLiteral("STATUS:"))) {
      lblStatus_->setText(line.mid(7).trimmed());
    } else if (line.startsWith(QStringLiteral("ERR:NO_SR"))) {
      lblStatus_->setText(QStringLiteral("SpeechRecognition ইনস্টল নেই — 'ওয়েব ভয়েস' ব্যবহার করুন।"));
      stopLiveStream();
    } else if (line.startsWith(QStringLiteral("ERR:MIC:"))) {
      lblStatus_->setText(QStringLiteral("মাইক্রোফোন চালু করা যায়নি: %1").arg(line.mid(8)));
      stopLiveStream();
    }
  }
}

void VoiceTypingDialog::onStreamFinished(int) {
  if (recording_) {
    recording_ = false;
    elapsedTimer_->stop();
    btnRecord_->setText(QStringLiteral("লাইভ বলা শুরু করুন"));
  }
}

void VoiceTypingDialog::appendRecognizedText(const QString &text) {
  if (text.isEmpty()) return;
  const QString cur = editResult_->toPlainText();
  const QString next = cur.isEmpty() ? text : (cur + QLatin1Char(' ') + text);
  editResult_->setPlainText(next);
  QTextCursor c = editResult_->textCursor();
  c.movePosition(QTextCursor::End);
  editResult_->setTextCursor(c);

  if (QClipboard *cb = QApplication::clipboard()) {
    cb->setText(chkAutoType_->isChecked() ? (text + QLatin1Char(' ')) : next);
  }
  lblStatus_->setText(QStringLiteral("✓ লাইভ যুক্ত হয়েছে: \"%1\"").arg(text.left(32)));

#ifndef _WIN32
  if (chkAutoType_->isChecked()) {
    QProcess::startDetached(QStringLiteral("xdotool"),
                            {QStringLiteral("key"), QStringLiteral("--clearmodifiers"), QStringLiteral("ctrl+v")});
  }
#endif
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
