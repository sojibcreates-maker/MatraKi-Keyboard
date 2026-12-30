/*
 *  MatraKi Keyboard — Settings › টপবার (1.6.2)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */
#include "TopBarSettings.h"

#include <QColorDialog>
#include <QComboBox>
#include <QEvent>
#include <QFrame>
#include <QHBoxLayout>
#include <QHelpEvent>
#include <QLabel>
#include <QMouseEvent>
#include <QPainter>
#include <QPushButton>
#include <QScrollArea>
#include <QScrollBar>
#include <QSlider>
#include <QToolTip>
#include <QVBoxLayout>
#include <QGraphicsOpacityEffect>

#include "Appearance.h"
#include "MatraKiIcons.h"
#include "MatraKiLogo.h"
#include "MatraKiToggle.h"
#include "OskPaint.h"
#include "ThemeManager.h"
#include "VoiceSettings.h"

using TopBarConfig::Show;

namespace {

/* A mini bar picture for cards and tiles. */
QPixmap miniBar(TopBarConfig::Config c, qreal scale, qreal dpr, qreal expand, bool dark) {
  BarModel m;
  m.setConfig(c);
  m.setDark(dark);
  m.setOskTheme(Appearance::oskTheme());
  BarState s;
  m.setState(s);
  m.setScale(scale, dpr);
  m.setExpand(expand);
  return m.render();
}

QColor col(const QString &c) { return QColor(c); }

}  // namespace

/* ================================================================== */
/*  Size cards                                                         */
/* ================================================================== */

TopBarSizeCards::TopBarSizeCards(QWidget *parent) : QWidget(parent) {
  setMouseTracking(true);
  setSizePolicy(QSizePolicy::Preferred, QSizePolicy::Fixed);
}

void TopBarSizeCards::setConfig(const TopBarConfig::Config &c) {
  cfg_ = c;
  update();
}

QSize TopBarSizeCards::sizeHint() const { return QSize(5 * 124, 112); }

QRectF TopBarSizeCards::cell(int i) const {
  const qreal w = (width() - 4 * 10) / 5.0;
  return QRectF(i * (w + 10), 0, w, 110);
}

int TopBarSizeCards::at(const QPoint &p) const {
  for (int i = 0; i < TopBarConfig::sizes().size(); ++i)
    if (cell(i).contains(p)) return i;
  return -1;
}

void TopBarSizeCards::paintEvent(QPaintEvent *) {
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);
  const MatraKiPalette p = ThemeManager::instance().palette();
  /* The mini bars only change with theme / buttons / mode: cached. */
  TopBarConfig::Config base = cfg_;
  base.dock = QStringLiteral("float");
  base.mode = QStringLiteral("compact");
  base.labels = false;
  const QString key = QStringLiteral("%1|%2|%3|%4|%5|%6")
                          .arg(base.theme, base.accent, TopBarConfig::serializeItems(base.items), base.indicator)
                          .arg(p.dark).arg(devicePixelRatioF());
  if (key != cacheKey_) {
    cacheKey_ = key;
    cache_.clear();
    for (const TopBarConfig::SizePreset &s : TopBarConfig::sizes()) {
      TopBarConfig::Config c = base;
      c.size = QString::fromLatin1(s.id);
      c.mode = QStringLiteral("full");
      c.indicator = QStringLiteral("letter");
      c.items = {{QStringLiteral("voice"), Show::Pinned}, {QStringLiteral("mode"), Show::Pinned}, {QStringLiteral("menu"), Show::Pinned}};
      /* one scale for every card, so the sizes compare */
      cache_.append(miniBar(c, 0.54, devicePixelRatioF(), 1.0, p.dark));
    }
  }
  for (int i = 0; i < TopBarConfig::sizes().size(); ++i) {
    const TopBarConfig::SizePreset &s = TopBarConfig::sizes().at(i);
    const QRectF r = cell(i).adjusted(1, 1, -1, -1);
    const bool cur = cfg_.size == QLatin1String(s.id);
    g.setPen(QPen(cur ? col(p.accent) : col(p.border), cur ? 2 : 1));
    g.setBrush(cur ? col(p.accentSoft) : (i == hover_ ? col(p.surfaceAlt) : col(p.surface)));
    g.drawRoundedRect(r, 10, 10);
    const QPixmap &pm = cache_.at(i);
    const QSizeF ps = QSizeF(pm.size()) / pm.devicePixelRatio();
    g.save();
    g.setClipRect(r.adjusted(4, 4, -4, 0));
    g.drawPixmap(QPointF(r.center().x() - ps.width() / 2, r.top() + 8 + (50 - ps.height()) / 2), pm);
    g.restore();
    g.setPen(col(p.text));
    g.setFont(OskPaint::tiro(15));
    g.drawText(QRectF(r.left(), r.top() + 62, r.width(), 22), Qt::AlignCenter, QString::fromUtf8(s.bn));
    g.setPen(col(p.textMuted));
    g.setFont(OskPaint::ui(11));
    g.drawText(QRectF(r.left(), r.top() + 84, r.width(), 18), Qt::AlignCenter,
               i == 1 ? QStringLiteral("%1 px · ডিফল্ট").arg(s.height) : QStringLiteral("%1 px").arg(s.height));
  }
}

void TopBarSizeCards::mouseMoveEvent(QMouseEvent *e) {
  const int h = at(e->pos());
  if (h != hover_) {
    hover_ = h;
    update();
  }
}

void TopBarSizeCards::leaveEvent(QEvent *) {
  hover_ = -1;
  update();
}

void TopBarSizeCards::mouseReleaseEvent(QMouseEvent *e) {
  const int i = at(e->pos());
  if (i >= 0) emit picked(QString::fromLatin1(TopBarConfig::sizes().at(i).id));
}

bool TopBarSizeCards::event(QEvent *e) {
  if (e->type() == QEvent::ToolTip) {
    auto *he = static_cast<QHelpEvent *>(e);
    const int i = at(he->pos());
    if (i >= 0) {
      const TopBarConfig::SizePreset &s = TopBarConfig::sizes().at(i);
      QToolTip::showText(he->globalPos(), QStringLiteral("%1 — %2 (%3 px)").arg(QString::fromUtf8(s.bn), QString::fromLatin1(s.en)).arg(s.height), this);
    } else {
      QToolTip::hideText();
    }
    return true;
  }
  return QWidget::event(e);
}

/* ================================================================== */
/*  Button order list                                                  */
/* ================================================================== */

TopBarButtonList::TopBarButtonList(QWidget *parent) : QWidget(parent) {
  setMouseTracking(true);
  setSizePolicy(QSizePolicy::Preferred, QSizePolicy::Fixed);
}

void TopBarButtonList::setItems(const QList<TopBarConfig::Item> &items) {
  items_ = items;
  updateGeometry();
  setFixedHeight(sizeHint().height());
  update();
}

QSize TopBarButtonList::sizeHint() const { return QSize(560, qMax(1, int(items_.size())) * kRow + 2); }

QRectF TopBarButtonList::chipRect(int row, int chip) const {
  const qreal cw = 82, gap = 6;
  const qreal right = width() - 8;
  const qreal x = right - (3 - chip) * cw - (2 - chip) * gap;
  return QRectF(x, row * kRow + 7, cw, kRow - 14);
}

void TopBarButtonList::paintEvent(QPaintEvent *) {
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);
  const MatraKiPalette p = ThemeManager::instance().palette();
  static const char *chipText[] = {"সবসময়", "হোভারে", "লুকানো"};
  auto drawRow = [&](int i, qreal y, bool lifted) {
    const TopBarConfig::Item &it = items_.at(i);
    const QRectF rr(1, y + 1, width() - 2, kRow - 2);
    if (lifted) {
      g.setPen(QPen(col(p.accent), 1.5));
      g.setBrush(col(p.surface));
      g.drawRoundedRect(rr, 8, 8);
    } else if (i == hoverRow_) {
      g.setPen(Qt::NoPen);
      g.setBrush(col(p.surfaceAlt));
      g.drawRoundedRect(rr, 8, 8);
    }
    /* grip */
    g.setPen(Qt::NoPen);
    g.setBrush(col(p.textMuted));
    for (int a = 0; a < 3; ++a)
      for (int b = 0; b < 2; ++b) g.drawEllipse(QPointF(12 + b * 5, y + kRow / 2.0 - 5 + a * 5), 1.3, 1.3);
    /* icon */
    const QRectF ib(28, y + (kRow - 18) / 2.0, 18, 18);
    const QString &id = it.id;
    MatraKiIcons::Glyph gl = MatraKiIcons::None;
    if (id == QLatin1String("voice")) gl = MatraKiIcons::Mic;
    else if (id == QLatin1String("pause")) gl = MatraKiIcons::Pause;
    else if (id == QLatin1String("clip")) gl = MatraKiIcons::Clipboard;
    else if (id == QLatin1String("osk")) gl = MatraKiIcons::KeyboardShow;
    else if (id == QLatin1String("notes")) gl = MatraKiIcons::Notes;
    else if (id == QLatin1String("settings")) gl = MatraKiIcons::Settings;
    else if (id == QLatin1String("close")) gl = MatraKiIcons::Close;
    else if (id == QLatin1String("layout")) gl = MatraKiIcons::Keyboard;
    if (gl != MatraKiIcons::None) {
      g.drawPixmap(ib, MatraKiIcons::pixmap(gl, col(p.icon), 18, devicePixelRatioF()), QRectF());
    } else if (id == QLatin1String("menu")) {
      g.drawPixmap(ib, MatraKiLogo::render(18, col(p.brand), col(p.danger), QColor(), 0, devicePixelRatioF()), QRectF());
    } else {
      g.setPen(Qt::NoPen);
      g.setBrush(col(p.accent));
      g.drawRoundedRect(ib.adjusted(0, 3, 0, -3), 4, 4);
      g.setPen(Appearance::contrastOn(col(p.accent)));
      g.setFont(OskPaint::tiro(10));
      g.drawText(ib, Qt::AlignCenter, QStringLiteral("অ"));
    }
    g.setPen(col(p.text));
    g.setFont(OskPaint::tiro(14));
    const qreal textRight = chipRect(0, 0).left() - 8;
    QString name = TopBarConfig::itemLabel(id);
    if (id == QLatin1String("menu")) name += QStringLiteral(" (টানার হাতল)");
    g.drawText(QRectF(56, y, textRight - 56, kRow), Qt::AlignLeft | Qt::AlignVCenter,
               QFontMetrics(g.font()).elidedText(name, Qt::ElideRight, int(textRight - 56)));
    for (int c = 0; c < 3; ++c) {
      QRectF cr = chipRect(0, c);
      cr.moveTop(y + 7);
      const bool on = int(it.show) == c;
      const bool disabled = id == QLatin1String("menu") && c == 2;
      g.setPen(QPen(on ? col(p.accent) : col(p.border), 1));
      g.setBrush(on ? col(p.accentSoft) : (hoverRow_ == i && hoverChip_ == c && !disabled ? col(p.surfaceAlt) : QColor(Qt::transparent)));
      g.drawRoundedRect(cr.adjusted(0.5, 0.5, -0.5, -0.5), cr.height() / 2, cr.height() / 2);
      g.setPen(disabled ? col(p.border) : on ? col(p.accent) : col(p.textMuted));
      g.setFont(OskPaint::tiro(12));
      g.drawText(cr, Qt::AlignCenter, QString::fromUtf8(chipText[c]));
    }
  };
  for (int i = 0; i < items_.size(); ++i) {
    if (dragging_ && i == dragRow_) continue;
    drawRow(i, i * kRow, false);
    if (i + 1 < items_.size()) {
      g.setPen(QPen(col(p.borderSoft), 1));
      g.drawLine(QPointF(10, (i + 1) * kRow), QPointF(width() - 10, (i + 1) * kRow));
    }
  }
  if (dragging_ && dragRow_ >= 0) drawRow(dragRow_, qBound(0, dragY_ - dragOffset_, height() - kRow), true);
}

void TopBarButtonList::mousePressEvent(QMouseEvent *e) {
  if (e->button() != Qt::LeftButton) return;
  const int r = e->pos().y() / kRow;
  if (r < 0 || r >= items_.size()) return;
  for (int c = 0; c < 3; ++c) {
    QRectF cr = chipRect(r, c);
    if (cr.contains(e->pos())) {
      if (items_[r].id == QLatin1String("menu") && c == 2) return;
      items_[r].show = static_cast<Show>(c);
      update();
      emit changed();
      return;
    }
  }
  dragRow_ = r;
  dragOffset_ = e->pos().y() - r * kRow;
  dragY_ = e->pos().y();
  pressAt_ = e->pos();
  dragging_ = false;
}

void TopBarButtonList::mouseMoveEvent(QMouseEvent *e) {
  if (dragRow_ >= 0 && (e->buttons() & Qt::LeftButton)) {
    if (!dragging_ && (e->pos() - pressAt_).manhattanLength() > 4) {
      dragging_ = true;
      setCursor(Qt::ClosedHandCursor);
    }
    if (dragging_) {
      dragY_ = e->pos().y();
      const int target = qBound(0, (dragY_ - dragOffset_ + kRow / 2) / kRow, int(items_.size()) - 1);
      if (target != dragRow_) {
        items_.move(dragRow_, target);
        dragRow_ = target;
        emit changed();
      }
      update();
    }
    return;
  }
  const int r = e->pos().y() / kRow;
  int chip = -1;
  for (int c = 0; c < 3; ++c)
    if (r >= 0 && r < items_.size() && chipRect(r, c).contains(e->pos())) chip = c;
  if (r != hoverRow_ || chip != hoverChip_) {
    hoverRow_ = (r >= 0 && r < items_.size()) ? r : -1;
    hoverChip_ = chip;
    setCursor(chip >= 0 ? Qt::PointingHandCursor : Qt::OpenHandCursor);
    update();
  }
}

void TopBarButtonList::mouseReleaseEvent(QMouseEvent *) {
  dragRow_ = -1;
  if (dragging_) {
    dragging_ = false;
    setCursor(Qt::OpenHandCursor);
    update();
  }
}

void TopBarButtonList::leaveEvent(QEvent *) {
  hoverRow_ = hoverChip_ = -1;
  update();
}

/* ================================================================== */
/*  Theme tiles                                                        */
/* ================================================================== */

TopBarThemeTiles::TopBarThemeTiles(QWidget *parent) : QWidget(parent) {
  setMouseTracking(true);
  ids_ = TopBarConfig::specialThemes();
  for (const OskTheme::Theme &t : OskTheme::all()) ids_ << QString::fromLatin1(t.id);
  QSizePolicy sp(QSizePolicy::Preferred, QSizePolicy::Preferred);
  sp.setHeightForWidth(true);
  setSizePolicy(sp);
}

void TopBarThemeTiles::setConfig(const TopBarConfig::Config &c) {
  cfg_ = c;
  update();
}

int TopBarThemeTiles::cols(int w) const { return qMax(2, (w + 10) / 160); }

int TopBarThemeTiles::heightForWidth(int w) const {
  const int n = cols(w);
  const int rows = (ids_.size() + n - 1) / n;
  return rows * 78 + (rows - 1) * 10 + 2;
}

QRectF TopBarThemeTiles::tile(int i, int w) const {
  const int n = cols(w);
  const qreal tw = (w - (n - 1) * 10) / qreal(n);
  return QRectF((i % n) * (tw + 10), (i / n) * 88, tw, 78);
}

int TopBarThemeTiles::at(const QPoint &p) const {
  for (int i = 0; i < ids_.size(); ++i)
    if (tile(i, width()).contains(p)) return i;
  return -1;
}

void TopBarThemeTiles::paintEvent(QPaintEvent *) {
  QPainter g(this);
  g.setRenderHint(QPainter::Antialiasing);
  const MatraKiPalette p = ThemeManager::instance().palette();
  const QString key = QStringLiteral("%1|%2|%3|%4|%5|%6")
                          .arg(cfg_.accent, Appearance::oskTheme(), cfg_.indicator)
                          .arg(p.dark).arg(devicePixelRatioF()).arg(cfg_.radius);
  if (key != cacheKey_) {
    cacheKey_ = key;
    cache_.clear();
  }
  for (int i = 0; i < ids_.size(); ++i) {
    const QString &id = ids_.at(i);
    const QRectF r = tile(i, width()).adjusted(1, 1, -1, -1);
    const bool cur = cfg_.theme == id;
    g.setPen(QPen(cur ? col(p.accent) : col(p.border), cur ? 2 : 1));
    g.setBrush(cur ? col(p.accentSoft) : (i == hover_ ? col(p.surfaceAlt) : col(p.surface)));
    g.drawRoundedRect(r, 10, 10);
    QPixmap pm = cache_.value(id);
    if (pm.isNull()) {
      TopBarConfig::Config c;
      c.theme = id;
      c.accent = cfg_.accent;
      c.radius = cfg_.radius;
      c.indicator = QStringLiteral("short");
      c.items = {{QStringLiteral("voice"), Show::Pinned}, {QStringLiteral("mode"), Show::Pinned},
                 {QStringLiteral("clip"), Show::Pinned}, {QStringLiteral("settings"), Show::Pinned},
                 {QStringLiteral("menu"), Show::Pinned}};
      pm = miniBar(c, 1.0, devicePixelRatioF(), 1.0, p.dark);
      cache_.insert(id, pm);
    }
    const QSizeF ps = QSizeF(pm.size()) / pm.devicePixelRatio();
    const qreal sc = qMin<qreal>(1.0, (r.width() - 16) / ps.width());
    const QSizeF ds = ps * sc;
    g.drawPixmap(QRectF(r.center().x() - ds.width() / 2, r.top() + 10, ds.width(), ds.height()), pm, QRectF(QPointF(0, 0), pm.size()));
    g.setPen(col(p.text));
    g.setFont(OskPaint::tiro(13));
    g.drawText(QRectF(r.left() + 4, r.top() + 44, r.width() - 8, 26), Qt::AlignCenter,
               QFontMetrics(g.font()).elidedText(TopBarConfig::themeLabel(id), Qt::ElideRight, int(r.width() - 8)));
  }
}

void TopBarThemeTiles::mouseMoveEvent(QMouseEvent *e) {
  const int h = at(e->pos());
  if (h != hover_) {
    hover_ = h;
    setCursor(h >= 0 ? Qt::PointingHandCursor : Qt::ArrowCursor);
    if (h >= 0) {
      const QString &id = ids_.at(h);
      QString en;
      for (const OskTheme::Theme &t : OskTheme::all())
        if (id == QLatin1String(t.id)) en = QString::fromLatin1(t.en);
      if (id == QLatin1String("classic")) en = QStringLiteral("Classic — follows the app's light / dark look");
      if (id == QLatin1String("osk")) en = QStringLiteral("Same as the on-screen keyboard");
      if (id == QLatin1String("auto")) en = QStringLiteral("Auto — Clean Light / Dark Onyx");
      setToolTip(en);
    }
    update();
  }
}

void TopBarThemeTiles::leaveEvent(QEvent *) {
  hover_ = -1;
  update();
}

void TopBarThemeTiles::mouseReleaseEvent(QMouseEvent *e) {
  const int i = at(e->pos());
  if (i >= 0) emit picked(ids_.at(i));
}

/* ================================================================== */
/*  The page                                                           */
/* ================================================================== */

QLabel *TopBarSettingsDialog::section(const QString &text) {
  QLabel *l = new QLabel(text, this);
  l->setObjectName(QStringLiteral("fuSection"));
  return l;
}

/* One settings row: label (+ muted line) on the left, the control on
   the right, both centred on the same row — each row is its own box, so
   a wrapped label can never push the controls into the next row. */
QWidget *TopBarSettingsDialog::row(const QString &label, const QString &sub, QWidget *control) {
  QWidget *w = new QWidget(this);
  w->setObjectName(QStringLiteral("tbRow"));
  auto *h = new QHBoxLayout(w);
  h->setContentsMargins(0, 4, 0, 4);
  h->setSpacing(12);
  auto *texts = new QVBoxLayout();
  texts->setSpacing(1);
  QLabel *l = new QLabel(label, w);
  l->setWordWrap(true);
  texts->addWidget(l);
  if (!sub.isEmpty()) {
    QLabel *s = new QLabel(sub, w);
    s->setObjectName(QStringLiteral("fuMuted"));
    s->setWordWrap(true);
    texts->addWidget(s);
  }
  h->addLayout(texts, 1);
  if (control) h->addWidget(control, 0, Qt::AlignVCenter | Qt::AlignRight);
  w->setMinimumHeight(40);
  return w;
}

QWidget *TopBarSettingsDialog::slider(QSlider **s, int min, int max, int step, const QString &suffix, QLabel **valueLabel) {
  QWidget *w = new QWidget(this);
  auto *h = new QHBoxLayout(w);
  h->setContentsMargins(0, 0, 0, 0);
  h->setSpacing(8);
  *s = new QSlider(Qt::Horizontal, w);
  (*s)->setRange(min, max);
  (*s)->setSingleStep(step);
  (*s)->setPageStep(step);
  (*s)->setFixedWidth(190);
  *valueLabel = new QLabel(w);
  (*valueLabel)->setMinimumWidth(64);
  (*valueLabel)->setAlignment(Qt::AlignRight | Qt::AlignVCenter);
  h->addWidget(*s);
  h->addWidget(*valueLabel);
  QLabel *vl = *valueLabel;
  QSlider *sl = *s;
  connect(sl, &QSlider::valueChanged, this, [this, vl, suffix, step, sl](int v) {
    if (step > 1 && v % step) {
      sl->setValue(qRound(v / double(step)) * step);
      return;
    }
    vl->setText(FeatureUi::banglaDigits(QString::number(v)) + suffix);
    changed();
  });
  return w;
}

TopBarSettingsDialog::TopBarSettingsDialog(const TopBarConfig::Config &current, QWidget *parent)
    : FeatureDialog(QStringLiteral("টপবার"),
                    QStringLiteral("আকার, বোতাম, মোড, অবস্থান ও থিম — বদলালে উপরের প্রিভিউ আর আসল টপবার সাথে সাথে বদলায়।"), parent),
      cfg_(current), original_(current) {
  resize(780, 860);
  const MatraKiPalette pal = ThemeManager::instance().palette();

  /* Live preview stage (not scrolled). */
  stage_ = new QFrame(this);
  stage_->setObjectName(QStringLiteral("tbStage"));
  stage_->setStyleSheet(QStringLiteral("QFrame#tbStage { background-color:%1; border:1px solid %2; border-radius:12px; }")
                            .arg(pal.dark ? QStringLiteral("#15171A") : QStringLiteral("#E9EDF2"), pal.borderSoft));
  auto *sv = new QVBoxLayout(stage_);
  sv->setContentsMargins(18, 10, 18, 10);
  sv->setSpacing(6);
  auto stageRow = [&](BarView **v, QLabel **l, const QString &text) {
    auto *r = new QHBoxLayout();
    r->setSpacing(12);
    *l = new QLabel(text, stage_);
    (*l)->setObjectName(QStringLiteral("fuMuted"));
    (*l)->setFixedWidth(78);
    *v = new BarView(stage_);
    (*v)->setInteractive(false);
    r->addWidget(*l, 0, Qt::AlignVCenter);
    r->addWidget(*v, 0, Qt::AlignLeft | Qt::AlignVCenter);
    r->addStretch(1);
    sv->addLayout(r);
  };
  stageRow(&pvClosed_, &pvClosedLbl_, QStringLiteral("এমনিতে"));
  stageRow(&pvOpen_, &pvOpenLbl_, QStringLiteral("মাউস আনলে"));
  stage_->installEventFilter(this);
  body()->addWidget(stage_);

  scroll_ = new QScrollArea(this);
  scroll_->setWidgetResizable(true);
  scroll_->setFrameShape(QFrame::NoFrame);
  scroll_->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
  auto *content = new QWidget(scroll_);
  content->setObjectName(QStringLiteral("tbContent"));
  content->setStyleSheet(QStringLiteral("QWidget#tbContent { background: transparent; }"));
  scroll_->viewport()->setAutoFillBackground(false);
  auto *cv = new QVBoxLayout(content);
  cv->setContentsMargins(0, 4, 10, 4);
  cv->setSpacing(4);

  /* Size */
  QLabel *s1 = section(QStringLiteral("আকার"));
  sections_.insert(QStringLiteral("size"), s1);
  cv->addWidget(s1);
  sizes_ = new TopBarSizeCards(content);
  cv->addWidget(sizes_);
  perDpi_ = new MatraKiToggle(content);
  cv->addWidget(row(QStringLiteral("প্রতিটি মনিটরের স্কেলিংয়ের জন্য আলাদা মনে রাখুক"),
                    QStringLiteral("১০০ %, ১৫০ % … প্রতিটি স্কেলে শেষ বেছে নেওয়া আকার"), perDpi_));

  /* Buttons */
  QLabel *s2 = section(QStringLiteral("বোতাম ও ক্রম"));
  sections_.insert(QStringLiteral("buttons"), s2);
  cv->addWidget(s2);
  QLabel *hint = new QLabel(QStringLiteral("সারি টেনে ক্রম বদলান · «সবসময়» = সবসময় দেখা যায়, «হোভারে» = মাউস আনলে খোলে"), content);
  hint->setObjectName(QStringLiteral("fuMuted"));
  hint->setWordWrap(true);
  cv->addWidget(hint);
  buttons_ = new TopBarButtonList(content);
  cv->addWidget(buttons_);
  QPushButton *resetOrder = new QPushButton(QStringLiteral("ডিফল্ট ক্রমে ফেরান"), content);
  resetOrder->setObjectName(QStringLiteral("fuGhost"));
  cv->addWidget(resetOrder, 0, Qt::AlignLeft);
  {
    QWidget *seg = new QWidget(content);
    auto *h = new QHBoxLayout(seg);
    h->setContentsMargins(0, 0, 0, 0);
    h->setSpacing(6);
    iconOnly_ = new QPushButton(QStringLiteral("শুধু আইকন"), seg);
    iconText_ = new QPushButton(QStringLiteral("আইকন + লেখা"), seg);
    for (QPushButton *b : {iconOnly_, iconText_}) {
      b->setObjectName(QStringLiteral("fuChip"));
      b->setCheckable(true);
      b->setAutoExclusive(true);
      h->addWidget(b);
    }
    cv->addWidget(row(QStringLiteral("লেবেল"), QString(), seg));
  }
  layoutName_ = new MatraKiToggle(content);
  cv->addWidget(row(QStringLiteral("লেআউটের নাম দেখাক"), QStringLiteral("বন্ধ থাকলে শুধু কীবোর্ড আইকন"), layoutName_));
  indicator_ = new QComboBox(content);
  for (const QString &i : TopBarConfig::indicators()) indicator_->addItem(TopBarConfig::indicatorLabel(i), i);
  cv->addWidget(row(QStringLiteral("বাংলা / English চিহ্ন"), QString(), indicator_));

  /* Mode */
  QLabel *s3 = section(QStringLiteral("মোড ও অবস্থান"));
  sections_.insert(QStringLiteral("mode"), s3);
  cv->addWidget(s3);
  mode_ = new QComboBox(content);
  for (const QString &m : TopBarConfig::modes()) mode_->addItem(TopBarConfig::modeLabel(m), m);
  cv->addWidget(row(QStringLiteral("মোড"), QStringLiteral("অটো-হাইড: মাউস সরালে কাছের কিনারায় সরে যায়, সরু দাগটুকু থাকে"), mode_));
  dock_ = new QComboBox(content);
  for (const QString &d : TopBarConfig::docks()) dock_->addItem(TopBarConfig::dockLabel(d), d);
  cv->addWidget(row(QStringLiteral("অবস্থান"), QString(), dock_));
  lock_ = new MatraKiToggle(content);
  cv->addWidget(row(QStringLiteral("অবস্থান লক"), QStringLiteral("টেনে সরানো যাবে না"), lock_));
  onTop_ = new MatraKiToggle(content);
  cv->addWidget(row(QStringLiteral("সবসময় সবার উপরে"), QString(), onTop_));
  cv->addWidget(row(QStringLiteral("খোলার আগে অপেক্ষা"), QStringLiteral("মাউস আনার কতক্ষণ পরে বোতামগুলো খুলবে"),
                    slider(&openDelay_, 0, 1500, 50, QStringLiteral(" ms"), &openDelayV_)));
  cv->addWidget(row(QStringLiteral("বন্ধের আগে অপেক্ষা"), QStringLiteral("মাউস সরানোর কতক্ষণ পরে গুটিয়ে / লুকিয়ে যাবে"),
                    slider(&closeDelay_, 200, 5000, 100, QStringLiteral(" ms"), &closeDelayV_)));

  /* Look */
  QLabel *s4 = section(QStringLiteral("চেহারা"));
  sections_.insert(QStringLiteral("look"), s4);
  cv->addWidget(s4);
  cv->addWidget(row(QStringLiteral("স্বচ্ছতা"), QString(), slider(&opacity_, 40, 100, 1, QStringLiteral(" %"), &opacityV_)));
  cv->addWidget(row(QStringLiteral("কোণের গোলভাব"), QString(), slider(&radius_, 0, 24, 1, QStringLiteral(" px"), &radiusV_)));
  cv->addWidget(row(QStringLiteral("বোতামের মাঝে ফাঁক"), QString(), slider(&spacing_, 0, 10, 1, QStringLiteral(" px"), &spacingV_)));

  /* Themes */
  QLabel *s5 = section(QStringLiteral("থিম"));
  sections_.insert(QStringLiteral("themes"), s5);
  cv->addWidget(s5);
  themes_ = new TopBarThemeTiles(content);
  cv->addWidget(themes_);
  {
    QWidget *acc = new QWidget(content);
    auto *h = new QHBoxLayout(acc);
    h->setContentsMargins(0, 0, 0, 0);
    h->setSpacing(6);
    accent_ = new QPushButton(acc);
    accent_->setFixedSize(110, 30);
    accentClear_ = new QPushButton(QStringLiteral("থিমের রং"), acc);
    accentClear_->setObjectName(QStringLiteral("fuGhost"));
    h->addWidget(accentClear_);
    h->addWidget(accent_);
    cv->addWidget(row(QStringLiteral("নিজের মূল রং (Accent)"), QStringLiteral("বাংলা পিল ও হাইলাইটের রং"), acc));
  }
  cv->addStretch(1);
  scroll_->setWidget(content);
  body()->addWidget(scroll_, 1);

  QPushButton *reset = new QPushButton(QStringLiteral("সব ডিফল্টে ফেরান"), this);
  QPushButton *cancel = new QPushButton(QStringLiteral("বাতিল"), this);
  QPushButton *ok = new QPushButton(QStringLiteral("সংরক্ষণ"), this);
  ok->setObjectName(QStringLiteral("fuPrimary"));
  footer()->addWidget(reset);
  footer()->addStretch(1);
  footer()->addWidget(cancel);
  footer()->addWidget(ok);

  connect(sizes_, &TopBarSizeCards::picked, this, [this](const QString &id) {
    cfg_.size = id;
    changed();
  });
  connect(buttons_, &TopBarButtonList::changed, this, [this]() { changed(); });
  connect(resetOrder, &QPushButton::clicked, this, [this]() {
    buttons_->setItems(TopBarConfig::defaultItems());
    changed();
  });
  for (MatraKiToggle *t : {perDpi_, layoutName_, lock_, onTop_}) connect(t, &MatraKiToggle::toggled, this, [this]() { changed(); });
  for (QPushButton *b : {iconOnly_, iconText_}) connect(b, &QPushButton::toggled, this, [this]() { changed(); });
  for (QComboBox *c : {mode_, dock_, indicator_}) c->setFixedWidth(236);
  for (QComboBox *c : {mode_, dock_, indicator_})
    connect(c, QOverload<int>::of(&QComboBox::currentIndexChanged), this, [this]() { changed(); });
  connect(themes_, &TopBarThemeTiles::picked, this, [this](const QString &id) {
    cfg_.theme = id;
    changed();
  });
  connect(accent_, &QPushButton::clicked, this, [this]() {
    const QColor start = cfg_.accent.isEmpty() ? QColor(ThemeManager::instance().palette().accent) : QColor(cfg_.accent);
    const QColor c = QColorDialog::getColor(start, this, QStringLiteral("মূল রং"));
    if (!c.isValid()) return;
    cfg_.accent = c.name();
    fill();
    changed();
  });
  connect(accentClear_, &QPushButton::clicked, this, [this]() {
    cfg_.accent.clear();
    fill();
    changed();
  });
  connect(reset, &QPushButton::clicked, this, [this]() {
    const bool perDpi = cfg_.sizePerDpi;
    cfg_ = TopBarConfig::Config();
    cfg_.sizePerDpi = perDpi;
    fill();
    changed();
  });
  connect(cancel, &QPushButton::clicked, this, &TopBarSettingsDialog::reject);
  connect(ok, &QPushButton::clicked, this, [this]() {
    done_ = true;
    emit saved(cfg_);
    accept();
  });
  for (MatraKiToggle *t : {perDpi_, layoutName_, lock_, onTop_}) {
    t->setOnColor(pal.accent);
    t->setOffColor(pal.dark ? pal.border : pal.keyBorder);
    t->setFocusColor(pal.accent);
  }
  fill();
  updatePreview();
}

void TopBarSettingsDialog::fill() {
  filling_ = true;
  sizes_->setConfig(cfg_);
  perDpi_->setChecked(cfg_.sizePerDpi);
  buttons_->setItems(cfg_.items);
  iconOnly_->setChecked(!cfg_.labels);
  iconText_->setChecked(cfg_.labels);
  layoutName_->setChecked(cfg_.showLayoutName);
  indicator_->setCurrentIndex(qMax(0, indicator_->findData(cfg_.indicator)));
  mode_->setCurrentIndex(qMax(0, mode_->findData(cfg_.mode)));
  dock_->setCurrentIndex(qMax(0, dock_->findData(cfg_.dock)));
  lock_->setChecked(cfg_.locked);
  onTop_->setChecked(cfg_.onTop);
  openDelay_->setValue(cfg_.openDelay);
  closeDelay_->setValue(cfg_.closeDelay);
  opacity_->setValue(cfg_.opacity);
  radius_->setValue(cfg_.radius);
  spacing_->setValue(cfg_.spacing);
  for (QSlider *s : {openDelay_, closeDelay_, opacity_, radius_, spacing_}) emit s->valueChanged(s->value());
  themes_->setConfig(cfg_);
  const MatraKiPalette p = ThemeManager::instance().palette();
  const QColor acc = cfg_.accent.isEmpty() ? QColor() : QColor(cfg_.accent);
  accent_->setText(acc.isValid() ? acc.name().toUpper() : QStringLiteral("বেছে নিন…"));
  accent_->setStyleSheet(acc.isValid() ? QStringLiteral("QPushButton { background-color:%1; color:%2; border:1px solid %3; border-radius:7px; }")
                                             .arg(acc.name(), Appearance::contrastOn(acc).name(), p.border)
                                       : QString());
  accentClear_->setEnabled(acc.isValid());
  filling_ = false;
}

void TopBarSettingsDialog::changed() {
  if (filling_) return;
  cfg_.sizePerDpi = perDpi_->isChecked();
  cfg_.items = buttons_->items();
  cfg_.labels = iconText_->isChecked();
  cfg_.showLayoutName = layoutName_->isChecked();
  cfg_.indicator = indicator_->currentData().toString();
  cfg_.mode = mode_->currentData().toString();
  cfg_.dock = dock_->currentData().toString();
  cfg_.locked = lock_->isChecked();
  cfg_.onTop = onTop_->isChecked();
  cfg_.openDelay = openDelay_->value();
  cfg_.closeDelay = closeDelay_->value();
  cfg_.opacity = opacity_->value();
  cfg_.radius = radius_->value();
  cfg_.spacing = spacing_->value();
  sizes_->setConfig(cfg_);
  themes_->setConfig(cfg_);
  updatePreview();
  emit previewChanged(cfg_);
}

void TopBarSettingsDialog::updatePreview() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  const bool compact = cfg_.mode == QLatin1String("compact");
  /* Big sizes are shown scaled down so the open bar fits the stage. */
  const qreal dpr = devicePixelRatioF();
  qreal scale = 1.0;
  {
    BarModel probe;
    probe.setConfig(cfg_);
    probe.setDark(p.dark);
    probe.setScale(1.0, dpr);
    probe.setExpand(1.0);
    const QSize fs = probe.fullSize();
    const int avail = qMax(200, stage_->width() - 36 - 78 - 12);
    const int availH = 150;
    if (fs.width() > avail) scale = qMin(scale, avail / qreal(fs.width()));
    if (fs.height() > availH) scale = qMin(scale, availH / qreal(fs.height()));
  }
  for (BarView *v : {pvClosed_, pvOpen_}) {
    BarModel &m = v->model();
    m.setConfig(cfg_);
    m.setDark(p.dark);
    m.setOskTheme(Appearance::oskTheme());
    BarState s;
    m.setState(s);
    m.setScale(scale, dpr);
    m.setExpand(v == pvOpen_ ? 1.0 : 0.0);
    v->refresh();
  }
  /* The stage shows the window opacity too. */
  auto setOpacity = [this](BarView *v) {
    v->setWindowOpacity(1.0);
    if (cfg_.opacity < 100) {
      auto *eff = qobject_cast<QGraphicsOpacityEffect *>(v->graphicsEffect());
      if (!eff) {
        eff = new QGraphicsOpacityEffect(v);
        v->setGraphicsEffect(eff);
      }
      eff->setOpacity(cfg_.opacity / 100.0);
    } else {
      v->setGraphicsEffect(nullptr);
    }
  };
  setOpacity(pvClosed_);
  setOpacity(pvOpen_);
  const bool split = compact && pvClosed_->model().hasHoverItems();
  pvClosed_->setVisible(true);
  pvClosedLbl_->setText(split ? QStringLiteral("এমনিতে") : cfg_.mode == QLatin1String("autohide") ? QStringLiteral("দেখা গেলে") : QStringLiteral("টপবার"));
  pvOpen_->setVisible(split);
  pvOpenLbl_->setVisible(split);
  const int h = pvClosed_->height() + (split ? pvOpen_->height() + 6 : 0);
  stage_->setFixedHeight(qMax(64, h + 22));
}

bool TopBarSettingsDialog::eventFilter(QObject *o, QEvent *e) {
  if (o == stage_ && e->type() == QEvent::Resize && !inPreview_) {
    inPreview_ = true;
    updatePreview();
    inPreview_ = false;
  }
  return FeatureDialog::eventFilter(o, e);
}

void TopBarSettingsDialog::reject() {
  if (!done_) {
    done_ = true;
    emit cancelled(original_);
  }
  FeatureDialog::reject();
}

void TopBarSettingsDialog::previewScrollTo(const QString &sectionId) {
  QWidget *w = sections_.value(sectionId);
  if (!w || !scroll_) return;
  scroll_->widget()->adjustSize();
  scroll_->verticalScrollBar()->setValue(w->y() - 4);
}
