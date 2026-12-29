/*
 *  MatraKi Keyboard — on-screen keyboard tests (1.6.1)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  osk-test <data dir>: every OSK layout has a legend on all 47 keys in
 *  the normal and the Shift state, the layout files are loadable, and the
 *  theme registry is complete and legible.
 */

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QJsonDocument>
#include <QSet>
#include <cstdio>

#include "../LayoutJson.h"
#include "../OskLayouts.h"
#include "../OskTheme.h"

static int failures = 0;
#define CHECK(cond, ...)                                  \
  do {                                                    \
    if (!(cond)) {                                        \
      ++failures;                                         \
      std::fprintf(stderr, "FAIL %s:%d: ", __FILE__, __LINE__); \
      std::fprintf(stderr, __VA_ARGS__);                  \
      std::fprintf(stderr, "\n");                         \
    }                                                     \
  } while (0)

static void testLayouts(const QString &dataDir) {
  CHECK(LayoutJson::keys().size() == 47, "expected 47 keys, got %d", int(LayoutJson::keys().size()));
  QSet<QString> ids;
  int fixed = 0;
  for (const OskLayouts::Info &info : OskLayouts::builtins()) {
    CHECK(!ids.contains(info.id), "duplicate layout id %s", qPrintable(info.id));
    ids.insert(info.id);
    CHECK(!info.bn.isEmpty() && !info.en.isEmpty(), "layout %s has no name", qPrintable(info.id));
    QJsonObject root;
    if (info.kind == OskLayouts::Kind::Fixed) {
      ++fixed;
      QFile f(QDir(dataDir).filePath(info.file + QStringLiteral(".json")));
      CHECK(f.open(QIODevice::ReadOnly), "layout file %s missing", qPrintable(f.fileName()));
      root = QJsonDocument::fromJson(f.readAll()).object();
      QString why;
      CHECK(LayoutJson::validate(root, &why), "%s not loadable: %s", qPrintable(info.file), qPrintable(why));
      CHECK(!LayoutJson::isPhonetic(root), "%s is not fixed", qPrintable(info.file));
    }
    int bangla = 0;
    for (const LayoutJson::PhysKey &k : LayoutJson::keys()) {
      for (bool shift : {false, true}) {
        const OskLayouts::Glyphs g = OskLayouts::glyphs(info.kind, root, k.normal, k.shifted, shift, false);
        CHECK(!g.big.isEmpty(), "%s: key '%c' %s has no legend", qPrintable(info.id), shift ? k.shifted : k.normal,
              shift ? "shift" : "normal");
        if (g.bigIsBangla) ++bangla;
      }
      /* AltGr never crashes and never leaves the key blank */
      if (info.kind == OskLayouts::Kind::Fixed) {
        const OskLayouts::Glyphs a = OskLayouts::glyphs(info.kind, root, k.normal, k.shifted, false, true);
        CHECK(!a.big.isEmpty(), "%s: AltGr '%c' blank", qPrintable(info.id), k.normal);
      }
    }
    if (info.kind == OskLayouts::Kind::Fixed) CHECK(bangla >= 60, "%s: only %d Bangla legends", qPrintable(info.id), bangla);
    if (info.kind == OskLayouts::Kind::Phonetic) CHECK(bangla >= 60, "phonetic: only %d Bangla legends", bangla);
    if (info.kind == OskLayouts::Kind::English) CHECK(bangla == 0, "english shows Bangla");
  }
  CHECK(fixed == 8, "expected 8 fixed layouts, got %d", fixed);
  for (const char *id : {"phonetic", "Probhat", "National_Jatiya", "Munir_Optima", "Borno", "Avro_Easy", "Bijoy", "Unijoy",
                         "InScript", "english"})
    CHECK(OskLayouts::byId(QString::fromLatin1(id)), "missing layout %s", id);

  /* the active input layout picks the matching OSK layout */
  CHECK(OskLayouts::forActive(QStringLiteral("C:/x/data/Probhat.json"), QStringLiteral("Probhat"), false).id ==
            QLatin1String("Probhat"), "Probhat path not matched");
  CHECK(OskLayouts::forActive(QStringLiteral("/a/avrophonetic.json"), QStringLiteral("Avro Phonetic"), true).id ==
            QLatin1String("phonetic"), "phonetic not matched");
  CHECK(OskLayouts::forActive(QStringLiteral("/u/My_Layout.json"), QStringLiteral("আমার"), false).bn == QStringLiteral("আমার"),
        "custom layout keeps its name");

  /* legends: Probhat k = ক, Shift k = খ shown corner; Bijoy j = ক; phonetic k = ক */
  QFile pf(QDir(dataDir).filePath(QStringLiteral("Probhat.json")));
  pf.open(QIODevice::ReadOnly);
  const QJsonObject probhat = QJsonDocument::fromJson(pf.readAll()).object();
  OskLayouts::Glyphs g = OskLayouts::glyphs(OskLayouts::Kind::Fixed, probhat, 'k', 'K', false, false);
  CHECK(g.big == QStringLiteral("ক") && g.corner == QStringLiteral("খ"), "probhat k: %s / %s", qPrintable(g.big), qPrintable(g.corner));
  g = OskLayouts::glyphs(OskLayouts::Kind::Fixed, probhat, 'k', 'K', true, false);
  CHECK(g.big == QStringLiteral("খ") && g.corner == QStringLiteral("ক"), "probhat shift swaps");
  g = OskLayouts::glyphs(OskLayouts::Kind::Fixed, probhat, '1', '!', false, false);
  CHECK(g.big == QStringLiteral("১"), "probhat digits are Bangla");
  QFile bf(QDir(dataDir).filePath(QStringLiteral("Bijoy.json")));
  bf.open(QIODevice::ReadOnly);
  const QJsonObject bijoy = QJsonDocument::fromJson(bf.readAll()).object();
  g = OskLayouts::glyphs(OskLayouts::Kind::Fixed, bijoy, 'j', 'J', false, false);
  CHECK(g.big == QStringLiteral("ক") && g.corner == QStringLiteral("খ"), "bijoy j: %s / %s", qPrintable(g.big), qPrintable(g.corner));
  g = OskLayouts::glyphs(OskLayouts::Kind::Phonetic, QJsonObject(), 'k', 'K', false, false);
  CHECK(g.big == QStringLiteral("ক") && g.corner == QStringLiteral("k"), "phonetic k");
  CHECK(OskLayouts::visible(QStringLiteral("\u200c")) == QLatin1String("ZWNJ"), "ZWNJ visible");
}

static void testThemes() {
  const QList<OskTheme::Theme> &all = OskTheme::all();
  CHECK(all.size() >= 15, "only %d themes", int(all.size()));
  QSet<QString> ids;
  int perGroup[4] = {0, 0, 0, 0};
  for (const OskTheme::Theme &t : all) {
    const QString id = QString::fromLatin1(t.id);
    CHECK(!ids.contains(id), "duplicate theme %s", t.id);
    ids.insert(id);
    CHECK(id != QLatin1String("auto"), "'auto' is reserved");
    CHECK(QString::fromUtf8(t.bn).size() > 1 && QString::fromLatin1(t.en).size() > 1, "theme %s unnamed", t.id);
    perGroup[int(t.group)]++;
    CHECK(&OskTheme::byId(id) == &t, "byId(%s)", t.id);
    const qreal text = OskTheme::worstOn(t, t.text, t.key);
    const qreal alt = OskTheme::worstOn(t, t.text, t.keyAlt);
    const qreal sub = OskTheme::worstOn(t, t.sub, t.key);
    const qreal acc = OskTheme::contrast(t.onAccent, t.accent);
    const qreal head = OskTheme::contrast(t.head, OskTheme::over(t.bgTop, 0xFFFFFFFF));
    CHECK(text >= 4.5, "%s: legend contrast %.2f", t.id, text);
    CHECK(alt >= 4.5, "%s: action-key contrast %.2f", t.id, alt);
    CHECK(sub >= 3.0, "%s: Shift legend contrast %.2f", t.id, sub);
    CHECK(acc >= 3.0, "%s: accent legend contrast %.2f", t.id, acc);
    CHECK(head >= 4.5, "%s: title contrast %.2f", t.id, head);
  }
  for (int gi = 0; gi < 4; ++gi) CHECK(perGroup[gi] >= 3, "group %d has %d themes", gi, perGroup[gi]);
  CHECK(QString::fromLatin1(OskTheme::byId(QStringLiteral("auto"), false).id) == QLatin1String("clean"), "auto light");
  CHECK(QString::fromLatin1(OskTheme::byId(QStringLiteral("auto"), true).id) == QLatin1String("onyx"), "auto dark");
  CHECK(QString::fromLatin1(OskTheme::byId(QStringLiteral("nope"), false).id) == QLatin1String("clean"), "unknown id");
  for (const char *need : {"clean", "paper", "mint", "sky", "lavender", "rose", "sunset", "ocean", "forest", "onyx", "amoled",
                           "midnight", "graphite", "neon", "retro"})
    CHECK(ids.contains(QString::fromLatin1(need)), "missing theme %s", need);
  CHECK(OskTheme::shapes().size() == 4, "4 key shapes");
  CHECK(OskTheme::shapeFromId(QStringLiteral("cut"), OskTheme::Shape::Rounded) == OskTheme::Shape::Cut, "cut id");
  CHECK(OskTheme::shapeFromId(QString(), OskTheme::Shape::Pill) == OskTheme::Shape::Pill, "empty shape = theme's");
  CHECK(OskTheme::shapeId(OskTheme::Shape::Flat) == QLatin1String("flat"), "flat id");
}

int main(int argc, char **argv) {
  QCoreApplication app(argc, argv);
  const QString data = argc > 1 ? QString::fromLocal8Bit(argv[1]) : QStringLiteral("data");
  testLayouts(data);
  testThemes();
  if (failures) {
    std::fprintf(stderr, "%d failure(s)\n", failures);
    return 1;
  }
  std::printf("osk-test: all checks passed\n");
  return 0;
}
