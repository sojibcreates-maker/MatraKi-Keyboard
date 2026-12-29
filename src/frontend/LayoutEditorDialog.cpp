/*
 *  MatraKi Keyboard — layout / encoder editor (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "LayoutEditorDialog.h"

#include <QApplication>
#include <QComboBox>
#include <QSignalBlocker>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QHBoxLayout>
#include <QHeaderView>
#include <QJsonDocument>
#include <QLabel>
#include <QLineEdit>
#include <QMessageBox>
#include <QPushButton>
#include <QSaveFile>
#include <QTableWidget>
#include <QVBoxLayout>

#include "FileSystem.h"
#include "LayoutJson.h"
#include "OnScreenKeyboard.h"

namespace {
QString keyCaption(const LayoutJson::PhysKey &k) {
  return QStringLiteral("%1   %2").arg(QChar(QLatin1Char(k.normal))).arg(QChar(QLatin1Char(k.shifted)));
}
}  // namespace

LayoutEditorDialog::LayoutEditorDialog(QWidget *parent)
    : FeatureDialog(QStringLiteral("লেআউট এডিটর (Layout editor)"),
                    QStringLiteral("নিজের কীবোর্ড লেআউট বানান বা কোনো লেআউট বদলে নিন — প্রতিটি কী-তে কী বাংলা আসবে লিখে দিন।"),
                    parent) {
  resize(780, 680);

  auto *top = new QHBoxLayout();
  top->setSpacing(8);
  name_ = new QLineEdit(this);
  name_->setPlaceholderText(QStringLiteral("লেআউটের নাম (যেমন: আমার লেআউট)"));
  dev_ = new QLineEdit(this);
  dev_->setPlaceholderText(QStringLiteral("আপনার নাম (ঐচ্ছিক)"));
  base_ = new QComboBox(this);
  base_->addItem(QStringLiteral("খালি থেকে শুরু"), QString());
  auto addLayouts = [this](const QString &dir) {
    for (const QFileInfo &fi : QDir(dir).entryInfoList({QStringLiteral("*.json")}, QDir::Files, QDir::Name)) {
      QFile f(fi.absoluteFilePath());
      if (fi.size() > 4 * 1024 * 1024 || !f.open(QIODevice::ReadOnly)) continue;
      const QJsonObject o = QJsonDocument::fromJson(f.readAll()).object();
      if (!LayoutJson::validate(o)) continue;
      const QString n = o.value(QStringLiteral("info")).toObject().value(QStringLiteral("layout")).toObject().value(QStringLiteral("name")).toString();
      base_->addItem(QStringLiteral("কপি: %1").arg(n), fi.absoluteFilePath());
    }
  };
  addLayouts(LayoutsFilePath());
  addLayouts(UserFolders().getUserLayoutPath());
  top->addWidget(name_, 2);
  top->addWidget(dev_, 1);
  top->addWidget(base_, 1);
  body()->addLayout(top);

  table_ = new QTableWidget(LayoutJson::keys().size(), 5, this);
  table_->setHorizontalHeaderLabels({QStringLiteral("কী"), QStringLiteral("সাধারণ"), QStringLiteral("Shift"),
                                     QStringLiteral("AltGr"), QStringLiteral("Shift + AltGr")});
  table_->verticalHeader()->setVisible(false);
  table_->verticalHeader()->setDefaultSectionSize(28);
  table_->horizontalHeader()->setSectionResizeMode(QHeaderView::Stretch);
  table_->horizontalHeader()->setSectionResizeMode(0, QHeaderView::Fixed);
  table_->setColumnWidth(0, 70);
  table_->setShowGrid(false);
  QFont cellFont(QStringLiteral("Tiro Bangla"));
  cellFont.setPixelSize(15);
  cellFont.setWeight(QFont::Normal);
  table_->setFont(cellFont);
  for (int r = 0; r < LayoutJson::keys().size(); ++r) {
    auto *k = new QTableWidgetItem(keyCaption(LayoutJson::keys().at(r)));
    k->setFlags(Qt::ItemIsEnabled);
    QFont mono = QApplication::font();
    k->setFont(mono);
    table_->setItem(r, 0, k);
    for (int c = 1; c < 5; ++c) table_->setItem(r, c, new QTableWidgetItem());
  }
  table_->setMinimumHeight(150);
  body()->addWidget(table_, 3);

  auto *pv = new QHBoxLayout();
  QLabel *pl = new QLabel(QStringLiteral("প্রিভিউ"), this);
  pl->setObjectName(QStringLiteral("fuMuted"));
  previewMode_ = new QComboBox(this);
  previewMode_->addItems({QStringLiteral("সাধারণ"), QStringLiteral("Shift"), QStringLiteral("AltGr")});
  pv->addWidget(pl);
  pv->addStretch(1);
  pv->addWidget(previewMode_);
  body()->addLayout(pv);
  preview_ = new KeyboardView(this);
  preview_->setInteractive(false);
  preview_->setMinimumHeight(120);
  preview_->setMaximumHeight(200);
  body()->addWidget(preview_, 2);

  status_ = new QLabel(this);
  status_->setObjectName(QStringLiteral("fuMuted"));
  status_->setWordWrap(true);
  body()->addWidget(status_);

  QPushButton *cancel = new QPushButton(QStringLiteral("বাতিল"), this);
  QPushButton *save = new QPushButton(QStringLiteral("সংরক্ষণ করুন"), this);
  save->setObjectName(QStringLiteral("fuPrimary"));
  footer()->addStretch(1);
  footer()->addWidget(cancel);
  footer()->addWidget(save);

  connect(cancel, &QPushButton::clicked, this, &QDialog::reject);
  connect(save, &QPushButton::clicked, this, [this]() {
    if (saveLayout()) accept();
  });
  connect(base_, QOverload<int>::of(&QComboBox::currentIndexChanged), this, [this](int) {
    const QString p = base_->currentData().toString();
    if (p.isEmpty()) {
      fillTable(QJsonObject());
      return;
    }
    loadFrom(p);
  });
  connect(table_, &QTableWidget::itemChanged, this, [this]() {
    if (!filling_) refreshPreview();
  });
  connect(previewMode_, QOverload<int>::of(&QComboBox::currentIndexChanged), this, [this](int m) {
    preview_->setShift(m == 1);
    preview_->setAltGr(m == 2);
  });
  fillTable(QJsonObject());
}

void LayoutEditorDialog::loadFrom(const QString &path) {
  QFile f(path);
  if (!f.open(QIODevice::ReadOnly)) return;
  const QJsonObject o = QJsonDocument::fromJson(f.readAll()).object();
  fillTable(o);
  const int idx = base_->findData(path);
  if (idx >= 0) {
    const QSignalBlocker block(base_);
    base_->setCurrentIndex(idx);
  }
  const QJsonObject lay = o.value(QStringLiteral("info")).toObject().value(QStringLiteral("layout")).toObject();
  if (name_->text().trimmed().isEmpty()) name_->setText(lay.value(QStringLiteral("name")).toString() + QStringLiteral(" (আমার)"));
}

void LayoutEditorDialog::fillTable(const QJsonObject &root) {
  filling_ = true;
  for (int r = 0; r < LayoutJson::keys().size(); ++r) {
    const LayoutJson::PhysKey &k = LayoutJson::keys().at(r);
    table_->item(r, 1)->setText(LayoutJson::value(root, k.normal, LayoutJson::Mod::Normal));
    table_->item(r, 2)->setText(LayoutJson::value(root, k.shifted, LayoutJson::Mod::Normal));
    table_->item(r, 3)->setText(LayoutJson::value(root, k.normal, LayoutJson::Mod::AltGr));
    table_->item(r, 4)->setText(LayoutJson::value(root, k.shifted, LayoutJson::Mod::AltGr));
  }
  filling_ = false;
  refreshPreview();
}

QJsonObject LayoutEditorDialog::current() const {
  QMap<QString, QString> map;
  for (int r = 0; r < LayoutJson::keys().size(); ++r) {
    const LayoutJson::PhysKey &k = LayoutJson::keys().at(r);
    map.insert(LayoutJson::jsonKey(k.normal, LayoutJson::Mod::Normal), table_->item(r, 1)->text().trimmed());
    map.insert(LayoutJson::jsonKey(k.shifted, LayoutJson::Mod::Normal), table_->item(r, 2)->text().trimmed());
    map.insert(LayoutJson::jsonKey(k.normal, LayoutJson::Mod::AltGr), table_->item(r, 3)->text().trimmed());
    map.insert(LayoutJson::jsonKey(k.shifted, LayoutJson::Mod::AltGr), table_->item(r, 4)->text().trimmed());
  }
  LayoutJson::Meta meta;
  meta.name = name_->text().trimmed();
  meta.developer = dev_->text().trimmed();
  meta.comment = QStringLiteral("Made with the MatraKi layout editor");
  return LayoutJson::build(meta, map);
}

void LayoutEditorDialog::refreshPreview() {
  QJsonObject o = current();
  preview_->setLayout(o);
  QString err;
  QJsonObject check = o;
  if (name_->text().trimmed().isEmpty()) {
    /* the name is asked for on save; do not nag while typing */
    QJsonObject info = check.value(QStringLiteral("info")).toObject();
    QJsonObject lay = info.value(QStringLiteral("layout")).toObject();
    lay.insert(QStringLiteral("name"), QStringLiteral("x"));
    info.insert(QStringLiteral("layout"), lay);
    check.insert(QStringLiteral("info"), info);
  }
  status_->setText(LayoutJson::validate(check, &err) ? QString() : err);
}

bool LayoutEditorDialog::saveLayout() {
  const QJsonObject o = current();
  QString err;
  if (!LayoutJson::validate(o, &err)) {
    status_->setText(err);
    return false;
  }
  const QString name = name_->text().trimmed();
  const QString dir = UserFolders().getUserLayoutPath();
  QDir().mkpath(dir);
  const QString path = QDir(dir).filePath(LayoutJson::fileNameFor(name));
  if (QFile::exists(path) &&
      QMessageBox::question(this, QStringLiteral("MatraKi"), QStringLiteral("«%1» নামে লেআউট আছে — বদলে দেবেন?").arg(name)) !=
          QMessageBox::Yes)
    return false;
  QSaveFile f(path);
  if (!f.open(QIODevice::WriteOnly)) {
    status_->setText(QStringLiteral("সংরক্ষণ করা যায়নি: %1").arg(path));
    return false;
  }
  f.write(QJsonDocument(o).toJson(QJsonDocument::Indented));
  if (!f.commit()) {
    status_->setText(QStringLiteral("সংরক্ষণ করা যায়নি: %1").arg(path));
    return false;
  }
  emit layoutSaved(name);
  Toast::show(QStringLiteral("✓ লেআউট সংরক্ষিত: %1").arg(name));
  return true;
}
