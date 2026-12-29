/*
 *  MatraKi Keyboard — speech mapping (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "SpeechMap.h"

#include <QDateTime>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QSaveFile>
#include <algorithm>

#include "../engine/common/UserDictionary.h"

namespace SpeechMap {
namespace {
QString gPathOverride;

QString collapse(const QString &s) { return s.simplified(); }

bool isWordChar(QChar c) {
  if (c.isLetterOrNumber()) return true;
  const ushort u = c.unicode();
  /* Bengali vowel signs, virama, nukta, chandrabindu … are marks. */
  if (u >= 0x0980 && u <= 0x09FF) return true;
  return u == 0x200C || u == 0x200D;
}
}  // namespace

QString apply(const QString &recognised, const QList<Entry> &entries) {
  if (entries.isEmpty() || recognised.isEmpty()) return recognised;
  QList<Entry> sorted;
  for (const Entry &e : entries) {
    const QString p = collapse(e.phrase);
    if (!p.isEmpty()) sorted << Entry{p, e.text};
  }
  std::stable_sort(sorted.begin(), sorted.end(),
                   [](const Entry &a, const Entry &b) { return a.phrase.size() > b.phrase.size(); });
  const QString in = collapse(recognised);
  QString out;
  int i = 0;
  while (i < in.size()) {
    bool matched = false;
    const bool boundaryBefore = (i == 0) || !isWordChar(in.at(i - 1));
    if (boundaryBefore) {
      for (const Entry &e : sorted) {
        const int n = e.phrase.size();
        if (i + n > in.size()) continue;
        if (QStringRef(&in, i, n).compare(e.phrase, Qt::CaseInsensitive) != 0) continue;
        if (i + n < in.size() && isWordChar(in.at(i + n))) continue;
        out += e.text;
        i += n;
        matched = true;
        break;
      }
    }
    if (!matched) {
      out += in.at(i);
      ++i;
    }
  }
  return out;
}

QString filePath() {
  if (!gPathOverride.isEmpty()) return gPathOverride;
  return QDir(QString::fromStdString(MatraKi::UserDictionary::dataDir())).filePath(QStringLiteral("speech-map.json"));
}

void setFilePathForTest(const QString &path) { gPathOverride = path; }

QList<Entry> fromJson(const QByteArray &json, bool *ok) {
  QList<Entry> out;
  QJsonParseError err{};
  const QJsonDocument doc = QJsonDocument::fromJson(json, &err);
  if (ok) *ok = err.error == QJsonParseError::NoError && doc.isObject();
  const QJsonArray arr = doc.object().value(QStringLiteral("entries")).toArray();
  for (const QJsonValue &v : arr) {
    const QJsonObject o = v.toObject();
    Entry e{o.value(QStringLiteral("phrase")).toString().simplified(), o.value(QStringLiteral("text")).toString()};
    if (!e.phrase.isEmpty() && e.phrase.size() <= 200 && e.text.size() <= 4000) out << e;
    if (out.size() >= 1000) break;
  }
  return out;
}

QByteArray toJson(const QList<Entry> &entries) {
  QJsonArray arr;
  for (const Entry &e : entries) {
    QJsonObject o;
    o.insert(QStringLiteral("phrase"), e.phrase.simplified());
    o.insert(QStringLiteral("text"), e.text);
    arr.append(o);
  }
  QJsonObject root;
  root.insert(QStringLiteral("version"), 1);
  root.insert(QStringLiteral("entries"), arr);
  return QJsonDocument(root).toJson(QJsonDocument::Indented);
}

QList<Entry> load() {
  QFile f(filePath());
  if (!f.open(QIODevice::ReadOnly)) return {};
  return fromJson(f.readAll());
}

bool save(const QList<Entry> &entries) {
  QDir().mkpath(QFileInfo(filePath()).absolutePath());
  QSaveFile f(filePath());
  if (!f.open(QIODevice::WriteOnly)) return false;
  f.write(toJson(entries));
  return f.commit();
}

const QList<Entry> &cached() {
  static QList<Entry> cache;
  static QDateTime stamp;
  static QString path;
  const QFileInfo fi(filePath());
  const QDateTime m = fi.exists() ? fi.lastModified() : QDateTime();
  if (path != fi.filePath() || m != stamp) {
    path = fi.filePath();
    stamp = m;
    cache = fi.exists() ? load() : QList<Entry>();
  }
  return cache;
}

}  // namespace SpeechMap
