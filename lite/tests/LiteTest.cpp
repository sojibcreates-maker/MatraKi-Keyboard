/*
 *  MatraKi Keyboard Lite — unit tests
 *  lite-test [data-dir]   (data-dir = prepared Lite data folder; the typing
 *                          tests are skipped without it)
 */
#include "LiteHotkey.h"
#include "LiteLayouts.h"
#ifdef LITE_WITH_ENGINE
#include "LiteTyper.h"
#endif

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <cstdio>

static int failures = 0;
static int checks = 0;
#define CHECK(cond, msg)                                                                 \
    do {                                                                                 \
        ++checks;                                                                        \
        if (!(cond)) {                                                                   \
            ++failures;                                                                  \
            std::fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, qPrintable(msg)); \
        }                                                                                \
    } while (0)

static void testLayouts(const QString &dataDir) {
    const auto &l = Lite::layouts();
    CHECK(l.size() == 5, QStringLiteral("five layouts"));
    CHECK(Lite::layoutIndex(QStringLiteral("nope")) == 0, QStringLiteral("unknown id -> phonetic"));
    CHECK(Lite::layoutById(QStringLiteral("bijoy")).file == QStringLiteral("Bijoy.json"), QStringLiteral("bijoy file"));
    for (const auto &li : l) {
        CHECK(!li.bangla.isEmpty() && !li.english.isEmpty(), li.id);
        if (dataDir.isEmpty()) continue;
        QFile f(QDir(dataDir).filePath(li.file));
        CHECK(f.open(QIODevice::ReadOnly), QStringLiteral("layout file present: ") + li.file);
        const QJsonObject o = QJsonDocument::fromJson(f.readAll()).object();
        const QString type = o.value(QStringLiteral("info")).toObject().value(QStringLiteral("type")).toString();
        CHECK(type == (li.id == QStringLiteral("phonetic") ? QStringLiteral("phonetic") : QStringLiteral("fixed")),
              QStringLiteral("layout type of ") + li.file + QStringLiteral(" = ") + type);
        /* prepare_data.py drops the keyboard pictures (size). */
        const QJsonObject info = o.value(QStringLiteral("info")).toObject().value(QStringLiteral("layout")).toObject();
        CHECK(!info.contains(QStringLiteral("image0")) && !info.contains(QStringLiteral("image1")),
              QStringLiteral("images stripped from ") + li.file);
    }
    if (!dataDir.isEmpty()) {
        for (const char *n : {"dictionary.json", "suffix.json", "autocorrect.json"})
            CHECK(QFileInfo(QDir(dataDir).filePath(QString::fromLatin1(n))).size() > 1000,
                  QStringLiteral("data file ") + QString::fromLatin1(n));
    }
}

static void testHotkeys() {
    using namespace Lite;
    const auto &h = hotkeyChoices();
    CHECK(h.size() == 3, QStringLiteral("three switch-key choices"));
    CHECK(hotkeyIndex(QStringLiteral("x")) == 0, QStringLiteral("default ctrl-space"));
    const auto &cs = h[hotkeyIndex(QStringLiteral("ctrl-space"))].keys;
    CHECK(hotkeyMatches(cs, VkSpace, true, false, false, false), QStringLiteral("Ctrl+Space"));
    CHECK(!hotkeyMatches(cs, VkSpace, false, false, false, false), QStringLiteral("plain Space is typing"));
    CHECK(!hotkeyMatches(cs, VkSpace, true, false, true, false), QStringLiteral("Ctrl+Shift+Space is not the switch"));
    CHECK(!hotkeyMatches(cs, VkSpace, true, false, false, true), QStringLiteral("Win never"));
    const auto &f = h[hotkeyIndex(QStringLiteral("f12"))].keys;
    CHECK(hotkeyMatches(f, VkF12, false, false, false, false), QStringLiteral("F12"));
    CHECK(!hotkeyMatches(f, VkSpace, true, false, false, false), QStringLiteral("F12 choice: Ctrl+Space free"));
    const auto &b = h[hotkeyIndex(QStringLiteral("both"))].keys;
    CHECK(hotkeyMatches(b, VkF12, false, false, false, false) && hotkeyMatches(b, VkSpace, true, false, false, false),
          QStringLiteral("both"));
}

#ifdef LITE_WITH_ENGINE
/* A fake text field: applies the sink's backspaces + text. */
struct Field {
    QString text;
    void apply(int back, const QString &t) {
        text.chop(back);
        text += t;
    }
};

static Lite::KeyEvent ch(char c) {
    Lite::KeyEvent e;
    e.key = (c >= '1' && c <= '9') ? Lite::Key::Digit : Lite::Key::Char;
    e.ch = c;
    e.shift = (c >= 'A' && c <= 'Z');
    e.digit = (c >= '1' && c <= '9') ? c - '0' : 0;
    return e;
}
static Lite::KeyEvent named(Lite::Key k) {
    Lite::KeyEvent e;
    e.key = k;
    return e;
}

/* Type @keys (' ' = Space) and return the field. Keys the typer does not
   consume are "typed by the app" as they are. */
static QString typeKeys(Lite::Typer &t, const QString &keys) {
    Field f;
    t.setSink([&f](int b, const QString &s) { f.apply(b, s); });
    for (const QChar q : keys) {
        const char c = static_cast<char>(q.unicode());
        const Lite::KeyEvent e = c == ' ' ? named(Lite::Key::Space) : c == '\b' ? named(Lite::Key::Backspace) : ch(c);
        if (!t.key(e)) {
            if (c == '\b') f.text.chop(1);
            else f.text += q;
        }
    }
    t.commitSelected();
    t.setSink(nullptr);
    return f.text;
}

static void testTyping(const QString &dataDir) {
    Lite::Typer t;
    CHECK(t.init(dataDir, QStringLiteral("avrophonetic.json")), QStringLiteral("riti init (phonetic)"));
    if (!t.ready()) return;
    QString out = typeKeys(t, QStringLiteral("ami "));
    CHECK(out == QStringLiteral("আমি "), QStringLiteral("phonetic ami -> ") + out);
    out = typeKeys(t, QStringLiteral("bangla "));
    CHECK(out == QStringLiteral("বাংলা "), QStringLiteral("phonetic bangla -> ") + out);
    out = typeKeys(t, QStringLiteral("amar sonar bangla "));
    CHECK(out == QStringLiteral("আমার সোনার বাংলা "), QStringLiteral("phonetic sentence -> ") + out);
    out = typeKeys(t, QStringLiteral("kk\b "));
    CHECK(out == QStringLiteral("ক "), QStringLiteral("phonetic backspace -> ") + out);

    /* list + arrows: Down picks the 2nd candidate, Enter only chooses. */
    {
        Field f;
        t.setSink([&f](int b, const QString &s) { f.apply(b, s); });
        for (char c : std::string("kobi")) t.key(ch(c));
        const QStringList c = t.candidates();
        CHECK(c.size() >= 2, QStringLiteral("kobi has a list: ") + c.join(QLatin1Char(',')));
        if (c.size() >= 2) {
            CHECK(t.key(named(Lite::Key::Down)), QStringLiteral("Down taken with the list"));
            CHECK(f.text == c.at(t.selected()), QStringLiteral("inline follows the highlight"));
            CHECK(t.key(named(Lite::Key::Enter)), QStringLiteral("Enter after arrows is kept"));
            CHECK(!t.composing(), QStringLiteral("word committed"));
        }
        t.setSink(nullptr);
    }
    /* list hidden: Down is not taken. */
    t.setPopupEnabled(false);
    {
        Field f;
        t.setSink([&f](int b, const QString &s) { f.apply(b, s); });
        for (char c : std::string("kobi")) t.key(ch(c));
        CHECK(!t.key(named(Lite::Key::Down)), QStringLiteral("Down passes when the list is off"));
        CHECK(!t.composing(), QStringLiteral("word forgotten on Down"));
        t.setSink(nullptr);
    }
    t.setPopupEnabled(true);

    struct FixedCase { const char *file; const char *keys; const char *expect; };
    const FixedCase cases[] = {
        {"Probhat.json", "k", "ক"},
        {"National_Jatiya.json", "j", "ক"},
        {"Bijoy.json", "j", "ক"},
        {"Unijoy.json", "j", "ক"},
        {"Bijoy.json", "jf", "কা"},
    };
    for (const auto &fc : cases) {
        t.setLayoutFile(QString::fromLatin1(fc.file));
        out = typeKeys(t, QString::fromLatin1(fc.keys));
        CHECK(out == QString::fromUtf8(fc.expect),
              QString::fromLatin1(fc.file) + QStringLiteral(" ") + QString::fromLatin1(fc.keys) + QStringLiteral(" -> ") + out);
    }
    t.setLayoutFile(QStringLiteral("avrophonetic.json"));
    out = typeKeys(t, QStringLiteral("ami "));
    CHECK(out == QStringLiteral("আমি "), QStringLiteral("back to phonetic -> ") + out);
}
#endif

int main(int argc, char **argv) {
    QCoreApplication app(argc, argv);
    const QString dataDir = argc > 1 ? QString::fromLocal8Bit(argv[1]) : QString();
    testLayouts(dataDir);
    testHotkeys();
#ifdef LITE_WITH_ENGINE
    if (!dataDir.isEmpty()) testTyping(dataDir);
    else std::printf("typing tests skipped (no data dir)\n");
#endif
    std::printf("%d checks, %d failures\n", checks, failures);
    return failures == 0 ? 0 : 1;
}
