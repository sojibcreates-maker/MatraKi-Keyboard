package com.sojib.matraki

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v3.13 «মাত্রাকি এআই»: Kotlin inference matches the Python reference, speed, personal learning, blending. */
class AiTest {
    private fun model() = MatraAi({ DictBin.mapFile(File("src/main/assets", MatraAi.ASSET)) }, File(System.getProperty("java.io.tmpdir"), "ai_p_" + System.nanoTime() + ".txt"))

    @Test fun parityWithPythonReference() {
        val ai = model(); assertTrue(ai.ensureLoaded())
        val m = ai.lm!!
        for (line in File("src/test/resources/lm_vectors.txt").readLines()) {
            val (text, ids, top) = line.split('\t')
            assertArrayEquals(text, ids.split(' ').map { it.toInt() }.toIntArray(), m.tok.encode(text))
            val h = m.newState(); m.step(m.bos, h); for (t in m.tok.encode(text)) m.step(t, h)
            val lp = FloatArray(m.V); m.logProbs(h, lp)
            for (p in top.split(' ')) { val (t, v) = p.split(':'); assertEquals("$text → ${m.tok.pieces[t.toInt()]}", v.toFloat(), lp[t.toInt()], 2e-3f) }
        }
        assertEquals("আমি তোমাকে ভালোবাসি", m.tok.decode(m.tok.encode("আমি তোমাকে ভালোবাসি")))
    }

    @Test fun speed() {
        val ai = model(); assertTrue(ai.ensureLoaded())
        val m = ai.lm!!
        val h = m.newState(); val lp = FloatArray(m.V)
        repeat(300) { m.step(it % 500 + 3, h); m.logProbs(h, lp) }  // JIT warm-up
        val n = 200; val t0 = System.nanoTime()
        repeat(n) { m.step(it % 500 + 3, h); m.logProbs(h, lp) }
        val stepMs = (System.nanoTime() - t0) / 1e6 / n
        val ctxs = listOf(listOf("আমি"), listOf("আমার", "নাম"), listOf("বাংলাদেশের"), listOf("তিনি", "একজন"), listOf("আজ", "আমরা"), listOf("how", "are"))
        repeat(3) { ctxs.forEach { c -> ai.predictNext(c + "x$it", listOf("ভালো", "কাজ"), 9) { false } } }
        val times = ctxs.map { c -> val t = System.nanoTime(); ai.predictNext(c, listOf("ভালো", "কাজ", "হয়", "করে"), 9) { false }; (System.nanoTime() - t) / 1e6 }
        val sc = System.nanoTime(); ai.scoreWords(listOf("আমি"), listOf("ভালো", "ভালোবাসি", "বাংলা", "তোমাকে", "আছি", "যাব")); val scoreMs = (System.nanoTime() - sc) / 1e6
        val line = "AI speed (JVM 17, 1 thread): model step+softmax %.2f ms; next-word request median %.1f ms (max %.1f); 6-candidate rescoring %.1f ms; asset %d bytes"
            .format(stepMs, times.sorted()[times.size / 2], times.max(), scoreMs, File("src/main/assets", MatraAi.ASSET).length())
        println(line); File("build").mkdirs(); File("build/ai_speed.txt").writeText(line + "\n")
        // Shared CI runners are noisy: strict 15 ms budget only on a dedicated perf run (MATRAKI_PERF=1).
        val budget = if (System.getenv("MATRAKI_PERF") == "1") 15.0 else 80.0
        assertTrue("per-step inference must stay under $budget ms (was %.2f)".format(stepMs), stepMs < budget)
    }

    @Test fun personalLearningAndReset() {
        val ai = model(); assertTrue(ai.ensureLoaded())
        val ctx = listOf("আমার", "প্রিয়")
        val before = ai.predictNext(ctx, emptyList(), 5) { false }.map { it.first }
        repeat(12) { ai.learn("মাত্রাকি", "প্রিয়") }
        val after = ai.predictNext(ctx, listOf("মাত্রাকি"), 5) { false }.map { it.first }
        assertTrue("learned word should rank first: $after (before $before)", after.first() == "মাত্রাকি")
        ai.saveIfDirty()
        ai.clearPersonal()
        val reset = ai.predictNext(ctx, listOf("মাত্রাকি"), 5) { false }.map { it.first }
        assertTrue("reset should forget: $reset", reset.first() != "মাত্রাকি")
    }

    @Test fun phraseAndVoice() {
        val ai = model(); assertTrue(ai.ensureLoaded())
        val p = ai.phrase(listOf("বাংলাদেশের"), "রাজধানী", 2) { false }
        println("phrase after «বাংলাদেশের রাজধানী»: $p")
        val good = ai.sentenceScore(emptyList(), "আমি বাংলায় কথা বলি")!!; val bad = ai.sentenceScore(emptyList(), "আমি বাংলায় কতা বলী")!!
        assertTrue("$good > $bad", good > bad)
        assertEquals(1, VoiceRank.pick(listOf("আমি বাংলায় কতা বলী", "আমি বাংলায় কথা বলি"), floatArrayOf(0.5f, 0.5f), { true }, { 5f }, { _, _ -> 0 }, floatArrayOf(bad, good)))
    }

    @Test fun blendKeepsLearnedOnTopAndOnlyKnownWords() {
        val dict = listOf("আমি", "তুমি", "সে")
        val ai = listOf("তুমি" to -1f, "ঝঞ্ঝাট" to -0.5f, "সে" to -3f, "আমি" to -9f)
        val r = AiBlend.next(dict, 1, ai, { it != "ঝঞ্ঝাট" }, 3)
        assertEquals(listOf("আমি", "তুমি", "সে"), r)
        assertEquals(dict, AiBlend.next(dict, 0, emptyList(), { true }, 3))
        assertEquals(listOf("x", "c", "b"), AiBlend.rerank(listOf("x", "b", "c"), intArrayOf(1, 2), floatArrayOf(-8f, -1f)))
    }
}
