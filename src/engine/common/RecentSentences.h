/*
 *  MatraKi Keyboard — recently typed sentences (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Remembers the last sentences the user typed (at most 500, local file
 *  recent-sentences.tsv: sentence<TAB>count<TAB>last-used), so that after
 *  the first words of a sentence the rest can be offered as one
 *  suggestion. Never fed from password fields; can be switched off and
 *  cleared. Header-only, no Qt (unit-tested on Linux).
 */

#ifndef MATRAKI_RECENT_SENTENCES_H
#define MATRAKI_RECENT_SENTENCES_H

#include <algorithm>
#include <cmath>
#include <ctime>
#include <fstream>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace MatraKi {

class RecentSentences {
public:
    struct Entry {
        std::string text;
        int count = 0;
        long long last = 0;
    };

    static constexpr size_t kCap = 500;

    static RecentSentences &instance() {
        static RecentSentences inst;
        return inst;
    }

    void setEnabled(bool on) {
        std::lock_guard<std::mutex> l(m_);
        enabled_ = on;
    }
    bool enabled() const {
        std::lock_guard<std::mutex> l(m_);
        return enabled_;
    }

    void setFilePath(const std::string &p) {
        std::lock_guard<std::mutex> l(m_);
        path_ = p;
        loaded_ = false;
        items_.clear();
    }
    std::string filePath() const {
        std::lock_guard<std::mutex> l(m_);
        return path_;
    }

    /* Whitespace collapsed, trimmed. */
    static std::string normalize(const std::string &s) {
        std::string out;
        bool space = false;
        for (char c : s) {
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                space = !out.empty();
                continue;
            }
            if (space) out.push_back(' ');
            space = false;
            out.push_back(c);
        }
        return out;
    }

    static int wordCount(const std::string &s) {
        int n = 0;
        bool in = false;
        for (char c : s) {
            if (c == ' ') in = false;
            else if (!in) {
                in = true;
                ++n;
            }
        }
        return n;
    }

    /* A finished sentence. Fewer than 3 words or over 400 bytes is not kept. */
    void add(const std::string &raw, long long nowSec = 0) {
        std::lock_guard<std::mutex> l(m_);
        if (!enabled_) return;
        const std::string s = normalize(raw);
        if (s.size() > 400 || wordCount(s) < 3) return;
        ensureLoaded();
        const long long t = nowSec > 0 ? nowSec : static_cast<long long>(std::time(nullptr));
        auto it = std::find_if(items_.begin(), items_.end(), [&](const Entry &e) { return e.text == s; });
        if (it != items_.end()) {
            it->count = std::min(it->count + 1, 100000);
            it->last = t;
        } else {
            items_.push_back(Entry{s, 1, t});
        }
        if (items_.size() > kCap) evict(t);
        dirty_ = true;
        if (++since_ >= 3) save();
    }

    /* Recency-weighted score (same idea as the word list). */
    static double score(const Entry &e, long long nowSec) {
        double boost = 1.0;
        if (e.last > 0 && nowSec >= e.last) boost += 3.0 * std::exp(-double(nowSec - e.last) / 86400.0 / 5.0);
        return double(e.count) * boost;
    }

    /* Full sentences that start with @prefix (whole words: the prefix ends
       at a word boundary of the sentence) and are longer than it, best
       first. The prefix needs at least two words. */
    std::vector<std::string> complete(const std::string &rawPrefix, size_t max = 3, long long nowSec = 0) {
        std::lock_guard<std::mutex> l(m_);
        std::vector<std::string> out;
        if (!enabled_) return out;
        const std::string p = normalize(rawPrefix);
        if (wordCount(p) < 2) return out;
        ensureLoaded();
        const long long t = nowSec > 0 ? nowSec : static_cast<long long>(std::time(nullptr));
        std::vector<const Entry *> hits;
        for (const Entry &e : items_) {
            if (e.text.size() <= p.size() + 1) continue;
            if (e.text.compare(0, p.size(), p) != 0) continue;
            if (e.text[p.size()] != ' ') continue;
            hits.push_back(&e);
        }
        std::sort(hits.begin(), hits.end(), [t](const Entry *a, const Entry *b) {
            const double sa = score(*a, t), sb = score(*b, t);
            if (sa != sb) return sa > sb;
            return a->text < b->text;
        });
        for (const Entry *e : hits) {
            out.push_back(e->text);
            if (out.size() >= max) break;
        }
        return out;
    }

    /* What is left of @sentence after @prefix (leading space dropped). */
    static std::string remainder(const std::string &sentence, const std::string &rawPrefix) {
        const std::string p = normalize(rawPrefix);
        if (sentence.size() <= p.size() || sentence.compare(0, p.size(), p) != 0) return std::string();
        size_t i = p.size();
        while (i < sentence.size() && sentence[i] == ' ') ++i;
        return sentence.substr(i);
    }

    std::vector<Entry> entries() {
        std::lock_guard<std::mutex> l(m_);
        ensureLoaded();
        std::vector<Entry> v = items_;
        std::sort(v.begin(), v.end(), [](const Entry &a, const Entry &b) { return a.last > b.last; });
        return v;
    }

    void remove(const std::string &s) {
        std::lock_guard<std::mutex> l(m_);
        ensureLoaded();
        items_.erase(std::remove_if(items_.begin(), items_.end(), [&](const Entry &e) { return e.text == s; }),
                     items_.end());
        dirty_ = true;
        save();
    }

    void clear() {
        std::lock_guard<std::mutex> l(m_);
        ensureLoaded();
        items_.clear();
        dirty_ = true;
        save();
    }

    void flush() {
        std::lock_guard<std::mutex> l(m_);
        if (dirty_) save();
    }

    void reload() {
        std::lock_guard<std::mutex> l(m_);
        loaded_ = false;
        items_.clear();
        ensureLoaded();
    }

private:
    RecentSentences() = default;
    ~RecentSentences() {
        if (dirty_) save();
    }

    void evict(long long t) {
        std::sort(items_.begin(), items_.end(),
                  [t](const Entry &a, const Entry &b) { return score(a, t) > score(b, t); });
        items_.resize(kCap);
    }

    void ensureLoaded() {
        if (loaded_) return;
        loaded_ = true;
        if (path_.empty()) return;
        std::ifstream in(path_, std::ios::binary);
        std::string line;
        while (std::getline(in, line)) {
            if (!line.empty() && line.back() == '\r') line.pop_back();
            if (line.empty() || line[0] == '#') continue;
            Entry e;
            const size_t t1 = line.find('\t');
            e.text = normalize(line.substr(0, t1));
            e.count = 1;
            if (t1 != std::string::npos) {
                e.count = std::max(1, std::atoi(line.c_str() + t1 + 1));
                const size_t t2 = line.find('\t', t1 + 1);
                if (t2 != std::string::npos) e.last = std::atoll(line.c_str() + t2 + 1);
            }
            if (wordCount(e.text) >= 3) items_.push_back(e);
            if (items_.size() >= kCap * 2) break;
        }
        if (items_.size() > kCap) evict(static_cast<long long>(std::time(nullptr)));
    }

    void save() {
        since_ = 0;
        if (path_.empty()) {
            dirty_ = false;
            return;
        }
        std::ofstream out(path_, std::ios::binary | std::ios::trunc);
        if (!out.is_open()) return;
        out << "# MatraKi Keyboard — recent sentences (sentence<TAB>count<TAB>last used). Local only.\n";
        for (const Entry &e : items_) out << e.text << '\t' << e.count << '\t' << e.last << '\n';
        dirty_ = !static_cast<bool>(out);
    }

    mutable std::mutex m_;
    std::vector<Entry> items_;
    std::string path_;
    bool enabled_ = true;
    bool loaded_ = false;
    bool dirty_ = false;
    int since_ = 0;
};

}  // namespace MatraKi

#endif  // MATRAKI_RECENT_SENTENCES_H
