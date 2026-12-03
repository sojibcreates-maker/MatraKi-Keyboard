package com.sojib.matraki

import android.content.Context
import java.io.File
import java.io.InputStream
import kotlin.math.ln

class Candidate(val word: String, val score: Float, val dist: Float = 0f, val isRaw: Boolean = false)

/**
 * Word list with prefix search, typo matches, phonetic lookup, next-word bigrams and a learning user dictionary.
 * v3.11: compact primitive arrays (no per-word HashMap, no boxed sorts), the asset parsed in one pass without
 * split(), binary-search lookups, LRU caches of the top candidates per prefix, proximity-weighted corrections with
 * a character-set pre-filter, compact sorted bigrams and learned word pairs (user_*_bg.txt).
 * Loaded on a background thread; every lookup returns empty until [ready].
 */
class WordDict(private val open: (String) -> InputStream, private val dir: File, private val asset: String, private val bigramAsset: String,
               private val logScale: Boolean, private val phonetic: Boolean, private val userFile: String) {
    constructor(ctx: Context, asset: String, bigramAsset: String, logScale: Boolean, phonetic: Boolean, userFile: String) :
        this({ name: String -> ctx.assets.open(name) }, ctx.filesDir, asset, bigramAsset, logScale, phonetic, userFile)

    @Volatile var ready = false
    @Volatile var bigramsReady = false
    private var words: Array<String> = emptyArray()
    private var freq: FloatArray = FloatArray(0)
    private var masks: IntArray = IntArray(0)
    private var byWord: IntArray = IntArray(0)      // indices sorted by word, then freq desc
    private var keys: Array<String> = emptyArray()  // phonetic keys
    private var sigs: Array<String> = emptyArray()
    private var byKey: IntArray = IntArray(0)       // indices sorted by key, then freq desc
    // bigrams: unique first words (sorted) → [bgStart[i], bgStart[i+1]) in bgNext/bgCount, best first
    private var bgFirst: Array<String> = emptyArray()
    private var bgStart: IntArray = IntArray(1)
    private var bgNext: Array<String> = emptyArray()
    private var bgCount: IntArray = IntArray(0)
    val user = HashMap<String, Int>()
    private val userBg = HashMap<String, Int>()     // "prev\u0001next" → times typed
    private var userDirty = false
    private var bgDirty = false
    private val bgFile get() = userFile.removeSuffix(".txt") + "_bg.txt"
    var loadMs = 0L; private set
    var bigramMs = 0L; private set

    private val cache = object : LinkedHashMap<String, List<Candidate>>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, List<Candidate>>?) = size > 160
    }
    private fun cached(k: String, f: () -> List<Candidate>): List<Candidate> {
        synchronized(cache) { cache[k]?.let { return it } }
        val v = f()
        synchronized(cache) { cache[k] = v }
        return v
    }
    private fun dropCache() = synchronized(cache) { cache.clear() }

    /** Words (and, unless [bigramsToo] is false, the bigrams; then call [loadBigrams] later). */
    fun load(bigramsToo: Boolean = true) {
        val t0 = System.nanoTime()
        try {
            val text = open(asset).use { String(it.readBytes(), Charsets.UTF_8) }
            var cap = 1; for (ch in text) if (ch == '\n') cap++
            var ws = arrayOfNulls<String>(cap + 16); var fs = FloatArray(cap + 16); var pre = arrayOfNulls<String>(cap + 16)
            var n = 0; var precomputed = false
            var pos = 0; val len = text.length
            while (pos < len) {
                var end = text.indexOf('\n', pos); if (end < 0) end = len
                var lineEnd = end; if (lineEnd > pos && text[lineEnd - 1] == '\r') lineEnd--
                val t1 = text.indexOf('\t', pos)
                if (t1 in (pos + 1) until lineEnd) {
                    var t2 = text.indexOf('\t', t1 + 1); if (t2 < 0 || t2 > lineEnd) t2 = -1
                    val c = parseNum(text, t1 + 1, if (t2 < 0) lineEnd else t2)
                    if (!c.isNaN()) {
                        ws[n] = text.substring(pos, t1)
                        if (t2 >= 0) { precomputed = true; pre[n] = text.substring(t2 + 1, lineEnd); fs[n] = c }
                        else fs[n] = if (logScale) c / 18f else ln(c + 1f)
                        n++
                    }
                }
                pos = end + 1
            }
            loadUser()
            val base = n
            if (user.isNotEmpty()) {
                // learned words that are not in the list yet (sorted copy for a binary-search membership test)
                val sorted = arrayOfNulls<String>(base).also { System.arraycopy(ws, 0, it, 0, base) }
                @Suppress("UNCHECKED_CAST") java.util.Arrays.sort(sorted as Array<String>)
                for ((w, u) in user) if (u > 0 && java.util.Arrays.binarySearch(sorted, w) < 0) {
                    if (n >= ws.size) { ws = ws.copyOf(n * 2); fs = fs.copyOf(n * 2); pre = pre.copyOf(n * 2) }
                    ws[n] = w; fs[n] = USER_BASE; if (precomputed) pre[n] = Phonetic.signature(w); n++
                }
            }
            @Suppress("UNCHECKED_CAST") val wArr = (if (ws.size == n) ws else ws.copyOf(n)) as Array<String>
            val fArr = if (fs.size == n) fs else fs.copyOf(n)
            val byW = IntArray(n) { it }
            sortIdx(byW) { a, b -> val c = wArr[a].compareTo(wArr[b]); if (c != 0) c else fArr[b].compareTo(fArr[a]) }
            masks = IntArray(n) { Qwerty.mask(wArr[it]) }
            if (phonetic) {
                @Suppress("UNCHECKED_CAST")
                val sg = if (precomputed) Array(n) { pre[it] ?: Phonetic.signature(wArr[it]) } else Array(n) { Phonetic.signature(wArr[it]) }
                val ks = Array(n) { Phonetic.keyOf(sg[it]) }
                val bk = IntArray(n) { it }
                val cmp = { a: Int, b: Int -> val c = ks[a].compareTo(ks[b]); if (c != 0) c else fArr[b].compareTo(fArr[a]) }
                // the shipped index is already in this order: only sort when it (or the learned tail) is not
                var sorted = true
                for (i in 1 until n) if (cmp(bk[i - 1], bk[i]) > 0) { sorted = false; break }
                if (!sorted) sortIdx(bk, cmp)
                sigs = sg; keys = ks; byKey = bk
            }
            words = wArr; freq = fArr; byWord = byW
            loadMs = (System.nanoTime() - t0) / 1_000_000
            ready = true
        } catch (e: Exception) { ready = words.isNotEmpty() }
        if (bigramsToo) loadBigrams()
    }

    fun loadBigrams() {
        val t0 = System.nanoTime()
        try {
            val text = open(bigramAsset).use { String(it.readBytes(), Charsets.UTF_8) }
            var cap = 1; for (ch in text) if (ch == '\n') cap++
            val first = arrayOfNulls<String>(cap); val next = arrayOfNulls<String>(cap); val cnt = IntArray(cap)
            var n = 0; var pos = 0; val len = text.length
            while (pos < len) {
                var end = text.indexOf('\n', pos); if (end < 0) end = len
                var lineEnd = end; if (lineEnd > pos && text[lineEnd - 1] == '\r') lineEnd--
                val t1 = text.indexOf('\t', pos)
                if (t1 in (pos + 1) until lineEnd) {
                    val t2 = text.indexOf('\t', t1 + 1)
                    if (t2 in (t1 + 2) until lineEnd) {
                        first[n] = text.substring(pos, t1); next[n] = text.substring(t1 + 1, t2)
                        val c = parseNum(text, t2 + 1, lineEnd); cnt[n] = if (c.isNaN()) 1 else c.toInt(); n++
                    }
                }
                pos = end + 1
            }
            @Suppress("UNCHECKED_CAST") val fa = first as Array<String>
            val idx = IntArray(n) { it }
            sortIdx(idx) { a, b -> val c = fa[a].compareTo(fa[b]); if (c != 0) c else cnt[b].compareTo(cnt[a]) }
            // keep the best 24 continuations per first word
            val keepF = ArrayList<String>(); val starts = ArrayList<Int>()
            val outN = arrayOfNulls<String>(n); val outC = IntArray(n); var m = 0
            var i = 0
            while (i < n) {
                val f = fa[idx[i]]; keepF.add(f); starts.add(m)
                var k = 0
                while (i < n && fa[idx[i]] == f) { if (k < 24) { outN[m] = next[idx[i]]; outC[m] = cnt[idx[i]]; m++; k++ }; i++ }
            }
            starts.add(m)
            @Suppress("UNCHECKED_CAST")
            bgNext = outN.copyOf(m) as Array<String>
            bgCount = outC.copyOf(m)
            bgStart = IntArray(starts.size) { starts[it] }
            bgFirst = keepF.toTypedArray()
            bigramMs = (System.nanoTime() - t0) / 1_000_000
            bigramsReady = true
        } catch (_: Exception) {}
    }

    private fun findWord(w: String): Int {
        var lo = 0; var hi = byWord.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1; val c = words[byWord[mid]].compareTo(w)
            if (c < 0) lo = mid + 1 else if (c > 0) hi = mid - 1 else return byWord[mid]
        }
        return -1
    }

    fun contains(w: String) = findWord(w) >= 0 || (user[w] ?: 0) > 0
    private fun f(i: Int): Float = freq[i] + userBoost(words[i])
    private fun userBoost(w: String): Float { val u = user[w] ?: return 0f; if (u < 0) return -60f; if (u == 0) return 0f; return 2.5f + ln(u.toFloat()) * 1.5f }
    fun forget(w: String) {
        if (!ready) return
        user[w] = -1; userDirty = true
        if (userBg.keys.removeAll { it.endsWith("\u0001" + w) || it.startsWith(w + "\u0001") }) bgDirty = true
        dropCache()
    }
    fun freqOf(w: String): Float { val i = findWord(w); if (i < 0) { val u = user[w] ?: return -1f; return if (u > 0) USER_BASE + userBoost(w) else -1f }; return f(i) }
    /** True when the user taught this word (typed it before), so a long-press can remove it. */
    fun isLearned(w: String) = (user[w] ?: 0) > 0

    private inline fun lowerBound(arr: IntArray, key: String, sel: (Int) -> String): Int {
        var lo = 0; var hi = arr.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (sel(arr[mid]) < key) lo = mid + 1 else hi = mid }
        return lo
    }

    /** Completions of a typed prefix (direct script: English / Probhat). Top [limit] by score, cached per prefix. */
    fun complete(prefix: String, limit: Int = 6, caseFold: Boolean = false): List<Candidate> {
        if (!ready || prefix.isEmpty()) return emptyList()
        val p = if (caseFold) prefix.lowercase() else prefix
        val all = cached("c\u0000$p") {
            val top = TopK(16)
            var i = lowerBound(byWord, p) { words[it] }
            var scanned = 0
            while (i < byWord.size && scanned < 4000) {
                val idx = byWord[i]; val w = words[idx]
                if (!w.startsWith(p)) break
                val bonus = if (w.length == p.length) 3f else -0.15f * (w.length - p.length).coerceAtMost(8)
                top.offer(idx, f(idx) + bonus, 0f); i++; scanned++
            }
            val base = top.result(words)
            // words learned this session are not in the arrays until the next load
            var extra: ArrayList<Candidate>? = null
            for ((w, u) in user) if (u > 0 && w.length > p.length && w.startsWith(p) && findWord(w) < 0) {
                if (extra == null) extra = ArrayList()
                extra.add(Candidate(w, USER_BASE + userBoost(w) - 0.15f * (w.length - p.length).coerceAtMost(8)))
            }
            if (extra == null) base else (base + extra).sortedByDescending { it.score }.take(16)
        }
        return if (all.size <= limit) all else all.subList(0, limit)
    }

    /**
     * Spelling corrections for a word not in the dictionary: proximity-weighted cost (neighbouring keys, doubled
     * keys, swaps) in [Candidate.dist], scanned over the most frequent [scan] words with a length and
     * character-set pre-filter.
     */
    fun corrections(typed: String, limit: Int = 4, scan: Int = 40000): List<Candidate> {
        if (!ready || typed.length < 2) return emptyList()
        val t = typed.lowercase()
        return cached("x\u0000$t\u0000$limit") {
            val maxC = Qwerty.maxSuggestCost(t.length)
            val maxLen = if (t.length <= 4) 1 else 2
            val tm = Qwerty.mask(t)
            val maxBits = if (t.length <= 4) 3 else 5
            val top = TopK(limit)
            val end = minOf(words.size, scan)
            for (i in 0 until end) {
                val w = words[i]
                val dl = w.length - t.length
                if (dl > maxLen || dl < -maxLen) continue
                if (Integer.bitCount(masks[i] xor tm) > maxBits) continue
                val d = Qwerty.distance(t, w, maxC)
                if (d > maxC || d == 0f && w == t) continue
                top.offer(i, f(i) - d * 3f, d)
            }
            top.result(words)
        }
    }

    /** Phonetic candidates for a transliterated Bangla string. */
    fun phonetic(translit: String, limit: Int = 6): List<Candidate> {
        if (!ready || !phonetic || translit.isEmpty()) return emptyList()
        val all = cached("p\u0000$translit") { phoneticRaw(translit) }
        return if (all.size <= limit) all else all.subList(0, limit)
    }

    private fun phoneticRaw(translit: String): List<Candidate> {
        val sig = Phonetic.signature(translit); val key = Phonetic.keyOf(sig)
        if (key.isEmpty()) return emptyList()
        val out = ArrayList<Candidate>()
        var i = lowerBound(byKey, key) { keys[it] }
        var c = 0
        while (i < byKey.size && c < 400) {
            val idx = byKey[i]; if (keys[idx] != key) break
            val d = Phonetic.distance(sig, sigs[idx])
            if (d <= 2.2f) out.add(Candidate(words[idx], f(idx) - d * 3.2f, d))
            i++; c++
        }
        // completions: longer keys starting with this key
        if (key.length >= 2) {
            var scanned = 0; val comp = TopK(5)
            while (i < byKey.size && scanned < 3000) {
                val idx = byKey[i]; if (!keys[idx].startsWith(key)) break
                val s2 = sigs[idx]
                val d = Phonetic.distance(sig, s2, sig.length + 1).coerceAtLeast(0f)
                if (d <= 1.0f) comp.offer(idx, f(idx) - d * 3.2f - 2.5f - 0.2f * (s2.length - sig.length), 1.5f + d)
                i++; scanned++
            }
            out.addAll(comp.result(words))
        }
        out.sortByDescending { it.score }
        val seen = HashSet<String>(); val res = ArrayList<Candidate>(12)
        for (x in out) if (seen.add(x.word)) { res.add(x); if (res.size >= 12) break }
        return res
    }

    private fun bgRange(prev: String): Int {
        var lo = 0; var hi = bgFirst.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1; val c = bgFirst[mid].compareTo(prev)
            if (c < 0) lo = mid + 1 else if (c > 0) hi = mid - 1 else return mid
        }
        return -1
    }

    /** Next-word predictions: words the user typed after [prev] first, then the corpus bigrams. */
    fun next(prev: String, limit: Int = 5): List<String> {
        if (!ready || prev.isEmpty()) return emptyList()
        val out = ArrayList<String>(limit)
        val learned = learnedAfter(prev)
        for (w in learned) { if ((user[w] ?: 0) >= 0 && w !in out) out.add(w); if (out.size >= limit) return out }
        if (!bigramsReady) return out
        var r = bgRange(prev); if (r < 0 && prev.any { it.isUpperCase() }) r = bgRange(prev.lowercase())
        if (r >= 0) for (k in bgStart[r] until bgStart[r + 1]) {
            val w = bgNext[k]
            if ((user[w] ?: 0) >= 0 && w !in out) out.add(w)
            if (out.size >= limit) break
        }
        return out
    }

    private fun learnedAfter(prev: String): List<String> {
        if (userBg.isEmpty()) return emptyList()
        val pre = prev + "\u0001"
        return userBg.entries.filter { it.key.startsWith(pre) && it.value >= 2 }.sortedByDescending { it.value }.take(4).map { it.key.substring(pre.length) }
    }

    /** Corpus count of [w] after [prev] (0 when unknown). */
    fun bigramCount(prev: String, w: String): Int {
        if (!bigramsReady || prev.isEmpty()) return 0
        val r = bgRange(prev); if (r < 0) return 0
        for (k in bgStart[r] until bgStart[r + 1]) if (bgNext[k] == w) return bgCount[k]
        return 0
    }

    fun learnedPair(prev: String, w: String): Int = userBg[prev + "\u0001" + w] ?: 0

    /** Next-word bonus for ranking [w] after [prev]. */
    fun context(prev: String, w: String): Float =
        if (prev.isEmpty()) 0f else Suggest.contextBonus(bigramCount(prev, w), learnedPair(prev, w))

    /** The words the user typed most, for voice-recognition vocabulary hints. */
    /** v3.12: the [n] most frequent dictionary words (voice recognizer hints), computed once. */
    private var topCache: List<String>? = null
    fun topWords(n: Int): List<String> {
        if (!ready) return emptyList()
        topCache?.let { if (it.size >= n) return it.take(n) }
        val top = TopK(n)
        for (i in words.indices) top.offer(i, freq[i], 0f)
        val l = top.result(words).map { it.word }
        topCache = l
        return l
    }

    fun topUser(n: Int): List<String> = user.entries.filter { it.value >= 2 }.sortedByDescending { it.value }.take(n).map { it.key }

    // ---------------- user learning ----------------
    fun learn(w: String, prev: String = "") {
        // while the word list is still loading, load() iterates `user`; changing it then would break loading
        if (!ready || w.length < 2 || w.length > 30) return
        user[w] = maxOf(user[w] ?: 0, 0) + 1; userDirty = true
        if (prev.length in 1..30 && prev != w) {
            val k = prev + "\u0001" + w
            userBg[k] = (userBg[k] ?: 0) + 1; bgDirty = true
            if (userBg.size > 4000) { // drop the rarest pairs
                val drop = userBg.entries.sortedBy { it.value }.take(800).map { it.key }
                drop.forEach { userBg.remove(it) }
            }
        }
        dropCache()
    }

    private fun loadUser() {
        val f = File(dir, userFile)
        if (f.exists()) f.forEachLine { val t = it.indexOf('\t'); if (t > 0) user[it.substring(0, t)] = it.substring(t + 1).trim().toIntOrNull() ?: 1 }
        val g = File(dir, bgFile)
        if (g.exists()) g.forEachLine { val t = it.lastIndexOf('\t'); if (t > 0) userBg[it.substring(0, t).replace('\t', '\u0001')] = it.substring(t + 1).trim().toIntOrNull() ?: 1 }
    }

    fun saveUser() {
        try {
            if (userDirty) { File(dir, userFile).writeText(user.entries.joinToString("\n") { "${it.key}\t${it.value}" }); userDirty = false }
            if (bgDirty) { File(dir, bgFile).writeText(userBg.entries.joinToString("\n") { "${it.key.replace('\u0001', '\t')}\t${it.value}" }); bgDirty = false }
        } catch (_: Exception) {}
    }

    fun reloadUser() { user.clear(); userBg.clear(); loadUser(); userDirty = false; bgDirty = false; dropCache() }
    fun clearUser() { user.clear(); userBg.clear(); userDirty = true; bgDirty = true; saveUser(); dropCache() }

    /** Fixed-size best-K by score (no list of every match, no full sort). */
    private class TopK(val k: Int) {
        val idx = IntArray(k); val sc = FloatArray(k); val ds = FloatArray(k); var n = 0
        fun offer(i: Int, s: Float, d: Float) {
            if (n == k && s <= sc[n - 1]) return
            var p = if (n < k) n++ else k - 1
            while (p > 0 && sc[p - 1] < s) { idx[p] = idx[p - 1]; sc[p] = sc[p - 1]; ds[p] = ds[p - 1]; p-- }
            idx[p] = i; sc[p] = s; ds[p] = d
        }
        fun result(words: Array<String>): List<Candidate> = List(n) { Candidate(words[idx[it]], sc[it], ds[it]) }
    }

    companion object {
        /** Base score of a learned word that is not in the shipped list (an average word, before the learning boost). */
        const val USER_BASE = 5f

        /** Parses a plain decimal number in s[from, to) without allocating; NaN when it isn't one. */
        fun parseNum(s: String, from: Int, to: Int): Float {
            var i = from; var neg = false
            if (i < to && (s[i] == '-' || s[i] == '+')) { neg = s[i] == '-'; i++ }
            if (i >= to) return Float.NaN
            var v = 0.0; var any = false
            while (i < to && s[i] in '0'..'9') { v = v * 10 + (s[i] - '0'); i++; any = true }
            if (i < to && s[i] == '.') {
                i++; var scale = 0.1
                while (i < to && s[i] in '0'..'9') { v += (s[i] - '0') * scale; scale /= 10; i++; any = true }
            }
            if (!any || i != to) return Float.NaN
            return (if (neg) -v else v).toFloat()
        }

        /** Stable bottom-up merge sort of an index array with a primitive comparator (no boxing). */
        inline fun sortIdx(a: IntArray, cmp: (Int, Int) -> Int) {
            val n = a.size; if (n < 2) return
            var src = a; var dst = IntArray(n)
            // insertion-sort runs of 16 first
            var s = 0
            while (s < n) {
                val e = minOf(s + 16, n)
                for (i in s + 1 until e) { val x = src[i]; var j = i - 1; while (j >= s && cmp(src[j], x) > 0) { src[j + 1] = src[j]; j-- }; src[j + 1] = x }
                s = e
            }
            var width = 16
            while (width < n) {
                var lo = 0
                while (lo < n) {
                    val mid = minOf(lo + width, n); val hi = minOf(lo + 2 * width, n)
                    var i = lo; var j = mid; var k = lo
                    if (mid >= hi || cmp(src[mid - 1], src[mid]) <= 0) { System.arraycopy(src, lo, dst, lo, hi - lo) }
                    else {
                        while (i < mid && j < hi) dst[k++] = if (cmp(src[j], src[i]) < 0) src[j++] else src[i++]
                        while (i < mid) dst[k++] = src[i++]
                        while (j < hi) dst[k++] = src[j++]
                    }
                    lo = hi
                }
                val t = src; src = dst; dst = t; width *= 2
            }
            if (src !== a) System.arraycopy(src, 0, a, 0, n)
        }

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

/** Remembers which Bangla word the user picked for a given Roman spelling. */
class PhoneticMemory(private val ctx: Context) {
    private val map = HashMap<String, String>()
    private var dirty = false
    fun load() { val f = File(ctx.filesDir, "phonetic_memory.txt"); if (f.exists()) f.forEachLine { val p = it.split('\t'); if (p.size == 2) map[p[0]] = p[1] } }
    fun get(roman: String) = map[roman.lowercase()]
    fun put(roman: String, word: String) { if (roman.length in 1..30) { map[roman.lowercase()] = word; dirty = true } }
    fun save() { if (!dirty) return; try { File(ctx.filesDir, "phonetic_memory.txt").writeText(map.entries.joinToString("\n") { "${it.key}\t${it.value}" }); dirty = false } catch (_: Exception) {} }
    fun clear() { map.clear(); dirty = true; save() }
    fun reload() { map.clear(); load(); dirty = false }
    fun forgetWord(w: String) { if (map.values.remove(w)) dirty = true }
}
