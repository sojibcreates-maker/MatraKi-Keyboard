/*
 *  MatraKi Keyboard — shared look of the 1.4.0 tools
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#include "FeatureUi.h"

#include <QApplication>
#include <QCursor>
#include <QEvent>
#include <QGuiApplication>
#include <QHBoxLayout>
#include <QKeyEvent>
#include <QLabel>
#include <QPushButton>
#include <QScreen>
#include <QTimer>
#include <QVBoxLayout>

#include "FeatureSettings.h"
#include "MatraKiIcons.h"
#include "MatraKiLogo.h"
#include "MatraKiWindowChrome.h"
#include "ThemeManager.h"
#include "VoiceSettings.h"
#include "WinIntegration.h"

namespace FeatureUi {

QString styleSheet() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  QString s = QStringLiteral(R"(
QFrame#fuRoot { background-color: @surface; border: 1px solid @border; border-radius: 12px; }
QWidget { color: @text; font-size: 13px; }
QLabel { background: transparent; }
QLabel#fuTitle { font-size: 15px; color: @text; }
QLabel#fuSub, QLabel#fuMuted { color: @muted; font-size: 12px; }
QLabel#fuKbd { background-color: @surfaceAlt; border: 1px solid @border; border-radius: 5px;
               padding: 1px 6px; color: @text; font-size: 12px; }
QLabel#fuSection { color: @accent; font-size: 12px; padding-top: 4px; }
QLineEdit { background-color: @surfaceAlt; border: 1px solid @border; border-radius: 8px;
            padding: 6px 10px; color: @text; selection-background-color: @accentSoft; selection-color: @text; }
QLineEdit:focus { border: 1px solid @accent; background-color: @surface; }
QLineEdit#fuHotkey { min-width: 128px; max-width: 150px; padding: 4px 8px; }
QLineEdit#fuHotkey[conflict="true"] { border: 1px solid @danger; }
QListWidget, QTableWidget, QPlainTextEdit {
    background-color: @surface; border: 1px solid @borderSoft; border-radius: 8px; outline: 0;
    color: @text; padding: 2px; }
QListWidget::item { border-radius: 6px; padding: 6px 8px; margin: 1px 2px; }
QListWidget::item:hover { background-color: @surfaceAlt; }
QListWidget::item:selected { background-color: @accentSoft; color: @text; }
QTableWidget { gridline-color: @borderSoft; }
QTableWidget::item { padding: 4px 6px; }
QTableWidget::item:selected { background-color: @accentSoft; color: @text; }
QHeaderView::section { background-color: @surfaceAlt; color: @muted; border: none;
    border-bottom: 1px solid @borderSoft; padding: 5px 8px; font-size: 12px; }
QPushButton { background-color: @surface; border: 1px solid @border; border-radius: 7px;
              padding: 5px 12px; color: @text; }
QPushButton:hover { background-color: @surfaceAlt; }
QPushButton:pressed { background-color: @borderSoft; }
QPushButton:disabled { color: @muted; }
QPushButton#fuPrimary { background-color: @brand; border: 1px solid @brand; color: @onBrand; }
QPushButton#fuPrimary:hover { background-color: @brandHover; }
QPushButton#fuGhost { background: transparent; border: none; color: @accent; }
QPushButton#fuGhost:hover { background-color: @accentSoft; }
QPushButton#fuDanger { background: transparent; border: 1px solid @border; color: @danger; }
QPushButton#fuDanger:hover { background-color: @dangerSoft; }
QPushButton#fuIcon { background: transparent; border: none; padding: 4px; border-radius: 6px; }
QPushButton#fuIcon:hover { background-color: @surfaceAlt; }
QPushButton#fuChip { background-color: transparent; border: 1px solid @border; border-radius: 12px;
                     padding: 3px 12px; min-height: 18px; color: @muted; }
QPushButton#fuChip:hover { background-color: @surfaceAlt; color: @text; }
QPushButton#fuChip:checked { background-color: @accentSoft; border: 1px solid @accent; color: @accent; }
QPushButton#fuCell, QPushButton#fuCellText { background: transparent; border: 1px solid transparent;
                     border-radius: 7px; padding: 0; color: @text; font-size: 21px; }
QPushButton#fuCellText { font-size: 11px; color: @muted; }
QPushButton#fuCell:hover, QPushButton#fuCellText:hover { background-color: @surfaceAlt; border: 1px solid @border; }
QPushButton#fuCell:focus, QPushButton#fuCellText:focus { border: 1px solid @accent; }
QCheckBox { spacing: 8px; }
QComboBox { background-color: @surfaceAlt; border: 1px solid @border; border-radius: 8px;
            padding: 5px 28px 5px 10px; color: @text; min-height: 18px; }
QComboBox:hover { border-color: @accent; }
QComboBox:disabled { color: @muted; }
QComboBox::drop-down { subcontrol-origin: padding; subcontrol-position: center right; width: 24px; border: none; background: transparent; }
QComboBox::down-arrow { image: url(:/images/chevron-down-@mode.png); width: 12px; height: 12px; }
QComboBox QAbstractItemView { background-color: @surface; color: @text; border: 1px solid @border;
            selection-background-color: @accentSoft; selection-color: @text; outline: 0; padding: 4px; }
QComboBox QAbstractItemView::item { min-height: 26px; padding: 2px 8px; color: @text; }
QSpinBox, QDoubleSpinBox { background-color: @surfaceAlt; border: 1px solid @border; border-radius: 8px;
            padding: 4px 22px 4px 8px; color: @text; selection-background-color: @accentSoft; selection-color: @text; min-height: 18px; }
QSpinBox:hover, QDoubleSpinBox:hover { border-color: @accent; }
QSpinBox::up-button, QDoubleSpinBox::up-button { subcontrol-origin: border; subcontrol-position: top right; width: 20px;
            border: none; border-left: 1px solid @borderSoft; border-top-right-radius: 8px; background: transparent; }
QSpinBox::down-button, QDoubleSpinBox::down-button { subcontrol-origin: border; subcontrol-position: bottom right; width: 20px;
            border: none; border-left: 1px solid @borderSoft; border-bottom-right-radius: 8px; background: transparent; }
QSpinBox::up-button:hover, QSpinBox::down-button:hover, QDoubleSpinBox::up-button:hover, QDoubleSpinBox::down-button:hover { background-color: @accentSoft; }
QSpinBox::up-arrow, QDoubleSpinBox::up-arrow { image: url(:/images/chevron-up-@mode.png); width: 9px; height: 9px; }
QSpinBox::down-arrow, QDoubleSpinBox::down-arrow { image: url(:/images/chevron-down-@mode.png); width: 9px; height: 9px; }
QSlider::groove:horizontal { height: 4px; background: @border; border-radius: 2px; }
QSlider::sub-page:horizontal { background: @accent; border-radius: 2px; }
QSlider::handle:horizontal { background: @surface; border: 2px solid @accent; width: 12px; height: 12px; margin: -6px 0; border-radius: 8px; }
QScrollArea { background: transparent; border: none; }
QScrollArea > QWidget > QWidget { background: transparent; }
QScrollBar:vertical { background: transparent; width: 10px; margin: 2px; }
QScrollBar::handle:vertical { background-color: @border; border-radius: 4px; min-height: 24px; }
QScrollBar::add-line:vertical, QScrollBar::sub-line:vertical { height: 0; }
QScrollBar::add-page:vertical, QScrollBar::sub-page:vertical { background: transparent; }
QToolTip { background-color: @surface; color: @text; border: 1px solid @border; padding: 4px 6px; }
)");
  const QList<QPair<QString, QString>> tokens = {
      {QStringLiteral("@surfaceAlt"), p.surfaceAlt}, {QStringLiteral("@surface"), p.surface},
      {QStringLiteral("@borderSoft"), p.borderSoft}, {QStringLiteral("@border"), p.border},
      {QStringLiteral("@text"), p.text},             {QStringLiteral("@muted"), p.textMuted},
      {QStringLiteral("@accentSoft"), p.accentSoft}, {QStringLiteral("@accent"), p.accent},
      {QStringLiteral("@brandHover"), p.brandHover}, {QStringLiteral("@brand"), p.brand},
      {QStringLiteral("@onBrand"), p.onBrand},       {QStringLiteral("@dangerSoft"), p.dangerSoft},
      {QStringLiteral("@danger"), p.danger},
      {QStringLiteral("@mode"), p.dark ? QStringLiteral("dark") : QStringLiteral("light")},
  };
  for (const auto &t : tokens) s.replace(t.first, t.second);
  return s;
}

QString banglaDigits(const QString &s) {
  QString out = s;
  for (QChar &c : out) {
    if (c >= QLatin1Char('0') && c <= QLatin1Char('9')) c = QChar(0x09E6 + (c.unicode() - '0'));
  }
  return out;
}

QPoint anchorFor(const QSize &size) {
  QRect caret;
  QScreen *scr = nullptr;
  QPoint pos;
  if (WinIntegration::caretRect(&caret) && caret.isValid()) {
    scr = QGuiApplication::screenAt(caret.center());
    pos = QPoint(caret.left() - 12, caret.bottom() + 8);
  }
  if (!scr) scr = QGuiApplication::screenAt(QCursor::pos());
  if (!scr) scr = QGuiApplication::primaryScreen();
  const QRect avail = scr ? scr->availableGeometry() : QRect(0, 0, 1280, 720);
  if (pos.isNull()) {
    pos = QPoint(avail.center().x() - size.width() / 2, avail.bottom() - size.height() - 90);
  }
  if (pos.y() + size.height() > avail.bottom() - 6) {
    /* No room below the caret: open above it. */
    pos.setY(caret.isValid() ? caret.top() - size.height() - 8 : avail.bottom() - size.height() - 6);
  }
  pos.setX(qBound(avail.left() + 6, pos.x(), qMax(avail.left() + 6, avail.right() - size.width() - 6)));
  pos.setY(qBound(avail.top() + 6, pos.y(), qMax(avail.top() + 6, avail.bottom() - size.height() - 6)));
  return pos;
}

}  // namespace FeatureUi

/* ------------------------------------------------------------------ */
/*  FloatingPanel                                                      */
/* ------------------------------------------------------------------ */

FloatingPanel::FloatingPanel(const QString &title, QWidget *parent)
    : QWidget(parent, Qt::Tool | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint) {
  setAttribute(Qt::WA_TranslucentBackground);
  auto *outer = new QVBoxLayout(this);
  outer->setContentsMargins(1, 1, 1, 1);
  card_ = new QFrame(this);
  card_->setObjectName(QStringLiteral("fuRoot"));
  outer->addWidget(card_);

  auto *v = new QVBoxLayout(card_);
  v->setContentsMargins(12, 10, 12, 12);
  v->setSpacing(8);
  auto *header = new QHBoxLayout();
  header->setSpacing(6);
  title_ = new QLabel(title, card_);
  title_->setObjectName(QStringLiteral("fuTitle"));
  header->addWidget(title_, 1);
  headerExtras_ = new QHBoxLayout();
  headerExtras_->setSpacing(4);
  header->addLayout(headerExtras_);
  close_ = new QPushButton(card_);
  close_->setObjectName(QStringLiteral("fuIcon"));
  close_->setToolTip(QStringLiteral("বন্ধ করুন (Esc)"));
  close_->setFocusPolicy(Qt::NoFocus);
  connect(close_, &QPushButton::clicked, this, &QWidget::hide);
  header->addWidget(close_);
  v->addLayout(header);
  body_ = new QVBoxLayout();
  body_->setSpacing(8);
  v->addLayout(body_, 1);

  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, &FloatingPanel::applyTheme);
  applyTheme();
}

void FloatingPanel::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  setStyleSheet(FeatureUi::styleSheet());
  close_->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, p.icon, 14)));
  close_->setIconSize(QSize(14, 14));
}

void FloatingPanel::popup() {
  /* Remember the app the user is typing in before we take focus. */
  quintptr fg = WinIntegration::foregroundWindow();
  if (!fg || WinIntegration::isOwnWindow(fg)) fg = WinIntegration::lastExternalWindow();
  target_ = fg;
  aboutToPopup();
  adjustSize();
  move(FeatureUi::anchorFor(size()));
  show();
  raise();
  activateWindow();
  /* Called from a global hotkey while another app is in front: make sure
     Windows really hands the keyboard to the panel. */
  WinIntegration::activateWindow(static_cast<quintptr>(winId()));
}

void FloatingPanel::finishWith(const QString &text, bool viaPaste) {
  const quintptr target = target_;
  hide();
  if (text.isEmpty()) return;
  if (target) WinIntegration::activateWindow(target);
  /* Let the target app take focus back before the keys arrive. */
  QTimer::singleShot(90, qApp, [text, viaPaste]() {
    if (viaPaste || text.size() > 400 || !WinIntegration::typeUnicodeText(text)) {
      WinIntegration::pasteTextPreservingClipboard(text);
    }
  });
}

bool FloatingPanel::event(QEvent *e) {
  if (e->type() == QEvent::WindowDeactivate && isVisible()) {
    /* Clicked elsewhere: behave like a popup. */
    QTimer::singleShot(0, this, [this]() {
      /* A context menu of the panel itself is not "elsewhere". */
      if (!isActiveWindow() && !QApplication::activePopupWidget()) hide();
    });
  }
  return QWidget::event(e);
}

void FloatingPanel::keyPressEvent(QKeyEvent *e) {
  if (e->key() == Qt::Key_Escape) {
    hide();
    return;
  }
  QWidget::keyPressEvent(e);
}

void FloatingPanel::hideEvent(QHideEvent *e) {
  QWidget::hideEvent(e);
  emit closed();
}

/* ------------------------------------------------------------------ */
/*  Toast                                                              */
/* ------------------------------------------------------------------ */

Toast::Toast()
    : QWidget(nullptr, Qt::ToolTip | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint | Qt::WindowDoesNotAcceptFocus) {
  setAttribute(Qt::WA_ShowWithoutActivating);
  setAttribute(Qt::WA_TranslucentBackground);
  auto *l = new QHBoxLayout(this);
  l->setContentsMargins(6, 6, 6, 10);
  label_ = new QLabel(this);
  label_->setObjectName(QStringLiteral("fuToast"));
  l->addWidget(label_);
  timer_ = new QTimer(this);
  timer_->setSingleShot(true);
  connect(timer_, &QTimer::timeout, this, &QWidget::hide);
}

void Toast::show(const QString &text, bool error, int ms) {
  static QPointer<Toast> inst;
  if (!inst) inst = new Toast();
  inst->showText(text, error, ms);
}

void Toast::showText(const QString &text, bool error, int ms) {
  const MatraKiPalette p = ThemeManager::instance().palette();
  label_->setStyleSheet(QStringLiteral(
      "QLabel#fuToast { background-color:%1; color:%2; border:1px solid %3; border-radius:16px;"
      " padding:7px 14px; font-size:13px; }")
                            .arg(p.surface, error ? p.danger : p.text, error ? p.danger : p.border));
  label_->setText(text);
  adjustSize();
  move(FeatureUi::anchorFor(size()));
  QWidget::show();
  WinIntegration::makeNonActivating(this);
  raise();
  timer_->start(ms);
}

/* ------------------------------------------------------------------ */
/*  HotkeyEdit                                                         */
/* ------------------------------------------------------------------ */

HotkeyEdit::HotkeyEdit(QWidget *parent) : QLineEdit(parent) {
  setObjectName(QStringLiteral("fuHotkey"));
  setReadOnly(true);
  setAlignment(Qt::AlignCenter);
  setPlaceholderText(QStringLiteral("বন্ধ"));
  setToolTip(QStringLiteral("ক্লিক করে নতুন শর্টকাট চাপুন · Backspace = বন্ধ"));
  setContextMenuPolicy(Qt::NoContextMenu);
}

void HotkeyEdit::setHotkey(const QString &hk) {
  hotkey_ = FeatureSettings::normalizeHotkey(hk);
  setText(hotkey_);
}

void HotkeyEdit::focusInEvent(QFocusEvent *e) {
  QLineEdit::focusInEvent(e);
  setPlaceholderText(QStringLiteral("কী চাপুন…"));
  if (hotkey_.isEmpty()) setText(QString());
}

void HotkeyEdit::focusOutEvent(QFocusEvent *e) {
  QLineEdit::focusOutEvent(e);
  setPlaceholderText(QStringLiteral("বন্ধ"));
  setText(hotkey_);
}

void HotkeyEdit::keyPressEvent(QKeyEvent *e) {
  const int key = e->key();
  if (key == Qt::Key_Tab || key == Qt::Key_Backtab) {
    QLineEdit::keyPressEvent(e);
    return;
  }
  if ((key == Qt::Key_Backspace || key == Qt::Key_Delete) && !(e->modifiers() & (Qt::ControlModifier | Qt::AltModifier))) {
    hotkey_.clear();
    setText(QString());
    emit hotkeyChanged(hotkey_);
    return;
  }
  if (key == Qt::Key_Escape) {
    clearFocus();
    return;
  }
  QString name;
  if (key == Qt::Key_Space) name = QStringLiteral("Space");
  else if (key >= Qt::Key_F1 && key <= Qt::Key_F24) name = QStringLiteral("F%1").arg(key - Qt::Key_F1 + 1);
  else if ((key >= Qt::Key_A && key <= Qt::Key_Z) || (key >= Qt::Key_0 && key <= Qt::Key_9)) name = QString(QChar(key));
  if (name.isEmpty()) return;  // modifiers alone, or a key RegisterHotKey cannot take here
  QStringList parts;
  const Qt::KeyboardModifiers m = e->modifiers();
  if (m & Qt::ControlModifier) parts << QStringLiteral("Ctrl");
  if (m & Qt::AltModifier) parts << QStringLiteral("Alt");
  if (m & Qt::ShiftModifier) parts << QStringLiteral("Shift");
  if (m & Qt::MetaModifier) parts << QStringLiteral("Win");
  parts << name;
  hotkey_ = FeatureSettings::normalizeHotkey(parts.join(QLatin1Char('+')));
  setText(hotkey_);
  emit hotkeyChanged(hotkey_);
}

/* ------------------------------------------------------------------ */
/*  FeatureDialog                                                      */
/* ------------------------------------------------------------------ */

FeatureDialog::FeatureDialog(const QString &title, const QString &subtitle, QWidget *parent) : QDialog(parent) {
  setAttribute(Qt::WA_TranslucentBackground, true);
  makeOnyxDialog(this);
  setWindowTitle(title);
  auto *outer = new QVBoxLayout(this);
  outer->setContentsMargins(0, 0, 0, 0);
  card_ = new QFrame(this);
  card_->setObjectName(QStringLiteral("fuRoot"));
  outer->addWidget(card_);

  auto *v = new QVBoxLayout(card_);
  v->setContentsMargins(20, 16, 20, 16);
  v->setSpacing(12);
  auto *header = new QHBoxLayout();
  header->setSpacing(12);
  logo_ = new QLabel(card_);
  logo_->setFixedSize(34, 34);
  header->addWidget(logo_, 0, Qt::AlignTop);
  auto *titles = new QVBoxLayout();
  titles->setSpacing(1);
  QLabel *t = new QLabel(title, card_);
  t->setObjectName(QStringLiteral("fuTitle"));
  titles->addWidget(t);
  if (!subtitle.isEmpty()) {
    QLabel *s = new QLabel(subtitle, card_);
    s->setObjectName(QStringLiteral("fuSub"));
    s->setWordWrap(true);
    titles->addWidget(s);
  }
  header->addLayout(titles, 1);
  close_ = new QPushButton(card_);
  close_->setObjectName(QStringLiteral("fuIcon"));
  close_->setToolTip(QStringLiteral("বন্ধ করুন"));
  connect(close_, &QPushButton::clicked, this, &QDialog::reject);
  header->addWidget(close_, 0, Qt::AlignTop);
  v->addLayout(header);

  body_ = new QVBoxLayout();
  body_->setSpacing(10);
  v->addLayout(body_, 1);
  footer_ = new QHBoxLayout();
  footer_->setSpacing(8);
  v->addLayout(footer_);

  connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this, &FeatureDialog::applyTheme);
  applyTheme();
}

void FeatureDialog::applyTheme() {
  const MatraKiPalette p = ThemeManager::instance().palette();
  setStyleSheet(FeatureUi::styleSheet());
  logo_->setPixmap(MatraKiLogo::render(34, p.brand, p.danger));
  close_->setIcon(QIcon(MatraKiIcons::pixmap(MatraKiIcons::Close, p.icon, 16)));
  close_->setIconSize(QSize(16, 16));
}
