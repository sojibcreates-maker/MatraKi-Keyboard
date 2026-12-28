/*
 *  MatraKi Keyboard — Direct voice typing (type where the cursor is)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Press the toolbar mic or the global shortcut: listening starts at once,
 *  a small pill appears by the text caret, and each spoken phrase is typed
 *  straight into the focused control of whatever app is in front (Unicode
 *  key events, clipboard untouched). Press again, Esc, the pill's stop
 *  button, or stay silent for the auto-stop time to finish.
 */

#ifndef DIRECTVOICETYPING_H
#define DIRECTVOICETYPING_H

#include <QObject>
#include <QStringList>
#include <QtGlobal>

class VoiceRecognizer;
class VoicePill;
class EscapeKeyWatcher;
class QTimer;
class QSoundEffect;

class DirectVoiceTyping : public QObject {
  Q_OBJECT
public:
  explicit DirectVoiceTyping(QObject *parent = nullptr);
  ~DirectVoiceTyping() override;

  bool isActive() const { return active_; }
  VoicePill *pill() const { return pill_; }

  /* Leading space rule between phrases (punctuation attaches directly). */
  static QString joinForTyping(const QString &previous, const QString &phrase, bool punctuation);

public slots:
  void toggle();
  void start();
  void stop();

signals:
  void activeChanged(bool active);

private slots:
  void onText(const QString &text);
  void onSecondTick();

private:
  void finishSession();
  bool emitText(const QString &text);
  quintptr currentTarget();
  void repositionPill();
  void cue(bool start);
  void showError(const QString &message);

  VoiceRecognizer *rec_ = nullptr;
  VoicePill *pill_ = nullptr;
  EscapeKeyWatcher *esc_ = nullptr;
  QTimer *tick_ = nullptr;
  QTimer *hideTimer_ = nullptr;
  QSoundEffect *startSound_ = nullptr;
  QSoundEffect *stopSound_ = nullptr;

  bool active_ = false;      // capture running
  bool finishing_ = false;   // capture stopped, replies still arriving
  quintptr target_ = 0;      // window we type into
  QStringList typed_;        // phrases typed this session (for "delete that")
  QString lastTyped_;        // last unit, for spacing decisions
  int idleSec_ = 0;
  int autoStopSec_ = 15;
  bool errorShown_ = false;
};

#endif // DIRECTVOICETYPING_H
