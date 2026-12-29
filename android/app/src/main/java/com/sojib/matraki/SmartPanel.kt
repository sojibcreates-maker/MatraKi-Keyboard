package com.sojib.matraki

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * v3.12 «লেখার টুলস» panel (opened from the toolbar's translate button). Converts the selection, the current line or
 * the clipboard and puts the result back:
 *  • অনুবাদ বাংলা ⇄ English (online, Google; off in incognito or when translation is turned off)
 *  • বিজয় → ইউনিকোড and ইউনিকোড → বিজয় (offline)
 *  • সাধু → চলিত and চলিত → সাধু (offline)
 *  • v3.21 «রিরাইট»: AI rewrite of the selection / text before the cursor in six styles ([RewriteView], online, Groq;
 *    off in private mode and password fields)
 * Quick row: today's date in Bangla with the Bangabda date, and ১২৩ ⇄ 123 (flips the digits of the source and the
 * keyboard's Bangla-digit setting).
 */
class SmartPanel(ctx: Context, private val th: Theme, height: Int, private val en: Boolean,
                 private val selection: String?, private val line: String, private val clip: String?,
                 private val onlineBlock: String?,
                 private val onInsert: (out: String, fromClip: Boolean, src: String) -> Unit,
                 private val onCopy: (String) -> Unit,
                 private val onQuick: (String) -> Unit,
                 private val onClose: () -> Unit,
                 private val before: String = "",
                 private val rewriteBlock: String? = null,
                 rewriteMode: String = "polite",
                 private val saveRewriteMode: (String) -> Unit = {},
                 private val rewriter: (Rewrite.Mode, String, (String?, String?) -> Unit) -> Unit = { _, _, cb -> cb(null, null) },
                 private val onRewriteInsert: (out: String, fromSel: Boolean, src: String) -> Unit = { _, _, _ -> },
                 /** v4.1: the toolbar's «এআই রিরাইট» opens straight on the rewrite tab */
                 startRewrite: Boolean = false) : LinearLayout(ctx) {

    enum class M { TRANSLATE, REWRITE, B2U, U2B, S2C, C2S }
    private fun L(bn: String, e: String) = if (en) e else bn
    private val labels = mapOf(
        M.TRANSLATE to L("অনুবাদ", "Translate"), M.REWRITE to L("রিরাইট", "Rewrite"), M.B2U to L("বিজয় › ইউনিকোড", "Bijoy → Unicode"), M.U2B to L("ইউনিকোড › বিজয়", "Unicode → Bijoy"),
        M.S2C to L("সাধু › চলিত", "Sadhu → Cholit"), M.C2S to L("চলিত › সাধু", "Cholit → Sadhu"))

    private var fromClip = false
    private var src = ""
    private var mode = M.TRANSLATE
    private var toEnglish = true
    private var req = 0
    private var result: String? = null
    private val tabs = LinkedHashMap<M, TextView>()
    private val srcTv: TextView
    private val resTv: TextView
    private val dirTv: TextView
    private val insertBtn: TextView
    private val copyBtn: TextView
    private val clipChip: TextView
    private val classic: LinearLayout
    private val rw: RewriteView
    private val rst = RewriteState()
    private var rreq = 0

    init {
        orientation = VERTICAL; setBackgroundColor(th.bg)
        val d = { v: Float -> Ui.dp(ctx, v) }
        // source: selection, else the current line, else a Bijoy-looking clipboard
        src = when {
            !selection.isNullOrBlank() -> selection
            line.isNotBlank() -> line
            !clip.isNullOrBlank() -> { fromClip = true; clip }
            else -> ""
        }.take(Translator.MAX_CHARS * 4)
        if (selection.isNullOrBlank() && !clip.isNullOrBlank() && Bijoy.looksBijoy(clip) && !Bijoy.looksBijoy(line)) { src = clip.take(Translator.MAX_CHARS * 4); fromClip = true }
        mode = when {
            Bijoy.looksBijoy(src) -> M.B2U
            SadhuCholit.looksSadhu(src) -> M.S2C
            onlineBlock == null -> M.TRANSLATE
            Translator.hasBangla(src) -> M.U2B
            else -> M.B2U
        }
        toEnglish = Translator.hasBangla(src)

        val headH = d(42f)
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(2f), 0, d(6f), 0) }
        head.addView(Ui.icon(ctx, R.drawable.lc_chevron_left, th.text) { onClose() }, LayoutParams(d(40f), headH))
        val tabRow = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        for (m in M.values()) {
            val t = Ui.chip(ctx, labels[m]!!, th, 13.5f).apply { setPadding(d(11f), 0, d(11f), 0); setOnClickListener { select(m) } }
            tabs[m] = t
            tabRow.addView(t, LayoutParams(LayoutParams.WRAP_CONTENT, d(32f)).apply { setMargins(d(3f), 0, d(3f), 0) })
        }
        head.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(tabRow) }, LayoutParams(0, headH, 1f))
        addView(head, LayoutParams(-1, headH))
        classic = LinearLayout(ctx).apply { orientation = VERTICAL }
        rst.mode = Rewrite.mode(rewriteMode)
        rw = RewriteView(ctx, th, rst, en) { a -> rewriteAct(a) }
        val body = android.widget.FrameLayout(ctx)
        body.addView(classic, android.widget.FrameLayout.LayoutParams(-1, -1))
        body.addView(rw, android.widget.FrameLayout.LayoutParams(-1, -1))
        rw.visibility = GONE
        addView(body, LayoutParams(-1, 0, 1f))

        val srcRow = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        srcTv = TextView(ctx).apply {
            setTextColor(th.hint); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); typeface = Ui.bangla
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            background = Ui.bg(th.special, d(12f).toFloat()); setPadding(d(12f), d(7f), d(12f), d(7f))
        }
        srcRow.addView(srcTv, LayoutParams(0, -2, 1f))
        clipChip = Ui.chip(ctx, L("ক্লিপবোর্ড", "Clipboard"), th, 12.5f).apply {
            background = Ui.bgStroke(th.special, d(14f).toFloat(), th.border, d(1f)); setPadding(d(10f), 0, d(10f), 0)
            setOnClickListener { toggleClip() }
            visibility = if (clip.isNullOrBlank()) GONE else VISIBLE
        }
        srcRow.addView(clipChip, LayoutParams(LayoutParams.WRAP_CONTENT, d(30f)).apply { leftMargin = d(6f) })
        classic.addView(srcRow, LayoutParams(-1, -2).apply { setMargins(d(10f), 0, d(10f), d(5f)) })

        resTv = TextView(ctx).apply {
            setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f); typeface = Ui.bangla
            setPadding(d(14f), d(9f), d(14f), d(9f)); setLineSpacing(0f, 1.12f)
        }
        val sv = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(resTv); background = Ui.bgStroke(th.key, d(14f).toFloat(), th.border, d(1f)) }
        classic.addView(sv, LayoutParams(-1, 0, 1f).apply { setMargins(d(10f), 0, d(10f), d(5f)) })

        // quick tools
        val quick = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(6f), 0, d(6f), d(4f)) }
        dirTv = Ui.chip(ctx, "", th, 13f).apply {
            setTextColor(th.accent); background = Ui.bgStroke((th.accent and 0x00FFFFFF) or 0x1F000000, d(14f).toFloat(), th.accent, d(1f))
            setOnClickListener { toEnglish = !toEnglish; run() }
        }
        quick.addView(dirTv, LayoutParams(LayoutParams.WRAP_CONTENT, d(32f)).apply { setMargins(d(4f), 0, d(4f), 0) })
        for ((label, id) in listOf(L("আজকের তারিখ", "Today's date") to "date", L("বঙ্গাব্দ", "Bangla date") to "bong", L("১২৩ / 123", "১২৩ ⇄ 123") to "digits")) {
            quick.addView(Ui.chip(ctx, label, th, 13f).apply {
                background = Ui.bg(th.special, d(14f).toFloat()); setPadding(d(10f), 0, d(10f), 0)
                setOnClickListener { onQuick(id) }
            }, LayoutParams(LayoutParams.WRAP_CONTENT, d(32f)).apply { setMargins(d(3f), 0, d(3f), 0) })
        }
        classic.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(quick) }, LayoutParams(-1, -2))

        val bottom = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(d(6f), 0, d(6f), d(6f)) }
        val r = d(12f).toFloat()
        insertBtn = Ui.chip(ctx, L("বসান", "Insert"), th, 15f, true).apply { background = Ui.bg(th.accent, r); setTextColor(th.accentText) }
        copyBtn = Ui.chip(ctx, L("কপি", "Copy"), th, 15f).apply { background = Ui.bg(th.special, r) }
        val closeBtn = Ui.chip(ctx, L("বন্ধ", "Close"), th, 15f).apply { background = Ui.bg(th.special, r); setOnClickListener { onClose() } }
        bottom.addView(insertBtn, LayoutParams(0, d(40f), 1.4f).apply { setMargins(d(4f), 0, d(4f), 0) })
        bottom.addView(copyBtn, LayoutParams(0, d(40f), 1f).apply { setMargins(d(4f), 0, d(4f), 0) })
        bottom.addView(closeBtn, LayoutParams(0, d(40f), 1f).apply { setMargins(d(4f), 0, d(4f), 0) })
        classic.addView(bottom, LayoutParams(-1, -2))

        insertBtn.setOnClickListener { result?.let { onInsert(it, fromClip, src) } }
        copyBtn.setOnClickListener { result?.let(onCopy) }
        resTv.setOnClickListener { if (result == null && mode == M.TRANSLATE) run() }
        layoutParams = LayoutParams(-1, height)
        if (startRewrite) mode = M.REWRITE
        select(mode)
    }

    private fun toggleClip() {
        if (clip.isNullOrBlank()) return
        if (fromClip) { fromClip = false; src = (selection?.takeIf { it.isNotBlank() } ?: line).take(Translator.MAX_CHARS * 4) }
        else { fromClip = true; src = clip.take(Translator.MAX_CHARS * 4) }
        toEnglish = Translator.hasBangla(src)
        run()
    }

    /** v3.21 «রিরাইট»: (re)runs the rewrite of the source in the chosen style. */
    private fun rewriteRun() {
        val (src, sel) = Rewrite.source(selection, before)
        rst.source = src; rst.fromSel = sel; rst.scroll = 0f; rst.result = null
        val id = ++rreq
        when {
            rewriteBlock != null -> { rst.status = 4; rst.message = rewriteBlock }
            src.isBlank() -> rst.status = 0
            else -> {
                rst.status = 1; rst.message = null
                rewriter(rst.mode, src) { out, err ->
                    if (id != rreq) return@rewriter
                    if (out != null) { rst.status = 2; rst.result = out } else { rst.status = 3; rst.message = err ?: L("রিরাইট করা যায়নি", "Couldn't rewrite") }
                    rw.invalidate()
                }
            }
        }
        rw.invalidate()
    }

    private fun rewriteAct(a: String) {
        when {
            a.startsWith("mode:") -> { val m = Rewrite.mode(a.substringAfter(':')); if (m != rst.mode || rst.status == 3) { rst.mode = m; saveRewriteMode(m.id); rewriteRun() } }
            a == "insert" -> rst.result?.let { if (rst.status == 2) onRewriteInsert(it, rst.fromSel, rst.source) }
            a == "copy" -> rst.result?.let { if (rst.status == 2) onCopy(it) }
            a == "cancel" -> onClose()
            a == "result" -> if (rst.status == 3) rewriteRun()
        }
    }

    private fun select(m: M) {
        mode = m
        classic.visibility = if (m == M.REWRITE) GONE else VISIBLE
        rw.visibility = if (m == M.REWRITE) VISIBLE else GONE
        if (m == M.REWRITE) {
            for ((k, t) in tabs) { val on = k == m; t.background = if (on) Ui.bg(th.accent, Ui.dp(context, 16f).toFloat()) else Ui.bg(th.special, Ui.dp(context, 16f).toFloat()); t.setTextColor(if (on) th.accentText else th.text) }
            rewriteRun(); return
        }
        val d = Ui.dp(context, 16f).toFloat()
        for ((k, t) in tabs) {
            val on = k == m
            t.background = if (on) Ui.bg(th.accent, d) else Ui.bg(th.special, d)
            t.setTextColor(if (on) th.accentText else th.text)
        }
        run()
    }

    private fun setButtons(on: Boolean) { insertBtn.alpha = if (on) 1f else 0.45f; copyBtn.alpha = if (on) 1f else 0.45f }

    private fun run() {
        val id = ++req
        result = null; setButtons(false)
        clipChip.setTextColor(if (fromClip) th.accent else th.text)
        srcTv.text = (if (fromClip) "📋 " else "") + src.replace('\n', ' ').ifEmpty { L("আগে কিছু লিখুন, সিলেক্ট করুন বা কপি করুন", "Type, select or copy some text first") }
        dirTv.visibility = if (mode == M.TRANSLATE) VISIBLE else GONE
        dirTv.text = if (toEnglish) L("বাংলা › English · বদলান", "Bangla → English  ⇄") else L("English › বাংলা · বদলান", "English → Bangla  ⇄")
        if (src.isBlank()) { resTv.setTextColor(th.hint); resTv.text = ""; return }
        when (mode) {
            M.TRANSLATE -> {
                if (onlineBlock != null) { resTv.setTextColor(th.accent); resTv.text = onlineBlock; return }
                resTv.setTextColor(th.hint); resTv.text = L("অনুবাদ হচ্ছে…", "Translating…")
                val text = src.take(Translator.MAX_CHARS)
                Translator.run(text, if (toEnglish) "en" else "bn") { out, err ->
                    if (id != req) return@run
                    if (out != null) { show(out) }
                    else { resTv.setTextColor(th.accent); resTv.text = (err ?: L("অনুবাদ করা যায়নি", "Couldn't translate")) + L("\n\nআবার চেষ্টা করতে এখানে চাপুন", "\n\nTap here to try again") }
                }
            }
            M.B2U -> show(Bijoy.toUnicode(src))
            M.U2B -> show(Bijoy.toBijoy(src))
            M.REWRITE -> {}
            M.S2C -> show(SadhuCholit.toCholit(src))
            M.C2S -> show(SadhuCholit.toSadhu(src))
        }
    }

    private fun show(out: String) {
        result = out
        resTv.setTextColor(th.text); resTv.text = out
        // Bijoy text only looks right in a SutonnyMJ font; show it in monospace so the letters are readable as code
        resTv.typeface = if (mode == M.U2B) Typeface.MONOSPACE else Ui.bangla
        setButtons(out.isNotEmpty())
    }
}
