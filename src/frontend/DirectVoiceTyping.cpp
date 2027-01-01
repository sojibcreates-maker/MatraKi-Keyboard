/*
 *  MatraKi Keyboard — Direct voice typing (type where the cursor is)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "DirectVoiceTyping.h"
#include "OfflineAsr.h"
#include "SpeechMap.h"
#include "VoiceCommands.h"
#include "VoicePill.h"
#include "VoiceRecognizer.h"
#include "VoiceSettings.h"
#include "WinIntegration.h"

#ifdef _WIN32
#include "../engine/windows/WinInputEngine.h"
#endif

#ifdef MATRAKI_HAVE_QTMULTIMEDIA
#include <QSoundEffect>
#endif
#include <QTimer>
#include <QUrl>

namespace {
QString banglaDigits(int n) {
  QString s = QString::number(n);
  for (QChar &c : s) {
    if (c.isDigit()) c = QChar(0x09E6 + (c.unicode() - '0'));
  }
  return s;
}

bool endsWithBreak(const QString &s) {
  return s.isEmpty() || s.endsWith(QLatin1Char(' ')) || s.endsWith(QLatin1Char('\n')) ||
         s.endsWith(QLatin1Char('\t'));
}
} // namespace

DirectVoiceTyping::DirectVoiceTyping(QObject *parent) : QObject(parent) {
  rec_ = new VoiceRecognizer(this);
  rec_->setPhraseEndMs(700);
  pill_ = new VoicePill(nullptr);
  esc_ = new EscapeKeyWatcher(this);

  tick_ = new QTimer(this);
  tick_->setInterval(1000);
  connect(tick_, &QTimer::timeout, this, &DirectVoiceTyping::onSecondTick);

  hideTimer_ = new QTimer(this);
  hideTimer_->setSingleShot(true);
  connect(hideTimer_, &QTimer::timeout, this, [this]() {
    if (!active_ && !finishing_) pill_->hide();
  });

  connect(rec_, &VoiceRecognizer::levelChanged, pill_, &VoicePill::setLevel);
  connect(rec_, &VoiceRecognizer::speechStarted, this, [this]() {
    idleSec_ = 0;
    pill_->setHint(QString());
    if (active_) pill_->setState(VoicePill::Hearing);
  });
  connect(rec_, &VoiceRecognizer::phraseSubmitted, this, [this]() {
    if (active_) pill_->setState(VoicePill::Writing);
  });
  connect(rec_, &VoiceRecognizer::textReady, this, &DirectVoiceTyping::onText);
  /* 1.7.0 offline engine: the open sentence shows live on the pill; it is
     typed once tinyasr commits it. */
  connect(rec_, &VoiceRecognizer::partialText, this, [this](const QString &text) {
    if (!active_ || text.isEmpty()) return;
    idleSec_ = 0;
    QString shown = text;
    if (shown.size() > 40) shown = QStringLiteral("…") + shown.right(39);
    pill_->setState(VoicePill::Hearing, shown);
  });
  connect(rec_, &VoiceRecognizer::modelProgress, this, [this](int percent) {
    if (!active_) return;
    idleSec_ = 0;
    QString pct = QString::number(percent);
    for (QChar &c : pct) c = QChar(0x09E6 + (c.unicode() - '0'));
    pill_->setHint(OfflineAsrModel::sizeLabel(OfflineAsrModel::downloadBytes()));
    pill_->setState(VoicePill::Writing, QStringLiteral("অফলাইন মডেল নামছে… %1%").arg(pct));
  });
  connect(rec_, &VoiceRecognizer::started, this, [this]() {
    if (active_ && !rec_->isPreparing()) pill_->setHint(QString());
  });
  connect(rec_, &VoiceRecognizer::errorOccurred, this, [this](const QString &msg, bool) { showError(msg); });
  connect(rec_, &VoiceRecognizer::networkError, this, &DirectVoiceTyping::showError);
  connect(rec_, &VoiceRecognizer::stopped, this, [this]() {
    if (active_) stop();  // the microphone went away underneath us
  });
  connect(rec_, &VoiceRecognizer::idle, this, [this]() {
    if (!active_) finishSession();
  });
  connect(esc_, &EscapeKeyWatcher::pressed, this, &DirectVoiceTyping::stop);
  connect(pill_, &VoicePill::stopClicked, this, &DirectVoiceTyping::stop);
  connect(pill_, &VoicePill::languageClicked, this, [this]() {
    const QString next = rec_->language().startsWith(QLatin1String("en")) ? QStringLiteral("bn-BD")
                                                                          : QStringLiteral("en-US");
    rec_->setLanguage(next);
    VoiceSettings::setLanguage(next);
    pill_->setLanguage(next);
  });

#ifdef MATRAKI_HAVE_QTMULTIMEDIA
  startSound_ = new QSoundEffect(this);
  startSound_->setSource(QUrl(QStringLiteral("qrc:/sounds/voice-start.wav")));
  startSound_->setVolume(0.35);
  stopSound_ = new QSoundEffect(this);
  stopSound_->setSource(QUrl(QStringLiteral("qrc:/sounds/voice-stop.wav")));
  stopSound_->setVolume(0.35);
#endif
}

DirectVoiceTyping::~DirectVoiceTyping() {
  blockSignals(true);
  esc_->stop();
  rec_->blockSignals(true);
  rec_->stop();
  delete pill_;
}

void DirectVoiceTyping::toggle() {
  if (active_) stop();
  else start();
}

quintptr DirectVoiceTyping::currentTarget() {
  quintptr fg = WinIntegration::foregroundWindow();
  if (!fg || WinIntegration::isOwnWindow(fg)) fg = WinIntegration::lastExternalWindow();
  return fg;
}

void DirectVoiceTyping::cue(bool start) {
  if (!VoiceSettings::soundCue()) return;
#ifdef MATRAKI_HAVE_QTMULTIMEDIA
  QSoundEffect *fx = start ? startSound_ : stopSound_;
  if (fx && fx->status() != QSoundEffect::Error) {
    fx->play();
    return;
  }
#endif
  WinIntegration::beep(start);
}

void DirectVoiceTyping::repositionPill() {
  QRect caret;
  if (WinIntegration::caretRect(&caret)) pill_->placeNear(caret, QRect());
  else pill_->placeNear(QRect(), WinIntegration::windowRect(target_));
}

void DirectVoiceTyping::start() {
  if (active_) return;
  hideTimer_->stop();
  errorShown_ = false;

  const quintptr target = currentTarget();
  if (target != target_) {
    lastTyped_.clear();
    typed_.clear();
  }
  target_ = target;
  if (!finishing_) typed_.clear();
  finishing_ = false;

  autoStopSec_ = VoiceSettings::autoStopSeconds();
  rec_->setLanguage(VoiceSettings::language());
  pill_->setLanguage(rec_->language());
  pill_->setHint(QString());
  pill_->setLevel(0);
  pill_->setState(VoicePill::Listening);
  repositionPill();
  pill_->show();
  pill_->raise();

  if (!rec_->start()) {
    /* errorOccurred already put the reason on the pill. */
    hideTimer_->start(4500);
    return;
  }
  active_ = true;
  idleSec_ = 0;
  tick_->start();
  esc_->start();
  cue(true);
  emit activeChanged(true);
}

void DirectVoiceTyping::stop() {
  if (!active_) return;
  active_ = false;
  tick_->stop();
  esc_->stop();
  rec_->stop();  // may submit the last phrase
  pill_->setHint(QString());
  cue(false);
  emit activeChanged(false);
  if (rec_->pendingCount() > 0) {
    finishing_ = true;
    pill_->setState(VoicePill::Finishing);
  } else {
    finishSession();
  }
}

void DirectVoiceTyping::finishSession() {
  finishing_ = false;
  if (pill_->state() != VoicePill::Error) {
    pill_->setState(VoicePill::Typed, QStringLiteral("থামানো হয়েছে"));
    hideTimer_->start(700);
  } else {
    hideTimer_->start(3000);
  }
}

void DirectVoiceTyping::showError(const QString &message) {
  errorShown_ = true;
  pill_->setState(VoicePill::Error, message);
  if (!pill_->isVisible()) {
    repositionPill();
    pill_->show();
  }
  if (!active_) hideTimer_->start(4500);
}

void DirectVoiceTyping::onSecondTick() {
  if (!active_) return;
  if (rec_->isPreparing()) {  // offline model still downloading
    idleSec_ = 0;
    return;
  }
  if (rec_->isSpeaking() || rec_->pendingCount() > 0) {
    idleSec_ = 0;
  } else {
    ++idleSec_;
  }
  if (autoStopSec_ <= 0) return;
  const int left = autoStopSec_ - idleSec_;
  if (left <= 0) {
    stop();
    return;
  }
  pill_->setHint(left <= 5 ? banglaDigits(left) + QStringLiteral(" সে.") : QString());
}

QString DirectVoiceTyping::joinForTyping(const QString &previous, const QString &phrase, bool punctuation) {
  if (punctuation || endsWithBreak(previous)) return phrase;
  return QStringLiteral(" ") + phrase;
}

bool DirectVoiceTyping::emitText(const QString &text) {
  if (text.isEmpty()) return true;
#ifdef _WIN32
  /* Commit any half-typed phonetic word first so the two never mix. */
  WinInputEngine::instance().endComposition();
#endif
  if (VoiceSettings::pasteMethod()) return WinIntegration::pasteTextPreservingClipboard(text);
  if (WinIntegration::typeUnicodeText(text)) return true;
  /* The app rejected Unicode key events: fall back to a clipboard paste. */
  if (WinIntegration::pasteTextPreservingClipboard(text)) return true;
  return false;
}

void DirectVoiceTyping::onText(const QString &text) {
  /* Follow the user if they clicked into another text field meanwhile;
     MatraKi's own windows are skipped. */
  const quintptr fg = WinIntegration::foregroundWindow();
  if (fg && !WinIntegration::isOwnWindow(fg)) {
    if (fg != target_) {
      target_ = fg;
      lastTyped_.clear();
      typed_.clear();
    }
  } else if (WinIntegration::isValidWindow(target_)) {
    WinIntegration::activateWindow(target_);
  }

  QVector<VoiceAction> actions = VoiceCommands::parse(text, rec_->language());
  /* 1.6.0 speech mapping: the user's own spoken phrases -> text. */
  const QList<SpeechMap::Entry> &map = SpeechMap::cached();
  if (!map.isEmpty()) {
    for (VoiceAction &a : actions) {
      if (a.kind == VoiceAction::Text) a.text = SpeechMap::apply(a.text, map);
    }
  }
  bool ok = true;
  QString shown;
  bool lastWasText = false;
  for (const VoiceAction &a : actions) {
    switch (a.kind) {
      case VoiceAction::Text: {
        const QString s = joinForTyping(lastTyped_, a.text, false);
        ok = emitText(s) && ok;
        typed_.append(s);
        lastTyped_ = s;
        shown += a.text;
        lastWasText = true;
        break;
      }
      case VoiceAction::Punctuation: {
        ok = emitText(a.text) && ok;
        if (lastWasText && !typed_.isEmpty()) typed_.last() += a.text;
        else typed_.append(a.text);
        lastTyped_ += a.text;
        shown += a.text;
        lastWasText = false;
        break;
      }
      case VoiceAction::NewLine:
        ok = emitText(QStringLiteral("\n")) && ok;
        typed_.append(QStringLiteral("\n"));
        lastTyped_ = QStringLiteral("\n");
        shown += QStringLiteral(" ↵");
        lastWasText = false;
        break;
      case VoiceAction::DeleteLast:
        if (!typed_.isEmpty()) {
          const QString last = typed_.takeLast();
          ok = WinIntegration::sendBackspaces(VoiceCommands::backspaceCount(last)) && ok;
          lastTyped_ = typed_.isEmpty() ? QString() : typed_.last();
          shown = QStringLiteral("মুছে ফেলা হয়েছে");
        } else {
          shown = QStringLiteral("মোছার মতো কিছু নেই");
        }
        lastWasText = false;
        break;
    }
  }
  while (typed_.size() > 50) typed_.removeFirst();

  if (!ok) {
#ifdef _WIN32
    showError(QStringLiteral("এই অ্যাপে টাইপ করা যায়নি (অ্যাডমিন অ্যাপ?) — সেটিংসে ‘পেস্ট’ পদ্ধতি দেখুন"));
#else
    showError(QStringLiteral("টাইপ করা যায়নি — xdotool ইনস্টল করুন"));
#endif
    return;
  }
  errorShown_ = false;
  idleSec_ = 0;
  if (active_ || finishing_) {
    pill_->setState(VoicePill::Typed, QStringLiteral("✓ ") + shown.trimmed());
    QTimer::singleShot(80, this, &DirectVoiceTyping::repositionPill);
    QTimer::singleShot(1100, this, [this]() {
      if (active_ && pill_->state() == VoicePill::Typed) pill_->setState(VoicePill::Listening, QStringLiteral("শুনছি…"));
    });
  }
}
