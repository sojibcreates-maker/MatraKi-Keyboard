/*
 *  MatraKi Keyboard Lite — settings
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 *
 *  Installed: HKCU\Software\MatraKi\MatraKi Lite. Portable (a file named
 *  "portable.ini" next to MatraKiLite.exe): that ini file, nothing in the
 *  registry except "start with Windows" when the user turns it on.
 */
#ifndef MATRAKI_LITE_CONFIG_H
#define MATRAKI_LITE_CONFIG_H

#include <QPoint>
#include <QString>

class QSettings;

namespace Lite {

class Config {
public:
    static Config &instance();

    bool portable() const { return portable_; }

    QString layout() const;            // LayoutInfo::id
    void setLayout(const QString &id);
    QString hotkey() const;            // HotkeyChoice::id
    void setHotkey(const QString &id);
    bool suggestions() const;          // dictionary list under the caret
    void setSuggestions(bool on);
    bool showBar() const;
    void setShowBar(bool on);
    bool startBangla() const;          // start in Bangla mode
    void setStartBangla(bool on);
    QPoint barPos() const;             // (-1,-1) = not placed yet
    void setBarPos(const QPoint &p);

    /* HKCU\...\CurrentVersion\Run "MatraKi Lite" (Windows); the setting
       elsewhere, for the screenshots. */
    bool startWithWindows() const;
    void setStartWithWindows(bool on);

    QSettings &raw();

private:
    Config();
    QSettings *s_ = nullptr;
    bool portable_ = false;
};

}  // namespace Lite

#endif
