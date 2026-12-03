package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/** v3.11: autocorrect, contractions, the suggestion ranker and the voice N-best rescoring. */
class TypingEngineTest {
    companion object {
        lateinit var en: WordDict
        lateinit var bn: WordDict
        private val dir = File(System.getProperty("java.io.tmpdir"), "matraki_te_" + System.nanoTime()).apply { mkdirs() }
        @BeforeClass @JvmStatic fun load() {
            val open: (String) -> java.io.InputStream = { File("src/main/assets", it).inputStream() }
            en = WordDict(open, dir, "en_words.txt", "en_bigrams.txt", true, false, "user_en.txt").also { it.load() }
            bn = WordDict(open, dir, "bn_index.txt", "bn_bigrams.txt", false, true, "user_bn.txt").also { it.load() }
        }
    }

    private fun auto(t: String): String {
        EnAuto.fix(t)?.let { if (it.second) return it.first }
        val lower = t.lowercase()
        val known = en.contains(lower)
        val fix = EnAuto.decide(t, known, en.corrections(lower, 4)) ?: return t
        return EnAuto.applyCase(t, fix)
    }

    @Test fun proximity() {
        assertTrue(Qwerty.neighbours('q', 'w')); assertTrue(Qwerty.neighbours('g', 'h')); assertTrue(Qwerty.neighbours('o', 'p'))
        assertTrue(Qwerty.neighbours('s', 'z')); assertFalse(Qwerty.neighbours('q', 'p')); assertFalse(Qwerty.neighbours('a', 'l'))
        // a neighbouring-key slip costs less than a far one
        assertTrue(Qwerty.distance("wprld", "world", 3f) < Qwerty.distance("wzrld", "world", 3f))
        assertEquals(0.6f, Qwerty.distance("teh", "the", 3f), 0.001f)
        assertEquals(0.45f, Qwerty.distance("helllo", "hello", 3f), 0.001f)
        assertEquals(0.45f, Qwerty.distance("leter", "letter", 3f), 0.001f)
        assertEquals(0.3f, Qwerty.distance("dont", "don't", 3f), 0.001f)
        assertTrue(Qwerty.distance("abcdefgh", "zzzzzzzz", 1f) > 1f)
        assertTrue(Qwerty.bnSimilar('ি', 'ী')); assertTrue(Qwerty.bnSimilar('শ', 'ষ'))
    }

    @Test fun autocorrect() {
        val cases = mapOf("teh" to "the", "recieve" to "receive", "wprld" to "world", "becuase" to "because", "thsi" to "this",
            "definately" to "definitely", "beleive" to "believe", "freind" to "friend", "goverment" to "government",
            "Teh" to "The", "TEH" to "THE", "wrold" to "world", "tommorow" to "tomorrow", "seperate" to "separate")
        val miss = cases.filter { (t, w) -> auto(t) != w }.map { (t, w) -> "$t→${auto(t)} (want $w)" }
        assertTrue("misses: $miss", miss.isEmpty())
        // real words, names in caps, short words stay as typed
        for (w in listOf("hello", "world", "the", "iPhone", "ok", "Sojib", "abc123")) assertEquals(w, auto(w))
    }

    @Test fun contractions() {
        assertEquals("don't", auto("dont")); assertEquals("I'm", auto("im")); assertEquals("I", auto("i"))
        assertEquals("Doesn't", auto("Doesnt")); assertEquals("I've", auto("ive")); assertEquals("you're", auto("youre"))
        assertEquals("CAN'T" to false, EnAuto.fix("CANT"))           // a word too: offered, not forced
        assertEquals("can't" to false, EnAuto.fix("cant"))
        assertEquals("I'll" to true, EnAuto.fix("i'll"))
        assertNull(EnAuto.fix("hello"))
    }

    @Test fun ranker() {
        val comps = listOf(Candidate("morning", 8f), Candidate("more", 10f), Candidate("most", 9.5f))
        val typos = listOf(Candidate("mire", 4f, 0.45f))
        // after "good", the bigram context lifts "morning" above more frequent words
        val ctx = { w: String -> if (w == "morning") Suggest.contextBonus(5000, 0) else 0f }
        val r = Suggest.rank("mo", comps, typos, listOf("night", "morning"), ctx)
        assertEquals("morning", r[0])
        assertTrue(r.size <= Suggest.MAX && r.toSet().size == r.size)
        // learned pairs weigh more than corpus pairs
        assertTrue(Suggest.contextBonus(0, 3) > Suggest.contextBonus(50, 0))
        // a real dictionary: "good mo" → morning first
        val c2 = Suggest.rank("mo", en.complete("mo", 16), emptyList(), en.next("good", 24), { en.context("good", it) }, Suggest.MAX, { en.freqOf(it) })
        assertEquals("morning", c2[0])
        assertTrue(c2.size >= 6)
    }

    @Test fun learning() {
        val d = WordDict({ File("src/main/assets", it).inputStream() }, dir, "en_words.txt", "en_bigrams.txt", true, false, "user_learn.txt").also { it.load() }
        assertFalse(d.contains("matraki"))
        d.learn("matraki"); d.learn("matraki", "love"); d.learn("matraki", "love")
        assertTrue(d.contains("matraki") && d.isLearned("matraki"))
        assertEquals("matraki", d.next("love", 5)[0])
        assertEquals("matraki", d.complete("matr", 3)[0].word)
        d.saveUser()
        val d2 = WordDict({ File("src/main/assets", it).inputStream() }, dir, "en_words.txt", "en_bigrams.txt", true, false, "user_learn.txt").also { it.load() }
        assertTrue(d2.contains("matraki")); assertEquals("matraki", d2.next("love", 5)[0])
        d2.forget("matraki"); assertFalse(d2.isLearned("matraki")); assertTrue(d2.next("love", 5).none { it == "matraki" })
    }

    @Test fun phoneticAndNext() {
        assertTrue(bn.phonetic(Phonetic.convert("ami", true), 9).any { it.word == "আমি" })
        assertTrue(bn.phonetic(Phonetic.convert("bhalo", true), 9).any { it.word == "ভালো" })
        assertTrue(bn.next("করা", 9).isNotEmpty())
        assertTrue(bn.bigramCount("করা", "হয়") > 0)
        assertTrue(en.next("thank", 5).contains("you"))
    }

    @Test fun nBestRescoring() {
        val known = { w: String -> bn.contains(w) }
        val fr = { w: String -> bn.freqOf(w) }
        val bg = { a: String, b: String -> bn.bigramCount(a, b) }
        // the recognizer's first guess has non-words; the second is real Bangla → second wins
        val alts = listOf("আমি কাল বাজারে জাবো না", "আমি কাল বাজারে যাবো না")
        assertTrue(VoiceRank.score(alts[1], -1f, known, fr, bg) > VoiceRank.score(alts[0], -1f, known, fr, bg))
        val alts2 = listOf("আমার নাম সজিব খতম গেছে কাজ", "আমার কাজ শেষ হয়ে গেছে")
        assertEquals(1, VoiceRank.pick(alts2, floatArrayOf(0.55f, 0.5f), known, fr, bg))
        // a clearly more confident first result is kept
        assertEquals(0, VoiceRank.pick(listOf("আমি ভালো আছি", "আমি ভালো আসি"), floatArrayOf(0.92f, 0.3f), known, fr, bg))
        assertEquals(0, VoiceRank.pick(listOf("একটাই"), null, known, fr, bg))
        assertEquals(listOf("আমি", "ভালো", "আছি"), VoiceRank.tokens("আমি, ভালো আছি।"))
    }

    @Test fun parseAndSort() {
        assertEquals(7.299f, WordDict.parseNum("x7.299y", 1, 6), 1e-4f)
        assertEquals(222f, WordDict.parseNum("222", 0, 3), 0f)
        assertTrue(WordDict.parseNum("N0", 0, 2).isNaN())
        val vals = IntArray(1000) { (it * 7919) % 1000 }
        val idx = IntArray(1000) { it }
        WordDict.sortIdx(idx) { a, b -> vals[a].compareTo(vals[b]) }
        for (i in 1 until 1000) assertTrue(vals[idx[i - 1]] <= vals[idx[i]])
    }

    @Test fun probhatSequences() {
        // juktakkhor via হসন্ত and plain words
        assertEquals("ক্ষ", ProbhatCompose.type(listOf("ক", "্", "ষ")))
        assertEquals("বাংলা", ProbhatCompose.type(listOf("ব", "া", "ং", "ল", "া")))
        assertEquals("স্কুল", ProbhatCompose.type(listOf("স", "্", "ক", "ু", "ল")))
        assertEquals("কৎ", ProbhatCompose.type(listOf("ক", "ৎ")))
        assertEquals("চাঁদ", ProbhatCompose.type(listOf("চ", "া", "ঁ", "দ")))
        assertEquals("দুঃখ", ProbhatCompose.type(listOf("দ", "ু", "ঃ", "খ")))
        // a kar at the start of a word becomes its vowel; after হসন্ত too; after a vowel/kar too
        assertEquals("আম", ProbhatCompose.type(listOf("া", "ম")))
        assertEquals("ইলিশ", ProbhatCompose.type(listOf("ি", "ল", "ি", "শ")))
        assertEquals("কই", ProbhatCompose.type(listOf("ক", "্", "ি")))
        assertEquals("যাও", ProbhatCompose.type(listOf("য", "া", "ো")))
        assertEquals("খাই", ProbhatCompose.type(listOf("খ", "া", "ি")))
        // visual order ে + া → ো, ে + ৗ → ৌ; double হসন্ত ignored
        assertEquals("কো", ProbhatCompose.type(listOf("ক", "ে", "া")))
        assertEquals("বৌ", ProbhatCompose.type(listOf("ব", "ে", "ৗ")))
        assertEquals("ক্ত", ProbhatCompose.type(listOf("ক", "্", "্", "ত")))
        // after a Bangla letter already in the field, a kar stays a kar
        assertEquals("া", ProbhatCompose.append("", "া", afterLetter = true))
        // long-press conjunct strings pass through
        assertEquals("ক্ষে", ProbhatCompose.type(listOf("ক্ষ", "ে")))
    }

    @Test fun probhatSuggestions() {
        val c = Suggest.rank("বাং", bn.complete("বাং", 16), emptyList(), emptyList(), { 0f }, Suggest.MAX, { bn.freqOf(it) })
        assertTrue(c.contains("বাংলা") || c.contains("বাংলাদেশ"))
        val typo = bn.corrections("বাংলাদেস", 3, Int.MAX_VALUE)
        assertTrue("typos: ${typo.map { it.word }}", typo.any { it.word == "বাংলাদেশ" })
    }

    @Test fun voiceText() {
        val m = VoiceText.userMessage("ami bhalo", VoiceText.Ctx("আগের লেখা এখানে", listOf("মাত্রাকি", "সজীব"), listOf("ami bhalo", "আমি ভালো")))
        assertTrue(m.startsWith("CONTEXT") && m.contains("USER WORDS: মাত্রাকি, সজীব") && m.contains("1) আমি ভালো") && m.endsWith("TRANSCRIPT: ami bhalo"))
        assertEquals("plain", VoiceText.userMessage("plain", VoiceText.Ctx()))
        assertEquals("আমি ৫টায় আসব, MP3 ফাইল", VoiceText.bnDigits("আমি 5টায় আসব, MP3 ফাইল"))
        assertEquals("meet at 5", VoiceText.bnDigits("meet at 5"))
        assertEquals("আমি ভালো আছি।", VoiceText.acceptCleanup("আমি ভালো আছি", "TRANSCRIPT: আমি ভালো আছি।"))
        // the model echoed the context → rejected
        val ctx = VoiceText.Ctx("গতকাল আমরা বাজারে গিয়েছিলাম এবং অনেক কিছু কিনেছিলাম")
        assertNull(VoiceText.acceptCleanup("আজ বৃষ্টি", "গতকাল আমরা বাজারে গিয়েছিলাম এবং অনেক কিছু কিনেছিলাম। আজ বৃষ্টি।", ctx))
        assertTrue(VoiceText.whisperPrompt("Hello there friend", listOf("MatraKi", "Sojib")).startsWith("MatraKi, Sojib. Hello there friend"))
    }
}
