/*
 *  MatraKi Keyboard — Cross-Platform Core Input Engine Bridge
 *  Combines Rust riti engine with C++ AI Language & Smart Productivity layer
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef MATRAKI_CORE_ENGINE_H
#define MATRAKI_CORE_ENGINE_H

#include "riti.h"
#include "RitiKeyMap.h"
#include "MatraKiAI.h"
#include "UserDictionary.h"
#include "../fcitx/smart_features.h"
#include "../fcitx/language_engine.h"

#include <cstdlib>
#include <string>
#include <vector>

#ifdef _WIN32
#define MATRAKI_SETENV(k, v) _putenv_s((k), (v))
#else
#define MATRAKI_SETENV(k, v) setenv((k), (v), 1)
#endif

namespace MatraKi {

struct CoreResult {
    bool handled = false;
    std::string preedit;
    std::vector<std::string> candidates;
    int selectedIndex = 0;
};

/* 1.5.1: '=' math, '!' / '@' snippets and ':' emoji start a "smart" input
   whose candidates carry a display text ("… (!salam)") and a separate
   commit text. */
inline bool isSmartTrigger(char c) { return c == '=' || c == '!' || c == '@' || c == ':'; }

class CoreEngine {
public:
    CoreEngine() = default;
    ~CoreEngine() {
        if (ctx_) {
            riti_context_free(ctx_);
            ctx_ = nullptr;
        }
    }

    CoreEngine(const CoreEngine &) = delete;
    CoreEngine &operator=(const CoreEngine &) = delete;

    void init(const std::string &dataDir, const std::string &layoutFile) {
        dataDir_ = dataDir;
        layoutFile_ = layoutFile;

        MATRAKI_SETENV("RITI_DATABASE_DIR", dataDir.c_str());
        MATRAKI_SETENV("RITI_LAYOUT_FILE", layoutFile.c_str());
        MATRAKI_SETENV("RITI_PHONETIC_DATABASE_ON", "true");
        MATRAKI_SETENV("RITI_PHONETIC_INCLUDE_ENGLISH", "true");
        MATRAKI_SETENV("RITI_LAYOUT_FIXED_DATABASE_ON", "true");
        MATRAKI_SETENV("RITI_LAYOUT_FIXED_VOWEL", "true");
        MATRAKI_SETENV("RITI_LAYOUT_FIXED_CHANDRA", "true");
        MATRAKI_SETENV("RITI_LAYOUT_FIXED_KAR", "true");
        MATRAKI_SETENV("RITI_LAYOUT_FIXED_OLD_REPH", "false");
        MATRAKI_SETENV("RITI_LAYOUT_FIXED_NUMBERPAD", "true");

        if (ctx_) {
            riti_context_free(ctx_);
        }
        ctx_ = riti_context_new();
        MatraKi::BuiltinAI::instance().ensureLoaded(dataDir);
    }

    void updateLayout(const std::string &layoutFile) {
        if (layoutFile.empty() || layoutFile == layoutFile_) return;
        layoutFile_ = layoutFile;
        MATRAKI_SETENV("RITI_LAYOUT_FILE", layoutFile_.c_str());
        if (ctx_) {
            riti_context_update_engine(ctx_);
        }
    }

    void reset() {
        rawBuffer_.clear();
        smartCands_.clear();
        ritiCands_.clear();
        if (ctx_) {
            riti_context_finish_input_session(ctx_);
        }
    }

    /* What the user actually typed for the current word (ASCII). */
    const std::string &rawInput() const { return rawBuffer_; }
    /* The current input is a smart one (math / snippet / date / emoji). */
    bool isSmartMode() const { return !rawBuffer_.empty() && isSmartTrigger(rawBuffer_[0]); }
    /* Commit text of smart candidate @index (empty when out of range). */
    std::string smartCommitText(size_t index) const {
        return index < smartCands_.size() ? smartCands_[index].commitText : std::string();
    }

    bool hasActiveSession() const {
        if (!rawBuffer_.empty()) return true;
        return ctx_ && riti_context_ongoing_input_session(ctx_);
    }

    CoreResult handleAsciiKey(char ch, bool shiftPressed) {
        CoreResult res;
        if (!ctx_) return res;

        // Smart buffer tracking (=math, !snippet, @date, :emoji)
        if (rawBuffer_.empty() && isSmartTrigger(ch)) {
            rawBuffer_.push_back(ch);
            updateSmartMode(res);
            res.handled = true;
            return res;
        }

        if (isSmartMode()) {
            rawBuffer_.push_back(ch);
            updateSmartMode(res);
            res.handled = true;
            return res;
        }

        uint16_t vc = asciiToRitiKey(ch);
        if (vc == RITI_VC_UNKNOWN) {
            return res;
        }

        rawBuffer_.push_back(ch);
        uint8_t mod = shiftPressed ? MODIFIER_SHIFT : 0;
        Suggestion *sugg = riti_get_suggestion_for_key(ctx_, vc, mod);
        if (!sugg || riti_suggestion_is_empty(sugg)) {
            if (sugg) riti_suggestion_free(sugg);
            rawBuffer_.pop_back();
            return res;
        }

        res.handled = true;
        populateFromSuggestion(sugg, res);
        if (sugg) riti_suggestion_free(sugg);
        ritiCands_ = res.candidates;
        applyPersonalRanking(res);
        applyContextRanking(res);

        // Merge non-exclusive SmartFeatures (e.g. 500tk -> ৳৫০০, 1la -> ১লা, typo fixes)
        auto smart = fcitx::SmartFeatures::processInput(rawBuffer_);
        if (!smart.empty()) {
            std::vector<std::string> merged;
            for (const auto &sc : smart) {
                if (!sc.commitText.empty()) {
                    merged.push_back(sc.commitText);
                }
            }
            for (const auto &c : res.candidates) {
                if (std::find(merged.begin(), merged.end(), c) == merged.end()) {
                    merged.push_back(c);
                }
            }
            if (!merged.empty()) {
                res.candidates = std::move(merged);
                res.preedit = res.candidates[0];
                res.selectedIndex = 0;
            }
        }

        return res;
    }

    CoreResult handleBackspace() {
        CoreResult res;
        if (!hasActiveSession()) return res;

        if (!rawBuffer_.empty()) {
            const bool wasSmart = !smartCands_.empty() || isSmartTrigger(rawBuffer_[0]);
            rawBuffer_.pop_back();
            if (isSmartMode()) {
                updateSmartMode(res);
                res.handled = true;
                return res;
            }
            if (rawBuffer_.empty()) {
                /* 1.5.1: "!" + Backspace left the snippet list behind, and
                   the next ordinary word was then committed as a snippet. */
                smartCands_.clear();
                ritiCands_.clear();
                if (ctx_) riti_context_finish_input_session(ctx_);
                res.handled = true;
                return res;
            }
            if (wasSmart) smartCands_.clear();
        }

        if (ctx_) {
            Suggestion *sugg = riti_context_backspace_event(ctx_);
            res.handled = true;
            populateFromSuggestion(sugg, res);
            if (sugg) riti_suggestion_free(sugg);
            ritiCands_ = res.candidates;
            applyPersonalRanking(res);
        }
        return res;
    }

    std::string commitCandidate(size_t index, const std::string &currentText) {
        std::string committed = currentText;
        /* A smart input with nothing to offer ("=", "@x"): plain text,
           never learned as a word. */
        if (smartCands_.empty() && isSmartMode()) {
            reset();
            return committed;
        }
        if (!smartCands_.empty()) {
            const bool picked = index < smartCands_.size();
            if (picked) {
                committed = smartCands_[index].commitText;
            }
            reset();
            /* The raw trigger itself ("!", ":") is plain punctuation. */
            if (!picked) return committed;
            if (!lastCommittedWord_.empty() && MatraKi::UserDictionary::instance().learningEnabled()) {
                MatraKi::BuiltinAI::instance().learnTransition(lastCommittedWord_, committed);
            }
            prev2Word_ = lastCommittedWord_;
            lastCommittedWord_ = committed;
            return committed;
        }

        if (ctx_ && riti_context_ongoing_input_session(ctx_)) {
            /* 1.5.1: the front-end list can hold extra candidates in front
               of riti's own (500tk -> ৳৫০০, English words, ordinals), so its
               index is not riti's. Tell riti the index of the chosen text in
               its own list; a candidate riti never offered just ends the
               session. (Index past riti's list used to abort the app.) */
            const int ritiIdx = ritiIndexOf(committed, index);
            if (ritiIdx >= 0) riti_context_candidate_committed(ctx_, static_cast<uintptr_t>(ritiIdx));
            else riti_context_finish_input_session(ctx_);
        }
        rawBuffer_.clear();
        ritiCands_.clear();
        /* Personal word list (local only, can be switched off). */
        MatraKi::UserDictionary::instance().learn(committed);
        if (!lastCommittedWord_.empty() && MatraKi::UserDictionary::instance().learningEnabled()) {
            MatraKi::BuiltinAI::instance().learnTransition(lastCommittedWord_, committed);
        }
        prev2Word_ = lastCommittedWord_;
        lastCommittedWord_ = committed;
        return committed;
    }

    const std::string &lastCommittedWord() const { return lastCommittedWord_; }

    /* A next-word suggestion was inserted (Windows: Tab): it is now the
       previous word for the next prediction and is learned like a commit. */
    void notePredictionUsed(const std::string &word) {
        if (word.empty()) return;
        MatraKi::UserDictionary::instance().learn(word);
        if (!lastCommittedWord_.empty() && MatraKi::UserDictionary::instance().learningEnabled()) {
            MatraKi::BuiltinAI::instance().learnTransition(lastCommittedWord_, word);
        }
        prev2Word_ = lastCommittedWord_;
        lastCommittedWord_ = word;
    }

    std::vector<std::string> getNextWordPredictions() const {
        auto preds = MatraKi::BuiltinAI::instance().predictNext(prev2Word_, lastCommittedWord_);
        if (!preds.empty()) return preds;
        return fcitx::LanguageEngine::getNextWordPredictions(lastCommittedWord_);
    }

    /* Index of @text in riti's own candidate list; @hint is tried first.
       -1 when riti did not offer it. Public for the unit tests. */
    int ritiIndexOf(const std::string &text, size_t hint) const {
        if (hint < ritiCands_.size() && ritiCands_[hint] == text) return static_cast<int>(hint);
        for (size_t i = 0; i < ritiCands_.size(); ++i) {
            if (ritiCands_[i] == text) return static_cast<int>(i);
        }
        return -1;
    }
    void setRitiCandidatesForTest(const std::vector<std::string> &c) { ritiCands_ = c; }

private:
    /* 1.4.0 smarter suggestions: when riti has no remembered choice for
       this input (it picked the first candidate), prefer the candidate the
       user has typed most often. Only the selection moves; the list order
       and riti's indices stay the same, so committing stays consistent. */
    void applyPersonalRanking(CoreResult &res) {
        if (res.candidates.size() < 2 || res.selectedIndex != 0) return;
        const int idx = MatraKi::UserDictionary::instance().preferredIndex(res.candidates);
        if (idx > 0 && idx < static_cast<int>(res.candidates.size())) {
            res.selectedIndex = idx;
            res.preedit = res.candidates[static_cast<size_t>(idx)];
        }
    }

    /* 1.5.0: when neither riti nor the personal list moved the selection,
       let real Bangla usage after the previous word pick between the
       candidates (e.g. "ami valo" -> ভালো, not the rarer spelling). */
    void applyContextRanking(CoreResult &res) {
        if (res.candidates.size() < 2 || res.selectedIndex != 0) return;
        const int idx = MatraKi::BuiltinAI::instance().contextPreferredIndex(res.candidates, lastCommittedWord_);
        if (idx > 0 && idx < static_cast<int>(res.candidates.size())) {
            res.selectedIndex = idx;
            res.preedit = res.candidates[static_cast<size_t>(idx)];
        }
    }

    void updateSmartMode(CoreResult &res) {
        smartCands_ = fcitx::SmartFeatures::processInput(rawBuffer_);
        res.preedit = rawBuffer_;
        for (const auto &c : smartCands_) {
            res.candidates.push_back(c.display);
        }
        if (!smartCands_.empty()) {
            res.preedit = smartCands_[0].commitText;
        }
    }

    void populateFromSuggestion(const Suggestion *sugg, CoreResult &res) {
        if (!sugg || riti_suggestion_is_empty(sugg)) {
            return;
        }
        if (riti_suggestion_is_lonely(sugg)) {
            char *txt = riti_suggestion_get_lonely_suggestion(sugg);
            if (txt) {
                res.preedit = txt;
                res.candidates.push_back(txt);
                riti_string_free(txt);
            }
            return;
        }

        uintptr_t len = riti_suggestion_get_length(sugg);
        char *const *arr = riti_suggestion_get_suggestions(sugg);
        uintptr_t prevSel = riti_suggestion_previously_selected_index(sugg);
        res.selectedIndex = (prevSel < len) ? static_cast<int>(prevSel) : 0;

        for (uintptr_t i = 0; i < len; ++i) {
            if (arr[i]) {
                res.candidates.emplace_back(arr[i]);
                riti_string_free(arr[i]);
            }
        }
        if (!res.candidates.empty()) {
            res.preedit = res.candidates[res.selectedIndex];
        }
    }

    RitiContext *ctx_ = nullptr;
    std::string dataDir_;
    std::string layoutFile_;
    std::string rawBuffer_;
    std::string prev2Word_;
    std::string lastCommittedWord_;
    std::vector<fcitx::SmartCandidate> smartCands_;
    std::vector<std::string> ritiCands_;  // riti's own list, its indices
};

} // namespace MatraKi

#endif // MATRAKI_CORE_ENGINE_H
