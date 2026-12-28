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
#include "ThemeManager.h"

#include <QApplication>
#include <QGuiApplication>
#include <QLabel>
#include <QScreen>
#include <QVBoxLayout>
#include <QWidget>

#include <windows.h>
#include <vector>

namespace {

class OnyxCandidatePopup : public QWidget {
public:
    OnyxCandidatePopup()
        : QWidget(nullptr, Qt::ToolTip | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint | Qt::WindowDoesNotAcceptFocus) {
        setAttribute(Qt::WA_ShowWithoutActivating);
        setAttribute(Qt::WA_TranslucentBackground);
        auto *root = new QVBoxLayout(this);
        root->setContentsMargins(0, 0, 0, 0);

        card_ = new QWidget(this);
        card_->setObjectName(QStringLiteral("onyxPopup"));
        auto *lay = new QVBoxLayout(card_);
        lay->setContentsMargins(10, 7, 10, 7);
        lay->setSpacing(3);

        preeditLbl_ = new QLabel(card_);
        candsLbl_ = new QLabel(card_);
        applyPalette();
        lay->addWidget(preeditLbl_);
        lay->addWidget(candsLbl_);
        root->addWidget(card_);
    }

    /* Light / dark like the rest of the app; Bangla in Tiro Bangla
       (application font), Regular weight only. */
    void applyPalette() {
        const MatraKiPalette p = ThemeManager::instance().palette();
        if (int(p.dark) == lastDark_) return;
        lastDark_ = int(p.dark);
        accent_ = p.accent;
        muted_ = p.textMuted;
        card_->setStyleSheet(QStringLiteral(
            "#onyxPopup { background:%1; border:1px solid %2; border-radius:8px; }"
            "QLabel { color:%3; font-size:14px; background:transparent; }").arg(p.surface, p.border, p.text));
        preeditLbl_->setStyleSheet(QStringLiteral("color:%1; font-size:15px;").arg(p.accent));
    }

    void showCandidates(const QString &preedit, const QStringList &cands, int selIndex) {
        if (preedit.isEmpty() && cands.isEmpty()) {
            hide();
            return;
        }
        applyPalette();
        preeditLbl_->setText(preedit);
        QStringList formatted;
        int limit = qMin(cands.size(), 9);
        for (int i = 0; i < limit; ++i) {
            if (i == selIndex) {
                formatted << QStringLiteral("<span style='color:%3;'>%1. %2</span>").arg(i + 1).arg(cands[i].toHtmlEscaped(), accent_);
            } else {
                formatted << QStringLiteral("<span style='color:%3;'>%1.</span> %2").arg(i + 1).arg(cands[i].toHtmlEscaped(), muted_);
            }
        }
        candsLbl_->setText(formatted.join(QStringLiteral(" &nbsp; ")));
        candsLbl_->setVisible(!formatted.isEmpty());
        adjustSize();

        QPoint pos = detectCaretScreenPos();
        move(pos);
        show();
    }

private:
    /* Win32 reports the caret in physical pixels; with High-DPI scaling on
       (v1.3.0+) Qt positions windows in device independent pixels, so the
       point is converted for the screen it is on. Without this the popup
       landed 1.25–2x too far right/down (often off screen). */
    static QPoint nativeToLogical(const QPoint &native, QScreen **screenOut) {
        const QList<QScreen *> screens = QGuiApplication::screens();
        for (QScreen *scr : screens) {
            const qreal dpr = scr->devicePixelRatio();
            const QRect g = scr->geometry();
            const QRect nativeGeo(g.topLeft(), QSize(qRound(g.width() * dpr), qRound(g.height() * dpr)));
            if (nativeGeo.contains(native)) {
                if (screenOut) *screenOut = scr;
                return g.topLeft() + QPoint(qRound((native.x() - g.x()) / dpr),
                                            qRound((native.y() - g.y()) / dpr));
            }
        }
        QScreen *prim = QGuiApplication::primaryScreen();
        if (screenOut) *screenOut = prim;
        const qreal dpr = prim ? prim->devicePixelRatio() : 1.0;
        return QPoint(qRound(native.x() / dpr), qRound(native.y() / dpr));
    }

    QPoint detectCaretScreenPos() const {
        GUITHREADINFO gti{};
        gti.cbSize = sizeof(GUITHREADINFO);
        HWND fg = GetForegroundWindow();
        DWORD tid = fg ? GetWindowThreadProcessId(fg, nullptr) : 0;
        if (tid && GetGUIThreadInfo(tid, &gti) && gti.hwndCaret) {
            POINT pt{gti.rcCaret.left, gti.rcCaret.bottom};
            if (ClientToScreen(gti.hwndCaret, &pt)) {
                QScreen *scr = nullptr;
                QPoint pos = nativeToLogical(QPoint(pt.x, pt.y), &scr) + QPoint(0, 6);
                if (scr) {
                    /* Keep the popup fully on that screen. */
                    const QRect avail = scr->availableGeometry();
                    pos.setX(qBound(avail.left(), pos.x(), qMax(avail.left(), avail.right() - width())));
                    if (pos.y() + height() > avail.bottom()) pos.setY(qMax(avail.top(), pos.y() - height() - 30));
                }
                return pos;
            }
        }
        if (QScreen *scr = QGuiApplication::primaryScreen()) {
            QRect geo = scr->availableGeometry();
            return QPoint(geo.right() - width() - 24, geo.bottom() - height() - 72);
        }
        return QPoint(100, 100);
    }
    QWidget *card_ = nullptr;
    int lastDark_ = -1;
    QString accent_;
    QString muted_;
    QLabel *preeditLbl_ = nullptr;
    QLabel *candsLbl_ = nullptr;
};

void sendBackspaces(size_t count) {
    if (count == 0) return;
    std::vector<INPUT> inputs;
    inputs.reserve(count * 2);
    for (size_t i = 0; i < count; ++i) {
        INPUT down{};
        down.type = INPUT_KEYBOARD;
        down.ki.wVk = VK_BACK;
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
            down.ki.dwExtraInfo = 0x4D4B5654;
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
        INPUT up = down;
        up.ki.dwFlags = KEYEVENTF_UNICODE | KEYEVENTF_KEYUP;
        inputs.push_back(down);
        inputs.push_back(up);
    }
    SendInput(static_cast<UINT>(inputs.size()), inputs.data(), sizeof(INPUT));
}

} // namespace

struct WinInputEngine::Impl {
    HHOOK hook = nullptr;
    MatraKi::CoreEngine core;
    OnyxCandidatePopup *popup = nullptr;
    MatraKi::CoreEngine *converter = nullptr;  // Banglish -> Bangla tool
    std::string dataDir;
    std::string layoutFile;
    std::wstring activePreedit;
    std::vector<std::string> candidates;
    int selectedIndex = 0;

    void replacePreedit(const std::string &newUtf8) {
        QString qNew = QString::fromUtf8(newUtf8.c_str());
        std::wstring wNew = qNew.toStdWString();

        size_t common = 0;
        size_t minLen = qMin(activePreedit.size(), wNew.size());
        while (common < minLen && activePreedit[common] == wNew[common]) {
            ++common;
        }
        sendBackspaces(activePreedit.size() - common);
        if (common < wNew.size()) {
            sendUnicodeUtf16(wNew.substr(common));
        }
        activePreedit = wNew;
    }

    void commitActive(size_t index) {
        std::string chosen;
        if (index < candidates.size()) {
            chosen = candidates[index];
        } else {
            chosen = QString::fromStdWString(activePreedit).toUtf8().toStdString();
        }
        std::string finalStr = core.commitCandidate(index, chosen);
        replacePreedit(finalStr);
        activePreedit.clear();
        candidates.clear();
        selectedIndex = 0;
        if (popup) popup->hide();
    }

    void updatePopup() {
        if (!popup) return;
        QString qPre = QString::fromStdWString(activePreedit);
        QStringList qCands;
        for (const auto &c : candidates) {
            qCands << QString::fromUtf8(c.c_str());
        }
        popup->showCandidates(qPre, qCands, selectedIndex);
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
    d->core.reset();
    d->activePreedit.clear();
    d->candidates.clear();
    d->selectedIndex = 0;
    if (d->popup) d->popup->hide();
}

static LRESULT CALLBACK lowLevelKeyboardProc(int nCode, WPARAM wParam, LPARAM lParam) {
    if (nCode == HC_ACTION && gWinEngine) {
        auto *kb = reinterpret_cast<KBDLLHOOKSTRUCT *>(lParam);
        const bool keyDown = (wParam == WM_KEYDOWN || wParam == WM_SYSKEYDOWN);
        /* Injected keys (our own phonetic output, and voice typing's Unicode
           text marked with 'MKVT' in dwExtraInfo) are never re-processed. */
        const bool injected = (kb->flags & LLKHF_INJECTED) != 0 || kb->dwExtraInfo == 0x4D4B5654;
        if (gWinEngine->processHookKey(kb->vkCode, kb->scanCode, keyDown, injected)) {
            return 1;
        }
    }
    return CallNextHookEx(nullptr, nCode, wParam, lParam);
}

bool WinInputEngine::processHookKey(unsigned int vkCode, unsigned int scanCode, bool keyDown, bool injected) {
    if (injected || !keyDown || !d) {
        return false;
    }

    const bool ctrlDown = (GetAsyncKeyState(VK_CONTROL) & 0x8000) != 0;
    const bool altDown = (GetAsyncKeyState(VK_MENU) & 0x8000) != 0;
    const bool shiftDown = (GetAsyncKeyState(VK_SHIFT) & 0x8000) != 0;

    // Global shortcut: Ctrl + Space toggles Bangla/English
    // (Ctrl+Shift+Space is left alone: it is the voice typing hotkey.)
    if (ctrlDown && !altDown && !shiftDown && vkCode == VK_SPACE) {
        setBanglaMode(!isBanglaMode());
        return true;
    }

    if (!isBanglaMode() || ctrlDown || altDown) {
        return false;
    }

    if (d->core.hasActiveSession()) {
        if (vkCode == VK_BACK) {
            auto res = d->core.handleBackspace();
            if (res.handled) {
                d->replacePreedit(res.preedit);
                d->candidates = res.candidates;
                d->selectedIndex = res.selectedIndex;
                d->updatePopup();
                return true;
            }
        } else if (vkCode == VK_SPACE || vkCode == VK_RETURN || vkCode == VK_TAB) {
            d->commitActive(static_cast<size_t>(d->selectedIndex));
            return (vkCode == VK_TAB);
        } else if (vkCode == VK_ESCAPE) {
            d->replacePreedit("");
            d->core.reset();
            d->candidates.clear();
            d->updatePopup();
            return true;
        } else if (vkCode == VK_DOWN && !d->candidates.empty()) {
            d->selectedIndex = (d->selectedIndex + 1) % static_cast<int>(d->candidates.size());
            d->replacePreedit(d->candidates[d->selectedIndex]);
            d->updatePopup();
            return true;
        } else if (vkCode == VK_UP && !d->candidates.empty()) {
            d->selectedIndex = (d->selectedIndex - 1 + static_cast<int>(d->candidates.size())) %
                               static_cast<int>(d->candidates.size());
            d->replacePreedit(d->candidates[d->selectedIndex]);
            d->updatePopup();
            return true;
        } else if (vkCode >= '1' && vkCode <= '9' && !shiftDown && !d->candidates.empty()) {
            size_t idx = static_cast<size_t>(vkCode - '1');
            if (idx < d->candidates.size()) {
                d->commitActive(idx);
                return true;
            }
        }
    }

    BYTE keyState[256]{};
    GetKeyboardState(keyState);
    if (shiftDown) keyState[VK_SHIFT] = 0x80;
    wchar_t uBuf[4]{};
    int rc = ToUnicode(vkCode, scanCode, keyState, uBuf, 4, 0);
    if (rc == 1 && uBuf[0] >= 0x21 && uBuf[0] <= 0x7E) {
        char ascii = static_cast<char>(uBuf[0]);
        auto res = d->core.handleAsciiKey(ascii, shiftDown);
        if (res.handled) {
            d->replacePreedit(res.preedit);
            d->candidates = res.candidates;
            d->selectedIndex = res.selectedIndex;
            d->updatePopup();
            return true;
        }
    }

    return false;
}

WinInputEngine &WinInputEngine::instance() {
    static WinInputEngine inst;
    return inst;
}

WinInputEngine::WinInputEngine(QObject *parent) : QObject(parent), d(new Impl) {
    gWinEngine = this;
}

WinInputEngine::~WinInputEngine() {
    stop();
    /* By now QApplication is normally gone; shutdown() already freed the
       popup. Never delete a widget without an application object. */
    if (d && d->popup && QApplication::instance()) delete d->popup;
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
    if (!d->popup) {
        d->popup = new OnyxCandidatePopup();
    }
    if (!d->hook) {
        d->hook = SetWindowsHookExW(WH_KEYBOARD_LL, lowLevelKeyboardProc, GetModuleHandleW(nullptr), 0);
    }
    return d->hook != nullptr;
}

void WinInputEngine::stop() {
    if (d && d->hook) {
        UnhookWindowsHookEx(d->hook);
        d->hook = nullptr;
    }
}

void WinInputEngine::shutdown() {
    stop();
    if (d && d->popup) {
        delete d->popup;
        d->popup = nullptr;
    }
}

void WinInputEngine::setBanglaMode(bool enabled) {
    if (banglaMode_ == enabled) return;
    banglaMode_ = enabled;
    if (!banglaMode_ && d) {
        if (d->core.hasActiveSession()) {
            d->commitActive(static_cast<size_t>(d->selectedIndex));
        }
        if (d->popup) d->popup->hide();
    }
    emit modeChanged(banglaMode_);
}

void WinInputEngine::setLayoutFile(const QString &layoutFile) {
    if (d) {
        /* Finish the word being typed with the old layout first. */
        if (d->core.hasActiveSession()) {
            d->commitActive(static_cast<size_t>(d->selectedIndex));
        }
        d->layoutFile = layoutFile.toUtf8().toStdString();
        d->core.updateLayout(d->layoutFile);
    }
}

#endif // _WIN32
