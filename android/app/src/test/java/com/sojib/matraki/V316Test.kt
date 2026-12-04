package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v3.16: the emoji-row ⋯ crash (double release of the gesture's velocity tracker), key animations, the new
 * minimal / love / Liberation War themes (readable text ≥ 4.5:1), and the all-Bangla intro.
 */
class V316Test {
    /** Stand-in for android.util.Pools.SimplePool, which VelocityTracker.recycle() uses: a second release throws. */
    private class StrictPool {
        val inPool = HashSet<Any>()
        fun release(o: Any) { check(inPool.add(o)) { "Already in the pool!" } }
    }
    private class Tracker(val pool: StrictPool) { fun recycle() = pool.release(this) }

    /** The v3.15 EmojiStrip ACTION_UP: tap ⋯ → onMore() removes the row, Android delivers ACTION_CANCEL meanwhile. */
    private class OldStrip(pool: StrictPool) {
        var vt: Tracker? = Tracker(pool)
        fun cancel() { vt?.recycle(); vt = null }
        fun up(onMore: () -> Unit) { val v = vt!!; onMore(); v.recycle(); vt = null }
    }
    /** v3.16: release once (reference cleared first), then act on the tap (posted). */
    private class NewStrip(pool: StrictPool) {
        var vt: Tracker? = Tracker(pool)
        private fun releaseTracker() { val t = vt ?: return; vt = null; GestureOnce.release(t) { it.recycle() } }
        fun cancel() = releaseTracker()
        fun up(post: (() -> Unit) -> Unit, onMore: () -> Unit) { releaseTracker(); post(onMore) }
    }

    @Test fun emojiRowMoreDoesNotDoubleRecycle() {
        // reproduces the crash: the panel opening during the tap cancels the gesture inside onMore()
        val p1 = StrictPool(); val old = OldStrip(p1)
        var crashed = false
        try { old.up { old.cancel() } } catch (e: IllegalStateException) { crashed = e.message == "Already in the pool!" }
        assertTrue("v3.15 path double-recycles the tracker", crashed)
        // fixed path: same sequence (cancel arrives while the posted onMore runs) releases exactly once
        val p2 = StrictPool(); val fixed = NewStrip(p2)
        val queue = ArrayList<() -> Unit>()
        fixed.up({ queue.add(it) }) { fixed.cancel() }
        queue.forEach { it() }
        assertEquals(1, p2.inPool.size)
        fixed.cancel(); fixed.cancel()  // more cancels are harmless
        assertEquals(1, p2.inPool.size)
        assertFalse(GestureOnce.release(null as Tracker?) { it.recycle() })
    }

    @Test fun keyAnimations() {
        assertEquals(KeyAnim.NONE, KeyAnim.effective(true, KeyAnim.RIPPLE, 0f))   // system animations off
        assertEquals(KeyAnim.NONE, KeyAnim.effective(false, KeyAnim.POP, 1f))     // master switch off
        assertEquals(KeyAnim.NONE, KeyAnim.effective(true, 99, 1f))
        for (s in KeyAnim.ids) assertEquals(s, KeyAnim.effective(true, s, 1f))
        assertEquals(KeyAnim.ids.size, KeyAnim.labels.size)
        // v3.17: 180–250 ms (was ≤ 150 ms, too short to see under the finger)
        for (sc in floatArrayOf(0.5f, 1f, 1.5f, 10f)) { val d = KeyAnim.duration(sc); assertTrue("180–250 ms: $d", d in KeyAnim.MIN_MS..KeyAnim.MAX_MS) }
        assertEquals(0L, KeyAnim.duration(0f))
        assertEquals(1f, KeyAnim.progress(100, 0, 0), 0f)
        var last = -1f
        for (ms in 0L..200L step 10) { val t = KeyAnim.progress(1000 + ms, 1000, 150); assertTrue(t >= last && t in 0f..1f); last = t }
        assertEquals(1f, last, 0f)
        // v3.17: «পপ» grows the key (up to +12 %) instead of an 8 % dip hidden under the finger
        for (i in 0..20) { val s = KeyAnim.popScale(i / 20f); assertTrue("pop $s", s in 1f..1.1201f) }
        assertEquals(1f, KeyAnim.popScale(1f), 1e-4f); assertEquals(1f, KeyAnim.popScale(0f), 1e-4f)
        assertEquals(0, KeyAnim.fade(1f, 0xFF)); assertEquals(0x80, KeyAnim.fade(0f, 0x80))
        assertEquals(0f, KeyAnim.easeOut(0f), 0f); assertEquals(1f, KeyAnim.easeOut(1f), 0f)
        // default: on, subtle ripple
        assertEquals(KeyAnim.RIPPLE, 1)
    }

    private fun lin(c: Int): Double { val s = c / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
    private fun lum(c: Int) = 0.2126 * lin((c shr 16) and 255) + 0.7152 * lin((c shr 8) and 255) + 0.0722 * lin(c and 255)
    private fun contrast(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    private fun over(fg: Int, bg: Int): Int {
        val a = ((fg ushr 24) and 255) / 255.0
        fun ch(s: Int) = (((fg shr s) and 255) * a + ((bg shr s) and 255) * (1 - a)).toInt() and 255
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    @Test fun newThemeSections() {
        val g = Themes.groups.associateBy { it.id }
        val minimal = g["minimal"]!!.ids; val love = g["love"]!!.ids; val mukti = g["mukti"]!!.ids
        assertEquals("মিনিমাল", g["minimal"]!!.bn); assertEquals("ভালোবাসা", g["love"]!!.bn); assertEquals("মুক্তিযুদ্ধ", g["mukti"]!!.bn)
        assertTrue(minimal.size >= 8); assertTrue(love.size >= 4); assertTrue(mukti.size in 3..4)
        for (id in minimal) assertEquals("$id is flat (no art, no gradient)", 0, Themes.all[id]!!.second.art + Themes.all[id]!!.second.bg2)
        for (id in love) assertTrue("$id love motif", ThemeArt.love.contains(Themes.all[id]!!.second.art))
        for (id in mukti) assertTrue("$id Liberation War motif", ThemeArt.mukti.contains(Themes.all[id]!!.second.art))
        assertEquals(0xFF006A4E.toInt(), Themes.all["mukti71"]!!.second.bg)
        for (id in listOf("mukti71", "bijoy16")) { val t = Themes.all[id]!!.second; assertTrue("$id flag red", listOf(t.ink1, t.ink2).contains(0xFFF42A41.toInt())) }
        // every v3.15 theme still there, default still Onyx
        for (id in listOf("auto", "onyx", "paper", "amoled", "aurora", "ekushe", "shadhinota", "bijoy", "boishakh", "eid_fitr", "hijri", "graphite", "snow", "mint", "sand", "lavender"))
            assertTrue(id, Themes.all.containsKey(id))
        assertEquals(0xFF0A0B0C.toInt(), Themes.onyx.bg); assertEquals(0xFFC9A961.toInt(), Themes.onyx.accent)
        // readable: text and the accent keys' text ≥ 4.5:1 on every key colour over every background it can sit on
        val bad = ArrayList<String>()
        for (id in minimal + love + mukti) {
            val base = Themes.all[id]!!.second; val t = Themes.overlay(base)
            val unders = listOfNotNull(base.bg, base.bg2.takeIf { it != 0 }, base.ink1.takeIf { base.art != 0 }, base.ink2.takeIf { base.art != 0 })
            for (u in unders) for (k in listOf(t.key, t.special, t.keyPressed, Themes.lift(t.key, t.text, t.dark))) {
                val c = contrast(t.text, over(k, (u and 0x00FFFFFF) or (0xFF shl 24)))
                if (c < 4.5) bad += "$id text %.2f".format(c)
            }
            val acc = contrast(t.accentText, t.accent)
            if (acc < 4.5) bad += "$id accent %.2f".format(acc)
            assertTrue("$id English name", Themes.en.containsKey(id))
        }
        assertTrue("low contrast: $bad", bad.isEmpty())
    }

    @Test fun introIsAllBangla() {
        for (s in LuxIntro.slides) for (txt in listOf(s.line1, s.line2, s.body, s.button, LuxIntro.SKIP)) {
            assertFalse("Latin letters in «$txt»", txt.any { it in 'a'..'z' || it in 'A'..'Z' })
            assertFalse("arrow glyph (missing in Tiro) in «$txt»", txt.any { it in '\u2190'..'\u21FF' || it in '\u27F0'..'\u27FF' || it in '\u2794'..'\u27BF' })
        }
    }
}
