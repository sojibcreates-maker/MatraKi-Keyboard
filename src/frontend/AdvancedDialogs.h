/*
 *  MatraKi Keyboard — 1.6.0 windows: speech map, online suggestions
 *  (Google / Gemini), appearance, recent sentences, backup.
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef MATRAKI_ADVANCED_DIALOGS_H
#define MATRAKI_ADVANCED_DIALOGS_H

#include "Appearance.h"
#include "FeatureUi.h"

class QTableWidget;
class QComboBox;
class QSpinBox;
class QSlider;
class QPlainTextEdit;
class MatraKiToggle;
class CandidatePopup;

class SpeechMapDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit SpeechMapDialog(QWidget *parent = nullptr);

protected:
  void showEvent(QShowEvent *e) override;

private:
  void load();
  bool save();
  QTableWidget *table_ = nullptr;
  QLabel *status_ = nullptr;
};

class OnlineSuggestDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit OnlineSuggestDialog(QWidget *parent = nullptr);

signals:
  void changed();

private:
  void save();
  MatraKiToggle *google_ = nullptr;
  MatraKiToggle *gemini_ = nullptr;
  QLineEdit *key_ = nullptr;
  QComboBox *model_ = nullptr;
  QLabel *testResult_ = nullptr;
};

class OskPicker;

class AppearanceDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit AppearanceDialog(QWidget *parent = nullptr);

signals:
  void changed();

private:
  void setStyleUi(const Appearance::Style &st);
  Appearance::Style styleFromUi() const;
  void preview();
  void pickColor(QPushButton *b);
  QComboBox *preset_ = nullptr;
  QPushButton *accent_ = nullptr;
  QPushButton *background_ = nullptr;
  QPushButton *text_ = nullptr;
  QSpinBox *font_ = nullptr;
  QSpinBox *radius_ = nullptr;
  QSlider *opacity_ = nullptr;
  QLabel *opacityLbl_ = nullptr;
  CandidatePopup *sample_ = nullptr;
  QWidget *barSample_ = nullptr;
  OskPicker *oskPicker_ = nullptr;
  QString originalOskTheme_;
  QString originalOskShape_;
  Appearance::Style original_;
  bool filling_ = false;
};

class RecentSentencesDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit RecentSentencesDialog(QWidget *parent = nullptr);

protected:
  void showEvent(QShowEvent *e) override;

private:
  void fill();
  QTableWidget *table_ = nullptr;
  QLineEdit *search_ = nullptr;
  QLabel *count_ = nullptr;
  MatraKiToggle *on_ = nullptr;
};

class BackupDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit BackupDialog(QWidget *parent = nullptr);

signals:
  /* Restored: settings and lists changed underneath the app. */
  void restored();

private:
  void doExport();
  void doImport();
  QLabel *status_ = nullptr;
};

#endif  // MATRAKI_ADVANCED_DIALOGS_H
