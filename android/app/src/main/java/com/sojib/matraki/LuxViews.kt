package com.sojib.matraki

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.abs
import kotlin.math.max

/** [LuxPen] on an Android Canvas (v3.17 premium light app design). */
class AndroidLuxPen(ctx: Context, private val face: Typeface?) : LuxPen {
    var c: Canvas? = null
    private val res = ctx.resources
    private val fp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val bp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path(); private val rf = RectF(); private val cam = Camera(); private val mx = Matrix()
    private var logoBmp: Bitmap? = null
    private fun shader(g: Grad) = LinearGradient(g.x0, g.y0, g.x1, g.y1, g.colors, g.pos, Shader.TileMode.CLAMP)
    private fun polyPath(xy: FloatArray, closed: Boolean) { path.rewind(); path.moveTo(xy[0], xy[1]); var i = 2; while (i + 1 < xy.size) { path.lineTo(xy[i], xy[i + 1]); i += 2 }; if (closed) path.close() }

    override fun save() { c?.save() }
    override fun saveAlpha(a: Float) { val cv = c ?: return; if (a >= 0.995f) cv.save() else cv.saveLayerAlpha(null, (a.coerceIn(0f, 1f) * 255).toInt()) }
    override fun restore() { c?.restore() }
    override fun translate(dx: Float, dy: Float) { c?.translate(dx, dy) }
    override fun clipRRect(l: Float, t: Float, r: Float, b: Float, rad: Float) { path.rewind(); rf.set(l, t, r, b); path.addRoundRect(rf, rad, rad, Path.Direction.CW); c?.clipPath(path) }
    override fun tiltY(deg: Float, cx: Float, cy: Float) {
        cam.save(); cam.setLocation(0f, 0f, -16f); cam.rotateY(deg); cam.getMatrix(mx); cam.restore()
        mx.preTranslate(-cx, -cy); mx.postTranslate(cx, cy); c?.concat(mx)
    }
    override fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) { fp.shader = null; fp.color = color; rf.set(l, t, r, b); c?.drawRoundRect(rf, rad, rad, fp) }
    override fun strokeRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, color: Int) { sp.shader = null; sp.color = color; sp.strokeWidth = w; rf.set(l, t, r, b); c?.drawRoundRect(rf, rad, rad, sp) }
    override fun circle(cx: Float, cy: Float, r: Float, color: Int) { fp.shader = null; fp.color = color; c?.drawCircle(cx, cy, r, fp) }
    override fun ring(cx: Float, cy: Float, r: Float, w: Float, color: Int) { sp.shader = null; sp.color = color; sp.strokeWidth = w; c?.drawCircle(cx, cy, r, sp) }
    override fun strokeOval(l: Float, t: Float, r: Float, b: Float, w: Float, color: Int) { sp.shader = null; sp.color = color; sp.strokeWidth = w; rf.set(l, t, r, b); c?.drawOval(rf, sp) }
    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, color: Int) { sp.shader = null; sp.color = color; sp.strokeWidth = w; c?.drawLine(x1, y1, x2, y2, sp) }
    override fun poly(xy: FloatArray, closed: Boolean, fill: Boolean, w: Float, color: Int) {
        if (xy.size < 4) return
        polyPath(xy, closed)
        if (fill) { fp.shader = null; fp.color = color; c?.drawPath(path, fp) } else { sp.shader = null; sp.color = color; sp.strokeWidth = w; c?.drawPath(path, sp) }
    }
    override fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, w: Float, color: Int) { sp.shader = null; sp.color = color; sp.strokeWidth = w; rf.set(cx - r, cy - r, cx + r, cy + r); c?.drawArc(rf, start, sweep, false, sp) }
    override fun pie(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, color: Int) { fp.shader = null; fp.color = color; rf.set(cx - r, cy - r, cx + r, cy + r); c?.drawArc(rf, start, sweep, true, fp) }
    override fun gradRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, g: Grad) { fp.color = -1; fp.shader = shader(g); rf.set(l, t, r, b); c?.drawRoundRect(rf, rad, rad, fp); fp.shader = null }
    override fun gradStroke(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, g: Grad) { sp.color = -1; sp.strokeWidth = w; sp.shader = shader(g); rf.set(l, t, r, b); c?.drawRoundRect(rf, rad, rad, sp); sp.shader = null }
    override fun gradCircle(cx: Float, cy: Float, r: Float, g: Grad) { fp.color = -1; fp.shader = shader(g); c?.drawCircle(cx, cy, r, fp); fp.shader = null }
    override fun gradPoly(xy: FloatArray, g: Grad) { if (xy.size < 6) return; polyPath(xy, true); fp.color = -1; fp.shader = shader(g); c?.drawPath(path, fp); fp.shader = null }
    override fun glow(cx: Float, cy: Float, r: Float, color: Int) {
        if (r <= 0f) return
        fp.color = -1; fp.shader = RadialGradient(cx, cy, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP); c?.drawCircle(cx, cy, r, fp); fp.shader = null
    }
    private fun font(size: Float, bold: Boolean, align: Int) {
        tp.typeface = face ?: Typeface.DEFAULT; tp.textSize = size; tp.isFakeBoldText = false // v4.0: Tiro Bangla Regular only, never faux-bold
        tp.textAlign = when (align) { 1 -> Paint.Align.CENTER; 2 -> Paint.Align.RIGHT; else -> Paint.Align.LEFT }
    }
    override fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, color: Int, align: Int) { font(size, bold, align); tp.shader = null; tp.color = color; c?.drawText(s, x, y, tp) }
    override fun gradText(s: String, x: Float, y: Float, size: Float, bold: Boolean, align: Int, g: Grad) { font(size, bold, align); tp.color = -1; tp.shader = shader(g); c?.drawText(s, x, y, tp); tp.shader = null }
    override fun measure(s: String, size: Float, bold: Boolean): Float { font(size, bold, 0); return tp.measureText(s) }
    override fun logo(l: Float, t: Float, size: Float) {
        val b = logoBmp ?: runCatching { BitmapFactory.decodeResource(res, R.drawable.logo) }.getOrNull()?.also { logoBmp = it } ?: return
        rf.set(l, t, l + size, t + size); c?.drawBitmap(b, null, rf, bp)
    }
}

/** Whether the phone's animator scale lets things move (0 = the user turned animations off). */
internal fun luxMotion(ctx: Context): Boolean =
    if (android.os.Build.VERSION.SDK_INT >= 26) ValueAnimator.areAnimatorsEnabled()
    else runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) > 0f

/**
 * First-open intro: one view that draws the whole slideshow with [LuxIntro] (the JVM preview renderer draws the
 * same). Swipe or tap the button; «এড়িয়ে যান» on slides 1–4; «চালু করুন» on slide 2 opens the keyboard settings and
 * moves on; «শুরু করুন» finishes. v4.1.1: drawn in the app palette [pal] (light / dark / auto); each slide speaks
 * its clip through [voice] when it appears (the next swipe, skip or finish stops it); the corner 🔊/🔇 button turns
 * the voice guide on or off ([Prefs.voiceGuide]).
 */
@SuppressLint("ViewConstructor")
class IntroView(ctx: Context, tiro: Typeface?, @Suppress("UNUSED_PARAMETER") en: Boolean, private val onEnable: () -> Unit, private val onDone: () -> Unit,
                private val pal: AppPalette = AppTheme.modernLight, private val voice: VoiceGuide? = null) : View(ctx) {
    private val pen = AndroidLuxPen(ctx, tiro)
    private val prefs = Prefs(ctx)
    private val n = LuxIntro.slides.size
    private var pos = 0f
    private var grow = 0f
    private val motion = luxMotion(ctx)
    private val t0 = SystemClock.uptimeMillis()
    private var ticker: ValueAnimator? = null
    private var anim: ValueAnimator? = null
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var vt: VelocityTracker? = null
    private var downX = 0f; private var downY = 0f; private var startPos = 0f; private var dragging = false
    private val density = resources.displayMetrics.density
    /** The slide the intro is on or moving to. */
    var slide = 0; private set
    private var spoken = -1
    private var finished = false
    var sound = prefs.voiceGuide; private set

    init { isFocusable = true; isClickable = true; describe() }

    private fun describe() {
        val s = LuxIntro.slides[Math.round(pos).coerceIn(0, n - 1)]
        contentDescription = "${s.line1} ${s.line2}। ${s.body}"
    }

    /** Speaks slide [i]'s clip once each time the slide changes. */
    private fun announce(i: Int) {
        if (finished || i == spoken) return
        spoken = i
        voice?.play(VoiceGuide.INTRO[i.coerceIn(0, VoiceGuide.INTRO.size - 1)])
    }

    /** The 🔊/🔇 button: saves the choice; off stops the clip, on speaks the current slide again. */
    fun toggleSound() {
        sound = !sound; prefs.voiceGuide = sound
        if (!sound) voice?.stop() else { spoken = -1; announce(slide) }
        invalidate()
        announceForAccessibility(if (sound) "ভয়েস গাইড চালু" else "ভয়েস গাইড বন্ধ")
    }

    /** Jumps straight to slide [i] without speaking (previews and screenshots). */
    fun showSlide(i: Int) { anim?.cancel(); slide = i.coerceIn(0, n - 1); pos = slide.toFloat(); spoken = slide; describe(); invalidate() }

    /** Whether the intro has ended (finish / skip). */
    val isFinished: Boolean get() = finished

    /**
     * v4.2.1: speaks the current slide again (back from a system dialog or another app: onPause stopped the clip, and
     * [announce] would skip it because the slide did not change). Nothing after the intro ended or with the guide off.
     */
    fun replay() { if (finished || !sound) return; spoken = -1; announce(slide) }

    /** Stops any clip (the activity calls it from onPause / onDestroy). */
    fun quiet() { voice?.stop() }

    private fun finish() { if (finished) return; finished = true; anim?.cancel(); voice?.stop(); onDone() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (motion) {
            ticker = ValueAnimator.ofFloat(0f, 1f).apply { duration = 3600; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator(); addUpdateListener { invalidate() }; start() }
            ValueAnimator.ofFloat(0f, 1f).apply { duration = 700; startDelay = 150; interpolator = DecelerateInterpolator(1.4f); addUpdateListener { grow = it.animatedValue as Float }; start() }
        } else grow = 1f
        post { announce(slide) }
    }
    override fun onDetachedFromWindow() { ticker?.cancel(); ticker = null; anim?.cancel(); voice?.stop(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        pen.c = canvas
        val time = if (motion) (SystemClock.uptimeMillis() - t0) / 1000f else 0f
        LuxIntro.draw(pen, width.toFloat(), height.toFloat(), density, pos, time, if (motion && isAttachedToWindow) grow else 1f, motion, pal, sound)
        pen.c = null
    }

    /** Moves to [target]; [speak] = false when the phone's settings are about to open (the setup clips speak then). */
    private fun settle(target: Float, speak: Boolean = true) {
        anim?.cancel()
        val to = target.coerceIn(0f, n - 1f)
        slide = Math.round(to)
        if (speak) announce(slide) else { voice?.stop(); spoken = slide }
        anim = ValueAnimator.ofFloat(pos, to).apply {
            duration = 320; interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { pos = it.animatedValue as Float; describe(); invalidate() }
            start()
        }
    }

    private fun tap(x: Float, y: Float) {
        val f = LuxIntro.frame(width.toFloat(), height.toFloat(), density)
        val vx = x / f.u; val vy = y / f.u
        val i = slide
        fun hit(b: FloatArray) = vx >= b[0] && vx <= b[2] && vy >= b[1] - 8 && vy <= b[3] + 8
        when {
            hit(LuxIntro.soundBox(f)) -> toggleSound()
            hit(LuxIntro.buttonBox(f)) -> when {
                i >= n - 1 -> finish()
                i == LuxIntro.ENABLE -> { settle(i + 1f, speak = false); onEnable() }
                else -> settle(i + 1f)
            }
            i < n - 1 && hit(LuxIntro.skipBox(f)) -> finish()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (finished) return true
        val v = vt ?: VelocityTracker.obtain().also { vt = it }
        v.addMovement(e)
        val w = max(1, width).toFloat()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; startPos = pos; dragging = false; anim?.cancel() }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY)) { dragging = true; downX = e.x; startPos = pos }
                if (dragging) {
                    var p = startPos - (e.x - downX) / w
                    if (p < 0f) p *= 0.3f; if (p > n - 1f) p = n - 1f + (p - n + 1f) * 0.3f
                    pos = p; invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // v4.0.1: release the tracker BEFORE acting. tap() → onDone() removes this view while the finger is
                // up, which re-enters onTouchEvent with ACTION_CANCEL; recycling afterwards recycled the same
                // VelocityTracker twice («Already in the pool!») and crashed the app on «এড়িয়ে যান».
                val wasDragging = dragging; dragging = false
                var vx = 0f
                if (wasDragging) { v.computeCurrentVelocity(1000); vx = v.xVelocity }
                vt = null; v.recycle()
                if (wasDragging) {
                    val target = when { vx < -600 -> Math.floor(startPos.toDouble()).toFloat() + 1f; vx > 600 -> Math.ceil(startPos.toDouble()).toFloat() - 1f; else -> Math.round(pos).toFloat() }
                    settle(target)
                } else if (e.actionMasked == MotionEvent.ACTION_UP) { settle(Math.round(pos).toFloat()); tap(e.x, e.y) }
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}

/** Premium toggle (gold track when on, white knob), animated; the row around it calls [toggle]. */
@SuppressLint("ViewConstructor")
class LuxSwitch(ctx: Context, on: Boolean, private val gold: IntArray, private val off: Int, private val knob: Int, private val line: Int, private val onChange: (Boolean) -> Unit) : View(ctx) {
    private val pen = AndroidLuxPen(ctx, null)
    private val d = resources.displayMetrics.density
    var isChecked = on; private set
    private var k = if (on) 1f else 0f
    private var a: ValueAnimator? = null
    init { isClickable = true; setOnClickListener { toggle() } }
    fun toggle() {
        isChecked = !isChecked
        a?.cancel()
        a = ValueAnimator.ofFloat(k, if (isChecked) 1f else 0f).apply { duration = 180; interpolator = DecelerateInterpolator(1.5f); addUpdateListener { k = it.animatedValue as Float; invalidate() }; start() }
        onChange(isChecked)
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED)
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((52 * d).toInt(), (32 * d).toInt())
    override fun onDraw(canvas: Canvas) { pen.c = canvas; Lux.toggle(pen, width.toFloat(), height.toFloat(), d, k, gold, off, knob, line); pen.c = null }
    override fun getAccessibilityClassName(): CharSequence = "android.widget.Switch"
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(info); info.isCheckable = true; info.isChecked = isChecked }
}

/** Premium slider: thin track, gold fill, white knob with a gold ring. Waits for a horizontal drag inside scroll views. */
@SuppressLint("ViewConstructor")
class LuxSlider(ctx: Context, private val gold: IntArray, private val track: Int, private val knob: Int, var max: Int, progress0: Int, private val onChange: (Int, Boolean) -> Unit) : View(ctx) {
    private val pen = AndroidLuxPen(ctx, null)
    private val d = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    var progress = progress0.coerceIn(0, max); private set
    private var downX = 0f; private var downY = 0f; private var dragging = false
    init { isClickable = true; isFocusable = true }
    fun set(p: Int, fromUser: Boolean) { val np = p.coerceIn(0, max); if (np == progress) return; progress = np; invalidate(); onChange(np, fromUser) }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (36 * d).toInt())
    override fun onDraw(canvas: Canvas) { pen.c = canvas; Lux.slider(pen, width.toFloat(), height.toFloat(), d, if (max == 0) 0f else progress / max.toFloat(), gold, track, knob); pen.c = null }
    private fun at(x: Float): Int { val kr = 11 * d; val f = ((x - kr) / (width - 2 * kr)).coerceIn(0f, 1f); return Math.round(f * max) }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY)) { dragging = true; parent?.requestDisallowInterceptTouchEvent(true) }
                if (dragging) set(at(e.x), true)
            }
            MotionEvent.ACTION_UP -> { if (!dragging && abs(e.x - downX) < slop * 2) { set(at(e.x), true); performClick() }; dragging = false }
            MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun getAccessibilityClassName(): CharSequence = "android.widget.SeekBar"
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, 0f, max.toFloat(), progress.toFloat())
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }
    override fun performAccessibilityAction(action: Int, args: android.os.Bundle?): Boolean {
        val step = kotlin.math.max(1, max / 20)
        return when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> { set(progress + step, true); true }
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> { set(progress - step, true); true }
            else -> super.performAccessibilityAction(action, args)
        }
    }
}

/** One of the drawn line icons ([Lux.icon]); with [tile] it sits on a soft rounded square with a hairline. */
@SuppressLint("ViewConstructor")
class LuxIconView(ctx: Context, private val id: String, private val color: Int, private val tile: IntArray? = null, private val weight: Float = 1.8f, private val scale: Float = 0.55f) : View(ctx) {
    private val pen = AndroidLuxPen(ctx, null)
    private val d = resources.displayMetrics.density
    override fun onDraw(canvas: Canvas) {
        pen.c = canvas
        val w = width.toFloat(); val h = height.toFloat(); val s = minOf(w, h)
        if (tile != null) {
            pen.gradRRect(0f, 0f, w, h, 12 * d, Grad(0f, 0f, w, h, intArrayOf(tile[0], tile[1]), null))
            pen.strokeRRect(d * 0.5f, d * 0.5f, w - d * 0.5f, h - d * 0.5f, 12 * d, d, tile[2])
            Lux.icon(pen, id, w / 2f, h / 2f, s * scale, color, weight)
        } else Lux.icon(pen, id, w / 2f, h / 2f, s * 0.9f, color, weight)
        pen.c = null
    }
}

/** v3.17: a drawn arrow in place of «→» (Tiro Bangla has no arrow glyph), in the text's own colour. */
class ArrowSpan : android.text.style.ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int = (paint.textSize * 1.15f).toInt()
    override fun draw(c: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val s = paint.textSize; val cy = y - s * 0.3f; val x0 = x + s * 0.18f; val x1 = x + s * 0.97f; val h = s * 0.2f
        val st = paint.style; val sw = paint.strokeWidth; val cap = paint.strokeCap; val sh = paint.shader
        paint.style = Paint.Style.STROKE; paint.strokeWidth = maxOf(1f, s * 0.07f); paint.strokeCap = Paint.Cap.ROUND; paint.shader = null
        c.drawLine(x0, cy, x1, cy, paint); c.drawLine(x1 - h, cy - h, x1, cy, paint); c.drawLine(x1 - h, cy + h, x1, cy, paint)
        paint.style = st; paint.strokeWidth = sw; paint.strokeCap = cap; paint.shader = sh
    }
}

/** [s] with every «→» replaced by an [ArrowSpan]. */
fun luxArrows(s: CharSequence): CharSequence {
    if (s.indexOf('→') < 0) return s
    val b = android.text.SpannableString(s)
    for (i in s.indices) if (s[i] == '→') b.setSpan(ArrowSpan(), i, i + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    return b
}

