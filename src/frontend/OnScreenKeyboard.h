/*
 *  MatraKi Keyboard — on-screen keyboard (1.6.0, redesigned in 1.6.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  A floating, resizable, always-on-top window that never takes the focus
 *  (WS_EX_NOACTIVATE, MA_NOACTIVATE), so a click types into the app the
 *  user is in. 1.6.1: real Bangla letters on every key (big glyph, Shift
 *  letter small at the top right) for Phonetic, Probhat, National, Munir
 *  Optima, Borno, Avro Easy, Bijoy, Unijoy, InScript and English; a layout
 *  picker (follows the active input layout, picking one switches typing
 *  too); 17 themes in four groups and four key shapes, picked with live
 *  previews from the palette button. Keys go through the MatraKi engine
 *  (suggestions keep working); AltGr letters are typed as Unicode. The
 *  key layer is cached per size / theme / state, so a key press repaints
 *  only that key.
 */

#ifndef MATRAKI_ON_SCREEN_KEYBOARD_H
#define MATRAKI_ON_SCREEN_KEYBOARD_H

#include <QJsonObject>
#include <QPixmap>
#include <QSet>
#include <QWidget>

#include "OskLayouts.h"
#include "OskPaint.h"
#include "OskTheme.h"

class QTimer;

class KeyboardView : public QWidget {
  Q_OBJECT
public:
  explicit KeyboardView(QWidget *parent = nullptr);

  /* What the keys show; @root is the layout JSON of a fixed layout. */
  void setLayoutInfo(const OskLayouts::Info &info, const QJsonObject &root);
  /* 1.6.0 API: empty / phonetic root = Avro Phonetic, else fixed. */
  void setLayout(const QJsonObject &root);
  /* English mode shows the English keys whatever the layout. */
  void setBangla(bool on);
  void setTheme(const OskTheme::Theme &t, OskTheme::Shape s);
  void setInteractive(bool on) { interactive_ = on; }
  void setShift(bool on);
  void setAltGr(bool on);
  void setCaps(bool on);
  bool shift() const { return shift_ || caps_ || physShift_; }
  bool altGr() const { return (altGr_ || physAltGr_) && kind() == OskLayouts::Kind::Fixed; }
  bool isPhonetic() const { return kind() == OskLayouts::Kind::Phonetic; }
  OskLayouts::Kind kind() const { return bangla_ ? info_.kind : OskLayouts::Kind::English; }
  const OskLayouts::Info &info() const { return info_; }
  /* Physical key light-up (Win32 VK); Shift / AltGr also swap the legends. */
  void setPressed(unsigned int vk, bool down);

  /* Bangla hint of a key in Avro phonetic ("k" -> "ক"). */
  static QString phoneticHint(char c) { return OskLayouts::phoneticBangla(c); }

  /* Width / height the keys look best at (rows a bit wider than tall). */
  static constexpr qreal kAspect = 15.0 / (5 * 0.9);

  QSize sizeHint() const override { return QSize(760, 236); }
  QSize minimumSizeHint() const override { return QSize(400, 120); }

signals:
  /* A key was clicked: @vk (Win32), with Shift; @text is set when the key
     must be typed as Unicode (AltGr letter of a fixed layout). */
  void keyClicked(unsigned int vk, bool shift, const QString &text);
  void languageClicked();

protected:
  void paintEvent(QPaintEvent *e) override;
  void mousePressEvent(QMouseEvent *e) override;
  void mouseReleaseEvent(QMouseEvent *e) override;
  void resizeEvent(QResizeEvent *e) override;
  void leaveEvent(QEvent *e) override;
  void mouseMoveEvent(QMouseEvent *e) override;

private:
  enum Kind { Char, Action, ShiftKey, AltGrKey, CapsKey, Space, Lang, Enter };
  struct Key {
    unsigned int vk = 0;
    char normal = 0;
    char shifted = 0;
    qreal units = 1.0;
    int row = 0;
    QRectF rect;
    Kind kind = Char;
    OskPaint::Icon icon = OskPaint::Icon::Close;
    QString label;
  };
  void build();
  void relayout();
  int keyAt(const QPoint &p) const;
  bool isLit(int i) const;
  void drawKey(QPainter &g, int i, bool lit) const;
  void invalidate();
  void updateKey(int i);
  QString cacheKey() const;

  QList<Key> keys_;
  QJsonObject layout_;
  OskLayouts::Info info_;
  OskTheme::Theme theme_;
  OskTheme::Shape shape_ = OskTheme::Shape::Rounded;
  bool bangla_ = true;
  bool shift_ = false;
  bool caps_ = false;
  bool altGr_ = false;
  bool physShift_ = false;
  bool physAltGr_ = false;
  bool interactive_ = true;
  int down_ = -1;
  int hover_ = -1;
  qreal rowH_ = 40;
  QSet<unsigned int> physical_;
  QPixmap cache_;
  QString cacheKey_;
};

/* Theme tiles with live mini previews + key shape chips, or the layout
   chips. Used inside the OSK (palette / layout button) and in Settings ›
   Appearance. */
class OskPicker : public QWidget {
  Q_OBJECT
public:
  enum class Mode { Themes, Layouts };
  explicit OskPicker(Mode mode, QWidget *parent = nullptr);
  void setMode(Mode m);
  Mode mode() const { return mode_; }
  void setCurrent(const QString &themeId, const QString &shapeId, const QString &layoutId);
  /* Theme the picker's own chips are drawn in, and its label colour. */
  void setChrome(const OskTheme::Theme &t, const QColor &label, bool showDone);
  void setDarkApp(bool dark) { darkApp_ = dark; update(); }
  QSize sizeHint() const override { return QSize(760, 236); }

signals:
  void themePicked(const QString &id);
  void shapePicked(const QString &id);  // "" = the theme's own shape
  void layoutPicked(const QString &id);
  void done();

protected:
  void paintEvent(QPaintEvent *e) override;
  void mousePressEvent(QMouseEvent *e) override;
  void mouseMoveEvent(QMouseEvent *e) override;
  void leaveEvent(QEvent *e) override;

private:
  struct Hit {
    QRectF rect;
    int type;  // 0 theme, 1 shape, 2 layout, 3 done
    QString id;
  };
  void relayout();
  void drawTile(QPainter &g, const Hit &h, bool hov) const;
  QList<Hit> hits_;
  Mode mode_;
  QString theme_ = QStringLiteral("auto");
  QString shape_;
  QString layout_;
  OskTheme::Theme chrome_;
  QColor label_;
  bool showDone_ = true;
  bool darkApp_ = false;
  int hover_ = -1;
  QSize laidFor_;
};

class OnScreenKeyboard : public QWidget {
  Q_OBJECT
public:
  explicit OnScreenKeyboard(QWidget *parent = nullptr);

  KeyboardView *view() const { return view_; }
  OskPicker *picker() const { return picker_; }
  void setLayoutInfo(const QString &name, const QJsonObject &root);
  /* @path: the active layout's file (picks the matching OSK layout). */
  void setActiveLayout(const QString &path, const QString &name, const QJsonObject &root);
  void setBanglaMode(bool bangla);
  /* Show at the remembered place (bottom centre the first time). */
  void popup();
  /* Theme / shape by id (saved); "" keeps the saved one. */
  void setThemeId(const QString &id);
  void setShapeId(const QString &id);
  void showPicker(OskPicker::Mode m);
  void hidePicker();
  /* Display name of the bundled layout @id ("Probhat" -> "Probhat",
     "phonetic" -> "Avro Phonetic"); empty for English / unknown. */
  static QString layoutNameFor(const QString &id);

signals:
  void keyClicked(unsigned int vk, bool shift, const QString &text);
  void languageClicked();
  void visibilityChanged(bool visible);
  /* The user picked a layout in the OSK: "english", "phonetic" or a
     layout file base name ("Probhat"). */
  void layoutRequested(const QString &id);
  void themeChanged();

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
  void leaveEvent(QEvent *e) override;
  void paintEvent(QPaintEvent *e) override;
  bool nativeEvent(const QByteArray &eventType, void *message, long *result) override;

private:
  void saveGeometryLater();
  void layoutChildren();
  qreal headerH() const;
  int idealHeight(int w) const;
  const OskTheme::Theme &theme() const;
  KeyboardView *view_ = nullptr;
  OskPicker *picker_ = nullptr;
  QString themeId_;
  QString shapeId_;
  QString layoutName_;
  bool bangla_ = true;
  QRectF chipRect_, paletteRect_, closeRect_, gripRect_;
  int headHover_ = 0;  // 1 chip, 2 palette, 3 close
  QPoint dragOffset_;
  bool dragging_ = false;
  bool resizing_ = false;
  QPoint resizeStart_;
  QSize resizeFrom_;
  bool restored_ = false;
  QPixmap bgCache_;
  QString bgKey_;
  QTimer *saveTimer_ = nullptr;
};

#endif  // MATRAKI_ON_SCREEN_KEYBOARD_H
