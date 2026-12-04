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
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.graphics.Rect
import android.os.Bundle
import kotlin.math.abs

/**
 * v3.20: the tappable parts of a drawn tour page as virtual accessibility nodes (TalkBack, Switch Access, voice
 * access), each with a click action that runs the same action as a finger tap. No AndroidX: a plain
 * [AccessibilityNodeProvider] over the [TourHit] boxes of the latest frame.
 */
internal class TourA11y(private val host: View, private val u: Float, private val hits: () -> List<TourHit>,
                        private val label: (String) -> String, private val onRun: (String) -> Unit) : AccessibilityNodeProvider() {
    private var focused = -1
    private var hovered = -1
    private fun targets() = TourTap.targets(hits())
    override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
        val t = targets()
        if (id == View.NO_ID) {
            val info = AccessibilityNodeInfo.obtain(host)
            host.onInitializeAccessibilityNodeInfo(info)
            for (i in t.indices) info.addChild(host, i)
            return info
        }
        val h = t.getOrNull(id) ?: return null
        val info = AccessibilityNodeInfo.obtain(host, id)
        info.packageName = host.context.packageName
        info.className = android.widget.Button::class.java.name
        info.setParent(host)
        info.contentDescription = label(h.action)
        val r = Rect((h.l * u).toInt(), (h.t * u).toInt(), (h.r * u).toInt(), (h.b * u).toInt())
        @Suppress("DEPRECATION") info.setBoundsInParent(r)
        val loc = IntArray(2); host.getLocationOnScreen(loc); r.offset(loc[0], loc[1]); info.setBoundsInScreen(r)
        info.isClickable = true; info.isFocusable = true; info.isEnabled = true; info.isVisibleToUser = true
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
        if (focused == id) { info.isAccessibilityFocused = true; info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS) }
        else info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
        return info
    }
    override fun performAction(id: Int, action: Int, args: Bundle?): Boolean {
        if (id == View.NO_ID) return host.performAccessibilityAction(action, args)
        val h = targets().getOrNull(id) ?: return false
        return when (action) {
            AccessibilityNodeInfo.ACTION_CLICK -> { send(id, AccessibilityEvent.TYPE_VIEW_CLICKED); onRun(h.action); true }
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> { if (focused != id) { val old = focused; focused = id; if (old >= 0) send(old, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED); send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) }; true }
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> { if (focused == id) { focused = -1; send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED) }; true }
            else -> false
        }
    }
    /** The action of the item TalkBack has focused (performClick() without a finger runs it). */
    fun focusedAction(): String? = targets().getOrNull(focused)?.action
    /** Explore-by-touch: announce the item under the finger. */
    fun hover(e: android.view.MotionEvent): Boolean {
        val am = host.context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager
        if (am == null || !am.isEnabled || !am.isTouchExplorationEnabled) return false
        val t = targets()
        val i = when (e.actionMasked) {
            android.view.MotionEvent.ACTION_HOVER_EXIT -> -1
            else -> { val x = e.x / u; val y = e.y / u; var k = -1; for (j in t.indices.reversed()) if (t[j].has(x, y)) { k = j; break }; k }
        }
        if (i != hovered) { if (hovered >= 0) send(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT); hovered = i; if (i >= 0) send(i, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) }
        return i >= 0
    }
    private fun send(id: Int, type: Int) {
        val parent = host.parent ?: return
        val h = targets().getOrNull(id) ?: return
        val ev = AccessibilityEvent.obtain(type)
        ev.packageName = host.context.packageName
        ev.className = android.widget.Button::class.java.name
        ev.contentDescription = label(h.action)
        ev.setSource(host, id)
        parent.requestSendAccessibilityEvent(host, ev)
    }
}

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
    /** The app language, for the spoken names of the tappable parts. */
    var en = false
    private val pen = AndroidLuxPen(ctx, tiro)
    private val u = resources.displayMetrics.density
    private val dp = DpPen(pen, u)
    private val hits = ArrayList<TourHit>()
    private val scratch = ArrayList<TourHit>()
    val motion = luxMotion(ctx)
    private val t0 = SystemClock.uptimeMillis()
    private var ticker: ValueAnimator? = null
    private val tap = TourTap(ViewConfiguration.get(ctx).scaledTouchSlop / u)
    private val a11y = TourA11y(this, u, { hits }, { HelpTour.hitLabel(it, en) }) { tapAction(it) }

    init { isClickable = true; isFocusable = true; setWillNotDraw(false) }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = a11y
    override fun dispatchHoverEvent(e: MotionEvent): Boolean = a11y.hover(e) || super.dispatchHoverEvent(e)

    /** Runs a tour action exactly as a finger tap on it would (also used by accessibility clicks). */
    fun tapAction(action: String) { playSoundEffect(android.view.SoundEffectConstants.CLICK); onHit(action) }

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

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x / u; val y = e.y / u
        when (e.actionMasked) {
            // claim the gesture even off a hit box, so the scroll view still gets its scroll and we get the release
            MotionEvent.ACTION_DOWN -> { tap.down(hits, x, y); if (tap.downAction != null) isPressed = true; return true }
            MotionEvent.ACTION_MOVE -> { tap.move(x, y); if (tap.downAction == null) isPressed = false }
            MotionEvent.ACTION_UP -> { isPressed = false; val a = tap.up(hits, x, y); if (a != null) { performClick(); tapAction(a) } }
            MotionEvent.ACTION_CANCEL -> { isPressed = false; tap.cancel() }
        }
        return true
    }
    /** A click with no finger position (accessibility, keyboard): runs the item TalkBack has focused. */
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        if (action == AccessibilityNodeInfo.ACTION_CLICK) { a11y.focusedAction()?.let { tapAction(it); return true } }
        return super.performAccessibilityAction(action, args)
    }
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
    private val tap = TourTap(ViewConfiguration.get(ctx).scaledTouchSlop / u)
    private val a11y = TourA11y(this, u, { hits }, { HelpTour.hitLabel(it, en) }) { act(it) }

    init { isClickable = true; isFocusable = true; describe() }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = a11y
    override fun dispatchHoverEvent(e: MotionEvent): Boolean = a11y.hover(e) || super.dispatchHoverEvent(e)

    /** One spotlight action («পরের», «আগের», «ট্যুর বন্ধ», a numbered icon), from a tap or an accessibility click. */
    fun act(a: String) {
        playSoundEffect(android.view.SoundEffectConstants.CLICK)
        when {
            a == "close" -> onClose()
            a == "next" -> if (step == HelpTour.tools.size - 1) onClose() else go(step + 1)
            a == "prev" -> go(step - 1)
            a.startsWith("spot:") -> go(a.substringAfter(':').toIntOrNull() ?: step)
        }
    }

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
            MotionEvent.ACTION_DOWN -> tap.down(hits, x, y)
            MotionEvent.ACTION_MOVE -> tap.move(x, y)
            MotionEvent.ACTION_UP -> { val a = tap.up(hits, x, y); if (a != null) { performClick(); act(a) } }
            MotionEvent.ACTION_CANCEL -> tap.cancel()
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    /** Without a focused item, an accessibility click moves to the next tool (the same as «পরের»). */
    override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
        if (action == AccessibilityNodeInfo.ACTION_CLICK) { act(a11y.focusedAction() ?: "next"); return true }
        return super.performAccessibilityAction(action, args)
    }
}
