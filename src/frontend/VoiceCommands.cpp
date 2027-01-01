/*
 *  MatraKi Keyboard — Spoken punctuation and editing commands
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "VoiceCommands.h"

#include <QStringList>

namespace {

enum Cmd { FullStop, Comma, Question, NewLine, Delete };

struct Entry {
  const char *utf8;
  Cmd cmd;
};

/* Spellings the speech service actually returns are included (with and
   without chandrabindu, with "চিহ্ন"). */
const Entry kEntries[] = {
    {"দাঁড়ি", FullStop},
    {"দাড়ি", FullStop},
    {"দাঁড়ি চিহ্ন", FullStop},
    {"পূর্ণচ্ছেদ", FullStop},
    {"full stop", FullStop},
    {"fullstop", FullStop},
    {"period", FullStop},
    {"কমা", Comma},
    {"কমা চিহ্ন", Comma},
    {"comma", Comma},
    {"প্রশ্নবোধক", Question},
    {"প্রশ্নবোধক চিহ্ন", Question},
    {"question mark", Question},
    {"নতুন লাইন", NewLine},
    {"নতুন লাইনে", NewLine},
    {"new line", NewLine},
    {"newline", NewLine},
    {"next line", NewLine},
    {"মুছে ফেলো", Delete},
    {"মুছে ফেল", Delete},
    {"মুছে দাও", Delete},
    {"delete that", Delete},
    {"delete last", Delete},
};

QString norm(const QString &s) {
  QString out = s.normalized(QString::NormalizationForm_C).toLower();
  /* Spoken commands never carry punctuation of their own. */
  out.remove(QChar(0x0964));  // ।
  for (const QChar c : QStringLiteral(".,!?;:\"'")) out.remove(c);
  return out.simplified();
}

bool lookup(const QString &normalized, Cmd *cmd) {
  for (const Entry &e : kEntries) {
    if (norm(QString::fromUtf8(e.utf8)) == normalized) {
      *cmd = e.cmd;
      return true;
    }
  }
  return false;
}

VoiceAction actionFor(Cmd cmd, const QString &language) {
  VoiceAction a;
  const bool bn = !language.startsWith(QLatin1String("en"), Qt::CaseInsensitive);
  switch (cmd) {
    case FullStop: a.kind = VoiceAction::Punctuation; a.text = bn ? QString(QChar(0x0964)) : QStringLiteral("."); break;
    case Comma: a.kind = VoiceAction::Punctuation; a.text = QStringLiteral(","); break;
    case Question: a.kind = VoiceAction::Punctuation; a.text = QStringLiteral("?"); break;
    case NewLine: a.kind = VoiceAction::NewLine; a.text = QStringLiteral("\n"); break;
    case Delete: a.kind = VoiceAction::DeleteLast; break;
  }
  return a;
}

} // namespace

namespace VoiceCommands {

QVector<VoiceAction> parse(const QString &phrase, const QString &language) {
  QVector<VoiceAction> out;
  const QString trimmed = phrase.simplified();
  if (trimmed.isEmpty()) return out;

  /* Whole phrase is a command. */
  Cmd cmd;
  if (lookup(norm(trimmed), &cmd)) {
    out.append(actionFor(cmd, language));
    return out;
  }

  /* Trailing command word(s), up to three in a row ("... দাঁড়ি নতুন লাইন").
     Delete is never taken from the end of a sentence. */
  QStringList words = trimmed.split(QLatin1Char(' '), Qt::SkipEmptyParts);
  QVector<VoiceAction> tail;
  for (int round = 0; round < 3 && words.size() > 1; ++round) {
    bool found = false;
    for (int n = qMin(3, words.size() - 1); n >= 1; --n) {
      const QString cand = norm(words.mid(words.size() - n).join(QLatin1Char(' ')));
      Cmd c;
      if (lookup(cand, &c) && c != Delete) {
        tail.prepend(actionFor(c, language));
        words = words.mid(0, words.size() - n);
        found = true;
        break;
      }
    }
    if (!found) break;
  }

  VoiceAction text;
  text.kind = VoiceAction::Text;
  text.text = words.join(QLatin1Char(' '));
  /* 1.7.0: the offline engine punctuates by itself ("আমি ভালো আছি, দাঁড়ি।");
     when a spoken punctuation command follows, drop the engine's own mark so
     the command's mark is the only one. */
  if (!tail.isEmpty() && tail.first().kind == VoiceAction::Punctuation) {
    while (!text.text.isEmpty() && QStringLiteral(",.?!;:\u0964").contains(text.text.back()))
      text.text.chop(1);
    text.text = text.text.trimmed();
  }
  out.append(text);
  out += tail;
  return out;
}

int backspaceCount(const QString &typed) {
  int n = 0;
  for (int i = 0; i < typed.size(); ++i) {
    if (typed.at(i).isHighSurrogate() && i + 1 < typed.size() && typed.at(i + 1).isLowSurrogate()) ++i;
    ++n;
  }
  return n;
}

} // namespace VoiceCommands
