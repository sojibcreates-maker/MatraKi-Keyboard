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

        /**
         * v4.5 probe for the emulator smoke test (no effect unless set from adb): `setprop debug.matraki.splash N`, bits
         * 32 = draw straight on the window's GPU canvas (the 4.4 way; else each frame is painted on a ≤900 px software bitmap
         * at 30 fps — the API 34/35 emulator died on the big atlas texture), 1 = with 32: keep the atlas a normal bitmap
         * (no HARDWARE copy), 2 = rect clips only, 8 = no glint / light sweep / sparkles, 16 = no splash at all.
         */
        fun debugMode(): Int = runCatching {
            val m = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java, String::class.java)
            (m.invoke(null, "debug.matraki.splash", "") as String).trim().toIntOrNull() ?: 0
        }.getOrDefault(0)
        @Volatile var mode = -1
        fun mode(): Int { if (mode < 0) mode = debugMode(); return mode }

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
            if (mode() and 16 != 0) return false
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

    // v4.5: drawing moved to [LogoPainter] (shared with the toolbar loop): no allocation per frame. The atlas keeps the soft
    // shadows at 1/4 (7 MB decoded instead of 14 MB) and never goes to the GPU: each frame (30 fps) is painted on one reused
    // software bitmap of at most 900 px, which is all the window draws. (The Android 14/15 emulators died a few seconds into
    // the 4.4 splash, which drew the 14 MB atlas on the GPU canvas; probe run 52909302553.)
    private val dbg = mode()
    private val soft = dbg and 32 == 0
    private val painter = LogoPainter(SplashAtlas.ROWS).apply { bmp = atlas; noClip = dbg and 2 != 0; noFx = dbg and 8 != 0 }
    private var off: Bitmap? = null
    private var offCanvas: Canvas? = null
    private var bmp: Bitmap = atlas
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lift = RadialGradient(ICX, ICY, 1300f, intArrayOf(0x6EFFFFFF, 0x29FFFFFF, 0x02FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.4f, 0.8f, 1f), Shader.TileMode.CLAMP)
    private var start = -1L
    private var fadeFrom = -1f
    private var finished = false

    init {
        isFocusable = true; isFocusableInTouchMode = true; isClickable = true
        contentDescription = "মাত্রা-কী"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun now(): Float = if (start < 0) 0f else (SystemClock.uptimeMillis() - start) / 1000f

    private fun skip() { if (fadeFrom < 0) fadeFrom = now() }
    override fun onTouchEvent(event: MotionEvent): Boolean { if (event.actionMasked == MotionEvent.ACTION_DOWN) skip(); return true }
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean { skip(); return true }

    private fun release() { off?.recycle(); off = null; offCanvas = null; painter.bmp = null; if (!bmp.isRecycled) bmp.recycle(); if (bmp !== atlas && !atlas.isRecycled) atlas.recycle() }
    private fun finish() {
        if (finished) return
        finished = true
        post {
            (parent as? ViewGroup)?.removeView(this)
            release()
            onDone()
        }
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); if (!finished) { finished = true; release() } }

    override fun onDraw(canvas: Canvas) {
        if (finished) return
        if (start < 0) {
            start = SystemClock.uptimeMillis()
            if (!soft && dbg and 1 == 0 && android.os.Build.VERSION.SDK_INT >= 26 && canvas.isHardwareAccelerated && atlas.config != Bitmap.Config.HARDWARE) {
                runCatching { atlas.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()?.let { hw -> bmp = hw; painter.bmp = hw; atlas.recycle() }
            }
        }
        val e = now()
        val playEnd = if (reduced) 0.8f else PLAY_END
        if (fadeFrom < 0 && e >= playEnd) fadeFrom = playEnd
        var a = 1f
        if (fadeFrom >= 0) a = 1f - eIo3(cl((e - fadeFrom) / FADE))
        if (fadeFrom >= 0 && e - fadeFrom >= FADE) { finish(); return }
        val t = if (reduced) 4.5f else min(e, 4.5f)
        // background over the whole view, the 1080 scene square fitted and centred
        fill.shader = null; fill.color = BG; fill.alpha = (255 * a).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        val side = min(width, height).toFloat()
        canvas.save()
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        if (soft && side > 0f) {
            val px = min(side, 900f).toInt()
            if (off == null) off = runCatching { Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888) }.getOrNull()?.also { offCanvas = Canvas(it) }
            val ob = off; val oc = offCanvas
            if (ob != null && oc != null) {
                ob.eraseColor(0)
                oc.save(); oc.scale(ob.width / 1080f, ob.height / 1080f); scene(oc, t, a); oc.restore()
                fill.alpha = 255; fill.isFilterBitmap = true
                canvas.scale(side / ob.width, side / ob.height); canvas.drawBitmap(ob, 0f, 0f, fill)
            }
        } else {
            canvas.scale(side / 1080f, side / 1080f)
            scene(canvas, t, a)
        }
        canvas.restore()
        if (soft) postInvalidateDelayed(33) else postInvalidateOnAnimation()
    }

    private fun scene(cv: Canvas, t: Float, alphaG: Float) {
        // very subtle centre lift on the off-white background
        fill.shader = lift; fill.alpha = (255 * alphaG).toInt()
        cv.drawRect(0f, 0f, 1080f, 1080f, fill); fill.shader = null; fill.alpha = 255
        val s = 0.85f + 0.15f * eBack(prog(t, 0f, 0.6f), 2.2f)
        val op = eOut3(prog(t, 0f, 0.3f))
        val C = SplashAtlas.CANVAS
        cv.save()
        cv.translate(ICX, ICY); cv.scale(s, s); cv.translate(-ICON / 2f, -ICON / 2f); cv.scale(ICON / C, ICON / C)
        painter.icon(cv, t, op, 1f, alphaG, true)
        painter.sparkles(cv, t, alphaG)
        cv.restore()
        val u1 = eOut3(prog(t, 3.0f, 3.6f)); val u2 = eOut3(prog(t, 3.12f, 3.6f))
        painter.text(cv, TEXT_BN, ICX, 818f + 34f * (1f - u1), ICON / C, u1 * alphaG)
        painter.text(cv, TEXT_EN, ICX, 918f + 26f * (1f - u2), ICON / C, u2 * alphaG)
    }
}
