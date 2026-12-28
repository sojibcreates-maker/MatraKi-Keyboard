/*
 *  MatraKi Keyboard
 *  Update checker
 *  Copyright (C) 2026 Md Sojib Hossain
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
 */

#ifndef MATRAKIUPDATER_H
#define MATRAKIUPDATER_H

#include <QList>
#include <QString>
#include <functional>

class QObject;
class QWidget;

/** One downloadable file attached to a release. */
struct MatraKiReleaseAsset {
  QString name;
  QString url;
  qint64 size = 0;

  bool isValid() const { return !url.isEmpty(); }
};

using MatraKiReleaseAssets = QList<MatraKiReleaseAsset>;

/** The newest desktop release, as read live from GitHub (or the feed). */
struct MatraKiRelease {
  QString version;   // "1.3.2"
  QString title;
  QString notes;     // Markdown release notes of that version
  QString pageUrl;   // release page
  MatraKiReleaseAssets assets;
  QString source;    // "GitHub" / "feed"

  bool isValid() const { return !version.isEmpty(); }
};

class MatraKiUpdater {
public:
  /* The URLs the app reads, in order. */
  static QString githubReleasesApiUrl();
  static QString feedUrl();

  /* Interactive check: opens the update dialog at once ("checking…"), which
     then shows the live result, an honest error with retry, or the update.
     With @silent the dialog only appears when a newer version exists. */
  static void check(QWidget *parent, bool silent = false);

  /* Fetch the newest desktop release: GitHub Releases API first (skipping
     android-* and releases whose installer for this OS is not uploaded
     yet), the website feed second. @done gets ok=false and a Bangla
     reason when neither answered. */
  using Callback = std::function<void(bool ok, const MatraKiRelease &release, const QString &error)>;
  static void fetchLatest(QObject *context, const Callback &done);

  /* True when @remoteVer is newer than @localVer. */
  static bool isRemoteVersionNewer(const QString &remoteVer, const QString &localVer);
};

#endif // MATRAKIUPDATER_H
