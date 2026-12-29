/*
 *  MatraKi Keyboard — what the on-screen keyboard shows on each key (1.6.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  The OSK can show Avro Phonetic, English and every fixed layout file the
 *  app ships (data/<file>.json). Fixed layouts show their Bangla letter big
 *  and the Shift letter small (top right); phonetic shows the Bangla letter big
 *  and the English key small. Qt Core only (tested in osk-test).
 */

#ifndef MATRAKI_OSK_LAYOUTS_H
#define MATRAKI_OSK_LAYOUTS_H

#include <QJsonObject>
#include <QList>
#include <QString>

namespace OskLayouts {

enum class Kind { Phonetic, Fixed, English };

struct Info {
  QString id;    // "phonetic", "english" or the layout file's base name
  QString file;  // base name in the layouts folder ("Probhat"), or a full path
  QString bn;    // Bangla name (space bar, chips)
  QString en;    // English name
  Kind kind = Kind::Fixed;
};

/* Phonetic, the eight bundled fixed layouts, English — in picker order. */
const QList<Info> &builtins();
const Info *byId(const QString &id);

/* The OSK entry for the app's active layout (@path = its file, @name =
   its display name). Unknown fixed layouts (made in the layout editor)
   keep their own name. */
Info forActive(const QString &path, const QString &name, bool phonetic);

/* Bangla letter Avro Phonetic gives for @c ("k" -> "ক", "T" -> "ট"). */
QString phoneticBangla(char c);

struct Glyphs {
  QString big;     // centred legend
  QString corner;   // top-right legend
  bool bigIsBangla = true;
  bool cornerIsBangla = true;
  bool empty = false;  // nothing typed in this state (AltGr gaps)
};
/* Legends of the key @normal / @shifted in the given state. */
Glyphs glyphs(Kind kind, const QJsonObject &root, char normal, char shifted, bool shift, bool altGr);

/* Visible stand-in for invisible values (ZWNJ, ZWJ). */
QString visible(const QString &v);

}  // namespace OskLayouts

#endif  // MATRAKI_OSK_LAYOUTS_H
