/*
 *  MatraKi Keyboard Lite — tray icon, top bar, settings and engine wiring
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#include "LiteApp.h"
#include "LiteBar.h"
#include "LiteConfig.h"
#include "LiteEngine.h"
#include "LiteHotkey.h"
#include "LiteLayouts.h"
#include "LiteSettings.h"
#include "LiteStyle.h"

#include <QAction>
#include <QActionGroup>
#include <QApplication>
#include <QDesktopServices>
#include <QMenu>
#include <QSystemTrayIcon>
#include <QUrl>

namespace Lite {

App::App(const QString &dataDir, QObject *parent) : QObject(parent), dataDir_(dataDir) {
    bar_ = new Bar();
    connect(bar_, &Bar::toggleRequested, this, []() { Engine::instance().setBangla(!Engine::instance().bangla()); });
    connect(bar_, &Bar::layoutPicked, this, &App::setLayout);
    connect(bar_, &Bar::settingsRequested, this, &App::showSettings);
    connect(bar_, &Bar::quitRequested, this, &App::quit);
    connect(bar_, &Bar::moved, this, [](const QPoint &p) { Config::instance().setBarPos(p); });

    trayMenu_ = new QMenu();
    trayMenu_->setFont(Style::bangla(10.5));
    trayMenu_->setAttribute(Qt::WA_TranslucentBackground);
    trayMenu_->setWindowFlags(trayMenu_->windowFlags() | Qt::NoDropShadowWindowHint);
    modeAct_ = trayMenu_->addAction(QString());
    connect(modeAct_, &QAction::triggered, this, []() { Engine::instance().setBangla(!Engine::instance().bangla()); });
    layoutMenu_ = trayMenu_->addMenu(QStringLiteral("লেআউট"));
    layoutMenu_->setFont(Style::bangla(10.5));
    layoutMenu_->setAttribute(Qt::WA_TranslucentBackground);
    layoutMenu_->setWindowFlags(layoutMenu_->windowFlags() | Qt::NoDropShadowWindowHint);
    auto *group = new QActionGroup(layoutMenu_);
    for (const LayoutInfo &l : layouts()) {
        QAction *a = layoutMenu_->addAction(QStringLiteral("%1   ·  %2").arg(l.bangla, l.english));
        a->setCheckable(true);
        a->setData(l.id);
        a->setActionGroup(group);
        const QString id = l.id;
        connect(a, &QAction::triggered, this, [this, id]() { setLayout(id); });
    }
    barAct_ = trayMenu_->addAction(QStringLiteral("টপবার দেখান"));
    barAct_->setCheckable(true);
    connect(barAct_, &QAction::toggled, this, [this](bool on) {
        if (Config::instance().showBar() == on) return;
        Config::instance().setShowBar(on);
        applyConfig();
    });
    trayMenu_->addSeparator();
    QAction *set = trayMenu_->addAction(QStringLiteral("সেটিংস…"));
    connect(set, &QAction::triggered, this, &App::showSettings);
    QAction *site = trayMenu_->addAction(QStringLiteral("ওয়েবসাইট (নতুন সংস্করণ)"));
    connect(site, &QAction::triggered, this, []() {
        QDesktopServices::openUrl(QUrl(QStringLiteral("https://sojibcreates-maker.github.io/MatraKi-Keyboard/")));
    });
    trayMenu_->addSeparator();
    QAction *ex = trayMenu_->addAction(QStringLiteral("বন্ধ করুন"));
    connect(ex, &QAction::triggered, this, &App::quit);

    tray_ = new QSystemTrayIcon(this);
    tray_->setContextMenu(trayMenu_);
    connect(tray_, &QSystemTrayIcon::activated, this, [](QSystemTrayIcon::ActivationReason r) {
        if (r == QSystemTrayIcon::Trigger) Engine::instance().setBangla(!Engine::instance().bangla());
    });

    connect(&Engine::instance(), &Engine::modeChanged, this, [this]() { refresh(); });
}

App::~App() {
    delete bar_;
    delete trayMenu_;
    delete settings_.data();
}

SettingsDialog *App::settings() {
    if (!settings_) {
        settings_ = new SettingsDialog();
        connect(settings_.data(), &SettingsDialog::changed, this, &App::applyConfig);
    }
    settings_->setStatus(status_);
    return settings_;
}

bool App::start(bool autostart) {
    Q_UNUSED(autostart);
    Config &c = Config::instance();
    Engine &e = Engine::instance();
    const bool ok = e.start(dataDir_, layoutById(c.layout()).file);
    if (!ok) status_ = QStringLiteral("বাংলা টাইপ চালু হয়নি: ") + e.lastError();
    applyConfig();
    e.setBangla(c.startBangla());
    bar_->placeInitially(c.barPos());
    refresh();
    tray_->show();
    return ok;
}

void App::applyConfig() {
    Config &c = Config::instance();
    Engine &e = Engine::instance();
    e.setHotkeys(hotkeyChoices()[hotkeyIndex(c.hotkey())].keys);
    e.setSuggestions(c.suggestions());
    e.setLayoutFile(layoutById(c.layout()).file);
    if (c.showBar()) bar_->show();
    else bar_->hide();
    refresh();
}

void App::setLayout(const QString &id) {
    Config::instance().setLayout(id);
    Engine::instance().setLayoutFile(layoutById(id).file);
    /* Picking a layout means the user wants to type Bangla. */
    Engine::instance().setBangla(true);
    if (settings_) settings_->reload();
    refresh();
}

void App::refresh() {
    Config &c = Config::instance();
    const bool bn = Engine::instance().bangla();
    const QString id = c.layout();
    bar_->setState(bn, id);
    modeAct_->setText(bn ? QStringLiteral("ইংরেজিতে যান (English)") : QStringLiteral("বাংলায় যান"));
    for (QAction *a : layoutMenu_->actions()) a->setChecked(a->data().toString() == id);
    barAct_->blockSignals(true);
    barAct_->setChecked(c.showBar());
    barAct_->blockSignals(false);
    tray_->setIcon(Style::trayIcon(bn));
    const QString keys = hotkeyChoices()[hotkeyIndex(c.hotkey())].label;
    tray_->setToolTip(QStringLiteral("মাত্রা-কী লাইট — %1 (%2) · %3")
                          .arg(bn ? QStringLiteral("বাংলা") : QStringLiteral("English"), layoutById(id).bangla, keys));
}

void App::showSettings() {
    SettingsDialog *s = settings();
    s->reload();
    s->show();
    s->raise();
    s->activateWindow();
}

void App::quit() {
    Engine::instance().shutdown();
    tray_->hide();
    qApp->quit();
}

}  // namespace Lite
