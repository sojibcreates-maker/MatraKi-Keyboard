/*
 *  MatraKi Keyboard — Desktop integration helpers (Windows first)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "WinIntegration.h"
#include "ClipboardHistory.h"

#include <QApplication>
#include <QClipboard>
#include <QCoreApplication>
#include <QGuiApplication>
#include <QPointer>
#include <QScreen>
#include <QTimer>
#include <QWidget>
#include <QDesktopServices>
#include <QDir>
#include <QStringList>
#include <QUrl>
#include <QProcess>
#include <QSettings>
#include <QStandardPaths>

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#include <ole2.h>
#include <oleauto.h>
#include <oleacc.h>
#include <vector>
#include <thread>
#include "WinStartupTask.h"
#endif

namespace {
#ifdef _WIN32
const char *kRunKey = "HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
const char *kRunValue = "MatraKi Keyboard";

HWINEVENTHOOK gForegroundHook = nullptr;
HWND gLastExternal = nullptr;

void CALLBACK foregroundChanged(HWINEVENTHOOK, DWORD event, HWND hwnd, LONG idObject, LONG, DWORD, DWORD) {
  if (event != EVENT_SYSTEM_FOREGROUND || idObject != OBJID_WINDOW || !hwnd) return;
  DWORD pid = 0;
  GetWindowThreadProcessId(hwnd, &pid);
  if (pid != GetCurrentProcessId()) {
    gLastExternal = hwnd;
    /* Out-of-context hook: runs on the GUI thread's message loop. */
    ForegroundWatcher::instance().notify(reinterpret_cast<quintptr>(hwnd));
  }
}

/* Win32 reports physical pixels; Qt (High-DPI on) places windows in
   logical pixels per screen. */
QPoint nativeToLogical(const QPoint &native) {
  const QList<QScreen *> screens = QGuiApplication::screens();
  for (QScreen *scr : screens) {
    const qreal dpr = scr->devicePixelRatio();
    const QRect g = scr->geometry();
    const QRect nativeGeo(g.topLeft(), QSize(qRound(g.width() * dpr), qRound(g.height() * dpr)));
    if (nativeGeo.contains(native)) {
      return g.topLeft() + QPoint(qRound((native.x() - g.x()) / dpr), qRound((native.y() - g.y()) / dpr));
    }
  }
  QScreen *prim = QGuiApplication::primaryScreen();
  const qreal dpr = prim ? prim->devicePixelRatio() : 1.0;
  return QPoint(qRound(native.x() / dpr), qRound(native.y() / dpr));
}

QRect nativeRectToLogical(const RECT &r) {
  const QPoint tl = nativeToLogical(QPoint(r.left, r.top));
  const QPoint br = nativeToLogical(QPoint(r.right, r.bottom));
  return QRect(tl, br).normalized();
}

INPUT keyInput(WORD vk, WORD scan, DWORD flags) {
  INPUT in;
  ZeroMemory(&in, sizeof(in));
  in.type = INPUT_KEYBOARD;
  in.ki.wVk = vk;
  in.ki.wScan = scan;
  in.ki.dwFlags = flags;
  in.ki.dwExtraInfo = static_cast<ULONG_PTR>(WinIntegration::kInjectedMarker);
  return in;
}

/* Release modifiers still held from the hotkey so they do not combine
   with the synthesized keys. */
void releaseStrayModifiers(std::vector<INPUT> &inputs) {
  const WORD stray[] = {VK_SHIFT, VK_CONTROL, VK_MENU, VK_LWIN, VK_RWIN};
  for (WORD vk : stray) {
    if (GetAsyncKeyState(vk) & 0x8000) inputs.push_back(keyInput(vk, 0, KEYEVENTF_KEYUP));
  }
}

bool sendAll(std::vector<INPUT> &inputs) {
  /* Modest batches: some apps drop events from one huge SendInput. */
  size_t i = 0;
  while (i < inputs.size()) {
    const UINT n = static_cast<UINT>(qMin<size_t>(160, inputs.size() - i));
    if (SendInput(n, inputs.data() + i, sizeof(INPUT)) != n) return false;
    i += n;
  }
  return true;
}

HHOOK gEscHook = nullptr;
QPointer<EscapeKeyWatcher> gEscWatcher;

LRESULT CALLBACK escHookProc(int nCode, WPARAM wParam, LPARAM lParam) {
  if (nCode == HC_ACTION && gEscWatcher) {
    const auto *kb = reinterpret_cast<const KBDLLHOOKSTRUCT *>(lParam);
    const bool injected = (kb->flags & LLKHF_INJECTED) != 0;
    if (!injected && kb->vkCode == VK_ESCAPE) {
      if (wParam == WM_KEYDOWN || wParam == WM_SYSKEYDOWN) {
        EscapeKeyWatcher *w = gEscWatcher.data();
        QTimer::singleShot(0, w, [w]() { w->notifyPressed(); });
      }
      return 1;  // swallow Esc while listening
    }
  }
  return CallNextHookEx(nullptr, nCode, wParam, lParam);
}

QString autoStartCommand() {
  return QStringLiteral("\"%1\" --autostart")
      .arg(QDir::toNativeSeparators(QCoreApplication::applicationFilePath()));
}
#endif
} // namespace

namespace WinIntegration {

bool autoStartSupported() {
#ifdef _WIN32
  return true;
#else
  return false;
#endif
}

bool isAutoStartEnabled() {
#ifdef _WIN32
  QSettings reg(QString::fromLatin1(kRunKey), QSettings::NativeFormat);
  return reg.contains(QString::fromLatin1(kRunValue));
#else
  return false;
#endif
}

bool setAutoStart(bool enabled) {
#ifdef _WIN32
  QSettings reg(QString::fromLatin1(kRunKey), QSettings::NativeFormat);
  if (enabled) {
    reg.setValue(QString::fromLatin1(kRunValue), autoStartCommand());
  } else {
    reg.remove(QString::fromLatin1(kRunValue));
  }
  reg.sync();
  return reg.status() == QSettings::NoError;
#else
  Q_UNUSED(enabled);
  return false;
#endif
}

quintptr foregroundWindow() {
#ifdef _WIN32
  return reinterpret_cast<quintptr>(GetForegroundWindow());
#else
  return 0;
#endif
}

bool isOwnWindow(quintptr hwnd) {
#ifdef _WIN32
  if (!hwnd) return false;
  DWORD pid = 0;
  GetWindowThreadProcessId(reinterpret_cast<HWND>(hwnd), &pid);
  return pid == GetCurrentProcessId();
#else
  Q_UNUSED(hwnd);
  return false;
#endif
}

bool isValidWindow(quintptr hwnd) {
#ifdef _WIN32
  return hwnd && IsWindow(reinterpret_cast<HWND>(hwnd)) != FALSE;
#else
  Q_UNUSED(hwnd);
  return false;
#endif
}

bool activateWindow(quintptr hwnd) {
#ifdef _WIN32
  HWND target = reinterpret_cast<HWND>(hwnd);
  if (!target || !IsWindow(target)) return false;
  if (IsIconic(target)) ShowWindow(target, SW_RESTORE);
  if (SetForegroundWindow(target)) return true;

  /* Windows only lets the foreground process hand focus away. When our
     window is not foreground any more, briefly attach to the input queue
     of the current foreground thread so the switch is allowed. */
  HWND fg = GetForegroundWindow();
  const DWORD fgThread = fg ? GetWindowThreadProcessId(fg, nullptr) : 0;
  const DWORD myThread = GetCurrentThreadId();
  bool attached = false;
  if (fgThread && fgThread != myThread) {
    attached = AttachThreadInput(myThread, fgThread, TRUE) != FALSE;
  }
  BringWindowToTop(target);
  const bool ok = SetForegroundWindow(target) != FALSE;
  if (attached) AttachThreadInput(myThread, fgThread, FALSE);
  return ok;
#else
  Q_UNUSED(hwnd);
  return false;
#endif
}

void startForegroundTracking() {
#ifdef _WIN32
  if (gForegroundHook) return;
  HWND fg = GetForegroundWindow();
  if (fg && !isOwnWindow(reinterpret_cast<quintptr>(fg))) gLastExternal = fg;
  gForegroundHook = SetWinEventHook(EVENT_SYSTEM_FOREGROUND, EVENT_SYSTEM_FOREGROUND, nullptr,
                                    foregroundChanged, 0, 0,
                                    WINEVENT_OUTOFCONTEXT | WINEVENT_SKIPOWNPROCESS);
#endif
}

void stopForegroundTracking() {
#ifdef _WIN32
  if (gForegroundHook) {
    UnhookWinEvent(gForegroundHook);
    gForegroundHook = nullptr;
  }
#endif
}

quintptr lastExternalWindow() {
#ifdef _WIN32
  if (gLastExternal && !IsWindow(gLastExternal)) gLastExternal = nullptr;
  return reinterpret_cast<quintptr>(gLastExternal);
#else
  return 0;
#endif
}

bool sendPasteShortcut() {
#ifdef _WIN32
  INPUT inputs[12];
  ZeroMemory(inputs, sizeof(inputs));
  UINT n = 0;

  auto key = [&](WORD vk, bool up) {
    INPUT &in = inputs[n++];
    in.type = INPUT_KEYBOARD;
    in.ki.wVk = vk;
    in.ki.dwFlags = up ? KEYEVENTF_KEYUP : 0;
    in.ki.dwExtraInfo = static_cast<ULONG_PTR>(kInjectedMarker);
  };

  /* Release modifiers that are still physically held (for example after
     the Ctrl+Shift+Space hotkey) so the target sees a clean Ctrl+V. */
  const WORD stray[] = {VK_SHIFT, VK_MENU, VK_LWIN, VK_RWIN};
  for (WORD vk : stray) {
    if (GetAsyncKeyState(vk) & 0x8000) key(vk, true);
  }
  key(VK_CONTROL, false);
  key('V', false);
  key('V', true);
  key(VK_CONTROL, true);

  return SendInput(n, inputs, sizeof(INPUT)) == n;
#elif defined(__APPLE__)
  return false;
#else
  if (QStandardPaths::findExecutable(QStringLiteral("xdotool")).isEmpty()) return false;
  return QProcess::startDetached(QStringLiteral("xdotool"),
                                 {QStringLiteral("key"), QStringLiteral("--clearmodifiers"),
                                  QStringLiteral("ctrl+v")});
#endif
}

bool typeUnicodeText(const QString &text) {
  if (text.isEmpty()) return true;
#ifdef _WIN32
  std::vector<INPUT> inputs;
  inputs.reserve(size_t(text.size()) * 2 + 10);
  releaseStrayModifiers(inputs);
  for (int i = 0; i < text.size(); ++i) {
    const QChar c = text.at(i);
    if (c == QLatin1Char('\r')) continue;
    if (c == QLatin1Char('\n')) {
      inputs.push_back(keyInput(VK_RETURN, 0, 0));
      inputs.push_back(keyInput(VK_RETURN, 0, KEYEVENTF_KEYUP));
      continue;
    }
    /* Each UTF-16 unit is sent on its own; a surrogate pair arrives as two
       consecutive WM_CHAR units, which Windows recombines. */
    inputs.push_back(keyInput(0, c.unicode(), KEYEVENTF_UNICODE));
    inputs.push_back(keyInput(0, c.unicode(), KEYEVENTF_UNICODE | KEYEVENTF_KEYUP));
  }
  return sendAll(inputs);
#elif defined(__APPLE__)
  return false;
#else
  if (QStandardPaths::findExecutable(QStringLiteral("xdotool")).isEmpty()) return false;
  return QProcess::startDetached(QStringLiteral("xdotool"),
                                 {QStringLiteral("type"), QStringLiteral("--clearmodifiers"),
                                  QStringLiteral("--delay"), QStringLiteral("6"), QStringLiteral("--"), text});
#endif
}

bool pasteTextPreservingClipboard(const QString &text) {
  if (text.isEmpty()) return true;
  QClipboard *cb = QApplication::clipboard();
  if (!cb) return false;
  const QString previous = cb->text();
  const bool hadText = !previous.isEmpty();
  QString body = text;
  const bool trailingEnter = body.endsWith(QLatin1Char('\n'));
  if (trailingEnter) body.chop(1);
  bool ok = true;
  /* 1.5.1: MatraKi's own temporary clipboard use (voice typing, snippets,
     emoji) and the restore afterwards are not the user's copies. */
  ClipboardHistory::instance().suppress(1500);
  if (!body.isEmpty()) {
    cb->setText(body);
    ok = sendPasteShortcut();
  }
  if (trailingEnter) {
    QTimer::singleShot(120, []() { typeUnicodeText(QStringLiteral("\n")); });
  }
  /* Give the target time to read the clipboard, then put the user's text back. */
  QTimer::singleShot(450, [previous, hadText, body]() {
    QClipboard *c = QApplication::clipboard();
    if (c && c->text() == body && hadText) c->setText(previous);
  });
  return ok;
}

bool sendBackspaces(int count) {
  if (count <= 0) return true;
#ifdef _WIN32
  std::vector<INPUT> inputs;
  inputs.reserve(size_t(count) * 2 + 10);
  releaseStrayModifiers(inputs);
  for (int i = 0; i < count; ++i) {
    inputs.push_back(keyInput(VK_BACK, 0, 0));
    inputs.push_back(keyInput(VK_BACK, 0, KEYEVENTF_KEYUP));
  }
  return sendAll(inputs);
#elif defined(__APPLE__)
  return false;
#else
  if (QStandardPaths::findExecutable(QStringLiteral("xdotool")).isEmpty()) return false;
  return QProcess::startDetached(QStringLiteral("xdotool"),
                                 {QStringLiteral("key"), QStringLiteral("--clearmodifiers"),
                                  QStringLiteral("--repeat"), QString::number(count), QStringLiteral("BackSpace")});
#endif
}

bool caretRect(QRect *logicalRect) {
#ifdef _WIN32
  HWND fg = GetForegroundWindow();
  if (!fg) return false;
  GUITHREADINFO gti;
  ZeroMemory(&gti, sizeof(gti));
  gti.cbSize = sizeof(gti);
  const DWORD tid = GetWindowThreadProcessId(fg, nullptr);
  if (tid && GetGUIThreadInfo(tid, &gti)) {
    if (gti.hwndCaret && (gti.rcCaret.bottom > gti.rcCaret.top || gti.rcCaret.right > gti.rcCaret.left ||
                          gti.rcCaret.left || gti.rcCaret.top)) {
      POINT tl{gti.rcCaret.left, gti.rcCaret.top};
      POINT br{gti.rcCaret.right, gti.rcCaret.bottom};
      if (ClientToScreen(gti.hwndCaret, &tl) && ClientToScreen(gti.hwndCaret, &br)) {
        RECT r{tl.x, tl.y, qMax(br.x, tl.x + 1), qMax(br.y, tl.y + 1)};
        if (logicalRect) *logicalRect = nativeRectToLogical(r);
        return true;
      }
    }
  }
  /* Accessibility caret: browsers, Office and Electron apps draw their own
     caret but publish it as OBJID_CARET. */
  HWND focus = gti.hwndFocus ? gti.hwndFocus : fg;
  IAccessible *acc = nullptr;
  bool found = false;
  if (SUCCEEDED(AccessibleObjectFromWindow(focus, static_cast<DWORD>(OBJID_CARET), IID_IAccessible,
                                           reinterpret_cast<void **>(&acc))) && acc) {
    VARIANT self;
    VariantInit(&self);
    self.vt = VT_I4;
    self.lVal = CHILDID_SELF;
    long x = 0, y = 0, w = 0, h = 0;
    if (SUCCEEDED(acc->accLocation(&x, &y, &w, &h, self)) && (x != 0 || y != 0) && h > 0) {
      RECT r{x, y, x + qMax(1L, w), y + h};
      if (logicalRect) *logicalRect = nativeRectToLogical(r);
      found = true;
    }
    acc->Release();
  }
  return found;
#else
  Q_UNUSED(logicalRect);
  return false;
#endif
}

bool focusIsPassword() {
#ifdef _WIN32
  HWND fg = GetForegroundWindow();
  if (!fg) return false;
  GUITHREADINFO gti;
  ZeroMemory(&gti, sizeof(gti));
  gti.cbSize = sizeof(gti);
  const DWORD tid = GetWindowThreadProcessId(fg, nullptr);
  if (!tid || !GetGUIThreadInfo(tid, &gti)) return false;
  HWND focus = gti.hwndFocus ? gti.hwndFocus : fg;
  if (GetWindowLongPtrW(focus, GWL_STYLE) & ES_PASSWORD) {
    wchar_t cls[32] = {0};
    GetClassNameW(focus, cls, 31);
    if (_wcsnicmp(cls, L"Edit", 4) == 0 || wcsstr(cls, L"EDIT") || wcsstr(cls, L"Edit")) return true;
  }
  bool protectedField = false;
  IAccessible *acc = nullptr;
  if (SUCCEEDED(AccessibleObjectFromWindow(focus, static_cast<DWORD>(OBJID_CLIENT), IID_IAccessible,
                                           reinterpret_cast<void **>(&acc))) && acc) {
    VARIANT f;
    VariantInit(&f);
    if (SUCCEEDED(acc->get_accFocus(&f))) {
      IAccessible *target = acc;
      VARIANT child;
      VariantInit(&child);
      child.vt = VT_I4;
      child.lVal = CHILDID_SELF;
      IAccessible *focusedObj = nullptr;
      if (f.vt == VT_DISPATCH && f.pdispVal) {
        if (SUCCEEDED(f.pdispVal->QueryInterface(IID_IAccessible, reinterpret_cast<void **>(&focusedObj))) && focusedObj)
          target = focusedObj;
      } else if (f.vt == VT_I4) {
        child.lVal = f.lVal;
      }
      VARIANT state;
      VariantInit(&state);
      if (SUCCEEDED(target->get_accState(child, &state)) && state.vt == VT_I4)
        protectedField = (state.lVal & STATE_SYSTEM_PROTECTED) != 0;
      VariantClear(&state);
      if (focusedObj) focusedObj->Release();
    }
    VariantClear(&f);
    acc->Release();
  }
  return protectedField;
#else
  return false;
#endif
}

QRect windowRect(quintptr hwnd) {
#ifdef _WIN32
  RECT r;
  if (hwnd && GetWindowRect(reinterpret_cast<HWND>(hwnd), &r)) return nativeRectToLogical(r);
#else
  Q_UNUSED(hwnd);
#endif
  return QRect();
}

void makeNonActivating(QWidget *window) {
  if (!window) return;
  window->setAttribute(Qt::WA_ShowWithoutActivating, true);
#ifdef _WIN32
  HWND h = reinterpret_cast<HWND>(window->winId());
  LONG_PTR ex = GetWindowLongPtrW(h, GWL_EXSTYLE);
  ex |= WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW | WS_EX_TOPMOST;
  ex &= ~static_cast<LONG_PTR>(WS_EX_APPWINDOW);
  SetWindowLongPtrW(h, GWL_EXSTYLE, ex);
  SetWindowPos(h, HWND_TOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_FRAMECHANGED);
#endif
}

void beep(bool start) {
#ifdef _WIN32
  MessageBeep(start ? MB_OK : MB_ICONASTERISK);
#else
  Q_UNUSED(start);
  QApplication::beep();
#endif
}

bool isPackaged() {
#ifdef _WIN32
  static int cached = -1;
  if (cached < 0) {
    cached = 0;
    typedef LONG(WINAPI * GetPkgName)(UINT32 *, PWSTR);
    HMODULE k32 = GetModuleHandleW(L"kernel32.dll");
    auto fn = k32 ? reinterpret_cast<GetPkgName>(reinterpret_cast<void *>(GetProcAddress(k32, "GetCurrentPackageFullName")))
                  : nullptr;
    if (fn) {
      UINT32 len = 0;
      const LONG rc = fn(&len, nullptr);
      /* ERROR_INSUFFICIENT_BUFFER = packaged; APPMODEL_ERROR_NO_PACKAGE
         (15700) = classic install. */
      cached = (rc == ERROR_INSUFFICIENT_BUFFER) ? 1 : 0;
    }
  }
  return cached == 1;
#else
  return qEnvironmentVariableIsSet("MATRAKI_FAKE_PACKAGED");
#endif
}

bool clipboardContentIsPrivate() {
#ifdef _WIN32
  static const UINT exclude = RegisterClipboardFormatW(L"ExcludeClipboardContentFromMonitorProcessing");
  static const UINT viewerIgnore = RegisterClipboardFormatW(L"Clipboard Viewer Ignore");
  static const UINT canInclude = RegisterClipboardFormatW(L"CanIncludeInClipboardHistory");
  if ((exclude && IsClipboardFormatAvailable(exclude)) || (viewerIgnore && IsClipboardFormatAvailable(viewerIgnore))) {
    return true;
  }
  if (canInclude && IsClipboardFormatAvailable(canInclude)) {
    bool deny = false;
    if (OpenClipboard(nullptr)) {
      HANDLE h = GetClipboardData(canInclude);
      if (h) {
        if (const DWORD *v = static_cast<const DWORD *>(GlobalLock(h))) {
          deny = (*v == 0);
          GlobalUnlock(h);
        }
      }
      CloseClipboard();
    }
    return deny;
  }
#endif
  return false;
}

bool modifiersHeld() {
#ifdef _WIN32
  const int keys[] = {VK_CONTROL, VK_MENU, VK_SHIFT, VK_LWIN, VK_RWIN};
  for (int vk : keys) {
    if (GetAsyncKeyState(vk) & 0x8000) return true;
  }
#endif
  return false;
}

bool sendCopyShortcut() {
#ifdef _WIN32
  std::vector<INPUT> inputs;
  releaseStrayModifiers(inputs);
  inputs.push_back(keyInput(VK_CONTROL, 0, 0));
  inputs.push_back(keyInput('C', 0, 0));
  inputs.push_back(keyInput('C', 0, KEYEVENTF_KEYUP));
  inputs.push_back(keyInput(VK_CONTROL, 0, KEYEVENTF_KEYUP));
  return sendAll(inputs);
#elif defined(__APPLE__)
  return false;
#else
  if (QStandardPaths::findExecutable(QStringLiteral("xdotool")).isEmpty()) return false;
  return QProcess::startDetached(QStringLiteral("xdotool"),
                                 {QStringLiteral("key"), QStringLiteral("--clearmodifiers"), QStringLiteral("ctrl+c")});
#endif
}

QString processName(quintptr hwnd) {
#ifdef _WIN32
  if (!hwnd) return QString();
  DWORD pid = 0;
  GetWindowThreadProcessId(reinterpret_cast<HWND>(hwnd), &pid);
  if (!pid) return QString();
  QString name;
  if (HANDLE proc = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, pid)) {
    wchar_t buf[MAX_PATH * 2];
    DWORD len = DWORD(sizeof(buf) / sizeof(buf[0]));
    if (QueryFullProcessImageNameW(proc, 0, buf, &len)) {
      const QString path = QString::fromWCharArray(buf, int(len));
      name = path.mid(path.lastIndexOf(QLatin1Char('\\')) + 1).toLower();
    }
    CloseHandle(proc);
  }
  return name;
#else
  Q_UNUSED(hwnd);
  return QString();
#endif
}

void startupTaskState(std::function<void(int)> done) {
#ifdef _WIN32
  if (isPackaged()) {
    std::thread([done]() {
      const int st = MatraKiStartupTask::state();
      QMetaObject::invokeMethod(qApp, [done, st]() { if (done) done(st); }, Qt::QueuedConnection);
    }).detach();
    return;
  }
#endif
  if (done) done(-1);
}

void setStartupTaskEnabled(bool enable, std::function<void(int)> done) {
#ifdef _WIN32
  if (isPackaged()) {
    std::thread([enable, done]() {
      const int st = MatraKiStartupTask::setEnabled(enable);
      QMetaObject::invokeMethod(qApp, [done, st]() { if (done) done(st); }, Qt::QueuedConnection);
    }).detach();
    return;
  }
#endif
  Q_UNUSED(enable);
  if (done) done(-1);
}

bool microphoneBlockedByPrivacy() {
#ifdef _WIN32
  const QString base = QStringLiteral(
      "\\Software\\Microsoft\\Windows\\CurrentVersion\\CapabilityAccessManager\\ConsentStore\\microphone");
  const QStringList keys = {
      QStringLiteral("HKEY_LOCAL_MACHINE") + base,
      QStringLiteral("HKEY_CURRENT_USER") + base,
      QStringLiteral("HKEY_CURRENT_USER") + base + QStringLiteral("\\NonPackaged"),
  };
  for (const QString &key : keys) {
    QSettings reg(key, QSettings::NativeFormat);
    if (reg.value(QStringLiteral("Value")).toString().compare(QStringLiteral("Deny"), Qt::CaseInsensitive) == 0) {
      return true;
    }
  }
#endif
  return false;
}

void openMicrophonePrivacySettings() {
#ifdef _WIN32
  QDesktopServices::openUrl(QUrl(QStringLiteral("ms-settings:privacy-microphone")));
#endif
}

} // namespace WinIntegration

ForegroundWatcher &ForegroundWatcher::instance() {
  static ForegroundWatcher inst;
  return inst;
}

/* ------------------------------------------------------------------ */
/*  GlobalHotkey                                                       */
/* ------------------------------------------------------------------ */

GlobalHotkey::GlobalHotkey(QObject *parent) : QObject(parent) {
  static int nextId = 0x4D4B; // 'MK'
  id_ = nextId++;
}

GlobalHotkey::~GlobalHotkey() {
  unregisterHotkey();
  if (filterInstalled_ && QCoreApplication::instance()) {
    QCoreApplication::instance()->removeNativeEventFilter(this);
  }
}

bool GlobalHotkey::registerHotkey(unsigned int modifiers, unsigned int virtualKey) {
#ifdef _WIN32
  unregisterHotkey();
  if (!filterInstalled_ && QCoreApplication::instance()) {
    QCoreApplication::instance()->installNativeEventFilter(this);
    filterInstalled_ = true;
  }
  /* A NULL window posts WM_HOTKEY to this (GUI) thread's message queue. */
  registered_ = RegisterHotKey(nullptr, id_, modifiers | MOD_NOREPEAT, virtualKey) != FALSE;
  return registered_;
#else
  Q_UNUSED(modifiers);
  Q_UNUSED(virtualKey);
  return false;
#endif
}

void GlobalHotkey::unregisterHotkey() {
#ifdef _WIN32
  if (registered_) {
    UnregisterHotKey(nullptr, id_);
  }
#endif
  registered_ = false;
}

bool GlobalHotkey::nativeEventFilter(const QByteArray &eventType, void *message, long *result) {
#ifdef _WIN32
  if (!registered_ || !message) return false;
  if (eventType != "windows_generic_MSG" && eventType != "windows_dispatcher_MSG") return false;
  MSG *msg = static_cast<MSG *>(message);
  if (msg->message == WM_HOTKEY && static_cast<int>(msg->wParam) == id_) {
    if (result) *result = 0;
    emit activated();
    return true;
  }
#else
  Q_UNUSED(eventType);
  Q_UNUSED(message);
  Q_UNUSED(result);
#endif
  return false;
}

/* ------------------------------------------------------------------ */
/*  EscapeKeyWatcher                                                   */
/* ------------------------------------------------------------------ */

EscapeKeyWatcher::EscapeKeyWatcher(QObject *parent) : QObject(parent) {}

EscapeKeyWatcher::~EscapeKeyWatcher() { stop(); }

void EscapeKeyWatcher::start() {
  if (active_) return;
  active_ = true;
#ifdef _WIN32
  gEscWatcher = this;
  if (!gEscHook) gEscHook = SetWindowsHookExW(WH_KEYBOARD_LL, escHookProc, GetModuleHandleW(nullptr), 0);
#endif
}

void EscapeKeyWatcher::stop() {
  if (!active_) return;
  active_ = false;
#ifdef _WIN32
  if (gEscHook) {
    UnhookWindowsHookEx(gEscHook);
    gEscHook = nullptr;
  }
  if (gEscWatcher == this) gEscWatcher = nullptr;
#endif
}
