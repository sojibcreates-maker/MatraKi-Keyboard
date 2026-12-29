package com.sojib.matraki

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Key-press animations (Settings › থিম › «অ্যানিমেশন»). Pure maths (unit-tested on the JVM, see V316Test/V317Test);
 * [KeyAnimPainter] draws them with preallocated paints, frame-time based (no animator object), so a frame allocates
 * nothing.
 *
 * v3.17 fix ("no animation on the phone"): in v3.16 the whole effect ran from touch-down for at most 150 ms (75 ms
 * when the phone's animator scale is 0.5, 60 ms floor) at a low alpha, so it was over while the fingertip still
 * covered the key and nothing was left to see when the finger lifted. Now the effect grows while the key is held
 * (up to [HOLD] of its length, at full strength) and plays its fade-out only after the finger lifts, over
 * 180–250 ms in total, with stronger brass colours. Only an animator scale of exactly 0 turns it off.
 */
object KeyAnim {
    const val NONE = 0
    const val RIPPLE = 1
    const val POP = 2
    const val GLOW = 3
    const val SPARKLE = 4
    /** v4.1 «কী-প্রেস ইফেক্ট» add-ons (any theme): circuit pulse, particle burst, flame, spider web, colour wave. */
    const val CIRCUIT = 5
    const val PARTICLE = 6
    const val FLAME = 7
    const val WEB = 8
    const val WAVE = 9
    val ids = intArrayOf(NONE, RIPPLE, POP, GLOW, SPARKLE, CIRCUIT, PARTICLE, FLAME, WEB, WAVE)
    /** Settings labels (Bangla, English) in [ids] order. */
    val labels = listOf("কিছু না" to "None", "রিপল" to "Ripple", "পপ" to "Pop", "নিয়ন গ্লো" to "Neon glow", "স্পার্কল" to "Sparkle",
        "সার্কিট পালস" to "Circuit pulse", "পার্টিকেল বার্স্ট" to "Particle burst", "অগ্নিশিখা" to "Flame", "মাকড়সার জাল" to "Spider web", "কালার ওয়েভ" to "Colour wave")
    const val BASE_MS = 220L
    const val MIN_MS = 180L
    const val MAX_MS = 250L
    /** Part of the effect that plays while the key is still held; the rest (≥ 60 %) plays after the finger lifts. */
    const val HOLD = 0.4f
    /** Keyboard open slide-up. */
    const val OPEN_BASE_MS = 260L
    const val OPEN_MIN_MS = 200L
    const val OPEN_MAX_MS = 320L
    /** Peak alphas (0-255): clearly visible on dark and light themes, still soft. */
    const val RIPPLE_A = 0x8C
    const val GLOW_FILL_A = 0x48
    const val GLOW_RING_A = 0xD0
    const val SPARK_A = 0xF0
    /** «পপ» grows the key to at most 1 + POP_AMP. */
    const val POP_AMP = 0.12f

    /** A usable system animator scale: NaN / negative readings count as normal (1). */
    fun sane(systemScale: Float): Float = if (systemScale.isNaN() || systemScale < 0f) 1f else systemScale

    /** The style the keyboard uses: none when switched off, unknown, or the system animation scale is exactly 0. */
    fun effective(master: Boolean, style: Int, systemScale: Float): Int =
        if (!master || sane(systemScale) == 0f || style !in ids) NONE else style

    /** Effect length: follows the system scale but stays in [MIN_MS]..[MAX_MS] (0 only when the scale is 0). */
    fun duration(systemScale: Float): Long {
        val s = sane(systemScale)
        return if (s == 0f) 0L else (BASE_MS * s).toLong().coerceIn(MIN_MS, MAX_MS)
    }

    fun openDuration(systemScale: Float): Long {
        val s = sane(systemScale)
        return if (s == 0f) 0L else (OPEN_BASE_MS * s).toLong().coerceIn(OPEN_MIN_MS, OPEN_MAX_MS)
    }

    /** 0 → 1 over [durMs] from [startMs]; 1 when done (or when the duration is 0). */
    fun progress(nowMs: Long, startMs: Long, durMs: Long): Float =
        if (durMs <= 0L) 1f else ((nowMs - startMs).toFloat() / durMs).coerceIn(0f, 1f)

    /**
     * Progress of a press that went down at [downMs] and, when [upMs] > 0, was released then. While held the effect
     * grows to [HOLD] and stays there; after release it continues from where it was to 1 over the remaining part of
     * [durMs], so the fade is always seen after the finger lifts.
     */
    fun frame(nowMs: Long, downMs: Long, upMs: Long, durMs: Long): Float {
        if (durMs <= 0L) return 1f
        if (upMs <= 0L) return ((nowMs - downMs).toFloat() / durMs).coerceIn(0f, HOLD)
        val held = ((upMs - downMs).toFloat() / durMs).coerceIn(0f, HOLD)
        val tail = (nowMs - upMs).toFloat() / (durMs * (1f - held))
        return (held + (1f - held) * tail).coerceIn(held, 1f)
    }

    /** Whether another frame is needed: growing while held, fading after release. */
    fun needsFrame(t: Float, released: Boolean): Boolean = if (released) t < 1f else t < HOLD

    /** Milliseconds of the effect still to play after release (the visible part). */
    fun tailMs(durMs: Long, heldMs: Long): Long {
        if (durMs <= 0L) return 0L
        val held = (heldMs.toFloat() / durMs).coerceIn(0f, HOLD)
        return (durMs * (1f - held)).toLong()
    }

    fun easeOut(t: Float): Float { val u = 1f - t.coerceIn(0f, 1f); return 1f - u * u * u }

    /** «পপ»: the key grows to 1 + [POP_AMP] around the hold point and settles back to full size by the end. */
    fun popScale(t: Float): Float = 1f + POP_AMP * sin(PI * t.coerceIn(0f, 1f)).toFloat()

    /** Full [peak] alpha (0-255) up to [HOLD], then fading to 0 at the end. */
    fun fade(t: Float, peak: Int): Int {
        val f = ((t.coerceIn(0f, 1f) - HOLD) / (1f - HOLD)).coerceIn(0f, 1f)
        return (peak * (1f - f)).toInt().coerceIn(0, 255)
    }

    /** «স্পার্কল»: eight light particles, unit directions precomputed once. */
    const val SPARKS = 8
    val sparkCos = FloatArray(SPARKS) { cos(PI / 8 + it * 2 * PI / SPARKS).toFloat() }
    val sparkSin = FloatArray(SPARKS) { sin(PI / 8 + it * 2 * PI / SPARKS).toFloat() }
}

/**
 * Draws ripple / glow / sparkle over a key's rounded rect (the keyboard and the Settings «অ্যানিমেশন» preview share
 * it). «পপ» is a scale of the key itself, done by the caller with [KeyAnim.popScale].
 */
class KeyAnimPainter(private val density: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val r2 = RectF()
    private val path = Path()
    private fun dp(v: Float) = v * density

    fun draw(c: Canvas, style: Int, key: RectF, radius: Float, touchX: Float, touchY: Float, t: Float, accent: Int) {
        val e = KeyAnim.easeOut(t)
        val acc = accent and 0x00FFFFFF
        when (style) {
            KeyAnim.RIPPLE -> {
                c.save()
                path.reset(); path.addRoundRect(key, radius, radius, Path.Direction.CW); c.clipPath(path)
                fill.color = acc or (KeyAnim.fade(t, KeyAnim.RIPPLE_A) shl 24)
                val cx = touchX.coerceIn(key.left, key.right); val cy = touchY.coerceIn(key.top, key.bottom)
                c.drawCircle(cx, cy, hypot(key.width(), key.height()) * (0.2f + 0.85f * e), fill)
                // a bright core at the touch point makes the ripple read on light keys too
                fill.color = 0x00FFFFFF or (KeyAnim.fade(t, 0x50) shl 24)
                c.drawCircle(cx, cy, minOf(key.width(), key.height()) * 0.28f * (1f - 0.5f * t), fill)
                c.restore()
            }
            KeyAnim.GLOW -> {
                fill.color = acc or (KeyAnim.fade(t, KeyAnim.GLOW_FILL_A) shl 24); c.drawRoundRect(key, radius, radius, fill)
                stroke.strokeWidth = dp(2.2f)
                r2.set(key)
                for (i in 0 until 3) {
                    val g = dp(1.8f) * (i + 1) * (0.45f + 0.75f * e)
                    stroke.color = acc or (KeyAnim.fade(t, KeyAnim.GLOW_RING_A - i * 0x38) shl 24)
                    r2.set(key.left - g, key.top - g, key.right + g, key.bottom + g)
                    c.drawRoundRect(r2, radius + g, radius + g, stroke)
                }
            }
            KeyAnim.SPARKLE -> {
                val cx = key.centerX(); val cy = key.centerY()
                val dist = minOf(key.width(), key.height()) * 0.32f + dp(26f) * e
                val pr = dp(3.0f) * (1f - 0.5f * t)
                fill.color = acc or (KeyAnim.fade(t, KeyAnim.SPARK_A) shl 24)
                for (i in 0 until KeyAnim.SPARKS) c.drawCircle(cx + KeyAnim.sparkCos[i] * dist, cy + KeyAnim.sparkSin[i] * dist * 0.8f, pr, fill)
                fill.color = 0x00FFFFFF or (KeyAnim.fade(t, 0x90) shl 24)
                c.drawCircle(cx, cy, dp(4f) * (1f - t) + dp(1.5f), fill)
            }
            KeyAnim.CIRCUIT -> {
                // traces leave the key to the sides and down, a bright pulse runs along them, pads light at the ends
                val cx = key.centerX(); val cy = key.bottom + dp(3f)
                val a = KeyAnim.fade(t, 0xE6)
                stroke.strokeWidth = dp(2f); stroke.color = acc or (a shl 24)
                val lx = key.width() * (0.4f + 1.3f * e); val dy = key.height() * 0.75f * e
                c.drawLine(cx - lx, cy, cx + lx, cy, stroke)
                c.drawLine(cx, key.top - dp(6f) - key.height() * 0.2f * e, cx, cy + dy, stroke)
                fill.color = acc or (a shl 24)
                val pr = dp(3.2f)
                c.drawCircle(cx - lx, cy, pr, fill); c.drawCircle(cx + lx, cy, pr, fill); c.drawCircle(cx, cy + dy, pr, fill)
                fill.color = 0x00FFFFFF or (KeyAnim.fade(t, 0xF0) shl 24)
                c.drawCircle(cx + lx * e, cy, dp(2.2f), fill); c.drawCircle(cx - lx * e, cy, dp(2.2f), fill)
            }
            KeyAnim.PARTICLE -> {
                val cx = touchX.coerceIn(key.left, key.right); val cy = touchY.coerceIn(key.top, key.bottom)
                val base = minOf(key.width(), key.height()) * 0.35f
                val pr = dp(3.4f) * (1f - 0.6f * t)
                val a = KeyAnim.fade(t, 0xF0)
                for (i in 0 until Burst.N) {
                    val d = base + dp(36f) * e * Burst.speed[i]
                    fill.color = (if (i % 3 == 0) 0xFF4F8B else acc) or (a shl 24)
                    c.drawCircle(cx + Burst.cos[i] * d, cy + Burst.sin[i] * d, pr * (0.7f + 0.3f * Burst.speed[i]), fill)
                }
                stroke.strokeWidth = dp(1.4f); stroke.color = acc or (KeyAnim.fade(t, 0x60) shl 24)
                c.drawCircle(cx, cy, base + dp(30f) * e, stroke)
            }
            KeyAnim.FLAME -> {
                val a = KeyAnim.fade(t, 0xFF)
                fill.color = 0xFF7A1A or (KeyAnim.fade(t, 0x38) shl 24); c.drawRoundRect(key, radius, radius, fill)
                stroke.strokeWidth = dp(2f); stroke.color = 0xFF8A3D or (a shl 24); c.drawRoundRect(key, radius, radius, stroke)
                val top = key.top + dp(2f)
                for (i in 0 until 3) {
                    val fx = key.left + key.width() * (0.28f + 0.22f * i)
                    val hgt = key.height() * (0.55f + (if (i == 1) 0.35f else 0.1f)) * (0.35f + 0.65f * e)
                    val fw = key.width() * (if (i == 1) 0.17f else 0.13f)
                    flame(c, fx, top, fw, hgt, 0xFF5A1F or (a shl 24))
                    flame(c, fx, top, fw * 0.55f, hgt * 0.6f, 0xFFD54F or (a shl 24))
                }
            }
            KeyAnim.WEB -> {
                val cx = touchX.coerceIn(key.left, key.right); val cy = touchY.coerceIn(key.top, key.bottom)
                val rr = maxOf(key.width(), key.height()) * (0.35f + 0.6f * e)
                stroke.strokeWidth = dp(1.1f); stroke.color = 0x9AA0A6 or (KeyAnim.fade(t, 0xE0) shl 24)
                for (i in 0 until KeyAnim.SPARKS) c.drawLine(cx, cy, cx + KeyAnim.sparkCos[i] * rr, cy + KeyAnim.sparkSin[i] * rr, stroke)
                for (ring in 1..3) {
                    val q = rr * ring / 3f
                    path.reset()
                    for (i in 0..KeyAnim.SPARKS) { val j = i % KeyAnim.SPARKS; val x = cx + KeyAnim.sparkCos[j] * q; val y = cy + KeyAnim.sparkSin[j] * q; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
                    c.drawPath(path, stroke)
                }
                fill.color = 0x5F6368 or (KeyAnim.fade(t, 0xF0) shl 24); c.drawCircle(cx, cy, dp(2.6f), fill)
            }
            KeyAnim.WAVE -> {
                // a soft colour band spreads sideways from the key along its row, shifting hue as it goes
                val hue = (140f + 160f * e) % 360f
                val col = Backlight.hsv(hue) and 0x00FFFFFF
                val wx = key.width() * (0.5f + 2.6f * e)
                r2.set(key.centerX() - wx, key.top, key.centerX() + wx, key.bottom)
                fill.color = col or (KeyAnim.fade(t, 0x58) shl 24); c.drawRoundRect(r2, radius, radius, fill)
                fill.color = col or (KeyAnim.fade(t, 0x70) shl 24); c.drawRoundRect(key, radius, radius, fill)
            }
        }
    }
    private fun flame(c: Canvas, cx: Float, base: Float, fw: Float, h: Float, color: Int) {
        path.reset()
        path.moveTo(cx - fw, base)
        path.quadTo(cx - fw * 1.1f, base - h * 0.55f, cx, base - h)
        path.quadTo(cx + fw * 1.1f, base - h * 0.55f, cx + fw, base)
        path.close()
        fill.color = color; c.drawPath(path, fill)
    }
}
