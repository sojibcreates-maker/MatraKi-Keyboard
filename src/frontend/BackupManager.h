/*
 *  MatraKi Keyboard — full backup / restore (.matrakibackup, 1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  One JSON file with everything the user taught MatraKi: learned words
 *  (with counts and last use), riti's remembered choices, auto-correct,
 *  snippets, speech map, recent sentences, own layouts and the settings.
 *  The Gemini API key is never written (it is tied to this Windows user).
 *  Qt Core only; the round trip is unit-tested on Linux.
 */

#ifndef MATRAKI_BACKUP_MANAGER_H
#define MATRAKI_BACKUP_MANAGER_H

#include <QByteArray>
#include <QMap>
#include <QString>
#include <QStringList>

class QSettings;

namespace BackupManager {

struct Paths {
  /* logical name ("user-words.tsv", "snippets.json" …) -> file path */
  QMap<QString, QString> files;
  /* folder of the user's own layout files (*.json), may be empty */
  QString layoutsDir;
};

/* The files MatraKi keeps for the user; @snippetsFile from SnippetsDialog. */
Paths defaultPaths(const QString &snippetsFile);

/* Settings keys never put into a backup. */
bool isPrivateKey(const QString &key);

QByteArray create(const Paths &paths, QSettings &settings, const QString &appVersion);

struct Result {
  bool ok = false;
  QString error;   // Bangla
  int files = 0;
  int layouts = 0;
  int settings = 0;
};
/* @includeSettings false restores only the data files. Existing files are
   replaced (the caller asks first). */
Result restore(const QByteArray &backup, const Paths &paths, QSettings &settings, bool includeSettings = true);

/* What a backup holds, for the confirmation question. */
QStringList describe(const QByteArray &backup, QString *createdAt = nullptr, QString *version = nullptr);

}  // namespace BackupManager

#endif  // MATRAKI_BACKUP_MANAGER_H
