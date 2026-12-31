package com.sojib.matraki

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.ImageView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * v4.5 «লোগো এনিমেশন»: the loop of the toolbar logo, pure (unit tested). One cycle: a short rest on the full icon
 * ([HOLD_MS]), the petals, disc, ring and «ম» fold back into the green tile ([CLOSE_MS]), then the shapla blooms
 * again — the launch splash's icon timeline without the text, 1.1× faster ([PLAY_MS]) — and the cycle repeats as long
 * as the keyboard is on screen. Frames at ~30 fps while something moves, none at all during the rest.
 */
object LogoLoop {
    const val HOLD_MS = 600L
    const val CLOSE_MS = 350L
    const val SPEED = 1.1f
    /** the icon part of the splash timeline ends with the last sparkle at 3.3 s */
    const val PLAY_T = 3.3f
    val PLAY_MS = (PLAY_T / SPEED * 1000f).toLong()
    val CYCLE_MS = HOLD_MS + CLOSE_MS + PLAY_MS
    const val FRAME_MS = 33L
    const val HOLD = 0; const val CLOSE = 1; const val PLAY = 2

    fun pos(ms: Long): Long = if (ms < 0) 0 else ms % CYCLE_MS
    fun phase(ms: Long): Int { val p = pos(ms); return if (p < HOLD_MS) HOLD else if (p < HOLD_MS + CLOSE_MS) CLOSE else PLAY }
    /** time on the splash timeline to draw (the full icon during the rest and the fold) */
    fun animT(ms: Long): Float { val p = pos(ms); return if (p < HOLD_MS + CLOSE_MS) PLAY_T else min(PLAY_T, (p - HOLD_MS - CLOSE_MS) / 1000f * SPEED) }
    /** size and opacity of everything on the tile: 1, folding to 0 during [CLOSE] */
    fun closeK(ms: Long): Float {
        val p = pos(ms)
        if (p < HOLD_MS || p >= HOLD_MS + CLOSE_MS) return 1f
        return 1f - SplashView.eIo3((p - HOLD_MS).toFloat() / CLOSE_MS)
    }
    /** how long until the next frame is needed: the rest of the hold, else one 30 fps frame */
    fun nextDelay(ms: Long): Long { val p = pos(ms); return if (p < HOLD_MS) max(1L, HOLD_MS - p) else FRAME_MS }
    /** the loop runs only with the setting on, the phone's animations on and battery saver off */
    fun allowed(setting: Boolean, animScale: Float, powerSave: Boolean) = setting && animScale > 0f && !powerSave
}

/**
 * v4.5: the toolbar's shapla logo, alive. Shows the static logo ([R.drawable.logo]) and, while the keyboard is on
 * screen and [LogoLoop.allowed], loops the logo animation painted from a small sprite atlas
 * (assets/splash/matraki_toolbar.png, table [ToolbarLogoAtlas]; 1/4 of the splash sprites, ~0.7 MB decoded once per
 * process on a background thread). No allocation per frame: matrices, paths and shaders are made once. It stops (and
 * rests on the static logo) when the keyboard is hidden, the view leaves the window, or the screen goes off. Not
 * clickable: the logo is decoration, as before.
 */
class ToolbarLogoView(ctx: Context) : ImageView(ctx) {
    companion object {
        @Volatile private var atlas: Bitmap? = null
        @Volatile private var loading = false
        private val waiting = ArrayList<ToolbarLogoView>()

        private fun need(v: ToolbarLogoView) {
            if (atlas != null) return
            synchronized(waiting) { if (v !in waiting) waiting += v }
            if (loading) return
            loading = true
            val app = v.context.applicationContext ?: v.context
            Thread({
                val b = runCatching {
                    app.assets.open("splash/matraki_toolbar.png").use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 })
                    }
                }.getOrNull()
                Handler(Looper.getMainLooper()).post {
                    atlas = b; loading = false
                    val l = synchronized(waiting) { ArrayList(waiting).also { waiting.clear() } }
                    if (b != null) for (w in l) w.kick()
                }
            }, "matraki-logo").apply { priority = Thread.MIN_PRIORITY }.start()
        }
    }

    /** settings / animator scale / battery saver allow the loop ([LogoLoop.allowed]) */
    var allowed = false; set(v) { if (field != v) { field = v; kick() } }
    /** the keyboard is on screen (onStartInputView / onWindowShown … onFinishInputView / onWindowHidden) */
    var running = false; set(v) { if (field != v) { field = v; if (v) t0 = SystemClock.uptimeMillis(); kick() } }
    private var screenOn = true
    private var t0 = 0L
    private var pending = false
    private val power = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val tick = Runnable { pending = false; invalidate() }

    private fun live(): Boolean = allowed && running && screenOn && isAttachedToWindow && windowVisibility == VISIBLE
    /** (re)start or stop: redraw now; the next frame is scheduled from onDraw */
    private fun kick() {
        if (live() && atlas == null) need(this)
        removeCallbacks(tick); pending = false
        invalidate()
    }
    private fun schedule(d: Long) { if (!pending) { pending = true; postDelayed(tick, d) } }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); kick() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(tick); pending = false; synchronized(waiting) { waiting.remove(this) } }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); kick() }
    override fun onScreenStateChanged(screenState: Int) { super.onScreenStateChanged(screenState); screenOn = screenState == SCREEN_STATE_ON; kick() }

    // ---- drawing (same layers and easing as SplashView, minus the texts and the tile's pop)
    private val C = SplashAtlas.CANVAS
    private val rows = ToolbarLogoAtlas.ROWS
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val src = Rect(); private val dst = RectF()
    private val tileClip = Path().apply { addRoundRect(RectF(0f, 0f, C, C), C * 0.225f, C * 0.225f, Path.Direction.CW) }
    private val pie = Path(); private val pieOval = RectF(-C / 2f, -C / 2f, C * 1.5f, C * 1.5f)
    private val m = Matrix(); private val vals = FloatArray(9)
    private val sweepM = Matrix()
    private val glint = RadialGradient(0f, 0f, 1f, intArrayOf(0xFFFFF2CC.toInt(), 0x5EFFF2CC, 0x05FFF2CC, 0x00FFF2CC), floatArrayOf(0f, 0.33f, 0.66f, 1f), Shader.TileMode.CLAMP)
    private val starFill = RadialGradient(0f, 0f, 0.95f, intArrayOf(0xFFFFFFF7.toInt(), 0xC7FFFFF7.toInt(), 0x00FFFFF7), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val starCore = RadialGradient(0f, 0f, 0.34f, intArrayOf(0xFFFFFFF7.toInt(), 0x96FFFFF7.toInt(), 0x00FFFFF7), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    private val star = Path().apply {
        val L = 0.95f; val w = 0.09f
        moveTo(L, 0f); quadTo(w, w, 0f, L); quadTo(-w, w, -L, 0f); quadTo(-w, -w, 0f, -L); quadTo(w, -w, L, 0f); close()
    }
    private val sweepK = C / (1f + 0.55f * 0.55f)
    private val sweep: LinearGradient = run {
        // the band around q = 0; moved along (1, 0.55) by its local matrix
        val n = 33; val cols = IntArray(n); val stops = FloatArray(n)
        for (i in 0 until n) {
            val f = i / (n - 1f); val q = -0.4f + 0.8f * f
            val band = 0.42f * exp(-(q / 0.10f).pow(2)) + 0.35f * exp(-((q - 0.05f) / 0.022f).pow(2))
            cols[i] = ((255 * SplashView.cl(band)).toInt() shl 24) or 0xFFFFFF; stops[i] = f
        }
        LinearGradient(-0.4f * sweepK, -0.4f * sweepK * 0.55f, 0.4f * sweepK, 0.4f * sweepK * 0.55f, cols, stops, Shader.TileMode.CLAMP)
    }
    private val sparks = floatArrayOf(0.33f, -0.33f, 2.52f, 0.060f, -0.30f, 0.33f, 2.66f, 0.048f, 0.07f, -0.16f, 2.80f, 0.040f)

    override fun onDraw(canvas: Canvas) {
        val bmp = atlas
        if (!live() || bmp == null) { super.onDraw(canvas); return }
        val now = SystemClock.uptimeMillis()
        // battery saver switched on while showing: finish on the static logo
        if (LogoLoop.phase(now - t0) == LogoLoop.HOLD && power?.isPowerSaveMode == true) { super.onDraw(canvas); return }
        val ms = now - t0
        paintFrame(canvas, bmp, ms, paddingLeft.toFloat(), paddingTop.toFloat(), width - paddingLeft - paddingRight, height - paddingTop - paddingBottom)
        schedule(LogoLoop.nextDelay(ms))
    }

    /** One frame of the loop at [ms] into it, fitted into the box (l, t, cw, ch); also used by the screenshot test. */
    internal fun paintFrame(canvas: Canvas, bmp: Bitmap, ms: Long, l: Float, t: Float, cw: Int, ch: Int) {
        val side = min(cw, ch).toFloat()
        if (side <= 0f) return
        canvas.save()
        canvas.translate(l + (cw - side) / 2f, t + (ch - side) / 2f)
        canvas.scale(side / C, side / C)
        icon(canvas, bmp, LogoLoop.animT(ms), LogoLoop.closeK(ms))
        canvas.restore()
    }

    private fun sprite(cv: Canvas, b: Bitmap, i: Int, opacity: Float, mat: Matrix? = null) {
        if (opacity <= 0.004f) return
        val k = i * 6; val s = ToolbarLogoAtlas.SCALE
        src.set(rows[k], rows[k + 1], rows[k] + rows[k + 2], rows[k + 1] + rows[k + 3])
        dst.set(rows[k + 4].toFloat(), rows[k + 5].toFloat(), rows[k + 4] + rows[k + 2] * s, rows[k + 5] + rows[k + 3] * s)
        bmpPaint.alpha = (255 * min(1f, opacity)).toInt()
        if (mat != null) { cv.save(); cv.concat(mat) }
        cv.drawBitmap(b, src, dst, bmpPaint)
        if (mat != null) cv.restore()
    }
    /** out = piv + M (in - piv) for M = [[a, b], [c, d]] */
    private fun about(a: Float, b: Float, c: Float, d: Float, px: Float, py: Float): Matrix {
        vals[0] = a; vals[1] = b; vals[2] = px - (a * px + b * py)
        vals[3] = c; vals[4] = d; vals[5] = py - (c * px + d * py)
        vals[6] = 0f; vals[7] = 0f; vals[8] = 1f
        m.setValues(vals); return m
    }
    /** rot(spin·(1−e)) · rot(ang) · diag(w·s, s) · rot(ang)ᵀ, as in SplashView.petalM */
    private fun petal(ang: Float, u: Float, px: Float, py: Float): Matrix {
        val s = max(0f, SplashView.eBack(u, 1.5f)); val w = 0.35f + 0.65f * SplashView.eOut3(u)
        val ar = Math.toRadians(ang.toDouble()); val ca = cos(ar).toFloat(); val sa = sin(ar).toFloat()
        val sx = w * s; val sy = s
        // A · diag · Aᵀ
        val p = ca * ca * sx + sa * sa * sy; val q = ca * sa * (sx - sy); val r = q; val z = sa * sa * sx + ca * ca * sy
        val sr = Math.toRadians((-38f * (1f - SplashView.eOut3(u))).toDouble()); val cs = cos(sr).toFloat(); val ss = sin(sr).toFloat()
        return about(cs * p - ss * r, cs * q - ss * z, ss * p + cs * r, ss * q + cs * z, px, py)
    }

    private fun icon(cv: Canvas, b: Bitmap, t: Float, k: Float) {
        val c = C / 2f
        sprite(cv, b, ToolbarLogoAtlas.TILE, 1f)
        cv.save(); cv.clipPath(tileClip)
        if (k < 1f) cv.scale(max(k, 1e-3f), max(k, 1e-3f), c, c)
        for (ring in 0..1) {
            val spr = if (ring == 0) ToolbarLogoAtlas.BACK0 else ToolbarLogoAtlas.FRONT0
            val sh = if (ring == 0) ToolbarLogoAtlas.BACK_SH0 else ToolbarLogoAtlas.FRONT_SH0
            val n0 = if (ring == 0) 0.40f else 0.80f; val base = if (ring == 0) 22.5f else 0f
            val st = if (ring == 0) 0.055f else 0.05f; val dur = if (ring == 0) 0.55f else 0.50f
            for (i in 0 until 8) {
                val u = SplashView.prog(t, n0 + i * st, n0 + i * st + dur)
                if (u <= 0f) continue
                val mat = petal(base + i * 45f, u, c, c)
                val o = SplashView.cl(u * 4f) * k
                sprite(cv, b, sh + i, o * SplashView.cl(u * 1.5f), mat)
                sprite(cv, b, spr + i, o, mat)
            }
        }
        val ud = SplashView.prog(t, 1.2f, 1.8f)
        if (ud > 0f) {
            val ds = if (ud < 0.6f) 1.08f * SplashView.eOut3(ud / 0.6f) else 1.08f - 0.08f * SplashView.eIo3((ud - 0.6f) / 0.4f)
            val dsc = max(ds, 1e-3f)
            val dm = about(dsc, 0f, 0f, dsc, c, c)
            sprite(cv, b, ToolbarLogoAtlas.DISC_SH, k * SplashView.cl(ud * 4f), dm)
            sprite(cv, b, ToolbarLogoAtlas.DISC, k * SplashView.cl(ud * 6f), dm)
            val v = SplashView.prog(t, 1.35f, 1.85f)
            if (v > 0f) {
                val sw = SplashView.eIo3(v) * 2f * PI.toFloat()
                if (v < 1f) {
                    cv.save()
                    pie.rewind(); pie.moveTo(c, c); pie.arcTo(pieOval, -90f, Math.toDegrees(sw.toDouble()).toFloat(), false); pie.close()
                    cv.clipPath(pie)
                    sprite(cv, b, ToolbarLogoAtlas.RING, k, about(dsc, 0f, 0f, dsc, c, c))
                    cv.restore()
                    val r2 = 0.215f * C * ds
                    val hx = c + r2 * sin(sw); val hy = c - r2 * cos(sw)
                    val rad = 3f * 0.012f * C; val ga = 0.9f * sin(PI.toFloat() * v) * k
                    fill.shader = glint; fill.alpha = (255 * SplashView.cl(ga)).toInt()
                    cv.save(); cv.translate(hx, hy); cv.scale(rad, rad); cv.drawCircle(0f, 0f, 1f, fill); cv.restore()
                    fill.shader = null; fill.alpha = 255
                } else sprite(cv, b, ToolbarLogoAtlas.RING, k, dm)
            }
        }
        val mp = SplashView.prog(t, 1.7f, 2.02f); val bp = SplashView.prog(t, 1.88f, 2.4f)
        if (mp > 0f || bp > 0f) {
            val py = SplashAtlas.MA_CUT
            val bs = if (bp > 0f) 0.55f + 0.45f * SplashView.eBack(bp, 1.6f) else 0.55f
            sprite(cv, b, ToolbarLogoAtlas.MA_SH, k * min(1f, 0.3f * SplashView.cl(mp * 2f) + 0.7f * SplashView.eOut3(bp)), about(bs, 0f, 0f, bs, c, py))
            if (mp > 0f) {
                val x0 = SplashAtlas.MA_X0; val x1 = SplashAtlas.MA_X1; val soft = 0.03f * C
                val xw = x0 - soft + (x1 - x0 + 2f * soft) * SplashView.eIo3(mp)
                cv.save(); cv.clipRect(0f, 0f, xw, C); sprite(cv, b, ToolbarLogoAtlas.MA_MATRA, k); cv.restore()
            }
            if (bp > 0f) sprite(cv, b, ToolbarLogoAtlas.MA_BODY, k * SplashView.eOut3(SplashView.cl(bp * 1.6f)), about(bs, 0f, 0f, bs, c, py))
        }
        sprite(cv, b, ToolbarLogoAtlas.GLOSS, k * SplashView.eOut3(SplashView.prog(t, 2.0f, 2.45f)))
        val us = SplashView.prog(t, 2.4f, 3.0f)
        if (us > 0f && us < 1f) {
            val pos = -0.35f + 2.2f * SplashView.eIo3(us)
            sweepM.setTranslate(pos * sweepK, pos * sweepK * 0.55f); sweep.setLocalMatrix(sweepM)
            fill.shader = sweep; fill.alpha = (255 * k).toInt()
            cv.drawRect(0f, 0f, C, C, fill); fill.shader = null; fill.alpha = 255
        }
        cv.restore()
        // sparkles (in icon units: ICON = C here, tile scale 1)
        var j = 0
        while (j < sparks.size) {
            val u = SplashView.prog(t, sparks[j + 2], sparks[j + 2] + 0.5f)
            if (u > 0f && u < 1f) {
                val env = sin(PI.toFloat() * u).pow(1.2f)
                val r = sparks[j + 3] * C * (0.4f + 0.6f * env)
                cv.save()
                cv.translate(c + sparks[j] * C, c + sparks[j + 1] * C); cv.rotate(20f * u); cv.scale(r, r)
                fill.alpha = (255 * SplashView.cl(env * k)).toInt()
                fill.shader = starFill; cv.drawPath(star, fill)
                fill.shader = starCore; cv.drawCircle(0f, 0f, 0.34f, fill)
                fill.shader = null; fill.alpha = 255
                cv.restore()
            }
            j += 4
        }
    }
}
