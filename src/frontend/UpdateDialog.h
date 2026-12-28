/*
 *  MatraKi Keyboard
 *  Software Update dialog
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
 *
 *  Live check (GitHub Releases, then the website feed), the real release
 *  notes of the new version, one-click "এখনই আপডেট করুন": download with
 *  progress (cancelable) + size check, then
 *   - Windows: run the Inno Setup installer silently
 *     (/SILENT /CLOSEAPPLICATIONS /RESTARTAPPLICATIONS /relaunch=1) and quit
 *     so it can replace the files; the installer starts MatraKi again;
 *   - Linux: AppImage / portable / .deb / .rpm in place, then restart;
 *   - macOS: open the downloaded .dmg.
 */

#ifndef UPDATEDIALOG_H
#define UPDATEDIALOG_H

#include <QDialog>
#include <QProcess>
#include <QString>

#include "MatraKiUpdater.h"

class QFile;
class QLabel;
class QNetworkAccessManager;
class QNetworkReply;
class QProgressBar;
class QPushButton;
class QTextBrowser;
class MatraKiLogo;

class UpdateDialog : public QDialog {
  Q_OBJECT

public:
  explicit UpdateDialog(QWidget *parent = nullptr);
  ~UpdateDialog() override;

  /* Run a live check and show its result. */
  void startCheck();
  /* Show a release found by a background check. */
  void showRelease(const MatraKiRelease &release);
  /* Developer previews: show a failure without touching the network. */
  void showFailure(const QString &reason);

protected:
  void showEvent(QShowEvent *event) override;
  void closeEvent(QCloseEvent *event) override;
  void keyPressEvent(QKeyEvent *event) override;

private:
  enum class State { Checking, UpToDate, Available, Failed, Downloading, Installing };
  enum class PackageKind { None, WindowsSetup, MacDmg, AppImage, Deb, Rpm, PortableTarball, RawBinary };

  /* Widgets */
  QWidget *m_card = nullptr;
  QLabel *m_logo = nullptr;
  QLabel *m_title = nullptr;
  QPushButton *m_btnClose = nullptr;
  QLabel *m_badge = nullptr;
  QLabel *m_headline = nullptr;
  QLabel *m_subline = nullptr;
  QLabel *m_notesTitle = nullptr;
  QTextBrowser *m_notes = nullptr;
  QProgressBar *m_progress = nullptr;
  QLabel *m_status = nullptr;
  QPushButton *m_btnLink = nullptr;
  QPushButton *m_btnSecondary = nullptr;
  QPushButton *m_btnPrimary = nullptr;

  State m_state = State::Checking;
  MatraKiRelease m_release;
  QString m_error;

  /* Download state. */
  QNetworkAccessManager *m_network = nullptr;
  QNetworkReply *m_reply = nullptr;
  QFile *m_downloadFile = nullptr;
  QProcess *m_installProcess = nullptr;
  QString m_downloadPath;
  PackageKind m_packageKind = PackageKind::None;
  qint64 m_expectedSize = 0;
  bool m_readyToRestart = false;
  int m_checkSerial = 0;

  void applyTheme();
  void setState(State state);
  void setStatus(const QString &text, bool error = false);
  void onPrimary();
  void onSecondary();

  PackageKind choosePackage(MatraKiReleaseAsset *asset) const;
  void startDownload();
  void cancelDownload();
  void onDownloadProgress(qint64 received, qint64 total);
  void onDownloadFinished();
  bool installDownloaded(QString *errorMessage);
  bool runWindowsSetup(const QString &setup, QString *errorMessage);
  bool installPortable(const QString &archive, QString *errorMessage);
  bool installAppImage(const QString &archive, QString *errorMessage);
  void installSystemPackage(const QString &archive);
  void installFinished(int exitCode, QProcess::ExitStatus status);
  void restartApplication();
};

#endif // UPDATEDIALOG_H
