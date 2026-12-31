/*
 *  MatraKi Keyboard Lite — Bangla typing for Windows 7 SP1 / 8 / 8.1
 *  Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
 *
 *  MatraKiLite.exe                 normal start (tray + top bar)
 *  MatraKiLite.exe --autostart     started with Windows
 *  MatraKiLite.exe --selftest F    type test words through the engine, write F
 *  MatraKiLite.exe --smoke F [s]   start normally, write status to F, quit after s
 *  MATRAKI_LITE_SHOTS=dir          render the interface to dir/*.png and quit
 */
#include "LiteApp.h"
#include "LiteBar.h"
#include "LiteConfig.h"
#include "LiteEngine.h"
#include "LiteLayouts.h"
#include "LitePopup.h"
#include "LiteSettings.h"
#include "LiteStyle.h"

#include <QApplication>

#include "../../src/frontend/MatraKiSplash.h"
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QLockFile>
#include <QMenu>
#include <QMessageBox>
#include <QPainter>
#include <QScreen>
#include <QTextStream>
#include <QTimer>
#include <cstdio>

#ifdef _WIN32
#include <windows.h>
#endif

static QString dataDir() { return QDir(QCoreApplication::applicationDirPath()).filePath(QStringLiteral("data")); }

static void writeFile(const QString &path, const QString &text) {
    QFile f(path);
    if (f.open(QIODevice::WriteOnly | QIODevice::Truncate)) f.write(text.toUtf8());
}

static QString windowsVersion() {
#ifdef _WIN32
    /* RtlGetVersion tells the truth on 8.1/10 (GetVersionEx is shimmed). */
    typedef LONG(WINAPI * RtlGetVersionFn)(OSVERSIONINFOW *);
    OSVERSIONINFOW vi{};
    vi.dwOSVersionInfoSize = sizeof(vi);
    if (HMODULE ntdll = GetModuleHandleW(L"ntdll.dll")) {
        if (auto fn = reinterpret_cast<RtlGetVersionFn>(GetProcAddress(ntdll, "RtlGetVersion"))) fn(&vi);
    }
    return QStringLiteral("%1.%2.%3").arg(vi.dwMajorVersion).arg(vi.dwMinorVersion).arg(vi.dwBuildNumber);
#else
    return QStringLiteral("n/a");
#endif
}

/* --selftest: every layout through the real engine and data folder. */
static int selfTest(const QString &out) {
    struct Case { const char *layout; const char *keys; const char *expect; };
    const Case cases[] = {
        {"avrophonetic.json", "ami ", "আমি "},
        {"avrophonetic.json", "amar sonar bangla ", "আমার সোনার বাংলা "},
        {"Probhat.json", "k", "ক"},
        {"National_Jatiya.json", "j", "ক"},
        {"Bijoy.json", "jf", "কা"},
        {"Unijoy.json", "j", "ক"},
    };
    QString log;
    QTextStream ts(&log);
    ts << "MatraKi Lite " << LITE_VERSION << " selftest, Windows " << windowsVersion() << "\n";
    ts << "data: " << dataDir() << "\n";
    int fails = 0;
    for (const Case &c : cases) {
        bool ok = false;
        const QString got = Lite::Engine::selfType(dataDir(), QString::fromLatin1(c.layout), QString::fromLatin1(c.keys), &ok);
        const bool pass = ok && got == QString::fromUtf8(c.expect);
        if (!pass) ++fails;
        ts << (pass ? "PASS " : "FAIL ") << c.layout << " '" << c.keys << "' -> '" << got << "'"
           << (ok ? "" : " (engine did not start)") << "\n";
    }
    ts << (fails ? "FAILED" : "ALL PASSED") << "\n";
    ts.flush();
    writeFile(out, log);
    std::fputs(log.toUtf8().constData(), stdout);
    return fails ? 1 : 0;
}

/* ---- screenshots ------------------------------------------------------ */
static QImage onCanvas(const QPixmap &pm, int pad = 24) {
    const qreal dpr = pm.devicePixelRatio();
    const QSize sz = (QSizeF(pm.size()) / dpr).toSize() + QSize(2 * pad, 2 * pad);
    QImage img(sz * dpr, QImage::Format_ARGB32_Premultiplied);
    img.setDevicePixelRatio(dpr);
    img.fill(QColor(0xEE, 0xF1, 0xF5));
    QPainter p(&img);
    p.drawPixmap(pad, pad, pm);
    return img;
}

static void save(const QString &dir, const QString &name, const QPixmap &pm) {
    onCanvas(pm).save(QDir(dir).filePath(name + QStringLiteral(".png")));
}

static int shots(const QString &dir) {
    QDir().mkpath(dir);
    const QString sfx = qEnvironmentVariable("MATRAKI_LITE_SHOTS_SUFFIX");
    Lite::App app(dataDir());
    Lite::Bar *bar = app.bar();
    app.refresh();
    Lite::Config::instance().setLayout(QStringLiteral("phonetic"));
    bar->setState(true, QStringLiteral("phonetic"));
    bar->adjustSize();
    save(dir, QStringLiteral("bar-bangla") + sfx, bar->grab());
    bar->setState(false, QStringLiteral("phonetic"));
    save(dir, QStringLiteral("bar-english") + sfx, bar->grab());
    bar->setState(true, QStringLiteral("bijoy"));
    save(dir, QStringLiteral("bar-bijoy") + sfx, bar->grab());
    bar->setState(true, QStringLiteral("phonetic"));

    /* the bar with its layout menu open below it */
    {
        QMenu *m = bar->layoutMenu();
        m->popup(QPoint(0, 0));
        QApplication::processEvents();
        std::printf("layout menu size %dx%d hint %dx%d\n", m->width(), m->height(), m->sizeHint().width(), m->sizeHint().height());
        const QPixmap b = bar->grab(), mp = m->grab();
        const qreal dpr = b.devicePixelRatio();
        const QSize bs = (QSizeF(b.size()) / dpr).toSize(), ms = (QSizeF(mp.size()) / dpr).toSize();
        QPixmap all(QSize(qMax(bs.width(), 60 + ms.width()), bs.height() + 4 + ms.height()) * dpr);
        all.setDevicePixelRatio(dpr);
        all.fill(Qt::transparent);
        QPainter p(&all);
        p.drawPixmap(0, 0, b);
        p.drawPixmap(60, bs.height() + 4, mp);
        p.end();
        m->hide();
        save(dir, QStringLiteral("bar-layout-menu") + sfx, all);
    }
    {
        QMenu *m = app.trayMenu();
        m->popup(QPoint(0, 0));
        QApplication::processEvents();
        save(dir, QStringLiteral("tray-menu") + sfx, m->grab());
        m->hide();
    }
    {
        Lite::SettingsDialog *s = app.settings();
        s->reload();
        s->ensurePolished();
        s->adjustSize();
        save(dir, QStringLiteral("settings") + sfx, s->grab());
        s->setStatus(QStringLiteral("বাংলা টাইপ চালু হয়নি: engine data not found in C:\\…\\data"));
        save(dir, QStringLiteral("settings-error") + sfx, s->grab());
        s->setStatus(QString());
    }
    {
        Lite::Popup pop;
        pop.setContent(QStringLiteral("kobi"),
                       {QStringLiteral("কবি"), QStringLiteral("কবী"), QStringLiteral("কোবি"), QStringLiteral("kobi")}, 0);
        save(dir, QStringLiteral("popup") + sfx, pop.grab());
        pop.setContent(QStringLiteral("bangla"), {QStringLiteral("বাংলা"), QStringLiteral("বাঙলা"), QStringLiteral("bangla")}, 1);
        save(dir, QStringLiteral("popup-second") + sfx, pop.grab());
    }
    for (bool bn : {true, false}) {
        const QIcon ic = Lite::Style::trayIcon(bn);
        QPixmap row(QSize(16 + 24 + 32 + 48 + 40, 48));
        row.fill(Qt::transparent);
        QPainter p(&row);
        int x = 0;
        for (int s : {16, 24, 32, 48}) {
            p.drawPixmap(x, 48 - s, ic.pixmap(s, s));
            x += s + 10;
        }
        p.end();
        save(dir, QStringLiteral("tray-icon-") + (bn ? QStringLiteral("bangla") : QStringLiteral("english")) + sfx, row);
    }
    std::printf("shots written to %s\n", qPrintable(dir));
    return 0;
}

int main(int argc, char **argv) {
    QStringList args;
    for (int i = 0; i < argc; ++i) args << QString::fromLocal8Bit(argv[i]);

    if (args.size() >= 3 && args[1] == QStringLiteral("--selftest")) {
        QCoreApplication core(argc, argv);
        return selfTest(args[2]);
    }

    QCoreApplication::setAttribute(Qt::AA_EnableHighDpiScaling);
    QCoreApplication::setAttribute(Qt::AA_UseHighDpiPixmaps);
    QCoreApplication::setAttribute(Qt::AA_DisableWindowContextHelpButton);
    QApplication app(argc, argv);
    app.setApplicationName(QStringLiteral("MatraKi Lite"));
    app.setApplicationVersion(QStringLiteral(LITE_VERSION));
    app.setQuitOnLastWindowClosed(false);
    Lite::Style::apply(app);
    app.setWindowIcon(Lite::Style::appIcon());

    const QString shotDir = qEnvironmentVariable("MATRAKI_LITE_SHOTS");
    if (!shotDir.isEmpty()) return shots(shotDir);

    /* one copy per user session */
    QLockFile lock(QDir::temp().filePath(QStringLiteral("matraki-lite.lock")));
    lock.setStaleLockTime(0);
    if (!lock.tryLock(200)) {
        if (!args.contains(QStringLiteral("--autostart")) && !args.contains(QStringLiteral("--smoke")))
            QMessageBox::information(nullptr, QStringLiteral("মাত্রা-কী লাইট"),
                                     QStringLiteral("মাত্রা-কী লাইট আগেই চালু আছে — টাস্কবারের ঘড়ির পাশে আইকনটি দেখুন।"));
        return 0;
    }

    Lite::App lite(dataDir());
    const bool typing = lite.start(args.contains(QStringLiteral("--autostart")));
    if (!typing) lite.showSettings();
    /* 1.1: the shapla logo animation once per start (not at login / --smoke);
       the hook and the bar are already running underneath. */
    const QString org = QStringLiteral("MatraKi"), appName = QStringLiteral("MatraKi Lite");
    if (MatraKiSplash::shouldShow(args, org, appName)) MatraKiSplash::start(MatraKiSplash::reducedMotion(org, appName));

    const int smokeAt = args.indexOf(QStringLiteral("--smoke"));
    if (smokeAt > 0 && smokeAt + 1 < args.size()) {
        const QString out = args[smokeAt + 1];
        const int secs = smokeAt + 2 < args.size() ? args[smokeAt + 2].toInt() : 8;
        QTimer::singleShot(qMax(2, secs) * 1000, &app, [&lite, out, typing]() {
            QString s;
            QTextStream ts(&s);
            ts << "MatraKi Lite " << LITE_VERSION << " smoke, Windows " << windowsVersion() << "\n";
            ts << "typing engine + hook: " << (typing ? "OK" : "FAILED") << "\n";
            ts << "error: " << Lite::Engine::instance().lastError() << "\n";
            ts << "bar visible: " << (lite.bar()->isVisible() ? "yes" : "no") << " at " << lite.bar()->pos().x() << ","
               << lite.bar()->pos().y() << " size " << lite.bar()->width() << "x" << lite.bar()->height() << "\n";
            ts << "bangla mode: " << (Lite::Engine::instance().bangla() ? "yes" : "no") << "\n";
            ts << "splash reduced motion (system): "
               << (MatraKiSplash::reducedMotion(QStringLiteral("MatraKi"), QStringLiteral("MatraKi Lite")) ? "yes" : "no") << "\n";
            ts << "screen dpr: " << (QGuiApplication::primaryScreen() ? QGuiApplication::primaryScreen()->devicePixelRatio() : 0)
               << "\n";
            ts.flush();
            writeFile(out, s);
            const QString base = QFileInfo(out).absolutePath();
            lite.bar()->grab().save(QDir(base).filePath(QStringLiteral("smoke-bar.png")));
            MatraKiSplash::renderFrame(360, 2.6).save(QDir(base).filePath(QStringLiteral("smoke-splash.png")));
            MatraKiSplash::renderFrame(360, 4.5).save(QDir(base).filePath(QStringLiteral("smoke-splash-end.png")));
            Lite::SettingsDialog *set = lite.settings();
            set->reload();
            set->show();
            QTimer::singleShot(800, &lite, [&lite, set, base]() {
                set->grab().save(QDir(base).filePath(QStringLiteral("smoke-settings.png")));
                lite.quit();
            });
        });
    }
    return app.exec();
}
