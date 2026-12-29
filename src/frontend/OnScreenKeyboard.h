/*
 *  MatraKi Keyboard — on-screen keyboard (1.6.0)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  A floating, resizable, always-on-top window that never takes the focus
 *  (WS_EX_NOACTIVATE, MA_NOACTIVATE), so a click types into the app the
 *  user is in. It draws the current layout: phonetic shows the English key
 *  with a Bangla hint, fixed layouts show their Bangla letters (Shift and
 *  AltGr states). Physical key presses light up. Keys go through the
 *  MatraKi engine (suggestions keep working); AltGr letters of a fixed
 *  layout are typed as Unicode.
 */

#ifndef MATRAKI_ON_SCREEN_KEYBOARD_H
#define MATRAKI_ON_SCREEN_KEYBOARD_H

#include <QJsonObject>
#include <QSet>
#include <QWidget>

class QLabel;
class QPushButton;
class QSizeGrip;

class KeyboardView : public QWidget {
  Q_OBJECT
public:
  explicit KeyboardView(QWidget *parent = nullptr);

  /* @root: the layout JSON (empty or phonetic: English keys + hints). */
  void setLayout(const QJsonObject &root);
  void setInteractive(bool on) { interactive_ = on; }
  void setShift(bool on);
  void setAltGr(bool on);
  bool shift() const { return shift_ || caps_; }
  bool altGr() const { return altGr_; }
  bool isPhonetic() const { return phonetic_; }
  /* Physical key light-up (Win32 VK). */
  void setPressed(unsigned int vk, bool down);

  /* Bangla hint of a key in Avro phonetic ("k" -> "ক"). */
  static QString phoneticHint(char c);

  QSize sizeHint() const override { return QSize(720, 250); }
  QSize minimumSizeHint() const override { return QSize(420, 150); }

signals:
  /* A key was clicked: @vk (Win32), with Shift; @text is set when the key
     must be typed as Unicode (AltGr letter of a fixed layout). */
  void keyClicked(unsigned int vk, bool shift, const QString &text);

protected:
  void paintEvent(QPaintEvent *e) override;
  void mousePressEvent(QMouseEvent *e) override;
  void mouseReleaseEvent(QMouseEvent *e) override;
  void resizeEvent(QResizeEvent *e) override;
  void leaveEvent(QEvent *e) override;
  void mouseMoveEvent(QMouseEvent *e) override;

private:
  struct Key {
    unsigned int vk = 0;
    char normal = 0;
    char shifted = 0;
    QString label;   // special keys
    qreal units = 1.0;
    QRectF rect;
    int kind = 0;    // 0 char, 1 action, 2 shift, 3 altgr, 4 caps
  };
  void build();
  void relayout();
  int keyAt(const QPoint &p) const;
  QString mainLabel(const Key &k) const;
  QString subLabel(const Key &k) const;

  QList<Key> keys_;
  QJsonObject layout_;
  bool phonetic_ = true;
  bool shift_ = false;
  bool caps_ = false;
  bool altGr_ = false;
  bool interactive_ = true;
  int down_ = -1;
  int hover_ = -1;
  QSet<unsigned int> physical_;
};

class OnScreenKeyboard : public QWidget {
  Q_OBJECT
public:
  explicit OnScreenKeyboard(QWidget *parent = nullptr);

  KeyboardView *view() const { return view_; }
  void setLayoutInfo(const QString &name, const QJsonObject &root);
  void setBanglaMode(bool bangla);
  /* Show at the remembered place (bottom centre the first time). */
  void popup();

signals:
  void keyClicked(unsigned int vk, bool shift, const QString &text);
  void languageClicked();
  void visibilityChanged(bool visible);

public slots:
  void applyTheme();
  void physicalKey(unsigned int vk, bool down);

protected:
  void showEvent(QShowEvent *e) override;
  void hideEvent(QHideEvent *e) override;
  void moveEvent(QMoveEvent *e) override;
  void resizeEvent(QResizeEvent *e) override;
  void mousePressEvent(QMouseEvent *e) override;
  void mouseMoveEvent(QMouseEvent *e) override;
  void mouseReleaseEvent(QMouseEvent *e) override;
  void paintEvent(QPaintEvent *e) override;
  bool nativeEvent(const QByteArray &eventType, void *message, long *result) override;

private:
  void saveGeometryLater();
  KeyboardView *view_ = nullptr;
  QLabel *title_ = nullptr;
  QPushButton *lang_ = nullptr;
  QPushButton *close_ = nullptr;
  QSizeGrip *grip_ = nullptr;
  QPoint dragOffset_;
  bool dragging_ = false;
  bool restored_ = false;
};

#endif  // MATRAKI_ON_SCREEN_KEYBOARD_H
