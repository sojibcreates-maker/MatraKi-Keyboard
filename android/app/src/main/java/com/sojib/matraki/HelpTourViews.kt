package com.sojib.matraki

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import kotlin.math.abs

/**
 * v3.19: a page part drawn by [HelpTour] through [DpPen] (the preview renderer draws the same). [draw] gets the dp pen,
 * the width in dp, the time in seconds and whether things move, fills [hits] and returns its height in dp. A tap
 * on a hit box calls [onHit] with its action. While [animated] says so (and the phone's animations are on) a ticker
 * redraws it.
 */
@SuppressLint("ViewConstructor")
class TourView(ctx: Context, tiro: Typeface?, private val animated: () -> Boolean,
               private val draw: (LuxPen, Float, Float, Boolean, MutableList<TourHit>) -> Float,
               private val onHit: (String) -> Unit) : View(ctx) {
    private val pen = AndroidLuxPen(ctx, tiro)
    private val u = resources.displayMetrics.density
    private val dp = DpPen(pen, u)
    private val hits = ArrayList<TourHit>()
    private val scratch = ArrayList<TourHit>()
    val motion = luxMotion(ctx)
    private val t0 = SystemClock.uptimeMillis()
    private var ticker: ValueAnimator? = null
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var downX = 0f; private var downY = 0f; private var downAt: TourHit? = null

    init { isClickable = true; isFocusable = true; setWillNotDraw(false) }

    fun time() = (SystemClock.uptimeMillis() - t0) / 1000f

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec)
        pen.c = null
        val h = draw(dp, w / u, if (motion) time() else 0f, motion, scratch)
        setMeasuredDimension(w, (h * u).toInt() + 1)
    }

    /** The content changed: measure again and redraw. */
    fun refresh() { requestLayout(); invalidate() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (motion) ticker = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { if (animated() && isShown) invalidate() }
            start()
        }
    }
    override fun onDetachedFromWindow() { ticker?.cancel(); ticker = null; super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        pen.c = canvas
        val h = draw(dp, width / u, if (motion) time() else 0f, motion, hits)
        pen.c = null
        if (abs(h * u - height) > u * 2) post { requestLayout() }
    }

    private fun hitAt(x: Float, y: Float): TourHit? { val vx = x / u; val vy = y / u; return hits.lastOrNull { it.has(vx, vy) } }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; downAt = hitAt(e.x, e.y); return downAt != null || super.onTouchEvent(e) }
            MotionEvent.ACTION_MOVE -> if (abs(e.x - downX) > slop || abs(e.y - downY) > slop) downAt = null
            MotionEvent.ACTION_UP -> {
                val h = downAt; downAt = null
                if (h != null && hitAt(e.x, e.y) === h) { performClick(); playSoundEffect(android.view.SoundEffectConstants.CLICK); onHit(h.action) }
            }
            MotionEvent.ACTION_CANCEL -> downAt = null
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}

/**
 * v3.19 spotlight step-through of the six toolbar tools, full screen over the settings page. The light glides from
 * one icon to the next (ValueAnimator, off when the phone's animations are off).
 */
@SuppressLint("ViewConstructor")
class SpotView(ctx: Context, tiro: Typeface?, private val pal: TourPal, private val en: Boolean, start: Int, private val onClose: () -> Unit) : View(ctx) {
    private val pen = AndroidLuxPen(ctx, tiro)
    private val u = resources.displayMetrics.density
    private val dp = DpPen(pen, u)
    private val hits = ArrayList<TourHit>()
    private val motion = luxMotion(ctx)
    private var step = start; private var from = start; private var k = 1f
    private var anim: ValueAnimator? = null
    private var ticker: ValueAnimator? = null
    private val t0 = SystemClock.uptimeMillis()
    private var downAt: TourHit? = null

    init { isClickable = true; isFocusable = true; describe() }

    private fun describe() {
        val t = HelpTour.tools[step]
        contentDescription = "${step + 1} / ${HelpTour.tools.size}. ${t.title.of(en)}. ${t.body.of(en)}"
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (motion) {
            ticker = ValueAnimator.ofFloat(0f, 1f).apply { duration = 1000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator(); addUpdateListener { invalidate() }; start() }
            go(step, true)
        }
    }
    override fun onDetachedFromWindow() { ticker?.cancel(); anim?.cancel(); super.onDetachedFromWindow() }

    fun go(to: Int, first: Boolean = false) {
        val n = to.coerceIn(0, HelpTour.tools.size - 1)
        from = if (first) n else step; step = n; describe()
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED)
        anim?.cancel()
        if (!motion) { k = 1f; invalidate(); return }
        k = 0f
        anim = ValueAnimator.ofFloat(0f, 1f).apply { duration = 420; addUpdateListener { k = it.animatedValue as Float; invalidate() }; start() }
    }

    override fun onDraw(canvas: Canvas) {
        pen.c = canvas
        HelpTour.drawSpot(dp, pal, width / u, height / u, step, from, k, en, (SystemClock.uptimeMillis() - t0) / 1000f, motion, 4f, hits)
        pen.c = null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x / u; val y = e.y / u
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> downAt = hits.lastOrNull { it.has(x, y) }
            MotionEvent.ACTION_UP -> {
                val h = hits.lastOrNull { it.has(x, y) }
                if (h != null && h === downAt) {
                    performClick()
                    when {
                        h.action == "close" -> onClose()
                        h.action == "next" -> if (step == HelpTour.tools.size - 1) onClose() else go(step + 1)
                        h.action == "prev" -> go(step - 1)
                        h.action.startsWith("spot:") -> go(h.action.substringAfter(':').toIntOrNull() ?: step)
                    }
                }
                downAt = null
            }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}
