/*
 *  MatraKi Keyboard — fixed layout files (1.6.0): key table, validation,
 *  building a layout JSON in the format Layout.cpp / riti load.
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  A fixed layout maps each ASCII character of the US keyboard to Bangla:
 *  "Key_<name>_Normal" and "Key_<name>_AltGr", where <name> is the
 *  character's name ("a", "A", "1", "Exclaim", "BracketLeft" …), so the
 *  Shift state of a key is its shifted character. Qt Core only.
 */

#ifndef MATRAKI_LAYOUT_JSON_H
#define MATRAKI_LAYOUT_JSON_H

#include <QJsonObject>
#include <QList>
#include <QMap>
#include <QString>

namespace LayoutJson {

/* One physical key of the US keyboard. */
struct PhysKey {
  unsigned int vk;   // Win32 virtual key
  char normal;       // character without Shift
  char shifted;      // character with Shift
  int row;           // 0 = number row … 3 = bottom row
};

/* The 47 character keys, row by row, left to right. */
const QList<PhysKey> &keys();

/* riti's name of an ASCII character ("a", "Exclaim" …); empty if none. */
QString keyName(char c);

enum class Mod { Normal, AltGr };
/* "Key_a_Normal" … */
QString jsonKey(char c, Mod mod);

/* What a fixed layout gives for @c (empty when nothing). */
QString value(const QJsonObject &layoutRoot, char c, Mod mod);
bool isPhonetic(const QJsonObject &layoutRoot);

/* Is @root a loadable fixed layout? @error gets a Bangla reason. */
bool validate(const QJsonObject &root, QString *error = nullptr);

struct Meta {
  QString name;
  QString version = QStringLiteral("1.0");
  QString developer;
  QString comment;
};

/* Build a complete layout file: @map holds jsonKey() -> text; missing keys
   are written empty (riti treats them as "no output"). */
QJsonObject build(const Meta &meta, const QMap<QString, QString> &map);

/* A safe file name for @layoutName ("My Layout" -> "My_Layout.json"). */
QString fileNameFor(const QString &layoutName);

}  // namespace LayoutJson

#endif  // MATRAKI_LAYOUT_JSON_H
