package com.sojib.matraki

/**
 * v3.17: the MatraKi app (Settings, every settings page, dialogs, status/navigation bars) takes its colours from
 * the keyboard theme the user picked. Pure Kotlin (unit-tested on the JVM, V317Test): text colours are pushed
 * towards white (dark themes) or black (light themes) until they reach the WCAG contrast they need on every surface
 * they sit on, so any theme, including a custom one, stays readable. Onyx and Paper keep their exact design palette.
 */
class AppPalette(
    val dark: Boolean,
    /** Window background (also the status bar). */
    val page: Int,
    /** Cards and the bottom navigation (also the navigation bar). */
    val surface: Int,
    /** Inputs, segmented controls, previews inside cards. */
    val surface2: Int,
    val line: Int,
    /** Selected tab / chip background. */
    val soft: Int,
    /** Main text (aims for 7:1, always ≥ 4.5:1 on page, surface, surface2 and soft). */
    val ink: Int,
    /** Secondary text (≥ 4.5:1 on page, surface and surface2). */
    val mut: Int,
    /** Accent for text, icons and filled buttons (≥ 4.5:1 on page, surface and soft). */
    val accent: Int,
    /** Text on an accent fill (≥ 4.5:1). */
    val onAccent: Int,
    val switchOff: Int,
    val thumbOff: Int,
    /** v3.17 lux: the three stops of the gold fill (buttons, selected pills, toggles, slider fill). */
    val gold: IntArray = intArrayOf(accent, accent, accent),
    /** Text on the gold fill (≥ 4.5:1 on every stop). */
    val onGold: Int = onAccent,
    /** Destructive text (≥ 4.5:1 on page, surface, surface2). */
    val danger: Int = AppTheme.ensure(0xFFC2553F.toInt(), intArrayOf(page, surface, surface2), 4.5)
)

object AppTheme {
    private fun lin(c: Int): Double { val s = c / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
    /** WCAG relative luminance of an opaque colour. */
    fun luminance(c: Int) = 0.2126 * lin((c shr 16) and 255) + 0.7152 * lin((c shr 8) and 255) + 0.0722 * lin(c and 255)
    fun contrast(a: Int, b: Int): Double { val x = luminance(a); val y = luminance(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    fun opaque(c: Int) = c or (0xFF shl 24)
    fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = ((((a shr s) and 255) * (1 - t) + ((b shr s) and 255) * t).toInt().coerceIn(0, 255)) shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()

    /** [fg] moved step by step towards white or black (whichever helps) until it reaches [min] on every one of [bgs]. */
    fun ensure(fg: Int, bgs: IntArray, min: Double): Int {
        val f = opaque(fg)
        fun worst(c: Int) = bgs.minOf { contrast(c, opaque(it)) }
        if (worst(f) >= min) return f
        val toWhite = mix(f, WHITE, 1f); val toBlack = mix(f, BLACK, 1f)
        val target = if (worst(toWhite) >= worst(toBlack)) toWhite else toBlack
        var t = 0.05f
        while (t <= 1f) { val c = mix(f, target, t); if (worst(c) >= min) return c; t += 0.05f }
        return target
    }

    /** Onyx (dark): the v3.16 app palette, unchanged. Paper (light): the v3.16 palette with its secondary text and
     *  brass text nudged a few percent darker, which lifts them from ~4.1–4.45:1 to ≥ 4.5:1. */
    val onyx = AppPalette(true, 0xFF0A0B0C.toInt(), 0xFF121416.toInt(), 0xFF191C1F.toInt(), 0xFF2C3033.toInt(), 0xFF282216.toInt(),
        0xFFF2EEE6.toInt(), 0xFF96988F.toInt(), 0xFFC9A961.toInt(), 0xFF15130E.toInt(), 0xFF3A3E42.toInt(), 0xFFD9D6CF.toInt())
    val paper: AppPalette by lazy {
        val page = 0xFFEDE9E0.toInt(); val surface = 0xFFFAF8F3.toInt(); val surface2 = 0xFFF1EDE4.toInt(); val soft = 0xFFEFE6D1.toInt()
        AppPalette(false, page, surface, surface2, 0xFFD8D1C2.toInt(), soft, 0xFF1A1A18.toInt(),
            ensure(0xFF6E6A60.toInt(), intArrayOf(page, surface, surface2), 4.5), ensure(0xFF8A6A2F.toInt(), intArrayOf(page, surface, soft, surface2), 4.5),
            0xFFFFFFFF.toInt(), 0xFFCFC8B8.toInt(), 0xFFFFFFFF.toInt())
    }

    /** v3.17: the default app look, premium and light ([Lux]): ivory page, white cards, warm hairlines, deep ink,
     *  champagne gold. Used unless the user turns on «অ্যাপের রং কিবোর্ডের থিমে». */
    val lux: AppPalette by lazy {
        AppPalette(false, Lux.PAGE, Lux.CARD, Lux.WELL, Lux.LINE, Lux.SOFT, Lux.INK,
            ensure(Lux.MUTED, intArrayOf(Lux.PAGE, Lux.CARD, Lux.WELL, Lux.SOFT), 4.5), ensure(Lux.GOLD_TEXT, intArrayOf(Lux.PAGE, Lux.CARD, Lux.WELL, Lux.SOFT), 4.5),
            0xFFFFFFFF.toInt(), 0xFFE6E0D4.toInt(), 0xFFFFFFFF.toInt(),
            Lux.GOLD, ensure(Lux.INK, Lux.GOLD, 4.5), ensure(Lux.RED, intArrayOf(Lux.PAGE, Lux.CARD, Lux.WELL), 4.5))
    }

    /** Gold-fill stops for a theme palette: its accent a little lighter, as is, a little deeper. */
    fun goldOf(accent: Int, dark: Boolean): IntArray = intArrayOf(mix(accent, WHITE, if (dark) 0.16f else 0.2f), accent, mix(accent, BLACK, 0.1f))

    /** v4.0 modern minimal app look (mock-up «সেটিংস ও বিল্টইন আপডেট»): light grey page, white cards, blue accent. */
    val modernLight: AppPalette by lazy {
        val page = 0xFFF3F5F9.toInt(); val card = 0xFFFFFFFF.toInt(); val well = 0xFFEEF1F6.toInt(); val soft = 0xFFE3EDFC.toInt()
        val acc = ensure(0xFF1A73E8.toInt(), intArrayOf(page, card, well, soft), 4.5)
        AppPalette(false, page, card, well, 0xFFE1E5EC.toInt(), soft, 0xFF1B1F27.toInt(),
            ensure(0xFF5F6875.toInt(), intArrayOf(page, card, well, soft), 4.5), acc, WHITE, 0xFFCDD3DD.toInt(), WHITE,
            intArrayOf(acc, acc, acc), ensure(WHITE, intArrayOf(acc), 4.5))
    }
    val modernDark: AppPalette by lazy {
        val page = 0xFF111318.toInt(); val card = 0xFF1C1F26.toInt(); val well = 0xFF252932.toInt(); val soft = 0xFF1E2D44.toInt()
        val acc = ensure(0xFF5AAEFF.toInt(), intArrayOf(page, card, well, soft), 4.5)
        val on = ensure(0xFF0B1220.toInt(), intArrayOf(acc), 4.5)
        AppPalette(true, page, card, well, 0xFF2E333D.toInt(), soft, 0xFFF1F3F7.toInt(),
            ensure(0xFF9AA3B0.toInt(), intArrayOf(page, card, well, soft), 4.5), acc, on, 0xFF3A404B.toInt(), 0xFFD9DDE3.toInt(),
            intArrayOf(acc, acc, acc), on)
    }

    /** The app palette for the «অ্যাপের চেহারা» choice ([Prefs.appLook]) and the phone's dark mode. */
    fun look(id: String, night: Boolean): AppPalette = when (id) {
        "dark" -> modernDark
        "auto" -> if (night) modernDark else modernLight
        "lux" -> lux
        else -> modernLight
    }

    /** The app palette for keyboard theme [t] (the base theme, before any see-through overlay). */
    fun from(t: Theme): AppPalette {
        if (t === Themes.onyx) return onyx
        if (t === Themes.paper) return paper
        if (t === Themes.m4Light) return modernLight
        if (t === Themes.m4Dark) return modernDark
        val bg = opaque(t.bg)
        val dark = t.dark
        // art/gradient themes: the page is the theme's background a little towards its second colour
        val page0 = if (t.bg2 != 0) mix(bg, opaque(t.bg2), 0.25f) else bg
        val key = opaque(t.key)
        // v4.5: a light theme on a deep background (light keys on Bangladesh green, «লাল-সবুজ শাপলা»): the app takes the keys' colour
        val page = if (!dark && luminance(page0) < 0.35) mix(key, page0, 0.12f) else page0
        var surface = if (dark) mix(page, key, 0.7f) else mix(page, key, 0.8f)
        // cards must read as a separate layer: nudge them lighter (dark) / whiter (light) when the key colour is too close
        if (contrast(surface, page) < 1.12) surface = if (dark) mix(page, WHITE, 0.07f) else mix(page, WHITE, 0.6f)
        val text = opaque(t.text)
        val surface2 = mix(surface, text, if (dark) 0.06f else 0.05f)
        val line = mix(surface, text, if (dark) 0.16f else 0.18f)
        val accRaw = opaque(t.accent)
        val soft = mix(surface, accRaw, if (dark) 0.18f else 0.14f)
        val ink = ensure(text, intArrayOf(page, surface, surface2, soft), 7.0)
        val mut = ensure(t.hint, intArrayOf(page, surface, surface2), 4.5)
        val accent = ensure(accRaw, intArrayOf(page, surface, soft, surface2), 4.5)
        val onAccent = ensure(if (contrast(t.accentText, accent) >= 4.5) t.accentText else if (luminance(accent) > 0.3) BLACK else WHITE, intArrayOf(accent), 4.5)
        val switchOff = mix(surface, text, if (dark) 0.22f else 0.25f)
        val thumbOff = if (dark) mix(text, surface, 0.15f) else WHITE
        // gold fill: ink (black or white, whichever reads better) on it, each stop nudged until it is ≥ 4.5:1
        val g0 = goldOf(accent, dark)
        val onGold = if (g0.minOf { contrast(BLACK, it) } >= g0.minOf { contrast(WHITE, it) }) ensure(onAccent.takeIf { luminance(it) < 0.2 } ?: BLACK, g0, 4.5)
            else ensure(onAccent.takeIf { luminance(it) > 0.6 } ?: WHITE, g0, 4.5)
        val gold = IntArray(3) { i -> var c = g0[i]; val away = if (luminance(onGold) < 0.5) WHITE else BLACK; var t = 0f
            while (contrast(onGold, c) < 4.5 && t < 1f) { t += 0.05f; c = mix(g0[i], away, t) }; c }
        return AppPalette(dark, page, surface, surface2, line, soft, ink, mut, accent, onAccent, switchOff, thumbOff, gold, onGold)
    }
}
