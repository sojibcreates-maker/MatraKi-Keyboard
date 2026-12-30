/*
 *  MatraKi Keyboard Lite — windows that never take the focus
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#ifndef MATRAKI_LITE_WIN_H
#define MATRAKI_LITE_WIN_H

#include <QByteArray>
#include <QWidget>

#ifdef _WIN32
#include <windows.h>
#endif

namespace Lite {

/* Next to Qt::WindowDoesNotAcceptFocus: no activation on click, no
   taskbar button, above other windows (Windows 7 API only). */
inline void makeNoActivate(QWidget *w) {
#ifdef _WIN32
    HWND h = reinterpret_cast<HWND>(w->winId());
    const LONG_PTR ex = GetWindowLongPtrW(h, GWL_EXSTYLE);
    const LONG_PTR want = (ex | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW | WS_EX_TOPMOST) & ~LONG_PTR(WS_EX_APPWINDOW);
    if (want != ex) {
        SetWindowLongPtrW(h, GWL_EXSTYLE, want);
        SetWindowPos(h, HWND_TOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_FRAMECHANGED);
    }
#else
    Q_UNUSED(w);
#endif
}

/* For nativeEvent(): a click never activates the window. */
inline bool noActivateMessage(void *message, long *result) {
#ifdef _WIN32
    MSG *m = static_cast<MSG *>(message);
    if (m->message == WM_MOUSEACTIVATE) {
        *result = MA_NOACTIVATE;
        return true;
    }
#else
    Q_UNUSED(message);
    Q_UNUSED(result);
#endif
    return false;
}

}  // namespace Lite

#endif
