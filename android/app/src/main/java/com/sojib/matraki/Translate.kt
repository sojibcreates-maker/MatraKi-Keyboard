package com.sojib.matraki

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Online translation (Google's free gtx endpoint). Network runs on a background thread; the callback comes back on the main thread. */
object Translator {
    const val MAX_CHARS = 1200
    fun hasBangla(s: String) = s.any { it in '\u0980'..'\u09FF' }

    // v3.13: recent translations are kept (no second request for the same text) and HTTP 429 backs off
    private val cache = NetCache<String>(32)
    private val backoff = Backoff()

    fun run(text: String, tl: String, done: (String?, String?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        val ck = tl + "\u0000" + text
        cache.get(ck)?.let { r -> main.post { done(r, null) }; return }
        if (backoff.active()) { main.post { done(null, "অনেক বেশি অনুরোধ হয়েছে, একটু পরে আবার চেষ্টা করুন") }; return }
        Thread {
            var res: String? = null
            var err: String? = null
            var conn: java.net.HttpURLConnection? = null
            try {
                val q = java.net.URLEncoder.encode(text, "UTF-8")
                val url = java.net.URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$tl&dt=t&q=$q")
                conn = url.openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) MatraKi")
                conn.setRequestProperty("Connection", "close")
                val code = conn.responseCode
                when {
                    code == 429 -> { backoff.hit(); err = "অনেক বেশি অনুরোধ হয়েছে, একটু পরে আবার চেষ্টা করুন" }
                    code != 200 -> err = "অনুবাদ করা যায়নি (সার্ভার " + SmartTools.bnDigits(code.toString()) + ")"
                    else -> {
                        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        val arr = org.json.JSONArray(body).optJSONArray(0)
                        val sb = StringBuilder()
                        if (arr != null) for (i in 0 until arr.length()) {
                            val seg = arr.optJSONArray(i) ?: continue
                            if (!seg.isNull(0)) sb.append(seg.optString(0))
                        }
                        res = sb.toString().trim().ifEmpty { null }
                        res?.let { backoff.ok(); cache.put(ck, it) }
                        if (res == null) err = "অনুবাদ পাওয়া যায়নি"
                    }
                }
            } catch (_: java.net.UnknownHostException) { err = "ইন্টারনেট নেই। সংযোগ চালু করে আবার চেষ্টা করুন"
            } catch (_: java.net.SocketTimeoutException) { err = "সংযোগ খুব ধীর, সময় শেষ হয়ে গেছে"
            } catch (_: java.io.IOException) { err = "ইন্টারনেট নেই বা সংযোগে সমস্যা"
            } catch (_: Exception) { err = "অনুবাদ করা যায়নি"
            } finally { try { conn?.disconnect() } catch (_: Exception) {} }
            val r = res; val e = err
            main.post { done(r, e) }
        }.apply { isDaemon = true }.start()
    }
}

/**
 * Translate panel: shows the source (selection or current line), translates it Bangla ⇄ English,
 * and offers «বসান» (replace the source), «কপি» and «বন্ধ».
 */
class TranslatePanel(ctx: Context, th: Theme, height: Int, source: String,
                     onInsert: (String) -> Unit, onCopy: (String) -> Unit, onClose: () -> Unit) : LinearLayout(ctx) {
    private var toEnglish = Translator.hasBangla(source)
    private var req = 0
    private var result: String? = null
    private var loading = false

    init {
        orientation = VERTICAL; setBackgroundColor(th.bg)
        val d = { v: Float -> Ui.dp(ctx, v) }
        val src = if (source.length > Translator.MAX_CHARS) source.take(Translator.MAX_CHARS) else source
        val headH = d(44f)
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(4f), 0, d(8f), 0) }
        head.addView(Ui.icon(ctx, R.drawable.lc_chevron_left, th.text) { onClose() }, LayoutParams(d(44f), headH))
        head.addView(TextView(ctx).apply {
            text = "অনুবাদ"; setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); typeface = Ui.bangla ?: Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER_VERTICAL
        }, LayoutParams(0, headH, 1f))
        val dir = TextView(ctx).apply {
            setTextColor(th.accent); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); typeface = Ui.bangla; gravity = Gravity.CENTER
            background = Ui.bgStroke((th.accent and 0x00FFFFFF) or 0x1F000000, d(16f).toFloat(), th.accent, d(1f)); setPadding(d(12f), 0, d(12f), 0)
            isClickable = true
        }
        head.addView(dir, LayoutParams(LayoutParams.WRAP_CONTENT, d(32f)))
        addView(head, LayoutParams(-1, headH))

        val srcTv = TextView(ctx).apply {
            text = src.replace('\n', ' '); setTextColor(th.hint); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); typeface = Ui.bangla
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            background = Ui.bg(th.special, d(12f).toFloat()); setPadding(d(12f), d(8f), d(12f), d(8f))
        }
        addView(srcTv, LayoutParams(-1, -2).apply { setMargins(d(10f), 0, d(10f), d(6f)) })

        val resTv = TextView(ctx).apply {
            setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f); typeface = Ui.bangla; setTextIsSelectable(false)
            setPadding(d(14f), d(10f), d(14f), d(10f)); setLineSpacing(0f, 1.12f)
        }
        val sv = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false; addView(resTv)
            background = Ui.bgStroke(th.key, d(14f).toFloat(), th.border, d(1f))
        }
        addView(sv, LayoutParams(-1, 0, 1f).apply { setMargins(d(10f), 0, d(10f), d(6f)) })

        val bottom = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(6f), 0, d(6f), d(6f)) }
        val r = d(12f).toFloat()
        val insertBtn = Ui.chip(ctx, "বসান", th, 15f, true).apply { background = Ui.bg(th.accent, r); setTextColor(th.accentText) }
        val copyBtn = Ui.chip(ctx, "কপি", th, 15f).apply { background = Ui.bg(th.special, r) }
        val closeBtn = Ui.chip(ctx, "বন্ধ", th, 15f).apply { background = Ui.bg(th.special, r); setOnClickListener { onClose() } }
        bottom.addView(insertBtn, LayoutParams(0, d(42f), 1.4f).apply { setMargins(d(4f), 0, d(4f), 0) })
        bottom.addView(copyBtn, LayoutParams(0, d(42f), 1f).apply { setMargins(d(4f), 0, d(4f), 0) })
        bottom.addView(closeBtn, LayoutParams(0, d(42f), 1f).apply { setMargins(d(4f), 0, d(4f), 0) })
        addView(bottom, LayoutParams(-1, -2))

        fun setButtons(on: Boolean) { insertBtn.alpha = if (on) 1f else 0.45f; copyBtn.alpha = if (on) 1f else 0.45f }
        fun go() {
            val id = ++req
            result = null; loading = true; setButtons(false)
            dir.text = if (toEnglish) "বাংলা → English  ⇄" else "English → বাংলা  ⇄"
            resTv.setTextColor(th.hint); resTv.text = "অনুবাদ হচ্ছে…"
            Translator.run(src, if (toEnglish) "en" else "bn") { out, err ->
                if (id != req) return@run
                loading = false
                if (out != null) {
                    result = out; resTv.setTextColor(th.text); resTv.text = out; setButtons(true)
                } else {
                    resTv.setTextColor(th.accent); resTv.text = (err ?: "অনুবাদ করা যায়নি") + "\n\nআবার চেষ্টা করতে এখানে চাপুন"
                }
            }
        }
        resTv.setOnClickListener { if (result == null && !loading) go() }
        dir.setOnClickListener { toEnglish = !toEnglish; go() }
        insertBtn.setOnClickListener { result?.let(onInsert) }
        copyBtn.setOnClickListener { result?.let(onCopy) }
        go()
    }
}
