/*
 *  MatraKi Keyboard Lite — the one settings window
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#ifndef MATRAKI_LITE_SETTINGS_H
#define MATRAKI_LITE_SETTINGS_H

#include <QDialog>

class QCheckBox;
class QComboBox;
class QLabel;

namespace Lite {

class SettingsDialog : public QDialog {
    Q_OBJECT
public:
    explicit SettingsDialog(QWidget *parent = nullptr);
    /* Read the current values from Config again. */
    void reload();
    /* A line under the title when typing could not start. */
    void setStatus(const QString &text);

signals:
    /* Something changed; Config already holds the new value. */
    void changed();

private:
    QComboBox *layout_ = nullptr;
    QComboBox *hotkey_ = nullptr;
    QCheckBox *suggest_ = nullptr;
    QCheckBox *autostart_ = nullptr;
    QCheckBox *bar_ = nullptr;
    QCheckBox *startBangla_ = nullptr;
    QLabel *status_ = nullptr;
    bool loading_ = false;
};

}  // namespace Lite

#endif
