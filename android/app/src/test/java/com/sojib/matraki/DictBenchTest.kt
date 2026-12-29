package com.sojib.matraki

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v3.11 benchmark: v3.10 WordDict (LegacyWordDict) vs the new compact WordDict on the real assets. */
class DictBenchTest {
    private val assets = File("src/main/assets")
    private val tmp = createTempDirFor()
    private fun createTempDirFor(): File = File(System.getProperty("java.io.tmpdir"), "matraki_bench_" + System.nanoTime()).apply { mkdirs() }
    private val opener: (String) -> java.io.InputStream = TestAssets.open

    private fun ms(block: () -> Unit): Double { val t = System.nanoTime(); block(); return (System.nanoTime() - t) / 1e6 }
    private fun median(xs: List<Double>) = xs.sorted()[xs.size / 2]

    private val enPrefixes = listOf("t", "th", "the", "a", "an", "go", "goo", "hel", "wor", "comp", "inf", "s", "st", "pro", "re", "con", "un", "b", "be", "m",
        "mo", "mor", "ni", "nig", "tod", "tom", "wh", "whe", "abo", "pl", "ple", "tha", "c", "ca", "w", "y", "yo", "you", "k", "kn")
    private val enTypos = listOf("teh", "recieve", "wprld", "helo", "becuase", "thsi", "adress", "definately", "tommorow", "occured",
        "seperate", "untill", "beleive", "wierd", "freind", "goverment", "beutiful", "knowlege", "begining", "realy")
    private val bnRoman = listOf("ami", "tumi", "bhalo", "achi", "kemon", "bangla", "amar", "desh", "kotha", "bolo", "jabo", "khabo", "shob", "manush",
        "ki", "ke", "korchi", "korbo", "valobashi", "dhonnobad", "shuprovat", "bondhu", "kaj", "school", "bari", "aj", "kal", "shomoy", "pani", "bhat")

    private val warmTypos = listOf("acheive", "accomodate", "calender", "concious", "embarass", "existance", "foriegn", "gaurd", "happend", "independant",
        "jist", "libary", "neccessary", "noticable", "persue", "publically", "recomend", "succesful", "truely", "wich")
    private val warmRoman = listOf("tomar", "apni", "jokhon", "kothay", "boi", "pora", "lekha", "dekha", "shona", "gaan", "chobi", "ghor", "rasta", "gari", "taka")

    @Test fun benchmark() {
        val sb = StringBuilder()
        fun line(s: String) { println(s); sb.append(s).append('\n') }
        // ---- load
        val lBn = ArrayList<Double>(); val nBn = ArrayList<Double>(); val lEn = ArrayList<Double>(); val nEn = ArrayList<Double>()
        val nBnReady = ArrayList<Double>(); val nEnReady = ArrayList<Double>()
        var oldBn: LegacyWordDict? = null; var oldEn: LegacyWordDict? = null; var newBn: WordDict? = null; var newEn: WordDict? = null
        repeat(4) { r ->
            val a = LegacyWordDict(opener, tmp, "bn_index.txt", "bn_bigrams.txt", false, true, "u_bn.txt"); val ta = ms { a.load() }
            val b = WordDict(opener, tmp, "bn_index.txt", "bn_bigrams.txt", false, true, "u_bn.txt"); val tb = ms { b.load() }
            val c = LegacyWordDict(opener, tmp, "en_words.txt", "en_bigrams.txt", true, false, "u_en.txt"); val tc = ms { c.load() }
            val d = WordDict(opener, tmp, "en_words.txt", "en_bigrams.txt", true, false, "u_en.txt"); val td = ms { d.load() }
            if (r > 0) { lBn += ta; nBn += tb; lEn += tc; nEn += td; nBnReady += b.loadMs.toDouble(); nEnReady += d.loadMs.toDouble() }
            oldBn = a; newBn = b; oldEn = c; newEn = d
        }
        line("LOAD (median of 3 after 1 warm-up, JVM 17, words+bigrams)")
        line("  bn_index+bigrams  v3.10 %.0f ms  ->  v3.11 %.0f ms (words ready after %.0f ms)".format(median(lBn), median(nBn), median(nBnReady)))
        line("  en_words+bigrams  v3.10 %.0f ms  ->  v3.11 %.0f ms (words ready after %.0f ms)".format(median(lEn), median(nEn), median(nEnReady)))
        // ---- lookups
        val oe = oldEn!!; val ne = newEn!!; val ob = oldBn!!; val nb = newBn!!
        fun per(n: Int, t: Double) = t * 1000.0 / n
        repeat(2) { enPrefixes.forEach { oe.complete(it, 8); ne.complete(it, 8) } }
        val tOc = ms { repeat(5) { enPrefixes.forEach { oe.complete(it, 8) } } }
        val tNcCold = ms { enPrefixes.forEach { ne.complete(it + "", 8) } }
        val tNc = ms { repeat(5) { enPrefixes.forEach { ne.complete(it, 8) } } }
        line("EN prefix completion (per call)   v3.10 %.0f µs  ->  v3.11 %.0f µs cached".format(per(5 * enPrefixes.size, tOc), per(5 * enPrefixes.size, tNc)))
        val tOx = ms { enTypos.forEach { oe.corrections(it, 4) } }
        val ne2 = WordDict(opener, tmp, "en_words.txt", "en_bigrams.txt", true, false, "u_en.txt").also { it.load() } // empty cache
        warmTypos.forEach { ne2.corrections(it, 4); oe.corrections(it, 4) }
        val tNx = ms { enTypos.forEach { ne2.corrections(it, 4) } }
        line("EN typo corrections (per call, uncached)  v3.10 %.2f ms  ->  v3.11 %.2f ms".format(tOx / enTypos.size, tNx / enTypos.size))
        val tr = bnRoman.map { Phonetic.convert(it, true) }
        val wr = warmRoman.map { Phonetic.convert(it, true) }
        val nb2 = WordDict(opener, tmp, "bn_index.txt", "bn_bigrams.txt", false, true, "u_bn.txt").also { it.load() }
        repeat(3) { wr.forEach { ob.phonetic(it, 9); nb2.phonetic(it + "", 9) } }
        val tOp = ms { tr.forEach { ob.phonetic(it, 9) } }
        val tNpCold = ms { tr.forEach { nb2.phonetic(it, 9) } }
        val tNp = ms { repeat(3) { tr.forEach { nb2.phonetic(it, 9) } } }
        line("BN phonetic lookup (per call, same warm-up)   v3.10 %.2f ms  ->  v3.11 %.2f ms uncached, %.3f ms cached".format(tOp / tr.size, tNpCold / tr.size, tNp / (3 * tr.size)))
        // ---- v3.13 memory-mapped binary dictionaries vs the v3.12 text parse
        val tBn = ArrayList<Double>(); val tEn = ArrayList<Double>(); val bBn = ArrayList<Double>(); val bEn = ArrayList<Double>()
        repeat(4) { r ->
            val a = ms { WordDict(opener, tmp, "bn_index.txt", "bn_bigrams.txt", false, true, "u_bn.txt").load() }
            val b = ms { WordDict(opener, tmp, "bn_index.bin", "bn_bigrams.bin", false, true, "u_bn.txt", TestAssets.map).load() }
            val c = ms { WordDict(opener, tmp, "en_words.txt", "en_bigrams.txt", true, false, "u_en.txt").load() }
            val d = ms { WordDict(opener, tmp, "en_words.bin", "en_bigrams.bin", true, false, "u_en.txt", TestAssets.map).load() }
            if (r > 0) { tBn += a; bBn += b; tEn += c; bEn += d }
        }
        line("v3.13 LOAD words+bigrams (median of 3)  bn text %.0f ms -> mapped bin %.1f ms;  en text %.0f ms -> mapped bin %.1f ms".format(median(tBn), median(bBn), median(tEn), median(bEn)))
        fun heapAfter(make: () -> Any): Long {
            val rt = Runtime.getRuntime(); repeat(3) { System.gc(); Thread.sleep(80) }
            val before = rt.totalMemory() - rt.freeMemory(); val keep = make()
            repeat(3) { System.gc(); Thread.sleep(80) }
            val after = rt.totalMemory() - rt.freeMemory(); if (keep.hashCode() == 42) println()
            return (after - before) / 1024 / 1024
        }
        val hT = heapAfter { listOf(WordDict(opener, tmp, "bn_index.txt", "bn_bigrams.txt", false, true, "u_bn.txt").also { it.load() }, WordDict(opener, tmp, "en_words.txt", "en_bigrams.txt", true, false, "u_en.txt").also { it.load() }) }
        val hB = heapAfter { listOf(WordDict(opener, tmp, "bn_index.bin", "bn_bigrams.bin", false, true, "u_bn.txt", TestAssets.map).also { it.load() }, WordDict(opener, tmp, "en_words.bin", "en_bigrams.bin", true, false, "u_en.txt", TestAssets.map).also { it.load() }) }
        line("v3.13 Java heap for bn+en dictionaries: text %d MB -> mapped bin %d MB (bin data stays in the mapped file)".format(hT, hB))
        val bnBin = WordDict(opener, tmp, "bn_index.bin", "bn_bigrams.bin", false, true, "u_bn.txt", TestAssets.map).also { it.load() }
        repeat(3) { wr.forEach { bnBin.phonetic(it + "", 9) } }
        val tBp = ms { tr.forEach { bnBin.phonetic(it, 9) } }
        line("v3.13 BN phonetic lookup on mapped bin (per call, uncached) %.2f ms".format(tBp / tr.size))
        val enBin = WordDict(opener, tmp, "en_words.bin", "en_bigrams.bin", true, false, "u_en.txt", TestAssets.map).also { it.load() }
        warmTypos.forEach { enBin.corrections(it, 4) }
        val tBx = ms { enTypos.forEach { enBin.corrections(it, 4) } }
        line("v3.13 EN typo corrections on mapped bin (per call, uncached) %.2f ms".format(tBx / enTypos.size))
        line("words: bn ${nb.freqOf("আমি") > 0}, en ${ne.contains("hello")}")
        File("build").mkdirs(); File("build/matraki_bench.txt").writeText(sb.toString())
        assertTrue(nb.ready && ne.ready && nb.bigramsReady)
        if (System.getenv("MATRAKI_PERF") == "1") assertTrue(median(nBn) < median(lBn))  // timing only on a dedicated perf run (shared CI runners are noisy)
    }
}
