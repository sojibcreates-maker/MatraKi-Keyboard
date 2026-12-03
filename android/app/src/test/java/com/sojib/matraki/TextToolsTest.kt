package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.util.Calendar

/** v3.12: Bijoy ⇄ Unicode, সাধু ⇄ চলিত, Bangla spell check, voice commands / auto end marks, Bangla calendar. */
class TextToolsTest {
    companion object {
        lateinit var bn: WordDict
        private val dir = File(System.getProperty("java.io.tmpdir"), "matraki_tt_" + System.nanoTime()).apply { mkdirs() }
        @BeforeClass @JvmStatic fun load() {
            val open: (String) -> java.io.InputStream = { File("src/main/assets", it).inputStream() }
            bn = WordDict(open, dir, "bn_index.txt", "bn_bigrams.txt", false, true, "user_bn.txt").also { it.load(false) }
        }
        private fun n(s: String) = BnNorm.nukta(s)
    }

    @Test fun bijoyToUnicode() {
        val pairs = listOf(
            "Avgvi †mvbvi evsjv" to "আমার সোনার বাংলা",
            "ag©" to "ধর্ম",
            "Kg©x" to "কর্মী",
            "‡cÖg" to "প্রেম",
            "wkÿv" to "শিক্ষা",
            "evsjv‡`k" to "বাংলাদেশ",
            "†KŠkj" to "কৌশল",
            "c‡e©" to "পর্বে",
            "Kw¤úDUvi" to "কম্পিউটার",
            "Pvu`" to "চাঁদ",
            "`yt‡L" to "দুঃখে",
            "gvbyl" to "মানুষ",
            "Dfq cv‡k av‡bi kx‡l †ewóZ cvwb‡Z fvmgvb RvZxq dzj kvcjv|" to "উভয় পাশে ধানের শীষে বেষ্টিত পানিতে ভাসমান জাতীয় ফুল শাপলা।",
            "Zvi gv_vq cvUMv‡Qi ci¯úi mshy³ wZbwU cvZv" to "তার মাথায় পাটগাছের পরস্পর সংযুক্ত তিনটি পাতা",
            "Avgiv ¯^vaxb" to "আমরা স্বাধীন",
            "e¨vsK" to "ব্যাংক",
            "Kvh©vjq" to "কার্যালয়",
            "mgm¨v" to "সমস্যা")
        for ((b, u) in pairs) assertEquals(b, n(u), Bijoy.toUnicode(b))
    }

    @Test fun unicodeToBijoyRoundTrip() {
        val words = listOf("আমার সোনার বাংলা", "ধর্ম", "কর্মী", "প্রেম", "শিক্ষা", "বাংলাদেশ", "কৌশল", "পর্বে", "কম্পিউটার", "চাঁদ", "দুঃখে",
            "উভয় পাশে ধানের শীষে বেষ্টিত পানিতে ভাসমান জাতীয় ফুল শাপলা।", "পরস্পর সংযুক্ত", "ব্যাংক", "কার্যালয়", "স্বাধীনতা", "রুটি", "গুরু", "ক্ষমা", "বিজ্ঞান", "রাষ্ট্র", "মুক্তিযুদ্ধ")
        for (u in words) {
            val b = Bijoy.toBijoy(u)
            assertFalse("$u → $b has Bangla", b.any { it in '\u0980'..'\u09FF' })
            assertEquals("$u → $b", n(u), Bijoy.toUnicode(b))
        }
        assertEquals("ag©", Bijoy.toBijoy("ধর্ম"))
        assertEquals("Avgvi \u2021mvbvi evsjv", Bijoy.toBijoy("আমার সোনার বাংলা"))
        assertTrue(Bijoy.looksBijoy("Avgvi †mvbvi evsjv"))
        assertFalse(Bijoy.looksBijoy("hello world"))
        assertFalse(Bijoy.looksBijoy("আমার"))
    }

    @Test fun sadhuCholit() {
        assertTrue("map size ${SadhuCholit.size}", SadhuCholit.size >= 300)
        assertEquals(n("তারা যাচ্ছে।"), SadhuCholit.toCholit("তাহারা যাইতেছে।"))
        assertEquals(n("আমি কাজটি করেছি"), SadhuCholit.toCholit("আমি কাজটি করিয়াছি"))
        assertEquals(n("সে বই রেখে বাড়ি এল"), SadhuCholit.toCholit("সে বই রাখিয়া বাড়ি আসিল"))
        assertEquals(n("তার কথা শুনে আমরা হেসে উঠলাম"), SadhuCholit.toCholit("তাহার কথা শুনিয়া আমরা হাসিয়া উঠিলাম"))
        assertEquals(n("এটা হয়ে গেছে"), SadhuCholit.toCholit("ইহা হইয়া গেছে"))
        assertEquals(n("আমি যাব, তুমি করবে"), SadhuCholit.toCholit("আমি যাইব, তুমি করিবে"))
        assertEquals(n("আমি করি"), SadhuCholit.toCholit("আমি করি"))
        // চলিত → সাধু
        assertEquals(n("আমি করিয়াছি"), SadhuCholit.toSadhu("আমি করেছি"))
        assertEquals(n("তাহারা যাইতেছে"), SadhuCholit.toSadhu("তারা যাচ্ছে"))
        assertEquals(n("সে দেখিতেছে"), SadhuCholit.toSadhu("সে দেখছে"))
        assertEquals(n("আমি করি, সে করে"), SadhuCholit.toSadhu("আমি করি, সে করে"))
        assertTrue(SadhuCholit.looksSadhu("তাহারা বলিল"))
        assertFalse(SadhuCholit.looksSadhu("তারা বলল"))
    }

    @Test fun bnSpell() {
        fun sug(w: String) = BnSpell.suggest(w, { bn.contains(it) }, { bn.freqOf(it) }, { t -> bn.corrections(t, 3, 60000).map { it.word } })
        assertTrue(sug("আমি").isEmpty())
        assertTrue(sug("বাংলাদেশ").isEmpty())
        assertEquals(n("মুহূর্ত"), sug("মুহুর্ত").first())
        assertEquals(n("দুর্বল"), sug("দূর্বল").first())
        assertEquals(n("শারীরিক"), sug("শারিরীক").first())
        assertTrue(sug("পরিক্ষা").contains(n("পরীক্ষা")))
        assertTrue(sug("সরকারি").isEmpty() || bn.contains("সরকারি"))
        assertTrue(BnSpell.variants("বানি").contains("বাণি"))
        assertEquals("কী", BnSpell.kiKi("কি", "নাম"))
        assertNull(BnSpell.kiKi("কি", "যাবে"))
        assertTrue(sug("hello").isEmpty())
    }

    @Test fun voiceCommands() {
        assertEquals("আমি ভালো আছি, তুমি কেমন আছো?", VoiceCmd.apply("", "আমি ভালো আছি কমা তুমি কেমন আছো", true).text)
        assertEquals("তুমি কোথায় যাচ্ছ?", VoiceCmd.apply("", "তুমি কোথায় যাচ্ছ", true).text)
        assertEquals("আমি বাড়ি যাব।", VoiceCmd.apply("", "আমি বাড়ি যাব", true).text)
        assertEquals("আমি বাড়ি যাব।\nকাল দেখা হবে।", VoiceCmd.apply("", "আমি বাড়ি যাব দাঁড়ি নতুন লাইন কাল দেখা হবে", true).text)
        assertEquals("সত্যি!", VoiceCmd.apply("", "সত্যি বিস্ময়সূচক", true).text)
        assertEquals("কেন?", VoiceCmd.apply("", "কেন প্রশ্নবোধক চিহ্ন", true).text)
        // a second utterance joins the first
        val a = VoiceCmd.apply("", "আজ বৃষ্টি হচ্ছে", true).text
        assertEquals("আজ বৃষ্টি হচ্ছে। তুমি কি আসবে?", VoiceCmd.apply(a, "তুমি কি আসবে", true).text)
        // delete the last word
        assertEquals("আমি ভাত।", VoiceCmd.apply("আমি ভাত খাই।", "মুছে ফেলো", true).text)
        val d = VoiceCmd.apply("", "মুছে ফেলো", true)
        assertEquals("", d.text); assertEquals(1, d.deleteBefore)
        // English
        assertEquals("how are you?", VoiceCmd.apply("", "how are you", false).text)
        assertEquals("hello, world.", VoiceCmd.apply("", "hello comma world full stop", false).text)
        assertEquals("ok.\nnext.", VoiceCmd.apply("", "ok new line next", false).text)
        // commands off, auto punctuation off
        assertEquals("আমি কমা দিলাম", VoiceCmd.apply("", "আমি কমা দিলাম", true, commands = false, autoPunct = false).text)
        assertEquals("?", VoiceCmd.endMark("তুমি কী খাবে", true))
        assertEquals("।", VoiceCmd.endMark("আমি খাব", true))
        // precomposed য় from the recognizer still matches «দাঁড়ি»
        assertEquals(n("আমি যাই।"), VoiceCmd.apply("", "আমি যাই দাঁড়ি", true).text)
    }

    @Test fun banglaCalendar() {
        val c = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 3) }
        assertEquals(n("১৮ অগ্রহায়ণ ১৪৩৩ বঙ্গাব্দ"), n(SmartTools.bongabdo(c)))
        val d = Calendar.getInstance().apply { clear(); set(2026, Calendar.APRIL, 14) }
        assertTrue(SmartTools.bongabdo(d).startsWith("১ বৈশাখ ১৪৩৩"))
        val e = Calendar.getInstance().apply { clear(); set(2024, Calendar.DECEMBER, 16) }
        assertTrue(SmartTools.bongabdo(e), SmartTools.bongabdo(e).startsWith("১ পৌষ ১৪৩১"))
        assertTrue(SmartTools.banglaDate(c).startsWith("৩ ডিসেম্বর ২০২৬"))
        assertEquals("১২৩", SmartTools.bnDigits("123")); assertEquals("123", SmartTools.asciiDigits("১২৩"))
    }
}
