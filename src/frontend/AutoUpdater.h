/*
 *  MatraKi Keyboard — automatic background updates (1.5.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  When a newer release exists, the Windows installer is downloaded in the
 *  background, checked (size and the SHA-256 the release publishes),
 *  installed silently (Inno Setup /VERYSILENT) once the user is idle, and
 *  MatraKi starts again. No browser, no dialog. The Microsoft Store (MSIX)
 *  build never uses it: the Store updates the app.
 */

#ifndef MATRAKI_AUTOUPDATER_H
#define MATRAKI_AUTOUPDATER_H

#include <QObject>
#include <QString>

#include "MatraKiUpdater.h"

class QFile;
class QNetworkAccessManager;
class QNetworkReply;
class QTimer;

class AutoUpdater : public QObject {
  Q_OBJECT
public:
  explicit AutoUpdater(QObject *parent = nullptr);
  ~AutoUpdater() override;

  /* Start with a release a check found newer. Returns false (nothing
     started) when this build or release cannot update automatically. */
  bool start(const MatraKiRelease &release);
  bool isBusy() const { return busy_; }

  /* "Silent install" arguments for the Inno Setup installer. */
  static QString silentArguments();

signals:
  /* 0-100 while downloading; -1 when unknown. */
  void progress(int percent);
  /* A short Bangla line for the tray tooltip / toast. */
  void status(const QString &text);
  /* Automatic update gave up (the caller falls back to the notification). */
  void failed(const QString &reason);
  /* The installer runs; MatraKi quits in a moment. */
  void installing();

private:
  void download();
  void onFinished();
  void verifyAndWait();
  void tryInstall();
  void fail(const QString &why);

  MatraKiRelease release_;
  MatraKiReleaseAsset asset_;
  QString expectedSha_;
  QString path_;
  QNetworkAccessManager *nam_ = nullptr;
  QNetworkReply *reply_ = nullptr;
  QFile *file_ = nullptr;
  QTimer *idleTimer_ = nullptr;
  int lastPercent_ = -10;
  bool busy_ = false;
};

#endif // MATRAKI_AUTOUPDATER_H
