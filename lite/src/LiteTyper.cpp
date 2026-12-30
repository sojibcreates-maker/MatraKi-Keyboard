/*
 *  MatraKi Keyboard Lite — word composition on top of the riti engine
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#include "LiteTyper.h"

#include "riti.h"
#include "RitiKeyMap.h"           // src/engine/common (shared with the full app)
#include "CandidateLogic.h"       // src/engine/windows (header only, no Windows API)

#include <QDir>
#include <QFileInfo>
#include <cstdlib>

#ifdef _WIN32
#include <windows.h>
#endif

/* riti reads its settings from the process environment (Rust std reads it
   with GetEnvironmentVariableW, so a Unicode folder name is fine when it is
   set with the W function; _putenv_s would go through the ANSI code page). */
static void LITE_SETENV(const char *key, const char *utf8) {
#ifdef _WIN32
    SetEnvironmentVariableW(reinterpret_cast<LPCWSTR>(QString::fromLatin1(key).utf16()),
                            reinterpret_cast<LPCWSTR>(QString::fromUtf8(utf8).utf16()));
#else
    setenv(key, utf8, 1);
#endif
}

namespace Lite {

Typer::Typer() = default;

Typer::~Typer() {
    if (ctx_) riti_context_free(ctx_);
    ctx_ = nullptr;
}

bool Typer::init(const QString &dataDir, const QString &layoutFile) {
    const QString dict = QDir(dataDir).filePath(QStringLiteral("dictionary.json"));
    const QString lay = QDir(dataDir).filePath(layoutFile);
    if (!QFileInfo::exists(dict) || !QFileInfo::exists(lay)) return false;
    dataDir_ = QDir::toNativeSeparators(dataDir).toUtf8().toStdString();
    layoutFile_ = QDir::toNativeSeparators(lay).toUtf8().toStdString();
    LITE_SETENV("RITI_DATABASE_DIR", dataDir_.c_str());
    LITE_SETENV("RITI_LAYOUT_FILE", layoutFile_.c_str());
    LITE_SETENV("RITI_PHONETIC_DATABASE_ON", "true");
    LITE_SETENV("RITI_PHONETIC_INCLUDE_ENGLISH", "true");
    LITE_SETENV("RITI_LAYOUT_FIXED_DATABASE_ON", "true");
    LITE_SETENV("RITI_LAYOUT_FIXED_VOWEL", "true");
    LITE_SETENV("RITI_LAYOUT_FIXED_CHANDRA", "true");
    LITE_SETENV("RITI_LAYOUT_FIXED_KAR", "true");
    LITE_SETENV("RITI_LAYOUT_FIXED_OLD_REPH", "false");
    LITE_SETENV("RITI_LAYOUT_FIXED_NUMBERPAD", "true");
    if (ctx_) riti_context_free(ctx_);
    ctx_ = riti_context_new();
    raw_.clear();
    typed_.clear();
    cands_.clear();
    selected_ = -1;
    return ctx_ != nullptr;
}

void Typer::setLayoutFile(const QString &layoutFile) {
    if (!ctx_) return;
    const QString lay = QDir(QString::fromUtf8(dataDir_.c_str())).filePath(layoutFile);
    const std::string path = QDir::toNativeSeparators(lay).toUtf8().toStdString();
    if (path == layoutFile_ || !QFileInfo::exists(lay)) return;
    if (composing()) commitSelected();
    layoutFile_ = path;
    LITE_SETENV("RITI_LAYOUT_FILE", layoutFile_.c_str());
    riti_context_update_engine(ctx_);
}

bool Typer::composing() const {
    return !typed_.isEmpty() || !raw_.empty() || (ctx_ && riti_context_ongoing_input_session(ctx_));
}

QStringList Typer::candidates() const {
    QStringList out;
    for (const auto &c : cands_) out << QString::fromUtf8(c.c_str());
    return out;
}

void Typer::notify() {
    if (changed_) changed_();
}

Typer::Res Typer::fromSuggestion(void *p) {
    Res r;
    auto *sugg = static_cast<Suggestion *>(p);
    if (!sugg || riti_suggestion_is_empty(sugg)) return r;
    r.handled = true;
    if (riti_suggestion_is_lonely(sugg)) {
        char *txt = riti_suggestion_get_lonely_suggestion(sugg);
        if (txt) {
            r.cands.emplace_back(txt);
            riti_string_free(txt);
        }
        return r;
    }
    const uintptr_t len = riti_suggestion_get_length(sugg);
    char *const *arr = riti_suggestion_get_suggestions(sugg);
    const uintptr_t prev = riti_suggestion_previously_selected_index(sugg);
    r.sel = prev < len ? static_cast<int>(prev) : 0;
    for (uintptr_t i = 0; i < len; ++i) {
        if (arr[i]) {
            r.cands.emplace_back(arr[i]);
            riti_string_free(arr[i]);
        }
    }
    return r;
}

/* Type @utf8 in place of what is in the app for this word, with the
   fewest keys (common prefix kept). Returns true when keys were sent. */
bool Typer::replaceTyped(const std::string &utf8) {
    const QString next = QString::fromUtf8(utf8.c_str());
    int common = 0;
    const int n = qMin(typed_.size(), next.size());
    while (common < n && typed_[common] == next[common]) ++common;
    const int back = typed_.size() - common;
    const QString add = next.mid(common);
    typed_ = next;
    if (back == 0 && add.isEmpty()) return false;
    if (sink_) sink_(back, add);
    return true;
}

void Typer::apply(const Res &r) {
    cands_ = r.cands;
    selected_ = MatraKi::CandidateKeys::initialSelection(raw_, r.sel, cands_.size());
    navigated_ = false;
    if (!ctx_ || (!riti_context_ongoing_input_session(ctx_) && raw_.empty())) {
        replaceTyped(std::string());
        forget();
        return;
    }
    if (selected_ >= 0 && static_cast<size_t>(selected_) < cands_.size()) replaceTyped(cands_[static_cast<size_t>(selected_)]);
    notify();
}

bool Typer::commit(int index) {
    std::string chosen;
    if (index >= 0 && static_cast<size_t>(index) < cands_.size()) chosen = cands_[static_cast<size_t>(index)];
    else chosen = typed_.toUtf8().toStdString();
    if (ctx_ && riti_context_ongoing_input_session(ctx_)) {
        if (index >= 0 && static_cast<size_t>(index) < cands_.size())
            riti_context_candidate_committed(ctx_, static_cast<uintptr_t>(index));
        else
            riti_context_finish_input_session(ctx_);
    }
    const bool sent = replaceTyped(chosen);
    raw_.clear();
    typed_.clear();
    cands_.clear();
    selected_ = -1;
    navigated_ = false;
    notify();
    return sent;
}

void Typer::forget() {
    if (ctx_) riti_context_finish_input_session(ctx_);
    raw_.clear();
    typed_.clear();
    cands_.clear();
    selected_ = -1;
    navigated_ = false;
    notify();
}

void Typer::commitSelected() {
    if (composing()) commit(selected_);
}

void Typer::pick(int index) {
    if (!composing() || index < 0 || static_cast<size_t>(index) >= cands_.size()) return;
    commit(index);
}

bool Typer::key(const KeyEvent &e) {
    if (!ctx_) return false;
    const bool active = composing();
    const size_t count = cands_.size();
    const bool listShown = popup_ && count > 0;

    if (active) {
        switch (e.key) {
            case Key::Backspace: {
                if (!raw_.empty()) raw_.pop_back();
                Suggestion *s = riti_context_backspace_event(ctx_);
                Res r = fromSuggestion(s);
                if (s) riti_suggestion_free(s);
                if (!r.handled || r.cands.empty()) {
                    /* Last letter gone: delete it from the app as well. */
                    replaceTyped(std::string());
                    forget();
                    return true;
                }
                apply(r);
                return true;
            }
            case Key::Space: {
                const bool sent = commit(selected_);
                if (sent && sink_) sink_(0, QStringLiteral(" "));
                return sent;  // nothing sent: the app types its own space
            }
            case Key::Enter: {
                const bool keep = navigated_;
                const bool sent = commit(selected_);
                if (keep) return true;  // Enter only chose the word
                if (sent && sink_) {
                    sink_(0, QStringLiteral("\n"));
                    return true;
                }
                return false;
            }
            case Key::Tab:
                commit(selected_);
                return true;
            case Key::Escape:
                replaceTyped(std::string());
                forget();
                return true;
            case Key::Up:
            case Key::Down:
                if (listShown) {
                    selected_ = MatraKi::CandidateKeys::moveSelection(selected_, e.key == Key::Down ? 1 : -1, count);
                    navigated_ = true;
                    if (selected_ >= 0) replaceTyped(cands_[static_cast<size_t>(selected_)]);
                    notify();
                    return true;
                }
                forget();
                return false;
            case Key::Digit:
                if (listShown && e.digit >= 1 && static_cast<size_t>(e.digit) <= count && !e.shift &&
                    MatraKi::CandidateKeys::digitSelects(raw_, count)) {
                    commit(e.digit - 1);
                    return true;
                }
                break;  // typed as a character below
            case Key::Break:
            case Key::Other:
                forget();
                return false;
            case Key::Char:
                break;
        }
    } else if (e.key != Key::Char && e.key != Key::Digit) {
        return false;
    }

    if (e.ch < 0x21 || e.ch > 0x7E) {
        if (composing()) forget();
        return false;
    }
    const uint16_t vc = MatraKi::asciiToRitiKey(e.ch);
    if (vc == MatraKi::RITI_VC_UNKNOWN) {
        if (composing()) forget();
        return false;
    }
    raw_.push_back(e.ch);
    Suggestion *s = riti_get_suggestion_for_key(ctx_, vc, e.shift ? MODIFIER_SHIFT : 0);
    Res r = fromSuggestion(s);
    if (s) riti_suggestion_free(s);
    if (!r.handled) {
        raw_.pop_back();
        /* A key the engine does not take ends the word where it is. */
        if (composing()) forget();
        return false;
    }
    apply(r);
    return true;
}

}  // namespace Lite
