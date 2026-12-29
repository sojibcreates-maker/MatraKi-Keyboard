/*
 *  MatraKi Keyboard — Built-in Offline AI Language Model & Adaptive Learner
 *  Combines trained Unigram/Bigram/Trigram models with online personal learning
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef MATRAKI_AI_H
#define MATRAKI_AI_H

#include <algorithm>
#include <cstdlib>
#include <fstream>
#include <sstream>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>

namespace MatraKi {

class BuiltinAI {
public:
    static BuiltinAI &instance() {
        static BuiltinAI inst;
        return inst;
    }

    void ensureLoaded(const std::string &hintDataDir = std::string()) {
        if (loaded_) return;
        loaded_ = true;

        std::vector<std::string> dirs;
        if (!hintDataDir.empty()) dirs.push_back(hintDataDir);
        if (const char *env = std::getenv("RITI_DATABASE_DIR")) dirs.emplace_back(env);
        if (const char *env = std::getenv("MATRAKI_DATA_DIR")) dirs.emplace_back(env);
        dirs.push_back(userDataDir());
        dirs.push_back("/usr/share/matraki-keyboard/data");

        for (const auto &d : dirs) {
            if (d.empty()) continue;
            if (bigrams_.empty()) {
                loadNestedWeights(d + "/phonetic-next-word.json", bigrams_, 15);
            }
            if (trigrams_.empty() && unigrams_.empty()) {
                loadAiModel(d + "/ai-language-model.json");
                loadAiModel(d + "/ai-language-model-shard2.json");
            }
            /* 1.5.0: real Bangla usage statistics (Bangla Wikipedia, CC BY-SA
               4.0): ~80k word frequencies and ~46k next-word contexts. */
            if (corpusBigrams_.empty()) {
                loadCorpusModel(d + "/bn-corpus-model.json");
            }
        }

        // Load user's personal learned transitions on top
        loadNestedWeights(userMemoryPath(), userBigrams_, 10);
    }

    static std::string cleanInvisible(const std::string &s) {
        std::string out;
        out.reserve(s.size());
        for (size_t i = 0; i < s.size();) {
            // Strip UTF-8 U+200B (E2 80 8B) and U+FEFF (EF BB BF)
            if (i + 2 < s.size() &&
                static_cast<unsigned char>(s[i]) == 0xE2 &&
                static_cast<unsigned char>(s[i + 1]) == 0x80 &&
                static_cast<unsigned char>(s[i + 2]) == 0x8B) {
                i += 3;
                continue;
            }
            if (i + 2 < s.size() &&
                static_cast<unsigned char>(s[i]) == 0xEF &&
                static_cast<unsigned char>(s[i + 1]) == 0xBB &&
                static_cast<unsigned char>(s[i + 2]) == 0xBF) {
                i += 3;
                continue;
            }
            out.push_back(s[i++]);
        }
        return out;
    }

    /* য় ড় ঢ় as one code point (U+09DF/DC/DD), the form of the dictionary
       and the corpus model; the auto-correct list and many apps use the
       two-code-point (NFC) spelling. Lookups compare in one form. */
    static std::string unifyNukta(const std::string &s) {
        if (s.find("\xe0\xa6\xbc") == std::string::npos) return s;
        std::string out;
        out.reserve(s.size());
        for (size_t i = 0; i < s.size();) {
            if (i + 6 <= s.size() && s.compare(i + 3, 3, "\xe0\xa6\xbc") == 0) {
                const std::string base = s.substr(i, 3);
                if (base == "\xe0\xa6\xaf") { out += "\xe0\xa7\x9f"; i += 6; continue; }
                if (base == "\xe0\xa6\xa1") { out += "\xe0\xa7\x9c"; i += 6; continue; }
                if (base == "\xe0\xa6\xa2") { out += "\xe0\xa7\x9d"; i += 6; continue; }
            }
            out.push_back(s[i++]);
        }
        return out;
    }

    std::vector<std::string> predictNext(const std::string &prev2, const std::string &prev1) {
        ensureLoaded();
        const std::string p1 = cleanInvisible(prev1);
        const std::string p2 = cleanInvisible(prev2);
        if (p1.empty()) return {};

        std::unordered_map<std::string, int> scores;

        // 1. Personal user memory (highest priority)
        auto uit = userBigrams_.find(p1);
        if (uit != userBigrams_.end()) {
            for (const auto &kv : uit->second) {
                scores[kv.first] += kv.second * 25;
            }
        }

        // 2. Trained Trigram context (prev2 + " " + prev1)
        if (!p2.empty()) {
            auto tit = trigrams_.find(p2 + " " + p1);
            if (tit != trigrams_.end()) {
                for (const auto &kv : tit->second) {
                    scores[kv.first] += kv.second * 6;
                }
            }
        }

        // 3. Trained Bigram context (prev1)
        auto bit = bigrams_.find(p1);
        if (bit != bigrams_.end()) {
            for (const auto &kv : bit->second) {
                scores[kv.first] += kv.second;
            }
        }

        // 4. Corpus bigrams (real Bangla text). Ranked by count, with a
        //    floor so a corpus follower outranks the synthetic fillers of
        //    the generated model unless the user taught something else.
        auto cit = corpusBigrams_.find(unifyNukta(p1));
        if (cit != corpusBigrams_.end()) {
            int rank = 0;
            for (const auto &kv : cit->second) {
                scores[kv.first] += 40 + kv.second * 4 - rank * 3;
                ++rank;
            }
        }

        std::vector<std::pair<int, std::string>> ranked;
        ranked.reserve(scores.size());
        for (const auto &kv : scores) {
            ranked.emplace_back(kv.second, kv.first);
        }
        std::sort(ranked.begin(), ranked.end(), [](const auto &a, const auto &b) {
            return a.first > b.first;
        });

        std::vector<std::string> result;
        std::vector<std::string> seen;
        for (size_t i = 0; i < ranked.size() && result.size() < 6; ++i) {
            const std::string key = unifyNukta(ranked[i].second);
            if (std::find(seen.begin(), seen.end(), key) != seen.end()) continue;
            seen.push_back(key);
            result.push_back(ranked[i].second);
        }
        return result;
    }

    int scoreCandidate(const std::string &cand, const std::string &prev2, const std::string &prev1) {
        ensureLoaded();
        const std::string c = cleanInvisible(cand);
        const std::string p1 = cleanInvisible(prev1);
        const std::string p2 = cleanInvisible(prev2);
        int score = 0;

        auto unIt = unigrams_.find(c);
        if (unIt != unigrams_.end()) {
            score += unIt->second;
        }
        if (!p1.empty()) {
            auto ub = userBigrams_.find(p1);
            if (ub != userBigrams_.end()) {
                for (const auto &kv : ub->second) {
                    if (kv.first == c) { score += kv.second * 30; break; }
                }
            }
            auto bi = bigrams_.find(p1);
            if (bi != bigrams_.end()) {
                for (const auto &kv : bi->second) {
                    if (kv.first == c) { score += kv.second * 2; break; }
                }
            }
            if (!p2.empty()) {
                auto tri = trigrams_.find(p2 + " " + p1);
                if (tri != trigrams_.end()) {
                    for (const auto &kv : tri->second) {
                        if (kv.first == c) { score += kv.second * 8; break; }
                    }
                }
            }
        }
        return score;
    }

    /* 1.5.0 context ranking: how well @cand fits after @prev1 in real Bangla
       text (corpus bigram count) and how common it is (log2 frequency). */
    int corpusBigram(const std::string &prev1, const std::string &cand) const {
        auto it = corpusBigrams_.find(unifyNukta(cleanInvisible(prev1)));
        if (it == corpusBigrams_.end()) return 0;
        const std::string c = unifyNukta(cand);
        for (const auto &kv : it->second) {
            if (kv.first == c) return kv.second;
        }
        return 0;
    }
    int corpusFrequency(const std::string &word) const {
        auto it = corpusUnigrams_.find(unifyNukta(word));
        return it == corpusUnigrams_.end() ? 0 : it->second;
    }

    /* Index of the candidate the context clearly prefers over the first
       one, or -1. Conservative: it only moves when the evidence is strong,
       so the phonetic engine's own order wins in every unclear case. */
    int contextPreferredIndex(const std::vector<std::string> &cands, const std::string &prev1) {
        ensureLoaded();
        if (cands.size() < 2) return -1;
        const std::string first = cleanInvisible(cands[0]);
        const int firstBi = prev1.empty() ? 0 : corpusBigram(prev1, first);
        const int firstFreq = corpusFrequency(first);
        int best = -1;
        long bestScore = 0;
        const size_t limit = std::min<size_t>(cands.size(), 6);
        for (size_t i = 1; i < limit; ++i) {
            const std::string c = cleanInvisible(cands[i]);
            if (unifyNukta(c) == unifyNukta(first)) continue;  // same word, other encoding
            const int bi = prev1.empty() ? 0 : corpusBigram(prev1, c);
            const int freq = corpusFrequency(c);
            long score = 0;
            if (bi >= 4 && bi >= 3 * std::max(1, firstBi) && freq + 1 >= firstFreq) {
                score = 1000L + bi;  // strong context evidence
            } else if (firstFreq == 0 && firstBi == 0 && freq >= 9) {
                score = freq;        // first candidate is not a known word
            }
            if (score > bestScore) { bestScore = score; best = static_cast<int>(i); }
        }
        return best;
    }

    void learnTransition(const std::string &prev1, const std::string &committed) {
        ensureLoaded();
        const std::string p1 = cleanInvisible(prev1);
        const std::string w = cleanInvisible(committed);
        if (p1.empty() || w.empty() || w == "।" || w == "?" || w == "!" || w == ",") {
            return;
        }
        auto &vec = userBigrams_[p1];
        bool found = false;
        for (auto &kv : vec) {
            if (kv.first == w) {
                kv.second = std::min(kv.second + 1, 500);
                found = true;
                break;
            }
        }
        if (!found) {
            vec.emplace_back(w, 2);
        }
        std::sort(vec.begin(), vec.end(), [](const auto &a, const auto &b) {
            return a.second > b.second;
        });
        if (vec.size() > 10) vec.resize(10);

        ++learnCounter_;
        if (learnCounter_ % 5 == 0) {
            saveUserMemory();
        }
    }

    size_t bigramCount() const { return bigrams_.size(); }
    size_t trigramCount() const { return trigrams_.size(); }
    size_t unigramCount() const { return unigrams_.size(); }
    size_t userLearnedCount() const { return userBigrams_.size(); }
    size_t corpusContextCount() const { return corpusBigrams_.size(); }
    size_t corpusWordCount() const { return corpusUnigrams_.size(); }

    void flushUserMemory() {
        if (learnCounter_ > 0) saveUserMemory();
    }

private:
    BuiltinAI() = default;
    ~BuiltinAI() { flushUserMemory(); }

    using WeightList = std::vector<std::pair<std::string, int>>;
    using NestedMap = std::unordered_map<std::string, WeightList>;

    static std::string userDataDir() {
#ifdef _WIN32
        const char *app = std::getenv("APPDATA");
        if (!app) app = std::getenv("USERPROFILE");
        return app ? (std::string(app) + "\\matraki-keyboard") : ".";
#elif defined(__APPLE__)
        const char *home = std::getenv("HOME");
        return home ? (std::string(home) + "/Library/Application Support/matraki-keyboard") : ".";
#else
        const char *xdg = std::getenv("XDG_DATA_HOME");
        if (xdg && *xdg) return std::string(xdg) + "/matraki-keyboard";
        const char *home = std::getenv("HOME");
        return home ? (std::string(home) + "/.local/share/matraki-keyboard") : ".";
#endif
    }

    static std::string userMemoryPath() {
        return userDataDir() + "/user-ai-memory.json";
    }

    static void loadNestedWeights(const std::string &path, NestedMap &out, size_t maxItems) {
        std::ifstream in(path);
        if (!in.is_open()) return;
        std::string content((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
        parseNestedObject(content, 0, content.size(), out, maxItems);
    }

    static void parseNestedObject(const std::string &content, size_t start, size_t end,
                                  NestedMap &out, size_t maxItems) {
        size_t pos = start;
        while (pos < end) {
            size_t k1 = content.find('"', pos);
            if (k1 == std::string::npos || k1 >= end) break;
            size_t k2 = content.find('"', k1 + 1);
            if (k2 == std::string::npos || k2 >= end) break;
            std::string key = content.substr(k1 + 1, k2 - k1 - 1);

            size_t braceOpen = content.find('{', k2);
            if (braceOpen == std::string::npos || braceOpen >= end) break;
            size_t braceClose = content.find('}', braceOpen);
            if (braceClose == std::string::npos || braceClose >= end) break;

            std::string inner = content.substr(braceOpen + 1, braceClose - braceOpen - 1);
            WeightList scored;
            size_t ipos = 0;
            while (ipos < inner.size()) {
                size_t nk1 = inner.find('"', ipos);
                if (nk1 == std::string::npos) break;
                size_t nk2 = inner.find('"', nk1 + 1);
                if (nk2 == std::string::npos) break;
                std::string nword = inner.substr(nk1 + 1, nk2 - nk1 - 1);
                size_t colon = inner.find(':', nk2);
                if (colon == std::string::npos) break;
                size_t comma = inner.find(',', colon);
                std::string numStr = (comma == std::string::npos)
                    ? inner.substr(colon + 1)
                    : inner.substr(colon + 1, comma - colon - 1);
                int weight = 1;
                try { weight = std::stoi(numStr); } catch (...) {}
                scored.emplace_back(nword, weight);
                if (comma == std::string::npos) break;
                ipos = comma + 1;
            }
            std::sort(scored.begin(), scored.end(), [](const auto &a, const auto &b) {
                return a.second > b.second;
            });
            if (scored.size() > maxItems) scored.resize(maxItems);
            if (!scored.empty()) {
                out[key] = std::move(scored);
            }
            pos = braceClose + 1;
        }
    }

    static size_t findMatchingBrace(const std::string &s, size_t openPos) {
        int depth = 0;
        bool inStr = false;
        for (size_t i = openPos; i < s.size(); ++i) {
            if (s[i] == '"' && (i == 0 || s[i - 1] != '\\')) inStr = !inStr;
            else if (!inStr) {
                if (s[i] == '{') ++depth;
                else if (s[i] == '}' && --depth == 0) return i;
            }
        }
        return std::string::npos;
    }

    void loadAiModel(const std::string &path) {
        std::ifstream in(path);
        if (!in.is_open()) return;
        std::string content((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());

        size_t triPos = content.find("\"trigrams\":");
        if (triPos != std::string::npos) {
            size_t open = content.find('{', triPos);
            size_t close = (open != std::string::npos) ? findMatchingBrace(content, open) : std::string::npos;
            if (close != std::string::npos) {
                parseNestedObject(content, open + 1, close, trigrams_, 6);
            }
        }

        size_t uniPos = content.find("\"unigrams\":");
        if (uniPos != std::string::npos) {
            size_t open = content.find('{', uniPos);
            size_t close = (open != std::string::npos) ? findMatchingBrace(content, open) : std::string::npos;
            if (close != std::string::npos) {
                std::string inner = content.substr(open + 1, close - open - 1);
                size_t ipos = 0;
                while (ipos < inner.size()) {
                    size_t k1 = inner.find('"', ipos);
                    if (k1 == std::string::npos) break;
                    size_t k2 = inner.find('"', k1 + 1);
                    if (k2 == std::string::npos) break;
                    std::string word = inner.substr(k1 + 1, k2 - k1 - 1);
                    size_t colon = inner.find(':', k2);
                    if (colon == std::string::npos) break;
                    size_t comma = inner.find(',', colon);
                    std::string numStr = (comma == std::string::npos)
                        ? inner.substr(colon + 1)
                        : inner.substr(colon + 1, comma - colon - 1);
                    int val = 1;
                    try { val = std::stoi(numStr); } catch (...) {}
                    unigrams_[word] = val;
                    if (comma == std::string::npos) break;
                    ipos = comma + 1;
                }
            }
        }
    }

    /* {"unigrams":{"word":log2freq,...},"bigrams":{"w1":{"w2":count,...},...}} */
    void loadCorpusModel(const std::string &path) {
        std::ifstream in(path, std::ios::binary);
        if (!in.is_open()) return;
        std::string content((std::istreambuf_iterator<char>(in)), std::istreambuf_iterator<char>());
        size_t bPos = content.find("\"bigrams\":");
        if (bPos != std::string::npos) {
            size_t open = content.find('{', bPos);
            size_t close = (open != std::string::npos) ? findMatchingBrace(content, open) : std::string::npos;
            if (close != std::string::npos) parseNestedObject(content, open + 1, close, corpusBigrams_, 8);
        }
        size_t uPos = content.find("\"unigrams\":");
        if (uPos != std::string::npos) {
            size_t open = content.find('{', uPos);
            size_t close = (open != std::string::npos) ? content.find('}', open) : std::string::npos;
            size_t pos = open + 1;
            while (close != std::string::npos && pos < close) {
                size_t k1 = content.find('"', pos);
                if (k1 == std::string::npos || k1 >= close) break;
                size_t k2 = content.find('"', k1 + 1);
                if (k2 == std::string::npos || k2 >= close) break;
                size_t colon = content.find(':', k2);
                size_t comma = content.find(',', colon);
                if (comma == std::string::npos || comma > close) comma = close;
                int v = 0;
                try { v = std::stoi(content.substr(colon + 1, comma - colon - 1)); } catch (...) {}
                corpusUnigrams_[content.substr(k1 + 1, k2 - k1 - 1)] = v;
                pos = comma + 1;
            }
        }
    }

    void saveUserMemory() const {
        std::ofstream out(userMemoryPath(), std::ios::trunc);
        if (!out.is_open()) return;
        out << "{\n";
        size_t idx = 0;
        for (const auto &kv : userBigrams_) {
            out << "  \"" << kv.first << "\": {";
            for (size_t j = 0; j < kv.second.size(); ++j) {
                if (j > 0) out << ", ";
                out << "\"" << kv.second[j].first << "\": " << kv.second[j].second;
            }
            out << "}";
            if (++idx < userBigrams_.size()) out << ",";
            out << "\n";
        }
        out << "}\n";
    }

    bool loaded_ = false;
    size_t learnCounter_ = 0;
    NestedMap bigrams_;
    NestedMap trigrams_;
    NestedMap userBigrams_;
    std::unordered_map<std::string, int> unigrams_;
    NestedMap corpusBigrams_;
    std::unordered_map<std::string, int> corpusUnigrams_;
};

} // namespace MatraKi

#endif // MATRAKI_AI_H
