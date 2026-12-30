/*
 *  MatraKi Keyboard — macOS desktop bridge (1.6.3)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Typing engine: MatraKiIM.app (InputMethodKit) in ~/Library/Input Methods,
 *  input source id com.matraki.inputmethod.MatraKi. This file lets the Qt
 *  app switch it on / off (Text Input Sources), send keys to the focused
 *  app (CGEvent; needs System Settings › Privacy & Security › Accessibility),
 *  register system-wide shortcuts (Carbon RegisterEventHotKey, no
 *  permission needed), start at login (LaunchAgent) and turn the top bar /
 *  on-screen keyboard into non-activating floating panels.
 */

#include "PlatformBridge.h"
#include "PlatformKeys.h"

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QHash>
#include <QStandardPaths>
#include <QTextStream>
#include <QTimer>
#include <QWidget>

#import <AppKit/AppKit.h>
#import <ApplicationServices/ApplicationServices.h>
#import <Carbon/Carbon.h>

namespace PlatformBridge {

static NSString *const kMatraKiSource = @"com.matraki.inputmethod.MatraKi";

Session session() { return Session::MacOS; }
QString sessionName() { return QStringLiteral("macOS"); }
bool isWayland() { return false; }
Framework framework() { return Framework::MacOS; }
QString frameworkName() { return QStringLiteral("macOS Input Sources"); }

/* ------------------------------------------------------------------ */
/*  Text Input Sources                                                 */
/* ------------------------------------------------------------------ */

static QString gPreviousSource;

static QString currentSourceId() {
  QString id;
  TISInputSourceRef src = TISCopyCurrentKeyboardInputSource();
  if (src) {
    CFStringRef s = (CFStringRef)TISGetInputSourceProperty(src, kTISPropertyInputSourceID);
    if (s) id = QString::fromNSString((__bridge NSString *)s);
    CFRelease(src);
  }
  return id;
}

static bool isMatraKiId(const QString &id) { return id.startsWith(QString::fromNSString(kMatraKiSource)); }

static TISInputSourceRef findSource(NSString *key, NSString *value, bool includeAll) {
  NSDictionary *filter = @{key : value};
  CFArrayRef list = TISCreateInputSourceList((__bridge CFDictionaryRef)filter, includeAll);
  if (!list) return nullptr;
  TISInputSourceRef found = nullptr;
  const CFIndex n = CFArrayGetCount(list);
  for (CFIndex i = 0; i < n; ++i) {
    TISInputSourceRef s = (TISInputSourceRef)CFArrayGetValueAtIndex(list, i);
    CFBooleanRef selectable = (CFBooleanRef)TISGetInputSourceProperty(s, kTISPropertyInputSourceIsSelectCapable);
    if (selectable && CFBooleanGetValue(selectable)) {
      found = (TISInputSourceRef)CFRetain(s);
      break;
    }
  }
  CFRelease(list);
  return found;
}

static bool matraKiInstalled() {
  TISInputSourceRef s = findSource((__bridge NSString *)kTISPropertyBundleID, kMatraKiSource, true);
  if (s) CFRelease(s);
  return s != nullptr;
}

bool imeControlAvailable() { return true; }

void queryImeActive(QObject *context, std::function<void(int)> done) {
  Q_UNUSED(context);
  if (!done) return;
  const QString id = currentSourceId();
  if (id.isEmpty()) {
    done(-1);
    return;
  }
  if (!isMatraKiId(id)) gPreviousSource = id;
  done(isMatraKiId(id) ? 1 : 0);
}

bool setImeActive(bool on) {
  TISInputSourceRef target = nullptr;
  if (on) {
    target = findSource((__bridge NSString *)kTISPropertyBundleID, kMatraKiSource, false);
    if (!target) {
      /* Installed but not added in System Settings › Keyboard › Input
         Sources: enable it once, then select it. */
      TISInputSourceRef any = findSource((__bridge NSString *)kTISPropertyBundleID, kMatraKiSource, true);
      if (any) {
        TISEnableInputSource(any);
        CFRelease(any);
        target = findSource((__bridge NSString *)kTISPropertyBundleID, kMatraKiSource, false);
      }
    }
  } else {
    if (!gPreviousSource.isEmpty())
      target = findSource((__bridge NSString *)kTISPropertyInputSourceID, gPreviousSource.toNSString(), false);
    if (!target) target = findSource((__bridge NSString *)kTISPropertyInputSourceID, @"com.apple.keylayout.ABC", false);
    if (!target) target = findSource((__bridge NSString *)kTISPropertyInputSourceID, @"com.apple.keylayout.US", false);
  }
  if (!target) return false;
  const OSStatus st = TISSelectInputSource(target);
  CFRelease(target);
  return st == noErr;
}

void reloadEngine() {
  /* MatraKiIM reads the layout from com.matraki.Keyboard whenever it is
     activated; nothing to poke. */
}

QString setupHint() {
  if (!matraKiInstalled())
    return QStringLiteral("মাত্রা-কী ইনপুট মেথড যোগ করা নেই — ডিস্কের «Install MatraKi Input Method» চালান, তারপর "
                          "System Settings › Keyboard › Input Sources › + › Bengali › MatraKi।");
  return QString();
}

/* ------------------------------------------------------------------ */
/*  Keys and text (CGEvent)                                            */
/* ------------------------------------------------------------------ */

bool keySendingAllowed(bool prompt) {
  if (prompt) {
    NSDictionary *opts = @{(__bridge NSString *)kAXTrustedCheckOptionPrompt : @YES};
    return AXIsProcessTrustedWithOptions((__bridge CFDictionaryRef)opts);
  }
  return AXIsProcessTrusted();
}

QString keySenderName() { return keySendingAllowed(false) ? QStringLiteral("CGEvent") : QString(); }

bool secureInputActive() { return IsSecureEventInputEnabled(); }

static bool postKey(int keycode, CGEventFlags flags, int repeat) {
  static bool asked = false;
  if (!keySendingAllowed(!asked)) {
    asked = true;
    return false;
  }
  CGEventSourceRef src = CGEventSourceCreate(kCGEventSourceStateHIDSystemState);
  for (int i = 0; i < qMax(1, repeat); ++i) {
    CGEventRef down = CGEventCreateKeyboardEvent(src, CGKeyCode(keycode), true);
    CGEventRef up = CGEventCreateKeyboardEvent(src, CGKeyCode(keycode), false);
    CGEventSetFlags(down, flags);
    CGEventSetFlags(up, flags);
    CGEventPost(kCGHIDEventTap, down);
    CGEventPost(kCGHIDEventTap, up);
    CFRelease(down);
    CFRelease(up);
  }
  if (src) CFRelease(src);
  return true;
}

static bool sendKeyImpl(unsigned int vk, bool shift, bool ctrl, bool alt, bool super, int repeat) {
  const PlatformKeys::KeyCodes *k = PlatformKeys::find(vk);
  if (!k || k->mac < 0) return false;
  CGEventFlags flags = 0;
  if (shift) flags |= kCGEventFlagMaskShift;
  if (ctrl) flags |= kCGEventFlagMaskControl;
  if (alt) flags |= kCGEventFlagMaskAlternate;
  if (super) flags |= kCGEventFlagMaskCommand;
  return postKey(k->mac, flags, repeat);
}

bool sendKey(unsigned int vk, bool shift, bool ctrl, bool alt, bool super) {
  return sendKeyImpl(vk, shift, ctrl, alt, super, 1);
}

bool sendKeyRepeat(unsigned int vk, int count) { return count <= 0 || sendKeyImpl(vk, false, false, false, false, count); }

/* Text goes through the clipboard (WinIntegration): Unicode key events
   would pass through MatraKiIM again. */
bool typeText(const QString &text) { return text.isEmpty(); }

bool sendPaste() { return sendKeyImpl(0x56, false, false, false, true, 1); }  // Cmd+V
bool sendCopy() { return sendKeyImpl(0x43, false, false, false, true, 1); }   // Cmd+C

/* ------------------------------------------------------------------ */
/*  Hot keys (Carbon)                                                  */
/* ------------------------------------------------------------------ */

namespace {
struct MacHotkey {
  EventHotKeyRef ref = nullptr;
  std::function<void()> cb;
};
QHash<int, MacHotkey> &hotkeys() {
  static QHash<int, MacHotkey> h;
  return h;
}
int gNextHotkey = 1;

OSStatus hotkeyHandler(EventHandlerCallRef, EventRef event, void *) {
  EventHotKeyID hk;
  if (GetEventParameter(event, kEventParamDirectObject, typeEventHotKeyID, nullptr, sizeof(hk), nullptr, &hk) != noErr)
    return eventNotHandledErr;
  auto it = hotkeys().constFind(int(hk.id));
  if (it == hotkeys().constEnd() || !it->cb) return eventNotHandledErr;
  auto cb = it->cb;
  QTimer::singleShot(0, [cb]() { cb(); });
  return noErr;
}

void ensureHandler() {
  static bool installed = false;
  if (installed) return;
  installed = true;
  EventTypeSpec spec = {kEventClassKeyboard, kEventHotKeyPressed};
  InstallApplicationEventHandler(&hotkeyHandler, 1, &spec, nullptr, nullptr);
}
}  // namespace

bool hotkeysSupported() { return true; }

int registerHotkey(unsigned int mods, unsigned int vk, std::function<void()> activated) {
  const PlatformKeys::KeyCodes *k = PlatformKeys::find(vk);
  if (!k || k->mac < 0) return 0;
  ensureHandler();
  UInt32 m = 0;
  if (mods & 0x1) m |= optionKey;
  if (mods & 0x2) m |= controlKey;
  if (mods & 0x4) m |= shiftKey;
  if (mods & 0x8) m |= cmdKey;
  const int id = gNextHotkey++;
  EventHotKeyID hkid;
  hkid.signature = 'MtrK';
  hkid.id = UInt32(id);
  EventHotKeyRef ref = nullptr;
  if (RegisterEventHotKey(UInt32(k->mac), m, hkid, GetApplicationEventTarget(), 0, &ref) != noErr || !ref) return 0;
  hotkeys().insert(id, MacHotkey{ref, std::move(activated)});
  return id;
}

void unregisterHotkey(int id) {
  if (!hotkeys().contains(id)) return;
  MacHotkey h = hotkeys().take(id);
  if (h.ref) UnregisterEventHotKey(h.ref);
}

/* ------------------------------------------------------------------ */
/*  Start at login (LaunchAgent)                                       */
/* ------------------------------------------------------------------ */

static QString agentPath() { return QDir::homePath() + QStringLiteral("/Library/LaunchAgents/com.matraki.keyboard.plist"); }

bool autoStartSupported() { return true; }
bool isAutoStartEnabled() { return QFileInfo::exists(agentPath()); }

bool setAutoStart(bool enabled) {
  const QString path = agentPath();
  if (!enabled) return !QFileInfo::exists(path) || QFile::remove(path);
  QDir().mkpath(QFileInfo(path).absolutePath());
  QFile f(path);
  if (!f.open(QIODevice::WriteOnly | QIODevice::Truncate)) return false;
  QString exe = QCoreApplication::applicationFilePath().toHtmlEscaped();
  QTextStream s(&f);
  s.setCodec("UTF-8");
  s << "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
       "<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n"
       "<plist version=\"1.0\"><dict>\n"
       "<key>Label</key><string>com.matraki.keyboard</string>\n"
       "<key>ProgramArguments</key><array><string>"
    << exe
    << "</string><string>--autostart</string></array>\n"
       "<key>RunAtLoad</key><true/>\n"
       "<key>ProcessType</key><string>Interactive</string>\n"
       "</dict></plist>\n";
  return true;
}

/* ------------------------------------------------------------------ */
/*  Floating panels                                                    */
/* ------------------------------------------------------------------ */

void makeFloatingPanel(QWidget *window) {
  if (!window) return;
  NSView *view = (__bridge NSView *)reinterpret_cast<void *>(window->winId());
  NSWindow *w = view ? [view window] : nil;
  if (!w) return;
  if ([w isKindOfClass:[NSPanel class]]) {
    NSPanel *p = (NSPanel *)w;
    [p setStyleMask:[p styleMask] | NSWindowStyleMaskNonactivatingPanel];
    [p setBecomesKeyOnlyIfNeeded:YES];
    [p setFloatingPanel:YES];
  }
  [w setHidesOnDeactivate:NO];
  [w setLevel:NSFloatingWindowLevel];
  [w setCollectionBehavior:[w collectionBehavior] | NSWindowCollectionBehaviorCanJoinAllSpaces |
                           NSWindowCollectionBehaviorFullScreenAuxiliary | NSWindowCollectionBehaviorIgnoresCycle];
}

}  // namespace PlatformBridge
