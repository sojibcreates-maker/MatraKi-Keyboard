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
 * The first-open intro. v4.1.1: the v4 modern look (mock-up «সেটিংস ও বিল্টইন আপডেট»): the app palette's page
 * (light grey or dark), one white / dark card with a soft shadow and a small live demo per slide, a two-line Bangla
 * headline with the second line in the accent blue, progress pills and a full-width blue button with a drawn arrow.
 * The top bar has the logo, a 🔊/🔇 voice-guide button and «এড়িয়ে যান». Motion: the card floats a little, the active
 * pill breathes, the voice wave moves. Laid out on a virtual frame at least 360 × 740 dp (8 dp grid, 24 dp margins).
 * All Bangla in Tiro Bangla Regular (the pen never fakes bold).
 */
object LuxIntro {
    class Slide(val line1: String, val line2: String, val body: String, val button: String)
    val slides = listOf(
        Slide("মাত্রা-কী-তে", "স্বাগতম", "বাংলা আর ইংরেজিতে দ্রুত, সুন্দর লেখার আধুনিক কিবোর্ড। আপনার লেখা থাকে আপনার ফোনেই।", "পরের"),
        Slide("কিবোর্ড", "চালু করুন", "সেটিংসে মাত্রা-কী-র সুইচ চালু করুন, তারপর কিবোর্ডের তালিকা থেকে বেছে নিন।", "চালু করুন"),
        Slide("উচ্চারণে", "লিখুন", "যেমন বলেন তেমন ইংরেজি হরফে লিখুন, মাত্রা-কী নিজেই বাংলা করে দেবে।", "পরের"),
        Slide("আপনার রঙে", "সাজান", "হালকা, গাঢ়, ক্লাসিক থিম, কী-র নানা শেপ, অথবা নিজের ছবি থেকে থিম।", "পরের"),
        Slide("এআই আর", "ভয়েস", "পরের শব্দ বলে দেয় ফোনের ভেতরেই। মাইক চেপে বলুন, লেখা হয়ে যাবে।", "শুরু করুন"))
    const val SKIP = "এড়িয়ে যান"
    const val ENABLE = 1
    const val BRAND = "মাত্রা-কী"

    /** The virtual frame for a view of w × h px: its dp unit [u] (px), width and height in virtual dp. */
    class Frame(val u: Float, val vw: Float, val vh: Float)
    fun frame(w: Float, h: Float, density: Float): Frame {
        val k = min(1f, min(w / density / 360f, h / density / 740f)).coerceAtLeast(0.5f)
        val u = density * k
        return Frame(u, w / u, h / u)
    }
    /** Hit boxes in virtual dp. */
    fun buttonBox(f: Frame) = floatArrayOf(24f, f.vh - 96f, f.vw - 24f, f.vh - 40f)
    fun skipBox(f: Frame) = floatArrayOf(f.vw - 196f, 14f, f.vw - 70f, 66f)
    /** The 🔊/🔇 voice-guide button (top right corner). */
    fun soundBox(f: Frame) = floatArrayOf(f.vw - 68f, 16f, f.vw - 16f, 64f)

    /**
     * Draws the whole intro at swipe position [pos] (0..4, fractional while dragging) in palette [pal]. [time] in
     * seconds drives the motion (pass a fixed value for a still), [grow] 0..1 the first-open fade-in of the progress,
     * [sound] whether the voice guide is on (the corner button's icon).
     */
    fun draw(p: LuxPen, w: Float, h: Float, density: Float, pos: Float, time: Float, grow: Float = 1f, motion: Boolean = true,
             pal: AppPalette = AppTheme.modernLight, sound: Boolean = true) {
        val f = frame(w, h, density); val u = f.u; val vw = f.vw; val vh = f.vh
        fun X(v: Float) = v * u
        val n = slides.size
        // page with a soft accent light in the top corner
        p.rrect(0f, 0f, w, h, 0f, pal.page)
        p.glow(X(vw - 40f), X(90f), X(260f), Lux.a(pal.accent, if (pal.dark) 0x22 else 0x1C))
        p.glow(X(30f), X(vh - 120f), X(220f), Lux.a(pal.accent, if (pal.dark) 0x14 else 0x10))
        // top bar: logo + name, «এড়িয়ে যান», voice button
        p.logo(X(24f), X(22f), X(36f))
        p.text(BRAND, X(70f), X(47f), X(19f), false, pal.ink, 0)
        val idx = Math.round(pos).coerceIn(0, n - 1)
        val skipA = (1f - (pos - (n - 2)).coerceIn(0f, 1f))
        if (skipA > 0.01f) { p.saveAlpha(skipA); p.text(SKIP, X(vw - 80f), X(47f), X(15f), false, pal.accent, 2); p.restore() }
        val sb = soundBox(f); val scx = X((sb[0] + sb[2]) / 2f); val scy = X((sb[1] + sb[3]) / 2f)
        p.circle(scx, scy, X(21f), pal.surface)
        p.ring(scx, scy, X(21f), X(1f), pal.line)
        Lux.icon(p, "sound", scx, scy, X(22f), if (sound) pal.accent else pal.mut, 1.8f)
        if (!sound) p.line(scx - X(9f), scy - X(9f), scx + X(9f), scy + X(9f), X(1.8f), pal.mut)
        // slides (the current one and its neighbour while swiping)
        val i0 = Math.floor(pos.toDouble()).toInt()
        for (i in i0..i0 + 1) {
            if (i < 0 || i >= n) continue
            val off = i - pos; if (abs(off) >= 1f) continue
            p.saveAlpha(1f - min(1f, abs(off)) * 0.85f); p.translate(off * w * 0.6f, 0f)
            slide(p, i, f, time, motion, pal)
            p.translate(-off * w * 0.6f, 0f); p.restore()
        }
        // progress pills
        val py = vh - 128f
        p.saveAlpha(grow.coerceIn(0f, 1f))
        var x = 24f
        for (k in 0 until n) {
            val near = (1f - abs(pos - k)).coerceIn(0f, 1f)
            val pw = 8f + 20f * near
            val breathe = if (motion && near > 0.5f) 0.85f + 0.15f * sin(time * 2.4f) else 1f
            p.rrect(X(x), X(py - 4f), X(x + pw), X(py + 4f), X(4f), if (near > 0.5f) Lux.a(pal.accent, (255 * breathe).toInt()) else pal.line)
            x += pw + 8f
        }
        p.restore()
        p.text(bn(idx + 1) + " / " + bn(n), X(vw - 24f), X(py + 5f), X(13f), false, pal.mut, 2)
        // full-width accent button with a drawn arrow
        val b = buttonBox(f)
        val bl = X(b[0]); val bt = X(b[1]); val br = X(b[2]); val bb = X(b[3]); val rad = X(28f)
        Lux.shadow(p, bl, bt, br, bb, rad, Lux.a(pal.accent, 0x40), X(12f), X(5f))
        p.rrect(bl, bt, br, bb, rad, pal.accent)
        val lab = slides[idx].button
        val lw = p.measure(lab, X(17f), false)
        val cx = (bl + br) / 2f - X(12f); val cy = (bt + bb) / 2f
        p.saveAlpha(labelFade(pos))
        p.text(lab, cx, cy + X(6f), X(17f), false, pal.onAccent, 1)
        Lux.arrow(p, cx + lw / 2f + X(10f), cx + lw / 2f + X(26f), cy, X(1.8f), X(5f), pal.onAccent)
        p.restore()
    }

    private const val BN = "০১২৩৪৫৬৭৮৯"
    private fun bn(n: Int) = n.toString().map { BN[it - '0'] }.joinToString("")

    /** Button label: fades out half-way between slides and back in. */
    private fun labelFade(pos: Float): Float { val fr = pos - Math.floor(pos.toDouble()).toFloat(); return (abs(fr - 0.5f) * 2f).coerceIn(0.15f, 1f) }

    /** Shine sweep phase (kept for older callers): crosses in the first ~40 % of a 3.6 s cycle, then rests. */
    fun sweep(time: Float, delay: Float): Float {
        val cyc = 3.6f; val tt = ((time - delay) % cyc + cyc) % cyc
        return if (tt < 1.4f) tt / 1.4f else 1.6f
    }

    private fun slide(p: LuxPen, i: Int, f: Frame, time: Float, motion: Boolean, pal: AppPalette) {
        val u = f.u; fun X(v: Float) = v * u
        val vw = f.vw
        val bob = if (motion) sin(time * 1.6f) * 3f else 0f
        p.translate(0f, X(bob))
        card(p, i, f, time, motion, pal)
        p.translate(0f, -X(bob))
        val s = slides[i]
        val hs = headSize(p, f)
        p.text(s.line1, X(24f), X(412f), hs, false, pal.ink, 0)
        p.text(s.line2, X(24f), X(462f), hs, false, pal.accent, 0)
        var y = 506f
        for (ln in wrap(p, s.body, X(16f), X(vw - 48f))) { p.text(ln, X(24f), X(y), X(16f), false, pal.mut, 0); y += 26f }
    }

    /** Headline size: 40 dp, smaller only if the widest line would not fit the width. */
    private fun headSize(p: LuxPen, f: Frame): Float {
        var sz = 40f * f.u
        val maxW = (f.vw - 48f) * f.u
        for (s in slides) for (t in listOf(s.line1, s.line2)) { val w = p.measure(t, sz, false); if (w > maxW) sz *= maxW / w }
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

    private fun card(p: LuxPen, i: Int, f: Frame, time: Float, motion: Boolean, pal: AppPalette) {
        val u = f.u; fun X(v: Float) = v * u
        val l = X(24f); val t = X(96f); val r = X(f.vw - 24f); val b = X(352f); val rad = X(28f)
        val cxCard = (l + r) / 2f; val cyCard = (t + b) / 2f
        Lux.shadow(p, l, t, r, b, rad, if (pal.dark) 0x40000000 else 0x1A1B2A44, X(18f), X(8f))
        p.rrect(l, t, r, b, rad, pal.surface)
        p.strokeRRect(l + X(0.5f), t + X(0.5f), r - X(0.5f), b - X(0.5f), rad, X(1f), pal.line)
        val ink = pal.ink; val mut = pal.mut; val acc = pal.accent
        when (i) {
            0 -> {
                val ls = X(84f)
                Lux.shadow(p, cxCard - ls / 2f, t + X(34f), cxCard + ls / 2f, t + X(34f) + ls, X(22f), 0x26000000, X(10f), X(5f))
                p.logo(cxCard - ls / 2f, t + X(34f), ls)
                p.text("মাত্রা-কী কিবোর্ড", cxCard, t + X(158f), X(22f), false, ink, 1)
                // two language chips
                val c1 = "বাংলা"; val c2 = "English"
                val w1 = p.measure(c1, X(14f), false) + X(28f); val w2 = p.measure(c2, X(14f), false) + X(28f)
                val cy = t + X(196f); val x0 = cxCard - (w1 + w2 + X(10f)) / 2f
                p.rrect(x0, cy - X(16f), x0 + w1, cy + X(16f), X(16f), pal.soft)
                p.text(c1, x0 + w1 / 2f, cy + X(5f), X(14f), false, acc, 1)
                val x1 = x0 + w1 + X(10f)
                p.rrect(x1, cy - X(16f), x1 + w2, cy + X(16f), X(16f), pal.surface2)
                p.text(c2, x1 + w2 / 2f, cy + X(5f), X(14f), false, ink, 1)
            }
            1 -> {
                p.text("অন-স্ক্রিন কিবোর্ড", l + X(24f), t + X(44f), X(13f), false, mut, 0)
                // MatraKi row (switch on, animated once per cycle) and a dimmed second keyboard
                val k = if (motion) ((sin(time * 1.3f) + 1f) / 2f).let { if (it > 0.35f) 1f else it / 0.35f } else 1f
                fun row(y: Float, name: String, sub: String, on: Float, logo: Boolean) {
                    p.rrect(l + X(16f), y, r - X(16f), y + X(72f), X(18f), pal.surface2)
                    if (logo) p.logo(l + X(28f), y + X(18f), X(36f)) else p.rrect(l + X(28f), y + X(18f), l + X(64f), y + X(54f), X(10f), pal.line)
                    p.text(name, l + X(76f), y + X(32f), X(17f), false, ink, 0)
                    p.text(sub, l + X(76f), y + X(54f), X(12f), false, mut, 0)
                    p.save(); p.translate(r - X(84f), y + X(20f))
                    Lux.toggle(p, X(52f), X(32f), u, on, pal.gold, pal.switchOff, if (on > 0.5f) 0xFFFFFFFF.toInt() else pal.thumbOff, pal.line)
                    p.restore()
                }
                row(t + X(62f), BRAND, "বাংলা ও ইংরেজি কিবোর্ড", k, true)
                row(t + X(146f), "অন্য কিবোর্ড", "ফোনের আগের কিবোর্ড", 0f, false)
            }
            2 -> {
                // an input with "ami" and a blinking caret, then the suggestion bar
                val il = l + X(20f); val ir = r - X(20f); val it0 = t + X(36f)
                p.rrect(il, it0, ir, it0 + X(56f), X(28f), pal.surface2)
                p.text("ami", il + X(22f), it0 + X(36f), X(20f), false, ink, 0)
                val cw = p.measure("ami", X(20f), false)
                if (!motion || (time * 1.6f) % 1f < 0.6f) p.rrect(il + X(24f) + cw, it0 + X(16f), il + X(26f) + cw, it0 + X(42f), X(1f), acc)
                p.line(cxCard, it0 + X(70f), cxCard, it0 + X(96f), X(1.8f), mut)
                p.poly(floatArrayOf(cxCard - X(6f), it0 + X(90f), cxCard, it0 + X(97f), cxCard + X(6f), it0 + X(90f)), false, false, X(1.8f), mut)
                val chips = listOf("আমি", "আমার", "আমরা")
                val cy = it0 + X(140f); val cwid = (ir - il - X(16f)) / 3f
                for ((k, c) in chips.withIndex()) {
                    val x0 = il + k * (cwid + X(8f))
                    if (k == 0) p.rrect(x0, cy - X(22f), x0 + cwid, cy + X(22f), X(16f), acc)
                    p.text(c, x0 + cwid / 2f, cy + X(7f), X(19f), false, if (k == 0) pal.onAccent else ink, 1)
                }
            }
            3 -> {
                // four mini keyboards
                val looks = listOf(Triple(0xFFE8EBF1.toInt(), 0xFFFFFFFF.toInt(), 0xFF1A73E8.toInt()), Triple(0xFF16181D.toInt(), 0xFF2B2F37.toInt(), 0xFF5AAEFF.toInt()),
                    Triple(0xFFE9DFC8.toInt(), 0xFFF7F1E3.toInt(), 0xFF8A5A2B.toInt()), Triple(0xFFF9DDE6.toInt(), 0xFFFFF4F7.toInt(), 0xFFD6467A.toInt()))
                val names = listOf("হালকা", "গাঢ়", "ক্লাসিক", "গোলাপি")
                val gap = X(10f); val tw = (r - l - X(40f) - gap * 3) / 4f; val th = X(96f); val ty = t + X(52f)
                for (k in 0 until 4) {
                    val x0 = l + X(20f) + k * (tw + gap)
                    val (bg, key, ac) = looks[k]
                    val sel = k == (if (motion) ((time / 1.8f).toInt() % 4) else 0)
                    if (sel) p.strokeRRect(x0 - X(4f), ty - X(4f), x0 + tw + X(4f), ty + th + X(4f), X(16f), X(2f), acc)
                    p.rrect(x0, ty, x0 + tw, ty + th, X(12f), bg)
                    val kw = (tw - X(12f)) / 4f
                    for (row in 0 until 3) for (c in 0 until 4) {
                        val kx = x0 + X(4f) + c * (kw + X(1.3f)); val ky = ty + X(12f) + row * X(22f)
                        val last = row == 2 && c == 3
                        p.rrect(kx, ky, kx + kw - X(1f), ky + X(17f), X(4f), if (last) ac else key)
                    }
                    p.text(names[k], x0 + tw / 2f, ty + th + X(36f), X(13f), false, if (sel) ink else mut, 1)
                }
            }
            4 -> {
                val cy = cyCard - X(10f)
                val x0 = l + X(24f); val avail = (r - X(100f)) - x0
                val nb = 24; val step = avail / nb
                for (k in 0 until nb) {
                    val wob = if (motion) 0.55f + 0.45f * abs(sin(time * 3f + k * 0.5f)) else 1f
                    val hgt = X(6f) + X(44f) * abs(sin(k * 0.62f)) * (0.35f + 0.65f * sin(k / (nb - 1f) * PI.toFloat())) * wob
                    val x = x0 + k * step
                    p.rrect(x, cy - hgt / 2f, x + X(4f), cy + hgt / 2f, X(2f), if (k % 3 == 0) Lux.a(acc, 0x99) else acc)
                }
                val mx = r - X(56f)
                val pulse = if (motion) X(6f) * ((time * 1.2f) % 1f) else 0f
                p.circle(mx, cy, X(30f) + pulse, Lux.a(acc, if (motion) (0x40 * (1f - (time * 1.2f) % 1f)).toInt() else 0x30))
                p.circle(mx, cy, X(28f), acc)
                Lux.icon(p, "mic", mx, cy, X(30f), pal.onAccent, 1.9f)
                p.text("এআই ফোনেই চলে, ভয়েসে ইন্টারনেট লাগে", l + X(24f), b - X(28f), X(12f), false, mut, 0)
            }
        }
    }
}
