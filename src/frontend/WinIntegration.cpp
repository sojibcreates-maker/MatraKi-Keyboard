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

#include <QCoreApplication>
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
  if (pid != GetCurrentProcessId()) gLastExternal = hwnd;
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
