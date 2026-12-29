/*
 *  MatraKi Keyboard — "আমার শব্দ" (learned words) and "স্নিপেট" (text
 *  expander) windows, 1.4.0
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef PERSONALDIALOGS_H
#define PERSONALDIALOGS_H

#include "FeatureUi.h"

class QLineEdit;
class QTableWidget;
class QLabel;
class QPlainTextEdit;
class MatraKiToggle;

class MyWordsDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit MyWordsDialog(QWidget *parent = nullptr);
  void reload();

protected:
  void showEvent(QShowEvent *e) override;

private:
  void fill();
  QLineEdit *search_ = nullptr;
  QTableWidget *table_ = nullptr;
  QLabel *count_ = nullptr;
  MatraKiToggle *learn_ = nullptr;
  bool filling_ = false;
};

class SnippetsDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit SnippetsDialog(QWidget *parent = nullptr);

  /* Path of the user's snippets.json (also exported to the engine as
     MATRAKI_SNIPPETS_FILE). */
  static QString filePath();
  static void exportPathToEngine();

protected:
  void showEvent(QShowEvent *e) override;

private:
  void load();
  bool save();
  void select(int row);
  void commitEditor();
  QTableWidget *table_ = nullptr;
  QLineEdit *key_ = nullptr;
  QPlainTextEdit *value_ = nullptr;
  QLabel *error_ = nullptr;
  int editing_ = -1;
};

#endif // PERSONALDIALOGS_H
