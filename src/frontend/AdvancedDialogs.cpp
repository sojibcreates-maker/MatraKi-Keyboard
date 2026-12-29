/*
 *  MatraKi Keyboard — 1.6.0 windows: speech map, online suggestions,
 *  appearance, recent sentences, backup.
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "AdvancedDialogs.h"

#include <QColorDialog>
#include <QComboBox>
#include <QDateTime>
#include <QDir>
#include <QFile>
#include <QFileDialog>
#include <QFileInfo>
#include <QGridLayout>
#include <QHBoxLayout>
#include <QHeaderView>
#include <QLabel>
#include <QLineEdit>
#include <QMessageBox>
#include <QPushButton>
#include <QSaveFile>
#include <QScrollArea>
#include <QShowEvent>
#include <QSlider>
#include <QSpinBox>
#include <QStandardPaths>
#include <QTableWidget>
#include <QVBoxLayout>

#include "../engine/common/RecentSentences.h"
#include "../engine/common/UserDictionary.h"
#include "BackupManager.h"
#include "CandidatePopup.h"
#include "MatraKiToggle.h"
#include "OnScreenKeyboard.h"
#include "OnlineSuggest.h"
#include "OskTheme.h"
#include "PersonalDialogs.h"
#include "SpeechMap.h"
#include "ThemeManager.h"
#include "VoiceSettings.h"

namespace {
void styleToggle(MatraKiToggle *t) {
  const MatraKiPalette p = ThemeManager::instance().palette();
  t->setOnColor(p.accent);
  t->setOffColor(p.dark ? p.border : p.keyBorder);
  t->setFocusColor(p.accent);
}

MatraKiToggle *toggleRow(QWidget *parent, QVBoxLayout *into, const QString &label, const QString &sub, bool value) {
  auto *row = new QHBoxLayout();
  auto *texts = new QVBoxLayout();
  texts->setSpacing(0);
  QLabel *l = new QLabel(label, parent);
  l->setWordWrap(true);
  texts->addWidget(l);
  if (!sub.isEmpty()) {
    QLabel *s = new QLabel(sub, parent);
    s->setObjectName(QStringLiteral("fuMuted"));
    s->setWordWrap(true);
    texts->addWidget(s);
  }
  row->addLayout(texts, 1);
  auto *t = new MatraKiToggle(parent);
  t->setChecked(value);
  styleToggle(t);
  row->addWidget(t, 0, Qt::AlignTop);
  into->addLayout(row);
  return t;
}

QTableWidget *table(QWidget *parent, const QStringList &headers) {
  auto *t = new QTableWidget(0, headers.size(), parent);
  t->setHorizontalHeaderLabels(headers);
  t->verticalHeader()->setVisible(false);
  t->verticalHeader()->setDefaultSectionSize(30);
  t->setSelectionBehavior(QAbstractItemView::SelectRows);
  t->setShowGrid(false);
  t->horizontalHeader()->setHighlightSections(false);
  t->horizontalHeader()->setDefaultAlignment(Qt::AlignLeft | Qt::AlignVCenter);
  return t;
}

QString docs() { return QStandardPaths::writableLocation(QStandardPaths::DocumentsLocation); }
}  // namespace

/* ------------------------------------------------------------------ */
/*  Speech map                                                         */
/* ------------------------------------------------------------------ */

SpeechMapDialog::SpeechMapDialog(QWidget *parent)
    : FeatureDialog(QStringLiteral("ভয়েস ম্যাপিং (Speech mapping)"),
                    QStringLiteral("বললে যা লেখা হবে: যেমন «আমার ইমেইল» বললে আপনার ইমেইল ঠিকানা। ভয়েস টাইপিং ও নোটপ্যাডে কাজ করে; "
                                   "তালিকা শুধু এই কম্পিউটারে থাকে।"),
                    parent) {
  resize(600, 520);
  table_ = table(this, {QStringLiteral("যা বলবেন"), QStringLiteral("যা লেখা হবে")});
  table_->horizontalHeader()->setSectionResizeMode(QHeaderView::Stretch);
  table_->setEditTriggers(QAbstractItemView::AllEditTriggers);
  body()->addWidget(table_, 1);
  status_ = new QLabel(this);
  status_->setObjectName(QStringLiteral("fuMuted"));
  body()->addWidget(status_);
  QPushButton *add = new QPushButton(QStringLiteral("নতুন"), this);
  QPushButton *del = new QPushButton(QStringLiteral("মুছুন"), this);
  QPushButton *cancel = new QPushButton(QStringLiteral("বাতিল"), this);
  QPushButton *ok = new QPushButton(QStringLiteral("সংরক্ষণ"), this);
  ok->setObjectName(QStringLiteral("fuPrimary"));
  footer()->addWidget(add);
  footer()->addWidget(del);
  footer()->addStretch(1);
  footer()->addWidget(cancel);
  footer()->addWidget(ok);
  connect(add, &QPushButton::clicked, this, [this]() {
    const int r = table_->rowCount();
    table_->insertRow(r);
    table_->setItem(r, 0, new QTableWidgetItem());
    table_->setItem(r, 1, new QTableWidgetItem());
    table_->setCurrentCell(r, 0);
    table_->editItem(table_->item(r, 0));
  });
  connect(del, &QPushButton::clicked, this, [this]() {
    QList<int> rows;
    for (const QModelIndex &i : table_->selectionModel()->selectedRows()) rows << i.row();
    std::sort(rows.begin(), rows.end(), std::greater<int>());
    for (int r : rows) table_->removeRow(r);
  });
  connect(cancel, &QPushButton::clicked, this, &QDialog::reject);
  connect(ok, &QPushButton::clicked, this, [this]() {
    if (save()) accept();
  });
}

void SpeechMapDialog::showEvent(QShowEvent *e) {
  FeatureDialog::showEvent(e);
  load();
}

void SpeechMapDialog::load() {
  const QList<SpeechMap::Entry> list = SpeechMap::load();
  table_->setRowCount(0);
  for (const SpeechMap::Entry &en : list) {
    const int r = table_->rowCount();
    table_->insertRow(r);
    table_->setItem(r, 0, new QTableWidgetItem(en.phrase));
    table_->setItem(r, 1, new QTableWidgetItem(en.text));
  }
  if (list.isEmpty()) {
    /* An example to start from (placeholder address, never a real one). */
    table_->insertRow(0);
    table_->setItem(0, 0, new QTableWidgetItem(QStringLiteral("আমার ইমেইল")));
    table_->setItem(0, 1, new QTableWidgetItem(QStringLiteral("name@example.com")));
    status_->setText(QStringLiteral("উদাহরণটি বদলে নিজের লেখা দিন, তারপর সংরক্ষণ করুন।"));
  } else {
    status_->setText(QStringLiteral("%1টি ম্যাপিং").arg(FeatureUi::banglaDigits(QString::number(list.size()))));
  }
}

bool SpeechMapDialog::save() {
  QList<SpeechMap::Entry> list;
  for (int r = 0; r < table_->rowCount(); ++r) {
    const QString p = table_->item(r, 0) ? table_->item(r, 0)->text().simplified() : QString();
    const QString t = table_->item(r, 1) ? table_->item(r, 1)->text() : QString();
    if (p.isEmpty() || t.isEmpty()) continue;
    list << SpeechMap::Entry{p, t};
  }
  if (!SpeechMap::save(list)) {
    status_->setText(QStringLiteral("সংরক্ষণ করা যায়নি।"));
    return false;
  }
  Toast::show(QStringLiteral("✓ ভয়েস ম্যাপিং সংরক্ষিত"));
  return true;
}

/* ------------------------------------------------------------------ */
/*  Online suggestions                                                 */
/* ------------------------------------------------------------------ */

OnlineSuggestDialog::OnlineSuggestDialog(QWidget *parent)
    : FeatureDialog(QStringLiteral("অনলাইন সাজেশন (ঐচ্ছিক)"),
                    QStringLiteral("দুটিই ডিফল্টভাবে বন্ধ। চালু করলেই কেবল ইন্টারনেটে পাঠানো হয়; পাসওয়ার্ডের ঘরে কখনো নয়।"), parent) {
  resize(600, 560);
  google_ = toggleRow(this, body(), QStringLiteral("Google সাজেশন (Google Input Tools)"),
                      QStringLiteral("যে ইংরেজি অক্ষরের শব্দটি (যেমন «ami») লিখছেন শুধু সেটি Google-এ যায়; ফিরতি বাংলা বানান "
                                     "মাত্রা-কীর সাজেশনের নিচে «G» চিহ্নসহ দেখায়। ধীর হলে অপেক্ষা করে না।"),
                      OnlineSettings::googleEnabled());
  auto *sep = new QFrame(this);
  sep->setFrameShape(QFrame::HLine);
  sep->setObjectName(QStringLiteral("fuSep"));
  body()->addWidget(sep);
  gemini_ = toggleRow(this, body(), QStringLiteral("Gemini AI সাজেশন ও লেখা ঠিক করা"),
                      QStringLiteral("নিজের Google AI Studio API key লাগবে। Space-এর পর বাক্যের শুরুটা Gemini-তে যায় ও পরের শব্দ «AI» "
                                     "চিহ্নসহ দেখায়; Ctrl+Alt+G চাপলে সিলেক্ট করা লেখার বানান ও ব্যাকরণ ঠিক হয়। Google-এর নিয়ম: "
                                     "ai.google.dev/terms"),
                      OnlineSettings::geminiEnabled());
  auto *grid = new QGridLayout();
  grid->setHorizontalSpacing(10);
  key_ = new QLineEdit(this);
  key_->setEchoMode(QLineEdit::Password);
  key_->setPlaceholderText(OnlineSettings::geminiKey().isEmpty() ? QStringLiteral("API key (AIza…)")
                                                                 : QStringLiteral("সংরক্ষিত আছে — বদলাতে নতুন key দিন"));
  model_ = new QComboBox(this);
  model_->setEditable(true);
  model_->addItems({QStringLiteral("gemini-2.5-flash"), QStringLiteral("gemini-2.5-flash-lite"), QStringLiteral("gemini-2.5-pro")});
  model_->setCurrentText(OnlineSettings::geminiModel());
  QPushButton *test = new QPushButton(QStringLiteral("পরীক্ষা"), this);
  grid->addWidget(new QLabel(QStringLiteral("API key"), this), 0, 0);
  grid->addWidget(key_, 0, 1);
  grid->addWidget(test, 0, 2);
  grid->addWidget(new QLabel(QStringLiteral("মডেল"), this), 1, 0);
  grid->addWidget(model_, 1, 1, 1, 2);
  grid->setColumnStretch(1, 1);
  body()->addLayout(grid);
  testResult_ = new QLabel(this);
  testResult_->setObjectName(QStringLiteral("fuMuted"));
  testResult_->setWordWrap(true);
  body()->addWidget(testResult_);
  QLabel *privacy = new QLabel(QStringLiteral(
      "গোপনীয়তা: key এই Windows ব্যবহারকারীর জন্য এনক্রিপ্ট করে (DPAPI) রাখা হয় এবং ব্যাকআপে যায় না। "
      "Gemini-তে পাঠানো লেখা Google-এর শর্ত অনুযায়ী ব্যবহৃত হতে পারে — ব্যক্তিগত বা গোপন লেখায় বন্ধ রাখুন।"), this);
  privacy->setObjectName(QStringLiteral("fuMuted"));
  privacy->setWordWrap(true);
  body()->addWidget(privacy);
  body()->addStretch(1);

  QPushButton *remove = new QPushButton(QStringLiteral("key মুছুন"), this);
  remove->setObjectName(QStringLiteral("fuDanger"));
  QPushButton *cancel = new QPushButton(QStringLiteral("বাতিল"), this);
  QPushButton *ok = new QPushButton(QStringLiteral("সংরক্ষণ"), this);
  ok->setObjectName(QStringLiteral("fuPrimary"));
  footer()->addWidget(remove);
  footer()->addStretch(1);
  footer()->addWidget(cancel);
  footer()->addWidget(ok);
  connect(remove, &QPushButton::clicked, this, [this]() {
    OnlineSettings::setGeminiKey(QString());
    key_->clear();
    key_->setPlaceholderText(QStringLiteral("API key (AIza…)"));
    testResult_->setText(QStringLiteral("key মুছে ফেলা হয়েছে।"));
  });
  connect(test, &QPushButton::clicked, this, [this]() {
    const QString k = key_->text().trimmed().isEmpty() ? OnlineSettings::geminiKey() : key_->text().trimmed();
    if (k.isEmpty()) {
      testResult_->setText(QStringLiteral("আগে API key দিন।"));
      return;
    }
    testResult_->setText(QStringLiteral("পরীক্ষা হচ্ছে…"));
    QPointer<QLabel> out = testResult_;
    OnlineSuggest::instance().geminiTest(k, model_->currentText(), [out](bool ok, const QString &text, const QString &err) {
      if (!out) return;
      out->setText(ok ? QStringLiteral("✓ কাজ করছে — উত্তর: %1").arg(text.left(40)) : QStringLiteral("হয়নি: %1").arg(err));
    });
  });
  connect(gemini_, &MatraKiToggle::toggled, this, [this](bool on) {
    if (on && OnlineSettings::geminiKey().isEmpty() && key_->text().trimmed().isEmpty())
      testResult_->setText(QStringLiteral("চালু করতে API key দিন (aistudio.google.com থেকে বিনামূল্যে পাওয়া যায়)।"));
  });
  connect(cancel, &QPushButton::clicked, this, &QDialog::reject);
  connect(ok, &QPushButton::clicked, this, [this]() {
    save();
    accept();
  });
}

void OnlineSuggestDialog::save() {
  OnlineSettings::setGoogleEnabled(google_->isChecked());
  if (!key_->text().trimmed().isEmpty()) OnlineSettings::setGeminiKey(key_->text());
  OnlineSettings::setGeminiModel(model_->currentText());
  OnlineSettings::setGeminiEnabled(gemini_->isChecked() && !OnlineSettings::geminiKey().isEmpty());
  emit changed();
}

/* ------------------------------------------------------------------ */
/*  Appearance                                                         */
/* ------------------------------------------------------------------ */

AppearanceDialog::AppearanceDialog(QWidget *parent)
    : FeatureDialog(QStringLiteral("চেহারা (Appearance)"),
                    QStringLiteral("সাজেশন উইন্ডো ও টুলবারের রং, লেখার আকার, কোণ ও স্বচ্ছতা — বদলালে সাথে সাথে দেখা যায়।"), parent) {
  resize(720, 820);
  original_ = Appearance::load();
  /* 1.6.1: the settings scroll, so the OSK theme tiles fit small screens. */
  auto *scroll = new QScrollArea(this);
  scroll->setWidgetResizable(true);
  scroll->setFrameShape(QFrame::NoFrame);
  scroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
  auto *content = new QWidget(scroll);
  content->setObjectName(QStringLiteral("appearanceContent"));
  content->setStyleSheet(QStringLiteral("QWidget#appearanceContent { background: transparent; }"));
  scroll->viewport()->setAutoFillBackground(false);
  auto *cv = new QVBoxLayout(content);
  cv->setContentsMargins(0, 0, 8, 0);
  cv->setSpacing(10);
  auto *grid = new QGridLayout();
  grid->setHorizontalSpacing(12);
  grid->setVerticalSpacing(8);
  int r = 0;
  preset_ = new QComboBox(this);
  for (const Appearance::Preset &p : Appearance::presets()) preset_->addItem(QString::fromUtf8(p.label), QString::fromLatin1(p.id));
  preset_->addItem(QStringLiteral("নিজের মতো"), QStringLiteral("custom"));
  grid->addWidget(new QLabel(QStringLiteral("থিম প্রিসেট"), this), r, 0);
  grid->addWidget(preset_, r++, 1);
  auto colorButton = [this]() {
    auto *b = new QPushButton(this);
    b->setFixedSize(110, 28);
    connect(b, &QPushButton::clicked, this, [this, b]() { pickColor(b); });
    return b;
  };
  accent_ = colorButton();
  background_ = colorButton();
  text_ = colorButton();
  grid->addWidget(new QLabel(QStringLiteral("মূল রং (Accent)"), this), r, 0);
  grid->addWidget(accent_, r++, 1, Qt::AlignLeft);
  grid->addWidget(new QLabel(QStringLiteral("পটভূমি"), this), r, 0);
  grid->addWidget(background_, r++, 1, Qt::AlignLeft);
  grid->addWidget(new QLabel(QStringLiteral("লেখার রং"), this), r, 0);
  grid->addWidget(text_, r++, 1, Qt::AlignLeft);
  font_ = new QSpinBox(this);
  font_->setRange(8, 20);
  font_->setSuffix(QStringLiteral(" pt"));
  radius_ = new QSpinBox(this);
  radius_->setRange(0, 18);
  radius_->setSuffix(QStringLiteral(" px"));
  grid->addWidget(new QLabel(QStringLiteral("সাজেশনের লেখার আকার"), this), r, 0);
  grid->addWidget(font_, r++, 1, Qt::AlignLeft);
  grid->addWidget(new QLabel(QStringLiteral("কোণের গোলভাব"), this), r, 0);
  grid->addWidget(radius_, r++, 1, Qt::AlignLeft);
  auto *op = new QHBoxLayout();
  opacity_ = new QSlider(Qt::Horizontal, this);
  opacity_->setRange(60, 100);
  opacityLbl_ = new QLabel(this);
  opacityLbl_->setMinimumWidth(48);
  op->addWidget(opacity_, 1);
  op->addWidget(opacityLbl_);
  grid->addWidget(new QLabel(QStringLiteral("স্বচ্ছতা"), this), r, 0);
  grid->addLayout(op, r++, 1);
  grid->setColumnStretch(1, 1);
  cv->addLayout(grid);

  QLabel *pv = new QLabel(QStringLiteral("প্রিভিউ"), this);
  pv->setObjectName(QStringLiteral("fuMuted"));
  cv->addWidget(pv);
  auto *previewRow = new QHBoxLayout();
  sample_ = new CandidatePopup(this);
  sample_->setWindowFlags(Qt::Widget);
  sample_->setAttribute(Qt::WA_TranslucentBackground, false);
  sample_->setAutoFillBackground(false);
  sample_->setCursor(Qt::ArrowCursor);
  previewRow->addWidget(sample_, 0, Qt::AlignTop);
  auto *bar = new QLabel(QStringLiteral("বাংলা"), this);
  bar->setAlignment(Qt::AlignCenter);
  barSample_ = bar;
  barSample_->setFixedSize(84, 26);
  previewRow->addWidget(barSample_, 0, Qt::AlignTop);
  previewRow->addStretch(1);
  cv->addLayout(previewRow);

  /* 1.6.1: on-screen keyboard theme + key shape, same tiles as the OSK's
     palette button. Applied live; Cancel puts the old one back. */
  originalOskTheme_ = Appearance::oskTheme();
  originalOskShape_ = Appearance::oskShape();
  QLabel *oskLbl = new QLabel(QStringLiteral("অন-স্ক্রিন কীবোর্ডের থিম ও কী-র আকার"), this);
  oskLbl->setObjectName(QStringLiteral("fuMuted"));
  cv->addWidget(oskLbl);
  oskPicker_ = new OskPicker(OskPicker::Mode::Themes, this);
  oskPicker_->setMinimumHeight(250);
  {
    const MatraKiPalette pal = ThemeManager::instance().palette();
    oskPicker_->setChrome(OskTheme::byId(Appearance::oskTheme(), pal.dark), QColor(pal.text), false);
    oskPicker_->setDarkApp(pal.dark);
    oskPicker_->setCurrent(Appearance::oskTheme(), Appearance::oskShape(), QString());
  }
  cv->addWidget(oskPicker_);
  QPushButton *useOsk = new QPushButton(QStringLiteral("কীবোর্ড থিমের রং সাজেশন উইন্ডোতেও নিন"), this);
  cv->addWidget(useOsk, 0, Qt::AlignLeft);
  connect(oskPicker_, &OskPicker::themePicked, this, [this](const QString &id) {
    Appearance::setOskTheme(id);
    const MatraKiPalette pal = ThemeManager::instance().palette();
    oskPicker_->setChrome(OskTheme::byId(id, pal.dark), QColor(pal.text), false);
    emit changed();
  });
  connect(oskPicker_, &OskPicker::shapePicked, this, [this](const QString &id) {
    Appearance::setOskShape(id);
    emit changed();
  });
  connect(useOsk, &QPushButton::clicked, this, [this]() {
    const OskTheme::Theme &t = OskTheme::byId(Appearance::oskTheme(), ThemeManager::instance().palette().dark);
    Appearance::Style st = styleFromUi();
    st.preset = QStringLiteral("custom");
    st.accent = QColor::fromRgba(t.accent).name();
    st.background = QColor::fromRgb(OskTheme::over(t.key, t.bgTop)).name();
    st.text = QColor::fromRgba(t.text).name();
    setStyleUi(st);
    preview();
  });
  cv->addStretch(1);
  scroll->setWidget(content);
  body()->addWidget(scroll, 1);

  QPushButton *reset = new QPushButton(QStringLiteral("ডিফল্টে ফেরান"), this);
  QPushButton *cancel = new QPushButton(QStringLiteral("বাতিল"), this);
  QPushButton *ok = new QPushButton(QStringLiteral("সংরক্ষণ"), this);
  ok->setObjectName(QStringLiteral("fuPrimary"));
  footer()->addWidget(reset);
  footer()->addStretch(1);
  footer()->addWidget(cancel);
  footer()->addWidget(ok);

  connect(preset_, QOverload<int>::of(&QComboBox::currentIndexChanged), this, [this](int i) {
    if (filling_) return;
    const QString id = preset_->itemData(i).toString();
    for (const Appearance::Preset &p : Appearance::presets()) {
      if (id == QLatin1String(p.id)) {
        Appearance::Style st = p.style;
        st.preset = id;
        setStyleUi(st);
        preview();
        return;
      }
    }
  });
  auto custom = [this]() {
    if (filling_) return;
    filling_ = true;
    preset_->setCurrentIndex(preset_->count() - 1);
    filling_ = false;
    preview();
  };
  connect(font_, QOverload<int>::of(&QSpinBox::valueChanged), this, custom);
  connect(radius_, QOverload<int>::of(&QSpinBox::valueChanged), this, custom);
  connect(opacity_, &QSlider::valueChanged, this, custom);
  connect(reset, &QPushButton::clicked, this, [this]() {
    setStyleUi(Appearance::Style{});
    preview();
  });
  connect(cancel, &QPushButton::clicked, this, [this]() {
    Appearance::setOskTheme(originalOskTheme_);
    Appearance::setOskShape(originalOskShape_);
    Appearance::save(original_);
    CandidatePopup::appearanceChanged();
    emit changed();
    reject();
  });
  connect(ok, &QPushButton::clicked, this, [this]() {
    Appearance::save(styleFromUi());
    CandidatePopup::appearanceChanged();
    emit changed();
    accept();
  });
  setStyleUi(original_);
  preview();
}

void AppearanceDialog::setStyleUi(const Appearance::Style &st) {
  filling_ = true;
  int idx = preset_->findData(st.preset);
  preset_->setCurrentIndex(idx >= 0 ? idx : preset_->count() - 1);
  auto setColor = [](QPushButton *b, const QString &c) {
    b->setProperty("color", c);
    b->setText(c.isEmpty() ? QStringLiteral("থিম") : c.toUpper());
    const QColor col(c);
    b->setStyleSheet(c.isEmpty() ? QString()
                                 : QStringLiteral("QPushButton { background:%1; color:%2; border:1px solid rgba(0,0,0,40); border-radius:6px; }")
                                       .arg(c, Appearance::contrastOn(col).name()));
  };
  setColor(accent_, st.accent);
  setColor(background_, st.background);
  setColor(text_, st.text);
  font_->setValue(st.fontPt);
  radius_->setValue(st.radius);
  opacity_->setValue(st.opacity);
  filling_ = false;
}

Appearance::Style AppearanceDialog::styleFromUi() const {
  Appearance::Style st;
  st.preset = preset_->currentData().toString();
  st.accent = accent_->property("color").toString();
  st.background = background_->property("color").toString();
  st.text = text_->property("color").toString();
  st.fontPt = font_->value();
  st.radius = radius_->value();
  st.opacity = opacity_->value();
  return st;
}

void AppearanceDialog::pickColor(QPushButton *b) {
  const QString cur = b->property("color").toString();
  const QColor c = QColorDialog::getColor(cur.isEmpty() ? QColor(QStringLiteral("#1F6FEB")) : QColor(cur), this,
                                          QStringLiteral("রং বেছে নিন"));
  if (!c.isValid()) return;
  Appearance::Style st = styleFromUi();
  if (b == accent_) st.accent = c.name();
  else if (b == background_) st.background = c.name();
  else st.text = c.name();
  st.preset = QStringLiteral("custom");
  setStyleUi(st);
  preview();
}

void AppearanceDialog::preview() {
  /* Live: saved for the moment, restored by Cancel. */
  const Appearance::Style st = styleFromUi();
  Appearance::save(st);
  CandidatePopup::appearanceChanged();
  opacityLbl_->setText(FeatureUi::banglaDigits(QString::number(st.opacity)) + QStringLiteral("%"));
  sample_->setContent(QStringLiteral("ভালোবাসি"),
                      {QStringLiteral("ভালোবাসি"), QStringLiteral("ভালবাসি"), QStringLiteral("ভালোবাশি"), QStringLiteral("valobashi")}, 0);
  sample_->setMarks({0, 0, CandidatePopup::Misspelled, 0});
  sample_->setWindowOpacity(1.0);
  const MatraKiPalette p = ThemeManager::instance().palette();
  const QColor accent = st.accent.isEmpty() ? QColor(p.accent) : QColor(st.accent);
  barSample_->setStyleSheet(QStringLiteral("QLabel { background:%1; color:%2; border-radius:%3px; font-size:13px; }")
                                .arg(accent.name(), Appearance::contrastOn(accent).name())
                                .arg(qMin(st.radius, 13)));
  emit changed();
}

/* ------------------------------------------------------------------ */
/*  Recent sentences                                                   */
/* ------------------------------------------------------------------ */

RecentSentencesDialog::RecentSentencesDialog(QWidget *parent)
    : FeatureDialog(QStringLiteral("সাম্প্রতিক বাক্য"),
                    QStringLiteral("শেষ ৫০০টি বাক্য মনে রাখে; বাক্যের প্রথম শব্দগুলো লিখে Space দিলে বাকিটা «বাক্য» চিহ্নসহ সাজেশনে আসে, "
                                   "Tab-এ বসে। পাসওয়ার্ডের ঘর থেকে কিছু রাখা হয় না; শুধু এই কম্পিউটারে।"),
                    parent) {
  resize(640, 560);
  on_ = toggleRow(this, body(), QStringLiteral("সাম্প্রতিক বাক্য মনে রাখুক"), QString(), OnlineSettings::recentSentences());
  connect(on_, &MatraKiToggle::toggled, this, [](bool on) {
    OnlineSettings::setRecentSentences(on);
    MatraKi::RecentSentences::instance().setEnabled(on);
  });
  search_ = new QLineEdit(this);
  search_->setPlaceholderText(QStringLiteral("খুঁজুন…"));
  search_->setClearButtonEnabled(true);
  body()->addWidget(search_);
  table_ = table(this, {QStringLiteral("বাক্য"), QStringLiteral("কতবার"), QStringLiteral("শেষ")});
  table_->setEditTriggers(QAbstractItemView::NoEditTriggers);
  table_->horizontalHeader()->setSectionResizeMode(0, QHeaderView::Stretch);
  table_->horizontalHeader()->setSectionResizeMode(1, QHeaderView::ResizeToContents);
  table_->horizontalHeader()->setSectionResizeMode(2, QHeaderView::ResizeToContents);
  body()->addWidget(table_, 1);
  count_ = new QLabel(this);
  count_->setObjectName(QStringLiteral("fuMuted"));
  body()->addWidget(count_);
  QPushButton *del = new QPushButton(QStringLiteral("মুছুন"), this);
  QPushButton *clear = new QPushButton(QStringLiteral("সব মুছুন"), this);
  clear->setObjectName(QStringLiteral("fuDanger"));
  QPushButton *done = new QPushButton(QStringLiteral("ঠিক আছে"), this);
  done->setObjectName(QStringLiteral("fuPrimary"));
  footer()->addWidget(del);
  footer()->addWidget(clear);
  footer()->addStretch(1);
  footer()->addWidget(done);
  connect(search_, &QLineEdit::textChanged, this, [this]() { fill(); });
  connect(del, &QPushButton::clicked, this, [this]() {
    for (const QModelIndex &i : table_->selectionModel()->selectedRows())
      MatraKi::RecentSentences::instance().remove(table_->item(i.row(), 0)->data(Qt::UserRole).toString().toStdString());
    fill();
  });
  connect(clear, &QPushButton::clicked, this, [this]() {
    if (QMessageBox::question(this, QStringLiteral("MatraKi"), QStringLiteral("মনে রাখা সব বাক্য মুছে ফেলবেন?")) == QMessageBox::Yes) {
      MatraKi::RecentSentences::instance().clear();
      fill();
    }
  });
  connect(done, &QPushButton::clicked, this, &QDialog::accept);
}

void RecentSentencesDialog::showEvent(QShowEvent *e) {
  FeatureDialog::showEvent(e);
  on_->setChecked(OnlineSettings::recentSentences());
  fill();
}

void RecentSentencesDialog::fill() {
  const QString needle = search_->text().trimmed();
  const auto list = MatraKi::RecentSentences::instance().entries();
  table_->setRowCount(0);
  for (const auto &e : list) {
    const QString s = QString::fromStdString(e.text);
    if (!needle.isEmpty() && !s.contains(needle, Qt::CaseInsensitive)) continue;
    const int r = table_->rowCount();
    table_->insertRow(r);
    auto *it = new QTableWidgetItem(s);
    it->setData(Qt::UserRole, s);
    table_->setItem(r, 0, it);
    table_->setItem(r, 1, new QTableWidgetItem(FeatureUi::banglaDigits(QString::number(e.count))));
    table_->setItem(r, 2, new QTableWidgetItem(e.last > 0 ? QDateTime::fromSecsSinceEpoch(e.last).toString(QStringLiteral("dd.MM.yy")) : QString()));
  }
  count_->setText(QStringLiteral("%1টি বাক্য").arg(FeatureUi::banglaDigits(QString::number(list.size()))));
}

/* ------------------------------------------------------------------ */
/*  Backup                                                             */
/* ------------------------------------------------------------------ */

BackupDialog::BackupDialog(QWidget *parent)
    : FeatureDialog(QStringLiteral("ব্যাকআপ ও রিস্টোর"),
                    QStringLiteral("শেখা শব্দ (শব্দে শব্দে, কতবার ও কবে), অটো-কারেক্ট, স্নিপেট, ভয়েস ম্যাপিং, সাম্প্রতিক বাক্য, নিজের লেআউট ও "
                                   "সব সেটিংস একটি .matrakibackup ফাইলে। নতুন কম্পিউটারে ইমপোর্ট করলেই সব ফিরে আসে।"),
                    parent) {
  resize(560, 330);
  QLabel *note = new QLabel(QStringLiteral("Gemini API key ব্যাকআপে রাখা হয় না (নিরাপত্তার জন্য)। ফাইলটি নিরাপদ জায়গায় রাখুন — "
                                           "এতে আপনার লেখা শব্দ ও বাক্য আছে।"),
                            this);
  note->setObjectName(QStringLiteral("fuMuted"));
  note->setWordWrap(true);
  body()->addWidget(note);
  auto *row = new QHBoxLayout();
  QPushButton *exp = new QPushButton(QStringLiteral("ব্যাকআপ নিন (এক্সপোর্ট)"), this);
  exp->setObjectName(QStringLiteral("fuPrimary"));
  QPushButton *imp = new QPushButton(QStringLiteral("ব্যাকআপ থেকে ফেরান (ইমপোর্ট)"), this);
  row->addWidget(exp);
  row->addWidget(imp);
  row->addStretch(1);
  body()->addLayout(row);
  status_ = new QLabel(this);
  status_->setWordWrap(true);
  body()->addWidget(status_);
  body()->addStretch(1);
  QPushButton *done = new QPushButton(QStringLiteral("বন্ধ"), this);
  footer()->addStretch(1);
  footer()->addWidget(done);
  connect(exp, &QPushButton::clicked, this, &BackupDialog::doExport);
  connect(imp, &QPushButton::clicked, this, &BackupDialog::doImport);
  connect(done, &QPushButton::clicked, this, &QDialog::accept);
}

void BackupDialog::doExport() {
  MatraKi::UserDictionary::instance().flush();
  MatraKi::RecentSentences::instance().flush();
  const QString name = QStringLiteral("matraki-%1.matrakibackup").arg(QDate::currentDate().toString(QStringLiteral("yyyy-MM-dd")));
  const QString path = QFileDialog::getSaveFileName(this, QStringLiteral("ব্যাকআপ সংরক্ষণ"), QDir(docs()).filePath(name),
                                                    QStringLiteral("MatraKi backup (*.matrakibackup)"));
  if (path.isEmpty()) return;
  const QByteArray data = BackupManager::create(BackupManager::defaultPaths(SnippetsDialog::filePath()),
                                                VoiceSettings::store(), QStringLiteral(PROJECT_VERSION));
  QSaveFile f(path);
  if (!f.open(QIODevice::WriteOnly) || f.write(data) != data.size() || !f.commit()) {
    status_->setText(QStringLiteral("সংরক্ষণ করা যায়নি।"));
    return;
  }
  status_->setText(QStringLiteral("✓ ব্যাকআপ হয়েছে: %1 (%2 KB)")
                       .arg(QFileInfo(path).fileName(), FeatureUi::banglaDigits(QString::number(qMax<qint64>(1, data.size() / 1024)))));
}

void BackupDialog::doImport() {
  const QString path = QFileDialog::getOpenFileName(this, QStringLiteral("ব্যাকআপ ফাইল"), docs(),
                                                    QStringLiteral("MatraKi backup (*.matrakibackup);;All files (*)"));
  if (path.isEmpty()) return;
  QFile f(path);
  if (!f.open(QIODevice::ReadOnly) || f.size() > 200 * 1024 * 1024) {
    status_->setText(QStringLiteral("ফাইলটি খোলা যায়নি।"));
    return;
  }
  const QByteArray data = f.readAll();
  QString created, version;
  const QStringList parts = BackupManager::describe(data, &created, &version);
  if (parts.isEmpty()) {
    status_->setText(QStringLiteral("এটি মাত্রা-কী ব্যাকআপ ফাইল নয়।"));
    return;
  }
  if (QMessageBox::question(this, QStringLiteral("MatraKi"),
                            QStringLiteral("এই ব্যাকআপ (v%1, %2) ফেরালে এখনকার শেখা শব্দ, স্নিপেট, ভয়েস ম্যাপিং ও সেটিংস বদলে যাবে।\n\n%3\n\nফেরাবেন?")
                                .arg(version, created.left(10), parts.join(QStringLiteral(", ")))) != QMessageBox::Yes)
    return;
  const BackupManager::Result r =
      BackupManager::restore(data, BackupManager::defaultPaths(SnippetsDialog::filePath()), VoiceSettings::store());
  if (!r.ok) {
    status_->setText(r.error);
    return;
  }
  MatraKi::UserDictionary::instance().reload();
  MatraKi::RecentSentences::instance().reload();
  status_->setText(QStringLiteral("✓ ফেরানো হয়েছে: %1টি ফাইল, %2টি লেআউট, %3টি সেটিং। কিছু সেটিং মাত্রা-কী আবার চালু করলে কার্যকর হবে।")
                       .arg(FeatureUi::banglaDigits(QString::number(r.files)), FeatureUi::banglaDigits(QString::number(r.layouts)),
                            FeatureUi::banglaDigits(QString::number(r.settings))));
  emit restored();
}
