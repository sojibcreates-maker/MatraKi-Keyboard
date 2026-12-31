package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v4.5: the toolbar logo loop (timing, switches, sprite table) and the five shapla themes. */
class V45Test {
    private fun f(p: String) = listOf(File(p), File("app/$p")).first { it.exists() }
    private fun lin(c: Int): Double { val s = c / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
    private fun lum(c: Int) = 0.2126 * lin((c shr 16) and 255) + 0.7152 * lin((c shr 8) and 255) + 0.0722 * lin(c and 255)
    private fun contrast(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    private fun over(fg: Int, bg: Int): Int {
        val a = ((fg ushr 24) and 255) / 255.0
        fun ch(s: Int) = (((fg shr s) and 255) * a + ((bg shr s) and 255) * (1 - a)).toInt() and 255
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
    private val ids = listOf("s_shapla", "s_shapla_night", "s_lalsobuj", "s_krishnachura", "s_padma")

    @Test fun loopTimeline() {
        assertEquals(LogoLoop.HOLD_MS + LogoLoop.CLOSE_MS + LogoLoop.PLAY_MS, LogoLoop.CYCLE_MS)
        // the bloom itself is 2.5–3.5 s, the whole cycle under 4.5 s
        assertTrue(LogoLoop.PLAY_MS in 2500L..3500L); assertTrue(LogoLoop.CYCLE_MS < 4500L)
        assertEquals(600L, LogoLoop.HOLD_MS)
        // starts on the full icon (same as the static logo), folds, blooms, and repeats
        assertEquals(LogoLoop.HOLD, LogoLoop.phase(0)); assertEquals(1f, LogoLoop.closeK(0), 0f); assertEquals(LogoLoop.PLAY_T, LogoLoop.animT(0), 0f)
        assertEquals(LogoLoop.CLOSE, LogoLoop.phase(LogoLoop.HOLD_MS + 10))
        assertTrue(LogoLoop.closeK(LogoLoop.HOLD_MS + LogoLoop.CLOSE_MS - 1) < 0.01f)
        val playStart = LogoLoop.HOLD_MS + LogoLoop.CLOSE_MS
        assertEquals(LogoLoop.PLAY, LogoLoop.phase(playStart)); assertEquals(0f, LogoLoop.animT(playStart), 1e-4f); assertEquals(1f, LogoLoop.closeK(playStart), 0f)
        assertEquals(LogoLoop.PLAY_T, LogoLoop.animT(LogoLoop.CYCLE_MS - 1), 0.01f)
        // loops forever: same frame one cycle later, also after hours
        for (ms in listOf(0L, 700L, 1500L, 3000L)) {
            assertEquals(LogoLoop.animT(ms), LogoLoop.animT(ms + LogoLoop.CYCLE_MS * 1000), 1e-5f)
            assertEquals(LogoLoop.closeK(ms), LogoLoop.closeK(ms + LogoLoop.CYCLE_MS * 7), 1e-5f)
        }
        // no frames while resting, ~30 fps otherwise
        assertEquals(LogoLoop.HOLD_MS, LogoLoop.nextDelay(0)); assertEquals(100L, LogoLoop.nextDelay(LogoLoop.HOLD_MS - 100))
        assertEquals(33L, LogoLoop.nextDelay(playStart + 500)); assertEquals(33L, LogoLoop.nextDelay(LogoLoop.HOLD_MS + 5))
        assertEquals(LogoLoop.HOLD, LogoLoop.phase(-5))
        // time on the splash timeline never goes backwards inside a bloom
        var last = -1f
        for (ms in playStart until LogoLoop.CYCLE_MS step 16) { val t = LogoLoop.animT(ms); assertTrue(t >= last); last = t }
    }

    @Test fun loopSwitches() {
        assertTrue(LogoLoop.allowed(true, 1f, false))
        assertFalse("setting off", LogoLoop.allowed(false, 1f, false))
        assertFalse("animations removed", LogoLoop.allowed(true, 0f, false))
        assertFalse("battery saver", LogoLoop.allowed(true, 1f, true))
        assertTrue(LogoLoop.allowed(true, 0.5f, false))
        val prefs = f("src/main/java/com/sojib/matraki/Prefs.kt").readText()
        assertTrue("default on", prefs.contains("sp.getBoolean(\"logo_anim\", true)"))
        val ime = f("src/main/java/com/sojib/matraki/MatraKiIME.kt").readText()
        // started with the keyboard view, stopped with it, live setting
        for (h in listOf("onWindowShown", "onWindowHidden", "onFinishInputView")) assertTrue(h, Regex("override fun $h\\([^)]*\\)[^\\n]*\\{\\n(.*\\n){0,3}.*logoShown").containsMatchIn(ime))
        assertTrue(ime.contains("\"logo_anim\")"))
        assertTrue(f("src/main/java/com/sojib/matraki/SettingsActivity.kt").readText().contains("L(\"লোগো এনিমেশন\", \"Logo animation\")"))
    }

    @Test fun toolbarAtlas() {
        val png = f("src/main/assets/splash/matraki_toolbar.png")
        assertTrue("small", png.length() < 200_000)
        // PNG IHDR: width and height, big-endian, at bytes 16..23 (javax.imageio is not on the unit-test classpath)
        val hdr = png.readBytes()
        fun be(o: Int) = ((hdr[o].toInt() and 255) shl 24) or ((hdr[o + 1].toInt() and 255) shl 16) or ((hdr[o + 2].toInt() and 255) shl 8) or (hdr[o + 3].toInt() and 255)
        class Sz(val width: Int, val height: Int)
        val img = Sz(be(16), be(20))
        assertEquals(ToolbarLogoAtlas.W, img.width); assertEquals(ToolbarLogoAtlas.H, img.height)
        assertTrue("decoded ≤ 1 MB", img.width.toLong() * img.height * 4 <= 1_000_000)
        val r = ToolbarLogoAtlas.ROWS; val S = ToolbarLogoAtlas.STRIDE; val sp = SplashAtlas.ROWS
        assertEquals(43 * S, r.size)
        val inAtlas = (0 until 43).filter { r[it * S + 2] > 0 }
        assertEquals("no texts, no tile shadow", (0 until 43).toSet() - setOf(SplashView.TILE_SH, SplashView.TEXT_BN, SplashView.TEXT_EN), inAtlas.toSet())
        for (i in inAtlas) {
            val k = i * S
            assertEquals(4, r[k + 6])
            assertTrue(r[k + 3] > 0 && r[k] >= 1 && r[k + 1] >= 1)
            assertTrue("inside $i", r[k] + r[k + 2] <= img.width && r[k + 1] + r[k + 3] <= img.height)
            // covers the same canvas box as the splash sprite (padded up to a multiple of 4 px)
            assertEquals(sp[k + 4], r[k + 4]); assertEquals(sp[k + 5], r[k + 5])
            assertTrue("w $i", Math.abs(r[k + 2] * 4 - sp[k + 2] * sp[k + 6]) < 4); assertTrue("h $i", Math.abs(r[k + 3] * 4 - sp[k + 3] * sp[k + 6]) < 4)
        }
        // the sprites do not overlap (2 px gaps)
        for (a in inAtlas) for (b in inAtlas) if (a < b) {
            val x = a * S; val y = b * S
            val sep = r[x] + r[x + 2] <= r[y] || r[y] + r[y + 2] <= r[x] || r[x + 1] + r[x + 3] <= r[y + 1] || r[y + 1] + r[y + 3] <= r[x + 1]
            assertTrue("overlap $a $b", sep)
        }
    }

    @Test fun shaplaThemes() {
        val g = Themes.groups.first { it.id == "shapla" }
        assertEquals(ids, g.ids)
        assertEquals("shapla first in Settings › থিম", "shapla", Themes.groups.first().id)
        assertEquals(listOf("শাপলা", "শাপলা রাত", "লাল-সবুজ শাপলা", "কৃষ্ণচূড়া", "পদ্মপুকুর"), ids.map { Themes.all[it]!!.first })
        // Bangla names stay unique across all themes
        val names = Themes.all.values.map { it.first }
        assertEquals(names.size, names.toSet().size)
        for (id in ids) {
            val t = Themes.all[id]!!.second
            assertTrue(id, Themes.en.containsKey(id)); assertTrue(id, Themes.shaplaLook.containsKey(id))
            assertTrue("$id art", t.art in ThemeArt.shapla && t.art in ThemeArt.all)
            assertEquals(ThemeCats.COLOR, ThemeCats.of(id, t))
        }
        assertEquals(ids.toSet(), Themes.shaplaLook.keys)
        assertEquals(setOf(ThemeArt.SHAPLA, ThemeArt.SHAPLA_NIGHT, ThemeArt.SHAPLA_SUN, ThemeArt.KRISHNACHURA, ThemeArt.LOTUS_POND), ids.map { Themes.all[it]!!.second.art }.toSet())
        // the icon's colours: red action key on the light shapla, the flag's red sun on Bangladesh green
        assertEquals(0xFFD62839.toInt(), Themes.all["s_shapla"]!!.second.accent)
        assertEquals(0xFFF42A41.toInt(), Themes.all["s_lalsobuj"]!!.second.ink1)
        assertTrue(Themes.all["s_shapla_night"]!!.second.dark); assertFalse(Themes.all["s_shapla"]!!.second.dark)
    }

    /** Key labels, hints, the action key and the toolbar icons (drawn in the text colour on the strip) stay readable. */
    @Test fun shaplaReadable() {
        val sb = StringBuilder()
        for (id in ids) {
            val base = Themes.all[id]!!.second; val t = Themes.overlay(base)
            val unders = listOf(base.bg, base.bg2, base.ink1, base.ink2)
            var minText = 99.0; var minHint = 99.0; var minStrip = 99.0
            for (u in unders) {
                for (k in listOf(t.key, t.special, Themes.lift(t.key, t.text, t.dark))) {
                    val keyC = over(k, u or (0xFF shl 24))
                    minText = minOf(minText, contrast(t.text, keyC)); minHint = minOf(minHint, contrast(t.hint, keyC))
                }
            }
            // the strip sits over the top of the background (bg) and the art there
            for (u in listOf(base.bg, mixTop(base))) minStrip = minOf(minStrip, contrast(t.text, over(t.strip, u)))
            val acc = contrast(t.accentText, t.accent)
            sb.append("%-15s text %.2f hint %.2f strip %.2f accent %.2f\n".format(id, minText, minHint, minStrip, acc))
            assertTrue("$id text $minText", minText >= 4.5); assertTrue("$id hint $minHint", minHint >= 2.0)
            assertTrue("$id toolbar $minStrip", minStrip >= 4.5); assertTrue("$id accent $acc", acc >= 3.0)
        }
        println(sb)
    }
    private fun mixTop(b: Theme): Int {
        // a quarter of the way down the gradient (the toolbar is the top strip)
        fun ch(s: Int) = ((((b.bg shr s) and 255) * 0.75 + ((b.bg2 shr s) and 255) * 0.25).toInt() and 255) shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    @Test fun shaplaArtIsCheap() {
        class Count : Pen {
            var ops = 0; var bad = 0; var depth = 0
            private fun chk(vararg v: Float) { ops++; for (x in v) if (x.isNaN() || x.isInfinite()) bad++ }
            override fun fill(color: Int) {}
            override fun rect(l: Float, t: Float, r: Float, b: Float) = chk(l, t, r, b)
            override fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float) = chk(l, t, r, b, rad)
            override fun circle(cx: Float, cy: Float, r: Float) = chk(cx, cy, r)
            override fun oval(l: Float, t: Float, r: Float, b: Float) = chk(l, t, r, b)
            override fun ring(cx: Float, cy: Float, r: Float, width: Float) = chk(cx, cy, r, width)
            override fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float) = chk(x1, y1, x2, y2, width)
            override fun moveTo(x: Float, y: Float) = chk(x, y)
            override fun lineTo(x: Float, y: Float) = chk(x, y)
            override fun quadTo(cx: Float, cy: Float, x: Float, y: Float) = chk(cx, cy, x, y)
            override fun closeFill() { ops++ }
            override fun strokePath(width: Float) = chk(width)
            override fun vGrad(l: Float, t: Float, r: Float, b: Float, top: Int, bottom: Int) = chk(l, t, r, b)
            override fun dGrad(l: Float, t: Float, r: Float, b: Float, c0: Int, c1: Int) = chk(l, t, r, b)
            override fun glow(cx: Float, cy: Float, r: Float, color: Int) = chk(cx, cy, r)
            override fun crescent(cx: Float, cy: Float, r: Float, dx: Float, dy: Float, rCut: Float) = chk(cx, cy, r, dx, dy, rCut)
            override fun save() { depth++ }
            override fun rotate(deg: Float, px: Float, py: Float) = chk(deg, px, py)
            override fun translate(dx: Float, dy: Float) = chk(dx, dy)
            override fun clip(l: Float, t: Float, r: Float, b: Float) = chk(l, t, r, b)
            override fun restore() { depth-- }
            override fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, bangla: Boolean) = chk(x, y, size)
        }
        for (id in ids) {
            val t = Themes.all[id]!!.second
            for ((w, h) in listOf(1080f to 860f, 300f to 252f, 1f to 1f)) {
                val p = Count(); ThemeArt.draw(p, t.art, w, h, t)
                assertEquals(0, p.depth); assertEquals(0, p.bad); assertTrue("$id ${p.ops}", p.ops in 50..3000)
            }
        }
    }
}
