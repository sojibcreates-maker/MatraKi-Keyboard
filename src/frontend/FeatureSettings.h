/*
 *  MatraKi Keyboard — settings of the 1.4.0 productivity tools
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Same store as VoiceSettings (QSettings "MatraKi/Keyboard"): global
 *  shortcuts of every tool, per-app language memory, word learning and the
 *  first-run guide.
 */

#ifndef FEATURESETTINGS_H
#define FEATURESETTINGS_H

#include <QList>
#include <QSettings>
#include <QString>
#include <QStringList>

#include "VoiceSettings.h"

namespace FeatureSettings {

inline QSettings &store() { return VoiceSettings::store(); }

/* One system-wide shortcut of a tool. */
enum class Tool { Clipboard = 0, Symbols, ConvertBijoy, ConvertBanglish, Shortcuts, Count };

struct ToolInfo {
  Tool tool;
  const char *key;          // QSettings key
  const char *defaultKey;   // default shortcut
  const char *label;        // Bangla label (UTF-8)
  const char *english;      // English hint
};

inline const QList<ToolInfo> &tools() {
  static const QList<ToolInfo> list = {
      {Tool::Clipboard, "hotkeys/clipboard", "Ctrl+Alt+V", "ক্লিপবোর্ড ইতিহাস", "Clipboard history"},
      {Tool::Symbols, "hotkeys/symbols", "Ctrl+Alt+E", "ইমোজি ও বাংলা চিহ্ন", "Emoji & symbols"},
      {Tool::ConvertBijoy, "hotkeys/convertBijoy", "Ctrl+Alt+B", "নির্বাচিত লেখা: বিজয় ↔ ইউনিকোড", "Selected text: Bijoy ↔ Unicode"},
      {Tool::ConvertBanglish, "hotkeys/convertBanglish", "Ctrl+Alt+P", "নির্বাচিত লেখা: বাংলিশ → বাংলা", "Selected text: Banglish → Bangla"},
      {Tool::Shortcuts, "hotkeys/shortcuts", "Ctrl+Alt+K", "সব শর্টকাটের তালিকা", "Keyboard shortcuts sheet"},
  };
  return list;
}

inline const ToolInfo &info(Tool t) { return tools().at(int(t)); }

/* Normalised "Ctrl+Alt+V" form; empty = turned off. */
inline QString normalizeHotkey(const QString &text) {
  unsigned int mods = 0, vk = 0;
  if (text.trimmed().isEmpty() || !VoiceSettings::parseHotkey(text, &mods, &vk)) return QString();
  QStringList parts;
  if (mods & 0x0002) parts << QStringLiteral("Ctrl");
  if (mods & 0x0001) parts << QStringLiteral("Alt");
  if (mods & 0x0004) parts << QStringLiteral("Shift");
  if (mods & 0x0008) parts << QStringLiteral("Win");
  if (vk == 0x20) parts << QStringLiteral("Space");
  else if (vk >= 0x70 && vk <= 0x87) parts << QStringLiteral("F%1").arg(vk - 0x70 + 1);
  else parts << QString(QChar(vk));
  return parts.join(QLatin1Char('+'));
}

inline QString hotkey(Tool t) {
  const ToolInfo &i = info(t);
  const QVariant v = store().value(QString::fromLatin1(i.key));
  if (!v.isValid()) return QString::fromLatin1(i.defaultKey);
  return normalizeHotkey(v.toString());  // "" = the user turned it off
}

inline void setHotkey(Tool t, const QString &value) {
  store().setValue(QString::fromLatin1(info(t).key), normalizeHotkey(value));
}

/* Shortcuts MatraKi already owns outside this list. */
inline QString languageToggleHotkey() { return QStringLiteral("Ctrl+Space"); }

/* A global shortcut must have a modifier (a bare letter would block
   typing) unless it is a function key. Returns a Bangla reason or "". */
inline QString hotkeyProblem(const QString &value) {
  if (value.isEmpty()) return QString();
  unsigned int mods = 0, vk = 0;
  if (!VoiceSettings::parseHotkey(value, &mods, &vk)) return QStringLiteral("এই শর্টকাট বোঝা যায়নি");
  const bool fkey = vk >= 0x70 && vk <= 0x87;
  if (!fkey && !(mods & (0x0001 | 0x0002 | 0x0008))) return QStringLiteral("Ctrl, Alt বা Win সহ দিন");
  if (normalizeHotkey(value) == languageToggleHotkey()) return QStringLiteral("Ctrl+Space বাংলা/English বদলাতে ব্যবহার হয়");
  return QString();
}

/* Per-app language memory: remember বাংলা / English for each program. */
inline bool perAppLanguage() { return store().value(QStringLiteral("smart/perAppLanguage"), true).toBool(); }
inline void setPerAppLanguage(bool on) { store().setValue(QStringLiteral("smart/perAppLanguage"), on); }

/* Learn the words the user types (local "My words" list). */
inline bool learnWords() { return store().value(QStringLiteral("smart/learnWords"), true).toBool(); }
inline void setLearnWords(bool on) { store().setValue(QStringLiteral("smart/learnWords"), on); }

/* Clipboard history on / off. */
inline bool clipboardHistory() { return store().value(QStringLiteral("smart/clipboardHistory"), true).toBool(); }
inline void setClipboardHistory(bool on) { store().setValue(QStringLiteral("smart/clipboardHistory"), on); }

/* First-run guide (shown once per major feature release). */
inline QString welcomeSeenVersion() { return store().value(QStringLiteral("onboarding/seen"), QString()).toString(); }
inline void setWelcomeSeenVersion(const QString &v) { store().setValue(QStringLiteral("onboarding/seen"), v); }

/* Voice typing sends audio to Google's speech service: asked once. */
inline bool voiceConsent() { return store().value(QStringLiteral("voice/consent"), false).toBool(); }
inline void setVoiceConsent(bool on) { store().setValue(QStringLiteral("voice/consent"), on); }

} // namespace FeatureSettings

#endif // FEATURESETTINGS_H
