package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.17: visible key animations (timing / visibility after the finger lifts), the app palette that follows the
 * keyboard theme (≥ 4.5:1 everywhere), the Qatar themes, and the Arabic layout + language cycle.
 */
class V317Test {
    private val out = (if (File("../../matraki").isDirectory) File("../../work/v317") else File("build/v317")).apply { mkdirs() }
    private fun c(a: Int, b: Int) = AppTheme.contrast(a, b)
    private fun over(fg: Int, bg: Int): Int {
        val a = ((fg ushr 24) and 255) / 255.0
        fun ch(s: Int) = (((fg shr s) and 255) * a + ((bg shr s) and 255) * (1 - a)).toInt() and 255
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    // ------------------------------------------------------------------ 1. animations
    @Test fun animationTimingIsVisible() {
        // only an animator scale of exactly 0 disables; reduced scales (0.5 on many phones) still animate
        for (sc in floatArrayOf(0.1f, 0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 5f, 10f, Float.NaN, -1f)) {
            assertEquals("scale $sc keeps ripple", KeyAnim.RIPPLE, KeyAnim.effective(true, KeyAnim.RIPPLE, sc))
            val d = KeyAnim.duration(sc)
            assertTrue("scale $sc: $d ms in 180..250", d in 180L..250L)
            assertTrue(KeyAnim.openDuration(sc) in 200L..320L)
        }
        assertEquals(KeyAnim.NONE, KeyAnim.effective(true, KeyAnim.RIPPLE, 0f)); assertEquals(0L, KeyAnim.duration(0f)); assertEquals(0L, KeyAnim.openDuration(0f))
        assertEquals(220L, KeyAnim.duration(1f))

        // a typical tap (finger down 40–400 ms): after the finger lifts at least 60 % of the effect (≥ 108 ms) is left
        val dur = KeyAnim.duration(1f)
        for (held in longArrayOf(0, 20, 40, 80, 120, 200, 400, 2000)) {
            val down = 10_000L; val up = down + held
            // while held: grows to HOLD at most, never finishes, strength stays full
            var last = -1f
            for (ms in 0..held step 5) {
                val t = KeyAnim.frame(down + ms, down, 0L, dur)
                assertTrue(t in 0f..KeyAnim.HOLD && t >= last); last = t
                assertEquals("full strength while held", KeyAnim.RIPPLE_A, KeyAnim.fade(t, KeyAnim.RIPPLE_A))
            }
            assertFalse("held effect never ends by itself", KeyAnim.frame(down + held + 100_000, down, 0L, dur) >= 1f)
            // after release: continues from where it was, monotonic, ends exactly at 1
            val tail = KeyAnim.tailMs(dur, held)
            assertTrue("held $held: $tail ms visible after lift", tail >= (dur * 0.6).toLong() && tail >= 108)
            var prev = KeyAnim.frame(up, down, up, dur)
            assertEquals(KeyAnim.frame(up, down, 0L, dur), prev, 1e-4f)
            var visibleFrames = 0
            for (ms in 0..tail + 20 step 8) {
                val t = KeyAnim.frame(up + ms, down, up, dur)
                assertTrue(t >= prev - 1e-5f); prev = t
                if (KeyAnim.fade(t, KeyAnim.RIPPLE_A) >= 0x20) visibleFrames++
            }
            assertEquals(1f, KeyAnim.frame(up + tail + 1, down, up, dur), 1e-4f)
            assertTrue("held $held: ≥ 6 clearly visible frames after lift ($visibleFrames)", visibleFrames >= 6)
            assertFalse(KeyAnim.needsFrame(1f, true)); assertTrue(KeyAnim.needsFrame(0.5f, true))
        }
        assertTrue(KeyAnim.needsFrame(0.1f, false)); assertFalse(KeyAnim.needsFrame(KeyAnim.HOLD, false))
        // strong enough to see, soft enough to be tasteful
        assertTrue(KeyAnim.RIPPLE_A in 0x70..0xB0); assertTrue(KeyAnim.GLOW_RING_A in 0xA0..0xE8)
        // «পপ»: grows clearly (≥ +8 % around the hold point) and settles back to 1
        assertTrue(KeyAnim.popScale(KeyAnim.HOLD) >= 1.08f); assertEquals(1f, KeyAnim.popScale(1f), 1e-4f)
        // fade: full until HOLD, then down to 0
        assertEquals(0xFF, KeyAnim.fade(0.2f, 0xFF)); assertEquals(0, KeyAnim.fade(1f, 0xFF)); assertTrue(KeyAnim.fade(0.7f, 0xFF) in 1..254)
        assertEquals(1f, KeyAnim.frame(5, 0, 0, 0), 0f)
    }

    // ------------------------------------------------------------------ 2. app follows the keyboard theme
    @Test fun appPaletteReadableForEveryTheme() {
        val sb = StringBuilder("theme        dark  ink/page ink/card mut/card acc/card onAcc\n"); val bad = ArrayList<String>()
        val customs = listOf(Themes.custom(0xFF101826.toInt(), 0xFF1E2A3D.toInt(), 0xFFF2EEE6.toInt(), 0xFFC9A961.toInt()),
            Themes.custom(0xFFFFF8E1.toInt(), 0xFFFFECB3.toInt(), 0xFFFFE082.toInt(), 0xFFFB8C00.toInt()),   // light bg, pale text (worst case)
            Themes.custom(0xFF3A0F14.toInt(), 0xFF4A1A20.toInt(), 0xFF3E2723.toInt(), 0xFF6D4C41.toInt()))   // dark bg, dark text
        val all = Themes.all.map { it.key to it.value.second } + customs.mapIndexed { i, t -> "custom$i" to t }
        for ((id, t) in all) {
            val p = AppTheme.from(t)
            assertEquals("$id light theme → light app", t.dark, p.dark)
            val checks = listOf("ink/page" to c(p.ink, p.page), "ink/surface" to c(p.ink, p.surface), "ink/surface2" to c(p.ink, p.surface2),
                "ink/soft" to c(p.ink, p.soft), "mut/page" to c(p.mut, p.page), "mut/surface" to c(p.mut, p.surface), "mut/surface2" to c(p.mut, p.surface2),
                "accent/page" to c(p.accent, p.page), "accent/surface" to c(p.accent, p.surface), "accent/soft" to c(p.accent, p.soft), "onAccent" to c(p.onAccent, p.accent))
            for ((n, v) in checks) if (v < 4.5) bad += "$id $n %.2f".format(v)
            if (!t.dark) assertTrue("$id: light app uses dark text", AppTheme.luminance(p.ink) < 0.2)
            if (t.dark) assertTrue("$id: dark app uses light text", AppTheme.luminance(p.ink) > 0.4)
            sb.append("%-12s %-5s %6.2f %8.2f %8.2f %8.2f %6.2f\n".format(id, p.dark, c(p.ink, p.page), c(p.ink, p.surface), c(p.mut, p.surface), c(p.accent, p.surface), c(p.onAccent, p.accent)))
        }
        File(out, "app_palette_contrast.txt").writeText(sb.toString())
        assertTrue("low contrast in the app: $bad", bad.isEmpty())
        // Onyx stays the default and keeps its exact design palette; the palette follows the chosen theme
        assertEquals(0xFF0A0B0C.toInt(), AppTheme.from(Themes.onyx).page); assertEquals(0xFFC9A961.toInt(), AppTheme.from(Themes.onyx).accent)
        assertEquals(0xFFEDE9E0.toInt(), AppTheme.from(Themes.paper).page)
        val sky = AppTheme.from(Themes.all["sky"]!!.second)
        assertEquals(0xFFE6EEF6.toInt(), sky.page); assertFalse(sky.dark)
        assertEquals(0xFF8A1538.toInt() and 0xFFFFFF, AppTheme.from(Themes.all["q_pearl"]!!.second).accent and 0xFFFFFF)
    }

    // ------------------------------------------------------------------ 3. Qatar themes
    @Test fun qatarThemes() {
        val g = Themes.groups.first { it.id == "qatar" }
        assertEquals("কাতার", g.bn); assertTrue(g.ids.size in 4..5)
        for (id in g.ids) {
            val t = Themes.all[id]!!.second
            assertTrue("$id Qatar motif", ThemeArt.qatar.contains(t.art))
            assertTrue("$id English name", Themes.en.containsKey(id))
        }
        // the flag theme: maroon #8A1538 and white
        val f = Themes.all["q_flag"]!!.second
        assertEquals(0xFF8A1538.toInt(), f.bg); assertEquals(0xFFFFFFFF.toInt(), f.ink1)
        assertTrue(listOf(Themes.all["q_national"]!!.second.ink1, Themes.all["q_national"]!!.second.ink2).contains(0xFFFFFFFF.toInt()))
        assertTrue("one light Qatar theme", g.ids.any { !Themes.all[it]!!.second.dark })
        // readable keys: text ≥ 4.5:1 on every key colour over every background it can sit on, accent text ≥ 4.5:1
        val bad = ArrayList<String>()
        for (id in g.ids) {
            val base = Themes.all[id]!!.second; val t = Themes.overlay(base)
            val unders = listOfNotNull(base.bg, base.bg2.takeIf { it != 0 }, base.ink1, base.ink2)
            for (u in unders) for (k in listOf(t.key, t.special, t.keyPressed, Themes.lift(t.key, t.text, t.dark))) {
                val cc = c(t.text, over(k, (u and 0x00FFFFFF) or (0xFF shl 24)))
                if (cc < 4.5) bad += "$id text %.2f".format(cc)
            }
            if (c(t.accentText, t.accent) < 4.5) bad += "$id accent"
        }
        assertTrue("low contrast: $bad", bad.isEmpty())
        // every section still complete, every theme listed once
        val grouped = Themes.groups.flatMap { it.ids }
        assertEquals(grouped.size, grouped.toSet().size); assertEquals(Themes.all.keys, grouped.toSet())
    }

    // ------------------------------------------------------------------ 4. Arabic layout + language cycle
    @Test fun arabicLayout() {
        val rows = Layouts.arabic()
        assertEquals(4, rows.size)
        fun chars(r: List<Key>) = r.filter { it.type == KType.CHAR }.map { it.label }
        assertEquals("ض ص ث ق ف غ ع ه خ ح ج".split(' '), chars(rows[0]))
        assertEquals("ش س ي ب ل ا ت ن م ك ط".split(' '), chars(rows[1]))
        assertEquals("ئ ء ؤ ر لا ى ة و ز ظ د".split(' '), chars(rows[2]))
        assertEquals(KType.SHIFT, rows[2].first().type); assertEquals(KType.DELETE, rows[2].last().type)
        val bottom = rows[3]
        assertEquals(listOf(KType.SYMBOLS, KType.CHAR, KType.LANG, KType.SPACE, KType.PUNCT, KType.ENTER), bottom.map { it.type })
        assertEquals("،", bottom[1].label); assertTrue(bottom[1].popup.containsAll(listOf("؛", "؟")))
        assertTrue(bottom[4].popup.contains("؟"))
        // every harakat reachable by shift or long-press; أ إ آ reachable
        val reach = HashSet<String>()
        for (r in rows) for (k in r) if (k.type == KType.CHAR) { reach += k.shiftLabel; reach += k.popup; reach += k.shiftPopup }
        for (h in listOf("\u064E", "\u064F", "\u0650", "\u0651", "\u0652", "\u064B", "\u064C", "\u064D")) assertTrue("haraka U+%04X".format(h[0].code), h in reach)
        for (a in listOf("أ", "إ", "آ")) assertTrue(a, a in reach)
        // harakat on shift of the 101 positions
        val byLabel = rows.flatten().associateBy { it.label }
        assertEquals("\u064E", byLabel["ض"]!!.shiftLabel); assertEquals("\u0650", byLabel["ش"]!!.shiftLabel); assertEquals("\u0652", byLabel["ء"]!!.shiftLabel)
        assertEquals("أ", byLabel["ا"]!!.shiftLabel); assertEquals("ذ", byLabel["د"]!!.shiftLabel)
        // output is plain Arabic text (no Bangla, no tatweel added to typed marks)
        for (r in rows) for (k in r) if (k.type == KType.CHAR) for (s in listOf(k.label) + k.popup) {
            assertFalse("no Bangla in Arabic key «$s»", s.any { it in '\u0980'..'\u09FF' })
            if (s.length == 1 && s[0] in '\u064B'..'\u0652') assertFalse(s.contains('\u0640'))
        }
        // digits follow the digit setting
        assertEquals("١", Layouts.arabicNumberRow(true)[0].label); assertEquals("1", Layouts.arabicNumberRow(false)[0].label)
        assertEquals("1", Layouts.arabicNumberRow(true)[0].popup[0])
        // symbols layer for Arabic uses ASCII digits and '.', not Bangla
        val sym = Layouts.symbols(Mode.ARABIC)
        assertEquals("1", sym[0][0].label); assertTrue(sym.flatten().none { it.label == "।" })
        assertEquals("عربي", Mode.ARABIC.short); assertFalse(Mode.ARABIC.fixedBangla)
    }

    @Test fun languageCycle() {
        // existing users (default set, Arabic off): the cycle is unchanged
        val def = setOf("ENGLISH", "PHONETIC", "PROBHAT")
        assertEquals(listOf(Mode.ENGLISH, Mode.PHONETIC, Mode.PROBHAT), LangCycle.enabled(def))
        assertEquals(Mode.PHONETIC, LangCycle.next(def, Mode.ENGLISH)); assertEquals(Mode.PROBHAT, LangCycle.next(def, Mode.PHONETIC))
        assertEquals(Mode.ENGLISH, LangCycle.next(def, Mode.PROBHAT))
        // Arabic joins only when turned on
        val on = def + "ARABIC"
        assertEquals(Mode.ARABIC, LangCycle.next(on, Mode.PROBHAT)); assertEquals(Mode.ENGLISH, LangCycle.next(on, Mode.ARABIC))
        // a current mode outside the set (e.g. Arabic just turned off) goes to the first enabled one
        assertEquals(Mode.ENGLISH, LangCycle.next(def, Mode.ARABIC))
        // nothing valid saved: everything but the opt-in Arabic
        val fb = LangCycle.enabled(setOf("BOGUS"))
        assertFalse(Mode.ARABIC in fb); assertEquals(Mode.values().size - 1, fb.size)
        assertEquals(listOf(Mode.ARABIC), LangCycle.enabled(setOf("ARABIC")))
        assertEquals(Mode.ARABIC, LangCycle.next(setOf("ARABIC"), Mode.ARABIC))
    }

    // ------------------------------------------------------------------ 5. premium light app (lux) + design-11 intro
    @Test fun luxPaletteContrast() {
        val p = AppTheme.lux
        assertFalse(p.dark)
        for ((n, fg) in listOf("ink" to p.ink, "mut" to p.mut, "accent" to p.accent, "danger" to p.danger))
            for (bg in intArrayOf(p.page, p.surface, p.surface2) + (if (n == "danger") intArrayOf() else intArrayOf(p.soft)))
                assertTrue("lux $n on %08x: %.2f".format(bg, c(fg, bg)), c(fg, bg) >= 4.5)
        for (g in p.gold) assertTrue("ink on gold %08x".format(g), c(p.onGold, g) >= 4.5)
        // the intro's own text colours on the ivory page and the white card
        for (fg in intArrayOf(Lux.INK, Lux.MUTED, Lux.GOLD_TEXT) + Lux.GOLD_HEAD + intArrayOf(0xFF8A6A2C.toInt()))
            for (bg in intArrayOf(Lux.PAGE, Lux.PEARL, Lux.CARD)) assertTrue("intro %08x on %08x: %.2f".format(fg, bg, c(fg, bg)), c(fg, bg) >= 4.5)
        for (g in Lux.GOLD) assertTrue(c(Lux.INK, g) >= 4.5)
        // the theme-following palettes keep a readable gold fill and destructive colour too
        for ((id, pair) in Themes.all) {
            val q = AppTheme.from(pair.second)
            for (g in q.gold) assertTrue("$id onGold on %08x: %.2f".format(g, c(q.onGold, g)), c(q.onGold, g) >= 4.5)
            for (bg in intArrayOf(q.page, q.surface, q.surface2)) assertTrue("$id danger %.2f".format(c(q.danger, bg)), c(q.danger, bg) >= 4.5)
        }
    }

    private class CountLux : LuxPen {
        var depth = 0; var bad = 0; var texts = ArrayList<String>()
        private fun chk(vararg v: Float) { if (v.any { it.isNaN() || it.isInfinite() }) bad++ }
        override fun save() { depth++ }
        override fun saveAlpha(a: Float) { depth++; chk(a) }
        override fun restore() { depth-- ; if (depth < 0) bad++ }
        override fun translate(dx: Float, dy: Float) = chk(dx, dy)
        override fun clipRRect(l: Float, t: Float, r: Float, b: Float, rad: Float) = chk(l, t, r, b, rad)
        override fun tiltY(deg: Float, cx: Float, cy: Float) = chk(deg, cx, cy)
        override fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) = chk(l, t, r, b, rad)
        override fun strokeRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, color: Int) = chk(l, t, r, b, rad, w)
        override fun circle(cx: Float, cy: Float, r: Float, color: Int) = chk(cx, cy, r)
        override fun ring(cx: Float, cy: Float, r: Float, w: Float, color: Int) = chk(cx, cy, r, w)
        override fun strokeOval(l: Float, t: Float, r: Float, b: Float, w: Float, color: Int) = chk(l, t, r, b, w)
        override fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, color: Int) = chk(x1, y1, x2, y2, w)
        override fun poly(xy: FloatArray, closed: Boolean, fill: Boolean, w: Float, color: Int) = chk(*xy, w)
        override fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, w: Float, color: Int) = chk(cx, cy, r, start, sweep, w)
        override fun pie(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, color: Int) = chk(cx, cy, r, start, sweep)
        override fun gradRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, g: Grad) { chk(l, t, r, b, rad, g.x0, g.y0, g.x1, g.y1); val ps = g.pos; if (ps != null && ps.size != g.colors.size) bad++ }
        override fun gradStroke(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, g: Grad) = chk(l, t, r, b, rad, w, g.x0, g.y0, g.x1, g.y1)
        override fun gradCircle(cx: Float, cy: Float, r: Float, g: Grad) = chk(cx, cy, r, g.x0, g.x1)
        override fun gradPoly(xy: FloatArray, g: Grad) = chk(*xy)
        override fun glow(cx: Float, cy: Float, r: Float, color: Int) = chk(cx, cy, r)
        override fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, color: Int, align: Int) { chk(x, y, size); texts.add(s) }
        override fun gradText(s: String, x: Float, y: Float, size: Float, bold: Boolean, align: Int, g: Grad) { chk(x, y, size, g.x0, g.x1); texts.add(s) }
        override fun measure(s: String, size: Float, bold: Boolean) = s.length * size * 0.5f
        override fun logo(l: Float, t: Float, size: Float) = chk(l, t, size)
    }

    @Test fun luxIntroDraws() {
        assertEquals(5, LuxIntro.slides.size)
        assertEquals(listOf("পরের", "চালু করুন", "পরের", "পরের", "শুরু করুন"), LuxIntro.slides.map { it.button })
        for ((w, h, d) in listOf(Triple(1080f, 2280f, 3f), Triple(720f, 1280f, 2f), Triple(480f, 800f, 1.5f), Triple(1440f, 3040f, 3.5f)))
            for (pos in floatArrayOf(0f, 0.4f, 1f, 2.5f, 3f, 4f)) for (time in floatArrayOf(0f, 0.7f, 2f)) {
                val p = CountLux(); LuxIntro.draw(p, w, h, d, pos, time, 1f, true)
                assertEquals("balanced at $pos", 0, p.depth); assertEquals("finite at $pos", 0, p.bad)
                if (pos == 3f) assertTrue("skip shown before the last slide", LuxIntro.SKIP in p.texts)
                if (pos == 4f) assertFalse("no skip on the last slide", LuxIntro.SKIP in p.texts)
            }
        // icons: every id draws finite, balanced
        for (id in listOf("keyboard", "glide", "mic", "sparkle", "pen", "layout", "sound", "shield", "book", "help", "chart", "backup", "update", "lang", "play", "info", "palette", "gear", "search", "back", "chev", "link", "check")) {
            val p = CountLux(); Lux.icon(p, id, 20f, 20f, 40f, 0); assertEquals(0, p.bad)
        }
    }
}
