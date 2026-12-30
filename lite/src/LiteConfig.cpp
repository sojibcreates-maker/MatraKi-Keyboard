/*
 *  MatraKi Keyboard Lite — settings
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#include "LiteConfig.h"
#include "LiteHotkey.h"
#include "LiteLayouts.h"

#include <QCoreApplication>
#include <QDir>
#include <QFileInfo>
#include <QSettings>

namespace Lite {

static const char *kRunKey = "HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
static const char *kRunName = "MatraKi Lite";

Config &Config::instance() {
    static Config c;
    return c;
}

Config::Config() {
    const QString ini = QDir(QCoreApplication::applicationDirPath()).filePath(QStringLiteral("portable.ini"));
    const QString shots = qEnvironmentVariable("MATRAKI_LITE_SHOTS");
    if (!shots.isEmpty()) {
        /* Screenshots: a throw-away file, never the user's settings. */
        s_ = new QSettings(QDir(shots).filePath(QStringLiteral("shots-settings.ini")), QSettings::IniFormat);
        s_->clear();
    } else if (QFileInfo::exists(ini)) {
        portable_ = true;
        s_ = new QSettings(ini, QSettings::IniFormat);
    } else {
        s_ = new QSettings(QStringLiteral("MatraKi"), QStringLiteral("MatraKi Lite"));
    }
}

QSettings &Config::raw() { return *s_; }

QString Config::layout() const {
    return layouts()[layoutIndex(s_->value(QStringLiteral("layout"), QStringLiteral("phonetic")).toString())].id;
}
void Config::setLayout(const QString &id) { s_->setValue(QStringLiteral("layout"), layoutById(id).id); }

QString Config::hotkey() const {
    return hotkeyChoices()[hotkeyIndex(s_->value(QStringLiteral("hotkey"), QStringLiteral("ctrl-space")).toString())].id;
}
void Config::setHotkey(const QString &id) {
    s_->setValue(QStringLiteral("hotkey"), hotkeyChoices()[hotkeyIndex(id)].id);
}

bool Config::suggestions() const { return s_->value(QStringLiteral("suggestions"), true).toBool(); }
void Config::setSuggestions(bool on) { s_->setValue(QStringLiteral("suggestions"), on); }

bool Config::showBar() const { return s_->value(QStringLiteral("showBar"), true).toBool(); }
void Config::setShowBar(bool on) { s_->setValue(QStringLiteral("showBar"), on); }

bool Config::startBangla() const { return s_->value(QStringLiteral("startBangla"), true).toBool(); }
void Config::setStartBangla(bool on) { s_->setValue(QStringLiteral("startBangla"), on); }

QPoint Config::barPos() const { return s_->value(QStringLiteral("barPos"), QPoint(-1, -1)).toPoint(); }
void Config::setBarPos(const QPoint &p) { s_->setValue(QStringLiteral("barPos"), p); }

bool Config::startWithWindows() const {
#ifdef _WIN32
    if (qEnvironmentVariableIsEmpty("MATRAKI_LITE_SHOTS")) {
        QSettings run(QString::fromLatin1(kRunKey), QSettings::NativeFormat);
        return run.contains(QString::fromLatin1(kRunName));
    }
#endif
    return s_->value(QStringLiteral("startWithWindows"), false).toBool();
}

void Config::setStartWithWindows(bool on) {
#ifdef _WIN32
    if (qEnvironmentVariableIsEmpty("MATRAKI_LITE_SHOTS")) {
        QSettings run(QString::fromLatin1(kRunKey), QSettings::NativeFormat);
        if (on) {
            const QString exe = QDir::toNativeSeparators(QCoreApplication::applicationFilePath());
            run.setValue(QString::fromLatin1(kRunName), QStringLiteral("\"%1\" --autostart").arg(exe));
        } else {
            run.remove(QString::fromLatin1(kRunName));
        }
        return;
    }
#endif
    s_->setValue(QStringLiteral("startWithWindows"), on);
}

}  // namespace Lite
