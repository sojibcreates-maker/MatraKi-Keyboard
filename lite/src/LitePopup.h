/*
 *  MatraKi Keyboard Lite — suggestion list under the caret
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#ifndef MATRAKI_LITE_POPUP_H
#define MATRAKI_LITE_POPUP_H

#include <QStringList>
#include <QWidget>

namespace Lite {

class Popup : public QWidget {
    Q_OBJECT
public:
    explicit Popup(QWidget *parent = nullptr);

    void setContent(const QString &typed, const QStringList &candidates, int selected);
    /* Show below @caret, given in physical screen pixels (as Windows
       reports it); kept inside the monitor's work area. */
    void showAtPhysical(int x, int y, int caretHeight);
    QSize sizeHint() const override;

signals:
    void picked(int index);

protected:
    void paintEvent(QPaintEvent *) override;
    void mouseMoveEvent(QMouseEvent *e) override;
    void mousePressEvent(QMouseEvent *e) override;
    void leaveEvent(QEvent *) override;
    void showEvent(QShowEvent *e) override;
    bool nativeEvent(const QByteArray &eventType, void *message, long *result) override;

private:
    int rowAt(const QPoint &p) const;
    int rowHeight() const;
    int headerHeight() const;

    QString typed_;
    QStringList cands_;
    int sel_ = -1;
    int hover_ = -1;
};

}  // namespace Lite

#endif
