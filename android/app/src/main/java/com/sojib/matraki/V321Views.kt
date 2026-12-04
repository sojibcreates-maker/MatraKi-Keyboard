package com.sojib.matraki

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View

/**
 * v3.21 a panel drawn through [LuxPen] (dp) with tap targets ([TourHit]), press feedback, hold-to-repeat for the
 * actions in [repeat], optional vertical drag on one target ([dragTarget]) and TalkBack nodes ([TourA11y]).
 */
@SuppressLint("ViewConstructor")
open class DrawnPanel(ctx: Context, private val panelH: Int, private val repeat: Set<String> = emptySet(),
                      private val dragTarget: String? = null) : View(ctx) {
    protected val pen = AndroidLuxPen(ctx, Ui.bangla ?: ClipPanel.tiroFace(ctx))
    protected val u = resources.displayMetrics.density
    protected val dp = DpPen(pen, u)
    protected val hits = ArrayList<TourHit>()
    private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop / u
    private var downAct: String? = null
    private var downX = 0f; private var downY = 0f; private var lastY = 0f
    private var dragging = false
    private var repeated = false
    var drawFn: ((LuxPen, Float, Float, MutableList<TourHit>) -> Unit)? = null
    var actFn: ((String) -> Unit)? = null
    var pressFn: ((String?) -> Unit)? = null
    var dragFn: ((Float) -> Unit)? = null
    var labelFn: ((String) -> String)? = null
    private val a11y = TourA11y(this, u, { hits }, { labelFn?.invoke(it) ?: it }) { actFn?.invoke(it); invalidate() }
    private val repeater = object : Runnable {
        override fun run() { val a = downAct ?: return; repeated = true; actFn?.invoke(a); performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); postDelayed(this, 55) }
    }

    init { isClickable = true; isFocusable = true }
    override fun getAccessibilityNodeProvider(): android.view.accessibility.AccessibilityNodeProvider = a11y
    override fun dispatchHoverEvent(e: MotionEvent): Boolean = a11y.hover(e) || super.dispatchHoverEvent(e)
    override fun onMeasure(wSpec: Int, hSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(wSpec), if (panelH > 0) panelH else MeasureSpec.getSize(hSpec))

    override fun onDraw(c: Canvas) { pen.c = c; drawFn?.invoke(dp, width / u, height / u, hits); pen.c = null }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x / u; val y = e.y / u
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; lastY = y; dragging = false; repeated = false
                downAct = TourTap.pick(hits, x, y)?.action
                pressFn?.invoke(downAct)
                if (downAct != null && downAct in repeat) postDelayed(repeater, 380)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && downAct == dragTarget && dragTarget != null && kotlin.math.abs(y - downY) > slop) { dragging = true; parent?.requestDisallowInterceptTouchEvent(true) }
                if (dragging) { dragFn?.invoke(lastY - y); invalidate() }
                else if (downAct != null && (kotlin.math.abs(x - downX) > slop * 3 || kotlin.math.abs(y - downY) > slop * 3) && TourTap.pick(hits, x, y)?.action != downAct) {
                    removeCallbacks(repeater); downAct = null; pressFn?.invoke(null); invalidate()
                }
                lastY = y
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(repeater)
                val a = downAct
                if (a != null && !dragging && !repeated) { performClick(); actFn?.invoke(a) }
                downAct = null; dragging = false; pressFn?.invoke(null); invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(repeater); downAct = null; dragging = false; pressFn?.invoke(null); invalidate() }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(repeater) }
}

/** v3.21 «কার্সর ও এডিট» panel (opened from the long-press-space list). */
@SuppressLint("ViewConstructor")
class CursorPanel(ctx: Context, th: Theme, h: Int, en: Boolean, isSelecting: () -> Boolean, act: (String) -> Unit) :
    DrawnPanel(ctx, h, CursorActions.repeat) {
    private val st = CursorState()
    private val pal = ClipPal.of(th)
    init {
        contentDescription = if (en) "Cursor & edit" else "কার্সর ও এডিট"
        drawFn = { p, w, hh, hits -> st.selecting = isSelecting(); CursorDraw.draw(p, pal, w, hh, st, en, hits) }
        pressFn = { a -> st.press = a }
        actFn = { a -> act(a); invalidate() }
        labelFn = { CursorDraw.label(it, en) }
    }
}

/** v3.21 the «রিরাইট» tab body (inside the translate panel). */
@SuppressLint("ViewConstructor")
class RewriteView(ctx: Context, th: Theme, val st: RewriteState, private val en: Boolean, act: (String) -> Unit) :
    DrawnPanel(ctx, 0, emptySet(), "result") {
    private val pal = ClipPal.of(th)
    private var fullH = 0f
    init {
        contentDescription = if (en) "Rewrite" else "রিরাইট"
        drawFn = { p, w, hh, hits -> fullH = RewriteDraw.draw(p, pal, w, hh, st, en, hits) }
        pressFn = { a -> st.press = a }
        actFn = { a -> act(a); invalidate() }
        dragFn = { d -> val boxH = hits.firstOrNull { it.action == "result" }?.let { it.b - it.t } ?: 0f
            st.scroll = (st.scroll + d).coerceIn(0f, (fullH - boxH).coerceAtLeast(0f)) }
        labelFn = { RewriteDraw.label(it, st, en) }
    }
}

/** v3.21 Settings: the live keyboard-height preview under the height slider. */
@SuppressLint("ViewConstructor")
class HeightPreview(ctx: Context, private val th: Theme, private val en: Boolean) : View(ctx) {
    private val pen = AndroidLuxPen(ctx, ClipPanel.tiroFace(ctx))
    private val u = resources.displayMetrics.density
    var pct = 100; set(v) { if (field != v) { field = v; requestLayout(); invalidate() } }
    var split = false; set(v) { if (field != v) { field = v; invalidate() } }
    private val k = 0.62f
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onMeasure(wSpec: Int, hSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(wSpec), (KbPreviewDraw.height(pct, k) * u).toInt() + 2)
    override fun onDraw(c: Canvas) { pen.c = c; KbPreviewDraw.draw(DpPen(pen, u), th, width / u, pct, split, k, en); pen.c = null }
}

/** v3.21 private-mode mark: a small lock drawn over the logo (the logo itself stays not clickable). */
class LockBadge(ctx: Context, private val bg: Int, private val fg: Int) : View(ctx) {
    private val pen = AndroidLuxPen(ctx, null)
    private val u = resources.displayMetrics.density
    init { isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(c: Canvas) {
        pen.c = c; val p = DpPen(pen, u); val w = width / u; val h = height / u
        p.circle(w / 2f, h / 2f, minOf(w, h) / 2f, bg)
        Icons.draw(p, "lock", w / 2f, h / 2f + 0.5f, minOf(w, h) * 0.52f, fg, 1.4f)
        pen.c = null
    }
}
