/*
 *  MatraKi Keyboard — Voice typing preferences
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  All voice typing settings live in one QSettings store (the same one the
 *  voice notepad has used since 1.3.0), so the toolbar, the floating pill,
 *  the notepad and the Settings dialog always agree.
 */

#ifndef VOICESETTINGS_H
#define VOICESETTINGS_H

#include <QSettings>
#include <QString>
#include <QStringList>

namespace VoiceSettings {

inline QSettings &store() {
  static QSettings s(QStringLiteral("MatraKi"), QStringLiteral("Keyboard"));
  return s;
}

/* "bn-BD" or "en-US". */
inline QString language() {
  const QString v = store().value(QStringLiteral("voice/language"), QStringLiteral("bn-BD")).toString();
  return v == QLatin1String("en-US") ? v : QStringLiteral("bn-BD");
}
inline void setLanguage(const QString &code) {
  store().setValue(QStringLiteral("voice/language"),
                   code == QLatin1String("en-US") ? code : QStringLiteral("bn-BD"));
}

/* 1.7.0: recognition engine. "auto" (default) = offline tinyasr when the
   Bangla model is downloaded, else online Google; "offline"; "online". */
inline QString engine() {
  /* MATRAKI_VOICE_ENGINE=offline|online|auto: tests (--voice-selftest). */
  const QString env = qEnvironmentVariable("MATRAKI_VOICE_ENGINE");
  const QString v = !env.isEmpty() ? env
                                   : store().value(QStringLiteral("voice/engine"), QStringLiteral("auto")).toString();
  return (v == QLatin1String("offline") || v == QLatin1String("online")) ? v : QStringLiteral("auto");
}
inline void setEngine(const QString &v) {
  store().setValue(QStringLiteral("voice/engine"),
                   (v == QLatin1String("offline") || v == QLatin1String("online")) ? v : QStringLiteral("auto"));
}

/* Direct typing (floating pill) is the default for the mic button and the
   shortcut; the voice notepad dialog stays available from the menus. */
inline bool directMode() { return store().value(QStringLiteral("voice/mode"), QStringLiteral("direct")).toString() != QLatin1String("dialog"); }
inline void setDirectMode(bool on) { store().setValue(QStringLiteral("voice/mode"), on ? QStringLiteral("direct") : QStringLiteral("dialog")); }

/* How text reaches the target app: Unicode key events (clipboard left
   untouched) or clipboard + Ctrl+V for apps that reject injected Unicode. */
inline bool pasteMethod() { return store().value(QStringLiteral("voice/method"), QStringLiteral("unicode")).toString() == QLatin1String("paste"); }
inline void setPasteMethod(bool paste) { store().setValue(QStringLiteral("voice/method"), paste ? QStringLiteral("paste") : QStringLiteral("unicode")); }

/* Stop listening after this many seconds without speech (0 = never). */
inline int autoStopSeconds() { return qBound(0, store().value(QStringLiteral("voice/autoStopSec"), 15).toInt(), 600); }
inline void setAutoStopSeconds(int s) { store().setValue(QStringLiteral("voice/autoStopSec"), qBound(0, s, 600)); }

/* Short sound cue on start / stop. */
inline bool soundCue() { return store().value(QStringLiteral("voice/sound"), true).toBool(); }
inline void setSoundCue(bool on) { store().setValue(QStringLiteral("voice/sound"), on); }

/* Notepad (dialog) auto-paste: on by default since 1.3.2. */
inline bool notepadAutoPaste() { return store().value(QStringLiteral("voice/notepadAutoPaste"), true).toBool(); }
inline void setNotepadAutoPaste(bool on) { store().setValue(QStringLiteral("voice/notepadAutoPaste"), on); }

/* Global shortcut, one of hotkeyChoices(). */
inline QStringList hotkeyChoices() {
  return {QStringLiteral("Ctrl+Shift+Space"), QStringLiteral("Ctrl+Alt+Space"), QStringLiteral("Ctrl+Alt+V"),
          QStringLiteral("Alt+Shift+V"), QStringLiteral("Ctrl+Shift+M"), QStringLiteral("F9")};
}
inline QString hotkey() {
  const QString v = store().value(QStringLiteral("voice/hotkey"), QStringLiteral("Ctrl+Shift+Space")).toString();
  return hotkeyChoices().contains(v) ? v : QStringLiteral("Ctrl+Shift+Space");
}
inline void setHotkey(const QString &v) {
  store().setValue(QStringLiteral("voice/hotkey"), hotkeyChoices().contains(v) ? v : QStringLiteral("Ctrl+Shift+Space"));
}

/* Win32 MOD_* flags + VK code for a hotkey string. Returns false if the
   string cannot be parsed. */
inline bool parseHotkey(const QString &text, unsigned int *mods, unsigned int *vk) {
  unsigned int m = 0, k = 0;
  const QStringList parts = text.split(QLatin1Char('+'), Qt::SkipEmptyParts);
  for (const QString &raw : parts) {
    const QString p = raw.trimmed().toLower();
    if (p == QLatin1String("ctrl")) m |= 0x0002;
    else if (p == QLatin1String("alt")) m |= 0x0001;
    else if (p == QLatin1String("shift")) m |= 0x0004;
    else if (p == QLatin1String("win")) m |= 0x0008;
    else if (p == QLatin1String("space")) k = 0x20;
    else if (p.size() == 1 && p.at(0).isLetterOrNumber() && p.at(0).unicode() < 128) k = p.at(0).toUpper().unicode();
    else if (p.size() >= 2 && p.at(0) == QLatin1Char('f')) {
      bool ok = false;
      const int n = p.mid(1).toInt(&ok);
      if (ok && n >= 1 && n <= 24) k = 0x70 + (n - 1);
    }
  }
  if (!k) return false;
  if (mods) *mods = m;
  if (vk) *vk = k;
  return true;
}

} // namespace VoiceSettings

#endif // VOICESETTINGS_H
