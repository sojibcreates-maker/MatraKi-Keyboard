/*
 *  MatraKi Keyboard — keep every window on screen at any display scaling
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef SCREENFIT_H
#define SCREENFIT_H

#include <QObject>

class QWidget;

/**
 * Application wide filter. Right before a dialog is shown it clamps the
 * dialog's minimum size and size to the available area of its screen and
 * pulls it back inside that area. This keeps the fixed-design Onyx dialogs
 * usable on small laptop screens and at 125 % – 200 % Windows scaling, where
 * the logical screen can be as small as ~960×540.
 */
class ScreenFit : public QObject {
public:
  explicit ScreenFit(QObject *parent = nullptr) : QObject(parent) {}

  static void install();
  static void fit(QWidget *window);
  /* Saves a resizable window's size for its next opening (1.5.0). */
  static void rememberSize(QWidget *window);

protected:
  bool eventFilter(QObject *watched, QEvent *event) override;
};

#endif // SCREENFIT_H
