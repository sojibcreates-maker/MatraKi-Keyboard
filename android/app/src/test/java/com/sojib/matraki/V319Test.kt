package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Calendar

/**
 * v3.19 «কীভাবে ব্যবহার করবেন» keyboard tour: the tips match the keyboard (6-icon toolbar, real gestures), Bangla
 * text rules (no arrow glyph, no lone vowel signs, no Arabic script, «» quotes), the @today date is worked out live,
 * search finds every feature, every colour pair is ≥ 4.5:1 for every app palette, and nothing is drawn outside the page.
 */
class V319Test {
    private fun c(a: Int, b: Int) = AppTheme.contrast(a, b)

    /** A pen that draws nothing, measures text roughly like Tiro Bangla, and records where text lands. */
    private class RecPen : LuxPen {
        val texts = ArrayList<FloatArray>()
        val strings = ArrayList<String>()
        override fun save() {}
        override fun saveAlpha(a: Float) {}
        override fun restore() {}
        var tx = 0f; var ty = 0f
        override fun translate(dx: Float, dy: Float) { tx += dx; ty += dy }
        override fun clipRRect(l: Float, t: Float, r: Float, b: Float, rad: Float) {}
        override fun tiltY(deg: Float, cx: Float, cy: Float) {}
        override fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) {}
        override fun strokeRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, color: Int) {}
        override fun circle(cx: Float, cy: Float, r: Float, color: Int) {}
        override fun ring(cx: Float, cy: Float, r: Float, w: Float, color: Int) {}
        override fun strokeOval(l: Float, t: Float, r: Float, b: Float, w: Float, color: Int) {}
        override fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, color: Int) {}
        override fun poly(xy: FloatArray, closed: Boolean, fill: Boolean, w: Float, color: Int) {}
        override fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, w: Float, color: Int) {}
        override fun pie(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, color: Int) {}
        override fun gradRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, g: Grad) {}
        override fun gradStroke(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, g: Grad) {}
        override fun gradCircle(cx: Float, cy: Float, r: Float, g: Grad) {}
        override fun gradPoly(xy: FloatArray, g: Grad) {}
        override fun glow(cx: Float, cy: Float, r: Float, color: Int) {}
        private fun rec(s: String, x: Float, size: Float, bold: Boolean, align: Int) {
            val w = measure(s, size, bold); val x0 = when (align) { 1 -> x - w / 2f; 2 -> x - w; else -> x }
            texts.add(floatArrayOf(x0 + tx, x0 + w + tx)); strings.add(s)
        }
        override fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, color: Int, align: Int) = rec(s, x, size, bold, align)
        override fun gradText(s: String, x: Float, y: Float, size: Float, bold: Boolean, align: Int, g: Grad) = rec(s, x, size, bold, align)
        override fun measure(s: String, size: Float, bold: Boolean): Float = s.length * size * (if (bold) 0.5f else 0.47f)
        override fun logo(l: Float, t: Float, size: Float) {}
    }

    private fun bnTexts(): List<String> {
        val l = ArrayList<String>()
        HelpTour.tools.forEach { l += listOf(it.label.bn, it.title.bn, it.body.bn, it.sample.bn) + it.chips.map { c -> c.bn } }
        HelpTour.gestures.forEach { l += listOf(it.title.bn, it.sub.bn, it.how.bn) }
        HelpTour.smart.indices.forEach { l += listOf(HelpTour.smart[it].title.bn, HelpTour.smart[it].sub.bn, HelpTour.smartHow(it, false)) }
        HelpTour.items.forEach { l += listOf(it.title.bn, it.sub.bn, HelpTour.howOf(it, false)) }
        l += HelpTour.groups.map { it.bn } + HelpTour.tabs.map { it.bn }
        return l
    }

    @Test fun toolbarMatchesTheKeyboard() {
        assertEquals(listOf("emoji", "clip", "mic", "translate", "onehand", "settings"), HelpTour.tools.map { it.id })
        // v4.1: the toolbar is the user's own (ToolbarTools); its default is the same six ids, in the same order
        assertEquals(HelpTour.tools.map { it.id }, ToolbarTools.DEFAULT)
        val src = listOf(File("src/main/java/com/sojib/matraki/Panels.kt"), File("app/src/main/java/com/sojib/matraki/Panels.kt")).first { it.exists() }.readText()
        assertTrue(src.substringAfter("fun showTools()").substringBefore("spread evenly").contains("ids.map { ToolIcons.res(it) to it }") /* v4.3: the toolbar ids plus the optional undo button */)
        // no tip points at toolbar icons that are gone (wand, fancy-font T, select/edit, calculator)
        val all = (bnTexts() + HelpTour.items.map { HelpTour.howOf(it, true) }).joinToString("\n")
        for (bad in listOf("জাদুদণ্ড", "🪄", "টুলবারের T", "সিলেক্ট আইকন", "টুলবারের ক্যালকুলেটর", "wand", "Tap T", "select icon", "Toolbar calculator", "𝐁"))
            assertFalse("stale tip: $bad", all.contains(bad))
    }

    @Test fun gesturesAreTheRealOnes() {
        val g = HelpTour.gestures.associateBy { it.kind }
        // space: drag = cursor, long-press = layout picker (never «swipe space to switch layout»)
        assertTrue(g["cursor"]!!.how.bn.contains("কার্সর") && g["cursor"]!!.how.bn.contains("স্পেস"))
        assertTrue(g["hold"]!!.how.bn.contains("চেপে ধরলে") && g["hold"]!!.how.bn.contains("«অন্য কিবোর্ড»"))
        assertTrue(g["lang"]!!.how.bn.contains("ভাষার কী"))
        // swipe-up types the key's non-letter alternate (q → 1, a → @), which the tip says
        val rows = Layouts.phonetic()
        assertEquals("1", rows[0][0].swipeAlt(false)); assertEquals("@", rows[1][0].swipeAlt(false)); assertEquals("3", rows[0][2].swipeAlt(false))
        assertTrue(g["up"]!!.how.bn.contains("1 থেকে 0") && g["up"]!!.how.bn.contains("@"))
        // the language key in the phonetic layout is the one left of space
        val bottom = rows.last().map { it.type }
        assertEquals(bottom.indexOf(KType.SPACE) - 1, bottom.indexOf(KType.LANG))
        // voice is never called offline
        val voice = HelpTour.tools.first { it.id == "mic" }
        for (s in listOf(voice.body.bn, voice.body.en)) { assertFalse(s.contains("অফলাইন") || s.contains("ইন্টারনেট ছাড়া") || s.lowercase().contains("offline")) }
        assertTrue(voice.body.bn.contains("ইন্টারনেট") && voice.body.en.contains("internet"))
    }

    @Test fun banglaTextRules() {
        val lone = Regex("(^|[\\s«(])[\\u0981-\\u0983\\u09BC\\u09BE-\\u09CD\\u09D7]")
        for (s in bnTexts()) {
            assertFalse("arrow glyph: $s", s.any { it in "→←⇄↔↕⇒" })
            assertFalse("lone vowel sign: $s", lone.containsMatchIn(s))
            assertFalse("Arabic script: $s", s.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF' })
            if (s.any { it in '\u0980'..'\u09FF' }) assertFalse("use «» quotes: $s", s.any { it == '"' || it == '“' || it == '”' })
            assertEquals("«» balanced: $s", s.count { it == '«' }, s.count { it == '»' })
        }
    }

    @Test fun todayIsWorkedOutLive() {
        val d1 = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 4) }
        assertTrue(HelpTour.dateHow(false, d1).contains("«৪ ডিসেম্বর ২০২৬, শুক্রবার»"))
        val d2 = Calendar.getInstance().apply { clear(); set(2027, Calendar.APRIL, 14) }
        assertTrue(HelpTour.dateHow(false, d2).contains("১৪ এপ্রিল ২০২৭, বুধবার"))
        assertTrue(HelpTour.dateHow(true, d2).contains("১৪ এপ্রিল ২০২৭"))
        // the page itself uses the clock
        assertTrue(HelpTour.smartHow(HelpTour.smart.indexOfFirst { it.id == "date" }, false).contains(SmartTools.banglaDate()))
        val i = HelpTour.smart.indexOfFirst { it.id == "date" }
        assertEquals(SmartTools.banglaDate(), HelpTour.smartDemo(i).first())
    }

    @Test fun smartExamplesComeFromSmartTools() {
        fun demo(id: String) = HelpTour.smartDemo(HelpTour.smart.indexOfFirst { it.id == id })
        assertEquals("৭৫", demo("calc").first())
        assertEquals("বারো লক্ষ পঞ্চাশ হাজার টাকা মাত্র", demo("words").first())
        assertEquals("আসসালামু আলাইকুম", demo("snip").first())
        assertTrue(HelpTour.smart.first { it.id == "calc" }.how.bn.contains("৭৫"))
        assertEquals("৳৫০০", SmartTools.phoneticSpecial("500tk"))
    }

    @Test fun searchFindsEveryFeature() {
        for (it in HelpTour.items) {
            assertTrue(it.id, HelpTour.search(it.title.bn, false).any { r -> r.id == it.id })
            assertTrue(it.id, HelpTour.search(it.title.en.lowercase(), true).any { r -> r.id == it.id })
            assertTrue(it.target, Regex("^(tool:[0-5]|gest:[0-5]|smart:[0-9]+|page:(themes|layouts|layout|sub:(typing|voice|privacy|backup|smart)))$").matches(it.target))
        }
        assertTrue(HelpTour.search("মুছা", false).any { it.id == "gest_del" })
        assertTrue(HelpTour.search("delete", true).any { it.id == "gest_del" })
        assertTrue(HelpTour.search("@today", false).any { it.id == "smart_date" })
        assertTrue(HelpTour.search("বিজয়", false).any { it.id == "tool_translate" })
        assertTrue(HelpTour.search("লেখা", false).size >= 4)
        assertTrue(HelpTour.search("xyzq", false).isEmpty())
        assertTrue(HelpTour.search("   ", false).isEmpty())
        // the list covers everything asked for
        val ids = HelpTour.items.map { it.id }.toSet()
        for (need in listOf("smart_sugg", "smart_auto", "smart_otp", "smart_num", "smart_calc", "smart_words", "smart_date", "smart_snip", "gap", "rows", "theme", "hand", "float", "tool_mic", "tool_translate", "tool_onehand"))
            assertTrue(need, need in ids)
        assertEquals(HelpTour.groups.size, HelpTour.items.map { it.group }.toSet().size)
    }

    @Test fun contrastOnEveryPalette() {
        val pals = listOf(AppTheme.lux, AppTheme.paper, AppTheme.onyx) + Themes.all.values.map { AppTheme.from(it.second) }
        for ((pi, a) in pals.withIndex()) {
            val t = TourPal.of(a)
            fun ok(what: String, fg: Int, bg: Int) = assertTrue("palette $pi $what %.2f".format(c(fg, bg)), c(fg, bg) >= 4.5)
            for (bg in intArrayOf(t.card, t.page)) { ok("ink", t.ink, bg); ok("mut", t.mut, bg); ok("goldText", t.goldText, bg) }
            ok("goldText/soft", t.goldText, t.soft); ok("ink/soft", t.ink, t.soft)
            for (g in t.gold) ok("onGold", t.onGold, g)
            ok("dkey", t.dkeyText, t.dkey)
            for (bg in intArrayOf(t.key, t.fkey)) { ok("keyInk", t.keyInk, bg); ok("keyMut", t.keyMut, bg) }
            ok("keyInk/kbBg", t.keyInk, t.kbBg)
            // the search mark under a matched word
            ok("mark", t.ink, t.mark)
        }
        // the lux tour on the ivory page: muted text and gold text as in the approved mock-up
        val lux = TourPal.of(AppTheme.lux)
        assertTrue(c(lux.mut, Lux.PAGE) >= 4.5 && c(lux.goldText, Lux.PAGE) >= 4.5)
    }

    @Test fun nothingDrawnOutsideThePage() {
        for (w in floatArrayOf(288f, 328f, 380f, 560f)) for (en in listOf(false, true)) {
            for (tab in 0..2) for (sel in -1..7) {
                val st = HelpTour.State().apply { this.tab = tab; gest = if (sel < 6) sel else -1; smart = sel.coerceIn(0, 7); opened = 5f }
                val p = RecPen(); val hits = ArrayList<TourHit>()
                val h = HelpTour.drawTour(p, TourPal.of(AppTheme.lux), w, st, en, 1.3f, true, hits)
                assertTrue(h > 400f)
                p.texts.forEachIndexed { i, x -> assertTrue("w=$w tab=$tab en=$en «${p.strings[i]}» ${x[0]}..${x[1]}", x[0] >= -1f && x[1] <= w + 1f) }
                hits.forEach { assertTrue(it.l >= -1f && it.r <= w + 1f && it.b <= h + 1f) }
            }
            val ss = HelpTour.SearchState()
            for (q in listOf("", "লেখা", "a", "xyzq")) for (open in -1..3) {
                ss.query = q; ss.open = open
                val p = RecPen(); val hits = ArrayList<TourHit>()
                val h = HelpTour.drawSearch(p, TourPal.of(AppTheme.lux), w, ss, en, hits)
                assertTrue(h > 100f)
                p.texts.forEachIndexed { i, x -> assertTrue("search w=$w q=$q «${p.strings[i]}»", x[0] >= -1f && x[1] <= w + 1f) }
            }
            for (step in 0..5) for (hh in floatArrayOf(600f, 780f, 900f)) {
                val p = RecPen(); val hits = ArrayList<TourHit>()
                HelpTour.drawSpot(p, TourPal.of(AppTheme.lux), w + 32f, hh, step, step, 1f, en, 0.5f, true, 4f, hits)
                p.texts.forEachIndexed { i, x -> assertTrue("spot w=$w «${p.strings[i]}»", x[0] >= -1f && x[1] <= w + 33f) }
                assertTrue(hits.any { it.action == "next" } && hits.any { it.action == "close" })
                assertEquals(step > 0, hits.any { it.action == "prev" })
            }
        }
    }
}
