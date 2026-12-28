/*
 *  MatraKi Keyboard — emoji & Bangla symbols picker (1.4.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "SymbolPicker.h"

#include <QApplication>
#include <QGridLayout>
#include <QHBoxLayout>
#include <QKeyEvent>
#include <QLabel>
#include <QLineEdit>
#include <QPushButton>
#include <QScrollArea>
#include <QScrollBar>
#include <QVBoxLayout>

#include "FeatureSettings.h"
#include "ThemeManager.h"

namespace {
constexpr int kColumns = 9;
constexpr int kCell = 40;

QStringList recent() { return FeatureSettings::store().value(QStringLiteral("symbols/recent")).toStringList(); }

void remember(const QString &s) {
  QStringList r = recent();
  r.removeAll(s);
  r.prepend(s);
  while (r.size() > kColumns * 2) r.removeLast();
  FeatureSettings::store().setValue(QStringLiteral("symbols/recent"), r);
}
}  // namespace

const QList<SymbolEntry> &SymbolPicker::entries() {
  static const QList<SymbolEntry> list = [] {
    QList<SymbolEntry> l;
    auto add = [&l](const char *ins, const char *disp, const char *kw, int cat) {
      l << SymbolEntry{QString::fromUtf8(ins), QString::fromUtf8(disp && *disp ? disp : ins), QString::fromUtf8(kw), cat};
    };
    /* ---- বাংলা ও অন্যান্য চিহ্ন ---- */
    add("৳", "", "টাকা taka bdt currency মুদ্রা", 0);
    add("।", "", "দাঁড়ি dari full stop পূর্ণচ্ছেদ", 0);
    add("॥", "", "ডবল দাঁড়ি double dari", 0);
    add("ঃ", "", "বিসর্গ bisorgo visarga", 0);
    add("ঁ", "", "চন্দ্রবিন্দু chandrabindu", 0);
    add("ং", "", "অনুস্বার anusvara onushar", 0);
    add("্", "", "হসন্ত hasanta hosonto virama", 0);
    add("ৎ", "", "খণ্ড ত khanda ta", 0);
    add("\xE2\x80\x8C", "ZWNJ", "জিরো উইডথ নন জয়নার zwnj যুক্ত না", 0);
    add("\xE2\x80\x8D", "ZWJ", "জিরো উইডথ জয়নার zwj য-ফলা র‍্যাব", 0);
    add("‘", "", "উদ্ধৃতি quote single", 0);
    add("’", "", "উদ্ধৃতি quote apostrophe", 0);
    add("“", "", "উদ্ধৃতি quote double", 0);
    add("”", "", "উদ্ধৃতি quote double", 0);
    add("–", "", "ড্যাশ en dash", 0);
    add("—", "", "ড্যাশ em dash", 0);
    add("…", "", "তিন ডট ellipsis", 0);
    add("•", "", "বুলেট bullet dot", 0);
    add("°", "", "ডিগ্রি degree তাপমাত্রা", 0);
    add("%", "", "শতাংশ percent", 0);
    add("×", "", "গুণ multiply times", 0);
    add("÷", "", "ভাগ divide", 0);
    add("±", "", "যোগ বিয়োগ plus minus", 0);
    add("≈", "", "প্রায় approx", 0);
    add("≠", "", "সমান নয় not equal", 0);
    add("≤", "", "ছোট বা সমান less equal", 0);
    add("≥", "", "বড় বা সমান greater equal", 0);
    add("√", "", "বর্গমূল root", 0);
    add("∞", "", "অসীম infinity", 0);
    add("→", "", "তীর arrow right ডান", 0);
    add("←", "", "তীর arrow left বাম", 0);
    add("↑", "", "তীর arrow up উপর", 0);
    add("↓", "", "তীর arrow down নিচ", 0);
    add("✓", "", "টিক check ঠিক", 0);
    add("✗", "", "ক্রস cross ভুল", 0);
    add("★", "", "তারা star", 0);
    add("☆", "", "তারা star", 0);
    add("©", "", "কপিরাইট copyright", 0);
    add("®", "", "রেজিস্টার্ড registered", 0);
    add("™", "", "ট্রেডমার্ক trademark", 0);
    add("§", "", "ধারা section", 0);
    add("€", "", "ইউরো euro", 0);
    add("£", "", "পাউন্ড pound", 0);
    add("$", "", "ডলার dollar", 0);
    add("₹", "", "রুপি rupee", 0);
    /* ---- সংখ্যা ---- */
    const char *digits[] = {"০", "১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯"};
    const char *digitNames[] = {"শূন্য shunno zero 0", "এক ek one 1", "দুই dui two 2", "তিন tin three 3",
                                "চার char four 4", "পাঁচ pach five 5", "ছয় choy six 6", "সাত sat seven 7",
                                "আট at eight 8", "নয় noy nine 9"};
    for (int i = 0; i < 10; ++i) add(digits[i], "", digitNames[i], 1);
    add("১ম", "", "প্রথম first 1st", 1);
    add("২য়", "", "দ্বিতীয় second 2nd", 1);
    add("৩য়", "", "তৃতীয় third 3rd", 1);
    add("৪র্থ", "", "চতুর্থ fourth 4th", 1);
    add("৫ম", "", "পঞ্চম fifth 5th", 1);
    add("১লা", "", "পহেলা তারিখ 1la first date", 1);
    add("½", "", "অর্ধেক half", 1);
    add("¼", "", "এক চতুর্থাংশ quarter", 1);
    add("¾", "", "তিন চতুর্থাংশ three quarter", 1);
    add("৳০", "", "টাকা শূন্য taka", 1);
    /* ---- ইমোজি ---- */
    const char *emoji[][2] = {
        {"😀", "হাসি smile happy খুশি"}, {"😂", "হাসতে হাসতে laugh joy কান্না"}, {"🤣", "হাসি rofl laugh"},
        {"😊", "লাজুক হাসি blush smile"}, {"😍", "ভালোবাসা love heart eyes মুগ্ধ"}, {"🥰", "ভালোবাসা love"},
        {"😘", "চুমু kiss"}, {"😉", "চোখ টিপ wink"}, {"😎", "কুল cool sunglasses"},
        {"🤔", "চিন্তা think ভাবনা"}, {"😐", "নিরপেক্ষ neutral"}, {"😴", "ঘুম sleep"},
        {"😢", "কান্না cry দুঃখ sad"}, {"😭", "কান্না sob cry"}, {"😡", "রাগ angry"},
        {"😱", "ভয় scared shock"}, {"🥺", "অনুরোধ please pleading"}, {"😇", "ফেরেশতা angel innocent"},
        {"🤗", "জড়িয়ে ধরা hug"}, {"🙄", "বিরক্ত eye roll"}, {"😅", "ঘাম sweat smile"},
        {"🤲", "দোয়া dua মোনাজাত prayer hands"}, {"🙏", "ধন্যবাদ thanks please prayer"}, {"👍", "ঠিক আছে ok like thumbs up"},
        {"👎", "অপছন্দ dislike"}, {"👏", "তালি clap অভিনন্দন"}, {"🙌", "উল্লাস celebrate"},
        {"💪", "শক্তি strong"}, {"👋", "হ্যালো hello wave বিদায়"}, {"🤝", "হ্যান্ডশেক handshake চুক্তি"},
        {"✌️", "শান্তি peace victory"}, {"👌", "ঠিক perfect ok"}, {"☝️", "এক one up"},
        {"❤️", "ভালোবাসা love heart লাল"}, {"💚", "সবুজ green heart বাংলাদেশ"}, {"💙", "নীল blue heart"},
        {"💔", "ভাঙা হৃদয় broken heart"}, {"💯", "একশ hundred perfect"}, {"🔥", "আগুন fire দারুণ"},
        {"✨", "ঝিকিমিকি sparkle"}, {"🎉", "উৎসব party অভিনন্দন congrats"}, {"🎂", "জন্মদিন birthday cake"},
        {"🎁", "উপহার gift"}, {"🌹", "গোলাপ rose ফুল"}, {"🌸", "ফুল flower"},
        {"🌙", "চাঁদ moon রমজান ঈদ"}, {"🕌", "মসজিদ mosque নামাজ"}, {"🕋", "কাবা kaaba হজ"},
        {"📿", "তসবিহ tasbih"}, {"☀️", "সূর্য sun রোদ"}, {"🌧️", "বৃষ্টি rain"},
        {"⛈️", "ঝড় storm"}, {"❄️", "শীত cold snow"}, {"🇧🇩", "বাংলাদেশ bangladesh flag পতাকা"},
        {"🇶🇦", "কাতার qatar flag"}, {"🍚", "ভাত rice"}, {"🍛", "তরকারি curry খাবার"},
        {"🐟", "মাছ fish ইলিশ"}, {"☕", "চা tea coffee"}, {"🍵", "চা tea"},
        {"🥭", "আম mango"}, {"🍌", "কলা banana"}, {"🏏", "ক্রিকেট cricket"},
        {"⚽", "ফুটবল football"}, {"📱", "মোবাইল phone"}, {"💻", "ল্যাপটপ laptop computer"},
        {"📞", "ফোন call"}, {"✉️", "চিঠি mail email"}, {"📌", "পিন pin"},
        {"⏰", "অ্যালার্ম alarm সময়"}, {"📅", "ক্যালেন্ডার calendar তারিখ"}, {"✅", "সম্পন্ন done check"},
        {"❌", "না no cross ভুল"}, {"⚠️", "সতর্কতা warning"}, {"❓", "প্রশ্ন question"},
        {"🏠", "বাড়ি home"}, {"✈️", "বিমান plane flight ভ্রমণ"}, {"🚗", "গাড়ি car"},
        {"💰", "টাকা money"}, {"📚", "বই book পড়া"}, {"🎓", "পাশ graduate শিক্ষা"},
    };
    for (const auto &e : emoji) add(e[0], "", e[1], 2);
    return l;
  }();
  return list;
}

SymbolPicker::SymbolPicker(QWidget *parent) : FloatingPanel(QStringLiteral("ইমোজি ও বাংলা চিহ্ন"), parent) {
  setFixedWidth(kColumns * (kCell + 4) + 52);
  search_ = new QLineEdit(this);
  search_->setPlaceholderText(QStringLiteral("খুঁজুন: টাকা, দাঁড়ি, হাসি, love…"));
  search_->setClearButtonEnabled(true);
  search_->installEventFilter(this);
  body()->addWidget(search_);

  auto *chipRow = new QHBoxLayout();
  chipRow->setSpacing(6);
  const QStringList names = {QStringLiteral("সব"), QStringLiteral("চিহ্ন"), QStringLiteral("সংখ্যা"), QStringLiteral("ইমোজি")};
  for (int i = 0; i < names.size(); ++i) {
    auto *chip = new QPushButton(names[i], this);
    chip->setObjectName(QStringLiteral("fuChip"));
    chip->setCheckable(true);
    chip->setFocusPolicy(Qt::NoFocus);
    chip->setChecked(i == 0);
    connect(chip, &QPushButton::clicked, this, [this, i]() { setCategory(i - 1); });
    chips_ << chip;
    chipRow->addWidget(chip);
  }
  chipRow->addStretch(1);
  body()->addLayout(chipRow);

  scroll_ = new QScrollArea(this);
  scroll_->setWidgetResizable(true);
  scroll_->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
  scroll_->setFixedHeight(5 * (kCell + 4) + 34);
  gridHost_ = new QWidget(scroll_);
  auto *hostLayout = new QVBoxLayout(gridHost_);
  hostLayout->setContentsMargins(0, 0, 0, 0);
  hostLayout->setSpacing(4);
  grid_ = new QGridLayout();
  grid_->setSpacing(4);
  grid_->setContentsMargins(0, 0, 0, 0);
  grid_->setAlignment(Qt::AlignLeft | Qt::AlignTop);
  hostLayout->addLayout(grid_);
  empty_ = new QLabel(gridHost_);
  empty_->setObjectName(QStringLiteral("fuMuted"));
  empty_->setAlignment(Qt::AlignCenter);
  hostLayout->addWidget(empty_);
  hostLayout->addStretch(1);
  scroll_->setWidget(gridHost_);
  body()->addWidget(scroll_);

  status_ = new QLabel(QStringLiteral("ক্লিক বা Enter: কার্সরে বসবে · Win + . = Windows-এর ইমোজি প্যানেল"), this);
  status_->setObjectName(QStringLiteral("fuMuted"));
  body()->addWidget(status_);

  connect(search_, &QLineEdit::textChanged, this, [this]() { rebuild(); });
  rebuild();
}

void SymbolPicker::setCategory(int c) {
  category_ = c;
  for (int i = 0; i < chips_.size(); ++i) chips_[i]->setChecked(i == c + 1);
  rebuild();
}

void SymbolPicker::setSearch(const QString &s) { search_->setText(s); }

void SymbolPicker::aboutToPopup() {
  search_->clear();
  setCategory(-1);
  search_->setFocus();
}

void SymbolPicker::rebuild() {
  for (QPushButton *b : cells_) {
    b->hide();
    b->deleteLater();
  }
  cells_.clear();
  while (QLayoutItem *it = grid_->takeAt(0)) delete it;

  const QString needle = search_->text().trimmed();
  QList<SymbolEntry> shown;
  if (needle.isEmpty() && category_ < 0) {
    /* Recently used first, then everything. */
    const QStringList rec = recent();
    for (const QString &r : rec) {
      for (const SymbolEntry &e : entries()) {
        if (e.insert == r) {
          shown << e;
          break;
        }
      }
    }
  }
  QStringList seen;
  for (const SymbolEntry &e : shown) seen << e.insert;
  for (const SymbolEntry &e : entries()) {
    if (category_ >= 0 && e.category != category_) continue;
    if (!needle.isEmpty() && !e.keywords.contains(needle, Qt::CaseInsensitive) && e.insert != needle) continue;
    if (seen.contains(e.insert)) continue;
    shown << e;
  }

  int i = 0;
  for (const SymbolEntry &e : shown) {
    auto *b = new QPushButton(e.display, gridHost_);
    b->setObjectName(e.display.size() > 2 && !e.display.at(0).isMark() && e.display.at(0).unicode() < 0x80 ? QStringLiteral("fuCellText") : QStringLiteral("fuCell"));
    b->setFixedSize(kCell, kCell);
    b->setToolTip(e.keywords.section(QLatin1Char(' '), 0, 2));
    const QString ins = e.insert;
    connect(b, &QPushButton::clicked, this, [this, ins]() { choose(ins); });
    b->installEventFilter(this);
    grid_->addWidget(b, i / kColumns, i % kColumns);
    cells_ << b;
    ++i;
  }
  empty_->setVisible(shown.isEmpty());
  empty_->setText(QStringLiteral("“%1” পাওয়া যায়নি").arg(needle));
  if (scroll_->verticalScrollBar()) scroll_->verticalScrollBar()->setValue(0);
}

void SymbolPicker::choose(const QString &text) {
  remember(text);
  finishWith(text, false);
}

bool SymbolPicker::eventFilter(QObject *o, QEvent *e) {
  if (e->type() == QEvent::KeyPress) {
    auto *k = static_cast<QKeyEvent *>(e);
    if (o == search_) {
      if ((k->key() == Qt::Key_Return || k->key() == Qt::Key_Enter) && !cells_.isEmpty()) {
        cells_.first()->click();
        return true;
      }
      if (k->key() == Qt::Key_Down && !cells_.isEmpty()) {
        cells_.first()->setFocus();
        return true;
      }
    } else if (auto *b = qobject_cast<QPushButton *>(o)) {
      const int idx = cells_.indexOf(b);
      int next = -1;
      switch (k->key()) {
        case Qt::Key_Right: next = idx + 1; break;
        case Qt::Key_Left: next = idx - 1; break;
        case Qt::Key_Down: next = idx + kColumns; break;
        case Qt::Key_Up: next = idx - kColumns; break;
        case Qt::Key_Return:
        case Qt::Key_Enter:
          b->click();
          return true;
        default:
          if (!k->text().isEmpty() && k->text().at(0).isPrint()) {
            search_->setFocus();
            QApplication::sendEvent(search_, e);
            return true;
          }
      }
      if (next >= 0 && next < cells_.size()) {
        cells_[next]->setFocus();
        scroll_->ensureWidgetVisible(cells_[next]);
        return true;
      }
      if (k->key() == Qt::Key_Up && idx < kColumns) {
        search_->setFocus();
        return true;
      }
    }
  }
  return FloatingPanel::eventFilter(o, e);
}
