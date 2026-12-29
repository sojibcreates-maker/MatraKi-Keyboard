/*
 *  MatraKi Keyboard — full backup / restore (.matrakibackup, 1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "BackupManager.h"

#include <QDateTime>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QPoint>
#include <QSaveFile>
#include <QSettings>

#include "../engine/common/UserDictionary.h"
#include "FileSystem.h"

namespace BackupManager {
namespace {
constexpr qint64 kMaxFile = 32 * 1024 * 1024;
const char *kFormat = "matrakibackup";

bool writeFile(const QString &path, const QByteArray &data) {
  QDir().mkpath(QFileInfo(path).absolutePath());
  QSaveFile f(path);
  if (!f.open(QIODevice::WriteOnly)) return false;
  f.write(data);
  return f.commit();
}

QJsonValue settingToJson(const QVariant &v) {
  switch (v.type()) {
    case QVariant::Bool: return QJsonObject{{QStringLiteral("b"), v.toBool()}};
    case QVariant::Int:
    case QVariant::LongLong:
    case QVariant::UInt: return QJsonObject{{QStringLiteral("i"), double(v.toLongLong())}};
    case QVariant::Double: return QJsonObject{{QStringLiteral("d"), v.toDouble()}};
    case QVariant::StringList: return QJsonObject{{QStringLiteral("l"), QJsonArray::fromStringList(v.toStringList())}};
    case QVariant::Point: {
      const QPoint p = v.toPoint();
      return QJsonObject{{QStringLiteral("p"), QJsonArray{p.x(), p.y()}}};
    }
    default: return QJsonObject{{QStringLiteral("s"), v.toString()}};
  }
}

QVariant settingFromJson(const QJsonValue &j) {
  const QJsonObject o = j.toObject();
  if (o.contains(QStringLiteral("b"))) return o.value(QStringLiteral("b")).toBool();
  if (o.contains(QStringLiteral("i"))) return qlonglong(o.value(QStringLiteral("i")).toDouble());
  if (o.contains(QStringLiteral("d"))) return o.value(QStringLiteral("d")).toDouble();
  if (o.contains(QStringLiteral("l"))) {
    QStringList l;
    for (const QJsonValue &v : o.value(QStringLiteral("l")).toArray()) l << v.toString();
    return l;
  }
  if (o.contains(QStringLiteral("p"))) {
    const QJsonArray a = o.value(QStringLiteral("p")).toArray();
    return QPoint(a.at(0).toInt(), a.at(1).toInt());
  }
  return o.value(QStringLiteral("s")).toString();
}

bool safeName(const QString &n) {
  return !n.isEmpty() && !n.contains(QLatin1Char('/')) && !n.contains(QLatin1Char('\\')) && !n.contains(QStringLiteral(".."));
}
}  // namespace

Paths defaultPaths(const QString &snippetsFile) {
  Paths p;
  const QDir data(QString::fromStdString(MatraKi::UserDictionary::dataDir()));
  p.files.insert(QStringLiteral("user-words.tsv"), QString::fromStdString(MatraKi::UserDictionary::instance().filePath()));
  p.files.insert(QStringLiteral("recent-sentences.tsv"), data.filePath(QStringLiteral("recent-sentences.tsv")));
  p.files.insert(QStringLiteral("speech-map.json"), data.filePath(QStringLiteral("speech-map.json")));
  p.files.insert(QStringLiteral("snippets.json"), snippetsFile);
  UserFolders f;
  p.files.insert(QStringLiteral("autocorrect.json"), f.getUserAutoCorrectFile());
  p.files.insert(QStringLiteral("phonetic-candidate-selection.json"), f.getCandidateSaveFile());
  p.layoutsDir = f.getUserLayoutPath();
  return p;
}

bool isPrivateKey(const QString &key) {
  return key == QLatin1String("online/geminiKey") || key.startsWith(QLatin1String("update/")) ||
         key.startsWith(QLatin1String("onboarding/"));
}

QByteArray create(const Paths &paths, QSettings &settings, const QString &appVersion) {
  QJsonObject files;
  for (auto it = paths.files.begin(); it != paths.files.end(); ++it) {
    QFile f(it.value());
    if (it.value().isEmpty() || !f.exists() || f.size() > kMaxFile || !f.open(QIODevice::ReadOnly)) continue;
    files.insert(it.key(), QString::fromUtf8(f.readAll()));
  }
  QJsonObject layouts;
  if (!paths.layoutsDir.isEmpty()) {
    const QFileInfoList list = QDir(paths.layoutsDir).entryInfoList({QStringLiteral("*.json")}, QDir::Files, QDir::Name);
    for (const QFileInfo &fi : list) {
      QFile f(fi.absoluteFilePath());
      if (fi.size() > 4 * 1024 * 1024 || !f.open(QIODevice::ReadOnly)) continue;
      layouts.insert(fi.fileName(), QString::fromUtf8(f.readAll()));
    }
  }
  QJsonObject set;
  settings.sync();
  for (const QString &k : settings.allKeys()) {
    if (isPrivateKey(k)) continue;
    set.insert(k, settingToJson(settings.value(k)));
  }
  QJsonObject root;
  root.insert(QStringLiteral("format"), QString::fromLatin1(kFormat));
  root.insert(QStringLiteral("version"), 1);
  root.insert(QStringLiteral("app"), appVersion);
  root.insert(QStringLiteral("created"), QDateTime::currentDateTimeUtc().toString(Qt::ISODate));
  root.insert(QStringLiteral("files"), files);
  root.insert(QStringLiteral("layouts"), layouts);
  root.insert(QStringLiteral("settings"), set);
  return QJsonDocument(root).toJson(QJsonDocument::Indented);
}

namespace {
bool parse(const QByteArray &backup, QJsonObject *out, QString *error) {
  QJsonParseError pe{};
  const QJsonDocument doc = QJsonDocument::fromJson(backup, &pe);
  if (pe.error != QJsonParseError::NoError || !doc.isObject()) {
    if (error) *error = QStringLiteral("ফাইলটি পড়া যায়নি (JSON নয়)");
    return false;
  }
  const QJsonObject root = doc.object();
  if (root.value(QStringLiteral("format")).toString() != QLatin1String(kFormat)) {
    if (error) *error = QStringLiteral("এটি মাত্রা-কী ব্যাকআপ ফাইল নয়");
    return false;
  }
  if (root.value(QStringLiteral("version")).toInt() > 1) {
    if (error) *error = QStringLiteral("নতুন সংস্করণের ব্যাকআপ — মাত্রা-কী আপডেট করুন");
    return false;
  }
  *out = root;
  return true;
}
}  // namespace

QStringList describe(const QByteArray &backup, QString *createdAt, QString *version) {
  QJsonObject root;
  QStringList out;
  if (!parse(backup, &root, nullptr)) return out;
  if (createdAt) *createdAt = root.value(QStringLiteral("created")).toString();
  if (version) *version = root.value(QStringLiteral("app")).toString();
  out = root.value(QStringLiteral("files")).toObject().keys();
  const int layouts = root.value(QStringLiteral("layouts")).toObject().size();
  if (layouts) out << QStringLiteral("layouts × %1").arg(layouts);
  const int settings = root.value(QStringLiteral("settings")).toObject().size();
  if (settings) out << QStringLiteral("settings × %1").arg(settings);
  return out;
}

Result restore(const QByteArray &backup, const Paths &paths, QSettings &settings, bool includeSettings) {
  Result r;
  QJsonObject root;
  if (!parse(backup, &root, &r.error)) return r;
  const QJsonObject files = root.value(QStringLiteral("files")).toObject();
  for (auto it = files.begin(); it != files.end(); ++it) {
    const QString target = paths.files.value(it.key());
    if (target.isEmpty()) continue;  // unknown file in the backup: ignored
    if (!writeFile(target, it.value().toString().toUtf8())) {
      r.error = QStringLiteral("লেখা যায়নি: %1").arg(target);
      return r;
    }
    ++r.files;
  }
  if (!paths.layoutsDir.isEmpty()) {
    const QJsonObject layouts = root.value(QStringLiteral("layouts")).toObject();
    for (auto it = layouts.begin(); it != layouts.end(); ++it) {
      if (!safeName(it.key()) || !it.key().endsWith(QLatin1String(".json"))) continue;
      if (writeFile(QDir(paths.layoutsDir).filePath(it.key()), it.value().toString().toUtf8())) ++r.layouts;
    }
  }
  if (includeSettings) {
    const QJsonObject set = root.value(QStringLiteral("settings")).toObject();
    for (auto it = set.begin(); it != set.end(); ++it) {
      if (isPrivateKey(it.key())) continue;
      settings.setValue(it.key(), settingFromJson(it.value()));
      ++r.settings;
    }
    settings.sync();
  }
  r.ok = true;
  return r;
}

}  // namespace BackupManager
