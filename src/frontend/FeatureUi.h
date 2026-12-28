/*
 *  MatraKi Keyboard — shared look of the 1.4.0 tools (light Fluent card,
 *  dark kept), floating panels, toast and shortcut recorder.
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Typography rule: Latin in Segoe UI, every Bengali glyph in the bundled
 *  Tiro Bangla, Regular weight only (no font-weight anywhere).
 */

#ifndef FEATUREUI_H
#define FEATUREUI_H

#include <QDialog>
#include <QFrame>
#include <QLineEdit>
#include <QPointer>
#include <QString>
#include <QWidget>
#include <functional>

class QLabel;
class QTimer;
class QVBoxLayout;
class QHBoxLayout;
class QPushButton;

namespace FeatureUi {

/* Style sheet for every new panel / dialog (objectName "fuRoot" card). */
QString styleSheet();

/* Convert ASCII digits to Bangla digits (১২৩). */
QString banglaDigits(const QString &s);

/* Screen point where a popup should appear for the app the user is in:
   below the caret when Windows reports one, else the bottom centre of the
   screen with the mouse. */
QPoint anchorFor(const QSize &popupSize);

}  // namespace FeatureUi

/**
 * A floating tool window (clipboard history, symbols): frameless, light
 * card, closes on Esc or when it loses focus, and hands the chosen text
 * back to the application the user was typing in.
 */
class FloatingPanel : public QWidget {
  Q_OBJECT
public:
  explicit FloatingPanel(const QString &title, QWidget *parent = nullptr);

  /* Show near the caret of the current app (which is remembered). */
  void popup();
  /* Close and type / paste @text into the remembered app. */
  void finishWith(const QString &text, bool viaPaste);

  QVBoxLayout *body() const { return body_; }
  QLabel *titleLabel() const { return title_; }
  QHBoxLayout *headerExtras() const { return headerExtras_; }
  quintptr targetWindow() const { return target_; }

public slots:
  void applyTheme();

signals:
  void closed();

protected:
  bool event(QEvent *e) override;
  void keyPressEvent(QKeyEvent *e) override;
  void hideEvent(QHideEvent *e) override;
  virtual void aboutToPopup() {}

private:
  QFrame *card_ = nullptr;
  QLabel *title_ = nullptr;
  QPushButton *close_ = nullptr;
  QVBoxLayout *body_ = nullptr;
  QHBoxLayout *headerExtras_ = nullptr;
  quintptr target_ = 0;
};

/** Small non-activating message near the caret ("✓ রূপান্তর হয়েছে"). */
class Toast : public QWidget {
  Q_OBJECT
public:
  static void show(const QString &text, bool error = false, int ms = 2200);

private:
  explicit Toast();
  void showText(const QString &text, bool error, int ms);
  QLabel *label_ = nullptr;
  QTimer *timer_ = nullptr;
};

/**
 * Records one global shortcut: press the keys, Backspace / Delete clears
 * (turns the tool's shortcut off).
 */
class HotkeyEdit : public QLineEdit {
  Q_OBJECT
public:
  explicit HotkeyEdit(QWidget *parent = nullptr);
  QString hotkey() const { return hotkey_; }
  void setHotkey(const QString &hk);

signals:
  void hotkeyChanged(const QString &hk);

protected:
  void keyPressEvent(QKeyEvent *e) override;
  void focusInEvent(QFocusEvent *e) override;
  void focusOutEvent(QFocusEvent *e) override;

private:
  QString hotkey_;
};

/** Base for the new dialogs: frameless light card with a header. */
class FeatureDialog : public QDialog {
  Q_OBJECT
public:
  FeatureDialog(const QString &title, const QString &subtitle, QWidget *parent = nullptr);
  QVBoxLayout *body() const { return body_; }
  QHBoxLayout *footer() const { return footer_; }

public slots:
  void applyTheme();

private:
  QFrame *card_ = nullptr;
  QLabel *logo_ = nullptr;
  QPushButton *close_ = nullptr;
  QVBoxLayout *body_ = nullptr;
  QHBoxLayout *footer_ = nullptr;
};

#endif // FEATUREUI_H
