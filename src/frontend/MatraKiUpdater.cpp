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

#include "MatraKiUpdater.h"
#include "UpdateDialog.h"

#include <QCryptographicHash>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QPointer>
#include <QRegularExpression>
#include <QUrl>
#include <memory>

namespace {
const char *kApi = "https://api.github.com/repos/sojibcreates-maker/MatraKi-Keyboard/releases?per_page=30";
const char *kFeed = "https://sojibcreates-maker.github.io/MatraKi-Keyboard/updates.json";
const char *kReleases = "https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/latest";

QString stripV(QString v) {
  v = v.trimmed();
  if (v.startsWith('v') || v.startsWith('V')) v = v.mid(1);
  return v;
}

/* Does this release carry the package this platform installs from? */
bool hasPlatformAsset(const MatraKiReleaseAssets &assets) {
  for (const MatraKiReleaseAsset &a : assets) {
    const QString n = a.name.toLower();
#ifdef _WIN32
    if (n.endsWith(QStringLiteral("-windows-setup.exe")) || n.endsWith(QStringLiteral("-windows-x86_64.zip"))) return true;
#elif defined(__APPLE__)
    if (n.endsWith(QStringLiteral(".dmg"))) return true;
#else
    if (n.endsWith(QStringLiteral(".deb")) || n.endsWith(QStringLiteral(".rpm")) || n.endsWith(QStringLiteral(".appimage")) ||
        n.endsWith(QStringLiteral(".tar.gz")) || n == QStringLiteral("matraki-gui")) return true;
#endif
  }
#if defined(_WIN32) || defined(__APPLE__)
  return false;
#else
  return true;  // Linux users can always update from the release page
#endif
}

MatraKiReleaseAssets parseGithubAssets(const QJsonArray &array) {
  MatraKiReleaseAssets assets;
  for (const QJsonValue &value : array) {
    const QJsonObject obj = value.toObject();
    MatraKiReleaseAsset asset;
    asset.name = obj.value(QStringLiteral("name")).toString().trimmed();
    asset.url = obj.value(QStringLiteral("browser_download_url")).toString().trimmed();
    asset.size = static_cast<qint64>(obj.value(QStringLiteral("size")).toDouble(0));
    if (asset.name.isEmpty() || !asset.url.startsWith(QStringLiteral("https://"), Qt::CaseInsensitive)) continue;
    if (obj.value(QStringLiteral("state")).toString(QStringLiteral("uploaded")) != QLatin1String("uploaded")) continue;
    assets.append(asset);
  }
  return assets;
}

bool parseGithub(const QByteArray &body, MatraKiRelease *out) {
  const QJsonArray list = QJsonDocument::fromJson(body).array();
  static const QRegularExpression desktopTag(QStringLiteral("^[vV]?\\d+\\.\\d+(\\.\\d+)?$"));
  for (const QJsonValue &v : list) {
    const QJsonObject o = v.toObject();
    if (o.value(QStringLiteral("draft")).toBool() || o.value(QStringLiteral("prerelease")).toBool()) continue;
    const QString tag = o.value(QStringLiteral("tag_name")).toString().trimmed();
    if (!desktopTag.match(tag).hasMatch()) continue;  // android-v3.24 etc.
    MatraKiRelease r;
    r.assets = parseGithubAssets(o.value(QStringLiteral("assets")).toArray());
    if (!hasPlatformAsset(r.assets)) continue;  // build still running
    r.version = stripV(tag);
    r.title = o.value(QStringLiteral("name")).toString().trimmed();
    r.notes = o.value(QStringLiteral("body")).toString().trimmed();
    r.pageUrl = o.value(QStringLiteral("html_url")).toString(QString::fromLatin1(kReleases));
    r.source = QStringLiteral("GitHub");
    *out = r;
    return true;
  }
  return false;
}

bool parseFeed(const QByteArray &body, MatraKiRelease *out) {
  const QJsonObject root = QJsonDocument::fromJson(body).object();
  if (root.isEmpty()) return false;
#ifdef _WIN32
  const QJsonObject plat = root.value(QStringLiteral("updates")).toObject().value(QStringLiteral("windows")).toObject();
#elif defined(__APPLE__)
  const QJsonObject plat = root.value(QStringLiteral("updates")).toObject().value(QStringLiteral("macos")).toObject();
#else
  const QJsonObject plat = root.value(QStringLiteral("updates")).toObject().value(QStringLiteral("linux")).toObject();
#endif
  MatraKiRelease r;
  r.version = stripV(plat.value(QStringLiteral("latest-version")).toString());
  if (r.version.isEmpty()) r.version = stripV(root.value(QStringLiteral("latest_version")).toString());
  if (r.version.isEmpty()) return false;
  r.title = root.value(QStringLiteral("release_title")).toString();
  r.notes = root.value(QStringLiteral("changelog")).toString();
  if (r.notes.isEmpty()) r.notes = plat.value(QStringLiteral("changelog")).toString();
  r.pageUrl = root.value(QStringLiteral("github_release_url")).toString(QString::fromLatin1(kReleases));
  r.source = QStringLiteral("feed");
  auto add = [&r, &plat](const char *key, const char *sizeKey) {
    const QString url = plat.value(QLatin1String(key)).toString().trimmed();
    if (!url.startsWith(QStringLiteral("https://"))) return;
    const QString name = QUrl(url).fileName();
    if (!name.contains(QLatin1Char('.'))) return;  // a release page, not a file
    MatraKiReleaseAsset a;
    a.name = name;
    a.url = url;
    a.size = static_cast<qint64>(plat.value(QLatin1String(sizeKey)).toDouble(0));
    r.assets.append(a);
  };
  add("download-url", "download-size");
  if (!r.assets.isEmpty()) r.assets.first().sha256 = plat.value(QStringLiteral("download-sha256")).toString().trimmed().toLower();
  add("zip-url", "zip-size");
  add("appimage-url", "appimage-size");
  add("rpm-url", "rpm-size");
  *out = r;
  return true;
}

QString describe(QNetworkReply *reply) {
  const int http = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
  switch (reply->error()) {
    case QNetworkReply::HostNotFoundError:
    case QNetworkReply::TemporaryNetworkFailureError:
    case QNetworkReply::NetworkSessionFailedError:
    case QNetworkReply::UnknownNetworkError:
      return QStringLiteral("ইন্টারনেট সংযোগ পাওয়া যায়নি");
    case QNetworkReply::TimeoutError:
    case QNetworkReply::OperationCanceledError:
      return QStringLiteral("সার্ভার সময়মতো সাড়া দেয়নি");
    case QNetworkReply::SslHandshakeFailedError:
      return QStringLiteral("নিরাপদ (HTTPS) সংযোগ তৈরি হয়নি");
    default:
      break;
  }
  if (http == 403 || http == 429) return QStringLiteral("GitHub সাময়িকভাবে অনুরোধ সীমিত করেছে");
  if (http >= 400) return QStringLiteral("সার্ভার ত্রুটি (HTTP %1)").arg(http);
  return QStringLiteral("নেটওয়ার্ক ত্রুটি (%1)").arg(int(reply->error()));
}

QNetworkRequest makeRequest(const QString &url) {
  QNetworkRequest req{QUrl(url)};
  req.setRawHeader("User-Agent", QByteArray("MatraKi-Keyboard-Updater/") + PROJECT_VERSION);
  req.setRawHeader("Accept", "application/vnd.github+json, application/json");
  req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
#if QT_VERSION >= QT_VERSION_CHECK(5, 15, 0)
  req.setTransferTimeout(15000);
#endif
  return req;
}
} // namespace

MatraKiReleaseAsset MatraKiUpdater::windowsSetupAsset(const MatraKiRelease &release) {
  for (const MatraKiReleaseAsset &a : release.assets) {
    if (a.name.toLower().endsWith(QStringLiteral("-windows-setup.exe"))) return a;
  }
  return MatraKiReleaseAsset();
}

QString MatraKiUpdater::sha256OfFile(const QString &path) {
  QFile f(path);
  if (!f.open(QIODevice::ReadOnly)) return QString();
  QCryptographicHash h(QCryptographicHash::Sha256);
  if (!h.addData(&f)) return QString();
  return QString::fromLatin1(h.result().toHex()).toLower();
}

void MatraKiUpdater::fetchExpectedSha256(QObject *context, const MatraKiRelease &release, const QString &assetName,
                                         const HashCallback &done) {
  for (const MatraKiReleaseAsset &a : release.assets) {
    if (a.name == assetName && a.sha256.size() == 64) {
      done(a.sha256);
      return;
    }
  }
  QString sumsUrl;
  for (const MatraKiReleaseAsset &a : release.assets) {
    const QString n = a.name.toLower();
    if (n.contains(QStringLiteral("sha256sums")) && n.endsWith(QStringLiteral(".txt"))) sumsUrl = a.url;
  }
  if (sumsUrl.isEmpty()) {
    done(QString());
    return;
  }
  auto *nam = new QNetworkAccessManager(context);
  QPointer<QObject> ctx(context);
  QNetworkReply *reply = nam->get(makeRequest(sumsUrl));
  QObject::connect(reply, &QNetworkReply::finished, nam, [nam, reply, ctx, assetName, done]() {
    reply->deleteLater();
    nam->deleteLater();
    QString found;
    if (reply->error() == QNetworkReply::NoError) {
      /* "<64 hex>  <file name>" (sha256sum format; '*' marks binary mode). */
      const QStringList lines = QString::fromUtf8(reply->readAll()).split(QLatin1Char('\n'));
      static const QRegularExpression re(QStringLiteral("^([0-9a-fA-F]{64})\\s+\\*?(.+)$"));
      for (const QString &line : lines) {
        const QRegularExpressionMatch m = re.match(line.trimmed());
        if (m.hasMatch() && QFileInfo(m.captured(2).trimmed()).fileName() == assetName) {
          found = m.captured(1).toLower();
          break;
        }
      }
    }
    if (ctx) done(found);
  });
}

QString MatraKiUpdater::githubReleasesApiUrl() { return QString::fromLatin1(kApi); }
QString MatraKiUpdater::feedUrl() { return QString::fromLatin1(kFeed); }

bool MatraKiUpdater::isRemoteVersionNewer(const QString &remoteVer, const QString &localVer) {
  const QStringList rParts = stripV(remoteVer).split('.');
  const QStringList lParts = stripV(localVer).split('.');
  const int count = qMax(rParts.size(), lParts.size());
  for (int i = 0; i < count; ++i) {
    const int rv = (i < rParts.size()) ? rParts.at(i).toInt() : 0;
    const int lv = (i < lParts.size()) ? lParts.at(i).toInt() : 0;
    if (rv > lv) return true;
    if (rv < lv) return false;
  }
  return false;
}

void MatraKiUpdater::fetchLatest(QObject *context, const Callback &done) {
  auto *nam = new QNetworkAccessManager(context);
  QPointer<QObject> ctx(context);
  const bool noCtx = context == nullptr;
  QNetworkReply *api = nam->get(makeRequest(githubReleasesApiUrl()));
  QObject::connect(api, &QNetworkReply::finished, nam, [nam, api, done, ctx, noCtx]() {
    api->deleteLater();
    MatraKiRelease rel;
    QString apiError;
    if (api->error() == QNetworkReply::NoError) {
      if (parseGithub(api->readAll(), &rel)) {
        nam->deleteLater();
        if (noCtx || ctx) done(true, rel, QString());
        return;
      }
      apiError = QStringLiteral("GitHub-এ কোনো ডেস্কটপ রিলিজ পাওয়া যায়নি");
    } else {
      apiError = describe(api);
    }
    QNetworkReply *feed = nam->get(makeRequest(feedUrl()));
    QObject::connect(feed, &QNetworkReply::finished, nam, [nam, feed, done, ctx, noCtx, apiError]() {
      feed->deleteLater();
      nam->deleteLater();
      MatraKiRelease r;
      if (feed->error() == QNetworkReply::NoError && parseFeed(feed->readAll(), &r)) {
        if (noCtx || ctx) done(true, r, QString());
        return;
      }
      const QString feedError = feed->error() == QNetworkReply::NoError ? QStringLiteral("আপডেট ফিড পড়া যায়নি")
                                                                       : describe(feed);
      if (noCtx || ctx) done(false, MatraKiRelease(), apiError == feedError ? apiError : apiError + QStringLiteral(" · ") + feedError);
    });
  });
}

void MatraKiUpdater::check(QWidget *parent, bool silent) {
  if (!silent) {
    auto *dlg = new UpdateDialog(parent);
    dlg->setAttribute(Qt::WA_DeleteOnClose);
    dlg->show();
    dlg->raise();
    dlg->activateWindow();
    dlg->startCheck();
    return;
  }
  QPointer<QWidget> owner(parent);
  fetchLatest(parent, [owner](bool ok, const MatraKiRelease &rel, const QString &) {
    if (!ok || !owner || !isRemoteVersionNewer(rel.version, QStringLiteral(PROJECT_VERSION))) return;
    auto *dlg = new UpdateDialog(owner);
    dlg->setAttribute(Qt::WA_DeleteOnClose);
    dlg->showRelease(rel);
    dlg->show();
  });
}
