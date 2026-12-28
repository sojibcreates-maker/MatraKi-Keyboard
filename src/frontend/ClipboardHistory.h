/*
 *  MatraKi Keyboard — clipboard history (1.4.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Keeps the last 30 copied texts in memory only (pinned items are saved
 *  locally so they survive a restart). Content that its owner marks as
 *  private (password managers) is never recorded. Nothing leaves the PC.
 */

#ifndef CLIPBOARDHISTORY_H
#define CLIPBOARDHISTORY_H

#include <QDateTime>
#include <QList>
#include <QObject>
#include <QString>

#include "FeatureUi.h"

class QListWidget;
class QListWidgetItem;
class QLineEdit;
class QLabel;
class QPushButton;

struct ClipItem {
  QString text;
  bool pinned = false;
  QDateTime when;
};

class ClipboardHistory : public QObject {
  Q_OBJECT
public:
  static ClipboardHistory &instance();
  static constexpr int kMaxItems = 30;
  static constexpr int kMaxChars = 20000;

  void setEnabled(bool on);
  bool isEnabled() const { return enabled_; }

  /* Ignore clipboard changes for @ms (MatraKi's own paste helpers). */
  void suppress(int ms = 900);

  const QList<ClipItem> &items() const { return items_; }
  void togglePin(int index);
  void remove(int index);
  /* Clear everything that is not pinned. */
  void clearUnpinned();
  void clearAll();

  /* Record @text as the newest entry (tests / previews). */
  void add(const QString &text);

signals:
  void changed();

private:
  ClipboardHistory();
  void onClipboardChanged();
  void savePinned();
  QList<ClipItem> items_;
  bool enabled_ = true;
  qint64 suppressUntil_ = 0;
};

/** The Win+V-like popup (default Ctrl+Alt+V). */
class ClipboardPanel : public FloatingPanel {
  Q_OBJECT
public:
  explicit ClipboardPanel(QWidget *parent = nullptr);

protected:
  void aboutToPopup() override;
  bool eventFilter(QObject *o, QEvent *e) override;

private:
  void rebuild();
  int currentIndex() const;
  void pasteCurrent(int mode);  // 0 as is, 1 Bijoy→Unicode, 2 Banglish→Bangla
  void showMenu(const QPoint &globalPos);
  QLineEdit *search_ = nullptr;
  QListWidget *list_ = nullptr;
  QLabel *empty_ = nullptr;
  QLabel *hint_ = nullptr;
  QPushButton *pinBtn_ = nullptr;
  QPushButton *clearBtn_ = nullptr;
};

#endif // CLIPBOARDHISTORY_H
