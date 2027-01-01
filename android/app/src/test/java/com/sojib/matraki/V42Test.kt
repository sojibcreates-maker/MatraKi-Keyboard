package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator

/** v4.2 pure logic: «আমার তথ্য» matching and field rules, sealing, smart chips, theme categories, key shapes. */
class V42Test {
    private val name = InfoEntry("n1", InfoType.NAME, "", "Md Sojib Hossain")
    private val bnName = InfoEntry("n2", InfoType.NAME, "বাড়ি", "মোঃ সজীব হোসেন")
    private val mail = InfoEntry("e1", InfoType.EMAIL, "", "sojibnothing3a@gmail.com")
    private val work = InfoEntry("e2", InfoType.EMAIL, "অফিস", "sojib@diplomaticclub.qa")
    private val phone = InfoEntry("p1", InfoType.PHONE, "", "+880 1303 468501")
    private val addr = InfoEntry("a1", InfoType.ADDR, "কাতার", "Ezdan Village 29, Al Wukair, Al Wakrah")
    private val all = listOf(name, bnName, mail, work, phone, addr)
    private fun ids(h: List<InfoMatch.Hit>) = h.map { it.entry.id }

    // android.text.InputType values
    private val TEXT = 1; private val NUMBER = 2; private val PHONE = 3; private val DATETIME = 4
    private val EMAIL_V = 0x20; private val PERSON_V = 0x60; private val POSTAL_V = 0x70; private val PW_V = 0x80; private val VPW_V = 0x90
    private val WEB_EMAIL_V = 0xD0; private val WEB_PW_V = 0xE0; private val NUM_PW = 0x10

    @Test fun fieldRules() {
        assertEquals(Field.TEXT, InfoMatch.field(TEXT, false))
        assertEquals(Field.EMAIL, InfoMatch.field(TEXT or EMAIL_V, false))
        assertEquals(Field.EMAIL, InfoMatch.field(TEXT or WEB_EMAIL_V, false))
        assertEquals(Field.ADDRESS, InfoMatch.field(TEXT or POSTAL_V, false))
        assertEquals(Field.NAME, InfoMatch.field(TEXT or PERSON_V, false))
        assertEquals(Field.PHONE, InfoMatch.field(PHONE, false))
        assertEquals(Field.NUMBER, InfoMatch.field(NUMBER, false))
        for (pw in intArrayOf(TEXT or PW_V, TEXT or VPW_V, TEXT or WEB_PW_V, NUMBER or NUM_PW, DATETIME)) assertEquals(Field.BLOCKED, InfoMatch.field(pw, false))
        // private mode: nothing anywhere
        for (t in intArrayOf(TEXT, TEXT or EMAIL_V, PHONE, NUMBER)) assertEquals(Field.BLOCKED, InfoMatch.field(t, true))
        assertTrue(InfoMatch.match(all, "", "So", null, Field.BLOCKED).isEmpty())
        assertTrue(InfoMatch.offers(all, Field.BLOCKED).isEmpty())
    }

    @Test fun matchingWords() {
        // two letters of any word of an entry; one is not enough
        assertTrue(InfoMatch.match(all, "", "S", null, Field.TEXT).isEmpty())
        assertTrue("n1" in ids(InfoMatch.match(all, "", "So", null, Field.TEXT)))
        assertTrue("n1" in ids(InfoMatch.match(all, "", "hoss", null, Field.TEXT)))   // later word, any case
        assertTrue("a1" in ids(InfoMatch.match(all, "hello ", "wuk", null, Field.TEXT)))
        // the middle of a word is not a match
        assertTrue("n1" !in ids(InfoMatch.match(all, "", "jib", null, Field.TEXT)))
        // words already committed are replaced too: "Hi Md Soj" → "Md " goes
        val h = InfoMatch.match(all, "Hi Md ", "Soj", null, Field.TEXT).first { it.entry.id == "n1" }
        assertEquals(3, h.replace)
        assertEquals(0, InfoMatch.match(all, "Hi ", "Soj", null, Field.TEXT).first { it.entry.id == "n1" }.replace)
        // the whole value already typed: no chip
        assertTrue("n1" !in ids(InfoMatch.match(all, "Md Sojib ", "Hossain", null, Field.TEXT)))
        // typed straight into the field (nothing composed): the token is in the committed text
        assertEquals(2, InfoMatch.match(all, "x so", "", null, Field.TEXT).first { it.entry.id == "n1" }.replace)
        assertTrue(InfoMatch.match(all, "so ", "", null, Field.TEXT).isEmpty()) // after a space: nothing being typed
        assertTrue(InfoMatch.match(all, "", "So", null, Field.TEXT).size <= InfoMatch.MAX_CHIPS)
    }

    @Test fun matchingBanglaAndPhonetic() {
        // Bangla entry from Bangla letters (Probhat / converted phonetic)
        assertTrue("n2" in ids(InfoMatch.match(all, "", "সজ", null, Field.TEXT)))
        // phonetic: the roman letters before conversion match the English entry too
        val hits = ids(InfoMatch.match(all, "", "সজ", "soj", Field.TEXT))
        assertTrue("n1" in hits); assertTrue("n2" in hits)
        assertTrue("e1" in hits) // sojibnothing3a@… starts with "soj"
    }

    @Test fun matchingPhoneDigits() {
        assertTrue("p1" in ids(InfoMatch.match(all, "", "+88", null, Field.TEXT)))
        assertTrue("p1" in ids(InfoMatch.match(all, "call ", "01303", null, Field.TEXT)))      // local form of +880 1303…
        assertTrue("p1" in ids(InfoMatch.match(all, "", "1303", null, Field.TEXT)))           // a group start
        assertTrue("p1" in ids(InfoMatch.match(all, "", "4685", null, Field.TEXT)))           // 4+ digits anywhere
        assertTrue("p1" in ids(InfoMatch.match(all, "", "৮৮০১", null, Field.TEXT)))           // Bangla digits
        assertTrue("p1" in ids(InfoMatch.match(all, "", "+880 13", null, Field.TEXT)))       // spaces ignored
        assertTrue("p1" !in ids(InfoMatch.match(all, "", "99", null, Field.TEXT)))
        val typed = InfoMatch.match(all, "call 0130", "", null, Field.PHONE).first()
        assertEquals("p1", typed.entry.id); assertEquals(4, typed.replace)
        assertEquals("+8801303468501", InfoMatch.insertText(phone, Field.PHONE))
        assertEquals("+880 1303 468501", InfoMatch.insertText(phone, Field.TEXT))
    }

    @Test fun contextRules() {
        // e-mail fields: e-mails only; phone and number fields: numbers only
        val e = InfoMatch.match(all, "", "so", null, Field.EMAIL)
        assertTrue(e.isNotEmpty()); assertTrue(e.all { it.entry.type == InfoType.EMAIL })
        assertTrue(InfoMatch.match(all, "", "01", null, Field.PHONE).all { it.entry.type == InfoType.PHONE })
        assertTrue(InfoMatch.match(all, "", "so", null, Field.PHONE).isEmpty())
        assertTrue(InfoMatch.match(all, "", "88", null, Field.NUMBER).all { it.entry.type == InfoType.PHONE })
        // address / name fields put their own kind first
        val both = listOf(InfoEntry("x", InfoType.NAME, "", "Ezaz Ahmed"), addr)
        assertEquals("a1", InfoMatch.match(both, "", "Ez", null, Field.ADDRESS).first().entry.id)
        assertEquals("x", InfoMatch.match(both, "", "Ez", null, Field.NAME).first().entry.id)
        // empty fields
        assertEquals(listOf("e1", "e2"), InfoMatch.offers(all, Field.EMAIL).map { it.id })
        assertEquals(listOf("p1"), InfoMatch.offers(all, Field.PHONE).map { it.id })
        assertTrue(InfoMatch.offers(all, Field.TEXT).isEmpty()); assertTrue(InfoMatch.offers(all, Field.NUMBER).isEmpty())
        // @alias lists every entry of the type
        assertEquals(listOf(mail.value, work.value), InfoMatch.alias("mail", all))
        assertTrue(InfoMatch.alias("m", all).isEmpty())
    }

    @Test fun codecAndLegacy() {
        val back = InfoCodec.decode(InfoCodec.encode(all))
        assertEquals(all, back)
        assertTrue(InfoCodec.decode("not json").isEmpty()); assertTrue(InfoCodec.decode(null).isEmpty())
        assertTrue(InfoCodec.decode("[{\"t\":\"zzz\",\"v\":\"x\"},{\"t\":\"name\",\"v\":\"  \"}]").isEmpty())
        val legacy = InfoCodec.fromLegacy("সজীব", "", "a@b.co", "")
        assertEquals(listOf(InfoType.NAME, InfoType.EMAIL), legacy.map { it.type })
        assertEquals(mapOf("name" to "Md Sojib Hossain", "phone" to "+880 1303 468501", "email" to mail.value, "addr" to addr.value), InfoCodec.firstOf(all))
        assertEquals("বাড়ি · মোঃ সজীব হোসেন", InfoCodec.chip(bnName))
        assertTrue(InfoCodec.chip(addr).length <= 30)
    }

    @Test fun sealingRoundTrip() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val plain = InfoCodec.encode(all)
        val a = AesGcm.seal(key, plain); val b = AesGcm.seal(key, plain)
        assertTrue(a.startsWith("v1:"))
        assertNotEquals("a fresh IV every time", a, b)
        assertFalse(a.contains("Sojib")); assertFalse(a.contains("gmail")); assertFalse(a.contains("468501"))
        assertEquals(plain, AesGcm.open(key, a))
        assertEquals(all, InfoCodec.decode(AesGcm.open(key, b)))
        // another key, a changed byte, or junk: nothing comes out
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertNull(AesGcm.open(other, a))
        val parts = a.split(':'); val ct = B64.decode(parts[2])!!; ct[0] = (ct[0].toInt() xor 1).toByte()
        assertNull(AesGcm.open(key, parts[0] + ":" + parts[1] + ":" + B64.encode(ct)))
        assertNull(AesGcm.open(key, "v1:xx")); assertNull(AesGcm.open(key, "plain text"))
    }

    @Test fun backupCarriesInfoOnlyWhenAsked() {
        val prefs = mapOf<String, Any?>("theme" to "m4_light")
        val off = Backup.export(prefs, emptyMap(), includeKey = false, appVersion = "4.2", now = 0L)
        assertFalse(off.contains("Sojib")); assertTrue(Backup.parse(off).info.isEmpty())
        val on = Backup.export(prefs, emptyMap(), includeKey = false, appVersion = "4.2", now = 0L, info = all)
        assertEquals(all, Backup.parse(on).info)
        assertTrue(Backup.summary(Backup.parse(on), true).contains("My details"))
        val cur = listOf(name)
        assertEquals(all.size, Backup.mergeInfo(cur, all, replace = false).size)
        assertEquals(listOf(mail), Backup.mergeInfo(cur, listOf(mail), replace = true))
        assertEquals(emptyList<InfoEntry>(), Backup.mergeInfo(cur, emptyList(), replace = true)) // v4.7: replace with no info clears, as promised
    }

    @Test fun smartChips() {
        assertEquals("60", Smart42.trailingCalc("12*5="))
        assertEquals("60", Smart42.trailingCalc("total 12 * 5="))
        assertEquals("20", Smart42.trailingCalc("(2+3)*4="))
        assertEquals("৬০", Smart42.trailingCalc("দাম ১২*৫="))
        assertEquals("25", Smart42.trailingCalc("100/4="))
        assertEquals("2.5", Smart42.trailingCalc("5/2*1="))
        assertNull(Smart42.trailingCalc("12/5=")) // a date
        assertNull(Smart42.trailingCalc("5="))
        assertNull(Smart42.trailingCalc("a=b="))
        assertNull(Smart42.trailingCalc("12*5"))
        assertNull(Smart42.trailingCalc("x = 1/0="))
        // e-mail domains after @
        assertEquals("@gmail.com" to "gmail.com", Smart42.emailDomains("sojib@").first())
        assertEquals(listOf("@outlook.com" to "tlook.com"), Smart42.emailDomains("mail me at sojib@ou"))
        assertEquals("@diplomaticclub.qa", Smart42.emailDomains("me@d", listOf(work.value)).first().first)
        assertTrue(Smart42.emailDomains("sojib@gmail.com").isEmpty())
        assertTrue(Smart42.emailDomains("@").isEmpty()); assertTrue(Smart42.emailDomains("no at sign").isEmpty())
        assertTrue(Smart42.emailDomains("sojib@").size <= 3)
        // copied one-time codes: two minutes
        assertTrue(Smart42.otpFresh(1_000L + 119_000L, 1_000L)); assertFalse(Smart42.otpFresh(1_000L + 121_000L, 1_000L))
        assertFalse(Smart42.otpFresh(0L, 5_000L))
    }

    @Test fun themeCategories() {
        for ((id, p) in Themes.all) assertTrue(id, ThemeCats.of(id, p.second) in ThemeCats.ids)
        assertEquals(ThemeCats.CLASSIC, ThemeCats.of("c_pixel", Themes.all["c_pixel"]!!.second))
        assertEquals(ThemeCats.DARK, ThemeCats.of("m4_dark", Themes.m4Dark))
        assertEquals(ThemeCats.LIGHT, ThemeCats.of("m4_light", Themes.m4Light))
        assertEquals(ThemeCats.LIGHT, ThemeCats.of("auto", Themes.m4Light))
        assertEquals(ThemeCats.COLOR, ThemeCats.of("aurora", Themes.all["aurora"]!!.second))
        // every visible category has themes
        for (c in listOf(ThemeCats.LIGHT, ThemeCats.DARK, ThemeCats.COLOR, ThemeCats.CLASSIC)) assertTrue(c, Themes.all.any { ThemeCats.of(it.key, it.value.second) == c })
        assertTrue("eid_fitr" in ThemeCats.search("eid", Themes.all, Themes.en))
        assertTrue("eid_fitr" in ThemeCats.search("ঈদুল", Themes.all, Themes.en))
        assertTrue("q_doha" in ThemeCats.search("doha night", Themes.all, Themes.en))
        assertTrue(ThemeCats.search("zzzz", Themes.all, Themes.en).isEmpty())
        assertEquals(Themes.all.size, ThemeCats.search("  ", Themes.all, Themes.en).size)
        assertEquals(listOf("b", "a"), ThemeCats.pushRecent(listOf("a", "b"), "b"))
        assertEquals(6, ThemeCats.pushRecent(List(10) { "t$it" }, "x").size)
        assertEquals(listOf("a"), ThemeCats.toggleFav(listOf("a", "b"), "b")); assertEquals(listOf("a", "c"), ThemeCats.toggleFav(listOf("a"), "c"))
        assertEquals(listOf("a", "b"), ThemeCats.parseList(" a, b,,a "))
        for (id in ThemeCats.ids) assertTrue(ThemeCats.labels[id]!!.first.isNotBlank())
    }

    @Test fun keyShapes42() {
        assertEquals(17, KeyShape.ids.size); assertEquals(KeyShape.ids.size, KeyShape.labels.size)
        assertEquals(KeyShape.ids.size, KeyShape.ids.toSet().size)
        assertTrue(KeyShape.ids.count { it >= 8 } >= 6)
        val den = 3f
        for (s in KeyShape.ids) { assertTrue(KeyShape.depthDp(s) in 0f..4f); assertTrue(KeyShape.radius(s, 1000f, 80f, 100f, den) <= 50f) }
        assertTrue(KeyShape.round(KeyShape.BUBBLE, true)); assertFalse(KeyShape.round(KeyShape.BUBBLE, false))
        assertEquals(0, KeyShape.fill(KeyShape.OUTLINE, -1, -1, 0, false))
        for (pts in listOf(KeyShape.hexPoints(90f, 120f), KeyShape.hexPoints(400f, 120f), KeyShape.octPoints(90f, 120f), KeyShape.squirclePoints()))
            for (v in pts) assertTrue(v in -0.001f..1.001f)
        assertEquals(12, KeyShape.hexPoints(90f, 120f).size); assertEquals(16, KeyShape.octPoints(90f, 120f).size)
        assertEquals(PopupShape.PILL, PopupShape.resolve(PopupShape.AUTO, KeyShape.BUBBLE))
        assertEquals(PopupShape.RECT, PopupShape.resolve(PopupShape.AUTO, KeyShape.HEXAGON))
        assertEquals(PopupShape.NORMAL, PopupShape.resolve(PopupShape.AUTO, KeyShape.SQUIRCLE))
        // the theme as a shape draws it
        val t = Themes.m4Light
        assertTrue(ShapeTheme.adapt(t, KeyShape.NORMAL) === t)
        val o = ShapeTheme.adapt(t, KeyShape.OUTLINE); assertEquals(0, o.key); assertEquals(0, o.special); assertEquals(0, o.shadow)
        assertTrue((ShapeTheme.adapt(t, KeyShape.GLASS).key ushr 24) < 0xFF)
        assertEquals(t.bg, ShapeTheme.adapt(t, KeyShape.NEUMORPH).key)
        assertEquals(0, ShapeTheme.adapt(t, KeyShape.FLAT).shadow)
    }

    @Test fun previewCardsAreHighContrast() {
        val p = ShapePreview.palette(KeyShape.NORMAL)
        assertTrue("keys vs page", AppTheme.contrast(p.key, p.page) >= 2.0)
        assertTrue("letters on keys", AppTheme.contrast(p.text, p.key) >= 7.0)
        assertTrue("specials vs keys", AppTheme.contrast(p.special, p.key) >= 3.0)
        // v4.1 drew white keys on the «গোলাপি» theme's pale pink page (about 1.2:1)
        val rose = Themes.all["rose"]!!.second
        assertTrue(AppTheme.contrast(rose.key, rose.bg) < 1.5)
    }

    @Test fun themeSignatureIsByColour() {
        val a = Themes.custom(0xFF101826.toInt(), 0xFF1E2A3D.toInt(), -1, 0xFFC9A961.toInt())
        val b = Themes.custom(0xFF101826.toInt(), 0xFF1E2A3D.toInt(), -1, 0xFFC9A961.toInt())
        assertFalse(a === b)
        assertEquals(ThemeSig.of(a), ThemeSig.of(b))
        assertNotEquals(ThemeSig.of(a), ThemeSig.of(Themes.custom(0xFF101827.toInt(), 0xFF1E2A3D.toInt(), -1, 0xFFC9A961.toInt())))
    }
}
