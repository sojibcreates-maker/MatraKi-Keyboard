/*
 *  MatraKi Keyboard — floating top bar settings (1.6.2)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Plain data + QSettings only (no widgets), so the ctest can check the
 *  persistence and the theme registry use without a GUI. Stored under
 *  topbar/* in the app's QSettings store.
 */
#ifndef MATRAKI_TOPBAR_CONFIG_H
#define MATRAKI_TOPBAR_CONFIG_H

#include <QColor>
#include <initializer_list>
#include <QList>
#include <QSettings>
#include <QString>
#include <QStringList>

#include "OskTheme.h"

namespace TopBarConfig {

/* ---- sizes: five named presets (animals, small to big) ------------- */
struct SizePreset {
  const char *id;
  const char *bn;   // Bangla name shown on the card
  const char *en;   // short English (tooltip)
  int height;       // bar height in px at 100 % display scaling
};
inline const QList<SizePreset> &sizes() {
  static const QList<SizePreset> list = {
      {"ant", "পিঁপড়ে", "Ant — extra small", 22},
      {"sparrow", "চড়ুই", "Sparrow — default", 26},
      {"cat", "বিড়াল", "Cat — large", 32},
      {"deer", "হরিণ", "Deer — larger", 40},
      {"elephant", "হাতি", "Elephant — very large", 48},
  };
  return list;
}
inline QString defaultSize() { return QStringLiteral("sparrow"); }
inline const SizePreset &sizeById(const QString &id) {
  for (const SizePreset &s : sizes())
    if (id == QLatin1String(s.id)) return s;
  return sizes().at(1);
}

/* ---- buttons ------------------------------------------------------- */
enum class Show { Pinned, Hover, Hidden };
struct Item {
  QString id;
  Show show = Show::Pinned;
  bool operator==(const Item &o) const { return id == o.id && show == o.show; }
};
struct ItemInfo {
  const char *id;
  const char *bn;   // label (icon + text mode, settings list)
  Show def;
};
/* Default order = the 1.6.0 compact bar: mic · language · [hover tools] · menu. */
inline const QList<ItemInfo> &itemInfos() {
  static const QList<ItemInfo> list = {
      {"voice", "মাইক", Show::Pinned},       {"mode", "বাংলা/English", Show::Pinned},
      {"layout", "লেআউট", Show::Hover},      {"pause", "বিরতি", Show::Hover},
      {"clip", "ক্লিপবোর্ড", Show::Hover},    {"osk", "কীবোর্ড", Show::Hover},
      {"notes", "নোটপ্যাড", Show::Hover},     {"settings", "সেটিংস", Show::Hover},
      {"close", "বন্ধ", Show::Hover},         {"menu", "মেনু", Show::Pinned},
  };
  return list;
}
inline QString itemLabel(const QString &id) {
  for (const ItemInfo &i : itemInfos())
    if (id == QLatin1String(i.id)) return QString::fromUtf8(i.bn);
  return id;
}
inline QList<Item> defaultItems() {
  QList<Item> out;
  for (const ItemInfo &i : itemInfos()) out.append(Item{QString::fromLatin1(i.id), i.def});
  return out;
}
inline QString showId(Show s) {
  return s == Show::Pinned ? QStringLiteral("pin") : s == Show::Hover ? QStringLiteral("hover") : QStringLiteral("hide");
}
inline QString serializeItems(const QList<Item> &items) {
  QStringList parts;
  for (const Item &i : items) parts << i.id + QLatin1Char(':') + showId(i.show);
  return parts.join(QLatin1Char(','));
}
/* Unknown ids are dropped, duplicates ignored, missing ones appended with
   their default; the menu (drag handle) can never be hidden. */
inline QList<Item> parseItems(const QString &text) {
  QList<Item> out;
  QStringList seen;
  for (const QString &part : text.split(QLatin1Char(','), Qt::SkipEmptyParts)) {
    const QString id = part.section(QLatin1Char(':'), 0, 0).trimmed();
    const QString st = part.section(QLatin1Char(':'), 1, 1).trimmed();
    bool known = false;
    for (const ItemInfo &i : itemInfos()) known = known || id == QLatin1String(i.id);
    if (!known || seen.contains(id)) continue;
    seen << id;
    Item it{id, st == QLatin1String("hover") ? Show::Hover : st == QLatin1String("hide") ? Show::Hidden : Show::Pinned};
    out.append(it);
  }
  for (const ItemInfo &i : itemInfos()) {
    if (!seen.contains(QString::fromLatin1(i.id))) out.append(Item{QString::fromLatin1(i.id), i.def});
  }
  for (Item &i : out)
    if (i.id == QLatin1String("menu") && i.show == Show::Hidden) i.show = Show::Pinned;
  return out;
}

/* ---- the whole configuration --------------------------------------- */
struct Config {
  QString size = defaultSize();
  bool sizePerDpi = true;          // remember the size per display scale
  QList<Item> items = defaultItems();
  bool labels = false;             // icon + text
  QString mode = QStringLiteral("compact");   // compact | full | autohide
  QString dock = QStringLiteral("float");     // float | top | bottom | left | right
  bool locked = false;
  int opacity = 100;               // 40–100 %
  int radius = 8;                  // 0–24 px (at the default size)
  int spacing = 2;                 // 0–10 px between buttons
  int openDelay = 0;               // ms before the hover tools open
  int closeDelay = 1000;           // ms before they close again
  bool onTop = true;
  bool showLayoutName = true;
  QString indicator = QStringLiteral("pill");  // pill | short | letter | dot
  QString theme = QStringLiteral("classic");   // classic | osk | auto | OskTheme id
  QString accent;                  // custom accent ("" = the theme's)
  bool operator==(const Config &o) const {
    return size == o.size && sizePerDpi == o.sizePerDpi && items == o.items && labels == o.labels && mode == o.mode &&
           dock == o.dock && locked == o.locked && opacity == o.opacity && radius == o.radius && spacing == o.spacing &&
           openDelay == o.openDelay && closeDelay == o.closeDelay && onTop == o.onTop &&
           showLayoutName == o.showLayoutName && indicator == o.indicator && theme == o.theme && accent == o.accent;
  }
  bool operator!=(const Config &o) const { return !(*this == o); }
  bool vertical() const { return dock == QLatin1String("left") || dock == QLatin1String("right"); }
};

inline QStringList modes() { return {QStringLiteral("compact"), QStringLiteral("full"), QStringLiteral("autohide")}; }
inline QString modeLabel(const QString &m) {
  if (m == QLatin1String("full")) return QStringLiteral("সবসময় পুরো খোলা");
  if (m == QLatin1String("autohide")) return QStringLiteral("কিনারায় লুকায় (অটো-হাইড)");
  return QStringLiteral("কমপ্যাক্ট (হোভারে খোলে)");
}
inline QStringList docks() {
  return {QStringLiteral("float"), QStringLiteral("top"), QStringLiteral("bottom"), QStringLiteral("left"), QStringLiteral("right")};
}
inline QString dockLabel(const QString &d) {
  if (d == QLatin1String("top")) return QStringLiteral("স্ক্রিনের উপরে আটকানো");
  if (d == QLatin1String("bottom")) return QStringLiteral("স্ক্রিনের নিচে আটকানো");
  if (d == QLatin1String("left")) return QStringLiteral("বাঁ কিনারায় (খাড়া)");
  if (d == QLatin1String("right")) return QStringLiteral("ডান কিনারায় (খাড়া)");
  return QStringLiteral("ভাসমান (যেখানে খুশি)");
}
inline QStringList indicators() {
  return {QStringLiteral("pill"), QStringLiteral("short"), QStringLiteral("letter"), QStringLiteral("dot")};
}
inline QString indicatorLabel(const QString &i) {
  if (i == QLatin1String("short")) return QStringLiteral("ছোট: বাং / EN");
  if (i == QLatin1String("letter")) return QStringLiteral("অক্ষর: অ / A");
  if (i == QLatin1String("dot")) return QStringLiteral("শুধু রঙের ফোঁটা");
  return QStringLiteral("পিল: বাংলা / English");
}

inline QString dpiKey(int dpiPercent) { return QStringLiteral("topbar/size@%1").arg(dpiPercent); }

inline Config load(QSettings &s, int dpiPercent = 100) {
  Config c;
  const Config d;
  c.sizePerDpi = s.value(QStringLiteral("topbar/sizePerDpi"), d.sizePerDpi).toBool();
  QString sz = s.value(QStringLiteral("topbar/size"), d.size).toString();
  if (c.sizePerDpi && s.contains(dpiKey(dpiPercent))) sz = s.value(dpiKey(dpiPercent)).toString();
  c.size = QString::fromLatin1(sizeById(sz).id);
  c.items = parseItems(s.value(QStringLiteral("topbar/items")).toString());
  c.labels = s.value(QStringLiteral("topbar/labels"), d.labels).toBool();
  /* 1.6.0 stored only compact / full under ui/topbarMode. */
  QString mode = s.value(QStringLiteral("topbar/mode")).toString();
  if (mode.isEmpty()) mode = s.value(QStringLiteral("ui/topbarMode"), d.mode).toString();
  c.mode = modes().contains(mode) ? mode : d.mode;
  const QString dock = s.value(QStringLiteral("topbar/dock"), d.dock).toString();
  c.dock = docks().contains(dock) ? dock : d.dock;
  c.locked = s.value(QStringLiteral("topbar/locked"), d.locked).toBool();
  c.opacity = qBound(40, s.value(QStringLiteral("topbar/opacity"), d.opacity).toInt(), 100);
  c.radius = qBound(0, s.value(QStringLiteral("topbar/radius"), d.radius).toInt(), 24);
  c.spacing = qBound(0, s.value(QStringLiteral("topbar/spacing"), d.spacing).toInt(), 10);
  c.openDelay = qBound(0, s.value(QStringLiteral("topbar/openDelay"), d.openDelay).toInt(), 1500);
  c.closeDelay = qBound(200, s.value(QStringLiteral("topbar/closeDelay"), d.closeDelay).toInt(), 5000);
  c.onTop = s.value(QStringLiteral("topbar/onTop"), d.onTop).toBool();
  c.showLayoutName = s.value(QStringLiteral("topbar/showLayoutName"), d.showLayoutName).toBool();
  const QString ind = s.value(QStringLiteral("topbar/indicator"), d.indicator).toString();
  c.indicator = indicators().contains(ind) ? ind : d.indicator;
  c.theme = s.value(QStringLiteral("topbar/theme"), d.theme).toString();
  c.accent = s.value(QStringLiteral("topbar/accent")).toString();
  if (!c.accent.isEmpty() && !QColor(c.accent).isValid()) c.accent.clear();
  return c;
}

/* The size goes to the current display scale's slot (when per-DPI memory
   is on) and is also the default for scales not seen yet. */
inline void save(QSettings &s, const Config &c, int dpiPercent = 100) {
  s.setValue(QStringLiteral("topbar/sizePerDpi"), c.sizePerDpi);
  if (c.sizePerDpi) {
    s.setValue(dpiKey(dpiPercent), c.size);
    if (!s.contains(QStringLiteral("topbar/size"))) s.setValue(QStringLiteral("topbar/size"), c.size);
  } else {
    s.setValue(QStringLiteral("topbar/size"), c.size);
  }
  s.setValue(QStringLiteral("topbar/items"), serializeItems(c.items));
  s.setValue(QStringLiteral("topbar/labels"), c.labels);
  s.setValue(QStringLiteral("topbar/mode"), c.mode);
  s.setValue(QStringLiteral("ui/topbarMode"), c.mode == QLatin1String("full") ? c.mode : QStringLiteral("compact"));
  s.setValue(QStringLiteral("topbar/dock"), c.dock);
  s.setValue(QStringLiteral("topbar/locked"), c.locked);
  s.setValue(QStringLiteral("topbar/opacity"), c.opacity);
  s.setValue(QStringLiteral("topbar/radius"), c.radius);
  s.setValue(QStringLiteral("topbar/spacing"), c.spacing);
  s.setValue(QStringLiteral("topbar/openDelay"), c.openDelay);
  s.setValue(QStringLiteral("topbar/closeDelay"), c.closeDelay);
  s.setValue(QStringLiteral("topbar/onTop"), c.onTop);
  s.setValue(QStringLiteral("topbar/showLayoutName"), c.showLayoutName);
  s.setValue(QStringLiteral("topbar/indicator"), c.indicator);
  s.setValue(QStringLiteral("topbar/theme"), c.theme);
  s.setValue(QStringLiteral("topbar/accent"), c.accent);
}

/* ---- themes: the 1.6.1 on-screen keyboard registry ----------------- */
/* Special ids before the registry's own. */
inline QStringList specialThemes() { return {QStringLiteral("classic"), QStringLiteral("osk"), QStringLiteral("auto")}; }
inline QString themeLabel(const QString &id) {
  if (id == QLatin1String("classic")) return QStringLiteral("ক্লাসিক (অ্যাপের মতো)");
  if (id == QLatin1String("osk")) return QStringLiteral("অন-স্ক্রিন কীবোর্ডের মতো");
  if (id == QLatin1String("auto")) return QStringLiteral("অটো (হালকা/গাঢ়)");
  for (const OskTheme::Theme &t : OskTheme::all())
    if (id == QLatin1String(t.id)) return QString::fromUtf8(t.bn);
  return id;
}
inline bool knownTheme(const QString &id) {
  if (specialThemes().contains(id)) return true;
  for (const OskTheme::Theme &t : OskTheme::all())
    if (id == QLatin1String(t.id)) return true;
  return false;
}
/* nullptr = classic (the app's own light / dark palette). */
inline const OskTheme::Theme *resolveTheme(const QString &id, const QString &oskThemeId, bool darkApp) {
  if (id == QLatin1String("classic") || !knownTheme(id)) return nullptr;
  if (id == QLatin1String("osk")) return &OskTheme::byId(oskThemeId, darkApp);
  return &OskTheme::byId(id, darkApp);
}

/* Colours of the bar for a registry theme. */
struct Colors {
  QRgb bgTop, bgBottom, border;
  QRgb wash = 0;  // see-through veil over the art when icons need it
  QRgb fg;        // icons + labels on the bar background
  QRgb muted;
  QRgb hover;     // hovered button (with alpha)
  QRgb accent, onAccent;   // Bangla pill, voice ring
  QRgb chip, chipText;     // layout chip / English pill
};
inline QRgb readableOn(const OskTheme::Theme &t, QRgb face, std::initializer_list<QRgb> candidates, qreal need) {
  QRgb best = candidates.size() ? *candidates.begin() : 0xFF000000;
  qreal bestC = 0;
  for (QRgb c : candidates) {
    const qreal v = OskTheme::worstOn(t, c, face);
    if (v >= need) return c;
    if (v > bestC) { bestC = v; best = c; }
  }
  return best;
}
inline Colors colorsFor(const OskTheme::Theme &t, const QString &accent = QString()) {
  Colors c;
  c.bgTop = t.bgTop;
  c.bgBottom = t.bgBottom;
  c.border = t.border;
  /* Icons sit straight on the window background: head first (the OSK's
     title colour), then the key legend, then black / white. */
  c.fg = readableOn(t, 0x00000000, {t.head, t.text, 0xFF111111, 0xFFFFFFFF}, 4.5);
  /* Strong gradients (Sunset) have no colour readable on every stop: a
     light veil of the key face, just as strong as needed, goes over. */
  if (OskTheme::worstOn(t, c.fg, 0x00000000) < 4.5) {
    for (int a = 0x50; a <= qAlpha(t.key); a += 0x10) {
      const QRgb veil = (t.key & 0x00FFFFFF) | (QRgb(qMin(a, qAlpha(t.key))) << 24);
      const QRgb fg = readableOn(t, veil, {t.head, t.text, 0xFF111111, 0xFFFFFFFF}, 4.5);
      c.wash = veil;
      c.fg = fg;
      if (OskTheme::worstOn(t, fg, veil) >= 4.5) break;
    }
  }
  QColor m = QColor::fromRgba(c.fg);
  m.setAlpha(200);
  c.muted = m.rgba();
  QColor h = QColor::fromRgba(c.fg);
  h.setAlpha(36);
  c.hover = h.rgba();
  const QColor acc = accent.isEmpty() || !QColor(accent).isValid() ? QColor::fromRgba(t.accent) : QColor(accent);
  c.accent = acc.rgba();
  c.onAccent = accent.isEmpty() ? t.onAccent
                                : (OskTheme::contrast(acc.rgb(), 0xFFFFFFFF) >= OskTheme::contrast(acc.rgb(), 0xFF0B1B2B) ? 0xFFFFFFFF : 0xFF0B1B2B);
  c.chip = t.key;
  c.chipText = readableOn(t, t.key, {t.text, 0xFF111111, 0xFFFFFFFF}, 4.5);
  return c;
}

}  // namespace TopBarConfig

#endif  // MATRAKI_TOPBAR_CONFIG_H
