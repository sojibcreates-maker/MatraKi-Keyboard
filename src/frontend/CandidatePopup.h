/*
 *  MatraKi Keyboard — suggestion (candidate) window (1.5.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  A small window at the text caret listing the suggestions. It never
 *  takes focus or activation from the app being typed in (Qt::Tool +
 *  WindowDoesNotAcceptFocus, WS_EX_NOACTIVATE, WM_MOUSEACTIVATE answered
 *  MA_NOACTIVATE), so a click on a suggestion commits it into that app.
 *  Built on every platform (the Linux build renders it for screenshots).
 */

#ifndef MATRAKI_CANDIDATE_POPUP_H
#define MATRAKI_CANDIDATE_POPUP_H

#include <QFont>
#include <QRect>
#include <QString>
#include <QStringList>
#include <QVector>
#include <QColor>
#include <QWidget>

class CandidatePopup : public QWidget {
  Q_OBJECT
public:
  explicit CandidatePopup(QWidget *parent = nullptr);

  /* Vertical list (default) or one horizontal row. */
  void setVertical(bool vertical);
  bool isVertical() const { return vertical_; }

  /* Header line (what is being typed) and the suggestions; @selected is
     the highlighted one (-1: none). Sizes the window; does not move it. */
  void setContent(const QString &header, const QStringList &candidates, int selected);
  /* 1.6.0: what each candidate is (after setContent; missing = Plain). */
  enum Mark { Plain = 0, Misspelled, Correction, Google, AI, Sentence };
  void setMarks(const QVector<int> &marks);
  /* Re-read the custom look (Settings › চেহারা) in every window. */
  static void appearanceChanged();
  /* Place the window just under @caret (logical screen coordinates), or
     above it when there is no room below, always fully on that screen. */
  void placeNear(const QRect &caret);
  /* Where it goes when no caret is known: bottom-right of the screen. */
  void placeFallback();

  /* Index of the candidate under @localPos, -1 when none. */
  int indexAt(const QPoint &localPos) const;

  /* At most @maxChars characters (whole grapheme clusters, so a Bangla
     conjunct is never cut in half), "…" appended when shortened. */
  static QString elide(const QString &text, int maxChars = 60);

  static constexpr int kMaxRows = 8;

signals:
  void candidateClicked(int index);

protected:
  void paintEvent(QPaintEvent *e) override;
  void mousePressEvent(QMouseEvent *e) override;
  void mouseReleaseEvent(QMouseEvent *e) override;
  void mouseMoveEvent(QMouseEvent *e) override;
  void leaveEvent(QEvent *e) override;
  void showEvent(QShowEvent *e) override;
  bool nativeEvent(const QByteArray &eventType, void *message, long *result) override;

private:
  void relayout();
  QString rowText(int index) const;

  bool vertical_ = true;
  QString header_;
  QStringList cands_;
  int selected_ = -1;
  int hover_ = -1;
  int first_ = 0;
  QFont font_;
  QFont headerFont_;
  QFont numFont_;
  QList<QRect> itemRects_;  // index - first_ -> rect
  QVector<int> marks_;
  int styleGen_ = -1;
  void ensureStyle();
  QString tagFor(int index) const;
  /* custom look */
  QColor cAccent_, cBg_, cText_;
  int radius_ = 8;
  qreal opacity_ = 1.0;
  QRect headerRect_;
};

#endif  // MATRAKI_CANDIDATE_POPUP_H
