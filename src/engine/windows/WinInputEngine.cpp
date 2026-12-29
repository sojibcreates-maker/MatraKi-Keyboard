/*
 *  MatraKi Keyboard — Windows System-Wide Input Method Engine
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifdef _WIN32

#include "WinInputEngine.h"
#include "../common/MatraKiCoreEngine.h"
#include "CandidateLogic.h"
#include "CandidatePopup.h"
#include "WinIntegration.h"
#include "BanglaSpellHighlighter.h"
#include "FeatureSettings.h"
#include "OnlineSuggest.h"
#include "SpellSuggest.h"
#include "../common/RecentSentences.h"

#include <QApplication>
#include <QGuiApplication>
#include <QPointer>
#include <QScreen>
#include <QTimer>

#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <bitset>
#include <algorithm>
#include <cstring>
#include <vector>

namespace {

constexpr ULONG_PTR kMarker = 0x4D4B5654;  // 'MKVT', same as WinIntegration

void sendBackspaces(size_t count) {
    if (count == 0) return;
    std::vector<INPUT> inputs;
    inputs.reserve(count * 2);
    for (size_t i = 0; i < count; ++i) {
        INPUT down{};
        down.type = INPUT_KEYBOARD;
        down.ki.wVk = VK_BACK;
        down.ki.dwExtraInfo = kMarker;
        INPUT up = down;
        up.ki.dwFlags = KEYEVENTF_KEYUP;
        inputs.push_back(down);
        inputs.push_back(up);
    }
    SendInput(static_cast<UINT>(inputs.size()), inputs.data(), sizeof(INPUT));
}

void sendUnicodeUtf16(const std::wstring &text) {
    if (text.empty()) return;
    std::vector<INPUT> inputs;
    inputs.reserve(text.size() * 2);
    for (wchar_t ch : text) {
        if (ch == L'\r') continue;
        if (ch == L'\n') {
            /* Multi-line snippets: a real Enter (WM_CHAR 0x0A is ignored by
               most edit controls). */
            INPUT down{};
            down.type = INPUT_KEYBOARD;
            down.ki.wVk = VK_RETURN;
            down.ki.dwExtraInfo = kMarker;
            INPUT up = down;
            up.ki.dwFlags = KEYEVENTF_KEYUP;
            inputs.push_back(down);
            inputs.push_back(up);
            continue;
        }
        INPUT down{};
        down.type = INPUT_KEYBOARD;
        down.ki.wScan = static_cast<WORD>(ch);
        down.ki.dwFlags = KEYEVENTF_UNICODE;
        down.ki.dwExtraInfo = kMarker;
        INPUT up = down;
        up.ki.dwFlags = KEYEVENTF_UNICODE | KEYEVENTF_KEYUP;
        inputs.push_back(down);
        inputs.push_back(up);
    }
    SendInput(static_cast<UINT>(inputs.size()), inputs.data(), sizeof(INPUT));
}

/* A modifier as seen by the hook's own event stream, with the time of
   its last change. GetAsyncKeyState can lag inside a low-level hook, but a
   tracked "down" whose key-up was never seen (lost while the hook was
   being re-installed, a secure desktop, Remote Desktop) must not stay
   down for ever: 1.5.0 then ignored every key as "Ctrl+key", so Bangla
   typing and number-key selection stopped working until the next press. */
struct TrackedMod {
    bool down = false;
    DWORD at = 0;
    void set(bool d) { down = d; at = GetTickCount(); }
    bool effective(int vk) const {
        if (GetAsyncKeyState(vk) & 0x8000) return true;
        return down && (GetTickCount() - at) < 1500;
    }
};

}  // namespace

struct WinInputEngine::Impl {
    HHOOK hook = nullptr;
    HHOOK mouseHook = nullptr;
    MatraKi::CoreEngine core;
    QPointer<CandidatePopup> popup;
    MatraKi::CoreEngine *converter = nullptr;  // Banglish -> Bangla tool
    std::string dataDir;
    std::string layoutFile;
    /* What MatraKi has typed into the app for the current word. */
    std::wstring activePreedit;
    /* Candidates as shown (smart ones carry a "(!salam)" display text). */
    std::vector<std::string> candidates;
    int selectedIndex = -1;
    bool smart = false;      // math / snippet / date / emoji input
    bool navigated = false;  // the user moved the highlight (arrows)
    HWND compWnd = nullptr;  // foreground window the word is typed in
    TrackedMod ctrl, shift, alt, win;
    bool capsOn = false;
    bool capsHeld = false;
    std::bitset<256> swallowUp;  // key-ups to swallow (their downs were)
    bool predicting = false;
    bool vertical = true;
    bool refreshQueued = false;
    WinInputEngine *owner = nullptr;
    /* 1.6.0 */
    QPointer<QWidget> overlay;      // on-screen keyboard
    bool forceShift = false;        // on-screen keyboard Shift
    size_t baseCount = 0;           // candidates from the engine; the rest are added
    std::vector<int> marks;         // CandidatePopup::Mark per candidate
    std::string googleFor;          // raw word the Google list belongs to
    std::vector<std::string> googleList;
    std::string aiFor;              // sentence the Gemini list belongs to
    std::vector<std::string> aiList;
    std::string sentence;           // the sentence typed so far (UTF-8)
    std::string sentenceDone;       // completion offered for this prefix
    bool password = false;          // focused field is a password field
    HWND passwordFor = nullptr;     // window the flag was read for
    QTimer *aiTimer = nullptr;

    bool composing() const { return core.hasActiveSession() || !activePreedit.empty(); }

    /* Forget the word: the text already typed stays in the app as it is,
       nothing is sent. For anything that may have moved the caret or the
       focus (a click, another window, Ctrl+key, Home/End …): backspaces
       sent after that would delete the wrong text. */
    void forget() {
        sentence.clear();
        core.reset();
        activePreedit.clear();
        candidates.clear();
        selectedIndex = -1;
        smart = false;
        navigated = false;
        predicting = false;
        compWnd = nullptr;
        schedulePopup();
    }

    /* Show / refresh / hide the window on the next event-loop turn, never
       inside the keyboard hook: reading the caret can ask the target app
       through accessibility (Chrome, Word), which may take long enough for
       Windows to drop a slow low-level hook. */
    void schedulePopup() {
        if (refreshQueued || !owner) return;
        refreshQueued = true;
        QMetaObject::invokeMethod(owner, [this]() { flushPopup(); }, Qt::QueuedConnection);
    }

    void flushPopup() {
        refreshQueued = false;
        if (!popup) return;
        const bool show = predicting ? !candidates.empty() : composing() && (!candidates.empty() || smart);
        if (!show) {
            popup->hide();
            return;
        }
        if (composing()) isPasswordField();
        augment();
        QStringList q;
        for (const auto &c : candidates) q << QString::fromUtf8(c.c_str());
        QString header;
        if (predicting) header = QStringLiteral("পরের শব্দ · Tab / ক্লিক");
        else if (smart && !candidates.empty())
            header = QString::fromStdWString(activePreedit) + QStringLiteral("   ·  নম্বর / ক্লিক / ↑↓ Enter");
        else header = QString::fromStdWString(activePreedit);
        popup->setVertical(vertical);
        popup->setContent(header, q, selectedIndex);
        popup->setMarks(QVector<int>(marks.begin(), marks.end()));
        QRect caret;
        if (WinIntegration::caretRect(&caret)) popup->placeNear(caret);
        else if (!popup->isVisible()) popup->placeFallback();
        if (!popup->isVisible()) popup->show();
    }

    /* Type @newUtf8 in place of what was typed for this word, with the
       fewest backspaces (common prefix kept). */
    /* Returns true when keys were sent. */
    bool replacePreedit(const std::string &newUtf8) {
        const std::wstring wNew = QString::fromUtf8(newUtf8.c_str()).toStdWString();
        size_t common = 0;
        const size_t minLen = qMin(activePreedit.size(), wNew.size());
        while (common < minLen && activePreedit[common] == wNew[common]) ++common;
        const bool sent = common < activePreedit.size() || common < wNew.size();
        sendBackspaces(activePreedit.size() - common);
        if (common < wNew.size()) sendUnicodeUtf16(wNew.substr(common));
        activePreedit = wNew;
        return sent;
    }

    /* Inline text for the current state: what was typed for smart input
       ("!sal" — the snippet is only inserted once chosen), the highlighted
       candidate for words. */
    std::string inlineText(const MatraKi::CoreResult &res) const {
        if (smart) return core.rawInput();
        if (selectedIndex >= 0 && static_cast<size_t>(selectedIndex) < candidates.size())
            return candidates[static_cast<size_t>(selectedIndex)];
        return res.preedit;
    }

    void applyResult(const MatraKi::CoreResult &res) {
        smart = core.isSmartMode();
        candidates = res.candidates;
        baseCount = candidates.size();
        selectedIndex = MatraKi::CandidateKeys::initialSelection(core.rawInput(), res.selectedIndex, candidates.size());
        navigated = false;
        if (!core.hasActiveSession()) {
            replacePreedit("");
            forget();
            return;
        }
        replacePreedit(inlineText(res));
        schedulePopup();
    }

    /* Commit candidate @index (-1: what was typed, e.g. a lone "!").
       Returns true when keys had to be sent (the committed text differs
       from what is in the app, e.g. "!sal" -> the snippet). */
    bool commitActive(int index) {
        const size_t idx = index >= 0 ? static_cast<size_t>(index) : static_cast<size_t>(-1);
        std::string chosen;
        if (idx < candidates.size()) chosen = candidates[idx];
        else chosen = smart ? core.rawInput() : QString::fromStdWString(activePreedit).toUtf8().toStdString();
        const std::string finalStr = core.commitCandidate(idx, chosen);
        const bool sent = replacePreedit(finalStr);
        noteSentence(finalStr);
        activePreedit.clear();
        candidates.clear();
        selectedIndex = -1;
        smart = false;
        navigated = false;
        compWnd = nullptr;
        schedulePopup();
        return sent;
    }

    void moveSelection(int delta) {
        selectedIndex = MatraKi::CandidateKeys::moveSelection(selectedIndex, delta, candidates.size());
        navigated = true;
        if (!smart && selectedIndex >= 0) replacePreedit(candidates[static_cast<size_t>(selectedIndex)]);
        schedulePopup();
    }

    void showPredictions() {
        const std::vector<std::string> next = core.getNextWordPredictions();
        candidates.clear();
        for (const auto &w : next) {
            if (w.empty()) continue;
            /* Only Bangla words (the shared model also holds English). */
            if (static_cast<unsigned char>(w[0]) < 0x80) continue;
            candidates.push_back(w);
            if (candidates.size() >= 5) break;
        }
        /* 1.6.0: the rest of a sentence typed before, first. */
        sentenceDone.clear();
        if (!password && MatraKi::RecentSentences::instance().enabled()) {
            const auto full = MatraKi::RecentSentences::instance().complete(sentence, 1);
            if (!full.empty()) {
                const std::string rest = MatraKi::RecentSentences::remainder(full.front(), sentence);
                if (!rest.empty()) {
                    sentenceDone = rest;
                    candidates.insert(candidates.begin(), rest);
                }
            }
        }
        baseCount = candidates.size();
        selectedIndex = candidates.empty() ? -1 : 0;
        predicting = !candidates.empty() || OnlineSettings::geminiEnabled();
        compWnd = predicting ? GetForegroundWindow() : nullptr;
        requestAi();
        schedulePopup();
    }

    /* ---- 1.6.0 helpers ---------------------------------------------- */

    bool isPasswordField() {
        HWND fg = GetForegroundWindow();
        if (fg != passwordFor) {
            passwordFor = fg;
            password = WinIntegration::focusIsPassword();
        }
        return password;
    }

    static bool endsSentence(const std::string &s) {
        static const char *ends[] = {"\xE0\xA5\xA4", "?", "!", "."};  // । ? ! .
        for (const char *e : ends) {
            const size_t n = std::strlen(e);
            if (s.size() >= n && s.compare(s.size() - n, n, e) == 0) return true;
        }
        return false;
    }

    void noteSentence(const std::string &word) {
        if (word.empty() || password) return;
        if (!sentence.empty()) sentence.push_back(' ');
        sentence += word;
        if (sentence.size() > 600) sentence.clear();
        if (endsSentence(word)) finishSentence();
    }

    void finishSentence() {
        if (!sentence.empty() && !password && owner) {
            /* Saved on the next turn: never write a file inside the hook. */
            const std::string s = sentence;
            QMetaObject::invokeMethod(owner, [s]() { MatraKi::RecentSentences::instance().add(s); }, Qt::QueuedConnection);
        }
        sentence.clear();
        aiList.clear();
        aiFor.clear();
    }

    /* Engine candidates + spelling marks / corrections + Google (typing) or
       recent sentence + Gemini (next words). Idempotent: called before
       every repaint; the added part is rebuilt from the stored lists. */
    void augment() {
        if (candidates.size() > baseCount) candidates.resize(baseCount);
        marks.assign(candidates.size(), 0);
        if (predicting) {
            if (!sentenceDone.empty() && !candidates.empty() && candidates.front() == sentenceDone) marks[0] = 5;  // Sentence
            if (aiFor == sentence && !aiList.empty()) {
                for (const auto &w : aiList) {
                    if (candidates.size() >= 8) break;
                    if (std::find(candidates.begin(), candidates.end(), w) != candidates.end()) continue;
                    candidates.push_back(w);
                    marks.push_back(4);  // AI
                }
            }
            if (selectedIndex < 0 && !candidates.empty()) selectedIndex = 0;
            return;
        }
        if (smart || !composing()) return;
        /* spelling */
        if (FeatureSettings::spellInPopup() && BanglaSpellHighlighter::isLoaded()) {
            std::string corrFor;
            for (size_t i = 0; i < baseCount; ++i) {
                const QString w = QString::fromUtf8(candidates[i].c_str());
                if (!SpellSuggest::isCheckable(w)) continue;
                if (!BanglaSpellHighlighter::isKnown(w)) {
                    marks[i] = 1;  // Misspelled
                    if (static_cast<int>(i) == qMax(0, selectedIndex)) corrFor = candidates[i];
                }
            }
            if (!corrFor.empty()) {
                const QStringList fixes = SpellSuggest::corrections(
                    QString::fromUtf8(corrFor.c_str()), [](const QString &w) { return BanglaSpellHighlighter::isKnown(w); }, 2);
                for (const QString &f : fixes) {
                    const std::string s = f.toUtf8().toStdString();
                    if (std::find(candidates.begin(), candidates.end(), s) != candidates.end()) continue;
                    candidates.push_back(s);
                    marks.push_back(2);  // Correction
                }
            }
        }
        /* Google (opt-in, never for a password field) */
        const std::string raw = core.rawInput();
        if (OnlineSettings::googleEnabled() && !isPasswordField()) {
            if (googleFor == raw) {
                for (const auto &w : googleList) {
                    if (candidates.size() >= 9) break;
                    if (std::find(candidates.begin(), candidates.end(), w) != candidates.end()) continue;
                    candidates.push_back(w);
                    marks.push_back(3);  // Google
                }
            } else {
                requestGoogle(raw);
            }
        }
        if (selectedIndex >= static_cast<int>(candidates.size())) selectedIndex = static_cast<int>(candidates.size()) - 1;
    }

    void requestGoogle(const std::string &raw) {
        if (!owner) return;
        const QString word = QString::fromStdString(raw);
        if (!OnlineParse::isSendableWord(word)) return;
        QPointer<WinInputEngine> self(owner);
        OnlineSuggest::instance().google(word, [this, self, raw](const QStringList &list) {
            if (!self || core.rawInput() != raw || !composing()) return;
            googleFor = raw;
            googleList.clear();
            for (const QString &s : list) googleList.push_back(s.toUtf8().toStdString());
            schedulePopup();
        });
    }

    void requestAi() {
        if (!owner || !OnlineSettings::geminiEnabled() || password) return;
        if (MatraKi::RecentSentences::wordCount(sentence) < 2) return;
        if (!aiTimer) {
            aiTimer = new QTimer(owner);
            aiTimer->setSingleShot(true);
            aiTimer->setInterval(450);
            QObject::connect(aiTimer, &QTimer::timeout, owner, [this]() {
                if (!predicting || isPasswordField()) return;
                const std::string s = sentence;
                QPointer<WinInputEngine> self(owner);
                OnlineSuggest::instance().geminiNext(QString::fromUtf8(s.c_str()), [this, self, s](const QStringList &list) {
                    if (!self || !predicting || sentence != s) return;
                    aiFor = s;
                    aiList.clear();
                    for (const QString &w : list) aiList.push_back(w.toUtf8().toStdString());
                    schedulePopup();
                });
            });
        }
        aiTimer->start();
    }

    void insertPrediction(int index) {
        if (index < 0 || static_cast<size_t>(index) >= candidates.size()) return;
        const std::string w = candidates[static_cast<size_t>(index)];
        const int mark = static_cast<size_t>(index) < marks.size() ? marks[static_cast<size_t>(index)] : 0;
        predicting = false;
        candidates.clear();
        marks.clear();
        baseCount = 0;
        selectedIndex = -1;
        compWnd = nullptr;
        const bool phrase = mark == 5 || w.find(' ') != std::string::npos;
        /* A finished sentence gets no trailing space after its full stop. */
        const bool endsSent = endsSentence(w);
        sendUnicodeUtf16(QString::fromUtf8(w.c_str()).append(endsSent ? QString() : QStringLiteral(" ")).toStdWString());
        if (!phrase) core.notePredictionUsed(w);
        noteSentence(w);
        schedulePopup();
    }

    bool overOverlay(long x, long y) const {
        if (!overlay || !overlay->isVisible()) return false;
        RECT r;
        if (!GetWindowRect(reinterpret_cast<HWND>(overlay->winId()), &r)) return false;
        return x >= r.left && x < r.right && y >= r.top && y < r.bottom;
    }

    /* Physical screen point over the suggestion window? */
    bool overPopup(long x, long y) const {
        if (!popup || !popup->isVisible()) return false;
        RECT r;
        if (!GetWindowRect(reinterpret_cast<HWND>(popup->winId()), &r)) return false;
        return x >= r.left && x < r.right && y >= r.top && y < r.bottom;
    }
};

static WinInputEngine *gWinEngine = nullptr;

QString WinInputEngine::phoneticWord(const QString &ascii) {
    if (!d || ascii.isEmpty() || d->dataDir.empty()) return QString();
    if (!d->converter) {
        /* Always the Avro phonetic layout, whatever layout the user types
           with; RITI_LAYOUT_FILE is put back for the main engine. */
        const std::string phonetic = d->dataDir + "/avrophonetic.json";
        d->converter = new MatraKi::CoreEngine();
        d->converter->init(d->dataDir, phonetic);
        MATRAKI_SETENV("RITI_LAYOUT_FILE", d->layoutFile.c_str());
    }
    MatraKi::CoreEngine &c = *d->converter;
    c.reset();
    std::string best;
    for (const QChar ch : ascii) {
        const ushort u = ch.unicode();
        if (u < 0x21 || u > 0x7E) continue;
        auto r = c.handleAsciiKey(static_cast<char>(u), ch.isUpper());
        if (r.handled && !r.preedit.empty()) best = r.preedit;
    }
    c.reset();
    return QString::fromUtf8(best.c_str());
}

void WinInputEngine::endComposition() {
    if (!d) return;
    d->forget();
}

static LRESULT CALLBACK lowLevelKeyboardProc(int nCode, WPARAM wParam, LPARAM lParam) {
    if (nCode == HC_ACTION && gWinEngine) {
        auto *kb = reinterpret_cast<KBDLLHOOKSTRUCT *>(lParam);
        const bool keyDown = (wParam == WM_KEYDOWN || wParam == WM_SYSKEYDOWN);
        /* Injected keys (our own phonetic output, and voice typing's Unicode
           text marked with 'MKVT' in dwExtraInfo) are never re-processed. */
        const bool injected = (kb->flags & LLKHF_INJECTED) != 0 || kb->dwExtraInfo == kMarker;
        if (gWinEngine->processHookKey(kb->vkCode, kb->scanCode, keyDown, injected)) {
            return 1;
        }
    }
    return CallNextHookEx(nullptr, nCode, wParam, lParam);
}

static LRESULT CALLBACK lowLevelMouseProc(int nCode, WPARAM wParam, LPARAM lParam) {
    if (nCode == HC_ACTION && gWinEngine &&
        (wParam == WM_LBUTTONDOWN || wParam == WM_RBUTTONDOWN || wParam == WM_MBUTTONDOWN || wParam == WM_XBUTTONDOWN)) {
        const auto *ms = reinterpret_cast<const MSLLHOOKSTRUCT *>(lParam);
        if (!(ms->flags & LLMHF_INJECTED)) gWinEngine->processHookMouseDown(ms->pt.x, ms->pt.y);
    }
    return CallNextHookEx(nullptr, nCode, wParam, lParam);
}

void WinInputEngine::processHookMouseDown(long x, long y) {
    if (!d) return;
    if (!d->composing() && !d->predicting) return;
    /* A click on a suggestion is handled by the window itself; a click on
       the on-screen keyboard types into the same word. */
    if (d->overPopup(x, y) || d->overOverlay(x, y)) return;
    /* Anywhere else the caret may move: the word stays as typed. Done on
       the next turn so the hook returns at once. */
    QMetaObject::invokeMethod(this, [this]() { endComposition(); }, Qt::QueuedConnection);
}

void WinInputEngine::onCandidateClicked(int index) {
    if (!d) return;
    if (d->predicting) {
        d->insertPrediction(index);
        return;
    }
    if (!d->composing() || index < 0 || static_cast<size_t>(index) >= d->candidates.size()) return;
    /* The suggestion window never took focus, so the keys go to the app
       the word is being typed in. */
    if (d->compWnd && GetForegroundWindow() != d->compWnd) {
        d->forget();
        return;
    }
    d->commitActive(index);
}

bool WinInputEngine::processHookKey(unsigned int vkCode, unsigned int scanCode, bool keyDown, bool injected) {
    if (!d) return false;

    /* Modifier state from the hook's own event stream (see TrackedMod).
       Injected modifier events count too. */
    switch (vkCode) {
        case VK_LCONTROL: case VK_RCONTROL: case VK_CONTROL: d->ctrl.set(keyDown); break;
        case VK_LSHIFT: case VK_RSHIFT: case VK_SHIFT: d->shift.set(keyDown); break;
        case VK_LMENU: case VK_RMENU: case VK_MENU: d->alt.set(keyDown); break;
        case VK_LWIN: case VK_RWIN: d->win.set(keyDown); break;
        default: break;
    }
    if (vkCode == VK_CAPITAL && !injected) {
        if (keyDown && !d->capsHeld) d->capsOn = !d->capsOn;
        d->capsHeld = keyDown;
    }

    /* 1.6.0: light the key on the on-screen keyboard (next turn). */
    if (keyEcho_ && !injected) {
        QMetaObject::invokeMethod(this, [this, vkCode, keyDown]() { emit physicalKey(vkCode, keyDown); },
                                  Qt::QueuedConnection);
    }

    /* The key-up of a swallowed key is swallowed too, so the app never
       sees a lone release (some web forms act on the Enter key-up). */
    if (!keyDown) {
        if (vkCode < 256 && d->swallowUp.test(vkCode)) {
            d->swallowUp.reset(vkCode);
            return true;
        }
        return false;
    }
    if (injected) return false;
    /* 1.6.0 pause: MatraKi steps aside completely. */
    if (paused_) return false;

    auto swallow = [this, vkCode]() {
        if (vkCode < 256) d->swallowUp.set(vkCode);
        return true;
    };

    const bool ctrlDown = d->ctrl.effective(VK_CONTROL);
    const bool altDown = d->alt.effective(VK_MENU);
    const bool shiftDown = d->shift.effective(VK_SHIFT) || d->forceShift;
    const bool winDown = d->win.effective(VK_LWIN) || d->win.effective(VK_RWIN);

    /* Global Bangla/English switch (Ctrl+Space by default, F12 optional).
       Taken here, before Windows' own IME hotkey and before any app sees
       it, and swallowed (key-down and key-up). Ctrl+Shift+Space stays the
       voice typing hotkey. */
    for (const ToggleKey &t : toggleKeys_) {
        if (vkCode != t.vk) continue;
        const bool wantCtrl = (t.mods & 0x0002) != 0, wantAlt = (t.mods & 0x0001) != 0,
                   wantShift = (t.mods & 0x0004) != 0;
        if (ctrlDown == wantCtrl && altDown == wantAlt && shiftDown == wantShift && !winDown) {
            /* Leave the hook at once; the switch (popup, toolbar, tray,
               settings write) runs on the next event-loop turn. */
            QMetaObject::invokeMethod(this, [this]() { setBanglaMode(!isBanglaMode()); }, Qt::QueuedConnection);
            return swallow();
        }
    }

    /* Modifier keys on their own never disturb the word being typed. */
    switch (vkCode) {
        case VK_LCONTROL: case VK_RCONTROL: case VK_CONTROL:
        case VK_LSHIFT: case VK_RSHIFT: case VK_SHIFT:
        case VK_LMENU: case VK_RMENU: case VK_MENU:
        case VK_LWIN: case VK_RWIN: case VK_CAPITAL: case VK_NUMLOCK:
            return false;
        default: break;
    }

    /* The word belongs to the window it was started in: after Alt+Tab, a
       click into another app or a MatraKi panel, never send backspaces. */
    if ((d->composing() || d->predicting) && d->compWnd && GetForegroundWindow() != d->compWnd) {
        d->forget();
    }

    /* Next-word suggestions shown after Space: Tab inserts the highlighted
       one, Up/Down move through them; any other key just hides them. */
    if (d->predicting) {
        if (vkCode == VK_TAB && !ctrlDown && !altDown && !shiftDown && !d->candidates.empty()) {
            d->insertPrediction(qMax(0, d->selectedIndex));
            return swallow();
        }
        if ((vkCode == VK_DOWN || vkCode == VK_UP) && !d->candidates.empty() && !ctrlDown && !altDown) {
            d->selectedIndex = MatraKi::CandidateKeys::moveSelection(d->selectedIndex, vkCode == VK_DOWN ? 1 : -1,
                                                                     d->candidates.size());
            d->schedulePopup();
            return swallow();
        }
        d->predicting = false;
        d->candidates.clear();
        d->selectedIndex = -1;
        d->compWnd = nullptr;
        d->schedulePopup();
    }

    if (!isBanglaMode()) return false;

    if (!d->composing()) {
        if (vkCode == VK_RETURN) d->finishSentence();
        else if (vkCode == VK_BACK || vkCode == VK_DELETE) d->sentence.clear();
    }

    if (ctrlDown || altDown || winDown) {
        /* Ctrl+A / Ctrl+V / Ctrl+Z, Alt+Tab, Win+… and MatraKi's own tool
           shortcuts change the text or the focus: end the word as typed. */
        if (d->composing()) d->forget();
        return false;
    }

    if (d->core.hasActiveSession()) {
        const size_t count = d->candidates.size();
        switch (vkCode) {
            case VK_BACK: {
                auto res = d->core.handleBackspace();
                if (res.handled) {
                    d->applyResult(res);
                    return swallow();
                }
                break;
            }
            case VK_SPACE: {
                /* Keys we inject are queued behind the key being handled:
                   when the commit had to send keys, the space is sent after
                   them instead of letting the app see it first (1.5.0 put
                   the space before a snippet and then deleted it). */
                const bool sent = d->commitActive(d->selectedIndex);
                if (sent) sendUnicodeUtf16(L" ");
                if (predictionsEnabled_) d->showPredictions();
                return sent ? swallow() : false;
            }
            case VK_RETURN: {
                /* Enter picks the highlighted suggestion. It is kept from
                   the app (no new line / no "send") when the user chose with
                   the arrows or picked a snippet; a plain word + Enter still
                   gives the app its Enter (after the committed text). */
                const bool keep = d->navigated || (d->smart && d->selectedIndex >= 0);
                const bool sent = d->commitActive(d->selectedIndex);
                if (!keep) d->finishSentence();
                if (keep) return swallow();
                if (sent) {
                    sendUnicodeUtf16(L"\n");
                    return swallow();
                }
                return false;
            }
            case VK_TAB:
                d->commitActive(d->selectedIndex);
                return swallow();
            case VK_ESCAPE:
                d->replacePreedit("");
                d->forget();
                return swallow();
            case VK_DOWN:
            case VK_UP:
                if (count > 0) {
                    d->moveSelection(vkCode == VK_DOWN ? 1 : -1);
                    return swallow();
                }
                d->forget();
                return false;
            case VK_RIGHT:
            case VK_LEFT:
                if (count >= 2 || (d->smart && count > 0)) {
                    d->moveSelection(vkCode == VK_RIGHT ? 1 : -1);
                    return swallow();
                }
                d->forget();
                return false;
            case VK_HOME: case VK_END: case VK_PRIOR: case VK_NEXT:
            case VK_DELETE: case VK_INSERT:
                d->forget();
                return false;
            default:
                break;
        }
        /* Number keys 1-9 (top row or number pad) pick a suggestion. */
        int digit = 0;
        if (vkCode >= '1' && vkCode <= '9' && !shiftDown) digit = static_cast<int>(vkCode - '0');
        else if (vkCode >= VK_NUMPAD1 && vkCode <= VK_NUMPAD9) digit = static_cast<int>(vkCode - VK_NUMPAD0);
        if (digit > 0 && MatraKi::CandidateKeys::digitSelects(d->core.rawInput(), count) &&
            static_cast<size_t>(digit) <= count) {
            d->commitActive(digit - 1);
            return swallow();
        }
    }

    /* The character this key gives, from a clean keyboard state: our own
       thread's GetKeyboardState() is stale (it can still show Ctrl or Alt
       held from a MatraKi hotkey, which turned letters into control
       characters and stopped Bangla typing), and the layout is the target
       app's. Flag 0x4 keeps dead-key state untouched. */
    BYTE keyState[256]{};
    if (shiftDown) keyState[VK_SHIFT] = keyState[VK_LSHIFT] = 0x80;
    if (d->capsOn) keyState[VK_CAPITAL] = 0x01;
    HWND fg = GetForegroundWindow();
    HKL hkl = GetKeyboardLayout(fg ? GetWindowThreadProcessId(fg, nullptr) : 0);
    wchar_t uBuf[4]{};
    const int rc = ToUnicodeEx(vkCode, scanCode, keyState, uBuf, 4, 0x4, hkl);
    if (rc == 1 && uBuf[0] >= 0x21 && uBuf[0] <= 0x7E) {
        const char ascii = static_cast<char>(uBuf[0]);
        const bool starting = !d->composing();
        auto res = d->core.handleAsciiKey(ascii, shiftDown);
        if (res.handled) {
            if (starting) {
                d->compWnd = fg;
                d->passwordFor = nullptr;  // read the field again for this word
            }
            d->applyResult(res);
            return swallow();
        }
        /* A key the engine does not take (e.g. punctuation riti ignores)
           ends the word where it is. */
        if (d->composing()) d->forget();
    } else if (d->composing() && vkCode != VK_PACKET) {
        /* Function keys, Enter on the number pad … : the word stays. */
        d->forget();
    }

    return false;
}

WinInputEngine &WinInputEngine::instance() {
    static WinInputEngine inst;
    return inst;
}

WinInputEngine::WinInputEngine(QObject *parent) : QObject(parent), d(new Impl) {
    d->owner = this;
    gWinEngine = this;
}

WinInputEngine::~WinInputEngine() {
    stop();
    /* By now QApplication is normally gone; shutdown() already freed the
       popup. Never delete a widget without an application object. */
    if (d && d->popup && QApplication::instance()) delete d->popup.data();
    if (d) delete d->converter;
    delete d;
    d = nullptr;
    gWinEngine = nullptr;
}

bool WinInputEngine::start(const QString &dataDir, const QString &layoutFile) {
    if (!d) return false;
    d->dataDir = dataDir.toUtf8().toStdString();
    d->layoutFile = layoutFile.toUtf8().toStdString();
    d->core.init(d->dataDir, d->layoutFile);
    d->capsOn = (GetKeyState(VK_CAPITAL) & 0x0001) != 0;
    if (!d->popup) {
        d->popup = new CandidatePopup();
        d->popup->setVertical(d->vertical);
        connect(d->popup.data(), &CandidatePopup::candidateClicked, this, &WinInputEngine::onCandidateClicked);
    }
    if (!d->hook) {
        d->hook = SetWindowsHookExW(WH_KEYBOARD_LL, lowLevelKeyboardProc, GetModuleHandleW(nullptr), 0);
    }
    if (!d->mouseHook) {
        d->mouseHook = SetWindowsHookExW(WH_MOUSE_LL, lowLevelMouseProc, GetModuleHandleW(nullptr), 0);
    }
    /* Windows silently removes a low-level hook that once answered too
       slowly (LowLevelHooksTimeout), after which neither typing nor the
       Ctrl+Space switch works any more. Re-install it regularly; doing so
       is cheap and invisible. */
    if (!watchdog_) {
        watchdog_ = new QTimer(this);
        watchdog_->setInterval(20000);
        connect(watchdog_, &QTimer::timeout, this, &WinInputEngine::reinstallHook);
    }
    watchdog_->start();
    return d->hook != nullptr;
}

void WinInputEngine::reinstallHook() {
    if (!d || !d->hook) return;
    HHOOK fresh = SetWindowsHookExW(WH_KEYBOARD_LL, lowLevelKeyboardProc, GetModuleHandleW(nullptr), 0);
    if (fresh) {
        UnhookWindowsHookEx(d->hook);
        d->hook = fresh;
    }
    HHOOK freshMouse = SetWindowsHookExW(WH_MOUSE_LL, lowLevelMouseProc, GetModuleHandleW(nullptr), 0);
    if (freshMouse) {
        if (d->mouseHook) UnhookWindowsHookEx(d->mouseHook);
        d->mouseHook = freshMouse;
    }
}

void WinInputEngine::setToggleHotkeys(const QList<QPair<unsigned int, unsigned int>> &keys) {
    toggleKeys_.clear();
    for (const auto &k : keys) {
        if (k.second) toggleKeys_.push_back(ToggleKey{k.first, k.second});
    }
}

void WinInputEngine::setCandidatesVertical(bool vertical) {
    if (!d) return;
    d->vertical = vertical;
    if (d->popup) d->popup->setVertical(vertical);
}

void WinInputEngine::stop() {
    if (watchdog_) watchdog_->stop();
    if (d && d->hook) {
        UnhookWindowsHookEx(d->hook);
        d->hook = nullptr;
    }
    if (d && d->mouseHook) {
        UnhookWindowsHookEx(d->mouseHook);
        d->mouseHook = nullptr;
    }
}

void WinInputEngine::shutdown() {
    stop();
    if (d && d->popup) {
        delete d->popup.data();
        d->popup = nullptr;
    }
}

void WinInputEngine::setBanglaMode(bool enabled) {
    if (banglaMode_ == enabled) return;
    banglaMode_ = enabled;
    if (d) {
        d->predicting = false;
        if (d->composing()) {
            /* Per-app memory switches when another app comes to the front:
               the word belongs to the old one, so it is only forgotten
               there (1.5.0 sent the commit keys into the new app). */
            if (d->compWnd && GetForegroundWindow() == d->compWnd) d->commitActive(d->selectedIndex);
            else d->forget();
        } else {
            d->candidates.clear();
            d->selectedIndex = -1;
        }
        d->schedulePopup();
    }
    emit modeChanged(banglaMode_);
}

void WinInputEngine::setLayoutFile(const QString &layoutFile) {
    if (d) {
        /* Finish the word being typed with the old layout first. */
        if (d->composing()) {
            if (d->compWnd && GetForegroundWindow() == d->compWnd) d->commitActive(d->selectedIndex);
            else d->forget();
        }
        d->layoutFile = layoutFile.toUtf8().toStdString();
        d->core.updateLayout(d->layoutFile);
    }
}

void WinInputEngine::setPaused(bool paused) {
    if (paused_ == paused) return;
    if (paused && d) {
        if (d->composing()) {
            if (d->compWnd && GetForegroundWindow() == d->compWnd) d->commitActive(d->selectedIndex);
            else d->forget();
        }
        d->predicting = false;
        d->candidates.clear();
        d->schedulePopup();
    }
    paused_ = paused;
}

void WinInputEngine::setOverlayWindow(QWidget *w) {
    if (d) d->overlay = w;
}

void WinInputEngine::injectKey(unsigned int vk, bool shift, const QString &text) {
    if (!d) return;
    auto sendVk = [](unsigned int key, bool withShift) {
        std::vector<INPUT> in;
        auto push = [&in](WORD k, bool up) {
            INPUT i{};
            i.type = INPUT_KEYBOARD;
            i.ki.wVk = k;
            i.ki.dwFlags = up ? KEYEVENTF_KEYUP : 0;
            if (k == VK_LEFT || k == VK_RIGHT) i.ki.dwFlags |= KEYEVENTF_EXTENDEDKEY;
            i.ki.dwExtraInfo = kMarker;
            in.push_back(i);
        };
        if (withShift) push(VK_SHIFT, false);
        push(static_cast<WORD>(key), false);
        push(static_cast<WORD>(key), true);
        if (withShift) push(VK_SHIFT, true);
        SendInput(static_cast<UINT>(in.size()), in.data(), sizeof(INPUT));
    };
    if (!text.isEmpty()) {
        /* AltGr letter of a fixed layout: the word so far stays, the
           letter is typed as it is. */
        if (d->composing()) {
            if (d->compWnd && GetForegroundWindow() == d->compWnd) d->commitActive(d->selectedIndex);
            else d->forget();
        }
        sendUnicodeUtf16(text.toStdWString());
        return;
    }
    if (paused_ || !isBanglaMode()) {
        sendVk(vk, shift);
        return;
    }
    const unsigned int scan = MapVirtualKeyW(vk, MAPVK_VK_TO_VSC);
    d->forceShift = shift;
    const bool handled = processHookKey(vk, scan, true, false);
    processHookKey(vk, scan, false, false);
    d->forceShift = false;
    /* Keys the engine left alone (Space after a commit that sent nothing,
       Enter, arrows, Backspace with no word …) reach the app as a normal
       key press, marked so the hook ignores them. */
    if (!handled) sendVk(vk, shift);
}

#endif // _WIN32
