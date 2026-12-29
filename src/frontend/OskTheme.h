/*
 *  MatraKi Keyboard — on-screen keyboard themes and key shapes (1.6.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  The theme registry is plain data (colours as ARGB) so it can be tested
 *  without a GUI: every theme must keep its key legends readable (WCAG
 *  contrast, see contrast()). "auto" follows the app's light / dark mode.
 */

#ifndef MATRAKI_OSK_THEME_H
#define MATRAKI_OSK_THEME_H

#include <QColor>
#include <QList>
#include <QString>
#include <QtMath>

namespace OskTheme {

enum class Group { Light, Dark, Colourful, Photo };
/* Procedural background art (drawn once per size and cached). */
enum class Pattern { None, Paper, Roses, Clouds, Waves, Leaves, Stars, Grid, Typewriter, Dots, Sun, Lines };
enum class Shape { Rounded, Pill, Cut, Flat };

struct Theme {
  const char *id;
  const char *bn;     // Bangla name
  const char *en;     // English name
  Group group;
  QRgb bgTop, bgMid, bgBottom;  // window gradient (bgMid 0 = two stops)
  QRgb key;           // letter key face (alpha = see-through over the art)
  QRgb keyAlt;        // Shift / Tab / arrows …
  QRgb text;          // big legend
  QRgb sub;           // small Shift legend
  QRgb accent;        // Enter, language key, pressed key
  QRgb onAccent;      // legend on accent
  QRgb border;        // key rim
  QRgb shadow;        // soft drop shadow under keys
  QRgb head;          // title bar text over the window background
  Pattern pattern;
  Shape shape;        // default shape of the theme
};

inline const QList<Theme> &all() {
  static const QList<Theme> list = {
      /* Light */
      {"clean", "পরিষ্কার সাদা", "Clean Light", Group::Light, 0xFFF1F3F7, 0, 0xFFE3E7ED, 0xFFFFFFFF, 0xFFD5DBE4,
       0xFF111827, 0xFF5B6472, 0xFF1F6FEB, 0xFFFFFFFF, 0x1F0B1B2B, 0x380B1B2B, 0xFF1F2937, Pattern::None, Shape::Rounded},
      {"paper", "কাগজ", "Paper", Group::Light, 0xFFF6F0E1, 0, 0xFFE9DDC4, 0xFFFFFBF2, 0xFFE4D6B8,
       0xFF2B2117, 0xFF735F48, 0xFF8A5A2B, 0xFFFFFFFF, 0x2A5A4424, 0x305A4424, 0xFF3B2E20, Pattern::Paper, Shape::Rounded},
      {"mint", "পুদিনা", "Mint", Group::Light, 0xFFE3F6EE, 0, 0xFFC8EADB, 0xFFFFFFFF, 0xFFB3E0CC,
       0xFF0F3D2E, 0xFF3A6F5B, 0xFF0B7F62, 0xFFFFFFFF, 0x220F3D2E, 0x300F3D2E, 0xFF0F3D2E, Pattern::Dots, Shape::Pill},
      {"sky", "আকাশ", "Sky", Group::Light, 0xFFE4F0FC, 0, 0xFFBFD9F5, 0xF2FFFFFF, 0xE6D2E4F8,
       0xFF0B2545, 0xFF46658A, 0xFF2368C4, 0xFFFFFFFF, 0x220B2545, 0x330B2545, 0xFF0B2545, Pattern::Clouds, Shape::Rounded},
      {"lavender", "ল্যাভেন্ডার", "Lavender", Group::Light, 0xFFEEE8FB, 0, 0xFFD9CEF3, 0xFFFFFFFF, 0xFFD3C7F1,
       0xFF2A1B4E, 0xFF5F4F88, 0xFF6440CF, 0xFFFFFFFF, 0x222A1B4E, 0x302A1B4E, 0xFF2A1B4E, Pattern::None, Shape::Pill},
      /* Dark */
      {"onyx", "গাঢ় অনিক্স", "Dark Onyx", Group::Dark, 0xFF202226, 0, 0xFF16181B, 0xFF303338, 0xFF3D4147,
       0xFFF2F4F6, 0xFFA7ADB5, 0xFF3D7EF0, 0xFFFFFFFF, 0x26FFFFFF, 0x66000000, 0xFFE6E8EB, Pattern::None, Shape::Rounded},
      {"amoled", "অ্যামোলেড কালো", "AMOLED Black", Group::Dark, 0xFF000000, 0, 0xFF000000, 0xFF121212, 0xFF1F1F1F,
       0xFFFFFFFF, 0xFF9C9C9C, 0xFF00C2A8, 0xFF001A16, 0x24FFFFFF, 0x00000000, 0xFFF0F0F0, Pattern::None, Shape::Flat},
      {"midnight", "মধ্যরাতের নীল", "Midnight Blue", Group::Dark, 0xFF12203D, 0, 0xFF0A1328, 0xFF1B2C50, 0xFF243862,
       0xFFE8EEFF, 0xFF97A8CC, 0xFFFFB547, 0xFF1F1400, 0x30B9CCFF, 0x66000000, 0xFFDCE5FF, Pattern::Lines, Shape::Rounded},
      {"graphite", "গ্রাফাইট", "Graphite", Group::Dark, 0xFF3B3E43, 0, 0xFF2C2F33, 0xFF4B4F55, 0xFF5A5F66,
       0xFFF6F6F6, 0xFFC4C8CE, 0xFFFF7A45, 0xFF1F0B03, 0x30FFFFFF, 0x59000000, 0xFFF0F0F0, Pattern::None, Shape::Cut},
      /* Colourful */
      {"sunset", "গোধূলি", "Sunset Gradient", Group::Colourful, 0xFFFFA25C, 0xFFFF5E7E, 0xFF8C4BD0, 0xE6FFFFFF, 0xB3FFFFFF,
       0xFF3A1030, 0xFF7A3760, 0xFFC2185B, 0xFFFFFFFF, 0x40FFFFFF, 0x403A1030, 0xFF3A1030, Pattern::Sun, Shape::Rounded},
      {"neon", "নিয়ন সাইবার", "Neon Cyber", Group::Colourful, 0xFF0B0C1E, 0, 0xFF150A2C, 0xFF15173A, 0xFF1E2050,
       0xFFE9FBFF, 0xFF7FE3FF, 0xFFFF2BD6, 0xFF1A0016, 0xB300E5FF, 0x8000E5FF, 0xFF7FF3FF, Pattern::Grid, Shape::Cut},
      {"retro", "পুরনো টাইপরাইটার", "Retro Typewriter", Group::Colourful, 0xFFEDE3CB, 0, 0xFFDCCDAA, 0xFF2E2B28, 0xFF4A4038,
       0xFFF6EDD8, 0xFFCDB98F, 0xFFB3392F, 0xFFFFFFFF, 0xFF8C7A5C, 0x66000000, 0xFF3A2F22, Pattern::Typewriter, Shape::Pill},
      {"candy", "ক্যান্ডি", "Candy", Group::Colourful, 0xFFFFE1F0, 0, 0xFFDDEBFF, 0xFFFFFFFF, 0xFFFFD0E6,
       0xFF3B1F4A, 0xFF7E4E92, 0xFFD62C76, 0xFFFFFFFF, 0x26D62C76, 0x30D62C76, 0xFF3B1F4A, Pattern::Dots, Shape::Pill},
      /* Photo-style (procedural art, no image files) */
      {"rose", "গোলাপ বাগান", "Rose Garden", Group::Photo, 0xFFFDE7EF, 0, 0xFFF7CFDC, 0xEBFFFFFF, 0xC7FFFFFF,
       0xFF5A0F2E, 0xFF8A3558, 0xFFC2185B, 0xFFFFFFFF, 0x40C2185B, 0x30801040, 0xFF5A0F2E, Pattern::Roses, Shape::Cut},
      {"ocean", "সমুদ্র", "Ocean", Group::Photo, 0xFF0E70A6, 0xFF0A5C8F, 0xFF042F52, 0xD9072A45, 0xD90B3A5C,
       0xFFFFFFFF, 0xFFA9D8F0, 0xFF2EE6C5, 0xFF00261F, 0x4DFFFFFF, 0x66000000, 0xFFFFFFFF, Pattern::Waves, Shape::Rounded},
      {"forest", "সবুজ বন", "Forest", Group::Photo, 0xFF3C7046, 0, 0xFF173822, 0xD90F2A18, 0xD91E4A2C,
       0xFFF0F7EE, 0xFFB5D6AE, 0xFF9BD35A, 0xFF102006, 0x40D6F5C8, 0x66000000, 0xFFF0F7EE, Pattern::Leaves, Shape::Rounded},
      {"starry", "তারার রাত", "Starry Night", Group::Photo, 0xFF2A1B5E, 0xFF1A1442, 0xFF0B0A24, 0xD9201A52, 0xD92E2468,
       0xFFFFFFFF, 0xFFC7B8F5, 0xFFFFD166, 0xFF2A1A00, 0x40C7B8F5, 0x66000000, 0xFFF3EEFF, Pattern::Stars, Shape::Rounded},
  };
  return list;
}

inline const char *groupName(Group g) {
  switch (g) {
    case Group::Light: return "হালকা";
    case Group::Dark: return "গাঢ়";
    case Group::Colourful: return "রঙিন";
    case Group::Photo: return "ছবির মতো";
  }
  return "";
}

struct ShapeInfo {
  Shape shape;
  const char *id;
  const char *bn;
};
inline const QList<ShapeInfo> &shapes() {
  static const QList<ShapeInfo> list = {{Shape::Rounded, "rounded", "গোল কোণ"},
                                        {Shape::Pill, "pill", "পিল"},
                                        {Shape::Cut, "cut", "কাটা কোণ"},
                                        {Shape::Flat, "flat", "সমতল"}};
  return list;
}
inline QString shapeId(Shape s) {
  for (const ShapeInfo &i : shapes())
    if (i.shape == s) return QString::fromLatin1(i.id);
  return QStringLiteral("rounded");
}
/* "" / "auto" / unknown -> @fallback. */
inline Shape shapeFromId(const QString &id, Shape fallback) {
  for (const ShapeInfo &i : shapes())
    if (id == QLatin1String(i.id)) return i.shape;
  return fallback;
}

/* "auto" (or an unknown id) resolves to Clean Light / Dark Onyx. */
inline const Theme &byId(const QString &id, bool darkApp = false) {
  for (const Theme &t : all())
    if (id == QLatin1String(t.id)) return t;
  return darkApp ? all().at(5) : all().at(0);
}

/* --- legibility (WCAG 2) ------------------------------------------- */
inline QRgb over(QRgb fg, QRgb bg) {
  const qreal a = qAlpha(fg) / 255.0;
  auto mix = [a](int f, int b) { return qRound(f * a + b * (1 - a)); };
  return qRgb(mix(qRed(fg), qRed(bg)), mix(qGreen(fg), qGreen(bg)), mix(qBlue(fg), qBlue(bg)));
}
inline qreal luminance(QRgb c) {
  auto ch = [](int v) {
    const qreal s = v / 255.0;
    return s <= 0.03928 ? s / 12.92 : qPow((s + 0.055) / 1.055, 2.4);
  };
  return 0.2126 * ch(qRed(c)) + 0.7152 * ch(qGreen(c)) + 0.0722 * ch(qBlue(c));
}
inline qreal contrast(QRgb a, QRgb b) {
  const qreal la = luminance(a), lb = luminance(b);
  return (qMax(la, lb) + 0.05) / (qMin(la, lb) + 0.05);
}
/* Worst contrast of @fg on a (possibly see-through) @face over every
   background stop of @t. */
inline qreal worstOn(const Theme &t, QRgb fg, QRgb face) {
  qreal worst = 100;
  for (QRgb bg : {t.bgTop, t.bgMid, t.bgBottom}) {
    if (bg == 0) continue;
    worst = qMin(worst, contrast(over(fg, over(face, bg)), over(face, bg)));
  }
  return worst;
}

}  // namespace OskTheme

#endif  // MATRAKI_OSK_THEME_H
