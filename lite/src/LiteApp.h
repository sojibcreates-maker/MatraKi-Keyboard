/*
 *  MatraKi Keyboard Lite — tray icon, top bar, settings and engine wiring
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#ifndef MATRAKI_LITE_APP_H
#define MATRAKI_LITE_APP_H

#include <QObject>
#include <QPointer>

class QAction;
class QMenu;
class QSystemTrayIcon;

namespace Lite {

class Bar;
class SettingsDialog;

class App : public QObject {
    Q_OBJECT
public:
    explicit App(const QString &dataDir, QObject *parent = nullptr);
    ~App() override;

    /* Start typing, show tray + bar. @autostart: started with Windows. */
    bool start(bool autostart);
    void showSettings();

    /* For the screenshots. */
    Bar *bar() const { return bar_; }
    QMenu *trayMenu() const { return trayMenu_; }
    SettingsDialog *settings();

    void refresh();

public slots:
    void quit();

private:
    void applyConfig();
    void setLayout(const QString &id);

    QString dataDir_;
    Bar *bar_ = nullptr;
    QSystemTrayIcon *tray_ = nullptr;
    QMenu *trayMenu_ = nullptr;
    QAction *modeAct_ = nullptr;
    QAction *barAct_ = nullptr;
    QMenu *layoutMenu_ = nullptr;
    QPointer<SettingsDialog> settings_;
    QString status_;
};

}  // namespace Lite

#endif
