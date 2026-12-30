/*
 *  MatraKi Keyboard — Settings › টপবার (1.6.2)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Size presets, buttons (order, always / on hover / hidden), labels,
 *  mode and position, look and themes of the floating bar, with a live
 *  preview at the top. Every change is previewed on the real bar too;
 *  Cancel puts the old configuration back.
 */
#ifndef MATRAKI_TOPBAR_SETTINGS_H
#define MATRAKI_TOPBAR_SETTINGS_H

#include <QWidget>

#include "FeatureUi.h"
#include "TopBarConfig.h"
#include "TopBarView.h"

class QComboBox;
class QSlider;
class MatraKiToggle;
class QPushButton;
class QFrame;

/* Five cards with a mini bar each. */
class TopBarSizeCards : public QWidget {
  Q_OBJECT
public:
  explicit TopBarSizeCards(QWidget *parent = nullptr);
  void setConfig(const TopBarConfig::Config &c);
  QSize sizeHint() const override;
  QSize minimumSizeHint() const override { return QSize(5 * 74 + 40, 112); }
signals:
  void picked(const QString &id);

protected:
  void paintEvent(QPaintEvent *) override;
  void mouseMoveEvent(QMouseEvent *e) override;
  void mouseReleaseEvent(QMouseEvent *e) override;
  void leaveEvent(QEvent *) override;
  bool event(QEvent *e) override;

private:
  QRectF cell(int i) const;
  int at(const QPoint &p) const;
  TopBarConfig::Config cfg_;
  int hover_ = -1;
  QList<QPixmap> cache_;
  QString cacheKey_;
};

/* The buttons: drag a row to reorder, chips for always / hover / hidden. */
class TopBarButtonList : public QWidget {
  Q_OBJECT
public:
  explicit TopBarButtonList(QWidget *parent = nullptr);
  void setItems(const QList<TopBarConfig::Item> &items);
  const QList<TopBarConfig::Item> &items() const { return items_; }
  QSize sizeHint() const override;
  QSize minimumSizeHint() const override { return QSize(360, sizeHint().height()); }
signals:
  void changed();

protected:
  void paintEvent(QPaintEvent *) override;
  void mousePressEvent(QMouseEvent *e) override;
  void mouseMoveEvent(QMouseEvent *e) override;
  void mouseReleaseEvent(QMouseEvent *e) override;
  void leaveEvent(QEvent *) override;

private:
  static constexpr int kRow = 38;
  QRectF chipRect(int row, int chip) const;
  QList<TopBarConfig::Item> items_;
  int dragRow_ = -1;
  int dragOffset_ = 0;
  int dragY_ = 0;
  bool dragging_ = false;
  QPoint pressAt_;
  int hoverRow_ = -1, hoverChip_ = -1;
};

/* Theme tiles (classic, same as OSK, auto + the 17 OSK themes). */
class TopBarThemeTiles : public QWidget {
  Q_OBJECT
public:
  explicit TopBarThemeTiles(QWidget *parent = nullptr);
  void setConfig(const TopBarConfig::Config &c);
  bool hasHeightForWidth() const override { return true; }
  int heightForWidth(int w) const override;
  QSize sizeHint() const override { return QSize(640, heightForWidth(640)); }
signals:
  void picked(const QString &id);

protected:
  void paintEvent(QPaintEvent *) override;
  void mouseMoveEvent(QMouseEvent *e) override;
  void mouseReleaseEvent(QMouseEvent *e) override;
  void leaveEvent(QEvent *) override;

private:
  QStringList ids_;
  int cols(int w) const;
  QRectF tile(int i, int w) const;
  int at(const QPoint &p) const;
  TopBarConfig::Config cfg_;
  int hover_ = -1;
  QHash<QString, QPixmap> cache_;
  QString cacheKey_;
};

class TopBarSettingsDialog : public FeatureDialog {
  Q_OBJECT
public:
  explicit TopBarSettingsDialog(const TopBarConfig::Config &current, QWidget *parent = nullptr);
  void setDpiPercent(int pct) { dpi_ = pct; }
  TopBarConfig::Config config() const { return cfg_; }
  /* Developer previews: scroll to a section. */
  void previewScrollTo(const QString &section);

signals:
  void previewChanged(const TopBarConfig::Config &c);
  void saved(const TopBarConfig::Config &c);
  void cancelled(const TopBarConfig::Config &original);

protected:
  void reject() override;
  bool eventFilter(QObject *o, QEvent *e) override;

private:
  void fill();
  void changed();
  void updatePreview();
  QWidget *row(const QString &label, const QString &sub, QWidget *control);
  QLabel *section(const QString &text);
  QWidget *slider(QSlider **s, int min, int max, int step, const QString &suffix, QLabel **valueLabel);

  TopBarConfig::Config cfg_, original_;
  int dpi_ = 100;
  bool filling_ = false;
  bool done_ = false;
  bool inPreview_ = false;
  QFrame *stage_ = nullptr;
  BarView *pvClosed_ = nullptr;
  BarView *pvOpen_ = nullptr;
  QLabel *pvClosedLbl_ = nullptr;
  QLabel *pvOpenLbl_ = nullptr;
  TopBarSizeCards *sizes_ = nullptr;
  MatraKiToggle *perDpi_ = nullptr;
  TopBarButtonList *buttons_ = nullptr;
  QPushButton *iconOnly_ = nullptr;
  QPushButton *iconText_ = nullptr;
  QComboBox *mode_ = nullptr;
  QComboBox *dock_ = nullptr;
  QComboBox *indicator_ = nullptr;
  MatraKiToggle *layoutName_ = nullptr;
  MatraKiToggle *lock_ = nullptr;
  MatraKiToggle *onTop_ = nullptr;
  QSlider *opacity_ = nullptr, *radius_ = nullptr, *spacing_ = nullptr, *openDelay_ = nullptr, *closeDelay_ = nullptr;
  QLabel *opacityV_ = nullptr, *radiusV_ = nullptr, *spacingV_ = nullptr, *openDelayV_ = nullptr, *closeDelayV_ = nullptr;
  TopBarThemeTiles *themes_ = nullptr;
  QPushButton *accent_ = nullptr;
  QPushButton *accentClear_ = nullptr;
  QHash<QString, QWidget *> sections_;
  class QScrollArea *scroll_ = nullptr;
};

#endif  // MATRAKI_TOPBAR_SETTINGS_H
