/*
 *  MatraKi Keyboard — Personal word list ("My words")
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Remembers the Bangla words the user actually types, with how often, so
 *  the phonetic suggestions can rank them first. Everything stays in one
 *  local UTF-8 text file (word<TAB>count per line) in the user's data
 *  folder; nothing is ever sent anywhere. Learning can be switched off and
 *  the list can be viewed, edited, exported, imported and cleared from the
 *  "আমার শব্দ" window.
 *
 *  Header-only and free of Qt, so the Windows engine, the Fcitx/IBus
 *  engines and the Qt interface can all share it.
 */

#ifndef MATRAKI_USER_DICTIONARY_H
#define MATRAKI_USER_DICTIONARY_H

#include <algorithm>
#include <cstdlib>
#include <fstream>
#include <mutex>
#include <sstream>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>

namespace MatraKi {

class UserDictionary {
public:
    using Entry = std::pair<std::string, int>;

    static UserDictionary &instance() {
        static UserDictionary inst;
        return inst;
    }

    /* Learning switch (Settings → "যা টাইপ করি তা শিখুক"). */
    void setLearningEnabled(bool on) {
        std::lock_guard<std::mutex> lock(mutex_);
        learning_ = on;
    }
    bool learningEnabled() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return learning_;
    }

    /* Override the storage file (tests / portable mode). */
    void setFilePath(const std::string &path) {
        std::lock_guard<std::mutex> lock(mutex_);
        path_ = path;
        loaded_ = false;
        words_.clear();
    }

    std::string filePath() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return path_.empty() ? defaultPath() : path_;
    }

    /* A word was committed by the user (typed + space / chosen). */
    void learn(const std::string &rawWord) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!learning_) return;
        const std::string w = clean(rawWord);
        if (!isLearnable(w)) return;
        ensureLoadedLocked();
        int &c = words_[w];
        c = std::min(c + 1, 100000);
        dirty_ = true;
        if (++sinceSave_ >= 8) saveLocked();
    }

    /* Frequency of a word (0 when unknown). */
    int count(const std::string &word) {
        std::lock_guard<std::mutex> lock(mutex_);
        ensureLoadedLocked();
        auto it = words_.find(clean(word));
        return it == words_.end() ? 0 : it->second;
    }

    /* Index of the candidate the user types most often, or -1 when none of
       them was typed at least @minCount times. */
    int preferredIndex(const std::vector<std::string> &candidates, int minCount = 3) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (!learning_) return -1;
        ensureLoadedLocked();
        int best = -1, bestCount = minCount - 1;
        for (size_t i = 0; i < candidates.size(); ++i) {
            auto it = words_.find(clean(candidates[i]));
            if (it != words_.end() && it->second > bestCount) {
                best = static_cast<int>(i);
                bestCount = it->second;
            }
        }
        return best;
    }

    /* All words, most frequent first. */
    std::vector<Entry> entries() {
        std::lock_guard<std::mutex> lock(mutex_);
        ensureLoadedLocked();
        std::vector<Entry> out(words_.begin(), words_.end());
        std::sort(out.begin(), out.end(), [](const Entry &a, const Entry &b) {
            return a.second != b.second ? a.second > b.second : a.first < b.first;
        });
        return out;
    }

    void setCount(const std::string &word, int c) {
        std::lock_guard<std::mutex> lock(mutex_);
        ensureLoadedLocked();
        const std::string w = clean(word);
        if (w.empty()) return;
        if (c <= 0) words_.erase(w);
        else words_[w] = std::min(c, 100000);
        dirty_ = true;
        saveLocked();
    }

    void remove(const std::string &word) { setCount(word, 0); }

    void clear() {
        std::lock_guard<std::mutex> lock(mutex_);
        ensureLoadedLocked();
        words_.clear();
        dirty_ = true;
        saveLocked();
    }

    /* Merge a word list file (word<TAB>count or one word per line). Returns
       the number of words read. */
    int importFile(const std::string &path) {
        std::lock_guard<std::mutex> lock(mutex_);
        ensureLoadedLocked();
        std::unordered_map<std::string, int> in;
        const int n = readFile(path, in);
        for (const auto &kv : in) {
            int &c = words_[kv.first];
            c = std::max(c, kv.second);
        }
        if (n > 0) {
            dirty_ = true;
            saveLocked();
        }
        return n;
    }

    bool exportFile(const std::string &path) {
        std::lock_guard<std::mutex> lock(mutex_);
        ensureLoadedLocked();
        return writeFile(path, words_);
    }

    /* Re-read the file (after the interface edited it from another engine). */
    void reload() {
        std::lock_guard<std::mutex> lock(mutex_);
        loaded_ = false;
        words_.clear();
        ensureLoadedLocked();
    }

    /* Folder of the word list (created by the interface at start-up). */
    static std::string dataDir() { return defaultDir(); }

    void flush() {
        std::lock_guard<std::mutex> lock(mutex_);
        if (dirty_) saveLocked();
    }

private:
    UserDictionary() = default;
    ~UserDictionary() {
        if (dirty_) saveLocked();
    }

    static std::string defaultDir() {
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

    static std::string defaultPath() {
#ifdef _WIN32
        return defaultDir() + "\\user-words.tsv";
#else
        return defaultDir() + "/user-words.tsv";
#endif
    }

    /* Trim spaces and invisible joiners at the ends, keep ZWJ / ZWNJ inside. */
    static std::string clean(const std::string &s) {
        size_t b = 0, e = s.size();
        while (b < e && (s[b] == ' ' || s[b] == '\t' || s[b] == '\r' || s[b] == '\n')) ++b;
        while (e > b && (s[e - 1] == ' ' || s[e - 1] == '\t' || s[e - 1] == '\r' || s[e - 1] == '\n')) --e;
        return s.substr(b, e - b);
    }

    /* Only real Bangla words: at least two Bengali code points, no digits
       only, no spaces or tabs, and not absurdly long. */
    static bool isLearnable(const std::string &w) {
        if (w.empty() || w.size() > 96) return false;
        int bengali = 0, letters = 0;
        for (size_t i = 0; i < w.size();) {
            const unsigned char c = static_cast<unsigned char>(w[i]);
            if (c == ' ' || c == '\t' || c == '\n') return false;
            if (c < 0x80) {
                ++i;
                continue;  // ASCII inside a Bangla word (rare) is tolerated
            }
            int len = (c >= 0xF0) ? 4 : (c >= 0xE0) ? 3 : 2;
            if (i + len > w.size()) return false;
            if (len == 3) {
                const unsigned cp = ((c & 0x0F) << 12) | ((static_cast<unsigned char>(w[i + 1]) & 0x3F) << 6) |
                                    (static_cast<unsigned char>(w[i + 2]) & 0x3F);
                if (cp >= 0x0980 && cp <= 0x09FF) {
                    ++bengali;
                    if (!(cp >= 0x09E6 && cp <= 0x09EF)) ++letters;  // not a Bangla digit
                }
            }
            i += len;
        }
        return bengali >= 2 && letters >= 2;
    }

    void ensureLoadedLocked() {
        if (loaded_) return;
        loaded_ = true;
        readFile(path_.empty() ? defaultPath() : path_, words_);
    }

    static int readFile(const std::string &path, std::unordered_map<std::string, int> &out) {
        std::ifstream in(path, std::ios::binary);
        if (!in.is_open()) return 0;
        std::string line;
        int n = 0;
        bool first = true;
        while (std::getline(in, line)) {
            if (first) {
                first = false;
                if (line.size() >= 3 && static_cast<unsigned char>(line[0]) == 0xEF &&
                    static_cast<unsigned char>(line[1]) == 0xBB && static_cast<unsigned char>(line[2]) == 0xBF) {
                    line = line.substr(3);  // UTF-8 BOM (files saved by Notepad)
                }
            }
            if (!line.empty() && line.back() == '\r') line.pop_back();
            if (line.empty() || line[0] == '#') continue;
            std::string word = line;
            int c = 1;
            const size_t tab = line.find('\t');
            if (tab != std::string::npos) {
                word = line.substr(0, tab);
                c = std::atoi(line.c_str() + tab + 1);
                if (c <= 0) c = 1;
            }
            word = clean(word);
            if (!isLearnable(word)) continue;
            out[word] = std::max(out[word], std::min(c, 100000));
            ++n;
        }
        return n;
    }

    static bool writeFile(const std::string &path, const std::unordered_map<std::string, int> &words) {
        std::vector<Entry> v(words.begin(), words.end());
        std::sort(v.begin(), v.end(), [](const Entry &a, const Entry &b) {
            return a.second != b.second ? a.second > b.second : a.first < b.first;
        });
        std::ofstream out(path, std::ios::binary | std::ios::trunc);
        if (!out.is_open()) return false;
        out << "# MatraKi Keyboard — my words (word<TAB>count). Local only.\n";
        for (const auto &e : v) out << e.first << '\t' << e.second << '\n';
        return static_cast<bool>(out);
    }

    void saveLocked() {
        sinceSave_ = 0;
        const std::string p = path_.empty() ? defaultPath() : path_;
        if (writeFile(p, words_)) dirty_ = false;
    }

    mutable std::mutex mutex_;
    std::unordered_map<std::string, int> words_;
    std::string path_;
    bool loaded_ = false;
    bool dirty_ = false;
    bool learning_ = true;
    int sinceSave_ = 0;
};

} // namespace MatraKi

#endif // MATRAKI_USER_DICTIONARY_H
