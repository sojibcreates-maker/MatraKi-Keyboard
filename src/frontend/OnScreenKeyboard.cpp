/*
 *  MatraKi Keyboard — on-screen keyboard (1.6.0, redesigned in 1.6.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "OnScreenKeyboard.h"

#include <QFile>
#include <QFontMetricsF>
#include <QGuiApplication>
#include <QJsonDocument>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QScreen>
#include <QTimer>

#include "Appearance.h"
#include "FileSystem.h"
#include "LayoutJson.h"
#include "ThemeManager.h"
#include "VoiceSettings.h"
#include "WinIntegration.h"

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#endif

using OskPaint::Icon;

namespace {
constexpr unsigned kVkBack = 0x08, kVkTab = 0x09, kVkEnter = 0x0D, kVkSpace = 0x20, kVkLeft = 0x25,
                   kVkRight = 0x27, kVkShift = 0x10, kVkCaps = 0x14, kVkAltGr = 0xA5, kVkLang = 0xFFFF;

QColor argb(QRgb c) { return QColor::fromRgba(c); }

QColor withAlpha(QColor c, int a) {
  c.setAlpha(a);
  return c;
}

/* Hover tint that works on light and dark faces. */
QColor hoverTint(const QColor &face) {
  return face.lightness() > 140 ? QColor(0, 0, 0, 18) : QColor(255, 255, 255, 26);
}

QJsonObject readLayout(const QString &fileOrPath) {
  QString path = fileOrPath;
  if (!path.contains(QLatin1Char('/')) && !path.contains(QLatin1Char('\\')))
    path = LayoutsFilePath() + QStringLiteral("/") + fileOrPath + QStringLiteral(".json");
  QFile f(path);
  if (!f.open(QIODevice::ReadOnly) || f.size() > 4 * 1024 * 1024) return QJsonObject();
  return QJsonDocument::fromJson(f.readAll()).object();
}

bool appIsDark() { return ThemeManager::instance().palette().dark; }
}  // namespace

QString OnScreenKeyboard::layoutNameFor(const QString &id) {
  const OskLayouts::Info *info = OskLayouts::byId(id);
  if (!info || info->kind == OskLayouts::Kind::English) return QString();
  if (info->kind == OskLayouts::Kind::Phonetic) return QStringLiteral("Avro Phonetic");
  return readLayout(info->file).value(QStringLiteral("info")).toObject().value(QStringLiteral("layout")).toObject().value(QStringLiteral("name")).toString();
}

/* ------------------------------------------------------------------ */
/*  KeyboardView                                                       */
/* ------------------------------------------------------------------ */

KeyboardView::KeyboardView(QWidget *parent) : QWidget(parent), theme_(OskTheme::all().first()) {
  setMouseTracking(true);
  setFocusPolicy(Qt::NoFocus);
  setAttribute(Qt::WA_TranslucentBackground);
  info_ = OskLayouts::builtins().first();
  build();
}

void KeyboardView::build() {
  keys_.clear();
  auto action = [this](unsigned vk, Kind kind, qreal units, int row, Icon icon, const QString &label = QString()) {
    Key k;
    k.vk = vk;
    k.kind = kind;
    k.units = units;
    k.row = row;
    k.icon = icon;
    k.label = label;
    keys_ << k;
  };
  const QList<LayoutJson::PhysKey> &phys = LayoutJson::keys();
  for (int row = 0; row < 4; ++row) {
    if (row == 1) action(kVkTab, Action, 1.5, 1, Icon::Tab);
    if (row == 2) action(kVkCaps, CapsKey, 1.8, 2, Icon::Caps);
    if (row == 3) action(kVkShift, ShiftKey, 2.3, 3, Icon::Shift);
    for (const LayoutJson::PhysKey &p : phys) {
      if (p.row != row) continue;
      Key k;
      k.vk = p.vk;
      k.normal = p.normal;
      k.shifted = p.shifted;
      k.row = row;
      k.units = (p.vk == 0xDC) ? 1.5 : 1.0;
      keys_ << k;
    }
    if (row == 0) action(kVkBack, Action, 2.0, 0, Icon::Backspace);
    if (row == 2) action(kVkEnter, Enter, 2.2, 2, Icon::Enter);
    if (row == 3) action(kVkShift, ShiftKey, 2.7, 3, Icon::Shift);
  }
  action(kVkLang, Lang, 2.2, 4, Icon::Globe);
  action(kVkAltGr, AltGrKey, 1.6, 4, Icon::Close, QStringLiteral("AltGr"));
  action(kVkSpace, Space, 8.0, 4, Icon::Close);
  action(kVkLeft, Action, 1.6, 4, Icon::Left);
  action(kVkRight, Action, 1.6, 4, Icon::Right);
  relayout();
}

void KeyboardView::relayout() {
  const qreal W = width(), H = height();
  if (W <= 0 || H <= 0) return;
  /* Keep the keys' proportions: letterbox instead of stretching. */
  qreal kw = W, kh = W / kAspect;
  if (kh > H) {
    kh = H;
    kw = H * kAspect;
  }
  const qreal x0 = (W - kw) / 2, y0 = (H - kh) / 2;
  const qreal unit = kw / 15.0;
  rowH_ = kh / 5.0;
  const qreal gap = qMax<qreal>(2.0, unit * 0.09);
  for (int r = 0; r <= 4; ++r) {
    qreal total = 0;
    for (const Key &k : keys_)
      if (k.row == r) total += k.units;
    const qreal scale = total > 0 ? 15.0 / total : 1.0;
    qreal x = 0;
    for (Key &k : keys_) {
      if (k.row != r) continue;
      const qreal w = k.units * scale * unit;
      k.rect = QRectF(x0 + x + gap / 2, y0 + r * rowH_ + gap / 2, w - gap, rowH_ - gap);
      x += w;
    }
  }
  invalidate();
}

void KeyboardView::resizeEvent(QResizeEvent *) { relayout(); }

void KeyboardView::invalidate() {
  cacheKey_.clear();
  update();
}

void KeyboardView::setLayoutInfo(const OskLayouts::Info &info, const QJsonObject &root) {
  info_ = info;
  layout_ = root;
  if (info_.kind != OskLayouts::Kind::Fixed) altGr_ = false;
  invalidate();
}

void KeyboardView::setLayout(const QJsonObject &root) {
  if (root.isEmpty() || LayoutJson::isPhonetic(root)) {
    setLayoutInfo(OskLayouts::builtins().first(), QJsonObject());
    return;
  }
  const QString name =
      root.value(QStringLiteral("info")).toObject().value(QStringLiteral("layout")).toObject().value(QStringLiteral("name")).toString();
  OskLayouts::Info info;
  info.id = QStringLiteral("custom:") + name;
  info.bn = info.en = name;
  info.kind = OskLayouts::Kind::Fixed;
  for (const OskLayouts::Info &b : OskLayouts::builtins())
    if (b.en == name || b.file == name) info = b;
  setLayoutInfo(info, root);
}

void KeyboardView::setBangla(bool on) {
  bangla_ = on;
  invalidate();
}

void KeyboardView::setTheme(const OskTheme::Theme &t, OskTheme::Shape s) {
  theme_ = t;
  shape_ = s;
  invalidate();
}

void KeyboardView::setShift(bool on) {
  shift_ = on;
  invalidate();
}

void KeyboardView::setAltGr(bool on) {
  altGr_ = on && info_.kind == OskLayouts::Kind::Fixed;
  invalidate();
}

void KeyboardView::setCaps(bool on) {
  caps_ = on;
  invalidate();
}

void KeyboardView::setPressed(unsigned int vk, bool down) {
  if (vk == 0xA0 || vk == 0xA1) vk = kVkShift;
  if (vk == 0xA4 || vk == 0x12) return;  // plain Alt
  if (down) physical_.insert(vk);
  else physical_.remove(vk);
  if (vk == kVkShift && physShift_ != down) {
    physShift_ = down;
    invalidate();
    return;
  }
  if (vk == kVkAltGr && physAltGr_ != down) {
    physAltGr_ = down;
    invalidate();
    return;
  }
  for (int i = 0; i < keys_.size(); ++i)
    if (keys_[i].vk == vk) updateKey(i);
}

void KeyboardView::updateKey(int i) {
  if (i < 0 || i >= keys_.size()) return;
  update(keys_[i].rect.adjusted(-2, -2, 2, rowH_ * 0.08 + 2).toAlignedRect());
}

bool KeyboardView::isLit(int i) const {
  const Key &k = keys_[i];
  return physical_.contains(k.vk) || i == down_;
}

QString KeyboardView::cacheKey() const {
  return QStringLiteral("%1|%2|%3|%4|%5|%6|%7|%8|%9")
      .arg(QString::fromLatin1(theme_.id))
      .arg(int(shape_))
      .arg(info_.id)
      .arg(bangla_)
      .arg(shift())
      .arg(altGr())
      .arg(caps_)
      .arg(width() * 10000 + height())
      .arg(devicePixelRatioF());
}

void KeyboardView::drawKey(QPainter &g, int i, bool lit) const {
  const Key &k = keys_[i];
  const OskTheme::Theme &t = theme_;
  const bool accentKey = k.kind == Enter || k.kind == Lang;
  QColor face = argb(k.kind == Char || k.kind == Space ? t.key : t.keyAlt);
  QColor fg = argb(t.text);
  QColor sub = argb(t.sub);
  if (accentKey) {
    face = argb(t.accent);
    fg = sub = argb(t.onAccent);
  }
  const bool on = (k.kind == ShiftKey && (shift_ || physShift_)) || (k.kind == CapsKey && caps_) ||
                  (k.kind == AltGrKey && (altGr_ || physAltGr_) && kind() == OskLayouts::Kind::Fixed);
  if (lit || on) {
    face = accentKey ? argb(t.accent).darker(118) : argb(t.accent);
    if (on && !lit && !accentKey) face = withAlpha(argb(t.accent), 255);
    fg = sub = argb(t.onAccent);
  }
  OskPaint::keyCap(g, k.rect, shape_, face, argb(t.border), argb(t.shadow), lit);
  const QRectF r = lit ? k.rect.translated(0, k.rect.height() * 0.025) : k.rect;
  const qreal h = r.height();
  switch (k.kind) {
    case Char: {
      const OskLayouts::Glyphs gl = OskLayouts::glyphs(kind(), layout_, k.normal, k.shifted, shift(), altGr());
      const bool cut = shape_ == OskTheme::Shape::Cut;
      const qreal cutW = cut ? qMin(r.width(), h) * 0.26 : 0;
      if (!gl.corner.isEmpty()) {
        const QRectF sb(r.right() - r.width() * 0.46 - cutW * 0.55, r.top() + h * 0.05, r.width() * 0.42, h * 0.32);
        const QFont sf = gl.cornerIsBangla ? OskPaint::tiro(h * 0.31) : OskPaint::ui(h * 0.23);
        QFontMetricsF fm(sf);
        /* right-aligned on its ink */
        QRectF ink = fm.tightBoundingRect(gl.corner);
        QFont f = sf;
        if (ink.width() > sb.width()) {
          f.setPixelSize(qMax(6, int(sf.pixelSize() * sb.width() / ink.width())));
          ink = QFontMetricsF(f).tightBoundingRect(gl.corner);
        }
        g.setFont(f);
        g.setPen(sub);
        g.drawText(QPointF(sb.right() - ink.right(), sb.center().y() - (ink.top() + ink.height() / 2)), gl.corner);
      }
      QColor bigC = fg;
      if (gl.empty) bigC.setAlpha(80);
      const QRectF bb = gl.corner.isEmpty() ? r : r.adjusted(0, h * 0.14, 0, -h * 0.02);
      const QFont bf = gl.bigIsBangla ? OskPaint::tiro(h * 0.66)
                                      : (gl.big.size() > 2 ? OskPaint::ui(h * 0.22) : OskPaint::ui(h * 0.4));
      OskPaint::glyphCentered(g, gl.big, bb.adjusted(r.width() * 0.04, 0, -r.width() * 0.04, 0), bf, bigC);
      break;
    }
    case Space: {
      const QString name = bangla_ ? info_.bn : QStringLiteral("English");
      QColor c = sub;
      OskPaint::glyphCentered(g, QStringLiteral("মাত্রা-কী · ") + name, r.adjusted(h * 0.3, 0, -h * 0.3, -h * 0.04),
                              OskPaint::tiro(h * 0.3), c);
      /* corner handle line, like the phone keyboard */
      QColor bar = argb(t.accent);
      bar.setAlpha(lit ? 0 : 200);
      const qreal bw = qMin(r.width() * 0.1, h * 1.2);
      g.setPen(QPen(bar, qMax<qreal>(1.5, h * 0.05), Qt::SolidLine, Qt::RoundCap));
      g.drawLine(QPointF(r.center().x() - bw / 2, r.bottom() - h * 0.14), QPointF(r.center().x() + bw / 2, r.bottom() - h * 0.14));
      break;
    }
    case Lang: {
      const qreal ic = h * 0.42;
      const QString lbl = bangla_ ? QStringLiteral("বাংলা") : QStringLiteral("English");
      const QFont f = bangla_ ? OskPaint::tiro(h * 0.27) : OskPaint::ui(h * 0.24);
      const qreal tw = QFontMetricsF(f).horizontalAdvance(lbl);
      const qreal total = ic + h * 0.12 + tw;
      if (total < r.width() * 0.9) {
        const qreal x = r.center().x() - total / 2;
        OskPaint::icon(g, Icon::Globe, QRectF(x, r.center().y() - ic / 2, ic, ic), fg);
        OskPaint::glyphCentered(g, lbl, QRectF(x + ic + h * 0.12, r.top(), tw + 2, h), f, fg);
      } else {
        OskPaint::icon(g, Icon::Globe, QRectF(r.center().x() - ic / 2, r.center().y() - ic / 2, ic, ic), fg);
      }
      break;
    }
    case AltGrKey: {
      QColor c = fg;
      if (kind() != OskLayouts::Kind::Fixed) c.setAlpha(70);
      OskPaint::glyphCentered(g, k.label, r, OskPaint::ui(h * 0.24), c);
      break;
    }
    default: {
      Icon ic = k.icon;
      if (k.kind == ShiftKey && (shift_ || physShift_)) ic = Icon::ShiftOn;
      const qreal s = qMin(h * 0.5, r.width() * 0.6);
      OskPaint::icon(g, ic, QRectF(r.center().x() - s / 2, r.center().y() - s / 2, s, s), fg);
      break;
    }
  }
}

void KeyboardView::paintEvent(QPaintEvent *) {
  const QString key = cacheKey();
  const qreal dpr = devicePixelRatioF();
  if (key != cacheKey_ || cache_.size() != size() * dpr) {
    cache_ = QPixmap(size() * dpr);
    cache_.setDevicePixelRatio(dpr);
    cache_.fill(Qt::transparent);
    QPainter c(&cache_);
    c.setRenderHint(QPainter::Antialiasing);
    c.setRenderHint(QPainter::TextAntialiasing);
    for (int i = 0; i < keys_.size(); ++i) drawKey(c, i, false);
    cacheKey_ = key;
  }
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);
  g.setRenderHint(QPainter::TextAntialiasing);
  g.drawPixmap(0, 0, cache_);
  for (int i = 0; i < keys_.size(); ++i) {
    if (isLit(i)) {
      drawKey(g, i, true);
    } else if (i == hover_ && interactive_) {
      const Key &k = keys_[i];
      g.fillPath(OskPaint::keyPath(k.rect, shape_), hoverTint(argb(k.kind == Char ? theme_.key : theme_.keyAlt)));
    }
  }
}

int KeyboardView::keyAt(const QPoint &p) const {
  for (int i = 0; i < keys_.size(); ++i)
    if (keys_[i].rect.adjusted(-2, -2, 2, 2).contains(p)) return i;
  return -1;
}

void KeyboardView::mousePressEvent(QMouseEvent *e) {
  if (!interactive_ || e->button() != Qt::LeftButton) return;
  const int i = keyAt(e->pos());
  if (i < 0) return;
  down_ = i;
  updateKey(i);
  const Key &k = keys_[i];
  switch (k.kind) {
    case ShiftKey: setShift(!shift_); return;
    case AltGrKey: setAltGr(!altGr_); return;
    case CapsKey:
      setCaps(!caps_);
      return;
    case Lang: emit languageClicked(); return;
    default: break;
  }
  QString text;
  if (k.kind == Char && altGr()) {
    text = LayoutJson::value(layout_, shift() ? k.shifted : k.normal, LayoutJson::Mod::AltGr);
    if (text.isEmpty()) return;
  }
  emit keyClicked(k.vk, shift(), text);
  /* One-shot Shift / AltGr, like a phone keyboard. */
  if (shift_ && k.kind == Char) setShift(false);
  if (altGr_ && k.kind == Char) setAltGr(false);
}

void KeyboardView::mouseReleaseEvent(QMouseEvent *) {
  if (down_ >= 0) {
    const int i = down_;
    down_ = -1;
    updateKey(i);
  }
}

void KeyboardView::mouseMoveEvent(QMouseEvent *e) {
  const int i = keyAt(e->pos());
  if (i != hover_) {
    const int old = hover_;
    hover_ = i;
    updateKey(old);
    updateKey(i);
  }
}

void KeyboardView::leaveEvent(QEvent *) {
  const int old = hover_;
  hover_ = -1;
  updateKey(old);
}

/* ------------------------------------------------------------------ */
/*  OskPicker                                                          */
/* ------------------------------------------------------------------ */

OskPicker::OskPicker(Mode mode, QWidget *parent) : QWidget(parent), mode_(mode), chrome_(OskTheme::all().first()) {
  setMouseTracking(true);
  setFocusPolicy(Qt::NoFocus);
  setAttribute(Qt::WA_TranslucentBackground);
  label_ = argb(chrome_.head);
}

void OskPicker::setMode(Mode m) {
  mode_ = m;
  laidFor_ = QSize();
  update();
}

void OskPicker::setCurrent(const QString &themeId, const QString &shapeId, const QString &layoutId) {
  theme_ = themeId;
  shape_ = shapeId;
  layout_ = layoutId;
  update();
}

void OskPicker::setChrome(const OskTheme::Theme &t, const QColor &label, bool showDone) {
  chrome_ = t;
  label_ = label;
  showDone_ = showDone;
  laidFor_ = QSize();
  update();
}

void OskPicker::relayout() {
  hits_.clear();
  const qreal W = width(), H = height();
  const qreal pad = qMax<qreal>(4, W * 0.008);
  if (mode_ == Mode::Themes) {
    /* row 0: shape chips (+ done); rows 1-4: one group per row */
    const qreal rowH = (H - pad) / 5.0;
    const qreal chipH = qMin(rowH * 0.72, 30.0);
    qreal x = pad + qMin<qreal>(112, W * 0.15);
    const qreal chipW = qMin<qreal>(104, (W - x - pad * 8) / (showDone_ ? 6.4 : 5.0));
    hits_ << Hit{QRectF(x, pad + (rowH - chipH) / 2, chipW, chipH), 1, QString()};
    x += chipW + pad;
    for (const OskTheme::ShapeInfo &s : OskTheme::shapes()) {
      hits_ << Hit{QRectF(x, pad + (rowH - chipH) / 2, chipW, chipH), 1, QString::fromLatin1(s.id)};
      x += chipW + pad;
    }
    if (showDone_) {
      const qreal dw = chipW * 1.35;
      hits_ << Hit{QRectF(qMax(x + pad, W - pad - dw), pad + (rowH - chipH) / 2, dw, chipH), 3, QString()};
    }
    const qreal labelW = qMin<qreal>(112, W * 0.15);
    const qreal cols = 6;
    const qreal tileW = (W - labelW - pad * (cols + 1)) / cols;
    for (int gi = 0; gi < 4; ++gi) {
      const OskTheme::Group grp = OskTheme::Group(gi);
      const qreal y = pad + rowH * (gi + 1);
      qreal tx = labelW + pad;
      if (grp == OskTheme::Group::Light) {
        hits_ << Hit{QRectF(tx, y + rowH * 0.04, tileW, rowH * 0.92), 0, QStringLiteral("auto")};
        tx += tileW + pad;
      }
      for (const OskTheme::Theme &t : OskTheme::all()) {
        if (t.group != grp) continue;
        hits_ << Hit{QRectF(tx, y + rowH * 0.04, tileW, rowH * 0.92), 0, QString::fromLatin1(t.id)};
        tx += tileW + pad;
      }
    }
  } else {
    const qreal topH = qMin<qreal>(H * 0.2, 34);
    const int cols = 5, rows = 2;
    const qreal cw = (W - pad * (cols + 1)) / cols;
    const qreal ch = (H - topH - pad * (rows + 1)) / rows;
    int n = 0;
    for (const OskLayouts::Info &i : OskLayouts::builtins()) {
      const int r = n / cols, c = n % cols;
      hits_ << Hit{QRectF(pad + c * (cw + pad), topH + pad + r * (ch + pad), cw, ch), 2, i.id};
      ++n;
    }
    if (showDone_) {
      const qreal chipH = qMin(topH * 0.8, 28.0), chipW = qMin<qreal>(130, W * 0.2);
      hits_ << Hit{QRectF(W - pad - chipW, (topH - chipH) / 2 + pad / 2, chipW, chipH), 3, QString()};
    }
  }
  laidFor_ = size();
}

void OskPicker::drawTile(QPainter &g, const Hit &h, bool hov) const {
  const QRectF r = h.rect;
  const qreal m = qMin(r.width(), r.height());
  const bool sel = h.id == theme_;
  const qreal nameH = qMax<qreal>(11, r.height() * 0.3);
  const QRectF art(r.left(), r.top(), r.width(), r.height() - nameH);
  QPainterPath clip;
  clip.addRoundedRect(art, m * 0.16, m * 0.16);
  const bool isAuto = h.id == QLatin1String("auto");
  const OskTheme::Theme &t = OskTheme::byId(h.id, darkApp_);
  if (isAuto) {
    g.save();
    g.setClipPath(clip);
    OskPaint::background(g, art, OskTheme::all().at(0));
    QPainterPath half;
    half.moveTo(art.topRight());
    half.lineTo(art.bottomRight());
    half.lineTo(art.bottomLeft());
    half.closeSubpath();
    g.setClipPath(clip.intersected(half));
    OskPaint::background(g, art, OskTheme::all().at(5));
    g.restore();
  } else {
    OskPaint::background(g, art, t, clip);
  }
  /* three mini keys: two letters and an accent Enter */
  const OskTheme::Shape s = OskTheme::shapeFromId(shape_, t.shape);
  const qreal kh = art.height() * 0.58, kw = qMin(art.width() * 0.26, kh * 1.15);
  const qreal gap = kw * 0.14;
  qreal x = art.center().x() - (kw * 3 + gap * 2) / 2;
  const qreal y = art.center().y() - kh / 2;
  const QStringList letters = {QStringLiteral("ক"), QStringLiteral("অ")};
  for (int i = 0; i < 3; ++i) {
    const QRectF kr(x, y, kw, kh);
    const bool acc = i == 2;
    const OskTheme::Theme &kt = isAuto ? OskTheme::all().at(i == 0 ? 0 : 5) : t;
    OskPaint::keyCap(g, kr, s, argb(acc ? kt.accent : kt.key), argb(kt.border), argb(kt.shadow));
    if (acc) OskPaint::icon(g, Icon::Enter, kr.adjusted(kw * 0.2, kh * 0.2, -kw * 0.2, -kh * 0.2), argb(kt.onAccent));
    else OskPaint::glyphCentered(g, letters[i], kr, OskPaint::tiro(kh * 0.6), argb(kt.text));
    x += kw + gap;
  }
  QColor ring = sel ? argb(chrome_.accent) : (hov ? withAlpha(label_, 120) : withAlpha(label_, 40));
  g.setPen(QPen(ring, sel ? 2.4 : 1));
  g.setBrush(Qt::NoBrush);
  g.drawPath(clip);
  const QString name = isAuto ? QStringLiteral("অটো (আলো/অন্ধকার)") : QString::fromUtf8(t.bn);
  QFont f = OskPaint::tiro(qMin(nameH * 0.78, 15.0));
  QFontMetricsF fm(f);
  const QString el = fm.elidedText(name, Qt::ElideRight, r.width());
  g.setFont(f);
  g.setPen(sel ? argb(chrome_.accent) : label_);
  g.drawText(QRectF(r.left(), art.bottom(), r.width(), nameH), Qt::AlignHCenter | Qt::AlignVCenter, el);
}

void OskPicker::paintEvent(QPaintEvent *) {
  if (laidFor_ != size()) relayout();
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);
  g.setRenderHint(QPainter::TextAntialiasing);
  const qreal W = width(), H = height();
  const qreal pad = qMax<qreal>(4, W * 0.008);
  auto chip = [&](const Hit &h, const QString &text, bool sel, bool hov, bool bangla) {
    const QColor face = sel ? argb(chrome_.accent) : argb(chrome_.key);
    OskPaint::keyCap(g, h.rect, OskTheme::Shape::Pill, face, argb(chrome_.border), argb(chrome_.shadow));
    if (hov && !sel) g.fillPath(OskPaint::keyPath(h.rect, OskTheme::Shape::Pill), hoverTint(face));
    const QColor fg = sel ? argb(chrome_.onAccent) : argb(chrome_.text);
    OskPaint::glyphCentered(g, text, h.rect.adjusted(6, 0, -6, 0),
                            bangla ? OskPaint::tiro(h.rect.height() * 0.44) : OskPaint::ui(h.rect.height() * 0.38), fg);
  };
  if (mode_ == Mode::Themes) {
    const qreal rowH = (H - pad) / 5.0;
    const qreal labelW = qMin<qreal>(112, W * 0.15);
    g.setPen(label_);
    g.setFont(OskPaint::tiro(qMin(rowH * 0.36, 15.0)));
    g.drawText(QRectF(pad, pad, labelW - pad, rowH), Qt::AlignLeft | Qt::AlignVCenter, QStringLiteral("কী-র আকার"));
    for (int gi = 0; gi < 4; ++gi)
      g.drawText(QRectF(pad, pad + rowH * (gi + 1), labelW - pad, rowH * 0.7), Qt::AlignLeft | Qt::AlignVCenter,
                 QString::fromUtf8(OskTheme::groupName(OskTheme::Group(gi))));
  } else {
    const qreal topH = qMin<qreal>(H * 0.2, 34);
    g.setPen(label_);
    g.setFont(OskPaint::tiro(qMin(topH * 0.48, 15.0)));
    g.drawText(QRectF(pad * 2, 0, W * 0.7, topH + pad), Qt::AlignLeft | Qt::AlignVCenter,
               QStringLiteral("লেআউট বেছে নিন — টাইপিংও এই লেআউটে হবে"));
  }
  for (int i = 0; i < hits_.size(); ++i) {
    const Hit &h = hits_[i];
    const bool hov = i == hover_;
    switch (h.type) {
      case 0: drawTile(g, h, hov); break;
      case 1: {
        QString text = QStringLiteral("থিমের মতো");
        for (const OskTheme::ShapeInfo &s : OskTheme::shapes())
          if (h.id == QLatin1String(s.id)) text = QString::fromUtf8(s.bn);
        chip(h, text, h.id == shape_, hov, true);
        break;
      }
      case 2: {
        const OskLayouts::Info *info = OskLayouts::byId(h.id);
        if (!info) break;
        const bool sel = h.id == layout_;
        const QColor face = sel ? argb(chrome_.accent) : argb(chrome_.key);
        const OskTheme::Shape s = OskTheme::shapeFromId(shape_, chrome_.shape);
        OskPaint::keyCap(g, h.rect, s, face, argb(chrome_.border), argb(chrome_.shadow));
        if (hov && !sel) g.fillPath(OskPaint::keyPath(h.rect, s), hoverTint(face));
        const QColor fg = sel ? argb(chrome_.onAccent) : argb(chrome_.text);
        const QColor sub = sel ? argb(chrome_.onAccent) : argb(chrome_.sub);
        const qreal rh = h.rect.height();
        OskPaint::glyphCentered(g, info->bn, QRectF(h.rect.left() + h.rect.width() * 0.08, h.rect.top() + rh * 0.12,
                                                    h.rect.width() * 0.84, rh * 0.5),
                                OskPaint::tiro(qMin(rh * 0.3, 26.0)), fg);
        OskPaint::glyphCentered(g, info->en, QRectF(h.rect.left(), h.rect.top() + rh * 0.6, h.rect.width(), rh * 0.3),
                                OskPaint::ui(qMin(rh * 0.2, 13.0)), sub);
        break;
      }
      case 3: chip(h, QStringLiteral("✓ কীবোর্ডে ফিরুন"), false, hov, true); break;
    }
  }
}

void OskPicker::mousePressEvent(QMouseEvent *e) {
  if (e->button() != Qt::LeftButton) return;
  if (laidFor_ != size()) relayout();
  for (const Hit &h : hits_) {
    if (!h.rect.contains(e->pos())) continue;
    switch (h.type) {
      case 0: theme_ = h.id; emit themePicked(h.id); break;
      case 1: shape_ = h.id; emit shapePicked(h.id); break;
      case 2: layout_ = h.id; emit layoutPicked(h.id); break;
      case 3: emit done(); break;
    }
    update();
    return;
  }
}

void OskPicker::mouseMoveEvent(QMouseEvent *e) {
  if (laidFor_ != size()) relayout();
  int now = -1;
  for (int i = 0; i < hits_.size(); ++i)
    if (hits_[i].rect.contains(e->pos())) now = i;
  if (now != hover_) {
    hover_ = now;
    setCursor(now >= 0 ? Qt::PointingHandCursor : Qt::ArrowCursor);
    update();
  }
}

void OskPicker::leaveEvent(QEvent *) {
  hover_ = -1;
  update();
}

/* ------------------------------------------------------------------ */
/*  OnScreenKeyboard window                                            */
/* ------------------------------------------------------------------ */

OnScreenKeyboard::OnScreenKeyboard(QWidget *parent)
    : QWidget(parent, Qt::Tool | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint | Qt::WindowDoesNotAcceptFocus) {
  setAttribute(Qt::WA_ShowWithoutActivating);
  setAttribute(Qt::WA_TranslucentBackground);
  setFocusPolicy(Qt::NoFocus);
  setMouseTracking(true);
  setWindowTitle(QStringLiteral("MatraKi — অন-স্ক্রিন কীবোর্ড"));
  setMinimumSize(420, 160);
  themeId_ = Appearance::oskTheme();
  shapeId_ = Appearance::oskShape();
  view_ = new KeyboardView(this);
  picker_ = new OskPicker(OskPicker::Mode::Themes, this);
  picker_->hide();
  saveTimer_ = new QTimer(this);
  saveTimer_->setSingleShot(true);
  saveTimer_->setInterval(600);
  connect(saveTimer_, &QTimer::timeout, this, [this]() { VoiceSettings::store().setValue(QStringLiteral("osk/geometry"), geometry()); });
  connect(view_, &KeyboardView::keyClicked, this, &OnScreenKeyboard::keyClicked);
  connect(view_, &KeyboardView::languageClicked, this, &OnScreenKeyboard::languageClicked);
  connect(picker_, &OskPicker::themePicked, this, [this](const QString &id) { setThemeId(id); });
  connect(picker_, &OskPicker::shapePicked, this, [this](const QString &id) { setShapeId(id); });
  connect(picker_, &OskPicker::layoutPicked, this, [this](const QString &id) {
    emit layoutRequested(id);
    QTimer::singleShot(120, this, &OnScreenKeyboard::hidePicker);
  });
  connect(picker_, &OskPicker::done, this, &OnScreenKeyboard::hidePicker);
  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, &OnScreenKeyboard::applyTheme);
  applyTheme();
  resize(780, idealHeight(780));
}

const OskTheme::Theme &OnScreenKeyboard::theme() const { return OskTheme::byId(themeId_, appIsDark()); }

qreal OnScreenKeyboard::headerH() const { return qBound<qreal>(22, height() * 0.11, 34); }

int OnScreenKeyboard::idealHeight(int w) const {
  const qreal m = 8;
  const qreal head = qBound<qreal>(22, w / KeyboardView::kAspect * 0.12, 34);
  return qRound(head + m * 1.5 + (w - 2 * m) / KeyboardView::kAspect);
}

void OnScreenKeyboard::applyTheme() {
  const OskTheme::Theme &t = theme();
  view_->setTheme(t, OskTheme::shapeFromId(shapeId_, t.shape));
  picker_->setChrome(t, argb(t.head), true);
  picker_->setDarkApp(appIsDark());
  picker_->setCurrent(themeId_, shapeId_, view_->info().id);
  bgKey_.clear();
  update();
}

void OnScreenKeyboard::setThemeId(const QString &id) {
  if (!id.isEmpty()) {
    themeId_ = id;
    Appearance::setOskTheme(id);
  } else {  // reload what Settings › Appearance saved
    themeId_ = Appearance::oskTheme();
    shapeId_ = Appearance::oskShape();
  }
  applyTheme();
  emit themeChanged();
}

void OnScreenKeyboard::setShapeId(const QString &id) {
  shapeId_ = id;
  Appearance::setOskShape(id);
  applyTheme();
  emit themeChanged();
}

void OnScreenKeyboard::showPicker(OskPicker::Mode m) {
  picker_->setMode(m);
  picker_->setCurrent(themeId_, shapeId_, bangla_ ? view_->info().id : QStringLiteral("english"));
  view_->hide();
  picker_->show();
  picker_->raise();
  update();
}

void OnScreenKeyboard::hidePicker() {
  picker_->hide();
  view_->show();
  update();
}

void OnScreenKeyboard::setLayoutInfo(const QString &name, const QJsonObject &root) {
  layoutName_ = name;
  view_->setLayout(root);
  picker_->setCurrent(themeId_, shapeId_, view_->info().id);
  update();
}

void OnScreenKeyboard::setActiveLayout(const QString &path, const QString &name, const QJsonObject &root) {
  const bool phon = root.isEmpty() || LayoutJson::isPhonetic(root);
  const OskLayouts::Info info = OskLayouts::forActive(path, name, phon);
  layoutName_ = name;
  view_->setLayoutInfo(info, phon ? QJsonObject() : root);
  picker_->setCurrent(themeId_, shapeId_, bangla_ ? info.id : QStringLiteral("english"));
  update();
}

void OnScreenKeyboard::setBanglaMode(bool bangla) {
  bangla_ = bangla;
  view_->setBangla(bangla);
  picker_->setCurrent(themeId_, shapeId_, bangla ? view_->info().id : QStringLiteral("english"));
  update();
}

void OnScreenKeyboard::physicalKey(unsigned int vk, bool down) { view_->setPressed(vk, down); }

void OnScreenKeyboard::popup() {
  if (!restored_) {
    restored_ = true;
    const QRect g = VoiceSettings::store().value(QStringLiteral("osk/geometry")).toRect();
    QScreen *scr = g.isValid() ? QGuiApplication::screenAt(g.center()) : nullptr;
    if (g.isValid() && scr) {
      const QRect a = scr->availableGeometry();
      QRect r = g;
      r.setWidth(qMin(r.width(), a.width()));
      r.setHeight(qMin(idealHeight(r.width()), a.height()));
      r.moveLeft(qBound(a.left(), r.left(), a.right() - r.width()));
      r.moveTop(qBound(a.top(), r.top(), a.bottom() - r.height()));
      setGeometry(r);
    } else {
      scr = QGuiApplication::primaryScreen();
      const QRect a = scr ? scr->availableGeometry() : QRect(0, 0, 1280, 720);
      const int w = qMin(780, a.width() - 40), h = qMin(idealHeight(w), a.height() / 2);
      setGeometry(a.center().x() - w / 2, a.bottom() - h - 24, w, h);
    }
  }
  show();
  raise();
}

void OnScreenKeyboard::saveGeometryLater() {
  if (isVisible()) saveTimer_->start();
}

void OnScreenKeyboard::showEvent(QShowEvent *e) {
  QWidget::showEvent(e);
  WinIntegration::makeNonActivating(this);
  emit visibilityChanged(true);
}

void OnScreenKeyboard::hideEvent(QHideEvent *e) {
  QWidget::hideEvent(e);
  emit visibilityChanged(false);
}

void OnScreenKeyboard::moveEvent(QMoveEvent *e) {
  QWidget::moveEvent(e);
  saveGeometryLater();
}

void OnScreenKeyboard::layoutChildren() {
  const qreal m = 8, hh = headerH();
  const QRect body(int(m), int(hh), int(width() - 2 * m), int(height() - hh - m * 0.75));
  view_->setGeometry(body);
  picker_->setGeometry(body);
  const qreal bs = hh * 0.82, y = (hh - bs) / 2 + 1;
  closeRect_ = QRectF(width() - m - bs, y, bs, bs);
  paletteRect_ = QRectF(closeRect_.left() - bs * 1.15, y, bs, bs);
  const QString name = bangla_ ? view_->info().bn : QStringLiteral("English");
  const qreal chipW = QFontMetricsF(OskPaint::tiro(hh * 0.46)).horizontalAdvance(name) + hh * 1.3;
  chipRect_ = QRectF(paletteRect_.left() - hh * 0.3 - chipW, y, chipW, bs);
  gripRect_ = QRectF(width() - 16, height() - 16, 16, 16);
}

void OnScreenKeyboard::resizeEvent(QResizeEvent *e) {
  QWidget::resizeEvent(e);
  layoutChildren();
  bgKey_.clear();
  saveGeometryLater();
}

void OnScreenKeyboard::mousePressEvent(QMouseEvent *e) {
  if (e->button() != Qt::LeftButton) return;
  const QPointF p = e->pos();
  if (closeRect_.contains(p)) {
    hide();
    return;
  }
  if (paletteRect_.contains(p)) {
    if (picker_->isVisible() && picker_->mode() == OskPicker::Mode::Themes) hidePicker();
    else showPicker(OskPicker::Mode::Themes);
    return;
  }
  if (chipRect_.contains(p)) {
    if (picker_->isVisible() && picker_->mode() == OskPicker::Mode::Layouts) hidePicker();
    else showPicker(OskPicker::Mode::Layouts);
    return;
  }
  if (gripRect_.adjusted(-6, -6, 0, 0).contains(p)) {
    resizing_ = true;
    resizeStart_ = e->globalPos();
    resizeFrom_ = size();
    return;
  }
  dragging_ = true;
  dragOffset_ = e->globalPos() - frameGeometry().topLeft();
}

void OnScreenKeyboard::mouseMoveEvent(QMouseEvent *e) {
  if (resizing_ && (e->buttons() & Qt::LeftButton)) {
    /* Width follows the mouse; height keeps the keyboard's proportions. */
    const QScreen *scr = screen();
    const int maxW = scr ? scr->availableGeometry().width() : 3000;
    const int w = qBound(minimumWidth(), resizeFrom_.width() + (e->globalPos() - resizeStart_).x(), maxW);
    resize(w, qMax(minimumHeight(), idealHeight(w)));
    return;
  }
  if (dragging_ && (e->buttons() & Qt::LeftButton)) {
    move(e->globalPos() - dragOffset_);
    return;
  }
  const QPointF p = e->pos();
  const int hov = chipRect_.contains(p) ? 1 : paletteRect_.contains(p) ? 2 : closeRect_.contains(p) ? 3 : 0;
  setCursor(gripRect_.adjusted(-6, -6, 0, 0).contains(p) ? Qt::SizeFDiagCursor
                                                         : (hov ? Qt::PointingHandCursor : Qt::ArrowCursor));
  if (hov != headHover_) {
    headHover_ = hov;
    update(QRect(0, 0, width(), int(headerH()) + 2));
  }
}

void OnScreenKeyboard::mouseReleaseEvent(QMouseEvent *) {
  dragging_ = false;
  resizing_ = false;
}

void OnScreenKeyboard::leaveEvent(QEvent *) {
  if (headHover_) {
    headHover_ = 0;
    update();
  }
}

void OnScreenKeyboard::paintEvent(QPaintEvent *) {
  layoutChildren();
  const OskTheme::Theme &t = theme();
  const qreal dpr = devicePixelRatioF();
  const QString key = QStringLiteral("%1|%2x%3|%4").arg(QString::fromLatin1(t.id)).arg(width()).arg(height()).arg(dpr);
  if (key != bgKey_ || bgCache_.isNull()) {
    bgCache_ = OskPaint::backgroundPixmap(size(), dpr, t, 14);
    bgKey_ = key;
  }
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);
  g.setRenderHint(QPainter::TextAntialiasing);
  g.drawPixmap(0, 0, bgCache_);
  const qreal hh = headerH();
  const QColor head = argb(t.head);
  /* title */
  {
    const QFont tf = OskPaint::tiro(hh * 0.5);
    const qreal tw = QFontMetricsF(tf).tightBoundingRect(QStringLiteral("মাত্রা-কী")).width();
    OskPaint::glyphCentered(g, QStringLiteral("মাত্রা-কী"), QRectF(12, 0, tw / 0.85 + 2, hh + 2), tf, head);
  }
  /* layout chip */
  const bool picking = picker_->isVisible();
  auto headButton = [&](const QRectF &r, bool active, bool hover) {
    QColor face = argb(t.key);
    if (active) face = argb(t.accent);
    face.setAlpha(active ? 255 : (hover ? 230 : 170));
    QPainterPath p;
    p.addRoundedRect(r, r.height() / 2, r.height() / 2);
    g.fillPath(p, face);
    if (hover && !active) g.fillPath(p, hoverTint(face));
    return active ? argb(t.onAccent) : argb(t.text);
  };
  const bool layOpen = picking && picker_->mode() == OskPicker::Mode::Layouts;
  const QColor chipFg = headButton(chipRect_, layOpen, headHover_ == 1);
  const QString name = bangla_ ? view_->info().bn : QStringLiteral("English");
  OskPaint::glyphCentered(g, name, chipRect_.adjusted(hh * 0.3, 0, -hh * 0.75, 0), OskPaint::tiro(hh * 0.46), chipFg);
  OskPaint::icon(g, Icon::Chevron, QRectF(chipRect_.right() - hh * 0.75, chipRect_.top(), hh * 0.55, chipRect_.height()), chipFg);
  const bool palOpen = picking && picker_->mode() == OskPicker::Mode::Themes;
  const QColor palFg = headButton(paletteRect_, palOpen, headHover_ == 2);
  OskPaint::icon(g, Icon::Palette, paletteRect_.adjusted(3, 3, -3, -3), palFg);
  if (headHover_ == 3) {
    QPainterPath p;
    p.addRoundedRect(closeRect_, closeRect_.height() / 2, closeRect_.height() / 2);
    g.fillPath(p, QColor(0xE5, 0x48, 0x4D, 200));
  }
  OskPaint::icon(g, Icon::Close, closeRect_.adjusted(4, 4, -4, -4), headHover_ == 3 ? QColor(Qt::white) : head);
  /* resize grip: three dots */
  QColor dots = head;
  dots.setAlpha(110);
  g.setPen(Qt::NoPen);
  g.setBrush(dots);
  for (int i = 0; i < 3; ++i)
    for (int j = 0; j <= i; ++j)
      g.drawEllipse(QPointF(width() - 4.5 - (i - j) * 3.6, height() - 4.5 - j * 3.6), 0.9, 0.9);
}

bool OnScreenKeyboard::nativeEvent(const QByteArray &eventType, void *message, long *result) {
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
