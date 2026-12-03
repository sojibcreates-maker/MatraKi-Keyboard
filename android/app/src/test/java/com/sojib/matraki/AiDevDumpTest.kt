package com.sojib.matraki

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Tuning helper (skipped unless MATRAKI_DEV_DUMP names a sentence file): dumps, for every word position, the
 * dictionary's bigram list, the model's next-word candidates and the completion candidates with their model
 * scores, so the blend weights in AiBlend can be fitted offline on a development set (never the test sets).
 */
class AiDevDumpTest {
    private val strip = Regex("^[\\p{Punct}«»“”‘’।]+|[\\p{Punct}«»“”‘’।]+$")
    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    @Test fun dump() {
        val src = System.getenv("MATRAKI_DEV_DUMP")
        assumeTrue(!src.isNullOrBlank())
        val tmp = File(System.getProperty("java.io.tmpdir"), "matraki_dev_" + System.nanoTime()).apply { mkdirs() }
        val bn = WordDict(TestAssets.open, tmp, "bn_index.bin", "bn_bigrams.bin", false, true, "u_bn.txt", TestAssets.map).also { it.load() }
        val en = WordDict(TestAssets.open, tmp, "en_words.bin", "en_bigrams.bin", true, false, "u_en.txt", TestAssets.map).also { it.load() }
        val modelFile = System.getenv("MATRAKI_EVAL_MODEL")?.takeIf { it.isNotBlank() }?.let { File(it) } ?: File("src/main/assets", MatraAi.ASSET)
        val ai = MatraAi({ DictBin.mapFile(modelFile) }, null); ai.ensureLoaded()
        val out = StringBuilder()
        for ((si, s) in File(src!!).readLines().filter { it.isNotBlank() }.withIndex()) {
            val bangla = s.any { it in '\u0980'..'\u09FF' }
            val d = if (bangla) bn else en
            val words = s.split(' ').map { it.replace(strip, "") }.filter { it.isNotEmpty() }.let { if (bangla) it else it.map { w -> w.lowercase() } }
            for (i in 1 until minOf(words.size, 13)) {
                val t = words[i]; val ctx = words.subList(maxOf(0, i - 8), i)
                if (t.any { it.isDigit() }) continue
                val dict = d.next(words[i - 1], 9)
                val preds = ai.predictNext(ctx, dict.take(6), 12) { false }
                out.append("{\"k\":\"n\",\"s\":$si,\"bn\":$bangla,\"t\":${q(t)},\"d\":[${dict.joinToString(",") { q(it) }}],\"a\":[${preds.joinToString(",") { "[" + q(it.first) + "," + it.second + "," + d.contains(it.first) + "]" }}]}\n")
                if (bangla && t.length >= 4 && d.contains(t)) {
                    val comps = d.complete(t.substring(0, 2), 8).map { it.word }
                    val sc = ai.scoreWords(ctx, comps) ?: continue
                    out.append("{\"k\":\"c\",\"s\":$si,\"t\":${q(t)},\"c\":[${comps.joinToString(",") { q(it) }}],\"s\":[${sc.joinToString(",")}]}\n")
                }
            }
        }
        File("build").mkdirs(); File("build/ai_dev_dump.jsonl").writeText(out.toString())
    }
}
