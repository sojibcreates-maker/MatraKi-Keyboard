/*
 *  MatraKi Keyboard — Bangla spell-check underline (1.5.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Underlines Bangla words that are neither in the phonetic dictionary nor
 *  in the Bangla corpus word list (data/dictionary.json,
 *  data/bn-corpus-model.json), with a thin wavy line. Latin text, digits and
 *  words of fewer than two letters are never marked.
 */

#ifndef BANGLA_SPELL_HIGHLIGHTER_H
#define BANGLA_SPELL_HIGHLIGHTER_H

#include <QSyntaxHighlighter>
#include <QSet>
#include <QString>

class BanglaSpellHighlighter : public QSyntaxHighlighter {
public:
  explicit BanglaSpellHighlighter(QTextDocument *doc);

  /* The shared word list (loaded once, on first use). */
  static const QSet<QString> &words();
  static bool isKnown(const QString &word);
  /* 1.6.0: load the word list on a worker thread (start-up stays fast);
     until it is ready nothing is marked. */
  static void preloadAsync();
  static bool isLoaded();

protected:
  void highlightBlock(const QString &text) override;
};

#endif // BANGLA_SPELL_HIGHLIGHTER_H
