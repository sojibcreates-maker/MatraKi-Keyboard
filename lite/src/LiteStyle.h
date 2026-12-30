/*
 *  MatraKi Keyboard Lite — light, minimal look
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#ifndef MATRAKI_LITE_STYLE_H
#define MATRAKI_LITE_STYLE_H

#include <QColor>
#include <QFont>
#include <QIcon>
#include <QString>

class QApplication;

namespace Lite {
namespace Style {

/* Palette (light only). */
inline QColor bg() { return QColor(0xFF, 0xFF, 0xFF); }
inline QColor surface() { return QColor(0xF5, 0xF7, 0xFA); }
inline QColor border() { return QColor(0xDF, 0xE3, 0xEA); }
inline QColor text() { return QColor(0x1F, 0x24, 0x2E); }
inline QColor muted() { return QColor(0x6B, 0x72, 0x80); }
inline QColor accent() { return QColor(0x1F, 0x6F, 0xEB); }
inline QColor accentSoft() { return QColor(0xE8, 0xF0, 0xFE); }
inline QColor danger() { return QColor(0xD9, 0x30, 0x25); }

/* Loads the bundled Tiro Bangla Regular, sets the interface font (Latin in
   Segoe UI, every Bengali glyph in Tiro Bangla) and the style sheet. */
void apply(QApplication &app);
QString tiroFamily();
/* A font for Bangla text: Tiro Bangla Regular at @pt points. */
QFont bangla(qreal pt);
QFont ui(qreal pt);

/* Painted icons (no image plugins, no emoji fonts on Windows 7). */
QIcon gearIcon(const QColor &c);
QIcon closeIcon(const QColor &c);
QIcon appIcon();
/* Tray: the logo in colour for Bangla, grey for English. */
QIcon trayIcon(bool bangla);

}  // namespace Style
}  // namespace Lite

#endif
