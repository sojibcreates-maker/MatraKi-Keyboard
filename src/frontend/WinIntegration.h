/*
 *  MatraKi Keyboard — Desktop integration helpers (Windows first)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Every function compiles on all platforms. On Linux / macOS the Windows
 *  only features simply report "not supported" and do nothing, so callers
 *  need no #ifdefs of their own.
 */

#ifndef WININTEGRATION_H
#define WININTEGRATION_H

#include <QAbstractNativeEventFilter>
#include <QObject>
#include <QtGlobal>

namespace WinIntegration {

/* Start with Windows (HKCU\Software\Microsoft\Windows\CurrentVersion\Run). */
bool autoStartSupported();
bool isAutoStartEnabled();
bool setAutoStart(bool enabled);

/* Foreground window helpers used by voice typing to paste into the app the
   user was working in. Window handles are carried as opaque integers. */
quintptr foregroundWindow();
bool isOwnWindow(quintptr hwnd);
bool isValidWindow(quintptr hwnd);
bool activateWindow(quintptr hwnd);

/* Track the last foreground window that belongs to another application
   (SetWinEventHook, no polling). Voice typing pastes there. */
void startForegroundTracking();
void stopForegroundTracking();
quintptr lastExternalWindow();

/* Synthesize Ctrl+V into the foreground window (SendInput on Windows,
   xdotool on Linux). Returns false when no injector is available. */
bool sendPasteShortcut();

/* Microphone privacy (Windows Settings -> Privacy -> Microphone). */
bool microphoneBlockedByPrivacy();
void openMicrophonePrivacySettings();

} // namespace WinIntegration

/**
 * A system-wide hotkey. On Windows it uses RegisterHotKey and listens for
 * WM_HOTKEY through a native event filter. Elsewhere registration fails
 * gracefully and the object stays inert.
 */
class GlobalHotkey : public QObject, public QAbstractNativeEventFilter {
  Q_OBJECT
public:
  /* Modifier flags mirror the Win32 MOD_* values. */
  enum Modifier { Alt = 0x0001, Control = 0x0002, Shift = 0x0004, Win = 0x0008 };

  explicit GlobalHotkey(QObject *parent = nullptr);
  ~GlobalHotkey() override;

  /* virtualKey is a Win32 VK_* code (0x20 = VK_SPACE). */
  bool registerHotkey(unsigned int modifiers, unsigned int virtualKey);
  void unregisterHotkey();
  bool isRegistered() const { return registered_; }

  bool nativeEventFilter(const QByteArray &eventType, void *message, long *result) override;

signals:
  void activated();

private:
  int id_ = 0;
  bool registered_ = false;
  bool filterInstalled_ = false;
};

#endif // WININTEGRATION_H
