/*
 *  MatraKi Keyboard Lite — the small floating top bar
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 *
 *  [grip] [বাংলা | English] [layout ▾] [gear] [×]
 */
#ifndef MATRAKI_LITE_BAR_H
#define MATRAKI_LITE_BAR_H

#include <QWidget>

class QMenu;
class QPushButton;
class QToolButton;

namespace Lite {

class Bar : public QWidget {
    Q_OBJECT
public:
    explicit Bar(QWidget *parent = nullptr);

    void setState(bool bangla, const QString &layoutId);
    /* Place at the saved spot, or top centre of the primary screen. */
    void placeInitially(const QPoint &saved);
    QMenu *layoutMenu() const { return menu_; }

signals:
    void toggleRequested();
    void layoutPicked(const QString &id);
    void settingsRequested();
    void quitRequested();
    void moved(const QPoint &pos);

protected:
    void paintEvent(QPaintEvent *) override;
    void mousePressEvent(QMouseEvent *e) override;
    void mouseMoveEvent(QMouseEvent *e) override;
    void mouseReleaseEvent(QMouseEvent *e) override;
    void showEvent(QShowEvent *e) override;
    bool nativeEvent(const QByteArray &eventType, void *message, long *result) override;

private:
    void rebuildMenu();

    QPushButton *mode_ = nullptr;
    QToolButton *layout_ = nullptr;
    QToolButton *gear_ = nullptr;
    QToolButton *close_ = nullptr;
    QMenu *menu_ = nullptr;
    QString layoutId_;
    bool bangla_ = false;
    QPoint dragFrom_;
    bool dragging_ = false;
};

}  // namespace Lite

#endif
