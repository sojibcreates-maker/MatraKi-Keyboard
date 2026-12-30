/*
 *  MatraKi Keyboard Lite — Bangla/English switch key choices
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 *
 *  Pure data (no Windows headers) so the unit test can check it anywhere.
 *  Modifier bits follow RegisterHotKey: Alt 1, Ctrl 2, Shift 4.
 */
#ifndef MATRAKI_LITE_HOTKEY_H
#define MATRAKI_LITE_HOTKEY_H

#include <QString>
#include <QVector>

namespace Lite {

enum : unsigned { ModAlt = 0x1, ModCtrl = 0x2, ModShift = 0x4 };
enum : unsigned { VkSpace = 0x20, VkF12 = 0x7B };

struct Hotkey {
    unsigned mods;
    unsigned vk;
};

struct HotkeyChoice {
    QString id;
    QString label;  // shown in Settings
    QVector<Hotkey> keys;
};

inline const QVector<HotkeyChoice> &hotkeyChoices() {
    static const QVector<HotkeyChoice> list = {
        {QStringLiteral("ctrl-space"), QStringLiteral("Ctrl + Space"), {{ModCtrl, VkSpace}}},
        {QStringLiteral("f12"), QStringLiteral("F12"), {{0, VkF12}}},
        {QStringLiteral("both"), QStringLiteral("Ctrl + Space  বা  F12"), {{ModCtrl, VkSpace}, {0, VkF12}}},
    };
    return list;
}

inline int hotkeyIndex(const QString &id) {
    const auto &l = hotkeyChoices();
    for (int i = 0; i < l.size(); ++i)
        if (l[i].id == id) return i;
    return 0;  // default Ctrl+Space
}

/* Does key @vk with modifiers (@ctrl, @alt, @shift) match one of @keys?
   Win is never part of a switch key. */
inline bool hotkeyMatches(const QVector<Hotkey> &keys, unsigned vk, bool ctrl, bool alt, bool shift, bool win) {
    if (win) return false;
    for (const Hotkey &k : keys) {
        if (k.vk != vk) continue;
        if (ctrl == ((k.mods & ModCtrl) != 0) && alt == ((k.mods & ModAlt) != 0) &&
            shift == ((k.mods & ModShift) != 0))
            return true;
    }
    return false;
}

}  // namespace Lite

#endif
