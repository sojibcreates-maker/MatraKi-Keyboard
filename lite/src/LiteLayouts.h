/*
 *  MatraKi Keyboard Lite — the five built-in layouts
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#ifndef MATRAKI_LITE_LAYOUTS_H
#define MATRAKI_LITE_LAYOUTS_H

#include <QString>
#include <QVector>

namespace Lite {

struct LayoutInfo {
    QString id;        // settings key
    QString file;      // file name in the data folder
    QString bangla;    // shown in the bar / menus (Tiro Bangla)
    QString english;   // tooltip / second line
    QString shortName; // bar chip
};

inline const QVector<LayoutInfo> &layouts() {
    static const QVector<LayoutInfo> list = {
        {QStringLiteral("phonetic"), QStringLiteral("avrophonetic.json"), QStringLiteral("ফোনেটিক"),
         QStringLiteral("Phonetic (Avro-style)"), QStringLiteral("ফোনেটিক")},
        {QStringLiteral("probhat"), QStringLiteral("Probhat.json"), QStringLiteral("প্রভাত"),
         QStringLiteral("Probhat"), QStringLiteral("প্রভাত")},
        {QStringLiteral("national"), QStringLiteral("National_Jatiya.json"), QStringLiteral("জাতীয়"),
         QStringLiteral("National (Jatiya)"), QStringLiteral("জাতীয়")},
        {QStringLiteral("bijoy"), QStringLiteral("Bijoy.json"), QStringLiteral("বিজয় (ইউনিকোড)"),
         QStringLiteral("Bijoy (Unicode)"), QStringLiteral("বিজয়")},
        {QStringLiteral("unijoy"), QStringLiteral("Unijoy.json"), QStringLiteral("ইউনিজয়"),
         QStringLiteral("Unijoy"), QStringLiteral("ইউনিজয়")},
    };
    return list;
}

inline int layoutIndex(const QString &id) {
    const auto &l = layouts();
    for (int i = 0; i < l.size(); ++i)
        if (l[i].id == id) return i;
    return 0;  // unknown id -> phonetic
}

inline const LayoutInfo &layoutById(const QString &id) { return layouts()[layoutIndex(id)]; }

}  // namespace Lite

#endif
