package com.sojib.matraki

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * v3.15 theme artwork. Every motif is drawn procedurally (no images in the APK), through this tiny drawing
 * interface, so the same code paints the keyboard background (Android Canvas, [AndroidPen]), the Settings preview
 * tiles and the JVM test renders (Java2D). Colours are ARGB ints.
 */
interface Pen {
    fun fill(color: Int)
    fun rect(l: Float, t: Float, r: Float, b: Float)
    fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float)
    fun circle(cx: Float, cy: Float, r: Float)
    fun oval(l: Float, t: Float, r: Float, b: Float)
    /** Stroked circle / line / current path in the current colour. */
    fun ring(cx: Float, cy: Float, r: Float, width: Float)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float)
    fun moveTo(x: Float, y: Float)
    fun lineTo(x: Float, y: Float)
    fun quadTo(cx: Float, cy: Float, x: Float, y: Float)
    /** Fills the path built with moveTo/lineTo/quadTo, then starts a new one. */
    fun closeFill()
    /** Strokes the path built so far (open), then starts a new one. */
    fun strokePath(width: Float)
    fun vGrad(l: Float, t: Float, r: Float, b: Float, top: Int, bottom: Int)
    fun dGrad(l: Float, t: Float, r: Float, b: Float, c0: Int, c1: Int)
    /** Soft radial light: [color] at the centre fading to transparent at radius [r]. */
    fun glow(cx: Float, cy: Float, r: Float, color: Int)
    /** Circle (cx, cy, r) with the circle (cx+dx, cy+dy, rCut) cut out of it. */
    fun crescent(cx: Float, cy: Float, r: Float, dx: Float, dy: Float, rCut: Float)
    fun save()
    fun rotate(deg: Float, px: Float, py: Float)
    fun translate(dx: Float, dy: Float)
    fun clip(l: Float, t: Float, r: Float, b: Float)
    fun restore()
    fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, bangla: Boolean)
}

object ThemeArt {
    const val NONE = 0
    const val BLOBS = 1
    const val WAVES = 2
    const val NEON_GRID = 3
    const val SHAHEED_MINAR = 10
    const val SMRITI_SOUDHO = 11
    const val VICTORY = 12
    const val ALPONA = 20
    const val MARIGOLD = 21
    const val PADDY = 22
    const val RAIN = 23
    const val KITES = 24
    const val CRESCENT = 30
    const val GEOMETRIC = 31
    const val LANTERNS = 32
    const val NIGHT_DOMES = 33
    const val MILAD = 34
    const val MOON_PHASES = 35
    // v3.16 Liberation War 1971 (motifs only: sun, paddy, flame, memorial walls, the map; no people)
    const val MUKTI_SUN = 13
    const val SHIKHA = 14
    const val RAYER_BAZAR = 15
    const val BD_MAP = 16
    // v3.16 love (hearts, roses, a line drawing; no couples or faces)
    const val HEARTS = 40
    const val ROSES = 41
    const val LOVE_LINE = 42
    // v3.17 Qatar (flag's serrated edge, an abstract Doha skyline, dunes, National Day fireworks, pearls and a dhow; no people, no logos)
    const val QATAR_FLAG = 50
    const val DOHA_SKYLINE = 51
    const val DUNES = 52
    const val QATAR_DAY = 53
    const val PEARL_SEA = 54
    // v3.24 winter (snow, fog, date-palm sap, pitha, pine night; no people)
    const val SNOWFALL = 60
    const val WINTER_FOG = 61
    const val KHEJUR = 62
    const val PITHA = 63
    const val PINE_NIGHT = 64
    // v4.5 shapla (the new icon's water lily; also krishnachura and a lily pond; no people, no logos)
    const val SHAPLA = 70
    const val SHAPLA_NIGHT = 71
    const val SHAPLA_SUN = 72
    const val KRISHNACHURA = 73
    const val LOTUS_POND = 74
    val shapla = intArrayOf(SHAPLA, SHAPLA_NIGHT, SHAPLA_SUN, KRISHNACHURA, LOTUS_POND)
    val winter = intArrayOf(SNOWFALL, WINTER_FOG, KHEJUR, PITHA, PINE_NIGHT)
    val all = intArrayOf(SNOWFALL, WINTER_FOG, KHEJUR, PITHA, PINE_NIGHT, BLOBS, WAVES, NEON_GRID, SHAHEED_MINAR, SMRITI_SOUDHO, VICTORY, ALPONA, MARIGOLD, PADDY, RAIN, KITES,
        CRESCENT, GEOMETRIC, LANTERNS, NIGHT_DOMES, MILAD, MOON_PHASES, MUKTI_SUN, SHIKHA, RAYER_BAZAR, BD_MAP, HEARTS, ROSES, LOVE_LINE,
        QATAR_FLAG, DOHA_SKYLINE, DUNES, QATAR_DAY, PEARL_SEA, SHAPLA, SHAPLA_NIGHT, SHAPLA_SUN, KRISHNACHURA, LOTUS_POND)
    /** v3.17 Qatar motifs. */
    val qatar = intArrayOf(QATAR_FLAG, DOHA_SKYLINE, DUNES, QATAR_DAY, PEARL_SEA)
    /** v3.16 Liberation War motifs (no figures). */
    val mukti = intArrayOf(MUKTI_SUN, SHIKHA, RAYER_BAZAR, BD_MAP)
    val love = intArrayOf(HEARTS, ROSES, LOVE_LINE, BLOBS)
    /** Islamic-festival motifs: crescent, stars, lanterns, geometric patterns, dome skylines only (no people, no Kaaba, no script). */
    val islamic = intArrayOf(CRESCENT, GEOMETRIC, LANTERNS, NIGHT_DOMES, MILAD, MOON_PHASES)

    fun a(c: Int, alpha: Int) = (c and 0x00FFFFFF) or ((alpha and 255) shl 24)
    private fun mix(x: Int, y: Int, t: Float): Int {
        fun ch(s: Int) = ((((x shr s) and 255) * (1 - t) + ((y shr s) and 255) * t).toInt() and 255) shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    // deterministic pseudo-random (same picture on every draw, no allocation)
    private var seed = 1L
    private fun rnd(): Float { seed = (seed * 6364136223846793005L + 1442695040888963407L); return ((seed ushr 33) and 0xFFFFFF).toFloat() / 0x1000000.toFloat() }

    /** Draws motif [art] over a w×h area whose background is already painted. */
    fun draw(p: Pen, art: Int, w: Float, h: Float, t: Theme) {
        if (w <= 0f || h <= 0f) return
        val m = min(w, h)
        val i1 = t.ink1; val i2 = t.ink2
        when (art) {
            BLOBS -> {
                p.glow(w * 0.12f, h * 0.18f, m * 0.85f, a(i1, 0x70))
                p.glow(w * 0.92f, h * 0.88f, m * 0.9f, a(i2, 0x60))
                p.glow(w * 0.68f, h * 0.05f, m * 0.5f, a(i1, 0x38))
            }
            WAVES -> {
                p.glow(w * 0.8f, h * 0.1f, m * 0.6f, a(i2, 0x40))
                for (i in 0..3) {
                    val y0 = h * (0.50f + i * 0.13f); val amp = m * (0.05f - i * 0.006f); val seg = w / 4f
                    p.moveTo(0f, y0)
                    for (s in 0..3) p.quadTo(seg * s + seg / 2f, y0 + if ((s + i) % 2 == 0) -amp else amp, seg * (s + 1), y0)
                    p.lineTo(w, h); p.lineTo(0f, h)
                    p.fill(a(mix(i1, i2, i / 3f), 0x2C + i * 0x10)); p.closeFill()
                }
            }
            NEON_GRID -> {
                val hz = h * 0.56f; val cx = w / 2f
                p.glow(cx, hz, m * 0.5f, a(i2, 0x50))
                p.fill(a(i2, 0x66)); p.ring(cx, hz - m * 0.02f, m * 0.18f, m * 0.006f)
                p.fill(a(i1, 0x58))
                for (k in -9..9) p.line(cx + k * w * 0.02f, hz, cx + k * w * 0.17f, h, m * 0.004f)
                for (k in 1..8) { val f = k / 8f; val y = hz + (h - hz) * f * f; p.line(0f, y, w, y, m * 0.004f) }
                p.fill(a(i1, 0x88)); p.line(0f, hz, w, hz, m * 0.006f)
            }
            SHAHEED_MINAR -> shaheedMinar(p, w, h, m, i1, i2)
            SMRITI_SOUDHO -> smritiSoudho(p, w, h, m, i1, i2, t.bg)
            VICTORY -> victory(p, w, h, m, i1, i2)
            ALPONA -> alpona(p, w, h, m, i1, i2)
            MARIGOLD -> marigold(p, w, h, m, i1, i2)
            PADDY -> paddy(p, w, h, m, i1, i2)
            RAIN -> rain(p, w, h, m, i1, i2)
            KITES -> kites(p, w, h, m, i1, i2)
            CRESCENT -> eidCrescent(p, w, h, m, i1, i2)
            GEOMETRIC -> { lattice(p, w, h, m, a(i1, 0x34)); moon(p, w * 0.84f, h * 0.24f, m * 0.13f, a(i1, 0xC8), a(i2, 0xD0)) }
            LANTERNS -> lanterns(p, w, h, m, i1, i2)
            NIGHT_DOMES -> nightDomes(p, w, h, m, i1, i2)
            MILAD -> { lattice(p, w, h, m, a(i1, 0x2A)); p.glow(w * 0.5f, h * 0.95f, m * 0.7f, a(i1, 0x40)); skyline(p, w, h, m, a(i2, 0xFF), a(i1, 0xC0)) }
            MOON_PHASES -> moonPhases(p, w, h, m, i1, i2)
            MUKTI_SUN -> muktiSun(p, w, h, m, i1, i2)
            SHIKHA -> shikha(p, w, h, m, i1, i2)
            RAYER_BAZAR -> rayerBazar(p, w, h, m, i1, i2, t.bg)
            BD_MAP -> bdMap(p, w, h, m, i1, i2)
            HEARTS -> hearts(p, w, h, m, i1, i2)
            ROSES -> roses(p, w, h, m, i1, i2)
            LOVE_LINE -> loveLine(p, w, h, m, i1, i2)
            QATAR_FLAG -> qatarFlag(p, w, h, m, i1, i2)
            DOHA_SKYLINE -> dohaSkyline(p, w, h, m, i1, i2)
            DUNES -> dunes(p, w, h, m, i1, i2)
            QATAR_DAY -> qatarDay(p, w, h, m, i1, i2)
            PEARL_SEA -> pearlSea(p, w, h, m, i1, i2)
            SNOWFALL -> snowfall(p, w, h, m, i1, i2)
            WINTER_FOG -> winterFog(p, w, h, m, i1, i2)
            KHEJUR -> khejur(p, w, h, m, i1, i2)
            PITHA -> pitha(p, w, h, m, i1, i2)
            PINE_NIGHT -> pineNight(p, w, h, m, i1, i2)
            SHAPLA -> shaplaDay(p, w, h, m, i1, i2)
            SHAPLA_NIGHT -> shaplaNight(p, w, h, m, i1, i2)
            SHAPLA_SUN -> shaplaSun(p, w, h, m, i1, i2)
            KRISHNACHURA -> krishnachura(p, w, h, m, i1, i2)
            LOTUS_POND -> lotusPond(p, w, h, m, i1, i2)
        }
    }

    // ------------------------------------------------------------------ v4.5 shapla
    private const val GOLD = 0xFFF6C744.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    /** One pointed petal from (cx, cy) towards angle [deg] (0 = up), [len] long and [wid] wide at its belly. */
    private fun petal(p: Pen, cx: Float, cy: Float, deg: Float, len: Float, wid: Float) {
        p.save(); p.rotate(deg, cx, cy)
        p.moveTo(cx, cy + len * 0.06f)
        p.quadTo(cx - wid * 1.1f, cy - len * 0.45f, cx, cy - len)
        p.quadTo(cx + wid * 1.1f, cy - len * 0.45f, cx, cy + len * 0.06f)
        p.closeFill(); p.restore()
    }
    /** The water lily of the icon, seen from above: 8 pale back petals, 8 front petals with a light vein, a gold heart. */
    private fun shapla(p: Pen, cx: Float, cy: Float, r: Float, petalC: Int, alpha: Int, rot: Float = 0f) {
        val back = mix(petalC, WHITE, 0.45f)
        p.fill(a(back, alpha * 3 / 4))
        for (k in 0 until 8) petal(p, cx, cy, rot + 22.5f + k * 45f, r, r * 0.30f)
        p.fill(a(petalC, alpha))
        for (k in 0 until 8) petal(p, cx, cy, rot + k * 45f, r * 0.80f, r * 0.27f)
        p.fill(a(WHITE, alpha / 3))
        for (k in 0 until 8) petal(p, cx, cy, rot + k * 45f, r * 0.62f, r * 0.07f)
        p.fill(a(mix(petalC, 0xFF000000.toInt(), 0.18f), alpha / 2)); p.circle(cx, cy, r * 0.22f)
        p.fill(a(GOLD, alpha)); p.circle(cx, cy, r * 0.16f)
        p.fill(a(mix(GOLD, 0xFF8A5A00.toInt(), 0.45f), alpha))
        for (k in 0 until 6) { val ang = k * PI / 3; p.circle(cx + r * 0.09f * cos(ang).toFloat(), cy + r * 0.09f * sin(ang).toFloat(), r * 0.025f) }
    }
    /** Closed shapla bud on a short stem. */
    private fun bud(p: Pen, cx: Float, cy: Float, r: Float, petalC: Int, stem: Int, alpha: Int) {
        p.fill(a(stem, alpha)); p.line(cx, cy, cx + r * 0.25f, cy + r * 2.2f, max(1f, r * 0.14f))
        p.fill(a(mix(petalC, WHITE, 0.35f), alpha)); petal(p, cx, cy, -18f, r * 1.25f, r * 0.42f); petal(p, cx, cy, 18f, r * 1.25f, r * 0.42f)
        p.fill(a(petalC, alpha)); petal(p, cx, cy, 0f, r * 1.4f, r * 0.45f)
    }
    /** A lily pad: a disc with its V notch at [notch] degrees (0 = right), drawn with quadratic arcs, plus veins. */
    private fun pad(p: Pen, cx: Float, cy: Float, r: Float, color: Int, notch: Float, vein: Int) {
        p.fill(color)
        val gap = 16f; val n = 8; val span = 360f - 2f * gap; val step = span / n
        val a0 = Math.toRadians((notch + gap).toDouble())
        p.moveTo(cx, cy); p.lineTo(cx + r * cos(a0).toFloat(), cy + r * sin(a0).toFloat())
        for (i in 0 until n) {
            val t1 = Math.toRadians((notch + gap + step * i).toDouble()); val t2 = Math.toRadians((notch + gap + step * (i + 1)).toDouble())
            val mid = (t1 + t2) / 2; val rc = r / cos((t2 - t1) / 2).toFloat()
            p.quadTo(cx + rc * cos(mid).toFloat(), cy + rc * sin(mid).toFloat(), cx + r * cos(t2).toFloat(), cy + r * sin(t2).toFloat())
        }
        p.closeFill()
        p.fill(vein)
        val lw = max(1f, r * 0.03f)
        for (i in 1 until 8) { val t = Math.toRadians((notch + 45f * i).toDouble()); p.line(cx, cy, cx + r * 0.85f * cos(t).toFloat(), cy + r * 0.85f * sin(t).toFloat(), lw) }
    }
    /** Ripple rings on water. */
    private fun ripples(p: Pen, cx: Float, cy: Float, r: Float, color: Int, lw: Float) {
        for (k in 1..3) { p.fill(a(color, ((color ushr 24) * (4 - k) / 3))); p.ring(cx, cy, r * k / 3f, lw) }
    }
    private fun shaplaDay(p: Pen, w: Float, h: Float, m: Float, pink: Int, leaf: Int) {
        p.glow(w * 0.88f, h * 0.16f, m * 0.62f, a(pink, 0x40))
        p.glow(w * 0.06f, h * 0.92f, m * 0.55f, a(leaf, 0x30))
        pad(p, w * 0.80f, h * 0.30f, m * 0.16f, a(leaf, 0x9A), 200f, a(mix(leaf, WHITE, 0.35f), 0x60))
        shapla(p, w * 0.90f, h * 0.17f, m * 0.15f, pink, 0xE0)
        pad(p, w * 0.20f, h * 0.90f, m * 0.13f, a(leaf, 0x90), 330f, a(mix(leaf, WHITE, 0.35f), 0x58))
        shapla(p, w * 0.08f, h * 0.82f, m * 0.12f, pink, 0xD8, 12f)
        bud(p, w * 0.60f, h * 0.86f, m * 0.045f, pink, leaf, 0xB0)
        seed = 1470
        for (k in 0 until 14) {
            val x = w * rnd(); val y = h * rnd(); val r = m * (0.014f + rnd() * 0.02f)
            p.fill(a(pink, 0x30 + (rnd() * 0x40).toInt())); petal(p, x, y, rnd() * 360f, r * 2f, r * 0.7f)
        }
    }
    private fun shaplaNight(p: Pen, w: Float, h: Float, m: Float, pink: Int, gold: Int) {
        p.glow(w * 0.5f, h * 1.0f, m * 0.9f, a(0xFF0F5A3C.toInt(), 0x70))
        p.fill(a(gold, 0xD8)); p.crescent(w * 0.10f, h * 0.16f, m * 0.07f, m * 0.03f, -m * 0.015f, m * 0.065f)
        seed = 1471
        for (k in 0 until 26) { p.fill(a(gold, 0x40 + (rnd() * 0x90).toInt())); p.circle(w * rnd(), h * rnd() * 0.8f, m * (0.003f + rnd() * 0.006f)) }
        ripples(p, w * 0.86f, h * 0.24f, m * 0.30f, a(gold, 0x40), max(1f, m * 0.004f))
        ripples(p, w * 0.16f, h * 0.86f, m * 0.26f, a(gold, 0x38), max(1f, m * 0.004f))
        p.glow(w * 0.86f, h * 0.22f, m * 0.40f, a(pink, 0x70))
        pad(p, w * 0.76f, h * 0.32f, m * 0.14f, a(0xFF1F6B45.toInt(), 0xC0), 190f, a(gold, 0x40))
        shapla(p, w * 0.87f, h * 0.20f, m * 0.15f, pink, 0xF0)
        p.glow(w * 0.12f, h * 0.84f, m * 0.34f, a(pink, 0x60))
        shapla(p, w * 0.12f, h * 0.84f, m * 0.12f, pink, 0xE8, 14f)
        bud(p, w * 0.58f, h * 0.88f, m * 0.04f, pink, 0xFF2E7D55.toInt(), 0xC0)
        // fireflies
        for (k in 0 until 7) { val x = w * rnd(); val y = h * (0.2f + rnd() * 0.7f); p.glow(x, y, m * 0.03f, a(gold, 0x90)); p.fill(a(gold, 0xF0)); p.circle(x, y, m * 0.005f) }
    }
    private fun shaplaSun(p: Pen, w: Float, h: Float, m: Float, red: Int, cream: Int) {
        // the flag's red disc sits a little towards the hoist; soft waves of the river below
        val sx = w * 0.45f; val sy = h * 0.50f; val sr = m * 0.36f
        p.glow(sx, sy, sr * 1.9f, a(red, 0x58))
        p.fill(a(red, 0xD0)); p.circle(sx, sy, sr)
        p.fill(a(mix(red, WHITE, 0.25f), 0x50)); p.circle(sx - sr * 0.18f, sy - sr * 0.2f, sr * 0.72f)
        val lw = max(1f, m * 0.006f)
        for (i in 0..3) {
            val y0 = h * (0.70f + i * 0.08f); val amp = m * 0.02f; val seg = w / 6f
            p.moveTo(0f, y0); for (k in 0 until 6) p.quadTo(seg * k + seg / 2f, y0 + if (k % 2 == 0) -amp else amp, seg * (k + 1), y0)
            p.fill(a(cream, 0x30 + i * 0x10)); p.strokePath(lw)
        }
        shapla(p, w * 0.90f, h * 0.84f, m * 0.14f, cream, 0xD8)
        shapla(p, w * 0.08f, h * 0.20f, m * 0.10f, cream, 0xC0, 10f)
        bud(p, w * 0.78f, h * 0.92f, m * 0.04f, cream, mix(cream, 0xFF006A4E.toInt(), 0.5f), 0xB0)
        // paddy grains of the national emblem, scattered faintly
        seed = 1472
        for (k in 0 until 12) { val x = w * rnd(); val y = h * rnd(); p.fill(a(cream, 0x28 + (rnd() * 0x30).toInt())); petal(p, x, y, rnd() * 360f, m * 0.03f, m * 0.008f) }
    }
    /** One krishnachura flower: four scarlet petals and the fifth, the streaked one, with long red stamens. */
    private fun kFlower(p: Pen, cx: Float, cy: Float, r: Float, scarlet: Int, rot: Float, alpha: Int) {
        for (k in 0 until 5) {
            p.save(); p.rotate(rot + k * 72f, cx, cy)
            val c = if (k == 0) mix(scarlet, 0xFFFFE9B0.toInt(), 0.55f) else scarlet
            p.fill(a(c, alpha)); p.oval(cx - r * 0.42f, cy - r * 1.05f, cx + r * 0.42f, cy - r * 0.15f)
            if (k == 0) { p.fill(a(scarlet, alpha)); p.line(cx, cy - r * 0.25f, cx, cy - r * 0.85f, max(1f, r * 0.08f)) }
            p.restore()
        }
        p.fill(a(mix(scarlet, 0xFF000000.toInt(), 0.3f), alpha))
        for (k in 0 until 6) {
            val ang = Math.toRadians((rot + 200f + k * 14f).toDouble())
            p.line(cx, cy, cx + r * 1.15f * cos(ang).toFloat(), cy + r * 1.15f * sin(ang).toFloat(), max(1f, r * 0.05f))
        }
        p.fill(a(GOLD, alpha)); p.circle(cx, cy, r * 0.12f)
    }
    /** A feathery compound leaf: a midrib with small leaflets on both sides. */
    private fun fern(p: Pen, x0: Float, y0: Float, deg: Float, len: Float, leaf: Int) {
        p.save(); p.rotate(deg, x0, y0)
        p.fill(leaf); p.line(x0, y0, x0 + len, y0, max(1f, len * 0.02f))
        val n = 9
        for (i in 1..n) {
            val x = x0 + len * i / (n + 1f); val l = len * 0.11f * (1.1f - i / (n + 2f))
            p.oval(x - l * 0.35f, y0 - l * 1.1f, x + l * 0.35f, y0 - l * 0.1f); p.oval(x - l * 0.35f, y0 + l * 0.1f, x + l * 0.35f, y0 + l * 1.1f)
        }
        p.restore()
    }
    private fun krishnachura(p: Pen, w: Float, h: Float, m: Float, scarlet: Int, leaf: Int) {
        p.glow(w * 0.92f, h * 0.10f, m * 0.7f, a(scarlet, 0x38))
        p.glow(w * 0.05f, h * 0.95f, m * 0.5f, a(scarlet, 0x28))
        // branch from the top-right corner
        p.fill(a(0xFF6B3A24.toInt(), 0xB0)); p.moveTo(w * 1.02f, -h * 0.02f); p.quadTo(w * 0.84f, h * 0.10f, w * 0.70f, h * 0.06f); p.strokePath(max(1.5f, m * 0.012f))
        fern(p, w * 0.86f, h * 0.06f, 155f, m * 0.30f, a(leaf, 0x90)); fern(p, w * 0.78f, h * 0.08f, 120f, m * 0.24f, a(leaf, 0x80))
        fern(p, w * 0.95f, h * 0.03f, 100f, m * 0.26f, a(leaf, 0x88))
        kFlower(p, w * 0.90f, h * 0.15f, m * 0.065f, scarlet, 10f, 0xF0); kFlower(p, w * 0.80f, h * 0.10f, m * 0.055f, scarlet, 40f, 0xE8)
        kFlower(p, w * 0.72f, h * 0.17f, m * 0.05f, scarlet, -20f, 0xE0); kFlower(p, w * 0.95f, h * 0.30f, m * 0.05f, scarlet, 70f, 0xE0)
        kFlower(p, w * 0.84f, h * 0.26f, m * 0.045f, scarlet, 25f, 0xD8)
        // a sprig in the bottom-left corner
        fern(p, -w * 0.01f, h * 0.90f, -25f, m * 0.28f, a(leaf, 0x88)); fern(p, w * 0.02f, h * 0.98f, -55f, m * 0.22f, a(leaf, 0x80))
        kFlower(p, w * 0.08f, h * 0.80f, m * 0.055f, scarlet, 15f, 0xE8); kFlower(p, w * 0.17f, h * 0.88f, m * 0.045f, scarlet, 50f, 0xE0)
        // fallen petals
        seed = 1473
        for (k in 0 until 16) {
            val x = w * rnd(); val y = h * rnd(); val r = m * (0.012f + rnd() * 0.016f)
            p.save(); p.rotate(rnd() * 180f, x, y); p.fill(a(scarlet, 0x38 + (rnd() * 0x50).toInt())); p.oval(x - r, y - r * 0.6f, x + r, y + r * 0.6f); p.restore()
        }
    }
    private fun lotusPond(p: Pen, w: Float, h: Float, m: Float, padC: Int, pink: Int) {
        p.glow(w * 0.3f, h * 0.2f, m * 0.8f, a(0xFF7FE0D6.toInt(), 0x30))
        p.glow(w * 0.8f, h * 0.9f, m * 0.7f, a(0xFF7FE0D6.toInt(), 0x24))
        val lw = max(1f, m * 0.004f)
        ripples(p, w * 0.30f, h * 0.55f, m * 0.30f, a(WHITE, 0x2A), lw)
        ripples(p, w * 0.75f, h * 0.20f, m * 0.24f, a(WHITE, 0x24), lw)
        val vein = a(mix(padC, WHITE, 0.3f), 0x60)
        pad(p, w * 0.88f, h * 0.22f, m * 0.15f, a(padC, 0xC8), 160f, vein)
        pad(p, w * 0.72f, h * 0.10f, m * 0.09f, a(mix(padC, 0xFF0B3B2B.toInt(), 0.3f), 0xB8), 60f, vein)
        pad(p, w * 0.10f, h * 0.80f, m * 0.16f, a(padC, 0xC0), 300f, vein)
        pad(p, w * 0.30f, h * 0.94f, m * 0.10f, a(mix(padC, 0xFF0B3B2B.toInt(), 0.3f), 0xB0), 230f, vein)
        pad(p, w * 0.55f, h * 0.88f, m * 0.07f, a(padC, 0xA8), 100f, vein)
        pad(p, w * 0.95f, h * 0.70f, m * 0.08f, a(padC, 0xA0), 200f, vein)
        shapla(p, w * 0.83f, h * 0.30f, m * 0.11f, pink, 0xF0, 8f)
        shapla(p, w * 0.16f, h * 0.74f, m * 0.12f, pink, 0xF0, -6f)
        shapla(p, w * 0.52f, h * 0.93f, m * 0.06f, pink, 0xE0, 20f)
        bud(p, w * 0.40f, h * 0.80f, m * 0.035f, pink, padC, 0xC0)
        // light glints on the water
        seed = 1474
        for (k in 0 until 18) { val x = w * rnd(); val y = h * rnd(); p.fill(a(WHITE, 0x20 + (rnd() * 0x40).toInt())); p.line(x, y, x + m * (0.02f + rnd() * 0.04f), y, lw) }
    }

    // ------------------------------------------------------------------ v3.24 winter
    /** Six-armed snowflake outline with side twigs. */
    private fun flake(p: Pen, cx: Float, cy: Float, r: Float, lw: Float) {
        for (k in 0 until 6) {
            val ang = k * PI / 3; val ca = cos(ang).toFloat(); val sa = sin(ang).toFloat()
            p.line(cx, cy, cx + r * ca, cy + r * sa, lw)
            val bx = cx + r * 0.55f * ca; val by = cy + r * 0.55f * sa
            for (s in intArrayOf(-1, 1)) {
                val a2 = ang + s * PI / 4
                p.line(bx, by, bx + r * 0.3f * cos(a2).toFloat(), by + r * 0.3f * sin(a2).toFloat(), lw)
            }
        }
    }
    private fun snowfall(p: Pen, w: Float, h: Float, m: Float, ice: Int, snow: Int) {
        seed = 60
        p.glow(w * 0.2f, h * 0.1f, m * 0.9f, a(ice, 0x40))
        p.glow(w * 0.85f, h * 0.9f, m * 0.8f, a(ice, 0x30))
        for (i in 0 until 70) { p.fill(a(snow, 0x50 + (rnd() * 0x80).toInt())); p.circle(rnd() * w, rnd() * h, m * (0.004f + rnd() * 0.01f)) }
        val lw = max(1f, m * 0.006f)
        for (i in 0 until 9) {
            val r = m * (0.035f + rnd() * 0.07f)
            p.fill(a(snow, 0x60 + (rnd() * 0x70).toInt())); flake(p, rnd() * w, rnd() * h, r, lw)
        }
        // drifts along the bottom
        p.fill(a(snow, 0x2E)); p.moveTo(0f, h * 0.9f); p.quadTo(w * 0.25f, h * 0.8f, w * 0.5f, h * 0.9f); p.quadTo(w * 0.75f, h * 0.98f, w, h * 0.86f); p.lineTo(w, h); p.lineTo(0f, h); p.closeFill()
    }
    /** Foggy winter morning: a pale low sun, mist bands, a line of village trees. */
    private fun winterFog(p: Pen, w: Float, h: Float, m: Float, sun: Int, mist: Int) {
        seed = 61
        p.glow(w * 0.72f, h * 0.3f, m * 0.7f, a(sun, 0x70))
        p.fill(a(sun, 0xB0)); p.circle(w * 0.72f, h * 0.3f, m * 0.09f)
        // tree line
        val base = h * 0.72f
        p.fill(a(0xFF4E5E58.toInt(), 0x60))
        var x = -m * 0.05f
        while (x < w + m * 0.1f) {
            val tw = m * (0.06f + rnd() * 0.08f); val th = m * (0.1f + rnd() * 0.2f)
            p.oval(x, base - th, x + tw * 2f, base + m * 0.04f); x += tw * 1.4f
        }
        p.rect(0f, base, w, h)
        // palm silhouette
        p.fill(a(0xFF3E4B46.toInt(), 0x70)); val px = w * 0.16f
        p.line(px, base, px + m * 0.02f, base - m * 0.38f, m * 0.012f)
        for (k in 0 until 7) { val ang = PI + k * PI / 6; p.line(px + m * 0.02f, base - m * 0.38f, px + m * 0.02f + m * 0.14f * cos(ang).toFloat(), base - m * 0.38f + m * 0.07f * sin(ang).toFloat() + m * 0.04f, m * 0.008f) }
        for (i in 0 until 5) { p.fill(a(mist, 0x48 - i * 4)); val y = h * (0.42f + i * 0.12f); p.rrect(-m * 0.2f + i * m * 0.15f, y, w * (0.7f + i * 0.08f), y + m * 0.05f, m * 0.025f) }
        p.vGrad(0f, h * 0.55f, w, h, a(mist, 0x00), a(mist, 0x90))
    }
    /** Date-palm sap season: a khejur tree with its clay pot (hari) at dawn, fog at the foot. */
    private fun khejur(p: Pen, w: Float, h: Float, m: Float, sun: Int, trunk: Int) {
        p.glow(w * 0.82f, h * 0.78f, m * 0.9f, a(sun, 0x70))
        p.fill(a(sun, 0xC0)); p.circle(w * 0.82f, h * 0.8f, m * 0.11f)
        fun tree(tx: Float, sc: Float, al: Int) {
            val top = h * 0.95f - m * 0.75f * sc
            p.fill(a(trunk, al))
            p.moveTo(tx - m * 0.03f * sc, h); p.quadTo(tx - m * 0.05f * sc, (top + h) / 2f, tx - m * 0.012f * sc, top)
            p.lineTo(tx + m * 0.012f * sc, top); p.quadTo(tx + m * 0.0f, (top + h) / 2f, tx + m * 0.03f * sc, h); p.closeFill()
            for (k in 0 until 9) {
                val ang = PI + k * PI / 8 - PI / 16; val L = m * 0.2f * sc
                val ex = tx + L * cos(ang).toFloat(); val ey = top + L * 0.55f * sin(ang).toFloat() + L * 0.18f
                p.moveTo(tx, top); p.quadTo((tx + ex) / 2f, min(top, ey) - L * 0.18f, ex, ey); p.strokePath(m * 0.012f * sc)
            }
            // the clay pot tied under the crown
            val py = top + m * 0.07f * sc
            p.fill(a(0xFFB5652E.toInt(), al)); p.circle(tx + m * 0.035f * sc, py, m * 0.032f * sc)
            p.rect(tx + m * 0.02f * sc, py - m * 0.045f * sc, tx + m * 0.05f * sc, py - m * 0.025f * sc)
        }
        tree(w * 0.2f, 1f, 0xE0); tree(w * 0.45f, 0.7f, 0x90)
        p.vGrad(0f, h * 0.75f, w, h, a(0xFFFFFFFF.toInt(), 0x00), a(0xFFFFFFFF.toInt(), 0x50))
    }
    /** Pitha festival: round bhapa pitha with jaggery tops, steam curls, scattered sesame. */
    private fun pitha(p: Pen, w: Float, h: Float, m: Float, cake: Int, gur: Int) {
        seed = 63
        p.glow(w * 0.5f, h * 1.0f, m * 0.9f, a(gur, 0x30))
        for (i in 0 until 40) { p.fill(a(gur, 0x30)); val x = rnd() * w; val y = rnd() * h; p.oval(x, y, x + m * 0.012f, y + m * 0.006f) }
        fun cakeAt(cx: Float, cy: Float, r: Float) {
            p.fill(a(0xFF000000.toInt(), 0x18)); p.oval(cx - r, cy - r * 0.2f, cx + r, cy + r * 0.62f)
            p.fill(a(cake, 0xF0)); p.oval(cx - r, cy - r * 0.55f, cx + r, cy + r * 0.45f)
            p.fill(a(gur, 0xC0)); p.oval(cx - r * 0.45f, cy - r * 0.35f, cx + r * 0.45f, cy - r * 0.02f)
            p.fill(a(cake, 0x80)); val lw = max(1f, r * 0.05f)
            for (s in 0 until 2) { val sx = cx - r * 0.25f + s * r * 0.5f; p.moveTo(sx, cy - r * 0.6f)
                p.quadTo(sx - r * 0.2f, cy - r * 0.85f, sx, cy - r * 1.05f); p.quadTo(sx + r * 0.2f, cy - r * 1.25f, sx, cy - r * 1.45f); p.strokePath(lw) }
        }
        cakeAt(w * 0.82f, h * 0.7f, m * 0.13f); cakeAt(w * 0.15f, h * 0.82f, m * 0.1f); cakeAt(w * 0.55f, h * 0.9f, m * 0.08f)
    }
    /** Winter night: snow-tipped pines on a hill, a full moon, stars, falling snow. */
    private fun pineNight(p: Pen, w: Float, h: Float, m: Float, moonC: Int, pine: Int) {
        seed = 64
        for (i in 0 until 40) { p.fill(a(moonC, 0x40 + (rnd() * 0x90).toInt())); p.circle(rnd() * w, rnd() * h * 0.6f, m * (0.003f + rnd() * 0.005f)) }
        p.glow(w * 0.8f, h * 0.22f, m * 0.5f, a(moonC, 0x50)); p.fill(a(moonC, 0xE8)); p.circle(w * 0.8f, h * 0.22f, m * 0.08f)
        p.fill(a(0xFFFFFFFF.toInt(), 0x30)); p.moveTo(0f, h * 0.8f); p.quadTo(w * 0.4f, h * 0.66f, w, h * 0.82f); p.lineTo(w, h); p.lineTo(0f, h); p.closeFill()
        fun pineAt(cx: Float, by: Float, s: Float, al: Int) {
            p.fill(a(pine, al))
            for (t in 0 until 3) { val ty = by - s * (0.35f + t * 0.3f); val hw = s * (0.32f - t * 0.08f)
                p.moveTo(cx, ty - s * 0.4f); p.lineTo(cx + hw, ty); p.lineTo(cx - hw, ty); p.closeFill() }
            p.rect(cx - s * 0.04f, by - s * 0.36f, cx + s * 0.04f, by)
            p.fill(a(0xFFFFFFFF.toInt(), al * 3 / 4))
            for (t in 0 until 3) { val ty = by - s * (0.35f + t * 0.3f); val hw = s * (0.32f - t * 0.08f)
                p.moveTo(cx, ty - s * 0.4f); p.lineTo(cx + hw * 0.35f, ty - s * 0.26f); p.lineTo(cx - hw * 0.35f, ty - s * 0.26f); p.closeFill() }
        }
        pineAt(w * 0.1f, h * 0.86f, m * 0.55f, 0xE0); pineAt(w * 0.26f, h * 0.8f, m * 0.4f, 0xB0); pineAt(w * 0.62f, h * 0.84f, m * 0.32f, 0x90); pineAt(w * 0.93f, h * 0.88f, m * 0.5f, 0xD0)
        for (i in 0 until 30) { p.fill(a(0xFFFFFFFF.toInt(), 0x70 + (rnd() * 0x60).toInt())); p.circle(rnd() * w, rnd() * h, m * (0.004f + rnd() * 0.007f)) }
    }

    // ------------------------------------------------------------------ v3.17 Qatar
    /** The flag's white hoist band with its nine-point serrated edge (Qatar maroon #8A1538 is the theme's background). */
    fun serratedBand(p: Pen, x0: Float, bw: Float, tw: Float, h: Float, c: Int) {
        p.fill(c)
        p.moveTo(x0, 0f); p.lineTo(x0 + bw, 0f)
        val sh = h / 9f
        for (i in 0 until 9) { p.lineTo(x0 + bw + tw, i * sh + sh / 2f); p.lineTo(x0 + bw, (i + 1) * sh) }
        p.lineTo(x0, h); p.closeFill()
    }

    private fun qatarFlag(p: Pen, w: Float, h: Float, m: Float, white: Int, maroon: Int) {
        p.glow(w * 0.85f, h * 0.2f, m * 0.9f, a(maroon, 0x70))
        p.glow(w * 0.6f, h * 1.0f, m * 0.7f, a(0xFF000000.toInt(), 0x40))
        // fine diagonal weave in the maroon field (quiet texture)
        p.fill(a(white, 0x10))
        val lw = max(1f, m * 0.003f); var x = w * 0.2f
        while (x < w + h) { p.line(x, 0f, x - h, h, lw); x += m * 0.09f }
        serratedBand(p, 0f, w * 0.13f, w * 0.045f, h, a(white, 0xF2))
    }

    /** Doha at night, abstract: generic towers of different shapes over the bay, lit windows, their reflections. */
    private fun dohaSkyline(p: Pen, w: Float, h: Float, m: Float, tower: Int, light: Int) {
        seed = 51
        for (k in 0 until 50) { p.fill(a(0xFFFFFFFF.toInt(), 0x30 + (rnd() * 0x70).toInt())); p.circle(w * rnd(), h * rnd() * 0.5f, m * (0.002f + rnd() * 0.004f)) }
        p.glow(w * 0.84f, h * 0.16f, m * 0.22f, a(light, 0x50)); p.fill(a(light, 0xD0)); p.crescent(w * 0.84f, h * 0.16f, m * 0.06f, m * 0.025f, -m * 0.012f, m * 0.055f)
        val base = h * 0.80f
        p.glow(w * 0.5f, base, m * 0.9f, a(light, 0x30))
        // towers: x, width, height (fractions); shape 0 block, 1 tapered spire, 2 rounded top, 3 twisted (two offset blocks)
        val tw = floatArrayOf(0.04f, 0.07f, 0.30f, 0f,  0.12f, 0.05f, 0.42f, 1f,  0.19f, 0.08f, 0.34f, 2f,  0.30f, 0.06f, 0.55f, 1f,
            0.38f, 0.09f, 0.40f, 0f,  0.49f, 0.07f, 0.62f, 2f,  0.58f, 0.06f, 0.46f, 3f,  0.66f, 0.08f, 0.36f, 0f,  0.76f, 0.06f, 0.52f, 1f,
            0.84f, 0.08f, 0.30f, 2f,  0.93f, 0.06f, 0.40f, 0f)
        var k = 0
        while (k < tw.size) {
            val l = w * tw[k]; val r = l + w * tw[k + 1]; val top = base - h * tw[k + 2]; val cx = (l + r) / 2f; val shape = tw[k + 3].toInt()
            p.fill(a(tower, 0xF0))
            when (shape) {
                1 -> { p.moveTo(l, base); p.lineTo(l + (r - l) * 0.18f, top + h * 0.08f); p.lineTo(cx, top - h * 0.06f); p.lineTo(r - (r - l) * 0.18f, top + h * 0.08f); p.lineTo(r, base); p.closeFill() }
                2 -> { p.rect(l, top + (r - l) * 0.5f, r, base); p.oval(l, top, r, top + (r - l)) }
                3 -> { p.rect(l, top + h * 0.2f, r, base); p.rect(l + (r - l) * 0.15f, top, r + (r - l) * 0.15f, top + h * 0.22f) }
                else -> p.rect(l, top, r, base)
            }
            // lit windows (a few dots per tower, deterministic)
            p.fill(a(light, 0xB0))
            var y = top + h * 0.08f
            while (y < base - h * 0.03f) { if (rnd() > 0.35f) p.circle(cx + (rnd() - 0.5f) * (r - l) * 0.6f, y, m * 0.004f); y += h * 0.045f }
            k += 4
        }
        // the bay: dark water with broken reflections
        p.fill(a(tower, 0xC0)); p.rect(0f, base, w, h)
        p.fill(a(light, 0x58))
        for (q in 0 until 22) { val x = w * (q + 0.5f) / 22f; val y = base + (h - base) * (0.2f + 0.6f * rnd()); p.line(x - m * 0.02f, y, x + m * 0.02f, y, max(1f, m * 0.004f)) }
    }

    /** Desert dunes at sunset: a low sun, three layers of dunes with soft ridge light. */
    private fun dunes(p: Pen, w: Float, h: Float, m: Float, sun: Int, sand: Int) {
        p.glow(w * 0.68f, h * 0.46f, m * 0.8f, a(sun, 0x70))
        p.fill(a(sun, 0xE8)); p.circle(w * 0.68f, h * 0.46f, m * 0.12f)
        p.fill(a(sun, 0x40)); for (q in 0 until 4) { val y = h * (0.12f + q * 0.07f); p.line(w * (0.1f + q * 0.05f), y, w * (0.38f + q * 0.04f), y, max(1f, m * 0.005f)) }
        val layers = 3
        for (i in 0 until layers) {
            val y0 = h * (0.56f + i * 0.13f); val amp = h * (0.10f - i * 0.02f)
            p.moveTo(0f, y0 + amp * 0.3f)
            p.quadTo(w * (0.22f + i * 0.08f), y0 - amp, w * (0.5f + i * 0.03f), y0 + amp * 0.1f)
            p.quadTo(w * (0.78f - i * 0.05f), y0 + amp * 0.9f, w, y0 - amp * 0.4f)
            p.lineTo(w, h); p.lineTo(0f, h)
            p.fill(a(mix(sand, 0xFF000000.toInt(), i * 0.22f), 0xC0 + i * 0x18)); p.closeFill()
        }
        seed = 52
        p.fill(a(sun, 0x60))
        for (k in 0 until 14) p.circle(w * rnd(), h * (0.62f + rnd() * 0.35f), m * (0.002f + rnd() * 0.003f))
    }

    /** Qatar National Day (18 December): maroon and white fireworks over a faint serrated band. */
    private fun qatarDay(p: Pen, w: Float, h: Float, m: Float, white: Int, maroon: Int) {
        serratedBand(p, 0f, w * 0.06f, w * 0.03f, h, a(white, 0x48))
        p.glow(w * 0.55f, h * 0.45f, m * 0.8f, a(maroon, 0x60))
        val lw = max(1f, m * 0.006f)
        burst(p, w * 0.30f, h * 0.28f, m * 0.20f, a(white, 0xC8), lw)
        burst(p, w * 0.72f, h * 0.22f, m * 0.24f, a(maroon, 0xE0), lw)
        burst(p, w * 0.86f, h * 0.70f, m * 0.14f, a(white, 0x98), lw)
        burst(p, w * 0.44f, h * 0.74f, m * 0.12f, a(maroon, 0xC0), lw)
        seed = 18
        p.fill(a(white, 0x90))
        for (k in 0 until 26) star5(p, w * (0.1f + rnd() * 0.9f), h * rnd() * 0.95f, m * (0.006f + rnd() * 0.010f))
    }

    /** The Gulf: waves, a dhow's lateen sail on the horizon, a string of pearls. */
    private fun pearlSea(p: Pen, w: Float, h: Float, m: Float, sea: Int, pearl: Int) {
        p.glow(w * 0.82f, h * 0.12f, m * 0.5f, a(pearl, 0x90))
        // dhow (hull, mast, curved triangular sail)
        val bx = w * 0.24f; val by = h * 0.56f; val s = m * 0.28f
        p.fill(a(sea, 0xB0))
        p.moveTo(bx - s * 0.55f, by); p.quadTo(bx, by + s * 0.22f, bx + s * 0.6f, by - s * 0.05f); p.lineTo(bx + s * 0.45f, by + s * 0.12f); p.lineTo(bx - s * 0.4f, by + s * 0.12f); p.closeFill()
        p.line(bx, by, bx, by - s * 0.95f, max(1f, m * 0.005f))
        p.fill(a(pearl, 0xE0))
        p.moveTo(bx - s * 0.05f, by - s * 1.0f); p.quadTo(bx + s * 0.55f, by - s * 0.55f, bx + s * 0.55f, by - s * 0.08f); p.lineTo(bx + s * 0.02f, by - s * 0.08f); p.closeFill()
        // waves
        for (i in 0..3) {
            val y0 = h * (0.62f + i * 0.10f); val amp = m * (0.035f - i * 0.004f); val seg = w / 5f
            p.moveTo(0f, y0)
            for (q in 0 until 5) p.quadTo(seg * q + seg / 2f, y0 + if ((q + i) % 2 == 0) -amp else amp, seg * (q + 1), y0)
            p.lineTo(w, h); p.lineTo(0f, h)
            p.fill(a(sea, 0x38 + i * 0x16)); p.closeFill()
        }
        // a string of pearls (white with a soft shadow and highlight)
        val n = 9
        for (q in 0 until n) {
            val f = q / (n - 1f); val cx = w * (0.58f + 0.36f * f); val cy = h * (0.30f + 0.22f * (f - 0.5f) * (f - 0.5f) * 4f)
            val r = m * 0.032f
            p.fill(a(sea, 0x50)); p.circle(cx + r * 0.15f, cy + r * 0.2f, r)
            p.fill(a(pearl, 0xF0)); p.circle(cx, cy, r)
            p.fill(a(0xFFFFFFFF.toInt(), 0xE0)); p.circle(cx - r * 0.3f, cy - r * 0.32f, r * 0.28f)
        }
    }

    // ------------------------------------------------------------------ v3.16 Liberation War 1971
    /** Red sun rising over a green paddy land (the flag's sun and field), soft rays and furrows. */
    private fun muktiSun(p: Pen, w: Float, h: Float, m: Float, red: Int, green: Int) {
        val hz = h * 0.60f; val cx = w * 0.46f; val r = m * 0.30f
        p.glow(cx, hz, m * 0.95f, a(red, 0x48))
        p.fill(a(red, 0x30))
        for (k in 0 until 13) {
            val an = PI + k * PI / 12; val ca = cos(an).toFloat(); val sa = sin(an).toFloat()
            p.moveTo(cx + ca * r * 1.15f, hz + sa * r * 1.15f)
            p.lineTo(cx + (ca * 2.6f - sa * 0.07f) * r, hz + (sa * 2.6f + ca * 0.07f) * r)
            p.lineTo(cx + (ca * 2.6f + sa * 0.07f) * r, hz + (sa * 2.6f - ca * 0.07f) * r); p.closeFill()
        }
        p.save(); p.clip(0f, 0f, w, hz)
        p.fill(a(red, 0xE0)); p.circle(cx, hz, r)
        p.restore()
        // the field: furrows that sweep towards the horizon
        p.fill(a(green, 0x70)); p.rect(0f, hz, w, h)
        for (i in 0..5) {
            val y = hz + (h - hz) * (i + 1) / 7f
            p.fill(a(mix(green, 0xFFFFFFFF.toInt(), 0.25f), 0x30 + i * 6))
            p.moveTo(0f, y); p.quadTo(w * 0.5f, y - (h - hz) * 0.10f, w, y + (h - hz) * 0.04f); p.lineTo(w, y + (h - hz) * 0.07f)
            p.quadTo(w * 0.5f, y - (h - hz) * 0.03f, 0f, y + (h - hz) * 0.05f); p.closeFill()
        }
        // paddy stalks on the horizon line
        seed = 71
        val lw = max(1f, m * 0.006f)
        for (k in 0 until 26) {
            val x = w * (k + rnd() * 0.6f) / 26f; val tall = m * (0.05f + rnd() * 0.06f); val lean = (rnd() - 0.5f) * tall * 0.8f
            p.fill(a(mix(green, 0xFF000000.toInt(), 0.2f), 0xC0)); p.moveTo(x, hz + m * 0.01f); p.quadTo(x, hz - tall * 0.5f, x + lean, hz - tall); p.strokePath(lw)
            p.fill(a(0xFFE9C46A.toInt(), 0xB0)); p.oval(x + lean - lw * 1.4f, hz - tall - lw * 2.6f, x + lean + lw * 1.4f, hz - tall + lw * 1.2f)
        }
    }

    /** শিখা চিরন্তন: the eternal flame on a stepped stone plinth, embers rising, red-gold light. */
    private fun shikha(p: Pen, w: Float, h: Float, m: Float, flame: Int, red: Int) {
        val cx = w * 0.5f; val base = h * 0.80f
        p.glow(cx, base - m * 0.22f, m * 0.75f, a(flame, 0x55))
        p.glow(cx, base - m * 0.12f, m * 0.35f, a(red, 0x50))
        // plinth steps
        val stone = 0xFFB8AEA2.toInt()
        p.fill(a(stone, 0x2C)); p.rect(w * 0.06f, base + h * 0.10f, w * 0.94f, h)
        p.fill(a(stone, 0x40)); p.rect(w * 0.18f, base + h * 0.05f, w * 0.82f, base + h * 0.10f)
        p.fill(a(stone, 0x58)); p.rect(w * 0.30f, base, w * 0.70f, base + h * 0.05f)
        p.fill(a(stone, 0x80)); p.rrect(cx - m * 0.14f, base - m * 0.04f, cx + m * 0.14f, base, m * 0.01f)
        // flame: three tongues, outer red → inner gold
        fun tongue(sc: Float, lean: Float, c: Int) {
            val hh = m * 0.42f * sc; val ww = m * 0.13f * sc; val y0 = base - m * 0.04f
            p.fill(c)
            p.moveTo(cx - ww, y0); p.quadTo(cx - ww * 1.25f, y0 - hh * 0.45f, cx + lean, y0 - hh)
            p.quadTo(cx + ww * 1.1f, y0 - hh * 0.5f, cx + ww, y0); p.closeFill()
        }
        tongue(1f, m * 0.03f, a(red, 0xC8)); tongue(0.78f, -m * 0.02f, a(flame, 0xD8)); tongue(0.5f, m * 0.01f, a(0xFFFFE08A.toInt(), 0xE8))
        // embers
        seed = 52
        for (k in 0 until 18) {
            val ex = cx + (rnd() - 0.5f) * m * 0.7f; val ey = base - m * (0.45f + rnd() * 0.5f)
            p.fill(a(if (k % 3 == 0) red else flame, 0x50 + (rnd() * 0x60).toInt())); p.circle(ex, ey, m * (0.004f + rnd() * 0.007f))
        }
    }

    /** শহীদ বুদ্ধিজীবী স্মৃতিসৌধ (Rayer Bazar), abstract: a curved brick wall with its square opening, still water below. */
    private fun rayerBazar(p: Pen, w: Float, h: Float, m: Float, brick: Int, water: Int, bg: Int) {
        val wl = h * 0.74f
        p.glow(w * 0.72f, h * 0.28f, m * 0.6f, a(brick, 0x30))
        // the wall: tall on the left, curving down and away to the right
        val top0 = h * 0.12f; val l = w * 0.08f; val r = w * 0.96f
        p.fill(a(brick, 0xC0)); p.moveTo(l, wl); p.lineTo(l, top0); p.quadTo(w * 0.55f, top0 + h * 0.02f, r, h * 0.50f); p.lineTo(r, wl); p.closeFill()
        // brick courses
        val lw = max(1f, m * 0.003f)
        p.fill(a(mix(brick, 0xFF000000.toInt(), 0.35f), 0x70))
        for (i in 1..9) {
            val f = i / 10f; val y = wl - (wl - top0) * f
            // follow the curve: the course ends where the wall top drops below it
            var xr = r; var k = 0
            while (k < 24) { val t = k / 24f; val u = 1 - t; val tx = u * u * l + 2 * u * t * (w * 0.55f) + t * t * r; val ty = u * u * top0 + 2 * u * t * (top0 + h * 0.02f) + t * t * (h * 0.50f); if (ty > y) { xr = tx; break }; k++ }
            p.line(l, y, xr, y, lw)
        }
        // the square opening (a window of sky), lighter frame
        val sx = w * 0.30f; val sy = h * 0.30f; val ss = m * 0.22f
        p.fill(a(mix(bg, 0xFFFFFFFF.toInt(), 0.12f), 0xFF)); p.rect(sx, sy, sx + ss, sy + ss)
        p.fill(a(0xFFF42A41.toInt(), 0x90)); p.circle(sx + ss * 0.5f, sy + ss * 0.55f, ss * 0.22f)
        // water with the wall's reflection
        p.fill(a(water, 0x30)); p.rect(0f, wl, w, h)
        p.fill(a(brick, 0x38)); p.moveTo(l, wl); p.lineTo(l, wl + (wl - top0) * 0.32f); p.quadTo(w * 0.55f, wl + (wl - top0) * 0.30f, r, wl + (wl - h * 0.5f) * 0.32f); p.lineTo(r, wl); p.closeFill()
        p.fill(a(0xFFFFFFFF.toInt(), 0x28))
        for (i in 0 until 5) { val y = wl + (h - wl) * (0.15f + i * 0.18f); p.line(w * (0.1f + i * 0.07f), y, w * (0.5f + i * 0.08f), y, lw * 1.3f) }
    }

    // Bangladesh outline, (lon − 88) / 4.7 and (26.7 − lat) / 6 of the border's main turns (simplified)
    private val MAP = floatArrayOf(
        0.09f, 0.02f, 0.21f, 0.07f, 0.28f, 0.13f, 0.38f, 0.13f, 0.40f, 0.22f, 0.47f, 0.25f, 0.64f, 0.25f, 0.83f, 0.25f, 0.94f, 0.28f,
        0.96f, 0.36f, 0.90f, 0.42f, 0.80f, 0.44f, 0.72f, 0.47f, 0.68f, 0.58f, 0.75f, 0.62f, 0.83f, 0.56f, 0.91f, 0.62f,
        0.98f, 0.78f, 0.92f, 0.90f, 0.92f, 1.00f, 0.86f, 0.92f, 0.81f, 0.75f, 0.74f, 0.68f, 0.64f, 0.68f, 0.55f, 0.75f, 0.47f, 0.80f,
        0.34f, 0.80f, 0.21f, 0.83f, 0.21f, 0.70f, 0.19f, 0.58f, 0.15f, 0.52f, 0.02f, 0.42f, 0.00f, 0.35f, 0.13f, 0.27f, 0.19f, 0.23f,
        0.09f, 0.15f, 0.02f, 0.12f)

    /** ১৬ ডিসেম্বর: the map of Bangladesh in flag green with the red sun, victory fireworks around it. */
    private fun bdMap(p: Pen, w: Float, h: Float, m: Float, green: Int, red: Int) {
        val gold = 0xFFFFD166.toInt(); val lw = max(1f, m * 0.006f)
        val mh = m * 0.86f; val mw = mh * 0.71f; val ox = w * 0.5f - mw / 2f; val oy = h * 0.5f - mh / 2f
        p.glow(w * 0.5f, h * 0.5f, m * 0.7f, a(green, 0x60))
        p.fill(a(green, 0xF0))
        var k = 0
        while (k < MAP.size) { val x = ox + MAP[k] * mw; val y = oy + MAP[k + 1] * mh; if (k == 0) p.moveTo(x, y) else p.lineTo(x, y); k += 2 }
        p.closeFill()
        p.fill(a(0xFFFFFFFF.toInt(), 0x70))
        k = 0
        while (k < MAP.size) { val x = ox + MAP[k] * mw; val y = oy + MAP[k + 1] * mh; if (k == 0) p.moveTo(x, y) else p.lineTo(x, y); k += 2 }
        p.lineTo(ox + MAP[0] * mw, oy + MAP[1] * mh); p.strokePath(lw)
        p.fill(a(red, 0xE8)); p.circle(ox + mw * 0.47f, oy + mh * 0.47f, mh * 0.12f)
        burst(p, w * 0.13f, h * 0.24f, m * 0.15f, a(gold, 0xB0), lw)
        burst(p, w * 0.87f, h * 0.20f, m * 0.18f, a(red, 0xC0), lw)
        burst(p, w * 0.86f, h * 0.76f, m * 0.12f, a(0xFFFFFFFF.toInt(), 0x90), lw)
        burst(p, w * 0.11f, h * 0.78f, m * 0.11f, a(red, 0xA0), lw)
        seed = 1971
        p.fill(a(gold, 0x90))
        for (q in 0 until 22) star5(p, w * rnd(), h * rnd() * 0.95f, m * (0.007f + rnd() * 0.01f))
    }

    // ------------------------------------------------------------------ v3.16 love
    /** A heart of quadratic curves around (cx, cy), half-width ≈ r. */
    private fun heart(p: Pen, cx: Float, cy: Float, r: Float) {
        p.moveTo(cx, cy + r)
        p.quadTo(cx - r * 1.05f, cy + r * 0.40f, cx - r, cy - r * 0.15f)
        p.quadTo(cx - r * 0.95f, cy - r * 0.78f, cx - r * 0.5f, cy - r * 0.76f)
        p.quadTo(cx - r * 0.12f, cy - r * 0.74f, cx, cy - r * 0.34f)
        p.quadTo(cx + r * 0.12f, cy - r * 0.74f, cx + r * 0.5f, cy - r * 0.76f)
        p.quadTo(cx + r * 0.95f, cy - r * 0.78f, cx + r, cy - r * 0.15f)
        p.quadTo(cx + r * 1.05f, cy + r * 0.40f, cx, cy + r)
        p.closeFill()
    }

    private fun hearts(p: Pen, w: Float, h: Float, m: Float, c1: Int, c2: Int) {
        p.glow(w * 0.80f, h * 0.30f, m * 0.7f, a(c1, 0x50))
        p.glow(w * 0.12f, h * 0.85f, m * 0.6f, a(c2, 0x30))
        p.fill(a(c1, 0xB0)); heart(p, w * 0.80f, h * 0.32f, m * 0.17f)
        p.fill(a(c2, 0x90)); heart(p, w * 0.67f, h * 0.55f, m * 0.08f)
        seed = 214
        for (k in 0 until 22) {
            val x = w * rnd(); val y = h * rnd(); val r = m * (0.02f + rnd() * 0.045f)
            p.save(); p.rotate((rnd() - 0.5f) * 40f, x, y)
            p.fill(a(if (k % 2 == 0) c1 else c2, 0x30 + (rnd() * 0x50).toInt())); heart(p, x, y, r)
            p.restore()
        }
    }

    private fun rose(p: Pen, cx: Float, cy: Float, r: Float, petal: Int, leaf: Int) {
        p.fill(a(leaf, 0x90))
        p.save(); p.rotate(-35f, cx, cy); p.oval(cx + r * 0.7f, cy - r * 0.28f, cx + r * 1.7f, cy + r * 0.28f); p.restore()
        p.save(); p.rotate(150f, cx, cy); p.oval(cx + r * 0.7f, cy - r * 0.24f, cx + r * 1.5f, cy + r * 0.24f); p.restore()
        for (k in 0 until 5) {
            p.save(); p.rotate(k * 72f + 10f, cx, cy)
            p.fill(a(petal, 0x70)); p.oval(cx - r * 0.55f, cy - r * 1.0f, cx + r * 0.55f, cy - r * 0.05f)
            p.restore()
        }
        p.fill(a(mix(petal, 0xFF000000.toInt(), 0.12f), 0xC0)); p.circle(cx, cy, r * 0.55f)
        // the bud's spiral
        p.fill(a(0xFFFFFFFF.toInt(), 0x60))
        p.moveTo(cx - r * 0.38f, cy + r * 0.05f); p.quadTo(cx - r * 0.3f, cy - r * 0.4f, cx + r * 0.1f, cy - r * 0.32f)
        p.quadTo(cx + r * 0.4f, cy - r * 0.15f, cx + r * 0.18f, cy + r * 0.15f); p.quadTo(cx - r * 0.05f, cy + r * 0.3f, cx - r * 0.12f, cy)
        p.strokePath(max(1f, r * 0.07f))
    }

    private fun roses(p: Pen, w: Float, h: Float, m: Float, petal: Int, leaf: Int) {
        p.glow(w * 0.85f, h * 0.15f, m * 0.6f, a(petal, 0x30))
        rose(p, w * 0.88f, h * 0.18f, m * 0.13f, petal, leaf)
        rose(p, w * 0.10f, h * 0.84f, m * 0.11f, petal, leaf)
        rose(p, w * 0.62f, h * 0.90f, m * 0.07f, petal, leaf)
        seed = 1402
        for (k in 0 until 16) {
            val x = w * rnd(); val y = h * rnd(); val r = m * (0.012f + rnd() * 0.02f)
            p.save(); p.rotate(rnd() * 180f, x, y); p.fill(a(petal, 0x38 + (rnd() * 0x40).toInt())); p.oval(x - r, y - r * 0.6f, x + r, y + r * 0.6f); p.restore()
        }
    }

    /** One continuous line that loops into hearts as it crosses the keyboard (single-line drawing style). */
    private fun loveLine(p: Pen, w: Float, h: Float, m: Float, c1: Int, c2: Int) {
        p.glow(w * 0.5f, h * 0.5f, m * 0.6f, a(c2, 0x40))
        val y = h * 0.62f; val lw = max(1.2f, m * 0.008f); val r = m * 0.09f
        p.fill(a(c1, 0xA0))
        p.moveTo(0f, y + m * 0.04f); p.quadTo(w * 0.12f, y - m * 0.06f, w * 0.24f, y)
        // loop 1 (a heart drawn with the line)
        val hx = w * 0.32f
        p.quadTo(hx - r * 1.2f, y - r * 0.6f, hx - r * 0.6f, y - r * 1.5f); p.quadTo(hx - r * 0.1f, y - r * 1.9f, hx, y - r * 1.2f)
        p.quadTo(hx + r * 0.1f, y - r * 1.9f, hx + r * 0.6f, y - r * 1.5f); p.quadTo(hx + r * 1.2f, y - r * 0.6f, hx, y + r * 0.1f)
        p.quadTo(w * 0.45f, y + m * 0.08f, w * 0.58f, y - m * 0.02f)
        val hx2 = w * 0.70f; val r2 = r * 1.5f
        p.quadTo(hx2 - r2 * 1.2f, y - r2 * 0.6f, hx2 - r2 * 0.6f, y - r2 * 1.5f); p.quadTo(hx2 - r2 * 0.1f, y - r2 * 1.9f, hx2, y - r2 * 1.2f)
        p.quadTo(hx2 + r2 * 0.1f, y - r2 * 1.9f, hx2 + r2 * 0.6f, y - r2 * 1.5f); p.quadTo(hx2 + r2 * 1.2f, y - r2 * 0.6f, hx2, y + r2 * 0.1f)
        p.quadTo(w * 0.85f, y + m * 0.08f, w, y - m * 0.03f)
        p.strokePath(lw)
        seed = 1402
        p.fill(a(c2, 0x90))
        for (k in 0 until 10) { val x = w * rnd(); val yy = h * rnd() * 0.45f; heart(p, x, yy, m * (0.012f + rnd() * 0.016f)) }
    }

    private fun star5(p: Pen, cx: Float, cy: Float, r: Float) {
        for (k in 0 until 10) {
            val rr = if (k % 2 == 0) r else r * 0.42f
            val ang = -PI / 2 + k * PI / 5
            val x = cx + (rr * cos(ang)).toFloat(); val y = cy + (rr * sin(ang)).toFloat()
            if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.closeFill()
    }

    /** Eight-pointed star outline (two squares at 45°), the base unit of the geometric patterns. */
    private fun star8(p: Pen, cx: Float, cy: Float, r: Float, width: Float) {
        for (k in 0..16) {
            val rr = if (k % 2 == 0) r else r * 0.76f
            val ang = k * PI / 8
            val x = cx + (rr * cos(ang)).toFloat(); val y = cy + (rr * sin(ang)).toFloat()
            if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.strokePath(width)
    }

    private fun lattice(p: Pen, w: Float, h: Float, m: Float, c: Int) {
        p.fill(c)
        val s = m * 0.26f; val lw = max(1f, m * 0.005f)
        var y = 0f; var row = 0
        while (y < h + s) {
            var x = if (row % 2 == 0) 0f else s / 2f
            while (x < w + s) { star8(p, x, y, s * 0.42f, lw); p.ring(x, y, s * 0.16f, lw); x += s }
            y += s / 2f; row++
        }
    }

    private fun moon(p: Pen, cx: Float, cy: Float, r: Float, moonC: Int, starC: Int) {
        p.glow(cx, cy, r * 2.6f, a(moonC, 0x40))
        p.fill(moonC); p.crescent(cx, cy, r, r * 0.42f, -r * 0.16f, r * 0.86f)
        p.fill(starC); star5(p, cx + r * 0.62f, cy - r * 0.12f, r * 0.26f)
    }

    private fun shaheedMinar(p: Pen, w: Float, h: Float, m: Float, white: Int, red: Int) {
        val cx = w * 0.5f; val base = h * 0.88f
        p.glow(cx, h * 0.40f, m * 0.55f, a(red, 0x40))
        p.fill(a(red, 0xA0)); p.circle(cx, h * 0.40f, m * 0.24f)
        val lw = max(1.2f, m * 0.012f)
        p.fill(a(white, 0x88))
        fun frame(fcx: Float, fw: Float, top: Float, bars: Int) {
            val l = fcx - fw / 2; val r = fcx + fw / 2
            p.moveTo(l, base); p.lineTo(l, top); p.lineTo(r, top); p.lineTo(r, base); p.strokePath(lw)
            for (b in 1 until bars) { val x = l + fw * b / bars; p.line(x, top, x, base, lw * 0.6f) }
        }
        // two pairs of side frames
        frame(w * 0.20f, w * 0.075f, h * 0.52f, 3); frame(w * 0.80f, w * 0.075f, h * 0.52f, 3)
        frame(w * 0.33f, w * 0.085f, h * 0.43f, 4); frame(w * 0.67f, w * 0.085f, h * 0.43f, 4)
        // the tall centre frame, its top bent forward (drawn leaning)
        val l = w * 0.44f; val r = w * 0.56f; val bend = h * 0.33f; val top = h * 0.17f; val lean = w * 0.025f
        p.moveTo(l, base); p.lineTo(l, bend); p.lineTo(l + lean, top); p.lineTo(r + lean, top); p.lineTo(r, bend); p.lineTo(r, base); p.strokePath(lw)
        p.line(l, bend, r, bend, lw * 0.8f)
        for (b in 1 until 5) { val x = l + (r - l) * b / 5f; p.line(x, bend, x, base, lw * 0.6f); p.line(x, bend, x + lean, top, lw * 0.6f) }
        // plinth and steps
        p.fill(a(white, 0x55)); p.rect(w * 0.14f, base, w * 0.86f, base + h * 0.025f)
        p.fill(a(white, 0x33)); p.rect(w * 0.08f, base + h * 0.025f, w * 0.92f, base + h * 0.05f)
        // floral tribute: red and white blossoms at the base
        seed = 21
        for (k in 0 until 14) {
            val fx = w * (0.06f + rnd() * 0.88f); val fy = base + h * (0.055f + rnd() * 0.06f); val fr = m * (0.012f + rnd() * 0.012f)
            p.fill(a(if (k % 3 == 0) white else red, 0xB0))
            for (q in 0 until 5) { val an = q * 2 * PI / 5; p.circle(fx + (fr * cos(an)).toFloat(), fy + (fr * sin(an)).toFloat(), fr * 0.7f) }
        }
    }

    private fun smritiSoudho(p: Pen, w: Float, h: Float, m: Float, light: Int, red: Int, bg: Int) {
        val cx = w * 0.5f; val base = h * 0.90f
        p.glow(cx, h * 0.36f, m * 0.5f, a(red, 0x45))
        p.fill(a(red, 0xB8)); p.circle(cx, h * 0.36f, m * 0.2f)
        for (i in 0..6) {
            val hw = w * (0.42f - i * 0.05f); val apex = h * (0.74f - i * 0.075f)
            val lightFace = mix(bg, light, 0.30f + i * 0.08f); val darkFace = mix(bg, light, 0.14f + i * 0.06f)
            p.fill(a(lightFace, 0xE0)); p.moveTo(cx, apex); p.lineTo(cx - hw, base); p.lineTo(cx, base); p.closeFill()
            p.fill(a(darkFace, 0xE0)); p.moveTo(cx, apex); p.lineTo(cx + hw, base); p.lineTo(cx, base); p.closeFill()
        }
        p.fill(a(light, 0x40)); p.rect(0f, base, w, base + h * 0.02f)
    }

    private fun burst(p: Pen, cx: Float, cy: Float, r: Float, c: Int, lw: Float) {
        p.fill(c)
        for (k in 0 until 18) {
            val an = k * 2 * PI / 18; val ca = cos(an).toFloat(); val sa = sin(an).toFloat()
            p.line(cx + ca * r * 0.3f, cy + sa * r * 0.3f, cx + ca * r * 0.86f, cy + sa * r * 0.86f, lw)
            p.circle(cx + ca * r, cy + sa * r, lw * 1.1f)
        }
    }

    private fun victory(p: Pen, w: Float, h: Float, m: Float, gold: Int, red: Int) {
        p.glow(w * 0.45f, h * 0.5f, m * 0.7f, a(red, 0x40))
        p.fill(a(red, 0x88)); p.circle(w * 0.45f, h * 0.5f, m * 0.30f)
        val lw = max(1f, m * 0.006f)
        burst(p, w * 0.16f, h * 0.22f, m * 0.16f, a(gold, 0xB0), lw)
        burst(p, w * 0.82f, h * 0.18f, m * 0.20f, a(0xFFFFFFFF.toInt(), 0x90), lw)
        burst(p, w * 0.88f, h * 0.70f, m * 0.13f, a(red, 0xD0), lw)
        burst(p, w * 0.10f, h * 0.78f, m * 0.11f, a(gold, 0x90), lw)
        seed = 16
        p.fill(a(gold, 0x90))
        for (k in 0 until 26) star5(p, w * rnd(), h * rnd() * 0.9f, m * (0.008f + rnd() * 0.012f))
    }

    private fun petals(p: Pen, cx: Float, cy: Float, n: Int, rIn: Float, rOut: Float, wid: Float, c: Int) {
        p.fill(c)
        for (k in 0 until n) {
            p.save(); p.rotate(k * 360f / n, cx, cy)
            p.oval(cx - wid, cy - rOut, cx + wid, cy - rIn)
            p.restore()
        }
    }

    private fun alpona(p: Pen, w: Float, h: Float, m: Float, red: Int, yellow: Int) {
        fun rosette(cx: Float, cy: Float, R: Float) {
            val lw = max(1f, m * 0.007f)
            petals(p, cx, cy, 16, R * 0.62f, R, R * 0.07f, a(red, 0x3C))
            petals(p, cx, cy, 8, R * 0.22f, R * 0.56f, R * 0.12f, a(red, 0x46))
            p.fill(a(red, 0x50)); p.ring(cx, cy, R * 0.6f, lw); p.ring(cx, cy, R * 1.06f, lw)
            p.fill(a(yellow, 0x80)); p.circle(cx, cy, R * 0.14f)
            p.fill(a(red, 0x5A))
            for (k in 0 until 24) { val an = k * 2 * PI / 24; p.circle(cx + (R * 1.14f * cos(an)).toFloat(), cy + (R * 1.14f * sin(an)).toFloat(), R * 0.025f) }
        }
        rosette(w * 0.5f, h * 0.55f, m * 0.40f)
        rosette(0f, h, m * 0.30f); rosette(w, h, m * 0.30f); rosette(0f, 0f, m * 0.22f); rosette(w, 0f, m * 0.22f)
        // festive bunting along the top
        val n = 14; val seg = w / n; val y0 = h * 0.02f
        for (k in 0 until n) {
            p.fill(a(if (k % 2 == 0) red else yellow, 0x99))
            val x = k * seg; p.moveTo(x, y0); p.lineTo(x + seg, y0); p.lineTo(x + seg / 2f, y0 + seg * 0.8f); p.closeFill()
        }
    }

    private fun flower(p: Pen, cx: Float, cy: Float, r: Float, petal: Int, heart: Int) {
        petals(p, cx, cy, 12, r * 0.2f, r, r * 0.22f, petal)
        petals(p, cx, cy, 8, r * 0.15f, r * 0.62f, r * 0.2f, petal)
        p.fill(heart); p.circle(cx, cy, r * 0.24f)
    }

    private fun marigold(p: Pen, w: Float, h: Float, m: Float, orange: Int, red: Int) {
        p.glow(w * 0.85f, h * 0.15f, m * 0.6f, a(orange, 0x40))
        val spots = floatArrayOf(0.08f, 0.2f, 0.13f, 0.30f, 0.72f, 0.10f, 0.55f, 0.08f, 0.07f, 0.92f, 0.11f, 0.24f, 0.10f, 0.86f, 0.12f,
            0.90f, 0.55f, 0.10f, 0.50f, 0.50f, 0.07f, 0.66f, 0.84f, 0.13f, 0.30f, 0.78f, 0.09f, 0.95f, 0.30f, 0.08f)
        var k = 0
        while (k < spots.size) {
            val cx = w * spots[k]; val cy = h * spots[k + 1]; val r = m * spots[k + 2] * 1.25f
            p.fill(a(0xFF4C8C2B.toInt(), 0x50))
            p.save(); p.rotate(35f, cx, cy); p.oval(cx + r * 0.6f, cy - r * 0.25f, cx + r * 1.6f, cy + r * 0.25f); p.restore()
            flower(p, cx, cy, r, a(if (k % 2 == 0) orange else mix(orange, 0xFFFFD54F.toInt(), 0.6f), 0x88), a(red, 0xA0))
            k += 3
        }
    }

    private fun paddy(p: Pen, w: Float, h: Float, m: Float, gold: Int, green: Int) {
        p.glow(w * 0.82f, h * 0.12f, m * 0.6f, a(gold, 0x48))
        seed = 9
        val n = 11
        for (s in 0 until n) {
            val x0 = w * (0.04f + s * 0.92f / (n - 1)) + (rnd() - 0.5f) * w * 0.03f
            val topY = h * (0.30f + rnd() * 0.22f); val bend = w * (0.05f + rnd() * 0.06f) * (if (s % 2 == 0) 1 else -1)
            val c1x = x0; val c1y = (h + topY) / 2f; val x1 = x0 + bend; val lw = max(1f, m * 0.008f)
            p.fill(a(green, 0x88)); p.moveTo(x0, h); p.quadTo(c1x, c1y, x1, topY); p.strokePath(lw)
            // leaves
            p.fill(a(green, 0x55)); p.moveTo(x0, h); p.quadTo(x0 - bend * 1.2f, h * 0.75f, x0 - bend * 1.6f, h * 0.55f); p.strokePath(lw * 1.6f)
            // grains along the top third of the stalk, alternating sides
            val g = m * 0.016f
            for (q in 0 until 9) {
                val t = 0.62f + q * 0.042f; val u = 1 - t
                val gx = u * u * x0 + 2 * u * t * c1x + t * t * x1; val gy = u * u * h + 2 * u * t * c1y + t * t * topY
                val side = if (q % 2 == 0) 1f else -1f
                p.fill(a(gold, 0xB8)); p.save(); p.rotate(side * 32f, gx, gy); p.oval(gx - g * 0.55f + side * g, gy - g * 1.25f, gx + g * 0.55f + side * g, gy + g * 1.25f); p.restore()
            }
        }
    }

    private fun rain(p: Pen, w: Float, h: Float, m: Float, blue: Int, kadam: Int) {
        // clouds
        p.fill(a(blue, 0x2A))
        for (k in 0 until 7) p.circle(w * (k / 6f), h * 0.02f, m * (0.12f + (k % 3) * 0.04f))
        seed = 33
        p.fill(a(blue, 0x55))
        val lw = max(1f, m * 0.004f)
        for (k in 0 until 70) { val x = w * rnd(); val y = h * rnd(); val l = m * (0.03f + rnd() * 0.05f); p.line(x, y, x - l * 0.35f, y + l, lw) }
        // ripples
        p.fill(a(blue, 0x40))
        for (k in 0 until 4) { val x = w * (0.15f + k * 0.24f); val y = h * (0.9f + (k % 2) * 0.05f); p.ring(x, y, m * 0.03f, lw); p.ring(x, y, m * 0.06f, lw * 0.7f) }
        // kadam blossoms (round golden heads with white filaments) and leaves
        fun kadamFlower(cx: Float, cy: Float, r: Float) {
            p.fill(a(0xFF3E7D4B.toInt(), 0x70)); p.save(); p.rotate(-30f, cx, cy); p.oval(cx - r * 2.2f, cy - r * 0.5f, cx - r * 0.6f, cy + r * 0.5f); p.restore()
            p.fill(a(0xFFFFFFFF.toInt(), 0x90))
            for (q in 0 until 28) { val an = q * 2 * PI / 28; p.line(cx, cy, cx + (r * 1.3f * cos(an)).toFloat(), cy + (r * 1.3f * sin(an)).toFloat(), lw) }
            p.fill(a(kadam, 0xD0)); p.circle(cx, cy, r)
        }
        kadamFlower(w * 0.86f, h * 0.28f, m * 0.06f); kadamFlower(w * 0.12f, h * 0.62f, m * 0.05f); kadamFlower(w * 0.62f, h * 0.80f, m * 0.04f)
    }

    private fun kites(p: Pen, w: Float, h: Float, m: Float, c1: Int, c2: Int) {
        val pal = intArrayOf(c1, c2, 0xFF43A047.toInt(), 0xFF1E88E5.toInt(), 0xFF8E24AA.toInt(), 0xFFFFB300.toInt())
        val pos = floatArrayOf(0.14f, 0.22f, -18f, 0.38f, 0.12f, 12f, 0.62f, 0.30f, -8f, 0.86f, 0.16f, 20f, 0.78f, 0.58f, -14f, 0.24f, 0.62f, 10f)
        val lw = max(1f, m * 0.003f)
        var k = 0; var ci = 0
        while (k < pos.size) {
            val cx = w * pos[k]; val cy = h * pos[k + 1]; val s = m * 0.085f
            p.fill(a(0xFF5D4037.toInt(), 0x50)); p.line(cx, cy + s * 1.1f, w * 0.02f, h, lw)
            p.save(); p.rotate(pos[k + 2], cx, cy)
            p.fill(a(pal[ci % pal.size], 0xC0)); p.moveTo(cx, cy - s); p.lineTo(cx - s * 0.75f, cy); p.lineTo(cx, cy + s * 1.1f); p.closeFill()
            p.fill(a(pal[(ci + 1) % pal.size], 0xC0)); p.moveTo(cx, cy - s); p.lineTo(cx + s * 0.75f, cy); p.lineTo(cx, cy + s * 1.1f); p.closeFill()
            p.fill(a(0xFF3E2723.toInt(), 0x60)); p.line(cx, cy - s, cx, cy + s * 1.1f, lw); p.line(cx - s * 0.75f, cy, cx + s * 0.75f, cy, lw)
            // tail with little bows
            p.moveTo(cx, cy + s * 1.1f); p.quadTo(cx + s * 0.5f, cy + s * 1.8f, cx, cy + s * 2.4f); p.strokePath(lw)
            p.fill(a(pal[(ci + 2) % pal.size], 0xC0)); p.circle(cx + s * 0.18f, cy + s * 1.7f, s * 0.09f); p.circle(cx + s * 0.05f, cy + s * 2.2f, s * 0.09f)
            p.restore()
            k += 3; ci++
        }
    }

    private fun eidCrescent(p: Pen, w: Float, h: Float, m: Float, gold: Int, cream: Int) {
        moon(p, w * 0.78f, h * 0.30f, m * 0.20f, a(gold, 0xD8), a(cream, 0xE0))
        // hanging stars on threads
        val xs = floatArrayOf(0.10f, 0.22f, 0.36f, 0.50f, 0.62f)
        val ls = floatArrayOf(0.20f, 0.34f, 0.16f, 0.28f, 0.12f)
        val lw = max(1f, m * 0.003f)
        for (k in xs.indices) {
            val x = w * xs[k]; val y = h * ls[k]
            p.fill(a(cream, 0x50)); p.line(x, 0f, x, y, lw)
            p.fill(a(if (k % 2 == 0) gold else cream, 0xB8)); star5(p, x, y + m * 0.03f, m * 0.035f)
        }
        seed = 7
        p.fill(a(cream, 0x80))
        for (k in 0 until 30) p.circle(w * rnd(), h * (0.1f + rnd() * 0.7f), m * (0.002f + rnd() * 0.004f))
        // scalloped arch border along the bottom
        val n = 9; val seg = w / n; val base = h * 0.97f
        p.fill(a(gold, 0x40))
        p.moveTo(0f, h)
        p.lineTo(0f, base)
        for (q in 0 until n) p.quadTo(q * seg + seg / 2f, base - seg * 0.55f, (q + 1) * seg, base)
        p.lineTo(w, h); p.closeFill()
    }

    private fun lanterns(p: Pen, w: Float, h: Float, m: Float, warm: Int, gold: Int) {
        moon(p, w * 0.14f, h * 0.22f, m * 0.11f, a(gold, 0xC8), a(gold, 0xC8))
        val xs = floatArrayOf(0.34f, 0.50f, 0.66f, 0.82f, 0.94f)
        val ls = floatArrayOf(0.10f, 0.24f, 0.06f, 0.20f, 0.30f)
        val lw = max(1f, m * 0.004f)
        for (k in xs.indices) {
            val cx = w * xs[k]; val top = h * ls[k]; val s = m * (0.055f + (k % 2) * 0.012f)
            p.fill(a(gold, 0x60)); p.line(cx, 0f, cx, top, lw)
            p.glow(cx, top + s * 1.25f, s * 2.6f, a(warm, 0x60))
            p.fill(a(gold, 0xD0)); p.moveTo(cx - s * 0.6f, top + s * 0.42f); p.lineTo(cx, top); p.lineTo(cx + s * 0.6f, top + s * 0.42f); p.closeFill()
            p.fill(a(warm, 0xC8))
            p.moveTo(cx - s * 0.55f, top + s * 0.45f); p.lineTo(cx + s * 0.55f, top + s * 0.45f); p.lineTo(cx + s * 0.75f, top + s * 1.25f)
            p.lineTo(cx + s * 0.45f, top + s * 2.0f); p.lineTo(cx - s * 0.45f, top + s * 2.0f); p.lineTo(cx - s * 0.75f, top + s * 1.25f); p.closeFill()
            p.fill(a(gold, 0xA0)); p.line(cx, top + s * 0.45f, cx, top + s * 2.0f, lw); p.line(cx - s * 0.75f, top + s * 1.25f, cx + s * 0.75f, top + s * 1.25f, lw)
            p.circle(cx, top + s * 2.15f, s * 0.12f)
        }
        seed = 5
        p.fill(a(gold, 0x70))
        for (k in 0 until 22) p.circle(w * rnd(), h * (0.35f + rnd() * 0.6f), m * (0.002f + rnd() * 0.004f))
    }

    /** Mosque skyline silhouette (domes and minarets) along the bottom edge. */
    private fun skyline(p: Pen, w: Float, h: Float, m: Float, c: Int, lamp: Int) {
        val base = h * 0.86f
        p.fill(c); p.rect(0f, base, w, h)
        val domes = floatArrayOf(0.12f, 0.07f, 0.30f, 0.10f, 0.50f, 0.15f, 0.70f, 0.10f, 0.88f, 0.07f)
        var k = 0
        while (k < domes.size) {
            val cx = w * domes[k]; val r = m * domes[k + 1] * 1.1f
            p.fill(c); p.rect(cx - r * 1.05f, base - r * 0.4f, cx + r * 1.05f, base + 1f); p.oval(cx - r, base - r * 1.6f, cx + r, base + r * 0.2f)
            p.rect(cx - r * 0.06f, base - r * 1.95f, cx + r * 0.06f, base - r * 1.5f); p.circle(cx, base - r * 2.0f, r * 0.1f)
            k += 2
        }
        val mins = floatArrayOf(0.21f, 0.40f, 0.60f, 0.79f)
        for (x in mins) {
            val cx = w * x; val mw = m * 0.022f; val top = base - m * 0.36f
            p.fill(c); p.rect(cx - mw, top, cx + mw, base); p.rect(cx - mw * 1.6f, top + m * 0.08f, cx + mw * 1.6f, top + m * 0.1f)
            p.moveTo(cx - mw * 1.2f, top); p.lineTo(cx, top - m * 0.07f); p.lineTo(cx + mw * 1.2f, top); p.closeFill()
            p.fill(lamp); p.circle(cx, top + m * 0.05f, mw * 0.5f)
        }
        p.fill(lamp)
        for (q in 0 until 16) p.circle(w * (q + 0.5f) / 16f, base + h * 0.04f, m * 0.005f)
    }

    private fun nightDomes(p: Pen, w: Float, h: Float, m: Float, starC: Int, domeC: Int) {
        seed = 27
        for (k in 0 until 80) { p.fill(a(starC, 0x50 + (rnd() * 0x90).toInt())); p.circle(w * rnd(), h * rnd() * 0.75f, m * (0.002f + rnd() * 0.005f)) }
        val tw = floatArrayOf(0.18f, 0.20f, 0.74f, 0.12f, 0.45f, 0.35f, 0.88f, 0.42f)
        var k = 0
        while (k < tw.size) {
            val cx = w * tw[k]; val cy = h * tw[k + 1]; val r = m * 0.03f
            p.glow(cx, cy, r * 2.5f, a(starC, 0x50)); p.fill(a(starC, 0xD0))
            p.oval(cx - r * 0.12f, cy - r, cx + r * 0.12f, cy + r); p.oval(cx - r, cy - r * 0.12f, cx + r, cy + r * 0.12f)
            k += 2
        }
        moon(p, w * 0.62f, h * 0.16f, m * 0.08f, a(starC, 0xC0), a(starC, 0xC0))
        p.glow(w * 0.5f, h, m * 0.8f, a(starC, 0x30))
        skyline(p, w, h, m, a(domeC, 0xFF), a(starC, 0xB0))
    }

    private fun moonPhases(p: Pen, w: Float, h: Float, m: Float, silver: Int, blue: Int) {
        seed = 13
        p.fill(a(silver, 0x70))
        for (k in 0 until 50) p.circle(w * rnd(), h * rnd(), m * (0.002f + rnd() * 0.004f))
        val n = 7; val r = min(w / (n * 3.2f), m * 0.06f); val cy0 = h * 0.30f
        p.fill(a(silver, 0x30))
        p.moveTo(w * 0.06f, cy0 + m * 0.08f); p.quadTo(w * 0.5f, cy0 - m * 0.16f, w * 0.94f, cy0 + m * 0.08f); p.strokePath(max(1f, m * 0.003f))
        for (k in 0 until n) {
            val t = k / (n - 1f); val cx = w * (0.06f + t * 0.88f)
            val cy = (1 - t) * (1 - t) * (cy0 + m * 0.08f) + 2 * (1 - t) * t * (cy0 - m * 0.16f) + t * t * (cy0 + m * 0.08f)
            p.fill(a(blue, 0xC0)); p.circle(cx, cy, r)
            p.fill(a(silver, 0x2C)); p.circle(cx, cy, r)
            p.fill(a(silver, 0xD8))
            if (k == n / 2) { p.glow(cx, cy, r * 2.4f, a(silver, 0x50)); p.circle(cx, cy, r) }
            else { val f = (k - n / 2).toFloat() / (n / 2); p.crescent(cx, cy, r, f * r * 1.1f, 0f, r) }
        }
    }
}

/** Mini keyboard picture of a theme: Settings tiles (Android) and the JVM preview renders share it. */
object ThemePreview {
    private val rowsBig = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    fun draw(p: Pen, base: Theme, w: Float, h: Float, diag: Boolean = false, labels: Boolean = true, bnDigits: Boolean = true) {
        val t = Themes.overlay(base)
        if (base.bg2 != 0) { if (diag) p.dGrad(0f, 0f, w, h, base.bg, base.bg2) else p.vGrad(0f, 0f, w, h, base.bg, base.bg2) } else { p.fill(base.bg); p.rect(0f, 0f, w, h) }
        if (base.art != 0) ThemeArt.draw(p, base.art, w, h, base)
        val big = w >= 400f
        if (!big) {
            // tile: strip + 3 rows of keys + space/enter
            val pad = w * 0.07f; val gap = w * 0.025f
            p.fill(t.strip); p.rect(0f, 0f, w, h * 0.16f)
            val top = h * 0.24f; val rowH = (h - top - pad) / 4f
            for (r in 0 until 3) {
                val n = 5; val kw = (w - pad * 2 - gap * (n - 1)) / n
                for (k in 0 until n) {
                    val x = pad + k * (kw + gap); val y = top + r * rowH
                    p.fill(t.key)
                    p.rrect(x, y, x + kw, y + rowH - gap, rowH * 0.22f)
                }
            }
            val y = top + 3 * rowH; val kw = (w - pad * 2 - gap * 4) / 5
            p.fill(t.special); p.rrect(pad, y, pad + kw, y + rowH - gap, rowH * 0.22f)
            p.fill(t.key); p.rrect(pad + kw + gap, y, pad + kw * 4 + gap * 3, y + rowH - gap, rowH * 0.22f)
            p.fill(t.accent); p.rrect(w - pad - kw, y, w - pad, y + rowH - gap, rowH * 0.22f)
            if (labels) { p.fill(t.text); p.text("অ", pad + kw * 0.5f, top + rowH * 0.5f, rowH * 0.62f, true, true); p.text("ক", pad + kw * 1.5f + gap, top + rowH * 0.5f, rowH * 0.62f, false, true) }
            return
        }
        // full keyboard mock: candidate bar, number row (bold, filled), three letter rows, bottom row
        val barH = h * 0.11f
        p.fill(t.strip); p.rect(0f, 0f, w, barH)
        p.fill(t.text); p.text("আমি", w * 0.2f, barH / 2f, barH * 0.42f, false, true)
        p.fill(t.accent); p.rrect(w * 0.36f, barH * 0.16f, w * 0.64f, barH * 0.84f, barH * 0.34f)
        p.fill(t.accentText); p.text("আমার", w * 0.5f, barH / 2f, barH * 0.42f, true, true)
        p.fill(t.text); p.text("আমরা", w * 0.8f, barH / 2f, barH * 0.42f, false, true)
        val gx = w * 0.0052f * 1.0f; val gy = h * 0.012f
        val keyH = (h - barH - gy * 2) / (0.78f + 4f)
        var y = barH + gy
        val digits = if (bnDigits) "১২৩৪৫৬৭৮৯০" else "1234567890"
        val numH = keyH * 0.78f; val kw = w / 10f
        for (i in 0 until 10) {
            val l = i * kw + gx; val r = (i + 1) * kw - gx
            p.vGrad(l, y + gy, r, y + numH - gy, Themes.lift(t.key, t.text, t.dark), t.key)
            p.fill(t.text); p.text(digits.substring(i, i + 1), (l + r) / 2f, y + numH / 2f, numH * 0.5f, true, bnDigits)
        }
        y += numH
        val bn = listOf("ঙযডপটচজহগড়", "ৃোেরকতদ", "ংমনবলসশ")
        rowsBig.forEachIndexed { ri, row ->
            val n = row.length; val units = if (ri == 2) n + 3f else 10f
            var x = (w - units * kw) / 2f
            if (ri == 2) { p.vGrad(x + gx, y + gy, x + kw * 1.5f - gx, y + keyH - gy, t.special, t.special); x += kw * 1.5f }
            for (k in 0 until n) {
                p.fill(t.key); p.rrect(x + gx, y + gy, x + kw - gx, y + keyH - gy, keyH * 0.16f)
                p.fill(t.text); p.text(row.substring(k, k + 1), x + kw / 2f, y + keyH / 2f, keyH * 0.42f, false, false)
                if (ri < bn.size && k < bn[ri].length) { p.fill(t.hint); p.text(bn[ri].substring(k, k + 1), x + kw * 0.78f, y + keyH * 0.26f, keyH * 0.2f, false, true) }
                x += kw
            }
            if (ri == 2) { p.fill(t.special); p.rrect(x + gx, y + gy, x + kw * 1.5f - gx, y + keyH - gy, keyH * 0.16f); p.fill(t.text); p.text("⌫", x + kw * 0.75f, y + keyH / 2f, keyH * 0.4f, false, false) }
            y += keyH
        }
        // bottom row: lang (accent), symbols, space, punct, enter (accent)
        val ws = floatArrayOf(1.6f, 1.2f, 4.6f, 1.0f, 1.6f)
        var x = 0f
        for (k in ws.indices) {
            val r = x + ws[k] * kw
            val c = when (k) { 0, 4 -> t.accent; 2 -> t.key; else -> t.special }
            p.fill(c); p.rrect(x + gx, y + gy, r - gx, y + keyH - gy, keyH * 0.16f)
            val lbl = when (k) { 0 -> "ফনেটিক"; 1 -> "?১২"; 2 -> "MatraKi"; 3 -> "।"; else -> "⏎" }
            p.fill(if (k == 0 || k == 4) t.accentText else if (k == 2) t.hint else t.text)
            p.text(lbl, (x + r) / 2f, y + keyH / 2f, keyH * if (k == 2) 0.3f else 0.32f, k == 0, k != 2 && k != 4)
            x = r
        }
    }
}

/**
 * v3.15 photo theme maths (pure, unit-tested): the keyboard size never depends on the picture. The picture is
 * decoded small enough for memory, then cropped to exactly the keyboard's shape.
 */
object CropMath {
    /** Largest power-of-two inSampleSize whose decoded picture still covers reqW × reqH (no upscaling needed for center-crop). */
    fun sampleToCover(w: Int, h: Int, reqW: Int, reqH: Int): Int {
        if (w <= 0 || h <= 0 || reqW <= 0 || reqH <= 0) return 1
        var s = 1
        while (w / (s * 2) >= reqW && h / (s * 2) >= reqH && s < 1024) s *= 2
        return s
    }
    /** Power-of-two inSampleSize so the longest side ends at most 2 × [maxSide] (then scaled exactly). */
    fun sampleToFit(w: Int, h: Int, maxSide: Int): Int {
        if (w <= 0 || h <= 0 || maxSide <= 0) return 1
        var s = 1
        while (max(w, h) / s > maxSide * 2 && s < 1024) s *= 2
        return s
    }
    /** Size after scaling so the longest side is at most [maxSide] (never enlarged). */
    fun fitSize(w: Int, h: Int, maxSide: Int): IntArray {
        val l = max(w, h); if (l <= maxSide || l <= 0) return intArrayOf(w, h)
        val f = maxSide.toDouble() / l
        return intArrayOf(max(1, Math.round(w * f).toInt()), max(1, Math.round(h * f).toInt()))
    }
    /**
     * Source rectangle [l, t, r, b] of a w×h picture that fills dw×dh exactly (center-crop): same aspect ratio as the
     * keyboard, inside the picture. [focus] 0 = middle, 1 = top, 2 = bottom (left/right stays centred).
     */
    fun crop(w: Int, h: Int, dw: Int, dh: Int, focus: Int): IntArray {
        if (w <= 0 || h <= 0 || dw <= 0 || dh <= 0) return intArrayOf(0, 0, max(w, 0), max(h, 0))
        val scale = max(dw.toDouble() / w, dh.toDouble() / h)
        val cw = min(w.toDouble(), dw / scale); val ch = min(h.toDouble(), dh / scale)
        val x = (w - cw) / 2.0
        val y = when (focus) { 1 -> 0.0; 2 -> h - ch; else -> (h - ch) / 2.0 }
        val l = Math.round(x).toInt().coerceIn(0, w - 1); val t = Math.round(y).toInt().coerceIn(0, h - 1)
        return intArrayOf(l, t, min(w, l + max(1, Math.round(cw).toInt())), min(h, t + max(1, Math.round(ch).toInt())))
    }
    /** EXIF orientation tag → clockwise rotation in degrees (mirrored variants rotate the same way). */
    fun exifDegrees(orientation: Int): Int = when (orientation) { 3, 4 -> 180; 5, 6 -> 90; 7, 8 -> 270; else -> 0 }
    fun rotatedSize(w: Int, h: Int, deg: Int): IntArray = if (deg % 180 != 0) intArrayOf(h, w) else intArrayOf(w, h)
}
