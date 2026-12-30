package com.sojib.matraki

import kotlin.math.max
import kotlin.math.min

/**
 * v3.20 clipboard panel, drawn through [LuxPen] in dp ([DpPen]) so the keyboard ([ClipView]) and the JVM preview
 * renderer draw the same pixels. Clean cards in two columns, pinned ones on top, a small chip for what each item is
 * (link, phone number, code, email), filter chips, auto-delete time, swipe left to delete (with «ফেরান»), long-press
 * for pin / delete, «সব মুছুন» with a confirm. Colours come from the keyboard theme ([ClipPal.of]).
 */
enum class ClipKind { TEXT, LINK, PHONE, CODE, EMAIL;
    companion object {
        private val email = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9\\-]+(\\.[A-Za-z0-9\\-]+)+$")
        private val url = Regex("(https?://|www\\.)\\S+|\\b[A-Za-z0-9\\-]+\\.(com|org|net|io|bd|app|dev|me|co|gov|edu|info|xyz)(/\\S*)?\\b", RegexOption.IGNORE_CASE)
        private val codeWord = Regex("(code|otp|pin|verification|passcode|কোড|ওটিপি|পিন)", RegexOption.IGNORE_CASE)
        private val digits = Regex("(?<![0-9])[0-9]{4,8}(?![0-9])")
        private val phone = Regex("^(\\+?88)?01[3-9][0-9]{8}$|^\\+[0-9]{8,15}$|^0[0-9]{9,11}$")

        /** What a copied text is. Bangla digits count as digits. */
        fun of(raw: String): ClipKind {
            val t = SmartTools.asciiDigits(raw.trim())
            if (t.isEmpty()) return TEXT
            if (t.length <= 80 && !t.contains(' ') && email.matches(t)) return EMAIL
            val bare = t.replace(Regex("[\\s\\-().]"), "")
            if (bare.length <= 16 && phone.matches(bare)) return PHONE
            if (bare.length in 4..8 && bare.all { it in '0'..'9' }) return CODE
            if (t.length <= 240 && codeWord.containsMatchIn(t) && digits.containsMatchIn(t)) return CODE
            if (t.length <= 400 && url.containsMatchIn(t) && (t.split(Regex("\\s+")).size <= 6 || t.startsWith("http"))) return LINK
            return TEXT
        }
        /** The code inside a CODE item (what a tap pastes). */
        fun code(raw: String): String? = digits.find(SmartTools.asciiDigits(raw))?.value
    }
}

class ClipItem(val text: String, val pinned: Boolean, val at: Long) { val kind = ClipKind.of(text) }

class ClipPal(val dark: Boolean, val bg: Int, val card: Int, val line: Int, val ink: Int, val mut: Int, val accent: Int, val onAccent: Int,
              val chip: Int, val chipInk: Int, val danger: Int, val onDanger: Int, val accentInk: Int,
              /** v4.3 «ফেরান» toast: an inverted surface of the theme and its text. */
              val toast: Int = ink, val onToast: Int = card) {
    companion object {
        /**
         * v4.3: every colour comes from the keyboard theme and is opaque. Photo, gradient and see-through themes have a
         * transparent background and translucent keys (that made the panel white / unreadable): the panel then gets a
         * solid surface made from the theme's own key colour, and every text colour is checked (≥ 4.5:1) against the
         * opaque surface it is really drawn on.
         */
        fun of(th: Theme): ClipPal {
            val keyO = AppTheme.opaque(th.key)
            val solidBg = (th.bg ushr 24) >= 0xF0
            val bg = if (solidBg) {
                // art / gradient themes: average the two background colours
                if (th.bg2 != 0 && (th.bg2 ushr 24) >= 0xF0) AppTheme.mix(th.bg, th.bg2, 0.5f) else AppTheme.opaque(th.bg)
            } else {
                val keyLum = AppTheme.luminance(keyO)
                // the key colour, pushed a little away from the cards so they stand apart
                if (keyLum < 0.35) AppTheme.mix(keyO, 0xFF000000.toInt(), 0.35f) else AppTheme.mix(keyO, AppTheme.mix(keyO, 0xFF000000.toInt(), 0.5f), 0.18f)
            }
            val dark = AppTheme.luminance(bg) < 0.25
            var card = composite(th.key, bg)
            if (AppTheme.contrast(card, bg) < 1.12) card = AppTheme.mix(bg, if (dark) AppTheme.mix(bg, 0xFFFFFFFF.toInt(), 0.5f) else AppTheme.mix(bg, 0xFFFFFFFF.toInt(), 0.9f), if (dark) 0.22f else 0.75f)
            val text = AppTheme.opaque(th.text); val accent = AppTheme.opaque(th.accent)
            // one text colour must read on both the card and the background (≥ 4.5:1); when the theme's card and
            // background are too far apart for that, the card is brought towards the background until it works
            var ink = AppTheme.ensure(text, intArrayOf(card, bg), 4.5)
            var k = 0
            while (!reads(ink, card, bg) && k < 10) { card = AppTheme.mix(card, bg, 0.2f); ink = AppTheme.ensure(text, intArrayOf(card, bg), 4.5); k++ }
            if (!reads(ink, card, bg)) { card = bg; ink = AppTheme.ensure(text, intArrayOf(bg), 4.5) }
            val line = AppTheme.mix(card, ink, if (dark) 0.22f else 0.18f)
            val mut = AppTheme.ensure(th.hint, intArrayOf(card, bg), 4.5).let { if (reads(it, card, bg)) it else ink }
            var chipT = if (dark) 0.20f else 0.14f
            var chip = AppTheme.mix(card, accent, chipT)
            var chipInk = AppTheme.ensure(accent, intArrayOf(chip, card, bg), 4.5)
            while (!reads(chipInk, chip, card, bg) && chipT > 0.01f) { chipT -= 0.04f; chip = AppTheme.mix(card, accent, chipT.coerceAtLeast(0f)); chipInk = AppTheme.ensure(accent, intArrayOf(chip, card, bg), 4.5) }
            if (!reads(chipInk, chip, card, bg)) { chip = card; chipInk = ink }
            val onAcc = AppTheme.ensure(th.accentText, intArrayOf(accent), 4.5)
            // a red that the theme's card shows clearly (≥ 3:1), its label in the theme's own surface or ink colour
            val danger = AppTheme.ensure(0xFFC53030.toInt(), intArrayOf(card, bg), 3.0)
            val onDanger = AppTheme.ensure(if (AppTheme.contrast(card, danger) >= AppTheme.contrast(ink, danger)) card else ink, intArrayOf(danger), 4.5)
            val toast = AppTheme.mix(card, ink, 0.88f)
            val onToast = AppTheme.ensure(card, intArrayOf(toast), 4.5)
            val accentInk = AppTheme.ensure(accent, intArrayOf(card, bg), 4.5).let { if (reads(it, card, bg)) it else ink }
            return ClipPal(dark, bg, card, line, ink, mut, accent, onAcc, chip, chipInk, danger, onDanger, accentInk, toast, onToast)
        }
        private fun reads(fg: Int, vararg on: Int) = on.all { AppTheme.contrast(fg, it) >= 4.5 }

        /** [fg] (maybe translucent) painted over opaque [bg]. */
        fun composite(fg: Int, bg: Int): Int {
            val a = ((fg ushr 24) and 255) / 255f
            if (a >= 0.999f) return fg or (0xFF shl 24)
            fun ch(s: Int) = ((((fg shr s) and 255) * a + ((bg shr s) and 255) * (1 - a)).toInt().coerceIn(0, 255)) shl s
            return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
        }

        /** Every text / surface pair the panel draws, for the contrast test. */
        fun pairs(c: ClipPal): List<Triple<String, Int, Int>> = listOf(
            Triple("ink/card", c.ink, c.card), Triple("ink/bg", c.ink, c.bg), Triple("mut/card", c.mut, c.card), Triple("mut/bg", c.mut, c.bg),
            Triple("chipInk/chip", c.chipInk, c.chip), Triple("onAccent/accent", c.onAccent, c.accent), Triple("onDanger/danger", c.onDanger, c.danger),
            Triple("accentInk/card", c.accentInk, c.card), Triple("onToast/toast", c.onToast, c.toast))
    }
}

class ClipState {
    /** 0 all, 1 pinned, 2 link, 3 phone, 4 code, 5 email. */
    var filter = 0
    /** Index (in the shown list) of the card whose long-press menu is open, −1 none. */
    var menu = -1
    var confirmClear = false
    /** The last deleted item, for «ফেরান». */
    var undo: ClipItem? = null
    /** Card being swiped and its offset (dp, ≤ 0). */
    var swipe = -1; var swipeDx = 0f
    /** Card under a finger (drawn pressed). */
    var press = -1
    var scroll = 0f
    var expireH = 0
    /** v4.3 «বাছাই»: picking several items to paste together or merge; the picked texts in the order tapped. */
    var selecting = false
    val chosen = ArrayList<String>()
    /** v4.3: verification codes are drawn masked (a tap still pastes them). */
    var hideSensitive = true
}

object ClipDraw {
    const val HEAD = 50f
    const val CHIPS = 40f
    const val CARD_H = 84f
    private val kinds = listOf(ClipKind.LINK, ClipKind.PHONE, ClipKind.CODE, ClipKind.EMAIL)

    fun kindLabel(k: ClipKind, en: Boolean) = when (k) {
        ClipKind.LINK -> if (en) "Link" else "লিংক"
        ClipKind.PHONE -> if (en) "Phone" else "নম্বর"
        ClipKind.CODE -> if (en) "Code" else "কোড"
        ClipKind.EMAIL -> if (en) "Email" else "ইমেইল"
        ClipKind.TEXT -> if (en) "Text" else "লেখা"
    }
    fun filterLabel(i: Int, en: Boolean) = when (i) { 0 -> if (en) "All" else "সব"; 1 -> if (en) "Pinned" else "পিন করা"; else -> kindLabel(kinds[i - 2], en) }
    fun expireLabel(h: Int, en: Boolean) = when (h) { 0 -> if (en) "Keep" else "রেখে দিন"; 1 -> if (en) "1 hour" else "১ ঘণ্টা"; 24 -> if (en) "1 day" else "১ দিন"; 168 -> if (en) "7 days" else "৭ দিন"; else -> if (en) "${h}h" else SmartTools.bnDigits("$h") + " ঘণ্টা" }
    /** Auto-delete choices in the order the chip cycles through them. */
    fun nextExpire(h: Int) = when (h) { 1 -> 24; 24 -> 168; 168 -> 0; else -> 1 }

    fun num(n: Int, en: Boolean) = if (en) n.toString() else SmartTools.bnDigits(n.toString())

    fun ago(now: Long, at: Long, en: Boolean): String {
        val m = ((now - at) / 60_000L).coerceAtLeast(0)
        return when {
            m < 1 -> if (en) "now" else "এখন"
            m < 60 -> if (en) "${m}m" else num(m.toInt(), false) + " মিনিট"
            m < 1440 -> if (en) "${m / 60}h" else num((m / 60).toInt(), false) + " ঘণ্টা"
            else -> if (en) "${m / 1440}d" else num((m / 1440).toInt(), false) + " দিন"
        }
    }

    fun matches(it: ClipItem, filter: Int) = when (filter) { 0 -> true; 1 -> it.pinned; else -> it.kind == kinds[filter - 2] }
    /** The filters worth showing: all, pinned (when any) and kinds that are present. */
    fun filters(items: List<ClipItem>): List<Int> = listOf(0) + (if (items.any { it.pinned }) listOf(1) else emptyList()) +
        kinds.indices.filter { k -> items.any { it.kind == kinds[k] } }.map { it + 2 }
    /** The items shown for [filter]: pinned first, then the newest. */
    fun shown(items: List<ClipItem>, filter: Int): List<ClipItem> = items.filter { matches(it, filter) }.let { l -> l.filter { it.pinned } + l.filter { !it.pinned } }

    private fun isMark(ch: Char) = ch in '\u0981'..'\u0983' || ch in '\u09BC'..'\u09D7' || ch == '\u200C' || ch == '\u200D' || ch == '\uFE0F' ||
        Character.getType(ch) == Character.NON_SPACING_MARK.toInt() || Character.getType(ch) == Character.COMBINING_SPACING_MARK.toInt()
    /** A break before index i keeps clusters whole (never a line starting with a vowel sign, never after a hasant). */
    private fun safeBreak(s: String, i0: Int): Int {
        var i = i0
        while (i > 1 && (isMark(s[i]) || s[i - 1] == '\u09CD' || Character.isLowSurrogate(s[i]))) i--
        return i
    }

    /** [s] in at most [maxLines] lines of [maxW] dp: word wrap, long words broken at safe points, the last line «…». */
    fun lines(p: LuxPen, s0: String, size: Float, maxW: Float, maxLines: Int, bold: Boolean = false): List<String> {
        val s = s0.replace(Regex("\\s+"), " ").trim()
        val out = ArrayList<String>()
        var rest = s
        while (rest.isNotEmpty() && out.size < maxLines) {
            if (p.measure(rest, size, bold) <= maxW) { out.add(rest); rest = ""; break }
            // longest prefix that fits
            var lo = 1; var hi = rest.length
            while (lo < hi) { val mid = (lo + hi + 1) / 2; if (p.measure(rest.substring(0, mid), size, bold) <= maxW) lo = mid else hi = mid - 1 }
            var cut = lo
            val sp = rest.lastIndexOf(' ', cut)
            // links and addresses: after / . @ - _ ? & = when there is no space to break at
            var pb = -1; var q = cut - 1
            while (q > cut / 2) { if (rest[q] in "/.@-_?&=") { pb = q + 1; break }; q-- }
            cut = if (sp > cut / 3 && cut < rest.length) sp else if (pb > 0) pb else safeBreak(rest, cut.coerceAtMost(rest.length - 1).coerceAtLeast(1))
            if (cut <= 0) cut = lo.coerceAtLeast(1)
            out.add(rest.substring(0, cut).trimEnd()); rest = rest.substring(cut).trimStart()
        }
        if (rest.isNotEmpty() && out.isNotEmpty()) {
            var last = out.last()
            while (last.isNotEmpty() && p.measure("$last…", size, bold) > maxW) last = last.substring(0, safeBreak(last, last.length - 1).coerceAtLeast(0))
            out[out.size - 1] = "$last…"
        }
        return out
    }

    // ---------------------------------------------------------------- small drawn icons (24 grid, like Lux.icon)
    fun glyph(p: LuxPen, id: String, cx: Float, cy: Float, s: Float, color: Int, weight: Float = 1.8f) {
        val u = s / 24f; val w = weight * u
        fun X(v: Float) = cx + (v - 12f) * u
        fun Y(v: Float) = cy + (v - 12f) * u
        fun pl(vararg v: Float, closed: Boolean = false) { p.poly(FloatArray(v.size) { if (it % 2 == 0) X(v[it]) else Y(v[it]) }, closed, false, w, color) }
        fun ln(a: Float, b: Float, c: Float, e: Float) = p.line(X(a), Y(b), X(c), Y(e), w, color)
        when (id) {
            "pin" -> { pl(9f, 4f, 15f, 4f); pl(10f, 4f, 10f, 10f, 7f, 14f, 17f, 14f, 14f, 10f, 14f, 4f); ln(12f, 14f, 12f, 20f) }
            "trash" -> { ln(4f, 7f, 20f, 7f); pl(9f, 7f, 9f, 4f, 15f, 4f, 15f, 7f); pl(6f, 7f, 7f, 20f, 17f, 20f, 18f, 7f); ln(10f, 11f, 10f, 16f); ln(14f, 11f, 14f, 16f) }
            "phone" -> pl(5f, 4f, 9f, 4f, 11f, 9f, 8.5f, 10.5f, 13.5f, 15.5f, 15f, 13f, 20f, 15f, 20f, 19f, 18f, 20f, 4f, 6f, closed = true)
            "mail" -> { p.strokeRRect(X(3f), Y(6f), X(21f), Y(18f), 2f * u, w, color); pl(3.5f, 7f, 12f, 13f, 20.5f, 7f) }
            "code" -> { ln(9f, 4f, 7f, 20f); ln(17f, 4f, 15f, 20f); ln(4f, 9f, 20f, 9f); ln(4f, 15f, 20f, 15f) }
            "link" -> { p.arc(X(8.5f), Y(15.5f), 4f * u, 45f, 270f, w, color); p.arc(X(15.5f), Y(8.5f), 4f * u, 225f, 270f, w, color); ln(9.5f, 14.5f, 14.5f, 9.5f) }
            "text" -> { ln(5f, 7f, 19f, 7f); ln(5f, 12f, 19f, 12f); ln(5f, 17f, 13f, 17f) }
            "clock" -> { p.ring(cx, cy, 8.5f * u, w, color); pl(12f, 7.5f, 12f, 12f, 15f, 14f) }
            "search" -> { p.ring(X(10.5f), Y(10.5f), 6f * u, w, color); ln(15f, 15f, 20f, 20f) }
            "back" -> pl(15f, 5f, 8f, 12f, 15f, 19f)
            "x" -> { ln(6f, 6f, 18f, 18f); ln(18f, 6f, 6f, 18f) }
            "select" -> { p.strokeRRect(X(4f), Y(4f), X(20f), Y(20f), 4f * u, w, color); pl(8f, 12f, 11f, 15f, 16f, 9f) }
            "check" -> pl(5f, 12.5f, 10f, 17.5f, 19f, 7f)
            "undo" -> { p.arc(X(13f), Y(13f), 6.5f * u, 200f, 250f, w, color); pl(4f, 8f, 6.5f, 12.5f, 11f, 10f) }
        }
    }
    private fun kindGlyph(k: ClipKind) = when (k) { ClipKind.LINK -> "link"; ClipKind.PHONE -> "phone"; ClipKind.CODE -> "code"; ClipKind.EMAIL -> "mail"; ClipKind.TEXT -> "text" }

    private fun pill(p: LuxPen, l: Float, t: Float, r: Float, b: Float, fill: Int, s: String, size: Float, ink: Int, bold: Boolean = true) {
        p.rrect(l, t, r, b, (b - t) / 2f, fill)
        p.text(s, (l + r) / 2f, (t + b) / 2f + size * 0.36f, size, bold, ink, 1)
    }

    /**
     * Draws the panel ([w] × [h] dp) and fills [hits]: back, search, clear, clearyes, clearno, expire, filter:i, card:i,
     * pin:i, del:i, menuclose, undo. Returns the height of the scrolling content (for the scroll limit).
     */
    fun draw(p: LuxPen, c: ClipPal, w: Float, h: Float, st: ClipState, items: List<ClipItem>, now: Long, en: Boolean,
             hits: MutableList<TourHit>, cache: MutableMap<String, List<String>> = HashMap()): Float {
        hits.clear(); menuAt = null
        p.rrect(0f, 0f, w, h, 0f, c.bg)
        // ---- header
        glyph(p, if (st.selecting) "x" else "back", 22f, HEAD / 2f, 22f, c.ink, 2f)
        hits.add(TourHit(0f, 0f, 46f, HEAD, if (st.selecting) "selcancel" else "back"))
        val title = if (st.selecting) (if (en) "${st.chosen.size} picked" else "${num(st.chosen.size, false)}টি বাছাই") else if (en) "Clipboard" else "ক্লিপবোর্ড"
        p.text(title, 50f, HEAD / 2f + 17f * 0.36f, 17f, true, c.ink, 0)
        if (items.isNotEmpty() && !st.selecting) {
            val tw = p.measure(title, 17f, true); val n = num(items.size, en); val nw = max(24f, p.measure(n, 12f, true) + 14f)
            pill(p, 58f + tw, HEAD / 2f - 11f, 58f + tw + nw, HEAD / 2f + 11f, c.chip, n, 12f, c.chipInk)
        }
        if (items.isNotEmpty() && !st.selecting) {
            glyph(p, "trash", w - 24f, HEAD / 2f, 21f, c.mut, 1.8f); hits.add(TourHit(w - 46f, 0f, w, HEAD, "clear"))
            glyph(p, "search", w - 66f, HEAD / 2f, 21f, c.mut, 1.9f); hits.add(TourHit(w - 88f, 0f, w - 46f, HEAD, "search"))
            // v4.3 «বাছাই»: pick several to paste together or merge
            glyph(p, "select", w - 108f, HEAD / 2f, 21f, c.mut, 1.9f); hits.add(TourHit(w - 130f, 0f, w - 88f, HEAD, "select"))
        }
        // ---- filter chips + auto-delete chip
        val cy = HEAD + CHIPS / 2f - 2f
        val ex = expireLabel(st.expireH, en)
        val ew = p.measure(ex, 12f, false) + 40f
        p.rrect(w - 10f - ew, cy - 14f, w - 10f, cy + 14f, 14f, c.card); p.strokeRRect(w - 9.5f - ew, cy - 13.5f, w - 10.5f, cy + 13.5f, 13.5f, 1f, c.line)
        glyph(p, "clock", w - ew + 6f, cy, 15f, c.mut, 1.8f)
        p.text(ex, w - ew + 17f, cy + 12f * 0.36f, 12f, false, c.ink, 0)
        hits.add(TourHit(w - 10f - ew, cy - 16f, w - 10f, cy + 16f, "expire"))
        var x = 10f
        if (items.isNotEmpty()) for (f in filters(items)) {
            val s = filterLabel(f, en); val cw = p.measure(s, 12.5f, f == st.filter) + 24f
            if (x + cw > w - 18f - ew) break
            val sel = f == st.filter
            if (sel) pill(p, x, cy - 14f, x + cw, cy + 14f, c.accent, s, 12.5f, c.onAccent)
            else { p.rrect(x, cy - 14f, x + cw, cy + 14f, 14f, c.card); p.strokeRRect(x + 0.5f, cy - 13.5f, x + cw - 0.5f, cy + 13.5f, 13.5f, 1f, c.line); p.text(s, x + cw / 2f, cy + 12.5f * 0.36f, 12.5f, false, c.ink, 1) }
            hits.add(TourHit(x, cy - 16f, x + cw, cy + 16f, "filter:$f"))
            x += cw + 6f
        }
        // ---- content
        val top = HEAD + CHIPS
        val list = shown(items, st.filter)
        p.save(); p.clipRRect(0f, top, w, h, 0f)
        var contentH = 0f
        if (list.isEmpty()) {
            emptyState(p, c, w, top, h, items.isEmpty(), en)
        } else {
            val pad = 10f; val gap = 8f; val cw = (w - 2 * pad - gap) / 2f
            var y = top + 4f - st.scroll
            var idx = 0
            for (sec in 0..1) {
                val part = list.filter { it.pinned == (sec == 0) }
                if (part.isEmpty()) continue
                if (st.filter != 1 && list.any { it.pinned } ) {
                    p.text(if (sec == 0) (if (en) "Pinned" else "পিন করা") else (if (en) "Recent" else "সাম্প্রতিক"), pad + 4f, y + 16f, 12.5f, true, c.mut, 0)
                    y += 26f
                }
                part.forEachIndexed { j, it ->
                    val col = j % 2
                    val l = pad + col * (cw + gap); val t = y + (j / 2) * (CARD_H + gap)
                    card(p, c, l, t, cw, it, idx, st, now, en, hits, cache, top, h)
                    idx++
                }
                y += ((part.size + 1) / 2) * (CARD_H + gap) + 6f
            }
            contentH = y + st.scroll - top + 8f + (if (st.selecting) 56f else 0f)
        }
        p.restore()
        if (st.menu >= 0) menu(p, c, st.menu, en, hits)
        if (st.selecting) {
            val bt = h - 56f
            p.rrect(0f, bt, w, h, 0f, c.bg); p.line(0f, bt, w, bt, 1f, c.line)
            val n = st.chosen.size
            val bw = (w - 30f) / 2f
            val okFill = if (n > 0) c.accent else c.chip; val okInk = if (n > 0) c.onAccent else c.mut
            pill(p, 10f, bt + 10f, 10f + bw, bt + 46f, okFill, if (en) "Paste together" else "একসাথে বসান", 13.5f, okInk)
            if (n > 0) hits.add(TourHit(6f, bt + 4f, 14f + bw, h, "pasteall"))
            val mFill = if (n >= 2) c.chip else c.card; val mInk = if (n >= 2) c.chipInk else c.mut
            pill(p, 20f + bw, bt + 10f, 20f + 2 * bw, bt + 46f, mFill, if (en) "Merge into one" else "এক করে রাখুন", 13.5f, mInk)
            if (n < 2) p.strokeRRect(20.5f + bw, bt + 10.5f, 19.5f + 2 * bw, bt + 45.5f, 17.5f, 1f, c.line)
            if (n >= 2) hits.add(TourHit(16f + bw, bt + 4f, 24f + 2 * bw, h, "merge"))
        }
        // ---- overlays (drawn last, tapped first)
        if (st.confirmClear) {
            hits.add(TourHit(0f, 0f, w, h, "clearno"))
            p.rrect(0f, 0f, w, h, 0f, Lux.a(0xFF000000.toInt(), if (c.dark) 120 else 70))
            val bh = 128f; val bt = (h - bh) / 2f
            p.rrect(16f, bt, w - 16f, bt + bh, 22f, c.card); p.strokeRRect(16.5f, bt + 0.5f, w - 16.5f, bt + bh - 0.5f, 21.5f, 1f, c.line)
            val pins = items.count { it.pinned }
            p.text(if (en) "Delete everything?" else "সব মুছে ফেলবেন?", w / 2f, bt + 32f, 16f, true, c.ink, 1)
            p.text(if (pins > 0) (if (en) "Pinned items stay." else "পিন করা ${num(pins, false)}টি থেকে যাবে।") else (if (en) "This can't be undone." else "এটা আর ফেরানো যাবে না।"), w / 2f, bt + 56f, 12.5f, false, c.mut, 1)
            val bw = min(130f, (w - 72f) / 2f)
            pill(p, w / 2f - bw - 6f, bt + 76f, w / 2f - 6f, bt + 112f, c.chip, if (en) "Keep" else "থাক", 14f, c.chipInk)
            hits.add(TourHit(w / 2f - bw - 6f, bt + 72f, w / 2f - 6f, bt + 116f, "clearno"))
            pill(p, w / 2f + 6f, bt + 76f, w / 2f + 6f + bw, bt + 112f, c.danger, if (en) "Delete" else "মুছুন", 14f, c.onDanger)
            hits.add(TourHit(w / 2f + 6f, bt + 72f, w / 2f + 6f + bw, bt + 116f, "clearyes"))
        }
        st.undo?.let { u ->
            val s = if (en) "Deleted" else "মুছে গেছে"; val a = if (en) "Undo" else "ফেরান"
            val bw = p.measure(s, 13f, false) + p.measure(a, 13f, true) + 74f
            val l = (w - bw) / 2f; val t = h - 50f
            Lux.shadow(p, l, t, l + bw, t + 38f, 19f, 0x33000000, 8f, 3f)
            val dark = c.toast
            val onDark = c.onToast
            p.rrect(l, t, l + bw, t + 38f, 19f, dark)
            p.text(s, l + 18f, t + 19f + 13f * 0.36f, 13f, false, onDark, 0)
            val accOnDark = AppTheme.ensure(c.accent, intArrayOf(dark), 4.5)
            glyph(p, "undo", l + bw - 30f - p.measure(a, 13f, true), t + 19f, 15f, accOnDark, 2f)
            p.text(a, l + bw - 18f, t + 19f + 13f * 0.36f, 13f, true, accOnDark, 2)
            hits.add(TourHit(l, t - 4f, l + bw, t + 42f, "undo"))
        }
        return contentH
    }

    private fun card(p: LuxPen, c: ClipPal, l: Float, t: Float, cw: Float, it: ClipItem, i: Int, st: ClipState, now: Long, en: Boolean,
                     hits: MutableList<TourHit>, cache: MutableMap<String, List<String>>, top: Float, h: Float) {
        if (t > h || t + CARD_H < top) return
        val r = l + cw; val b = t + CARD_H
        val dx = if (st.swipe == i) st.swipeDx else 0f
        if (dx < 0f) {
            p.rrect(l, t, r, b, 18f, c.danger)
            val reveal = -dx
            if (reveal > 30f) { glyph(p, "trash", r - min(reveal, 60f) / 2f - 4f, (t + b) / 2f - 8f, 20f, c.onDanger, 2f)
                p.text(if (en) "Delete" else "মুছুন", r - min(reveal, 60f) / 2f - 4f, (t + b) / 2f + 18f, 11.5f, true, c.onDanger, 1) }
        }
        p.save(); p.translate(dx, 0f)
        if (!c.dark) Lux.shadow(p, l, t, r, b, 18f, 0x14000000, 6f, 2f)
        val fill = if (st.press == i) AppTheme.mix(c.card, c.ink, 0.07f) else c.card
        p.rrect(l, t, r, b, 18f, fill)
        val ring = st.selecting && st.chosen.contains(it.text)
        p.strokeRRect(l + 0.5f, t + 0.5f, r - 0.5f, b - 0.5f, 17.5f, if (it.pinned || ring) 1.6f else 1f, if (it.pinned || ring) c.accent else c.line)
        // kind chip, time, pin mark
        val kl = kindLabel(it.kind, en); val kw = p.measure(kl, 11f, true) + 30f
        p.rrect(l + 10f, t + 10f, l + 10f + kw, t + 32f, 11f, c.chip)
        glyph(p, kindGlyph(it.kind), l + 22f, t + 21f, 13f, c.chipInk, 2f)
        p.text(kl, l + 31f, t + 21f + 11f * 0.36f, 11f, true, c.chipInk, 0)
        var rx = r - 12f
        val pick = if (st.selecting) st.chosen.indexOf(it.text) else -1
        if (st.selecting) {
            if (pick >= 0) { p.circle(rx - 8f, t + 21f, 10f, c.accent); p.text(num(pick + 1, en), rx - 8f, t + 21f + 11f * 0.36f, 11f, true, c.onAccent, 1) }
            else p.ring(rx - 8f, t + 21f, 9.5f, 1.4f, c.mut)
            rx -= 26f
        }
        if (it.pinned) { glyph(p, "pin", rx - 7f, t + 21f, 15f, c.accentInk, 2f); rx -= 20f }
        val ago = ago(now, it.at, en)
        if (p.measure(ago, 11f, false) < rx - (l + 16f + kw)) p.text(ago, rx, t + 21f + 11f * 0.36f, 11f, false, c.mut, 2)
        // body
        val bw = cw - 24f
        when (it.kind) {
            ClipKind.CODE -> if (st.hideSensitive && !it.pinned) {
                // v4.3: a verification code is not shown on screen (a tap still pastes it); it leaves soon by itself
                p.text("••• •••", l + 12f, t + 58f, 21f, true, c.ink, 0)
                p.text(if (en) "Hidden code · tap to paste" else "লুকানো কোড · ট্যাপে বসবে", l + 12f, t + 75f, 11f, false, c.mut, 0)
            } else {
                val code = ClipKind.code(it.text) ?: it.text.trim()
                p.text(spaced(code), l + 12f, t + 58f, 21f, true, c.ink, 0)
                val more = it.text.trim() != code
                if (more) p.text(cache.getOrPut("0|$bw|" + it.text) { lines(p, it.text, 11f, bw, 1) }.firstOrNull() ?: "", l + 12f, t + 75f, 11f, false, c.mut, 0)
            }
            ClipKind.PHONE, ClipKind.EMAIL -> {
                val ls = cache.getOrPut("1|$bw|" + it.text) { lines(p, it.text, 15f, bw, 2, true) }
                ls.forEachIndexed { k, ln -> p.text(ln, l + 12f, t + 55f + k * 19f, 15f, true, c.ink, 0) }
            }
            else -> {
                val ls = cache.getOrPut("2|$bw|" + it.text) { lines(p, it.text, 13.5f, bw, 2) }
                ls.forEachIndexed { k, ln -> p.text(ln, l + 12f, t + 53f + k * 19f, 13.5f, false, if (it.kind == ClipKind.LINK) c.accentInk else c.ink, 0) }
            }
        }
        p.restore()
        hits.add(TourHit(l, max(t, top), r, b, "card:$i"))
        if (st.menu == i) menuAt = floatArrayOf(l, t, r, b, if (it.pinned) 1f else 0f)
    }
    private var menuAt: FloatArray? = null

    /** The long-press menu over card [i] (drawn after every card, so its buttons are on top). */
    private fun menu(p: LuxPen, c: ClipPal, i: Int, en: Boolean, hits: MutableList<TourHit>) {
        val m = menuAt ?: return
        val l = m[0]; val t = m[1]; val r = m[2]; val b = m[3]; val pinned = m[4] > 0f
        hits.add(TourHit(0f, 0f, 10000f, 10000f, "menuclose"))
        p.rrect(l, t, r, b, 18f, Lux.a(c.card, 245)); p.strokeRRect(l + 0.5f, t + 0.5f, r - 0.5f, b - 0.5f, 17.5f, 1.4f, c.accent)
        val cw = r - l; val half = (cw - 30f) / 2f; val by = t + CARD_H / 2f
        pill(p, l + 10f, by - 20f, l + 10f + half, by + 20f, c.chip, if (pinned) (if (en) "Unpin" else "পিন সরান") else (if (en) "Pin" else "পিন"), 13f, c.chipInk)
        hits.add(TourHit(l + 6f, by - 26f, l + 14f + half, by + 26f, "pin:$i"))
        pill(p, r - 10f - half, by - 20f, r - 10f, by + 20f, c.danger, if (en) "Delete" else "মুছুন", 13f, c.onDanger)
        hits.add(TourHit(r - 14f - half, by - 26f, r - 6f, by + 26f, "del:$i"))
    }

    /** 482913 shows as «482 913». */
    private fun spaced(code: String) = if (code.length == 6 && code.all { it in '0'..'9' }) code.substring(0, 3) + " " + code.substring(3) else code

    private fun emptyState(p: LuxPen, c: ClipPal, w: Float, top: Float, h: Float, none: Boolean, en: Boolean) {
        val cx = w / 2f; val cy = top + (h - top) * 0.36f
        p.glow(cx, cy, 70f, Lux.a(c.accent, if (c.dark) 46 else 34))
        // a clipboard with two cards
        p.rrect(cx - 30f, cy - 34f, cx + 30f, cy + 38f, 12f, c.card); p.strokeRRect(cx - 29.5f, cy - 33.5f, cx + 29.5f, cy + 37.5f, 11.5f, 1.4f, c.line)
        p.rrect(cx - 13f, cy - 41f, cx + 13f, cy - 28f, 6f, c.accent)
        p.rrect(cx - 18f, cy - 16f, cx + 18f, cy - 10f, 3f, c.chip); p.rrect(cx - 18f, cy - 2f, cx + 12f, cy + 4f, 3f, c.chip); p.rrect(cx - 18f, cy + 12f, cx + 4f, cy + 18f, 3f, c.chip)
        // sparkles
        for ((sx, sy, s) in listOf(Triple(cx + 44f, cy - 28f, 7f), Triple(cx - 46f, cy + 6f, 5f), Triple(cx + 40f, cy + 26f, 4f))) {
            p.poly(floatArrayOf(sx, sy - s, sx + s * 0.28f, sy - s * 0.28f, sx + s, sy, sx + s * 0.28f, sy + s * 0.28f, sx, sy + s, sx - s * 0.28f, sy + s * 0.28f, sx - s, sy, sx - s * 0.28f, sy - s * 0.28f), true, true, 0f, c.accentInk)
        }
        val t1 = if (none) (if (en) "Copied text shows up here" else "কপি করা লেখা এখানে জমা হবে") else (if (en) "Nothing of this kind" else "এই ধরনের কিছু নেই")
        val t2 = if (none) (if (en) "Tap to paste · hold to pin or delete" else "ট্যাপ করলে বসে, চেপে ধরলে পিন বা মুছুন") else (if (en) "Pick «All» to see everything" else "সব দেখতে «সব» চাপুন")
        p.text(t1, cx, cy + 66f, 15f, true, c.ink, 1)
        p.text(t2, cx, cy + 88f, 12.5f, false, c.mut, 1)
    }
}

/**
 * v4.3 clipboard safety (pure, unit-tested in V43Test): what stays in the history and how several items are joined.
 * - pinned items always stay;
 * - anything that looks like a password, API key or card number is removed (nothing new like that is saved either,
 *   see [ClipGuard]);
 * - an unpinned verification code leaves after [codeMin] minutes (0 = only the normal auto-delete);
 * - everything else unpinned leaves after [expireH] hours (0 = kept).
 */
object ClipSafety {
    fun keep(text: String, pinned: Boolean, ageMs: Long, expireH: Int, codeMin: Int): Boolean {
        if (pinned) return true
        if (ClipGuard.looksSecret(text)) return false
        if (codeMin > 0 && ClipKind.of(text) == ClipKind.CODE && ageMs >= codeMin * 60_000L) return false
        if (expireH > 0 && ageMs >= expireH * 3_600_000L) return false
        return true
    }

    /** Several clips pasted or merged together: one per line, in the order they were picked, blank ones dropped. */
    fun join(parts: List<String>): String = parts.map { it.trimEnd() }.filter { it.isNotBlank() }.joinToString("\n")
}
