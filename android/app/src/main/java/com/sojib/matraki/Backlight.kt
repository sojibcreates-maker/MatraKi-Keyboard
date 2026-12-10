package com.sojib.matraki

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.widget.ImageView

/**
 * v3.24 «ব্যাকলাইট»: a coloured light around every key, like a lit gaming keyboard. Static colours are drawn once
 * into the keyboard's cached idle bitmap (no cost while typing); «রংধনু ঢেউ» moves its colours with a light
 * ~25 fps overlay of key rims only.
 */
object Backlight {
    const val OFF = 0
    const val RAINBOW = 20
    const val WAVE = 21
    /** id → (bn, en, colour) for the solid colours. */
    val colors = linkedMapOf(
        1 to Triple("সাদা", "White", 0xFFFFFFFF.toInt()),
        2 to Triple("সোনালি", "Gold", 0xFFFFC857.toInt()),
        3 to Triple("লাল", "Red", 0xFFFF3B4E.toInt()),
        4 to Triple("কমলা", "Orange", 0xFFFF8A2A.toInt()),
        5 to Triple("সবুজ", "Green", 0xFF39FF88.toInt()),
        6 to Triple("নীল", "Blue", 0xFF3D8BFF.toInt()),
        7 to Triple("আকাশি", "Cyan", 0xFF2EE6FF.toInt()),
        8 to Triple("বেগুনি", "Purple", 0xFFB45CFF.toInt()),
        9 to Triple("গোলাপি", "Pink", 0xFFFF4FB8.toInt()))
    val ids: List<Int> = listOf(OFF) + colors.keys + listOf(RAINBOW, WAVE)
    fun label(id: Int, en: Boolean): String = when (id) {
        OFF -> if (en) "Off" else "বন্ধ"
        RAINBOW -> if (en) "Rainbow" else "রংধনু"
        WAVE -> if (en) "Rainbow wave" else "রংধনু ঢেউ"
        else -> colors[id]?.let { if (en) it.second else it.first } ?: ""
    }
    /** The swatch colour shown in Settings (rainbow modes show red as a stand-in; Settings draws them as a gradient). */
    fun swatch(id: Int): Int = colors[id]?.third ?: 0xFFFF3B4E.toInt()
    fun animated(id: Int) = id == WAVE
    /** Glow alpha for brightness 1..3. */
    fun glowAlpha(level: Int) = when (level) { 1 -> 0x60; 3 -> 0xF0; else -> 0xA8 }
    fun rimAlpha(level: Int) = when (level) { 1 -> 0x70; 3 -> 0xF0; else -> 0xB0 }
    /** Hue in degrees for position [fx] (0..1 across the keyboard) at time [tMs] (0 for still modes). */
    fun hue(fx: Float, tMs: Long): Float { val v = fx * 300f + (tMs % 4000L) * 360f / 4000f; return ((v % 360f) + 360f) % 360f }
    /** Pure HSV(h, 1, 1) → ARGB (no android.graphics.Color, so it is unit tested). */
    fun hsv(h: Float): Int {
        val x = h / 60f; val i = x.toInt() % 6; val f = x - x.toInt()
        val q = ((1 - f) * 255).toInt(); val t = (f * 255).toInt()
        val (r, g, b) = when (i) { 0 -> Triple(255, t, 0); 1 -> Triple(q, 255, 0); 2 -> Triple(0, 255, t); 3 -> Triple(0, q, 255); 4 -> Triple(t, 0, 255); else -> Triple(255, 0, q) }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
    fun colorAt(id: Int, fx: Float, tMs: Long): Int = when (id) {
        RAINBOW -> hsv(hue(fx, 0))
        WAVE -> hsv(hue(fx, tMs))
        else -> colors[id]?.third ?: 0
    }
    fun withAlpha(c: Int, a: Int) = (c and 0x00FFFFFF) or ((a and 255) shl 24)
}

/**
 * v3.24: the toolbar's MatraKi logo, always gently alive: a slow breath (±4 %) and a soft brass light sweeping
 * across it every few seconds. ~20 fps, draws only itself, stops when the keyboard is hidden. Not clickable.
 */
class LogoView(ctx: Context) : ImageView(ctx) {
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
    private val bounds = RectF()
    private var shader: LinearGradient? = null
    private var shW = 0f
    private val t0 = SystemClock.uptimeMillis()
    override fun onDraw(c: Canvas) {
        val t = SystemClock.uptimeMillis() - t0
        val breath = 1f + 0.04f * kotlin.math.sin(t * 2.0 * Math.PI / 2600.0).toFloat()
        val cx = width / 2f; val cy = height / 2f
        bounds.set(0f, 0f, width.toFloat(), height.toFloat())
        val sc = c.saveLayer(bounds, null)
        c.scale(breath, breath, cx, cy)
        super.onDraw(c)
        // light sweep: 0..1 during the first 45 % of a 3.2 s cycle
        val ph = (t % 3200L) / 3200f / 0.45f
        if (ph < 1f && width > 0) {
            val w = width.toFloat()
            if (shader == null || shW != w) {
                shW = w
                shader = LinearGradient(-w * 0.35f, 0f, w * 0.35f, 0f, intArrayOf(0x00FFFFFF, 0x99FFF1C8.toInt(), 0x00FFFFFF), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            }
            shine.shader = shader
            c.save(); c.translate(-w * 0.4f + ph * w * 1.8f, 0f); c.rotate(20f, w * 0.0f, cy)
            c.drawRect(-w, -height.toFloat(), w, height * 2f, shine); c.restore()
        }
        c.restoreToCount(sc)
        if (isShown) postInvalidateDelayed(50)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); invalidate() }
}
