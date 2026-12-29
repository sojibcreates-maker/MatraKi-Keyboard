/*
 *  MatraKi Keyboard — Bangla spell-check underline (1.5.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "BanglaSpellHighlighter.h"

#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>
#include <QTextCharFormat>
#include <QThread>
#include <QMutex>
#include <atomic>

#include "FileSystem.h"
#include "ThemeManager.h"

namespace {
/* য় ড় ঢ় in one code point, the dictionary's form. */
QString unify(QString w) {
  w.replace(QStringLiteral("\u09AF\u09BC"), QStringLiteral("\u09DF"));
  w.replace(QStringLiteral("\u09A1\u09BC"), QStringLiteral("\u09DC"));
  w.replace(QStringLiteral("\u09A2\u09BC"), QStringLiteral("\u09DD"));
  w.remove(QChar(0x200C));
  w.remove(QChar(0x200D));
  return w;
}
} // namespace

BanglaSpellHighlighter::BanglaSpellHighlighter(QTextDocument *doc) : QSyntaxHighlighter(doc) {}

namespace {
std::atomic<bool> gLoaded{false};
QMutex gLoadMutex;
QSet<QString> gSet;
}  // namespace

bool BanglaSpellHighlighter::isLoaded() { return gLoaded.load(); }

void BanglaSpellHighlighter::preloadAsync() {
  static bool started = false;
  if (started || gLoaded.load()) return;
  started = true;
  QThread *t = QThread::create([]() { words(); });
  QObject::connect(t, &QThread::finished, t, &QObject::deleteLater);
  t->start(QThread::LowPriority);
}

const QSet<QString> &BanglaSpellHighlighter::words() {
  if (gLoaded.load()) return gSet;
  QMutexLocker lock(&gLoadMutex);
  if (gLoaded.load()) return gSet;
  QSet<QString> &set = gSet;
  const QString dir = DatabasePath();
  {
    QFile f(dir + QStringLiteral("/dictionary.json"));
    if (f.open(QIODevice::ReadOnly)) {
      const QJsonObject o = QJsonDocument::fromJson(f.readAll()).object();
      for (auto it = o.begin(); it != o.end(); ++it) {
        for (const QJsonValue &v : it.value().toArray()) set.insert(v.toString());
      }
    }
  }
  {
    QFile f(dir + QStringLiteral("/bn-corpus-model.json"));
    if (f.open(QIODevice::ReadOnly)) {
      const QJsonObject u = QJsonDocument::fromJson(f.readAll()).object().value(QStringLiteral("unigrams")).toObject();
      for (auto it = u.begin(); it != u.end(); ++it) set.insert(it.key());
    }
  }
  gLoaded.store(true);
  return set;
}

bool BanglaSpellHighlighter::isKnown(const QString &word) {
  const QSet<QString> &w = words();
  if (w.isEmpty()) return true;  // no data: never mark anything
  const QString u = unify(word);
  if (w.contains(u)) return true;
  /* Common endings on a known stem (কে, রা, গুলো, টি …). */
  static const QStringList suffixes = {
      QStringLiteral("গুলোকে"), QStringLiteral("গুলোর"), QStringLiteral("গুলো"), QStringLiteral("গুলি"),
      QStringLiteral("দের"), QStringLiteral("টির"), QStringLiteral("টা"), QStringLiteral("টি"), QStringLiteral("কে"),
      QStringLiteral("রা"), QStringLiteral("ের"), QStringLiteral("র"), QStringLiteral("ে"), QStringLiteral("ও"),
      QStringLiteral("ই"), QStringLiteral("তে"), QStringLiteral("য়")};
  for (const QString &s : suffixes) {
    if (u.size() > s.size() + 1 && u.endsWith(s) && w.contains(u.left(u.size() - s.size()))) return true;
  }
  return false;
}

void BanglaSpellHighlighter::highlightBlock(const QString &text) {
  static const QRegularExpression word(QStringLiteral("[\u0980-\u09E3\u09F0-\u09FF\u200C\u200D]+"));
  QTextCharFormat bad;
  bad.setUnderlineStyle(QTextCharFormat::WaveUnderline);
  bad.setUnderlineColor(QColor(ThemeManager::instance().palette().danger));
  auto it = word.globalMatch(text);
  while (it.hasNext()) {
    const QRegularExpressionMatch m = it.next();
    const QString w = m.captured(0);
    if (w.size() < 2) continue;
    if (!isKnown(w)) setFormat(int(m.capturedStart(0)), int(m.capturedLength(0)), bad);
  }
}
