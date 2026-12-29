/*
 *  MatraKi Keyboard — suggestion text shortening (1.5.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Qt Core only, unit-tested in tests/CandidateLogicTest.cpp.
 */

#ifndef MATRAKI_CANDIDATE_TEXT_H
#define MATRAKI_CANDIDATE_TEXT_H

#include <QString>
#include <QTextBoundaryFinder>

namespace MatraKi {

/* At most @maxChars characters (whole grapheme clusters), "…" where text
   was left out; a trailing "(trigger)" of snippets stays visible. */
inline QString elideCandidate(const QString &text, int maxChars = 60) {
  QString t = text;
  t.replace(QLatin1Char('\n'), QStringLiteral(" ⏎ "));
  t.remove(QLatin1Char('\r'));
  if (maxChars <= 1 || t.size() <= maxChars) return t;
  /* Snippet / emoji display texts end in their trigger, "… (!olikum)":
     that part stays readable, the long text before it is shortened. */
  QString suffix;
  if (t.endsWith(QLatin1Char(')'))) {
    const int open = t.lastIndexOf(QStringLiteral(" ("));
    if (open > 0 && t.size() - open <= 22 && open > maxChars / 3) {
      suffix = t.mid(open);
      t.truncate(open);
    }
  }
  const int budget = qMax(4, maxChars - int(suffix.size()) - 1);
  if (t.size() <= budget) return t + suffix;
  /* Cut at the last grapheme boundary at or before the budget, so a
     Bangla conjunct or vowel sign is never split. */
  QTextBoundaryFinder bf(QTextBoundaryFinder::Grapheme, t);
  bf.setPosition(budget);
  if (!bf.isAtBoundary()) bf.toPreviousBoundary();
  int cut = bf.position();
  /* Qt 5 ends a cluster after a hasanta (্): keep conjuncts (ক্ষ) whole. */
  while (cut > 1 && (t.at(cut - 1).unicode() == 0x09CD || t.at(cut - 1).unicode() == 0x200D)) {
    bf.setPosition(cut - 1);
    if (!bf.isAtBoundary()) bf.toPreviousBoundary();
    cut = bf.position();
  }
  if (cut <= 0) cut = budget;
  return t.left(cut).trimmed() + QStringLiteral("…") + suffix;
}

}  // namespace MatraKi

#endif  // MATRAKI_CANDIDATE_TEXT_H
