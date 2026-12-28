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
#include <QString>
#include <QStringList>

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

    bool processHookKey(unsigned int vkCode, unsigned int scanCode, bool keyDown, bool injected);

signals:
    void modeChanged(bool banglaEnabled);
    void candidatesChanged(const QString &preedit, const QStringList &candidates, int selectedIndex);

private:
    explicit WinInputEngine(QObject *parent = nullptr);
    ~WinInputEngine() override;

    bool banglaMode_ = false;
    struct Impl;
    Impl *d = nullptr;
};

#endif // WIN_INPUT_ENGINE_H
