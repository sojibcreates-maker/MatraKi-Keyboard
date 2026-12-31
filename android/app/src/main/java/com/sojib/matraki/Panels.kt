package com.sojib.matraki

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.*

object EmojiData {
    private var skinSet: Set<String>? = null
    private val tones = listOf("", "\uD83C\uDFFB", "\uD83C\uDFFC", "\uD83C\uDFFD", "\uD83C\uDFFE", "\uD83C\uDFFF")
    /** Apply the chosen skin tone (1-5) to emoji that support it. */
    fun skin(ctx: Context, e: String, tone: Int): String {
        if (tone <= 0 || tone >= tones.size) return e
        val set = skinSet ?: runCatching { ctx.assets.open("emoji_skin.txt").bufferedReader().readLines().map { it.replace("\uFE0F", "") }.toSet() }.getOrDefault(emptySet()).also { skinSet = it }
        val base = e.replace("\uFE0F", "")
        if (base !in set) return e
        val n = Character.charCount(base.codePointAt(0))
        return base.substring(0, n) + tones[tone] + base.substring(n)
    }
    /**
     * v3.14: the emoji panel shows only the most-used emoji, one compact grid (the user's own recent and most-used
     * first). Ranked from Unicode's emoji frequency list, plus everyday Bangladesh picks (🤲 🌙 🕌 🇧🇩 ☕ 🍛).
     * Emoji this phone's font can't draw (newer than its Android version) are left out.
     */
    private const val TOP = "😂 ❤️ 🤣 👍 😭 🙏 😘 🥰 😍 😊 🎉 😁 💕 🥺 😅 🔥 ☺️ 🤦 ♥️ 🤷 🙄 😆 🤗 😉 🎂 🤔 👏 🙂 😳 🥳 😎 👌 💜 😔 💪 ✨ 💖 👀 😋 😏 😢 👉 💗 😩 💯 🌹 💞 🎈 💙 😃 😡 💐 😜 🙈 🤞 😄 🤤 🙌 🤪 ❣️ 😀 💋 💀 👇 💔 😌 💓 🤩 🙃 😬 😱 😴 🤭 😐 🌞 😒 😇 🌸 😈 🎶 ✌️ 🎊 🥵 😞 💚 ☀️ 🖤 💰 😚 👑 🎁 💥 🙋 ☹️ 😑 🥴 👈 💩 ✅ 🤲 🌙 🕌 🇧🇩 ☕ 🍛 🤝 🫶 🥹 🥲 😮 😤 🤬 😪 🤐 🤫 😶 🫠 😵 🤯 😓 😰 😨 👋 ✋ ☝️ 👎 ✊ 💛 🧡 🤍 💘 ⭐ 🌟 ⚡ 🌈 🌺 🌻 🍀 🎵 📚 ✍️ 🏏 ⚽ 🍕 🍰 📸 ✈️ 🏠 💤 ❌ ⚠️ ❓ ❗ 💡 ⏰ 🥀 🦋 🐱"
    @Volatile private var topCache: List<String>? = null
    fun top(): List<String> {
        topCache?.let { return it }
        val probe = Paint()
        val out = TOP.split(' ').filter { it.isNotEmpty() && probe.hasGlyph(it) }.ifEmpty { TOP.split(' ') }
        topCache = out
        return out
    }
    /**
     * v3.15 curated collections (Unicode emoji only: an IME can insert text, not pictures). '+' joins a combo of
     * several emoji that are typed together («💚❤️»). Each part is checked against the phone's emoji font.
     */
    class Collection(val bn: String, val en: String, val items: List<String>)
    private val COLLECTIONS = listOf(
        Triple("মজার", "Funny", "🤣 😂 😹 🤪 😜 😝 🤡 🙃 😏 🤭 🫢 🫣 🤫 🤓 😎 🥸 🤠 👻 💀 ☠️ 👽 🤖 🙈 🙉 🙊 🐒 🦥 🐸 🐔 🍌 💩 🫠 🥴 😵‍💫 🤯 🫥 😬 🤐 🤑 🤥 🧐 🗿 🤌 🫵 👀 🍿 🎭 😂+👌 🤣+💀 👀+🍿 🤡+💀 🫵+😂 🙈+🙈 😎+🔥 🤪+🎉"),
        Triple("অনুভূতি", "Feelings", "🥹 🥺 😢 😭 😔 😞 😟 😕 🙁 ☹️ 😣 😖 😫 😩 😤 😠 😡 🤬 😰 😥 😓 😪 😮‍💨 😶‍🌫️ 🫤 😐 😑 😌 😊 ☺️ 🙂 🤗 🫂 😇 🥲 😮 😲 😳 🤩 🥳 💔 ❤️‍🩹 😔+💔 🥺+👉👈 🥹+🫶 😭+🙏 🤗+💞 😌+✨"),
        Triple("ভালোবাসা", "Love", "❤️ 🧡 💛 💚 💙 💜 🤎 🖤 🤍 🩷 🩵 🩶 💕 💞 💓 💗 💖 💘 💝 💟 ❣️ ❤️‍🔥 😍 🥰 😘 😻 💑 💏 💌 🌹 💐 🫶 🤟 💍 💚+❤️ ❤️+🔥 🥰+💕 😘+💋 🌹+💌 💑+💞 🫶+✨ 💍+💖 💞+🌸"),
        Triple("বাংলাদেশ", "Bangladesh", "🇧🇩 💚+❤️ 🟢+🔴 🇧🇩+❤️ ✊+🇧🇩 🏏+🇧🇩 🌺 🪷 🐅 🐟 🛶 ⛵ 🌾 🥭 🍵 ☕ 🍛 🍚 🥥 🌴 🌧️ ☔ 🏏 ✊ 🫡 🎖️ 🕯️ 🥀 ✍️ 📜 🕌 🌙 🎆 🎇 🎉 🏞️ 🐄 🐐 🦅 🌅 🌾+🛶 🐅+💚"),
        Triple("উৎসব ও ঈদ", "Festivals & Eid", "🌙 ⭐ 🌟 ✨ 🕌 🤲 📿 🪔 🏮 🎁 🎊 🎉 🐄 🐐 🐑 🍬 🍮 🍲 🍖 🥘 🌙+✨ 🤲+🌙 🕌+✨ 🎉+🇧🇩 🪁 🌸 🌼 🥁 🎶"))
    @Volatile private var colCache: List<Collection>? = null
    fun collections(): List<Collection> {
        colCache?.let { return it }
        val probe = Paint()
        val out = COLLECTIONS.map { (bn, en, raw) ->
            Collection(bn, en, raw.split(' ').filter { it.isNotEmpty() }.mapNotNull { e ->
                val parts = e.split('+')
                if (parts.all { probe.hasGlyph(it) }) parts.joinToString("") else null
            }.ifEmpty { raw.split(' ').filter { it.isNotEmpty() && !it.contains('+') } })
        }
        colCache = out
        return out
    }
    /** Off the main thread when the keyboard starts, so the panel opens instantly. */
    fun warm(ctx: Context) { top(); collections(); skin(ctx, "👋", 1) }
}

/**
 * Emoji grid: one canvas (v3.14: a single untitled section of top emoji; titled sections still supported).
 * Only the rows inside the visible clip are drawn; the touched cell is highlighted.
 */
class EmojiGrid(ctx: Context, private val onPick: (String) -> Unit) : View(ctx) {
    /** v3.15: a sideways swipe across the grid (+1 = next collection, -1 = previous) */
    var onSwipe: ((Int) -> Unit)? = null
    class Section(val title: String, val items: List<String>)
    var sections: List<Section> = emptyList(); set(v) { field = v; requestLayout(); invalidate() }
    /** v3.10 API kept: a single untitled section. */
    var items: List<String>
        get() = sections.flatMap { it.items }
        set(v) { sections = listOf(Section("", v)) }
    var textColor = 0xFF000000.toInt()
    var headerColor = 0xFF96988F.toInt()
    var pressColor = 0x22FFFFFF
    var headerFace: Typeface? = null
    private val cols = 8
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val bgp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = android.graphics.Rect()
    private val cellRect = RectF()
    private val headerH = Ui.dp(ctx, 30f).toFloat()
    private var tops = FloatArray(0)      // y of each section's header
    private val cell get() = width / cols.toFloat()

    private fun layoutTops(w: Int): Float {
        val c = w / cols.toFloat(); var y = 0f
        tops = FloatArray(sections.size)
        sections.forEachIndexed { i, s -> tops[i] = y; y += (if (s.title.isEmpty()) 0f else headerH) + ((s.items.size + cols - 1) / cols) * c }
        return y
    }
    /** Top of section [i] in this view's coordinates (for the category tabs). */
    fun sectionTop(i: Int): Int = tops.getOrNull(i)?.toInt() ?: 0
    /** Section shown at scroll position [y]. */
    fun sectionAt(y: Int): Int { var r = 0; for (i in tops.indices) if (tops[i] <= y + 2) r = i; return r }

    override fun onMeasure(w: Int, h: Int) {
        val W = MeasureSpec.getSize(w)
        setMeasuredDimension(W, layoutTops(W).toInt().coerceAtLeast(1))
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutTops(w) }

    override fun onDraw(c: Canvas) {
        if (!c.getClipBounds(clip)) clip.set(0, 0, width, height)
        val ce = cell
        p.textSize = ce * 0.62f; p.color = textColor
        hp.textSize = Ui.dp(context, 13f).toFloat(); hp.color = headerColor; hp.typeface = headerFace
        val base = -(p.descent() + p.ascent()) / 2
        for ((si, s) in sections.withIndex()) {
            var y = tops.getOrElse(si) { 0f }
            val hh = if (s.title.isEmpty()) 0f else headerH
            val rows = (s.items.size + cols - 1) / cols
            if (y > clip.bottom) break
            if (y + hh + rows * ce < clip.top) continue
            if (hh > 0) c.drawText(s.title, Ui.dp(context, 12f).toFloat(), y + hh * 0.68f, hp)
            y += hh
            val r0 = ((clip.top - y) / ce).toInt().coerceAtLeast(0)
            val r1 = minOf(rows - 1, ((clip.bottom - y) / ce).toInt())
            for (r in r0..r1) for (col in 0 until cols) {
                val i = r * cols + col; if (i >= s.items.size) break
                val cx = col * ce + ce / 2; val cy = y + r * ce + ce / 2
                if (si == downSec && i == downIdx) {
                    bgp.color = pressColor; cellRect.set(cx - ce * 0.46f, cy - ce * 0.46f, cx + ce * 0.46f, cy + ce * 0.46f)
                    c.drawRoundRect(cellRect, ce * 0.2f, ce * 0.2f, bgp)
                }
                val e = s.items[i]
                if (e.length > 4) {
                    // v3.15 combos (two or three emoji) shrink to fit their cell
                    val full = ce * 0.62f; val wd = p.measureText(e)
                    if (wd > ce * 0.92f) p.textSize = full * ce * 0.92f / wd
                    c.drawText(e, cx, cy - (p.descent() + p.ascent()) / 2, p)
                    p.textSize = full
                } else c.drawText(e, cx, cy + base, p)
            }
        }
    }

    private var dx = 0f; private var dy = 0f
    private var downSec = -1; private var downIdx = -1
    private fun hit(x: Float, y: Float): Pair<Int, Int>? {
        val ce = cell
        for (si in sections.indices.reversed()) {
            val t = tops.getOrElse(si) { 0f }
            if (y < t) continue
            val s = sections[si]; val yy = y - t - (if (s.title.isEmpty()) 0f else headerH)
            if (yy < 0) return null
            val i = (yy / ce).toInt() * cols + (x / ce).toInt().coerceIn(0, cols - 1)
            return if (i < s.items.size) si to i else null
        }
        return null
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dx = e.x; dy = e.y; hit(e.x, e.y)?.let { downSec = it.first; downIdx = it.second; invalidate() } }
            MotionEvent.ACTION_MOVE -> if (downSec >= 0 && (kotlin.math.abs(e.y - dy) > cell / 3 || kotlin.math.abs(e.x - dx) > cell / 3)) { downSec = -1; invalidate() }
            MotionEvent.ACTION_UP -> {
                if (downSec >= 0 && kotlin.math.abs(e.y - dy) < cell / 3 && kotlin.math.abs(e.x - dx) < cell / 3)
                    sections.getOrNull(downSec)?.items?.getOrNull(downIdx)?.let(onPick)
                else {
                    val mx = e.x - dx; val my = e.y - dy
                    if (kotlin.math.abs(mx) > cell * 1.4f && kotlin.math.abs(mx) > kotlin.math.abs(my) * 2f) onSwipe?.invoke(if (mx < 0) 1 else -1)
                }
                if (downSec >= 0) { downSec = -1; invalidate() }
            }
            MotionEvent.ACTION_CANCEL -> if (downSec >= 0) { downSec = -1; invalidate() }
        }
        return true
    }
}

object Ui {
    var bangla: Typeface? = null
    private val fonts = HashMap<String, Typeface?>()
    val bnFonts = linkedMapOf("tiro" to "TiroBangla.ttf", "hind" to "HindSiliguri-Medium.ttf", "atma" to "Atma-Medium.ttf", "mina" to "Mina-Regular.ttf", "galada" to "Galada-Regular.ttf")
    fun bnFont(ctx: Context, name: String): Typeface? = fonts.getOrPut(name) {
        runCatching { Typeface.createFromAsset(ctx.assets, "fonts/" + (bnFonts[name] ?: bnFonts["tiro"]!!)) }.getOrNull()
    }
    fun dp(ctx: Context, v: Float) = (v * ctx.resources.displayMetrics.density).toInt()
    fun bg(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }
    fun bgStroke(color: Int, radius: Float, strokeColor: Int, w: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius; setStroke(w, strokeColor) }
    fun chip(ctx: Context, t: String, th: Theme, size: Float = 16f, bold: Boolean = false): TextView = TextView(ctx).apply {
        text = t; setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, size); gravity = Gravity.CENTER
        typeface = if (bangla != null && t.any { it in '\u0980'..'\u09FF' }) bangla else if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        setPadding(dp(ctx, 12f), 0, dp(ctx, 12f), 0); isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
        isClickable = true
    }
    fun icon(ctx: Context, res: Int, tint: Int, onClick: () -> Unit): ImageView = ImageView(ctx).apply {
        setImageResource(res); setColorFilter(tint); scaleType = ImageView.ScaleType.CENTER
        isClickable = true; setOnClickListener { onClick() }
        val out = android.util.TypedValue(); ctx.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true)
        if (out.resourceId != 0) setBackgroundResource(out.resourceId)
    }
}

/**
 * v3.16: hands a per-gesture resource back exactly once. Pure Kotlin (unit-tested on the JVM, see V316Test): the
 * caller clears its own reference first, so a nested call made while releasing (a cancel delivered during the
 * callback) finds nothing left to release.
 */
object GestureOnce {
    inline fun <T> release(t: T?, recycle: (T) -> Unit): Boolean { if (t == null) return false; recycle(t); return true }
}

/**
 * Row of emoji above the keys (the user's most-used first). v3.15: the row scrolls sideways with a smooth fling, so
 * many more emoji are one swipe away; the ⋯ cell stays pinned on the right and opens the full emoji panel. Cells keep
 * the width set by «কয়টা ইমোজি দেখাবে»; only the visible cells are drawn and onDraw allocates nothing.
 */
class EmojiStrip(ctx: Context, private val th: Theme, private val hRow: Int, private val onPick: (String) -> Unit,
                 private val onMore: () -> Unit) : View(ctx) {
    private var items: List<String> = emptyList()
    private var visible = 9
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pressed = -1
    private val pr = RectF()
    private var pos = 0f
    private val scroller = android.widget.OverScroller(ctx)
    private var vt: android.view.VelocityTracker? = null
    private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
    private val minFling = android.view.ViewConfiguration.get(ctx).scaledMinimumFlingVelocity
    private val maxFling = android.view.ViewConfiguration.get(ctx).scaledMaximumFlingVelocity
    private var downX = 0f; private var lastX = 0f; private var dragging = false
    /** [l] = emoji in order; [shown] = how many fit in the width before scrolling. */
    fun setEmoji(l: List<String>, shown: Int = visible) {
        val v = shown.coerceIn(4, 16)
        if (l != items || v != visible) { items = l; visible = v; pos = pos.coerceIn(0f, maxPos()); invalidate() }
    }
    private val cw get() = if (width > 0) width / (visible + 1f) else 1f
    private fun area() = width - cw
    private fun maxPos() = maxOf(0f, items.size * cw - area())
    override fun onDraw(c: Canvas) {
        c.drawColor(th.bg)
        val cw = cw; val cy = height / 2f; val area = area()
        p.textSize = height * 0.55f
        val base = -(p.descent() + p.ascent()) / 2
        c.save(); c.clipRect(0f, 0f, area, height.toFloat())
        val first = (pos / cw).toInt().coerceAtLeast(0); val last = minOf(items.size - 1, ((pos + area) / cw).toInt())
        for (i in first..last) {
            val x = i * cw - pos
            if (i == pressed) { dot.color = th.keyPressed; pr.set(x + 4, 4f, x + cw - 4, height - 4f); c.drawRoundRect(pr, height / 2f, height / 2f, dot) }
            val e = items[i]
            if (e.length > 4) {
                val full = p.textSize; val wd = p.measureText(e)
                if (wd > cw * 0.94f) p.textSize = full * cw * 0.94f / wd
                c.drawText(e, x + cw / 2, cy - (p.descent() + p.ascent()) / 2, p); p.textSize = full
            } else c.drawText(e, x + cw / 2, cy + base, p)
        }
        c.restore()
        // pinned ⋯ cell (a hairline marks where the scrolling row ends)
        if (pos < maxPos() - 1f) { dot.color = th.border; c.drawRect(area - 1f, height * 0.25f, area, height * 0.75f, dot) }
        if (pressed == MORE) { dot.color = th.keyPressed; pr.set(area + 4, 4f, width - 4f, height - 4f); c.drawRoundRect(pr, height / 2f, height / 2f, dot) }
        dot.color = th.hint; val mx = area + cw / 2; val r = height * 0.045f
        for (k in -1..1) c.drawCircle(mx + k * r * 3.2f, cy, r, dot)
    }
    override fun computeScroll() {
        if (scroller.computeScrollOffset()) { pos = scroller.currX.toFloat().coerceIn(0f, maxPos()); postInvalidateOnAnimation() }
    }
    private fun cellAt(x: Float): Int = if (x >= area()) MORE else ((x + pos) / cw).toInt().let { if (it < items.size) it else -1 }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val v = vt ?: android.view.VelocityTracker.obtain().also { vt = it }
        v.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!scroller.isFinished) { scroller.forceFinished(true); pressed = -1 } else pressed = cellAt(e.x)
                downX = e.x; lastX = e.x; dragging = false; parent?.requestDisallowInterceptTouchEvent(true); invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && kotlin.math.abs(e.x - downX) > slop && pressed != MORE && maxPos() > 0f) { dragging = true; pressed = -1 }
                if (dragging) { pos = (pos - (e.x - lastX)).coerceIn(0f, maxPos()); invalidate() }
                lastX = e.x
            }
            MotionEvent.ACTION_UP -> {
                var pick = -1
                if (dragging) {
                    v.computeCurrentVelocity(1000, maxFling.toFloat())
                    val vx = v.xVelocity
                    if (kotlin.math.abs(vx) > minFling) { scroller.fling(pos.toInt(), 0, -vx.toInt(), 0, 0, maxPos().toInt(), 0, 0); postInvalidateOnAnimation() }
                } else {
                    val i = cellAt(e.x)
                    if (i == pressed && (i == MORE || i >= 0)) pick = i
                }
                // v3.16 crash fix: finish this gesture (velocity tracker returned exactly once) BEFORE acting on the
                // tap. The ⋯ cell opens the emoji panel, which removes this row from the window in the middle of
                // the touch dispatch; Android then sends this view an ACTION_CANCEL, and the old code recycled the
                // tracker there and again here ("Already in the pool!"), which killed the keyboard.
                pressed = -1; dragging = false; invalidate(); releaseTracker()
                if (pick == MORE) post { onMore() } else if (pick >= 0) { val em = items.getOrNull(pick); if (em != null) onPick(em) }
            }
            MotionEvent.ACTION_CANCEL -> { pressed = -1; dragging = false; invalidate(); releaseTracker() }
        }
        return true
    }
    /** Returns the velocity tracker to its pool at most once per gesture (safe to call again, e.g. from a cancel). */
    private fun releaseTracker() { val t = vt ?: return; vt = null; GestureOnce.release(t) { it.recycle() } }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); scroller.forceFinished(true); pressed = -1; dragging = false; releaseTracker() }
    companion object { private const val MORE = -2 }
}

/** Candidate strip / toolbar on top of the keyboard (Onyx pill style). */
class CandidateBar(private val ctx: Context, private val th: Theme, private val hBar: Int,
                   private val onPick: (Int, String) -> Unit, private val onTool: (String) -> Unit,
                   private val onRemove: (Int, String) -> Unit, private val showLogo: Boolean = true) : LinearLayout(ctx) {
    private val logoW = if (showLogo) Ui.dp(ctx, 42f) else 0
    private val menuBtn = Ui.icon(ctx, R.drawable.lc_layout_grid, th.accent) { toggle() }
    private val scroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
    private val list = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private var toolsShown = false
    private var lastWords: List<String> = emptyList()
    private var lastDefault = -1
    /** v3.21 private mode: a small lock on the logo (or on the menu button when the logo is hidden); no new toolbar icon */
    private val lock = LockBadge(ctx, th.accent, AppTheme.ensure(th.accentText, intArrayOf(th.accent), 4.5)).apply { visibility = GONE }
    var incognito = false; set(v) { field = v; lock.visibility = if (v) VISIBLE else GONE; contentDescription = if (v) "MatraKi · private" else null }
    /** v3.12: width the bar lays its chips out for (the floating keyboard is narrower than the screen); 0 = screen width */
    var availW = 0
    private val screenW get() = if (availW > 0) availW else resources.displayMetrics.widthPixels
    // (declared before init: init calls showTools(), which reads them)
    /** v4.1: the user's toolbar shortcuts ([ToolbarTools], at most 6); a last «সব টুল» button opens the rest. */
    var toolIds: List<String> = ToolbarTools.DEFAULT
    /** v4.3 «আনডু বোতাম»: an undo button before ▦ (hold it for redo) when undo isn't already one of the shortcuts. */
    var undoButton = false
    /** v4.1 «টুলবার আউটলাইন কানেক্টর» ([RimFx], OFF = none) and the phone's animator scale. */
    var rim = RimFx.OFF; set(v) { field = v; invalidate() }
    var animScale = 1f
    private val rimPainter = RimPainter(resources.displayMetrics.density)
    private val rimT0 = android.os.SystemClock.uptimeMillis()
    /** v4.5 «লোগো এনিমেশন»: the animated logo (null when the logo is hidden) */
    private var logoView: ToolbarLogoView? = null
    /** v4.5: [allowed] = [LogoLoop.allowed]; [running] = the keyboard is on screen. Cheap to call often. */
    fun logoAnim(allowed: Boolean, running: Boolean) { logoView?.let { it.allowed = allowed; it.running = running } }
    val logoAnimating: Boolean get() = logoView?.let { it.allowed && it.running } ?: false

    init {
        orientation = HORIZONTAL; setBackgroundColor(th.strip); gravity = Gravity.CENTER_VERTICAL
        if (showLogo) {
            // MatraKi brand mark on the left edge (decorative, not clickable); v4.5: loops the shapla logo animation
            val logo = ToolbarLogoView(ctx).apply {
                setImageResource(R.drawable.logo); scaleType = ImageView.ScaleType.FIT_CENTER
                val p = Ui.dp(ctx, 7f); setPadding(Ui.dp(ctx, 9f), p, Ui.dp(ctx, 3f), p)
                contentDescription = "MatraKi"; isClickable = false; isFocusable = false
            }
            logoView = logo
            val lf = FrameLayout(ctx)
            lf.addView(logo, FrameLayout.LayoutParams(logoW, hBar))
            val ls = Ui.dp(ctx, 15f)
            lf.addView(lock, FrameLayout.LayoutParams(ls, ls, Gravity.BOTTOM or Gravity.END).apply { bottomMargin = Ui.dp(ctx, 6f); rightMargin = Ui.dp(ctx, 1f) })
            addView(lf, LayoutParams(logoW, hBar))
            addView(menuBtn, LayoutParams(Ui.dp(ctx, 46f), hBar))
        } else {
            val mf = FrameLayout(ctx)
            mf.addView(menuBtn, FrameLayout.LayoutParams(Ui.dp(ctx, 46f), hBar))
            val ls = Ui.dp(ctx, 14f)
            mf.addView(lock, FrameLayout.LayoutParams(ls, ls, Gravity.BOTTOM or Gravity.END).apply { bottomMargin = Ui.dp(ctx, 7f); rightMargin = Ui.dp(ctx, 4f) })
            addView(mf, LayoutParams(Ui.dp(ctx, 46f), hBar))
        }
        scroll.addView(list, LayoutParams(LayoutParams.WRAP_CONTENT, hBar))
        addView(scroll, LayoutParams(0, hBar, 1f))
        showTools()
    }

    private fun toggle() { if (toolsShown && lastWords.isNotEmpty()) showCandidates(lastWords, lastDefault) else showTools() }

    // v3.11: chips are reused (no new views per keystroke); the first three share the visible width
    // (Gboard style) and the rest, up to 8+ candidates, scroll horizontally.
    private val pool = ArrayList<TextView>()
    private val downWord = HashMap<Int, String?>()
    private val defBg by lazy { Ui.bg(th.accent, hBar / 2f) }
    private fun chipAt(i: Int): TextView {
        while (pool.size <= i) {
            val k = pool.size
            pool.add(Ui.chip(ctx, "", th, 17f).apply {
                // v4.0: the word under the finger is remembered at touch-down, so a strip that is refreshed by the
                // suggestion worker while the finger is down still commits the word the user saw and tapped
                setOnTouchListener { _, e -> if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) downWord[k] = lastWords.getOrNull(k); false }
                setOnClickListener { (downWord[k] ?: lastWords.getOrNull(k))?.let { onPick(k, it) }; downWord.remove(k) }
                setOnLongClickListener { v ->
                    val w = downWord[k] ?: lastWords.getOrNull(k) ?: return@setOnLongClickListener false
                    downWord.remove(k)
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    onRemove(k, w); true
                }
            })
        }
        return pool[i]
    }

    /** v4.2 special chips («আমার তথ্য», e-mail domain, «=» answer): an outlined accent chip with the type's icon. */
    private val xBg by lazy { Ui.bgStroke((th.accent and 0x00FFFFFF) or 0x1F000000, hBar / 2f, (th.accent and 0x00FFFFFF) or 0xCC000000.toInt(), Ui.dp(ctx, 1.2f)) }
    private val xIcons = arrayOfNulls<android.graphics.drawable.Drawable>(8)
    private fun xIcon(kind: Int): android.graphics.drawable.Drawable? {
        if (kind !in 1..7) return null
        xIcons[kind]?.let { return it }
        val res = when (kind) { 1 -> R.drawable.lc_user; 2 -> R.drawable.lc_phone; 3 -> R.drawable.lc_mail; 4 -> R.drawable.lc_map_pin; 5 -> R.drawable.lc_mail; 6 -> R.drawable.lc_calculator; else -> R.drawable.lc_clock }
        val dr = runCatching { ctx.getDrawable(res)?.mutate() }.getOrNull() ?: return null
        dr.setTint(th.accent); val sz = Ui.dp(ctx, 16f); dr.setBounds(0, 0, sz, sz)
        xIcons[kind] = dr; return dr
    }
    /** Kinds of the chips last shown (0 = a normal word), so a tap or a screenshot can tell them apart. */
    var lastKinds: IntArray? = null; private set

    fun showCandidates(words: List<String>, default: Int, kinds: IntArray? = null) {
        lastWords = words; lastDefault = default; lastKinds = kinds
        if (words.isEmpty()) { showTools(); return }
        toolsShown = false; menuBtn.setImageResource(R.drawable.lc_layout_grid)
        list.removeAllViews()
        val pad = Ui.dp(ctx, 6f)
        val avail = screenW - Ui.dp(ctx, 46f) - logoW
        val third = avail / 3 - pad
        words.forEachIndexed { i, w ->
            val tv = chipAt(i)
            val t = w.replace('\n', ' ').let { if (it.length > 28) it.take(26) + "…" else it }
            tv.text = t
            tv.typeface = if (Ui.bangla != null && t.any { it in '\u0980'..'\u09FF' }) Ui.bangla else if (i == default) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            val kind = kinds?.getOrNull(i) ?: 0
            if (kind > 0) {
                // the type's icon as an image span in front of the (already shortened) text; Tiro for Bangla and Latin alike
                tv.setTextColor(th.text); tv.background = xBg; tv.ellipsize = null
                tv.typeface = Ui.bangla ?: ClipPanel.tiroFace(ctx)
                val ic = xIcon(kind)
                tv.text = if (ic != null) android.text.SpannableString("\u2002 $t").apply { setSpan(android.text.style.ImageSpan(ic, android.text.style.DynamicDrawableSpan.ALIGN_BOTTOM), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) } else t
            } else {
                tv.ellipsize = android.text.TextUtils.TruncateAt.END
                if (i == default) { tv.setTextColor(th.accentText); tv.background = defBg } else { tv.setTextColor(th.text); tv.background = null }
            }
            tv.minWidth = if (words.size <= 3) avail / words.size - pad else third
            tv.minimumWidth = tv.minWidth
            list.addView(tv, LayoutParams(LayoutParams.WRAP_CONTENT, hBar - pad * 2).apply { setMargins(pad / 2, pad, pad / 2, pad) })
        }
        scroll.scrollTo(0, 0)
    }

    var fancyOn = false
    override fun dispatchDraw(c: android.graphics.Canvas) {
        super.dispatchDraw(c)
        if (rim != RimFx.OFF && rimPainter.draw(c, width.toFloat(), height.toFloat(), rim, android.os.SystemClock.uptimeMillis() - rimT0, animScale))
            postInvalidateDelayed(RimFx.FRAME_MS)
    }
    fun showTools() {
        toolsShown = true; menuBtn.setImageResource(R.drawable.lc_chevron_left)
        list.removeAllViews()
        val ids = if (undoButton && "undo" !in toolIds) toolIds + "undo" else toolIds
        val tools = ids.map { ToolIcons.res(it) to it } + (R.drawable.lc_layout_grid to "more")
        // spread evenly so every tool fits on screen without scrolling
        val cell = maxOf(Ui.dp(ctx, 34f), (screenW - Ui.dp(ctx, 46f) - logoW) / tools.size)
        val dot = minOf(Ui.dp(ctx, 36f), cell - Ui.dp(ctx, 2f))
        tools.forEach { (res, id) ->
            val active = false
            val box = FrameLayout(ctx)
            val ic = Ui.icon(ctx, res, if (active) th.accent else th.text) { onTool(id) }.apply {
                alpha = if (active) 1f else 0.82f
                background = if (active) Ui.bg((th.accent and 0x00FFFFFF) or 0x2E000000, dot / 2f) else Ui.bg(0, dot / 2f)
                val pad = Ui.dp(ctx, 8f); setPadding(pad, pad, pad, pad); scaleType = ImageView.ScaleType.FIT_CENTER
            }
            if (id == "undo") { ic.setOnLongClickListener { onTool("redo"); true }; ic.contentDescription = "আনডু (চেপে ধরলে রিডু)" }
            else if (id == "redo") ic.contentDescription = "রিডু"
            box.addView(ic, FrameLayout.LayoutParams(dot, dot, Gravity.CENTER))
            list.addView(box, LayoutParams(cell, hBar))
        }
    }
}

/**
 * v3.20 clipboard panel: one drawn view ([ClipDraw]) with its own scrolling, so a sideways swipe on a card deletes it
 * while an up-down drag scrolls. Tap pastes (a code card pastes just the code), long-press opens pin / delete.
 */
@SuppressLint("ViewConstructor")
class ClipPanel(ctx: Context, th: Theme, private val panelH: Int, private val prefs: Prefs, private val onPaste: (String) -> Unit,
                private val onBack: () -> Unit, private val onSearch: () -> Unit = {}) : View(ctx) {
    private val pen = AndroidLuxPen(ctx, Ui.bangla ?: tiroFace(ctx))
    private val u = resources.displayMetrics.density
    private val dp = DpPen(pen, u)
    private val pal = ClipPal.of(th)
    companion object {
        @Volatile private var tiro: Typeface? = null
        /** Tiro Bangla from the app's assets (the panel's font when the keyboard's own Bangla font is off). */
        fun tiroFace(ctx: Context): Typeface? = tiro ?: runCatching { Typeface.createFromAsset(ctx.assets, "fonts/TiroBangla.ttf") }.getOrNull().also { tiro = it }
    }
    private val st = ClipState()
    private val hits = ArrayList<TourHit>()
    private val cache = HashMap<String, List<String>>()
    private var items: List<ClipItem> = emptyList()
    private val en = prefs.uiEnglish
    private var contentH = 0f
    private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop / u
    private val scroller = android.widget.OverScroller(ctx)
    private var vt: android.view.VelocityTracker? = null
    private var downX = 0f; private var downY = 0f; private var lastY = 0f
    /** 0 undecided, 1 scrolling, 2 swiping a card, 3 a long-press fired. */
    private var drag = 0
    private var downAct: String? = null
    private val longPress = Runnable {
        val a = downAct ?: return@Runnable
        if (drag == 0 && a.startsWith("card:") && !st.selecting) { drag = 3; st.press = -1; st.menu = a.substringAfter(':').toInt(); performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); invalidate() }
    }
    private val dropUndo = Runnable { st.undo = null; invalidate() }

    private val a11y = TourA11y(this, u, { hits }, { label(it) }) { act(it) }

    init { isClickable = true; isFocusable = true; reload(); contentDescription = if (en) "Clipboard" else "ক্লিপবোর্ড" }

    override fun getAccessibilityNodeProvider(): android.view.accessibility.AccessibilityNodeProvider = a11y
    override fun dispatchHoverEvent(e: MotionEvent): Boolean = a11y.hover(e) || super.dispatchHoverEvent(e)

    /** Spoken name of a tappable part (TalkBack). */
    private fun label(a: String): String {
        val n = a.substringAfter(':', "").toIntOrNull() ?: -1
        fun L(b: String, e: String) = if (en) e else b
        return when {
            a == "back" -> L("কিবোর্ডে ফিরুন", "Back to keys")
            a == "search" -> L("ক্লিপবোর্ডে খুঁজুন", "Search clipboard")
            a == "clear" -> L("সব মুছুন", "Delete all")
            a == "clearyes" -> L("মুছুন", "Delete")
            a == "clearno" -> L("থাক", "Keep")
            a == "expire" -> L("নিজে মুছে যাওয়ার সময়: ", "Auto-delete: ") + ClipDraw.expireLabel(st.expireH, en)
            a.startsWith("filter:") -> ClipDraw.filterLabel(n, en)
            a == "menuclose" -> L("বন্ধ", "Close")
            a == "select" -> L("কয়েকটা বাছাই করুন", "Pick several")
            a == "selcancel" -> L("বাছাই বাতিল", "Cancel picking")
            a == "pasteall" -> L("একসাথে বসান", "Paste together")
            a == "merge" -> L("এক করে রাখুন", "Merge into one")
            a == "undo" -> L("ফেরান", "Undo")
            a.startsWith("pin:") -> L("পিন", "Pin")
            a.startsWith("del:") -> L("মুছুন", "Delete")
            a.startsWith("card:") -> shown().getOrNull(n)?.let { if (it.kind == ClipKind.CODE && st.hideSensitive && !it.pinned) L("লুকানো কোড, ট্যাপে বসবে", "Hidden code, tap to paste")
                else ClipDraw.kindLabel(it.kind, en) + ": " + it.text.take(120) } ?: ""
            else -> a
        }
    }

    private fun reload() {
        prefs.pruneClips()
        val pins = prefs.pins; val clips = prefs.clips; val times = prefs.clipTimesList(); val now = System.currentTimeMillis()
        val at = HashMap<String, Long>(); clips.forEachIndexed { i, c -> at[c] = times.getOrNull(i) ?: now }
        items = pins.map { ClipItem(it, true, at[it] ?: now) } + clips.filter { it !in pins }.map { ClipItem(it, false, at[it] ?: now) }
        st.expireH = prefs.clipExpireH; st.hideSensitive = prefs.clipHideSensitive
        st.chosen.retainAll(items.map { it.text }.toSet())
        if (st.filter != 0 && st.filter !in ClipDraw.filters(items)) st.filter = 0
        st.menu = -1; st.swipe = -1; st.swipeDx = 0f
    }
    private fun shown() = ClipDraw.shown(items, st.filter)

    override fun onMeasure(wSpec: Int, hSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(wSpec), panelH)

    override fun onDraw(c: Canvas) {
        pen.c = c
        contentH = ClipDraw.draw(dp, pal, width / u, height / u, st, items, System.currentTimeMillis(), en, hits, cache)
        pen.c = null
    }
    private fun maxScroll() = (contentH - (height / u - ClipDraw.HEAD - ClipDraw.CHIPS)).coerceAtLeast(0f)

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) { st.scroll = (scroller.currY / u).coerceIn(0f, maxScroll()); postInvalidateOnAnimation() }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x / u; val y = e.y / u
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.forceFinished(true)
                vt?.recycle(); vt = android.view.VelocityTracker.obtain(); vt?.addMovement(e)
                downX = x; downY = y; lastY = y; drag = 0
                downAct = TourTap.pick(hits, x, y)?.action
                st.press = downAct?.takeIf { it.startsWith("card:") && st.menu < 0 && !st.confirmClear }?.substringAfter(':')?.toIntOrNull() ?: -1
                if (st.press >= 0) postDelayed(longPress, android.view.ViewConfiguration.getLongPressTimeout().toLong())
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                vt?.addMovement(e)
                val dx = x - downX; val dy = y - downY
                if (drag == 0 && st.menu < 0 && !st.confirmClear) {
                    if (kotlin.math.abs(dy) > slop && kotlin.math.abs(dy) > kotlin.math.abs(dx)) drag = 1
                    else if (dx < -slop && kotlin.math.abs(dx) > kotlin.math.abs(dy) && st.press >= 0) { drag = 2; st.swipe = st.press }
                    if (drag != 0) { removeCallbacks(longPress); st.press = -1; parent?.requestDisallowInterceptTouchEvent(true) }
                }
                when (drag) {
                    1 -> { st.scroll = (st.scroll - (y - lastY)).coerceIn(0f, maxScroll()); invalidate() }
                    2 -> { st.swipeDx = dx.coerceAtMost(0f); invalidate() }
                }
                lastY = y
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                vt?.addMovement(e)
                when (drag) {
                    1 -> { vt?.computeCurrentVelocity(1000); val v = -(vt?.yVelocity ?: 0f)
                        scroller.fling(0, (st.scroll * u).toInt(), 0, v.toInt(), 0, 0, 0, (maxScroll() * u).toInt()); postInvalidateOnAnimation() }
                    2 -> { val i = st.swipe; val cw = (width / u - 28f) / 2f
                        if (st.swipeDx < -cw * 0.35f) delete(i) else { st.swipe = -1; st.swipeDx = 0f } }
                    0 -> { val a = downAct; if (a != null && kotlin.math.abs(x - downX) <= slop && kotlin.math.abs(y - downY) <= slop) { performClick(); act(a) } }
                }
                st.press = -1; drag = 0; downAct = null; vt?.recycle(); vt = null
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(longPress); st.press = -1; st.swipe = -1; st.swipeDx = 0f; drag = 0; downAct = null; vt?.recycle(); vt = null; invalidate() }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }

    private fun delete(i: Int) {
        val it = shown().getOrNull(i) ?: return
        prefs.pins = prefs.pins - it.text; prefs.removeClip(it.text)
        st.undo = it; removeCallbacks(dropUndo); postDelayed(dropUndo, 4000)
        reload()
    }

    /** One action from a tap or an accessibility click. */
    fun act(a: String) {
        val n = a.substringAfter(':', "").toIntOrNull() ?: -1
        when {
            a == "back" -> onBack()
            a == "search" -> onSearch()
            // v4.3 «বাছাই»: pick several, then paste them together (one per line) or merge them into one new item
            a == "select" -> { st.selecting = true; st.chosen.clear(); st.menu = -1 }
            a == "selcancel" -> { st.selecting = false; st.chosen.clear() }
            a == "pasteall" -> { val t = ClipSafety.join(st.chosen.map { pasteText(it) }); st.selecting = false; st.chosen.clear(); if (t.isNotEmpty()) onPaste(t) }
            a == "merge" -> {
                val t = ClipSafety.join(st.chosen)
                st.selecting = false; st.chosen.clear()
                if (t.isNotEmpty()) { prefs.addClip(t); reload()
                    android.widget.Toast.makeText(context, if (en) "Merged into one item" else "এক করে রাখা হলো", android.widget.Toast.LENGTH_SHORT).show() }
            }
            a.startsWith("card:") && st.selecting -> shown().getOrNull(n)?.let { if (!st.chosen.remove(it.text)) st.chosen.add(it.text) }
            a == "clear" -> st.confirmClear = true
            a == "clearno" -> st.confirmClear = false
            a == "clearyes" -> { st.confirmClear = false; prefs.clearClips(keepPinned = true); st.undo = null; reload() }
            a == "expire" -> { prefs.clipExpireH = ClipDraw.nextExpire(st.expireH); reload()
                android.widget.Toast.makeText(context, (if (en) "Unpinned items auto-delete: " else "পিন ছাড়া লেখা নিজে মুছবে: ") + ClipDraw.expireLabel(st.expireH, en).let { if (st.expireH == 0) (if (en) "never" else "কখনো না") else it }, android.widget.Toast.LENGTH_SHORT).show() }
            a.startsWith("filter:") -> { st.filter = n; st.scroll = 0f; st.menu = -1 }
            a == "menuclose" -> st.menu = -1
            a == "undo" -> { st.undo?.let { u -> prefs.addClip(u.text); if (u.pinned) prefs.pins = listOf(u.text) + prefs.pins }; st.undo = null; reload() }
            a.startsWith("pin:") -> { shown().getOrNull(n)?.let { prefs.pins = if (it.pinned) prefs.pins - it.text else listOf(it.text) + prefs.pins }; reload() }
            a.startsWith("del:") -> delete(n)
            a.startsWith("card:") -> shown().getOrNull(n)?.let { onPaste(pasteText(it.text)) }
        }
        invalidate()
    }
    private fun pasteText(t: String): String = if (ClipKind.of(t) == ClipKind.CODE) ClipKind.code(t) ?: t else t
}

/** Emoji panel: recents, Bangladesh, emoji categories and Bangla phrase packs (সালাম, শুভেচ্ছা, ফানি, রাজনৈতিক, সামাজিক, কুশল). */
/**
 * v3.11 emoji panel: Unicode-standard categories in one scrolling grid with Bangla section headers, recents first,
 * an icon tab bar that jumps to each section (and follows the scroll), skin tone applied, search via the bar (emoji_kw),
 * plus the Bangla phrase / kaomoji tabs at the end.
 */
class EmojiPanel(ctx: Context, th: Theme, height: Int, prefs: Prefs, onEmoji: (String) -> Unit,
                 onDelete: () -> Unit, onBack: () -> Unit, onSearch: () -> Unit = {}) : LinearLayout(ctx) {
    init {
        orientation = VERTICAL; setBackgroundColor(th.bg)
        // v3.14 grid of top emoji (recent / most-used first) stays the first section; v3.15 adds curated collections
        // (funny, feelings, love, Bangladesh, festivals) as titled sections of the same single canvas, reached from a
        // light chip row or by swiping sideways across the grid.
        val sv = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; isFillViewport = false }
        val grid = EmojiGrid(ctx) { e ->
            onEmoji(e)
            if (!prefs.incognito) prefs.recentEmoji = (listOf(e) + prefs.recentEmoji.filter { it != e }).take(32)
        }
        grid.textColor = th.text; grid.headerColor = th.hint; grid.headerFace = Ui.bangla
        grid.pressColor = (th.accent and 0x00FFFFFF) or 0x33000000
        val tone = prefs.skinTone
        val seen = HashSet<String>()
        val list = ArrayList<String>(EMOJI_MAX)
        fun add(e: String) { if (list.size < EMOJI_MAX && seen.add(e)) list.add(if (tone > 0) EmojiData.skin(ctx, e, tone) else e) }
        prefs.recentEmoji.take(16).forEach(::add)
        prefs.topEmoji(16).forEach(::add)
        EmojiData.top().forEach(::add)
        val en = prefs.uiEnglish
        val cols = EmojiData.collections()
        grid.sections = listOf(EmojiGrid.Section("", list)) + cols.map { c -> EmojiGrid.Section(if (en) c.en else c.bn, if (tone > 0) c.items.map { EmojiData.skin(ctx, it, tone) } else c.items) }
        sv.addView(grid)
        // chip row: ★ (recent & popular) then one chip per collection
        val chipH = Ui.dp(ctx, 34f)
        val chips = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dp(ctx, 4f), 0, Ui.dp(ctx, 4f), 0) }
        val labels = listOf(if (en) "★ Recent" else "★ সাম্প্রতিক") + cols.map { if (en) it.en else it.bn }
        val chipViews = ArrayList<TextView>()
        val selBg = Ui.bg((th.accent and 0x00FFFFFF) or 0x40000000, chipH / 2f)
        var cur = -1
        fun select(i: Int) {
            if (i == cur) return; cur = i
            chipViews.forEachIndexed { k, v -> v.background = if (k == i) selBg else null; v.setTextColor(if (k == i) th.text else th.hint) }
        }
        val chipScroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
        fun jump(i: Int) {
            val t = i.coerceIn(0, labels.size - 1)
            select(t); sv.smoothScrollTo(0, grid.sectionTop(t))
            chipViews.getOrNull(t)?.let { chipScroll.smoothScrollTo(maxOf(0, it.left - Ui.dp(ctx, 40f)), 0) }
        }
        labels.forEachIndexed { i, l ->
            val tv = Ui.chip(ctx, l, th, 13.5f).apply { setPadding(Ui.dp(ctx, 12f), 0, Ui.dp(ctx, 12f), 0); setOnClickListener { jump(i) } }
            chipViews.add(tv)
            chips.addView(tv, LayoutParams(LayoutParams.WRAP_CONTENT, chipH - Ui.dp(ctx, 6f)).apply { setMargins(Ui.dp(ctx, 2f), Ui.dp(ctx, 3f), Ui.dp(ctx, 2f), Ui.dp(ctx, 3f)) })
        }
        select(0)
        chipScroll.addView(chips)
        addView(chipScroll, LayoutParams(-1, chipH))
        sv.setOnScrollChangeListener { _, _, y, _, _ -> select(grid.sectionAt(y + Ui.dp(ctx, 8f))) }
        grid.onSwipe = { d -> jump(cur + d) }
        addView(sv, LayoutParams(-1, height - Ui.dp(ctx, 46f) - chipH))
        val bottom = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val r = Ui.dp(ctx, 10f).toFloat()
        val m = Ui.dp(ctx, 3f)
        bottom.addView(Ui.chip(ctx, "ABC", th, 15f, true).apply { background = Ui.bg(th.special, r); setOnClickListener { onBack() } }, LayoutParams(0, Ui.dp(ctx, 40f), 1.5f).apply { setMargins(m, m, m, m) })
        bottom.addView(Ui.icon(ctx, R.drawable.lc_search, th.accent) { onSearch() }.apply { background = Ui.bg(th.special, r); contentDescription = "Search emoji" }, LayoutParams(0, Ui.dp(ctx, 40f), 1.2f).apply { setMargins(m, m, m, m) })
        bottom.addView(Ui.chip(ctx, "␣", th, 15f).apply { background = Ui.bg(th.key, r); setOnClickListener { onEmoji(" ") } }, LayoutParams(0, Ui.dp(ctx, 40f), 4f).apply { setMargins(m, m, m, m) })
        bottom.addView(Ui.chip(ctx, "⌫", th, 18f).apply { background = Ui.bg(th.special, r); setOnClickListener { onDelete() } }, LayoutParams(0, Ui.dp(ctx, 40f), 1.5f).apply { setMargins(m, m, m, m) })
        addView(bottom, LayoutParams(-1, Ui.dp(ctx, 46f)))
    }
    companion object { const val EMOJI_MAX = 160 }
}

/** Text editing panel: arrows, select, copy, cut, paste, select all, case changer, digit converter, word count, date/time. */
class EditPanel(ctx: Context, th: Theme, height: Int, isSelecting: () -> Boolean, onAction: (String) -> Unit, onBack: () -> Unit) : LinearLayout(ctx) {
    init {
        orientation = VERTICAL; setBackgroundColor(th.bg); setPadding(Ui.dp(ctx, 6f), Ui.dp(ctx, 4f), Ui.dp(ctx, 6f), Ui.dp(ctx, 4f))
        val rows = listOf(
            listOf("⇤ শুরু" to "home", "▲" to "up", "শেষ ⇥" to "end"),
            listOf("◀" to "left", "সিলেক্ট" to "select", "▶" to "right"),
            listOf("সব সিলেক্ট" to "selectall", "▼" to "down", "কাট" to "cut"),
            listOf("কপি" to "copy", "পেস্ট" to "paste", "⌫" to "del"),
            listOf("Aa কেস" to "case", "১২৩ ⇄ 123" to "digits", "শব্দ গণনা" to "count"),
            listOf("তারিখ" to "date", "সময়" to "time", "ABC" to "back")
        )
        val rowH = (height - Ui.dp(ctx, 8f)) / rows.size
        val r = Ui.dp(ctx, 8f).toFloat()
        var selChip: TextView? = null
        fun paintSel() { selChip?.apply { val on = isSelecting(); background = Ui.bg(if (on) th.accent else th.special, r); setTextColor(if (on) th.accentText else th.text) } }
        rows.forEach { row ->
            val ll = LinearLayout(ctx).apply { orientation = HORIZONTAL }
            row.forEach { (label, id) ->
                val chip = Ui.chip(ctx, label, th, if (label.length > 8) 14f else 15.5f, id == "back").apply {
                    background = Ui.bg(if (id == "back") th.special else th.key, r)
                    setOnClickListener { if (id == "back") onBack() else { onAction(id); if (id == "select") paintSel() } }
                }
                if (id == "select") selChip = chip
                ll.addView(chip, LayoutParams(0, rowH - Ui.dp(ctx, 5f), 1f).apply { setMargins(Ui.dp(ctx, 3f), Ui.dp(ctx, 2.5f), Ui.dp(ctx, 3f), Ui.dp(ctx, 2.5f)) })
            }
            addView(ll)
        }
        paintSel()
    }
}


/** Calculator panel: type a sum, see the answer live, insert the result or the whole line. */
class CalcPanel(ctx: Context, th: Theme, height: Int, bnDigits: Boolean, onInsert: (String) -> Unit, onBack: () -> Unit) : LinearLayout(ctx) {
    private val expr = StringBuilder()
    init {
        orientation = VERTICAL; setBackgroundColor(th.bg); setPadding(Ui.dp(ctx, 6f), Ui.dp(ctx, 4f), Ui.dp(ctx, 6f), Ui.dp(ctx, 4f))
        val dispH = Ui.dp(ctx, 52f)
        val disp = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.END or Gravity.CENTER_VERTICAL; background = Ui.bg(th.special, Ui.dp(ctx, 12f).toFloat()); setPadding(Ui.dp(ctx, 14f), 0, Ui.dp(ctx, 14f), 0) }
        val exprTv = TextView(ctx).apply { setTextColor(th.hint); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); gravity = Gravity.END; isSingleLine = true }
        val resTv = TextView(ctx).apply { setTextColor(th.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f); gravity = Gravity.END; isSingleLine = true; typeface = Typeface.DEFAULT_BOLD }
        disp.addView(exprTv); disp.addView(resTv)
        addView(disp, LayoutParams(-1, dispH).apply { bottomMargin = Ui.dp(ctx, 4f) })
        fun result(): String? = SmartTools.calc(expr.toString().replace('×', '*').replace('÷', '/').replace('−', '-'))?.let { SmartTools.fmt(it, bnDigits) }
        fun refresh() { exprTv.text = expr.toString().ifEmpty { "0" }; resTv.text = result()?.let { "= $it" } ?: "" }
        refresh()
        val rows = listOf(listOf("C", "(", ")", "⌫"), listOf("7", "8", "9", "÷"), listOf("4", "5", "6", "×"), listOf("1", "2", "3", "−"), listOf("0", ".", "%", "+"), listOf("ABC", "↵ লাইন", "= বসান"))
        val rowH = (height - dispH - Ui.dp(ctx, 14f)) / rows.size
        val r = Ui.dp(ctx, 10f).toFloat()
        rows.forEach { row ->
            val line = LinearLayout(ctx).apply { orientation = HORIZONTAL }
            row.forEach { k ->
                val special = k !in listOf("0", "1", "2", "3", "4", "5", "6", "7", "8", "9", ".")
                val primary = k == "= বসান"
                val tv = Ui.chip(ctx, k, th, if (k.length > 2) 14f else 19f, primary).apply {
                    background = Ui.bg(if (primary) th.accent else if (special) th.special else th.key, r)
                    if (primary) setTextColor(th.accentText)
                    setOnClickListener {
                        when (k) {
                            "C" -> expr.clear()
                            "⌫" -> if (expr.isNotEmpty()) expr.setLength(expr.length - 1)
                            "ABC" -> { onBack(); return@setOnClickListener }
                            "= বসান" -> { result()?.let { onInsert(it) }; return@setOnClickListener }
                            "↵ লাইন" -> { result()?.let { onInsert(expr.toString() + " = " + it) }; return@setOnClickListener }
                            else -> expr.append(k)
                        }
                        refresh()
                    }
                }
                line.addView(tv, LayoutParams(0, -1, if (row.size == 3) 4f / 3f else 1f).apply { setMargins(Ui.dp(ctx, 3f), Ui.dp(ctx, 3f), Ui.dp(ctx, 3f), Ui.dp(ctx, 3f)) })
            }
            addView(line, LayoutParams(-1, rowH))
        }
    }
}

/** v4.0 candidate-bar tap resolution (pure, unit-tested): which entry of [list] the tapped chip [i] showing [w] means. */
object CandPick {
    fun index(list: List<String>, i: Int, w: String): Int = if (list.getOrNull(i) == w) i else list.indexOf(w)
}
