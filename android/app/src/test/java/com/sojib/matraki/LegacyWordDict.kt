package com.sojib.matraki

import java.io.File
import kotlin.math.ln


/** v3.10 WordDict copied verbatim (Context replaced by an opener) as the benchmark baseline. Word list with prefix search, next-word bigrams and a learning user dictionary. */
class LegacyWordDict(private val open: (String) -> java.io.InputStream, private val dir: File, private val asset: String, private val bigramAsset: String,
               private val logScale: Boolean, private val phonetic: Boolean, private val userFile: String) {
    @Volatile var ready = false
    private var words: Array<String> = emptyArray()
    private var freq: FloatArray = FloatArray(0)
    private var byWord: IntArray = IntArray(0)      // indices sorted by word
    private var keys: Array<String> = emptyArray()  // phonetic keys
    private var sigs: Array<String> = emptyArray()
    private var byKey: IntArray = IntArray(0)       // indices sorted by key, then freq desc
    private val wordIndex = HashMap<String, Int>()
    @Volatile private var bigrams: Map<String, List<Pair<String, Int>>> = emptyMap()
    val user = HashMap<String, Int>()
    private var userDirty = false

    fun load() {
        try {
            val ws = ArrayList<String>(160000); val fs = ArrayList<Float>(160000)
            val pre = ArrayList<String>(160000)
            var precomputed = false
            open(asset).bufferedReader().useLines { seq ->
                seq.forEach { line ->
                    val p = line.split('\t'); if (p.size < 2) return@forEach
                    val c = p[1].toFloatOrNull() ?: return@forEach
                    ws.add(p[0])
                    if (p.size >= 3) { precomputed = true; pre.add(p[2]); fs.add(c) }   // index: word, log-score, signature (sorted by key)
                    else fs.add(if (logScale) c / 18f else ln(c + 1f))
                }
            }
            loadUser()
            val have = HashSet(ws)
            for ((w, u) in user) if (u > 0 && w !in have) { ws.add(w); fs.add(1f); if (precomputed) pre.add(Phonetic.signature(w)) }
            val n = ws.size
            words = ws.toTypedArray(); freq = FloatArray(n) { fs[it] }
            for (i in 0 until n) wordIndex.putIfAbsent(words[i], i)
            byWord = (0 until n).sortedWith(compareBy { words[it] }).toIntArray()
            if (phonetic) {
                sigs = if (precomputed && pre.size == n) pre.toTypedArray() else Array(n) { Phonetic.signature(words[it]) }
                keys = Array(n) { Phonetic.keyOf(sigs[it]) }
                byKey = (0 until n).sortedWith(compareBy<Int> { keys[it] }.thenByDescending { freq[it] }).toIntArray()
            }
            ready = true
            val bg = HashMap<String, MutableList<Pair<String, Int>>>()
            open(bigramAsset).bufferedReader().useLines { seq ->
                seq.forEach { line ->
                    val p = line.split('\t'); if (p.size != 3) return@forEach
                    val l = bg.getOrPut(p[0]) { ArrayList(4) }
                    if (l.size < 6) l.add(p[1] to (p[2].toIntOrNull() ?: 1))
                }
            }
            bigrams = bg
        } catch (e: Exception) { ready = words.isNotEmpty() }
    }

    fun contains(w: String) = wordIndex.containsKey(w)
    private fun f(i: Int): Float = freq[i] + userBoost(words[i])
    private fun userBoost(w: String): Float { val u = user[w] ?: return 0f; if (u < 0) return -60f; if (u == 0) return 0f; return 2.5f + ln(u.toFloat()) * 1.5f }
    fun forget(w: String) { if (!ready) return; user[w] = -1; userDirty = true }
    fun freqOf(w: String): Float { val i = wordIndex[w] ?: return -1f; return f(i) }

    private fun lowerBound(arr: IntArray, key: String, sel: (Int) -> String): Int {
        var lo = 0; var hi = arr.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (sel(arr[mid]) < key) lo = mid + 1 else hi = mid }
        return lo
    }

    /** Completions of a typed prefix (direct script: English / Probhat). */
    fun complete(prefix: String, limit: Int = 6, caseFold: Boolean = false): List<Candidate> {
        if (!ready || prefix.isEmpty()) return emptyList()
        val p = if (caseFold) prefix.lowercase() else prefix
        var i = lowerBound(byWord, p) { words[it] }
        val out = ArrayList<Candidate>()
        var scanned = 0
        while (i < byWord.size && scanned < 4000) {
            val idx = byWord[i]; val w = words[idx]
            if (!w.startsWith(p)) break
            val bonus = if (w.length == p.length) 3f else -0.15f * (w.length - p.length).coerceAtMost(8)
            out.add(Candidate(w, f(idx) + bonus)); i++; scanned++
        }
        return out.sortedByDescending { it.score }.take(limit)
    }

    /** Spelling corrections for English words not in the dictionary. */
    fun corrections(typed: String, limit: Int = 3): List<Candidate> {
        if (!ready || typed.length < 2) return emptyList()
        val t = typed.lowercase(); val out = ArrayList<Candidate>()
        val maxD = if (t.length <= 4) 1 else 2
        val top = minOf(words.size, 40000)
        for (i in 0 until top) {
            val w = words[i]
            if (kotlin.math.abs(w.length - t.length) > maxD) continue
            val d = damerau(t, w, maxD); if (d > maxD) continue
            out.add(Candidate(w, f(i) - d * 2.2f, d.toFloat()))
        }
        return out.sortedByDescending { it.score }.take(limit)
    }

    /** Phonetic candidates for a transliterated Bangla string. */
    fun phonetic(translit: String, limit: Int = 6): List<Candidate> {
        if (!ready || !phonetic || translit.isEmpty()) return emptyList()
        val sig = Phonetic.signature(translit); val key = Phonetic.keyOf(sig)
        if (key.isEmpty()) return emptyList()
        val out = ArrayList<Candidate>()
        var i = lowerBound(byKey, key) { keys[it] }
        var c = 0
        while (i < byKey.size && c < 400) {
            val idx = byKey[i]; if (keys[idx] != key) break
            val d = LegacyPh.distance(sig, sigs[idx])
            if (d <= 2.2f) out.add(Candidate(words[idx], f(idx) - d * 3.2f, d))
            i++; c++
        }
        // completions: longer keys starting with this key
        if (key.length >= 2) {
            var scanned = 0; val comp = ArrayList<Candidate>()
            while (i < byKey.size && scanned < 3000) {
                val idx = byKey[i]; if (!keys[idx].startsWith(key)) break
                val s2 = sigs[idx]
                val d = LegacyPh.distance(sig, s2.take(sig.length + 1)).coerceAtLeast(0f)
                if (d <= 1.0f) comp.add(Candidate(words[idx], f(idx) - d * 3.2f - 2.5f - 0.2f * (s2.length - sig.length), 1.5f + d))
                i++; scanned++
            }
            out.addAll(comp.sortedByDescending { it.score }.take(5))
        }
        return out.sortedByDescending { it.score }.distinctBy { it.word }.take(limit)
    }

    fun next(prev: String, limit: Int = 5): List<String> {
        if (!ready) return emptyList()
        val l = bigrams[prev] ?: bigrams[prev.lowercase()] ?: return emptyList()
        return l.take(limit).map { it.first }
    }

    // ---------------- user learning ----------------
    fun learn(w: String) {
        // while the word list is still loading, load() iterates `user`; changing it then would break loading
        if (!ready || w.length < 2 || w.length > 30) return
        user[w] = maxOf(user[w] ?: 0, 0) + 1; userDirty = true
    }

    private fun loadUser() {
        val f = File(dir, userFile); if (!f.exists()) return
        f.forEachLine { val p = it.split('\t'); if (p.size == 2) user[p[0]] = p[1].toIntOrNull() ?: 1 }
    }

    fun saveUser() {
        if (!userDirty) return
        try { File(dir, userFile).writeText(user.entries.joinToString("\n") { "${it.key}\t${it.value}" }); userDirty = false } catch (_: Exception) {}
    }

    fun reloadUser() { user.clear(); loadUser(); userDirty = false }
    fun clearUser() { user.clear(); userDirty = true; saveUser() }

    companion object {
        fun damerau(a: String, b: String, cap: Int): Int {
            val n = a.length; val m = b.length
            val d = Array(n + 1) { IntArray(m + 1) }
            for (i in 0..n) d[i][0] = i; for (j in 0..m) d[0][j] = j
            for (i in 1..n) {
                var rowMin = Int.MAX_VALUE
                for (j in 1..m) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                    if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, d[i - 2][j - 2] + 1)
                    d[i][j] = v; if (v < rowMin) rowMin = v
                }
                if (rowMin > cap) return cap + 1
            }
            return d[n][m]
        }
    }
}


/** v3.10 Phonetic.distance (allocating) for the baseline. */
object LegacyPh {
    fun distance(a: String, b: String): Float {
        val n = a.length; val m = b.length
        val prev = FloatArray(m + 1); val cur = FloatArray(m + 1)
        for (j in 0..m) prev[j] = if (j == 0) 0f else prev[j - 1] + indel(b[j - 1])
        for (i in 1..n) {
            cur[0] = prev[0] + indel(a[i - 1])
            for (j in 1..m) {
                val s = prev[j - 1] + sub(a[i - 1], b[j - 1])
                val d = prev[j] + indel(a[i - 1])
                val ins = cur[j - 1] + indel(b[j - 1])
                cur[j] = minOf(s, d, ins)
            }
            System.arraycopy(cur, 0, prev, 0, m + 1)
        }
        return prev[m]
    }
    private fun indel(c: Char): Float = when { c == '0' -> 0.15f; c.isDigit() -> 0.8f; else -> 0.6f }
    private fun sub(a: Char, b: Char): Float {
        if (a == b) return 0f
        val ad = a.isDigit(); val bd = b.isDigit()
        if (ad && bd) {
            if ((a == '0' && b == '5') || (a == '5' && b == '0')) return 0.1f
            if (a == '0' || b == '0') return 0.7f
            if ((a == '2' && b == '4') || (a == '4' && b == '2')) return 0.7f
            return 0.9f
        }
        if (ad != bd) return 1.2f
        return 1.0f
    }
}
