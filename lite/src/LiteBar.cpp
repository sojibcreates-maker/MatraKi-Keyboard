/*
 *  MatraKi Keyboard Lite — the small floating top bar
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#include "LiteBar.h"
#include "LiteLayouts.h"
#include "LiteStyle.h"
#include "LiteWin.h"

#include <QActionGroup>
#include <QApplication>
#include <QHBoxLayout>
#include <QLabel>
#include <QMenu>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QPushButton>
#include <QScreen>
#include <QStyle>
#include <QToolButton>

namespace Lite {

static const int kGrip = 14;

Bar::Bar(QWidget *parent) : QWidget(parent) {
    setWindowFlags(Qt::Tool | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint | Qt::WindowDoesNotAcceptFocus |
                   Qt::NoDropShadowWindowHint);
    setAttribute(Qt::WA_TranslucentBackground);
    setAttribute(Qt::WA_ShowWithoutActivating);
    setWindowTitle(QStringLiteral("MatraKi Lite"));
    setObjectName(QStringLiteral("LiteBar"));

    setStyleSheet(QStringLiteral(R"(
QPushButton#Mode { border: none; border-radius: 11px; padding: 0 12px; min-height: 22px; max-height: 22px; }
QPushButton#Mode[bangla="true"] { background: #1F6FEB; color: #FFFFFF; }
QPushButton#Mode[bangla="true"]:hover { background: #1A5FCC; }
QPushButton#Mode[bangla="false"] { background: #EEF1F5; color: #4B5563; }
QPushButton#Mode[bangla="false"]:hover { background: #E3E7ED; }
QToolButton#Layout { border: none; border-radius: 6px; padding: 0 4px 0 8px; min-height: 24px; color: #1F242E; }
QToolButton#Layout:hover, QToolButton#Layout:pressed { background: #F1F3F6; }
QToolButton#Layout::menu-indicator { image: url(:/lite/chevron-down.png); width: 12px; height: 12px;
    subcontrol-position: right center; subcontrol-origin: padding; right: 3px; }
QToolButton#Icon { border: none; border-radius: 6px; min-width: 24px; max-width: 24px; min-height: 24px; max-height: 24px; }
QToolButton#Icon:hover { background: #F1F3F6; }
QToolButton#Icon[close="true"]:hover { background: #FDECEA; }
)"));

    auto *row = new QHBoxLayout(this);
    row->setContentsMargins(kGrip + 8, 5, 6, 5);
    row->setSpacing(4);

    auto *logo = new QLabel(this);
    logo->setPixmap(Style::appIcon().pixmap(18, 18));
    logo->setFixedSize(20, 24);
    logo->setAlignment(Qt::AlignCenter);
    logo->setAttribute(Qt::WA_TransparentForMouseEvents);
    row->addWidget(logo);
    row->addSpacing(2);

    mode_ = new QPushButton(this);
    mode_->setObjectName(QStringLiteral("Mode"));
    mode_->setFocusPolicy(Qt::NoFocus);
    mode_->setCursor(Qt::PointingHandCursor);
    mode_->setFont(Style::bangla(10.5));
    connect(mode_, &QPushButton::clicked, this, &Bar::toggleRequested);
    row->addWidget(mode_);

    layout_ = new QToolButton(this);
    layout_->setObjectName(QStringLiteral("Layout"));
    layout_->setFocusPolicy(Qt::NoFocus);
    layout_->setPopupMode(QToolButton::InstantPopup);
    layout_->setFont(Style::bangla(10.5));
    layout_->setToolTip(QStringLiteral("লেআউট বদলান · Layout"));
    menu_ = new QMenu(this);
    menu_->setFont(Style::bangla(10.5));
    menu_->setAttribute(Qt::WA_TranslucentBackground);
    menu_->setWindowFlags(menu_->windowFlags() | Qt::NoDropShadowWindowHint);
    layout_->setMenu(menu_);
    row->addWidget(layout_);

    gear_ = new QToolButton(this);
    gear_->setObjectName(QStringLiteral("Icon"));
    gear_->setFocusPolicy(Qt::NoFocus);
    gear_->setIcon(Style::gearIcon(Style::muted()));
    gear_->setIconSize(QSize(15, 15));
    gear_->setToolTip(QStringLiteral("সেটিংস · Settings"));
    connect(gear_, &QToolButton::clicked, this, &Bar::settingsRequested);
    row->addWidget(gear_);

    close_ = new QToolButton(this);
    close_->setObjectName(QStringLiteral("Icon"));
    close_->setProperty("close", true);
    close_->setFocusPolicy(Qt::NoFocus);
    close_->setIcon(Style::closeIcon(Style::muted()));
    close_->setIconSize(QSize(14, 14));
    close_->setToolTip(QStringLiteral("বন্ধ করুন · Exit MatraKi Lite"));
    connect(close_, &QToolButton::clicked, this, &Bar::quitRequested);
    row->addWidget(close_);

    setState(false, QStringLiteral("phonetic"));
}

void Bar::rebuildMenu() {
    menu_->clear();
    auto *group = new QActionGroup(menu_);
    for (const LayoutInfo &l : layouts()) {
        QAction *a = menu_->addAction(QStringLiteral("%1   ·  %2").arg(l.bangla, l.english));
        a->setCheckable(true);
        a->setChecked(l.id == layoutId_);
        a->setActionGroup(group);
        const QString id = l.id;
        connect(a, &QAction::triggered, this, [this, id]() { emit layoutPicked(id); });
    }
}

void Bar::setState(bool bangla, const QString &layoutId) {
    bangla_ = bangla;
    layoutId_ = layoutById(layoutId).id;
    mode_->setText(bangla ? QStringLiteral("বাংলা") : QStringLiteral("English"));
    mode_->setFont(bangla ? Style::bangla(10.5) : Style::ui(9));
    mode_->setProperty("bangla", bangla);
    mode_->setToolTip(bangla ? QStringLiteral("এখন বাংলা — ইংরেজিতে যেতে ক্লিক করুন")
                             : QStringLiteral("Now English — click for Bangla"));
    mode_->style()->unpolish(mode_);
    mode_->style()->polish(mode_);
    layout_->setText(layoutById(layoutId).shortName + QStringLiteral("  "));
    rebuildMenu();
    adjustSize();
    update();
}

void Bar::placeInitially(const QPoint &saved) {
    adjustSize();
    QScreen *scr = QGuiApplication::primaryScreen();
    const QRect avail = scr ? scr->availableGeometry() : QRect(0, 0, 1024, 768);
    QPoint p = saved;
    bool onScreen = false;
    for (QScreen *s : QGuiApplication::screens())
        if (s->availableGeometry().adjusted(0, 0, -40, -20).contains(p)) onScreen = true;
    if (p.x() < 0 || !onScreen) p = QPoint(avail.center().x() - width() / 2, avail.top() + 6);
    move(p);
}

void Bar::paintEvent(QPaintEvent *) {
    QPainter p(this);
    p.setRenderHint(QPainter::Antialiasing);
    const QRectF r = QRectF(rect()).adjusted(1.5, 1.5, -1.5, -2.5);
    /* soft shadow */
    for (int i = 0; i < 2; ++i) {
        QPainterPath sp;
        sp.addRoundedRect(r.translated(0, 1 + i), 10, 10);
        p.fillPath(sp, QColor(15, 23, 42, 10));
    }
    QPainterPath path;
    path.addRoundedRect(r, 10, 10);
    p.fillPath(path, Style::bg());
    p.setPen(QPen(Style::border(), 1));
    p.drawPath(path);
    /* grip: 2 x 3 dots */
    p.setPen(Qt::NoPen);
    p.setBrush(QColor(0xB6, 0xBC, 0xC6));
    const qreal cy = r.center().y();
    for (int c = 0; c < 2; ++c)
        for (int k = -1; k <= 1; ++k) p.drawEllipse(QPointF(9.5 + c * 4.5, cy + k * 4.5), 1.3, 1.3);
}

void Bar::mousePressEvent(QMouseEvent *e) {
    if (e->button() == Qt::LeftButton) {
        dragging_ = true;
        dragFrom_ = e->globalPos() - frameGeometry().topLeft();
    } else if (e->button() == Qt::RightButton) {
        emit settingsRequested();
    }
}

void Bar::mouseMoveEvent(QMouseEvent *e) {
    if (dragging_) move(e->globalPos() - dragFrom_);
}

void Bar::mouseReleaseEvent(QMouseEvent *e) {
    if (dragging_ && e->button() == Qt::LeftButton) {
        dragging_ = false;
        emit moved(pos());
    }
}

void Bar::showEvent(QShowEvent *e) {
    QWidget::showEvent(e);
    makeNoActivate(this);
}

bool Bar::nativeEvent(const QByteArray &eventType, void *message, long *result) {
    if (noActivateMessage(message, result)) return true;
    return QWidget::nativeEvent(eventType, message, result);
}

}  // namespace Lite
