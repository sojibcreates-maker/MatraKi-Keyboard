/*
 *  MatraKi Keyboard — Spoken punctuation and editing commands
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Deliberately conservative: a command is only recognised when it is the
 *  whole phrase, or the last word(s) of a phrase ("আমি ভালো আছি দাঁড়ি").
 *  "মুছে ফেলো" / "delete that" only works as a whole phrase.
 */

#ifndef VOICECOMMANDS_H
#define VOICECOMMANDS_H

#include <QString>
#include <QVector>

struct VoiceAction {
  enum Kind {
    Text,        // ordinary words (gets a leading space between phrases)
    Punctuation, // attaches to the previous text, no space before it
    NewLine,     // Enter
    DeleteLast   // remove the last typed phrase
  };
  Kind kind = Text;
  QString text;

  bool operator==(const VoiceAction &o) const { return kind == o.kind && text == o.text; }
};

namespace VoiceCommands {

/* Split one recognised phrase into actions. @language is "bn-BD" or
   "en-US" and decides whether "full stop" / "দাঁড়ি" becomes "।" or ".". */
QVector<VoiceAction> parse(const QString &phrase, const QString &language);

/* Number of Backspace presses that remove @typed (one per code point,
   surrogate pairs count once, "\n" counts once). */
int backspaceCount(const QString &typed);

} // namespace VoiceCommands

#endif // VOICECOMMANDS_H
