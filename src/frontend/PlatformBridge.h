/*
 *  MatraKi Keyboard — Linux and macOS desktop bridge (1.6.3)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  On Windows MatraKi is its own keyboard engine (WinInputEngine). On Linux
 *  the typing engine is the fcitx5 add-on (or the IBus engine) and on macOS
 *  the InputMethodKit engine; the Qt app (top bar, on-screen keyboard,
 *  settings, voice typing, tools) talks to them through this bridge:
 *
 *    - which display session we are on (X11, Wayland, macOS),
 *    - is the MatraKi input method active, switch it on / off
 *      (fcitx5 D-Bus controller, `ibus engine`, macOS Text Input Sources),
 *    - send a key or a piece of text to the app the user types in
 *      (X11: XTest; Wayland: wtype / ydotool when installed;
 *      macOS: CGEvent, needs the Accessibility permission),
 *    - system-wide shortcuts (X11: XGrabKey; macOS: Carbon hot keys;
 *      Wayland: none — the desktop's own shortcut runs `matraki-gui --voice` …),
 *    - start at login (XDG autostart / LaunchAgent).
 *
 *  Windows builds compile this file to stubs; WinIntegration keeps its
 *  Win32 code.
 */

#ifndef MATRAKI_PLATFORMBRIDGE_H
#define MATRAKI_PLATFORMBRIDGE_H

#include <QObject>
#include <QString>
#include <functional>

class QWidget;

namespace PlatformBridge {

enum class Session { Windows, MacOS, X11, Wayland, Other };

Session session();
/* "Windows", "macOS", "X11", "Wayland (XWayland)" … for Settings › About. */
QString sessionName();
/* Wayland session (the app itself then runs on XWayland, see main.cpp). */
bool isWayland();

/* ---- input method control ---- */

enum class Framework { None, Fcitx5, IBus, MacOS, Windows };
Framework framework();
QString frameworkName();

/* Can the top bar switch Bangla / English and show the real state? */
bool imeControlAvailable();
/* Async state query: @done(1) MatraKi active, 0 another IM / English,
   -1 unknown. Runs on the GUI thread. */
void queryImeActive(QObject *context, std::function<void(int)> done);
/* Switch MatraKi on (Bangla) or back to the previous / English source. */
bool setImeActive(bool on);
/* Ask the engine to reload its settings now (fcitx5 ReloadAddonConfig). */
void reloadEngine();
/* One line for Settings / the welcome page when the engine is missing or
   not added yet (empty when everything is set up). */
QString setupHint();

/* ---- sending keys and text to the focused app ---- */

/* Win32 VK code of a US-position key (letters, digits, OEM punctuation,
   Backspace, Tab, Enter, Space, arrows, F-keys). */
bool sendKey(unsigned int vk, bool shift, bool ctrl = false, bool alt = false, bool super = false);
bool sendKeyRepeat(unsigned int vk, int count);
/* Text into the focused control (Unicode). */
bool typeText(const QString &text);
/* Ctrl+V / Cmd+V and Ctrl+C / Cmd+C. */
bool sendPaste();
bool sendCopy();
/* What sendKey/typeText use right now, for Settings › About and the docs:
   "XTest", "xdotool", "wtype", "ydotool", "CGEvent", or "" (none). */
QString keySenderName();
/* macOS: the Accessibility permission CGEvent needs (prompts once). */
bool keySendingAllowed(bool prompt);

/* ---- password fields ---- */
/* macOS: secure event input is on (a password field has focus). */
bool secureInputActive();

/* ---- system-wide shortcuts ---- */
/* @mods are the Win32 MOD_* flags (Alt 1, Ctrl 2, Shift 4, Win/Cmd 8).
   Returns an id > 0, or 0 when the platform cannot grab it (Wayland) or
   another program owns it. */
int registerHotkey(unsigned int mods, unsigned int vk, std::function<void()> activated);
void unregisterHotkey(int id);
bool hotkeysSupported();

/* ---- start at login ---- */
bool autoStartSupported();
bool isAutoStartEnabled();
bool setAutoStart(bool enabled);

/* ---- windows ---- */
/* Top bar / OSK / pill: never take focus, float above other windows and
   follow the user across workspaces / Spaces. */
void makeFloatingPanel(QWidget *window);

}  // namespace PlatformBridge

#endif  // MATRAKI_PLATFORMBRIDGE_H
