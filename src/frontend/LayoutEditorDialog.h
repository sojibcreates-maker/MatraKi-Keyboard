/*
 *  MatraKi Keyboard — layout / encoder editor (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Create or edit a fixed keyboard layout: each key's Bangla output
 *  without and with Shift and AltGr, a live keyboard preview, and save as
 *  a layout JSON in the user's layouts folder (the toolbar's layout list
 *  picks it up at once).
 */

#ifndef MATRAKI_LAYOUT_EDITOR_DIALOG_H
#define MATRAKI_LAYOUT_EDITOR_DIALOG_H

#include <QJsonObject>

#include "FeatureUi.h"

class QComboBox;
class QTableWidget;
class KeyboardView;

class LayoutEditorDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit LayoutEditorDialog(QWidget *parent = nullptr);
  /* Start from an existing layout file (bundled or the user's). */
  void loadFrom(const QString &path);

signals:
  void layoutSaved(const QString &name);

private:
  void fillTable(const QJsonObject &root);
  QJsonObject current() const;
  void refreshPreview();
  bool saveLayout();

  QLineEdit *name_ = nullptr;
  QLineEdit *dev_ = nullptr;
  QComboBox *base_ = nullptr;
  QComboBox *previewMode_ = nullptr;
  QTableWidget *table_ = nullptr;
  KeyboardView *preview_ = nullptr;
  QLabel *status_ = nullptr;
  bool filling_ = false;
};

#endif  // MATRAKI_LAYOUT_EDITOR_DIALOG_H
