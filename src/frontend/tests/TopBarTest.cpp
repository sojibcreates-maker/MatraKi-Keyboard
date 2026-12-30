/*
 *  MatraKi Keyboard — top bar settings tests (1.6.2)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  topbar-test: the floating bar's settings survive a save / load (also
 *  per display scale), bad stored values are repaired, the 1.6.0 mode is
 *  migrated, the button list parser is strict, and the bar's themes come
 *  from the on-screen keyboard registry with readable colours.
 */
#include <QCoreApplication>
#include <QDir>
#include <QSettings>
#include <QTemporaryDir>
#include <cstdio>

#include "../TopBarConfig.h"

static int failures = 0;
#define CHECK(cond, ...)                                        \
  do {                                                          \
    if (!(cond)) {                                              \
      ++failures;                                               \
      std::fprintf(stderr, "FAIL %s:%d: ", __FILE__, __LINE__); \
      std::fprintf(stderr, __VA_ARGS__);                        \
      std::fprintf(stderr, "\n");                               \
    }                                                           \
  } while (0)

using namespace TopBarConfig;

static void testSizes() {
  CHECK(sizes().size() == 5, "expected 5 size presets, got %d", int(sizes().size()));
  int last = 0;
  for (const SizePreset &s : sizes()) {
    CHECK(s.height > last, "sizes must grow: %s", s.id);
    last = s.height;
    CHECK(QString::fromUtf8(s.bn).size() > 1 && QString::fromLatin1(s.en).size() > 3, "size %s has no names", s.id);
  }
  CHECK(sizes().first().height == 22 && sizes().last().height == 48, "range 22..48");
  CHECK(defaultSize() == QLatin1String("sparrow") && sizeById(defaultSize()).height == 26, "default is the 26 px bar");
  CHECK(QString::fromLatin1(sizeById(QStringLiteral("nope")).id) == defaultSize(), "unknown size falls back to default");
}

static void testItems() {
  const QList<Item> d = defaultItems();
  CHECK(d.size() == itemInfos().size(), "default list complete");
  CHECK(parseItems(serializeItems(d)) == d, "round trip of the default list");
  QList<Item> p = parseItems(QStringLiteral("menu:hide,bogus:pin,close:pin,close:hover,voice:hover"));
  CHECK(p.first().id == QLatin1String("menu") && p.first().show == Show::Pinned, "menu first and never hidden");
  CHECK(p.at(1).id == QLatin1String("close") && p.at(1).show == Show::Pinned, "first duplicate wins");
  CHECK(p.at(2).id == QLatin1String("voice") && p.at(2).show == Show::Hover, "voice kept as hover");
  CHECK(p.size() == itemInfos().size(), "missing items appended (%d)", int(p.size()));
  for (const Item &i : p) CHECK(i.id != QLatin1String("bogus"), "unknown id dropped");
  CHECK(parseItems(QString()) == d, "empty = default");
}

static void testPersistence(const QString &dir) {
  QSettings s(QDir(dir).filePath(QStringLiteral("a.ini")), QSettings::IniFormat);
  CHECK(load(s) == Config(), "fresh store = defaults");
  Config c;
  c.size = QStringLiteral("cat");
  c.items = parseItems(QStringLiteral("menu:pin,mode:pin,osk:pin,voice:hover,clip:hide"));
  c.labels = true;
  c.mode = QStringLiteral("autohide");
  c.dock = QStringLiteral("right");
  c.locked = true;
  c.opacity = 72;
  c.radius = 16;
  c.spacing = 6;
  c.openDelay = 250;
  c.closeDelay = 2400;
  c.onTop = false;
  c.showLayoutName = false;
  c.indicator = QStringLiteral("letter");
  c.theme = QStringLiteral("rose");
  c.accent = QStringLiteral("#e8590c");
  save(s, c, 100);
  s.sync();
  QSettings s2(QDir(dir).filePath(QStringLiteral("a.ini")), QSettings::IniFormat);
  const Config back = load(s2, 100);
  CHECK(back == c, "every option survives save + load");
  CHECK(back.vertical(), "right dock is vertical");

  /* per display scale */
  Config d;
  save(s2, d, 100);                 // sparrow at 100 % (and the default)
  d.size = QStringLiteral("elephant");
  save(s2, d, 150);                 // elephant at 150 %
  CHECK(load(s2, 100).size == QLatin1String("sparrow"), "100 %% keeps its size");
  CHECK(load(s2, 150).size == QLatin1String("elephant"), "150 %% remembers its own size");
  CHECK(load(s2, 125).size == QLatin1String("cat"), "unseen scale uses the first saved default (%s)", qPrintable(load(s2, 125).size));
  d.sizePerDpi = false;
  d.size = QStringLiteral("deer");
  save(s2, d, 150);
  CHECK(load(s2, 150).size == QLatin1String("deer") && load(s2, 100).size == QLatin1String("deer"), "one size for all scales when off");

  /* repairs + migration */
  QSettings s3(QDir(dir).filePath(QStringLiteral("b.ini")), QSettings::IniFormat);
  s3.setValue(QStringLiteral("ui/topbarMode"), QStringLiteral("full"));
  s3.setValue(QStringLiteral("topbar/opacity"), 5);
  s3.setValue(QStringLiteral("topbar/radius"), 99);
  s3.setValue(QStringLiteral("topbar/closeDelay"), 10);
  s3.setValue(QStringLiteral("topbar/dock"), QStringLiteral("middle"));
  s3.setValue(QStringLiteral("topbar/indicator"), QStringLiteral("flag"));
  s3.setValue(QStringLiteral("topbar/accent"), QStringLiteral("not-a-colour"));
  s3.setValue(QStringLiteral("topbar/size"), QStringLiteral("giant"));
  const Config r = load(s3);
  CHECK(r.mode == QLatin1String("full"), "1.6.0 'full' toolbar migrated");
  CHECK(r.opacity == 40 && r.radius == 24 && r.closeDelay == 200, "numbers clamped (%d %d %d)", r.opacity, r.radius, r.closeDelay);
  CHECK(r.dock == QLatin1String("float") && r.indicator == QLatin1String("pill"), "unknown choices reset");
  CHECK(r.accent.isEmpty() && r.size == defaultSize(), "bad accent / size cleared");
  save(s3, r);
  CHECK(s3.value(QStringLiteral("ui/topbarMode")).toString() == QLatin1String("full"), "old key kept in step for 1.6.0/1.6.1");
}

static void testThemes() {
  CHECK(OskTheme::all().size() >= 15, "at least 15 registry themes (%d)", int(OskTheme::all().size()));
  for (const char *need : {"clean", "paper", "mint", "sky", "lavender", "onyx", "amoled", "midnight", "graphite", "sunset", "neon",
                           "retro", "candy", "rose", "ocean", "forest", "starry"})
    CHECK(knownTheme(QString::fromLatin1(need)), "theme %s offered", need);
  for (const QString &sp : specialThemes()) CHECK(knownTheme(sp) && !themeLabel(sp).isEmpty(), "special %s", qPrintable(sp));
  CHECK(resolveTheme(QStringLiteral("classic"), QStringLiteral("rose"), false) == nullptr, "classic = app palette");
  CHECK(resolveTheme(QStringLiteral("bogus"), QString(), false) == nullptr, "unknown = classic");
  CHECK(resolveTheme(QStringLiteral("osk"), QStringLiteral("rose"), false) == &OskTheme::byId(QStringLiteral("rose")), "same as OSK");
  CHECK(QLatin1String(resolveTheme(QStringLiteral("auto"), QString(), true)->id) == QLatin1String("onyx"), "auto dark = Onyx");
  CHECK(QLatin1String(resolveTheme(QStringLiteral("auto"), QString(), false)->id) == QLatin1String("clean"), "auto light = Clean");
  CHECK(QLatin1String(resolveTheme(QStringLiteral("osk"), QStringLiteral("auto"), true)->id) == QLatin1String("onyx"), "OSK auto follows mode");
  for (const OskTheme::Theme &t : OskTheme::all()) {
    const Colors c = colorsFor(t);
    const qreal fg = OskTheme::worstOn(t, c.fg, c.wash);
    CHECK(fg >= 4.5, "%s: icons %.2f:1 on the bar", t.id, fg);
    const qreal chip = OskTheme::worstOn(t, c.chipText, c.chip);
    CHECK(chip >= 4.5, "%s: layout chip text %.2f:1", t.id, chip);
    const qreal pill = OskTheme::contrast(c.onAccent | 0xFF000000, c.accent | 0xFF000000);
    CHECK(pill >= 3.0, "%s: Bangla pill %.2f:1", t.id, pill);
    for (const char *acc : {"#FFD43B", "#1F6FEB", "#E8590C", "#111111", "#F8F9FA"}) {
      const Colors cc = colorsFor(t, QString::fromLatin1(acc));
      const qreal v = OskTheme::contrast(cc.onAccent | 0xFF000000, cc.accent | 0xFF000000);
      CHECK(v >= 4.5, "%s + accent %s: pill text %.2f:1", t.id, acc, v);
    }
  }
}

int main(int argc, char **argv) {
  QCoreApplication app(argc, argv);
  QTemporaryDir tmp;
  testSizes();
  testItems();
  testPersistence(tmp.path());
  testThemes();
  if (failures) {
    std::fprintf(stderr, "%d check(s) failed\n", failures);
    return 1;
  }
  std::printf("topbar-test: all checks passed\n");
  return 0;
}
