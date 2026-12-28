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
#include <QFrame>
#include <QGridLayout>
#include <QSpinBox>
#include <QHBoxLayout>
#include <QLabel>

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

  buildToggles();
  buildVoiceCard();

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
  resize(1180, 660);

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
    QLabel *lbl = new QLabel(QStringLiteral("Windows চালু হলে মাত্রা-কী চালু করুন (Start with Windows)"), this);
    lbl->setWordWrap(true);
    QWidget *slot = new QWidget(this);
    slot->setMinimumSize(38, 22);
    auto *slotLayout = new QHBoxLayout(slot);
    slotLayout->setContentsMargins(0, 0, 0, 0);
    m_autoStart = installToggle(slot, WinIntegration::isAutoStartEnabled());
    ui->gridLayout->addWidget(lbl, row, 0);
    ui->gridLayout->addWidget(slot, row, 1);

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
  auto *column = new QVBoxLayout();
  column->setSpacing(ui->leftColumn->spacing());
  column->addStretch(1);
  ui->columnsLayout->addLayout(column, 1);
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

  box->addLayout(grid);
  /* Above the column's bottom spacer. */
  column->insertWidget(qMax(0, column->count() - 1), card);
}

void SettingsDialog::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();

  this->setStyleSheet(ThemeManager::instance().settingsDialogStyle());

  ui->btnCloseIcon->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, p.icon, 16)));
  ui->logoSlot->setPixmap(MatraKiLogo::render(36, p.brand, p.danger));
  ui->iconPhonetic->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Sparkles, p.accent, 18));
  ui->iconGeneral->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Settings, p.accent, 18));
  ui->iconFixed->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Grid, p.accent, 18));
  ui->iconSupport->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Info, p.accent, 18));
  if (QLabel *iv = findChild<QLabel *>(QStringLiteral("iconVoice"))) {
    iv->setPixmap(MatraKiIcons::pixmap(MatraKiIcons::Mic, p.accent, 18));
  }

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
  }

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

  gSettings->setUpdateCheck(m_updateCheck->isChecked());
  if (m_autoStart && m_autoStart->isChecked() != WinIntegration::isAutoStartEnabled()) {
    WinIntegration::setAutoStart(m_autoStart->isChecked());
  }

  if (m_brandText && m_brandText->isChecked() != gSettings->getShowBrandText()) {
    gSettings->setShowBrandText(m_brandText->isChecked());
    emit interfaceSettingsChanged();
  }
  if (m_voiceLang) {
    VoiceSettings::setLanguage(m_voiceLang->currentData().toString());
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
