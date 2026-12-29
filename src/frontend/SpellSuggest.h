/*
 *  MatraKi Keyboard — corrections for a misspelled Bangla word (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Windows cannot underline a word inside another program, so the
 *  suggestion window marks an unknown word and offers the closest known
 *  spellings (one edit away: a letter or sign deleted, inserted, replaced
 *  or two neighbours swapped; the classic Bangla confusions ি/ী, ু/ূ, ন/ণ,
 *  শ/ষ/স, জ/য, র/ড় first). Qt Core only, unit-tested on Linux.
 */

#ifndef MATRAKI_SPELL_SUGGEST_H
#define MATRAKI_SPELL_SUGGEST_H

#include <QString>
#include <QStringList>
#include <functional>

namespace SpellSuggest {

using KnownFn = std::function<bool(const QString &)>;

inline const QString &alphabet() {
  static const QString a = [] {
    QString s;
    for (ushort u = 0x0981; u <= 0x09CE; ++u) {
      if (u == 0x0984 || u == 0x098D || u == 0x098E || u == 0x0991 || u == 0x0992 || u == 0x09A9 ||
          u == 0x09B1 || (u >= 0x09B3 && u <= 0x09B5) || u == 0x09BA || u == 0x09BB || u == 0x09C5 ||
          u == 0x09C6 || u == 0x09C9 || u == 0x09CA)
        continue;
      s += QChar(u);
    }
    s += QChar(0x09D7);
    s += QChar(0x09DC);
    s += QChar(0x09DD);
    s += QChar(0x09DF);
    return s;
  }();
  return a;
}

/* Pairs that are swapped most often by Bangla writers. */
inline QStringList confusionVariants(const QString &w) {
  static const QList<QPair<QChar, QChar>> pairs = {
      {QChar(0x09BF), QChar(0x09C0)}, {QChar(0x09C1), QChar(0x09C2)}, {QChar(0x09A8), QChar(0x09A3)},
      {QChar(0x09B6), QChar(0x09B7)}, {QChar(0x09B6), QChar(0x09B8)}, {QChar(0x09B7), QChar(0x09B8)},
      {QChar(0x099C), QChar(0x09AF)}, {QChar(0x09B0), QChar(0x09DC)}, {QChar(0x0987), QChar(0x0988)},
      {QChar(0x0989), QChar(0x098A)}, {QChar(0x0982), QChar(0x0999)}};
  QStringList out;
  for (int i = 0; i < w.size(); ++i) {
    for (const auto &p : pairs) {
      if (w.at(i) == p.first || w.at(i) == p.second) {
        QString v = w;
        v[i] = (w.at(i) == p.first) ? p.second : p.first;
        if (!out.contains(v)) out << v;
      }
    }
  }
  return out;
}

/* Up to @max known spellings one edit away from @word (never @word). */
inline QStringList corrections(const QString &word, const KnownFn &known, int max = 3) {
  QStringList out;
  if (word.size() < 2 || word.size() > 30 || !known) return out;
  auto consider = [&](const QString &c) {
    if (c.isEmpty() || c == word || out.contains(c)) return false;
    if (!known(c)) return false;
    out << c;
    return out.size() >= max;
  };
  for (const QString &v : confusionVariants(word)) {
    if (consider(v)) return out;
  }
  const QString &abc = alphabet();
  /* substitutions */
  for (int i = 0; i < word.size(); ++i) {
    for (const QChar ch : abc) {
      if (ch == word.at(i)) continue;
      QString v = word;
      v[i] = ch;
      if (consider(v)) return out;
    }
  }
  /* deletions */
  for (int i = 0; i < word.size(); ++i) {
    QString v = word;
    v.remove(i, 1);
    if (consider(v)) return out;
  }
  /* transpositions */
  for (int i = 0; i + 1 < word.size(); ++i) {
    QString v = word;
    const QChar a = v.at(i);
    v[i] = v.at(i + 1);
    v[i + 1] = a;
    if (consider(v)) return out;
  }
  /* insertions */
  for (int i = 0; i <= word.size(); ++i) {
    for (const QChar ch : abc) {
      QString v = word;
      v.insert(i, ch);
      if (consider(v)) return out;
    }
  }
  return out;
}

/* Only Bangla words are checked (no digits, Latin, smart input). */
inline bool isCheckable(const QString &w) {
  if (w.size() < 2) return false;
  int bn = 0;
  for (const QChar c : w) {
    const ushort u = c.unicode();
    if (u >= 0x09E6 && u <= 0x09EF) return false;  // Bangla digits
    if (u >= 0x0980 && u <= 0x09FF) ++bn;
    else if (u != 0x200C && u != 0x200D) return false;
  }
  return bn >= 2;
}

}  // namespace SpellSuggest

#endif  // MATRAKI_SPELL_SUGGEST_H
