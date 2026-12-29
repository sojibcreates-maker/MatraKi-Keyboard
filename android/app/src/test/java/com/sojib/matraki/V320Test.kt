package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.20: tour taps survive redraws (the v3.19 bug), every tappable tour part has a spoken name, the voice brand
 * vocabulary (bias + conservative correction + user words), the clipboard redesign (type detection, drawing, contrast,
 * no broken Bangla clusters), «আমার তথ্য», the touch lookup grid, and a JVM benchmark v3.19 vs v3.20.
 */
class V320Test {
    private fun c(a: Int, b: Int) = AppTheme.contrast(a, b)

    private class RecPen : LuxPen {
        val strings = ArrayList<String>()
        val texts = ArrayList<FloatArray>()
        val fills = ArrayList<Int>()
        override fun save() {}
        override fun saveAlpha(a: Float) {}
        override fun restore() {}
        var tx = 0f
        override fun translate(dx: Float, dy: Float) { tx += dx }
        override fun clipRRect(l: Float, t: Float, r: Float, b: Float, rad: Float) {}
        override fun tiltY(deg: Float, cx: Float, cy: Float) {}
        override fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) { fills.add(color) }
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

    // ------------------------------------------------------------------ 1. tour taps
    private fun tourHits(tab: Int, time: Float): List<TourHit> {
        val st = HelpTour.State().apply { this.tab = tab; opened = 5f }
        val hits = ArrayList<TourHit>()
        HelpTour.drawTour(RecPen(), TourPal.of(AppTheme.onyx), 380f, st, false, time, true, hits)
        return hits
    }

    @Test fun tapSurvivesARedrawBetweenDownAndUp() {
        // the v3.19 bug: the page redraws (new TourHit objects) between touch-down and touch-up
        for (tab in 0..2) {
            val frame1 = tourHits(tab, 1.00f)
            val frame2 = tourHits(tab, 1.25f)
            assertTrue(frame1.isNotEmpty())
            for (h in TourTap.targets(frame1)) {
                val x = (h.l + h.r) / 2f; val y = (h.t + h.b) / 2f
                val tap = TourTap()
                assertTrue(h.action, tap.down(frame1, x, y))
                // identity differs (what v3.19 compared) …
                assertFalse(frame2.any { it === TourTap.pick(frame1, x, y) })
                // … but the action is found and fires
                assertEquals(TourTap.pick(frame1, x, y)!!.action, tap.up(frame2, x + 2f, y + 1f))
            }
        }
    }

    @Test fun tapRules() {
        val hits = listOf(TourHit(0f, 0f, 100f, 50f, "a"), TourHit(0f, 60f, 100f, 110f, "b"), TourHit(40f, 0f, 60f, 20f, "top"))
        val t = TourTap(10f)
        // topmost (last drawn) wins
        assertEquals("top", TourTap.pick(hits, 50f, 10f)!!.action)
        assertTrue(t.down(hits, 10f, 10f)); assertEquals("a", t.up(hits, 12f, 12f))
        // a scroll is not a tap
        assertTrue(t.down(hits, 10f, 10f)); t.move(10f, 40f); assertNull(t.up(hits, 10f, 40f))
        // released on another item: nothing
        assertTrue(t.down(hits, 10f, 45f)); assertNull(t.up(hits, 10f, 65f))
        // off every box: nothing
        assertFalse(t.down(hits, 300f, 300f)); assertNull(t.up(hits, 300f, 300f))
        // cancel
        assertTrue(t.down(hits, 10f, 10f)); t.cancel(); assertNull(t.up(hits, 10f, 10f))
        assertEquals(listOf("a", "b", "top"), TourTap.targets(hits + hits).map { it.action })
    }

    @Test fun everyTourPartHasASpokenNameAndAnAction() {
        val actions = HashSet<String>()
        for (tab in 0..2) for (en in listOf(false, true)) tourHits(tab, 0.5f).forEach { actions.add(it.action) }
        val ss = HelpTour.SearchState().apply { query = "লেখা"; open = 0 }
        val sh = ArrayList<TourHit>(); HelpTour.drawSearch(RecPen(), TourPal.of(AppTheme.lux), 380f, ss, false, sh); sh.forEach { actions.add(it.action) }
        val sp = ArrayList<TourHit>(); HelpTour.drawSpot(RecPen(), TourPal.of(AppTheme.lux), 400f, 800f, 2, 2, 1f, false, 0f, true, 4f, sp); sp.forEach { actions.add(it.action) }
        for (needed in listOf("tab:0", "tab:1", "tab:2", "spot:0", "search", "next", "prev", "close")) assertTrue(needed, needed in actions)
        for (a in actions) for (en in listOf(false, true)) {
            val l = HelpTour.hitLabel(a, en)
            assertTrue("no label for $a", l.isNotBlank() && l != a)
        }
        // the settings page handles every action the tour pages produce
        val src = File(listOf("src/main/java/com/sojib/matraki/SettingsActivity.kt", "app/src/main/java/com/sojib/matraki/SettingsActivity.kt").first { File(it).exists() }).readText()
        val handler = src.substringAfter("private fun tourAction(").substringBefore("private fun openSpot(")
        for (p in actions.map { it.substringBefore(':') + if (it.contains(':')) ":" else "" }.toSet().filter { it !in setOf("next", "prev", "close") })
            assertTrue("tourAction misses $p", handler.contains("\"$p\""))
        for (it in HelpTour.items) if (it.target.startsWith("page:sub:")) assertTrue(it.target, src.contains("Entry(\"" + it.target.removePrefix("page:sub:") + "\""))
        // the views use TourTap (never object identity) and expose accessibility nodes
        val views = File(listOf("src/main/java/com/sojib/matraki/HelpTourViews.kt", "app/src/main/java/com/sojib/matraki/HelpTourViews.kt").first { File(it).exists() }).readText()
        assertFalse(views.contains("=== downAt") || views.contains("h === downAt"))
        assertTrue(views.split("TourTap(").size >= 3 && views.split("getAccessibilityNodeProvider").size >= 3)
    }

    // ------------------------------------------------------------------ 2. voice vocabulary
    @Test fun brandsAreSpelledRight() {
        fun en(s: String) = TechVocab.correct(s, "en")
        assertEquals("আমি ChatGPT দিয়ে লিখলাম", en("আমি চ্যাট জিপিটি দিয়ে লিখলাম"))
        assertEquals("আমি ChatGPT দিয়ে লিখলাম", en("আমি চ্যাটজিপিটি দিয়ে লিখলাম"))
        assertEquals("ask ChatGPT and Gemini", en("ask chat gpt and gemini"))
        assertEquals("ChatGPT-র উত্তর", en("চ্যাট জিপিটির উত্তর"))
        assertEquals("YouTube-এ দেখলাম", en("ইউটিউবে দেখলাম"))
        assertEquals("Copilot, Grok, DeepSeek, Midjourney", en("কোপাইলট, গ্রক, ডিপ সিক, মিড জার্নি"))
        assertEquals("Meta AI আর Perplexity", en("মেটা এআই আর পারপ্লেক্সিটি"))
        assertEquals("WhatsApp আর Facebook", en("হোয়াটসঅ্যাপ আর ফেসবুক"))
        assertEquals("open DeepSeek", en("open deep seek"))
        // bangla style: Bangla script in Bangla sentences, English sentences stay English
        assertEquals("আমি চ্যাটজিপিটি দিয়ে লিখলাম", TechVocab.correct("আমি chat gpt দিয়ে লিখলাম", "bn"))
        assertEquals("ask ChatGPT", TechVocab.correct("ask chat gpt", "bn"))
        assertEquals("আমি চ্যাট জিপিটি দিয়ে", TechVocab.correct("আমি চ্যাট জিপিটি দিয়ে", "off"))
    }

    @Test fun ordinaryWordsStay() {
        fun en(s: String) = TechVocab.correct(s, "en")
        // «ক্লাউড» / cloud is Claude only next to AI words
        assertEquals("ফাইলগুলো ক্লাউডে রাখো", en("ফাইলগুলো ক্লাউডে রাখো"))
        assertEquals("save it to the cloud", en("save it to the cloud"))
        assertEquals("Claude এআই দিয়ে লিখলাম", en("ক্লাউড এআই দিয়ে লিখলাম"))
        assertEquals("ask Claude AI", en("ask cloud AI"))
        assertEquals("ChatGPT আর Claude-এর মধ্যে", en("চ্যাটজিপিটি আর ক্লাউডের মধ্যে"))
        // perplexity / co pilot / lama as ordinary words
        assertEquals("the perplexity of the problem", en("the perplexity of the problem"))
        assertEquals("the co pilot landed", en("the co pilot landed"))
        // words that merely contain a brand stay
        assertEquals("ইউটিউবার আর ফেসবুকিং", en("ইউটিউবার আর ফেসবুকিং"))
        assertEquals("বিকাশ ঘটেছে", en("বিকাশ ঘটেছে"))
        assertEquals("মাত্রা কি ঠিক আছে", en("মাত্রা কি ঠিক আছে"))
        assertEquals("আজ আবহাওয়া ভালো", en("আজ আবহাওয়া ভালো"))
        assertEquals("", en(""))
        // idempotent
        val once = en("চ্যাট জিপিটি, জেমিনি আর ক্লাউড এআই")
        assertEquals(once, en(once))
        // no lone vowel sign or arrow ever produced
        val lone = Regex("(^|[\\s«(\\-])[\\u0981-\\u0983\\u09BC\\u09BE-\\u09CD\\u09D7]")
        for (s in listOf("চ্যাটজিপিটিতে", "ইউটিউবে", "জেমিনির", "হোয়াটসঅ্যাপে", "ফেসবুকের", "গ্রকে")) assertFalse(en(s), lone.containsMatchIn(en(s)))
    }

    @Test fun userWords() {
        val cu = TechVocab.parseCustom("সজিব, সোজিব = সজীব\nMatraKi\n# comment\nআলিফ, আলীফ\nx")
        assertEquals(listOf("সজীব", "MatraKi", "আলিফ", "আলীফ"), cu.map { it.write })
        assertEquals(listOf("সজিব", "সোজিব"), cu[0].heard)
        assertEquals("সজীব আসবে", TechVocab.correct("সোজিব আসবে", "en", cu))
        assertEquals("সজীবের বাসা", TechVocab.correct("সজিবের বাসা", "en", cu))
        assertEquals("সজীব আসবে", TechVocab.correct("সজিব আসবে", "off", cu))
        val bias = TechVocab.biasWords(cu, true)
        assertEquals("সজীব", bias[0]); assertTrue("ChatGPT" in bias && "চ্যাটজিপিটি" in bias && "Gemini" in bias && "Claude" in bias)
        assertFalse("চ্যাটজিপিটি" in TechVocab.biasWords(cu, false))
        assertTrue(bias.size <= 60)
        val pw = TechVocab.promptWords(cu)
        assertTrue(pw.first() == "সজীব" && "ChatGPT" in pw && "DeepSeek" in pw && pw.size <= 24)
        // the Whisper prompt keeps the names within its limit
        val prompt = VoiceText.whisperPrompt("আগের লেখা", pw)
        assertTrue(prompt.contains("ChatGPT") && prompt.length <= 400)
        // the keyboard passes the names to the recognizer (biasing strings) and the Whisper prompt
        val ime = File(listOf("src/main/java/com/sojib/matraki/MatraKiIME.kt", "app/src/main/java/com/sojib/matraki/MatraKiIME.kt").first { File(it).exists() }).readText()
        assertTrue(ime.contains("TechVocab.biasWords(") && ime.contains("TechVocab.promptWords(") && ime.contains("TechVocab.correct("))
        val pv = File(listOf("src/main/java/com/sojib/matraki/PhoneVoice.kt", "app/src/main/java/com/sojib/matraki/PhoneVoice.kt").first { File(it).exists() }).readText()
        assertTrue(pv.contains("EXTRA_BIASING_STRINGS") && pv.contains("SDK_INT >= 33"))
    }

    // ------------------------------------------------------------------ 3. clipboard
    @Test fun clipKinds() {
        assertEquals(ClipKind.LINK, ClipKind.of("https://matraki.app/download"))
        assertEquals(ClipKind.LINK, ClipKind.of("www.prothomalo.com"))
        assertEquals(ClipKind.LINK, ClipKind.of("দেখো sojibcreates-maker.github.io/MatraKi"))
        assertEquals(ClipKind.PHONE, ClipKind.of("01712-345678"))
        assertEquals(ClipKind.PHONE, ClipKind.of("+8801712345678"))
        assertEquals(ClipKind.PHONE, ClipKind.of("০১৭১২৩৪৫৬৭৮"))
        assertEquals(ClipKind.PHONE, ClipKind.of("+880 1700-000000"))
        assertEquals(ClipKind.CODE, ClipKind.of("482913"))
        assertEquals(ClipKind.CODE, ClipKind.of("Your bKash verification code is 482913. Do not share it."))
        assertEquals(ClipKind.CODE, ClipKind.of("আপনার ওটিপি কোড ৪৮২৯১৩"))
        assertEquals("482913", ClipKind.code("আপনার ওটিপি কোড ৪৮২৯১৩"))
        assertEquals(ClipKind.EMAIL, ClipKind.of("sojib.nonna@gmail.com"))
        assertEquals(ClipKind.TEXT, ClipKind.of("কাল সন্ধ্যায় দেখা হবে, ঠিক আছে?"))
        assertEquals(ClipKind.TEXT, ClipKind.of("I paid 2500 taka for 3 books"))
        assertEquals(ClipKind.TEXT, ClipKind.of(""))
    }

    private fun sample(now: Long) = listOf(
        ClipItem("বাসা ১২, রোড ৫, ধানমন্ডি, ঢাকা ১২০৫", true, now - 3_600_000L * 30),
        ClipItem("আপনার ওটিপি কোড ৪৮২৯১৩, কাউকে বলবেন না", false, now - 60_000L),
        ClipItem("https://sojibcreates-maker.github.io/MatraKi-Keyboard/", false, now - 5 * 60_000L),
        ClipItem("01712-345678", false, now - 40 * 60_000L),
        ClipItem("sojib.nonna@gmail.com", false, now - 3 * 3_600_000L),
        ClipItem("আজ সন্ধ্যায় অফিসের পরে চা খেতে যাবো, তুমি কি আসবে? না আসলে আগেই জানিও, আমি অপেক্ষা করবো না।", false, now - 2 * 86_400_000L),
        ClipItem("সর্বাধিকক্ষমতাসম্পন্নস্বয়ংক্রিয়যন্ত্রাংশপ্রস্তুতকারকপ্রতিষ্ঠানসমূহ", false, now - 1000))

    @Test fun clipPanelDrawsCleanly() {
        val now = 1_800_000_000_000L
        val items = sample(now)
        val themes = Themes.all.values.map { it.second } + listOf(Themes.onyx, Themes.paper)
        val lone = Regex("^[\\u0981-\\u0983\\u09BC\\u09BE-\\u09CD\\u09D7]")
        for (th in themes) {
            val c = ClipPal.of(th)
            fun ok(what: String, fg: Int, bg: Int) = assertTrue("$what %.2f".format(c(fg, bg)), c(fg, bg) >= 4.5)
            for (bg in intArrayOf(c.card, c.bg)) { ok("ink", c.ink, bg); ok("mut", c.mut, bg) }
            ok("chipInk", c.chipInk, c.chip); ok("onAccent", c.onAccent, c.accent); ok("onDanger", c.onDanger, c.danger); ok("accentInk", c.accentInk, c.card)
        }
        for (w in floatArrayOf(320f, 360f, 411f)) for (en in listOf(false, true)) for (f in 0..5) {
            val st = ClipState().apply { filter = f; expireH = 1 }
            val p = RecPen(); val hits = ArrayList<TourHit>()
            val ch = ClipDraw.draw(p, ClipPal.of(Themes.onyx), w, 280f, st, items, now, en, hits)
            p.texts.forEachIndexed { i, x -> assertTrue("w=$w f=$f «${p.strings[i]}» ${x[0]}..${x[1]}", x[0] >= -1f && x[1] <= w + 1f) }
            for (s in p.strings) { assertFalse("lone sign «$s»", lone.containsMatchIn(s)); assertFalse(s.any { it in "→←" }) }
            assertTrue(hits.any { it.action == "back" } && hits.any { it.action == "expire" })
            if (f == 0) { assertTrue(hits.count { it.action.startsWith("card:") } >= 3); assertTrue(ch > 280f) }
        }
        // pinned first, then newest; filters only for what is there
        assertTrue(ClipDraw.shown(items, 0).first().pinned)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), ClipDraw.filters(items))
        assertEquals(listOf(0), ClipDraw.filters(listOf(ClipItem("hello", false, now))))
        // long-press menu, confirm and undo add their buttons on top
        val st = ClipState().apply { menu = 1; confirmClear = false; undo = items[2] }
        val hits = ArrayList<TourHit>(); ClipDraw.draw(RecPen(), ClipPal.of(Themes.paper), 360f, 300f, st, items, now, false, hits)
        val mid = hits.first { it.action == "pin:1" }
        assertEquals("pin:1", TourTap.pick(hits, (mid.l + mid.r) / 2f, (mid.t + mid.b) / 2f)!!.action)
        assertTrue(hits.any { it.action == "del:1" } && hits.any { it.action == "undo" } && hits.any { it.action == "menuclose" })
        val st2 = ClipState().apply { confirmClear = true }
        val h2 = ArrayList<TourHit>(); ClipDraw.draw(RecPen(), ClipPal.of(Themes.paper), 360f, 300f, st2, items, now, false, h2)
        assertEquals("clearno", TourTap.pick(h2, 20f, 20f)!!.action)
        assertTrue(h2.any { it.action == "clearyes" })
        // empty
        val h3 = ArrayList<TourHit>(); val p3 = RecPen(); ClipDraw.draw(p3, ClipPal.of(Themes.onyx), 360f, 280f, ClipState(), emptyList(), now, false, h3)
        assertTrue(p3.strings.any { it.contains("কপি করা লেখা") })
        assertFalse(h3.any { it.action == "clear" })
    }

    @Test fun clipLinesKeepClusters() {
        val p = RecPen()
        for (s in listOf("সর্বাধিকক্ষমতাসম্পন্নস্বয়ংক্রিয়যন্ত্রাংশপ্রস্তুতকারকপ্রতিষ্ঠানসমূহ", "https://example.com/a/very/long/path/that/never/ends/here", "😂😂😂😂😂😂😂😂😂😂😂😂😂😂😂😂😂😂😂😂", "ক্ষ্মক্ষ্মক্ষ্মক্ষ্মক্ষ্মক্ষ্মক্ষ্মক্ষ্মক্ষ্মক্ষ্ম")) {
            val ls = ClipDraw.lines(p, s, 13.5f, 140f, 3)
            assertTrue(ls.size in 1..3)
            for (l in ls) {
                assertTrue("too wide «$l»", p.measure(l, 13.5f, false) <= 141f)
                assertFalse("starts with a sign «$l»", l.isNotEmpty() && (l[0] in '\u0981'..'\u0983' || l[0] in '\u09BC'..'\u09D7' || Character.isLowSurrogate(l[0])))
                assertFalse("ends after hasant «$l»", l.trimEnd('…').endsWith("\u09CD"))
            }
        }
        assertEquals("এখন", ClipDraw.ago(1000L, 1000L, false)); assertEquals("৫ মিনিট", ClipDraw.ago(5 * 60_000L, 0L, false)); assertEquals("2h", ClipDraw.ago(2 * 3_600_000L, 0L, true))
        assertEquals(listOf(24, 168, 0, 1), listOf(1, 24, 168, 0).map { ClipDraw.nextExpire(it) })
    }

    // ------------------------------------------------------------------ 6. new features
    @Test fun myDetailsAndShortcuts() {
        val me = mapOf("name" to "Md Sojib Hossain", "phone" to "+8801700000000", "email" to "sojib@example.com", "addr" to "Doha")
        assertEquals(listOf("sojib@example.com"), SmartTools.smart("@email", false, emptyList(), me))
        assertEquals(listOf("sojib@example.com"), SmartTools.smart("@ma", false, emptyList(), me))
        assertEquals(listOf("+8801700000000"), SmartTools.smart("@phone", true, emptyList(), me))
        assertEquals(listOf("Md Sojib Hossain"), SmartTools.smart("@name", true, emptyList(), me))
        assertEquals(listOf("Doha"), SmartTools.smart("@addr", true, emptyList(), me))
        assertTrue(SmartTools.smart("@email", false, emptyList(), emptyMap()).isEmpty())
        // @today still works
        assertTrue(SmartTools.smart("@today", true, emptyList(), me).isNotEmpty())
        // the tour lists the new features and finds them
        assertTrue(HelpTour.search("@email", false).any { it.id == "smart_me" })
        assertTrue(HelpTour.search("addr", false).any { it.id == "smart_snipword" })
        assertTrue(HelpTour.search("ফ্যান্সি", false).any { it.id == "fancy" })
        assertTrue(HelpTour.search("chatgpt", true).any { it.id == "vocab" || it.id == "tool_mic" })
        assertTrue(HelpTour.search("ফেরান", false).any { it.id == "gest_del" })
        // the old quick help and intro say no more «⊞» / «অফলাইনে» voice
        val settings = File(listOf("src/main/java/com/sojib/matraki/SettingsActivity.kt", "app/src/main/java/com/sojib/matraki/SettingsActivity.kt").first { File(it).exists() }).readText()
        val help = settings.substringAfter("private fun help()").substringBefore("private fun confirm(")
        assertFalse(help.contains("⊞") || help.contains("文A") || help.contains("অ / প্র / EN"))
        assertTrue(help.contains("ক্লিপবোর্ড") && help.contains("@email"))
        val lux = File(listOf("src/main/java/com/sojib/matraki/LuxDraw.kt", "app/src/main/java/com/sojib/matraki/LuxDraw.kt").first { File(it).exists() }).readText()
        assertFalse(lux.contains("অফলাইনে"))
        // fancy letters can be switched off in Settings
        assertTrue(settings.contains("prefs.fancy = it") && settings.contains("Fancy.names.drop(1)"))
    }

    // ------------------------------------------------------------------ 4. touch lookup
    private fun oldKeyAt(rows: List<List<Key>>, x: Float, y: Float): Key? {
        for (row in rows) for (k in row) if (x >= k.x && x < k.x + k.w && y >= k.y && y < k.y + k.h) return k
        var best: Key? = null; var bd = Float.MAX_VALUE
        for (row in rows) for (k in row) { val dx = (k.x + k.w / 2) - x; val dy = (k.y + k.h / 2) - y; val d = dx * dx + dy * dy; if (d < bd) { bd = d; best = k } }
        return best
    }
    /** Lays keys out like KeyboardView.layoutKeys (centred rows, same unit width for letter rows). */
    private fun laid(rows: List<List<Key>>, W: Float = 1080f, rh: Float = 150f): List<List<Key>> {
        var y = 10f
        val charUnits = rows.filter { r -> r.all { it.type == KType.CHAR } }.maxOfOrNull { r -> r.sumOf { it.weight.toDouble() } }?.toFloat() ?: 10f
        rows.forEach { row ->
            val units = row.sumOf { it.weight.toDouble() }.toFloat()
            val unitW = if (row.all { it.type == KType.CHAR }) W / maxOf(units, charUnits) else W / units
            var x = (W - unitW * units) / 2f
            for (k in row) { k.x = x; k.y = y; k.w = unitW * k.weight; k.h = rh; x += k.w }
            y += rh
        }
        return rows
    }

    @Test fun keyGridMatchesTheOldLookup() {
        for (rows in listOf(laid(Layouts.phonetic()), laid(Layouts.english()), laid(listOf(Layouts.numberRow(true)) + Layouts.phonetic()))) {
            val g = KeyGrid(rows)
            val rnd = java.util.Random(7)
            var same = 0; val n = 20000
            for (i in 0 until n) {
                val x = rnd.nextFloat() * 1080f; val y = rnd.nextFloat() * (rows.size * 150f + 30f)
                val a = oldKeyAt(rows, x, y); val b = g.find(x, y)
                val exact = rows.any { r -> r.any { k -> x >= k.x && x < k.x + k.w && y >= k.y && y < k.y + k.h } }
                if (exact) assertTrue("($x,$y)", a === b)
                if (a === b) same++
            }
            assertTrue("same key ${same * 100.0 / n}%", same >= n * 0.995)
        }
        assertNull(KeyGrid(emptyList()).find(1f, 1f))
    }

    // ------------------------------------------------------------------ benchmark
    private val mx: Any = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    private val allocM = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
    private fun alloc(): Long = allocM.invoke(mx, Thread.currentThread().id) as Long
    private class R(val nsPer: Double, val bytesPer: Double)
    private inline fun measure(n: Int, block: () -> Unit): R {
        repeat(n / 4 + 1) { block() }
        val runs = ArrayList<Double>(); var bytes = 0L
        repeat(5) { val a0 = alloc(); val t = System.nanoTime(); repeat(n) { block() }; runs += (System.nanoTime() - t).toDouble() / n; bytes = alloc() - a0 }
        return R(runs.sorted()[2], bytes.toDouble() / n)
    }
    private fun fmt(r: R) = "%.3f µs, %.0f B".format(r.nsPer / 1000.0, r.bytesPer)
    @Volatile private var sink: Any? = null

    @Test fun bench() {
        val sb = StringBuilder(); fun line(s: String) { println(s); sb.append(s).append('\n') }
        line("v3.20 keyboard-path benchmark (JVM 17, median of 5, per operation: time, bytes allocated)")
        val rows = laid(listOf(Layouts.numberRow(true)) + Layouts.phonetic())
        val g = KeyGrid(rows)
        val rnd = java.util.Random(3); val px = FloatArray(256) { rnd.nextFloat() * 1080f }; val py = FloatArray(256) { rnd.nextFloat() * rows.size * 150f }
        var k = 0
        val old1 = measure(200000) { sink = oldKeyAt(rows, px[k and 255], py[k and 255]); k++ }
        val new1 = measure(200000) { sink = g.find(px[k and 255], py[k and 255]); k++ }
        line("key lookup per touch-down/move    v3.19 ${fmt(old1)}  ->  v3.20 ${fmt(new1)}")
        // tour tap: v3.19 never fired (identity), v3.20 resolves by action; cost of one tap resolution
        val hits = tourHits(0, 1f); val hx = (hits[3].l + hits[3].r) / 2f; val hy = (hits[3].t + hits[3].b) / 2f
        val tap = TourTap()
        val t1 = measure(100000) { tap.down(hits, hx, hy); sink = tap.up(hits, hx, hy) }
        line("tour tap resolve (down+up)        v3.20 ${fmt(t1)}  (v3.19: never fired)")
        // tour frame (hits rebuilt each frame, as on the phone at 60 fps)
        val st = HelpTour.State().apply { opened = 5f }; val pen = RecPen(); val hl = ArrayList<TourHit>()
        val fr = measure(2000) { pen.strings.clear(); pen.texts.clear(); pen.fills.clear(); sink = HelpTour.drawTour(pen, TourPal.of(AppTheme.onyx), 380f, st, false, 1f, true, hl) }
        line("tour frame layout (no raster)     v3.20 ${fmt(fr)}")
        // voice name fix on one finished utterance and on a live partial
        val utt = "আমি গতকাল চ্যাট জিপিটি আর জেমিনি দিয়ে একটা লেখা বানিয়েছি, ক্লাউড এআই ও ভালো"
        val v1 = measure(5000) { sink = TechVocab.correct(utt, "en") }
        val v2 = measure(5000) { sink = TechVocab.correct("আজ সন্ধ্যায় আমরা বাজারে যাবো", "en") }
        line("voice name fix, utterance w/ names v3.20 ${fmt(v1)}")
        line("voice name fix, plain utterance   v3.20 ${fmt(v2)}")
        // clipboard: kind detection for a full history (30 items) and a whole panel frame
        val now = 1_800_000_000_000L
        val items30 = (0 until 30).map { i -> sample(now)[i % 7].text + if (i > 6) " $i" else "" }
        val c1 = measure(2000) { for (t in items30) sink = ClipKind.of(t) }
        line("clip kind detection (30 items)    v3.20 ${fmt(c1)}")
        val ci = items30.mapIndexed { i, t -> ClipItem(t, i < 2, now - i * 60_000L) }
        val cache = HashMap<String, List<String>>(); val cst = ClipState(); val ch = ArrayList<TourHit>()
        val c2 = measure(2000) { pen.strings.clear(); pen.texts.clear(); pen.fills.clear(); sink = ClipDraw.draw(pen, ClipPal.of(Themes.onyx), 392f, 290f, cst, ci, now, false, ch, cache) }
        line("clip panel frame (cached lines)   v3.20 ${fmt(c2)}")
        File("build/v320_bench.txt").apply { parentFile.mkdirs() }.writeText(sb.toString())
        if (System.getenv("MATRAKI_PERF") == "1") assertTrue(new1.nsPer < old1.nsPer)  // timing only on a dedicated perf run
        assertTrue(new1.bytesPer <= old1.bytesPer)
    }
}
