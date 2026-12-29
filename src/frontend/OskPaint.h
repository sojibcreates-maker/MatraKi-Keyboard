/*
 *  MatraKi Keyboard — drawing helpers of the on-screen keyboard (1.6.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Background art is procedural (roses, waves, leaves, stars …), drawn
 *  from a fixed seed so it looks the same every time, and cached by the
 *  callers per size and theme.
 */

#ifndef MATRAKI_OSK_PAINT_H
#define MATRAKI_OSK_PAINT_H

#include <QFont>
#include <QPainterPath>
#include <QPixmap>
#include <QRectF>

#include "OskTheme.h"

class QPainter;

namespace OskPaint {

/* Gradient + pattern of @t filling @r (clipped to @clip when given). */
void background(QPainter &g, const QRectF &r, const OskTheme::Theme &t, const QPainterPath &clip = QPainterPath());
/* Cached background pixmap at @size (device pixels = size * dpr). */
QPixmap backgroundPixmap(const QSize &size, qreal dpr, const OskTheme::Theme &t, qreal radius);

QPainterPath keyPath(const QRectF &r, OskTheme::Shape s);
/* A whole key cap: soft shadow, face, rim (and the folded corner of the
   cut shape). */
void keyCap(QPainter &g, const QRectF &r, OskTheme::Shape s, const QColor &face, const QColor &rim, const QColor &shadow,
            bool pressed = false);

enum class Icon { Backspace, Shift, ShiftOn, Caps, Tab, Enter, Globe, Left, Right, Palette, Close, Chevron };
void icon(QPainter &g, Icon i, const QRectF &box, const QColor &c);

QFont tiro(qreal px);
QFont ui(qreal px);
/* Draw @text centred on its ink in @box, shrunk to fit @box's width. */
void glyphCentered(QPainter &g, const QString &text, const QRectF &box, const QFont &f, const QColor &c);

}  // namespace OskPaint

#endif  // MATRAKI_OSK_PAINT_H
