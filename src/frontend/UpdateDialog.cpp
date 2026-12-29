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
 */

#include "UpdateDialog.h"

#include <QApplication>
#include <QCloseEvent>
#include <QCoreApplication>
#include <QDesktopServices>
#include <QDir>
#include <QDirIterator>
#include <QFile>
#include <QFileInfo>
#include <QHBoxLayout>
#include <QKeyEvent>
#include <QLabel>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QProcess>
#include <QProgressBar>
#include <QPushButton>
#include <QRegularExpression>
#include <QStandardPaths>
#include <QStyle>
#include <QSysInfo>
#include <QTextBrowser>
#include <QTextCharFormat>
#include <QTextCursor>
#include <QTextDocument>
#include <QTimer>
#include <QUrl>
#include <QVBoxLayout>

#include <functional>

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <shellapi.h>
#endif

#include "MatraKiIcons.h"
#include "MatraKiLogo.h"
#include "MatraKiWindowChrome.h"
#include "ThemeManager.h"

static const QString DEFAULT_UPDATE_PAGE =
    QStringLiteral("https://sojibcreates-maker.github.io/MatraKi-Keyboard/#downloads");
static const QString DEFAULT_GITHUB_RELEASES =
    QStringLiteral("https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/latest");

/* ------------------------------------------------------------------ */
/*  Small helpers                                                     */
/* ------------------------------------------------------------------ */

static QString shellQuote(const QString &value) {
  QString escaped = value;
  escaped.replace('\'', QStringLiteral("'\\''"));
  return QStringLiteral("'%1'").arg(escaped);
}

static QString currentExecutablePath() {
  QFileInfo link(QStringLiteral("/proc/self/exe"));
  const QString target = link.symLinkTarget();
  if (!target.isEmpty()) return QFileInfo(target).absoluteFilePath();
  return QCoreApplication::applicationFilePath();
}

static bool executableDirectoryIsWritable() {
  const QString exe = currentExecutablePath();
  if (exe.isEmpty()) return false;
  QFileInfo info(exe);
  if (!info.exists()) return false;
  return QFileInfo(info.absolutePath()).isWritable();
}

static QString cpuArchToken() {
  const QString cpu = QSysInfo::currentCpuArchitecture().toLower();
  if (cpu.contains(QStringLiteral("arm")) || cpu.contains(QStringLiteral("aarch"))) {
    return cpu.contains(QStringLiteral("64")) ? QStringLiteral("aarch64")
                                             : QStringLiteral("armhf");
  }
  return cpu.contains(QStringLiteral("64")) ? QStringLiteral("x86_64")
                                            : QStringLiteral("i386");
}

static QString debArchToken() {
  const QString cpu = QSysInfo::currentCpuArchitecture().toLower();
  if (cpu.contains(QStringLiteral("arm")) || cpu.contains(QStringLiteral("aarch"))) {
    return cpu.contains(QStringLiteral("64")) ? QStringLiteral("arm64")
                                             : QStringLiteral("armhf");
  }
  return cpu.contains(QStringLiteral("64")) ? QStringLiteral("amd64")
                                            : QStringLiteral("i386");
}

static QString downloadCacheDir() {
  QString root = QStandardPaths::writableLocation(QStandardPaths::CacheLocation);
  if (root.isEmpty()) root = QDir::tempPath() + QStringLiteral("/matraki-cache");
  const QString dir = root + QStringLiteral("/updates");
  QDir().mkpath(dir);
  return dir;
}

static void makeExecutable(const QString &path) {
  QFile::setPermissions(path, QFileDevice::ReadOwner | QFileDevice::WriteOwner |
                                  QFileDevice::ExeOwner | QFileDevice::ReadGroup |
                                  QFileDevice::ExeGroup | QFileDevice::ReadOther |
                                  QFileDevice::ExeOther);
}

static QString humanSize(qint64 bytes) {
  if (bytes < 1024) return QStringLiteral("%1 B").arg(bytes);
  if (bytes < 1024 * 1024) return QStringLiteral("%1 KB").arg(bytes / 1024.0, 0, 'f', 0);
  return QStringLiteral("%1 MB").arg(bytes / (1024.0 * 1024.0), 0, 'f', 1);
}

/* GitHub release bodies are Markdown with a Bangla and an English part.
   Keep them as Markdown (QTextBrowser renders it), minus HTML comments. */
static QString tidyNotes(const QString &raw) {
  QString t = raw;
  t.remove(QRegularExpression(QStringLiteral("<!--[\\s\\S]*?-->")));
  t.replace(QStringLiteral("\r\n"), QStringLiteral("\n"));
  return t.trimmed();
}

static QString banglaNumber(const QString &v) {
  QString s = v;
  for (QChar &c : s) {
    if (c.isDigit() && c.unicode() < 128) c = QChar(0x09E6 + (c.unicode() - '0'));
  }
  return s;
}

/* ------------------------------------------------------------------ */
/*  Construction                                                      */
/* ------------------------------------------------------------------ */

UpdateDialog::UpdateDialog(QWidget *parent) : QDialog(parent) {
  setObjectName(QStringLiteral("UpdateDialog"));
  setWindowTitle(QStringLiteral("MatraKi · সফটওয়্যার আপডেট"));
  setWindowIcon(QIcon(QStringLiteral(":/images/MatraKi.png")));
  setWindowFlags(Qt::Dialog | Qt::FramelessWindowHint);
  setAttribute(Qt::WA_TranslucentBackground, true);
  new MatraKiWindowDrag(this);
  resize(520, 460);
  setMinimumSize(440, 300);

  auto *outer = new QVBoxLayout(this);
  outer->setContentsMargins(8, 8, 8, 8);
  m_card = new QWidget(this);
  m_card->setObjectName(QStringLiteral("updCard"));
  m_card->setAttribute(Qt::WA_StyledBackground);
  outer->addWidget(m_card);

  auto *root = new QVBoxLayout(m_card);
  root->setContentsMargins(20, 14, 14, 18);
  root->setSpacing(12);

  auto *header = new QHBoxLayout();
  header->setSpacing(10);
  m_logo = new QLabel(m_card);
  m_logo->setFixedSize(22, 22);
  m_title = new QLabel(QStringLiteral("সফটওয়্যার আপডেট"), m_card);
  m_title->setObjectName(QStringLiteral("updTitle"));
  m_btnClose = new QPushButton(m_card);
  m_btnClose->setObjectName(QStringLiteral("updIcon"));
  m_btnClose->setFixedSize(30, 30);
  m_btnClose->setCursor(Qt::PointingHandCursor);
  m_btnClose->setToolTip(QStringLiteral("বন্ধ করুন"));
  connect(m_btnClose, &QPushButton::clicked, this, &QDialog::close);
  header->addWidget(m_logo);
  header->addWidget(m_title, 1);
  header->addWidget(m_btnClose);
  root->addLayout(header);

  auto *statusRow = new QHBoxLayout();
  statusRow->setContentsMargins(0, 4, 6, 0);
  statusRow->setSpacing(14);
  m_badge = new QLabel(m_card);
  m_badge->setFixedSize(40, 40);
  m_badge->setAlignment(Qt::AlignCenter);
  auto *texts = new QVBoxLayout();
  texts->setSpacing(2);
  m_headline = new QLabel(m_card);
  m_headline->setObjectName(QStringLiteral("updHeadline"));
  m_headline->setWordWrap(true);
  m_subline = new QLabel(m_card);
  m_subline->setObjectName(QStringLiteral("updMuted"));
  m_subline->setWordWrap(true);
  texts->addWidget(m_headline);
  texts->addWidget(m_subline);
  statusRow->addWidget(m_badge, 0, Qt::AlignTop);
  statusRow->addLayout(texts, 1);
  root->addLayout(statusRow);

  m_notesTitle = new QLabel(QStringLiteral("এই সংস্করণে যা নতুন"), m_card);
  m_notesTitle->setObjectName(QStringLiteral("updMuted"));
  root->addWidget(m_notesTitle);
  m_notes = new QTextBrowser(m_card);
  m_notes->setObjectName(QStringLiteral("updNotes"));
  m_notes->setOpenExternalLinks(true);
  m_notes->setMinimumHeight(120);
  root->addWidget(m_notes, 1);

  m_progress = new QProgressBar(m_card);
  m_progress->setObjectName(QStringLiteral("updProgress"));
  m_progress->setRange(0, 100);
  m_progress->setTextVisible(false);
  m_progress->setFixedHeight(4);
  root->addWidget(m_progress);
  m_status = new QLabel(m_card);
  m_status->setObjectName(QStringLiteral("updMuted"));
  m_status->setWordWrap(true);
  root->addWidget(m_status);

  auto *footer = new QHBoxLayout();
  footer->setContentsMargins(0, 0, 6, 0);
  footer->setSpacing(8);
  m_btnLink = new QPushButton(QStringLiteral("GitHub-এ দেখুন"), m_card);
  m_btnLink->setObjectName(QStringLiteral("updLink"));
  m_btnSecondary = new QPushButton(m_card);
  m_btnPrimary = new QPushButton(m_card);
  m_btnPrimary->setObjectName(QStringLiteral("updPrimary"));
  for (QPushButton *b : {m_btnLink, m_btnSecondary, m_btnPrimary}) b->setCursor(Qt::PointingHandCursor);
  footer->addWidget(m_btnLink);
  footer->addStretch();
  footer->addWidget(m_btnSecondary);
  footer->addWidget(m_btnPrimary);
  root->addLayout(footer);

  connect(m_btnLink, &QPushButton::clicked, this, [this]() {
    QDesktopServices::openUrl(QUrl(m_release.pageUrl.isEmpty() ? DEFAULT_GITHUB_RELEASES : m_release.pageUrl));
  });
  connect(m_btnPrimary, &QPushButton::clicked, this, &UpdateDialog::onPrimary);
  connect(m_btnSecondary, &QPushButton::clicked, this, &UpdateDialog::onSecondary);
  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, [this](bool) { applyTheme(); });

  setState(State::Checking);
}

UpdateDialog::~UpdateDialog() {
  if (m_reply) {
    m_reply->abort();
    m_reply->deleteLater();
    m_reply = nullptr;
  }
  if (m_downloadFile) {
    m_downloadFile->close();
    delete m_downloadFile;
    m_downloadFile = nullptr;
  }
  if (!m_downloadPath.isEmpty() && m_packageKind != PackageKind::WindowsSetup) QFile::remove(m_downloadPath);
}

void UpdateDialog::showEvent(QShowEvent *event) {
  QDialog::showEvent(event);
  applyTheme();
}

void UpdateDialog::closeEvent(QCloseEvent *event) {
  /* Never disappear halfway through an install or right before restart. */
  if (m_installProcess || m_readyToRestart) {
    event->ignore();
    return;
  }
  cancelDownload();
  QDialog::closeEvent(event);
}

void UpdateDialog::keyPressEvent(QKeyEvent *event) {
  if (event->key() == Qt::Key_Escape && (m_installProcess || m_readyToRestart)) return;
  QDialog::keyPressEvent(event);
}

/* ------------------------------------------------------------------ */
/*  Theme                                                             */
/* ------------------------------------------------------------------ */

void UpdateDialog::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  setStyleSheet(QStringLiteral(
      "#updCard { background:%1; border:1px solid %2; border-radius:10px; }"
      "QLabel { color:%3; font-size:13px; background:transparent; }"
      "QLabel#updTitle { font-size:14px; color:%3; }"
      "QLabel#updHeadline { font-size:18px; color:%3; }"
      "QLabel#updMuted { font-size:12.5px; color:%4; }"
      "QLabel#updError { font-size:12.5px; color:%5; }"
      "QTextBrowser#updNotes { background:%6; color:%3; border:none; border-radius:8px; padding:4px 6px; font-size:13px; }"
      "QProgressBar#updProgress { background:%7; border:none; border-radius:2px; }"
      "QProgressBar#updProgress::chunk { background:%8; border-radius:2px; }"
      "QPushButton { background:%6; color:%3; border:1px solid %2; border-radius:6px; padding:7px 16px; font-size:13px; }"
      "QPushButton:hover { background:%7; }"
      "QPushButton:disabled { color:%4; }"
      "QPushButton#updPrimary { background:%8; color:%9; border:1px solid %8; }"
      "QPushButton#updPrimary:hover { background:%10; border-color:%10; }"
      "QPushButton#updPrimary:disabled { background:%7; color:%4; border-color:%2; }"
      "QPushButton#updLink { background:transparent; border:none; color:%8; padding:7px 4px; }"
      "QPushButton#updLink:hover { text-decoration: underline; }"
      "QPushButton#updIcon { background:transparent; border:none; padding:0; }"
      "QPushButton#updIcon:hover { background:%7; }"
      "QScrollBar:vertical { background:transparent; width:8px; margin:2px; }"
      "QScrollBar::handle:vertical { background:%2; border-radius:3px; min-height:24px; }"
      "QScrollBar::add-line, QScrollBar::sub-line { height:0; width:0; }")
      .arg(p.surface, p.border, p.text, p.textMuted, p.danger, p.surfaceAlt,
           p.dark ? QStringLiteral("#3A3A3A") : QStringLiteral("#EFEFEF"), p.accent, p.onBrand)
      .arg(p.brandHover));
  m_btnClose->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, p.icon, 16)));
  m_logo->setPixmap(MatraKiLogo::render(22, p.brand, p.danger));

  MatraKiIcons::Glyph glyph = MatraKiIcons::Check;
  QString tint = p.accent;
  QString soft = p.accentSoft;
  switch (m_state) {
    case State::Checking: glyph = MatraKiIcons::Refresh; break;
    case State::UpToDate: glyph = MatraKiIcons::Check; break;
    case State::Available:
    case State::Downloading:
    case State::Installing: glyph = MatraKiIcons::Download; break;
    case State::Failed: glyph = MatraKiIcons::Info; tint = p.danger; soft = p.dangerSoft; break;
  }
  m_badge->setPixmap(MatraKiIcons::pixmap(glyph, QColor(tint), 20));
  m_badge->setStyleSheet(QStringLiteral("background:%1; border-radius:20px;").arg(soft));
}

void UpdateDialog::setStatus(const QString &text, bool error) {
  m_status->setObjectName(error ? QStringLiteral("updError") : QStringLiteral("updMuted"));
  m_status->setText(text);
  m_status->setVisible(!text.isEmpty());
  m_status->style()->unpolish(m_status);
  m_status->style()->polish(m_status);
}

void UpdateDialog::setState(State state) {
  m_state = state;
  const QString installed = QStringLiteral(PROJECT_VERSION);
  const bool hasNotes = !m_release.notes.isEmpty() &&
                        (state == State::Available || state == State::Downloading || state == State::Installing ||
                         state == State::UpToDate);
  m_notesTitle->setVisible(hasNotes);
  m_notes->setVisible(hasNotes);
  m_progress->setVisible(state == State::Downloading || state == State::Installing);
  m_btnLink->setVisible(state != State::Checking);
  m_btnSecondary->setEnabled(true);
  m_btnPrimary->setEnabled(true);
  m_btnClose->setEnabled(true);
  m_btnPrimary->setVisible(true);

  switch (state) {
    case State::Checking:
      m_headline->setText(QStringLiteral("আপডেট খোঁজা হচ্ছে…"));
      m_subline->setText(QStringLiteral("ইনস্টল আছে v%1 · GitHub থেকে সর্বশেষ সংস্করণ দেখা হচ্ছে").arg(installed));
      setStatus(QString());
      m_btnSecondary->setText(QStringLiteral("বন্ধ করুন"));
      m_btnPrimary->setText(QStringLiteral("খোঁজা হচ্ছে…"));
      m_btnPrimary->setEnabled(false);
      break;
    case State::UpToDate:
      m_headline->setText(QStringLiteral("আপনার MatraKi হালনাগাদ আছে"));
      m_subline->setText(QStringLiteral("ইনস্টল আছে v%1 · সর্বশেষ প্রকাশিত v%2 (%3 থেকে এইমাত্র যাচাই করা)")
                             .arg(installed, m_release.version, m_release.source));
      m_notesTitle->setText(QStringLiteral("v%1-এ যা আছে").arg(m_release.version));
      setStatus(QString());
      m_btnSecondary->setText(QStringLiteral("আবার দেখুন"));
      m_btnPrimary->setText(QStringLiteral("ঠিক আছে"));
      break;
    case State::Failed:
      m_headline->setText(QStringLiteral("আপডেট যাচাই করা যায়নি"));
      m_subline->setText(QStringLiteral("ইনস্টল আছে v%1 · নতুন সংস্করণ আছে কি না এখন বলা যাচ্ছে না").arg(installed));
      setStatus(QStringLiteral("কারণ: %1। ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।").arg(m_error), true);
      m_btnSecondary->setText(QStringLiteral("বন্ধ করুন"));
      m_btnPrimary->setText(QStringLiteral("আবার চেষ্টা করুন"));
      break;
    case State::Available: {
      m_headline->setText(QStringLiteral("নতুন সংস্করণ v%1 এসেছে").arg(m_release.version));
      MatraKiReleaseAsset asset;
      m_packageKind = choosePackage(&asset);
      QString sub = QStringLiteral("ইনস্টল আছে v%1").arg(installed);
      if (asset.size > 0) sub += QStringLiteral(" · ডাউনলোড %1 MB").arg(banglaNumber(QString::number(asset.size / 1048576.0, 'f', 1)));
      m_subline->setText(sub);
      m_notesTitle->setText(QStringLiteral("v%1-এ যা নতুন").arg(m_release.version));
      m_btnSecondary->setText(QStringLiteral("পরে"));
      m_btnPrimary->setText(m_packageKind == PackageKind::None ? QStringLiteral("ডাউনলোড পেজ খুলুন")
                                                               : QStringLiteral("এখনই আপডেট করুন"));
      if (m_status->objectName() != QLatin1String("updError")) setStatus(QString());
      break;
    }
    case State::Downloading:
      m_btnSecondary->setText(QStringLiteral("বাতিল"));
      m_btnPrimary->setText(QStringLiteral("ডাউনলোড হচ্ছে…"));
      m_btnPrimary->setEnabled(false);
      break;
    case State::Installing:
      m_btnSecondary->setEnabled(false);
      m_btnPrimary->setText(QStringLiteral("ইনস্টল হচ্ছে…"));
      m_btnPrimary->setEnabled(false);
      m_btnClose->setEnabled(false);
      break;
  }
  applyTheme();
}

/* ------------------------------------------------------------------ */
/*  Public API                                                        */
/* ------------------------------------------------------------------ */

void UpdateDialog::startCheck() {
  m_release = MatraKiRelease();
  setState(State::Checking);
  const int serial = ++m_checkSerial;
  MatraKiUpdater::fetchLatest(this, [this, serial](bool ok, const MatraKiRelease &rel, const QString &error) {
    if (serial != m_checkSerial) return;
    if (!ok) {
      showFailure(error);
      return;
    }
    showRelease(rel);
  });
}

void UpdateDialog::showFailure(const QString &reason) {
  m_error = reason.isEmpty() ? QStringLiteral("অজানা সমস্যা") : reason;
  setState(State::Failed);
}

void UpdateDialog::showRelease(const MatraKiRelease &release) {
  m_release = release;
  m_notes->setMarkdown(tidyNotes(release.notes));
  m_notes->document()->setIndentWidth(14);
  {
    /* Tiro Bangla has no bold face: Markdown **strong** / headings would be
       synthesised bold. Keep Regular everywhere; headings keep their size. */
    QTextCursor all(m_notes->document());
    all.select(QTextCursor::Document);
    QTextCharFormat normal;
    normal.setFontWeight(QFont::Normal);
    all.mergeCharFormat(normal);
  }
  m_notes->moveCursor(QTextCursor::Start);
  setStatus(QString());
  setState(MatraKiUpdater::isRemoteVersionNewer(release.version, QStringLiteral(PROJECT_VERSION)) ? State::Available
                                                                                                  : State::UpToDate);
}

void UpdateDialog::onPrimary() {
  switch (m_state) {
    case State::Failed:
      startCheck();
      break;
    case State::UpToDate:
      close();
      break;
    case State::Available:
      if (m_packageKind == PackageKind::None) {
        QDesktopServices::openUrl(QUrl(DEFAULT_UPDATE_PAGE));
      } else {
        startDownload();
      }
      break;
    default:
      break;
  }
}

void UpdateDialog::onSecondary() {
  switch (m_state) {
    case State::UpToDate:
      startCheck();
      break;
    case State::Downloading:
      cancelDownload();
      setStatus(QStringLiteral("ডাউনলোড বাতিল করা হয়েছে।"));
      setState(State::Available);
      break;
    case State::Installing:
      break;
    default:
      close();
      break;
  }
}

/* ------------------------------------------------------------------ */
/*  Package selection                                                 */
/* ------------------------------------------------------------------ */

UpdateDialog::PackageKind UpdateDialog::choosePackage(MatraKiReleaseAsset *asset) const {
  if (asset) *asset = MatraKiReleaseAsset();
#ifdef _WIN32
  for (const MatraKiReleaseAsset &a : m_release.assets) {
    if (a.name.toLower().endsWith(QStringLiteral("-windows-setup.exe"))) {
      if (asset) *asset = a;
      return PackageKind::WindowsSetup;
    }
  }
  return PackageKind::None;
#elif defined(__APPLE__)
  for (const MatraKiReleaseAsset &a : m_release.assets) {
    if (a.name.toLower().endsWith(QStringLiteral(".dmg"))) {
      if (asset) *asset = a;
      return PackageKind::MacDmg;
    }
  }
  return PackageKind::None;
#else

  const QString arch = cpuArchToken();
  const QString debArch = debArchToken();
  const QString appImage = qEnvironmentVariable("APPIMAGE");
  const bool exeWritable = executableDirectoryIsWritable();

  auto find = [this](const std::function<bool(const QString &)> &predicate,
                     MatraKiReleaseAsset *out) -> bool {
    for (const MatraKiReleaseAsset &candidate : m_release.assets) {
      const QString name = candidate.name.toLower();
      if (predicate(name)) {
        if (out) *out = candidate;
        return true;
      }
    }
    return false;
  };

  /* A real AppImage must replace itself, otherwise the launcher keeps
     pointing at the old file. */
  if (!appImage.isEmpty()) {
    if (find([&](const QString &n) {
          return n.endsWith(QStringLiteral(".appimage")) && n.contains(arch);
        }, asset)) {
      return PackageKind::AppImage;
    }
  }

  if (exeWritable) {
    /* Portable install — no password, no package manager, no restart prompt. */
    if (find([&](const QString &n) {
          return n.endsWith(QStringLiteral(".tar.gz")) && n.contains(QStringLiteral("-linux-")) &&
                 n.contains(arch);
        }, asset)) {
      return PackageKind::PortableTarball;
    }
    if (find([&](const QString &n) {
          return n == QStringLiteral("matraki-gui") || n.endsWith(QStringLiteral("/matraki-gui"));
        }, asset)) {
      return PackageKind::RawBinary;
    }
    /* We can still pull the binary out of a package without root. */
    if (find([&](const QString &n) {
          return n.endsWith(QStringLiteral(".deb")) && n.contains(debArch);
        }, asset)) {
      return PackageKind::Deb;
    }
    if (find([&](const QString &n) {
          return n.endsWith(QStringLiteral(".rpm")) && n.contains(arch);
        }, asset)) {
      return PackageKind::Rpm;
    }
    return PackageKind::None;
  }

  /* System-wide installation — ask for administrator rights once. */
  if (!QStandardPaths::findExecutable(QStringLiteral("pkexec")).isEmpty()) {
    if (find([&](const QString &n) {
          return n.endsWith(QStringLiteral(".deb")) && n.contains(debArch);
        }, asset)) {
      return PackageKind::Deb;
    }
    if (find([&](const QString &n) {
          return n.endsWith(QStringLiteral(".rpm")) && n.contains(arch);
        }, asset)) {
      return PackageKind::Rpm;
    }
  }
  return PackageKind::None;
#endif
}

/* ------------------------------------------------------------------ */
/*  Download                                                          */
/* ------------------------------------------------------------------ */

void UpdateDialog::startDownload() {
  if (m_state != State::Available) return;
  MatraKiReleaseAsset asset;
  m_packageKind = choosePackage(&asset);
  if (!asset.isValid() || m_packageKind == PackageKind::None) {
    QDesktopServices::openUrl(QUrl(DEFAULT_UPDATE_PAGE));
    return;
  }

  const QString fileName = QFileInfo(asset.name).fileName();
  m_downloadPath = downloadCacheDir() + QLatin1Char('/') +
                   (fileName.isEmpty() ? QStringLiteral("matraki-update") : fileName);
  QFile::remove(m_downloadPath);
  m_expectedSize = asset.size;
  m_downloadFile = new QFile(m_downloadPath, this);
  if (!m_downloadFile->open(QIODevice::WriteOnly)) {
    delete m_downloadFile;
    m_downloadFile = nullptr;
    setStatus(QStringLiteral("ডাউনলোড ফাইল তৈরি করা যায়নি — ডিস্কে জায়গা আছে কি না দেখুন।"), true);
    return;
  }

  setState(State::Downloading);
  m_progress->setValue(0);
  setStatus(QStringLiteral("সংযোগ তৈরি হচ্ছে…"));

  if (!m_network) m_network = new QNetworkAccessManager(this);
  QNetworkRequest request{QUrl(asset.url)};
  request.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
  request.setRawHeader("User-Agent", "MatraKi-Keyboard-Updater");
  request.setRawHeader("Accept", "application/octet-stream");
  m_reply = m_network->get(request);
  connect(m_reply, &QNetworkReply::readyRead, this, [this]() {
    if (m_downloadFile && m_reply) m_downloadFile->write(m_reply->readAll());
  });
  connect(m_reply, &QNetworkReply::downloadProgress, this, &UpdateDialog::onDownloadProgress);
  connect(m_reply, &QNetworkReply::finished, this, &UpdateDialog::onDownloadFinished);
}

void UpdateDialog::cancelDownload() {
  if (m_reply) {
    disconnect(m_reply, nullptr, this, nullptr);
    m_reply->abort();
    m_reply->deleteLater();
    m_reply = nullptr;
  }
  if (m_downloadFile) {
    m_downloadFile->close();
    delete m_downloadFile;
    m_downloadFile = nullptr;
  }
  if (!m_downloadPath.isEmpty()) QFile::remove(m_downloadPath);
}

void UpdateDialog::onDownloadProgress(qint64 received, qint64 total) {
  if (total <= 0) total = m_expectedSize;
  const int percent = total > 0 ? int(qBound<qint64>(0, received * 100 / total, 100)) : 0;
  m_progress->setValue(percent);
  const QString detail = total > 0 ? QStringLiteral("%1 / %2").arg(humanSize(received), humanSize(total))
                                   : humanSize(received);
  setStatus(QStringLiteral("ডাউনলোড হচ্ছে… %1%  ·  %2").arg(banglaNumber(QString::number(percent)), detail));
}

void UpdateDialog::onDownloadFinished() {
  if (!m_reply) return;
  const QNetworkReply::NetworkError error = m_reply->error();
  const int httpStatus = m_reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
  const qint64 announced = m_reply->header(QNetworkRequest::ContentLengthHeader).toLongLong();
  if (m_downloadFile) {
    m_downloadFile->write(m_reply->readAll());
    m_downloadFile->flush();
    m_downloadFile->close();
    delete m_downloadFile;
    m_downloadFile = nullptr;
  }
  m_reply->deleteLater();
  m_reply = nullptr;

  auto fail = [this](const QString &why) {
    QFile::remove(m_downloadPath);
    setState(State::Available);
    setStatus(why, true);
  };
  if (error != QNetworkReply::NoError || httpStatus >= 400) {
    fail(QStringLiteral("ডাউনলোড ব্যর্থ হয়েছে (%1) — আবার ‘এখনই আপডেট করুন’ চাপুন।")
             .arg(httpStatus >= 400 ? QStringLiteral("HTTP %1").arg(httpStatus)
                                    : QStringLiteral("নেটওয়ার্ক ত্রুটি %1").arg(int(error))));
    return;
  }
  const qint64 size = QFileInfo(m_downloadPath).size();
  const qint64 expected = m_expectedSize > 0 ? m_expectedSize : announced;
  if (size < 64 * 1024 || (expected > 0 && size != expected)) {
    fail(QStringLiteral("ডাউনলোড করা ফাইল অসম্পূর্ণ (%1 / %2) — আবার চেষ্টা করুন।")
             .arg(humanSize(size), expected > 0 ? humanSize(expected) : QStringLiteral("?")));
    return;
  }
  m_progress->setValue(100);
  setStatus(QStringLiteral("✓ ডাউনলোড সম্পন্ন, আকার মিলেছে (%1) — SHA-256 যাচাই হচ্ছে…").arg(humanSize(size)));

  /* 1.5.0: compare with the SHA-256 the release publishes (releases
     before 1.5.0 have none; then the size check above is all we have). */
  const QString assetName = QFileInfo(m_downloadPath).fileName();
  MatraKiUpdater::fetchExpectedSha256(this, m_release, assetName, [this, fail, size](const QString &expected) {
    if (!expected.isEmpty()) {
      const QString got = MatraKiUpdater::sha256OfFile(m_downloadPath);
      if (got != expected) {
        fail(QStringLiteral("SHA-256 মেলেনি — ফাইলটি বাতিল করা হয়েছে, আবার চেষ্টা করুন।"));
        return;
      }
      setStatus(QStringLiteral("✓ ডাউনলোড সম্পন্ন, আকার ও SHA-256 মিলেছে (%1)").arg(humanSize(size)));
    }
    QString errorMessage;
    if (!installDownloaded(&errorMessage)) {
      if (m_packageKind != PackageKind::WindowsSetup) QFile::remove(m_downloadPath);
      setState(State::Available);
      setStatus(QStringLiteral("ইনস্টল শুরু করা যায়নি: %1").arg(errorMessage), true);
    }
  });
}

/* ------------------------------------------------------------------ */
/*  Install                                                           */
/* ------------------------------------------------------------------ */

bool UpdateDialog::installDownloaded(QString *errorMessage) {
  switch (m_packageKind) {
    case PackageKind::WindowsSetup:
      return runWindowsSetup(m_downloadPath, errorMessage);
    case PackageKind::MacDmg:
      QDesktopServices::openUrl(QUrl::fromLocalFile(m_downloadPath));
      setStatus(QStringLiteral("✓ .dmg খোলা হয়েছে — MatraKi.app অ্যাপ্লিকেশনস ফোল্ডারে টেনে আনুন।"));
      setState(State::Available);
      return true;
    case PackageKind::AppImage:
      return installAppImage(m_downloadPath, errorMessage);
    case PackageKind::Deb:
    case PackageKind::Rpm:
      if (executableDirectoryIsWritable()) return installPortable(m_downloadPath, errorMessage);
      installSystemPackage(m_downloadPath);
      return true;
    case PackageKind::PortableTarball:
    case PackageKind::RawBinary:
      return installPortable(m_downloadPath, errorMessage);
    case PackageKind::None:
      break;
  }
  if (errorMessage) *errorMessage = QStringLiteral("কোনো উপযুক্ত প্যাকেজ পাওয়া যায়নি");
  return false;
}

bool UpdateDialog::runWindowsSetup(const QString &setup, QString *errorMessage) {
  {
    QFile f(setup);
    if (!f.open(QIODevice::ReadOnly) || f.read(2) != QByteArray("MZ")) {
      if (errorMessage) *errorMessage = QStringLiteral("ডাউনলোড করা ফাইলটি বৈধ Windows ইনস্টলার নয়");
      return false;
    }
  }
#ifdef _WIN32
  setState(State::Installing);
  setStatus(QStringLiteral("ইনস্টলার চালু হচ্ছে — Windows অনুমতি চাইলে ‘Yes’ দিন…"));
  /* ShellExecuteEx (not CreateProcess) so the installer can ask for
     administrator rights. Inno Setup: /SILENT shows only a progress
     window, /CLOSEAPPLICATIONS closes anything still using the files,
     /RESTARTAPPLICATIONS + our /relaunch=1 start MatraKi again. */
  const std::wstring file = QDir::toNativeSeparators(setup).toStdWString();
  const std::wstring params = L"/SILENT /SP- /SUPPRESSMSGBOXES /CLOSEAPPLICATIONS /RESTARTAPPLICATIONS /NORESTART /relaunch=1";
  SHELLEXECUTEINFOW sei;
  ZeroMemory(&sei, sizeof(sei));
  sei.cbSize = sizeof(sei);
  sei.fMask = SEE_MASK_NOASYNC;
  sei.lpVerb = L"open";
  sei.lpFile = file.c_str();
  sei.lpParameters = params.c_str();
  sei.nShow = SW_SHOWNORMAL;
  if (!ShellExecuteExW(&sei)) {
    const DWORD err = GetLastError();
    setState(State::Available);
    if (errorMessage) {
      *errorMessage = err == ERROR_CANCELLED ? QStringLiteral("Windows-এর অনুমতি দেওয়া হয়নি — আবার চেষ্টা করে ‘Yes’ দিন")
                                             : QStringLiteral("ইনস্টলার চালানো যায়নি (ত্রুটি %1)").arg(err);
    }
    return false;
  }
  m_readyToRestart = true;
  setStatus(QStringLiteral("✓ ইনস্টলার চলছে — MatraKi বন্ধ হচ্ছে, আপডেট শেষে নিজেই আবার চালু হবে।"));
  /* Quit so the installer can replace MatraKi.exe and its DLLs. */
  QTimer::singleShot(900, qApp, []() { QApplication::exit(0); });
  return true;
#else
  if (errorMessage) *errorMessage = QStringLiteral("Windows ইনস্টলার শুধু Windows-এ চলে");
  return false;
#endif
}

bool UpdateDialog::installPortable(const QString &archive, QString *errorMessage) {
  const QString exe = currentExecutablePath();
  if (exe.isEmpty()) {
    if (errorMessage) *errorMessage = QStringLiteral("চলমান অ্যাপের অবস্থান পাওয়া যায়নি");
    return false;
  }

  setStatus(QStringLiteral("ইনস্টল হচ্ছে…"));

  QString sourceBinary = archive;
  QString extractDir;
  QString dataDir;

  if (m_packageKind != PackageKind::RawBinary) {
    extractDir = downloadCacheDir() + QStringLiteral("/extract");
    QDir(extractDir).removeRecursively();
    if (!QDir().mkpath(extractDir)) {
      if (errorMessage) *errorMessage = QStringLiteral("অস্থায়ী ফোল্ডার তৈরি করা যায়নি");
      return false;
    }

    QProcess extractor;
    if (m_packageKind == PackageKind::PortableTarball) {
      extractor.start(QStringLiteral("tar"),
                      {QStringLiteral("-xzf"), archive, QStringLiteral("-C"), extractDir});
    } else if (m_packageKind == PackageKind::Deb) {
      extractor.start(QStringLiteral("dpkg-deb"),
                      {QStringLiteral("-x"), archive, extractDir});
    } else if (m_packageKind == PackageKind::Rpm) {
      extractor.start(QStringLiteral("/bin/sh"),
                      {QStringLiteral("-c"),
                       QStringLiteral("rpm2cpio %1 | (cd %2 && cpio -idm --quiet)")
                           .arg(shellQuote(archive), shellQuote(extractDir))});
    }
    if (!extractor.waitForStarted(5000) || !extractor.waitForFinished(120000) ||
        extractor.exitStatus() != QProcess::NormalExit || extractor.exitCode() != 0) {
      QDir(extractDir).removeRecursively();
      if (errorMessage) {
        *errorMessage = QStringLiteral("প্যাকেজ খোলা যায়নি (%1)")
                            .arg(QString::fromLocal8Bit(extractor.readAllStandardError()).trimmed());
      }
      return false;
    }

    QDirIterator it(extractDir, QStringList() << QStringLiteral("matraki-gui"),
                    QDir::Files, QDirIterator::Subdirectories);
    if (it.hasNext()) sourceBinary = it.next();

    /* Publish bundled AI data only when the user has no local copy yet. */
    QString root = QFileInfo(sourceBinary).absolutePath();
    for (int i = 0; i < 2; ++i) {
      QDir candidate(root);
      if (candidate.exists(QStringLiteral("data"))) {
        dataDir = candidate.filePath(QStringLiteral("data"));
        break;
      }
      if (!candidate.cdUp()) break;
      root = candidate.absolutePath();
    }

    if (sourceBinary == archive || !QFileInfo(sourceBinary).isFile()) {
      QDir(extractDir).removeRecursively();
      if (errorMessage) *errorMessage = QStringLiteral("প্যাকেজের ভেতরে matraki-gui পাওয়া যায়নি");
      return false;
    }
  } else {
    QFile binary(archive);
    if (!binary.open(QIODevice::ReadOnly)) {
      if (errorMessage) *errorMessage = QStringLiteral("বাইনারি ফাইল পড়া যায়নি");
      return false;
    }
    const QByteArray magic = binary.read(4);
    binary.close();
    if (magic != QByteArray("\x7f" "ELF", 4)) {
      if (errorMessage) *errorMessage = QStringLiteral("ফাইলটি বৈধ Linux বাইনারি নয়");
      return false;
    }
  }

  const QString staged = exe + QStringLiteral(".new");
  QFile::remove(staged);
  if (!QFile::copy(sourceBinary, staged)) {
    if (!extractDir.isEmpty()) QDir(extractDir).removeRecursively();
    if (errorMessage) *errorMessage = QStringLiteral("নতুন বাইনারি লেখা যায়নি");
    return false;
  }
  makeExecutable(staged);

  const QString backup = exe + QStringLiteral(".old");
  QFile::remove(backup);
  if (!QFile::rename(exe, backup)) {
    QFile::remove(staged);
    if (!extractDir.isEmpty()) QDir(extractDir).removeRecursively();
    if (errorMessage) *errorMessage = QStringLiteral("পুরোনো সংস্করণ সরানো যায়নি");
    return false;
  }
  if (!QFile::rename(staged, exe)) {
    QFile::rename(backup, exe);
    QFile::remove(staged);
    if (!extractDir.isEmpty()) QDir(extractDir).removeRecursively();
    if (errorMessage) *errorMessage = QStringLiteral("নতুন সংস্করণ বসানো যায়নি");
    return false;
  }
  QFile::remove(backup);

  /* Refresh the user-level engine data, but never overwrite personal edits. */
  if (!dataDir.isEmpty()) {
    const QString target = QStandardPaths::writableLocation(QStandardPaths::GenericDataLocation) +
                           QStringLiteral("/matraki-keyboard");
    QDir().mkpath(target);
    const QStringList copyIfMissing = {
        QStringLiteral("transliteration.json"),
        QStringLiteral("phonetic-candidate-selection.json"),
        QStringLiteral("phonetic-next-word.json"),
        QStringLiteral("snippets.json")};
    for (const QString &name : copyIfMissing) {
      const QString src = QDir(dataDir).filePath(name);
      const QString dst = QDir(target).filePath(name);
      if (QFile::exists(src) && !QFile::exists(dst)) QFile::copy(src, dst);
    }
  }

  if (!extractDir.isEmpty()) QDir(extractDir).removeRecursively();
  QFile::remove(archive);

  setStatus(QStringLiteral("✓ আপডেট ইনস্টল হয়েছে। MatraKi রিস্টার্ট হচ্ছে…"));
  m_readyToRestart = true;
  m_btnClose->setEnabled(false);
  m_btnSecondary->setEnabled(false);
  QTimer::singleShot(1400, this, &UpdateDialog::restartApplication);
  return true;
}

bool UpdateDialog::installAppImage(const QString &archive, QString *errorMessage) {
  const QString appImage = qEnvironmentVariable("APPIMAGE");
  if (appImage.isEmpty()) {
    if (errorMessage) *errorMessage = QStringLiteral("AppImage এর অবস্থান পাওয়া যায়নি");
    return false;
  }

  setStatus(QStringLiteral("ইনস্টল হচ্ছে…"));

  const QString staged = appImage + QStringLiteral(".new");
  QFile::remove(staged);
  if (!QFile::copy(archive, staged)) {
    if (errorMessage) *errorMessage = QStringLiteral("নতুন AppImage লেখা যায়নি");
    return false;
  }
  makeExecutable(staged);

  const QString backup = appImage + QStringLiteral(".old");
  QFile::remove(backup);
  if (!QFile::rename(appImage, backup)) {
    QFile::remove(staged);
    if (errorMessage) *errorMessage = QStringLiteral("পুরোনো AppImage সরানো যায়নি");
    return false;
  }
  if (!QFile::rename(staged, appImage)) {
    QFile::rename(backup, appImage);
    QFile::remove(staged);
    if (errorMessage) *errorMessage = QStringLiteral("নতুন AppImage বসানো যায়নি");
    return false;
  }
  QFile::remove(backup);
  QFile::remove(archive);

  setStatus(QStringLiteral("✓ আপডেট ইনস্টল হয়েছে। MatraKi রিস্টার্ট হচ্ছে…"));
  m_readyToRestart = true;
  m_btnClose->setEnabled(false);
  m_btnSecondary->setEnabled(false);
  QTimer::singleShot(1400, this, &UpdateDialog::restartApplication);
  return true;
}

void UpdateDialog::installSystemPackage(const QString &archive) {
  setStatus(QStringLiteral("প্রশাসক অনুমতি প্রয়োজন — পাসওয়ার্ড দিন…"));

  QString command;
  if (m_packageKind == PackageKind::Deb) {
    command = QStringLiteral(
                  "DEBIAN_FRONTEND=noninteractive apt-get install -y --allow-downgrades %1")
                  .arg(shellQuote(archive));
  } else {
    if (!QStandardPaths::findExecutable(QStringLiteral("dnf")).isEmpty()) {
      command = QStringLiteral("dnf install -y %1").arg(shellQuote(archive));
    } else {
      command = QStringLiteral("zypper --non-interactive install -y %1").arg(shellQuote(archive));
    }
  }

  m_installProcess = new QProcess(this);
  connect(m_installProcess, QOverload<int, QProcess::ExitStatus>::of(&QProcess::finished),
          this, &UpdateDialog::installFinished);
  setState(State::Installing); /* keep the close button locked while the installer runs */
  m_installProcess->start(QStringLiteral("pkexec"),
                          {QStringLiteral("/bin/sh"), QStringLiteral("-c"), command});
  if (!m_installProcess->waitForStarted(5000)) {
    delete m_installProcess;
    m_installProcess = nullptr;
    QFile::remove(archive);
    setState(State::Available);
    setStatus(QStringLiteral("প্রশাসক অনুমতি নেওয়া যায়নি (pkexec পাওয়া যায়নি)।"), true);
  }
}

void UpdateDialog::installFinished(int exitCode, QProcess::ExitStatus status) {
  if (m_installProcess) {
    const QByteArray stderrText = m_installProcess->readAllStandardError();
    m_installProcess->deleteLater();
    m_installProcess = nullptr;

    if (status != QProcess::NormalExit || exitCode != 0) {
      QFile::remove(m_downloadPath);
      setState(State::Available);
      QString detail = QString::fromLocal8Bit(stderrText).trimmed();
      if (detail.size() > 160) detail = detail.left(160) + QStringLiteral("…");
      setStatus(QStringLiteral("প্যাকেজ ইনস্টল ব্যর্থ হয়েছে। %1").arg(detail), true);
      return;
    }
  }

  /* The deb/rpm installs a fresh GUI in /usr/share. Mirror it into the
     user-local launcher when one is in use. */
  const QString systemBinary = QStringLiteral("/usr/share/matraki-keyboard/matraki-gui");
  const QString exe = currentExecutablePath();
  if (exe != systemBinary && QFileInfo(systemBinary).isExecutable() &&
      executableDirectoryIsWritable()) {
    QFile::remove(exe);
    if (QFile::copy(systemBinary, exe)) makeExecutable(exe);
  }

  QFile::remove(m_downloadPath);
  setStatus(QStringLiteral("✓ আপডেট ইনস্টল হয়েছে। MatraKi রিস্টার্ট হচ্ছে…"));
  m_readyToRestart = true;
  m_btnClose->setEnabled(false);
  m_btnSecondary->setEnabled(false);
  QTimer::singleShot(1400, this, &UpdateDialog::restartApplication);
}

void UpdateDialog::restartApplication() {
  /* Inside an AppImage /proc/self/exe points at the read-only mount, so
     relaunch the outer AppImage file that we just replaced. */
  const QString appImage = qEnvironmentVariable("APPIMAGE");
  QString exe = appImage.isEmpty() ? currentExecutablePath() : appImage;
  const QString systemBinary = QStringLiteral("/usr/share/matraki-keyboard/matraki-gui");
  if (!QFileInfo(exe).isExecutable() && QFileInfo(systemBinary).isExecutable()) {
    exe = systemBinary;
  }
  if (exe.isEmpty()) {
    QCoreApplication::quit();
    return;
  }

  const QString command = QStringLiteral("sleep 1; nohup %1 >/dev/null 2>&1 &")
                              .arg(shellQuote(exe));
  QProcess::startDetached(QStringLiteral("/bin/sh"), {QStringLiteral("-c"), command});
  QCoreApplication::quit();
}
