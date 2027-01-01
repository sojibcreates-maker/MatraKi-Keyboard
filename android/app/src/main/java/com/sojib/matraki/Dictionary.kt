package com.sojib.matraki

import android.content.Context
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ln

class Candidate(val word: String, val score: Float, val dist: Float = 0f, val isRaw: Boolean = false)

/**
 * Word list with prefix search, typo matches, phonetic lookup, next-word bigrams and a learning user dictionary.
 * v3.11: compact primitive arrays, binary-search lookups, LRU caches of the top candidates per prefix,
 * proximity-weighted corrections with a character-set pre-filter, compact sorted bigrams and learned word pairs.
 * v3.13: `*.bin` assets (see [DictBin]) are memory-mapped instead of parsed: no text parsing, sorting or
 * transliteration at start-up, strings compared inside the mapped file, only used words become Strings.
 * The `.txt` path is kept for the generator and the tests. The learned maps are concurrent: suggestions are
 * computed on a background thread while the IME thread learns.
 * Loaded on a background thread; every lookup returns empty until [ready].
 */
class WordDict(private val open: (String) -> InputStream, private val dir: File, private val asset: String, private val bigramAsset: String,
               private val logScale: Boolean, private val phonetic: Boolean, private val userFile: String,
               private val mapper: (String) -> ByteBuffer = { DictBin.readDirect(open(it)) }) {
    constructor(ctx: Context, asset: String, bigramAsset: String, logScale: Boolean, phonetic: Boolean, userFile: String) :
        this({ name: String -> ctx.assets.open(name) }, ctx.filesDir, asset, bigramAsset, logScale, phonetic, userFile, { DictBin.mapAsset(ctx, it) })

    @Volatile var ready = false
    @Volatile var bigramsReady = false
    private var words: Strs = Strs.EMPTY
    private var freq: FloatArray = FloatArray(0)
    private var masks: IntArray = IntArray(0)
    private var byWord: IntArray = IntArray(0)      // indices sorted by word, then freq desc
    private var keys: Strs = Strs.EMPTY             // phonetic keys
    private var sigs: Strs = Strs.EMPTY
    private var byKey: IntArray = IntArray(0)       // indices sorted by key, then freq desc
    // bigrams: unique first words (sorted) → [bgStart[i], bgStart[i+1]) in bgNext/bgCount, best first
    private var bgFirst: Strs = Strs.EMPTY
    private var bgStart: IntArray = IntArray(1)
    private var bgNext: Strs = Strs.EMPTY
    private var bgCount: IntArray = IntArray(0)
    val user: MutableMap<String, Int> = ConcurrentHashMap()
    private val userBg: MutableMap<String, Int> = ConcurrentHashMap()     // "prev\u0001next" → times typed
    @Volatile private var userDirty = false
    @Volatile private var bgDirty = false
    private val bgFile get() = userFile.removeSuffix(".txt") + "_bg.txt"
    /**
     * v4.3 time decay: the day (days since 1970) each learned word was last typed, in its own side file
     * (user_xx_seen.txt) so the word file's format is unchanged (older versions and backups read it as before).
     * Words learned before v4.3 get today's date the first time they are loaded, so nothing fades at once. Nothing is
     * ever deleted by the decay: a word unused for months only ranks lower, and typing it again brings it back.
     */
    private val seen: MutableMap<String, Int> = ConcurrentHashMap()
    @Volatile private var seenDirty = false
    private val seenFile get() = userFile.removeSuffix(".txt") + "_seen.txt"
    /** Today as days since 1970 (a test can set the clock). */
    var today: () -> Int = { (System.currentTimeMillis() / 86_400_000L).toInt() }
    var loadMs = 0L; private set
    var bigramMs = 0L; private set
    val size: Int get() = freq.size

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

    /** v3.13 onTrimMemory: drops the lookup caches and every decoded string (they come back from the mapped file). */
    fun trimMemory() { dropCache(); words.trim(); sigs.trim(); keys.trim(); bgFirst.trim(); bgNext.trim(); topCache = null }

    /** Words (and, unless [bigramsToo] is false, the bigrams; then call [loadBigrams] later). */
    fun load(bigramsToo: Boolean = true) {
        val t0 = System.nanoTime()
        try {
            if (asset.endsWith(".bin")) loadBin() else loadText()
            loadMs = (System.nanoTime() - t0) / 1_000_000
            ready = true
        } catch (e: Exception) { ready = freq.isNotEmpty() }
        if (bigramsToo) loadBigrams()
    }

    private fun loadText() {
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
                sigs = Strs.of(sg); keys = Strs.of(ks); byKey = bk
            }
            words = Strs.of(wArr); freq = fArr; byWord = byW
    }

    /** v3.13: the memory-mapped binary list (see [DictBin]); learned words not in it are appended in memory. */
    private fun loadBin() {
        val b = mapper(asset)
        require(b.getInt(0) == DictBin.WORDS_MAGIC && b.getInt(4) == DictBin.VERSION) { "bad dictionary" }
        val n = b.getInt(8); val ph = b.getInt(12) and 1 != 0
        val wb = b.getInt(16); val kb = b.getInt(20); val ne = b.getInt(24); val eb = b.getInt(28)
        var p = 32
        val fr = DictBin.floatArray(b, p, n); p += 4 * n
        val mk = DictBin.intArray(b, p, n); p += 4 * n
        val bw = DictBin.intArray(b, p, n); p += 4 * n
        var bk = IntArray(0); var excIdx = IntArray(0)
        if (ph) { bk = DictBin.intArray(b, p, n); p += 4 * n; excIdx = DictBin.intArray(b, p, ne); p += 4 * ne }
        val wOff = DictBin.offsets(b, p, n); p += n
        var kOff = IntArray(1); var eOff = IntArray(1)
        if (ph) { kOff = DictBin.offsets(b, p, n); p += n; eOff = DictBin.offsets(b, p, ne); p += ne }
        val wp = StrPool(wOff, DictBin.bytes(b, p, wb)); p += wb
        var kp: StrPool? = null; var ep: StrPool? = null
        if (ph) { kp = StrPool(kOff, DictBin.bytes(b, p, kb)); p += kb; ep = StrPool(eOff, DictBin.bytes(b, p, eb)) }
        loadUser()
        val extra = ArrayList<String>()
        for ((w, u) in user) if (u > 0) {
            var lo = 0; var hi = n - 1; var found = false
            while (lo <= hi) { val mid = (lo + hi) ushr 1; val c = wp.cmp(bw[mid], w); if (c < 0) lo = mid + 1 else if (c > 0) hi = mid - 1 else { found = true; break } }
            if (!found) extra.add(w)
        }
        val tot = n + extra.size
        val wm = arrayOfNulls<String>(tot); for (i in extra.indices) wm[n + i] = extra[i]
        val fArr = if (extra.isEmpty()) fr else fr.copyOf(tot).also { for (i in n until tot) it[i] = USER_BASE }
        val ws = Strs(wp, wm)
        masks = if (extra.isEmpty()) mk else mk.copyOf(tot).also { for (i in n until tot) it[i] = Qwerty.mask(wm[i]!!) }
        val byW = if (extra.isEmpty()) bw else mergeTail(bw, n, tot) { a, c -> val x = ws.cmp(a, ws[c]); if (x != 0) x else fArr[c].compareTo(fArr[a]) }
        if (ph) {
            val sm = arrayOfNulls<String>(tot); val km = arrayOfNulls<String>(tot)
            for (i in n until tot) { val sg = Phonetic.signature(wm[i]!!); sm[i] = sg; km[i] = Phonetic.keyOf(sg) }
            val exc = HashMap<Int, Int>(ne * 2 + 1); for (i in 0 until ne) exc[excIdx[i]] = i
            val ks = Strs(kp, km)
            val epool = ep!!
            // signatures are computed on first use (a few stored exceptions differ from Phonetic.signature)
            sigs = Strs(null, sm, null, { i -> exc[i]?.let { epool.get(it) } ?: Phonetic.signature(ws[i]) }, n); keys = ks
            byKey = if (extra.isEmpty()) bk else mergeTail(bk, n, tot) { a, c -> val x = ks.cmp(a, ks[c]); if (x != 0) x else fArr[c].compareTo(fArr[a]) }
        }
        words = ws; freq = fArr; byWord = byW
    }

    /**
     * [sorted] (a stable order of indices 0 until n) plus the tail indices n until tot, merged into the order a
     * stable sort of all of them would give. [cmp] compares index a with index b (same contract as a comparator).
     */
    private inline fun mergeTail(sorted: IntArray, n: Int, tot: Int, crossinline cmp: (Int, Int) -> Int): IntArray {
        val tail = IntArray(tot - n) { n + it }
        sortIdx(tail) { a, b -> cmp(a, b) }
        val out = IntArray(tot); var i = 0; var j = 0; var k = 0
        while (i < n && j < tail.size) out[k++] = if (cmp(tail[j], sorted[i]) < 0) tail[j++] else sorted[i++]
        while (i < n) out[k++] = sorted[i++]
        while (j < tail.size) out[k++] = tail[j++]
        return out
    }

    fun loadBigrams() {
        val t0 = System.nanoTime()
        try {
            if (bigramAsset.endsWith(".bin")) loadBigramsBin() else loadBigramsText()
            bigramMs = (System.nanoTime() - t0) / 1_000_000
            bigramsReady = true
        } catch (_: Exception) {}
    }

    private fun loadBigramsBin() {
        val b = mapper(bigramAsset)
        require(b.getInt(0) == DictBin.BIGRAM_MAGIC && b.getInt(4) == DictBin.VERSION) { "bad bigrams" }
        val ns = b.getInt(8); val nf = b.getInt(12); val np = b.getInt(16); val nb = b.getInt(20)
        var p = 32
        val first = DictBin.intArray(b, p, nf); p += 4 * nf
        val start = DictBin.intArray(b, p, nf + 1); p += 4 * (nf + 1)
        val next = DictBin.intArray(b, p, np); p += 4 * np
        val cnt = DictBin.intArray(b, p, np); p += 4 * np
        val off = DictBin.offsets(b, p, ns); p += ns
        val pool = StrPool(off, DictBin.bytes(b, p, nb))
        val memo = arrayOfNulls<String>(ns)
        bgNext = Strs(pool, memo, next); bgCount = cnt; bgStart = start; bgFirst = Strs(pool, memo, first)
    }

    private fun loadBigramsText() {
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
            bgNext = Strs.of(outN.copyOf(m) as Array<String>)
            bgCount = outC.copyOf(m)
            bgStart = IntArray(starts.size) { starts[it] }
            bgFirst = Strs.of(keepF.toTypedArray())
    }

    /**
     * Generator (test DictBinGen): writes this text-loaded dictionary as `*.bin`. Bigrams keep the loader's best 24
     * per first word; pairs seen fewer than [bigramFloor] times are dropped unless they are among a word's best
     * [keepTop] (v3.13 pruning: rare pairs barely move the ranking).
     */
    internal fun exportBin(wordsOut: File, bigramOut: File?, bigramFloor: Int = 0, keepTop: Int = 3) {
        check(ready && !asset.endsWith(".bin") && user.isEmpty())
        val n = freq.size
        DictBin.writeWords(wordsOut, List(n) { words[it] }, freq, masks, byWord,
            if (phonetic) List(n) { sigs[it] } else null, if (phonetic) List(n) { keys[it] } else null, if (phonetic) byKey else null)
        if (bigramOut != null) {
            check(bigramsReady)
            val fs = ArrayList<String>(); val st = ArrayList<Int>(); val nx = ArrayList<String>(); val ct = ArrayList<Int>()
            for (r in 0 until bgFirst.size) {
                val s0 = nx.size
                for (k in bgStart[r] until bgStart[r + 1]) if (k - bgStart[r] < keepTop || bgCount[k] >= bigramFloor) { nx.add(bgNext[k]); ct.add(bgCount[k]) }
                if (nx.size > s0) { fs.add(bgFirst[r]); st.add(s0) }
            }
            st.add(nx.size)
            DictBin.writeBigrams(bigramOut, fs, st.toIntArray(), nx, ct.toIntArray())
        }
    }

    private fun findWord(w: String): Int {
        var lo = 0; var hi = byWord.size - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1; val c = words.cmp(byWord[mid], w)
            if (c < 0) lo = mid + 1 else if (c > 0) hi = mid - 1 else return byWord[mid]
        }
        return -1
    }

    fun contains(w: String) = findWord(w) >= 0 || (user[w] ?: 0) > 0
    private fun f(i: Int): Float { val u = user; return if (u.isEmpty()) freq[i] else freq[i] + userBoost(words[i]) }
    private fun userBoost(w: String): Float {
        val u = user[w] ?: return 0f; if (u < 0) return -60f; if (u == 0) return 0f
        val d = seen[w]
        return (2.5f + ln(u.toFloat()) * 1.5f) * (if (d == null) 1f else UserDecay.factor(today() - d))
    }
    fun forget(w: String) {
        if (!ready) return
        user[w] = -1; userDirty = true
        if (userBg.keys.removeAll { it.endsWith("\u0001" + w) || it.startsWith(w + "\u0001") }) bgDirty = true
        dropCache()
    }
    fun freqOf(w: String): Float { val i = findWord(w); if (i < 0) { val u = user[w] ?: return -1f; return if (u > 0) USER_BASE + userBoost(w) else -1f }; return f(i) }
    /** True when the user taught this word (typed it before), so a long-press can remove it. */
    fun isLearned(w: String) = (user[w] ?: 0) > 0

    /** First position in [arr] whose entry does not compare below the key ([cmp] < 0 means "below"). */
    private inline fun lowerBound(arr: IntArray, cmp: (Int) -> Int): Int {
        var lo = 0; var hi = arr.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (cmp(arr[mid]) < 0) lo = mid + 1 else hi = mid }
        return lo
    }

    /** Completions of a typed prefix (direct script: English / Probhat). Top [limit] by score, cached per prefix. */
    fun complete(prefix: String, limit: Int = 6, caseFold: Boolean = false): List<Candidate> {
        if (!ready || prefix.isEmpty()) return emptyList()
        val p = if (caseFold) prefix.lowercase() else prefix
        val all = cached("c\u0000$p") {
            val top = TopK(16)
            var i = lowerBound(byWord) { words.cmp(it, p) }
            // a one-letter prefix block is big (ক ~11.5k words, স ~14.5k, s ~6.8k) and alphabetical order puts
            // কি/কে/কেমন and such/sure/system thousands of entries in, so short prefixes scan their whole block;
            // the result is cached per prefix, and the freq pre-filter below keeps the scan cheap
            val cap = if (p.length == 1) 16000 else if (p.length == 2) 8000 else 4000
            var scanned = 0
            while (i < byWord.size && scanned < cap) {
                val idx = byWord[i]
                if (!words.startsWith(idx, p)) break
                val wl = words.len(idx)
                val bonus = if (wl == p.length) 3f else -0.15f * (wl - p.length).coerceAtMost(8)
                val base = freq[idx] + bonus
                // f() decodes the word and looks up the learned boost; only pay that when the word could
                // plausibly enter the top 16 (a learned boost is at most ~14 for any realistic count)
                if (user.isEmpty()) top.offer(idx, base, 0f)
                else if (base + 24f > top.worst) top.offer(idx, f(idx) + bonus, 0f) // headroom above max realistic userBoost
                i++; scanned++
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
        return cached("x\u0000$t\u0000$limit\u0000$scan") {
            val maxC = Qwerty.maxSuggestCost(t.length)
            val maxLen = if (t.length <= 4) 1 else 2
            val tm = Qwerty.mask(t)
            val maxBits = if (t.length <= 4) 3 else 5
            val top = TopK(limit)
            val end = minOf(words.size, scan)
            for (i in 0 until end) {
                if (Integer.bitCount(masks[i] xor tm) > maxBits) continue
                val dl = words.len(i) - t.length
                if (dl > maxLen || dl < -maxLen) continue
                val w = words[i]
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
        var i = lowerBound(byKey) { keys.cmp(it, key) }
        var c = 0
        while (i < byKey.size && c < 400) {
            val idx = byKey[i]; if (!keys.eq(idx, key)) break
            val d = Phonetic.distance(sig, sigs[idx])
            if (d <= 2.2f) out.add(Candidate(words[idx], f(idx) - d * 3.2f, d))
            i++; c++
        }
        // completions: longer keys starting with this key
        if (key.length >= 2) {
            var scanned = 0; val comp = TopK(5)
            while (i < byKey.size && scanned < 3000) {
                val idx = byKey[i]; if (!keys.startsWith(idx, key)) break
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
            val mid = (lo + hi) ushr 1; val c = bgFirst.cmp(mid, prev)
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
        for (k in bgStart[r] until bgStart[r + 1]) if (bgNext.eq(k, w)) return bgCount[k]
        return 0
    }

    fun learnedPair(prev: String, w: String): Int = userBg[prev + "\u0001" + w] ?: 0

    /** Next-word bonus for ranking [w] after [prev]. */
    fun context(prev: String, w: String): Float =
        if (prev.isEmpty()) 0f else Suggest.contextBonus(bigramCount(prev, w), learnedPair(prev, w))

    /** v3.12: the [n] most frequent dictionary words (voice recognizer hints), computed once. */
    @Volatile private var topCache: List<String>? = null
    fun topWords(n: Int): List<String> {
        if (!ready) return emptyList()
        topCache?.let { if (it.size >= n) return it.take(n) }
        val top = TopK(n)
        for (i in 0 until freq.size) top.offer(i, freq[i], 0f)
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
        val t = today(); if (seen[w] != t) { seen[w] = t; seenDirty = true }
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

    /** True when learned words are waiting to be written (v3.13 debounced save). */
    val dirty: Boolean get() = userDirty || bgDirty || seenDirty

    private fun loadUser() {
        val f = File(dir, userFile)
        if (f.exists()) f.forEachLine { val t = it.indexOf('\t'); if (t > 0) user[it.substring(0, t)] = it.substring(t + 1).trim().toIntOrNull() ?: 1 }
        // v4.3: last-typed days; learned words without one (from before v4.3, or a restored backup) start today
        val sf = File(dir, seenFile)
        if (sf.exists()) sf.forEachLine { val t = it.lastIndexOf('\t'); if (t > 0) it.substring(t + 1).trim().toIntOrNull()?.let { d -> seen[it.substring(0, t)] = d } }
        val now = today()
        for ((w, u) in user) if (u > 0 && seen[w] == null) { seen[w] = now; seenDirty = true }
        val g = File(dir, bgFile)
        if (g.exists()) g.forEachLine { val t = it.lastIndexOf('\t'); if (t > 0) userBg[it.substring(0, t).replace('\t', '\u0001')] = it.substring(t + 1).trim().toIntOrNull() ?: 1 }
    }

    /** Writes the learned words (atomically: temp file + rename), only when something changed. */
    @Synchronized fun saveUser() {
        val u = userDirty; val b = bgDirty; val s = seenDirty
        if (!u && !b && !s) return
        // cleared before the snapshot so a word learned during the write sets the flag again and is not lost;
        // restored below when the write itself fails, so a failed save is retried instead of silently dropped
        userDirty = false; bgDirty = false; seenDirty = false
        try {
            if (u) writeAtomic(File(dir, userFile), user.entries.joinToString("\n") { "${it.key}\t${it.value}" })
            if (b) writeAtomic(File(dir, bgFile), userBg.entries.joinToString("\n") { "${it.key.replace('\u0001', '\t')}\t${it.value}" })
            if (s) writeAtomic(File(dir, seenFile), seen.entries.filter { (user[it.key] ?: 0) > 0 }.joinToString("\n") { "${it.key}\t${it.value}" })
        } catch (_: Exception) {
            if (u) userDirty = true; if (b) bgDirty = true; if (s) seenDirty = true
        }
    }

    @Synchronized fun reloadUser() {
        userDirty = false; bgDirty = false; seenDirty = false
        user.clear(); userBg.clear(); seen.clear(); loadUser(); dropCache()
    }
    fun clearUser() { user.clear(); userBg.clear(); seen.clear(); userDirty = true; bgDirty = true; seenDirty = true; saveUser(); dropCache() }

    /** Fixed-size best-K by score (no list of every match, no full sort). */
    private class TopK(val k: Int) {
        val idx = IntArray(k); val sc = FloatArray(k); val ds = FloatArray(k); var n = 0
        /** The score a new entry must beat (negative infinity while the list is not full yet). */
        val worst: Float get() = if (n < k) Float.NEGATIVE_INFINITY else sc[n - 1]
        fun offer(i: Int, s: Float, d: Float) {
            if (n == k && s <= sc[n - 1]) return
            var p = if (n < k) n++ else k - 1
            while (p > 0 && sc[p - 1] < s) { idx[p] = idx[p - 1]; sc[p] = sc[p - 1]; ds[p] = ds[p - 1]; p-- }
            idx[p] = i; sc[p] = s; ds[p] = d
        }
        fun result(words: Strs): List<Candidate> = List(n) { Candidate(words[idx[it]], sc[it], ds[it]) }
    }

    companion object {
        /** Writes [text] to [f] through a temp file and a rename, so a crash never leaves half a file. */
        fun writeAtomic(f: File, text: String) {
            // a unique temp name: two writers (IME save, Settings restore) must never share one temp file
            val tmp = File(f.parentFile, f.name + ".tmp" + System.nanoTime())
            try {
                tmp.writeText(text)
                if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) f.writeText(text) }
            } finally { tmp.delete() }
        }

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
    private val map: MutableMap<String, String> = ConcurrentHashMap()
    @Volatile private var dirty = false
    val isDirty get() = dirty
    fun load() { val f = File(ctx.filesDir, "phonetic_memory.txt"); if (f.exists()) f.forEachLine { val p = it.split('\t'); if (p.size == 2) map[p[0]] = p[1] } }
    fun get(roman: String) = map[roman.lowercase()]
    /** v4.3: remembered Roman spellings that start with [p] (for «স্মার্ট টাচ»). */
    fun withPrefix(p: String, limit: Int): List<String> { val out = ArrayList<String>(); for (k in map.keys) { if (k.length > p.length && k.startsWith(p)) { out.add(k); if (out.size >= limit) break } }; return out }
    fun put(roman: String, word: String) { if (roman.length in 1..30) { map[roman.lowercase()] = word; dirty = true } }
    @Synchronized fun save() {
        if (!dirty) return
        dirty = false // before the snapshot, so a spelling learned during the write is not lost
        try { WordDict.writeAtomic(File(ctx.filesDir, "phonetic_memory.txt"), map.entries.joinToString("\n") { "${it.key}\t${it.value}" }) }
        catch (_: Exception) { dirty = true } // a failed write is retried, not silently dropped
    }
    fun clear() { map.clear(); dirty = true; save() }
    @Synchronized fun reload() { dirty = false; map.clear(); load() }
    /** Forgets every Roman spelling that picked [w], not just the first one found. */
    fun forgetWord(w: String) { if (map.values.removeAll { it == w }) dirty = true }
}

/**
 * v4.3 learned-word time decay: how much of a learned word's ranking boost is kept after [idleDays] without typing
 * it. Full for a month, then halving every 90 days, never below 35 % (an old favourite still beats a random word).
 */
object UserDecay {
    fun factor(idleDays: Int): Float {
        if (idleDays <= 30) return 1f
        val f = Math.pow(0.5, (idleDays - 30) / 90.0).toFloat()
        return maxOf(0.35f, f)
    }
}
