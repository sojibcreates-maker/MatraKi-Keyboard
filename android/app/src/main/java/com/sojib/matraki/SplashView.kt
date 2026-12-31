package com.sojib.matraki

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * v4.4: the launch splash — the shapla logo animation once per cold start from the launcher: the petals bloom, the
 * red disc pops, the gold ring draws, the «ম» headstroke swipes in and its body grows, a gloss sweep with sparkles,
 * then «মাত্রা-কী» and "MatraKi Keyboard". Same layers, easing and timings as the desktop app (MatraKiSplash.cpp)
 * and work/logo-anim/anim.py, painted live from one sprite atlas (assets/splash/matraki_splash.png, table in
 * [SplashAtlas]). An overlay on the activity's decor view: the settings shell (and the keyboard service, which is a
 * separate component) start underneath; a tap or any key skips; it fades out and removes itself. With the phone's
 * animations off (developer options / accessibility «Remove animations») it shows the finished logo for 0.8 s.
 */
internal class SplashView private constructor(ctx: Context, private val atlas: Bitmap, private val reduced: Boolean,
                                              private val onDone: () -> Unit) : View(ctx) {
    companion object {
        /** once per process: a recreated activity (rotation, dark mode) or a return from the background never replays it */
        @Volatile var shownInProcess = false
        const val PLAY_END = 3.9f
        const val FADE = 0.32f
        const val BG = 0xFFF6F7F4.toInt()

        fun reducedMotion(ctx: Context): Boolean = runCatching {
            val cr = ctx.contentResolver
            Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f ||
                Settings.Global.getFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f
        }.getOrDefault(false)

        /** a cold start from the launcher icon (not a deep link from the keyboard, a notification or a recreate) */
        fun shouldShow(intent: Intent?, saved: Bundle?): Boolean =
            !shownInProcess && saved == null && intent?.action == Intent.ACTION_MAIN &&
                intent.hasCategory(Intent.CATEGORY_LAUNCHER) && !intent.hasExtra(SettingsActivity.EXTRA_TAB) &&
                !intent.hasExtra(SettingsActivity.EXTRA_SUB) && !intent.hasExtra(Updater.EXTRA_OPEN)

        /** Puts the splash over [a]; [onDone] runs once it is gone. Returns false (and runs nothing) if it can't. */
        fun show(a: Activity, onDone: () -> Unit): Boolean {
            shownInProcess = true
            val bmp = runCatching {
                a.assets.open("splash/matraki_splash.png").use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 })
                }
            }.getOrNull() ?: return false
            val decor = a.window?.decorView as? ViewGroup ?: return false
            val w = a.window
            val oldStatus = w.statusBarColor; val oldNav = w.navigationBarColor
            @Suppress("DEPRECATION") val oldVis = decor.systemUiVisibility
            w.statusBarColor = BG; w.navigationBarColor = BG
            @Suppress("DEPRECATION")
            if (android.os.Build.VERSION.SDK_INT >= 26) decor.systemUiVisibility = oldVis or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            else if (android.os.Build.VERSION.SDK_INT >= 23) decor.systemUiVisibility = oldVis or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            var restored = false
            val v = SplashView(a, bmp, reducedMotion(a)) {
                if (!restored) {
                    restored = true
                    // the shell / intro may have set their own bar colours meanwhile; only undo ours
                    if (w.statusBarColor == BG) w.statusBarColor = oldStatus
                    if (w.navigationBarColor == BG) w.navigationBarColor = oldNav
                    @Suppress("DEPRECATION") decor.systemUiVisibility = oldVis
                }
                onDone()
            }
            decor.addView(v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            v.requestFocus()
            return true
        }

        // ---------- easing (anim.py) ----------
        fun cl(x: Float) = min(1f, max(0f, x))
        fun prog(t: Float, a: Float, b: Float) = cl((t - a) / (b - a))
        fun eOut3(u: Float) = 1f - (1f - u).pow(3)
        fun eIo3(u: Float) = if (u < 0.5f) 4f * u * u * u else 1f - (-2f * u + 2f).pow(3) / 2f
        fun eBack(u: Float, c: Float = 1.70158f): Float { val c3 = c + 1f; return 1f + c3 * (u - 1f).pow(3) + c * (u - 1f).pow(2) }

        // sprite indices of the atlas table (same order as make_assets.py / MatraKiSplash.cpp)
        const val TILE = 0; const val TILE_SH = 1; const val BACK0 = 2; const val BACK_SH0 = 10; const val FRONT0 = 18
        const val FRONT_SH0 = 26; const val DISC = 34; const val DISC_SH = 35; const val RING = 36; const val MA_MATRA = 37
        const val MA_BODY = 38; const val MA_SH = 39; const val GLOSS = 40; const val TEXT_BN = 41; const val TEXT_EN = 42
        const val ICON = 600f; const val ICX = 540f; const val ICY = 425f
    }

    /** 2x2 matrix, column-vector convention (out = M * in), like numpy in anim.py */
    private class M2(val a: Float, val b: Float, val c: Float, val d: Float) {
        operator fun times(o: M2) = M2(a * o.a + b * o.c, a * o.b + b * o.d, c * o.a + d * o.c, c * o.b + d * o.d)
        fun t() = M2(a, c, b, d)
    }
    private fun rot(deg: Float): M2 { val r = Math.toRadians(deg.toDouble()); return M2(cos(r).toFloat(), -sin(r).toFloat(), sin(r).toFloat(), cos(r).toFloat()) }
    private fun diag(x: Float, y: Float) = M2(x, 0f, 0f, y)
    private val vals = FloatArray(9)
    /** affine about a pivot: out = piv + M (in - piv) */
    private fun about(m: M2, px: Float, py: Float): Matrix {
        vals[0] = m.a; vals[1] = m.b; vals[2] = px - (m.a * px + m.b * py)
        vals[3] = m.c; vals[4] = m.d; vals[5] = py - (m.c * px + m.d * py)
        vals[6] = 0f; vals[7] = 0f; vals[8] = 1f
        return Matrix().apply { setValues(vals) }
    }
    private fun petalM(ang: Float, u: Float, w0: Float = 0.35f, spin: Float = -38f): M2 {
        val s = max(0f, eBack(u, 1.5f)); val w = w0 + (1f - w0) * eOut3(u); val A = rot(ang)
        return rot(spin * (1f - eOut3(u))) * A * diag(w * s, s) * A.t()
    }

    private val C = SplashAtlas.CANVAS
    private val rows = SplashAtlas.ROWS
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val src = Rect(); private val dst = RectF()
    private val tileClip = Path().apply { addRoundRect(RectF(0f, 0f, C, C), C * 0.225f, C * 0.225f, Path.Direction.CW) }
    private var start = -1L
    private var fadeFrom = -1f
    private var finished = false
    private var alphaG = 1f

    init {
        isFocusable = true; isFocusableInTouchMode = true; isClickable = true
        contentDescription = "মাত্রা-কী"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun now(): Float = if (start < 0) 0f else (SystemClock.uptimeMillis() - start) / 1000f

    private fun skip() { if (fadeFrom < 0) fadeFrom = now() }
    override fun onTouchEvent(event: MotionEvent): Boolean { if (event.actionMasked == MotionEvent.ACTION_DOWN) skip(); return true }
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean { skip(); return true }

    private fun finish() {
        if (finished) return
        finished = true
        post {
            (parent as? ViewGroup)?.removeView(this)
            atlas.recycle()
            onDone()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (finished) return
        if (start < 0) start = SystemClock.uptimeMillis()
        val e = now()
        val playEnd = if (reduced) 0.8f else PLAY_END
        if (fadeFrom < 0 && e >= playEnd) fadeFrom = playEnd
        var a = 1f
        if (fadeFrom >= 0) a = 1f - eIo3(cl((e - fadeFrom) / FADE))
        if (fadeFrom >= 0 && e - fadeFrom >= FADE) { finish(); return }
        alphaG = a
        val t = if (reduced) 4.5f else min(e, 4.5f)
        // background over the whole view, the 1080 scene square fitted and centred
        fill.shader = null; fill.color = BG; fill.alpha = (255 * a).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        val side = min(width, height).toFloat()
        canvas.save()
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.scale(side / 1080f, side / 1080f)
        scene(canvas, t)
        canvas.restore()
        postInvalidateOnAnimation()
    }

    private fun sprite(cv: Canvas, i: Int, opacity: Float, m: Matrix? = null) {
        val o = opacity * alphaG
        if (o <= 0.002f) return
        val k = i * 6
        src.set(rows[k], rows[k + 1], rows[k] + rows[k + 2], rows[k + 1] + rows[k + 3])
        dst.set(rows[k + 4].toFloat(), rows[k + 5].toFloat(), (rows[k + 4] + rows[k + 2]).toFloat(), (rows[k + 5] + rows[k + 3]).toFloat())
        bmpPaint.alpha = (255 * min(1f, o)).toInt()
        if (m != null) { cv.save(); cv.concat(m) }
        cv.drawBitmap(atlas, src, dst, bmpPaint)
        if (m != null) cv.restore()
    }
    private fun text(cv: Canvas, i: Int, cx: Float, cy: Float, opacity: Float) {
        val o = opacity * alphaG
        if (o <= 0.002f) return
        val k = i * 6; val f = ICON / C
        src.set(rows[k], rows[k + 1], rows[k] + rows[k + 2], rows[k + 1] + rows[k + 3])
        dst.set(cx + rows[k + 4] * f, cy + rows[k + 5] * f, cx + (rows[k + 4] + rows[k + 2]) * f, cy + (rows[k + 5] + rows[k + 3]) * f)
        bmpPaint.alpha = (255 * min(1f, o)).toInt()
        cv.drawBitmap(atlas, src, dst, bmpPaint)
    }
    private fun argb(a: Float, r: Int, g: Int, b: Int) = Color.argb((255 * cl(a)).toInt(), r, g, b)

    private fun scene(cv: Canvas, t: Float) {
        // very subtle centre lift on the off-white background
        fill.shader = RadialGradient(ICX, ICY, 1300f, intArrayOf(argb(0.43f * alphaG, 255, 255, 255), argb(0.16f * alphaG, 255, 255, 255),
            argb(0.008f * alphaG, 255, 255, 255), 0x00FFFFFF), floatArrayOf(0f, 0.4f, 0.8f, 1f), Shader.TileMode.CLAMP)
        fill.alpha = 255
        cv.drawRect(0f, 0f, 1080f, 1080f, fill); fill.shader = null
        val s = 0.85f + 0.15f * eBack(prog(t, 0f, 0.6f), 2.2f)
        val op = eOut3(prog(t, 0f, 0.3f))
        cv.save()
        cv.translate(ICX, ICY); cv.scale(s, s); cv.translate(-ICON / 2f, -ICON / 2f); cv.scale(ICON / C, ICON / C)
        icon(cv, t, op)
        cv.restore()
        sparkles(cv, t, s)
        val u1 = eOut3(prog(t, 3.0f, 3.6f)); val u2 = eOut3(prog(t, 3.12f, 3.6f))
        text(cv, TEXT_BN, ICX, 818f + 34f * (1f - u1), u1)
        text(cv, TEXT_EN, ICX, 918f + 26f * (1f - u2), u2)
    }

    private fun icon(cv: Canvas, t: Float, op: Float) {
        val c = C / 2f
        sprite(cv, TILE_SH, op); sprite(cv, TILE, op)
        cv.save(); cv.clipPath(tileClip)
        // petals: back ring then front ring, staggered spiral
        for (ring in 0..1) {
            val spr = if (ring == 0) BACK0 else FRONT0; val sh = if (ring == 0) BACK_SH0 else FRONT_SH0
            val n0 = if (ring == 0) 0.40f else 0.80f; val base = if (ring == 0) 22.5f else 0f
            val st = if (ring == 0) 0.055f else 0.05f; val dur = if (ring == 0) 0.55f else 0.50f
            for (i in 0 until 8) {
                val u = prog(t, n0 + i * st, n0 + i * st + dur)
                if (u <= 0f) continue
                val m = about(petalM(base + i * 45f, u), c, c)
                val o = cl(u * 4f)
                sprite(cv, sh + i, op * o * cl(u * 1.5f), m)
                sprite(cv, spr + i, op * o, m)
            }
        }
        // red disc pop 0 -> 1.08 -> 1, gold ring sweep with a travelling glint
        val ud = prog(t, 1.2f, 1.8f)
        if (ud > 0f) {
            val ds = if (ud < 0.6f) 1.08f * eOut3(ud / 0.6f) else 1.08f - 0.08f * eIo3((ud - 0.6f) / 0.4f)
            val dsc = max(ds, 1e-3f)
            val m = about(diag(dsc, dsc), c, c)
            sprite(cv, DISC_SH, op * cl(ud * 4f), m)
            sprite(cv, DISC, op * cl(ud * 6f), m)
            val v = prog(t, 1.35f, 1.85f)
            if (v > 0f) {
                val sw = eIo3(v) * 2f * PI.toFloat()
                if (v < 1f) {
                    cv.save()
                    val pie = Path().apply { moveTo(c, c); arcTo(RectF(c - C, c - C, c + C, c + C), -90f, Math.toDegrees(sw.toDouble()).toFloat(), false); close() }
                    cv.clipPath(pie)
                    sprite(cv, RING, op, m)
                    cv.restore()
                    val r2 = 0.215f * C * ds
                    val hx = c + r2 * sin(sw); val hy = c - r2 * cos(sw)
                    val sig = 0.012f * C; val ga = 0.9f * sin(PI.toFloat() * v) * op * alphaG
                    fill.shader = RadialGradient(hx, hy, 3f * sig, intArrayOf(argb(ga, 255, 242, 204), argb(ga * 0.37f, 255, 242, 204),
                        argb(ga * 0.02f, 255, 242, 204), 0x00FFF2CC), floatArrayOf(0f, 0.33f, 0.66f, 1f), Shader.TileMode.CLAMP)
                    cv.drawCircle(hx, hy, 3f * sig, fill); fill.shader = null
                } else sprite(cv, RING, op, m)
            }
        }
        // «ম»: the headstroke wipes in left to right, then the body grows from under it
        val mp = prog(t, 1.7f, 2.02f); val bp = prog(t, 1.88f, 2.4f)
        if (mp > 0f || bp > 0f) {
            val py = SplashAtlas.MA_CUT
            val bs = if (bp > 0f) 0.55f + 0.45f * eBack(bp, 1.6f) else 0.55f
            val mb = about(diag(bs, bs), c, py)
            sprite(cv, MA_SH, op * min(1f, 0.3f * cl(mp * 2f) + 0.7f * eOut3(bp)), mb)
            if (mp > 0f) {
                val x0 = SplashAtlas.MA_X0; val x1 = SplashAtlas.MA_X1; val soft = 0.03f * C
                val xw = x0 - soft + (x1 - x0 + 2f * soft) * eIo3(mp)
                cv.save(); cv.clipRect(0f, 0f, xw, C); sprite(cv, MA_MATRA, op); cv.restore()
            }
            if (bp > 0f) sprite(cv, MA_BODY, op * eOut3(cl(bp * 1.6f)), mb)
        }
        sprite(cv, GLOSS, op * eOut3(prog(t, 2.0f, 2.45f)))
        // glossy light sweep across the tile: q = (x + 0.55 y) / size
        val us = prog(t, 2.4f, 3.0f)
        if (us > 0f && us < 1f) {
            val pos = -0.35f + 2.2f * eIo3(us)
            val k = C / (1f + 0.55f * 0.55f)
            val qa = pos - 0.4f; val qb = pos + 0.4f
            val n = 33; val cols = IntArray(n); val stops = FloatArray(n)
            for (i in 0 until n) {
                val f = i / (n - 1f); val q = qa + (qb - qa) * f
                val band = 0.42f * exp(-((q - pos) / 0.10f).pow(2)) + 0.35f * exp(-((q - pos - 0.05f) / 0.022f).pow(2))
                cols[i] = argb(band * op * alphaG, 255, 255, 255); stops[i] = f
            }
            fill.shader = LinearGradient(qa * k, qa * k * 0.55f, qb * k, qb * k * 0.55f, cols, stops, Shader.TileMode.CLAMP)
            cv.drawRect(0f, 0f, C, C, fill); fill.shader = null
        }
        cv.restore()
    }

    private val sparks = arrayOf(floatArrayOf(0.33f, -0.33f, 2.52f, 0.060f), floatArrayOf(-0.30f, 0.33f, 2.66f, 0.048f), floatArrayOf(0.07f, -0.16f, 2.80f, 0.040f))
    private fun sparkles(cv: Canvas, t: Float, s: Float) {
        for (k in sparks) {
            val u = prog(t, k[2], k[2] + 0.5f)
            if (u <= 0f || u >= 1f) continue
            val env = sin(PI.toFloat() * u).pow(1.2f)
            val r = k[3] * ICON * s * (0.4f + 0.6f * env)
            val a = env * alphaG
            cv.save()
            cv.translate(ICX + k[0] * ICON * s, ICY + k[1] * ICON * s)
            cv.rotate(20f * u)
            val L = r * 0.95f; val w = r * 0.09f
            val star = Path().apply {
                moveTo(L, 0f); quadTo(w, w, 0f, L); quadTo(-w, w, -L, 0f); quadTo(-w, -w, 0f, -L); quadTo(w, -w, L, 0f); close()
            }
            fill.shader = RadialGradient(0f, 0f, L, intArrayOf(argb(a, 255, 255, 247), argb(a * 0.78f, 255, 255, 247), 0x00FFFFF7),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            cv.drawPath(star, fill)
            fill.shader = RadialGradient(0f, 0f, r * 0.34f, intArrayOf(argb(a, 255, 255, 247), argb(a * 0.59f, 255, 255, 247), 0x00FFFFF7),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            cv.drawCircle(0f, 0f, r * 0.34f, fill); fill.shader = null
            cv.restore()
        }
    }
}
