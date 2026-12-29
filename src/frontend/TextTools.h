/*
 *  MatraKi Keyboard — text conversion tools (1.4.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef TEXTTOOLS_H
#define TEXTTOOLS_H

#include <QObject>
#include <QString>

namespace TextTools {

/* Does @s contain Bengali Unicode letters (U+0980–U+09FF)? */
bool containsBangla(const QString &s);

/* Bijoy (ANSI/SutonnyMJ) ⇄ Unicode, direction detected: text that already
   holds Bengali Unicode becomes Bijoy, anything else is read as Bijoy and
   becomes Unicode. @toUnicode tells which way it went. */
QString bijoyUnicodeAuto(const QString &in, bool *toUnicode);

/* Banglish (Avro phonetic Latin) → Bangla, word by word; existing Bangla,
   numbers in Bangla text, URLs and e-mail addresses are left alone. */
QString banglishToBangla(const QString &in);

}  // namespace TextTools

/**
 * Converts the text selected in any application: copies the selection
 * (Ctrl+C), converts it and pastes the result over it (Ctrl+V). The
 * user's clipboard is put back afterwards and the clipboard history does
 * not record the round trip.
 */
class SelectionConverter : public QObject {
  Q_OBJECT
public:
  /* 1.6.0: AiRewrite = fix spelling / grammar with Gemini (opt-in). */
  enum Mode { BijoyUnicode, BanglishBangla, AiRewrite };
  explicit SelectionConverter(QObject *parent = nullptr);
  void start(Mode mode);
  bool isBusy() const { return busy_; }

private:
  void waitForKeysUp(int tries);
  void copySelection();
  void finish(const QString &selected);
  Mode mode_ = BijoyUnicode;
  bool busy_ = false;
  quintptr target_ = 0;
  QString savedClipboard_;
  bool hadClipboard_ = false;
  quint64 sentinelSerial_ = 0;
};

#endif  // TEXTTOOLS_H
