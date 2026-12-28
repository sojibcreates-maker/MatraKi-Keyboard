/*
 *  MatraKi Keyboard — emoji & Bangla symbols picker (1.4.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef SYMBOLPICKER_H
#define SYMBOLPICKER_H

#include <QList>
#include <QString>
#include <QStringList>

#include "FeatureUi.h"

class QLineEdit;
class QGridLayout;
class QLabel;
class QPushButton;
class QScrollArea;
class QButtonGroup;

struct SymbolEntry {
  QString insert;    // text typed into the app
  QString display;   // shown on the cell (◌ for combining signs)
  QString keywords;  // Bangla + English search words
  int category;      // 0 symbols, 1 numbers, 2 emoji
};

class SymbolPicker : public FloatingPanel {
  Q_OBJECT
public:
  explicit SymbolPicker(QWidget *parent = nullptr);
  static const QList<SymbolEntry> &entries();
  /* Preview helper: select a category / search text. */
  void setCategory(int c);
  void setSearch(const QString &s);

protected:
  void aboutToPopup() override;
  bool eventFilter(QObject *o, QEvent *e) override;

private:
  void rebuild();
  void choose(const QString &text);
  QLineEdit *search_ = nullptr;
  QScrollArea *scroll_ = nullptr;
  QWidget *gridHost_ = nullptr;
  QGridLayout *grid_ = nullptr;
  QLabel *empty_ = nullptr;
  QLabel *status_ = nullptr;
  QList<QPushButton *> chips_;
  QList<QPushButton *> cells_;
  int category_ = -1;  // -1 = recent + all
};

#endif // SYMBOLPICKER_H
