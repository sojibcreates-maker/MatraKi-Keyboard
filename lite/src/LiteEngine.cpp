/*
 *  MatraKi Keyboard Lite — Bangla typing in every app (Windows)
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 *
 *  Adapted from src/engine/windows/WinInputEngine.cpp of the full app,
 *  without voice, online suggestions, snippets and the on-screen keyboard.
 */
#include "LiteEngine.h"

#include <QMetaObject>
#include <QTimer>

#if defined(LITE_WITH_ENGINE)
#include "LiteTyper.h"
#endif

#if defined(_WIN32) && defined(LITE_WITH_ENGINE)
#include "LitePopup.h"

#include <QPointer>
#include <windows.h>
#include <oleacc.h>
#include <bitset>
#include <vector>
#endif

namespace Lite {

#if defined(LITE_WITH_ENGINE)
QString Engine::selfType(const QString &dataDir, const QString &layoutFile, const QString &keys, bool *ok) {
    Typer t;
    *ok = t.init(dataDir, layoutFile);
    if (!*ok) return QString();
    QString field;
    t.setSink([&field](int back, const QString &s) {
        field.chop(back);
        field += s;
    });
    for (const QChar q : keys) {
        KeyEvent e;
        const char c = static_cast<char>(q.unicode());
        if (c == ' ') e.key = Key::Space;
        else {
            e.key = (c >= '1' && c <= '9') ? Key::Digit : Key::Char;
            e.ch = c;
            e.digit = (c >= '1' && c <= '9') ? c - '0' : 0;
            e.shift = c >= 'A' && c <= 'Z';
        }
        if (!t.key(e)) field += q;
    }
    t.commitSelected();
    return field;
}
#else
QString Engine::selfType(const QString &, const QString &, const QString &, bool *ok) {
    *ok = false;
    return QString();
}
#endif

#if defined(_WIN32) && defined(LITE_WITH_ENGINE)
/* ======================================================================
   Windows
   ====================================================================== */
namespace {

constexpr ULONG_PTR kMarker = 0x4D4B4C54;  // 'MKLT': our own SendInput

void sendText(int backspaces, const QString &text) {
    std::vector<INPUT> in;
    in.reserve(static_cast<size_t>(backspaces) * 2 + static_cast<size_t>(text.size()) * 2);
    auto vkey = [&in](WORD vk) {
        INPUT d{};
        d.type = INPUT_KEYBOARD;
        d.ki.wVk = vk;
        d.ki.dwExtraInfo = kMarker;
        INPUT u = d;
        u.ki.dwFlags = KEYEVENTF_KEYUP;
        in.push_back(d);
        in.push_back(u);
    };
    for (int i = 0; i < backspaces; ++i) vkey(VK_BACK);
    for (const QChar ch : text) {
        if (ch == QLatin1Char('\n')) {
            vkey(VK_RETURN);
            continue;
        }
        INPUT d{};
        d.type = INPUT_KEYBOARD;
        d.ki.wScan = ch.unicode();
        d.ki.dwFlags = KEYEVENTF_UNICODE;
        d.ki.dwExtraInfo = kMarker;
        INPUT u = d;
        u.ki.dwFlags = KEYEVENTF_UNICODE | KEYEVENTF_KEYUP;
        in.push_back(d);
        in.push_back(u);
    }
    if (!in.empty()) SendInput(static_cast<UINT>(in.size()), in.data(), sizeof(INPUT));
}

/* Modifier state from the hook's own events; a key-up that never came
   (secure desktop, Remote Desktop) expires after 1.5 s. */
struct Mod {
    bool down = false;
    DWORD at = 0;
    void set(bool d) {
        down = d;
        at = GetTickCount();
    }
    bool on(int vk) const { return (GetAsyncKeyState(vk) & 0x8000) || (down && GetTickCount() - at < 1500); }
};

Engine *gEngine = nullptr;
/* CI end-to-end test only: accept keys injected by another program
   (SendKeys), never our own (they carry kMarker). */
bool gAcceptInjected = false;

LRESULT CALLBACK keyProc(int code, WPARAM wp, LPARAM lp) {
    if (code == HC_ACTION && gEngine) {
        const auto *kb = reinterpret_cast<const KBDLLHOOKSTRUCT *>(lp);
        const bool down = wp == WM_KEYDOWN || wp == WM_SYSKEYDOWN;
        const bool injected = kb->dwExtraInfo == kMarker || ((kb->flags & LLKHF_INJECTED) != 0 && !gAcceptInjected);
        if (gEngine->hookKey(kb->vkCode, kb->scanCode, down, injected)) return 1;
    }
    return CallNextHookEx(nullptr, code, wp, lp);
}

LRESULT CALLBACK mouseProc(int code, WPARAM wp, LPARAM lp) {
    if (code == HC_ACTION && gEngine &&
        (wp == WM_LBUTTONDOWN || wp == WM_RBUTTONDOWN || wp == WM_MBUTTONDOWN)) {
        const auto *ms = reinterpret_cast<const MSLLHOOKSTRUCT *>(lp);
        if (!(ms->flags & LLMHF_INJECTED)) gEngine->hookMouseDown(ms->pt.x, ms->pt.y);
    }
    return CallNextHookEx(nullptr, code, wp, lp);
}

/* Caret of the foreground app in physical screen pixels: the system caret
   (Win32 / WinForms / Notepad / Word), else the accessible caret (many
   browsers), else the mouse pointer. */
void caretPos(int *x, int *y, int *h) {
    HWND fg = GetForegroundWindow();
    GUITHREADINFO gi;
    gi.cbSize = sizeof(gi);
    if (fg && GetGUIThreadInfo(GetWindowThreadProcessId(fg, nullptr), &gi) && gi.hwndCaret &&
        (gi.rcCaret.bottom > gi.rcCaret.top)) {
        POINT pt{gi.rcCaret.left, gi.rcCaret.top};
        ClientToScreen(gi.hwndCaret, &pt);
        *x = pt.x;
        *y = pt.y;
        *h = gi.rcCaret.bottom - gi.rcCaret.top;
        return;
    }
    HWND focus = (fg && GetGUIThreadInfo(GetWindowThreadProcessId(fg, nullptr), &gi) && gi.hwndFocus) ? gi.hwndFocus : fg;
    if (focus) {
        IAccessible *acc = nullptr;
        if (SUCCEEDED(AccessibleObjectFromWindow(focus, static_cast<DWORD>(OBJID_CARET), IID_IAccessible,
                                                 reinterpret_cast<void **>(&acc))) && acc) {
            long l = 0, t = 0, w = 0, hh = 0;
            VARIANT self;
            VariantInit(&self);
            self.vt = VT_I4;
            self.lVal = CHILDID_SELF;
            const HRESULT hr = acc->accLocation(&l, &t, &w, &hh, self);
            acc->Release();
            if (SUCCEEDED(hr) && (l != 0 || t != 0) && hh > 0) {
                *x = l;
                *y = t;
                *h = hh;
                return;
            }
        }
    }
    POINT pt;
    GetCursorPos(&pt);
    *x = pt.x + 12;
    *y = pt.y + 8;
    *h = 16;
}

}  // namespace

struct Engine::Impl {
    HHOOK key = nullptr;
    HHOOK mouse = nullptr;
    Typer typer;
    QPointer<Popup> popup;
    bool suggestions = true;
    bool queued = false;
    HWND wordWnd = nullptr;  // the window the current word is typed in
    Mod ctrl, shift, alt, win;
    bool caps = false, capsHeld = false;
    std::bitset<256> swallowUp;
    Engine *owner = nullptr;

    void schedule() {
        if (queued || !owner) return;
        queued = true;
        QMetaObject::invokeMethod(owner, [this]() { flush(); }, Qt::QueuedConnection);
    }
    /* Outside the hook: reading the caret can ask the target app (Chrome,
       Word) and take long enough for Windows to drop a slow hook. */
    void flush() {
        queued = false;
        if (!popup) return;
        const QStringList c = typer.candidates();
        if (!suggestions || !typer.composing() || c.isEmpty()) {
            popup->hide();
            return;
        }
        popup->setContent(QString::fromStdString(typer.rawInput()), c, typer.selected());
        int x = 0, y = 0, h = 0;
        caretPos(&x, &y, &h);
        popup->showAtPhysical(x, y, h);
    }
    bool overPopup(long x, long y) const {
        if (!popup || !popup->isVisible()) return false;
        RECT r;
        if (!GetWindowRect(reinterpret_cast<HWND>(popup->winId()), &r)) return false;
        return x >= r.left && x < r.right && y >= r.top && y < r.bottom;
    }
    void endWord(bool commit) {
        if (!typer.composing()) return;
        if (commit && wordWnd && GetForegroundWindow() == wordWnd) typer.commitSelected();
        else typer.forget();
        wordWnd = nullptr;
    }
};

Engine &Engine::instance() {
    static Engine e;
    return e;
}

Engine::Engine() : d(new Impl) {
    d->owner = this;
    gEngine = this;
    gAcceptInjected = qEnvironmentVariableIntValue("MATRAKI_LITE_ACCEPT_INJECTED") == 1;
}

Engine::~Engine() {
    shutdown();
    delete d;
    d = nullptr;
    gEngine = nullptr;
}

bool Engine::typingAvailable() const { return d && d->typer.ready() && d->key; }

bool Engine::start(const QString &dataDir, const QString &layoutFile) {
    if (!d->typer.init(dataDir, layoutFile)) {
        error_ = QStringLiteral("engine data not found in %1").arg(dataDir);
        return false;
    }
    d->typer.setSink(sendText);
    d->typer.setPopupEnabled(d->suggestions);
    d->typer.setChangedCallback([this]() { d->schedule(); });
    d->caps = (GetKeyState(VK_CAPITAL) & 1) != 0;
    if (!d->popup) {
        d->popup = new Popup();
        connect(d->popup.data(), &Popup::picked, this, [this](int i) {
            /* The list never took the focus: the keys go to the app. */
            if (d->wordWnd && GetForegroundWindow() != d->wordWnd) d->typer.forget();
            else d->typer.pick(i);
        });
    }
    if (!d->key) d->key = SetWindowsHookExW(WH_KEYBOARD_LL, keyProc, GetModuleHandleW(nullptr), 0);
    if (!d->mouse) d->mouse = SetWindowsHookExW(WH_MOUSE_LL, mouseProc, GetModuleHandleW(nullptr), 0);
    if (!d->key) {
        error_ = QStringLiteral("SetWindowsHookEx failed (%1)").arg(GetLastError());
        return false;
    }
    /* Windows silently drops a low-level hook that once answered too
       slowly; re-install it regularly (cheap, invisible). */
    if (!watchdog_) {
        watchdog_ = new QTimer(this);
        watchdog_->setInterval(20000);
        connect(watchdog_, &QTimer::timeout, this, &Engine::reinstall);
    }
    watchdog_->start();
    return true;
}

void Engine::reinstall() {
    if (!d->key) return;
    if (HHOOK k = SetWindowsHookExW(WH_KEYBOARD_LL, keyProc, GetModuleHandleW(nullptr), 0)) {
        UnhookWindowsHookEx(d->key);
        d->key = k;
    }
    if (HHOOK m = SetWindowsHookExW(WH_MOUSE_LL, mouseProc, GetModuleHandleW(nullptr), 0)) {
        if (d->mouse) UnhookWindowsHookEx(d->mouse);
        d->mouse = m;
    }
}

void Engine::shutdown() {
    if (!d) return;
    if (watchdog_) watchdog_->stop();
    if (d->key) UnhookWindowsHookEx(d->key);
    if (d->mouse) UnhookWindowsHookEx(d->mouse);
    d->key = d->mouse = nullptr;
    delete d->popup.data();
    d->popup = nullptr;
}

void Engine::setBangla(bool on) {
    if (bangla_ == on) return;
    d->endWord(true);
    bangla_ = on;
    d->schedule();
    emit modeChanged(on);
}

void Engine::setLayoutFile(const QString &file) {
    d->endWord(true);
    d->typer.setLayoutFile(file);
}

void Engine::setSuggestions(bool on) {
    d->suggestions = on;
    d->typer.setPopupEnabled(on);
    d->schedule();
}

void Engine::hookMouseDown(long x, long y) {
    if (!d->typer.composing() || d->overPopup(x, y)) return;
    /* The caret may move: the word stays as typed (next turn). */
    QMetaObject::invokeMethod(this, [this]() { d->typer.forget(); d->wordWnd = nullptr; }, Qt::QueuedConnection);
}

bool Engine::hookKey(unsigned vk, unsigned scan, bool down, bool injected) {
    switch (vk) {
        case VK_LCONTROL: case VK_RCONTROL: case VK_CONTROL: d->ctrl.set(down); break;
        case VK_LSHIFT: case VK_RSHIFT: case VK_SHIFT: d->shift.set(down); break;
        case VK_LMENU: case VK_RMENU: case VK_MENU: d->alt.set(down); break;
        case VK_LWIN: case VK_RWIN: d->win.set(down); break;
        default: break;
    }
    if (vk == VK_CAPITAL && !injected) {
        if (down && !d->capsHeld) d->caps = !d->caps;
        d->capsHeld = down;
    }
    if (!down) {
        if (vk < 256 && d->swallowUp.test(vk)) {
            d->swallowUp.reset(vk);
            return true;
        }
        return false;
    }
    if (injected) return false;
    auto swallow = [this, vk]() {
        if (vk < 256) d->swallowUp.set(vk);
        return true;
    };
    const bool ctrl = d->ctrl.on(VK_CONTROL), alt = d->alt.on(VK_MENU), shift = d->shift.on(VK_SHIFT);
    const bool win = d->win.on(VK_LWIN) || d->win.on(VK_RWIN);

    if (hotkeyMatches(keys_, vk, ctrl, alt, shift, win)) {
        QMetaObject::invokeMethod(this, [this]() { setBangla(!bangla_); }, Qt::QueuedConnection);
        return swallow();
    }
    switch (vk) {
        case VK_LCONTROL: case VK_RCONTROL: case VK_CONTROL: case VK_LSHIFT: case VK_RSHIFT: case VK_SHIFT:
        case VK_LMENU: case VK_RMENU: case VK_MENU: case VK_LWIN: case VK_RWIN: case VK_CAPITAL: case VK_NUMLOCK:
            return false;
        default: break;
    }
    if (!bangla_) return false;

    HWND fg = GetForegroundWindow();
    /* The word belongs to the window it was started in. */
    if (d->typer.composing() && d->wordWnd && fg != d->wordWnd) {
        d->typer.forget();
        d->wordWnd = nullptr;
    }
    if (ctrl || alt || win) {
        /* Ctrl+V, Alt+Tab, Win+… change the text or the focus. */
        if (d->typer.composing()) d->typer.forget();
        return false;
    }

    KeyEvent e;
    e.shift = shift;
    switch (vk) {
        case VK_SPACE: e.key = Key::Space; break;
        case VK_RETURN: e.key = Key::Enter; break;
        case VK_TAB: e.key = Key::Tab; break;
        case VK_BACK: e.key = Key::Backspace; break;
        case VK_ESCAPE: e.key = Key::Escape; break;
        case VK_UP: e.key = Key::Up; break;
        case VK_DOWN: e.key = Key::Down; break;
        case VK_LEFT: case VK_RIGHT: case VK_HOME: case VK_END: case VK_PRIOR: case VK_NEXT:
        case VK_DELETE: case VK_INSERT:
            e.key = Key::Break;
            break;
        default: {
            if (vk >= VK_NUMPAD1 && vk <= VK_NUMPAD9 && d->typer.composing()) {
                e.key = Key::Digit;
                e.digit = static_cast<int>(vk - VK_NUMPAD0);
                e.ch = static_cast<char>('0' + e.digit);
                break;
            }
            /* The character from a clean keyboard state and the target
               app's layout (our own GetKeyboardState is stale). */
            BYTE ks[256]{};
            if (shift) ks[VK_SHIFT] = ks[VK_LSHIFT] = 0x80;
            if (d->caps) ks[VK_CAPITAL] = 0x01;
            HKL hkl = GetKeyboardLayout(fg ? GetWindowThreadProcessId(fg, nullptr) : 0);
            wchar_t buf[4]{};
            const int rc = ToUnicodeEx(vk, scan, ks, buf, 4, 0x4, hkl);
            if (rc == 1 && buf[0] >= 0x21 && buf[0] <= 0x7E) {
                e.ch = static_cast<char>(buf[0]);
                if (e.ch >= '1' && e.ch <= '9') {
                    e.key = Key::Digit;
                    e.digit = e.ch - '0';
                } else {
                    e.key = Key::Char;
                }
            } else {
                e.key = (vk == VK_PACKET) ? Key::Other : Key::Break;
                if (vk == VK_PACKET) return false;
            }
        }
    }
    const bool starting = !d->typer.composing();
    const bool taken = d->typer.key(e);
    if (taken && starting && d->typer.composing()) d->wordWnd = fg;
    if (!d->typer.composing()) d->wordWnd = nullptr;
    return taken ? swallow() : false;
}

#else
/* ======================================================================
   No engine (Linux screenshots): only the mode switch
   ====================================================================== */
struct Engine::Impl {};

Engine &Engine::instance() {
    static Engine e;
    return e;
}
Engine::Engine() : d(new Impl) {}
Engine::~Engine() {
    delete d;
    d = nullptr;
}
bool Engine::typingAvailable() const { return false; }
bool Engine::start(const QString &, const QString &) {
    error_ = QStringLiteral("built without the typing engine");
    return false;
}
void Engine::reinstall() {}
void Engine::shutdown() {}
void Engine::setBangla(bool on) {
    if (bangla_ == on) return;
    bangla_ = on;
    emit modeChanged(on);
}
void Engine::setLayoutFile(const QString &) {}
void Engine::setSuggestions(bool) {}
bool Engine::hookKey(unsigned, unsigned, bool, bool) { return false; }
void Engine::hookMouseDown(long, long) {}
#endif

}  // namespace Lite
