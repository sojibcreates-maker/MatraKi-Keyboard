/*
 *  MatraKi Keyboard — Bijoy <-> Unicode Converter Dialog (Onyx Design System)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef BIJOYCONVERTERDIALOG_H
#define BIJOYCONVERTERDIALOG_H

#include <QDialog>

class QLabel;
class QPlainTextEdit;
class QPushButton;
class MatraKiLogo;

class BijoyConverterDialog : public QDialog {
  Q_OBJECT
public:
  explicit BijoyConverterDialog(QWidget *parent = nullptr);

private slots:
  void applyTheme();
  void convertBijoyToUnicode();
  void convertUnicodeToBijoy();
  void pasteAndConvert();
  void copyOutput();
  void swapTexts();
  void clearAll();

private:
  QWidget *card_ = nullptr;
  MatraKiLogo *logo_ = nullptr;
  QLabel *lblTitle_ = nullptr;
  QLabel *lblSub_ = nullptr;
  QPushButton *btnClose_ = nullptr;

  QLabel *lblInput_ = nullptr;
  QPlainTextEdit *editInput_ = nullptr;
  QLabel *lblOutput_ = nullptr;
  QPlainTextEdit *editOutput_ = nullptr;
  QLabel *lblStatus_ = nullptr;

  QPushButton *btnB2U_ = nullptr;
  QPushButton *btnU2B_ = nullptr;
  QPushButton *btnPaste_ = nullptr;
  QPushButton *btnCopy_ = nullptr;
  QPushButton *btnSwap_ = nullptr;
  QPushButton *btnClear_ = nullptr;
};

#endif // BIJOYCONVERTERDIALOG_H
