/*
 *  MatraKi
 *  Copyright (C) 2015-2016 Muhammad Mominul Huque <mominul2082@gmail.com>
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

/* Layout handling code for the frontend. */

#include <QJsonDocument>
#include <QFile>
#include <QDir>
#include <QFileInfo>
#include <QJsonObject>
#include <QDateTime>
#include <QHash>
#include "Layout.h"
#include "Settings.h"
#include "FileSystem.h"

Layout *gLayout;

Layout::~Layout() {
  // Close the file handler
  fin.close();
}

void Layout::loadLayout(QString path) {
  // Open the given layout file
  fin.setFileName(path);
  fin.open(QIODevice::ReadOnly);
  QByteArray data = fin.readAll();

  // Load Layout(Json) file
  QJsonDocument json(QJsonDocument::fromJson(data));
  lf = json.object();
  // Load it's Description
  loadDesc();

  fin.close();
}

void Layout::loadDesc() {
  // Load Layout Description
  // Layout File Type
  QString type = lf.value("info").toObject().value("type").toString();
  if (type == "phonetic") {
    lD.type = Layout_Phonetic;
  } else {
    lD.type = Layout_Fixed;
  }

  // Get values
  // Layout File Version
  lD.fileVer = lf.value("info").toObject().value("version").toInt();
  // Layout Name
  lD.name = lf.value("info").toObject().value("layout").toObject().value("name").toString();
  // Layout Version
  lD.ver = lf.value("info").toObject().value("layout").toObject().value("version").toString();
  // Layout Image 0
  lD.image0.clear();
  if(!lf.value("info").toObject().value("layout").toObject().value("image0").isUndefined()) {
    lD.image0 = lf.value("info").toObject().value("layout").toObject().value("image0").toString().toUtf8();
  }
  // Layout Image 1
  lD.image1.clear();
  if(!lf.value("info").toObject().value("layout").toObject().value("image1").isUndefined()) {
    lD.image1 = lf.value("info").toObject().value("layout").toObject().value("image1").toString().toUtf8();
  }
  // Layout Develper Name
  lD.devName = lf.value("info").toObject().value("layout").toObject().value("developer").toObject().value(
      "name").toString();
  // Layout Developer Comment
  lD.devComment = lf.value("info").toObject().value("layout").toObject().value("developer").toObject().value(
      "comment").toString();
}

LayoutDesc Layout::getDesc() {
  // We have loaded Loaded LayoutDesc earlier, so just return it
  return lD;
}

namespace {
/* Data files that share the data folder with the layouts. On Windows (and
   in the portable/macOS packages) every data/*.json sits next to the
   layouts, and v1.3.0 parsed each of them as a layout: ~120 MB of JSON at
   start-up, and a blank, nameless row in the layout menu for each one. */
bool isKnownDataFile(const QString &file) {
  static const QStringList known = {
      QStringLiteral("dictionary.json"), QStringLiteral("suffix.json"),
      QStringLiteral("regex.json"), QStringLiteral("autocorrect.json"),
      QStringLiteral("snippets.json"), QStringLiteral("transliteration.json"),
      QStringLiteral("phonetic-candidate-selection.json"),
      QStringLiteral("phonetic-next-word.json"), QStringLiteral("ai-language-model.json")};
  return known.contains(file, Qt::CaseInsensitive) ||
         file.startsWith(QStringLiteral("ai-language-model"), Qt::CaseInsensitive);
}

/* Real layouts are well below 2 MB; anything bigger is a data file. */
constexpr qint64 kMaxLayoutFileSize = 4 * 1024 * 1024;
} // namespace

LayoutList Layout::searchLayoutsEx(QDir dir) {
  LayoutList layoutList;
  const QFileInfoList flist = dir.entryInfoList(QStringList("*.json"), QDir::Files, QDir::Name);
  for (const QFileInfo &info : flist) {
    if (isKnownDataFile(info.fileName()) || info.size() > kMaxLayoutFileSize) continue;

    /* 1.6.0: names are cached by path + size + time, so refreshing the
       layout menu (theme switch, a saved layout) does not parse every file
       again on the UI thread. */
    struct Cached { qint64 size; QDateTime mtime; QString name; };
    static QHash<QString, Cached> cache;
    const QString path = info.absoluteFilePath();
    QString name;
    auto hit = cache.constFind(path);
    if (hit != cache.constEnd() && hit->size == info.size() && hit->mtime == info.lastModified()) {
      name = hit->name;
    } else {
      QFile file(path);
      if (!file.open(QIODevice::ReadOnly)) continue;
      const QJsonObject root = QJsonDocument::fromJson(file.readAll()).object();
      file.close();
      name = root.value("info").toObject().value("layout").toObject().value("name").toString().trimmed();
      cache.insert(path, Cached{info.size(), info.lastModified(), name});
    }
    if (name.isEmpty()) continue; // not a layout file

    // A user layout with the same name replaces the bundled one.
    if (!layoutMap.contains(name) && !layoutList.contains(name)) layoutList << name;
    layoutMap[name] = info.absoluteFilePath();
  }
  return layoutList;
}

LayoutList Layout::searchLayouts() {
  LayoutList lst;

  // Clean the internal map and lists
  layoutMap.clear();

  QDir dir;
  dir.setPath(LayoutsFilePath());
  lst << searchLayoutsEx(dir);

  dir.setPath(folders.getUserLayoutPath());
  if (dir.exists()) {
    lst << searchLayoutsEx(dir);
  } else {
    return lst;
  }

  return lst;
}

void Layout::setLayout(QString name) {
  // Ignore names that are not known layouts (never store a bogus path).
  if (!layoutMap.contains(name)) return;
  // Get the actual path and load the layout
  loadLayout(layoutMap[name]);
  gSettings->setLayoutName(name);
  gSettings->setLayoutPath(layoutMap[name]);
}
