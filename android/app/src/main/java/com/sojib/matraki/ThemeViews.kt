package com.sojib.matraki

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View

/** [Pen] on an Android Canvas. Paints, path and rect are reused; gradients are cached by their parameters. */
class AndroidPen(private val bnFace: Typeface? = null) : Pen {
    var c: Canvas? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val gp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path(); private val cut = Path()
    private val r = RectF()
    private val shaders = android.util.LongSparseArray<Shader>()
    private var color = 0
    private fun key(a: Float, b: Float, c1: Float, d: Float, x: Int, y: Int): Long {
        var h = 1125899906842597L
        h = 31 * h + a.toBits(); h = 31 * h + b.toBits(); h = 31 * h + c1.toBits(); h = 31 * h + d.toBits(); h = 31 * h + x; h = 31 * h + y
        return h
    }
    private inline fun shader(k: Long, make: () -> Shader): Shader {
        shaders.get(k)?.let { return it }
        if (shaders.size() > 48) shaders.clear()
        return make().also { shaders.put(k, it) }
    }
    override fun fill(color: Int) { this.color = color; p.color = color; sp.color = color; tp.color = color }
    override fun rect(l: Float, t: Float, r: Float, b: Float) { c?.drawRect(l, t, r, b, p) }
    override fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float) { this.r.set(l, t, r, b); c?.drawRoundRect(this.r, rad, rad, p) }
    override fun circle(cx: Float, cy: Float, r: Float) { c?.drawCircle(cx, cy, r, p) }
    override fun oval(l: Float, t: Float, r: Float, b: Float) { this.r.set(l, t, r, b); c?.drawOval(this.r, p) }
    override fun ring(cx: Float, cy: Float, r: Float, width: Float) { sp.strokeWidth = width; c?.drawCircle(cx, cy, r, sp) }
    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float) { sp.strokeWidth = width; c?.drawLine(x1, y1, x2, y2, sp) }
    override fun moveTo(x: Float, y: Float) { path.moveTo(x, y) }
    override fun lineTo(x: Float, y: Float) { path.lineTo(x, y) }
    override fun quadTo(cx: Float, cy: Float, x: Float, y: Float) { path.quadTo(cx, cy, x, y) }
    override fun closeFill() { path.close(); c?.drawPath(path, p); path.rewind() }
    override fun strokePath(width: Float) { sp.strokeWidth = width; c?.drawPath(path, sp); path.rewind() }
    override fun vGrad(l: Float, t: Float, r: Float, b: Float, top: Int, bottom: Int) {
        gp.shader = shader(key(l, t, r, b, top, bottom)) { LinearGradient(l, t, l, b, top, bottom, Shader.TileMode.CLAMP) }
        c?.drawRect(l, t, r, b, gp); gp.shader = null
    }
    override fun dGrad(l: Float, t: Float, r: Float, b: Float, c0: Int, c1: Int) {
        gp.shader = shader(key(l, t, r, b, c0, c1) xor 0x5bd1e995L) { LinearGradient(l, t, r, b, c0, c1, Shader.TileMode.CLAMP) }
        c?.drawRect(l, t, r, b, gp); gp.shader = null
    }
    override fun glow(cx: Float, cy: Float, r: Float, color: Int) {
        if (r <= 0f) return
        gp.shader = shader(key(cx, cy, r, 7f, color, 3)) { RadialGradient(cx, cy, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP) }
        c?.drawCircle(cx, cy, r, gp); gp.shader = null
    }
    override fun crescent(cx: Float, cy: Float, r: Float, dx: Float, dy: Float, rCut: Float) {
        val cv = c ?: return
        path.rewind(); path.addCircle(cx, cy, r, Path.Direction.CW)
        cut.rewind(); cut.addCircle(cx + dx, cy + dy, rCut, Path.Direction.CW)
        path.op(cut, Path.Op.DIFFERENCE)
        cv.drawPath(path, p); path.rewind()
    }
    override fun save() { c?.save() }
    override fun rotate(deg: Float, px: Float, py: Float) { c?.rotate(deg, px, py) }
    override fun translate(dx: Float, dy: Float) { c?.translate(dx, dy) }
    override fun clip(l: Float, t: Float, r: Float, b: Float) { c?.clipRect(l, t, r, b) }
    override fun restore() { c?.restore() }
    override fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, bangla: Boolean) {
        tp.textSize = size; tp.typeface = if (bangla && bnFace != null) bnFace else Typeface.DEFAULT; tp.isFakeBoldText = bold
        c?.drawText(s, x, y - (tp.descent() + tp.ascent()) / 2f, tp)
    }
}

/**
 * v3.15 keyboard background: theme gradient + procedural art, or the user's photo (center-cropped to the keyboard,
 * position top/middle/bottom) with a dim layer. It reports no intrinsic size, so the keyboard's height comes only
 * from its keys, never from the picture (v3.14 put the photo in an ImageView, whose height followed the image).
 */
class Backdrop(private val base: Theme, private val bg2: Int, private val diag: Boolean, private val art: Int,
               private val photo: Bitmap?, private val focus: Int, private val dimAlpha: Int, private val dimColor: Int) : Drawable() {
    private val pen = AndroidPen()
    private val src = Rect()
    private val bp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    override fun onBoundsChange(b: Rect) {
        val ph = photo ?: return
        val r = CropMath.crop(ph.width, ph.height, b.width(), b.height(), focus)
        src.set(r[0], r[1], r[2], r[3])
    }
    override fun draw(c: Canvas) {
        val b = bounds; val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val ph = photo
        if (ph != null) {
            c.drawBitmap(ph, src, b, bp)
            if (dimAlpha > 0) c.drawColor((dimAlpha shl 24) or (dimColor and 0x00FFFFFF))
            return
        }
        pen.c = c
        c.save(); c.translate(b.left.toFloat(), b.top.toFloat())
        if (bg2 != 0) { if (diag) pen.dGrad(0f, 0f, w, h, base.bg, bg2) else pen.vGrad(0f, 0f, w, h, base.bg, bg2) }
        else { pen.fill(base.bg); pen.rect(0f, 0f, w, h) }
        if (art != 0) ThemeArt.draw(pen, art, w, h, base)
        c.restore()
        pen.c = null
    }
    override fun getIntrinsicWidth() = -1
    override fun getIntrinsicHeight() = -1
    override fun getMinimumHeight() = 0
    override fun getMinimumWidth() = 0
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("platform API") override fun getOpacity() = PixelFormat.OPAQUE
}

/** Live mini preview of a theme for Settings › থিম (the same drawing as the keyboard background). */
class ThemeTileView(ctx: Context, private val base: Theme, private val split: Theme?, bn: Typeface?) : View(ctx) {
    private val pen = AndroidPen(bn)
    private val clipPath = Path()
    private val rf = RectF()
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        clipPath.rewind(); rf.set(0f, 0f, w.toFloat(), h.toFloat())
        val rad = 14 * resources.displayMetrics.density
        clipPath.addRoundRect(rf, rad, rad, Path.Direction.CW)
    }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.save(); c.clipPath(clipPath)
        pen.c = c
        ThemePreview.draw(pen, base, w, h)
        if (split != null) { c.save(); c.clipRect(w / 2f, 0f, w, h); ThemePreview.draw(pen, split, w, h); c.restore() }
        pen.c = null
        c.restore()
    }
}

/**
 * v3.17 Settings › থিম › «অ্যানিমেশন» live preview: a row of mini keys in the current keyboard theme. Tapping one
 * plays the chosen press effect exactly as the keyboard does ([KeyAnim] timing, [KeyAnimPainter] drawing).
 */
class AnimPreviewView(ctx: Context, private val t: Theme, private val face: Typeface?, private val style: Int, private val durMs: Long) : View(ctx) {
    private val density = ctx.resources.displayMetrics.density
    private val painter = KeyAnimPainter(density)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val labels = arrayOf("ক", "খ", "গ", "ঘ", "ঙ")
    private val keys = Array(labels.size) { RectF() }
    private val bgRect = RectF()
    private val scaled = RectF()
    private var bgShader: Shader? = null
    private var active = -1
    private var down = 0L; private var up = 0L
    private var tx = 0f; private var ty = 0f
    private fun dp(v: Float) = v * density
    init { isClickable = true; contentDescription = "animation preview" }

    override fun onMeasure(wSpec: Int, hSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(wSpec), dp(76f).toInt())

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        bgRect.set(0f, 0f, w.toFloat(), h.toFloat())
        bgShader = if (t.bg2 != 0) LinearGradient(0f, 0f, 0f, h.toFloat(), t.bg, t.bg2, Shader.TileMode.CLAMP) else null
        val pad = dp(14f); val gap = dp(8f); val n = labels.size
        val kw = minOf(dp(52f), (w - pad * 2 - gap * (n - 1)) / n); val kh = dp(46f)
        var x = (w - (kw * n + gap * (n - 1))) / 2f; val y = (h - kh) / 2f
        for (k in keys) { k.set(x, y, x + kw, y + kh); x += kw + gap }
    }

    /** Plays the effect once on the middle key (after a style change), as a short tap. */
    fun demo() {
        if (style == KeyAnim.NONE || durMs <= 0L) return
        active = labels.size / 2; val now = android.os.SystemClock.uptimeMillis()
        down = now; up = now + 90; tx = keys[active].centerX(); ty = keys[active].centerY(); postInvalidateOnAnimation()
    }

    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                val i = keys.indexOfFirst { it.contains(e.x, e.y) }
                if (i < 0) return true
                active = i; down = android.os.SystemClock.uptimeMillis(); up = 0L; tx = e.x; ty = e.y
                performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); invalidate()
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                if (active >= 0 && up == 0L) { up = android.os.SystemClock.uptimeMillis(); invalidate() }
                if (e.actionMasked == android.view.MotionEvent.ACTION_UP) performClick()
            }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onDraw(c: Canvas) {
        val r = dp(14f)
        fill.shader = bgShader; fill.color = if (bgShader == null) (t.bg or (0xFF shl 24)) else 0xFFFFFFFF.toInt()
        c.drawRoundRect(bgRect, r, r, fill); fill.shader = null
        val now = android.os.SystemClock.uptimeMillis()
        val tt = if (active >= 0) KeyAnim.frame(now, down, up, durMs) else 1f
        val released = up != 0L && now >= up
        val kr = dp(9f)
        for (i in keys.indices) {
            val k = keys[i]
            val pressedNow = i == active && !released
            val s = if (i == active && style == KeyAnim.POP) KeyAnim.popScale(tt) else 1f
            scaled.set(k.centerX() - k.width() * s / 2f, k.centerY() - k.height() * s / 2f, k.centerX() + k.width() * s / 2f, k.centerY() + k.height() * s / 2f)
            fill.color = if (pressedNow) t.keyPressed or (0xFF shl 24) else t.key or (0xFF shl 24)
            c.drawRoundRect(scaled, kr * s, kr * s, fill)
            txt.color = t.text; txt.textSize = dp(21f) * s; txt.typeface = face
            c.drawText(labels[i], scaled.centerX(), scaled.centerY() - (txt.descent() + txt.ascent()) / 2f, txt)
        }
        if (active >= 0) {
            if (style != KeyAnim.POP) painter.draw(c, style, keys[active], kr, tx, ty, tt, t.accent)
            if (released && tt >= 1f) active = -1
            else if (KeyAnim.needsFrame(tt, released) || !released) postInvalidateOnAnimation()
        }
    }
}
