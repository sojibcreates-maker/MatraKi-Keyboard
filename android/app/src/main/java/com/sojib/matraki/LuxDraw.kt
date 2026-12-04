package com.sojib.matraki

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * v3.17 «লাক্স» design language for the MatraKi app (Settings and the first-open intro): ivory/pearl pages, white
 * frosted cards with warm hairlines and soft shadows, deep ink text and champagne/brushed-gold accents (intro design 11,
 * light version). Pure Kotlin: everything here draws through [LuxPen], so the Android views ([AndroidLuxPen]) and the
 * JVM preview renderer draw exactly the same pixels. Units are pixels; callers pass the pixel size of one dp.
 */
class Grad(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val colors: IntArray, val pos: FloatArray?)

interface LuxPen {
    fun save()
    /** save() with every later drawing faded by [a] (0..1) until the matching restore(). */
    fun saveAlpha(a: Float)
    fun restore()
    fun translate(dx: Float, dy: Float)
    fun clipRRect(l: Float, t: Float, r: Float, b: Float, rad: Float)
    /** A slight 3-D turn around the vertical axis through (cx, cy) (Android: Camera.rotateY). */
    fun tiltY(deg: Float, cx: Float, cy: Float)
    fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int)
    fun strokeRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, color: Int)
    fun circle(cx: Float, cy: Float, r: Float, color: Int)
    fun ring(cx: Float, cy: Float, r: Float, w: Float, color: Int)
    fun strokeOval(l: Float, t: Float, r: Float, b: Float, w: Float, color: Int)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, color: Int)
    /** Polyline / polygon through n points (xy interleaved); filled when [fill], else stroked with round joins. */
    fun poly(xy: FloatArray, closed: Boolean, fill: Boolean, w: Float, color: Int)
    /** Stroked arc, angles in degrees clockwise from 3 o'clock. */
    fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, w: Float, color: Int)
    fun pie(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, color: Int)
    fun gradRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, g: Grad)
    fun gradStroke(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, g: Grad)
    fun gradCircle(cx: Float, cy: Float, r: Float, g: Grad)
    fun gradPoly(xy: FloatArray, g: Grad)
    /** Soft radial light: [color] at the centre fading to transparent at radius r. */
    fun glow(cx: Float, cy: Float, r: Float, color: Int)
    /** Text in the Bangla font (Tiro Bangla, which also has Latin); y is the baseline; align 0 left, 1 centre, 2 right. */
    fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, color: Int, align: Int)
    fun gradText(s: String, x: Float, y: Float, size: Float, bold: Boolean, align: Int, g: Grad)
    fun measure(s: String, size: Float, bold: Boolean): Float
    /** The MatraKi logo bitmap in the square (l, t, size). */
    fun logo(l: Float, t: Float, size: Float)
}

/** The light premium palette. Every text colour is ≥ 4.5:1 on every surface it sits on (V317Test). */
object Lux {
    const val PAGE = 0xFFF7F4EE.toInt()
    const val PEARL = 0xFFFBF9F5.toInt()
    const val CARD = 0xFFFFFFFF.toInt()
    const val CARD2 = 0xFFFDFBF7.toInt()
    /** Inputs, segmented tracks, previews inside cards. */
    const val WELL = 0xFFF3EFE6.toInt()
    const val LINE = 0xFFE7E0D2.toInt()
    const val SOFT = 0xFFF6EEDC.toInt()
    const val INK = 0xFF16171A.toInt()
    const val MUTED = 0xFF67635B.toInt()
    /** Gold for text and icons on light surfaces (≥ 4.5:1 on PAGE, CARD, WELL, SOFT). */
    const val GOLD_TEXT = 0xFF7D5E26.toInt()
    const val RED = 0xFFC2553F.toInt()
    /** Brushed champagne gold for fills (buttons, selected pills, toggles); ink text on it is ≥ 5:1. */
    val GOLD = intArrayOf(0xFFB8934A.toInt(), 0xFFD9BC7A.toInt(), 0xFFA9853E.toInt())
    /** The intro's rich brushed gold for shapes (chip, disc, toggle). */
    val GOLD_RICH = intArrayOf(0xFF8E6C33.toInt(), 0xFFE2C88C.toInt(), 0xFFAA8642.toInt(), 0xFFF3E3B6.toInt(), 0xFFB08C48.toInt(), 0xFF8A6A30.toInt())
    val GOLD_RICH_POS = floatArrayOf(0f, 0.22f, 0.42f, 0.62f, 0.82f, 1f)
    /** Gold for large headline text: dark enough for 4.5:1 on the ivory page across the whole gradient. */
    val GOLD_HEAD = intArrayOf(0xFF6E5220.toInt(), 0xFF876628.toInt(), 0xFF725522.toInt(), 0xFF84652A.toInt())

    fun a(c: Int, alpha: Int) = (c and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
    fun mix(x: Int, y: Int, t: Float) = AppTheme.mix(x, y, t)

    /** A soft drop shadow under a rounded rect, as stacked translucent layers (same on Android and the JVM). */
    fun shadow(p: LuxPen, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int, blur: Float, dy: Float) {
        val n = 7; val al = (color ushr 24) / n.toFloat()
        for (i in n downTo 1) {
            val e = blur * i / n
            p.rrect(l - e * 0.55f, t - e * 0.25f + dy, r + e * 0.55f, b + e * 0.75f + dy, rad + e * 0.7f, a(color, (al * (1.15f - i / (n * 1.6f))).toInt().coerceAtLeast(1)))
        }
    }

    /** A gold hairline that fades out at both ends (design 11). */
    fun hair(p: LuxPen, x0: Float, x1: Float, y: Float, w: Float, color: Int, alpha: Int) {
        p.gradRRect(x0, y - w / 2f, x1, y + w / 2f, w / 2f, Grad(x0, 0f, x1, 0f,
            intArrayOf(a(color, 0), a(color, alpha * 3 / 4), a(color, alpha), a(color, alpha * 3 / 4), a(color, 0)), floatArrayOf(0f, 0.18f, 0.5f, 0.82f, 1f)))
    }

    /** A diagonal light band for the gold shine sweep; [t] 0..1 crosses the box from left to right. */
    fun shineGrad(l: Float, t: Float, r: Float, b: Float, phase: Float, color: Int, band: Float): Grad {
        val w = r - l; val cx = l - band + (w + band * 2) * phase
        val dy = (b - t) * 0.35f
        return Grad(cx - band, t - dy, cx + band, b + dy, intArrayOf(a(color, 0), color, a(color, 0)), floatArrayOf(0f, 0.5f, 1f))
    }

    /** A drawn arrow from x0 to x1 at height y (never a text glyph: Tiro Bangla has no arrows). */
    fun arrow(p: LuxPen, x0: Float, x1: Float, y: Float, w: Float, head: Float, color: Int) {
        p.line(x0, y, x1 - w * 0.4f, y, w, color)
        p.poly(floatArrayOf(x1 - head, y - head, x1, y, x1 - head, y + head), false, false, w, color)
    }

    fun chevron(p: LuxPen, cx: Float, cy: Float, s: Float, w: Float, color: Int) {
        p.poly(floatArrayOf(cx - s * 0.25f, cy - s * 0.5f, cx + s * 0.25f, cy, cx - s * 0.25f, cy + s * 0.5f), false, false, w, color)
    }

    /** Toggle: track w×h, knob position [k] 0 (off) .. 1 (on). */
    fun toggle(p: LuxPen, w: Float, h: Float, d: Float, k: Float, gold: IntArray, off: Int, knob: Int, line: Int) {
        val r = h / 2f
        p.rrect(0f, 0f, w, h, r, off)
        p.strokeRRect(d * 0.5f, d * 0.5f, w - d * 0.5f, h - d * 0.5f, r, d, line)
        if (k > 0f) {
            p.saveAlpha(k)
            p.gradRRect(0f, 0f, w, h, r, Grad(0f, 0f, w, h, gold, null))
            p.gradRRect(d, d, w - d, h * 0.55f, r, Grad(0f, 0f, 0f, h * 0.55f, intArrayOf(0x55FFFFFF, 0x00FFFFFF), null))
            p.restore()
        }
        val kr = r - 3 * d; val cx = r + (w - 2 * r) * k
        p.circle(cx, r + d * 0.9f, kr + d * 0.6f, 0x1F3A2A10)
        p.circle(cx, r, kr, knob)
        p.ring(cx, r, kr, d * 0.6f, 0x14000000)
    }

    /** Slider: track across w at mid height, filled to [frac]; knob with a gold ring. */
    fun slider(p: LuxPen, w: Float, h: Float, d: Float, frac: Float, gold: IntArray, track: Int, knob: Int) {
        val kr = 11 * d; val cy = h / 2f; val x0 = kr; val x1 = w - kr
        val x = x0 + (x1 - x0) * frac.coerceIn(0f, 1f)
        p.rrect(x0, cy - 2 * d, x1, cy + 2 * d, 2 * d, track)
        if (x > x0 + 1) p.gradRRect(x0, cy - 2 * d, x, cy + 2 * d, 2 * d, Grad(x0, 0f, x1, 0f, gold, null))
        p.circle(x, cy + 1.6f * d, kr + 1.2f * d, 0x1A3A2A10)
        p.circle(x, cy, kr, knob)
        p.gradStroke(x - kr + d, cy - kr + d, x + kr - d, cy + kr - d, kr - d, 2 * d, Grad(x - kr, cy - kr, x + kr, cy + kr, gold, null))
        p.circle(x, cy, 3 * d, Lux.a(gold[2], 0xFF))
    }

    /** The intro / Settings icon set: one line style, 24-unit grid, drawn centred at (cx, cy) in a box of size s. */
    fun icon(p: LuxPen, id: String, cx: Float, cy: Float, s: Float, color: Int, weight: Float = 1.8f) {
        val u = s / 24f; val w = weight * u
        fun X(v: Float) = cx + (v - 12f) * u
        fun Y(v: Float) = cy + (v - 12f) * u
        fun pl(vararg v: Float, closed: Boolean = false) { val a = FloatArray(v.size) { if (it % 2 == 0) X(v[it]) else Y(v[it]) }; p.poly(a, closed, false, w, color) }
        fun ln(a: Float, b: Float, c: Float, e: Float) = p.line(X(a), Y(b), X(c), Y(e), w, color)
        fun dot(x: Float, y: Float, r: Float = 1.1f) = p.circle(X(x), Y(y), r * u, color)
        fun rr(l: Float, t: Float, r: Float, b: Float, rad: Float) = p.strokeRRect(X(l), Y(t), X(r), Y(b), rad * u, w, color)
        fun ring(x: Float, y: Float, r: Float) = p.ring(X(x), Y(y), r * u, w, color)
        fun arc(x: Float, y: Float, r: Float, st: Float, sw: Float) = p.arc(X(x), Y(y), r * u, st, sw, w, color)
        when (id) {
            "keyboard" -> { rr(2.5f, 5f, 21.5f, 19f, 3f); for (x in floatArrayOf(6.5f, 10.2f, 13.8f, 17.5f)) { dot(x, 9.2f); dot(x, 12.4f) }; ln(8f, 15.8f, 16f, 15.8f) }
            "glide" -> { pl(3f, 16f, 6.5f, 9f, 10f, 15f, 13.5f, 7f, 17f, 13f, 20f, 9.5f); p.circle(X(20f), Y(9.5f), 1.9f * u, color) }
            "mic" -> { rr(9f, 3f, 15f, 14.5f, 3f); arc(12f, 11f, 6.5f, 0f, 180f); ln(12f, 17.5f, 12f, 21f); ln(8.5f, 21f, 15.5f, 21f) }
            "sparkle" -> { pl(12f, 3.5f, 13.7f, 10.3f, 20.5f, 12f, 13.7f, 13.7f, 12f, 20.5f, 10.3f, 13.7f, 3.5f, 12f, 10.3f, 10.3f, closed = true); ln(19f, 3f, 19f, 6.5f); ln(17.25f, 4.75f, 20.75f, 4.75f) }
            "pen" -> { pl(15.5f, 4.5f, 19.5f, 8.5f, 8.5f, 19.5f, 4f, 20f, 4.5f, 15.5f, closed = true); ln(13f, 7f, 17f, 11f) }
            "layout" -> { rr(3f, 4f, 21f, 20f, 3f); ln(3f, 13.5f, 21f, 13.5f); ln(7f, 9f, 7f, 9f); dot(7f, 8.7f); dot(10.5f, 8.7f); dot(14f, 8.7f); dot(17.5f, 8.7f); ln(8f, 16.8f, 16f, 16.8f) }
            "sound" -> { pl(4f, 9.5f, 8f, 9.5f, 12.5f, 5.5f, 12.5f, 18.5f, 8f, 14.5f, 4f, 14.5f, closed = true); arc(13f, 12f, 4f, -45f, 90f); arc(13f, 12f, 7.5f, -50f, 100f) }
            "shield" -> { pl(12f, 3f, 19f, 5.8f, 19f, 11.5f, 16.8f, 16.8f, 12f, 21f, 7.2f, 16.8f, 5f, 11.5f, 5f, 5.8f, closed = true); ring(12f, 10.8f, 1.8f); ln(12f, 12.6f, 12f, 15.4f) }
            "book" -> { ln(12f, 6.5f, 12f, 20f); pl(12f, 6.5f, 8.5f, 4.8f, 3f, 4.8f, 3f, 18.3f, 8.5f, 18.3f, 12f, 20f); pl(12f, 6.5f, 15.5f, 4.8f, 21f, 4.8f, 21f, 18.3f, 15.5f, 18.3f, 12f, 20f) }
            "help" -> { ring(12f, 12f, 9.2f); arc(12f, 9.6f, 2.8f, 180f, 230f); ln(13.0f, 12.3f, 12f, 13.3f); ln(12f, 13.3f, 12f, 14.2f); dot(12f, 17f, 1.2f) }
            "chart" -> { ln(5f, 20f, 5f, 13.5f); ln(10f, 20f, 10f, 8.5f); ln(15f, 20f, 15f, 11.5f); ln(20f, 20f, 20f, 4.5f) }
            "backup" -> { rr(3f, 4f, 21f, 9f, 1.6f); pl(5f, 9f, 5f, 20f, 19f, 20f, 19f, 9f); ln(10f, 13f, 14f, 13f) }
            "update" -> { ring(12f, 12f, 9.2f); ln(12f, 16.5f, 12f, 8f); pl(8.5f, 11.4f, 12f, 7.9f, 15.5f, 11.4f) }
            "lang", "globe" -> { ring(12f, 12f, 9.2f); p.strokeOval(X(8f), Y(2.8f), X(16f), Y(21.2f), w, color); ln(2.8f, 12f, 21.2f, 12f) }
            "play" -> { rr(3f, 5f, 21f, 19f, 3f); pl(10f, 9f, 15.5f, 12f, 10f, 15f, closed = true) }
            "info" -> { ring(12f, 12f, 9.2f); ln(12f, 11f, 12f, 16.5f); dot(12f, 7.8f, 1.2f) }
            "palette" -> { arc(12f, 12f, 9.2f, 40f, 290f); pl(19.05f, 17.9f, 16.2f, 15.8f, 14.2f, 17.4f, 14.6f, 20.4f); dot(7.6f, 11f, 1.5f); dot(10.6f, 7f, 1.5f); dot(15.2f, 7.4f, 1.5f) }
            "gear" -> { ring(12f, 12f, 3f); ring(12f, 12f, 6.8f); for (k in 0 until 8) { val an = k * PI.toFloat() / 4f; ln(12f + 6.8f * cos(an), 12f + 6.8f * sin(an), 12f + 9.4f * cos(an), 12f + 9.4f * sin(an)) } }
            "search" -> { ring(10.8f, 10.8f, 6.6f); ln(15.6f, 15.6f, 20.5f, 20.5f) }
            "back" -> { ln(19.5f, 12f, 5f, 12f); pl(11f, 6f, 5f, 12f, 11f, 18f) }
            "chev" -> pl(9.5f, 6f, 15.5f, 12f, 9.5f, 18f)
            "link" -> { pl(13.5f, 4f, 20f, 4f, 20f, 10.5f); ln(20f, 4f, 11f, 13f); pl(17f, 14f, 17f, 20f, 4f, 20f, 4f, 7f, 10f, 7f) }
            "check" -> pl(5f, 12.5f, 10f, 17.5f, 19f, 7f)
        }
    }
}

/**
 * The first-open intro, design 11 in its light version: five slides with a frosted-glass card (gold chip, diagonal
 * reflection, a brushed-gold disc behind it), a big two-line Bangla headline with the second line in gold, gold
 * hairlines, a thin gold progress line and a brushed-gold button with a drawn arrow. Motion: a gold shine sweeps
 * across the card, the headline and the button; the card tilts slightly in 3-D; the progress line grows.
 * Laid out on a virtual frame at least 360 × 740 dp (8 dp grid, 24 dp margins).
 */
object LuxIntro {
    class Slide(val line1: String, val line2: String, val body: String, val button: String)
    val slides = listOf(
        Slide("মাত্রাকি-তে", "স্বাগতম", "বাংলা আর ইংরেজিতে দ্রুত, সুন্দর লেখার আধুনিক কিবোর্ড। আপনার লেখা থাকে আপনার ফোনেই।", "পরের"),
        Slide("কিবোর্ড", "চালু করুন", "সেটিংসে মাত্রাকি-র সুইচ চালু করুন, তারপর কিবোর্ডের তালিকা থেকে বেছে নিন।", "চালু করুন"),
        Slide("উচ্চারণে", "লিখুন", "যেমন বলেন তেমন ইংরেজি হরফে লিখুন, মাত্রাকি নিজেই বাংলা করে দেবে।", "পরের"),
        Slide("আপনার রঙে", "সাজান", "মিনিমাল, একুশে, বিজয়, বৈশাখ, ঈদের থিম, অথবা নিজের ছবি।", "পরের"),
        Slide("এআই আর", "ভয়েস", "পরের শব্দ বলে দেয় ফোনের ভেতরেই। মাইক চেপে বলুন, লেখা হয়ে যাবে।", "শুরু করুন"))
    const val SKIP = "এড়িয়ে যান"
    const val ENABLE = 1
    private val BN = "০১২৩৪৫৬৭৮৯"
    private fun bn(n: Int) = n.toString().map { BN[it - '0'] }.joinToString("")

    /** The virtual frame for a view of w × h px: its dp unit [u] (px), width and height in virtual dp. */
    class Frame(val u: Float, val vw: Float, val vh: Float)
    fun frame(w: Float, h: Float, density: Float): Frame {
        val k = min(1f, min(w / density / 360f, h / density / 740f)).coerceAtLeast(0.5f)
        val u = density * k
        return Frame(u, w / u, h / u)
    }
    /** Hit boxes in virtual dp. */
    fun buttonBox(f: Frame) = floatArrayOf(24f, f.vh - 96f, f.vw - 24f, f.vh - 48f)
    fun skipBox(f: Frame) = floatArrayOf(f.vw - 140f, 12f, f.vw - 8f, 60f)

    /**
     * Draws the whole intro at swipe position [pos] (0..4, fractional while dragging). [time] in seconds drives the
     * shine and tilt (pass a fixed value for a still), [grow] 0..1 the first-open progress growth.
     */
    fun draw(p: LuxPen, w: Float, h: Float, density: Float, pos: Float, time: Float, grow: Float = 1f, motion: Boolean = true) {
        val f = frame(w, h, density); val u = f.u; val vw = f.vw; val vh = f.vh
        fun X(v: Float) = v * u
        // page: ivory with warm light
        p.rrect(0f, 0f, w, h, 0f, Lux.PAGE)
        p.glow(X(vw - 80f), X(170f), X(240f), 0x40E3C98D)
        p.glow(X(40f), X(vh - 160f), X(220f), 0x26EBDDBF)
        p.glow(X(vw * 0.5f), X(vh * 0.55f), X(260f), 0x55FFFFFF)
        // top bar
        val bnHead = Grad(X(24f), X(20f), X(110f), X(44f), Lux.GOLD_HEAD, null)
        p.gradText("মাত্রাকি", X(24f), X(42f), X(16f), true, 0, bnHead)
        val idx = Math.round(pos).coerceIn(0, slides.size - 1)
        val skipA = (1f - (pos - (slides.size - 2)).coerceIn(0f, 1f))
        if (skipA > 0.01f) { p.saveAlpha(skipA); p.text(SKIP, X(vw - 24f), X(42f), X(14f), false, Lux.MUTED, 2); p.restore() }
        Lux.hair(p, X(24f), X(vw - 24f), X(64f), X(1f), 0xFFB8934A.toInt(), 150)
        // counter ০১ —— ০৫
        p.text(bn(0) + bn(idx + 1), X(24f), X(96f), X(13f), true, Lux.GOLD_TEXT, 0)
        p.line(X(52f), X(91.5f), X(84f), X(91.5f), X(1f), 0xFFCDB98C.toInt())
        p.text(bn(0) + bn(slides.size), X(92f), X(96f), X(13f), false, Lux.MUTED, 0)
        // slides (the current one and its neighbour while swiping)
        val i0 = Math.floor(pos.toDouble()).toInt()
        for (i in i0..i0 + 1) {
            if (i < 0 || i >= slides.size) continue
            val off = i - pos; if (abs(off) >= 1f) continue
            p.saveAlpha(1f - min(1f, abs(off)) * 0.85f); p.translate(off * w, 0f)
            slide(p, i, f, time, motion)
            p.translate(-off * w, 0f); p.restore()
        }
        // progress hairline (grows with the position)
        val py = vh - 136f
        p.line(X(24f), X(py), X(vw - 24f), X(py), X(1.2f), 0xFFE4DCCB.toInt())
        val prog = ((pos + 1f) / slides.size).coerceIn(0f, 1f) * grow
        if (prog > 0f) p.gradRRect(X(24f), X(py - 1f), X(24f + (vw - 48f) * prog), X(py + 1f), X(1f), Grad(X(24f), 0f, X(vw - 24f), 0f, Lux.GOLD_RICH, Lux.GOLD_RICH_POS))
        // brushed-gold button with a drawn arrow
        val b = buttonBox(f)
        val bl = X(b[0]); val bt = X(b[1]); val br = X(b[2]); val bb = X(b[3]); val rad = X(24f)
        Lux.shadow(p, bl, bt, br, bb, rad, 0x4D8A6420, X(14f), X(6f))
        p.gradRRect(bl, bt, br, bb, rad, Grad(bl, bt, br, bb + X(20f), Lux.GOLD_RICH, Lux.GOLD_RICH_POS))
        p.save(); p.clipRRect(bl, bt, br, bb, rad)
        brushed(p, bl, bt, br, bb, u, 20 + idx)
        if (motion) p.gradRRect(bl, bt, br, bb, rad, Lux.shineGrad(bl, bt, br, bb, sweep(time, 0.35f), 0x66FFF8E6, X(46f)))
        p.restore()
        p.strokeRRect(bl, bt, br, bb, rad, X(1f), 0x5CFFF6DC)
        val labA = labelFade(pos)
        val lab = slides[idx].button
        val lw = p.measure(lab, X(16f), true)
        val cx = (bl + br) / 2f - X(12f); val cy = (bt + bb) / 2f
        p.saveAlpha(labA)
        p.text(lab, cx, cy + X(6f), X(16f), true, Lux.INK, 1)
        Lux.arrow(p, cx + lw / 2f + X(10f), cx + lw / 2f + X(26f), cy, X(1.6f), X(5f), Lux.INK)
        p.restore()
    }

    /** Button label: fades out half-way between slides and back in. */
    private fun labelFade(pos: Float): Float { val fr = pos - Math.floor(pos.toDouble()).toFloat(); return (abs(fr - 0.5f) * 2f).coerceIn(0.15f, 1f) }

    /** Shine sweep phase: crosses in the first ~40 % of a 3.6 s cycle, then rests off-shape. */
    fun sweep(time: Float, delay: Float): Float {
        val cyc = 3.6f; val tt = ((time - delay) % cyc + cyc) % cyc
        return if (tt < 1.4f) tt / 1.4f else 1.6f
    }

    private fun brushed(p: LuxPen, l: Float, t: Float, r: Float, b: Float, u: Float, seed: Int) {
        var s = seed * 9301 + 49297
        var y = t
        while (y < b) {
            s = (s * 9301 + 49297) % 233280
            val al = 10 + s % 22
            p.line(l, y, r, y, u * 0.5f, if (s % 3 == 0) Lux.a(0x5A3E12, al) else Lux.a(0xFFFFFF, al))
            y += u * (1.2f + (s % 5) * 0.35f)
        }
    }

    private fun slide(p: LuxPen, i: Int, f: Frame, time: Float, motion: Boolean) {
        val u = f.u; fun X(v: Float) = v * u
        val vw = f.vw
        card(p, i, f, time, motion)
        val s = slides[i]
        val hs = headSize(p, f)
        p.text(s.line1, X(22f), X(384f), hs, true, Lux.INK, 0)
        val l2w = p.measure(s.line2, hs, true)
        val hg = Grad(X(22f), X(400f), X(22f) + l2w, X(452f), Lux.GOLD_HEAD, null)
        p.gradText(s.line2, X(22f), X(444f), hs, true, 0, hg)
        if (motion) {
            val ph = sweep(time, 0.15f)
            if (ph <= 1f) p.gradText(s.line2, X(22f), X(444f), hs, true, 0, Lux.shineGrad(X(22f), X(398f), X(22f) + l2w, X(454f), ph, 0xFF8A6A2C.toInt(), X(34f)))
        }
        Lux.hair(p, X(24f), X(88f), X(472f), X(1.4f), 0xFFB8934A.toInt(), 230)
        var y = 506f
        for (ln in wrap(p, s.body, X(16f), X(vw - 48f))) { p.text(ln, X(24f), X(y), X(16f), false, Lux.MUTED, 0); y += 26f }
    }

    /** Headline size: 46 dp, smaller only if the widest line would not fit the width. */
    private fun headSize(p: LuxPen, f: Frame): Float {
        var sz = 46f * f.u
        val maxW = (f.vw - 44f) * f.u
        for (s in slides) for (t in listOf(s.line1, s.line2)) { val w = p.measure(t, sz, true); if (w > maxW) sz *= maxW / w }
        return sz
    }

    fun wrap(p: LuxPen, s: String, size: Float, maxW: Float): List<String> {
        val out = ArrayList<String>(); var cur = ""
        for (word in s.split(' ')) {
            val t = if (cur.isEmpty()) word else "$cur $word"
            if (p.measure(t, size, false) <= maxW || cur.isEmpty()) cur = t else { out.add(cur); cur = word }
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    private fun card(p: LuxPen, i: Int, f: Frame, time: Float, motion: Boolean) {
        val u = f.u; fun X(v: Float) = v * u
        val l = X(24f); val t = X(124f); val r = X((f.vw - 24f)); val b = X(318f); val rad = X(22f)
        val cxCard = (l + r) / 2f; val cyCard = (t + b) / 2f
        // brushed-gold disc behind the glass
        val dx = r - X(52f); val dy = t + X(44f)
        p.gradCircle(dx, dy, X(64f), Grad(dx - X(64f), dy - X(64f), dx + X(64f), dy + X(64f), Lux.GOLD_RICH, Lux.GOLD_RICH_POS))
        p.save()
        if (motion) p.tiltY(sin(time * 2f * PI.toFloat() / 6f) * 4f, cxCard, cyCard)
        Lux.shadow(p, l, t, r, b, rad, 0x1F6B4E1E, X(16f), X(8f))
        // frosted glass: milky white over the disc (seen through it as a soft gold blur), a diagonal reflection,
        // gradient hairline border
        p.gradRRect(l, t, r, b, rad, Grad(l, t, r, b, intArrayOf(0xF5FFFFFF.toInt(), 0xEEFFFDF8.toInt(), 0xF7FFFFFF.toInt()), null))
        p.save(); p.clipRRect(l, t, r, b, rad)
        p.glow(dx, dy, X(96f), 0x66D9BC7A)
        p.gradPoly(floatArrayOf(l + X(40f), t, l + X(170f), t, l + X(70f), b, l - X(60f), b), Grad(l, t, l + X(170f), b, intArrayOf(0x00FFFFFF, 0x99FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, 0.5f, 1f)))
        if (motion) { val ph = sweep(time, 0f); if (ph <= 1f) p.gradRRect(l, t, r, b, rad, Lux.shineGrad(l, t, r, b, ph, 0x40F3DFA8, X(60f))) }
        p.restore()
        p.gradStroke(l, t, r, b, rad, X(1.2f), Grad(l, t, r, b, intArrayOf(0xFFFFFFFF.toInt(), 0xFFD6B878.toInt(), 0xFFE9E1D0.toInt(), 0xFFB8934A.toInt()), floatArrayOf(0f, 0.35f, 0.7f, 1f)))
        // chip
        val cl = l + X(24f); val ct = t + X(28f)
        p.gradRRect(cl, ct, cl + X(40f), ct + X(30f), X(7f), Grad(cl, ct, cl + X(40f), ct + X(30f), Lux.GOLD_RICH, Lux.GOLD_RICH_POS))
        val chipLine = 0xB36E5428.toInt()
        p.line(cl, ct + X(10f), cl + X(40f), ct + X(10f), X(0.8f), chipLine); p.line(cl, ct + X(20f), cl + X(40f), ct + X(20f), X(0.8f), chipLine)
        p.line(cl + X(20f), ct, cl + X(20f), ct + X(30f), X(0.8f), chipLine)
        p.text("মাত্রাকি", r - X(24f), t + X(49f), X(15f), false, Lux.INK, 2)
        val cx = cxCard; val cy = cyCard + X(14f)
        when (i) {
            0 -> {
                Lux.shadow(p, r - X(88f), b - X(84f), r - X(24f), b - X(20f), X(16f), 0x338A6420, X(8f), X(4f))
                p.logo(r - X(88f), b - X(84f), X(64f))
                p.text("বাংলা · ইংরেজি", l + X(24f), b - X(60f), X(12f), false, Lux.MUTED, 0)
                val tw = p.measure("মাত্রাকি কিবোর্ড", X(20f), true)
                p.gradText("মাত্রাকি কিবোর্ড", l + X(24f), b - X(31f), X(20f), true, 0, Grad(l + X(24f), 0f, l + X(24f) + tw, 0f, Lux.GOLD_HEAD, null))
            }
            1 -> {
                p.text("মাত্রাকি", l + X(24f), cy + X(10f), X(20f), true, Lux.INK, 0)
                p.text("বাংলা ও ইংরেজি কিবোর্ড", l + X(24f), cy + X(34f), X(12f), false, Lux.MUTED, 0)
                val tl = r - X(88f); val tt = cy - X(4f)
                p.save(); p.translate(tl, tt)
                Lux.toggle(p, X(64f), X(32f), u, 1f, Lux.GOLD, Lux.WELL, Lux.CARD, Lux.LINE)
                p.restore()
                p.text("অন-স্ক্রিন কিবোর্ড", l + X(24f), b - X(20f), X(11f), false, Lux.MUTED, 0)
            }
            2 -> {
                val wa = p.measure("ami", X(22f), false); val wb = p.measure("আমি", X(40f), true)
                val total = wa + X(16f) + X(36f) + X(16f) + wb
                val xa = cx - total / 2f; val xr = xa + wa + X(16f); val xb = xr + X(36f) + X(16f)
                p.text("ami", xa, cy + X(10f), X(22f), false, Lux.MUTED, 0)
                Lux.arrow(p, xr, xr + X(36f), cy + X(3f), X(1.5f), X(6f), Lux.GOLD_TEXT)
                p.gradText("আমি", xb, cy + X(16f), X(40f), true, 0, Grad(xb, 0f, xb + wb, 0f, Lux.GOLD_HEAD, null))
            }
            3 -> {
                val fin = arrayOf(intArrayOf(0xFFF6F1E6.toInt(), 0xFFC9A961.toInt()), intArrayOf(0xFF2A2A2C.toInt(), 0xFFE9E7E1.toInt()),
                    intArrayOf(0xFF0E543C.toInt(), 0xFFD83C32.toInt()), intArrayOf(0xFF96241E.toInt(), 0xFFF5E1BE.toInt()))
                val names = arrayOf("মিনিমাল", "একুশে", "বিজয়", "বৈশাখ")
                for (k in 0 until 4) {
                    val x = cx - X(96f) + k * X(64f); val y = cy
                    p.circle(x, y + X(1.5f), X(19f), 0x1A3A2A10)
                    p.circle(x, y, X(18f), fin[k][0]); p.pie(x, y, X(18f), -45f, 180f, fin[k][1])
                    p.ring(x, y, X(18f), X(0.8f), 0x22000000)
                    if (k == 0) p.gradStroke(x - X(24f), y - X(24f), x + X(24f), y + X(24f), X(24f), X(1.5f), Grad(x - X(24f), y - X(24f), x + X(24f), y + X(24f), Lux.GOLD_RICH, Lux.GOLD_RICH_POS))
                    p.text(names[k], x, y + X(44f), X(11f), k == 0, if (k == 0) Lux.INK else Lux.MUTED, 1)
                }
            }
            4 -> {
                val x0 = l + X(24f); val g = Grad(x0, cy - X(30f), x0 + X(190f), cy + X(40f), Lux.GOLD_HEAD, null)
                val avail = (r - X(78f + 16f)) - x0
                val n = 26; val step = avail / n
                for (k in 0 until n) {
                    val hgt = X(4f) + X(30f) * abs(sin(k * 0.62f)) * (0.35f + 0.65f * sin(k / (n - 1f) * PI.toFloat()))
                    val x = x0 + k * step
                    p.gradRRect(x, cy - hgt / 2f, x + X(3f), cy + hgt / 2f, X(1.5f), g)
                }
                val mx = r - X(52f)
                Lux.shadow(p, mx - X(26f), cy - X(26f), mx + X(26f), cy + X(26f), X(26f), 0x338A6420, X(8f), X(4f))
                p.gradCircle(mx, cy, X(26f), Grad(mx - X(26f), cy - X(26f), mx + X(26f), cy + X(26f), Lux.GOLD_RICH, Lux.GOLD_RICH_POS))
                Lux.icon(p, "mic", mx, cy, X(30f), Lux.INK, 1.8f)
                p.text("এআই ফোনেই চলে, ভয়েসে ইন্টারনেট লাগে", l + X(24f), b - X(20f), X(11f), false, Lux.MUTED, 0)
            }
        }
        p.restore()
    }
}
