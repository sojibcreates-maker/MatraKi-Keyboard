package com.sojib.matraki

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** v3.15 intro slides: text and a small procedural illustration each (Onyx palette, no images). */
object IntroArt {
    const val WELCOME = 0; const val ENABLE = 1; const val PHONETIC = 2; const val THEMES = 3; const val AI_VOICE = 4
    const val BG = 0xFF0A0B0C.toInt(); const val CARD = 0xFF121416.toInt(); const val KEY = 0xFF191C1F.toInt(); const val BORDER = 0xFF2C3033.toInt()
    const val TEXT = 0xFFF2EEE6.toInt(); const val MUTED = 0xFF96988F.toInt(); const val BRASS = 0xFFC9A961.toInt(); const val ACCENT = 0xFFD2B372.toInt()
    const val INK = 0xFF15130E.toInt()
    class Slide(val art: Int, val bn: String, val en: String, val bodyBn: String, val bodyEn: String, val action: Boolean = false)
    val slides = listOf(
        Slide(WELCOME, "মাত্রাকি-তে স্বাগতম", "Welcome to MatraKi",
            "বাংলা আর ইংরেজিতে দ্রুত, সুন্দর লেখার আধুনিক কিবোর্ড। হালকা, আর আপনার লেখা থাকে আপনার ফোনেই।",
            "A modern keyboard for fast, beautiful Bangla and English. Light, and what you type stays on your phone."),
        Slide(ENABLE, "কিবোর্ড চালু করুন", "Turn the keyboard on",
            "সেটিংসে মাত্রাকি-র সুইচ চালু করুন, তারপর কিবোর্ডের তালিকা থেকে মাত্রাকি বেছে নিন। সতর্কবার্তাটা সব কিবোর্ডেই আসে।",
            "Switch MatraKi on in Settings, then pick MatraKi from the keyboard list. Android shows the warning for every keyboard.", action = true),
        Slide(PHONETIC, "ফনেটিক টাইপিং", "Phonetic typing",
            "যেমন উচ্চারণ করেন তেমনই ইংরেজি হরফে লিখুন, মাত্রাকি নিজেই বাংলা করে দেবে। প্রভাত, বিজয়, জাতীয়সহ আরও লেআউট আছে।",
            "Type Bangla the way it sounds: ami → আমি, valobashi → ভালোবাসি. Probhat, Bijoy, Jatiya and more are built in."),
        Slide(THEMES, "থিম আর রং", "Themes and colours",
            "মডার্ন ও মিনিমাল থিম, ভালোবাসা, মুক্তিযুদ্ধ, একুশে ও বিজয় দিবস, বৈশাখ-ফাল্গুন, ঈদ ও রমজানের থিম, অথবা নিজের ছবি।",
            "Modern themes, Ekushe, Independence and Victory Day, Boishakh and Falgun, Eid and Ramadan, or your own photo."),
        Slide(AI_VOICE, "এআই আর ভয়েস", "AI and voice",
            "মাত্রাকি এআই ফোনের ভেতরেই পরের শব্দ বলে দেয়। মাইক চেপে বাংলা বা ইংরেজিতে বলুন, লেখা হয়ে যাবে।",
            "MatraKi AI suggests your next word right on the phone. Tap the mic and speak Bangla or English to type."))

    private fun sparkle(p: Pen, cx: Float, cy: Float, r: Float) {
        p.moveTo(cx, cy - r); p.quadTo(cx, cy, cx + r, cy); p.quadTo(cx, cy, cx, cy + r); p.quadTo(cx, cy, cx - r, cy); p.quadTo(cx, cy, cx, cy - r); p.closeFill()
    }

    /** A drawn arrow from x0 to x1 at height y (never a text glyph). */
    fun arrow(p: Pen, x0: Float, x1: Float, y: Float, lw: Float) {
        val hd = lw * 2.6f
        p.line(x0, y, x1 - lw * 0.5f, y, lw)
        p.moveTo(x1 - hd, y - hd); p.lineTo(x1, y); p.lineTo(x1 - hd, y + hd); p.strokePath(lw)
    }

    fun draw(p: Pen, art: Int, w: Float, h: Float) {
        val m = min(w, h); val cx = w / 2f; val cy = h / 2f
        p.glow(cx, cy, m * 0.55f, ThemeArt.a(BRASS, 0x30))
        when (art) {
            WELCOME -> {
                val kw = m * 0.13f; val g = m * 0.025f; val left = cx - (kw * 5 + g * 4) / 2f; val top = cy - (kw * 3 + g * 2) / 2f
                p.fill(CARD); p.rrect(left - g * 2, top - g * 2, left + kw * 5 + g * 6, top + kw * 3 + g * 4, m * 0.06f)
                for (r in 0 until 3) for (k in 0 until 5) {
                    val x = left + k * (kw + g); val y = top + r * (kw + g)
                    val hi = r == 1 && k == 2
                    if (hi) p.vGrad(x, y, x + kw, y + kw, ACCENT, BRASS) else { p.fill(KEY); p.rrect(x, y, x + kw, y + kw, kw * 0.22f) }
                    if (hi) { p.fill(INK); p.text("ম", x + kw / 2f, y + kw / 2f, kw * 0.62f, true, true) }
                }
                p.fill(ThemeArt.a(TEXT, 0xC0)); p.text("অ", left + kw / 2f, top + kw / 2f, kw * 0.5f, false, true); p.text("আ", left + kw * 4.5f + g * 4, top + kw * 2.5f + g * 2, kw * 0.5f, false, true)
                p.fill(ACCENT); sparkle(p, left + kw * 5 + g * 6, top - g * 2, m * 0.05f); sparkle(p, left - g * 3, top + kw * 3 + g * 3, m * 0.03f)
            }
            ENABLE -> {
                val tw = m * 0.5f; val th = m * 0.24f
                p.fill(CARD); p.rrect(cx - tw * 0.85f, cy - th * 1.3f, cx + tw * 0.85f, cy + th * 1.3f, m * 0.06f)
                p.vGrad(cx - tw / 2f, cy - th / 2f, cx + tw / 2f, cy + th / 2f, ACCENT, BRASS)
                p.fill(TEXT); p.circle(cx + tw / 2f - th / 2f, cy, th * 0.4f)
                p.fill(BRASS); p.circle(cx + tw * 0.62f, cy - th * 1.1f, m * 0.07f)
                p.fill(INK); p.moveTo(cx + tw * 0.62f - m * 0.032f, cy - th * 1.1f); p.lineTo(cx + tw * 0.62f - m * 0.008f, cy - th * 1.1f + m * 0.025f); p.lineTo(cx + tw * 0.62f + m * 0.035f, cy - th * 1.1f - m * 0.025f); p.strokePath(m * 0.012f)
                p.fill(MUTED); p.text("মাত্রাকি", cx - tw * 0.1f, cy + th * 0.95f, m * 0.06f, true, true)
            }
            PHONETIC -> {
                val ch = m * 0.16f
                p.fill(KEY); p.rrect(cx - m * 0.44f, cy - ch / 2f, cx - m * 0.08f, cy + ch / 2f, ch / 2f)
                p.fill(TEXT); p.text("ami", cx - m * 0.26f, cy, ch * 0.5f, false, false)
                p.fill(BRASS); arrow(p, cx - m * 0.05f, cx + m * 0.08f, cy, m * 0.012f)
                p.vGrad(cx + m * 0.1f, cy - ch / 2f, cx + m * 0.46f, cy + ch / 2f, ACCENT, BRASS)
                p.fill(INK); p.text("আমি", cx + m * 0.28f, cy, ch * 0.55f, true, true)
                // v3.16: the arrow is drawn (the Bangla font has no → glyph, which showed as a box)
                val y2 = cy + ch * 1.4f
                p.fill(MUTED); p.text("valobashi", cx - m * 0.22f, y2, m * 0.06f, false, false)
                p.fill(BRASS); arrow(p, cx - m * 0.04f, cx + m * 0.06f, y2, m * 0.009f)
                p.fill(TEXT); p.text("ভালোবাসি", cx + m * 0.22f, y2, m * 0.065f, false, true)
                p.fill(ACCENT); sparkle(p, cx + m * 0.44f, cy - ch * 0.9f, m * 0.035f)
            }
            THEMES -> {
                val tw = m * 0.42f; val th = tw * 0.8f
                val ids = arrayOf("boishakh", "eid_fitr", "ekushe"); val rot = floatArrayOf(-12f, 10f, 0f); val dx = floatArrayOf(-0.24f, 0.24f, 0f); val dy = floatArrayOf(0.02f, 0.02f, -0.06f)
                for (i in ids.indices) {
                    val t = Themes.all[ids[i]]?.second ?: continue
                    val x = cx + m * dx[i] - tw / 2f; val y = cy + m * dy[i] - th / 2f
                    p.save(); p.rotate(rot[i], cx + m * dx[i], cy + m * dy[i]); p.translate(x, y)
                    p.fill(0x66000000); p.rrect(2f, 6f, tw + 2f, th + 6f, tw * 0.08f)
                    p.clip(0f, 0f, tw, th); ThemePreview.draw(p, t, tw, th, labels = false)
                    p.restore()
                }
            }
            AI_VOICE -> {
                val r = m * 0.16f
                p.glow(cx, cy, r * 2.4f, ThemeArt.a(BRASS, 0x50))
                p.fill(ThemeArt.a(BRASS, 0x40)); p.ring(cx, cy, r * 1.45f, m * 0.008f)
                p.vGrad(cx - r, cy - r, cx + r, cy + r, ACCENT, BRASS)
                p.fill(INK); p.rrect(cx - r * 0.22f, cy - r * 0.55f, cx + r * 0.22f, cy + r * 0.15f, r * 0.22f)
                p.moveTo(cx - r * 0.4f, cy - r * 0.05f); p.quadTo(cx - r * 0.4f, cy + r * 0.42f, cx, cy + r * 0.42f); p.quadTo(cx + r * 0.4f, cy + r * 0.42f, cx + r * 0.4f, cy - r * 0.05f); p.strokePath(r * 0.09f)
                p.line(cx, cy + r * 0.42f, cx, cy + r * 0.62f, r * 0.09f)
                p.fill(ThemeArt.a(TEXT, 0xB0))
                val hs = floatArrayOf(0.3f, 0.6f, 1f, 0.7f, 0.4f)
                for (k in hs.indices) { val x = cx + r * 1.9f + k * m * 0.035f; p.line(x, cy - hs[k] * r * 0.5f, x, cy + hs[k] * r * 0.5f, m * 0.014f); val x2 = cx - r * 1.9f - k * m * 0.035f; p.line(x2, cy - hs[k] * r * 0.5f, x2, cy + hs[k] * r * 0.5f, m * 0.014f) }
                p.fill(ACCENT); sparkle(p, cx + r * 1.1f, cy - r * 1.2f, m * 0.05f); sparkle(p, cx - r * 1.3f, cy - r * 0.9f, m * 0.03f)
            }
        }
    }
}

private class IntroArtView(ctx: Context, private val art: Int, bn: Typeface?) : View(ctx) {
    private val pen = AndroidPen(bn)
    override fun onDraw(c: Canvas) { pen.c = c; IntroArt.draw(pen, art, width.toFloat(), height.toFloat()); pen.c = null }
}

private class Dots(ctx: Context, private val n: Int) : View(ctx) {
    var pos = 0f; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val dot = 7 * d; val gap = 8 * d; val cy = height / 2f
        var x = 0f
        for (i in 0 until n) {
            val f = max(0f, 1f - abs(i - pos))
            val w = dot + f * 16 * d
            p.color = if (f > 0.5f) IntroArt.BRASS else IntroArt.BORDER
            r.set(x, cy - dot / 2, x + w, cy + dot / 2); c.drawRoundRect(r, dot / 2, dot / 2, p)
            x += w + gap
        }
    }
}

/**
 * v3.15 first-open intro: 5 swipeable slides (welcome, turn on, phonetic, themes, AI & voice) with dots, «এড়িয়ে যান»
 * and «পরের» / «শুরু করুন». Plain views with a drag + settle animation; no AndroidX.
 */
@SuppressLint("ViewConstructor")
class IntroView(ctx: Context, private val tiro: Typeface?, private val en: Boolean, private val onEnable: () -> Unit, private val onDone: () -> Unit) : FrameLayout(ctx) {
    private val slides = IntroArt.slides
    private val pages = ArrayList<View>()
    private var pos = 0f
    private val dots = Dots(ctx, slides.size)
    private val next: TextView
    private val skip: TextView
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var vt: VelocityTracker? = null
    private var downX = 0f; private var downY = 0f; private var startPos = 0f; private var dragging = false
    private var anim: ValueAnimator? = null
    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()
    // v3.16: the first-open slideshow is always in Bangla (whatever the app language), brand written «মাত্রাকি»
    @Suppress("UNUSED_PARAMETER") private fun L(bn: String, e: String) = bn

    init {
        setBackgroundColor(IntroArt.BG)
        slides.forEach { s ->
            val page = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(30f), dp(84f), dp(30f), dp(120f)) }
            page.addView(IntroArtView(ctx, s.art, tiro), LinearLayout.LayoutParams(-1, 0, 1f))
            page.addView(TextView(ctx).apply {
                text = L(s.bn, s.en); typeface = Typeface.create(tiro, Typeface.BOLD); setTextColor(IntroArt.TEXT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f); gravity = Gravity.CENTER
                setPadding(0, dp(18f), 0, dp(10f))
            })
            page.addView(TextView(ctx).apply {
                text = L(s.bodyBn, s.bodyEn); typeface = tiro; setTextColor(IntroArt.MUTED); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f); gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f)
            })
            if (s.action) page.addView(TextView(ctx).apply {
                text = L("কিবোর্ড চালু করুন", "Turn on keyboard"); typeface = Typeface.create(tiro, Typeface.BOLD); setTextColor(IntroArt.ACCENT); gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); background = Ui.bgStroke(IntroArt.CARD, dp(24f).toFloat(), IntroArt.BRASS, dp(1.5f)); setPadding(dp(26f), dp(11f), dp(26f), dp(11f))
                setOnClickListener { onEnable() }
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(18f) })
            else page.addView(View(ctx), LinearLayout.LayoutParams(1, dp(62f)))
            pages.add(page); addView(page, LayoutParams(-1, -1))
        }
        // top: brand + skip
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(22f), dp(20f), dp(12f), 0) }
        top.addView(ImageView(ctx).apply { setImageResource(R.drawable.logo) }, LinearLayout.LayoutParams(dp(30f), dp(30f)))
        top.addView(TextView(ctx).apply { text = "মাত্রাকি"; typeface = Typeface.create(tiro, Typeface.BOLD); setTextColor(IntroArt.TEXT); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); setPadding(dp(10f), 0, 0, 0) },
            LinearLayout.LayoutParams(0, -2, 1f))
        skip = TextView(ctx).apply {
            text = L("এড়িয়ে যান", "Skip"); typeface = tiro; setTextColor(IntroArt.MUTED); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
            setOnClickListener { onDone() }
        }
        top.addView(skip)
        addView(top, LayoutParams(-1, -2, Gravity.TOP))
        // bottom: dots + next / start
        val bottom = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(30f), 0, dp(24f), dp(34f)) }
        bottom.addView(dots, LinearLayout.LayoutParams(0, dp(20f), 1f))
        next = TextView(ctx).apply {
            typeface = Typeface.create(tiro, Typeface.BOLD); setTextColor(IntroArt.INK); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(IntroArt.ACCENT, IntroArt.BRASS)).apply { cornerRadius = dp(26f).toFloat() }
            setPadding(dp(28f), dp(13f), dp(28f), dp(13f)); minWidth = dp(132f)
            setOnClickListener { val i = Math.round(pos); if (i >= slides.size - 1) onDone() else settle(i + 1f) }
        }
        bottom.addView(next)
        addView(bottom, LayoutParams(-1, -2, Gravity.BOTTOM))
        update()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { update() }

    private fun update() {
        val w = width.toFloat()
        pages.forEachIndexed { i, v -> v.translationX = (i - pos) * w; v.alpha = 1f - min(1f, abs(i - pos)) * 0.7f }
        dots.pos = pos
        val last = Math.round(pos) >= slides.size - 1
        next.text = if (last) L("শুরু করুন", "Get started") else L("পরের", "Next")
        skip.visibility = if (last) View.INVISIBLE else View.VISIBLE
    }

    private fun settle(target: Float) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(pos, target.coerceIn(0f, slides.size - 1f)).apply {
            duration = 300; interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { pos = it.animatedValue as Float; update() }
            start()
        }
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; startPos = pos; dragging = false }
            MotionEvent.ACTION_MOVE -> if (!dragging && abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY)) { dragging = true; anim?.cancel(); startPos = pos; downX = e.x; return true }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val v = vt ?: VelocityTracker.obtain().also { vt = it }
        v.addMovement(e)
        val w = max(1, width).toFloat()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; startPos = pos; anim?.cancel() }
            MotionEvent.ACTION_MOVE -> {
                var p = startPos - (e.x - downX) / w
                if (p < 0f) p *= 0.3f; if (p > slides.size - 1f) p = slides.size - 1f + (p - slides.size + 1f) * 0.3f
                pos = p; update()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                v.computeCurrentVelocity(1000)
                val vx = v.xVelocity
                val target = when { vx < -600 -> Math.floor(startPos.toDouble()).toFloat() + 1f; vx > 600 -> Math.ceil(startPos.toDouble()).toFloat() - 1f; else -> Math.round(pos).toFloat() }
                settle(target); v.recycle(); vt = null; dragging = false
            }
        }
        return true
    }
}
