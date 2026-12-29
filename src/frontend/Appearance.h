/*
 *  MatraKi Keyboard — custom look of the suggestion window and toolbar
 *  (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Empty colours mean "follow the light / dark theme". Stored under
 *  appearance/* in the same QSettings store as everything else.
 */

#ifndef MATRAKI_APPEARANCE_H
#define MATRAKI_APPEARANCE_H

#include <QColor>
#include <QList>
#include <QString>

#include "VoiceSettings.h"

namespace Appearance {

struct Style {
  QString preset = QStringLiteral("theme");  // id of the preset it came from
  QString accent;      // highlight of the chosen suggestion, language pill
  QString background;  // suggestion window / toolbar card
  QString text;        // suggestion text
  int fontPt = 11;     // suggestion text size (8–20)
  int radius = 8;      // corner radius (0–18)
  int opacity = 100;   // 60–100 %
};

struct Preset {
  const char *id;
  const char *label;  // Bangla
  Style style;
};

inline const QList<Preset> &presets() {
  static const QList<Preset> list = {
      {"theme", "থিম অনুযায়ী (ডিফল্ট)", Style{}},
      {"ocean", "সমুদ্র নীল", Style{QStringLiteral("ocean"), QStringLiteral("#1F6FEB"), QStringLiteral("#FFFFFF"), QStringLiteral("#1A1A1A"), 11, 10, 100}},
      {"forest", "সবুজ বন", Style{QStringLiteral("forest"), QStringLiteral("#1A7F37"), QStringLiteral("#F6FBF7"), QStringLiteral("#13261A"), 11, 10, 100}},
      {"sunset", "গোধূলি", Style{QStringLiteral("sunset"), QStringLiteral("#D9480F"), QStringLiteral("#FFF8F2"), QStringLiteral("#2B1A10"), 11, 12, 100}},
      {"night", "রাতের নীল", Style{QStringLiteral("night"), QStringLiteral("#4C8DFF"), QStringLiteral("#161B22"), QStringLiteral("#E6EDF3"), 11, 10, 96}},
      {"glass", "কাচ (স্বচ্ছ)", Style{QStringLiteral("glass"), QStringLiteral("#0F6CBD"), QStringLiteral("#F7F9FC"), QStringLiteral("#1A1A1A"), 11, 14, 88}},
      {"large", "বড় লেখা", Style{QStringLiteral("large"), QString(), QString(), QString(), 15, 10, 100}},
  };
  return list;
}

inline Style load() {
  QSettings &s = VoiceSettings::store();
  Style st;
  st.preset = s.value(QStringLiteral("appearance/preset"), QStringLiteral("theme")).toString();
  st.accent = s.value(QStringLiteral("appearance/accent")).toString();
  st.background = s.value(QStringLiteral("appearance/background")).toString();
  st.text = s.value(QStringLiteral("appearance/text")).toString();
  st.fontPt = qBound(8, s.value(QStringLiteral("appearance/fontPt"), 11).toInt(), 20);
  st.radius = qBound(0, s.value(QStringLiteral("appearance/radius"), 8).toInt(), 18);
  st.opacity = qBound(60, s.value(QStringLiteral("appearance/opacity"), 100).toInt(), 100);
  if (!st.accent.isEmpty() && !QColor(st.accent).isValid()) st.accent.clear();
  if (!st.background.isEmpty() && !QColor(st.background).isValid()) st.background.clear();
  if (!st.text.isEmpty() && !QColor(st.text).isValid()) st.text.clear();
  return st;
}

inline void save(const Style &st) {
  QSettings &s = VoiceSettings::store();
  s.setValue(QStringLiteral("appearance/preset"), st.preset);
  s.setValue(QStringLiteral("appearance/accent"), st.accent);
  s.setValue(QStringLiteral("appearance/background"), st.background);
  s.setValue(QStringLiteral("appearance/text"), st.text);
  s.setValue(QStringLiteral("appearance/fontPt"), st.fontPt);
  s.setValue(QStringLiteral("appearance/radius"), st.radius);
  s.setValue(QStringLiteral("appearance/opacity"), st.opacity);
}

/* Readable text on @bg. */
inline QColor contrastOn(const QColor &bg) { return bg.lightness() > 150 ? QColor(QStringLiteral("#0B1B2B")) : QColor(Qt::white); }

/* 1.6.0 toolbar: "compact" (expands on hover, default) or "full". */
inline QString topBarMode() {
  const QString v = VoiceSettings::store().value(QStringLiteral("ui/topbarMode"), QStringLiteral("compact")).toString();
  return v == QLatin1String("full") ? v : QStringLiteral("compact");
}
inline void setTopBarMode(const QString &v) { VoiceSettings::store().setValue(QStringLiteral("ui/topbarMode"), v); }

/* 1.6.0: show the on-screen keyboard when MatraKi starts (installer option). */
inline bool oskOnStart() { return VoiceSettings::store().value(QStringLiteral("ui/oskOnStart"), false).toBool(); }
inline void setOskOnStart(bool on) { VoiceSettings::store().setValue(QStringLiteral("ui/oskOnStart"), on); }

/* 1.6.1: on-screen keyboard theme ("auto" follows light / dark) and key
   shape ("" = the theme's own shape). */
inline QString oskTheme() { return VoiceSettings::store().value(QStringLiteral("osk/theme"), QStringLiteral("auto")).toString(); }
inline void setOskTheme(const QString &id) { VoiceSettings::store().setValue(QStringLiteral("osk/theme"), id); }
inline QString oskShape() { return VoiceSettings::store().value(QStringLiteral("osk/shape"), QString()).toString(); }
inline void setOskShape(const QString &id) { VoiceSettings::store().setValue(QStringLiteral("osk/shape"), id); }

}  // namespace Appearance

#endif  // MATRAKI_APPEARANCE_H
