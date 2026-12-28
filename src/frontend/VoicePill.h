/*
 *  MatraKi Keyboard — Floating voice typing pill
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  A small always-on-top capsule shown next to the text caret while direct
 *  voice typing listens. It never takes focus: Qt::WindowDoesNotAcceptFocus,
 *  WS_EX_NOACTIVATE and WM_MOUSEACTIVATE -> MA_NOACTIVATE, so clicking it
 *  leaves the keyboard focus in the app the user is typing in.
 *  Painted by hand (no child widgets); it only repaints while listening.
 */

#ifndef VOICEPILL_H
#define VOICEPILL_H

#include <QRect>
#include <QWidget>

class QTimer;

class VoicePill : public QWidget {
  Q_OBJECT
public:
  enum State { Listening, Hearing, Writing, Typed, Finishing, Error };

  explicit VoicePill(QWidget *parent = nullptr);

  void setState(State state, const QString &text = QString());
  State state() const { return state_; }
  void setLevel(int percent);
  void setLanguage(const QString &code);
  void setHint(const QString &hint);  // small right-aligned note, e.g. "১০s"

  /* Place the pill just below (or above) @caret, or bottom-centre of the
     screen that holds @fallbackArea when no caret is known. */
  void placeNear(const QRect &caret, const QRect &fallbackArea);

  QSize sizeHint() const override;

signals:
  void stopClicked();
  void languageClicked();

protected:
  void paintEvent(QPaintEvent *event) override;
  void mousePressEvent(QMouseEvent *event) override;
  void mouseMoveEvent(QMouseEvent *event) override;
  void mouseReleaseEvent(QMouseEvent *event) override;
  void showEvent(QShowEvent *event) override;
  void hideEvent(QHideEvent *event) override;
  bool nativeEvent(const QByteArray &eventType, void *message, long *result) override;

private:
  QRect cardRect() const;
  QRect chipRect() const;
  QRect stopRect() const;
  void updateAnimation();
  void relayout();

  State state_ = Listening;
  QString text_;
  QString hint_;
  QString language_ = QStringLiteral("bn-BD");
  int level_ = 0;
  qreal shownLevel_ = 0.0;
  int phase_ = 0;
  QTimer *anim_ = nullptr;
  bool dragging_ = false;
  bool userMoved_ = false;
  QPoint dragOffset_;
};

#endif // VOICEPILL_H
