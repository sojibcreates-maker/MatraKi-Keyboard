package com.sojib.matraki

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Evaluation of «মাত্রাকি এআই» against the v3.12 dictionary bigrams on three held-out test sets, none used in training:
 *  - ai/eval/valid_sample.txt: Wikipedia (300 Bangla + 80 English sentences, the v3.13 set)
 *  - ai/eval/web_sample.txt: 300 Bangla web sentences (held-out FineWeb-2 documents: news, blogs, forums)
 *  - ai/eval/chat_sample.txt: 400 everyday conversational Bangla sentences (held-out Tatoeba)
 * The model is the app asset, or the file named by the environment variable MATRAKI_EVAL_MODEL (used to score the
 * previous model on the same sets).
 *  - next word: the word after each prefix of a sentence; hit@1 / hit@3 of the bigram list (v3.12), the model
 *    alone, and the blend the keyboard uses (AiBlend.next)
 *  - completion: the first 2 letters of a Bangla word typed (Probhat path): is the word in the top 3 of the
 *    dictionary completions, before and after the model re-ranking (AiBlend.rerank)
 * Writes build/ai_eval.txt. Personal learning is off (fresh model, nothing learned).
 * v4.0: slow (many minutes on CI), so it runs only with MATRAKI_AI_EVAL=1.
 */
class AiEvalTest {
    private val tmp = File(System.getProperty("java.io.tmpdir"), "matraki_eval_" + System.nanoTime()).apply { mkdirs() }
    private val strip = Regex("^[\\p{Punct}«»“”‘’।]+|[\\p{Punct}«»“”‘’।]+$")

    private class Acc { var n = 0; var h1 = 0; var h3 = 0
        fun add(list: List<String>, t: String) { n++; if (list.firstOrNull() == t) h1++; if (t in list.take(3)) h3++ }
        fun s() = if (n == 0) "-" else "top-1 %.1f%%  top-3 %.1f%%".format(100.0 * h1 / n, 100.0 * h3 / n) }

    @Test fun evaluate() {
        assumeTrue(System.getenv("MATRAKI_AI_EVAL") == "1")
        val bn = WordDict(TestAssets.open, tmp, "bn_index.bin", "bn_bigrams.bin", false, true, "u_bn.txt", TestAssets.map).also { it.load() }
        val en = WordDict(TestAssets.open, tmp, "en_words.bin", "en_bigrams.bin", true, false, "u_en.txt", TestAssets.map).also { it.load() }
        val modelFile = System.getenv("MATRAKI_EVAL_MODEL")?.takeIf { it.isNotBlank() }?.let { File(it) } ?: File("src/main/assets", MatraAi.ASSET)
        val ai = MatraAi({ DictBin.mapFile(modelFile) }, null)
        assertTrue(ai.ensureLoaded())
        val sb = StringBuilder("MatraKi AI eval, model ${modelFile.name} (${modelFile.length()} bytes)\n")
        for ((set, path) in listOf("wiki" to "../ai/eval/valid_sample.txt", "web" to "../ai/eval/web_sample.txt", "chat" to "../ai/eval/chat_sample.txt")) {
        val sents = File(path).readLines().filter { it.isNotBlank() }
        val acc = HashMap<String, Acc>()
        fun a(k: String) = acc.getOrPut(k) { Acc() }
        val times = ArrayList<Double>()
        for (s in sents) {
            val bangla = s.any { it in '\u0980'..'\u09FF' }
            val d = if (bangla) bn else en
            val L = if (bangla) "bn" else "en"
            val words = s.split(' ').map { it.replace(strip, "") }.filter { it.isNotEmpty() }.let { if (bangla) it else it.map { w -> w.lowercase() } }
            for (i in 1 until minOf(words.size, 13)) {
                val t = words[i]; val prev = words[i - 1]; val ctx = words.subList(maxOf(0, i - 8), i)
                if (t.any { it.isDigit() }) continue
                val dict = d.next(prev, 9)
                a("$L next bigram (v3.12)").add(dict, t)
                val t0 = System.nanoTime()
                val preds = ai.predictNext(ctx, dict.take(6), 12) { false }
                times.add((System.nanoTime() - t0) / 1e6)
                a("$L next model only").add(preds.map { it.first }.filter { d.contains(it) }, t)
                a("$L next blend (AI)").add(AiBlend.next(dict, 0, preds, { d.contains(it) }, 9), t)
                if (bangla && t.length >= 4 && d.contains(t)) {
                    val comps = d.complete(t.substring(0, 2), 8).map { it.word }
                    a("bn complete-2 dict (v3.12)").add(comps, t)
                    val slots = comps.indices.toList().toIntArray()
                    val sc = ai.scoreWords(ctx, comps)
                    a("bn complete-2 + model (AI)").add(AiBlend.rerank(comps, slots, sc), t)
                }
            }
        }
        times.sort()
        sb.append("[$set] $path\n")
        for (k in acc.keys.sorted()) sb.append("  %-34s n=%5d  %s\n".format(k, acc[k]!!.n, acc[k]!!.s()))
        sb.append("  next-word request time (JVM): median %.1f ms, p95 %.1f ms\n".format(times[times.size / 2], times[(times.size * 0.95).toInt()]))
        }
        println(sb); File("build").mkdirs(); File("build/ai_eval.txt").writeText(sb.toString())
    }
}
