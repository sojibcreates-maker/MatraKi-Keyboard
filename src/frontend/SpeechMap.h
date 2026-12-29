/*
 *  MatraKi Keyboard — speech mapping (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  The user's own voice replacements: a spoken phrase ("আমার ইমেইল")
 *  becomes a text ("sojib@example.com") before voice typing types it.
 *  Stored in speech-map.json in the user data folder; local only.
 *  Qt Core only (unit-tested on Linux).
 */

#ifndef MATRAKI_SPEECH_MAP_H
#define MATRAKI_SPEECH_MAP_H

#include <QList>
#include <QString>

namespace SpeechMap {

struct Entry {
  QString phrase;  // what is said
  QString text;    // what is typed
  bool operator==(const Entry &o) const { return phrase == o.phrase && text == o.text; }
};

/* Replace every whole-phrase occurrence (case-insensitive, spaces
   collapsed, longest phrase first; a phrase never matches inside a
   longer word). */
QString apply(const QString &recognised, const QList<Entry> &entries);

/* speech-map.json in the user data folder (override for tests). */
QString filePath();
void setFilePathForTest(const QString &path);

QList<Entry> load();
bool save(const QList<Entry> &entries);
/* Cached copy, re-read when the file changed. */
const QList<Entry> &cached();

/* Parse / write the JSON form {"version":1,"entries":[{"phrase":..,"text":..}]}. */
QList<Entry> fromJson(const QByteArray &json, bool *ok = nullptr);
QByteArray toJson(const QList<Entry> &entries);

}  // namespace SpeechMap

#endif  // MATRAKI_SPEECH_MAP_H
