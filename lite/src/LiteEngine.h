/*
 *  MatraKi Keyboard Lite — Bangla typing in every app (Windows)
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 *
 *  A low-level keyboard hook (Windows 2000+ API, nothing newer than
 *  Windows 7) turns the keys into Bangla with the riti engine and types the
 *  result with SendInput(KEYEVENTF_UNICODE). Built without the engine
 *  (Linux screenshots) only the mode switch works.
 */
#ifndef MATRAKI_LITE_ENGINE_H
#define MATRAKI_LITE_ENGINE_H

#include "LiteHotkey.h"

#include <QObject>
#include <QString>
#include <QVector>

class QTimer;

namespace Lite {

class Engine : public QObject {
    Q_OBJECT
public:
    static Engine &instance();

    /* Load the engine data and install the hook. */
    bool start(const QString &dataDir, const QString &layoutFile);
    void shutdown();
    bool typingAvailable() const;
    QString lastError() const { return error_; }

    void setBangla(bool on);
    bool bangla() const { return bangla_; }
    void setLayoutFile(const QString &file);
    void setHotkeys(const QVector<Hotkey> &keys) { keys_ = keys; }
    void setSuggestions(bool on);

    /* Called from the hook. Returns true when the key is swallowed. */
    bool hookKey(unsigned vk, unsigned scan, bool down, bool injected);
    void hookMouseDown(long x, long y);

    /* --selftest: type @keys through the real engine into a buffer. */
    static QString selfType(const QString &dataDir, const QString &layoutFile, const QString &keys, bool *ok);

signals:
    void modeChanged(bool bangla);

private:
    Engine();
    ~Engine() override;
    void reinstall();

    bool bangla_ = false;
    QVector<Hotkey> keys_{{ModCtrl, VkSpace}};
    QString error_;
    QTimer *watchdog_ = nullptr;
    struct Impl;
    Impl *d = nullptr;
};

}  // namespace Lite

#endif
