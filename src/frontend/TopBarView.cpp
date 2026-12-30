/*
 *  MatraKi Keyboard — the painted floating top bar (1.6.2)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */
#include "TopBarView.h"

#include <QEvent>
#include <QFontMetricsF>
#include <QHelpEvent>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QToolTip>
#include <QtMath>

#include "Appearance.h"
#include "MatraKiIcons.h"
#include "MatraKiLogo.h"
#include "OskPaint.h"
#include "ThemeManager.h"

using TopBarConfig::Show;

namespace {

bool hasBangla(const QString &s) {
  for (const QChar c : s)
    if (c.unicode() >= 0x0980 && c.unicode() <= 0x09FF) return true;
  return false;
}

/* Bangla always in Tiro Bangla Regular (never synthesised bold). */
QFont fontFor(const QString &text, qreal px) { return hasBangla(text) ? OskPaint::tiro(px) : OskPaint::ui(px); }

int glyphFor(const QString &id, bool paused) {
  if (id == QLatin1String("voice")) return MatraKiIcons::Mic;
  if (id == QLatin1String("pause")) return paused ? MatraKiIcons::Play : MatraKiIcons::Pause;
  if (id == QLatin1String("clip")) return MatraKiIcons::Clipboard;
  if (id == QLatin1String("osk")) return MatraKiIcons::KeyboardShow;
  if (id == QLatin1String("notes")) return MatraKiIcons::Notes;
  if (id == QLatin1String("settings")) return MatraKiIcons::Settings;
  if (id == QLatin1String("close")) return MatraKiIcons::Close;
  return MatraKiIcons::None;
}

bool isButton(const QString &id) { return glyphFor(id, false) != MatraKiIcons::None; }

QColor mixed(const QColor &a, const QColor &b, qreal t) {
  return QColor::fromRgbF(a.redF() * (1 - t) + b.redF() * t, a.greenF() * (1 - t) + b.greenF() * t,
                          a.blueF() * (1 - t) + b.blueF() * t, a.alphaF() * (1 - t) + b.alphaF() * t);
}

}  // namespace

/* ------------------------------------------------------------------ */

qreal BarModel::unit() const { return k_ * TopBarConfig::sizeById(cfg_.size).height / 26.0; }

bool BarModel::hasHoverItems() const {
  for (const TopBarConfig::Item &i : cfg_.items)
    if (i.show == Show::Hover && (i.id != QLatin1String("mode") || st_.modeAvailable)) return true;
  return false;
}

QString BarModel::modeText(bool vertical) const {
  QString ind = cfg_.indicator;
  if (vertical && ind == QLatin1String("pill")) ind = QStringLiteral("letter");
  if (st_.paused) return ind == QLatin1String("pill") ? QStringLiteral("বিরতি") : ind == QLatin1String("dot") ? QString() : QStringLiteral("⏸");
  if (ind == QLatin1String("short")) return st_.bangla ? QStringLiteral("বাং") : QStringLiteral("EN");
  if (ind == QLatin1String("letter")) return st_.bangla ? QStringLiteral("অ") : QStringLiteral("A");
  if (ind == QLatin1String("dot")) return QString();
  return st_.bangla ? QStringLiteral("বাংলা") : QStringLiteral("English");
}

qreal BarModel::itemWidth(const QString &id, bool vertical) const {
  const qreal u = unit();
  if (id == QLatin1String("menu")) {
    qreal w = 24 * u;
    if (st_.brandText && !vertical) w += QFontMetricsF(OskPaint::ui(13 * u)).horizontalAdvance(QStringLiteral("MatraKi")) + 8 * u;
    return w;
  }
  if (id == QLatin1String("mode")) {
    QString ind = cfg_.indicator;
    if (vertical && ind == QLatin1String("pill")) ind = QStringLiteral("letter");
    if (ind == QLatin1String("dot")) return 18 * u;
    if (ind == QLatin1String("letter")) return 26 * u;
    if (ind == QLatin1String("short")) return 40 * u;
    /* Wide enough for both words, so the bar does not jump on a switch. */
    const qreal bn = QFontMetricsF(OskPaint::tiro(13 * u)).horizontalAdvance(QStringLiteral("বাংলা"));
    const qreal en = QFontMetricsF(OskPaint::ui(12 * u)).horizontalAdvance(QStringLiteral("English"));
    return qMax(64 * u, qMax(bn, en) + 18 * u);
  }
  if (id == QLatin1String("layout")) {
    if (!cfg_.showLayoutName || vertical) return 34 * u;
    const QFont f = fontFor(st_.layoutName, 11 * u);
    const QFontMetricsF fm(f);
    const QString shown = fm.elidedText(st_.layoutName, Qt::ElideRight, 92 * u);
    return fm.horizontalAdvance(shown) + 8 * u + 18 * u;
  }
  qreal w = 26 * u;
  if (cfg_.labels) {
    const QString label = TopBarConfig::itemLabel(id);
    w += QFontMetricsF(OskPaint::tiro(11 * u)).horizontalAdvance(label) + 6 * u;
  }
  return w;
}

void BarModel::relayout() {
  if (!dirty_) return;
  dirty_ = false;
  slots_.clear();
  const qreal u = unit();
  const bool vertical = cfg_.vertical();
  const bool compact = cfg_.mode == QLatin1String("compact");
  const qreal e = compact ? qBound<qreal>(0.0, expand_, 1.0) : 1.0;
  const qreal mx = 4 * u, my = 3 * u, ih = 20 * u, sp = cfg_.spacing * u;
  QList<QPair<QString, qreal>> list;  // id, natural width
  for (const TopBarConfig::Item &i : cfg_.items) {
    if (i.show == Show::Hidden) continue;
    if (i.id == QLatin1String("mode") && !st_.modeAvailable) continue;
    list.append(qMakePair(i.id, itemWidth(i.id, vertical)));
  }
  if (vertical) {
    qreal iw = 26 * u;
    for (const auto &p : list) iw = qMax(iw, p.second);
    qreal y = mx, yFull = mx;
    bool first = true;
    for (const auto &p : list) {
      const TopBarConfig::Item *it = nullptr;
      for (const TopBarConfig::Item &i : cfg_.items)
        if (i.id == p.first) it = &i;
      const qreal f = (compact && it && it->show == Show::Hover) ? e : 1.0;
      const qreal gap = first ? 0 : sp + 2 * u;
      y += gap * f;
      yFull += gap;
      Slot s;
      s.id = p.first;
      s.full = QRectF(my, y, iw, ih);
      s.visible = QRectF(my, y, iw, ih * f);
      y += ih * f;
      yFull += ih;
      if (f > 0.001) first = false;
      slots_.append(s);
    }
    size_ = QSizeF(iw + 2 * my, y + mx);
    full_ = QSizeF(iw + 2 * my, yFull + mx);
    return;
  }
  qreal x = mx, xFull = mx;
  bool first = true;
  for (const auto &p : list) {
    const TopBarConfig::Item *it = nullptr;
    for (const TopBarConfig::Item &i : cfg_.items)
      if (i.id == p.first) it = &i;
    const qreal f = (compact && it && it->show == Show::Hover) ? e : 1.0;
    const qreal gap = first ? 0 : sp;
    x += gap * f;
    xFull += gap;
    Slot s;
    s.id = p.first;
    s.full = QRectF(x, my, p.second, ih);
    s.visible = QRectF(x, my, p.second * f, ih);
    x += p.second * f;
    xFull += p.second;
    if (f > 0.001) first = false;
    slots_.append(s);
  }
  const qreal h = ih + 2 * my;
  size_ = QSizeF(qMax(x + mx, h), h);
  full_ = QSizeF(qMax(xFull + mx, h), h);
}

QSize BarModel::size() {
  relayout();
  return QSize(qCeil(size_.width() - 0.01), qCeil(size_.height() - 0.01));
}

QSize BarModel::fullSize() {
  relayout();
  return QSize(qCeil(full_.width() - 0.01), qCeil(full_.height() - 0.01));
}

const QList<BarModel::Slot> &BarModel::layoutSlots() {
  relayout();
  return slots_;
}

QRect BarModel::itemRect(const QString &id) {
  for (const Slot &s : layoutSlots())
    if (s.id == id) return s.visible.toAlignedRect();
  return QRect();
}

QString BarModel::itemAt(const QPointF &p) {
  for (const Slot &s : layoutSlots())
    if (s.visible.width() > 2 && s.visible.height() > 2 && s.visible.contains(p)) return s.id;
  return QString();
}

QString BarModel::tooltipFor(const QString &id) const {
  if (id == QLatin1String("voice")) return QStringLiteral("ভয়েস টাইপিং — কার্সরে সরাসরি লেখা");
  if (id == QLatin1String("mode")) {
    if (st_.paused) return QStringLiteral("মাত্রা-কী বিরতিতে — ⏵ বোতামে আবার চালু");
    return st_.bangla ? QStringLiteral("এখন বাংলা — ক্লিক বা %1 চাপলে English · ডান-ক্লিকে লেআউট").arg(st_.shortcut)
                      : QStringLiteral("এখন English — ক্লিক বা %1 চাপলে বাংলা · ডান-ক্লিকে লেআউট").arg(st_.shortcut);
  }
  if (id == QLatin1String("layout")) return QStringLiteral("কীবোর্ড লেআউট: %1").arg(st_.layoutName);
  if (id == QLatin1String("pause")) return QStringLiteral("মাত্রা-কী সাময়িক বন্ধ / চালু (সব কী সরাসরি যাবে)");
  if (id == QLatin1String("clip")) return QStringLiteral("ক্লিপবোর্ড ইতিহাস");
  if (id == QLatin1String("osk")) return QStringLiteral("অন-স্ক্রিন কীবোর্ড");
  if (id == QLatin1String("notes")) return QStringLiteral("ভয়েস নোটপ্যাড");
  if (id == QLatin1String("settings")) return QStringLiteral("সেটিংস");
  if (id == QLatin1String("close")) return QStringLiteral("মাত্রা-কী বন্ধ করুন");
  if (id == QLatin1String("menu"))
    return cfg_.locked ? QStringLiteral("মেনু (অবস্থান লক করা) · ডান-ক্লিকে টপবারের আকার, থিম, মোড")
                       : QStringLiteral("মেনু — টেনে টপবার সরান · ডান-ক্লিকে আকার, থিম, মোড");
  return QString();
}

BarModel::Colors BarModel::colors() const {
  Colors c;
  const MatraKiPalette p = ThemeManager::instance().palette();
  c.danger = QColor(p.danger);
  c.brand = QColor(p.brand);
  c.brandDot = QColor(p.danger);
  const OskTheme::Theme *t = TopBarConfig::resolveTheme(cfg_.theme, oskTheme_, dark_);
  if (t) {
    const TopBarConfig::Colors k = TopBarConfig::colorsFor(*t, cfg_.accent);
    c.bgTop = QColor::fromRgba(k.bgTop);
    c.bgBottom = QColor::fromRgba(k.bgBottom);
    c.wash = QColor::fromRgba(k.wash);
    c.border = QColor::fromRgba(k.border);
    c.border.setAlpha(qMin(255, c.border.alpha() + 40));
    c.fg = QColor::fromRgba(k.fg);
    c.text = c.fg;
    c.muted = QColor::fromRgba(k.muted);
    c.hover = QColor::fromRgba(k.hover);
    c.pressed = c.hover;
    c.pressed.setAlpha(qMin(255, c.hover.alpha() * 2));
    c.closeHover = QColor(p.danger);
    c.closeHover.setAlpha(60);
    c.accent = QColor::fromRgba(k.accent);
    c.onAccent = QColor::fromRgba(k.onAccent);
    c.chip = QColor::fromRgba(k.chip);
    c.chipText = QColor::fromRgba(k.chipText);
    c.chipBorder = QColor::fromRgba(t->border);
    c.pillOff = QColor::fromRgba(t->keyAlt);
    c.pillOffText = QColor::fromRgba(TopBarConfig::readableOn(*t, t->keyAlt, {t->text, 0xFF111111, 0xFFFFFFFF}, 4.5));
    return c;
  }
  /* Classic: the app's own palette (plus the 1.6.0 custom background). */
  const Appearance::Style look = Appearance::load();
  QColor bg(p.surface);
  bool darkBg = p.dark;
  if (!look.background.isEmpty() && QColor(look.background).isValid()) {
    bg = QColor(look.background);
    darkBg = bg.lightness() < 128;
  }
  c.bgTop = c.bgBottom = bg;
  c.border = (bg == QColor(p.surface)) ? QColor(p.border) : QColor(darkBg ? QStringLiteral("#30363D") : QStringLiteral("#D6D9DE"));
  c.fg = (bg == QColor(p.surface)) ? QColor(p.icon) : QColor(darkBg ? QStringLiteral("#E6EDF3") : QStringLiteral("#3B3B3B"));
  c.text = (bg == QColor(p.surface)) ? QColor(p.text) : QColor(darkBg ? QStringLiteral("#E6EDF3") : QStringLiteral("#1A1A1A"));
  c.muted = QColor(p.textMuted);
  c.hover = QColor(darkBg ? QStringLiteral("#3A3A3A") : QStringLiteral("#F0F0F0"));
  c.pressed = QColor(p.surfaceAlt);
  c.closeHover = QColor(p.dangerSoft);
  QString acc = cfg_.accent;
  if (acc.isEmpty()) acc = look.accent;
  c.accent = acc.isEmpty() || !QColor(acc).isValid() ? QColor(p.accent) : QColor(acc);
  c.onAccent = Appearance::contrastOn(c.accent);
  c.chip = QColor(p.surfaceAlt);
  c.chipText = c.text;
  c.chipBorder = c.border;
  c.pillOff = QColor(darkBg ? QStringLiteral("#2C3033") : QStringLiteral("#E8EAED"));
  c.pillOffText = c.text;
  return c;
}

QPixmap BarModel::icon(int glyph, const QColor &c, qreal px) {
  const QString key = QStringLiteral("%1|%2|%3|%4").arg(glyph).arg(c.rgba()).arg(px, 0, 'f', 2).arg(dpr_, 0, 'f', 2);
  auto it = icons_.constFind(key);
  if (it != icons_.constEnd()) return it.value();
  if (icons_.size() > 160) icons_.clear();
  const QPixmap pm = MatraKiIcons::pixmap(static_cast<MatraKiIcons::Glyph>(glyph), c, px, dpr_);
  icons_.insert(key, pm);
  return pm;
}

const QPixmap &BarModel::background(const QSize &full, qreal radius, const Colors &c) {
  const QString key = QStringLiteral("%1x%2|%3|%4|%5|%6|%7|%8")
                          .arg(full.width()).arg(full.height()).arg(radius, 0, 'f', 1).arg(dpr_, 0, 'f', 2)
                          .arg(cfg_.theme, oskTheme_).arg(dark_).arg(c.bgTop.rgba() ^ (c.bgBottom.rgba() << 1));
  if (key == bgKey_ && !bg_.isNull()) return bg_;
  bgKey_ = key;
  bg_ = QPixmap(full * dpr_);
  bg_.setDevicePixelRatio(dpr_);
  bg_.fill(Qt::transparent);
  QPainter g(&bg_);
  g.setRenderHint(QPainter::Antialiasing);
  const QRectF r(QPointF(0, 0), QSizeF(full));
  QPainterPath clip;
  clip.addRoundedRect(r.adjusted(0.5, 0.5, -0.5, -0.5), radius, radius);
  const OskTheme::Theme *t = TopBarConfig::resolveTheme(cfg_.theme, oskTheme_, dark_);
  if (t) {
    OskPaint::background(g, r, *t, clip);
    if (c.wash.alpha() > 0) g.fillPath(clip, c.wash);
  } else {
    g.fillPath(clip, c.bgTop);
  }
  return bg_;
}

void BarModel::paint(QPainter &g) {
  relayout();
  const Colors c = colors();
  const qreal u = unit();
  g.setRenderHint(QPainter::Antialiasing);
  g.setRenderHint(QPainter::SmoothPixmapTransform);
  const QSizeF now = size_;
  const qreal radius = qMin(cfg_.radius * u, qMin(now.width(), now.height()) / 2.0);
  /* The background is cached at the fully open size and clipped to the
     current one, so opening the hover tools repaints no art. */
  const QSize full = fullSize();
  const QPixmap &bg = background(full, radius, c);
  QPainterPath shape;
  shape.addRoundedRect(QRectF(QPointF(0, 0), now).adjusted(0.5, 0.5, -0.5, -0.5), radius, radius);
  g.save();
  g.setClipPath(shape);
  if (TopBarConfig::resolveTheme(cfg_.theme, oskTheme_, dark_)) {
    g.drawPixmap(0, 0, bg);
  } else {
    g.fillPath(shape, c.bgTop);
  }
  g.restore();
  g.setPen(QPen(c.border, 1));
  g.setBrush(Qt::NoBrush);
  g.drawPath(shape);
  for (const Slot &s : slots_) {
    if (s.visible.width() < 0.5 || s.visible.height() < 0.5) continue;
    g.save();
    g.setClipRect(s.visible.adjusted(-0.5, -0.5, 0.5, 0.5));
    paintItem(g, s, c);
    g.restore();
  }
}

void BarModel::paintItem(QPainter &g, const Slot &s, const Colors &c) {
  const qreal u = unit();
  const QRectF r = s.full;
  const bool vertical = cfg_.vertical();
  const bool hov = hover_ == s.id, prs = pressed_ == s.id;
  const qreal br = qMin(6 * u, r.height() / 2);
  auto hoverBg = [&](const QColor &col) {
    g.setPen(Qt::NoPen);
    g.setBrush(col);
    g.drawRoundedRect(r, br, br);
  };
  if (isButton(s.id)) {
    const bool voiceOn = s.id == QLatin1String("voice") && st_.voiceActive;
    if (voiceOn) {
      QColor bg = c.danger;
      bg.setAlpha(st_.pulse ? 46 : 22);
      hoverBg(bg);
    } else if (prs) {
      hoverBg(c.pressed);
    } else if (hov) {
      hoverBg(s.id == QLatin1String("close") ? c.closeHover : c.hover);
    }
    QColor col = c.fg;
    if (voiceOn || (s.id == QLatin1String("pause") && st_.paused)) col = c.danger;
    const qreal px = (s.id == QLatin1String("close") ? 14 : 16) * u;
    const QPixmap pm = icon(glyphFor(s.id, st_.paused), col, px);
    const qreal iconBox = 26 * u;
    const QRectF ib(r.left() + (iconBox - px) / 2, r.top() + (r.height() - px) / 2, px, px);
    if (cfg_.labels && !vertical) {
      g.drawPixmap(ib, pm, QRectF(QPointF(0, 0), pm.size()));
      const QString label = TopBarConfig::itemLabel(s.id);
      g.setFont(OskPaint::tiro(11 * u));
      g.setPen(c.text);
      g.drawText(QRectF(r.left() + iconBox - 2 * u, r.top(), r.width() - iconBox + 2 * u, r.height()),
                 Qt::AlignLeft | Qt::AlignVCenter, label);
    } else if (cfg_.labels && vertical) {
      g.drawPixmap(QRectF(r.left() + 4 * u, ib.top(), px, px), pm, QRectF(QPointF(0, 0), pm.size()));
      g.setFont(OskPaint::tiro(11 * u));
      g.setPen(c.text);
      g.drawText(QRectF(r.left() + 4 * u + px + 4 * u, r.top(), r.width() - px - 8 * u, r.height()), Qt::AlignLeft | Qt::AlignVCenter,
                 TopBarConfig::itemLabel(s.id));
    } else {
      const QRectF cb(r.center().x() - px / 2, r.center().y() - px / 2, px, px);
      g.drawPixmap(cb, pm, QRectF(QPointF(0, 0), pm.size()));
    }
    return;
  }
  if (s.id == QLatin1String("mode")) {
    const bool on = st_.bangla && !st_.paused;
    QColor bg = on ? c.accent : c.pillOff;
    if (hov) bg = on ? bg.darker(112) : mixed(bg, c.fg, 0.12);
    const qreal rr = qMin(qMin(cfg_.radius, 10) * u, r.height() / 2);
    QString ind = cfg_.indicator;
    if (vertical && ind == QLatin1String("pill")) ind = QStringLiteral("letter");
    if (ind == QLatin1String("dot")) {
      const qreal d = 10 * u;
      g.setPen(QPen(c.border, 1));
      g.setBrush(on ? c.accent : c.pillOff);
      g.drawEllipse(QRectF(r.center().x() - d / 2, r.center().y() - d / 2, d, d));
      return;
    }
    g.setPen(Qt::NoPen);
    g.setBrush(bg);
    g.drawRoundedRect(r, rr, rr);
    const QString text = modeText(vertical);
    const bool bn = hasBangla(text);
    g.setFont(bn ? OskPaint::tiro(13 * u) : OskPaint::ui(12 * u));
    g.setPen(on ? c.onAccent : (st_.paused ? c.muted : c.pillOffText));
    g.drawText(r, Qt::AlignCenter, text);
    return;
  }
  if (s.id == QLatin1String("layout")) {
    QColor bg = c.chip;
    if (hov) bg = mixed(bg, c.fg, 0.10);
    g.setPen(QPen(c.chipBorder, 1));
    g.setBrush(bg);
    g.drawRoundedRect(r.adjusted(0.5, 0.5, -0.5, -0.5), br, br);
    const qreal chev = 9 * u;
    const QPixmap cv = icon(MatraKiIcons::ChevronDown, c.chipText, chev);
    if (!cfg_.showLayoutName || vertical) {
      const qreal px = 14 * u;
      const QPixmap kb = icon(MatraKiIcons::Keyboard, c.chipText, px);
      g.drawPixmap(QRectF(r.left() + 5 * u, r.center().y() - px / 2, px, px), kb, QRectF(QPointF(0, 0), kb.size()));
      g.drawPixmap(QRectF(r.right() - chev - 5 * u, r.center().y() - chev / 2, chev, chev), cv, QRectF(QPointF(0, 0), cv.size()));
      return;
    }
    const QFont f = fontFor(st_.layoutName, 11 * u);
    const QFontMetricsF fm(f);
    const QString shown = fm.elidedText(st_.layoutName, Qt::ElideRight, 92 * u);
    g.setFont(f);
    g.setPen(c.chipText);
    g.drawText(QRectF(r.left() + 6 * u, r.top(), r.width() - 6 * u - chev - 8 * u, r.height()), Qt::AlignLeft | Qt::AlignVCenter, shown);
    g.drawPixmap(QRectF(r.right() - chev - 6 * u, r.center().y() - chev / 2, chev, chev), cv, QRectF(QPointF(0, 0), cv.size()));
    return;
  }
  if (s.id == QLatin1String("menu")) {
    if (prs || hov) hoverBg(prs ? c.pressed : c.hover);
    const qreal px = 17 * u;
    const QString key = QStringLiteral("logo|%1|%2|%3").arg(px, 0, 'f', 2).arg(dpr_, 0, 'f', 2).arg(c.brand.rgba());
    QPixmap logo = icons_.value(key);
    if (logo.isNull()) {
      logo = MatraKiLogo::render(px, c.brand, c.brandDot, QColor(), 0, dpr_);
      icons_.insert(key, logo);
    }
    const qreal lx = r.left() + (24 * u - px) / 2;
    g.drawPixmap(QRectF(vertical ? r.center().x() - px / 2 : lx, r.center().y() - px / 2, px, px), logo,
                 QRectF(QPointF(0, 0), logo.size()));
    if (st_.brandText && !vertical) {
      g.setFont(OskPaint::ui(13 * u));
      g.setPen(c.text);
      g.drawText(QRectF(r.left() + 24 * u, r.top(), r.width() - 24 * u, r.height()), Qt::AlignLeft | Qt::AlignVCenter,
                 QStringLiteral("MatraKi"));
    }
  }
}

QPixmap BarModel::render() {
  const QSize s = size();
  QPixmap pm(s * dpr_);
  pm.setDevicePixelRatio(dpr_);
  pm.fill(Qt::transparent);
  QPainter g(&pm);
  paint(g);
  return pm;
}

/* ------------------------------------------------------------------ */

BarView::BarView(QWidget *parent) : QWidget(parent) {
  setAttribute(Qt::WA_TranslucentBackground);
  setMouseTracking(true);
  setCursor(Qt::ArrowCursor);
}

void BarView::refresh() {
  const QSize s = model_.size();
  if (size() != s || minimumSize() != s || maximumSize() != s) setFixedSize(s);
  update();
}

void BarView::paintEvent(QPaintEvent *) {
  QPainter g(this);
  model_.paint(g);
}

void BarView::mouseMoveEvent(QMouseEvent *e) {
  if (!interactive_) return QWidget::mouseMoveEvent(e);
  const QString id = model_.itemAt(e->pos());
  model_.setHover(id);
  setCursor(id.isEmpty() || id == QLatin1String("menu") ? Qt::ArrowCursor : Qt::PointingHandCursor);
  update();
  e->accept();
}

void BarView::mousePressEvent(QMouseEvent *e) {
  if (!interactive_ || e->button() != Qt::LeftButton) return QWidget::mousePressEvent(e);
  pressed_ = model_.itemAt(e->pos());
  model_.setPressed(pressed_);
  update();
  e->accept();
}

void BarView::mouseReleaseEvent(QMouseEvent *e) {
  if (!interactive_ || e->button() != Qt::LeftButton) return QWidget::mouseReleaseEvent(e);
  const QString id = model_.itemAt(e->pos());
  const QString was = pressed_;
  pressed_.clear();
  model_.setPressed(QString());
  update();
  if (!was.isEmpty() && was == id && was != QLatin1String("menu")) emit clicked(id);
  e->accept();
}

void BarView::leaveEvent(QEvent *e) {
  model_.setHover(QString());
  model_.setPressed(QString());
  pressed_.clear();
  update();
  QWidget::leaveEvent(e);
}

bool BarView::event(QEvent *e) {
  if (e->type() == QEvent::ToolTip && interactive_) {
    auto *he = static_cast<QHelpEvent *>(e);
    const QString id = model_.itemAt(he->pos());
    const QString tip = model_.tooltipFor(id);
    if (tip.isEmpty()) QToolTip::hideText();
    else QToolTip::showText(he->globalPos(), tip, this, model_.itemRect(id));
    return true;
  }
  return QWidget::event(e);
}
