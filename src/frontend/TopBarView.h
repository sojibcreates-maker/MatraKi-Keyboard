/*
 *  MatraKi Keyboard — the painted floating top bar (1.6.2)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  BarModel lays out and paints the whole bar (no child widgets), so the
 *  real bar, the live preview in Settings › টপবার and the mini previews
 *  of the size cards / theme tiles are the same drawing. The background
 *  (gradient + theme art) is cached per size, theme and scale; icons are
 *  cached per glyph, colour and size.
 */
#ifndef MATRAKI_TOPBAR_VIEW_H
#define MATRAKI_TOPBAR_VIEW_H

#include <QHash>
#include <QPixmap>
#include <QRectF>
#include <QWidget>

#include "TopBarConfig.h"

class QPainter;

struct BarState {
  bool bangla = true;
  bool paused = false;
  bool voiceActive = false;
  bool pulse = false;
  bool brandText = false;
  bool modeAvailable = true;   // the language pill exists (Windows, previews)
  QString layoutName = QStringLiteral("Avro Phonetic");
  QString shortcut = QStringLiteral("Ctrl+Space");
};

class BarModel {
public:
  struct Slot {
    QString id;
    QRectF full;     // where the item is drawn at full size
    QRectF visible;  // the part shown now (hover items while opening)
  };

  void setConfig(const TopBarConfig::Config &c) { cfg_ = c; dirty_ = true; }
  const TopBarConfig::Config &config() const { return cfg_; }
  void setState(const BarState &s) { st_ = s; dirty_ = true; }
  const BarState &state() const { return st_; }
  void setDark(bool dark) { dark_ = dark; dirty_ = true; }
  /* @scale: logical px per design px (1 / display scale, see TopBar);
     @dpr: device pixels per logical px. */
  void setScale(qreal scale, qreal dpr) { k_ = scale; dpr_ = dpr; dirty_ = true; }
  qreal dpr() const { return dpr_; }
  void setExpand(qreal e) { expand_ = e; dirty_ = true; }
  qreal expand() const { return expand_; }
  void setHover(const QString &id) { hover_ = id; }
  void setPressed(const QString &id) { pressed_ = id; }
  void setOskTheme(const QString &id) { oskTheme_ = id; dirty_ = true; }

  /* Size of the bar right now (expand applied) and fully open. */
  QSize size();
  QSize fullSize();
  const QList<Slot> &layoutSlots();
  QRect itemRect(const QString &id);
  QString itemAt(const QPointF &p);
  QString tooltipFor(const QString &id) const;
  bool hasHoverItems() const;

  void paint(QPainter &g);
  /* A standalone picture (previews, cards, menu chips). */
  QPixmap render();

  /* Unit (logical px per design px) for the chosen size preset. */
  qreal unit() const;

private:
  struct Colors {
    QColor bgTop, bgBottom, border, wash, fg, text, muted, hover, pressed, closeHover;
    QColor accent, onAccent, chip, chipText, chipBorder, pillOff, pillOffText, danger;
    QColor brand, brandDot;
  };
  void relayout();
  Colors colors() const;
  qreal itemWidth(const QString &id, bool vertical) const;
  QString modeText(bool vertical) const;
  QPixmap icon(int glyph, const QColor &c, qreal px);
  const QPixmap &background(const QSize &full, qreal radius, const Colors &c);
  void paintItem(QPainter &g, const Slot &s, const Colors &c);

  TopBarConfig::Config cfg_;
  BarState st_;
  bool dark_ = false;
  qreal k_ = 1.0, dpr_ = 1.0, expand_ = 0.0;
  QString hover_, pressed_, oskTheme_ = QStringLiteral("auto");
  bool dirty_ = true;
  QList<Slot> slots_;
  QSizeF size_, full_;
  QHash<QString, QPixmap> icons_;
  QPixmap bg_;
  QString bgKey_;
};

class BarView : public QWidget {
  Q_OBJECT
public:
  explicit BarView(QWidget *parent = nullptr);
  BarModel &model() { return model_; }
  /* Re-read the model's size and repaint. */
  void refresh();
  /* Previews do not react to the mouse. */
  void setInteractive(bool on) { interactive_ = on; setMouseTracking(on); }
  QRect itemRect(const QString &id) { return model_.itemRect(id); }
  QString itemAt(const QPoint &p) { return model_.itemAt(p); }

signals:
  void clicked(const QString &id);

protected:
  void paintEvent(QPaintEvent *e) override;
  void mouseMoveEvent(QMouseEvent *e) override;
  void mousePressEvent(QMouseEvent *e) override;
  void mouseReleaseEvent(QMouseEvent *e) override;
  void leaveEvent(QEvent *e) override;
  bool event(QEvent *e) override;

private:
  BarModel model_;
  bool interactive_ = true;
  QString pressed_;
};

#endif  // MATRAKI_TOPBAR_VIEW_H
