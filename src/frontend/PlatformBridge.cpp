/*
 *  MatraKi Keyboard — Linux desktop bridge (1.6.3); Windows gets stubs.
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  macOS lives in PlatformBridgeMac.mm.
 */

#include "PlatformBridge.h"

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QGuiApplication>
#include <QHash>
#include <QPointer>
#include <QProcess>
#include <QSocketNotifier>
#include <QStandardPaths>
#include <QTextStream>
#include <QTimer>
#include <QWidget>

#if !defined(_WIN32) && !defined(__APPLE__)
#define MATRAKI_LINUX_BRIDGE 1
#include "PlatformKeys.h"
#include <QDBusConnection>
#include <QDBusConnectionInterface>
#include <QDBusInterface>
#include <QDBusPendingCallWatcher>
#include <QDBusPendingReply>
#ifdef MATRAKI_HAVE_X11
#include <X11/Xatom.h>
#include <X11/Xlib.h>
#include <X11/Xutil.h>
#include <X11/extensions/XTest.h>
/* Xlib macros that collide with Qt / std names. */
#undef None
#undef Bool
#undef Status
#undef KeyPress
#undef KeyRelease
#undef FocusIn
#undef FocusOut
#undef Always
#undef Success
#endif
#endif

namespace PlatformBridge {

#if defined(_WIN32)

Session session() { return Session::Windows; }
QString sessionName() { return QStringLiteral("Windows"); }
bool isWayland() { return false; }
Framework framework() { return Framework::Windows; }
QString frameworkName() { return QStringLiteral("MatraKi (Windows)"); }
bool imeControlAvailable() { return false; }
void queryImeActive(QObject *, std::function<void(int)> done) {
  if (done) done(-1);
}
bool setImeActive(bool) { return false; }
void reloadEngine() {}
QString setupHint() { return QString(); }
bool sendKey(unsigned int, bool, bool, bool, bool) { return false; }
bool sendKeyRepeat(unsigned int, int) { return false; }
bool typeText(const QString &) { return false; }
bool sendPaste() { return false; }
bool sendCopy() { return false; }
QString keySenderName() { return QStringLiteral("SendInput"); }
bool keySendingAllowed(bool) { return true; }
bool secureInputActive() { return false; }
int registerHotkey(unsigned int, unsigned int, std::function<void()>) { return 0; }
void unregisterHotkey(int) {}
bool hotkeysSupported() { return false; }
bool autoStartSupported() { return false; }
bool isAutoStartEnabled() { return false; }
bool setAutoStart(bool) { return false; }
void makeFloatingPanel(QWidget *) {}

#elif defined(MATRAKI_LINUX_BRIDGE)

/* ------------------------------------------------------------------ */
/*  Session                                                            */
/* ------------------------------------------------------------------ */

bool isWayland() {
  return qEnvironmentVariable("XDG_SESSION_TYPE").compare(QLatin1String("wayland"), Qt::CaseInsensitive) == 0 ||
         !qEnvironmentVariableIsEmpty("WAYLAND_DISPLAY");
}

Session session() {
  if (isWayland()) return Session::Wayland;
  if (!qEnvironmentVariableIsEmpty("DISPLAY")) return Session::X11;
  return Session::Other;
}

QString sessionName() {
  switch (session()) {
    case Session::Wayland:
      return QGuiApplication::platformName() == QLatin1String("xcb") ? QStringLiteral("Wayland (XWayland)")
                                                                      : QStringLiteral("Wayland");
    case Session::X11: return QStringLiteral("X11");
    default: return QStringLiteral("Linux");
  }
}

static bool hasExe(const char *name) { return !QStandardPaths::findExecutable(QString::fromLatin1(name)).isEmpty(); }

/* ------------------------------------------------------------------ */
/*  X11 connection (XTest, hot keys, window state)                     */
/* ------------------------------------------------------------------ */

#ifdef MATRAKI_HAVE_X11
static Display *xdpy() {
  static Display *dpy = nullptr;
  static bool tried = false;
  if (!tried) {
    tried = true;
    if (!qEnvironmentVariableIsEmpty("DISPLAY")) dpy = XOpenDisplay(nullptr);
    if (dpy) {
      int ev = 0, err = 0, maj = 0, min = 0;
      if (!XTestQueryExtension(dpy, &ev, &err, &maj, &min)) {
        qWarning("MatraKi: the X server has no XTEST extension; on-screen keyboard typing is off");
      }
    }
  }
  return dpy;
}

static bool xtestAvailable() {
  Display *d = xdpy();
  if (!d) return false;
  int ev = 0, err = 0, maj = 0, min = 0;
  return XTestQueryExtension(d, &ev, &err, &maj, &min);
}

static void xKey(Display *d, unsigned long keysym, bool down) {
  const KeyCode kc = XKeysymToKeycode(d, keysym);
  if (kc) XTestFakeKeyEvent(d, kc, down ? 1 : 0, 0);
}

static bool xSend(unsigned long keysym, bool shift, bool ctrl, bool alt, bool super, int repeat = 1) {
  Display *d = xdpy();
  if (!d || !xtestAvailable()) return false;
  if (!XKeysymToKeycode(d, keysym)) return false;
  if (ctrl) xKey(d, PlatformKeys::kXkControlL, true);
  if (alt) xKey(d, PlatformKeys::kXkAltL, true);
  if (super) xKey(d, PlatformKeys::kXkSuperL, true);
  if (shift) xKey(d, PlatformKeys::kXkShiftL, true);
  for (int i = 0; i < qMax(1, repeat); ++i) {
    xKey(d, keysym, true);
    xKey(d, keysym, false);
  }
  if (shift) xKey(d, PlatformKeys::kXkShiftL, false);
  if (super) xKey(d, PlatformKeys::kXkSuperL, false);
  if (alt) xKey(d, PlatformKeys::kXkAltL, false);
  if (ctrl) xKey(d, PlatformKeys::kXkControlL, false);
  XFlush(d);
  return true;
}
#endif

/* ------------------------------------------------------------------ */
/*  Input method control                                               */
/* ------------------------------------------------------------------ */

static const char *kFcitxService = "org.fcitx.Fcitx5";
static const char *kFcitxPath = "/controller";
static const char *kFcitxIface = "org.fcitx.Fcitx.Controller1";
static const char *kFcitxIm = "matraki";
static const char *kIbusEngine = "MatraKi";

static bool fcitxRunning() {
  QDBusConnectionInterface *bus = QDBusConnection::sessionBus().interface();
  return bus && bus->isServiceRegistered(QString::fromLatin1(kFcitxService)).value();
}

static bool ibusUsable() {
  if (!hasExe("ibus")) return false;
  const QString im = qEnvironmentVariable("QT_IM_MODULE") + qEnvironmentVariable("GTK_IM_MODULE") +
                     qEnvironmentVariable("XMODIFIERS");
  return im.contains(QLatin1String("ibus"), Qt::CaseInsensitive);
}

Framework framework() {
  if (fcitxRunning()) return Framework::Fcitx5;
  if (ibusUsable()) return Framework::IBus;
  return Framework::None;
}

QString frameworkName() {
  switch (framework()) {
    case Framework::Fcitx5: return QStringLiteral("fcitx5");
    case Framework::IBus: return QStringLiteral("IBus");
    default: return QString();
  }
}

bool imeControlAvailable() { return framework() != Framework::None; }

static QString gIbusPrevious;

void queryImeActive(QObject *context, std::function<void(int)> done) {
  if (!done) return;
  const Framework fw = framework();
  if (fw == Framework::Fcitx5) {
    QDBusMessage msg = QDBusMessage::createMethodCall(QString::fromLatin1(kFcitxService), QString::fromLatin1(kFcitxPath),
                                                      QString::fromLatin1(kFcitxIface), QStringLiteral("CurrentInputMethod"));
    auto *w = new QDBusPendingCallWatcher(QDBusConnection::sessionBus().asyncCall(msg, 1500), context);
    QObject::connect(w, &QDBusPendingCallWatcher::finished, context, [done](QDBusPendingCallWatcher *call) {
      QDBusPendingReply<QString> r = *call;
      call->deleteLater();
      if (r.isError()) {
        done(-1);
        return;
      }
      done(r.value() == QLatin1String(kFcitxIm) ? 1 : 0);
    });
    return;
  }
  if (fw == Framework::IBus) {
    auto *p = new QProcess(context);
    QObject::connect(p, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished), context,
                     [p, done](int code, QProcess::ExitStatus) {
                       const QString name = QString::fromUtf8(p->readAllStandardOutput()).trimmed();
                       p->deleteLater();
                       if (code != 0 || name.isEmpty()) {
                         done(-1);
                         return;
                       }
                       if (name != QLatin1String(kIbusEngine)) gIbusPrevious = name;
                       done(name == QLatin1String(kIbusEngine) ? 1 : 0);
                     });
    p->start(QStringLiteral("ibus"), {QStringLiteral("engine")});
    return;
  }
  done(-1);
}

bool setImeActive(bool on) {
  const Framework fw = framework();
  if (fw == Framework::Fcitx5) {
    QDBusMessage msg =
        on ? QDBusMessage::createMethodCall(QString::fromLatin1(kFcitxService), QString::fromLatin1(kFcitxPath),
                                            QString::fromLatin1(kFcitxIface), QStringLiteral("SetCurrentIM"))
           : QDBusMessage::createMethodCall(QString::fromLatin1(kFcitxService), QString::fromLatin1(kFcitxPath),
                                            QString::fromLatin1(kFcitxIface), QStringLiteral("Deactivate"));
    if (on) msg << QString::fromLatin1(kFcitxIm);
    return QDBusConnection::sessionBus().send(msg);
  }
  if (fw == Framework::IBus) {
    const QString target = on ? QString::fromLatin1(kIbusEngine)
                              : (gIbusPrevious.isEmpty() ? QStringLiteral("xkb:us::eng") : gIbusPrevious);
    return QProcess::startDetached(QStringLiteral("ibus"), {QStringLiteral("engine"), target});
  }
  return false;
}

void reloadEngine() {
  if (framework() != Framework::Fcitx5) return;
  /* The add-on also re-reads ~/.config/MatraKi/Keyboard.conf by itself
     (file time, every few seconds); this only makes it immediate. */
  QDBusMessage msg = QDBusMessage::createMethodCall(QString::fromLatin1(kFcitxService), QString::fromLatin1(kFcitxPath),
                                                    QString::fromLatin1(kFcitxIface), QStringLiteral("ReloadAddonConfig"));
  msg << QString::fromLatin1(kFcitxIm);
  QDBusConnection::sessionBus().send(msg);
}

static bool fcitxAddonInstalled() {
  const QStringList dirs = QStandardPaths::standardLocations(QStandardPaths::GenericDataLocation);
  for (const QString &d : dirs) {
    if (QFileInfo::exists(d + QStringLiteral("/fcitx5/addon/matraki.conf"))) return true;
  }
  return QFileInfo::exists(QStringLiteral("/usr/share/fcitx5/addon/matraki.conf"));
}

QString setupHint() {
  switch (framework()) {
    case Framework::Fcitx5:
      if (!fcitxAddonInstalled())
        return QStringLiteral("মাত্রা-কী টাইপিং ইঞ্জিন ইনস্টল নেই — .deb / .rpm প্যাকেজটি ইনস্টল করুন, তারপর fcitx5 আবার চালু করুন।");
      return QString();
    case Framework::IBus: return QString();
    default:
      return QStringLiteral("কোনো ইনপুট মেথড (fcitx5 বা IBus) চলছে না — fcitx5 চালু করে «MatraKi» যোগ করুন।");
  }
}

/* ------------------------------------------------------------------ */
/*  Keys and text                                                      */
/* ------------------------------------------------------------------ */

static QString waylandSender() {
  if (hasExe("wtype")) return QStringLiteral("wtype");
  if (hasExe("ydotool")) return QStringLiteral("ydotool");
  return QString();
}

QString keySenderName() {
  if (isWayland()) {
    const QString w = waylandSender();
    if (!w.isEmpty()) return w;
#ifdef MATRAKI_HAVE_X11
    if (xtestAvailable()) return QStringLiteral("XTest (XWayland apps only)");
#endif
    return QString();
  }
#ifdef MATRAKI_HAVE_X11
  if (xtestAvailable()) return QStringLiteral("XTest");
#endif
  if (hasExe("xdotool")) return QStringLiteral("xdotool");
  return QString();
}

bool keySendingAllowed(bool) { return !keySenderName().isEmpty(); }
bool secureInputActive() { return false; }

static bool waylandKey(const PlatformKeys::KeyCodes *k, bool shift, bool ctrl, bool alt, bool super, int repeat) {
  const QString tool = waylandSender();
  if (tool == QLatin1String("wtype")) {
    QStringList args;
    if (ctrl) args << QStringLiteral("-M") << QStringLiteral("ctrl");
    if (alt) args << QStringLiteral("-M") << QStringLiteral("alt");
    if (super) args << QStringLiteral("-M") << QStringLiteral("logo");
    if (shift) args << QStringLiteral("-M") << QStringLiteral("shift");
    for (int i = 0; i < qMax(1, repeat); ++i) args << QStringLiteral("-k") << QString::fromLatin1(k->name);
    if (shift) args << QStringLiteral("-m") << QStringLiteral("shift");
    if (super) args << QStringLiteral("-m") << QStringLiteral("logo");
    if (alt) args << QStringLiteral("-m") << QStringLiteral("alt");
    if (ctrl) args << QStringLiteral("-m") << QStringLiteral("ctrl");
    return QProcess::startDetached(QStringLiteral("wtype"), args);
  }
  if (tool == QLatin1String("ydotool")) {
    /* ydotool >= 1.0: "key <evdev code>:<1|0> …" (needs ydotoold). */
    QStringList args{QStringLiteral("key")};
    auto mod = [&args](int code, bool down) { args << QStringLiteral("%1:%2").arg(code).arg(down ? 1 : 0); };
    if (ctrl) mod(PlatformKeys::kEvCtrl, true);
    if (alt) mod(PlatformKeys::kEvAlt, true);
    if (super) mod(PlatformKeys::kEvMeta, true);
    if (shift) mod(PlatformKeys::kEvShift, true);
    for (int i = 0; i < qMax(1, repeat); ++i) {
      mod(k->evdev, true);
      mod(k->evdev, false);
    }
    if (shift) mod(PlatformKeys::kEvShift, false);
    if (super) mod(PlatformKeys::kEvMeta, false);
    if (alt) mod(PlatformKeys::kEvAlt, false);
    if (ctrl) mod(PlatformKeys::kEvCtrl, false);
    return QProcess::startDetached(QStringLiteral("ydotool"), args);
  }
  return false;
}

static bool sendKeyImpl(unsigned int vk, bool shift, bool ctrl, bool alt, bool super, int repeat) {
  const PlatformKeys::KeyCodes *k = PlatformKeys::find(vk);
  if (!k) return false;
  if (isWayland() && waylandKey(k, shift, ctrl, alt, super, repeat)) return true;
#ifdef MATRAKI_HAVE_X11
  if (xSend(k->keysym, shift, ctrl, alt, super, repeat)) return true;
#endif
  if (hasExe("xdotool")) {
    QString combo;
    if (ctrl) combo += QStringLiteral("ctrl+");
    if (alt) combo += QStringLiteral("alt+");
    if (super) combo += QStringLiteral("super+");
    if (shift) combo += QStringLiteral("shift+");
    combo += QString::fromLatin1(k->name);
    return QProcess::startDetached(QStringLiteral("xdotool"), {QStringLiteral("key"), QStringLiteral("--clearmodifiers"),
                                                               QStringLiteral("--repeat"), QString::number(qMax(1, repeat)), combo});
  }
  return false;
}

bool sendKey(unsigned int vk, bool shift, bool ctrl, bool alt, bool super) {
  return sendKeyImpl(vk, shift, ctrl, alt, super, 1);
}

bool sendKeyRepeat(unsigned int vk, int count) { return count <= 0 || sendKeyImpl(vk, false, false, false, false, count); }

bool typeText(const QString &text) {
  if (text.isEmpty()) return true;
  /* Text is never typed key by key on Linux: ASCII keys would go through
     the MatraKi engine again and turn into Bangla. Wayland's wtype sends
     Unicode straight to the app; everything else pastes (see
     WinIntegration::pasteTextPreservingClipboard). */
  if (isWayland() && hasExe("wtype")) return QProcess::startDetached(QStringLiteral("wtype"), {QStringLiteral("--"), text});
  return false;
}

bool sendPaste() { return sendKey(0x56, false, true); }
bool sendCopy() { return sendKey(0x43, false, true); }

/* ------------------------------------------------------------------ */
/*  Hot keys (X11 XGrabKey on our own connection)                      */
/* ------------------------------------------------------------------ */

#ifdef MATRAKI_HAVE_X11
namespace {
struct Grab {
  KeyCode code = 0;
  unsigned int mask = 0;
  std::function<void()> cb;
};
QHash<int, Grab> &grabs() {
  static QHash<int, Grab> g;
  return g;
}
int gNextId = 1;
bool gGrabFailed = false;
int grabErrorHandler(Display *, XErrorEvent *e) {
  if (e->error_code == BadAccess) gGrabFailed = true;
  return 0;
}
/* Num Lock, Caps Lock and Scroll Lock must not stop a shortcut. */
const unsigned int kLockVariants[] = {0, LockMask, Mod2Mask, LockMask | Mod2Mask, Mod5Mask, Mod2Mask | Mod5Mask,
                                      LockMask | Mod5Mask, LockMask | Mod2Mask | Mod5Mask};

void ensureNotifier(Display *d) {
  static QSocketNotifier *n = nullptr;
  if (n || !QCoreApplication::instance()) return;
  n = new QSocketNotifier(ConnectionNumber(d), QSocketNotifier::Read, QCoreApplication::instance());
  QObject::connect(n, &QSocketNotifier::activated, [d]() {
    while (XPending(d)) {
      XEvent ev;
      XNextEvent(d, &ev);
      if (ev.type != 2 /* KeyPress */) continue;
      const unsigned int state = ev.xkey.state & (ShiftMask | ControlMask | Mod1Mask | Mod4Mask);
      for (auto it = grabs().cbegin(); it != grabs().cend(); ++it) {
        if (it->code == ev.xkey.keycode && it->mask == state && it->cb) {
          auto cb = it->cb;
          QTimer::singleShot(0, [cb]() { cb(); });
          break;
        }
      }
    }
  });
}
}  // namespace
#endif

bool hotkeysSupported() {
#ifdef MATRAKI_HAVE_X11
  return !isWayland() && xdpy() != nullptr;
#else
  return false;
#endif
}

int registerHotkey(unsigned int mods, unsigned int vk, std::function<void()> activated) {
#ifdef MATRAKI_HAVE_X11
  /* Under Wayland an X11 grab only fires while an XWayland window has the
     focus, which is worse than nothing: bind `matraki-gui --voice` etc.
     to a shortcut in the desktop's keyboard settings instead. */
  if (!hotkeysSupported()) return 0;
  Display *d = xdpy();
  const PlatformKeys::KeyCodes *k = PlatformKeys::find(vk);
  if (!k) return 0;
  const KeyCode code = XKeysymToKeycode(d, k->keysym);
  if (!code) return 0;
  unsigned int mask = 0;
  if (mods & 0x1) mask |= Mod1Mask;
  if (mods & 0x2) mask |= ControlMask;
  if (mods & 0x4) mask |= ShiftMask;
  if (mods & 0x8) mask |= Mod4Mask;
  const Window root = DefaultRootWindow(d);
  XSync(d, 0);
  gGrabFailed = false;
  XErrorHandler old = XSetErrorHandler(grabErrorHandler);
  for (unsigned int v : kLockVariants) XGrabKey(d, code, mask | v, root, 1, GrabModeAsync, GrabModeAsync);
  XSync(d, 0);
  XSetErrorHandler(old);
  if (gGrabFailed) {
    for (unsigned int v : kLockVariants) XUngrabKey(d, code, mask | v, root);
    XSync(d, 0);
    return 0;
  }
  ensureNotifier(d);
  const int id = gNextId++;
  grabs().insert(id, Grab{code, mask, std::move(activated)});
  return id;
#else
  Q_UNUSED(mods);
  Q_UNUSED(vk);
  Q_UNUSED(activated);
  return 0;
#endif
}

void unregisterHotkey(int id) {
#ifdef MATRAKI_HAVE_X11
  if (!grabs().contains(id)) return;
  const Grab g = grabs().take(id);
  Display *d = xdpy();
  if (!d) return;
  const Window root = DefaultRootWindow(d);
  for (unsigned int v : kLockVariants) XUngrabKey(d, g.code, g.mask | v, root);
  XSync(d, 0);
#else
  Q_UNUSED(id);
#endif
}

/* ------------------------------------------------------------------ */
/*  Autostart (XDG)                                                    */
/* ------------------------------------------------------------------ */

static QString autostartFile() {
  return QStandardPaths::writableLocation(QStandardPaths::GenericConfigLocation) +
         QStringLiteral("/autostart/matraki-keyboard.desktop");
}

static QString launchCommand() {
  const QString appimage = qEnvironmentVariable("APPIMAGE");
  if (!appimage.isEmpty()) return appimage;
  return QCoreApplication::applicationFilePath();
}

bool autoStartSupported() { return true; }

bool isAutoStartEnabled() {
  QFile f(autostartFile());
  if (!f.open(QIODevice::ReadOnly)) return false;
  const QString body = QString::fromUtf8(f.readAll());
  return !body.contains(QLatin1String("Hidden=true")) && !body.contains(QLatin1String("X-GNOME-Autostart-enabled=false"));
}

bool setAutoStart(bool enabled) {
  const QString path = autostartFile();
  if (!enabled) return !QFileInfo::exists(path) || QFile::remove(path);
  QDir().mkpath(QFileInfo(path).absolutePath());
  QFile f(path);
  if (!f.open(QIODevice::WriteOnly | QIODevice::Truncate)) return false;
  QTextStream s(&f);
  s.setCodec("UTF-8");
  s << "[Desktop Entry]\nType=Application\nName=MatraKi Keyboard\nName[bn]=মাত্রা-কী কীবোর্ড\n"
    << "Exec=\"" << launchCommand() << "\" --autostart\nIcon=matraki-keyboard\nTerminal=false\n"
    << "X-GNOME-Autostart-enabled=true\nX-Deepin-Vendor=user-custom\n";
  return true;
}

/* ------------------------------------------------------------------ */
/*  Floating panels                                                    */
/* ------------------------------------------------------------------ */

void makeFloatingPanel(QWidget *window) {
  if (!window) return;
#ifdef MATRAKI_HAVE_X11
  if (QGuiApplication::platformName() != QLatin1String("xcb")) return;
  Display *d = xdpy();
  if (!d) return;
  const Window w = Window(window->winId());
  if (!w) return;
  const Atom state = XInternAtom(d, "_NET_WM_STATE", 0);
  const Atom wanted[] = {XInternAtom(d, "_NET_WM_STATE_STICKY", 0), XInternAtom(d, "_NET_WM_STATE_SKIP_TASKBAR", 0),
                         XInternAtom(d, "_NET_WM_STATE_SKIP_PAGER", 0), XInternAtom(d, "_NET_WM_STATE_ABOVE", 0)};
  if (!window->isVisible()) {
    /* Read by the window manager when the window is mapped. */
    XChangeProperty(d, w, state, XA_ATOM, 32, PropModeReplace, reinterpret_cast<const unsigned char *>(wanted), 4);
  } else {
    for (Atom a : wanted) {
      XEvent e{};
      e.xclient.type = ClientMessage;
      e.xclient.window = w;
      e.xclient.message_type = state;
      e.xclient.format = 32;
      e.xclient.data.l[0] = 1;  // _NET_WM_STATE_ADD
      e.xclient.data.l[1] = long(a);
      e.xclient.data.l[3] = 1;
      XSendEvent(d, DefaultRootWindow(d), 0, SubstructureRedirectMask | SubstructureNotifyMask, &e);
    }
  }
  /* Never take the keyboard focus (WM_HINTS input = False). */
  XWMHints *hints = XGetWMHints(d, w);
  XWMHints local{};
  XWMHints *h = hints ? hints : &local;
  h->flags |= InputHint;
  h->input = 0;
  XSetWMHints(d, w, h);
  if (hints) XFree(hints);
  XFlush(d);
#endif
}

#endif  // platform

}  // namespace PlatformBridge
