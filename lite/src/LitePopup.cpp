/*
 *  MatraKi Keyboard Lite — suggestion list under the caret
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#include "LitePopup.h"
#include "LiteStyle.h"
#include "LiteWin.h"

#include <QFontMetrics>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>

#ifdef _WIN32
#include <windows.h>
#endif

namespace Lite {

static const int kMaxRows = 9;
static const int kPad = 6;

Popup::Popup(QWidget *parent) : QWidget(parent) {
    setWindowFlags(Qt::Tool | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint | Qt::WindowDoesNotAcceptFocus |
                   Qt::NoDropShadowWindowHint);
    setAttribute(Qt::WA_ShowWithoutActivating);
    setAttribute(Qt::WA_TranslucentBackground);
    setFocusPolicy(Qt::NoFocus);
    setMouseTracking(true);
    setObjectName(QStringLiteral("LitePopup"));
}

int Popup::rowHeight() const { return QFontMetrics(Style::bangla(12.5)).height() + 8; }
int Popup::headerHeight() const { return QFontMetrics(Style::ui(8.5)).height() + 8; }

QSize Popup::sizeHint() const {
    const QFontMetrics fm(Style::bangla(12.5));
    const QFontMetrics fn(Style::ui(8.5));
    int w = fn.horizontalAdvance(typed_) + fn.horizontalAdvance(QStringLiteral("   Space · 1–9")) + 2 * kPad + 8;
    const int rows = qMin(cands_.size(), kMaxRows);
    for (int i = 0; i < rows; ++i) w = qMax(w, fm.horizontalAdvance(cands_[i]) + 52);
    w = qMax(w, 150);
    return QSize(w + 2, headerHeight() + rows * rowHeight() + kPad + 2);
}

void Popup::setContent(const QString &typed, const QStringList &candidates, int selected) {
    typed_ = typed;
    cands_ = candidates.mid(0, kMaxRows);
    sel_ = selected;
    hover_ = -1;
    resize(sizeHint());
    update();
}

void Popup::showAtPhysical(int x, int y, int caretHeight) {
#ifdef _WIN32
    if (!isVisible()) show();
    HWND hwnd = reinterpret_cast<HWND>(winId());
    RECT wr;
    GetWindowRect(hwnd, &wr);
    const int w = wr.right - wr.left, h = wr.bottom - wr.top;
    POINT pt{x, y};
    HMONITOR mon = MonitorFromPoint(pt, MONITOR_DEFAULTTONEAREST);
    MONITORINFO mi;
    mi.cbSize = sizeof(mi);
    RECT work{0, 0, GetSystemMetrics(SM_CXSCREEN), GetSystemMetrics(SM_CYSCREEN)};
    if (GetMonitorInfoW(mon, &mi)) work = mi.rcWork;
    int px = x, py = y + caretHeight + 4;
    if (py + h > work.bottom) py = y - h - 4;  // no room below: above the caret
    if (px + w > work.right) px = work.right - w;
    if (px < work.left) px = work.left;
    if (py < work.top) py = work.top;
    SetWindowPos(hwnd, HWND_TOPMOST, px, py, 0, 0, SWP_NOSIZE | SWP_NOACTIVATE | SWP_SHOWWINDOW);
#else
    move(x, y + caretHeight + 4);
    if (!isVisible()) show();
#endif
}

int Popup::rowAt(const QPoint &p) const {
    const int y = p.y() - headerHeight();
    if (y < 0) return -1;
    const int r = y / rowHeight();
    return r < cands_.size() ? r : -1;
}

void Popup::paintEvent(QPaintEvent *) {
    QPainter p(this);
    p.setRenderHint(QPainter::Antialiasing);
    const QRectF box = QRectF(rect()).adjusted(0.5, 0.5, -0.5, -0.5);
    QPainterPath path;
    path.addRoundedRect(box, 8, 8);
    p.fillPath(path, Style::bg());
    p.setPen(QPen(Style::border(), 1));
    p.drawPath(path);

    /* header: what was typed (roman) + the keys */
    p.setFont(Style::ui(8.5));
    p.setPen(Style::muted());
    const QRect hr(kPad + 4, 2, width() - 2 * kPad - 8, headerHeight());
    p.drawText(hr, Qt::AlignVCenter | Qt::AlignLeft, typed_);
    p.drawText(hr, Qt::AlignVCenter | Qt::AlignRight, QStringLiteral("Space · 1–9"));

    const int rh = rowHeight();
    for (int i = 0; i < cands_.size(); ++i) {
        const QRectF row(kPad - 2, headerHeight() + i * rh, width() - 2 * (kPad - 2), rh - 2);
        if (i == sel_) {
            QPainterPath rp;
            rp.addRoundedRect(row, 5, 5);
            p.fillPath(rp, Style::accentSoft());
        } else if (i == hover_) {
            QPainterPath rp;
            rp.addRoundedRect(row, 5, 5);
            p.fillPath(rp, Style::surface());
        }
        p.setFont(Style::ui(8.5));
        p.setPen(i == sel_ ? Style::accent() : Style::muted());
        p.drawText(QRectF(row.left() + 6, row.top(), 16, row.height()), Qt::AlignVCenter | Qt::AlignLeft,
                   QString::number(i + 1));
        p.setFont(Style::bangla(12.5));
        p.setPen(Style::text());
        p.drawText(QRectF(row.left() + 26, row.top(), row.width() - 30, row.height()), Qt::AlignVCenter | Qt::AlignLeft,
                   cands_[i]);
    }
}

void Popup::mouseMoveEvent(QMouseEvent *e) {
    const int r = rowAt(e->pos());
    if (r != hover_) {
        hover_ = r;
        update();
    }
}

void Popup::mousePressEvent(QMouseEvent *e) {
    const int r = rowAt(e->pos());
    if (r >= 0) emit picked(r);
}

void Popup::showEvent(QShowEvent *e) {
    QWidget::showEvent(e);
    makeNoActivate(this);
}

bool Popup::nativeEvent(const QByteArray &eventType, void *message, long *result) {
    if (noActivateMessage(message, result)) return true;
    return QWidget::nativeEvent(eventType, message, result);
}

void Popup::leaveEvent(QEvent *) {
    hover_ = -1;
    update();
}

}  // namespace Lite
