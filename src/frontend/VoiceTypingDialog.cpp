/*
 *  MatraKi Keyboard — Voice Notepad (long dictation window)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "VoiceTypingDialog.h"
#include "SpeechMap.h"
#include "BanglaSpellHighlighter.h"
#include "MatraKiIcons.h"
#include "MatraKiLogo.h"
#include "MatraKiWindowChrome.h"
#include "ThemeManager.h"
#include "VoiceRecognizer.h"
#include "VoiceSettings.h"
#include "WinIntegration.h"

#include <QApplication>
#include <QCheckBox>
#include <QClipboard>
#include <QCloseEvent>
#include <QComboBox>
#include <QGuiApplication>
#include <QHBoxLayout>
#include <QLabel>
#include <QMoveEvent>
#include <QPlainTextEdit>
#include <QProgressBar>
#include <QPushButton>
#include <QScreen>
#include <QTimer>
#include <QVBoxLayout>

VoiceTypingDialog::VoiceTypingDialog(QWidget *parent) : QDialog(parent) {
  setWindowFlags(Qt::Dialog | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint);
  setAttribute(Qt::WA_TranslucentBackground);
  setWindowTitle(QStringLiteral("MatraKi · ভয়েস নোটপ্যাড"));
  setMinimumSize(420, 340);
  resize(560, 440);
  new MatraKiWindowDrag(this);

  rec_ = new VoiceRecognizer(this);
  rec_->setPhraseEndMs(800);

  elapsedTimer_ = new QTimer(this);
  elapsedTimer_->setInterval(1000);
  connect(elapsedTimer_, &QTimer::timeout, this, [this]() {
    ++elapsedSec_;
    updateRecordButton();
  });

  auto *outer = new QVBoxLayout(this);
  outer->setContentsMargins(10, 10, 10, 10);
  card_ = new QWidget(this);
  card_->setObjectName(QStringLiteral("onyxCard"));
  card_->setAttribute(Qt::WA_StyledBackground);
  outer->addWidget(card_);

  auto *root = new QVBoxLayout(card_);
  root->setContentsMargins(20, 16, 20, 16);
  root->setSpacing(10);

  auto *header = new QHBoxLayout();
  header->setSpacing(10);
  logoLabel_ = new QLabel(card_);
  logoLabel_->setFixedSize(26, 26);
  header->addWidget(logoLabel_);
  auto *titleCol = new QVBoxLayout();
  titleCol->setSpacing(0);
  lblTitle_ = new QLabel(QStringLiteral("ভয়েস নোটপ্যাড"), card_);
  lblSub_ = new QLabel(QStringLiteral("লম্বা লেখা বলে লিখুন — বাংলা ও English"), card_);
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

  auto *ctrlRow = new QHBoxLayout();
  ctrlRow->setSpacing(8);
  comboLang_ = new QComboBox(card_);
  comboLang_->addItem(QStringLiteral("বাংলা"), QStringLiteral("bn-BD"));
  comboLang_->addItem(QStringLiteral("English"), QStringLiteral("en-US"));
  connect(comboLang_, QOverload<int>::of(&QComboBox::currentIndexChanged), this, [this](int) {
    rec_->setLanguage(language());
    saveState();
  });
  btnRecord_ = new QPushButton(card_);
  btnRecord_->setObjectName(QStringLiteral("btnPrimary"));
  btnRecord_->setCursor(Qt::PointingHandCursor);
  btnRecord_->setMinimumWidth(150);
  connect(btnRecord_, &QPushButton::clicked, this, &VoiceTypingDialog::toggleRecording);
  ctrlRow->addWidget(comboLang_);
  ctrlRow->addWidget(btnRecord_, 1);
  root->addLayout(ctrlRow);

  chkAutoType_ = new QCheckBox(QStringLiteral("বলার সাথে সাথে আগের অ্যাপে লিখে দিন"), card_);
  connect(chkAutoType_, &QCheckBox::toggled, this, [this](bool) { saveState(); });
  root->addWidget(chkAutoType_);

  levelBar_ = new QProgressBar(card_);
  levelBar_->setObjectName(QStringLiteral("levelBar"));
  levelBar_->setRange(0, 100);
  levelBar_->setTextVisible(false);
  levelBar_->setFixedHeight(4);
  root->addWidget(levelBar_);

  auto *statusRow = new QHBoxLayout();
  lblStatus_ = new QLabel(card_);
  lblStatus_->setWordWrap(true);
  statusRow->addWidget(lblStatus_, 1);
  btnPrivacy_ = new QPushButton(QStringLiteral("মাইক্রোফোন সেটিংস"), card_);
  btnPrivacy_->setCursor(Qt::PointingHandCursor);
  btnPrivacy_->setVisible(false);
  connect(btnPrivacy_, &QPushButton::clicked, this, []() { WinIntegration::openMicrophonePrivacySettings(); });
  statusRow->addWidget(btnPrivacy_, 0, Qt::AlignTop);
  root->addLayout(statusRow);

  editResult_ = new QPlainTextEdit(card_);
  editResult_->setPlaceholderText(QStringLiteral("আপনার বলা কথা এখানে লেখা হবে…"));
  editResult_->setMinimumHeight(90);
  /* 1.5.0: unknown Bangla words get a thin wavy underline. */
  new BanglaSpellHighlighter(editResult_->document());
  root->addWidget(editResult_, 1);

  lblHotkey_ = new QLabel(card_);
  lblHotkey_->setWordWrap(true);
#ifdef _WIN32
  lblHotkey_->setText(QStringLiteral("টিপস: যেকোনো অ্যাপে কার্সরের জায়গায় সরাসরি লিখতে %1 চাপুন।").arg(VoiceSettings::hotkey()));
#endif
  lblHotkey_->setVisible(!lblHotkey_->text().isEmpty());
  root->addWidget(lblHotkey_);

  auto *footer = new QHBoxLayout();
  footer->setSpacing(8);
  btnClear_ = new QPushButton(QStringLiteral("মুছুন"), card_);
  btnCopy_ = new QPushButton(QStringLiteral("কপি"), card_);
  btnPaste_ = new QPushButton(QStringLiteral("অ্যাপে পাঠান"), card_);
  btnPaste_->setObjectName(QStringLiteral("btnPrimary"));
  for (QPushButton *b : {btnClear_, btnCopy_, btnPaste_}) b->setCursor(Qt::PointingHandCursor);
  connect(btnClear_, &QPushButton::clicked, this, &VoiceTypingDialog::clearText);
  connect(btnCopy_, &QPushButton::clicked, this, &VoiceTypingDialog::copyResult);
  connect(btnPaste_, &QPushButton::clicked, this, &VoiceTypingDialog::pasteToActiveApp);
  footer->addWidget(btnClear_);
  footer->addStretch();
  footer->addWidget(btnCopy_);
  footer->addWidget(btnPaste_);
  root->addLayout(footer);

  /* Recognizer -> UI */
  connect(rec_, &VoiceRecognizer::levelChanged, levelBar_, &QProgressBar::setValue);
  connect(rec_, &VoiceRecognizer::speechStarted, this, [this]() { setStatus(QStringLiteral("শুনছি…")); });
  connect(rec_, &VoiceRecognizer::phraseSubmitted, this, [this]() { setStatus(QStringLiteral("লিখছি…")); });
  connect(rec_, &VoiceRecognizer::textReady, this, &VoiceTypingDialog::appendRecognizedText);
  /* 1.7.0 offline engine: live text of the open sentence, model download. */
  connect(rec_, &VoiceRecognizer::partialText, this, [this](const QString &text) {
    if (!text.isEmpty() && !errorShown_) {
      QString shown = text;
      if (shown.size() > 60) shown = QStringLiteral("…") + shown.right(59);
      setStatus(QStringLiteral("শুনছি: ") + shown);
    }
  });
  connect(rec_, &VoiceRecognizer::modelProgress, this, [this](int percent) {
    QString pct = QString::number(percent);
    for (QChar &c : pct) c = QChar(0x09E6 + (c.unicode() - '0'));
    setStatus(QStringLiteral("অফলাইন মডেল নামানো হচ্ছে… %1% (একবারই লাগবে)").arg(pct));
  });
  connect(rec_, &VoiceRecognizer::errorOccurred, this, &VoiceTypingDialog::showError);
  connect(rec_, &VoiceRecognizer::networkError, this, [this](const QString &m) { showError(m, false); });
  connect(rec_, &VoiceRecognizer::started, this, [this]() {
    elapsedSec_ = 0;
    elapsedTimer_->start();
    updateRecordButton();
    emit recordingChanged(true);
  });
  connect(rec_, &VoiceRecognizer::stopped, this, [this]() {
    elapsedTimer_->stop();
    hotkeySession_ = false;
    updateRecordButton();
    if (!errorShown_) {
      setStatus(rec_->pendingCount() > 0 ? QStringLiteral("শেষ অংশটি লেখা হচ্ছে…") : QStringLiteral("থামানো হয়েছে।"));
    }
    emit recordingChanged(false);
  });
  connect(rec_, &VoiceRecognizer::idle, this, [this]() {
    if (!errorShown_) setStatus(QStringLiteral("থামানো হয়েছে।"));
  });

  {
    const QSignalBlocker b1(comboLang_);
    const QSignalBlocker b2(chkAutoType_);
    setLanguage(VoiceSettings::language());
    chkAutoType_->setChecked(VoiceSettings::notepadAutoPaste());
  }
  rec_->setLanguage(language());
  const QPoint savedPos = VoiceSettings::store().value(QStringLiteral("voice/position")).toPoint();
  if (!savedPos.isNull() && QGuiApplication::screenAt(savedPos + QPoint(40, 40))) move(savedPos);

  setStatus(QStringLiteral("প্রস্তুত — বাটনে ক্লিক করে বলুন"));
  updateRecordButton();
  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, &VoiceTypingDialog::applyTheme);
  applyTheme();
}

VoiceTypingDialog::~VoiceTypingDialog() {
  blockSignals(true);
  rec_->blockSignals(true);
  rec_->stop();
}

bool VoiceTypingDialog::isRecording() const { return rec_->isListening(); }

void VoiceTypingDialog::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  setStyleSheet(ThemeManager::instance().comboArrowStyle() + QStringLiteral(
      "#onyxCard { background:%1; border:1px solid %2; border-radius:10px; }"
      "QLabel, QCheckBox { color:%3; font-size:13px; }"
      "QComboBox { background:%4; color:%3; border:1px solid %2; border-radius:6px; padding:5px 26px 5px 10px; font-size:13px; }"
      "QPlainTextEdit { background:%4; color:%3; border:1px solid %2; border-radius:8px; padding:8px; font-size:16px; }"
      "QPlainTextEdit:focus { border:1px solid %5; }"
      "QPushButton { background:%4; color:%3; border:1px solid %2; border-radius:6px; padding:7px 14px; font-size:13px; }"
      "QPushButton:hover { background:%6; }"
      "QPushButton#btnPrimary { background:%7; color:%8; border:1px solid %7; }"
      "QPushButton#btnPrimary:hover { background:%9; border-color:%9; }"
      "QPushButton#btnClose { background:transparent; border:none; border-radius:6px; padding:0; }"
      "QPushButton#btnClose:hover { background:%6; }"
      "QProgressBar#levelBar { background:%6; border:none; border-radius:2px; }"
      "QProgressBar#levelBar::chunk { background:%5; border-radius:2px; }")
      .arg(p.surface, p.border, p.text, p.surfaceAlt, p.accent, p.accentSoft, p.brand, p.onBrand, p.brandHover));
  lblTitle_->setStyleSheet(QStringLiteral("color:%1; font-size:17px;").arg(p.text));
  lblSub_->setStyleSheet(QStringLiteral("color:%1; font-size:12px;").arg(p.textMuted));
  lblHotkey_->setStyleSheet(QStringLiteral("color:%1; font-size:12px;").arg(p.textMuted));
  btnClose_->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, p.icon, 16)));
  logoLabel_->setPixmap(MatraKiLogo::render(26, p.brand, p.danger));
  btnRecord_->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Mic, p.onBrand, 16)));
  setStatus(lblStatus_->text(), errorShown_);
}

QString VoiceTypingDialog::language() const { return comboLang_->currentData().toString(); }

void VoiceTypingDialog::setLanguage(const QString &code) {
  const int idx = comboLang_->findData(code);
  if (idx >= 0) comboLang_->setCurrentIndex(idx);
}

void VoiceTypingDialog::saveState() {
  VoiceSettings::setLanguage(language());
  VoiceSettings::setNotepadAutoPaste(chkAutoType_->isChecked());
}

void VoiceTypingDialog::setStatus(const QString &text, bool error) {
  const MatraKiPalette p = ThemeManager::instance().palette();
  errorShown_ = error;
  lblStatus_->setStyleSheet(QStringLiteral("color:%1; font-size:13px;").arg(error ? p.danger : p.textMuted));
  lblStatus_->setText(text);
  if (!error) btnPrivacy_->setVisible(false);
}

void VoiceTypingDialog::showError(const QString &text, bool offerPrivacySettings) {
  setStatus(text, true);
#ifdef _WIN32
  btnPrivacy_->setVisible(offerPrivacySettings);
#else
  Q_UNUSED(offerPrivacySettings);
#endif
}

void VoiceTypingDialog::updateRecordButton() {
  if (rec_->isListening()) {
    btnRecord_->setText(QStringLiteral("থামান  %1:%2")
                            .arg(elapsedSec_ / 60, 2, 10, QLatin1Char('0'))
                            .arg(elapsedSec_ % 60, 2, 10, QLatin1Char('0')));
  } else {
    btnRecord_->setText(QStringLiteral("বলা শুরু করুন"));
  }
}

void VoiceTypingDialog::closeEvent(QCloseEvent *event) {
  stopRecording();
  VoiceSettings::store().setValue(QStringLiteral("voice/position"), pos());
  QDialog::closeEvent(event);
}

void VoiceTypingDialog::moveEvent(QMoveEvent *event) {
  QDialog::moveEvent(event);
  if (isVisible()) VoiceSettings::store().setValue(QStringLiteral("voice/position"), pos());
}

void VoiceTypingDialog::setTargetWindow(quintptr hwnd) {
  if (hwnd && !WinIntegration::isOwnWindow(hwnd)) targetHwnd_ = hwnd;
}

void VoiceTypingDialog::toggleHotkeySession(quintptr targetHwnd) {
  if (rec_->isListening()) {
    stopRecording();
    return;
  }
  setTargetWindow(targetHwnd);
  hotkeySession_ = true;
  chkAutoType_->setChecked(true);
  if (!isVisible()) {
    setAttribute(Qt::WA_ShowWithoutActivating, true);
    show();
    setAttribute(Qt::WA_ShowWithoutActivating, false);
  }
  raise();
  startRecording();
}

void VoiceTypingDialog::toggleRecording() {
  if (rec_->isListening()) {
    stopRecording();
  } else {
    hotkeySession_ = false;
    startRecording();
  }
}

void VoiceTypingDialog::startRecording() {
  if (rec_->isListening()) return;
  errorShown_ = false;
  rec_->setLanguage(language());
  if (rec_->start()) {
    if (!errorShown_ && !rec_->isPreparing()) {
      setStatus(hotkeySession_ ? QStringLiteral("শুনছি… লেখা আপনার অ্যাপে যাবে") : QStringLiteral("শুনছি… কথা বলুন"));
    }
  }
}

void VoiceTypingDialog::stopRecording() { rec_->stop(); }

void VoiceTypingDialog::appendRecognizedText(const QString &heard) {
  if (heard.isEmpty()) return;
  /* 1.6.0 speech mapping. */
  const QString text = SpeechMap::apply(heard, SpeechMap::cached());
  editResult_->moveCursor(QTextCursor::End);
  if (!editResult_->document()->isEmpty()) editResult_->insertPlainText(QStringLiteral(" "));
  editResult_->insertPlainText(text);
  editResult_->ensureCursorVisible();
  setStatus(QStringLiteral("✓ যুক্ত হয়েছে: \"%1\"").arg(text.left(32)));
  if (chkAutoType_->isChecked()) {
    pasteQueue_.append(text + QLatin1Char(' '));
    pumpPasteQueue();
  }
}

void VoiceTypingDialog::pumpPasteQueue() {
  if (pasteBusy_ || pasteQueue_.isEmpty()) return;
  pasteBusy_ = true;
  const QString chunk = pasteQueue_.takeFirst();
  int delay = 30;
#ifdef _WIN32
  const quintptr fg = WinIntegration::foregroundWindow();
  if (WinIntegration::isOwnWindow(fg) || !fg) {
    if (WinIntegration::isValidWindow(WinIntegration::lastExternalWindow())) targetHwnd_ = WinIntegration::lastExternalWindow();
    if (WinIntegration::isValidWindow(targetHwnd_)) {
      WinIntegration::activateWindow(targetHwnd_);
      delay = 160;
    } else {
      setStatus(QStringLiteral("কোন অ্যাপে লিখবেন সেখানে একবার ক্লিক করুন, তারপর ‘অ্যাপে পাঠান’ চাপুন"));
      pasteBusy_ = false;
      pasteQueue_.clear();
      return;
    }
  } else {
    targetHwnd_ = fg;
  }
#endif
  QTimer::singleShot(delay, this, [this, chunk]() {
    const bool ok = VoiceSettings::pasteMethod() ? WinIntegration::pasteTextPreservingClipboard(chunk)
                                                 : (WinIntegration::typeUnicodeText(chunk) ||
                                                    WinIntegration::pasteTextPreservingClipboard(chunk));
    if (!ok) {
#ifdef _WIN32
      setStatus(QStringLiteral("এই অ্যাপে পাঠানো যায়নি — ‘কপি’ চেপে নিজে পেস্ট করুন"), true);
#else
      setStatus(QStringLiteral("অ্যাপে লিখতে xdotool লাগবে — ‘কপি’ চেপে Ctrl+V করুন"), true);
#endif
    }
    QTimer::singleShot(VoiceSettings::pasteMethod() ? 500 : 60, this, [this]() {
      pasteBusy_ = false;
      pumpPasteQueue();
    });
  });
}

void VoiceTypingDialog::copyResult() {
  const QString txt = editResult_->toPlainText().trimmed();
  if (txt.isEmpty()) {
    setStatus(QStringLiteral("কপি করার মতো কোনো লেখা নেই।"));
    return;
  }
  if (QClipboard *cb = QApplication::clipboard()) {
    cb->setText(txt);
    setStatus(QStringLiteral("✓ ক্লিপবোর্ডে কপি হয়েছে"));
  }
}

void VoiceTypingDialog::pasteToActiveApp() {
  const QString txt = editResult_->toPlainText().trimmed();
  if (txt.isEmpty()) {
    setStatus(QStringLiteral("পাঠানোর মতো কোনো লেখা নেই।"));
    return;
  }
  hide();
#ifdef _WIN32
  if (WinIntegration::isValidWindow(WinIntegration::lastExternalWindow())) targetHwnd_ = WinIntegration::lastExternalWindow();
  if (WinIntegration::isValidWindow(targetHwnd_)) WinIntegration::activateWindow(targetHwnd_);
#endif
  QTimer::singleShot(200, this, [txt]() {
    if (VoiceSettings::pasteMethod() || !WinIntegration::typeUnicodeText(txt)) {
      WinIntegration::pasteTextPreservingClipboard(txt);
    }
  });
}

void VoiceTypingDialog::clearText() {
  editResult_->clear();
  setStatus(QStringLiteral("পরিষ্কার করা হয়েছে।"));
}
