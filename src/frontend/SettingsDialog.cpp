/*
 *  MatraKi Keyboard
 *  Settings — Onyx Design System
 *  Copyright (C) 2016-2018 Muhammad Mominul Huque <mominul2082@gmail.com>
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
 *  You should have received a copy of the GNU General Public License
 *  along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

#include <QCloseEvent>
#include <QComboBox>
#include <QDesktopServices>
#include <QEvent>
#include <QListView>
#include <QPushButton>
#include <QShowEvent>
#include <QSignalBlocker>
#include <QStyledItemDelegate>
#include <QUrl>

#include "SettingsDialog.h"
#include "AdvancedDialogs.h"
#include "LayoutEditorDialog.h"
#include "Appearance.h"
#include "OnlineSuggest.h"
#include "../engine/common/RecentSentences.h"
#include <functional>
#include "ui_SettingsDialog.h"
#include "Settings.h"
#include "AutoCorrectDialog.h"
#include "MatraKiIcons.h"
#include "MatraKiLogo.h"
#include "MatraKiToggle.h"
#include "MatraKiUpdater.h"
#include "MatraKiWindowChrome.h"
#include "ThemeManager.h"
#include "WinIntegration.h"
#include "VoiceSettings.h"
#include "OfflineAsr.h"
#include <QProgressBar>
#include "FeatureSettings.h"
#include "FeatureUi.h"
#include "PersonalDialogs.h"
#include "ClipboardHistory.h"
#include "../engine/common/UserDictionary.h"
#include <QFrame>
#include <QGridLayout>
#include <QSpinBox>
#include <QHBoxLayout>
#include <QLabel>
#include <QStyle>

SettingsDialog::SettingsDialog(QWidget *parent) :
    QDialog(parent),
    ui(new Ui::SettingsDialog) {
  ui->setupUi(this);

  setAttribute(Qt::WA_TranslucentBackground, true);
  setWindowIcon(QIcon(":/images/MatraKi.png"));
  makeOnyxDialog(this);
  ui->btnCloseIcon->setObjectName("iconOnly");

  ui->gridLayout->setColumnStretch(0, 1);
  ui->gridLayout_2->setColumnStretch(0, 1);
  ui->gridLayout_3->setColumnStretch(0, 1);

  ui->btnSave->setObjectName("primary");
  ui->btnCancel->setObjectName("ghost");
  ui->btnACUpdate->setObjectName("ghost");

  autoCorrectDialog = new AutoCorrectDialog(this);

  auto setupCombo = [this](QComboBox *cb) {
    if (!cb) return;
    cb->setItemDelegate(new QStyledItemDelegate(cb));
    QWidget *container = cb->view() ? cb->view()->window() : nullptr;
    if (container) {
      container->setAttribute(Qt::WA_TranslucentBackground, true);
      container->installEventFilter(this);
    }
  };
  setupCombo(ui->cmbOrientation);
  setupCombo(ui->cmbThemeMode);

  ui->cmbOrientation->insertItems(0, {"Horizontal", "Vertical"});
  ui->cmbThemeMode->insertItems(0, {
    "Auto (follow Windows)",
    "Dark",
    "Light"
  });

  /* Honest header (it still said v1.2.0 / "Onyx AI Edition"). */
  ui->lblHeaderTitle->setText(QStringLiteral("Settings"));
  ui->lblHeaderSub->setText(QStringLiteral("মাত্রা-কী কীবোর্ড, ভয়েস টাইপিং ও চেহারা"));
  ui->lblBadge->setText(QStringLiteral("v%1").arg(QStringLiteral(PROJECT_VERSION)));

  m_packaged = WinIntegration::isPackaged();
  buildToggles();
  buildVoiceCard();
  buildToolsCard();
  buildV160Card();

  /* 1.3.2 compact rhythm: tighter rows, narrower pickers. */
  for (QGridLayout *g : findChildren<QGridLayout *>()) {
    g->setVerticalSpacing(6);
    g->setHorizontalSpacing(12);
  }
  for (QComboBox *cb : findChildren<QComboBox *>()) {
    cb->setMinimumWidth(0);
    cb->setFixedWidth(178);
  }
  /* The "Detected Computer Mode" row is folded into the theme picker's
     tooltip (one row less). */
  if (QWidget *row = ui->lblThemeDetected) {
    row->setVisible(false);
    for (QLabel *l : findChildren<QLabel *>()) {
      if (l->text() == QLatin1String("Detected Computer Mode")) l->setVisible(false);
    }
  }
  /* 1.5.0: compact; ScreenFit keeps it within ~78 % x 82 % of the screen
     and the cards scroll. */
  resize(880, 600);

  connect(ui->btnSave, &QPushButton::clicked, this, &SettingsDialog::saveSettings);
  connect(ui->btnCancel, &QPushButton::clicked, this, [this]() {
    /* The appearance switch previews live; cancelling must put the
       previously saved mode back. */
    ThemeManager::instance().setModeString(gSettings->getThemeMode());
    updateSettings();
    close();
  });
  connect(ui->btnACUpdate, &QPushButton::clicked, [=]() {
    autoCorrectDialog->open();
  });
  connect(ui->btnWebsite, &QPushButton::clicked, [=]() {
    QDesktopServices::openUrl(QUrl("https://sojibcreates-maker.github.io/MatraKi-Keyboard/"));
  });
  connect(ui->btnCheckUpdates, &QPushButton::clicked, [=]() {
    if (WinIntegration::isPackaged()) {
      QDesktopServices::openUrl(QUrl(QStringLiteral("ms-windows-store://downloadsandupdates")));
      return;
    }
    MatraKiUpdater::check(this, false);
  });

  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, &SettingsDialog::applyTheme);
  connect(ui->cmbThemeMode, QOverload<int>::of(&QComboBox::currentIndexChanged),
          this, &SettingsDialog::handleThemeModeChanged);

  updateSettings();
  applyTheme();
}

SettingsDialog::~SettingsDialog() {
  delete autoCorrectDialog;
  delete ui;
}

MatraKiToggle *SettingsDialog::installToggle(QWidget *slot, bool checked) {
  MatraKiToggle *toggle = new MatraKiToggle(slot);
  toggle->setChecked(checked);
  if (slot && slot->layout()) {
    slot->layout()->addWidget(toggle);
    slot->layout()->setAlignment(toggle, Qt::AlignRight | Qt::AlignVCenter);
  }
  return toggle;
}

void SettingsDialog::buildToggles() {
  m_suggestionPhonetic = installToggle(ui->toggleSlotSuggestion, gSettings->getShowCWPhonetic());
  m_includeEnglish = installToggle(ui->toggleSlotEnglish, gSettings->getIncludeEnglishPrevWin());
  m_enterClose = installToggle(ui->toggleSlotEnterClose, gSettings->getEnterKeyClosesPrevWin());
  m_updateCheck = installToggle(ui->toggleSlotUpdateCheck, gSettings->getUpdateCheck());
  m_suggestionFixed = installToggle(ui->toggleSlotSuggestionFixed, gSettings->getShowPrevWinFixed());
  m_autoVowel = installToggle(ui->toggleSlotAutoVowel, gSettings->getAutoVowelFormFixed());
  m_autoChandra = installToggle(ui->toggleSlotAutoChandra, gSettings->getAutoChandraPosFixed());
  m_oldReph = installToggle(ui->toggleSlotOldReph, gSettings->getOldReph());
  m_karJoining = installToggle(ui->toggleSlotKarJoining, gSettings->getTraditionalKarFixed());
  m_numberpad = installToggle(ui->toggleSlotNumberpad, gSettings->getNumberPadFixed());

  /* Windows: start with Windows + voice typing shortcut, appended to the
     General card. */
  if (WinIntegration::autoStartSupported()) {
    const int row = ui->gridLayout->rowCount();
#ifdef _WIN32
    QLabel *lbl = new QLabel(QStringLiteral("Windows চালু হলে মাত্রা-কী চালু করুন (Start with Windows)"), this);
#else
    QLabel *lbl = new QLabel(QStringLiteral("লগইন করলে মাত্রা-কী চালু করুন (Start at login)"), this);
#endif
    lbl->setWordWrap(true);
    QWidget *slot = new QWidget(this);
    slot->setMinimumSize(38, 22);
    auto *slotLayout = new QHBoxLayout(slot);
    slotLayout->setContentsMargins(0, 0, 0, 0);
    m_autoStart = installToggle(slot, m_packaged ? false : WinIntegration::isAutoStartEnabled());
    ui->gridLayout->addWidget(lbl, row, 0);
    ui->gridLayout->addWidget(slot, row, 1);
    if (m_packaged) {
      /* Microsoft Store build: the Run key is ignored for packaged apps;
         Windows' StartupTask is used (it can also be changed in Task
         Manager → Startup apps). */
      lbl->setToolTip(QStringLiteral("Windows Settings → Apps → Startup থেকেও বদলানো যায়"));
      m_autoStart->setEnabled(false);
      WinIntegration::startupTaskState([this](int st) {
        m_startupState = st;
        if (!m_autoStart) return;
        syncToggle(m_autoStart, st == 2 || st == 4);
        m_autoStart->setEnabled(st == 0 || st == 2);
      });
    }

  }

  {
    const int row = ui->gridLayout->rowCount();
    QLabel *lbl = new QLabel(QStringLiteral("Show “MatraKi” name on the toolbar"), this);
    lbl->setWordWrap(true);
    QWidget *slot = new QWidget(this);
    slot->setMinimumSize(38, 22);
    auto *slotLayout = new QHBoxLayout(slot);
    slotLayout->setContentsMargins(0, 0, 0, 0);
    m_brandText = installToggle(slot, gSettings->getShowBrandText());
    ui->gridLayout->addWidget(lbl, row, 0);
    ui->gridLayout->addWidget(slot, row, 1);
  }

  if (m_packaged) {
    /* Store build: the Microsoft Store installs updates. */
    m_updateCheck->parentWidget()->setVisible(false);
    for (QLabel *l : findChildren<QLabel *>()) {
      if (l->text().startsWith(QLatin1String("Automatically Check"))) l->setVisible(false);
    }
    ui->btnCheckUpdates->setText(QStringLiteral("Microsoft Store"));
    ui->btnCheckUpdates->setToolTip(QStringLiteral("আপডেট Microsoft Store থেকে আসে"));
  }

  /* The English suggestion switch only makes sense while suggestions are
     shown at all. */
  connect(m_suggestionPhonetic, &MatraKiToggle::toggled, this, [this](bool checked) {
    m_includeEnglish->setEnabled(checked);
    ui->btnACUpdate->setEnabled(checked);
  });
}

void SettingsDialog::buildVoiceCard() {
  /* Third column: the voice card keeps every setting visible without
     scrolling on 1080p at 150 %. */
  /* 1.5.0: two columns (a third one made the window ~1240 px wide, too
     big at 125-150 %); the voice card goes under the general card. */
  QVBoxLayout *column = ui->leftColumn;
  ui->columnsLayout->setStretch(0, 1);
  ui->columnsLayout->setStretch(1, 1);
  QFrame *card = new QFrame(this);
  card->setObjectName(QStringLiteral("cardVoice"));
  auto *box = new QVBoxLayout(card);
  box->setContentsMargins(16, 14, 16, 14);
  box->setSpacing(10);

  auto *header = new QHBoxLayout();
  header->setSpacing(8);
  QLabel *icon = new QLabel(card);
  icon->setObjectName(QStringLiteral("iconVoice"));
  icon->setFixedSize(18, 18);
  QLabel *title = new QLabel(QStringLiteral("ভয়েস টাইপিং (Voice typing)"), card);
  title->setObjectName(QStringLiteral("lblSectionVoice"));
  header->addWidget(icon);
  header->addWidget(title, 1);
  box->addLayout(header);

  auto *grid = new QGridLayout();
  grid->setHorizontalSpacing(12);
  grid->setVerticalSpacing(8);
  grid->setColumnStretch(0, 1);
  int row = 0;
  auto addRow = [&](const QString &label, QWidget *w) {
    QLabel *l = new QLabel(label, card);
    l->setWordWrap(true);
    grid->addWidget(l, row, 0);
    grid->addWidget(w, row, 1, Qt::AlignRight | Qt::AlignVCenter);
    ++row;
  };

  m_voiceLang = new QComboBox(card);
  m_voiceLang->addItem(QStringLiteral("বাংলা"), QStringLiteral("bn-BD"));
  m_voiceLang->addItem(QStringLiteral("English"), QStringLiteral("en-US"));
  m_voiceLang->setMinimumWidth(170);
  addRow(QStringLiteral("ভাষা (Language)"), m_voiceLang);

  /* 1.7.0: offline recognition with tinyasr. */
  m_voiceEngine = new QComboBox(card);
  m_voiceEngine->addItem(QStringLiteral("অটো"), QStringLiteral("auto"));
  m_voiceEngine->addItem(QStringLiteral("অফলাইন (tinyasr)"), QStringLiteral("offline"));
  m_voiceEngine->addItem(QStringLiteral("অনলাইন (Google)"), QStringLiteral("online"));
  m_voiceEngine->setMinimumWidth(170);
  m_voiceEngine->setToolTip(QStringLiteral(
      "অটো: বাংলা অফলাইন মডেল নামানো থাকলে ইন্টারনেট ছাড়াই এই কম্পিউটারে, না থাকলে অনলাইনে (Google)।\n"
      "অফলাইন: সবসময় এই কম্পিউটারে — অডিও কোথাও যায় না (শুধু বাংলা)।\n"
      "অনলাইন: Google স্পিচ সার্ভিস (বাংলা ও ইংরেজি)।"));
  addRow(QStringLiteral("ইঞ্জিন (Engine)"), m_voiceEngine);

  {
    QWidget *asrBox = new QWidget(card);
    auto *asrLayout = new QVBoxLayout(asrBox);
    asrLayout->setContentsMargins(0, 0, 0, 0);
    asrLayout->setSpacing(6);
    m_asrStatus = new QLabel(asrBox);
    m_asrStatus->setWordWrap(true);
    m_asrStatus->setObjectName(QStringLiteral("lblAsrStatus"));
    m_asrProgress = new QProgressBar(asrBox);
    m_asrProgress->setRange(0, 100);
    m_asrProgress->setTextVisible(true);
    m_asrProgress->setMaximumHeight(14);
    auto *btnRow = new QHBoxLayout();
    btnRow->setSpacing(8);
    m_asrDownload = new QPushButton(asrBox);
    m_asrDelete = new QPushButton(QStringLiteral("মডেল মুছুন"), asrBox);
    m_asrDownload->setCursor(Qt::PointingHandCursor);
    m_asrDelete->setCursor(Qt::PointingHandCursor);
    btnRow->addWidget(m_asrDownload);
    btnRow->addWidget(m_asrDelete);
    btnRow->addStretch(1);
    asrLayout->addWidget(m_asrStatus);
    asrLayout->addWidget(m_asrProgress);
    asrLayout->addLayout(btnRow);
    QLabel *credit = new QLabel(asrBox);
    credit->setObjectName(QStringLiteral("lblAsrCredit"));  // text set in applyTheme (link colour)
    credit->setOpenExternalLinks(true);
    credit->setWordWrap(true);
    asrLayout->addWidget(credit);
    grid->addWidget(asrBox, row, 0, 1, 2);
    ++row;

    OfflineAsrDownloader &dl = OfflineAsrDownloader::instance();
    connect(m_asrDownload, &QPushButton::clicked, this, [this]() {
      OfflineAsrDownloader &d = OfflineAsrDownloader::instance();
      m_asrError.clear();
      if (d.isRunning()) d.cancel();
      else d.start();
      updateAsrUi();
    });
    connect(m_asrDelete, &QPushButton::clicked, this, [this]() {
      m_asrError.clear();
      if (!OfflineAsrModel::remove()) m_asrError = QStringLiteral("মডেল পুরোপুরি মোছা যায়নি — অ্যাপ বন্ধ করে আবার চেষ্টা করুন।");
      updateAsrUi();
    });
    connect(&dl, &OfflineAsrDownloader::progress, this, [this](qint64, qint64) { updateAsrUi(); });
    connect(&dl, &OfflineAsrDownloader::stateChanged, this, [this]() { updateAsrUi(); });
    connect(&dl, &OfflineAsrDownloader::finished, this, [this](bool ok, const QString &error) {
      m_asrError = ok ? QString() : error;
      updateAsrUi();
    });
    connect(m_voiceEngine, QOverload<int>::of(&QComboBox::currentIndexChanged), this, [this]() { updateAsrUi(); });
    updateAsrUi();
  }

  m_voiceMode = new QComboBox(card);
  m_voiceMode->addItem(QStringLiteral("কার্সরে সরাসরি লিখুন"));
  m_voiceMode->addItem(QStringLiteral("ভয়েস নোটপ্যাড খুলুন"));
  m_voiceMode->setMinimumWidth(170);
  addRow(QStringLiteral("মাইক বাটন ও শর্টকাট"), m_voiceMode);

  m_voiceMethod = new QComboBox(card);
  m_voiceMethod->addItem(QStringLiteral("সরাসরি টাইপ"));
  m_voiceMethod->addItem(QStringLiteral("পেস্ট (Ctrl+V)"));
  m_voiceMethod->setToolTip(QStringLiteral("সরাসরি টাইপ ক্লিপবোর্ড ছোঁয় না। কোনো অ্যাপ লেখা না নিলে ‘পেস্ট’ বেছে নিন।"));
  m_voiceMethod->setMinimumWidth(170);
  addRow(QStringLiteral("লেখা পাঠানোর পদ্ধতি"), m_voiceMethod);

  if (WinIntegration::autoStartSupported()) {
    m_voiceHotkey = new QComboBox(card);
    m_voiceHotkey->addItems(VoiceSettings::hotkeyChoices());
    m_voiceHotkey->setMinimumWidth(170);
    addRow(QStringLiteral("শর্টকাট (Shortcut)"), m_voiceHotkey);
  }

  m_voiceAutoStop = new QComboBox(card);
  const int stops[] = {5, 10, 15, 20, 30, 60, 0};
  for (int sec : stops) {
    QString label = sec == 0 ? QStringLiteral("কখনো না") : QString::number(sec);
    if (sec) {
      for (QChar &c : label) c = QChar(0x09E6 + (c.unicode() - '0'));
      label += QStringLiteral(" সেকেন্ড");
    }
    m_voiceAutoStop->addItem(label, sec);
  }
  addRow(QStringLiteral("চুপ থাকলে বন্ধ হবে"), m_voiceAutoStop);

  QWidget *slot = new QWidget(card);
  slot->setMinimumSize(38, 22);
  auto *slotLayout = new QHBoxLayout(slot);
  slotLayout->setContentsMargins(0, 0, 0, 0);
  m_voiceSound = installToggle(slot, VoiceSettings::soundCue());
  addRow(QStringLiteral("শুরু ও শেষে ছোট শব্দ"), slot);

  /* 1.4.0: the consent given before the first session can be withdrawn. */
  QWidget *consentSlot = new QWidget(card);
  consentSlot->setMinimumSize(38, 22);
  auto *consentLayout = new QHBoxLayout(consentSlot);
  consentLayout->setContentsMargins(0, 0, 0, 0);
  m_voiceConsent = installToggle(consentSlot, FeatureSettings::voiceConsent());
  consentSlot->setToolTip(QStringLiteral("ভয়েস টাইপিংয়ের সময় অডিও Google স্পিচ সার্ভিসে যায়। বন্ধ করলে পরের বার আবার জিজ্ঞেস করা হবে।"));
  addRow(QStringLiteral("অডিও Google-এ পাঠানোর অনুমতি"), consentSlot);

  box->addLayout(grid);
  /* Above the column's bottom spacer. */
  column->insertWidget(qMax(0, column->count() - 1), card);
}

static QString asrBanglaDigits(QString s) {
  for (QChar &c : s) {
    if (c.isDigit() && c.unicode() < 128) c = QChar(0x09E6 + (c.unicode() - '0'));
  }
  return s;
}

void SettingsDialog::updateAsrUi() {
  if (!m_asrStatus) return;
  OfflineAsrDownloader &dl = OfflineAsrDownloader::instance();
  const bool installed = OfflineAsrModel::isInstalled();
  const bool running = dl.isRunning();
  const QString size = OfflineAsrModel::sizeLabel(OfflineAsrModel::downloadBytes());
  QString status;
  if (running) {
    status = QStringLiteral("বাংলা অফলাইন মডেল নামানো হচ্ছে… %1 / %2")
                 .arg(OfflineAsrModel::sizeLabel(dl.received()), size);
  } else if (installed) {
    status = QStringLiteral("✓ বাংলা অফলাইন মডেল আছে (%1) — ইন্টারনেট ছাড়াই ভয়েস টাইপিং চলবে।")
                 .arg(OfflineAsrModel::sizeLabel(OfflineAsrModel::installedBytes()));
  } else {
    const QString e = m_voiceEngine ? m_voiceEngine->currentData().toString() : QStringLiteral("auto");
    status = e == QLatin1String("online")
                 ? QStringLiteral("অফলাইন মডেল নামানো নেই।")
                 : QStringLiteral("অফলাইন মডেল নামানো নেই (%1, একবারই) — «অফলাইন» বেছে প্রথমবার মাইক চাপলেও নামবে।").arg(size);
  }
  if (!m_asrError.isEmpty() && !running) status += QStringLiteral("\n") + m_asrError;
  m_asrStatus->setText(status);
  m_asrProgress->setVisible(running);
  m_asrProgress->setValue(dl.percent());
  m_asrProgress->setFormat(asrBanglaDigits(QString::number(dl.percent())) + QStringLiteral("%"));
  m_asrDownload->setText(running ? QStringLiteral("বাতিল") : QStringLiteral("মডেল নামান (%1)").arg(size));
  m_asrDownload->setVisible(running || !installed);
  m_asrDelete->setVisible(installed && !running);
}

void SettingsDialog::buildToolsCard() {
  /* 1.4.0 layout: column 2 = fixed layout + "স্মার্ট টাইপিং" switches,
     column 3 = voice + global shortcuts. The old About card's two buttons
     move to the footer (the version is in the header badge). */
  if (QFrame *support = findChild<QFrame *>(QStringLiteral("cardSupport"))) support->setVisible(false);
  ui->btnWebsite->setText(QStringLiteral("ওয়েবসাইট"));
  ui->btnCheckUpdates->setText(m_packaged ? QStringLiteral("Microsoft Store") : QStringLiteral("আপডেট চেক"));
  ui->btnWebsite->setObjectName(QStringLiteral("btnFooterLink"));
  ui->btnCheckUpdates->setObjectName(QStringLiteral("btnFooterLink"));
  ui->btnWebsite->setMinimumWidth(0);
  ui->btnCheckUpdates->setMinimumWidth(0);
  ui->footerLayout->insertWidget(0, ui->btnWebsite);
  ui->footerLayout->insertWidget(1, ui->btnCheckUpdates);

  auto makeCard = [this](const QString &name, const QString &iconName, const QString &titleText,
                         QHBoxLayout **headerOut) {
    QFrame *card = new QFrame(this);
    card->setObjectName(name);
    auto *box = new QVBoxLayout(card);
    box->setContentsMargins(16, 12, 16, 12);
    box->setSpacing(6);
    auto *header = new QHBoxLayout();
    header->setSpacing(8);
    QLabel *icon = new QLabel(card);
    icon->setObjectName(iconName);
    icon->setFixedSize(18, 18);
    QLabel *title = new QLabel(titleText, card);
    title->setObjectName(QStringLiteral("lblSectionTools"));
    header->addWidget(icon);
    header->addWidget(title, 1);
    box->addLayout(header);
    if (headerOut) *headerOut = header;
    return card;
  };
  auto makeGrid = []() {
    auto *grid = new QGridLayout();
    grid->setHorizontalSpacing(10);
    grid->setVerticalSpacing(4);
    grid->setColumnStretch(0, 1);
    return grid;
  };

  /* ---- Column 3: global shortcuts ---- */
  QHBoxLayout *hkHeader = nullptr;
  QFrame *hkCard = makeCard(QStringLiteral("cardTools"), QStringLiteral("iconTools"),
                            QStringLiteral("শর্টকাট (সারা Windows-এ)"), &hkHeader);
  QPushButton *all = new QPushButton(QStringLiteral("সব শর্টকাট"), hkCard);
  all->setObjectName(QStringLiteral("btnAllShortcuts"));
  connect(all, &QPushButton::clicked, this, &SettingsDialog::showShortcutsRequested);
  hkHeader->addWidget(all);
  QGridLayout *grid = makeGrid();
  int row = 0;
#ifdef _WIN32
  {
    QLabel *l = new QLabel(QStringLiteral("বাংলা ⇄ English"), hkCard);
    l->setToolTip(QStringLiteral("যেকোনো অ্যাপে বাংলা/English বদলানোর শর্টকাট (টুলবারের বাং/EN বোতাম বা ট্রে আইকনে ক্লিক করেও বদলায়)"));
    m_toggleKey = new QComboBox(hkCard);
    m_toggleKey->addItem(QStringLiteral("Ctrl+Space"), QStringLiteral("ctrl+space"));
    m_toggleKey->addItem(QStringLiteral("F12"), QStringLiteral("f12"));
    m_toggleKey->addItem(QStringLiteral("Ctrl+Space বা F12"), QStringLiteral("both"));
    m_toggleKey->setCurrentIndex(qMax(0, m_toggleKey->findData(FeatureSettings::languageToggleMode())));
    connect(m_toggleKey, QOverload<int>::of(&QComboBox::currentIndexChanged), this, [this]() { validateHotkeys(); });
    grid->addWidget(l, row, 0);
    grid->addWidget(m_toggleKey, row, 1, Qt::AlignRight | Qt::AlignVCenter);
    ++row;
  }
#endif
  const QStringList shortLabels = {QStringLiteral("ক্লিপবোর্ড ইতিহাস"), QStringLiteral("ইমোজি ও বাংলা চিহ্ন"),
                                   QStringLiteral("সিলেক্ট: বিজয় ↔ ইউনিকোড"), QStringLiteral("সিলেক্ট: বাংলিশ → বাংলা"),
                                   QStringLiteral("শর্টকাট তালিকা"), QStringLiteral("অন-স্ক্রিন কীবোর্ড"),
                                   QStringLiteral("সিলেক্ট: Gemini দিয়ে ঠিক")};
  for (int i = 0; i < int(FeatureSettings::Tool::Count); ++i) {
    const auto &info = FeatureSettings::tools().at(i);
    QLabel *l = new QLabel(shortLabels.value(i), hkCard);
    l->setToolTip(QString::fromUtf8(info.label) + QStringLiteral(" — ") + QString::fromLatin1(info.english));
    auto *edit = new HotkeyEdit(hkCard);
    edit->setFixedWidth(132);
    connect(edit, &HotkeyEdit::hotkeyChanged, this, [this]() { validateHotkeys(); });
    m_hotkeys << edit;
    grid->addWidget(l, row, 0);
    grid->addWidget(edit, row, 1, Qt::AlignRight | Qt::AlignVCenter);
    ++row;
  }
  m_hotkeyError = new QLabel(hkCard);
  m_hotkeyError->setObjectName(QStringLiteral("lblHotkeyError"));
  m_hotkeyError->setWordWrap(true);
  m_hotkeyError->setVisible(false);
  grid->addWidget(m_hotkeyError, row++, 0, 1, 2);
  static_cast<QVBoxLayout *>(hkCard->layout())->addLayout(grid);

  /* ---- Column 2: smart typing switches ---- */
  QFrame *smart = makeCard(QStringLiteral("cardSmart"), QStringLiteral("iconSmart"),
                           QStringLiteral("স্মার্ট টাইপিং"), nullptr);
  QGridLayout *sg = makeGrid();
  row = 0;
  auto addRow = [&](const QString &label, const QString &tip, QWidget *extra, MatraKiToggle **toggleOut, bool value) {
    QLabel *l = new QLabel(label, smart);
    l->setWordWrap(true);
    l->setToolTip(tip);
    QWidget *slot = new QWidget(smart);
    slot->setMinimumSize(38, 22);
    auto *h = new QHBoxLayout(slot);
    h->setContentsMargins(0, 0, 0, 0);
    h->setSpacing(8);
    if (extra) h->addWidget(extra);
    if (toggleOut) {
      MatraKiToggle *t = new MatraKiToggle(slot);
      t->setChecked(value);
      h->addWidget(t);
      *toggleOut = t;
    }
    sg->addWidget(l, row, 0);
    sg->addWidget(slot, row, 1, Qt::AlignRight | Qt::AlignVCenter);
    ++row;
  };
  QPushButton *words = new QPushButton(QStringLiteral("দেখুন"), smart);
  words->setObjectName(QStringLiteral("btnMyWords"));
  words->setToolTip(QStringLiteral("আমার শব্দ — দেখুন, মুছুন, এক্সপোর্ট / ইমপোর্ট"));
  connect(words, &QPushButton::clicked, this, [this]() {
    if (!m_myWords) m_myWords = new MyWordsDialog(this);
    m_myWords->show();
    m_myWords->raise();
    m_myWords->activateWindow();
  });
  addRow(QStringLiteral("আমার শব্দ শিখুক (সাজেশনে আগে)"),
         QStringLiteral("যে বাংলা শব্দ বেশি লেখেন তা সাজেশনে আগে আসে; শুধু এই কম্পিউটারে থাকে"), words, &m_learnWords,
         FeatureSettings::learnWords());
  QPushButton *snip = new QPushButton(QStringLiteral("খুলুন"), smart);
  snip->setObjectName(QStringLiteral("btnSnippets"));
  connect(snip, &QPushButton::clicked, this, [this]() {
    if (!m_snippets) m_snippets = new SnippetsDialog(this);
    m_snippets->show();
    m_snippets->raise();
    m_snippets->activateWindow();
  });
  addRow(QStringLiteral("স্নিপেট (!addr → পুরো ঠিকানা)"), QStringLiteral("নিজের শর্টকাট লেখা যোগ করুন"), snip, nullptr, false);
#ifdef _WIN32
  addRow(QStringLiteral("অ্যাপ অনুযায়ী ভাষা মনে রাখুক"),
         QStringLiteral("কোন অ্যাপে বাংলা আর কোনটিতে English লিখেছেন মনে রেখে অ্যাপ বদলালে নিজে বদলে নেয়"), nullptr,
         &m_perApp, FeatureSettings::perAppLanguage());
#endif
#ifdef _WIN32
  addRow(QStringLiteral("পরের শব্দ সাজেশন (Space-এর পর, Tab)"),
         QStringLiteral("শব্দ শেষে Space চাপলে পরের সম্ভাব্য শব্দ দেখায়; Tab চাপলে বসে যায়, ↑/↓ দিয়ে বাছুন"), nullptr,
         &m_nextWord, FeatureSettings::nextWordSuggestions());
  addRow(QStringLiteral("সাজেশন তালিকা উপর-নিচে"),
         QStringLiteral("চালু: সাজেশন একটির নিচে আরেকটি (সর্বোচ্চ ৮টি) · বন্ধ: এক সারিতে পাশাপাশি"), nullptr,
         &m_candVertical, FeatureSettings::candidatesVertical());
#endif
  addRow(QStringLiteral("ক্লিপবোর্ড ইতিহাস রাখুক"),
         QStringLiteral("শুধু মেমরিতে, শেষ ৩০টি; পাসওয়ার্ড ম্যানেজারের লেখা রাখা হয় না"), nullptr, &m_clipboard,
         FeatureSettings::clipboardHistory());
  static_cast<QVBoxLayout *>(smart->layout())->addLayout(sg);

  ui->rightColumn->insertWidget(ui->rightColumn->indexOf(ui->cardFixed) + 1, smart);

  /* ---- 1.5.0: updates & window size ---- */
  QFrame *upd = makeCard(QStringLiteral("cardSmart"), QStringLiteral("iconUpdates"),
                         QStringLiteral("আপডেট ও আকার"), nullptr);
  QGridLayout *ug = makeGrid();
  {
    int r = 0;
    if (!m_packaged) {
      QLabel *l = new QLabel(QStringLiteral("আপডেট নিজে ডাউনলোড ও ইনস্টল হবে"), upd);
      l->setWordWrap(true);
      l->setToolTip(QStringLiteral("নতুন সংস্করণ এলে পেছনে ডাউনলোড, SHA-256 মিলিয়ে নিঃশব্দে ইনস্টল ও আবার চালু হয় (প্রতি ৬ ঘণ্টায় চেক)"));
      QWidget *slot = new QWidget(upd);
      slot->setMinimumSize(38, 22);
      auto *h = new QHBoxLayout(slot);
      h->setContentsMargins(0, 0, 0, 0);
      m_autoInstall = new MatraKiToggle(slot);
      m_autoInstall->setChecked(FeatureSettings::autoInstallUpdates());
      h->addWidget(m_autoInstall);
      ug->addWidget(l, r, 0);
      ug->addWidget(slot, r, 1, Qt::AlignRight | Qt::AlignVCenter);
      ++r;
      QLabel *l2 = new QLabel(QStringLiteral("নতুন সংস্করণ"), upd);
      QPushButton *now = new QPushButton(QStringLiteral("এখন চেক করুন"), upd);
      now->setObjectName(QStringLiteral("btnSnippets"));
      connect(now, &QPushButton::clicked, this, &SettingsDialog::checkUpdatesRequested);
      ug->addWidget(l2, r, 0);
      ug->addWidget(now, r, 1, Qt::AlignRight | Qt::AlignVCenter);
      ++r;
    } else {
      QLabel *l = new QLabel(QStringLiteral("Microsoft Store নিজেই আপডেট করে"), upd);
      l->setWordWrap(true);
      ug->addWidget(l, r++, 0, 1, 2);
    }
    QLabel *l3 = new QLabel(QStringLiteral("উইন্ডো ও লেখার আকার"), upd);
    l3->setToolTip(QStringLiteral("Windows-এর স্কেলিংয়ের সাথে মিলিয়ে; বদলালে মাত্রা-কী আবার চালু করলে কার্যকর হয়"));
    m_uiSize = new QComboBox(upd);
    m_uiSize->addItem(QStringLiteral("ছোট (Compact)"), QStringLiteral("compact"));
    m_uiSize->addItem(QStringLiteral("স্বাভাবিক"), QStringLiteral("normal"));
    m_uiSize->addItem(QStringLiteral("বড়"), QStringLiteral("large"));
    m_uiSize->setCurrentIndex(qMax(0, m_uiSize->findData(FeatureSettings::uiSize())));
    ug->addWidget(l3, r, 0);
    ug->addWidget(m_uiSize, r, 1, Qt::AlignRight | Qt::AlignVCenter);
  }
  static_cast<QVBoxLayout *>(upd->layout())->addLayout(ug);
  ui->rightColumn->insertWidget(ui->rightColumn->indexOf(smart) + 1, upd);

  QFrame *voice = findChild<QFrame *>(QStringLiteral("cardVoice"));
  QVBoxLayout *column = nullptr;
  if (voice) {
    for (QVBoxLayout *l : findChildren<QVBoxLayout *>()) {
      if (l->indexOf(voice) >= 0) column = l;
    }
  }
  if (m_voiceHotkey) {
    connect(m_voiceHotkey, &QComboBox::currentTextChanged, this, [this]() { validateHotkeys(); });
  }
  if (column) column->insertWidget(column->indexOf(voice) + 1, hkCard);
  else ui->columnsLayout->addWidget(hkCard);
}

void SettingsDialog::buildV160Card() {
  QFrame *card = new QFrame(this);
  card->setObjectName(QStringLiteral("cardSmart"));
  auto *box = new QVBoxLayout(card);
  box->setContentsMargins(16, 12, 16, 12);
  box->setSpacing(6);
  auto *header = new QHBoxLayout();
  header->setSpacing(8);
  QLabel *icon = new QLabel(card);
  icon->setObjectName(QStringLiteral("iconV160"));
  icon->setFixedSize(18, 18);
  QLabel *title = new QLabel(QStringLiteral("আরও সুবিধা (১.৬)"), card);
  title->setObjectName(QStringLiteral("lblSectionTools"));
  header->addWidget(icon);
  header->addWidget(title, 1);
  box->addLayout(header);
  /* 1.6.2: each row is its own box (label + control centred together).
     The 1.6.0 grid let wrapped labels drift away from their buttons on
     Windows at 125–150 % (rows no longer lined up). */
  auto *rows = new QVBoxLayout();
  rows->setSpacing(0);
  auto addRow = [&](const QString &label, const QString &tip, QWidget *w) {
    QWidget *rw = new QWidget(card);
    rw->setObjectName(QStringLiteral("v160Row"));
    auto *h = new QHBoxLayout(rw);
    h->setContentsMargins(0, 3, 0, 3);
    h->setSpacing(10);
    QLabel *l = new QLabel(label, rw);
    l->setWordWrap(true);
    l->setToolTip(tip);
    l->setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Preferred);
    h->addWidget(l, 1, Qt::AlignVCenter);
    w->setParent(rw);
    h->addWidget(w, 0, Qt::AlignRight | Qt::AlignVCenter);
    rw->setMinimumHeight(34);
    rows->addWidget(rw);
  };
  auto slotWith = [card](QWidget *a, MatraKiToggle **t, bool value) {
    QWidget *slot = new QWidget(card);
    slot->setMinimumSize(38, 22);
    auto *h = new QHBoxLayout(slot);
    h->setContentsMargins(0, 0, 0, 0);
    h->setSpacing(8);
    if (a) h->addWidget(a);
    if (t) {
      *t = new MatraKiToggle(slot);
      (*t)->setChecked(value);
      h->addWidget(*t);
    }
    return slot;
  };
  auto link = [this, card](const QString &text, std::function<QDialog *()> make) {
    QPushButton *b = new QPushButton(text, card);
    b->setObjectName(QStringLiteral("btnSnippets"));
    connect(b, &QPushButton::clicked, this, [this, make]() {
      QDialog *d = make();
      d->setAttribute(Qt::WA_DeleteOnClose);
      connect(d, &QDialog::finished, this, &SettingsDialog::advancedChanged);
      d->show();
      d->raise();
      d->activateWindow();
    });
    return b;
  };

  {
    QPushButton *b = new QPushButton(QStringLiteral("খুলুন"), card);
    b->setObjectName(QStringLiteral("btnSnippets"));
    connect(b, &QPushButton::clicked, this, &SettingsDialog::topBarSettingsRequested);
    addRow(QStringLiteral("টপবার: আকার, বোতাম, মোড, থিম"),
           QStringLiteral("৫টি আকার, বোতামের ক্রম, কমপ্যাক্ট / পুরো / অটো-হাইড, কিনারায় আটকানো, ২০টি থিম"), b);
  }
  addRow(QStringLiteral("চেহারা: রং, লেখার আকার, স্বচ্ছতা"), QStringLiteral("সাজেশন উইন্ডো ও টুলবারের থিম প্রিসেট ও নিজের রং"),
         link(QStringLiteral("খুলুন"), [this]() { return new AppearanceDialog(this); }));
  addRow(QStringLiteral("বানান যাচাই (সাজেশনে লাল দাগ ও সঠিক বানান)"), QStringLiteral("যেকোনো অ্যাপে লেখার সময় অচেনা বাংলা শব্দ চিহ্নিত করে"),
         slotWith(nullptr, &m_spell, FeatureSettings::spellInPopup()));
  addRow(QStringLiteral("সাম্প্রতিক বাক্য মনে রাখুক"), QStringLiteral("বাক্যের শুরু লিখলে বাকিটা সাজেশনে আসে (শেষ ৫০০টি, শুধু এই কম্পিউটারে)"),
         slotWith(link(QStringLiteral("দেখুন"), [this]() { return new RecentSentencesDialog(this); }), &m_recentSentences,
                  OnlineSettings::recentSentences()));
  addRow(QStringLiteral("অনলাইন সাজেশন (Google / Gemini)"), QStringLiteral("ডিফল্টভাবে বন্ধ; চালু করলে তবেই ইন্টারনেটে যায়"),
         link(QStringLiteral("খুলুন"), [this]() { return new OnlineSuggestDialog(this); }));
  addRow(QStringLiteral("ভয়েস ম্যাপিং (বললে যা লেখা হবে)"), QStringLiteral("যেমন «আমার ইমেইল» → আপনার ইমেইল"),
         link(QStringLiteral("খুলুন"), [this]() { return new SpeechMapDialog(this); }));
  addRow(QStringLiteral("লেআউট এডিটর"), QStringLiteral("নিজের ফিক্সড লেআউট বানান বা বদলান"),
         link(QStringLiteral("খুলুন"), [this]() { return new LayoutEditorDialog(this); }));
  addRow(QStringLiteral("ব্যাকআপ ও রিস্টোর (.matrakibackup)"), QStringLiteral("শেখা শব্দ, স্নিপেট, অটো-কারেক্ট, সেটিংস — সব এক ফাইলে"),
         link(QStringLiteral("খুলুন"), [this]() { return new BackupDialog(this); }));
  addRow(QStringLiteral("চালুর সময় অন-স্ক্রিন কীবোর্ড"), QStringLiteral("মাত্রা-কী চালু হলে অন-স্ক্রিন কীবোর্ড দেখায় (Ctrl+Alt+O)"),
         slotWith(nullptr, &m_oskOnStart, Appearance::oskOnStart()));
  box->addLayout(rows);
  if (QFrame *after = findChild<QFrame *>(QStringLiteral("cardFixed"))) {
    Q_UNUSED(after);
  }
  ui->rightColumn->addWidget(card);
}

bool SettingsDialog::validateHotkeys() {
  if (!m_hotkeyError) return true;
  QString problem;
  int bad = -1;
  QStringList used;
  const QString toggleMode = m_toggleKey ? m_toggleKey->currentData().toString() : FeatureSettings::languageToggleMode();
  if (toggleMode != QLatin1String("f12")) used << FeatureSettings::languageToggleHotkey();
  if (toggleMode != QLatin1String("ctrl+space")) used << QStringLiteral("F12");
  used << FeatureSettings::normalizeHotkey(
              m_voiceHotkey ? m_voiceHotkey->currentText() : VoiceSettings::hotkey());
  for (int i = 0; i < m_hotkeys.size() && problem.isEmpty(); ++i) {
    const QString hk = m_hotkeys[i]->hotkey();
    if (hk.isEmpty()) continue;
    problem = FeatureSettings::hotkeyProblem(hk);
    if (problem.isEmpty() && used.contains(hk)) {
      problem = QStringLiteral("%1 আগেই অন্য কাজে ব্যবহার হচ্ছে").arg(hk);
    }
    if (!problem.isEmpty()) bad = i;
    used << hk;
  }
  for (int i = 0; i < m_hotkeys.size(); ++i) {
    m_hotkeys[i]->setProperty("conflict", i == bad);
    m_hotkeys[i]->style()->unpolish(m_hotkeys[i]);
    m_hotkeys[i]->style()->polish(m_hotkeys[i]);
  }
  m_hotkeyError->setText(problem);
  m_hotkeyError->setVisible(!problem.isEmpty());
  ui->btnSave->setEnabled(problem.isEmpty());
  return problem.isEmpty();
}

void SettingsDialog::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();

  ui->btnCloseIcon->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, p.icon, 16)));
  ui->logoSlot->setPixmap(MatraKiLogo::render(36, p.brand, p.danger));
  ui->iconPhonetic->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Sparkles, p.accent, 18));
  ui->iconGeneral->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Settings, p.accent, 18));
  ui->iconFixed->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Grid, p.accent, 18));
  ui->iconSupport->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Info, p.accent, 18));
  if (QLabel *iv = findChild<QLabel *>(QStringLiteral("iconVoice"))) {
    iv->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Mic, p.accent, 18));
  }
  if (QLabel *credit = findChild<QLabel *>(QStringLiteral("lblAsrCredit"))) {
    credit->setText(QStringLiteral("<span style=\"font-size:11px;\">অফলাইন ইঞ্জিন: <a style=\"color:%1;\" "
                                   "href=\"https://github.com/dkaraush/tinyasr\">tinyasr</a> (Apache-2.0) · "
                                   "মডেল: YODAS v3 (CC BY 3.0) · Silero VAD (MIT)</span>")
                        .arg(p.accent));
  }
  if (QLabel *it = findChild<QLabel *>(QStringLiteral("iconTools"))) {
    it->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Keyboard, p.accent, 18));
  }
  if (QLabel *iu = findChild<QLabel *>(QStringLiteral("iconUpdates"))) {
    iu->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Refresh, p.accent, 18));
  }
  if (QLabel *iv = findChild<QLabel *>(QStringLiteral("iconV160"))) {
    iv->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Sparkles, p.accent, 18));
  }
  if (QLabel *is = findChild<QLabel *>(QStringLiteral("iconSmart"))) {
    is->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Wand, p.accent, 18));
  }
  /* 1.4.0 widgets: recorder fields, small text buttons, error line. */
  const QString extra = QStringLiteral(
      "QLineEdit#fuHotkey { background-color:%1; border:1px solid %2; border-radius:7px; padding:3px 8px; color:%3; }"
      "QLineEdit#fuHotkey:focus { border:1px solid %4; background-color:%5; }"
      "QLineEdit#fuHotkey[conflict=\"true\"] { border:1px solid %6; }"
      "QPushButton#btnAllShortcuts, QPushButton#btnMyWords, QPushButton#btnSnippets {"
      " background:transparent; border:none; color:%4; padding:2px 6px; border-radius:6px; }"
      "QPushButton#btnAllShortcuts:hover, QPushButton#btnMyWords:hover, QPushButton#btnSnippets:hover { background-color:%7; }"
      "QLabel#lblHotkeyError { color:%6; font-size:12px; }"
      "QFrame#cardTools, QFrame#cardSmart { background-color:%5; border:1px solid %2; border-radius:12px; }"
      "QLabel#lblSectionTools, QLabel#lblSectionVoice { color:%3; font-size:13px; font-weight:400; }"
      "QPushButton#btnFooterLink { background:transparent; border:none; color:%4; padding:6px 10px; border-radius:6px; }"
      "QPushButton#btnFooterLink:hover { background-color:%7; }")
      .arg(p.surfaceAlt, p.border, p.text, p.accent, p.surface, p.danger, p.accentSoft);
  this->setStyleSheet(ThemeManager::instance().settingsDialogStyle() + extra);


  ui->btnSave->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Check, p.onBrand, 16)));
  ui->btnACUpdate->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Search, p.accent, 16)));
  ui->btnWebsite->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::World, p.accent, 16)));
  ui->btnCheckUpdates->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Refresh, p.accent, 16)));

  ui->lblVersion->setText(QStringLiteral("v%1").arg(QStringLiteral(PROJECT_VERSION)));

  const QList<MatraKiToggle *> toggles = findChildren<MatraKiToggle *>();
  for (MatraKiToggle *toggle : toggles) {
    toggle->setOnColor(p.accent);
    toggle->setOffColor(p.dark ? p.border : p.keyBorder);
    toggle->setFocusColor(p.accent);
  }

  ui->lblThemeDetected->setText("System: " + ThemeManager::instance().detectedModeName());

  auto refreshCombo = [&p](QComboBox *cb) {
    if (!cb) return;
    QWidget *container = cb->view() ? cb->view()->window() : nullptr;
    if (container) {
      container->setAttribute(Qt::WA_TranslucentBackground, true);
      container->setStyleSheet(QStringLiteral(
        "QFrame { background-color: %1; border: 1px solid %2; border-radius: 8px; margin: 0; padding: 0; }"
      ).arg(p.surface, p.border));
      if (container->layout()) {
        container->layout()->setContentsMargins(0, 0, 0, 0);
        container->layout()->setSpacing(0);
      }
    }
    if (cb->view()) {
      QPalette vpal = cb->view()->palette();
      vpal.setColor(QPalette::Text, QColor(p.text));
      vpal.setColor(QPalette::WindowText, QColor(p.text));
      vpal.setColor(QPalette::Base, QColor(p.surface));
      vpal.setColor(QPalette::Window, QColor(p.surface));
      cb->view()->setPalette(vpal);
    }
  };
  refreshCombo(ui->cmbOrientation);
  refreshCombo(ui->cmbThemeMode);
}

void SettingsDialog::showEvent(QShowEvent *event) {
  QDialog::showEvent(event);
  applyTheme();
}

void SettingsDialog::reject() {
  ThemeManager::instance().setModeString(gSettings->getThemeMode());
  QDialog::reject();
}

void SettingsDialog::closeEvent(QCloseEvent *event) {
  /* The appearance preview is applied immediately, but only Save commits
     it. Closing with the window button therefore rolls back to the saved
     mode — exactly like Cancel. */
  ThemeManager::instance().setModeString(gSettings->getThemeMode());
  QDialog::closeEvent(event);
}

bool SettingsDialog::eventFilter(QObject *watched, QEvent *event) {
  if (event->type() == QEvent::Show) {
    const MatraKiPalette p = ThemeManager::instance().palette();
    QWidget *w = qobject_cast<QWidget *>(watched);
    if (w && w->inherits("QFrame")) {
      w->setAttribute(Qt::WA_TranslucentBackground, true);
      w->setStyleSheet(QStringLiteral(
        "QFrame { background-color: %1; border: 1px solid %2; border-radius: 8px; margin: 0; padding: 0; }"
      ).arg(p.surface, p.border));
      if (w->layout()) {
        w->layout()->setContentsMargins(0, 0, 0, 0);
        w->layout()->setSpacing(0);
      }
    }
  }
  return QDialog::eventFilter(watched, event);
}

void SettingsDialog::handleThemeModeChanged(int index) {
  QString mode = "auto";
  if (index == 1) mode = "dark";
  else if (index == 2) mode = "light";
  ThemeManager::instance().setModeString(mode);
  ui->lblThemeDetected->setText("System: " + ThemeManager::instance().detectedModeName());
  applyTheme();
}

void SettingsDialog::syncToggle(MatraKiToggle *toggle, bool value) {
  const QSignalBlocker blocker(toggle);
  toggle->setChecked(value);
}

void SettingsDialog::updateSettings() {
  /* Phonetic keyboard layout group. */
  syncToggle(m_enterClose, gSettings->getEnterKeyClosesPrevWin());
  syncToggle(m_suggestionPhonetic, gSettings->getShowCWPhonetic());
  ui->cmbOrientation->setCurrentIndex(gSettings->getCandidateWinHorizontal() ? 0 : 1);
  syncToggle(m_includeEnglish, gSettings->getIncludeEnglishPrevWin());

  /* Fixed keyboard layout group. */
  syncToggle(m_suggestionFixed, gSettings->getShowPrevWinFixed());
  syncToggle(m_autoVowel, gSettings->getAutoVowelFormFixed());
  syncToggle(m_autoChandra, gSettings->getAutoChandraPosFixed());
  syncToggle(m_oldReph, gSettings->getOldReph());
  syncToggle(m_karJoining, gSettings->getTraditionalKarFixed());
  syncToggle(m_numberpad, gSettings->getNumberPadFixed());

  syncToggle(m_updateCheck, gSettings->getUpdateCheck());
  if (m_autoStart) syncToggle(m_autoStart, WinIntegration::isAutoStartEnabled());
  if (m_brandText) syncToggle(m_brandText, gSettings->getShowBrandText());

  if (m_voiceLang) {
    m_voiceLang->setCurrentIndex(qMax(0, m_voiceLang->findData(VoiceSettings::language())));
    if (m_voiceEngine) {
      const QSignalBlocker block(m_voiceEngine);
      m_voiceEngine->setCurrentIndex(qMax(0, m_voiceEngine->findData(VoiceSettings::engine())));
      updateAsrUi();
    }
    m_voiceMode->setCurrentIndex(VoiceSettings::directMode() ? 0 : 1);
    m_voiceMethod->setCurrentIndex(VoiceSettings::pasteMethod() ? 1 : 0);
    if (m_voiceHotkey) m_voiceHotkey->setCurrentText(VoiceSettings::hotkey());
    {
      const int want = VoiceSettings::autoStopSeconds();
      int idx = m_voiceAutoStop->findData(want);
      if (idx < 0) {
        m_voiceAutoStop->addItem(QStringLiteral("%1 s").arg(want), want);
        idx = m_voiceAutoStop->count() - 1;
      }
      m_voiceAutoStop->setCurrentIndex(idx);
    }
    syncToggle(m_voiceSound, VoiceSettings::soundCue());
    if (m_voiceConsent) syncToggle(m_voiceConsent, FeatureSettings::voiceConsent());
  }
  for (int i = 0; i < m_hotkeys.size(); ++i) {
    m_hotkeys[i]->setHotkey(FeatureSettings::hotkey(FeatureSettings::Tool(i)));
  }
  if (m_perApp) syncToggle(m_perApp, FeatureSettings::perAppLanguage());
  if (m_learnWords) syncToggle(m_learnWords, FeatureSettings::learnWords());
  if (m_clipboard) syncToggle(m_clipboard, FeatureSettings::clipboardHistory());
  if (m_nextWord) syncToggle(m_nextWord, FeatureSettings::nextWordSuggestions());
  if (m_candVertical) syncToggle(m_candVertical, FeatureSettings::candidatesVertical());
  if (m_autoInstall) syncToggle(m_autoInstall, FeatureSettings::autoInstallUpdates());
  if (m_toggleKey) m_toggleKey->setCurrentIndex(qMax(0, m_toggleKey->findData(FeatureSettings::languageToggleMode())));
  if (m_uiSize) m_uiSize->setCurrentIndex(qMax(0, m_uiSize->findData(FeatureSettings::uiSize())));
  if (m_spell) syncToggle(m_spell, FeatureSettings::spellInPopup());
  if (m_recentSentences) syncToggle(m_recentSentences, OnlineSettings::recentSentences());
  if (m_oskOnStart) syncToggle(m_oskOnStart, Appearance::oskOnStart());
  validateHotkeys();

  m_includeEnglish->setEnabled(m_suggestionPhonetic->isChecked());
  ui->btnACUpdate->setEnabled(m_suggestionPhonetic->isChecked());

  ui->cmbThemeMode->blockSignals(true);
  QString tMode = gSettings->getThemeMode().toLower();
  if (tMode == "dark") ui->cmbThemeMode->setCurrentIndex(1);
  else if (tMode == "light") ui->cmbThemeMode->setCurrentIndex(2);
  else ui->cmbThemeMode->setCurrentIndex(0);
  ui->cmbThemeMode->blockSignals(false);

  ui->lblThemeDetected->setText("System: " + ThemeManager::instance().detectedModeName());
  ui->cmbThemeMode->setToolTip(QStringLiteral("Windows এখন: %1").arg(ThemeManager::instance().detectedModeName()));
  applyTheme();
}

void SettingsDialog::saveSettings() {
  /* Phonetic keyboard layout group. */
  gSettings->setEnterKeyClosesPrevWin(m_enterClose->isChecked());
  gSettings->setShowCWPhonetic(m_suggestionPhonetic->isChecked());
  gSettings->setCandidateWinHorizontal((ui->cmbOrientation->currentIndex() == 0));
  gSettings->setIncludeEnglishPrevWin(m_includeEnglish->isChecked());

  /* Fixed keyboard layout group. */
  gSettings->setShowPrevWinFixed(m_suggestionFixed->isChecked());
  gSettings->setAutoVowelFormFixed(m_autoVowel->isChecked());
  gSettings->setAutoChandraPosFixed(m_autoChandra->isChecked());
  gSettings->setOldReph(m_oldReph->isChecked());
  gSettings->setTraditionalKarFixed(m_karJoining->isChecked());
  gSettings->setNumberPadFixed(m_numberpad->isChecked());

  if (!validateHotkeys()) return;
  gSettings->setUpdateCheck(m_updateCheck->isChecked());
  if (m_packaged) {
    const bool on = m_startupState == 2 || m_startupState == 4;
    if (m_autoStart && m_autoStart->isEnabled() && m_autoStart->isChecked() != on) {
      WinIntegration::setStartupTaskEnabled(m_autoStart->isChecked(), [this](int st) { m_startupState = st; });
    }
  } else if (m_autoStart && m_autoStart->isChecked() != WinIntegration::isAutoStartEnabled()) {
    WinIntegration::setAutoStart(m_autoStart->isChecked());
  }

  /* 1.4.0 tools. */
  for (int i = 0; i < m_hotkeys.size(); ++i) {
    FeatureSettings::setHotkey(FeatureSettings::Tool(i), m_hotkeys[i]->hotkey());
  }
  if (m_perApp) FeatureSettings::setPerAppLanguage(m_perApp->isChecked());
  if (m_learnWords) {
    FeatureSettings::setLearnWords(m_learnWords->isChecked());
    MatraKi::UserDictionary::instance().setLearningEnabled(m_learnWords->isChecked());
  }
  if (m_clipboard) {
    FeatureSettings::setClipboardHistory(m_clipboard->isChecked());
    ClipboardHistory::instance().setEnabled(m_clipboard->isChecked());
  }
  if (m_voiceConsent) FeatureSettings::setVoiceConsent(m_voiceConsent->isChecked());
  if (m_toggleKey) FeatureSettings::setLanguageToggleMode(m_toggleKey->currentData().toString());
  if (m_nextWord) FeatureSettings::setNextWordSuggestions(m_nextWord->isChecked());
  if (m_candVertical) FeatureSettings::setCandidatesVertical(m_candVertical->isChecked());
  if (m_autoInstall) FeatureSettings::setAutoInstallUpdates(m_autoInstall->isChecked());
  if (m_uiSize) FeatureSettings::setUiSize(m_uiSize->currentData().toString());
  if (m_spell) FeatureSettings::setSpellInPopup(m_spell->isChecked());
  if (m_recentSentences) {
    OnlineSettings::setRecentSentences(m_recentSentences->isChecked());
    MatraKi::RecentSentences::instance().setEnabled(m_recentSentences->isChecked());
  }
  if (m_oskOnStart) Appearance::setOskOnStart(m_oskOnStart->isChecked());
  FeatureSettings::store().sync();
  emit toolSettingsChanged();

  if (m_brandText && m_brandText->isChecked() != gSettings->getShowBrandText()) {
    gSettings->setShowBrandText(m_brandText->isChecked());
    emit interfaceSettingsChanged();
  }
  if (m_voiceLang) {
    VoiceSettings::setLanguage(m_voiceLang->currentData().toString());
    if (m_voiceEngine) VoiceSettings::setEngine(m_voiceEngine->currentData().toString());
    VoiceSettings::setDirectMode(m_voiceMode->currentIndex() == 0);
    VoiceSettings::setPasteMethod(m_voiceMethod->currentIndex() == 1);
    if (m_voiceHotkey) VoiceSettings::setHotkey(m_voiceHotkey->currentText());
    VoiceSettings::setAutoStopSeconds(m_voiceAutoStop->currentData().toInt());
    VoiceSettings::setSoundCue(m_voiceSound->isChecked());
    VoiceSettings::store().sync();
    emit voiceSettingsChanged();
  }

  int tIndex = ui->cmbThemeMode->currentIndex();
  QString mode = (tIndex == 1) ? "dark" : (tIndex == 2 ? "light" : "auto");
  gSettings->setThemeMode(mode);
  ThemeManager::instance().setModeString(mode);

  close();
}

void SettingsDialog::on_btnCloseIcon_clicked() {
  close();
}
