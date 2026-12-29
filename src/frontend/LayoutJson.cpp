/*
 *  MatraKi Keyboard — fixed layout files (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "LayoutJson.h"

#include <QHash>
#include <QRegularExpression>

namespace LayoutJson {

const QList<PhysKey> &keys() {
  static const QList<PhysKey> list = {
      {0xC0, '`', '~', 0}, {'1', '1', '!', 0}, {'2', '2', '@', 0}, {'3', '3', '#', 0}, {'4', '4', '$', 0},
      {'5', '5', '%', 0}, {'6', '6', '^', 0}, {'7', '7', '&', 0}, {'8', '8', '*', 0}, {'9', '9', '(', 0},
      {'0', '0', ')', 0}, {0xBD, '-', '_', 0}, {0xBB, '=', '+', 0},
      {'Q', 'q', 'Q', 1}, {'W', 'w', 'W', 1}, {'E', 'e', 'E', 1}, {'R', 'r', 'R', 1}, {'T', 't', 'T', 1},
      {'Y', 'y', 'Y', 1}, {'U', 'u', 'U', 1}, {'I', 'i', 'I', 1}, {'O', 'o', 'O', 1}, {'P', 'p', 'P', 1},
      {0xDB, '[', '{', 1}, {0xDD, ']', '}', 1}, {0xDC, '\\', '|', 1},
      {'A', 'a', 'A', 2}, {'S', 's', 'S', 2}, {'D', 'd', 'D', 2}, {'F', 'f', 'F', 2}, {'G', 'g', 'G', 2},
      {'H', 'h', 'H', 2}, {'J', 'j', 'J', 2}, {'K', 'k', 'K', 2}, {'L', 'l', 'L', 2}, {0xBA, ';', ':', 2},
      {0xDE, '\'', '"', 2},
      {'Z', 'z', 'Z', 3}, {'X', 'x', 'X', 3}, {'C', 'c', 'C', 3}, {'V', 'v', 'V', 3}, {'B', 'b', 'B', 3},
      {'N', 'n', 'N', 3}, {'M', 'm', 'M', 3}, {0xBC, ',', '<', 3}, {0xBE, '.', '>', 3}, {0xBF, '/', '?', 3},
  };
  return list;
}

QString keyName(char c) {
  if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) return QString(QLatin1Char(c));
  static const QHash<char, QString> names = {
      {')', QStringLiteral("ParenRight")}, {'!', QStringLiteral("Exclaim")}, {'@', QStringLiteral("At")},
      {'#', QStringLiteral("Hash")}, {'$', QStringLiteral("Dollar")}, {'%', QStringLiteral("Percent")},
      {'^', QStringLiteral("Circum")}, {'&', QStringLiteral("Ampersand")}, {'*', QStringLiteral("Asterisk")},
      {'(', QStringLiteral("ParenLeft")}, {'`', QStringLiteral("Grave")}, {'~', QStringLiteral("Tilde")},
      {'-', QStringLiteral("Minus")}, {'_', QStringLiteral("UnderScore")}, {'=', QStringLiteral("Equals")},
      {'+', QStringLiteral("Plus")}, {'[', QStringLiteral("BracketLeft")}, {'{', QStringLiteral("BraceLeft")},
      {']', QStringLiteral("BracketRight")}, {'}', QStringLiteral("BraceRight")}, {'\\', QStringLiteral("BackSlash")},
      {'|', QStringLiteral("Bar")}, {';', QStringLiteral("Semicolon")}, {':', QStringLiteral("Colon")},
      {'\'', QStringLiteral("Apostrophe")}, {'"', QStringLiteral("Quote")}, {',', QStringLiteral("Comma")},
      {'<', QStringLiteral("Less")}, {'.', QStringLiteral("Period")}, {'>', QStringLiteral("Greater")},
      {'/', QStringLiteral("Slash")}, {'?', QStringLiteral("Question")}};
  return names.value(c);
}

QString jsonKey(char c, Mod mod) {
  const QString n = keyName(c);
  if (n.isEmpty()) return QString();
  return QStringLiteral("Key_%1_%2").arg(n, mod == Mod::AltGr ? QStringLiteral("AltGr") : QStringLiteral("Normal"));
}

QString value(const QJsonObject &root, char c, Mod mod) {
  return root.value(QStringLiteral("layout")).toObject().value(jsonKey(c, mod)).toString();
}

bool isPhonetic(const QJsonObject &root) {
  return root.value(QStringLiteral("info")).toObject().value(QStringLiteral("type")).toString() ==
         QLatin1String("phonetic");
}

bool validate(const QJsonObject &root, QString *error) {
  auto fail = [error](const QString &why) {
    if (error) *error = why;
    return false;
  };
  const QJsonObject info = root.value(QStringLiteral("info")).toObject();
  if (info.isEmpty()) return fail(QStringLiteral("\"info\" অংশ নেই"));
  if (info.value(QStringLiteral("type")).toString() != QLatin1String("fixed"))
    return fail(QStringLiteral("লেআউটের ধরন \"fixed\" হতে হবে"));
  const QJsonValue ver = info.value(QStringLiteral("version"));
  if (ver.toInt() != 2 && ver.toString() != QLatin1String("2")) return fail(QStringLiteral("ফাইলের সংস্করণ 2 হতে হবে"));
  const QString name = info.value(QStringLiteral("layout")).toObject().value(QStringLiteral("name")).toString().trimmed();
  if (name.isEmpty()) return fail(QStringLiteral("লেআউটের নাম দিন"));
  if (name.size() > 60) return fail(QStringLiteral("নাম ৬০ অক্ষরের কম রাখুন"));
  const QJsonObject layout = root.value(QStringLiteral("layout")).toObject();
  if (layout.isEmpty()) return fail(QStringLiteral("\"layout\" অংশ নেই"));
  static const QRegularExpression keyRe(QStringLiteral("^(Key_[A-Za-z0-9]+_(Normal|AltGr)|Num[0-9A-Za-z]+)$"));
  int filled = 0;
  for (auto it = layout.begin(); it != layout.end(); ++it) {
    if (!keyRe.match(it.key()).hasMatch()) return fail(QStringLiteral("অচেনা কী: %1").arg(it.key()));
    if (!it.value().isString()) return fail(QStringLiteral("%1 — লেখা (string) হতে হবে").arg(it.key()));
    const QString v = it.value().toString();
    if (v.size() > 16) return fail(QStringLiteral("%1 — খুব লম্বা (১৬ অক্ষরের বেশি)").arg(it.key()));
    for (const QChar ch : v) {
      if (ch.unicode() < 0x20 && ch != QLatin1Char('\t')) return fail(QStringLiteral("%1 — নিয়ন্ত্রণ অক্ষর রাখা যাবে না").arg(it.key()));
    }
    if (!v.isEmpty()) ++filled;
  }
  if (filled == 0) return fail(QStringLiteral("অন্তত একটি কী-তে বাংলা দিন"));
  return true;
}

QJsonObject build(const Meta &meta, const QMap<QString, QString> &map) {
  QJsonObject layout;
  for (const PhysKey &k : keys()) {
    for (char c : {k.normal, k.shifted}) {
      for (Mod m : {Mod::Normal, Mod::AltGr}) {
        const QString key = jsonKey(c, m);
        layout.insert(key, map.value(key));
      }
    }
  }
  /* Number pad: Bangla digits by default. */
  static const char *nums[] = {"০", "১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯"};
  for (int i = 0; i < 10; ++i) {
    const QString key = QStringLiteral("Num%1").arg(i);
    layout.insert(key, map.contains(key) ? map.value(key) : QString::fromUtf8(nums[i]));
  }
  for (const char *n : {"NumAdd", "NumDecimal", "NumDivide", "NumMultiply", "NumSubtract"}) {
    const QString key = QString::fromLatin1(n);
    static const QHash<QString, QString> def = {{QStringLiteral("NumAdd"), QStringLiteral("+")},
                                                {QStringLiteral("NumDecimal"), QStringLiteral(".")},
                                                {QStringLiteral("NumDivide"), QStringLiteral("/")},
                                                {QStringLiteral("NumMultiply"), QStringLiteral("*")},
                                                {QStringLiteral("NumSubtract"), QStringLiteral("-")}};
    layout.insert(key, map.contains(key) ? map.value(key) : def.value(key));
  }
  QJsonObject dev;
  dev.insert(QStringLiteral("name"), meta.developer);
  dev.insert(QStringLiteral("comment"), meta.comment);
  QJsonObject lay;
  lay.insert(QStringLiteral("name"), meta.name.trimmed());
  lay.insert(QStringLiteral("version"), meta.version.isEmpty() ? QStringLiteral("1.0") : meta.version);
  lay.insert(QStringLiteral("developer"), dev);
  QJsonObject info;
  info.insert(QStringLiteral("type"), QStringLiteral("fixed"));
  info.insert(QStringLiteral("version"), QStringLiteral("2"));  // as in the bundled layouts
  info.insert(QStringLiteral("layout"), lay);
  QJsonObject root;
  root.insert(QStringLiteral("info"), info);
  root.insert(QStringLiteral("layout"), layout);
  return root;
}

QString fileNameFor(const QString &layoutName) {
  QString s = layoutName.trimmed();
  s.replace(QRegularExpression(QStringLiteral("[\\\\/:*?\"<>|\\s]+")), QStringLiteral("_"));
  if (s.isEmpty()) s = QStringLiteral("my-layout");
  return s.left(60) + QStringLiteral(".json");
}

}  // namespace LayoutJson
