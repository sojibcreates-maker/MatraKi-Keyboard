/*
 *  MatraKi Keyboard Lite — the one settings window
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 */
#include "LiteSettings.h"
#include "LiteConfig.h"
#include "LiteHotkey.h"
#include "LiteLayouts.h"
#include "LiteStyle.h"

#include <QCheckBox>
#include <QComboBox>
#include <QDesktopServices>
#include <QFrame>
#include <QGridLayout>
#include <QHBoxLayout>
#include <QLabel>
#include <QPushButton>
#include <QUrl>
#include <QVBoxLayout>

namespace Lite {

static const char *kSite = "https://sojibcreates-maker.github.io/MatraKi-Keyboard/";

static QLabel *label(const QString &text, const QFont &f, const char *name = nullptr) {
    auto *l = new QLabel(text);
    l->setFont(f);
    if (name) l->setObjectName(QString::fromLatin1(name));
    return l;
}

static QFrame *card(QVBoxLayout *&inner) {
    auto *f = new QFrame;
    f->setObjectName(QStringLiteral("Card"));
    inner = new QVBoxLayout(f);
    inner->setContentsMargins(14, 10, 14, 12);
    inner->setSpacing(8);
    return f;
}

SettingsDialog::SettingsDialog(QWidget *parent) : QDialog(parent) {
    setObjectName(QStringLiteral("LiteSettings"));
    setWindowTitle(QStringLiteral("মাত্রা-কী লাইট — সেটিংস"));
    setWindowIcon(Style::appIcon());
    setWindowFlags(windowFlags() & ~Qt::WindowContextHelpButtonHint);

    auto *root = new QVBoxLayout(this);
    root->setContentsMargins(20, 18, 20, 16);
    root->setSpacing(12);

    /* header */
    auto *head = new QHBoxLayout;
    head->setSpacing(12);
    auto *logo = new QLabel;
    logo->setPixmap(Style::appIcon().pixmap(40, 40));
    head->addWidget(logo, 0, Qt::AlignTop);
    auto *titles = new QVBoxLayout;
    titles->setSpacing(0);
    titles->addWidget(label(QStringLiteral("মাত্রা-কী লাইট"), Style::bangla(15), "Title"));
    titles->addWidget(label(QStringLiteral("MatraKi Keyboard Lite %1 · Windows 7 / 8 / 8.1").arg(QStringLiteral(LITE_VERSION)),
                            Style::ui(8.5), "Hint"));
    head->addLayout(titles, 1);
    root->addLayout(head);

    status_ = label(QString(), Style::bangla(10), "Hint");
    status_->setWordWrap(true);
    status_->setStyleSheet(QStringLiteral("color:#B42318;"));
    status_->hide();
    root->addWidget(status_);

    /* typing */
    QVBoxLayout *c1 = nullptr;
    root->addWidget(card(c1));
    c1->addWidget(label(QStringLiteral("লেখা"), Style::bangla(10), "Section"));
    auto *grid = new QGridLayout;
    grid->setHorizontalSpacing(14);
    grid->setVerticalSpacing(8);
    grid->setColumnStretch(1, 1);
    grid->addWidget(label(QStringLiteral("কীবোর্ড লেআউট"), Style::bangla(11)), 0, 0);
    layout_ = new QComboBox;
    layout_->setFont(Style::bangla(10.5));
    layout_->setSizeAdjustPolicy(QComboBox::AdjustToContents);
    for (const LayoutInfo &l : layouts()) layout_->addItem(QStringLiteral("%1  ·  %2").arg(l.bangla, l.english), l.id);
    grid->addWidget(layout_, 0, 1);
    grid->addWidget(label(QStringLiteral("বাংলা / English বদলের কী"), Style::bangla(11)), 1, 0);
    hotkey_ = new QComboBox;
    hotkey_->setFont(Style::bangla(10.5));
    for (const HotkeyChoice &h : hotkeyChoices()) hotkey_->addItem(h.label, h.id);
    grid->addWidget(hotkey_, 1, 1);
    c1->addLayout(grid);

    /* options */
    QVBoxLayout *c2 = nullptr;
    root->addWidget(card(c2));
    c2->addWidget(label(QStringLiteral("সুবিধা"), Style::bangla(10), "Section"));
    auto check = [c2](const QString &text) {
        auto *b = new QCheckBox(text);
        b->setFont(Style::bangla(11));
        c2->addWidget(b);
        return b;
    };
    suggest_ = check(QStringLiteral("টাইপের সময় অভিধানের শব্দ-সাজেশন দেখান"));
    bar_ = check(QStringLiteral("স্ক্রিনে ছোট টপবার দেখান"));
    startBangla_ = check(QStringLiteral("চালু হলেই বাংলা মোডে থাকুক"));
    autostart_ = check(QStringLiteral("উইন্ডোজ চালু হলে মাত্রা-কী লাইটও চালু হোক"));

    /* footer */
    auto *foot = new QHBoxLayout;
    auto *links = new QVBoxLayout;
    links->setSpacing(1);
    auto *site = new QPushButton(QStringLiteral("নতুন সংস্করণ আছে কি না — ওয়েবসাইটে দেখুন →"));
    site->setObjectName(QStringLiteral("Link"));
    site->setFont(Style::bangla(10));
    site->setCursor(Qt::PointingHandCursor);
    site->setFlat(true);
    connect(site, &QPushButton::clicked, this, []() { QDesktopServices::openUrl(QUrl(QString::fromLatin1(kSite))); });
    links->addWidget(site, 0, Qt::AlignLeft);
    links->addWidget(label(QStringLiteral("Windows 10/11-এ পূর্ণ সংস্করণটি ব্যবহার করুন।"), Style::bangla(9.5), "Hint"));
    foot->addLayout(links, 1);
    auto *ok = new QPushButton(QStringLiteral("ঠিক আছে"));
    ok->setObjectName(QStringLiteral("Primary"));
    ok->setFont(Style::bangla(10.5));
    ok->setDefault(true);
    ok->setCursor(Qt::PointingHandCursor);
    connect(ok, &QPushButton::clicked, this, &QDialog::accept);
    foot->addWidget(ok, 0, Qt::AlignBottom);
    root->addLayout(foot);

    connect(layout_, QOverload<int>::of(&QComboBox::currentIndexChanged), this, [this]() {
        if (loading_) return;
        Config::instance().setLayout(layout_->currentData().toString());
        emit changed();
    });
    connect(hotkey_, QOverload<int>::of(&QComboBox::currentIndexChanged), this, [this]() {
        if (loading_) return;
        Config::instance().setHotkey(hotkey_->currentData().toString());
        emit changed();
    });
    auto onToggle = [this](QCheckBox *b, void (Config::*set)(bool)) {
        connect(b, &QCheckBox::toggled, this, [this, set](bool on) {
            if (loading_) return;
            (Config::instance().*set)(on);
            emit changed();
        });
    };
    onToggle(suggest_, &Config::setSuggestions);
    onToggle(bar_, &Config::setShowBar);
    onToggle(startBangla_, &Config::setStartBangla);
    onToggle(autostart_, &Config::setStartWithWindows);

    reload();
    setMinimumWidth(470);
    adjustSize();
}

void SettingsDialog::reload() {
    loading_ = true;
    Config &c = Config::instance();
    layout_->setCurrentIndex(layoutIndex(c.layout()));
    hotkey_->setCurrentIndex(hotkeyIndex(c.hotkey()));
    suggest_->setChecked(c.suggestions());
    bar_->setChecked(c.showBar());
    startBangla_->setChecked(c.startBangla());
    autostart_->setChecked(c.startWithWindows());
    loading_ = false;
}

void SettingsDialog::setStatus(const QString &text) {
    status_->setText(text);
    status_->setVisible(!text.isEmpty());
    adjustSize();
}

}  // namespace Lite
