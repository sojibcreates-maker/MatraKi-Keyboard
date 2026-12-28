/*
 *  MatraKi Keyboard — clipboard history (1.4.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "ClipboardHistory.h"

#include <QApplication>
#include <QClipboard>
#include <QHBoxLayout>
#include <QKeyEvent>
#include <QLabel>
#include <QLineEdit>
#include <QListWidget>
#include <QMenu>
#include <QMimeData>
#include <QPainter>
#include <QPushButton>
#include <QVBoxLayout>

#include "FeatureSettings.h"
#include "MatraKiIcons.h"
#include "TextTools.h"
#include "ThemeManager.h"
#include "WinIntegration.h"

/* ------------------------------------------------------------------ */
/*  Model                                                              */
/* ------------------------------------------------------------------ */

ClipboardHistory &ClipboardHistory::instance() {
  static ClipboardHistory *inst = new ClipboardHistory();  // lives as long as the app
  return *inst;
}

ClipboardHistory::ClipboardHistory() : QObject(qApp) {
  const QStringList pinned = FeatureSettings::store().value(QStringLiteral("clipboard/pinned")).toStringList();
  for (const QString &t : pinned) {
    ClipItem it;
    it.text = t;
    it.pinned = true;
    it.when = QDateTime::currentDateTime();
    items_ << it;
  }
  enabled_ = FeatureSettings::clipboardHistory();
  if (QClipboard *cb = QApplication::clipboard()) {
    connect(cb, &QClipboard::dataChanged, this, &ClipboardHistory::onClipboardChanged);
  }
}

void ClipboardHistory::setEnabled(bool on) {
  enabled_ = on;
  if (!on) clearUnpinned();
}

void ClipboardHistory::suppress(int ms) {
  suppressUntil_ = QDateTime::currentMSecsSinceEpoch() + ms;
}

void ClipboardHistory::onClipboardChanged() {
  if (!enabled_) return;
  if (QDateTime::currentMSecsSinceEpoch() < suppressUntil_) return;
  if (WinIntegration::clipboardContentIsPrivate()) return;  // password managers
  QClipboard *cb = QApplication::clipboard();
  const QMimeData *md = cb ? cb->mimeData() : nullptr;
  if (!md || !md->hasText()) return;
  add(md->text());
}

void ClipboardHistory::add(const QString &raw) {
  QString text = raw;
  if (text.trimmed().isEmpty()) return;
  if (text.size() > kMaxChars) text.truncate(kMaxChars);
  /* Already there: move it to the top (pinned items stay where they are). */
  for (int i = 0; i < items_.size(); ++i) {
    if (items_[i].text == text) {
      if (items_[i].pinned) return;
      items_.removeAt(i);
      break;
    }
  }
  ClipItem it;
  it.text = text;
  it.when = QDateTime::currentDateTime();
  int firstUnpinned = 0;
  while (firstUnpinned < items_.size() && items_[firstUnpinned].pinned) ++firstUnpinned;
  items_.insert(firstUnpinned, it);
  /* Keep at most 30 unpinned entries. */
  int unpinned = 0;
  for (int i = 0; i < items_.size(); ++i) {
    if (!items_[i].pinned && ++unpinned > kMaxItems) {
      items_.removeAt(i);
      --i;
    }
  }
  emit changed();
}

void ClipboardHistory::togglePin(int index) {
  if (index < 0 || index >= items_.size()) return;
  ClipItem it = items_.takeAt(index);
  it.pinned = !it.pinned;
  int firstUnpinned = 0;
  while (firstUnpinned < items_.size() && items_[firstUnpinned].pinned) ++firstUnpinned;
  items_.insert(it.pinned ? 0 : firstUnpinned, it);
  savePinned();
  emit changed();
}

void ClipboardHistory::remove(int index) {
  if (index < 0 || index >= items_.size()) return;
  const bool wasPinned = items_[index].pinned;
  items_.removeAt(index);
  if (wasPinned) savePinned();
  emit changed();
}

void ClipboardHistory::clearUnpinned() {
  for (int i = items_.size() - 1; i >= 0; --i) {
    if (!items_[i].pinned) items_.removeAt(i);
  }
  emit changed();
}

void ClipboardHistory::clearAll() {
  items_.clear();
  savePinned();
  emit changed();
}

void ClipboardHistory::savePinned() {
  QStringList pinned;
  for (const ClipItem &it : items_) {
    if (it.pinned) pinned << it.text;
  }
  FeatureSettings::store().setValue(QStringLiteral("clipboard/pinned"), pinned);
}

/* ------------------------------------------------------------------ */
/*  Popup                                                              */
/* ------------------------------------------------------------------ */

namespace {
QPixmap pinPixmap(const QColor &color, int size) {
  const qreal dpr = qApp->devicePixelRatio();
  QPixmap pm(QSize(size, size) * dpr);
  pm.setDevicePixelRatio(dpr);
  pm.fill(Qt::transparent);
  QPainter p(&pm);
  p.setRenderHint(QPainter::Antialiasing);
  p.setPen(Qt::NoPen);
  p.setBrush(color);
  const qreal s = size;
  /* Push-pin: round head, short body, needle. */
  p.drawEllipse(QRectF(s * 0.28, s * 0.06, s * 0.44, s * 0.40));
  p.drawRect(QRectF(s * 0.40, s * 0.40, s * 0.20, s * 0.20));
  QPen needle(color, qMax(1.0, s * 0.09), Qt::SolidLine, Qt::RoundCap);
  p.setPen(needle);
  p.drawLine(QPointF(s * 0.5, s * 0.58), QPointF(s * 0.5, s * 0.94));
  return pm;
}

QString oneLine(const QString &t) {
  QString s = t;
  s.replace(QLatin1Char('\t'), QLatin1Char(' '));
  const QStringList lines = s.split(QLatin1Char('\n'));
  QString first = lines.first().trimmed();
  if (first.isEmpty()) {
    for (const QString &l : lines) {
      if (!l.trimmed().isEmpty()) {
        first = l.trimmed();
        break;
      }
    }
  }
  if (first.size() > 90) first = first.left(88) + QStringLiteral("…");
  const int more = lines.size() - 1;
  if (more > 0) first += QStringLiteral("   +%1 লাইন").arg(FeatureUi::banglaDigits(QString::number(more)));
  return first;
}
}  // namespace

ClipboardPanel::ClipboardPanel(QWidget *parent) : FloatingPanel(QStringLiteral("ক্লিপবোর্ড ইতিহাস"), parent) {
  setFixedWidth(420);
  search_ = new QLineEdit(this);
  search_->setPlaceholderText(QStringLiteral("খুঁজুন… (Search)"));
  search_->setClearButtonEnabled(true);
  search_->installEventFilter(this);
  body()->addWidget(search_);

  list_ = new QListWidget(this);
  list_->setUniformItemSizes(false);
  list_->setMinimumHeight(300);
  list_->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
  list_->setContextMenuPolicy(Qt::CustomContextMenu);
  list_->installEventFilter(this);
  body()->addWidget(list_, 1);

  empty_ = new QLabel(QStringLiteral("এখনও কিছু কপি করা হয়নি।\nযেকোনো অ্যাপে Ctrl+C চাপুন — লেখা এখানে জমা হবে।"), this);
  empty_->setObjectName(QStringLiteral("fuMuted"));
  empty_->setAlignment(Qt::AlignCenter);
  empty_->setMinimumHeight(120);
  body()->addWidget(empty_);

  auto *row = new QHBoxLayout();
  row->setSpacing(6);
  hint_ = new QLabel(QStringLiteral("Enter পেস্ট · Ctrl+P পিন · Del মুছুন"), this);
  hint_->setObjectName(QStringLiteral("fuMuted"));
  row->addWidget(hint_, 1);
  pinBtn_ = new QPushButton(QStringLiteral("পিন"), this);
  pinBtn_->setFocusPolicy(Qt::NoFocus);
  clearBtn_ = new QPushButton(QStringLiteral("সব মুছুন"), this);
  clearBtn_->setObjectName(QStringLiteral("fuDanger"));
  clearBtn_->setFocusPolicy(Qt::NoFocus);
  clearBtn_->setToolTip(QStringLiteral("পিন করা ছাড়া সব মুছে ফেলুন"));
  row->addWidget(pinBtn_);
  row->addWidget(clearBtn_);
  body()->addLayout(row);

  QLabel *privacy = new QLabel(QStringLiteral("শুধু এই কম্পিউটারে থাকে · পাসওয়ার্ড ম্যানেজারের লেখা রাখা হয় না"), this);
  privacy->setObjectName(QStringLiteral("fuMuted"));
  body()->addWidget(privacy);

  connect(search_, &QLineEdit::textChanged, this, [this]() { rebuild(); });
  connect(list_, &QListWidget::itemActivated, this, [this]() { pasteCurrent(0); });
  connect(list_, &QListWidget::customContextMenuRequested, this,
          [this](const QPoint &p) { showMenu(list_->viewport()->mapToGlobal(p)); });
  connect(list_, &QListWidget::currentRowChanged, this, [this]() {
    const int idx = currentIndex();
    const auto &items = ClipboardHistory::instance().items();
    pinBtn_->setText(idx >= 0 && idx < items.size() && items[idx].pinned ? QStringLiteral("আনপিন")
                                                                         : QStringLiteral("পিন"));
    pinBtn_->setEnabled(idx >= 0);
  });
  connect(pinBtn_, &QPushButton::clicked, this, [this]() {
    const int idx = currentIndex();
    if (idx >= 0) ClipboardHistory::instance().togglePin(idx);
  });
  connect(clearBtn_, &QPushButton::clicked, this, []() { ClipboardHistory::instance().clearUnpinned(); });
  connect(&ClipboardHistory::instance(), &ClipboardHistory::changed, this, [this]() {
    if (isVisible()) rebuild();
  });
  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, [this]() { rebuild(); });
  rebuild();
}

void ClipboardPanel::aboutToPopup() {
  search_->clear();
  rebuild();
  search_->setFocus();
}

void ClipboardPanel::rebuild() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  const QString needle = search_->text().trimmed();
  const auto &items = ClipboardHistory::instance().items();
  const int keep = currentIndex();
  list_->clear();
  const QPixmap pin = pinPixmap(QColor(p.accent), 14);
  for (int i = 0; i < items.size(); ++i) {
    const ClipItem &it = items[i];
    if (!needle.isEmpty() && !it.text.contains(needle, Qt::CaseInsensitive)) continue;
    auto *row = new QListWidgetItem(oneLine(it.text), list_);
    row->setData(Qt::UserRole, i);
    row->setToolTip(it.text.left(600));
    if (it.pinned) row->setIcon(QIcon(pin));
  }
  const bool has = list_->count() > 0;
  list_->setVisible(has);
  empty_->setVisible(!has);
  if (!has && !needle.isEmpty()) empty_->setText(QStringLiteral("“%1” পাওয়া যায়নি").arg(needle));
  else if (!has) empty_->setText(QStringLiteral("এখনও কিছু কপি করা হয়নি।\nযেকোনো অ্যাপে Ctrl+C চাপুন — লেখা এখানে জমা হবে।"));
  int row = 0;
  for (int r = 0; r < list_->count(); ++r) {
    if (list_->item(r)->data(Qt::UserRole).toInt() == keep) row = r;
  }
  if (has) list_->setCurrentRow(row);
  pinBtn_->setEnabled(has);
  clearBtn_->setEnabled(!items.isEmpty());
}

int ClipboardPanel::currentIndex() const {
  QListWidgetItem *it = list_ ? list_->currentItem() : nullptr;
  return it ? it->data(Qt::UserRole).toInt() : -1;
}

void ClipboardPanel::pasteCurrent(int mode) {
  const int idx = currentIndex();
  const auto &items = ClipboardHistory::instance().items();
  if (idx < 0 || idx >= items.size()) return;
  QString text = items[idx].text;
  if (mode == 1) text = TextTools::bijoyUnicodeAuto(text, nullptr);
  else if (mode == 2) text = TextTools::banglishToBangla(text);
  ClipboardHistory::instance().suppress(1500);
  finishWith(text, true);
}

void ClipboardPanel::showMenu(const QPoint &globalPos) {
  const int idx = currentIndex();
  const auto &items = ClipboardHistory::instance().items();
  if (idx < 0 || idx >= items.size()) return;
  QMenu menu(this);
  menu.setStyleSheet(ThemeManager::instance().popupMenuStyle());
  menu.addAction(QStringLiteral("পেস্ট করুন (সাধারণ লেখা)"), this, [this]() { pasteCurrent(0); });
  menu.addAction(QStringLiteral("বিজয় ↔ ইউনিকোড করে পেস্ট"), this, [this]() { pasteCurrent(1); });
  menu.addAction(QStringLiteral("বাংলিশ → বাংলা করে পেস্ট"), this, [this]() { pasteCurrent(2); });
  menu.addSeparator();
  menu.addAction(items[idx].pinned ? QStringLiteral("আনপিন") : QStringLiteral("পিন করুন"), this,
                 [idx]() { ClipboardHistory::instance().togglePin(idx); });
  menu.addAction(QStringLiteral("মুছুন"), this, [idx]() { ClipboardHistory::instance().remove(idx); });
  menu.exec(globalPos);
}

bool ClipboardPanel::eventFilter(QObject *o, QEvent *e) {
  if (e->type() == QEvent::KeyPress) {
    auto *k = static_cast<QKeyEvent *>(e);
    const int key = k->key();
    if (key == Qt::Key_Down || key == Qt::Key_Up || key == Qt::Key_PageDown || key == Qt::Key_PageUp) {
      if (o == search_) {
        QApplication::sendEvent(list_, e);
        return true;
      }
    } else if (key == Qt::Key_Return || key == Qt::Key_Enter) {
      pasteCurrent(0);
      return true;
    } else if (key == Qt::Key_P && (k->modifiers() & Qt::ControlModifier)) {
      const int idx = currentIndex();
      if (idx >= 0) ClipboardHistory::instance().togglePin(idx);
      return true;
    } else if (key == Qt::Key_Delete && (o == list_ || search_->text().isEmpty())) {
      const int idx = currentIndex();
      if (idx >= 0) ClipboardHistory::instance().remove(idx);
      return true;
    } else if (key == Qt::Key_Escape) {
      hide();
      return true;
    } else if (o == list_ && !k->text().isEmpty() && k->text().at(0).isPrint()) {
      search_->setFocus();
      QApplication::sendEvent(search_, e);
      return true;
    }
  }
  return FloatingPanel::eventFilter(o, e);
}
