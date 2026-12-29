/*
 *  MatraKi Keyboard — text conversion tools (1.4.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "TextTools.h"
#include "OnlineSuggest.h"

#include <QApplication>
#include <QClipboard>
#include <QDateTime>
#include <QRegularExpression>
#include <QTimer>
#include <QUuid>
#include <memory>

#include "AvroPhonetic.h"
#include "BijoyConverter.h"
#include "ClipboardHistory.h"
#include "FeatureUi.h"
#include "WinIntegration.h"
#ifdef _WIN32
#include "../engine/windows/WinInputEngine.h"
#endif

namespace TextTools {

bool containsBangla(const QString &s) {
  for (const QChar c : s) {
    const ushort u = c.unicode();
    if (u >= 0x0980 && u <= 0x09FF) return true;
  }
  return false;
}

QString bijoyUnicodeAuto(const QString &in, bool *toUnicode) {
  const bool bangla = containsBangla(in);
  if (toUnicode) *toUnicode = !bangla;
  return bangla ? matraki::unicodeToBijoy(in) : matraki::bijoyToUnicode(in, true);
}

namespace {

/* One Latin word → Bangla. On Windows the dictionary-backed phonetic
   engine (the same suggestions you get while typing, including your own
   frequent words); elsewhere the rule-based Avro converter. */
QString convertWord(const QString &word) {
#ifdef _WIN32
  const QString viaEngine = WinInputEngine::instance().phoneticWord(word);
  if (!viaEngine.isEmpty()) return viaEngine;
#endif
  static AvroPhonetic *avro = new AvroPhonetic();
  return avro->convert(word);
}

bool keepAsIs(const QString &token) {
  if (containsBangla(token)) return true;
  if (token.contains(QStringLiteral("://")) || token.startsWith(QStringLiteral("www."), Qt::CaseInsensitive)) return true;
  static const QRegularExpression email(QStringLiteral("^[^@\\s]+@[^@\\s]+\\.[A-Za-z]{2,}$"));
  if (email.match(token).hasMatch()) return true;
  static const QRegularExpression path(QStringLiteral("^[A-Za-z]:\\\\|^/|\\\\"));
  return path.match(token).hasMatch();
}

}  // namespace

QString banglishToBangla(const QString &in) {
  static const QRegularExpression tokenRe(QStringLiteral("\\S+"));
  static const QRegularExpression letters(QStringLiteral("[A-Za-z`^]+"));
  QString out;
  int last = 0;
  auto it = tokenRe.globalMatch(in);
  while (it.hasNext()) {
    const QRegularExpressionMatch m = it.next();
    out += in.mid(last, m.capturedStart() - last);  // whitespace as it was
    const QString tok = m.captured();
    last = m.capturedEnd();
    if (keepAsIs(tok)) {
      out += tok;
      continue;
    }
    QString conv;
    int pos = 0;
    auto lit = letters.globalMatch(tok);
    bool converted = false;
    while (lit.hasNext()) {
      const QRegularExpressionMatch lm = lit.next();
      conv += tok.mid(pos, lm.capturedStart() - pos);
      conv += convertWord(lm.captured());
      pos = lm.capturedEnd();
      converted = true;
    }
    QString tail = tok.mid(pos);
    /* A full stop after a Bangla word is a দাঁড়ি. */
    if (converted && tail == QLatin1String(".")) tail = QStringLiteral("।");
    conv += tail;
    out += conv;
  }
  out += in.mid(last);
  return out;
}

}  // namespace TextTools

/* ------------------------------------------------------------------ */
/*  SelectionConverter                                                 */
/* ------------------------------------------------------------------ */

SelectionConverter::SelectionConverter(QObject *parent) : QObject(parent) {}

void SelectionConverter::start(Mode mode) {
  if (busy_) return;
  busy_ = true;
  mode_ = mode;
  target_ = WinIntegration::foregroundWindow();
  if (!target_ || WinIntegration::isOwnWindow(target_)) target_ = WinIntegration::lastExternalWindow();
  /* The hotkey's Ctrl+Alt are still held; Ctrl+C must not become
     Ctrl+Alt+C. Wait (max ~1.2 s) for the user to let go. */
  waitForKeysUp(30);
}

void SelectionConverter::waitForKeysUp(int tries) {
  if (WinIntegration::modifiersHeld() && tries > 0) {
    QTimer::singleShot(40, this, [this, tries]() { waitForKeysUp(tries - 1); });
    return;
  }
  copySelection();
}

void SelectionConverter::copySelection() {
  QClipboard *cb = QApplication::clipboard();
  if (!cb) {
    busy_ = false;
    return;
  }
  if (target_ && !WinIntegration::isOwnWindow(WinIntegration::foregroundWindow())) {
    /* still in the user's app */
  } else if (target_) {
    WinIntegration::activateWindow(target_);
  }
  savedClipboard_ = cb->text();
  hadClipboard_ = !savedClipboard_.isEmpty();
  /* A unique marker tells "nothing was selected" apart from a copy. */
  const QString sentinel = QStringLiteral("\u2063MatraKi-") + QUuid::createUuid().toString();
  ClipboardHistory::instance().suppress(2500);
  cb->setText(sentinel);
  WinIntegration::sendCopyShortcut();

  auto *poll = new QTimer(this);
  poll->setInterval(40);
  auto tries = std::make_shared<int>(0);
  connect(poll, &QTimer::timeout, this, [this, poll, tries, sentinel]() {
    QClipboard *c = QApplication::clipboard();
    const QString now = c ? c->text() : QString();
    if (now != sentinel || ++(*tries) > 22) {
      poll->stop();
      poll->deleteLater();
      finish(now == sentinel ? QString() : now);
    }
  });
  poll->start();
}

void SelectionConverter::finish(const QString &selected) {
  QClipboard *cb = QApplication::clipboard();
  auto restore = [this, cb]() {
    if (cb) {
      ClipboardHistory::instance().suppress(1200);
      if (hadClipboard_) cb->setText(savedClipboard_);
      else cb->clear();
    }
    busy_ = false;
  };

  if (selected.trimmed().isEmpty()) {
    restore();
    Toast::show(QStringLiteral("আগে কিছু লেখা সিলেক্ট করুন, তারপর শর্টকাট চাপুন"), true);
    return;
  }

  QString result;
  QString message;
  if (mode_ == AiRewrite) {
    /* Gemini answers in a second or more: the clipboard stays the
       selection meanwhile, the result is pasted only if the user is still
       in the same window. */
    Toast::show(QStringLiteral("Gemini লেখা ঠিক করছে…"), false, 6000);
    const quintptr target = target_;
    OnlineSuggest::instance().geminiRewrite(selected, [this, cb, restore, selected, target](bool ok, const QString &text,
                                                                                          const QString &err) {
      if (!ok || text.trimmed().isEmpty()) {
        restore();
        Toast::show(QStringLiteral("Gemini: %1").arg(err.isEmpty() ? QStringLiteral("উত্তর পাওয়া যায়নি") : err.left(80)), true, 4000);
        return;
      }
      if (text == selected) {
        restore();
        Toast::show(QStringLiteral("✓ লেখায় ভুল পাওয়া যায়নি"));
        return;
      }
      if (target && WinIntegration::foregroundWindow() != target) {
        restore();
        Toast::show(QStringLiteral("অন্য উইন্ডোতে চলে গেছেন — কিছু বদলানো হয়নি"), true);
        return;
      }
      ClipboardHistory::instance().suppress(2500);
      cb->setText(text);
      WinIntegration::sendPasteShortcut();
      QTimer::singleShot(650, this, restore);
      Toast::show(QStringLiteral("✓ Gemini দিয়ে ঠিক করা হয়েছে"));
    });
    return;
  }
  if (mode_ == BijoyUnicode) {
    bool toUnicode = true;
    result = TextTools::bijoyUnicodeAuto(selected, &toUnicode);
    message = toUnicode ? QStringLiteral("✓ বিজয় → ইউনিকোড") : QStringLiteral("✓ ইউনিকোড → বিজয়");
  } else {
    result = TextTools::banglishToBangla(selected);
    message = QStringLiteral("✓ বাংলিশ → বাংলা");
  }
  if (result == selected) {
    restore();
    Toast::show(QStringLiteral("রূপান্তরের মতো কিছু পাওয়া যায়নি"), true);
    return;
  }

  ClipboardHistory::instance().suppress(2500);
  cb->setText(result);
  WinIntegration::sendPasteShortcut();
  /* Give the app time to read the clipboard, then put the user's back. */
  QTimer::singleShot(650, this, restore);
  Toast::show(message);
}
