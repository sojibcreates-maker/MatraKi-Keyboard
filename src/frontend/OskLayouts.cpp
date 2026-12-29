/*
 *  MatraKi Keyboard — what the on-screen keyboard shows on each key (1.6.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "OskLayouts.h"

#include <QFileInfo>
#include <QHash>

#include "LayoutJson.h"

namespace OskLayouts {

const QList<Info> &builtins() {
  static const QList<Info> list = {
      {QStringLiteral("phonetic"), QStringLiteral("avrophonetic"), QStringLiteral("ফোনেটিক"), QStringLiteral("Avro Phonetic"), Kind::Phonetic},
      {QStringLiteral("Probhat"), QStringLiteral("Probhat"), QStringLiteral("প্রভাত"), QStringLiteral("Probhat"), Kind::Fixed},
      {QStringLiteral("National_Jatiya"), QStringLiteral("National_Jatiya"), QStringLiteral("জাতীয়"), QStringLiteral("National (Jatiya)"), Kind::Fixed},
      {QStringLiteral("Munir_Optima"), QStringLiteral("Munir_Optima"), QStringLiteral("মুনীর অপটিমা"), QStringLiteral("Munir Optima"), Kind::Fixed},
      {QStringLiteral("Borno"), QStringLiteral("Borno"), QStringLiteral("বর্ণ"), QStringLiteral("Borno"), Kind::Fixed},
      {QStringLiteral("Avro_Easy"), QStringLiteral("Avro_Easy"), QStringLiteral("অভ্র ইজি"), QStringLiteral("Avro Easy"), Kind::Fixed},
      {QStringLiteral("Bijoy"), QStringLiteral("Bijoy"), QStringLiteral("বিজয়"), QStringLiteral("Bijoy (Unicode)"), Kind::Fixed},
      {QStringLiteral("Unijoy"), QStringLiteral("Unijoy"), QStringLiteral("ইউনিজয়"), QStringLiteral("Unijoy"), Kind::Fixed},
      {QStringLiteral("InScript"), QStringLiteral("InScript"), QStringLiteral("ইনস্ক্রিপ্ট"), QStringLiteral("InScript"), Kind::Fixed},
      {QStringLiteral("english"), QString(), QStringLiteral("ইংরেজি"), QStringLiteral("English"), Kind::English},
  };
  return list;
}

const Info *byId(const QString &id) {
  for (const Info &i : builtins())
    if (i.id == id) return &i;
  return nullptr;
}

Info forActive(const QString &path, const QString &name, bool phonetic) {
  if (phonetic) return builtins().first();
  const QString base = QFileInfo(path).completeBaseName();
  for (const Info &i : builtins())
    if (i.kind == Kind::Fixed && base.compare(i.file, Qt::CaseInsensitive) == 0) return i;
  if (path.isEmpty()) return builtins().first();
  Info own;
  own.id = QStringLiteral("custom:") + base;
  own.file = path;
  own.bn = name.isEmpty() ? base : name;
  own.en = own.bn;
  own.kind = Kind::Fixed;
  return own;
}

QString phoneticBangla(char c) {
  static const QHash<char, QString> h = {
      {'a', QStringLiteral("আ")}, {'b', QStringLiteral("ব")}, {'c', QStringLiteral("চ")}, {'d', QStringLiteral("দ")},
      {'e', QStringLiteral("এ")}, {'f', QStringLiteral("ফ")}, {'g', QStringLiteral("গ")}, {'h', QStringLiteral("হ")},
      {'i', QStringLiteral("ই")}, {'j', QStringLiteral("জ")}, {'k', QStringLiteral("ক")}, {'l', QStringLiteral("ল")},
      {'m', QStringLiteral("ম")}, {'n', QStringLiteral("ন")}, {'o', QStringLiteral("অ")}, {'p', QStringLiteral("প")},
      {'q', QStringLiteral("ক")}, {'r', QStringLiteral("র")}, {'s', QStringLiteral("স")}, {'t', QStringLiteral("ত")},
      {'u', QStringLiteral("উ")}, {'v', QStringLiteral("ভ")}, {'w', QStringLiteral("ও")}, {'x', QStringLiteral("ক্স")},
      {'y', QStringLiteral("য়")}, {'z', QStringLiteral("য")},
      {'A', QStringLiteral("আ")}, {'B', QStringLiteral("ব")}, {'C', QStringLiteral("চ")}, {'D', QStringLiteral("ড")},
      {'E', QStringLiteral("এ")}, {'F', QStringLiteral("ফ")}, {'G', QStringLiteral("গ")}, {'H', QStringLiteral("হ")},
      {'I', QStringLiteral("ঈ")}, {'J', QStringLiteral("জ")}, {'K', QStringLiteral("ক")}, {'L', QStringLiteral("ল")},
      {'M', QStringLiteral("ম")}, {'N', QStringLiteral("ণ")}, {'O', QStringLiteral("ও")}, {'P', QStringLiteral("প")},
      {'Q', QStringLiteral("ক")}, {'R', QStringLiteral("ড়")}, {'S', QStringLiteral("শ")}, {'T', QStringLiteral("ট")},
      {'U', QStringLiteral("ঊ")}, {'V', QStringLiteral("ভ")}, {'W', QStringLiteral("ও")}, {'X', QStringLiteral("ক্স")},
      {'Y', QStringLiteral("য়")}, {'Z', QStringLiteral("য")},
      {'0', QStringLiteral("০")}, {'1', QStringLiteral("১")}, {'2', QStringLiteral("২")}, {'3', QStringLiteral("৩")},
      {'4', QStringLiteral("৪")}, {'5', QStringLiteral("৫")}, {'6', QStringLiteral("৬")}, {'7', QStringLiteral("৭")},
      {'8', QStringLiteral("৮")}, {'9', QStringLiteral("৯")},
      {'.', QStringLiteral("।")}, {'$', QStringLiteral("৳")}, {'^', QStringLiteral("ঁ")}, {':', QStringLiteral("ঃ")},
      {'`', QStringLiteral("\u200c")}};
  return h.value(c);
}

QString visible(const QString &v) {
  if (v == QStringLiteral("\u200c")) return QStringLiteral("ZWNJ");
  if (v == QStringLiteral("\u200d")) return QStringLiteral("ZWJ");
  QString out = v;
  out.remove(QChar(0x200C));
  out.remove(QChar(0x200D));
  return out;
}

namespace {
bool hasBangla(const QString &s) {
  for (const QChar ch : s)
    if (ch.unicode() >= 0x0980 && ch.unicode() <= 0x09FF) return true;
  return false;
}
}  // namespace

Glyphs glyphs(Kind kind, const QJsonObject &root, char normal, char shifted, bool shift, bool altGr) {
  Glyphs g;
  const char cur = shift ? shifted : normal;
  const char other = shift ? normal : shifted;
  const bool letter = (normal >= 'a' && normal <= 'z');
  switch (kind) {
    case Kind::English:
      g.big = QString(QLatin1Char(cur));
      if (!letter) g.corner = QString(QLatin1Char(other));
      g.bigIsBangla = g.cornerIsBangla = false;
      return g;
    case Kind::Phonetic: {
      const QString bn = visible(phoneticBangla(cur));
      if (!bn.isEmpty() && bn != QLatin1String("ZWNJ")) {
        g.big = bn;
        g.corner = QString(QLatin1Char(cur));
        g.cornerIsBangla = false;
      } else {
        g.big = QString(QLatin1Char(cur));
        g.bigIsBangla = false;
        if (!letter) {
          g.corner = QString(QLatin1Char(other));
          g.cornerIsBangla = false;
        }
      }
      return g;
    }
    case Kind::Fixed: {
      const LayoutJson::Mod mod = altGr ? LayoutJson::Mod::AltGr : LayoutJson::Mod::Normal;
      g.big = visible(LayoutJson::value(root, cur, mod));
      g.corner = visible(LayoutJson::value(root, other, mod));
      if (altGr && g.big.isEmpty()) {
        /* Nothing on AltGr here: show the plain letter, dimmed. */
        g.big = visible(LayoutJson::value(root, cur, LayoutJson::Mod::Normal));
        g.empty = true;
      }
      g.bigIsBangla = hasBangla(g.big);
      g.cornerIsBangla = hasBangla(g.corner);
      if (g.corner == g.big || g.corner.startsWith(QLatin1String("ZW"))) g.corner.clear();
      return g;
    }
  }
  return g;
}

}  // namespace OskLayouts
