/*
 *  MatraKi Keyboard — on-screen keyboard (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "OnScreenKeyboard.h"

#include <QGuiApplication>
#include <QHBoxLayout>
#include <QHash>
#include <QLabel>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QPushButton>
#include <QScreen>
#include <QSizeGrip>
#include <QTimer>
#include <QVBoxLayout>

#include "Appearance.h"
#include "LayoutJson.h"
#include "MatraKiIcons.h"
#include "ThemeManager.h"
#include "VoiceSettings.h"
#include "WinIntegration.h"

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#endif

namespace {
constexpr unsigned kVkBack = 0x08, kVkTab = 0x09, kVkEnter = 0x0D, kVkSpace = 0x20, kVkLeft = 0x25,
                   kVkRight = 0x27, kVkShift = 0x10, kVkCaps = 0x14, kVkAltGr = 0xA5;

QFont ui(qreal px) {
  QFont f = QGuiApplication::font();
  f.setPixelSize(qMax(6, qRound(px)));
  f.setWeight(QFont::Normal);
  return f;
}

QFont tiro(qreal px) {
  QFont f(QStringLiteral("Tiro Bangla"));
  f.setPixelSize(qMax(6, qRound(px)));
  f.setWeight(QFont::Normal);
  f.setStyleStrategy(QFont::PreferAntialias);
  return f;
}
}  // namespace

/* ------------------------------------------------------------------ */
/*  KeyboardView                                                       */
/* ------------------------------------------------------------------ */

KeyboardView::KeyboardView(QWidget *parent) : QWidget(parent) {
  setMouseTracking(true);
  setFocusPolicy(Qt::NoFocus);
  setAttribute(Qt::WA_OpaquePaintEvent, false);
  build();
}

QString KeyboardView::phoneticHint(char c) {
  static const QHash<char, QString> h = {
      {'a', QStringLiteral("আ")}, {'b', QStringLiteral("ব")}, {'c', QStringLiteral("চ")}, {'d', QStringLiteral("দ")},
      {'e', QStringLiteral("এ")}, {'f', QStringLiteral("ফ")}, {'g', QStringLiteral("গ")}, {'h', QStringLiteral("হ")},
      {'i', QStringLiteral("ই")}, {'j', QStringLiteral("জ")}, {'k', QStringLiteral("ক")}, {'l', QStringLiteral("ল")},
      {'m', QStringLiteral("ম")}, {'n', QStringLiteral("ন")}, {'o', QStringLiteral("অ")}, {'p', QStringLiteral("প")},
      {'q', QStringLiteral("ক")}, {'r', QStringLiteral("র")}, {'s', QStringLiteral("স")}, {'t', QStringLiteral("ত")},
      {'u', QStringLiteral("উ")}, {'v', QStringLiteral("ভ")}, {'w', QStringLiteral("ও")}, {'x', QStringLiteral("ক্স")},
      {'y', QStringLiteral("য়")}, {'z', QStringLiteral("য")},
      {'D', QStringLiteral("ড")}, {'T', QStringLiteral("ট")}, {'N', QStringLiteral("ণ")}, {'R', QStringLiteral("ড়")},
      {'S', QStringLiteral("শ")}, {'O', QStringLiteral("ও")}, {'I', QStringLiteral("ঈ")}, {'U', QStringLiteral("ঊ")},
      {'Z', QStringLiteral("য")}, {'A', QStringLiteral("আ")}, {'E', QStringLiteral("এ")}, {'J', QStringLiteral("জ")},
      {'.', QStringLiteral("।")}, {'$', QStringLiteral("৳")}, {'^', QStringLiteral("ঁ")}, {':', QStringLiteral("ঃ")},
      {'0', QStringLiteral("০")}, {'1', QStringLiteral("১")}, {'2', QStringLiteral("২")}, {'3', QStringLiteral("৩")},
      {'4', QStringLiteral("৪")}, {'5', QStringLiteral("৫")}, {'6', QStringLiteral("৬")}, {'7', QStringLiteral("৭")},
      {'8', QStringLiteral("৮")}, {'9', QStringLiteral("৯")}};
  if (h.contains(c)) return h.value(c);
  if (c >= 'A' && c <= 'Z') return h.value(char(c - 'A' + 'a'));
  return QString();
}

void KeyboardView::build() {
  keys_.clear();
  auto action = [this](unsigned vk, const QString &label, qreal units, int kind = 1) {
    Key k;
    k.vk = vk;
    k.label = label;
    k.units = units;
    k.kind = kind;
    keys_ << k;
  };
  const QList<LayoutJson::PhysKey> &phys = LayoutJson::keys();
  for (int row = 0; row < 4; ++row) {
    if (row == 1) action(kVkTab, QStringLiteral("Tab"), 1.5);
    if (row == 2) action(kVkCaps, QStringLiteral("Caps"), 1.8, 4);
    if (row == 3) action(kVkShift, QStringLiteral("Shift"), 2.3, 2);
    for (const LayoutJson::PhysKey &p : phys) {
      if (p.row != row) continue;
      Key k;
      k.vk = p.vk;
      k.normal = p.normal;
      k.shifted = p.shifted;
      keys_ << k;
    }
    if (row == 0) action(kVkBack, QStringLiteral("⌫"), 2.0);
    if (row == 2) action(kVkEnter, QStringLiteral("Enter"), 2.2);
    if (row == 3) action(kVkShift, QStringLiteral("Shift"), 2.7, 2);
  }
  action(kVkAltGr, QStringLiteral("AltGr"), 1.8, 3);
  action(kVkSpace, QStringLiteral(""), 7.6);
  action(kVkLeft, QStringLiteral("←"), 1.3);
  action(kVkRight, QStringLiteral("→"), 1.3);
  relayout();
}

void KeyboardView::relayout() {
  /* Five rows of 15 units; key gap 4 % of a unit. */
  const qreal W = width(), H = height();
  if (W <= 0 || H <= 0) return;
  const qreal unit = W / 15.0;
  const qreal rowH = H / 5.0;
  const qreal gap = qMax<qreal>(2.0, unit * 0.06);
  int idx = 0;
  /* rows: 0 numbers(13)+back, 1 tab+13, 2 caps+11+enter, 3 shift+10+shift, 4 bottom */
  QList<int> rowOf;
  int row = 0;
  for (int i = 0; i < keys_.size(); ++i) {
    const Key &k = keys_[i];
    if (i > 0) {
      const Key &prev = keys_[i - 1];
      if ((prev.vk == kVkBack) || (prev.vk == 0xDC) || (prev.vk == kVkEnter) ||
          (prev.kind == 2 && prev.units > 2.5))
        ++row;
    }
    rowOf << row;
    Q_UNUSED(k);
  }
  for (int r = 0; r <= 4; ++r) {
    qreal total = 0;
    for (int i = 0; i < keys_.size(); ++i)
      if (rowOf[i] == r) total += keys_[i].units;
    const qreal scale = total > 0 ? 15.0 / total : 1.0;
    qreal x = 0;
    qreal xOffset = 0;
    if (r == 4) {
      /* bottom row is centred, not stretched */
      xOffset = (15.0 - total) / 2.0 * unit;
    }
    for (int i = 0; i < keys_.size(); ++i) {
      if (rowOf[i] != r) continue;
      const qreal w = keys_[i].units * (r == 4 ? 1.0 : scale) * unit;
      keys_[i].rect = QRectF(xOffset + x + gap / 2, r * rowH + gap / 2, w - gap, rowH - gap);
      x += w;
      ++idx;
    }
  }
  update();
}

void KeyboardView::resizeEvent(QResizeEvent *) { relayout(); }

void KeyboardView::setLayout(const QJsonObject &root) {
  layout_ = root;
  phonetic_ = root.isEmpty() || LayoutJson::isPhonetic(root);
  if (phonetic_) altGr_ = false;
  update();
}

void KeyboardView::setShift(bool on) {
  shift_ = on;
  update();
}

void KeyboardView::setAltGr(bool on) {
  altGr_ = on && !phonetic_;
  update();
}

void KeyboardView::setPressed(unsigned int vk, bool down) {
  if (down) physical_.insert(vk);
  else physical_.remove(vk);
  if (vk == 0xA0 || vk == 0xA1) {
    if (down) physical_.insert(kVkShift);
    else physical_.remove(kVkShift);
  }
  update();
}

QString KeyboardView::mainLabel(const Key &k) const {
  if (k.kind != 0) return k.label;
  const char c = shift() ? k.shifted : k.normal;
  if (phonetic_) return QString(QLatin1Char(c));
  const QString v = LayoutJson::value(layout_, c, altGr_ ? LayoutJson::Mod::AltGr : LayoutJson::Mod::Normal);
  return v.isEmpty() ? QString() : v;
}

QString KeyboardView::subLabel(const Key &k) const {
  if (k.kind != 0) return QString();
  const char c = shift() ? k.shifted : k.normal;
  if (phonetic_) return phoneticHint(c);
  return QString(QLatin1Char(c));
}

int KeyboardView::keyAt(const QPoint &p) const {
  for (int i = 0; i < keys_.size(); ++i)
    if (keys_[i].rect.contains(p)) return i;
  return -1;
}

void KeyboardView::paintEvent(QPaintEvent *) {
  const MatraKiPalette p = ThemeManager::instance().palette();
  const Appearance::Style st = Appearance::load();
  const QColor accent = st.accent.isEmpty() ? QColor(p.brand) : QColor(st.accent);
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);
  g.setRenderHint(QPainter::TextAntialiasing);
  const qreal rowH = height() / 5.0;
  for (int i = 0; i < keys_.size(); ++i) {
    const Key &k = keys_[i];
    const bool lit = physical_.contains(k.vk) || i == down_ ||
                     (k.kind == 2 && shift_) || (k.kind == 4 && caps_) || (k.kind == 3 && altGr_);
    const bool hov = i == hover_ && interactive_;
    QColor bg(p.keyBg.isEmpty() ? p.surfaceAlt : p.keyBg);
    if (k.kind != 0) bg = QColor(p.surfaceAlt);
    if (hov) bg = QColor(p.accentSoft);
    if (lit) bg = accent;
    QPainterPath path;
    const qreal rad = qMin<qreal>(8.0, k.rect.height() * 0.18);
    path.addRoundedRect(k.rect, rad, rad);
    g.fillPath(path, bg);
    g.setPen(QPen(QColor(p.keyBorder.isEmpty() ? p.border : p.keyBorder), 1));
    g.drawPath(path);
    const QColor fg = lit ? Appearance::contrastOn(accent) : QColor(p.text);
    const QColor muted = lit ? Appearance::contrastOn(accent) : QColor(p.textMuted);
    const QString main = mainLabel(k);
    const QString sub = subLabel(k);
    if (k.kind != 0) {
      g.setFont(ui(rowH * 0.24));
      g.setPen(k.kind == 3 && phonetic_ ? QColor(p.borderSoft.isEmpty() ? p.border : p.borderSoft) : fg);
      g.drawText(k.rect, Qt::AlignCenter, main);
      continue;
    }
    if (phonetic_) {
      g.setFont(ui(rowH * 0.27));
      g.setPen(fg);
      g.drawText(k.rect.adjusted(rowH * 0.12, rowH * 0.04, 0, 0), Qt::AlignLeft | Qt::AlignTop, main);
      g.setFont(tiro(rowH * 0.34));
      g.setPen(lit ? fg : QColor(accent));
      g.drawText(k.rect.adjusted(0, 0, -rowH * 0.12, -rowH * 0.02), Qt::AlignRight | Qt::AlignBottom, sub);
    } else {
      g.setFont(tiro(rowH * 0.42));
      g.setPen(fg);
      g.drawText(k.rect.adjusted(0, -rowH * 0.06, 0, 0), Qt::AlignCenter, main);
      g.setFont(ui(rowH * 0.18));
      g.setPen(muted);
      g.drawText(k.rect.adjusted(rowH * 0.10, rowH * 0.04, 0, 0), Qt::AlignLeft | Qt::AlignTop, sub);
    }
  }
}

void KeyboardView::mousePressEvent(QMouseEvent *e) {
  if (!interactive_ || e->button() != Qt::LeftButton) return;
  const int i = keyAt(e->pos());
  if (i < 0) return;
  down_ = i;
  update();
  const Key &k = keys_[i];
  switch (k.kind) {
    case 2: setShift(!shift_); return;
    case 3: setAltGr(!altGr_); return;
    case 4:
      caps_ = !caps_;
      update();
      return;
    default: break;
  }
  QString text;
  if (k.kind == 0 && altGr_ && !phonetic_) {
    text = LayoutJson::value(layout_, shift() ? k.shifted : k.normal, LayoutJson::Mod::AltGr);
    if (text.isEmpty()) return;
  }
  emit keyClicked(k.vk, shift(), text);
  /* One-shot Shift / AltGr, like a phone keyboard. */
  if (shift_ && k.kind == 0) setShift(false);
  if (altGr_ && k.kind == 0) setAltGr(false);
}

void KeyboardView::mouseReleaseEvent(QMouseEvent *) {
  if (down_ >= 0) {
    down_ = -1;
    update();
  }
}

void KeyboardView::mouseMoveEvent(QMouseEvent *e) {
  const int i = keyAt(e->pos());
  if (i != hover_) {
    hover_ = i;
    update();
  }
}

void KeyboardView::leaveEvent(QEvent *) {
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
  setWindowTitle(QStringLiteral("MatraKi — অন-স্ক্রিন কীবোর্ড"));
  setMinimumSize(440, 190);

  auto *root = new QVBoxLayout(this);
  root->setContentsMargins(10, 8, 10, 10);
  root->setSpacing(6);
  auto *head = new QHBoxLayout();
  head->setSpacing(6);
  title_ = new QLabel(this);
  title_->setObjectName(QStringLiteral("oskTitle"));
  lang_ = new QPushButton(this);
  lang_->setObjectName(QStringLiteral("oskLang"));
  lang_->setFocusPolicy(Qt::NoFocus);
  lang_->setCursor(Qt::PointingHandCursor);
  close_ = new QPushButton(this);
  close_->setObjectName(QStringLiteral("oskClose"));
  close_->setFocusPolicy(Qt::NoFocus);
  close_->setFixedSize(26, 22);
  close_->setToolTip(QStringLiteral("বন্ধ করুন"));
  head->addWidget(title_, 1);
  head->addWidget(lang_);
  head->addWidget(close_);
  root->addLayout(head);
  view_ = new KeyboardView(this);
  root->addWidget(view_, 1);
  grip_ = new QSizeGrip(this);
  grip_->setFixedSize(14, 14);
  connect(view_, &KeyboardView::keyClicked, this, &OnScreenKeyboard::keyClicked);
  connect(lang_, &QPushButton::clicked, this, &OnScreenKeyboard::languageClicked);
  connect(close_, &QPushButton::clicked, this, &QWidget::hide);
  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, &OnScreenKeyboard::applyTheme);
  setBanglaMode(true);
  applyTheme();
  resize(760, 270);
}

void OnScreenKeyboard::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  setStyleSheet(QStringLiteral(
                    "QLabel#oskTitle { color:%1; font-size:13px; background:transparent; }"
                    "QPushButton#oskLang { background:%2; color:%3; border:none; border-radius:6px; padding:2px 10px; font-size:12px; }"
                    "QPushButton#oskClose { background:transparent; border:none; border-radius:6px; }"
                    "QPushButton#oskClose:hover { background:%4; }")
                    .arg(p.textMuted, p.brand, p.onBrand, p.dangerSoft));
  close_->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, p.icon, 14)));
  update();
  view_->update();
}

void OnScreenKeyboard::setLayoutInfo(const QString &name, const QJsonObject &root) {
  view_->setLayout(root);
  title_->setText(QStringLiteral("অন-স্ক্রিন কীবোর্ড · %1").arg(name.isEmpty() ? QStringLiteral("Avro Phonetic") : name));
}

void OnScreenKeyboard::setBanglaMode(bool bangla) {
  lang_->setText(bangla ? QStringLiteral("বাংলা") : QStringLiteral("English"));
  lang_->setToolTip(QStringLiteral("বাংলা / English বদলান"));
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
      r.setHeight(qMin(r.height(), a.height()));
      r.moveLeft(qBound(a.left(), r.left(), a.right() - r.width()));
      r.moveTop(qBound(a.top(), r.top(), a.bottom() - r.height()));
      setGeometry(r);
    } else {
      scr = QGuiApplication::primaryScreen();
      const QRect a = scr ? scr->availableGeometry() : QRect(0, 0, 1280, 720);
      const int w = qMin(760, a.width() - 40), h = qMin(270, a.height() / 3);
      setGeometry(a.center().x() - w / 2, a.bottom() - h - 24, w, h);
    }
  }
  show();
  raise();
}

void OnScreenKeyboard::saveGeometryLater() {
  if (!isVisible()) return;
  static QTimer *t = nullptr;
  if (!t) {
    t = new QTimer(this);
    t->setSingleShot(true);
    t->setInterval(600);
    connect(t, &QTimer::timeout, this, [this]() { VoiceSettings::store().setValue(QStringLiteral("osk/geometry"), geometry()); });
  }
  t->start();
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

void OnScreenKeyboard::resizeEvent(QResizeEvent *e) {
  QWidget::resizeEvent(e);
  grip_->move(width() - grip_->width() - 2, height() - grip_->height() - 2);
  grip_->raise();
  saveGeometryLater();
}

void OnScreenKeyboard::mousePressEvent(QMouseEvent *e) {
  if (e->button() == Qt::LeftButton) {
    dragging_ = true;
    dragOffset_ = e->globalPos() - frameGeometry().topLeft();
  }
}

void OnScreenKeyboard::mouseMoveEvent(QMouseEvent *e) {
  if (dragging_ && (e->buttons() & Qt::LeftButton)) move(e->globalPos() - dragOffset_);
}

void OnScreenKeyboard::mouseReleaseEvent(QMouseEvent *) { dragging_ = false; }

void OnScreenKeyboard::paintEvent(QPaintEvent *) {
  const MatraKiPalette p = ThemeManager::instance().palette();
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);
  QPainterPath path;
  path.addRoundedRect(QRectF(rect()).adjusted(0.5, 0.5, -0.5, -0.5), 12, 12);
  g.fillPath(path, QColor(p.surface));
  g.setPen(QPen(QColor(p.border), 1));
  g.drawPath(path);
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
