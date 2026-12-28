/*
 *  MatraKi Keyboard — first-run guide, shortcuts sheet and the voice
 *  typing consent prompt (1.4.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef HELPDIALOGS_H
#define HELPDIALOGS_H

#include "FeatureUi.h"

class QLineEdit;
class QTableWidget;

/* One row of the shortcuts sheet. */
struct ShortcutRow {
  QString keys;
  QString what;      // Bangla
  QString english;   // English (search)
  QString group;
};

QList<ShortcutRow> allShortcuts();

class WelcomeDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit WelcomeDialog(QWidget *parent = nullptr);

signals:
  void showShortcutsRequested();
  void openSettingsRequested();
};

class ShortcutsDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit ShortcutsDialog(QWidget *parent = nullptr);
  void setSearch(const QString &s);

protected:
  void showEvent(QShowEvent *e) override;

private:
  void fill();
  QLineEdit *search_ = nullptr;
  QTableWidget *table_ = nullptr;
};

/* Asked once before the first voice typing session (Store policy 10.5:
   audio goes to Google's speech service). Returns true when allowed. */
bool ensureVoiceConsent(QWidget *parent);
FeatureDialog *createVoiceConsentDialog(QWidget *parent);

#endif // HELPDIALOGS_H
