/*
 *  MatraKi Keyboard — Windows System-Wide Input Method Engine
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 */

#ifndef WIN_INPUT_ENGINE_H
#define WIN_INPUT_ENGINE_H

#include <QObject>
class QTimer;
#include <QString>
#include <QStringList>
#include <QList>
#include <QPair>
#include <vector>

class WinInputEngine : public QObject {
    Q_OBJECT
public:
    static WinInputEngine &instance();

    bool start(const QString &dataDir, const QString &layoutFile);
    void stop();
    /* Unhook and free the candidate popup while QApplication still exists. */
    void shutdown();

    void setBanglaMode(bool enabled);
    bool isBanglaMode() const { return banglaMode_; }
    void setLayoutFile(const QString &layoutFile);
    /* Forget a half-typed phonetic word (its text stays in the app) so
       voice typing can insert text without the two mixing. */
    void endComposition();
    /* Banglish word -> Bangla with the phonetic engine and its dictionary
       (a separate context, so it never disturbs what the user is typing).
       Empty when unavailable. */
    QString phoneticWord(const QString &ascii);

    /* 1.5.0: the Bangla/English switch keys, as (MOD_* flags, VK) pairs;
       default Ctrl+Space. */
    void setToggleHotkeys(const QList<QPair<unsigned int, unsigned int>> &keys);
    /* Next-word suggestions after Space (Tab inserts). */
    void setPredictionsEnabled(bool on) { predictionsEnabled_ = on; }
    /* 1.5.1: suggestion window as a vertical list (default) or one row. */
    void setCandidatesVertical(bool vertical);

    bool processHookKey(unsigned int vkCode, unsigned int scanCode, bool keyDown, bool injected);
    /* 1.5.1: a mouse button went down somewhere (low-level mouse hook);
       physical screen coordinates. */
    void processHookMouseDown(long x, long y);

signals:
    void modeChanged(bool banglaEnabled);
    void candidatesChanged(const QString &preedit, const QStringList &candidates, int selectedIndex);

private:
    explicit WinInputEngine(QObject *parent = nullptr);
    ~WinInputEngine() override;

    void reinstallHook();
    void onCandidateClicked(int index);

    struct ToggleKey { unsigned int mods; unsigned int vk; };
    std::vector<ToggleKey> toggleKeys_{ToggleKey{0x0002, 0x20}};
    bool predictionsEnabled_ = true;
    QTimer *watchdog_ = nullptr;
    bool banglaMode_ = false;
    struct Impl;
    Impl *d = nullptr;
};

#endif // WIN_INPUT_ENGINE_H
