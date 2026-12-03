package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * v3.15: theme registry, readable text on every theme, the photo-theme sizing maths, the background drawable's
 * size, and JVM renders of every theme / tile sheet / intro slide (written to ../../work/v315 for screenshots).
 */
class V315ThemeTest {
    private fun lin(c: Int): Double { val s = c / 255.0; return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
    private fun lum(c: Int) = 0.2126 * lin((c shr 16) and 255) + 0.7152 * lin((c shr 8) and 255) + 0.0722 * lin(c and 255)
    private fun contrast(a: Int, b: Int): Double { val x = lum(a); val y = lum(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    /** [fg] (with alpha) composited over the opaque [bg]. */
    private fun over(fg: Int, bg: Int): Int {
        val a = ((fg ushr 24) and 255) / 255.0
        fun ch(s: Int) = (((fg shr s) and 255) * a + ((bg shr s) and 255) * (1 - a)).toInt() and 255
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
    // reports go to the project work folder when run from the workspace, else to build/ (e.g. in the GitHub repo)
    private val out = (if (File("../../matraki").isDirectory) File("../../work/v315") else File("build/v315")).apply { mkdirs() }

    @Test fun registry() {
        val grouped = Themes.groups.flatMap { it.ids }
        assertEquals("a theme listed twice", grouped.size, grouped.toSet().size)
        assertEquals("every theme in exactly one section", Themes.all.keys, grouped.toSet())
        assertTrue(Themes.groups.map { it.id }.containsAll(listOf("modern", "bd", "fest", "islamic")))
        for (id in grouped) assertTrue("English name for $id", Themes.en.containsKey(id))
        // Onyx palette untouched (default dark look)
        val o = Themes.onyx
        assertEquals(0xFF0A0B0C.toInt(), o.bg); assertEquals(0xFF191C1F.toInt(), o.key); assertEquals(0xFFF2EEE6.toInt(), o.text); assertEquals(0xFFC9A961.toInt(), o.accent)
        // national days carry the flag colours
        for (id in listOf("ekushe", "shadhinota", "bijoy")) {
            val t = Themes.all[id]!!.second
            assertTrue("$id uses flag red", listOf(t.accent, t.ink1, t.ink2).contains(0xFFF42A41.toInt()))
        }
        assertEquals(0xFF006A4E.toInt(), Themes.all["bijoy"]!!.second.bg)
        // Islamic festival themes use only the allowed motifs
        for (id in Themes.groups.first { it.id == "islamic" }.ids) assertTrue("$id motif", ThemeArt.islamic.contains(Themes.all[id]!!.second.art))
        assertTrue("at least 20 new art/gradient themes", Themes.all.values.count { it.second.art != 0 } >= 20)
    }

    @Test fun readableOnEveryTheme() {
        val sb = StringBuilder("theme  minText  minHint  accentText\n"); val bad = ArrayList<String>()
        for ((id, pair) in Themes.all) {
            val base = pair.second; val t = Themes.overlay(base)
            // backgrounds a key can sit on: both gradient ends and (worst case, fully opaque) both art inks
            val unders = listOfNotNull(base.bg, base.bg2.takeIf { it != 0 }, base.ink1.takeIf { base.art != 0 }, base.ink2.takeIf { base.art != 0 })
            var minText = 99.0; var minHint = 99.0
            for (u in unders) for (k in listOf(t.key, t.special, Themes.lift(t.key, t.text, t.dark))) {
                val keyC = over(k, (u and 0x00FFFFFF) or (0xFF shl 24))
                minText = minOf(minText, contrast(t.text, keyC)); minHint = minOf(minHint, contrast(t.hint, keyC))
            }
            val acc = contrast(t.accentText, t.accent)
            sb.append("%-11s %5.2f  %5.2f  %5.2f\n".format(id, minText, minHint, acc))
            if (minText < 4.5) bad += "$id text $minText"
            if (minHint < 2.0) bad += "$id hint $minHint"
            if (base.art != 0 && acc < 3.0) bad += "$id accentText $acc"
        }
        File(out, "contrast.txt").writeText(sb.toString())
        println(sb)
        assertTrue("low contrast: $bad", bad.isEmpty())
    }

    @Test fun photoSizing() {
        val screens = listOf(1080 to 860, 720 to 560, 1440 to 1150, 600 to 420)
        val photos = listOf(1000 to 8000, 8000 to 500, 20 to 10, 12000 to 9000, 3024 to 4032, 1 to 1, 4032 to 3024)
        for ((dw, dh) in screens) for ((w, h) in photos) for (focus in 0..2) {
            val r = CropMath.crop(w, h, dw, dh, focus)
            assertTrue("inside $w×$h: ${r.toList()}", r[0] >= 0 && r[1] >= 0 && r[2] <= w && r[3] <= h && r[2] > r[0] && r[3] > r[1])
            val cw = r[2] - r[0]; val ch = r[3] - r[1]
            // same shape as the keyboard (within rounding of one source pixel)
            val err = abs(cw.toDouble() / ch - dw.toDouble() / dh)
            val tol = dw.toDouble() / dh * (1.0 / minOf(cw, ch)) + 0.01
            assertTrue("aspect $w×$h→$dw×$dh got $cw×$ch", err <= tol || cw == w && ch == h)
            if (focus == 1) assertEquals(0, r[1]); if (focus == 2) assertEquals(h, r[3])
            // left/right always centred
            assertTrue(abs(r[0] - (w - r[2])) <= 1)
        }
        // decoding: power-of-two sample that still covers the keyboard, and memory stays bounded for any photo
        for ((w, h) in photos) {
            val s = CropMath.sampleToCover(w, h, 1080, 540)
            assertTrue(s >= 1 && Integer.bitCount(s) == 1)
            val dw = w / s; val dh = h / s
            if (w >= 1080 && h >= 540) assertTrue("covers: $w×$h /$s", dw >= 1080 && dh >= 540)
            assertTrue("memory $w×$h /$s = ${dw.toLong() * dh * 4}", dw.toLong() * dh * 4 <= 1080L * 4 * 8000 / 2 || s == 1)
            val f = CropMath.sampleToFit(w, h, 1600); val fit = CropMath.fitSize(w / f, h / f, 1600)
            assertTrue("import ≤1600: $w×$h → ${fit.toList()}", maxOf(fit[0], fit[1]) <= maxOf(1600, 0) && fit[0] >= 1 && fit[1] >= 1)
            assertTrue("import sample bounds memory", maxOf(w, h) / f <= 3200)
        }
        // the bitmap the keyboard decodes for a 12000×9000 photo after import (≤1600) is small
        val imp = CropMath.fitSize(12000 / CropMath.sampleToFit(12000, 9000, 1600), 9000 / CropMath.sampleToFit(12000, 9000, 1600), 1600)
        assertEquals(listOf(1600, 1200), imp.toList())
        // EXIF
        assertEquals(90, CropMath.exifDegrees(6)); assertEquals(270, CropMath.exifDegrees(8)); assertEquals(180, CropMath.exifDegrees(3)); assertEquals(0, CropMath.exifDegrees(1))
        assertEquals(listOf(3024, 4032), CropMath.rotatedSize(4032, 3024, 90).toList())
        // bad input never crashes
        CropMath.crop(0, 0, 100, 100, 0); CropMath.crop(100, 100, 0, 0, 0); assertEquals(1, CropMath.sampleToCover(0, 0, 0, 0))
    }

    @Test fun backgroundHasNoSize() {
        // the keyboard background (photo or art) must never give the keyboard a height of its own
        val b = Backdrop(Themes.onyx, 0, false, ThemeArt.CRESCENT, null, 0, 0, 0)
        assertEquals(-1, b.intrinsicHeight); assertEquals(-1, b.intrinsicWidth); assertEquals(0, b.minimumHeight); assertEquals(0, b.minimumWidth)
    }

    /** Records the art's drawing calls: every coordinate finite, the drawing stays cheap (op count). */
    private class CountPen : Pen {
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

    @Test fun artDrawsEverywhere() {
        val sb = StringBuilder("art ops per draw (keyboard 1080×860 / tile 300×252)\n")
        for ((id, pair) in Themes.all) {
            val t = pair.second
            for ((w, h) in listOf(1080f to 860f, 300f to 252f, 1f to 1f, 2400f to 700f)) {
                val p = CountPen(); ThemePreview.draw(p, t, w, h); ThemeArt.draw(p, t.art, w, h, t)
                assertEquals("$id save/restore balanced", 0, p.depth); assertEquals("$id finite coordinates", 0, p.bad)
                if (w == 1080f) { sb.append("%-11s %5d\n".format(id, p.ops)); assertTrue("$id art stays light: ${p.ops} ops", p.ops < 4000) }
            }
        }
        for (s in IntroArt.slides) { val p = CountPen(); IntroArt.draw(p, s.art, 720f, 640f); assertEquals(0, p.depth); assertEquals(0, p.bad) }
        File(out, "art_ops.txt").writeText(sb.toString())
    }
}
