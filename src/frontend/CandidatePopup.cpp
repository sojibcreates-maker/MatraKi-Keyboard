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

#include <QApplication>
#include <QFontMetrics>
#include <QGuiApplication>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QScreen>

#include "../engine/windows/CandidateLogic.h"
#include "CandidateText.h"
#include "ThemeManager.h"
#include "Appearance.h"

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
int gStyleGen = 0;
}  // namespace

void CandidatePopup::appearanceChanged() {
  ++gStyleGen;
  for (QWidget *w : QApplication::topLevelWidgets()) {
    if (auto *p = qobject_cast<CandidatePopup *>(w)) {
      p->ensureStyle();
      p->relayout();
      p->update();
    }
  }
}

void CandidatePopup::ensureStyle() {
  if (styleGen_ == gStyleGen) return;
  styleGen_ = gStyleGen;
  const Appearance::Style st = Appearance::load();
  font_.setPointSizeF(st.fontPt);
  headerFont_.setPointSizeF(qMax(8.0, st.fontPt - 1.5));
  numFont_.setPointSizeF(qMax(8.0, st.fontPt - 1.5));
  cAccent_ = st.accent.isEmpty() ? QColor() : QColor(st.accent);
  cBg_ = st.background.isEmpty() ? QColor() : QColor(st.background);
  cText_ = st.text.isEmpty() ? QColor() : QColor(st.text);
  radius_ = st.radius;
  opacity_ = st.opacity / 100.0;
  setWindowOpacity(opacity_);
}

void CandidatePopup::setMarks(const QVector<int> &marks) {
  marks_ = marks;
  relayout();
  update();
}

QString CandidatePopup::tagFor(int index) const {
  switch (marks_.value(index, Plain)) {
    case Correction: return QStringLiteral("বানান");
    case Google: return QStringLiteral("G");
    case AI: return QStringLiteral("AI");
    case Sentence: return QStringLiteral("বাক্য");
    default: return QString();
  }
}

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
  ensureStyle();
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
  ensureStyle();
  header_ = elide(header, 60);
  cands_ = candidates;
  marks_.clear();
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
      const QString tag = tagFor(i);
      const int tagW = tag.isEmpty() ? 0 : nm.horizontalAdvance(tag) + 14;
      maxW = qMax(maxW, numW + fm.horizontalAdvance(rowText(i)) + 2 * kRowPadX + tagW);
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
      const QString tag = tagFor(i);
      const int tagW = tag.isEmpty() ? 0 : nm.horizontalAdvance(tag) + 14;
      const int w = numW + fm.horizontalAdvance(rowText(i)) + 2 * kRowPadX + tagW;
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
  MatraKiPalette p = ThemeManager::instance().palette();
  /* 1.6.0 custom look on top of the theme. */
  if (cBg_.isValid()) {
    p.surface = cBg_.name();
    const bool darkBg = cBg_.lightness() < 128;
    p.text = darkBg ? QStringLiteral("#E6EDF3") : QStringLiteral("#1A1A1A");
    p.textMuted = darkBg ? QStringLiteral("#9AA4AE") : QStringLiteral("#6B6B6B");
    p.border = darkBg ? QStringLiteral("#30363D") : QStringLiteral("#DADDE1");
    p.borderSoft = p.border;
    p.accentSoft = darkBg ? QStringLiteral("#2A313A") : QStringLiteral("#EEF3FB");
  }
  if (cText_.isValid()) p.text = cText_.name();
  if (cAccent_.isValid()) {
    p.brand = cAccent_.name();
    p.accent = cAccent_.name();
    p.onBrand = Appearance::contrastOn(cAccent_).name();
  }
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);
  const QRectF card = QRectF(rect()).adjusted(kShadow + 0.5, kShadow + 0.5, -kShadow - 0.5, -kShadow - 0.5);
  QPainterPath path;
  path.addRoundedRect(card, radius_, radius_);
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
      rp.addRoundedRect(QRectF(r), qMin(5, radius_), qMin(5, radius_));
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
    const QString tag = tagFor(i);
    const int tagW = tag.isEmpty() ? 0 : nm.horizontalAdvance(tag) + 14;
    g.setFont(font_);
    g.setPen(textCol);
    const QRect textRect = r.adjusted(kRowPadX + numW, 0, -kRowPadX - tagW, 0);
    g.drawText(textRect, Qt::AlignLeft | Qt::AlignVCenter, rowText(i));
    if (marks_.value(i) == Misspelled) {
      /* Red wavy line under a word the dictionary does not know. */
      const QFontMetrics fm(font_);
      const int tw = qMin(textRect.width(), fm.horizontalAdvance(rowText(i)));
      const qreal base = textRect.center().y() + fm.ascent() / 2.0 + 2.5;
      QPainterPath wave;
      wave.moveTo(textRect.left(), base);
      for (int x = 2, k = 0; x <= tw; x += 2, ++k) wave.lineTo(textRect.left() + x, base + ((k % 2) ? 0.0 : 1.8));
      g.setPen(QPen(sel ? QColor(p.onBrand) : QColor(p.danger), 1.1));
      g.setBrush(Qt::NoBrush);
      g.drawPath(wave);
    }
    if (!tag.isEmpty()) {
      g.setFont(numFont_);
      const QRect tr(r.right() - kRowPadX - tagW + 6, r.top() + 4, tagW - 6, r.height() - 8);
      QColor tb(sel ? QColor(p.onBrand) : QColor(marks_.value(i) == Correction ? p.danger : p.accent));
      tb.setAlpha(sel ? 60 : 34);
      QPainterPath tp;
      tp.addRoundedRect(QRectF(tr), 4, 4);
      g.fillPath(tp, tb);
      g.setPen(sel ? QColor(p.onBrand) : QColor(marks_.value(i) == Correction ? p.danger : p.accent));
      g.drawText(tr, Qt::AlignCenter, tag);
    }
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
