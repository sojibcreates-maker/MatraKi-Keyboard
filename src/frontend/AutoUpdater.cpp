/*
 *  MatraKi Keyboard — automatic background updates (1.5.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "AutoUpdater.h"

#include <QApplication>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QStandardPaths>
#include <QTimer>
#include <QUrl>
#include <QPointer>
#include <thread>

#ifdef _WIN32
#include <windows.h>
#include <shellapi.h>
#endif

#include "WinIntegration.h"

namespace {
QString cacheDir() {
  QString root = QStandardPaths::writableLocation(QStandardPaths::CacheLocation);
  if (root.isEmpty()) root = QDir::tempPath() + QStringLiteral("/matraki-cache");
  const QString dir = root + QStringLiteral("/updates");
  QDir().mkpath(dir);
  return dir;
}

/* Seconds since the last keyboard / mouse input anywhere in Windows. */
int idleSeconds() {
#ifdef _WIN32
  LASTINPUTINFO lii;
  lii.cbSize = sizeof(lii);
  if (GetLastInputInfo(&lii)) return int((GetTickCount() - lii.dwTime) / 1000);
#endif
  return 3600;
}
} // namespace

AutoUpdater::AutoUpdater(QObject *parent) : QObject(parent) {}

AutoUpdater::~AutoUpdater() {
  if (reply_) {
    reply_->abort();
    reply_->deleteLater();
  }
  delete file_;
}

QString AutoUpdater::silentArguments() {
  /* /VERYSILENT: no wizard, no progress window; /SUPPRESSMSGBOXES: no
     questions; /CLOSEAPPLICATIONS: close anything still holding the files;
     /NORESTART: never reboot; /relaunch=1: the setup's [Run] entry starts
     MatraKi again when it is done (see build-win-mac.yml). */
  return QStringLiteral("/VERYSILENT /SP- /SUPPRESSMSGBOXES /NORESTART /CLOSEAPPLICATIONS /RESTARTAPPLICATIONS /relaunch=1");
}

bool AutoUpdater::start(const MatraKiRelease &release) {
#ifndef _WIN32
  Q_UNUSED(release);
  return false;
#else
  if (busy_ || WinIntegration::isPackaged()) return false;
  asset_ = MatraKiUpdater::windowsSetupAsset(release);
  if (!asset_.isValid()) return false;
  release_ = release;
  busy_ = true;
  emit status(QStringLiteral("আপডেট খোঁজা হচ্ছে…"));
  /* Integrity first: without a published SHA-256 nothing is installed
     silently (the user gets the usual one-click notification instead). */
  MatraKiUpdater::fetchExpectedSha256(this, release_, asset_.name, [this](const QString &sha) {
    if (sha.size() != 64) {
      fail(QStringLiteral("এই রিলিজের SHA-256 চেকসাম পাওয়া যায়নি"));
      return;
    }
    expectedSha_ = sha;
    /* Downloaded already (e.g. before a restart) and still intact? */
    path_ = cacheDir() + QLatin1Char('/') + QFileInfo(asset_.name).fileName();
    if (QFileInfo::exists(path_) && MatraKiUpdater::sha256OfFile(path_) == expectedSha_) {
      verifyAndWait();
      return;
    }
    download();
  });
  return true;
#endif
}

void AutoUpdater::download() {
  QFile::remove(path_);
  file_ = new QFile(path_);
  if (!file_->open(QIODevice::WriteOnly)) {
    delete file_;
    file_ = nullptr;
    fail(QStringLiteral("ডাউনলোড ফাইল তৈরি করা যায়নি"));
    return;
  }
  if (!nam_) nam_ = new QNetworkAccessManager(this);
  QNetworkRequest req{QUrl(asset_.url)};
  req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
  req.setRawHeader("User-Agent", QByteArray("MatraKi-Keyboard-AutoUpdate/") + PROJECT_VERSION);
  req.setRawHeader("Accept", "application/octet-stream");
  reply_ = nam_->get(req);
  emit status(QStringLiteral("আপডেট হচ্ছে… v%1 ডাউনলোড হচ্ছে").arg(release_.version));
  connect(reply_, &QNetworkReply::readyRead, this, [this]() {
    if (file_ && reply_) file_->write(reply_->readAll());
  });
  connect(reply_, &QNetworkReply::downloadProgress, this, [this](qint64 got, qint64 total) {
    if (total <= 0) total = asset_.size;
    const int pct = total > 0 ? int(qBound<qint64>(0, got * 100 / total, 100)) : -1;
    if (pct >= 0 && pct - lastPercent_ < 5 && pct != 100) return;
    lastPercent_ = pct;
    emit progress(pct);
  });
  connect(reply_, &QNetworkReply::finished, this, &AutoUpdater::onFinished);
}

void AutoUpdater::onFinished() {
  if (!reply_) return;
  const bool ok = reply_->error() == QNetworkReply::NoError &&
                  reply_->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt() < 400;
  if (file_) {
    file_->write(reply_->readAll());
    file_->close();
    delete file_;
    file_ = nullptr;
  }
  reply_->deleteLater();
  reply_ = nullptr;
  if (!ok) {
    QFile::remove(path_);
    fail(QStringLiteral("ডাউনলোড ব্যর্থ হয়েছে"));
    return;
  }
  verifyAndWait();
}

void AutoUpdater::verifyAndWait() {
  const qint64 size = QFileInfo(path_).size();
  if (asset_.size > 0 && size != asset_.size) {
    QFile::remove(path_);
    fail(QStringLiteral("ডাউনলোড করা ফাইলের আকার মেলেনি"));
    return;
  }
  const QString got = MatraKiUpdater::sha256OfFile(path_);
  if (got != expectedSha_) {
    QFile::remove(path_);
    fail(QStringLiteral("SHA-256 মেলেনি — ফাইলটি বাতিল করা হয়েছে"));
    return;
  }
  {
    QFile f(path_);
    if (!f.open(QIODevice::ReadOnly) || f.read(2) != QByteArray("MZ")) {
      QFile::remove(path_);
      fail(QStringLiteral("ফাইলটি বৈধ Windows ইনস্টলার নয়"));
      return;
    }
  }
  emit progress(100);
  emit status(QStringLiteral("✓ v%1 ডাউনলোড ও যাচাই হয়েছে — কম্পিউটার ফাঁকা থাকলে ইনস্টল হবে").arg(release_.version));
  /* Install when the user has not typed for a minute, so MatraKi never
     disappears in the middle of a sentence; at most ~45 minutes later. */
  if (!idleTimer_) {
    idleTimer_ = new QTimer(this);
    idleTimer_->setInterval(15000);
    connect(idleTimer_, &QTimer::timeout, this, &AutoUpdater::tryInstall);
  }
  idleTimer_->setProperty("ticks", 0);
  idleTimer_->start();
  tryInstall();
}

void AutoUpdater::tryInstall() {
  const int ticks = idleTimer_ ? idleTimer_->property("ticks").toInt() + 1 : 999;
  if (idleTimer_) idleTimer_->setProperty("ticks", ticks);
  if (idleSeconds() < 60 && ticks < 180) return;
  if (idleTimer_) idleTimer_->stop();
#ifdef _WIN32
  emit installing();
  const std::wstring file = QDir::toNativeSeparators(path_).toStdWString();
  const std::wstring params = silentArguments().toStdWString();
  /* 1.5.1: on a worker thread. ShellExecuteEx waits for the Windows (UAC)
     answer; on the GUI thread that froze the keyboard hook, so typing in
     every app stalled until someone answered the prompt. */
  QPointer<AutoUpdater> self(this);
  std::thread([self, file, params]() {
    SHELLEXECUTEINFOW sei;
    ZeroMemory(&sei, sizeof(sei));
    sei.cbSize = sizeof(sei);
    sei.fMask = SEE_MASK_NOASYNC | SEE_MASK_FLAG_NO_UI;
    sei.lpVerb = L"open";
    sei.lpFile = file.c_str();
    sei.lpParameters = params.c_str();
    sei.nShow = SW_HIDE;
    const bool ok = ShellExecuteExW(&sei) != FALSE;
    const DWORD err = ok ? 0 : GetLastError();
    QMetaObject::invokeMethod(qApp, [self, ok, err]() {
      if (!ok) {
        if (self) {
          self->fail(err == ERROR_CANCELLED ? QStringLiteral("Windows-এর অনুমতি দেওয়া হয়নি")
                                            : QStringLiteral("ইনস্টলার চালানো যায়নি (ত্রুটি %1)").arg(err));
        }
        return;
      }
      /* Let the installer replace MatraKi.exe; it starts MatraKi again. */
      QTimer::singleShot(1500, qApp, []() { QApplication::exit(0); });
    }, Qt::QueuedConnection);
  }).detach();
#else
  fail(QStringLiteral("শুধু Windows-এ"));
#endif
}

void AutoUpdater::fail(const QString &why) {
  busy_ = false;
  if (idleTimer_) idleTimer_->stop();
  emit failed(why);
}
