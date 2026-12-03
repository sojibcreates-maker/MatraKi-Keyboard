package com.sojib.matraki

import android.content.Context
import kotlin.math.hypot
import kotlin.math.ln

/** Gesture (glide) typing decoder: matches a finger path against a word list using key-center geometry. */
class GlideDecoder(private val ctx: Context, private val asset: String, private val logScale: Boolean, private val limit: Int) {
    @Volatile var ready = false
    private var words: Array<String> = emptyArray()
    private var freq = FloatArray(0)
    private var byFirst: Map<Char, IntArray> = emptyMap()

    @Synchronized fun load() {
        if (ready) return
        try {
            val ws = ArrayList<String>(); val fs = ArrayList<Float>()
            if (asset.endsWith(".bin")) {
                // v3.13: the English word list is the mapped binary dictionary (file order = frequency order)
                val b = DictBin.mapAsset(ctx, asset)
                require(b.getInt(4) == DictBin.VERSION && b.getInt(12) and 1 == 0)
                val n = b.getInt(8); val wb = b.getInt(16)
                val fr = DictBin.floatArray(b, 32, n)
                val pool = StrPool(DictBin.offsets(b, 32 + 12 * n, n), DictBin.bytes(b, 32 + 13 * n, wb))
                var i = 0
                while (i < n && ws.size < limit) {
                    val w = pool.get(i).lowercase()
                    if (w.length >= 2 && w.all { it in 'a'..'z' }) { ws.add(w); fs.add(fr[i]) }
                    i++
                }
            } else ctx.assets.open(asset).bufferedReader().useLines { seq ->
                for (line in seq) {
                    if (ws.size >= limit) break
                    val t = line.indexOf('\t').let { if (it < 0) line.indexOf(' ') else it }; if (t <= 0) continue
                    val w = line.substring(0, t).lowercase()
                    if (w.length < 2 || !w.all { it in 'a'..'z' }) continue
                    val c = line.substring(t + 1).trim().toFloatOrNull() ?: continue
                    ws.add(w); fs.add(if (logScale) c / 18f else ln(c + 1f))
                }
            }
            words = ws.toTypedArray(); freq = FloatArray(ws.size) { fs[it] }
            byFirst = words.indices.groupBy { words[it][0] }.mapValues { it.value.toIntArray() }
            ready = true
        } catch (_: Exception) {}
    }

    /**
     * @param xs,ys sampled path points
     * @param centers key centers for 'a'..'z'
     * @param keyW typical key width
     */
    fun decode(xs: FloatArray, ys: FloatArray, n: Int, centers: Map<Char, Pair<Float, Float>>, keyW: Float, max: Int = 5): List<String> {
        if (!ready || n < 2) return emptyList()
        val thr = keyW * 0.95f
        fun near(x: Float, y: Float) = centers.filter { hypot(it.value.first - x, it.value.second - y) < thr * 1.1f }.keys
        val starts = near(xs[0], ys[0]); val ends = near(xs[n - 1], ys[n - 1])
        var pathLen = 0f; for (i in 1 until n) pathLen += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        val scored = ArrayList<Pair<String, Float>>()
        for (s in starts) {
            val idxs = byFirst[s] ?: continue
            for (wi in idxs) {
                val w = words[wi]
                if (w.last() !in ends) continue
                // dedupe doubled letters
                val sb = StringBuilder(); for (ch in w) if (sb.isEmpty() || sb.last() != ch) sb.append(ch)
                val d = sb.toString()
                var pi = 0; var total = 0f; var ok = true; var ideal = 0f
                var prev: Pair<Float, Float>? = null
                for ((li, ch) in d.withIndex()) {
                    val c = centers[ch] ?: run { ok = false; null } ?: break
                    if (prev != null) ideal += hypot(c.first - prev.first, c.second - prev.second)
                    prev = c
                    if (li == d.length - 1) {
                        val dd = hypot(xs[n - 1] - c.first, ys[n - 1] - c.second); total += dd; break
                    }
                    var best = Float.MAX_VALUE; var bestI = -1
                    var j = pi
                    while (j < n) {
                        val dd = hypot(xs[j] - c.first, ys[j] - c.second)
                        if (dd < best) { best = dd; bestI = j }
                        if (best < thr * 0.35f && dd > best * 1.8f) break
                        j++
                    }
                    if (best > thr) { ok = false; break }
                    total += best; pi = bestI
                }
                if (!ok) continue
                val avg = total / d.length / keyW
                val lenRatio = if (pathLen > 0) kotlin.math.abs(ideal - pathLen) / maxOf(pathLen, keyW) else 0f
                scored.add(w to (freq[wi] * 0.55f - avg * 6f - lenRatio * 3.5f))
            }
        }
        return scored.sortedByDescending { it.second }.take(max).map { it.first }
    }
}
