package com.sojib.matraki

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v3.14 benchmark (JVM 17, no device): the keyboard-side work v3.14 removed or cached, timed and with the bytes it
 * allocates, v3.13 code path vs v3.14 code path. The v3.13 paths are reproduced here verbatim.
 * Optional system property v313emoji = path to the v3.13 emoji_cats.txt (the asset was removed in v3.14).
 */
class V314BenchTest {
    // java.lang.management is not on the Android compile classpath: reach the JVM's allocation counter by reflection
    private val mx: Any = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
    private val allocM = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
    private fun alloc(): Long = allocM.invoke(mx, Thread.currentThread().id) as Long
    private class R(val nsPer: Double, val bytesPer: Double)
    private inline fun measure(n: Int, block: () -> Unit): R {
        repeat(n / 4 + 1) { block() } // warm-up
        val runs = ArrayList<Double>(); var bytes = 0L
        repeat(5) {
            val a0 = alloc(); val t = System.nanoTime(); repeat(n) { block() }
            runs += (System.nanoTime() - t).toDouble() / n; bytes = (alloc() - a0)
        }
        return R(runs.sorted()[2], bytes.toDouble() / n)
    }
    private fun fmt(r: R) = "%.2f µs, %.0f B".format(r.nsPer / 1000.0, r.bytesPer)
    @Volatile private var sink: Any? = null

    @Test fun bench() {
        val sb = StringBuilder(); fun line(s: String) { println(s); sb.append(s).append('\n') }
        line("v3.14 keyboard-path benchmark (JVM 17, median of 5, per operation: time, bytes allocated)")

        // 1. layout rows on every keyboard open / ABC⇄123 switch: v3.13 rebuilt them; v3.14 caches per session
        val cache = HashMap<String, List<List<Key>>>()
        val old1 = measure(2000) { sink = listOf(Layouts.numberRow(true)) + Layouts.phonetic() }
        val new1 = measure(2000) { sink = cache.getOrPut("0|PHONETIC|true|true|false") { listOf(Layouts.numberRow(true)) + Layouts.phonetic() } }
        line("layout rows per open/switch      v3.13 ${fmt(old1)}  ->  v3.14 ${fmt(new1)}")

        // 2. swipe-up alternate, looked up on every finger-move event over a key
        val keys = Layouts.english().flatten()
        val old2 = measure(20000) { for (k in keys) { val pop = k.popup.filter { it.isNotEmpty() }; sink = pop.firstOrNull { p -> p.none { it.isLetter() } } ?: pop.firstOrNull() } }
        val new2 = measure(20000) { for (k in keys) sink = k.swipeAlt(false) }
        line("swipe-up lookup (all keys, 1 move) v3.13 ${fmt(old2)}  ->  v3.14 ${fmt(new2)}")

        // 3. glide release: letter centres + average letter width
        var x = 0f; keys.forEach { it.x = x; it.y = 0f; it.w = 30f; it.h = 50f; x += 30f }
        fun isL(k: Key) = k.type == KType.CHAR && k.label.length == 1 && k.label[0] in 'a'..'z'
        val old3 = measure(5000) {
            val m = HashMap<Char, Pair<Float, Float>>(); for (k in keys) if (isL(k)) m[k.label[0]] = (k.x + k.w / 2) to (k.y + k.h / 2)
            sink = m; sink = keys.filter { isL(it) }.map { it.w }.average().toFloat()
        }
        var cc: Map<Char, Pair<Float, Float>>? = null; var lw = 0f
        val new3 = measure(5000) {
            sink = cc ?: HashMap<Char, Pair<Float, Float>>().also { m -> for (k in keys) if (isL(k)) m[k.label[0]] = (k.x + k.w / 2) to (k.y + k.h / 2); cc = m }
            if (lw == 0f) { var s = 0f; var n = 0; for (k in keys) if (isL(k)) { s += k.w; n++ }; lw = s / n }; sink = lw
        }
        line("glide release prep               v3.13 ${fmt(old3)}  ->  v3.14 ${fmt(new3)}")

        // 4. emoji panel data: v3.13 parsed ~1 800 emoji in 9 categories (+ a glyph probe each on the phone);
        //    v3.14 splits 158 top emoji (glyph probes: 158 instead of ~1 800)
        val f = File(System.getProperty("v313emoji") ?: "../../work/v314/src_v313_snapshot/main/assets/emoji_cats.txt")
        if (f.exists()) {
            val text = f.readText()
            var nOld = 0
            val old4 = measure(300) { val l = text.lines().mapNotNull { ln -> val t = ln.indexOf('\t'); if (t <= 0) null else ln.substring(t + 1).split(' ').filter { it.isNotEmpty() } }; nOld = l.sumOf { it.size }; sink = l }
            val top = EmojiData.javaClass.getDeclaredField("TOP").apply { isAccessible = true }.get(null) as String
            var nNew = 0
            val new4 = measure(300) { val l = top.split(' ').filter { it.isNotEmpty() }; nNew = l.size; sink = l }
            line("emoji panel data                 v3.13 ${fmt(old4)} ($nOld emoji)  ->  v3.14 ${fmt(new4)} ($nNew emoji)")
            assertTrue(nNew in 100..160)
        } else line("emoji panel data: v3.13 emoji_cats.txt not found, skipped")

        // 5. Unijoy key: v3.13 built a 9-entry map on every key press
        val vm = mapOf("া" to "আ", "ি" to "ই", "ী" to "ঈ", "ু" to "উ", "ূ" to "ঊ", "ৃ" to "ঋ", "ে" to "এ", "ৈ" to "ঐ", "ৗ" to "ঔ")
        val old5 = measure(50000) { sink = mapOf("া" to "আ", "ি" to "ই", "ী" to "ঈ", "ু" to "উ", "ূ" to "ঊ", "ৃ" to "ঋ", "ে" to "এ", "ৈ" to "ঐ", "ৗ" to "ঔ")["ি"] }
        val new5 = measure(50000) { sink = vm["ি"] }
        line("Unijoy kar lookup per key        v3.13 ${fmt(old5)}  ->  v3.14 ${fmt(new5)}")

        File(System.getProperty("java.io.tmpdir"), "matraki_v314_bench.txt").writeText(sb.toString())
        if (System.getenv("MATRAKI_PERF") == "1") assertTrue(new1.nsPer < old1.nsPer)  // timing only on a dedicated perf run (shared CI runners are noisy)
    }
}
