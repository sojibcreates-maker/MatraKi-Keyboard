/*
 *  MatraKi Keyboard — first-run guide, shortcuts sheet, voice consent
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "HelpDialogs.h"

#include <QDesktopServices>
#include <QGridLayout>
#include <QHBoxLayout>
#include <QHeaderView>
#include <QLabel>
#include <QLineEdit>
#include <QPushButton>
#include <QShowEvent>
#include <QTableWidget>
#include <QUrl>
#include <QVBoxLayout>

#include "FeatureSettings.h"
#include "OfflineAsr.h"
#include "VoiceSettings.h"

namespace {
QString hk(FeatureSettings::Tool t) {
  const QString k = FeatureSettings::hotkey(t);
  return k.isEmpty() ? QStringLiteral("—") : k;
}

QLabel *kbd(const QString &text, QWidget *parent) {
  auto *l = new QLabel(text, parent);
  l->setObjectName(QStringLiteral("fuKbd"));
  l->setAlignment(Qt::AlignCenter);
  return l;
}
}  // namespace

QList<ShortcutRow> allShortcuts() {
  using T = FeatureSettings::Tool;
  QList<ShortcutRow> rows;
  const QString g1 = QStringLiteral("সারা Windows-এ");
  const QString g2 = QStringLiteral("টাইপ করার সময়");
  const QString g3 = QStringLiteral("বিশেষ লেখা");
  rows << ShortcutRow{FeatureSettings::languageToggleLabel(), QStringLiteral("বাংলা ↔ English বদলান (বা টুলবারের বাং/EN, ট্রে আইকনে ক্লিক)"), QStringLiteral("toggle Bangla English language mode tray"), g1};
  rows << ShortcutRow{VoiceSettings::hotkey(), QStringLiteral("ভয়েস টাইপিং চালু / বন্ধ (কার্সরে লেখা)"), QStringLiteral("voice typing microphone"), g1};
  rows << ShortcutRow{hk(T::Clipboard), QStringLiteral("ক্লিপবোর্ড ইতিহাস (শেষ ৩০টি কপি, পিন)"), QStringLiteral("clipboard history paste pin"), g1};
  rows << ShortcutRow{hk(T::Symbols), QStringLiteral("ইমোজি ও বাংলা চিহ্ন (৳ । ॥ ১২৩)"), QStringLiteral("emoji symbols taka dari digits"), g1};
  rows << ShortcutRow{hk(T::ConvertBijoy), QStringLiteral("সিলেক্ট করা লেখা বিজয় ↔ ইউনিকোড"), QStringLiteral("convert selected bijoy sutonnymj unicode"), g1};
  rows << ShortcutRow{hk(T::ConvertBanglish), QStringLiteral("সিলেক্ট করা বাংলিশ → বাংলা"), QStringLiteral("convert selected banglish phonetic"), g1};
  rows << ShortcutRow{hk(T::Shortcuts), QStringLiteral("এই শর্টকাট তালিকা"), QStringLiteral("shortcuts help sheet"), g1};
  rows << ShortcutRow{hk(T::OnScreenKeyboard), QStringLiteral("অন-স্ক্রিন কীবোর্ড দেখান / লুকান"), QStringLiteral("on screen keyboard osk"), g1};
  rows << ShortcutRow{hk(T::AiRewrite), QStringLiteral("সিলেক্ট করা লেখার বানান ও ব্যাকরণ Gemini দিয়ে ঠিক করুন (চালু করলে)"), QStringLiteral("gemini ai fix rewrite grammar"), g1};
  rows << ShortcutRow{QStringLiteral("Win + ."), QStringLiteral("Windows-এর নিজস্ব ইমোজি প্যানেল"), QStringLiteral("windows emoji panel"), g1};
  rows << ShortcutRow{QStringLiteral("Space / Enter"), QStringLiteral("বাছাই করা সাজেশন বসান"), QStringLiteral("commit suggestion"), g2};
  rows << ShortcutRow{QStringLiteral("1 – 9"), QStringLiteral("সেই নম্বরের সাজেশন বসান"), QStringLiteral("pick candidate number"), g2};
  rows << ShortcutRow{QStringLiteral("↑ / ↓"), QStringLiteral("সাজেশন বদলান"), QStringLiteral("next previous candidate"), g2};
  rows << ShortcutRow{QStringLiteral("Esc"), QStringLiteral("অর্ধেক লেখা শব্দ বাতিল"), QStringLiteral("cancel word"), g2};
  rows << ShortcutRow{QStringLiteral("Tab"), QStringLiteral("শব্দ বসান, Tab যাবে না"), QStringLiteral("commit without tab"), g2};
  rows << ShortcutRow{QStringLiteral("Space → Tab"), QStringLiteral("পরের শব্দের সাজেশন বসান (↑/↓ দিয়ে বাছুন)"), QStringLiteral("next word prediction"), g2};
  rows << ShortcutRow{QStringLiteral("Space → Tab (বাক্য)"), QStringLiteral("আগে লেখা বাক্যের বাকিটা বসান"), QStringLiteral("recent sentence completion"), g2};
  rows << ShortcutRow{QStringLiteral("বানান"), QStringLiteral("লাল ঢেউ = অচেনা বানান; «বানান» চিহ্নিত সাজেশন সঠিক রূপ"), QStringLiteral("spell check misspelled correction"), g2};
  rows << ShortcutRow{QStringLiteral("Esc (ভয়েস)"), QStringLiteral("ভয়েস টাইপিং থামান"), QStringLiteral("stop voice"), g2};
  rows << ShortcutRow{QStringLiteral("!salam"), QStringLiteral("স্নিপেট: শর্টকাট লিখে Space"), QStringLiteral("snippet text expander"), g3};
  rows << ShortcutRow{QStringLiteral("!date  !time"), QStringLiteral("আজকের তারিখ / সময় বাংলায়"), QStringLiteral("date time"), g3};
  rows << ShortcutRow{QStringLiteral(":hasi"), QStringLiteral("ইমোজি খুঁজে বসান"), QStringLiteral("emoji search colon"), g3};
  rows << ShortcutRow{QStringLiteral("=5*12"), QStringLiteral("হিসাব ও একক রূপান্তর"), QStringLiteral("math calculator unit"), g3};
  rows << ShortcutRow{QStringLiteral("500tk"), QStringLiteral("৳৫০০ — টাকা ও বাংলা সংখ্যা"), QStringLiteral("taka currency number"), g3};
  return rows;
}

/* ------------------------------------------------------------------ */
/*  Welcome                                                            */
/* ------------------------------------------------------------------ */

WelcomeDialog::WelcomeDialog(QWidget *parent)
    : FeatureDialog(QStringLiteral("মাত্রা-কী তে স্বাগতম"),
                    QStringLiteral("যেকোনো অ্যাপে বাংলা লিখুন, বলুন, রূপান্তর করুন — নিচের শর্টকাটগুলো মনে রাখুন।"),
                    parent) {
  setFixedWidth(560);
  using T = FeatureSettings::Tool;
  struct Step {
    QString keys;
    QString title;
    QString detail;
  };
  const QList<Step> steps = {
      {FeatureSettings::languageToggleLabel(), QStringLiteral("বাংলা ↔ English"),
       QStringLiteral("টুলবারের বাং/EN বোতাম বা ট্রে আইকনে এক ক্লিকেও বদলায়। ami লিখে Space → আমি; Tab চাপলে পরের শব্দ।")},
      {VoiceSettings::hotkey(), QStringLiteral("ভয়েস টাইপিং"),
       QStringLiteral("বলুন, কার্সরের জায়গায় লেখা বসবে। “দাঁড়ি”, “নতুন লাইন” বললে তা-ই হবে।")},
      {hk(T::Clipboard), QStringLiteral("ক্লিপবোর্ড ইতিহাস"),
       QStringLiteral("শেষ ৩০টি কপি করা লেখা; পিন করে রাখুন, খুঁজে পেস্ট করুন।")},
      {hk(T::Symbols), QStringLiteral("ইমোজি ও বাংলা চিহ্ন"),
       QStringLiteral("৳ । ॥ ১২৩ আর ইমোজি — বাংলায় খুঁজুন: টাকা, হাসি…")},
      {hk(T::ConvertBijoy), QStringLiteral("বিজয় ↔ ইউনিকোড"),
       QStringLiteral("যেকোনো অ্যাপে লেখা সিলেক্ট করে চাপুন, সেখানেই বদলে যাবে।")},
      {hk(T::ConvertBanglish), QStringLiteral("বাংলিশ → বাংলা"),
       QStringLiteral("ইংরেজি অক্ষরে লেখা বাংলা সিলেক্ট করে চাপুন: kemon acho → কেমন আছো")},
  };
  auto *grid = new QGridLayout();
  grid->setHorizontalSpacing(14);
  grid->setVerticalSpacing(10);
  grid->setColumnStretch(1, 1);
  int r = 0;
  for (const Step &s : steps) {
    QLabel *k = kbd(s.keys, this);
    k->setMinimumWidth(124);
    grid->addWidget(k, r, 0, Qt::AlignTop);
    auto *col = new QVBoxLayout();
    col->setSpacing(1);
    QLabel *t = new QLabel(s.title, this);
    QLabel *d = new QLabel(s.detail, this);
    d->setObjectName(QStringLiteral("fuMuted"));
    d->setWordWrap(true);
    col->addWidget(t);
    col->addWidget(d);
    grid->addLayout(col, r, 1);
    ++r;
  }
  body()->addLayout(grid);
  QLabel *tip = new QLabel(QStringLiteral("সব শর্টকাট সেটিংসে বদলানো যায়। টুলবার লুকালে ট্রে আইকন থেকে ফিরিয়ে আনুন।"), this);
  tip->setObjectName(QStringLiteral("fuMuted"));
  tip->setWordWrap(true);
  body()->addWidget(tip);

  QPushButton *all = new QPushButton(QStringLiteral("সব শর্টকাট"), this);
  QPushButton *settings = new QPushButton(QStringLiteral("সেটিংস"), this);
  QPushButton *start = new QPushButton(QStringLiteral("শুরু করুন"), this);
  start->setObjectName(QStringLiteral("fuPrimary"));
  start->setDefault(true);
  footer()->addWidget(all);
  footer()->addWidget(settings);
  footer()->addStretch(1);
  footer()->addWidget(start);
  connect(all, &QPushButton::clicked, this, [this]() {
    emit showShortcutsRequested();
    accept();
  });
  connect(settings, &QPushButton::clicked, this, [this]() {
    emit openSettingsRequested();
    accept();
  });
  connect(start, &QPushButton::clicked, this, &QDialog::accept);
  adjustSize();
}

/* ------------------------------------------------------------------ */
/*  Shortcuts sheet                                                    */
/* ------------------------------------------------------------------ */

ShortcutsDialog::ShortcutsDialog(QWidget *parent)
    : FeatureDialog(QStringLiteral("কীবোর্ড শর্টকাট"),
                    QStringLiteral("খুঁজুন: বাংলা বা ইংরেজিতে — যেমন “ভয়েস”, “clipboard”"), parent) {
  resize(620, 640);
  search_ = new QLineEdit(this);
  search_->setPlaceholderText(QStringLiteral("খুঁজুন… (Search)"));
  search_->setClearButtonEnabled(true);
  body()->addWidget(search_);
  table_ = new QTableWidget(0, 2, this);
  table_->setHorizontalHeaderLabels({QStringLiteral("শর্টকাট"), QStringLiteral("কাজ")});
  table_->verticalHeader()->setVisible(false);
  table_->setEditTriggers(QAbstractItemView::NoEditTriggers);
  table_->setSelectionMode(QAbstractItemView::NoSelection);
  table_->setFocusPolicy(Qt::NoFocus);
  table_->setShowGrid(false);
  table_->horizontalHeader()->setHighlightSections(false);
  table_->horizontalHeader()->setDefaultAlignment(Qt::AlignLeft | Qt::AlignVCenter);
  table_->horizontalHeader()->setSectionResizeMode(0, QHeaderView::Fixed);
  table_->horizontalHeader()->setSectionResizeMode(1, QHeaderView::Stretch);
  table_->setColumnWidth(0, 196);
  table_->verticalHeader()->setDefaultSectionSize(32);
  body()->addWidget(table_, 1);
  QPushButton *close = new QPushButton(QStringLiteral("বন্ধ"), this);
  close->setObjectName(QStringLiteral("fuPrimary"));
  footer()->addStretch(1);
  footer()->addWidget(close);
  connect(close, &QPushButton::clicked, this, &QDialog::accept);
  connect(search_, &QLineEdit::textChanged, this, [this]() { fill(); });
  fill();
}

void ShortcutsDialog::setSearch(const QString &s) { search_->setText(s); }

void ShortcutsDialog::showEvent(QShowEvent *e) {
  FeatureDialog::showEvent(e);
  fill();
  search_->setFocus();
}

void ShortcutsDialog::fill() {
  const QString needle = search_->text().trimmed();
  table_->setRowCount(0);
  QString lastGroup;
  for (const ShortcutRow &r : allShortcuts()) {
    if (!needle.isEmpty() && !r.keys.contains(needle, Qt::CaseInsensitive) &&
        !r.what.contains(needle, Qt::CaseInsensitive) && !r.english.contains(needle, Qt::CaseInsensitive) &&
        !r.group.contains(needle)) {
      continue;
    }
    if (r.group != lastGroup) {
      lastGroup = r.group;
      const int g = table_->rowCount();
      table_->insertRow(g);
      QLabel *gl = new QLabel(r.group, table_);
      gl->setObjectName(QStringLiteral("fuSection"));
      gl->setContentsMargins(6, 0, 0, 0);
      table_->setSpan(g, 0, 1, 2);
      table_->setCellWidget(g, 0, gl);
    }
    const int row = table_->rowCount();
    table_->insertRow(row);
    QWidget *cell = new QWidget(table_);
    auto *h = new QHBoxLayout(cell);
    h->setContentsMargins(6, 2, 10, 2);
    h->addWidget(kbd(r.keys, cell));
    h->addStretch(1);
    table_->setCellWidget(row, 0, cell);
    table_->setItem(row, 1, new QTableWidgetItem(r.what));
  }
}

/* ------------------------------------------------------------------ */
/*  Voice consent                                                      */
/* ------------------------------------------------------------------ */

FeatureDialog *createVoiceConsentDialog(QWidget *parent) {
  auto *d = new FeatureDialog(QStringLiteral("ভয়েস টাইপিং চালুর আগে"),
                              QStringLiteral("Before you use voice typing"), parent);
  FeatureDialog &dlg = *d;
  dlg.setFixedWidth(500);
  QLabel *bn = new QLabel(QStringLiteral(
      "ভয়েস টাইপিং চালু থাকলে আপনার কথার অডিও লেখায় রূপান্তরের জন্য ইন্টারনেটে Google-এর স্পিচ সার্ভিসে "
      "পাঠানো হয়। শুধু মাইক চালু থাকা অবস্থায় পাঠানো হয়, মাত্রা-কী কোনো অডিও বা লেখা সংরক্ষণ করে না, "
      "কোনো অ্যাকাউন্ট লাগে না। সেটিংস থেকে যেকোনো সময় এই অনুমতি তুলে নিতে পারবেন।"), &dlg);
  bn->setWordWrap(true);
  QLabel *en = new QLabel(QStringLiteral(
      "While voice typing is on, your speech audio is sent to Google's speech recognition service to be "
      "turned into text. Nothing is sent when the mic is off; MatraKi keeps no audio or transcripts and "
      "needs no account. You can withdraw this in Settings at any time."), &dlg);
  en->setObjectName(QStringLiteral("fuMuted"));
  en->setWordWrap(true);
  dlg.body()->addWidget(bn);
  dlg.body()->addWidget(en);
  QPushButton *policy = new QPushButton(QStringLiteral("প্রাইভেসি নীতি"), &dlg);
  policy->setObjectName(QStringLiteral("fuGhost"));
  QPushButton *no = new QPushButton(QStringLiteral("এখন না"), &dlg);
  QPushButton *yes = new QPushButton(QStringLiteral("রাজি, চালু করুন"), &dlg);
  yes->setObjectName(QStringLiteral("fuPrimary"));
  yes->setDefault(true);
  dlg.footer()->addWidget(policy);
  dlg.footer()->addStretch(1);
  dlg.footer()->addWidget(no);
  dlg.footer()->addWidget(yes);
  QObject::connect(policy, &QPushButton::clicked, &dlg, []() {
    QDesktopServices::openUrl(QUrl(QStringLiteral("https://sojibcreates-maker.github.io/MatraKi-Keyboard/privacy-windows.html")));
  });
  QObject::connect(no, &QPushButton::clicked, &dlg, &QDialog::reject);
  QObject::connect(yes, &QPushButton::clicked, &dlg, &QDialog::accept);
  dlg.adjustSize();
  return d;
}

bool ensureVoiceConsent(QWidget *parent) {
  if (FeatureSettings::voiceConsent()) return true;
  /* 1.7.0: offline recognition keeps the audio on this computer. */
  const OfflineAsrChoice::Engine e = OfflineAsrChoice::resolve(VoiceSettings::engine(), VoiceSettings::language());
  if (e == OfflineAsrChoice::Offline || e == OfflineAsrChoice::OfflineNeedsModel) return true;
  FeatureDialog *dlg = createVoiceConsentDialog(parent);
  const bool ok = dlg->exec() == QDialog::Accepted;
  delete dlg;
  if (!ok) return false;
  FeatureSettings::setVoiceConsent(true);
  return true;
}
