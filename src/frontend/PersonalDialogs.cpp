/*
 *  MatraKi Keyboard — "আমার শব্দ" and "স্নিপেট" windows (1.4.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "PersonalDialogs.h"

#include <QDateTime>
#include <QDir>
#include <QTimer>
#include <QFile>
#include <QFileDialog>
#include <QFileInfo>
#include <QHBoxLayout>
#include <QHeaderView>
#include <QJsonDocument>
#include <QJsonObject>
#include <QLabel>
#include <QLineEdit>
#include <QMessageBox>
#include <QPlainTextEdit>
#include <QPushButton>
#include <QRegularExpression>
#include <QShowEvent>
#include <QStandardPaths>
#include <QTableWidget>
#include <QTextStream>
#include <QVBoxLayout>

#include "../engine/common/UserDictionary.h"
#include "../engine/fcitx/smart_features.h"
#include "FeatureSettings.h"
#include "MatraKiToggle.h"
#include "ThemeManager.h"

namespace {
QTableWidget *makeTable(QWidget *parent, const QStringList &headers) {
  auto *t = new QTableWidget(0, headers.size(), parent);
  t->setHorizontalHeaderLabels(headers);
  t->verticalHeader()->setVisible(false);
  t->setSelectionBehavior(QAbstractItemView::SelectRows);
  t->setSelectionMode(QAbstractItemView::ExtendedSelection);
  t->setEditTriggers(QAbstractItemView::NoEditTriggers);
  t->setShowGrid(false);
  t->setWordWrap(false);
  t->horizontalHeader()->setHighlightSections(false);
  t->horizontalHeader()->setDefaultAlignment(Qt::AlignLeft | Qt::AlignVCenter);
  t->verticalHeader()->setDefaultSectionSize(30);
  return t;
}

void styleToggle(MatraKiToggle *t) {
  const MatraKiPalette p = ThemeManager::instance().palette();
  t->setOnColor(p.accent);
  t->setOffColor(p.dark ? p.border : p.keyBorder);
  t->setFocusColor(p.accent);
}
}  // namespace

/* ------------------------------------------------------------------ */
/*  আমার শব্দ                                                          */
/* ------------------------------------------------------------------ */

MyWordsDialog::MyWordsDialog(QWidget *parent)
    : FeatureDialog(QStringLiteral("শব্দ ম্যানেজার (Word manager)"),
                    QStringLiteral("আপনি যে বাংলা শব্দ বেশি ও সম্প্রতি লেখেন, মাত্রা-কী তা মনে রাখে এবং সাজেশনে আগে দেখায়। "
                                   "«কতবার» ঘরে ডাবল-ক্লিক করে সংখ্যা বদলান। সব কিছু শুধু এই কম্পিউটারে থাকে।"),
                    parent) {
  resize(560, 600);

  auto *learnRow = new QHBoxLayout();
  QLabel *learnLbl = new QLabel(QStringLiteral("যা টাইপ করি তা থেকে শিখুক (Learn my words)"), this);
  learnRow->addWidget(learnLbl, 1);
  learn_ = new MatraKiToggle(this);
  learn_->setChecked(FeatureSettings::learnWords());
  styleToggle(learn_);
  connect(learn_, &MatraKiToggle::toggled, this, [](bool on) {
    FeatureSettings::setLearnWords(on);
    MatraKi::UserDictionary::instance().setLearningEnabled(on);
  });
  learnRow->addWidget(learn_);
  body()->addLayout(learnRow);

  auto *addRow = new QHBoxLayout();
  search_ = new QLineEdit(this);
  search_->setPlaceholderText(QStringLiteral("খুঁজুন বা নতুন শব্দ লিখুন…"));
  search_->setClearButtonEnabled(true);
  addRow->addWidget(search_, 1);
  QPushButton *add = new QPushButton(QStringLiteral("যোগ করুন"), this);
  add->setToolTip(QStringLiteral("লেখা শব্দটি তালিকায় যোগ করুন (সাজেশনে আগে আসবে)"));
  addRow->addWidget(add);
  body()->addLayout(addRow);

  table_ = makeTable(this, {QStringLiteral("শব্দ"), QStringLiteral("কতবার"), QStringLiteral("শেষ ব্যবহার")});
  table_->horizontalHeader()->setSectionResizeMode(0, QHeaderView::Stretch);
  table_->horizontalHeader()->setSectionResizeMode(1, QHeaderView::ResizeToContents);
  table_->horizontalHeader()->setSectionResizeMode(2, QHeaderView::ResizeToContents);
  table_->setSortingEnabled(false);
  /* 1.6.0 word manager: edit a word's count in place (0 removes it). */
  table_->setEditTriggers(QAbstractItemView::DoubleClicked | QAbstractItemView::EditKeyPressed);
  connect(table_, &QTableWidget::itemChanged, this, [this](QTableWidgetItem *it) {
    if (filling_ || !it || it->column() != 1) return;
    QString digits = it->text().trimmed();
    for (int i = 0; i < digits.size(); ++i) {
      const ushort u = digits.at(i).unicode();
      if (u >= 0x09E6 && u <= 0x09EF) digits[i] = QChar('0' + (u - 0x09E6));
    }
    bool ok = false;
    const int n = digits.toInt(&ok);
    const QString w = table_->item(it->row(), 0)->text();
    if (ok && n >= 0) MatraKi::UserDictionary::instance().setCount(w.toUtf8().toStdString(), n);
    QTimer::singleShot(0, this, [this]() { fill(); });
  });
  body()->addWidget(table_, 1);

  count_ = new QLabel(this);
  count_->setObjectName(QStringLiteral("fuMuted"));
  body()->addWidget(count_);

  QPushButton *del = new QPushButton(QStringLiteral("মুছুন"), this);
  QPushButton *clear = new QPushButton(QStringLiteral("সব মুছুন"), this);
  clear->setObjectName(QStringLiteral("fuDanger"));
  QPushButton *exp = new QPushButton(QStringLiteral("এক্সপোর্ট"), this);
  QPushButton *imp = new QPushButton(QStringLiteral("ইমপোর্ট"), this);
  QPushButton *done = new QPushButton(QStringLiteral("ঠিক আছে"), this);
  done->setObjectName(QStringLiteral("fuPrimary"));
  footer()->addWidget(del);
  footer()->addWidget(clear);
  footer()->addStretch(1);
  footer()->addWidget(imp);
  footer()->addWidget(exp);
  footer()->addWidget(done);

  connect(search_, &QLineEdit::textChanged, this, [this]() { fill(); });
  connect(add, &QPushButton::clicked, this, [this]() {
    const QString w = search_->text().trimmed();
    if (w.isEmpty() || w.contains(QLatin1Char(' '))) return;
    auto &dict = MatraKi::UserDictionary::instance();
    const int now = dict.count(w.toStdString());
    dict.setCount(w.toUtf8().toStdString(), qMax(now, 5));
    if (dict.count(w.toUtf8().toStdString()) == 0) {
      count_->setText(QStringLiteral("শুধু বাংলা শব্দ যোগ করা যায় (অন্তত দুই অক্ষর)।"));
      return;
    }
    fill();
  });
  connect(del, &QPushButton::clicked, this, [this]() {
    const QList<QTableWidgetItem *> sel = table_->selectedItems();
    QStringList words;
    for (QTableWidgetItem *it : sel) {
      if (it->column() == 0) words << it->text();
    }
    for (const QString &w : words) MatraKi::UserDictionary::instance().remove(w.toUtf8().toStdString());
    fill();
  });
  connect(clear, &QPushButton::clicked, this, [this]() {
    if (QMessageBox::question(this, QStringLiteral("MatraKi"), QStringLiteral("শেখা সব শব্দ মুছে ফেলবেন?")) ==
        QMessageBox::Yes) {
      MatraKi::UserDictionary::instance().clear();
      fill();
    }
  });
  connect(exp, &QPushButton::clicked, this, [this]() {
    const QString path = QFileDialog::getSaveFileName(
        this, QStringLiteral("আমার শব্দ এক্সপোর্ট"),
        QDir(QStandardPaths::writableLocation(QStandardPaths::DocumentsLocation)).filePath(QStringLiteral("matraki-my-words.tsv")),
        QStringLiteral("Word list (*.tsv *.txt)"));
    if (path.isEmpty()) return;
    const bool ok = MatraKi::UserDictionary::instance().exportFile(QDir::toNativeSeparators(path).toLocal8Bit().toStdString());
    count_->setText(ok ? QStringLiteral("✓ এক্সপোর্ট হয়েছে: %1").arg(QFileInfo(path).fileName())
                       : QStringLiteral("এক্সপোর্ট করা যায়নি।"));
  });
  connect(imp, &QPushButton::clicked, this, [this]() {
    const QString path = QFileDialog::getOpenFileName(this, QStringLiteral("আমার শব্দ ইমপোর্ট"),
                                                      QStandardPaths::writableLocation(QStandardPaths::DocumentsLocation),
                                                      QStringLiteral("Word list (*.tsv *.txt);;All files (*)"));
    if (path.isEmpty()) return;
    const int n = MatraKi::UserDictionary::instance().importFile(QDir::toNativeSeparators(path).toLocal8Bit().toStdString());
    fill();
    count_->setText(QStringLiteral("✓ %1টি শব্দ ইমপোর্ট হয়েছে").arg(FeatureUi::banglaDigits(QString::number(n))));
  });
  connect(done, &QPushButton::clicked, this, &QDialog::accept);
  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, [this]() { styleToggle(learn_); });
}

void MyWordsDialog::showEvent(QShowEvent *e) {
  FeatureDialog::showEvent(e);
  reload();
}

void MyWordsDialog::reload() {
  learn_->setChecked(FeatureSettings::learnWords());
  MatraKi::UserDictionary::instance().reload();
  fill();
}

void MyWordsDialog::fill() {
  const QString needle = search_->text().trimmed();
  const auto entries = MatraKi::UserDictionary::instance().entries();
  filling_ = true;
  table_->setRowCount(0);
  int shown = 0;
  auto &dict = MatraKi::UserDictionary::instance();
  const QDate today = QDate::currentDate();
  for (const auto &e : entries) {
    const QString w = QString::fromUtf8(e.first.c_str());
    if (!needle.isEmpty() && !w.contains(needle)) continue;
    const int r = table_->rowCount();
    table_->insertRow(r);
    auto *wi = new QTableWidgetItem(w);
    wi->setFlags(wi->flags() & ~Qt::ItemIsEditable);
    table_->setItem(r, 0, wi);
    auto *c = new QTableWidgetItem(FeatureUi::banglaDigits(QString::number(e.second)));
    c->setTextAlignment(Qt::AlignRight | Qt::AlignVCenter);
    table_->setItem(r, 1, c);
    const long long last = dict.lastUsed(e.first);
    QString when;
    if (last > 0) {
      const QDate d = QDateTime::fromSecsSinceEpoch(last).date();
      const qint64 days = d.daysTo(today);
      when = days <= 0 ? QStringLiteral("আজ") : days == 1 ? QStringLiteral("গতকাল")
                                                           : QStringLiteral("%1 দিন আগে").arg(FeatureUi::banglaDigits(QString::number(days)));
    }
    auto *li = new QTableWidgetItem(when);
    li->setFlags(li->flags() & ~Qt::ItemIsEditable);
    table_->setItem(r, 2, li);
    if (++shown >= 2000) break;
  }
  filling_ = false;
  count_->setText(entries.empty()
                      ? QStringLiteral("এখনও কোনো শব্দ শেখা হয়নি — বাংলা লিখতে থাকুন।")
                      : QStringLiteral("মোট %1টি শব্দ · ফাইল: user-words.tsv")
                            .arg(FeatureUi::banglaDigits(QString::number(entries.size()))));
}

/* ------------------------------------------------------------------ */
/*  স্নিপেট                                                             */
/* ------------------------------------------------------------------ */

QString SnippetsDialog::filePath() {
#ifdef _WIN32
  const QString app = qEnvironmentVariable("APPDATA");
  if (!app.isEmpty()) return QDir(app).filePath(QStringLiteral("matraki-keyboard/snippets.json"));
#endif
  return QDir::homePath() + QStringLiteral("/.local/share/matraki-keyboard/snippets.json");
}

void SnippetsDialog::exportPathToEngine() {
  qputenv("MATRAKI_SNIPPETS_FILE", QDir::toNativeSeparators(filePath()).toLocal8Bit());
}

SnippetsDialog::SnippetsDialog(QWidget *parent)
    : FeatureDialog(QStringLiteral("স্নিপেট — টেক্সট এক্সপ্যান্ডার"),
                    QStringLiteral("বাংলা মোডে ! দিয়ে শর্টকাট লিখে Space চাপুন, পুরো লেখা বসে যাবে। "
                                   "যেমন !addr → আপনার ঠিকানা।"),
                    parent) {
  resize(600, 540);
  /* 1.5.0: quick search over shortcut and text. */
  auto *search = new QLineEdit(this);
  search->setObjectName(QStringLiteral("fuSearch"));
  search->setPlaceholderText(QStringLiteral("খুঁজুন… (শর্টকাট বা লেখা)"));
  search->setClearButtonEnabled(true);
  body()->addWidget(search);
  table_ = makeTable(this, {QStringLiteral("শর্টকাট"), QStringLiteral("লেখা")});
  connect(search, &QLineEdit::textChanged, this, [this](const QString &q) {
    const QString needle = q.trimmed();
    for (int r = 0; r < table_->rowCount(); ++r) {
      const bool hit = needle.isEmpty() || table_->item(r, 0)->text().contains(needle, Qt::CaseInsensitive) ||
                       table_->item(r, 1)->data(Qt::UserRole).toString().contains(needle, Qt::CaseInsensitive);
      table_->setRowHidden(r, !hit);
    }
  });
  table_->setSelectionMode(QAbstractItemView::SingleSelection);
  table_->horizontalHeader()->setSectionResizeMode(0, QHeaderView::ResizeToContents);
  table_->horizontalHeader()->setSectionResizeMode(1, QHeaderView::Stretch);
  body()->addWidget(table_, 1);

  auto *editor = new QFrame(this);
  auto *ev = new QVBoxLayout(editor);
  ev->setContentsMargins(0, 0, 0, 0);
  ev->setSpacing(6);
  auto *keyRow = new QHBoxLayout();
  QLabel *kl = new QLabel(QStringLiteral("শর্টকাট"), editor);
  kl->setFixedWidth(64);
  keyRow->addWidget(kl);
  key_ = new QLineEdit(editor);
  key_->setPlaceholderText(QStringLiteral("!addr"));
  key_->setMaxLength(24);
  keyRow->addWidget(key_, 1);
  ev->addLayout(keyRow);
  value_ = new QPlainTextEdit(editor);
  value_->setPlaceholderText(QStringLiteral("এখানে পুরো লেখা দিন (একাধিক লাইন চলবে)"));
  value_->setFixedHeight(96);
  ev->addWidget(value_);
  error_ = new QLabel(editor);
  error_->setObjectName(QStringLiteral("fuMuted"));
  ev->addWidget(error_);
  body()->addWidget(editor);

  QPushButton *nw = new QPushButton(QStringLiteral("নতুন"), this);
  QPushButton *saveBtn = new QPushButton(QStringLiteral("সংরক্ষণ"), this);
  saveBtn->setObjectName(QStringLiteral("fuPrimary"));
  QPushButton *del = new QPushButton(QStringLiteral("মুছুন"), this);
  del->setObjectName(QStringLiteral("fuDanger"));
  QPushButton *done = new QPushButton(QStringLiteral("বন্ধ"), this);
  /* 1.5.0: share snippets between PCs (same JSON as snippets.json). */
  QPushButton *exp = new QPushButton(QStringLiteral("এক্সপোর্ট"), this);
  QPushButton *imp = new QPushButton(QStringLiteral("ইমপোর্ট"), this);
  footer()->addWidget(nw);
  footer()->addWidget(del);
  footer()->addWidget(exp);
  footer()->addWidget(imp);
  footer()->addStretch(1);
  connect(exp, &QPushButton::clicked, this, [this]() {
    const QString path = QFileDialog::getSaveFileName(this, QStringLiteral("স্নিপেট এক্সপোর্ট"),
                                                      QDir::homePath() + QStringLiteral("/matraki-snippets.json"),
                                                      QStringLiteral("JSON (*.json)"));
    if (path.isEmpty()) return;
    QFile::remove(path);
    const bool ok = QFile::copy(filePath(), path);
    error_->setText(ok ? QStringLiteral("✓ এক্সপোর্ট হয়েছে: %1").arg(QFileInfo(path).fileName())
                       : QStringLiteral("এক্সপোর্ট করা যায়নি (এখনও কোনো স্নিপেট নেই?)"));
  });
  connect(imp, &QPushButton::clicked, this, [this]() {
    const QString path = QFileDialog::getOpenFileName(this, QStringLiteral("স্নিপেট ইমপোর্ট"), QDir::homePath(),
                                                      QStringLiteral("JSON (*.json)"));
    if (path.isEmpty()) return;
    QFile f(path);
    const QJsonObject in = f.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(f.readAll()).object() : QJsonObject();
    static const QRegularExpression okKey(QStringLiteral("^![a-z0-9_.-]{1,23}$"));
    int added = 0;
    for (auto it = in.begin(); it != in.end(); ++it) {
      QString k = it.key().trimmed().toLower();
      if (!k.startsWith(QLatin1Char('!'))) k.prepend(QLatin1Char('!'));
      const QString v = it.value().toString();
      if (!okKey.match(k).hasMatch() || v.trimmed().isEmpty()) continue;
      int row = -1;
      for (int r = 0; r < table_->rowCount(); ++r) {
        if (table_->item(r, 0)->text() == k) row = r;
      }
      if (row < 0) {
        row = table_->rowCount();
        table_->insertRow(row);
      }
      table_->setItem(row, 0, new QTableWidgetItem(k));
      auto *vi = new QTableWidgetItem(QString(v).replace(QLatin1Char('\n'), QStringLiteral(" ⏎ ")));
      vi->setData(Qt::UserRole, v);
      table_->setItem(row, 1, vi);
      ++added;
    }
    if (added > 0 && save()) {
      error_->setText(QStringLiteral("✓ %1টি স্নিপেট ইমপোর্ট হয়েছে").arg(FeatureUi::banglaDigits(QString::number(added))));
    } else if (added == 0) {
      error_->setText(QStringLiteral("ফাইলে কোনো বৈধ স্নিপেট পাওয়া যায়নি"));
    }
  });
  footer()->addWidget(done);
  footer()->addWidget(saveBtn);

  connect(table_, &QTableWidget::currentCellChanged, this, [this](int row) { select(row); });
  connect(nw, &QPushButton::clicked, this, [this]() {
    table_->clearSelection();
    editing_ = -1;
    key_->setText(QStringLiteral("!"));
    value_->clear();
    error_->clear();
    key_->setFocus();
  });
  connect(saveBtn, &QPushButton::clicked, this, [this]() { commitEditor(); });
  connect(del, &QPushButton::clicked, this, [this]() {
    const int r = table_->currentRow();
    if (r < 0) return;
    table_->removeRow(r);
    editing_ = -1;
    key_->clear();
    value_->clear();
    if (save()) error_->setText(QStringLiteral("✓ মুছে ফেলা হয়েছে"));
  });
  connect(done, &QPushButton::clicked, this, &QDialog::accept);
}

void SnippetsDialog::showEvent(QShowEvent *e) {
  FeatureDialog::showEvent(e);
  load();
}

void SnippetsDialog::load() {
  table_->setRowCount(0);
  QFile f(filePath());
  if (f.open(QIODevice::ReadOnly)) {
    const QJsonObject o = QJsonDocument::fromJson(f.readAll()).object();
    for (auto it = o.begin(); it != o.end(); ++it) {
      const int r = table_->rowCount();
      table_->insertRow(r);
      table_->setItem(r, 0, new QTableWidgetItem(it.key()));
      QString v = it.value().toString();
      auto *vi = new QTableWidgetItem(QString(v).replace(QLatin1Char('\n'), QStringLiteral(" ⏎ ")));
      vi->setData(Qt::UserRole, v);
      table_->setItem(r, 1, vi);
    }
  }
  editing_ = -1;
  if (table_->rowCount() == 0) {
    error_->setText(QStringLiteral("এখনও কোনো স্নিপেট নেই। “নতুন” চাপুন। (বিল্ট-ইন: !salam, !date, !time…)"));
  } else {
    error_->clear();
  }
}

void SnippetsDialog::select(int row) {
  if (row < 0 || row >= table_->rowCount()) return;
  editing_ = row;
  key_->setText(table_->item(row, 0)->text());
  value_->setPlainText(table_->item(row, 1)->data(Qt::UserRole).toString());
  error_->clear();
}

void SnippetsDialog::commitEditor() {
  QString k = key_->text().trimmed().toLower();
  if (!k.startsWith(QLatin1Char('!'))) k.prepend(QLatin1Char('!'));
  static const QRegularExpression ok(QStringLiteral("^![a-z0-9_.-]{1,23}$"));
  const QString v = value_->toPlainText();
  if (!ok.match(k).hasMatch()) {
    error_->setText(QStringLiteral("শর্টকাট হবে ! এর পর ইংরেজি ছোট অক্ষর/সংখ্যা, যেমন !addr"));
    return;
  }
  if (v.trimmed().isEmpty()) {
    error_->setText(QStringLiteral("লেখা খালি রাখা যাবে না"));
    return;
  }
  int row = -1;
  for (int r = 0; r < table_->rowCount(); ++r) {
    if (table_->item(r, 0)->text() == k) row = r;
  }
  if (row < 0 && editing_ >= 0 && editing_ < table_->rowCount()) row = editing_;
  if (row < 0) {
    row = table_->rowCount();
    table_->insertRow(row);
  }
  table_->setItem(row, 0, new QTableWidgetItem(k));
  auto *vi = new QTableWidgetItem(QString(v).replace(QLatin1Char('\n'), QStringLiteral(" ⏎ ")));
  vi->setData(Qt::UserRole, v);
  table_->setItem(row, 1, vi);
  editing_ = row;
  if (save()) error_->setText(QStringLiteral("✓ সংরক্ষণ হয়েছে — বাংলা মোডে %1 লিখে Space চাপুন").arg(k));
}

bool SnippetsDialog::save() {
  const QString path = filePath();
  QDir().mkpath(QFileInfo(path).absolutePath());
  QFile f(path);
  if (!f.open(QIODevice::WriteOnly | QIODevice::Truncate)) {
    error_->setText(QStringLiteral("ফাইল সংরক্ষণ করা যায়নি: %1").arg(QDir::toNativeSeparators(path)));
    return false;
  }
  /* One "key": "value" pair per line: the engine's reader is line based. */
  QJsonObject o;
  for (int r = 0; r < table_->rowCount(); ++r) {
    o.insert(table_->item(r, 0)->text(), table_->item(r, 1)->data(Qt::UserRole).toString());
  }
  f.write(QJsonDocument(o).toJson(QJsonDocument::Indented));
  f.close();
  fcitx::SmartFeatures::reloadCustomSnippets();
  return true;
}
