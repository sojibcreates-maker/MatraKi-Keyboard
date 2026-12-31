/*
 *  MatraKi Keyboard
 *  Brand Mark — Onyx Design System
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 */

#include "MatraKiLogo.h"

#include <QApplication>
#include <QFontMetricsF>
#include <QLinearGradient>
#include <QPainter>
#include <QPainterPath>
#include <QHash>
#include <QImage>
#include <QtMath>

MatraKiLogo::MatraKiLogo(QWidget *parent) : QWidget(parent) {
  setAttribute(Qt::WA_TransparentForMouseEvents, true);
  setSizePolicy(QSizePolicy::Fixed, QSizePolicy::Fixed);
  setMarkSize(m_size);
}

void MatraKiLogo::setMarkSize(int size) {
  m_size = qMax(12, size);
  const int extra = (m_ringWidth > 0) ? (m_ringWidth * 2 + 4) : 0;
  setFixedSize(m_size + extra, m_size + extra);
  update();
}

void MatraKiLogo::setBrandColor(const QColor &color) {
  if (m_brand == color) return;
  m_brand = color;
  update();
}

void MatraKiLogo::setDotColor(const QColor &color) {
  if (m_dot == color) return;
  m_dot = color;
  update();
}

void MatraKiLogo::setRingColor(const QColor &color) {
  if (m_ring == color) return;
  m_ring = color;
  update();
}

void MatraKiLogo::setRingWidth(int width) {
  m_ringWidth = qMax(0, width);
  const int extra = (m_ringWidth > 0) ? (m_ringWidth * 2 + 4) : 0;
  setFixedSize(m_size + extra, m_size + extra);
  update();
}

QSize MatraKiLogo::sizeHint() const {
  const int extra = (m_ringWidth > 0) ? (m_ringWidth * 2 + 4) : 0;
  return QSize(m_size + extra, m_size + extra);
}

QSize MatraKiLogo::minimumSizeHint() const {
  return sizeHint();
}

void MatraKiLogo::applyTo(QWidget *root, const QColor &brand, const QColor &dot) {
  if (!root) return;
  const QList<MatraKiLogo *> logos = root->findChildren<MatraKiLogo *>();
  for (MatraKiLogo *logo : logos) {
    logo->setBrandColor(brand);
    logo->setDotColor(dot);
  }
}

QPixmap MatraKiLogo::render(qreal size, const QColor &brand, const QColor &dot,
                             const QColor &ring, int ringWidth, qreal dpr) {
  if (size <= 0) return QPixmap();

  /* Room for the optional ring on every side. */
  const qreal pad = (ringWidth > 0) ? (ringWidth + 2) : 0;
  const qreal side = size + pad * 2;

  if (dpr <= 0) dpr = qApp->devicePixelRatio() > 1.0 ? qApp->devicePixelRatio() : 1.0;
  QPixmap pm(qMax(1, qRound(side * dpr)), qMax(1, qRound(side * dpr)));
  pm.setDevicePixelRatio(dpr);
  pm.fill(Qt::transparent);

  QPainter p(&pm);
  p.setRenderHint(QPainter::Antialiasing, true);
  p.setRenderHint(QPainter::TextAntialiasing, true);
  paint(p, QRectF(pad, pad, size, size), brand, dot, ring, ringWidth);
  p.end();

  return pm;
}

void MatraKiLogo::paint(QPainter &p, const QRectF &box, const QColor &brand, const QColor &dot,
                         const QColor &ring, int ringWidth) {
  Q_UNUSED(brand);
  Q_UNUSED(dot);
  p.setRenderHint(QPainter::Antialiasing, true);
  p.setRenderHint(QPainter::SmoothPixmapTransform, true);

  /* 1.6.4: the official shapla app icon (white «ম» on a red disc inside a
     water lily, on Bangladesh green) — the same PNGs as the app icon, the
     nearest size at or above the device pixels so it stays crisp. The tile
     has rounded corners of 22.5 %. */
  const qreal s = box.width();
  const qreal radius = s * 0.225;
  if (ringWidth > 0 && ring.isValid()) {
    p.setPen(QPen(ring, ringWidth));
    p.setBrush(Qt::NoBrush);
    p.drawRoundedRect(box.adjusted(-ringWidth, -ringWidth, ringWidth, ringWidth),
                      radius + ringWidth, radius + ringWidth);
  }
  const qreal dpr = p.device() ? qMax<qreal>(1.0, p.device()->devicePixelRatioF()) : 1.0;
  const int px = qCeil(s * dpr);
  QString file = QStringLiteral(":/images/MatraKi.png");  // 512 px
  for (int sz : {16, 24, 32, 48, 64, 128, 256}) {
    if (sz >= px) {
      file = QStringLiteral(":/images/icons/matraki-%1.png").arg(sz);
      break;
    }
  }
  static QHash<QString, QImage> cache;
  auto it = cache.find(file);
  if (it == cache.end()) it = cache.insert(file, QImage(file));
  p.drawImage(box, it.value());
}

void MatraKiLogo::paintEvent(QPaintEvent *event) {
  Q_UNUSED(event);

  QPainter p(this);
  const int extra = (m_ringWidth > 0) ? (m_ringWidth * 2 + 4) : 0;
  paint(p, QRectF(extra, extra, m_size, m_size), m_brand, m_dot, m_ring, m_ringWidth);
}
