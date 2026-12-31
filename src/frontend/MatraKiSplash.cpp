/*
 *  MatraKi Keyboard
 *  Launch splash: the shapla logo animation (1.6.4)
 *  Copyright (C) 2026 Md Sojib Hossain
 *
 *  This program is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Same timeline and easing as work/logo-anim/anim.py (30 fps video, 4.5 s):
 *  tile 0–0.6 s · back petals 0.40 s + i·0.055 · front petals 0.80 s + i·0.05
 *  · disc 1.2–1.8 · gold ring 1.35–1.85 · «ম» headstroke 1.70–2.02, body
 *  1.88–2.40 · gloss 2.0–2.45 · light sweep 2.4–3.0 + sparkles · text 3.0–3.6.
 *  The splash holds to kPlayEnd and fades out in kFade.
 */

#include "MatraKiSplash.h"
#include "SplashAtlas.h"

#include <QGuiApplication>
#include <QKeyEvent>
#include <QLinearGradient>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QRadialGradient>
#include <QScreen>
#include <QSettings>
#include <QtMath>

#include <algorithm>
#include <cmath>

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#endif
#ifdef __APPLE__
#include <CoreFoundation/CoreFoundation.h>
#endif

namespace {

enum Sprite {
  Tile = 0, TileSh = 1, Back0 = 2, BackSh0 = 10, Front0 = 18, FrontSh0 = 26,
  Disc = 34, DiscSh = 35, Ring = 36, MaMatra = 37, MaBody = 38, MaSh = 39, Gloss = 40, TextBn = 41, TextEn = 42
};
static_assert(MatraKiSplashAtlas::kCount == 43, "sprite table and enum out of step");

constexpr double kC = MatraKiSplashAtlas::kCanvas;  // icon canvas of the sprite table (px)
constexpr double kIcon = 600, kIcx = 540, kIcy = 425;  // icon size / centre in the 1080 scene

/* ---------- easing (anim.py) ---------- */
double cl(double x) { return qBound(0.0, x, 1.0); }
double prog(double t, double a, double b) { return cl((t - a) / (b - a)); }
double eOut3(double u) { return 1 - std::pow(1 - u, 3); }
double eIo3(double u) { return u < 0.5 ? 4 * u * u * u : 1 - std::pow(-2 * u + 2, 3) / 2; }
double eBack(double u, double c = 1.70158) {
  const double c3 = c + 1;
  return 1 + c3 * std::pow(u - 1, 3) + c * std::pow(u - 1, 2);
}

/* 2x2 matrix, column-vector convention: out = M * in (same as numpy). */
struct M2 {
  double a = 1, b = 0, c = 0, d = 1;
  M2 operator*(const M2 &o) const { return {a * o.a + b * o.c, a * o.b + b * o.d, c * o.a + d * o.c, c * o.b + d * o.d}; }
  M2 t() const { return {a, c, b, d}; }
};
M2 rot(double deg) {
  const double r = qDegreesToRadians(deg);
  return {std::cos(r), -std::sin(r), std::sin(r), std::cos(r)};
}
M2 diag(double x, double y) { return {x, 0, 0, y}; }
/* affine about a pivot: out = piv + M (in - piv) */
QTransform about(const M2 &m, QPointF piv) {
  const double px = piv.x(), py = piv.y();
  return QTransform(m.a, m.c, m.b, m.d, px - (m.a * px + m.b * py), py - (m.c * px + m.d * py));
}
M2 petalM(double ang, double u, double w0 = 0.35, double spin = -38) {
  const double s = std::max(0.0, eBack(u, 1.5));
  const double w = w0 + (1 - w0) * eOut3(u);
  const M2 A = rot(ang);
  return rot(spin * (1 - eOut3(u))) * A * diag(w * s, s) * A.t();
}

const QImage &atlas() {
  static QImage img = QImage(QStringLiteral(":/splash/matraki_splash.png")).convertToFormat(QImage::Format_ARGB32_Premultiplied);
  return img;
}

struct Scene {
  QPainter &p;
  double alpha;  // global fade

  void sprite(int i, double opacity, const QTransform &local = QTransform()) {
    opacity *= alpha;
    if (opacity <= 0.002) return;
    const int *r = MatraKiSplashAtlas::kRows + i * 6;
    p.save();
    p.setTransform(local, true);
    p.setOpacity(qMin(1.0, opacity));
    p.drawImage(QRectF(r[4], r[5], r[2], r[3]), atlas(), QRectF(r[0], r[1], r[2], r[3]));
    p.restore();
  }
  /* a text sprite by its centre, in scene units */
  void text(int i, double cx, double cy, double opacity) {
    opacity *= alpha;
    if (opacity <= 0.002) return;
    const int *r = MatraKiSplashAtlas::kRows + i * 6;
    const double f = kIcon / kC;
    p.save();
    p.setOpacity(qMin(1.0, opacity));
    p.drawImage(QRectF(cx + r[4] * f, cy + r[5] * f, r[2] * f, r[3] * f), atlas(), QRectF(r[0], r[1], r[2], r[3]));
    p.restore();
  }
};

void sparkles(Scene &sc, double t, double cx, double cy, double s) {
  static const double SP[3][4] = {{0.33, -0.33, 2.52, 0.060}, {-0.30, 0.33, 2.66, 0.048}, {0.07, -0.16, 2.80, 0.040}};
  for (const auto &k : SP) {
    const double u = prog(t, k[2], k[2] + 0.5);
    if (u <= 0 || u >= 1) continue;
    const double env = std::pow(std::sin(M_PI * u), 1.2);
    const double r = k[3] * kIcon * s * (0.4 + 0.6 * env);
    const QPointF c(cx + k[0] * kIcon * s, cy + k[1] * kIcon * s);
    QPainter &p = sc.p;
    p.save();
    p.translate(c);
    p.rotate(20 * u);
    p.setOpacity(qMin(1.0, env * sc.alpha));
    p.setPen(Qt::NoPen);
    /* four-point star: two crossed thin rays */
    const double L = r * 0.95, w = r * 0.09;
    QPainterPath star;
    star.moveTo(L, 0);
    star.quadTo(w, w, 0, L);
    star.quadTo(-w, w, -L, 0);
    star.quadTo(-w, -w, 0, -L);
    star.quadTo(w, -w, L, 0);
    QRadialGradient g(QPointF(0, 0), L);
    g.setColorAt(0.0, QColor(255, 255, 247, 255));
    g.setColorAt(0.55, QColor(255, 255, 247, 200));
    g.setColorAt(1.0, QColor(255, 255, 247, 0));
    p.setBrush(g);
    p.drawPath(star);
    QRadialGradient core(QPointF(0, 0), r * 0.34);
    core.setColorAt(0.0, QColor(255, 255, 247, 255));
    core.setColorAt(0.5, QColor(255, 255, 247, 150));
    core.setColorAt(1.0, QColor(255, 255, 247, 0));
    p.setBrush(core);
    p.drawEllipse(QPointF(0, 0), r * 0.34, r * 0.34);
    p.restore();
  }
}

void paintIcon(Scene &sc, double t, double op) {
  QPainter &p = sc.p;
  const QPointF ctr(kC / 2, kC / 2);
  sc.sprite(TileSh, op);
  sc.sprite(Tile, op);

  p.save();
  QPainterPath tile;
  tile.addRoundedRect(QRectF(0, 0, kC, kC), kC * 0.225, kC * 0.225);
  p.setClipPath(tile, Qt::IntersectClip);

  /* petals: back ring then front ring, staggered spiral */
  struct RingDef { int sprite, shadow; double n0, base, st, dur; };
  const RingDef rings[2] = {{Back0, BackSh0, 0.40, 22.5, 0.055, 0.55}, {Front0, FrontSh0, 0.80, 0.0, 0.05, 0.50}};
  for (const RingDef &rd : rings) {
    for (int i = 0; i < 8; ++i) {
      const double u = prog(t, rd.n0 + i * rd.st, rd.n0 + i * rd.st + rd.dur);
      if (u <= 0) continue;
      const QTransform T = about(petalM(rd.base + i * 45, u), ctr);
      const double o = cl(u * 4);
      sc.sprite(rd.shadow + i, op * o * cl(u * 1.5), T);
      sc.sprite(rd.sprite + i, op * o, T);
    }
  }
  /* red disc pop 0 -> 1.08 -> 1, gold ring sweep with a travelling glint */
  const double ud = prog(t, 1.2, 1.8);
  if (ud > 0) {
    const double ds = ud < 0.6 ? 1.08 * eOut3(ud / 0.6) : 1.08 - 0.08 * eIo3((ud - 0.6) / 0.4);
    const QTransform T = about(diag(std::max(ds, 1e-3), std::max(ds, 1e-3)), ctr);
    sc.sprite(DiscSh, op * cl(ud * 4), T);
    sc.sprite(Disc, op * cl(ud * 6), T);
    const double v = prog(t, 1.35, 1.85);
    if (v > 0) {
      const double sw = eIo3(v) * 2 * M_PI;
      if (v < 1) {
        p.save();
        QPainterPath pie;
        const double R = kC;
        pie.moveTo(ctr);
        pie.arcTo(QRectF(ctr.x() - R, ctr.y() - R, 2 * R, 2 * R), 90, -qRadiansToDegrees(sw));
        pie.closeSubpath();
        p.setClipPath(pie, Qt::IntersectClip);
        sc.sprite(Ring, op, T);
        p.restore();
        const double R2 = 0.215 * kC * ds;
        const QPointF head(ctr.x() + R2 * std::sin(sw), ctr.y() - R2 * std::cos(sw));
        const double sig = 0.012 * kC, ga = 0.9 * std::sin(M_PI * v) * op * sc.alpha;
        QRadialGradient g(head, 3 * sig);
        g.setColorAt(0.0, QColor(255, 242, 204, int(255 * qMin(1.0, ga))));
        g.setColorAt(0.33, QColor(255, 242, 204, int(255 * qMin(1.0, ga) * 0.37)));
        g.setColorAt(0.66, QColor(255, 242, 204, int(255 * qMin(1.0, ga) * 0.02)));
        g.setColorAt(1.0, QColor(255, 242, 204, 0));
        p.save();
        p.setPen(Qt::NoPen);
        p.setBrush(g);
        p.drawEllipse(head, 3 * sig, 3 * sig);
        p.restore();
      } else {
        sc.sprite(Ring, op, T);
      }
    }
  }
  /* «ম»: the headstroke wipes in left to right, then the body grows from under it */
  const double mp = prog(t, 1.7, 2.02), bp = prog(t, 1.88, 2.4);
  if (mp > 0 || bp > 0) {
    const QPointF piv(kC / 2, MatraKiSplashAtlas::kMaCut);
    const double bs = bp > 0 ? 0.55 + 0.45 * eBack(bp, 1.6) : 0.55;
    const QTransform Tb = about(diag(bs, bs), piv);
    sc.sprite(MaSh, op * qMin(1.0, 0.3 * cl(mp * 2) + 0.7 * eOut3(bp)), Tb);
    if (mp > 0) {
      const double x0 = MatraKiSplashAtlas::kMaX0, x1 = MatraKiSplashAtlas::kMaX1, soft = 0.03 * kC;
      const double xw = x0 - soft + (x1 - x0 + 2 * soft) * eIo3(mp);
      p.save();
      p.setClipRect(QRectF(0, 0, xw, kC), Qt::IntersectClip);
      sc.sprite(MaMatra, op);
      p.restore();
    }
    if (bp > 0) sc.sprite(MaBody, op * eOut3(cl(bp * 1.6)), Tb);
  }
  sc.sprite(Gloss, op * eOut3(prog(t, 2.0, 2.45)));

  /* glossy light sweep across the tile: q = (x + 0.55 y) / size */
  const double us = prog(t, 2.4, 3.0);
  if (us > 0 && us < 1) {
    const double pos = -0.35 + 2.2 * eIo3(us);
    const double k = kC / (1 + 0.55 * 0.55);
    const double qa = pos - 0.4, qb = pos + 0.4;
    QLinearGradient g(QPointF(qa * k, qa * k * 0.55), QPointF(qb * k, qb * k * 0.55));
    for (int i = 0; i <= 32; ++i) {
      const double f = i / 32.0, q = qa + (qb - qa) * f;
      const double band = 0.42 * std::exp(-std::pow((q - pos) / 0.10, 2)) + 0.35 * std::exp(-std::pow((q - pos - 0.05) / 0.022, 2));
      g.setColorAt(f, QColor(255, 255, 255, int(255 * qMin(1.0, band * op * sc.alpha))));
    }
    p.fillRect(QRectF(0, 0, kC, kC), g);
  }
  p.restore();
}

} // namespace

void MatraKiSplash::paintScene(QPainter &p, const QRectF &area, double t, bool background) {
  // Note: the global fade is carried by the painter's opacity at entry.
  Scene sc{p, p.opacity()};
  p.save();
  p.setOpacity(1.0);
  p.setRenderHint(QPainter::Antialiasing, true);
  p.setRenderHint(QPainter::SmoothPixmapTransform, true);
  p.translate(area.topLeft());
  p.scale(area.width() / 1080.0, area.height() / 1080.0);
  if (background) {
    p.setOpacity(sc.alpha);
    p.fillRect(QRectF(0, 0, 1080, 1080), QColor(0xF6, 0xF7, 0xF4));
    QRadialGradient lift(QPointF(kIcx, kIcy), 1300);
    lift.setColorAt(0.0, QColor(255, 255, 255, 110));
    lift.setColorAt(0.4, QColor(255, 255, 255, 41));
    lift.setColorAt(0.8, QColor(255, 255, 255, 2));
    lift.setColorAt(1.0, QColor(255, 255, 255, 0));
    p.fillRect(QRectF(0, 0, 1080, 1080), lift);
    p.setOpacity(1.0);
  }
  const double s = 0.85 + 0.15 * eBack(prog(t, 0, 0.6), 2.2);
  const double op = eOut3(prog(t, 0, 0.3));
  p.save();
  p.translate(kIcx, kIcy);
  p.scale(s, s);
  p.translate(-kIcon / 2, -kIcon / 2);
  p.scale(kIcon / kC, kIcon / kC);
  paintIcon(sc, t, op);
  p.restore();
  sparkles(sc, t, kIcx, kIcy, s);
  const double u1 = eOut3(prog(t, 3.0, 3.6)), u2 = eOut3(prog(t, 3.12, 3.6));
  sc.text(TextBn, kIcx, 818 + 34 * (1 - u1), u1);
  sc.text(TextEn, kIcx, 918 + 26 * (1 - u2), u2);
  p.restore();
}

QImage MatraKiSplash::renderFrame(int size, double t, qreal dpr) {
  QImage img(qRound(size * dpr), qRound(size * dpr), QImage::Format_ARGB32_Premultiplied);
  img.setDevicePixelRatio(dpr);
  img.fill(Qt::transparent);
  QPainter p(&img);
  paintScene(p, QRectF(0, 0, size, size), t);
  p.end();
  return img;
}

bool MatraKiSplash::reducedMotion(const QString &org, const QString &app) {
  if (qEnvironmentVariableIntValue("MATRAKI_FULL_MOTION") == 1) return false;  // CI screenshots of the animation
  if (qEnvironmentVariableIntValue("MATRAKI_REDUCED_MOTION") == 1) return true;
  if (QSettings(org, app).value(QStringLiteral("ui/splash")).toString() == QLatin1String("static")) return true;
#ifdef _WIN32
  BOOL anim = TRUE;
  if (SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, &anim, 0) && !anim) return true;
#endif
#ifdef __APPLE__
  Boolean ok = false;
  const Boolean on = CFPreferencesGetAppBooleanValue(CFSTR("reduceMotion"), CFSTR("com.apple.universalaccess"), &ok);
  if (ok && on) return true;
#endif
  return false;
}

bool MatraKiSplash::shouldShow(const QStringList &args, const QString &org, const QString &app) {
  if (!qEnvironmentVariableIsEmpty("MATRAKI_NO_SPLASH")) return false;
  if (QSettings(org, app).value(QStringLiteral("ui/splash")).toString() == QLatin1String("off")) return false;
  for (int i = 1; i < args.size(); ++i) {
    if (args[i].startsWith(QLatin1String("--"))) return false;  // --autostart and every command / test switch
  }
  return true;
}

MatraKiSplash *MatraKiSplash::start(bool reduced) {
  if (atlas().isNull()) return nullptr;
  auto *s = new MatraKiSplash(reduced);
  s->show();
  s->raise();
  return s;
}

MatraKiSplash::MatraKiSplash(bool reduced) : QWidget(nullptr), reduced_(reduced) {
  setWindowFlags(Qt::SplashScreen | Qt::FramelessWindowHint | Qt::WindowStaysOnTopHint);
  setAttribute(Qt::WA_TranslucentBackground, true);
  setAttribute(Qt::WA_DeleteOnClose, true);
  setWindowTitle(QStringLiteral("MatraKi Keyboard"));
  QScreen *scr = QGuiApplication::primaryScreen();
  const QRect avail = scr ? scr->availableGeometry() : QRect(0, 0, 1280, 800);
  const int side = qBound(280, int(std::min(avail.width(), avail.height()) * 0.46), 460);
  resize(side + 2 * margin_, side + 2 * margin_);
  move(avail.center() - QPoint(width() / 2, height() / 2));
  setFocusPolicy(Qt::StrongFocus);
  connect(&timer_, &QTimer::timeout, this, &MatraKiSplash::tick);
  timer_.start(15);
  clock_.start();
}

void MatraKiSplash::skip() {
  const double e = clock_.elapsed() / 1000.0;
  if (fadeFrom_ < 0) fadeFrom_ = e;
}

void MatraKiSplash::tick() {
  const double e = clock_.elapsed() / 1000.0;
  const double playEnd = reduced_ ? 0.8 : kPlayEnd;
  if (fadeFrom_ < 0 && e >= playEnd) fadeFrom_ = playEnd;
  if (fadeFrom_ >= 0 && e - fadeFrom_ >= kFade) {
    timer_.stop();
    emit finished();
    close();
    return;
  }
  update();
}

void MatraKiSplash::paintEvent(QPaintEvent *) {
  const double e = clock_.elapsed() / 1000.0;
  double a = cl(e / 0.12);
  if (fadeFrom_ >= 0) a = std::min(a, 1 - eIo3(cl((e - fadeFrom_) / kFade)));
  const double t = reduced_ ? 4.5 : std::min(e, 4.5);
  QPainter p(this);
  p.setRenderHint(QPainter::Antialiasing, true);
  p.setCompositionMode(QPainter::CompositionMode_Source);
  p.fillRect(rect(), Qt::transparent);
  p.setCompositionMode(QPainter::CompositionMode_SourceOver);
  const QRectF card(margin_, margin_, width() - 2 * margin_, height() - 2 * margin_);
  const double radius = card.width() * 0.07;
  /* soft drop shadow */
  p.setPen(Qt::NoPen);
  for (int i = margin_; i > 0; i -= 2) {
    p.setBrush(QColor(0, 40, 28, int(a * 5 * (1.0 - double(i) / margin_) + a * 1.5)));
    p.drawRoundedRect(card.adjusted(-i, -i + 4, i, i + 4), radius + i, radius + i);
  }
  QPainterPath clip;
  clip.addRoundedRect(card, radius, radius);
  p.setClipPath(clip);
  p.setOpacity(a);
  paintScene(p, card, t);
}

void MatraKiSplash::mousePressEvent(QMouseEvent *event) {
  event->accept();
  skip();
}

void MatraKiSplash::keyPressEvent(QKeyEvent *event) {
  event->accept();
  skip();
}
