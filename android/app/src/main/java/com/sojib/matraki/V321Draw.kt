package com.sojib.matraki

import android.view.KeyEvent

/**
 * v3.21 drawn panels (pure [LuxPen] drawing in dp, shared by the keyboard and the JVM preview renderer):
 *  • [RewriteDraw]: the «রিরাইট» tab body of the translate panel
 *  • [CursorDraw]: «কার্সর ও এডিট» (arrows, home/end, select word/all, copy, cut, paste, undo/redo, delete)
 *  • [KbPreviewDraw]: the live keyboard-height preview in Settings
 * plus [Icons] (drawn line icons: no arrow glyphs in Bangla text) and [SplitLayout] (split keyboard geometry).
 * Colours come from the keyboard theme through [ClipPal] (text ≥ 4.5:1 on every surface).
 */
object Icons {
    /** A line icon centred on (cx, cy), [s] dp wide. */
    fun draw(p: LuxPen, id: String, cx: Float, cy: Float, s: Float, col: Int, w: Float = 1.9f) {
        val h = s / 2f
        fun arrow(dx: Float, dy: Float) {
            // shaft from the back to the tip, then the head
            val tx = cx + dx * h * 0.85f; val ty = cy + dy * h * 0.85f
            val bx = cx - dx * h * 0.85f; val by = cy - dy * h * 0.85f
            p.line(bx, by, tx, ty, w, col)
            val k = h * 0.5f
            p.poly(floatArrayOf(tx - dx * k - dy * k, ty - dy * k + dx * k, tx, ty, tx - dx * k + dy * k, ty - dy * k - dx * k), false, false, w, col)
        }
        when (id) {
            "left" -> arrow(-1f, 0f)
            "right" -> arrow(1f, 0f)
            "up" -> arrow(0f, -1f)
            "down" -> arrow(0f, 1f)
            "home" -> { p.line(cx - h * 0.85f, cy - h * 0.8f, cx - h * 0.85f, cy + h * 0.8f, w, col)
                p.line(cx + h * 0.85f, cy, cx - h * 0.5f, cy, w, col)
                p.poly(floatArrayOf(cx - h * 0.05f, cy - h * 0.45f, cx - h * 0.5f, cy, cx - h * 0.05f, cy + h * 0.45f), false, false, w, col) }
            "end" -> { p.line(cx + h * 0.85f, cy - h * 0.8f, cx + h * 0.85f, cy + h * 0.8f, w, col)
                p.line(cx - h * 0.85f, cy, cx + h * 0.5f, cy, w, col)
                p.poly(floatArrayOf(cx + h * 0.05f, cy - h * 0.45f, cx + h * 0.5f, cy, cx + h * 0.05f, cy + h * 0.45f), false, false, w, col) }
            "select" -> { p.line(cx, cy - h * 0.8f, cx, cy + h * 0.8f, w, col)
                p.line(cx - h * 0.35f, cy - h * 0.8f, cx + h * 0.35f, cy - h * 0.8f, w, col); p.line(cx - h * 0.35f, cy + h * 0.8f, cx + h * 0.35f, cy + h * 0.8f, w, col) }
            "word" -> { p.strokeRRect(cx - h * 0.9f, cy - h * 0.5f, cx + h * 0.9f, cy + h * 0.5f, h * 0.25f, w, col)
                p.line(cx - h * 0.5f, cy, cx + h * 0.5f, cy, w, col) }
            "all" -> { val a = h * 0.85f; val b = h * 0.35f
                for ((sx, sy) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)) {
                    p.poly(floatArrayOf(cx + sx * a, cy + sy * (a - b), cx + sx * a, cy + sy * a, cx + sx * (a - b), cy + sy * a), false, false, w, col) }
                p.line(cx - h * 0.4f, cy, cx + h * 0.4f, cy, w, col) }
            "copy" -> { p.strokeRRect(cx - h * 0.75f, cy - h * 0.45f, cx + h * 0.35f, cy + h * 0.85f, h * 0.18f, w, col)
                p.poly(floatArrayOf(cx - h * 0.35f, cy - h * 0.55f, cx - h * 0.35f, cy - h * 0.85f, cx + h * 0.75f, cy - h * 0.85f, cx + h * 0.75f, cy + h * 0.45f, cx + h * 0.48f, cy + h * 0.45f), false, false, w, col) }
            "cut" -> { p.ring(cx - h * 0.45f, cy + h * 0.5f, h * 0.28f, w, col); p.ring(cx + h * 0.45f, cy + h * 0.5f, h * 0.28f, w, col)
                p.line(cx - h * 0.28f, cy + h * 0.28f, cx + h * 0.45f, cy - h * 0.85f, w, col); p.line(cx + h * 0.28f, cy + h * 0.28f, cx - h * 0.45f, cy - h * 0.85f, w, col) }
            "paste" -> { p.strokeRRect(cx - h * 0.7f, cy - h * 0.65f, cx + h * 0.7f, cy + h * 0.9f, h * 0.18f, w, col)
                p.rrect(cx - h * 0.35f, cy - h * 0.9f, cx + h * 0.35f, cy - h * 0.5f, h * 0.12f, col)
                p.line(cx - h * 0.35f, cy + h * 0.05f, cx + h * 0.35f, cy + h * 0.05f, w, col); p.line(cx - h * 0.35f, cy + h * 0.45f, cx + h * 0.2f, cy + h * 0.45f, w, col) }
            "undo", "redo" -> { val m = if (id == "undo") 1f else -1f
                p.arc(cx, cy + h * 0.1f, h * 0.65f, if (m > 0) 200f else -20f, if (m > 0) 250f else -250f, w, col)
                val ax = cx - m * h * 0.62f; val ay = cy - h * 0.12f
                p.poly(floatArrayOf(ax - m * h * 0.05f, ay - h * 0.5f, ax, ay, ax + m * h * 0.5f, ay - h * 0.05f), false, false, w, col) }
            "del" -> { p.poly(floatArrayOf(cx - h * 0.95f, cy, cx - h * 0.45f, cy - h * 0.65f, cx + h * 0.9f, cy - h * 0.65f, cx + h * 0.9f, cy + h * 0.65f, cx - h * 0.45f, cy + h * 0.65f), true, false, w, col)
                p.line(cx - h * 0.05f, cy - h * 0.28f, cx + h * 0.5f, cy + h * 0.28f, w, col); p.line(cx + h * 0.5f, cy - h * 0.28f, cx - h * 0.05f, cy + h * 0.28f, w, col) }
            "keys" -> { p.strokeRRect(cx - h * 0.95f, cy - h * 0.6f, cx + h * 0.95f, cy + h * 0.6f, h * 0.2f, w, col)
                for (r in 0..1) for (i in 0..3) p.circle(cx - h * 0.6f + i * h * 0.4f, cy - h * 0.22f + r * h * 0.3f, w * 0.55f, col)
                p.line(cx - h * 0.45f, cy + h * 0.33f, cx + h * 0.45f, cy + h * 0.33f, w, col) }
            "back" -> p.poly(floatArrayOf(cx + h * 0.3f, cy - h * 0.7f, cx - h * 0.4f, cy, cx + h * 0.3f, cy + h * 0.7f), false, false, w, col)
            "lock" -> { p.rrect(cx - h * 0.75f, cy - h * 0.1f, cx + h * 0.75f, cy + h * 0.9f, h * 0.2f, col)
                p.arc(cx, cy - h * 0.1f, h * 0.48f, 180f, 180f, w, col); p.line(cx - h * 0.48f, cy - h * 0.1f, cx - h * 0.48f, cy - h * 0.25f, w, col)
                p.line(cx + h * 0.48f, cy - h * 0.1f, cx + h * 0.48f, cy - h * 0.25f, w, col) }
            "spark" -> { for (a in 0 until 4) { val r = Math.toRadians(a * 45.0); val dx = (Math.cos(r) * h * 0.85).toFloat(); val dy = (Math.sin(r) * h * 0.85).toFloat(); p.line(cx - dx, cy - dy, cx + dx, cy + dy, w, col) } }
        }
    }
}

// ============================================================================================== rewrite
class RewriteState {
    var mode = Rewrite.Mode.POLITE
    var source = ""
    var fromSel = false
    /** 0 nothing to rewrite, 1 working, 2 result, 3 error, 4 blocked (private / password) */
    var status = 0
    var result: String? = null
    var message: String? = null
    var press: String? = null
    var scroll = 0f
}

object RewriteDraw {
    const val CHIP_H = 30f
    /** Draws the tab body ([w] × [h] dp) and fills [hits]; returns the result text's full height (for scrolling). */
    fun draw(p: LuxPen, c: ClipPal, w: Float, h: Float, st: RewriteState, en: Boolean, hits: MutableList<TourHit>): Float {
        hits.clear()
        fun L(b: String, e: String) = if (en) e else b
        val m = 10f
        p.rrect(0f, 0f, w, h, 0f, c.bg)
        // source line
        var y = 2f
        val srcH = 38f
        p.rrect(m, y, w - m, y + srcH, 12f, c.card); p.strokeRRect(m + 0.5f, y + 0.5f, w - m - 0.5f, y + srcH - 0.5f, 12f, 1f, c.line)
        val tag = if (st.fromSel) L("সিলেক্ট করা লেখা", "Selected text") else L("কার্সরের আগের লেখা", "Text before the cursor")
        p.text(tag, m + 12f, y + 14f, 10.5f, false, c.mut, 0)
        val srcLine = st.source.replace('\n', ' ').trim().ifEmpty { L("আগে কিছু লিখুন বা সিলেক্ট করুন", "Type or select some text first") }
        p.text(HelpTour.ellipsize(p, srcLine, 13.5f, w - 2 * m - 24f), m + 12f, y + 31f, 13.5f, false, if (st.source.isBlank()) c.mut else c.ink, 0)
        y += srcH + 7f
        // mode chips: two rows of three
        val modes = Rewrite.Mode.values()
        val cw = (w - 2 * m - 2 * 6f) / 3f
        for ((i, md) in modes.withIndex()) {
            val col = i % 3; val row = i / 3
            val l = m + col * (cw + 6f); val t = y + row * (CHIP_H + 6f)
            val on = md == st.mode
            val pressed = st.press == "mode:" + md.id
            if (on) p.rrect(l, t, l + cw, t + CHIP_H, CHIP_H / 2f, c.accent)
            else { p.rrect(l, t, l + cw, t + CHIP_H, CHIP_H / 2f, if (pressed) c.line else c.chip) }
            val label = if (en) md.en else md.bn
            p.text(HelpTour.ellipsize(p, label, 13f, cw - 12f, on), l + cw / 2f, t + 20f, 13f, on, if (on) c.onAccent else c.chipInk, 1)
            hits.add(TourHit(l, t, l + cw, t + CHIP_H, "mode:" + md.id))
        }
        y += 2 * CHIP_H + 6f + 7f
        // result box
        val btnH = 40f
        val boxB = h - btnH - 12f
        val boxT = y
        p.rrect(m, boxT, w - m, boxB, 14f, c.card); p.strokeRRect(m + 0.5f, boxT + 0.5f, w - m - 0.5f, boxB - 0.5f, 14f, 1f, if (st.status == 2) c.accentInk else c.line)
        var full = 0f
        p.save(); p.clipRRect(m, boxT, w - m, boxB, 14f)
        when (st.status) {
            0 -> p.text(L("লেখা সিলেক্ট করুন বা কিছু লিখে আবার খুলুন", "Select text or type something, then open again"), w / 2f, (boxT + boxB) / 2f + 5f, 13f, false, c.mut, 1)
            1 -> { p.text(L("এআই লিখছে…", "AI is rewriting…"), w / 2f, (boxT + boxB) / 2f + 5f, 14f, false, c.mut, 1)
                val dx = w / 2f - 14f; for (i in 0..2) p.circle(dx + i * 14f, (boxT + boxB) / 2f + 20f, 2.6f, c.accentInk) }
            2, 3, 4 -> {
                val txt = if (st.status == 2) st.result.orEmpty() else st.message.orEmpty()
                val size = if (st.status == 2) 15.5f else 13.5f
                val col = if (st.status == 2) c.ink else c.chipInk
                val lines = ArrayList<String>()
                for (para in txt.split('\n')) { if (para.isBlank()) lines.add("") else lines.addAll(HelpTour.wrap(p, para, size, w - 2 * m - 28f)) }
                val lh = size * 1.45f
                full = lines.size * lh + 20f
                var ty = boxT + 12f + size - st.scroll
                for (ln in lines) { if (ty > boxT - lh && ty < boxB + lh) p.text(ln, m + 14f, ty, size, false, col, 0); ty += lh }
                if (st.status == 3) p.text(L("আবার চেষ্টা করতে এখানে চাপুন", "Tap here to try again"), m + 14f, minOf(ty + 4f, boxB - 10f), 12.5f, true, c.accentInk, 0)
            }
        }
        p.restore()
        hits.add(TourHit(m, boxT, w - m, boxB, "result"))
        // buttons: «বসান» «কপি» «বাতিল»
        val by = h - btnH - 6f
        val gap = 8f
        val unit = (w - 2 * m - 2 * gap) / 3.4f
        val ws = floatArrayOf(unit * 1.4f, unit, unit)
        val ids = listOf("insert", "copy", "cancel")
        val labels = listOf(L("বসান", "Insert"), L("কপি", "Copy"), L("বাতিল", "Cancel"))
        var x = m
        for (i in 0..2) {
            val r = x + ws[i]
            val enabled = i == 2 || st.status == 2
            val pressed = st.press == ids[i]
            if (i == 0) {
                p.saveAlpha(if (enabled) 1f else 0.45f)
                p.rrect(x, by, r, by + btnH, 12f, c.accent); if (pressed) p.rrect(x, by, r, by + btnH, 12f, 0x22000000)
                p.text(labels[i], (x + r) / 2f, by + 26f, 15f, true, c.onAccent, 1); p.restore()
            } else {
                p.saveAlpha(if (enabled) 1f else 0.45f)
                p.rrect(x, by, r, by + btnH, 12f, if (pressed) c.line else c.chip)
                p.text(labels[i], (x + r) / 2f, by + 26f, 15f, false, c.chipInk, 1); p.restore()
            }
            hits.add(TourHit(x, by, r, by + btnH, ids[i]))
            x = r + gap
        }
        return full
    }

    /** Spoken names (TalkBack). */
    fun label(a: String, st: RewriteState, en: Boolean): String {
        fun L(b: String, e: String) = if (en) e else b
        return when {
            a.startsWith("mode:") -> Rewrite.mode(a.substringAfter(':')).let { L("ধরন: ", "Style: ") + if (en) it.en else it.bn }
            a == "result" -> st.result ?: st.message ?: ""
            a == "insert" -> L("বসান", "Insert")
            a == "copy" -> L("কপি", "Copy")
            a == "cancel" -> L("বাতিল", "Cancel")
            else -> a
        }
    }
}

// ============================================================================================== cursor bar
/** What each «কার্সর ও এডিট» button sends (unit tested). */
object CursorActions {
    class KeyAct(val code: Int, val meta: Int)
    val repeat = setOf("left", "right", "up", "down", "del")

    /** Arrow / home / end keys (with shift while «বাছাই» is on) and undo / redo as Ctrl+Z / Ctrl+Shift+Z. */
    fun key(a: String, selecting: Boolean): KeyAct? {
        val sh = if (selecting) KeyEvent.META_SHIFT_ON else 0
        return when (a) {
            "left" -> KeyAct(KeyEvent.KEYCODE_DPAD_LEFT, sh)
            "right" -> KeyAct(KeyEvent.KEYCODE_DPAD_RIGHT, sh)
            "up" -> KeyAct(KeyEvent.KEYCODE_DPAD_UP, sh)
            "down" -> KeyAct(KeyEvent.KEYCODE_DPAD_DOWN, sh)
            "home" -> KeyAct(KeyEvent.KEYCODE_MOVE_HOME, sh)
            "end" -> KeyAct(KeyEvent.KEYCODE_MOVE_END, sh)
            "undo" -> KeyAct(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
            "redo" -> KeyAct(KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON)
            else -> null
        }
    }

    /** Editor context-menu actions (InputConnection.performContextMenuAction). */
    fun menu(a: String): Int? = when (a) {
        "all" -> android.R.id.selectAll
        "copy" -> android.R.id.copy
        "cut" -> android.R.id.cut
        "paste" -> android.R.id.paste
        "undo" -> android.R.id.undo
        "redo" -> android.R.id.redo
        else -> null
    }

    private fun wordChar(c: Char) = c.isLetterOrDigit() || c in '\u0980'..'\u09FF' || c == '_' || c == '\u200C' || c == '\u200D' || c == '\''

    /** The word around the cursor: how many chars back and forward it reaches ([0,0] = no word there). */
    fun wordAt(before: String, after: String): IntArray {
        var b = 0; while (b < before.length && wordChar(before[before.length - 1 - b])) b++
        var f = 0; while (f < after.length && wordChar(after[f])) f++
        if (b == 0 && f == 0) {
            // cursor right after a word and a space: take the previous word
            var s = before.length; while (s > 0 && before[s - 1] == ' ') s--
            var e = s; while (e > 0 && wordChar(before[e - 1])) e--
            if (s > e) return intArrayOf(before.length - e, -(before.length - s))
        }
        return intArrayOf(b, f)
    }
}

class CursorState { var selecting = false; var press: String? = null }

object CursorDraw {
    class Btn(val id: String, val icon: String, val bn: String, val en: String)
    val nav = listOf(
        Btn("home", "home", "শুরু", "Start"), Btn("up", "up", "", ""), Btn("end", "end", "শেষ", "End"),
        Btn("left", "left", "", ""), Btn("select", "select", "বাছাই", "Select"), Btn("right", "right", "", ""),
        Btn("word", "word", "শব্দ", "Word"), Btn("down", "down", "", ""), Btn("all", "all", "সব", "All"))
    val edit = listOf(
        Btn("copy", "copy", "কপি", "Copy"), Btn("cut", "cut", "কাট", "Cut"), Btn("paste", "paste", "পেস্ট", "Paste"),
        Btn("undo", "undo", "আনডু", "Undo"), Btn("redo", "redo", "রিডু", "Redo"), Btn("del", "del", "মুছুন", "Delete"))
    val spoken = mapOf("up" to ("উপরে" to "Up"), "down" to ("নিচে" to "Down"), "left" to ("বামে" to "Left"), "right" to ("ডানে" to "Right"),
        "back" to ("কিবোর্ডে ফিরুন" to "Back to keys"), "word" to ("শব্দ বাছুন" to "Select word"), "all" to ("সব বাছুন" to "Select all"),
        "select" to ("বাছাই চালু/বন্ধ" to "Selection on/off"))

    fun draw(p: LuxPen, c: ClipPal, w: Float, h: Float, st: CursorState, en: Boolean, hits: MutableList<TourHit>) {
        hits.clear()
        fun L(b: String, e: String) = if (en) e else b
        p.rrect(0f, 0f, w, h, 0f, c.bg)
        val m = 8f
        // head
        val headH = 34f
        p.text(L("কার্সর ও এডিট", "Cursor & edit"), m + 6f, 23f, 15.5f, true, c.ink, 0)
        if (st.selecting) {
            val t = L("বাছাই চালু", "Selecting"); val tw = p.measure(t, 12f, true) + 20f
            p.rrect(w - m - tw, 7f, w - m, 29f, 11f, c.accent); p.text(t, w - m - tw / 2f, 22.5f, 12f, true, c.onAccent, 1)
        } else p.text(L("চেপে ধরলে বারবার সরে", "Hold an arrow to repeat"), w - m - 4f, 22.5f, 11.5f, false, c.mut, 2)
        val top = headH + 2f
        val bottomH = 40f
        val gridB = h - bottomH - 12f
        val gap = 6f
        val rows = 3
        val rh = (gridB - top - gap * (rows - 1)) / rows
        val leftW = (w - 2 * m - 10f) * 0.5f
        fun grid(btns: List<Btn>, l: Float, gw: Float, cols: Int) {
            val cw = (gw - gap * (cols - 1)) / cols
            btns.forEachIndexed { i, b ->
                val x = l + (i % cols) * (cw + gap); val y = top + (i / cols) * (rh + gap)
                val sel = b.id == "select" && st.selecting
                val pressed = st.press == b.id
                val arrow = b.bn.isEmpty()
                p.rrect(x, y, x + cw, y + rh, 11f, if (sel) c.accent else if (pressed) c.line else if (arrow) c.card else c.chip)
                if (!sel && arrow) p.strokeRRect(x + 0.5f, y + 0.5f, x + cw - 0.5f, y + rh - 0.5f, 11f, 1f, c.line)
                val ink = if (sel) c.onAccent else if (arrow) c.ink else c.chipInk
                if (arrow) Icons.draw(p, b.icon, x + cw / 2f, y + rh / 2f, minOf(22f, rh * 0.5f), ink, 2.2f)
                else {
                    val showLabel = rh >= 40f
                    val iy = if (showLabel) y + rh / 2f - 7f else y + rh / 2f
                    Icons.draw(p, b.icon, x + cw / 2f, iy, minOf(18f, rh * 0.42f), ink, 1.8f)
                    if (showLabel) p.text(HelpTour.ellipsize(p, if (en) b.en else b.bn, 11.5f, cw - 6f, sel), x + cw / 2f, y + rh / 2f + 17f, 11.5f, sel, ink, 1)
                }
                hits.add(TourHit(x, y, x + cw, y + rh, b.id))
            }
        }
        grid(nav, m, leftW, 3)
        grid(edit.take(6), m + leftW + 10f, w - 2 * m - leftW - 10f, 3)
        // the third right row: back to the keys (wide, accent)
        val rl = m + leftW + 10f; val ry = top + 2 * (rh + gap)
        p.rrect(rl, ry, w - m, ry + rh, 11f, if (st.press == "back") c.line else c.accent)
        Icons.draw(p, "keys", rl + 26f, ry + rh / 2f, 20f, c.onAccent, 1.7f)
        p.text(L("কিবোর্ডে ফিরুন", "Back to keys"), (rl + 40f + w - m) / 2f, ry + rh / 2f + 5f, 14f, true, c.onAccent, 1)
        hits.add(TourHit(rl, ry, w - m, ry + rh, "back"))
        // bottom hint
        p.text(L("«বাছাই» চালু থাকলে তীরগুলো লেখা সিলেক্ট করে", "With «Select» on, the arrows select text"), w / 2f, h - bottomH / 2f - 2f, 12f, false, c.mut, 1)
    }

    fun label(a: String, en: Boolean): String {
        spoken[a]?.let { return if (en) it.second else it.first }
        val b = (nav + edit).firstOrNull { it.id == a } ?: return a
        return if (en) b.en else b.bn
    }
}

// ============================================================================================== height preview + split
object SplitLayout {
    const val MIN_DP = 600
    fun active(enabled: Boolean, widthDp: Int, oneHand: Int, floating: Boolean) = enabled && widthDp >= MIN_DP && oneHand == 0 && !floating
    fun gap(width: Float) = width * 0.16f
    /** A key laid out on (width − gap): left half stays, right half moves by [gap], a space bar across the middle stretches. */
    fun place(x: Float, w: Float, mid: Float, gap: Float, stretch: Boolean): FloatArray = when {
        stretch && x < mid - 0.5f && x + w > mid + 0.5f -> floatArrayOf(x, w + gap)
        x + w / 2f < mid -> floatArrayOf(x, w)
        else -> floatArrayOf(x + gap, w)
    }
}

object KbPreviewDraw {
    private val rowsLatin = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    /** Preview height (dp) for [pct] at scale [k]. */
    fun height(pct: Int, k: Float) = (8f + 4 * 54f * pct / 100f) * k + 8f
    /** A small drawn keyboard at [pct] % height, keys in the theme's colours (scale [k] of the real size). */
    fun draw(p: LuxPen, th: Theme, w: Float, pct: Int, split: Boolean, k: Float, en: Boolean): Float {
        val h = height(pct, k)
        p.rrect(0f, 0f, w, h, 14f, th.bg)
        val kh = 54f * pct / 100f * k
        val gx = 3f * k + 1f; val gy = 4f * k + 1f
        val gap = if (split) SplitLayout.gap(w) else 0f
        val inner = w - gap - 8f
        val mid = 4f + inner / 2f
        var y = 4f + 4f * k
        val unit = inner / 10f
        val keyInk = AppTheme.ensure(th.text, intArrayOf(th.key), 4.5)
        for ((ri, r) in rowsLatin.withIndex()) {
            var x = 4f + (inner - unit * r.length) / 2f
            if (ri == 2) x = 4f + unit * 1.5f
            if (ri == 2) {
                val pl = SplitLayout.place(4f, unit * 1.5f, mid, gap, false)
                p.rrect(pl[0] + gx / 2f, y + gy / 2f, pl[0] + pl[1] - gx / 2f, y + kh - gy / 2f, 5f * k + 1f, th.special)
            }
            for (ch in r) {
                val pl = SplitLayout.place(x, unit, mid, gap, false)
                p.rrect(pl[0] + gx / 2f, y + gy / 2f, pl[0] + pl[1] - gx / 2f, y + kh - gy / 2f, 5f * k + 1f, th.key)
                p.text(ch.toString(), pl[0] + pl[1] / 2f, y + kh / 2f + 4.5f * k + 1f, 15f * k + 2f, false, keyInk, 1)
                x += unit
            }
            if (ri == 2) {
                val pl = SplitLayout.place(x, unit * 1.5f, mid, gap, false)
                p.rrect(pl[0] + gx / 2f, y + gy / 2f, pl[0] + pl[1] - gx / 2f, y + kh - gy / 2f, 5f * k + 1f, th.special)
            }
            y += kh
        }
        // bottom row: 123, language, space, ।, enter
        val ws = floatArrayOf(1.5f, 1f, 5f, 1f, 1.5f)
        var x = 4f
        for ((i, wu) in ws.withIndex()) {
            val pl = SplitLayout.place(x, unit * wu, mid, gap, i == 2)
            val col = if (i == 1 || i == 4) th.accent else if (i == 2) th.key else th.special
            p.rrect(pl[0] + gx / 2f, y + gy / 2f, pl[0] + pl[1] - gx / 2f, y + kh - gy / 2f, 5f * k + 1f, col)
            x += unit * wu
        }
        return h
    }
}
