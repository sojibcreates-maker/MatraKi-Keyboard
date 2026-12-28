/*
 *  MatraKi Keyboard — keep every window on screen at any display scaling
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "ScreenFit.h"

#include <QApplication>
#include <QCursor>
#include <QDialog>
#include <QEvent>
#include <QGuiApplication>
#include <QScreen>
#include <QWidget>

namespace {
constexpr int kMargin = 8;

QScreen *screenFor(const QWidget *w) {
  QScreen *s = QGuiApplication::screenAt(w->geometry().center());
  if (!s && w->parentWidget()) s = QGuiApplication::screenAt(w->parentWidget()->window()->geometry().center());
  if (!s) s = QGuiApplication::screenAt(QCursor::pos());
  if (!s) s = QGuiApplication::primaryScreen();
  return s;
}
} // namespace

void ScreenFit::install() {
  static ScreenFit *instance = nullptr;
  if (!instance && qApp) {
    instance = new ScreenFit(qApp);
    qApp->installEventFilter(instance);
  }
}

void ScreenFit::fit(QWidget *w) {
  if (!w) return;
  QScreen *scr = screenFor(w);
  if (!scr) return;
  const QRect avail = scr->availableGeometry().adjusted(kMargin, kMargin, -kMargin, -kMargin);
  if (avail.width() <= 0 || avail.height() <= 0) return;

  const bool fixedW = w->minimumWidth() == w->maximumWidth();
  const bool fixedH = w->minimumHeight() == w->maximumHeight();

  if (!fixedW && w->minimumWidth() > avail.width()) w->setMinimumWidth(avail.width());
  if (!fixedH && w->minimumHeight() > avail.height()) w->setMinimumHeight(avail.height());

  QSize size = w->size();
  if (!fixedW) size.setWidth(qMin(size.width(), avail.width()));
  if (!fixedH) size.setHeight(qMin(size.height(), avail.height()));
  if (size != w->size()) w->resize(size);

  QRect g(w->pos(), w->size());
  if (g.right() > avail.right()) g.moveRight(avail.right());
  if (g.bottom() > avail.bottom()) g.moveBottom(avail.bottom());
  if (g.left() < avail.left()) g.moveLeft(avail.left());
  if (g.top() < avail.top()) g.moveTop(avail.top());
  if (g.topLeft() != w->pos()) w->move(g.topLeft());
}

bool ScreenFit::eventFilter(QObject *watched, QEvent *event) {
  /* Cheapest test first: this filter sees every event of the application. */
  if (event->type() == QEvent::Show && watched->isWidgetType()) {
    QWidget *w = static_cast<QWidget *>(watched);
    if (w->isWindow() && qobject_cast<QDialog *>(w)) {
      fit(w);
    }
  }
  return QObject::eventFilter(watched, event);
}
