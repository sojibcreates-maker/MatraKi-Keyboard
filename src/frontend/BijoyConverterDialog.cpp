/*
 *  MatraKi Keyboard — Bijoy <-> Unicode Converter Dialog (Onyx Design System)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "BijoyConverterDialog.h"
#include "BijoyConverter.h"
#include "MatraKiIcons.h"
#include "MatraKiLogo.h"
#include "MatraKiWindowChrome.h"
#include "ThemeManager.h"

#include <QApplication>
#include <QClipboard>
#include <QHBoxLayout>
#include <QLabel>
#include <QPlainTextEdit>
#include <QPushButton>
#include <QVBoxLayout>

BijoyConverterDialog::BijoyConverterDialog(QWidget *parent) : QDialog(parent) {
  setWindowFlags(Qt::Dialog | Qt::FramelessWindowHint);
  setAttribute(Qt::WA_TranslucentBackground);
  setWindowTitle(QStringLiteral("MatraKi · বিজয় ↔ ইউনিকোড কনভার্টার"));
  resize(680, 560);
  new MatraKiWindowDrag(this);

  auto *outer = new QVBoxLayout(this);
  outer->setContentsMargins(10, 10, 10, 10);

  card_ = new QWidget(this);
  card_->setObjectName(QStringLiteral("onyxCard"));
  outer->addWidget(card_);

  auto *root = new QVBoxLayout(card_);
  root->setContentsMargins(22, 18, 22, 18);
  root->setSpacing(12);

  /* Header */
  auto *header = new QHBoxLayout();
  header->setSpacing(12);
  logo_ = new MatraKiLogo(card_);
  logo_->setFixedSize(36, 36);
  header->addWidget(logo_);

  auto *titleCol = new QVBoxLayout();
  titleCol->setSpacing(2);
  lblTitle_ = new QLabel(QStringLiteral("বিজয় ↔ ইউনিকোড কনভার্টার"), card_);
  lblSub_ = new QLabel(QStringLiteral("SutonnyMJ (ANSI) ও Unicode বাংলা রূপান্তর"), card_);
  titleCol->addWidget(lblTitle_);
  titleCol->addWidget(lblSub_);
  header->addLayout(titleCol, 1);

  btnClose_ = new QPushButton(card_);
  btnClose_->setObjectName(QStringLiteral("btnClose"));
  btnClose_->setFixedSize(30, 30);
  btnClose_->setCursor(Qt::PointingHandCursor);
  connect(btnClose_, &QPushButton::clicked, this, &QDialog::close);
  header->addWidget(btnClose_);
  root->addLayout(header);

  /* Input */
  lblInput_ = new QLabel(QStringLiteral("ইনপুট টেক্সট (বিজয় / ইউনিকোড):"), card_);
  root->addWidget(lblInput_);

  editInput_ = new QPlainTextEdit(card_);
  editInput_->setPlaceholderText(QStringLiteral("এখানে বিজয় (যেমন: Avgvi †mvbvi evsjv) অথবা ইউনিকোড বাংলা পেস্ট করুন..."));
  root->addWidget(editInput_, 1);

  /* Action Bar */
  auto *actions = new QHBoxLayout();
  actions->setSpacing(8);
  btnB2U_ = new QPushButton(QStringLiteral("বিজয় → ইউনিকোড"), card_);
  btnB2U_->setObjectName(QStringLiteral("btnPrimary"));
  btnB2U_->setCursor(Qt::PointingHandCursor);

  btnU2B_ = new QPushButton(QStringLiteral("ইউনিকোড → বিজয়"), card_);
  btnU2B_->setCursor(Qt::PointingHandCursor);

  btnPaste_ = new QPushButton(QStringLiteral("পেস্ট ও রূপান্তর"), card_);
  btnPaste_->setCursor(Qt::PointingHandCursor);

  btnSwap_ = new QPushButton(QStringLiteral("অদলবদল"), card_);
  btnSwap_->setCursor(Qt::PointingHandCursor);

  actions->addWidget(btnB2U_);
  actions->addWidget(btnU2B_);
  actions->addStretch();
  actions->addWidget(btnPaste_);
  actions->addWidget(btnSwap_);
  root->addLayout(actions);

  /* Output */
  lblOutput_ = new QLabel(QStringLiteral("রূপান্তরিত ফলাফল:"), card_);
  root->addWidget(lblOutput_);

  editOutput_ = new QPlainTextEdit(card_);
  editOutput_->setReadOnly(true);
  editOutput_->setPlaceholderText(QStringLiteral("রূপান্তরিত বাংলা টেক্সট এখানে দেখাবে..."));
  root->addWidget(editOutput_, 1);

  /* Footer */
  auto *footer = new QHBoxLayout();
  footer->setSpacing(8);
  lblStatus_ = new QLabel(QStringLiteral("প্রস্তুত"), card_);
  btnClear_ = new QPushButton(QStringLiteral("মুছুন"), card_);
  btnClear_->setCursor(Qt::PointingHandCursor);
  btnCopy_ = new QPushButton(QStringLiteral("কপি করুন"), card_);
  btnCopy_->setObjectName(QStringLiteral("btnPrimary"));
  btnCopy_->setCursor(Qt::PointingHandCursor);

  footer->addWidget(lblStatus_, 1);
  footer->addWidget(btnClear_);
  footer->addWidget(btnCopy_);
  root->addLayout(footer);

  connect(btnB2U_, &QPushButton::clicked, this, &BijoyConverterDialog::convertBijoyToUnicode);
  connect(btnU2B_, &QPushButton::clicked, this, &BijoyConverterDialog::convertUnicodeToBijoy);
  connect(btnPaste_, &QPushButton::clicked, this, &BijoyConverterDialog::pasteAndConvert);
  connect(btnCopy_, &QPushButton::clicked, this, &BijoyConverterDialog::copyOutput);
  connect(btnSwap_, &QPushButton::clicked, this, &BijoyConverterDialog::swapTexts);
  connect(btnClear_, &QPushButton::clicked, this, &BijoyConverterDialog::clearAll);

  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, &BijoyConverterDialog::applyTheme);
  applyTheme();
}

void BijoyConverterDialog::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  setStyleSheet(QStringLiteral(
      "#onyxCard { background:%1; border:1px solid %2; border-radius:16px; }"
      "QLabel { color:%3; font-size:13px; }"
      "QPlainTextEdit { background:%4; color:%3; border:1px solid %2; border-radius:10px; padding:10px; font-size:14px; }"
      "QPlainTextEdit:focus { border:1px solid %5; }"
      "QPushButton { background:%6; color:%3; border:1px solid %2; border-radius:999px; padding:7px 16px; font-weight:600; font-size:12.5px; }"
      "QPushButton:hover { border-color:%5; }"
      "QPushButton#btnPrimary { background:%7; color:%8; border:1px solid %7; }"
      "QPushButton#btnPrimary:hover { background:%9; }"
      "QPushButton#btnClose { background:transparent; border:1px solid transparent; border-radius:15px; padding:0; }"
      "QPushButton#btnClose:hover { background:%6; border-color:%2; }")
      .arg(p.surface, p.border, p.text, p.bg, p.accent, p.surfaceAlt, p.brand, p.onBrand, p.brandHover));

  lblTitle_->setStyleSheet(QStringLiteral("color:%1; font-size:16px; font-weight:700;").arg(p.text));
  lblSub_->setStyleSheet(QStringLiteral("color:%1; font-size:12px;").arg(p.textMuted));
  lblStatus_->setStyleSheet(QStringLiteral("color:%1; font-size:12px;").arg(p.accent));
  btnClose_->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, p.icon, 16)));
}

void BijoyConverterDialog::convertBijoyToUnicode() {
  const QString in = editInput_->toPlainText();
  if (in.trimmed().isEmpty()) {
    lblStatus_->setText(QStringLiteral("প্রথমে ইনপুট টেক্সট লিখুন বা পেস্ট করুন।"));
    return;
  }
  const QString out = matraki::bijoyToUnicode(in);
  editOutput_->setPlainText(out);
  lblStatus_->setText(QStringLiteral("✓ বিজয় → ইউনিকোড রূপান্তর সম্পন্ন (%1 অক্ষর)").arg(out.size()));
}

void BijoyConverterDialog::convertUnicodeToBijoy() {
  const QString in = editInput_->toPlainText();
  if (in.trimmed().isEmpty()) {
    lblStatus_->setText(QStringLiteral("প্রথমে ইউনিকোড বাংলা টেক্সট লিখুন বা পেস্ট করুন।"));
    return;
  }
  const QString out = matraki::unicodeToBijoy(in);
  editOutput_->setPlainText(out);
  lblStatus_->setText(QStringLiteral("✓ ইউনিকোড → বিজয় রূপান্তর সম্পন্ন (%1 অক্ষর)").arg(out.size()));
}

void BijoyConverterDialog::pasteAndConvert() {
  const QClipboard *cb = QApplication::clipboard();
  const QString clip = cb ? cb->text() : QString();
  if (clip.isEmpty()) {
    lblStatus_->setText(QStringLiteral("ক্লিপবোর্ড খালি আছে।"));
    return;
  }
  editInput_->setPlainText(clip);
  bool hasBengaliUnicode = false;
  for (QChar ch : clip) {
    if (ch.unicode() >= 0x0980 && ch.unicode() <= 0x09FF) {
      hasBengaliUnicode = true;
      break;
    }
  }
  if (hasBengaliUnicode) {
    convertUnicodeToBijoy();
  } else {
    convertBijoyToUnicode();
  }
}

void BijoyConverterDialog::copyOutput() {
  const QString out = editOutput_->toPlainText();
  if (out.isEmpty()) {
    lblStatus_->setText(QStringLiteral("কপি করার মতো কোনো আউটপুট নেই।"));
    return;
  }
  if (QClipboard *cb = QApplication::clipboard()) {
    cb->setText(out);
    lblStatus_->setText(QStringLiteral("✓ ফলাফল ক্লিপবোর্ডে কপি করা হয়েছে!"));
  }
}

void BijoyConverterDialog::swapTexts() {
  const QString a = editInput_->toPlainText();
  const QString b = editOutput_->toPlainText();
  editInput_->setPlainText(b);
  editOutput_->setPlainText(a);
  lblStatus_->setText(QStringLiteral("ইনপুট ও আউটপুট অদলবদল করা হয়েছে।"));
}

void BijoyConverterDialog::clearAll() {
  editInput_->clear();
  editOutput_->clear();
  lblStatus_->setText(QStringLiteral("পরিষ্কার করা হয়েছে।"));
}
