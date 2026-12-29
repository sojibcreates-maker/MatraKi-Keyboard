/*
 *  MatraKi Keyboard — candidate selection rules (1.5.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Plain C++ (no Win32, no Qt) so the rules are unit-tested on Linux:
 *  src/frontend/tests/CandidateLogicTest.cpp.
 */

#ifndef MATRAKI_CANDIDATE_LOGIC_H
#define MATRAKI_CANDIDATE_LOGIC_H

#include <cstddef>
#include <string>

namespace MatraKi {
namespace CandidateKeys {

inline bool smartTrigger(char c) { return c == '=' || c == '!' || c == '@' || c == ':'; }

inline bool containsDigit(const std::string &s) {
    for (char c : s) {
        if (c >= '0' && c <= '9') return true;
    }
    return false;
}

/* Does number key 1-9 pick a candidate (true) or is it typed (false)?
   - '=' math: digits are part of the expression ("=12+30").
   - snippets / date / emoji ('!', '@', ':'): any shown candidate.
   - ordinary words: only with a real choice (2+ candidates) and when the
     word holds no digit yet, so numbers like 1500 or 2য় can be typed. */
inline bool digitSelects(const std::string &raw, std::size_t candidateCount) {
    if (raw.empty() || candidateCount == 0) return false;
    if (smartTrigger(raw[0])) return raw[0] != '=';
    if (candidateCount < 2) return false;
    return !containsDigit(raw);
}

/* Highlighted candidate when the list appears. A bare trigger ("!" or
   ":" alone) highlights nothing: Space then types the punctuation mark
   itself instead of inserting the first snippet / emoji. */
inline int initialSelection(const std::string &raw, int engineSelection, std::size_t candidateCount) {
    if (candidateCount == 0) return -1;
    if (raw.size() == 1 && smartTrigger(raw[0])) return -1;
    if (engineSelection < 0 || static_cast<std::size_t>(engineSelection) >= candidateCount) return 0;
    return engineSelection;
}

/* Arrow keys: wrap around; from "nothing highlighted" Down goes to the
   first and Up to the last candidate. */
inline int moveSelection(int current, int delta, std::size_t candidateCount) {
    if (candidateCount == 0) return -1;
    const int n = static_cast<int>(candidateCount);
    if (current < 0) return delta > 0 ? 0 : n - 1;
    return ((current + delta) % n + n) % n;
}

/* First row shown when at most @rows fit (keeps @selected visible). */
inline int firstVisibleRow(int selected, int count, int rows) {
    if (count <= rows || selected < rows) return 0;
    if (selected >= count) selected = count - 1;
    return selected - rows + 1;
}

}  // namespace CandidateKeys
}  // namespace MatraKi

#endif  // MATRAKI_CANDIDATE_LOGIC_H
