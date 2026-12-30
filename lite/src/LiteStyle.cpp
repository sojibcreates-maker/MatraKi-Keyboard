/*
 *  MatraKi Keyboard Lite — light, minimal look
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#include "LiteStyle.h"

#include <QApplication>
#include <QFontDatabase>
#include <QPainter>
#include <QPalette>
#include <QPainterPath>
#include <QPixmap>
#include <QStyleFactory>
#include <QtMath>

namespace Lite {
namespace Style {

static QString gTiro = QStringLiteral("Tiro Bangla");

QString tiroFamily() { return gTiro; }

static QString latinFace() {
#ifdef _WIN32
    return QStringLiteral("Segoe UI");  // Windows 7 has Segoe UI (no Bengali glyphs)
#else
    return QStringLiteral("DejaVu Sans");
#endif
}

QFont bangla(qreal pt) {
    /* Latin letters in the system face, every Bengali glyph from Tiro
       Bangla Regular (the first family has none). */
    QFont f(latinFace());
    f.setFamilies(QStringList{latinFace(), gTiro});
    f.setPointSizeF(pt);
    f.setWeight(QFont::Normal);  // Regular only
    f.setStyleStrategy(QFont::PreferAntialias);
    return f;
}

QFont ui(qreal pt) {
    QFont f = QApplication::font();
    f.setPointSizeF(pt);
    return f;
}

void apply(QApplication &app) {
    const int id = QFontDatabase::addApplicationFont(QStringLiteral(":/lite/TiroBangla-Regular.ttf"));
    if (id >= 0) {
        const QStringList fams = QFontDatabase::applicationFontFamilies(id);
        if (!fams.isEmpty()) gTiro = fams.first();
    }
    /* Latin in the system face, Bengali glyphs always from Tiro Bangla
       (never Vrinda / Nirmala UI / a synthetic bold). */
    const QStringList latin = {QStringLiteral("Segoe UI"), QStringLiteral("Tahoma"), QStringLiteral("MS Shell Dlg 2"),
                               QStringLiteral("Arial"), QStringLiteral("DejaVu Sans"), QStringLiteral("Noto Sans"),
                               QStringLiteral("Sans Serif")};
    for (const QString &face : latin) QFont::insertSubstitutions(face, QStringList{gTiro});
    QFont f(latinFace());
    f.setFamilies(QStringList{latinFace(), gTiro});
    f.setPointSizeF(9.5);
    app.setFont(f);

    app.setStyle(QStyleFactory::create(QStringLiteral("Fusion")));
    QPalette p = app.palette();
    p.setColor(QPalette::Window, bg());
    p.setColor(QPalette::Base, bg());
    p.setColor(QPalette::AlternateBase, surface());
    p.setColor(QPalette::Button, bg());
    p.setColor(QPalette::Text, text());
    p.setColor(QPalette::WindowText, text());
    p.setColor(QPalette::ButtonText, text());
    p.setColor(QPalette::Highlight, accent());
    p.setColor(QPalette::HighlightedText, Qt::white);
    p.setColor(QPalette::ToolTipBase, bg());
    p.setColor(QPalette::ToolTipText, text());
    p.setColor(QPalette::Link, accent());
    app.setPalette(p);

    app.setStyleSheet(QStringLiteral(R"(
QMenu { background: #FFFFFF; border: 1px solid #DFE3EA; border-radius: 8px; padding: 5px 5px 7px 5px; }
QMenu::item { padding: 6px 22px 6px 26px; border-radius: 5px; color: #1F242E; }
QMenu::item:selected { background: #E8F0FE; color: #1F242E; }
QMenu::item:disabled { color: #9AA1AD; }
QMenu::separator { height: 1px; background: #ECEFF3; margin: 4px 8px; }
QMenu::indicator { width: 14px; height: 14px; left: 6px; }
QToolTip { background: #FFFFFF; color: #1F242E; border: 1px solid #DFE3EA; padding: 4px 6px; }
QDialog#LiteSettings { background: #FFFFFF; }
QLabel#Title { color: #1F242E; }
QLabel#Section { color: #6B7280; }
QLabel#Hint { color: #6B7280; }
QFrame#Card { background: #F7F8FA; border: 1px solid #E6E9EE; border-radius: 10px; }
QComboBox { background: #FFFFFF; border: 1px solid #D5DAE1; border-radius: 6px; padding: 4px 28px 4px 10px; min-height: 22px; color: #1F242E; }
QComboBox:hover { border-color: #1F6FEB; }
QComboBox::drop-down { border: none; width: 24px; }
QComboBox::down-arrow { image: url(:/lite/chevron-down.png); width: 14px; height: 14px; }
QComboBox QAbstractItemView { background: #FFFFFF; border: 1px solid #DFE3EA; selection-background-color: #E8F0FE; selection-color: #1F242E; outline: 0; padding: 3px; }
QCheckBox { color: #1F242E; spacing: 9px; }
QPushButton#Primary { background: #1F6FEB; color: #FFFFFF; border: none; border-radius: 6px; padding: 6px 18px; }
QPushButton#Primary:hover { background: #1A5FCC; }
QPushButton#Link { background: transparent; color: #1F6FEB; border: none; padding: 2px 0; text-align: left; }
QPushButton#Link:hover { text-decoration: underline; }
)"));
}

static QPixmap canvas(int s) {
    QPixmap pm(s, s);
    pm.fill(Qt::transparent);
    return pm;
}

QIcon gearIcon(const QColor &c) {
    QIcon icon;
    for (int s : {16, 24, 32, 48}) {
        QPixmap pm = canvas(s);
        QPainter p(&pm);
        p.setRenderHint(QPainter::Antialiasing);
        const QPointF ctr(s / 2.0, s / 2.0);
        const qreal ro = s * 0.40, ri = s * 0.30, hole = s * 0.13;
        QPainterPath path;
        const int teeth = 8;
        for (int i = 0; i < teeth * 2; ++i) {
            const qreal a0 = (i - 0.5) * M_PI / teeth, a1 = (i + 0.5) * M_PI / teeth;
            const qreal r = (i % 2 == 0) ? ro : ri;
            const QPointF p0 = ctr + QPointF(qCos(a0) * r, qSin(a0) * r);
            const QPointF p1 = ctr + QPointF(qCos(a1) * r, qSin(a1) * r);
            if (i == 0) path.moveTo(p0);
            else path.lineTo(p0);
            path.lineTo(p1);
        }
        path.closeSubpath();
        QPainterPath h;
        h.addEllipse(ctr, hole, hole);
        p.fillPath(path.subtracted(h), c);
        p.end();
        icon.addPixmap(pm);
    }
    return icon;
}

QIcon closeIcon(const QColor &c) {
    QIcon icon;
    for (int s : {16, 24, 32, 48}) {
        QPixmap pm = canvas(s);
        QPainter p(&pm);
        p.setRenderHint(QPainter::Antialiasing);
        QPen pen(c, qMax(1.4, s / 11.0), Qt::SolidLine, Qt::RoundCap);
        p.setPen(pen);
        const qreal m = s * 0.30;
        p.drawLine(QPointF(m, m), QPointF(s - m, s - m));
        p.drawLine(QPointF(s - m, m), QPointF(m, s - m));
        p.end();
        icon.addPixmap(pm);
    }
    return icon;
}

QIcon appIcon() {
    QIcon icon;
    for (int s : {16, 24, 32, 48, 64, 128})
        icon.addFile(QStringLiteral(":/lite/matraki-%1.png").arg(s), QSize(s, s));
    return icon;
}

QIcon trayIcon(bool banglaMode) {
    if (banglaMode) return appIcon();
    QIcon icon;
    for (int s : {16, 24, 32, 48}) {
        QImage img = QImage(QStringLiteral(":/lite/matraki-%1.png").arg(s)).convertToFormat(QImage::Format_ARGB32);
        for (int y = 0; y < img.height(); ++y) {
            QRgb *line = reinterpret_cast<QRgb *>(img.scanLine(y));
            for (int x = 0; x < img.width(); ++x) {
                const int g = qGray(line[x]);
                const int v = 150 + (g - 128) / 3;  // flat light grey
                line[x] = qRgba(v, v, v, qAlpha(line[x]));
            }
        }
        icon.addPixmap(QPixmap::fromImage(img));
    }
    return icon;
}

}  // namespace Style
}  // namespace Lite
