package com.sojib.matraki

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.13 generator + consistency check of the binary dictionaries.
 *  - `MATRAKI_GEN_DICT=1 gradle :app:testReleaseUnitTest --tests com.sojib.matraki.DictBinGen` rewrites
 *    src/main/assets/{bn_index,bn_bigrams,en_words,en_bigrams}.bin from the text sources in src/dictsrc.
 *  - Without it the test regenerates into a temp dir and checks the committed files are byte-identical, then
 *    checks the mapped binary dictionaries answer exactly like the text ones (words, prefixes, typos, phonetic,
 *    learned words).
 */
class DictBinGen {
    private val tmp = File(System.getProperty("java.io.tmpdir"), "matraki_gen_" + System.nanoTime()).apply { mkdirs() }
    private val gen = System.getenv("MATRAKI_GEN_DICT") == "1"
    private val outDir = if (gen) File("src/main/assets") else tmp

    private fun text(a: String, b: String, log: Boolean, ph: Boolean, dir: File = File(tmp, "empty").apply { mkdirs() }, u: String = "u.txt") =
        WordDict(TestAssets.open, dir, a, b, log, ph, u).also { it.load() }
    private fun bin(a: String, b: String, log: Boolean, ph: Boolean, dir: File = File(tmp, "empty").apply { mkdirs() }, u: String = "u.txt") =
        WordDict(TestAssets.open, dir, a, b, log, ph, u, TestAssets.map).also { it.load() }

    @Test fun generateAndCompare() {
        val bnT = text("bn_index.txt", "bn_bigrams.txt", false, true)
        bnT.exportBin(File(outDir, "bn_index.bin"), File(outDir, "bn_bigrams.bin"), BIGRAM_FLOOR)
        val enT = text("en_words.txt", "en_bigrams.txt", true, false)
        enT.exportBin(File(outDir, "en_words.bin"), File(outDir, "en_bigrams.bin"), BIGRAM_FLOOR)
        if (!gen) for (n in listOf("bn_index.bin", "bn_bigrams.bin", "en_words.bin", "en_bigrams.bin"))
            assertArrayEquals("$n is stale: regenerate with MATRAKI_GEN_DICT=1", File(outDir, n).readBytes(), File("src/main/assets", n).readBytes())
        val bnB = bin("bn_index.bin", "bn_bigrams.bin", false, true)
        val enB = bin("en_words.bin", "en_bigrams.bin", true, false)
        same(bnT, bnB, enT, enB)
        // learned words appended to a mapped dictionary sort exactly like a text load with the same user file
        val ud = File(tmp, "user").apply { mkdirs() }
        File(ud, "ub.txt").writeText("আমিত\t3\nকখগঘ\t2\nআমি\t5\nzzzz\t1")
        File(ud, "ue.txt").writeText("matraki\t4\nhello\t2\nqwertyx\t1")
        same(text("bn_index.txt", "bn_bigrams.txt", false, true, ud, "ub.txt"), bin("bn_index.bin", "bn_bigrams.bin", false, true, ud, "ub.txt"),
             text("en_words.txt", "en_bigrams.txt", true, false, ud, "ue.txt"), bin("en_words.bin", "en_bigrams.bin", true, false, ud, "ue.txt"))
    }

    private fun key(l: List<Candidate>) = l.map { "${it.word}:${it.score}:${it.dist}" }

    private fun same(bnT: WordDict, bnB: WordDict, enT: WordDict, enB: WordDict) {
        assertTrue(bnB.ready && bnB.bigramsReady && enB.ready && enB.bigramsReady)
        assertEquals(bnT.size, bnB.size); assertEquals(enT.size, enB.size)
        val roman = listOf("ami", "tumi", "bhalo", "achi", "kemon", "bangla", "amar", "desh", "kotha", "valobashi", "dhonnobad", "shuprovat", "k", "kh", "matraki", "amit")
        for (r in roman) { val t = Phonetic.convert(r, true); assertEquals(r, key(bnT.phonetic(t, 12)), key(bnB.phonetic(t, 12))) }
        for (p in listOf("আ", "আম", "বাং", "কর", "ক", "মা", "আমিত", "কখ")) assertEquals(p, key(bnT.complete(p, 16)), key(bnB.complete(p, 16)))
        for (p in listOf("t", "th", "the", "hel", "wor", "comp", "matr", "qwe", "z", "you")) assertEquals(p, key(enT.complete(p, 16)), key(enB.complete(p, 16)))
        for (t in listOf("teh", "recieve", "wprld", "helo", "becuase", "adress", "matraky")) assertEquals(t, key(enT.corrections(t, 4)), key(enB.corrections(t, 4)))
        for (t in listOf("আমর", "বাংলাদেস", "করছী")) assertEquals(t, key(bnT.corrections(t, 3, Int.MAX_VALUE)), key(bnB.corrections(t, 3, Int.MAX_VALUE)))
        for (w in listOf("আমি", "বাংলা", "নেই", "আমিত", "কখগঘ")) { assertEquals(bnT.freqOf(w), bnB.freqOf(w), 0f); assertEquals(bnT.contains(w), bnB.contains(w)) }
        for (w in listOf("the", "hello", "matraki", "xyzzyq")) { assertEquals(enT.freqOf(w), enB.freqOf(w), 0f); assertEquals(enT.contains(w), enB.contains(w)) }
        // next-word lists: identical first predictions (the binary file drops only rare pairs below the floor)
        for (w in listOf("করা", "আমি", "তিনি", "আমার")) assertEquals(w, bnT.next(w, 3), bnB.next(w, 3))
        for (w in listOf("of", "in", "i", "thank")) assertEquals(w, enT.next(w, 3), enB.next(w, 3))
        assertEquals(bnT.topWords(50), bnB.topWords(50))
    }

    companion object { const val BIGRAM_FLOOR = 80 }
}
