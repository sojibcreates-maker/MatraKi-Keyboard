/*
 *  MatraKi Keyboard Lite — word composition on top of the riti engine
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 *
 *  Platform neutral: it gets keys already decoded (a printable ASCII
 *  character or a named key) and writes into the target app through a
 *  sink (backspaces + text). On Windows the sink is SendInput; the unit
 *  test and the --selftest switch use a string buffer.
 */
#ifndef MATRAKI_LITE_TYPER_H
#define MATRAKI_LITE_TYPER_H

#include <QString>
#include <QStringList>
#include <functional>
#include <string>
#include <vector>

struct RitiContext;

namespace Lite {

enum class Key { Char, Space, Enter, Tab, Backspace, Escape, Up, Down, Digit, Break, Other };

struct KeyEvent {
    Key key = Key::Other;
    char ch = 0;        // Key::Char: printable ASCII 0x21..0x7E
    bool shift = false;
    int digit = 0;      // Key::Digit: 1..9 (the char is in ch as well)
};

class Typer {
public:
    /* @backspaces to delete before @text; "\n" in text means Enter. */
    using Sink = std::function<void(int backspaces, const QString &text)>;

    Typer();
    ~Typer();
    Typer(const Typer &) = delete;
    Typer &operator=(const Typer &) = delete;

    /* @dataDir holds dictionary.json, suffix.json, autocorrect.json and the
       layout files. Returns false when the folder or layout is missing. */
    bool init(const QString &dataDir, const QString &layoutFile);
    bool ready() const { return ctx_ != nullptr; }
    void setLayoutFile(const QString &layoutFile);
    void setSink(Sink s) { sink_ = std::move(s); }
    /* With the list hidden, arrows / numbers are never taken. */
    void setPopupEnabled(bool on) { popup_ = on; }
    bool popupEnabled() const { return popup_; }
    /* Called after every change of preedit / list (show or hide popup). */
    void setChangedCallback(std::function<void()> cb) { changed_ = std::move(cb); }

    /* Returns true when the key is consumed (the app must not see it). */
    bool key(const KeyEvent &e);

    bool composing() const;
    QString preedit() const { return typed_; }
    QStringList candidates() const;
    int selected() const { return selected_; }
    std::string rawInput() const { return raw_; }

    /* Forget the word; what was typed stays in the app as it is. */
    void forget();
    /* Commit the highlighted candidate (layout switch, mode switch). */
    void commitSelected();
    /* Commit candidate @index (click on the list). */
    void pick(int index);

private:
    struct Res {
        bool handled = false;
        std::vector<std::string> cands;
        int sel = 0;
    };
    Res fromSuggestion(void *sugg);
    void apply(const Res &r);
    bool replaceTyped(const std::string &utf8);
    bool commit(int index);
    void notify();

    RitiContext *ctx_ = nullptr;
    std::string dataDir_;
    std::string layoutFile_;
    std::string raw_;
    QString typed_;  // what Lite has typed into the app for this word (UTF-16)
    std::vector<std::string> cands_;
    int selected_ = -1;
    bool navigated_ = false;
    bool popup_ = true;
    Sink sink_;
    std::function<void()> changed_;
};

}  // namespace Lite

#endif
