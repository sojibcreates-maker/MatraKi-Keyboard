package com.sojib.matraki

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * v3.16 key-press animations (Settings › থিম › «অ্যানিমেশন»). Pure maths (unit-tested on the JVM); [KeyboardView]
 * draws them inside its own onDraw with preallocated paints, frame-time based (one short burst, no animator object),
 * so a frame allocates nothing. Every effect lasts at most [MAX_MS] and is switched off when the phone's
 * «অ্যানিমেশন স্কেল» (animator duration scale) is 0.
 */
object KeyAnim {
    const val NONE = 0
    const val RIPPLE = 1
    const val POP = 2
    const val GLOW = 3
    const val SPARKLE = 4
    val ids = intArrayOf(NONE, RIPPLE, POP, GLOW, SPARKLE)
    /** Settings labels (Bangla, English) in [ids] order. */
    val labels = listOf("কিছু না" to "None", "রিপল" to "Ripple", "পপ" to "Pop", "গ্লো" to "Glow", "স্পার্কল" to "Sparkle")
    const val MAX_MS = 150L
    const val MIN_MS = 60L

    /** The style the keyboard uses: none when switched off, unknown, or the system animation scale is 0. */
    fun effective(master: Boolean, style: Int, systemScale: Float): Int =
        if (!master || systemScale <= 0f || style !in ids) NONE else style

    /** Effect length for the system animation scale (shorter when the phone speeds animations up, never over [MAX_MS]). */
    fun duration(systemScale: Float): Long =
        if (systemScale <= 0f) 0L else (MAX_MS * minOf(1f, systemScale)).toLong().coerceIn(MIN_MS, MAX_MS)

    /** 0 → 1 over [durMs] from [startMs]; 1 when done (or when the duration is 0). */
    fun progress(nowMs: Long, startMs: Long, durMs: Long): Float =
        if (durMs <= 0L) 1f else ((nowMs - startMs).toFloat() / durMs).coerceIn(0f, 1f)

    fun easeOut(t: Float): Float { val u = 1f - t.coerceIn(0f, 1f); return 1f - u * u * u }

    /** «পপ»: the key dips to 92 % and springs back to full size by the end. */
    fun popScale(t: Float): Float = 1f - 0.08f * sin(PI * t.coerceIn(0f, 1f)).toFloat()

    /** Fading alpha from [peak] (0-255) to 0. */
    fun fade(t: Float, peak: Int): Int = (peak * (1f - t.coerceIn(0f, 1f))).toInt().coerceIn(0, 255)

    /** «স্পার্কল»: eight light particles, unit directions precomputed once. */
    const val SPARKS = 8
    val sparkCos = FloatArray(SPARKS) { cos(PI / 8 + it * 2 * PI / SPARKS).toFloat() }
    val sparkSin = FloatArray(SPARKS) { sin(PI / 8 + it * 2 * PI / SPARKS).toFloat() }
}
