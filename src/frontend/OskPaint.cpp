/*
 *  MatraKi Keyboard — drawing helpers of the on-screen keyboard (1.6.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "OskPaint.h"

#include <QFontMetricsF>
#include <QGuiApplication>
#include <QHash>
#include <QLinearGradient>
#include <QPainter>
#include <QRadialGradient>
#include <QtMath>

namespace OskPaint {

namespace {
/* Small deterministic generator: the art never changes between runs. */
struct Rng {
  quint32 s;
  explicit Rng(quint32 seed) : s(seed) {}
  qreal next() {
    s = s * 1664525u + 1013904223u;
    return (s >> 8) / qreal(1 << 24);
  }
  qreal range(qreal a, qreal b) { return a + (b - a) * next(); }
};

QColor argb(QRgb c) { return QColor::fromRgba(c); }

void rose(QPainter &g, const QPointF &c, qreal R, qreal rot) {
  g.save();
  g.translate(c);
  g.rotate(rot);
  /* leaves */
  for (int i = 0; i < 2; ++i) {
    g.save();
    g.rotate(i == 0 ? 35 : 205);
    QPainterPath leaf;
    leaf.moveTo(R * 0.55, 0);
    leaf.quadTo(R * 1.1, -R * 0.42, R * 1.65, 0);
    leaf.quadTo(R * 1.1, R * 0.42, R * 0.55, 0);
    QLinearGradient lg(R * 0.55, 0, R * 1.65, 0);
    lg.setColorAt(0, QColor(0x6E, 0x9E, 0x5A, 190));
    lg.setColorAt(1, QColor(0x9C, 0xC4, 0x7E, 150));
    g.fillPath(leaf, lg);
    g.setPen(QPen(QColor(0x4E, 0x7A, 0x3E, 120), qMax<qreal>(0.6, R * 0.02)));
    g.drawLine(QPointF(R * 0.6, 0), QPointF(R * 1.55, 0));
    g.restore();
  }
  /* petal layers, outside in */
  const QColor outer(0xF4, 0x8F, 0xB1), mid(0xE0, 0x5A, 0x8A), deep(0xB0, 0x1E, 0x5A);
  for (int layer = 0; layer < 4; ++layer) {
    const qreal lr = R * (1.0 - layer * 0.22);
    const int petals = 5 - (layer > 1 ? 1 : 0);
    for (int p = 0; p < petals; ++p) {
      g.save();
      g.rotate(p * 360.0 / petals + layer * 31);
      QPainterPath petal;
      petal.moveTo(0, 0);
      petal.cubicTo(lr * 0.55, -lr * 0.55, lr * 1.05, -lr * 0.25, lr * 0.95, lr * 0.15);
      petal.cubicTo(lr * 0.85, lr * 0.55, lr * 0.3, lr * 0.5, 0, 0);
      QRadialGradient rg(QPointF(0, 0), lr);
      rg.setColorAt(0, layer >= 2 ? deep : mid);
      rg.setColorAt(1, layer == 0 ? outer : mid);
      g.fillPath(petal, rg);
      g.setPen(QPen(QColor(255, 255, 255, 60), qMax<qreal>(0.5, R * 0.015)));
      g.drawPath(petal);
      g.restore();
    }
  }
  /* centre swirl */
  g.setPen(QPen(QColor(0x8A, 0x10, 0x45, 150), qMax<qreal>(0.6, R * 0.035), Qt::SolidLine, Qt::RoundCap));
  g.setBrush(Qt::NoBrush);
  for (int k = 0; k < 3; ++k) {
    const qreal rr = R * (0.12 + k * 0.08);
    g.drawArc(QRectF(-rr, -rr, rr * 2, rr * 2), (k * 70) * 16, 220 * 16);
  }
  g.restore();
}

void cloud(QPainter &g, const QPointF &c, qreal s, int alpha) {
  QPainterPath p;
  p.addEllipse(c + QPointF(-s * 0.9, s * 0.1), s * 0.55, s * 0.4);
  p.addEllipse(c + QPointF(-s * 0.3, -s * 0.2), s * 0.6, s * 0.55);
  p.addEllipse(c + QPointF(s * 0.4, -s * 0.05), s * 0.55, s * 0.45);
  p.addEllipse(c + QPointF(s * 0.95, s * 0.15), s * 0.45, s * 0.33);
  p.setFillRule(Qt::WindingFill);
  g.fillPath(p.simplified(), QColor(255, 255, 255, alpha));
}

void pattern(QPainter &g, const QRectF &r, const OskTheme::Theme &t) {
  using P = OskTheme::Pattern;
  const qreal W = r.width(), H = r.height(), m = qMin(W, H);
  Rng rng(0x5EED + quint32(t.pattern) * 977);
  g.setPen(Qt::NoPen);
  switch (t.pattern) {
    case P::None: break;
    case P::Paper:
      for (int i = 0; i < int(W * H / 220); ++i) {
        g.setBrush(QColor(90, 68, 36, int(rng.range(6, 22))));
        const qreal d = rng.range(0.6, 1.6);
        g.drawEllipse(QPointF(r.left() + rng.next() * W, r.top() + rng.next() * H), d, d);
      }
      g.setPen(QPen(QColor(90, 68, 36, 14), 1));
      for (int i = 0; i < 18; ++i) {
        const qreal y = r.top() + rng.next() * H, x = r.left() + rng.next() * W;
        g.drawLine(QPointF(x, y), QPointF(x + rng.range(20, 70), y + rng.range(-3, 3)));
      }
      break;
    case P::Roses: {
      for (int i = 0; i < 26; ++i) {  // loose petals
        g.save();
        g.translate(r.left() + rng.next() * W, r.top() + rng.next() * H);
        g.rotate(rng.range(0, 360));
        const qreal s = m * rng.range(0.025, 0.05);
        g.setBrush(QColor(0xF0, 0x7A, 0xA0, int(rng.range(70, 130))));
        g.drawEllipse(QRectF(-s, -s * 0.55, s * 2, s * 1.1));
        g.restore();
      }
      rose(g, QPointF(r.left() + W * 0.93, r.top() + H * 0.10), m * 0.30, 10);
      rose(g, QPointF(r.left() + W * 0.03, r.top() + H * 0.95), m * 0.34, -40);
      rose(g, QPointF(r.left() + W * 0.64, r.top() + H * 0.93), m * 0.17, 70);
      rose(g, QPointF(r.left() + W * 0.33, r.top() + H * 0.02), m * 0.12, 20);
      break;
    }
    case P::Clouds:
      for (int i = 0; i < 7; ++i)
        cloud(g, QPointF(r.left() + rng.next() * W, r.top() + rng.range(0.1, 0.95) * H), m * rng.range(0.10, 0.2),
              int(rng.range(90, 170)));
      break;
    case P::Waves: {
      QRadialGradient glow(QPointF(r.left() + W * 0.15, r.top()), m * 1.2);
      glow.setColorAt(0, QColor(255, 255, 255, 70));
      glow.setColorAt(1, QColor(255, 255, 255, 0));
      g.fillRect(r, glow);
      for (int band = 0; band < 7; ++band) {
        QPainterPath w;
        const qreal y0 = r.top() + H * (0.25 + band * 0.12);
        const qreal amp = m * rng.range(0.02, 0.05), len = W / rng.range(1.5, 3.5), ph = rng.range(0, 6.28);
        w.moveTo(r.left(), r.bottom());
        for (qreal x = 0; x <= W + 4; x += 4) w.lineTo(r.left() + x, y0 + amp * qSin(ph + x / len * 6.283));
        w.lineTo(r.right(), r.bottom());
        w.closeSubpath();
        g.fillPath(w, QColor(255, 255, 255, 10 + band * 3));
      }
      break;
    }
    case P::Leaves:
      for (int i = 0; i < 34; ++i) {
        g.save();
        g.translate(r.left() + rng.next() * W, r.top() + rng.next() * H);
        g.rotate(rng.range(0, 360));
        const qreal s = m * rng.range(0.08, 0.2);
        QPainterPath leaf;
        leaf.moveTo(0, 0);
        leaf.quadTo(s * 0.5, -s * 0.32, s, 0);
        leaf.quadTo(s * 0.5, s * 0.32, 0, 0);
        const bool light = rng.next() > 0.5;
        g.fillPath(leaf, light ? QColor(0x8B, 0xC3, 0x4A, 70) : QColor(0x1B, 0x5E, 0x20, 110));
        g.setPen(QPen(QColor(255, 255, 255, 30), 1));
        g.drawLine(QPointF(0, 0), QPointF(s * 0.9, 0));
        g.setPen(Qt::NoPen);
        g.restore();
      }
      break;
    case P::Stars: {
      for (const QPointF &c : {QPointF(0.25, 0.3), QPointF(0.78, 0.7)}) {
        QRadialGradient neb(QPointF(r.left() + W * c.x(), r.top() + H * c.y()), m * 0.8);
        neb.setColorAt(0, QColor(0xB0, 0x6A, 0xE8, 70));
        neb.setColorAt(1, QColor(0xB0, 0x6A, 0xE8, 0));
        g.fillRect(r, neb);
      }
      for (int i = 0; i < int(W * H / 900) + 40; ++i) {
        const qreal d = rng.range(0.4, 1.5);
        g.setBrush(QColor(255, 255, 255, int(rng.range(60, 230))));
        g.drawEllipse(QPointF(r.left() + rng.next() * W, r.top() + rng.next() * H), d, d);
      }
      QPainterPath moon;
      const QPointF mc(r.left() + W * 0.9, r.top() + H * 0.14);
      const qreal mr = m * 0.09;
      moon.addEllipse(mc, mr, mr);
      QPainterPath bite;
      bite.addEllipse(mc + QPointF(mr * 0.45, -mr * 0.25), mr * 0.9, mr * 0.9);
      g.fillPath(moon.subtracted(bite), QColor(0xFF, 0xF1, 0xC1, 230));
      break;
    }
    case P::Grid: {
      g.setPen(QPen(QColor(0x00, 0xE5, 0xFF, 26), 1));
      const qreal step = qMax<qreal>(14, m / 9);
      for (qreal x = r.left(); x < r.right(); x += step) g.drawLine(QPointF(x, r.top()), QPointF(x, r.bottom()));
      for (qreal y = r.top(); y < r.bottom(); y += step) g.drawLine(QPointF(r.left(), y), QPointF(r.right(), y));
      g.setPen(Qt::NoPen);
      QRadialGradient pink(QPointF(r.left() + W * 0.8, r.bottom()), m * 1.1);
      pink.setColorAt(0, QColor(0xFF, 0x2B, 0xD6, 80));
      pink.setColorAt(1, QColor(0xFF, 0x2B, 0xD6, 0));
      g.fillRect(r, pink);
      QRadialGradient cyan(QPointF(r.left() + W * 0.1, r.top()), m * 0.9);
      cyan.setColorAt(0, QColor(0x00, 0xE5, 0xFF, 60));
      cyan.setColorAt(1, QColor(0x00, 0xE5, 0xFF, 0));
      g.fillRect(r, cyan);
      break;
    }
    case P::Typewriter:
      g.setPen(QPen(QColor(0x8C, 0x7A, 0x5C, 34), 1));
      for (qreal y = r.top() + 14; y < r.bottom(); y += 16) g.drawLine(QPointF(r.left(), y), QPointF(r.right(), y));
      g.setPen(QPen(QColor(0xC0, 0x40, 0x30, 70), 1.4));
      g.drawLine(QPointF(r.left() + W * 0.045, r.top()), QPointF(r.left() + W * 0.045, r.bottom()));
      g.setPen(Qt::NoPen);
      for (int i = 0; i < int(W * H / 400); ++i) {
        g.setBrush(QColor(80, 60, 30, int(rng.range(6, 20))));
        g.drawEllipse(QPointF(r.left() + rng.next() * W, r.top() + rng.next() * H), 0.8, 0.8);
      }
      break;
    case P::Dots: {
      const qreal step = qMax<qreal>(18, m / 7);
      int row = 0;
      for (qreal y = r.top(); y < r.bottom() + step; y += step * 0.8, ++row)
        for (qreal x = r.left() + (row % 2) * step / 2; x < r.right() + step; x += step) {
          QColor c = argb(t.accent);
          c.setAlpha(row % 3 == 0 ? 22 : 14);
          g.setBrush(c);
          g.drawEllipse(QPointF(x, y), step * 0.16, step * 0.16);
        }
      break;
    }
    case P::Sun: {
      const QPointF c(r.left() + W * 0.82, r.top() + H * 0.78);
      QRadialGradient sun(c, m * 0.9);
      sun.setColorAt(0, QColor(0xFF, 0xE6, 0x9A, 170));
      sun.setColorAt(0.25, QColor(0xFF, 0xD0, 0x80, 90));
      sun.setColorAt(1, QColor(0xFF, 0xD0, 0x80, 0));
      g.fillRect(r, sun);
      g.setBrush(QColor(0xFF, 0xF3, 0xC8, 120));
      g.drawEllipse(c, m * 0.16, m * 0.16);
      break;
    }
    case P::Lines: {
      g.setPen(QPen(QColor(255, 255, 255, 10), 1));
      for (qreal x = r.left() - H; x < r.right(); x += 12) g.drawLine(QPointF(x, r.bottom()), QPointF(x + H, r.top()));
      QRadialGradient glow(QPointF(r.center().x(), r.top()), W * 0.6);
      glow.setColorAt(0, QColor(0x4C, 0x8D, 0xFF, 45));
      glow.setColorAt(1, QColor(0x4C, 0x8D, 0xFF, 0));
      g.fillRect(r, glow);
      break;
    }
  }
  g.setPen(Qt::NoPen);
}
}  // namespace

void background(QPainter &g, const QRectF &r, const OskTheme::Theme &t, const QPainterPath &clip) {
  g.save();
  if (!clip.isEmpty()) g.setClipPath(clip);
  QLinearGradient lg(r.topLeft(), r.bottomLeft());
  lg.setColorAt(0, argb(t.bgTop));
  if (t.bgMid) lg.setColorAt(0.5, argb(t.bgMid));
  lg.setColorAt(1, argb(t.bgBottom));
  g.fillRect(r, lg);
  pattern(g, r, t);
  g.restore();
}

QPixmap backgroundPixmap(const QSize &size, qreal dpr, const OskTheme::Theme &t, qreal radius) {
  QPixmap pm(size * dpr);
  pm.setDevicePixelRatio(dpr);
  pm.fill(Qt::transparent);
  QPainter g(&pm);
  g.setRenderHint(QPainter::Antialiasing);
  QPainterPath clip;
  const QRectF r(QPointF(0, 0), QSizeF(size));
  clip.addRoundedRect(r.adjusted(0.5, 0.5, -0.5, -0.5), radius, radius);
  background(g, r, t, clip);
  QColor rim = argb(t.border);
  rim.setAlpha(qMin(255, rim.alpha() + 30));
  g.setPen(QPen(rim, 1));
  g.setBrush(Qt::NoBrush);
  g.drawPath(clip);
  return pm;
}

QPainterPath keyPath(const QRectF &r, OskTheme::Shape s) {
  QPainterPath p;
  const qreal m = qMin(r.width(), r.height());
  switch (s) {
    case OskTheme::Shape::Rounded: p.addRoundedRect(r, m * 0.17, m * 0.17); break;
    case OskTheme::Shape::Pill: p.addRoundedRect(r, m * 0.5, m * 0.5); break;
    case OskTheme::Shape::Flat: p.addRoundedRect(r, m * 0.06, m * 0.06); break;
    case OskTheme::Shape::Cut: {
      const qreal rr = m * 0.09, c = m * 0.26;
      p.moveTo(r.left() + rr, r.top());
      p.lineTo(r.right() - c, r.top());
      p.lineTo(r.right(), r.top() + c);
      p.lineTo(r.right(), r.bottom() - rr);
      p.quadTo(r.right(), r.bottom(), r.right() - rr, r.bottom());
      p.lineTo(r.left() + rr, r.bottom());
      p.quadTo(r.left(), r.bottom(), r.left(), r.bottom() - rr);
      p.lineTo(r.left(), r.top() + rr);
      p.quadTo(r.left(), r.top(), r.left() + rr, r.top());
      p.closeSubpath();
      break;
    }
  }
  return p;
}

void keyCap(QPainter &g, const QRectF &r0, OskTheme::Shape s, const QColor &face, const QColor &rim, const QColor &shadow,
            bool pressed) {
  const qreal h = r0.height();
  const QRectF r = pressed ? r0.translated(0, h * 0.025) : r0;
  if (shadow.alpha() > 0 && s != OskTheme::Shape::Flat) {
    QColor s2 = shadow;
    s2.setAlpha(shadow.alpha() / 2);
    if (!pressed) g.fillPath(keyPath(r.translated(0, h * 0.05), s), s2);
    g.fillPath(keyPath(r.translated(0, h * (pressed ? 0.012 : 0.025)), s), shadow);
  }
  const QPainterPath p = keyPath(r, s);
  if (s == OskTheme::Shape::Flat) {
    g.fillPath(p, face);
  } else {
    QLinearGradient lg(r.topLeft(), r.bottomLeft());
    lg.setColorAt(0, face.lightness() > 128 ? face.lighter(102) : face.lighter(112));
    lg.setColorAt(1, face);
    g.fillPath(p, lg);
  }
  if (s == OskTheme::Shape::Cut) {
    const qreal c = qMin(r.width(), r.height()) * 0.26;
    QPainterPath fold;
    fold.moveTo(r.right() - c, r.top());
    fold.lineTo(r.right() - c, r.top() + c * 0.92);
    fold.lineTo(r.right(), r.top() + c);
    fold.closeSubpath();
    QColor f = face.lightness() > 128 ? face.darker(110) : face.lighter(130);
    f.setAlpha(qMax(face.alpha(), 160));
    g.fillPath(fold, f);
  }
  if (rim.alpha() > 0) {
    g.setPen(QPen(rim, 1));
    g.setBrush(Qt::NoBrush);
    g.drawPath(keyPath(r.adjusted(0.5, 0.5, -0.5, -0.5), s));
  }
}

void icon(QPainter &g, Icon i, const QRectF &box0, const QColor &c) {
  const qreal s = qMin(box0.width(), box0.height());
  const QRectF b(box0.center().x() - s / 2, box0.center().y() - s / 2, s, s);
  const qreal l = b.left(), t = b.top(), rr = b.right(), bt = b.bottom(), cx = b.center().x(), cy = b.center().y();
  g.save();
  g.setRenderHint(QPainter::Antialiasing);
  QPen pen(c, qMax<qreal>(1.2, s * 0.085), Qt::SolidLine, Qt::RoundCap, Qt::RoundJoin);
  g.setPen(pen);
  g.setBrush(Qt::NoBrush);
  auto arrowUp = [&](qreal top, qreal bottom) {
    QPolygonF a;
    const qreal mid = top + (bottom - top) * 0.5;
    a << QPointF(cx, top) << QPointF(rr - s * 0.12, mid) << QPointF(cx + s * 0.17, mid) << QPointF(cx + s * 0.17, bottom)
      << QPointF(cx - s * 0.17, bottom) << QPointF(cx - s * 0.17, mid) << QPointF(l + s * 0.12, mid);
    return a;
  };
  switch (i) {
    case Icon::Backspace: {
      QPolygonF p;
      p << QPointF(l + s * 0.06, cy) << QPointF(l + s * 0.32, t + s * 0.22) << QPointF(rr - s * 0.06, t + s * 0.22)
        << QPointF(rr - s * 0.06, bt - s * 0.22) << QPointF(l + s * 0.32, bt - s * 0.22);
      g.drawPolygon(p);
      const qreal x = l + s * 0.6, d = s * 0.12;
      g.drawLine(QPointF(x - d, cy - d), QPointF(x + d, cy + d));
      g.drawLine(QPointF(x - d, cy + d), QPointF(x + d, cy - d));
      break;
    }
    case Icon::Shift: g.drawPolygon(arrowUp(t + s * 0.12, bt - s * 0.14)); break;
    case Icon::ShiftOn:
      g.setBrush(c);
      g.drawPolygon(arrowUp(t + s * 0.12, bt - s * 0.14));
      break;
    case Icon::Caps:
      g.drawPolygon(arrowUp(t + s * 0.08, bt - s * 0.34));
      g.drawLine(QPointF(cx - s * 0.17, bt - s * 0.14), QPointF(cx + s * 0.17, bt - s * 0.14));
      break;
    case Icon::Tab:
      g.drawLine(QPointF(l + s * 0.12, cy), QPointF(rr - s * 0.24, cy));
      g.drawLine(QPointF(rr - s * 0.24, cy), QPointF(rr - s * 0.42, cy - s * 0.17));
      g.drawLine(QPointF(rr - s * 0.24, cy), QPointF(rr - s * 0.42, cy + s * 0.17));
      g.drawLine(QPointF(rr - s * 0.12, cy - s * 0.22), QPointF(rr - s * 0.12, cy + s * 0.22));
      break;
    case Icon::Enter: {
      QPainterPath p;
      p.moveTo(rr - s * 0.14, t + s * 0.2);
      p.lineTo(rr - s * 0.14, cy + s * 0.08);
      p.lineTo(l + s * 0.16, cy + s * 0.08);
      g.drawPath(p);
      g.drawLine(QPointF(l + s * 0.16, cy + s * 0.08), QPointF(l + s * 0.34, cy - s * 0.1));
      g.drawLine(QPointF(l + s * 0.16, cy + s * 0.08), QPointF(l + s * 0.34, cy + s * 0.26));
      break;
    }
    case Icon::Globe: {
      pen.setWidthF(qMax<qreal>(1.0, s * 0.065));
      g.setPen(pen);
      const qreal R = s * 0.38;
      g.drawEllipse(QPointF(cx, cy), R, R);
      g.drawEllipse(QPointF(cx, cy), R * 0.42, R);
      g.drawLine(QPointF(cx - R, cy), QPointF(cx + R, cy));
      g.drawLine(QPointF(cx - R * 0.86, cy - R * 0.5), QPointF(cx + R * 0.86, cy - R * 0.5));
      g.drawLine(QPointF(cx - R * 0.86, cy + R * 0.5), QPointF(cx + R * 0.86, cy + R * 0.5));
      break;
    }
    case Icon::Left:
    case Icon::Right: {
      const qreal dir = i == Icon::Left ? -1 : 1;
      g.drawLine(QPointF(cx - dir * s * 0.28, cy), QPointF(cx + dir * s * 0.28, cy));
      g.drawLine(QPointF(cx + dir * s * 0.28, cy), QPointF(cx + dir * s * 0.08, cy - s * 0.2));
      g.drawLine(QPointF(cx + dir * s * 0.28, cy), QPointF(cx + dir * s * 0.08, cy + s * 0.2));
      break;
    }
    case Icon::Palette: {
      pen.setWidthF(qMax<qreal>(1.0, s * 0.07));
      g.setPen(pen);
      QPainterPath p;
      p.addEllipse(QPointF(cx, cy), s * 0.38, s * 0.34);
      QPainterPath hole;
      hole.addEllipse(QPointF(cx + s * 0.16, cy + s * 0.14), s * 0.08, s * 0.08);
      g.drawPath(p.subtracted(hole));
      g.setPen(Qt::NoPen);
      g.setBrush(c);
      for (const QPointF &d : {QPointF(-0.18, -0.08), QPointF(-0.02, -0.19), QPointF(0.16, -0.1), QPointF(-0.16, 0.12)})
        g.drawEllipse(QPointF(cx + d.x() * s, cy + d.y() * s), s * 0.055, s * 0.055);
      break;
    }
    case Icon::Close: {
      const qreal d = s * 0.22;
      g.drawLine(QPointF(cx - d, cy - d), QPointF(cx + d, cy + d));
      g.drawLine(QPointF(cx - d, cy + d), QPointF(cx + d, cy - d));
      break;
    }
    case Icon::Chevron:
      g.drawLine(QPointF(cx - s * 0.2, cy - s * 0.08), QPointF(cx, cy + s * 0.12));
      g.drawLine(QPointF(cx, cy + s * 0.12), QPointF(cx + s * 0.2, cy - s * 0.08));
      break;
  }
  g.restore();
}

QFont tiro(qreal px) {
  QFont f(QStringLiteral("Tiro Bangla"));
  f.setPixelSize(qMax(6, qRound(px)));
  f.setWeight(QFont::Normal);
  f.setStyleStrategy(QFont::PreferAntialias);
  return f;
}

QFont ui(qreal px) {
  QFont f = QGuiApplication::font();
  f.setPixelSize(qMax(6, qRound(px)));
  f.setWeight(QFont::Normal);
  return f;
}

void glyphCentered(QPainter &g, const QString &text, const QRectF &box, const QFont &f0, const QColor &c) {
  if (text.isEmpty()) return;
  QFont f = f0;
  QFontMetricsF fm(f);
  QRectF ink = fm.tightBoundingRect(text);
  const qreal maxW = box.width() * 0.86, maxH = box.height() * 0.9;
  qreal scale = 1.0;
  if (ink.width() > maxW && ink.width() > 0) scale = maxW / ink.width();
  if (ink.height() * scale > maxH && ink.height() > 0) scale = qMin(scale, maxH / ink.height());
  if (scale < 0.999) {
    f.setPixelSize(qMax(6, int(f.pixelSize() * scale)));
    fm = QFontMetricsF(f);
    ink = fm.tightBoundingRect(text);
  }
  g.setFont(f);
  g.setPen(c);
  const QPointF at(box.center().x() - (ink.left() + ink.width() / 2), box.center().y() - (ink.top() + ink.height() / 2));
  g.drawText(at, text);
}

}  // namespace OskPaint
