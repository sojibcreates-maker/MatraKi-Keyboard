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
#include <QRect>
#include <QString>
#include <QtGlobal>
#include <functional>

class QWidget;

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

/* Marker put in KEYBDINPUT::dwExtraInfo of every key MatraKi synthesizes
   for voice typing, so the phonetic keyboard hook never re-processes it. */
constexpr quintptr kInjectedMarker = 0x4D4B5654; // 'MKVT'

/* Type @text into the focused control of the foreground window with
   Unicode key events (KEYEVENTF_UNICODE; Bangla, emoji / surrogate pairs;
   "\n" becomes Enter). The clipboard is not touched. Linux: xdotool type.
   Returns false when the target rejected the events (e.g. an elevated app). */
bool typeUnicodeText(const QString &text);

/* Same text through the clipboard + Ctrl+V; the previous clipboard text is
   restored afterwards. For apps that ignore injected Unicode. */
bool pasteTextPreservingClipboard(const QString &text);

/* Press Backspace @count times (voice command "delete that"). */
bool sendBackspaces(int count);

/* Caret rectangle of the focused control in the foreground window, in Qt
   logical (device independent) screen coordinates. Uses GetGUIThreadInfo,
   then the accessibility caret (Chrome, Edge, Word, Electron apps). */
bool caretRect(QRect *logicalRect);

/* 1.6.0: is the focused control of the foreground window a password
   field? Edit controls with ES_PASSWORD, and the accessibility state
   "protected" (browsers, UWP, Electron). Unknown counts as "no", so call
   sites that must never leak treat the online features as opt-in on top.
   GUI thread only (may ask the other app through accessibility). */
bool focusIsPassword();

/* Logical geometry of a window (falls back to an empty rect). */
QRect windowRect(quintptr hwnd);

/* Make a Qt top-level never take activation / focus when shown or clicked
   (WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW | WS_EX_TOPMOST). */
void makeNonActivating(QWidget *window);

/* Short audible cue (MessageBeep on Windows, QApplication::beep elsewhere). */
void beep(bool start);

/* ---- 1.4.0 ---- */

/* True when MatraKi runs from an MSIX package (Microsoft Store build):
   GetCurrentPackageFullName succeeds. The Store updates the app and the
   HKCU Run key is ignored there, so the self-updater is off and "start
   with Windows" uses the package's StartupTask instead. */
bool isPackaged();

/* Start-with-Windows for the packaged build (StartupTask "MatraKiStartup").
   State: 0 disabled, 1 disabled by user (Task Manager), 2 enabled,
   3 disabled by policy, 4 enabled by policy, -1 unavailable. The request
   may show a Windows consent prompt; @done runs on the GUI thread. */
void startupTaskState(std::function<void(int)> done);
void setStartupTaskEnabled(bool enable, std::function<void(int)> done);

/* Is the current clipboard content flagged as private by its owner
   (password managers: ExcludeClipboardContentFromMonitorProcessing,
   CanIncludeInClipboardHistory = 0, Clipboard Viewer Ignore)? */
bool clipboardContentIsPrivate();

/* Any of Ctrl / Alt / Shift / Win still physically held? */
bool modifiersHeld();

/* Synthesize Ctrl+C (copy the selection of the foreground app). */
bool sendCopyShortcut();

/* Executable name (lower case, e.g. "chrome.exe") of the process owning
   @hwnd, empty when unknown. */
QString processName(quintptr hwnd);

/* Microphone privacy (Windows Settings -> Privacy -> Microphone). */
bool microphoneBlockedByPrivacy();
void openMicrophonePrivacySettings();

} // namespace WinIntegration

/**
 * Emits foregroundChanged() whenever another application's window becomes
 * the foreground window (EVENT_SYSTEM_FOREGROUND, no polling). Windows
 * only; startForegroundTracking() must be running.
 */
class ForegroundWatcher : public QObject {
  Q_OBJECT
public:
  static ForegroundWatcher &instance();
  void notify(quintptr hwnd) { emit foregroundChanged(hwnd); }

signals:
  void foregroundChanged(quintptr hwnd);

private:
  ForegroundWatcher() = default;
};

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
  int platformId_ = 0;  // Linux / macOS (PlatformBridge)
  bool registered_ = false;
  bool filterInstalled_ = false;
};

/**
 * Watches the Esc key system-wide while voice typing listens (low-level
 * keyboard hook installed only between start() and stop()). Esc is
 * swallowed so it does not also close a dialog in the target app.
 */
class EscapeKeyWatcher : public QObject {
  Q_OBJECT
public:
  explicit EscapeKeyWatcher(QObject *parent = nullptr);
  ~EscapeKeyWatcher() override;
  void start();
  void stop();
  bool isActive() const { return active_; }
  void notifyPressed() { emit pressed(); }

signals:
  void pressed();

private:
  bool active_ = false;
};

#endif // WININTEGRATION_H
