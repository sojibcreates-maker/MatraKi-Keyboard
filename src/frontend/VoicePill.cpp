/*
 *  MatraKi Keyboard — Floating voice typing pill
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "VoicePill.h"
#include "MatraKiIcons.h"
#include "ThemeManager.h"
#include "WinIntegration.h"

#include <QFontMetrics>
#include <QGuiApplication>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QScreen>
#include <QTimer>
#include <QtMath>

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#endif

namespace {
constexpr int kShadow = 10;   // transparent margin for the soft shadow
constexpr int kHeight = 44;   // capsule height (logical px)
constexpr int kMinWidth = 300;
constexpr int kMaxWidth = 440;

QColor withAlpha(QColor c, int a) {
  c.setAlpha(a);
  return c;
}
} // namespace

VoicePill::VoicePill(QWidget *parent) : QWidget(parent) {
  setWindowFlags(Qt::Tool | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint |
                 Qt::WindowDoesNotAcceptFocus | Qt::NoDropShadowWindowHint);
  setAttribute(Qt::WA_TranslucentBackground);
  setAttribute(Qt::WA_ShowWithoutActivating);
  setFocusPolicy(Qt::NoFocus);
  setWindowTitle(QStringLiteral("MatraKi Voice"));
  setMouseTracking(false);

  anim_ = new QTimer(this);
  anim_->setInterval(60);  // ~16 fps, only while listening
  connect(anim_, &QTimer::timeout, this, [this]() {
    ++phase_;
    shownLevel_ += (level_ - shownLevel_) * 0.45;
    update();
  });
  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, [this](bool) { update(); });
  setState(Listening);
}

QSize VoicePill::sizeHint() const {
  QFont f = font();
  f.setPixelSize(13);
  const QFontMetrics fm(f);
  int textW = fm.horizontalAdvance(text_);
  if (!hint_.isEmpty()) textW += 48;
  const int w = qBound(kMinWidth, 44 + 30 + 12 + textW + 16 + 58 + 8 + 30 + 10, kMaxWidth);
  return QSize(w + 2 * kShadow, kHeight + 2 * kShadow);
}

void VoicePill::relayout() {
  const QSize s = sizeHint();
  if (s != size()) {
    const QPoint keep = geometry().topLeft();
    resize(s);
    if (isVisible()) move(keep);
  }
}

void VoicePill::setState(State state, const QString &text) {
  state_ = state;
  if (!text.isEmpty()) {
    text_ = text;
  } else {
    switch (state) {
      case Listening: text_ = QStringLiteral("শুনছি… কথা বলুন"); break;
      case Hearing: text_ = QStringLiteral("শুনছি…"); break;
      case Writing: text_ = QStringLiteral("লিখছি…"); break;
      case Typed: text_ = QStringLiteral("লেখা হয়েছে"); break;
      case Finishing: text_ = QStringLiteral("শেষ অংশ লিখছি…"); break;
      case Error: text_ = QStringLiteral("সমস্যা হয়েছে"); break;
    }
  }
  relayout();
  updateAnimation();
  update();
}

void VoicePill::setLevel(int percent) {
  level_ = qBound(0, percent, 100);
}

void VoicePill::setLanguage(const QString &code) {
  language_ = code;
  update();
}

void VoicePill::setHint(const QString &hint) {
  if (hint_ == hint) return;
  hint_ = hint;
  relayout();
  update();
}

void VoicePill::updateAnimation() {
  const bool live = isVisible() && (state_ == Listening || state_ == Hearing || state_ == Writing ||
                                    state_ == Typed || state_ == Finishing);
  if (live && !anim_->isActive()) anim_->start();
  if (!live && anim_->isActive()) anim_->stop();
}

void VoicePill::showEvent(QShowEvent *event) {
  QWidget::showEvent(event);
  WinIntegration::makeNonActivating(this);
  updateAnimation();
}

void VoicePill::hideEvent(QHideEvent *event) {
  QWidget::hideEvent(event);
  anim_->stop();
  userMoved_ = false;
}

QRect VoicePill::cardRect() const {
  return rect().adjusted(kShadow, kShadow, -kShadow, -kShadow);
}

QRect VoicePill::stopRect() const {
  const QRect c = cardRect();
  return QRect(c.right() - 6 - 32 + 1, c.top() + (c.height() - 32) / 2, 32, 32);
}

QRect VoicePill::chipRect() const {
  const QRect s = stopRect();
  return QRect(s.left() - 8 - 54, cardRect().top() + (kHeight - 24) / 2, 54, 24);
}

void VoicePill::placeNear(const QRect &caret, const QRect &fallbackArea) {
  if (userMoved_ && isVisible()) return;  // the user dragged it somewhere
  const QSize s = sizeHint();
  resize(s);
  QScreen *scr = nullptr;
  QPoint pos;
  if (caret.isValid() && !caret.isNull()) {
    scr = QGuiApplication::screenAt(caret.center());
    pos = QPoint(caret.left() - 28 - kShadow, caret.bottom() + 10 - kShadow);
  }
  if (!scr) {
    const QPoint anchor = fallbackArea.isValid() ? fallbackArea.center() : QPoint();
    scr = QGuiApplication::screenAt(anchor);
    if (!scr) scr = QGuiApplication::primaryScreen();
    const QRect a = scr ? scr->availableGeometry() : QRect(0, 0, 1280, 720);
    pos = QPoint(a.center().x() - s.width() / 2, a.bottom() - s.height() - 36);
  }
  if (scr) {
    const QRect a = scr->availableGeometry();
    if (pos.y() + s.height() > a.bottom() && caret.isValid()) pos.setY(caret.top() - s.height() - 6 + kShadow);
    pos.setX(qBound(a.left(), pos.x(), qMax(a.left(), a.right() - s.width())));
    pos.setY(qBound(a.top(), pos.y(), qMax(a.top(), a.bottom() - s.height())));
  }
  move(pos);
}

void VoicePill::paintEvent(QPaintEvent *) {
  const MatraKiPalette p = ThemeManager::instance().palette();
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);

  const QRectF card = QRectF(cardRect()).adjusted(0.5, 0.5, -0.5, -0.5);
  const qreal r = card.height() / 2.0;

  /* Soft shadow: a few translucent capsules, no blur effect (cheap). */
  for (int i = 1; i <= 4; ++i) {
    QPainterPath sh;
    sh.addRoundedRect(card.adjusted(-i, -i + 2, i, i + 2), r + i, r + i);
    g.fillPath(sh, QColor(0, 0, 0, p.dark ? 22 - i * 4 : 14 - i * 3));
  }
  QPainterPath capsule;
  capsule.addRoundedRect(card, r, r);
  g.fillPath(capsule, QColor(p.surface));
  g.setBrush(Qt::NoBrush);
  g.setPen(QPen(QColor(p.border), 1));
  g.drawPath(capsule);

  const QColor accent(p.accent);
  const QColor danger(p.danger);
  const bool error = state_ == Error;
  const bool hearing = state_ == Hearing;

  /* Mic disc with a pulse ring driven by the live level. */
  const QPointF micC(card.left() + 22, card.center().y());
  if (!error) {
    const qreal lvl = shownLevel_ / 100.0;
    const qreal breathe = 0.5 + 0.5 * qSin(phase_ * 0.18);
    const qreal ring = 13 + 3 * breathe + 5 * lvl;
    g.setPen(Qt::NoPen);
    g.setBrush(withAlpha(accent, int(28 + 50 * lvl)));
    g.drawEllipse(micC, ring, ring);
  }
  g.setPen(Qt::NoPen);
  g.setBrush(error ? danger : accent);
  g.drawEllipse(micC, 13, 13);
  const qreal dpr = devicePixelRatioF();
  const QPixmap mic = MatraKiIcons::pixmap(MatraKiIcons::Mic, error ? QColor(Qt::white) : QColor(p.onBrand), 16, dpr);
  g.drawPixmap(QPointF(micC.x() - 8, micC.y() - 8), mic);

  /* Five level bars. */
  qreal x = card.left() + 44;
  for (int i = 0; i < 5; ++i) {
    const qreal wave = 0.5 + 0.5 * qSin(phase_ * 0.35 + i * 1.1);
    qreal h = 4;
    if (!error) {
      const qreal lvl = shownLevel_ / 100.0;
      h = 4 + (hearing ? 16 : 6) * lvl * (0.55 + 0.45 * wave) + (state_ == Writing ? 4 * wave : 0);
    }
    h = qMin<qreal>(h, 20);
    g.setBrush(error ? withAlpha(danger, 120) : withAlpha(accent, hearing ? 255 : 150));
    g.drawRoundedRect(QRectF(x + i * 5.5, card.center().y() - h / 2, 3, h), 1.5, 1.5);
  }

  /* Status text (Regular weight; Bangla renders in Tiro Bangla). */
  QFont f = font();
  f.setPixelSize(13);
  f.setWeight(QFont::Normal);
  g.setFont(f);
  const QRect chip = chipRect();
  const int textLeft = int(card.left() + 44 + 30 + 6);
  int textRight = chip.left() - 8;
  if (!hint_.isEmpty()) {
    QFont hf = f;
    hf.setPixelSize(11);
    const int hw = QFontMetrics(hf).horizontalAdvance(hint_) + 4;
    g.setFont(hf);
    g.setPen(QColor(p.textMuted));
    g.drawText(QRect(textRight - hw, int(card.top()), hw, int(card.height())), Qt::AlignVCenter | Qt::AlignRight, hint_);
    textRight -= hw + 4;
    g.setFont(f);
  }
  g.setPen(error ? danger : QColor(p.text));
  const QRect textRect(textLeft, int(card.top()), qMax(10, textRight - textLeft), int(card.height()));
  g.drawText(textRect, Qt::AlignVCenter | Qt::AlignLeft,
             QFontMetrics(f).elidedText(text_, Qt::ElideRight, textRect.width()));

  /* Language chip. */
  const bool bn = !language_.startsWith(QLatin1String("en"));
  QPainterPath chipPath;
  chipPath.addRoundedRect(QRectF(chip).adjusted(0.5, 0.5, -0.5, -0.5), 12, 12);
  g.fillPath(chipPath, QColor(p.surfaceAlt));
  g.setBrush(Qt::NoBrush);
  g.setPen(QPen(QColor(p.border), 1));
  g.drawPath(chipPath);
  QFont cf = f;
  cf.setPixelSize(12);
  g.setFont(cf);
  g.setPen(QColor(p.text));
  g.drawText(chip, Qt::AlignCenter, bn ? QStringLiteral("বাংলা") : QStringLiteral("EN"));

  /* Stop button: red disc with a white rounded square. */
  const QRectF stop = QRectF(stopRect()).adjusted(2, 2, -2, -2);
  g.setPen(Qt::NoPen);
  g.setBrush(withAlpha(danger, error ? 40 : 30));
  g.drawEllipse(stop);
  g.setBrush(danger);
  const QPointF sc = stop.center();
  g.drawRoundedRect(QRectF(sc.x() - 5, sc.y() - 5, 10, 10), 2.5, 2.5);
}

void VoicePill::mousePressEvent(QMouseEvent *event) {
  if (event->button() != Qt::LeftButton) return;
  if (stopRect().adjusted(-3, -3, 3, 3).contains(event->pos())) {
    emit stopClicked();
    return;
  }
  if (chipRect().adjusted(-3, -4, 3, 4).contains(event->pos())) {
    emit languageClicked();
    return;
  }
  dragging_ = true;
  dragOffset_ = event->globalPos() - frameGeometry().topLeft();
}

void VoicePill::mouseMoveEvent(QMouseEvent *event) {
  if (!dragging_) return;
  move(event->globalPos() - dragOffset_);
  userMoved_ = true;
}

void VoicePill::mouseReleaseEvent(QMouseEvent *) {
  dragging_ = false;
}

bool VoicePill::nativeEvent(const QByteArray &eventType, void *message, long *result) {
#ifdef _WIN32
  if (eventType == "windows_generic_MSG" && message) {
    MSG *msg = static_cast<MSG *>(message);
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
