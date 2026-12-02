package com.sojib.matraki

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** What the handwriting pad asks of the keyboard service. */
interface HwHost {
    fun hwStrokeStart()
    fun hwResult(cands: List<String>)
    fun hwBlocked(): String?
    fun hwSpace()
    fun hwDelete()
    fun hwEnter()
    fun hwCycleMode()
    fun hwPicker()
    fun hwSymbols()
    fun hwLangChanged(lang: String)
    fun hwFeedback()
}

/**
 * Online handwriting recognition through the Google Input Tools endpoint (the one Google's web handwriting
 * input uses). Only the pen strokes are sent, never the text in the field. Runs off the main thread.
 */
object HwRecognizer {
    class Stroke { val xs = ArrayList<Int>(); val ys = ArrayList<Int>(); val ts = ArrayList<Long>() }
    private val main = Handler(Looper.getMainLooper())

    fun recognize(strokes: List<Stroke>, w: Int, h: Int, lang: String, cb: (List<String>?, String?) -> Unit) {
        val ink = JSONArray()
        strokes.forEach { s -> ink.put(JSONArray().put(JSONArray(s.xs)).put(JSONArray(s.ys)).put(JSONArray(s.ts))) }
        val itc = if (lang == "en") "en-t-i0-handwrit" else "bn-t-i0-handwrit"
        val body = JSONObject()
            .put("options", "enable_pre_space")
            .put("requests", JSONArray().put(JSONObject()
                .put("writing_guide", JSONObject().put("writing_area_width", w).put("writing_area_height", h))
                .put("ink", ink).put("language", if (lang == "en") "en" else "bn")
                .put("max_num_results", 8).put("max_completions", 0)))
            .toString()
        Thread {
            var res: List<String>? = null; var err: String? = null
            try {
                val c = URL("https://inputtools.google.com/request?ime=handwriting&app=mobilesearch&cs=1&oe=UTF-8&itc=$itc").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.connectTimeout = 6000; c.readTimeout = 8000; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray()) }
                val txt = c.inputStream.bufferedReader().use { it.readText() }
                c.disconnect()
                val a = JSONArray(txt)
                if (a.optString(0) == "SUCCESS") {
                    val list = a.getJSONArray(1).getJSONArray(0).getJSONArray(1)
                    res = (0 until list.length()).map { list.getString(it).trim() }.filter { it.isNotEmpty() }.distinct()
                } else err = "server"
            } catch (_: Exception) { err = "net" }
            main.post { cb(res, err) }
        }.apply { priority = Thread.NORM_PRIORITY }.start()
    }
}

/** Dark Onyx drawing pad with brass ink. Recognition starts 600 ms after the last stroke. */
@SuppressLint("ViewConstructor")
class InkPad(ctx: Context, private val host: HwHost, private val langOf: () -> String) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val strokes = ArrayList<HwRecognizer.Stroke>()
    private val paths = ArrayList<Path>()
    private var cur: HwRecognizer.Stroke? = null
    private var t0 = 0L
    private var lastX = 0f; private var lastY = 0f
    private var recognized = false
    private var seq = 0
    var status: String? = null; set(v) { field = v; invalidate() }
    private val handler = Handler(Looper.getMainLooper())
    private val run = Runnable { recognize() }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF121416.toInt() }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2C3033.toInt(); style = Paint.Style.STROKE; strokeWidth = d }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22C9A961; strokeWidth = d }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFC9A961.toInt(); style = Paint.Style.STROKE; strokeWidth = 4.2f * d
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF96988F.toInt(); textAlign = Paint.Align.CENTER; textSize = 15f * d }
    private val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99C9A961.toInt(); textSize = 11f * d }
    private val rr = RectF()

    fun setFace(f: Typeface?) { hintPaint.typeface = f; tagPaint.typeface = f; invalidate() }
    val hasInk get() = strokes.isNotEmpty()
    val pending get() = strokes.isNotEmpty() && !recognized

    fun clear() { handler.removeCallbacks(run); seq++; strokes.clear(); paths.clear(); cur = null; recognized = false; status = null; invalidate() }

    /** Removes the last stroke that is not recognized yet; returns false when there was none. */
    fun undoStroke(): Boolean {
        if (!pending) return false
        strokes.removeAt(strokes.size - 1); paths.removeAt(paths.size - 1); seq++
        handler.removeCallbacks(run)
        if (strokes.isNotEmpty()) handler.postDelayed(run, 600)
        invalidate(); return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                handler.removeCallbacks(run)
                val blocked = host.hwBlocked()
                if (blocked != null) { status = blocked; return true }
                if (recognized) { host.hwStrokeStart(); strokes.clear(); paths.clear(); recognized = false }
                if (strokes.isEmpty()) t0 = e.eventTime
                seq++; status = null
                val s = HwRecognizer.Stroke(); cur = s; strokes.add(s)
                val p = Path(); p.moveTo(e.x, e.y); paths.add(p)
                add(s, e.x, e.y, e.eventTime); lastX = e.x; lastY = e.y
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                val s = cur ?: return true
                val p = paths.last()
                for (i in 0 until e.historySize) point(s, p, e.getHistoricalX(i), e.getHistoricalY(i), e.getHistoricalEventTime(i))
                point(s, p, e.x, e.y, e.eventTime)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val s = cur ?: return true
                point(s, paths.last(), e.x, e.y, e.eventTime)
                if (s.xs.size == 1) { s.xs.add(s.xs[0] + 1); s.ys.add(s.ys[0] + 1); s.ts.add(s.ts[0] + 1); paths.last().lineTo(e.x + 1, e.y + 1) }
                cur = null
                handler.postDelayed(run, 600)
                invalidate()
            }
        }
        return true
    }

    private fun point(s: HwRecognizer.Stroke, p: Path, x: Float, y: Float, t: Long) {
        if (Math.abs(x - lastX) < 1.5f * d && Math.abs(y - lastY) < 1.5f * d) return
        p.quadTo(lastX, lastY, (x + lastX) / 2, (y + lastY) / 2)
        lastX = x; lastY = y; add(s, x, y, t)
    }
    private fun add(s: HwRecognizer.Stroke, x: Float, y: Float, t: Long) { s.xs.add(x.toInt()); s.ys.add(y.toInt()); s.ts.add(t - t0) }

    private fun recognize() {
        if (strokes.isEmpty()) return
        val blocked = host.hwBlocked()
        if (blocked != null) { status = blocked; return }
        val my = ++seq
        val copy = strokes.map { s -> HwRecognizer.Stroke().also { it.xs.addAll(s.xs); it.ys.addAll(s.ys); it.ts.addAll(s.ts) } }
        status = "চেনা হচ্ছে…"
        HwRecognizer.recognize(copy, width, height, langOf()) { res, err ->
            if (my != seq) return@recognize
            if (res.isNullOrEmpty()) { status = if (err == "net") "ইন্টারনেট সংযোগ নেই, তাই হাতের লেখা চেনা যাচ্ছে না" else "চেনা যায়নি, আবার লিখুন"; return@recognize }
            status = null; recognized = true
            host.hwResult(res)
            invalidate()
        }
    }

    override fun onDraw(c: Canvas) {
        val pad = 6f * d
        rr.set(pad, pad, width - pad, height - pad)
        c.drawRoundRect(rr, 18f * d, 18f * d, bgPaint)
        c.drawRoundRect(rr, 18f * d, 18f * d, linePaint)
        // a faint writing line, like ruled paper
        val gy = rr.top + rr.height() * 0.68f
        c.drawLine(rr.left + 22f * d, gy, rr.right - 22f * d, gy, guidePaint)
        c.drawText(if (langOf() == "en") "English" else "বাংলা", rr.left + 14f * d, rr.top + 20f * d, tagPaint)
        if (strokes.isEmpty() && status == null) c.drawText("এখানে লিখুন", rr.centerX(), rr.centerY() - (hintPaint.descent() + hintPaint.ascent()) / 2f, hintPaint)
        for (p in paths) c.drawPath(p, ink)
        status?.let {
            val old = hintPaint.textSize; hintPaint.textSize = 12.5f * d
            c.drawText(it, rr.centerX(), rr.bottom - 12f * d, hintPaint); hintPaint.textSize = old
        }
    }

    override fun onDetachedFromWindow() { handler.removeCallbacks(run); super.onDetachedFromWindow() }
}

/** The handwriting layout: the pad on top, a row of space / delete / enter / language / clear below. */
@SuppressLint("ViewConstructor")
class HandwritingPanel(ctx: Context, private val host: HwHost, private val prefs: Prefs, face: Typeface?) : LinearLayout(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private fun dp(v: Float) = (v * d).toInt()
    private val brass = 0xFFC9A961.toInt()
    private val keyBg = 0xFF191C1F.toInt()
    private val keyText = 0xFFF2EEE6.toInt()
    val pad = InkPad(ctx, host) { prefs.hwLang }
    private val langBtn: TextView
    private val handler = Handler(Looper.getMainLooper())

    init {
        orientation = VERTICAL
        setBackgroundColor(0xFF0A0B0C.toInt())
        pad.setFace(face)
        addView(pad, LayoutParams(-1, 0, 1f))
        val row = LinearLayout(ctx).apply { orientation = HORIZONTAL; setPadding(dp(3f), 0, dp(3f), dp(4f)) }
        fun box(v: View, w: Float, onTap: (() -> Unit)?, onLong: (() -> Unit)? = null): View {
            val f = FrameLayout(ctx).apply { background = Ui.bg(keyBg, dp(10f).toFloat()); isClickable = true }
            f.addView(v, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            if (onTap != null) f.setOnClickListener { host.hwFeedback(); onTap() }
            if (onLong != null) f.setOnLongClickListener { onLong(); true }
            row.addView(f, LayoutParams(0, -1, w).apply { setMargins(dp(3f), dp(3f), dp(3f), dp(3f)) })
            return f
        }
        fun label(t: String, color: Int = keyText, size: Float = 14f) = TextView(ctx).apply {
            text = t; gravity = Gravity.CENTER; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_SP, size); typeface = face ?: Typeface.DEFAULT; isSingleLine = true
        }
        fun icon(res: Int, tint: Int = keyText) = ImageView(ctx).apply {
            setImageResource(res); setColorFilter(tint); scaleType = ImageView.ScaleType.CENTER_INSIDE; val p = dp(11f); setPadding(p, p, p, p)
        }
        box(label("?১২৩", keyText, 13f), 1.2f, { host.hwSymbols() })
        box(icon(R.drawable.lc_globe), 1f, { host.hwCycleMode() }, { host.hwPicker() })
        langBtn = label(langText(), brass, 13f)
        box(langBtn, 1.2f, {
            prefs.hwLang = if (prefs.hwLang == "en") "bn" else "en"
            langBtn.text = langText(); pad.clear(); host.hwLangChanged(prefs.hwLang)
        })
        box(label(if (prefs.hwLang == "en") "space" else "স্পেস", 0xFF96988F.toInt(), 12f), 3f, { host.hwSpace() }, { host.hwPicker() })
        box(icon(R.drawable.lc_x), 1f, { pad.clear() })
        val del = box(icon(R.drawable.lc_delete), 1.2f, null)
        deleteRepeat(del)
        box(icon(R.drawable.lc_corner_down_left, brass), 1.3f, { host.hwEnter() })
        addView(row, LayoutParams(-1, dp(54f)))
    }

    private fun langText() = if (prefs.hwLang == "en") "EN · বাং" else "বাং · EN"

    @SuppressLint("ClickableViewAccessibility")
    private fun deleteRepeat(v: View) {
        var repeat: Runnable? = null
        fun once() { host.hwFeedback(); if (!pad.undoStroke()) { if (pad.hasInk) pad.clear(); host.hwDelete() } }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true; once()
                    repeat = object : Runnable { override fun run() { once(); handler.postDelayed(this, 70) } }
                    handler.postDelayed(repeat!!, 420)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; repeat?.let { handler.removeCallbacks(it) }; repeat = null }
            }
            true
        }
    }

    fun refreshLang() { langBtn.text = langText(); pad.invalidate() }
}
