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
#include <QSettings>
#include <QVariant>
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

namespace {
/* 1.5.0: windows open compact. A dialog never starts larger than this
   share of the screen's work area; its content scrolls instead (v1.4
   stretched oversized dialogs to the whole screen). */
constexpr int kMaxWidthPercent = 78;
constexpr int kMaxHeightPercent = 82;

QString sizeKey(const QWidget *w) {
  QString name = w->objectName();
  if (name.isEmpty() || name.startsWith(QLatin1String("qt_"))) name = QString::fromLatin1(w->metaObject()->className());
  return QStringLiteral("windowSize/") + name;
}

bool resizable(const QWidget *w) {
  return w->minimumWidth() != w->maximumWidth() || w->minimumHeight() != w->maximumHeight();
}
} // namespace

void ScreenFit::fit(QWidget *w) {
  if (!w) return;
  QScreen *scr = screenFor(w);
  if (!scr) return;
  const QRect full = scr->availableGeometry();
  const QRect avail = full.adjusted(kMargin, kMargin, -kMargin, -kMargin);
  if (avail.width() <= 0 || avail.height() <= 0) return;
  const QSize cap(qMax(320, full.width() * kMaxWidthPercent / 100), qMax(240, full.height() * kMaxHeightPercent / 100));

  const bool fixedW = w->minimumWidth() == w->maximumWidth();
  const bool fixedH = w->minimumHeight() == w->maximumHeight();

  /* First show: the size the user left it at last time (resizable
     windows only), else the designed size; both bounded by the cap. */
  QSize size = w->size();
  const bool first = !w->property("_mkSized").toBool();
  if (first) {
    w->setProperty("_mkSized", true);
    if (resizable(w)) {
      const QSize saved = QSettings(QStringLiteral("MatraKi"), QStringLiteral("Keyboard")).value(sizeKey(w)).toSize();
      if (saved.isValid() && saved.width() >= 200 && saved.height() >= 150) size = saved;
    }
    if (!fixedW && w->minimumWidth() > cap.width()) w->setMinimumWidth(cap.width());
    if (!fixedH && w->minimumHeight() > cap.height()) w->setMinimumHeight(cap.height());
    if (!fixedW) size.setWidth(qMin(size.width(), cap.width()));
    if (!fixedH) size.setHeight(qMin(size.height(), cap.height()));
  }

  if (!fixedW && w->minimumWidth() > avail.width()) w->setMinimumWidth(avail.width());
  if (!fixedH && w->minimumHeight() > avail.height()) w->setMinimumHeight(avail.height());
  if (!fixedW) size.setWidth(qMin(size.width(), avail.width()));
  if (!fixedH) size.setHeight(qMin(size.height(), avail.height()));
  if (size != w->size()) w->resize(size);

  QRect g(w->pos(), w->size());
  if (first && !w->property("_mkKeepPos").toBool()) {
    /* Centre new windows on their screen (dialogs without a parent opened
       at the top-left, half off screen after the resize). */
    g.moveCenter(full.center());
  }
  if (g.right() > avail.right()) g.moveRight(avail.right());
  if (g.bottom() > avail.bottom()) g.moveBottom(avail.bottom());
  if (g.left() < avail.left()) g.moveLeft(avail.left());
  if (g.top() < avail.top()) g.moveTop(avail.top());
  if (g.topLeft() != w->pos()) w->move(g.topLeft());
}

void ScreenFit::rememberSize(QWidget *w) {
  if (!w || !resizable(w) || !w->property("_mkSized").toBool()) return;
  QSettings(QStringLiteral("MatraKi"), QStringLiteral("Keyboard")).setValue(sizeKey(w), w->size());
}

bool ScreenFit::eventFilter(QObject *watched, QEvent *event) {
  /* Cheapest test first: this filter sees every event of the application. */
  if (event->type() == QEvent::Show && watched->isWidgetType()) {
    QWidget *w = static_cast<QWidget *>(watched);
    if (w->isWindow() && qobject_cast<QDialog *>(w)) {
      fit(w);
    }
  } else if (event->type() == QEvent::Hide && watched->isWidgetType()) {
    QWidget *w = static_cast<QWidget *>(watched);
    if (w->isWindow() && qobject_cast<QDialog *>(w)) rememberSize(w);
  }
  return QObject::eventFilter(watched, event);
}
