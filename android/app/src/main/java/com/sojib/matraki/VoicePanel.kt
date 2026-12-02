package com.sojib.matraki

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Pulsing brass mic with a live level ring and a rolling level meter on both sides; spins while «লিখছি…». */
class MicView(ctx: Context, private val th: Theme) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hist = FloatArray(28)
    private var head = 0
    private var level = 0f
    var busy = false; set(v) { field = v; invalidate() }
    private val t0 = System.currentTimeMillis()

    fun push(l: Float) { level = level * 0.4f + l * 0.6f; hist[head] = l; head = (head + 1) % hist.size; invalidate() }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val d = resources.displayMetrics.density
        val base = minOf(height * 0.26f, 40 * d)
        val t = (System.currentTimeMillis() - t0) / 1000f
        val acc = th.accent
        fun a(alpha: Int) = (acc and 0x00FFFFFF) or (alpha shl 24)
        if (!busy) {
            // rolling meter: newest bars next to the mic, both sides
            val bw = 3.2f * d; val gap = 3f * d
            p.style = Paint.Style.FILL
            for (i in hist.indices) {
                val v = hist[(head - 1 - i + hist.size * 2) % hist.size]
                val h = (4 * d + v * height * 0.5f)
                val off = base * 1.55f + i * (bw + gap)
                if (cx - off - bw < 0) break
                p.color = a((230 - i * 7).coerceAtLeast(40))
                c.drawRoundRect(RectF(cx - off - bw, cy - h / 2, cx - off, cy + h / 2), bw, bw, p)
                c.drawRoundRect(RectF(cx + off, cy - h / 2, cx + off + bw, cy + h / 2), bw, bw, p)
            }
            // pulse rings
            for (k in 0..1) {
                val ph = ((t * 0.9f + k * 0.5f) % 1f)
                p.color = a(((1 - ph) * 70).toInt()); c.drawCircle(cx, cy, base * (1.05f + ph * 0.55f), p)
            }
            p.color = a(60); c.drawCircle(cx, cy, base * (1.08f + level * 0.42f), p)
            p.color = acc; c.drawCircle(cx, cy, base, p)
        } else {
            p.style = Paint.Style.FILL; p.color = a(40); c.drawCircle(cx, cy, base * 1.2f, p)
            p.color = acc; c.drawCircle(cx, cy, base, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; p.strokeCap = Paint.Cap.ROUND; p.color = acc
            val r = base * 1.32f
            c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), (t * 300) % 360, 100f, false, p)
            p.style = Paint.Style.FILL
        }
        postInvalidateOnAnimation()
    }
}

/**
 * The recording UI that replaces the keys while Whisper voice typing is active (Onyx / brass):
 * ✕ cancel · «শুনছি…» + timer · ✓ stop and send; then «লিখছি…» while Groq transcribes.
 */
class VoicePanel(ctx: Context, private val th: Theme, height: Int, private val bnDigits: Boolean, silenceS: Int,
                 private val onSend: () -> Unit, private val onCancel: () -> Unit) : LinearLayout(ctx) {
    private val mic = MicView(ctx, th)
    private val status: TextView
    private val timer: TextView
    private val hint: TextView
    private val send: TextView
    private val icon: ImageView
    private val started = System.currentTimeMillis()
    private var working = false
    var onGone: (() -> Unit)? = null

    private fun num(s: String) = if (bnDigits) SmartTools.bnDigits(s) else s

    init {
        orientation = VERTICAL; setBackgroundColor(th.bg)
        val d = { v: Float -> Ui.dp(ctx, v) }
        val top = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(10f), d(8f), d(10f), 0) }
        val cancel = TextView(ctx).apply {
            text = "✕"; gravity = Gravity.CENTER; setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            background = Ui.bgStroke(th.special, d(23f).toFloat(), th.border, d(1f)); isClickable = true
            contentDescription = "বাতিল"; setOnClickListener { onCancel() }
        }
        top.addView(cancel, LayoutParams(d(46f), d(46f)))
        val mid = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.CENTER }
        status = TextView(ctx).apply { text = "শুনছি…"; setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f); typeface = Ui.bangla ?: Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER }
        timer = TextView(ctx).apply { text = num("0:00"); setTextColor(th.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); typeface = Ui.bangla ?: Typeface.MONOSPACE; gravity = Gravity.CENTER }
        mid.addView(status); mid.addView(timer)
        top.addView(mid, LayoutParams(0, -2, 1f))
        send = TextView(ctx).apply {
            text = "✓"; gravity = Gravity.CENTER; setTextColor(th.accentText); setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f); typeface = Typeface.DEFAULT_BOLD
            background = Ui.bg(th.accent, d(23f).toFloat()); isClickable = true
            contentDescription = "থামুন ও লিখুন"; setOnClickListener { if (!working) onSend() }
        }
        top.addView(send, LayoutParams(d(46f), d(46f)))
        addView(top, LayoutParams(-1, -2))

        val box = FrameLayout(ctx)
        box.addView(mic, FrameLayout.LayoutParams(-1, -1))
        icon = ImageView(ctx).apply { setImageResource(R.drawable.lc_mic); setColorFilter(th.accentText); scaleType = ImageView.ScaleType.CENTER_INSIDE }
        box.addView(icon, FrameLayout.LayoutParams(d(30f), d(30f), Gravity.CENTER))
        box.setOnClickListener { if (!working) onSend() }
        addView(box, LayoutParams(-1, 0, 1f))

        hint = TextView(ctx).apply {
            text = if (silenceS > 0) "থামলে ${num(silenceS.toString())} সেকেন্ড পর নিজেই লিখে দেবে · Whisper AI" else "শেষ হলে ✓ চাপুন · Whisper AI"
            setTextColor(th.hint); setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f); typeface = Ui.bangla; gravity = Gravity.CENTER
            setPadding(d(10f), 0, d(10f), d(10f))
        }
        addView(hint, LayoutParams(-1, -2))
        layoutParams = LayoutParams(-1, height)
        post(object : Runnable {
            override fun run() {
                if (working || !isAttachedToWindow) return
                val s = (System.currentTimeMillis() - started) / 1000
                timer.text = num("%d:%02d".format(java.util.Locale.US, s / 60, s % 60))
                postDelayed(this, 250)
            }
        })
    }

    fun level(l: Float) { if (!working) mic.push(l) }

    /** Switches to «লিখছি…» while the recording is transcribed. */
    fun busy() {
        working = true; mic.busy = true
        status.text = "লিখছি…"; send.alpha = 0.35f
        hint.text = "Whisper AI লেখা বানাচ্ছে · ✕ চাপলে বাতিল"
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); onGone?.invoke() }
}

/**
 * An input method can't ask for a runtime permission itself, so the keyboard opens this transparent activity:
 * a short Bangla explanation, then the system microphone prompt, then it closes and the user taps the mic again.
 */
class MicPermissionActivity : Activity() {
    private val en get() = Prefs(this).uiEnglish
    private fun L(bn: String, e: String) = if (en) e else bn

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { finish(); return }
        if (savedInstanceState != null) return
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(L("মাইক্রোফোনের অনুমতি", "Microphone permission"))
            .setMessage(L("Whisper AI দিয়ে বলে লিখতে মাত্রা-কী-কে মাইক্রোফোন ব্যবহারের অনুমতি দিন।\n\nমাইক শুধু তখনই চালু হয় যখন আপনি কিবোর্ডের মাইক বোতাম চাপেন। কথাটা লেখায় রূপান্তরের জন্য Groq-এ (Whisper AI) পাঠানো হয়, তারপর ফোন থেকে রেকর্ডিং মুছে যায়। কোনো সেটআপ লাগবে না।",
                "To type by voice with Whisper AI, allow MatraKi to use the microphone.\n\nThe mic only turns on when you tap the keyboard's mic button. The recording is sent to Groq (Whisper AI) to turn it into text, then deleted from the phone. No setup needed."))
            .setPositiveButton(L("অনুমতি দিন", "Allow")) { _, _ -> requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 5) }
            .setNegativeButton(L("এখন না", "Not now")) { _, _ -> done() }
            .setOnCancelListener { done() }
            .show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, L("অনুমতি পাওয়া গেছে। এখন কিবোর্ডের মাইক চাপুন।", "Allowed. Tap the keyboard's mic now."), Toast.LENGTH_LONG).show()
        } else if (!shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO)) {
            // "don't ask again": send the user to the app's permission page
            Toast.makeText(this, L("সেটিংসে «অনুমতি › মাইক্রোফোন» চালু করুন", "Turn on Permissions › Microphone in settings"), Toast.LENGTH_LONG).show()
            try { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
        } else {
            Toast.makeText(this, L("মাইকের অনুমতি ছাড়া Whisper ভয়েস চলবে না", "Whisper voice needs the microphone permission"), Toast.LENGTH_LONG).show()
        }
        done()
    }

    private fun done() { finish(); overridePendingTransition(0, 0) }
}
