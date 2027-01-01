package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * v4.1: customizable toolbar, key / popup shapes, toolbar rim, RGB-wave letters, new key effects, find & replace,
 * «গোপন বার্তা» (AES-GCM + PBKDF2), the .matrakitheme file, QR codes, photo palette and the classic themes.
 * Timing checks run only with MATRAKI_PERF=1 (CI runners are noisy).
 */
class V41Test {
    private fun src(n: String) = File("src/main/java/com/sojib/matraki/$n").readText()
    private val perf = System.getenv("MATRAKI_PERF") == "1"

    // ------------------------------------------------------------------ toolbar
    @Test fun toolbarParseAndLimits() {
        assertEquals(ToolbarTools.DEFAULT, ToolbarTools.parse(null))
        assertEquals(ToolbarTools.DEFAULT, ToolbarTools.parse(""))
        assertEquals(emptyList<String>(), ToolbarTools.parse("-"))
        assertEquals(listOf("qr", "emoji"), ToolbarTools.parse("qr, nope ,emoji,qr"))
        val many = ToolbarTools.ids.joinToString(",")
        assertEquals(ToolbarTools.MAX, ToolbarTools.parse(many).size)
        assertEquals("-", ToolbarTools.encode(emptyList()))
        assertEquals("find,secret", ToolbarTools.encode(listOf("find", "secret", "find")))
        // every tool has a Bangla and an English label; the ids are unique
        assertEquals(ToolbarTools.ids.size, ToolbarTools.ids.toSet().size)
        for (t in ToolbarTools.all) { assertTrue(t.bn.isNotBlank()); assertTrue(t.en.isNotBlank()) }
        for (id in listOf("qr", "find", "secret", "theme", "resize", "floating", "layouts", "ai", "font")) assertTrue(id, id in ToolbarTools.ids)
    }

    @Test fun toolbarEditing() {
        val d = ToolbarTools.DEFAULT
        assertEquals(d - "mic", ToolbarTools.toggle(d, "mic"))
        assertEquals(d, ToolbarTools.toggle(d, "qr")) // full: nothing added
        assertEquals(d - "mic" + "qr", ToolbarTools.toggle(d - "mic", "qr"))
        assertEquals(d, ToolbarTools.toggle(d, "nope"))
        assertEquals(listOf("clip", "mic", "emoji", "translate", "onehand", "settings"), ToolbarTools.move(d, 0, 2))
        assertEquals(listOf("settings", "emoji", "clip", "mic", "translate", "onehand"), ToolbarTools.move(d, 5, 0))
        assertEquals(d, ToolbarTools.move(d, 9, 0))
        // drag from the grid onto a full row replaces that slot; onto a shorter row inserts
        assertEquals(listOf("emoji", "qr", "mic", "translate", "onehand", "settings"), ToolbarTools.insert(d, "qr", 1))
        assertEquals(listOf("qr", "emoji"), ToolbarTools.insert(listOf("emoji"), "qr", 0))
        assertEquals(listOf("emoji", "qr"), ToolbarTools.insert(listOf("emoji"), "qr", 7))
        // dragging a chosen tool from the grid just moves it
        assertEquals(listOf("mic", "emoji", "clip", "translate", "onehand", "settings"), ToolbarTools.insert(d, "mic", 0))
        for (l in listOf(d, ToolbarTools.insert(d, "qr", 3), ToolbarTools.toggle(d, "clip"))) assertTrue(l.size <= ToolbarTools.MAX)
    }

    // ------------------------------------------------------------------ shapes
    @Test fun keyShapes() {
        val den = 3f
        assertEquals(17, KeyShape.ids.size); assertEquals(KeyShape.ids.size, KeyShape.labels.size) // v4.2: 8 + 9
        assertEquals(KeyShape.NORMAL, KeyShape.valid(99))
        assertEquals(60f, KeyShape.radius(KeyShape.PILL, 9f, 120f, 150f, den), 0.01f)
        assertEquals(6f, KeyShape.radius(KeyShape.RECT, 30f, 100f, 150f, den), 0.01f)
        assertEquals(0f, KeyShape.radius(KeyShape.PIXEL, 30f, 100f, 150f, den), 0.01f)
        assertEquals(27f, KeyShape.radius(KeyShape.NORMAL, 27f, 100f, 150f, den), 0.01f)
        assertEquals(30f, KeyShape.radius(KeyShape.SOFT3D, 9f, 100f, 150f, den), 0.01f)
        assertTrue(KeyShape.round(KeyShape.TYPEWRITER, true)); assertFalse(KeyShape.round(KeyShape.TYPEWRITER, false)); assertFalse(KeyShape.round(KeyShape.PILL, true))
        for (s in KeyShape.ids) { assertTrue(KeyShape.depthDp(s) in 0f..4f); assertTrue(KeyShape.radius(s, 1000f, 80f, 100f, den) <= 50f) }
        assertTrue(KeyShape.depthDp(KeyShape.KEYCAP) > 0f && KeyShape.depthDp(KeyShape.NORMAL) == 0f)
    }

    @Test fun popupShapes() {
        assertEquals(PopupShape.PILL, PopupShape.resolve(PopupShape.AUTO, KeyShape.PILL))
        assertEquals(PopupShape.PILL, PopupShape.resolve(PopupShape.AUTO, KeyShape.TYPEWRITER))
        assertEquals(PopupShape.RECT, PopupShape.resolve(PopupShape.AUTO, KeyShape.PIXEL))
        assertEquals(PopupShape.NORMAL, PopupShape.resolve(PopupShape.AUTO, KeyShape.KEYCAP))
        assertEquals(PopupShape.LARGE_ROUND, PopupShape.resolve(PopupShape.LARGE_ROUND, KeyShape.PILL))
        assertEquals(PopupShape.NORMAL, PopupShape.resolve(77, KeyShape.NORMAL))
        assertTrue(PopupShape.previewH(PopupShape.LARGE_RECT) > PopupShape.previewH(PopupShape.NORMAL))
        assertEquals(50f, PopupShape.radius(PopupShape.PILL, 100f, 200f, 9f, 3f), 0.01f)
        assertEquals(6f, PopupShape.radius(PopupShape.RECT, 100f, 200f, 9f, 3f), 0.01f)
        assertEquals(9f, PopupShape.radius(PopupShape.NORMAL, 100f, 200f, 9f, 3f), 0.01f)
        assertEquals(PopupShape.ids.size, PopupShape.labels.size)
    }

    // ------------------------------------------------------------------ rim, rgb, key effects
    @Test fun rimAndRgbRespectAnimationScale() {
        for (s in RimFx.ids) {
            assertEquals(0f, RimFx.phase(s, 123_456L, 0f), 0f)
            val p = RimFx.phase(s, 123_456L, 1f); assertTrue(p in 0f..1f)
            assertTrue(RimFx.stops(s).size >= 3); assertNotNull(RimFx.labels[s])
            // a slower phone animation scale slows the loop
            assertNotEquals(RimFx.phase(s, 1000L, 1f), RimFx.phase(s, 1000L, 2f))
        }
        for (i in 0..50) { val f = RimFx.flame(i / 50f, 0.3f); assertTrue(f in 0f..1f) }
        assertEquals(RimFx.AURORA, RimFx.valid(0))
        assertEquals(0f, RgbLabels.shift(5000L, 1000f, 0f), 0f)
        assertTrue(RgbLabels.shift(1500L, 1000f, 1f) in 0f..1000f)
        assertEquals(7, RgbLabels.stops(true).size)
        for (c in RgbLabels.stops(false)) assertEquals(0xFF, c ushr 24)
    }

    @Test fun keyEffects() {
        for (s in listOf(KeyAnim.CIRCUIT, KeyAnim.PARTICLE, KeyAnim.FLAME, KeyAnim.WEB, KeyAnim.WAVE)) {
            assertTrue(s in KeyAnim.ids); assertEquals(s, KeyAnim.effective(true, s, 1f)); assertEquals(KeyAnim.NONE, KeyAnim.effective(true, s, 0f))
        }
        assertEquals(KeyAnim.ids.size, KeyAnim.labels.size)
        assertEquals(Burst.N, Burst.speed.size); for (v in Burst.speed) assertTrue(v in 0.5f..1.01f)
        // the painter draws with preallocated paints only (no new objects inside draw)
        val painter = src("KeyAnim.kt").substringAfter("class KeyAnimPainter")
        val draw = painter.substringAfter("fun draw(").substringBefore("private fun flame")
        assertNull("draw allocates", Regex("\\b(Paint|RectF|Path|LinearGradient|FloatArray)\\(").find(draw)?.value)
    }

    // ------------------------------------------------------------------ find & replace
    @Test fun findReplace() {
        val t = "আমি ভাত খাই। আমি পানি খাই। Hello hello"
        assertEquals(2, FindReplace.count(t, "আমি")); assertEquals(2, FindReplace.count(t, "HELLO")); assertEquals(1, FindReplace.count(t, "Hello", false)); assertEquals(0, FindReplace.count(t, "HELLO", false))
        assertEquals(0, FindReplace.count(t, ""))
        val (o, n) = FindReplace.replaceAll(t, "খাই", "খেলাম")
        assertEquals(2, n); assertEquals("আমি ভাত খেলাম। আমি পানি খেলাম। Hello hello", o)
        assertEquals("aaa" to 0, FindReplace.replaceAll("aaa", "", "b"))
        assertEquals("bb" to 2, FindReplace.replaceAll("aaaa", "aa", "b"))
        if (perf) { val big = "শব্দ ".repeat(20_000); val t0 = System.nanoTime(); FindReplace.replaceAll(big, "শব্দ", "কথা"); assertTrue((System.nanoTime() - t0) / 1e6 < 200) }
    }

    // ------------------------------------------------------------------ secret message
    @Test fun base64() {
        val r = java.util.Random(7)
        for (n in 0..70) {
            val b = ByteArray(n).also { r.nextBytes(it) }
            assertEquals(java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b), B64.encode(b))
            assertEquals(java.util.Base64.getEncoder().encodeToString(b), B64.encode(b, url = false))
            assertTrue(b.contentEquals(B64.decode(B64.encode(b))!!)); assertTrue(b.contentEquals(B64.decode(B64.encode(b, false))!!))
        }
        assertNull(B64.decode("ab*c"))
    }

    @Test fun secretBox() {
        val msg = "আজ রাত ৮টায় দেখা হবে 🙂 — secret"
        val t0 = System.nanoTime()
        val sealed = SecretBox.seal(msg, "নদী-river")
        val ms = (System.nanoTime() - t0) / 1e6
        assertTrue(sealed.startsWith("🔒MK3.")) // v4.7: 310k PBKDF2 seals; assertFalse(sealed.contains(msg))
        assertTrue(SecretBox.isSecret(sealed)); assertFalse(SecretBox.isSecret("hello"))
        assertEquals(msg, SecretBox.open(sealed, "নদী-river"))
        // a copied chat bubble with a name and a time around it still opens
        assertEquals(msg, SecretBox.open("Rahim, 10:42\n$sealed\nseen", "নদী-river"))
        // two seals of the same text differ (random salt and IV)
        assertNotEquals(sealed, SecretBox.seal(msg, "নদী-river"))
        try { SecretBox.open(sealed, "wrong-pass"); fail() } catch (e: SecretBox.Bad) { assertTrue(e.bn.isNotBlank()) }
        val tampered = sealed.dropLast(3) + (if (sealed.endsWith("AAA")) "BBB" else "AAA")
        try { SecretBox.open(tampered, "নদী-river"); fail() } catch (_: SecretBox.Bad) {}
        try { SecretBox.seal(msg, "abc"); fail() } catch (_: SecretBox.Bad) {}
        try { SecretBox.seal("", "abcd"); fail() } catch (_: SecretBox.Bad) {}
        try { SecretBox.open("not a secret", "abcd"); fail() } catch (_: SecretBox.Bad) {}
        if (perf) assertTrue("seal took $ms ms", ms < 1500)
    }

    // ------------------------------------------------------------------ theme file
    @Test fun themeFileRoundTrip() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4, 5)
        val d = ThemeFile.Data("আমার থিম", null, 0xFF101826.toInt(), 0xFF1E2A3D.toInt(), 0xFFF2EEE6.toInt(), 0xFFC9A961.toInt(), 0xFF4A148C.toInt(),
            KeyShape.TYPEWRITER, PopupShape.PILL, KeyAnim.FLAME, RimFx.LAVA, true, true, Backlight.WAVE, 14, false, jpeg, 40, 2, true)
        val txt = ThemeFile.write(d)
        val e = ThemeFile.parse(txt, Themes.all.keys)
        assertEquals("আমার থিম", e.name); assertNull(e.baseId)
        assertEquals(d.bg, e.bg); assertEquals(d.key, e.key); assertEquals(d.text, e.text); assertEquals(d.accent, e.accent); assertEquals(d.grad, e.grad)
        assertEquals(KeyShape.TYPEWRITER, e.keyShape); assertEquals(PopupShape.PILL, e.popupShape); assertEquals(KeyAnim.FLAME, e.keyAnim)
        assertEquals(RimFx.LAVA, e.rim); assertTrue(e.rimOn); assertTrue(e.rgbLabels); assertEquals(Backlight.WAVE, e.backlight)
        assertEquals(14, e.radius); assertFalse(e.borders); assertTrue(jpeg.contentEquals(e.image!!)); assertEquals(40, e.dim); assertEquals(2, e.focus); assertTrue(e.blur)
        // a built-in theme travels by id; an unknown id falls back to the colours
        val base = ThemeFile.parse(ThemeFile.write(ThemeFile.Data("x", "c_cyber", 1, 2, 3, 4, 0, 0, 0, 1, 1, false, false, 0, 12, true, null, 35, 0, false)), Themes.all.keys)
        assertEquals("c_cyber", base.baseId); assertFalse(base.rimOn); assertNull(base.image)
        assertNull(ThemeFile.parse(ThemeFile.write(ThemeFile.Data("x", "gone", 1, 2, 3, 4, 0, 0, 0, 1, 1, false, false, 0, 12, true, null, 35, 0, false)), Themes.all.keys).baseId)
        // bad files are refused with a reason
        for (bad in listOf("nope", "{}", """{"app":"MatraKi"}""", """{"app":"MatraKi-theme","version":9,"colors":{}}""",
            """{"app":"MatraKi-theme","version":1,"colors":{"bg":"#12","key":"#000000","text":"#FFFFFF","accent":"#FF0000"}}""",
            """{"app":"MatraKi-theme","version":1,"colors":{"bg":"#000000","key":"#000000","text":"#FFFFFF","accent":"#FF0000"},"image":{"jpeg":"AAAA"}}""")) {
            try { ThemeFile.parse(bad, Themes.all.keys); fail(bad) } catch (x: ThemeFile.Bad) { assertTrue(x.bn.isNotBlank() && x.en.isNotBlank()) }
        }
        // out-of-range values are clamped, unknown keys ignored
        val c = ThemeFile.parse("""{"app":"MatraKi-theme","version":1,"colors":{"bg":"101826","key":"#1E2A3D","text":"#F2EEE6","accent":"#C9A961"},"keyShape":42,"keyEffect":99,"radius":500,"zzz":1}""", Themes.all.keys)
        assertEquals(0xFF101826.toInt(), c.bg); assertEquals(KeyShape.NORMAL, c.keyShape); assertEquals(KeyAnim.RIPPLE, c.keyAnim); assertEquals(22, c.radius)
        assertEquals("my-theme.matrakitheme", ThemeFile.fileName("My Theme!"))
        assertTrue(ThemeFile.fileName("আমার থিম").endsWith(".matrakitheme"))
    }

    // ------------------------------------------------------------------ QR
    @Test fun qrRoundTrip() {
        for (text in listOf("আমার ফোন নম্বর ০১৭১১-০০০০০০", "https://github.com/sojibcreates-maker/MatraKi-Keyboard", "অ".repeat(500))) {
            val m = QrMaker.matrix(text); assertNotNull(text, m); m!!
            val w = m.width; val h = m.height
            val px = IntArray(w * h) { if (m.get(it % w, it / w)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
            val bmp = com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(com.google.zxing.RGBLuminanceSource(w, h, px)))
            val got = com.google.zxing.qrcode.QRCodeReader().decode(bmp, mapOf(com.google.zxing.DecodeHintType.CHARACTER_SET to "UTF-8", com.google.zxing.DecodeHintType.PURE_BARCODE to true)).text
            assertEquals(text, got)
        }
        assertNull(QrMaker.matrix("")); assertNull(QrMaker.matrix("ক".repeat(2000)))
        // generated only: no camera permission
        assertFalse(File("src/main/AndroidManifest.xml").readText().contains("CAMERA"))
    }

    // ------------------------------------------------------------------ themes, palette, rules
    @Test fun classicThemes() {
        val g = Themes.groups.first { it.id == "classic" }
        assertTrue(g.ids.size in 6..10)
        for (id in g.ids) {
            assertTrue(id, Themes.all.containsKey(id)); assertTrue(id, Themes.en.containsKey(id)); assertTrue(id, Themes.classicLook.containsKey(id))
        }
        assertEquals(Themes.classicLook.keys, g.ids.toSet())
        assertEquals(KeyShape.TYPEWRITER, Themes.classicLook["c_typewriter"]!!.first)
        assertTrue(Themes.classicLook["c_rgb"]!!.second)
    }

    @Test fun photoPalette() {
        val dark = PhotoPalette.from(IntArray(100) { if (it % 10 == 0) 0xFFE53935.toInt() else 0xFF101418.toInt() })
        assertEquals(4, dark.size); for (c in dark) assertEquals(0xFF, c ushr 24)
        assertEquals(0xFFE53935.toInt(), dark[3]); assertTrue(Themes.lum(dark[2]) > 0.8)
        val light = PhotoPalette.from(IntArray(100) { 0xFFF0F0F0.toInt() })
        assertTrue(Themes.lum(light[2]) < 0.2); assertEquals(0xFF1A73E8.toInt(), light[3])
        assertEquals(4, PhotoPalette.from(IntArray(0)).size)
    }

    @Test fun rulesInSource() {
        // Tiro Bangla Regular only (no faux bold), keyboard draws stay allocation-free
        for (f in listOf("V41Draw.kt", "V41.kt")) assertFalse(f, src(f).contains("isFakeBoldText = true"))
        val kv = src("KeyboardView.kt")
        assertTrue(kv.contains("fun drawRgbLabels")); assertTrue(kv.contains("PopupShape.resolve(popupShape, keyShape)"))
        val rgb = kv.substringAfter("private fun drawRgbLabels").substringBefore("private fun clipOutKey")
        assertTrue("shader made once per width", rgb.contains("if (sh == null || rgbW != w"))
        val ime = src("MatraKiIME.kt")
        for (id in listOf("\"qr\" ->", "\"find\" ->", "\"secret\" ->", "\"more\" ->", "\"resize\" ->")) assertTrue(id, ime.contains(id))
        assertTrue(src("Panels.kt").contains("ids.map { ToolIcons.res(it) to it }"))
    }
}
