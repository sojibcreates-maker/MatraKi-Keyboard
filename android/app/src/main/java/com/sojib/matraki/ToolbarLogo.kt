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

    // ---- drawing: the splash's icon layers ([LogoPainter]) minus the texts and the tile's pop
    private val C = SplashAtlas.CANVAS
    private val painter = LogoPainter(ToolbarLogoAtlas.ROWS)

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
        painter.bmp = bmp
        val t = LogoLoop.animT(ms); val k = LogoLoop.closeK(ms)
        painter.icon(canvas, t, 1f, k, 1f, false)
        painter.sparkles(canvas, t, k)
        canvas.restore()
    }
}
