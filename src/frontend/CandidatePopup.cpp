/*
 *  MatraKi Keyboard — suggestion (candidate) window (1.5.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "CandidatePopup.h"

#include <QFontMetrics>
#include <QGuiApplication>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QScreen>

#include "../engine/windows/CandidateLogic.h"
#include "CandidateText.h"
#include "ThemeManager.h"

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#endif

namespace {
constexpr int kPadX = 8;      // card padding
constexpr int kPadY = 6;
constexpr int kRowPadX = 8;   // inside a row
constexpr int kRowPadY = 3;
constexpr int kGap = 2;       // between rows / items
constexpr int kShadow = 0;    // no shadow margin (translucent edge)
}  // namespace

CandidatePopup::CandidatePopup(QWidget *parent)
    : QWidget(parent, Qt::Tool | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint |
                          Qt::WindowDoesNotAcceptFocus | Qt::NoDropShadowWindowHint) {
  setAttribute(Qt::WA_ShowWithoutActivating);
  setAttribute(Qt::WA_TranslucentBackground);
  setAttribute(Qt::WA_AlwaysShowToolTips);
  setFocusPolicy(Qt::NoFocus);
  setMouseTracking(true);
  setCursor(Qt::PointingHandCursor);
  /* Tiro Bangla, Regular, 11 pt (the user's convention: all Bangla in
     Tiro Bangla, regular weight only). */
  font_ = QFont(QStringLiteral("Tiro Bangla"));
  font_.setPointSizeF(11.0);
  font_.setWeight(QFont::Normal);
  font_.setStyleStrategy(QFont::PreferAntialias);
  headerFont_ = font_;
  headerFont_.setPointSizeF(9.5);
  numFont_ = font_;
  numFont_.setPointSizeF(9.5);
}

void CandidatePopup::setVertical(bool vertical) {
  if (vertical_ == vertical) return;
  vertical_ = vertical;
  relayout();
  update();
}

QString CandidatePopup::elide(const QString &text, int maxChars) { return MatraKi::elideCandidate(text, maxChars); }

QString CandidatePopup::rowText(int index) const {
  return elide(cands_.value(index), vertical_ ? 60 : 32);
}

void CandidatePopup::setContent(const QString &header, const QStringList &candidates, int selected) {
  header_ = elide(header, 60);
  cands_ = candidates;
  selected_ = (selected >= 0 && selected < cands_.size()) ? selected : -1;
  hover_ = -1;
  relayout();
  update();
}

void CandidatePopup::relayout() {
  const QFontMetrics fm(font_);
  const QFontMetrics hm(headerFont_);
  const QFontMetrics nm(numFont_);
  itemRects_.clear();
  const int count = cands_.size();
  const int rows = vertical_ ? CandidatePopup::kMaxRows : 9;
  first_ = MatraKi::CandidateKeys::firstVisibleRow(qMax(0, selected_), count, rows);
  const int last = qMin(count, first_ + rows);
  const int rowH = fm.height() + 2 * kRowPadY;
  const int numW = nm.horizontalAdvance(QStringLiteral("8")) + 8;

  int x = kShadow + kPadX, y = kShadow + kPadY;
  int contentW = 0;
  if (!header_.isEmpty()) {
    const int hw = hm.horizontalAdvance(header_) + 2 * kRowPadX;
    headerRect_ = QRect(x, y, hw, hm.height() + 2);
    contentW = hw;
    y += headerRect_.height() + kGap + 1;
  } else {
    headerRect_ = QRect();
  }

  if (vertical_) {
    int maxW = 0;
    for (int i = first_; i < last; ++i) {
      maxW = qMax(maxW, numW + fm.horizontalAdvance(rowText(i)) + 2 * kRowPadX);
    }
    maxW = qMax(maxW, qMax(contentW, 150));
    for (int i = first_; i < last; ++i) {
      itemRects_ << QRect(x, y, maxW, rowH);
      y += rowH + kGap;
    }
    contentW = maxW;
    if (last > first_) y -= kGap;
  } else {
    int cx = x;
    for (int i = first_; i < last; ++i) {
      const int w = numW + fm.horizontalAdvance(rowText(i)) + 2 * kRowPadX;
      itemRects_ << QRect(cx, y, w, rowH);
      cx += w + kGap + 2;
    }
    contentW = qMax(contentW, cx - x - kGap - 2);
    if (last > first_) y += rowH;
  }
  if (!headerRect_.isNull()) headerRect_.setWidth(qMax(headerRect_.width(), contentW));
  const QSize sz(contentW + 2 * (kPadX + kShadow), y + kPadY + kShadow);
  setFixedSize(sz);
}

int CandidatePopup::indexAt(const QPoint &p) const {
  for (int k = 0; k < itemRects_.size(); ++k) {
    if (itemRects_[k].adjusted(0, -kGap / 2, 0, kGap / 2).contains(p)) return first_ + k;
  }
  return -1;
}

void CandidatePopup::paintEvent(QPaintEvent *) {
  const MatraKiPalette p = ThemeManager::instance().palette();
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);
  const QRectF card = QRectF(rect()).adjusted(kShadow + 0.5, kShadow + 0.5, -kShadow - 0.5, -kShadow - 0.5);
  QPainterPath path;
  path.addRoundedRect(card, 8, 8);
  g.fillPath(path, QColor(p.surface));
  g.setPen(QPen(QColor(p.border), 1));
  g.drawPath(path);

  if (!headerRect_.isNull()) {
    g.setFont(headerFont_);
    g.setPen(QColor(p.accent));
    g.drawText(headerRect_.adjusted(kRowPadX, 0, -kRowPadX, 0), Qt::AlignLeft | Qt::AlignVCenter, header_);
    if (!itemRects_.isEmpty()) {
      g.setPen(QPen(QColor(p.borderSoft.isEmpty() ? p.border : p.borderSoft), 1));
      const int ly = headerRect_.bottom() + kGap;
      g.drawLine(QPointF(card.left() + 6, ly + 0.5), QPointF(card.right() - 6, ly + 0.5));
    }
  }

  const QFontMetrics nm(numFont_);
  const int numW = nm.horizontalAdvance(QStringLiteral("8")) + 8;
  for (int k = 0; k < itemRects_.size(); ++k) {
    const int i = first_ + k;
    const QRect r = itemRects_[k];
    const bool sel = (i == selected_);
    const bool hov = (i == hover_) && !sel;
    if (sel || hov) {
      QPainterPath rp;
      rp.addRoundedRect(QRectF(r), 5, 5);
      g.fillPath(rp, QColor(sel ? p.brand : p.accentSoft));
    }
    const QColor textCol(sel ? p.onBrand : p.text);
    const QColor numCol(sel ? p.onBrand : p.textMuted);
    if (i < 9) {
      g.setFont(numFont_);
      g.setPen(numCol);
      g.drawText(QRect(r.left() + kRowPadX, r.top(), numW, r.height()), Qt::AlignLeft | Qt::AlignVCenter,
                 QString::number(i + 1));
    }
    g.setFont(font_);
    g.setPen(textCol);
    g.drawText(r.adjusted(kRowPadX + numW, 0, -kRowPadX, 0), Qt::AlignLeft | Qt::AlignVCenter, rowText(i));
  }
}

void CandidatePopup::mousePressEvent(QMouseEvent *e) {
  /* Handled on press (not release): the app keeps focus and the word is
     committed before anything else can move its caret. */
  if (e->button() == Qt::LeftButton) {
    const int i = indexAt(e->pos());
    if (i >= 0) emit candidateClicked(i);
  }
  e->accept();
}

void CandidatePopup::mouseReleaseEvent(QMouseEvent *e) { e->accept(); }

void CandidatePopup::mouseMoveEvent(QMouseEvent *e) {
  const int i = indexAt(e->pos());
  if (i != hover_) {
    hover_ = i;
    update();
  }
}

void CandidatePopup::leaveEvent(QEvent *) {
  if (hover_ != -1) {
    hover_ = -1;
    update();
  }
}

void CandidatePopup::showEvent(QShowEvent *e) {
  QWidget::showEvent(e);
#ifdef _WIN32
  /* Belt and braces next to Qt::WindowDoesNotAcceptFocus: never activate,
     no taskbar button, above other windows. */
  HWND h = reinterpret_cast<HWND>(winId());
  LONG_PTR ex = GetWindowLongPtrW(h, GWL_EXSTYLE);
  const LONG_PTR want = (ex | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW | WS_EX_TOPMOST) & ~LONG_PTR(WS_EX_APPWINDOW);
  if (want != ex) {
    SetWindowLongPtrW(h, GWL_EXSTYLE, want);
    SetWindowPos(h, HWND_TOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE | SWP_FRAMECHANGED);
  }
#endif
}

bool CandidatePopup::nativeEvent(const QByteArray &eventType, void *message, long *result) {
#ifdef _WIN32
  if (eventType == "windows_generic_MSG" && message) {
    const MSG *msg = static_cast<const MSG *>(message);
    if (msg->message == WM_MOUSEACTIVATE) {
      if (result) *result = MA_NOACTIVATE;
      return true;
    }
  }
#else
  Q_UNUSED(eventType);
  Q_UNUSED(message);
  Q_UNUSED(result);
#endif
  return false;
}

void CandidatePopup::placeNear(const QRect &caret) {
  QScreen *scr = QGuiApplication::screenAt(caret.center());
  if (!scr) scr = QGuiApplication::primaryScreen();
  const QRect avail = scr ? scr->availableGeometry() : QRect(0, 0, 1920, 1080);
  QPoint pos(caret.left(), caret.bottom() + 4);
  if (pos.y() + height() > avail.bottom()) pos.setY(caret.top() - height() - 4);
  pos.setX(qBound(avail.left(), pos.x(), qMax(avail.left(), avail.right() - width() + 1)));
  pos.setY(qBound(avail.top(), pos.y(), qMax(avail.top(), avail.bottom() - height() + 1)));
  move(pos);
}

void CandidatePopup::placeFallback() {
  QScreen *scr = QGuiApplication::primaryScreen();
  if (!scr) {
    move(100, 100);
    return;
  }
  const QRect geo = scr->availableGeometry();
  move(geo.right() - width() - 24, geo.bottom() - height() - 72);
}
