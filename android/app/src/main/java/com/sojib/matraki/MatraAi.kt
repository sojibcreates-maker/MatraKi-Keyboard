package com.sojib.matraki

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max

/**
 * v3.13 «মাত্রাকি এআই»: a tiny on-device language model over small subword tokens (SentencePiece BPE, 6000 pieces).
 * Everything runs on the phone, offline: no network, no native code. See ai/MODEL.md for data, training and eval.
 *
 * Model: embedding 6000×256 (tied output) → GRU(256→384) → linear 384→256 → logits; int8 weights with one float
 * scale per row (asset matraki_lm.lm, ~9.6 MB, stored uncompressed and memory-mapped, then copied to ByteArrays).
 */

/** SentencePiece-compatible BPE encoder: words are split on spaces, each gets the ▁ prefix, then the highest-scoring merges win. */
class MtkTokenizer(val pieces: Array<String>, private val scores: FloatArray, private val types: ByteArray, val unk: Int) {
    private val ids = HashMap<String, Int>(pieces.size * 2).also { m -> for (i in pieces.indices) if (types[i].toInt() == 0) m[pieces[i]] = i }
    /** Pieces that begin a word (▁…) and contain a letter: the candidates for a next word. */
    val wordStart = BooleanArray(pieces.size) { i -> types[i].toInt() == 0 && pieces[i].length > 1 && pieces[i][0] == WB && pieces[i].drop(1).any { it.isLetter() } }
    val startsWithWb = BooleanArray(pieces.size) { i -> types[i].toInt() == 0 && pieces[i].isNotEmpty() && pieces[i][0] == WB }
    /** Pieces that continue a word with letters (no ▁): what a word can grow by. */
    val isCont = BooleanArray(pieces.size) { i -> types[i].toInt() == 0 && pieces[i].isNotEmpty() && pieces[i][0] != WB && pieces[i].any { it.isLetter() || it.code in 0x0981..0x09FF } }
    /** Tokens that mean "the word ended": a new word's piece or end of sentence. */
    val boundary: IntArray = pieces.indices.filter { (types[it].toInt() == 0 && pieces[it].isNotEmpty() && pieces[it][0] == WB) || pieces[it] == "</s>" }.toIntArray()
    private val cache = object : LinkedHashMap<String, IntArray>(256, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, IntArray>?) = size > 3000
    }

    fun id(piece: String) = ids[piece] ?: -1

    /** Tokens of one word (no spaces), with the word-boundary prefix. */
    fun word(w: String): IntArray {
        synchronized(cache) { cache[w]?.let { return it } }
        val r = encodeWord(WB + w)
        synchronized(cache) { cache[w] = r }
        return r
    }

    fun encode(text: String): IntArray {
        val out = ArrayList<Int>()
        for (w in text.split(' ', '\n', '\t')) if (w.isNotEmpty()) for (t in word(w)) out.add(t)
        return out.toIntArray()
    }

    private fun encodeWord(w: String): IntArray {
        val sym = ArrayList<String>(w.length)
        var i = 0
        while (i < w.length) { val n = Character.charCount(w.codePointAt(i)); sym.add(w.substring(i, i + n)); i += n }
        while (sym.size > 1) {
            var best = -1; var bestScore = Float.NEGATIVE_INFINITY
            for (k in 0 until sym.size - 1) {
                val id = ids[sym[k] + sym[k + 1]] ?: continue
                if (scores[id] > bestScore) { bestScore = scores[id]; best = k }
            }
            if (best < 0) break
            sym[best] = sym[best] + sym[best + 1]; sym.removeAt(best + 1)
        }
        // SentencePiece keeps a lone ▁ as its own piece; unknown symbols become <unk> (runs of them collapse to one)
        val out = ArrayList<Int>(sym.size)
        for (s in sym) { val id = ids[s] ?: unk; if (!(id == unk && out.isNotEmpty() && out.last() == unk)) out.add(id) }
        return out.toIntArray()
    }

    fun decode(toks: IntArray): String {
        val sb = StringBuilder(); for (t in toks) if (types[t].toInt() == 0) sb.append(pieces[t])
        return sb.toString().replace(WB, ' ').trim()
    }

    companion object { const val WB = '\u2581' }
}

/** The int8 GRU language model. Not thread-safe: MatraAi uses it from one worker thread at a time. */
class TinyLm(b: ByteBuffer) {
    val V: Int; val E: Int; val H: Int
    val tok: MtkTokenizer
    val bos: Int; val eos: Int
    private val sEmb: FloatArray; private val sIh: FloatArray; private val sHh: FloatArray
    private val bIh: FloatArray; private val bHh: FloatArray; private val sP: FloatArray; private val bP: FloatArray; private val bOut: FloatArray
    private val qEmb: ByteArray; private val qIh: ByteArray; private val qHh: ByteArray; private val qP: ByteArray
    // scratch (no allocation per step)
    private val x: FloatArray; private val gi: FloatArray; private val gh: FloatArray; private val y: FloatArray

    init {
        b.order(ByteOrder.LITTLE_ENDIAN)
        require(b.getInt(0) == MAGIC && b.getInt(4) == 1) { "bad model" }
        V = b.getInt(8); E = b.getInt(12); H = b.getInt(16)
        val pb = b.getInt(20); val unk = b.getInt(24); bos = b.getInt(28); eos = b.getInt(32)
        var p = 64
        val off = IntArray(V + 1) { b.getInt(p + 4 * it) }; p += 4 * (V + 1)
        val scores = FloatArray(V) { b.getFloat(p + 4 * it) }; p += 4 * V
        val types = ByteArray(V) { b.get(p + it) }; p += V
        val raw = ByteArray(pb); b.position(p); b.get(raw); p += pb
        p += ((4 - (V + pb) % 4) % 4)
        val pieces = Array(V) { String(raw, off[it], off[it + 1] - off[it], Charsets.UTF_8) }
        tok = MtkTokenizer(pieces, scores, types, unk)
        fun fl(n: Int): FloatArray { val a = FloatArray(n); for (i in 0 until n) a[i] = b.getFloat(p + 4 * i); p += 4 * n; return a }
        sEmb = fl(V); sIh = fl(3 * H); sHh = fl(3 * H); bIh = fl(3 * H); bHh = fl(3 * H); sP = fl(E); bP = fl(E); bOut = fl(V)
        fun i8(n: Int): ByteArray { val a = ByteArray(n); b.position(p); b.get(a); p += n; return a }
        qEmb = i8(V * E); qIh = i8(3 * H * E); qHh = i8(3 * H * H); qP = i8(E * H)
        x = FloatArray(E); gi = FloatArray(3 * H); gh = FloatArray(3 * H); y = FloatArray(E)
    }

    fun newState() = FloatArray(H)

    /** Feeds one token: h ← GRU(emb[t], h) (in place). */
    fun step(t: Int, h: FloatArray) {
        val s = sEmb[t]; val eb = t * E
        for (i in 0 until E) x[i] = qEmb[eb + i] * s
        matvec(qIh, sIh, bIh, x, E, gi, 3 * H)
        matvec(qHh, sHh, bHh, h, H, gh, 3 * H)
        for (i in 0 until H) {
            val r = sigmoid(gi[i] + gh[i]); val z = sigmoid(gi[H + i] + gh[H + i])
            val n = kotlin.math.tanh(gi[2 * H + i] + r * gh[2 * H + i])
            h[i] = (1 - z) * n + z * h[i]
        }
    }

    /** Log-probabilities of the next token after state [h], written into [out] (size V). */
    fun logProbs(h: FloatArray, out: FloatArray) {
        matvec(qP, sP, bP, h, H, y, E)
        var mx = Float.NEGATIVE_INFINITY
        for (v in 0 until V) {
            var acc = 0f; val base = v * E
            var i = 0
            while (i < E) { acc += qEmb[base + i] * y[i] + qEmb[base + i + 1] * y[i + 1] + qEmb[base + i + 2] * y[i + 2] + qEmb[base + i + 3] * y[i + 3]; i += 4 }
            val l = acc * sEmb[v] + bOut[v]; out[v] = l; if (l > mx) mx = l
        }
        var sum = 0.0
        for (v in 0 until V) sum += exp((out[v] - mx).toDouble())
        val lse = mx + ln(sum).toFloat()
        for (v in 0 until V) out[v] -= lse
    }

    private fun matvec(w: ByteArray, s: FloatArray, bias: FloatArray, v: FloatArray, cols: Int, out: FloatArray, rows: Int) {
        for (r in 0 until rows) {
            var acc = 0f; val base = r * cols
            var i = 0
            while (i < cols) { acc += w[base + i] * v[i] + w[base + i + 1] * v[i + 1] + w[base + i + 2] * v[i + 2] + w[base + i + 3] * v[i + 3]; i += 4 }
            out[r] = acc * s[r] + bias[r]
        }
    }

    private fun sigmoid(v: Float) = 1f / (1f + exp(-v))

    companion object { const val MAGIC = 0x4D4C4B4D }
}

/**
 * On-device personal learning in small-token units: counts of which token followed which in text the user
 * committed (never in password / incognito / no-suggestion fields), decayed over time, mixed into the model's
 * probabilities as a cache model: p' = (1-λ)·p_model + λ·p_user(·|previous token). Stored only in the app's own
 * files (ai_personal.txt, as piece strings so it survives model updates); included in the backup file.
 */
class AiPersonal(private val file: File?) {
    private val rows = HashMap<Int, HashMap<Int, Float>>()   // prev token → (next token → count)
    private val rowTotal = HashMap<Int, Float>()
    private var updates = 0
    @Volatile var dirty = false; private set
    val size: Int get() = synchronized(this) { rows.values.sumOf { it.size } }

    @Synchronized fun learn(toks: IntArray, prev: Int) {
        var p = prev
        for (t in toks) {
            if (p >= 0) {
                val r = rows.getOrPut(p) { HashMap() }
                r[t] = (r[t] ?: 0f) + 1f; rowTotal[p] = (rowTotal[p] ?: 0f) + 1f
            }
            p = t
        }
        dirty = true
        if (++updates % 400 == 0) decay()
        if (rows.size > 6000) decay()
    }

    /** Old habits fade: every 400 learned words all counts shrink by 10 %, tiny ones are dropped. */
    @Synchronized private fun decay() {
        val itR = rows.entries.iterator()
        while (itR.hasNext()) {
            val (p, r) = itR.next(); var tot = 0f
            val it = r.entries.iterator()
            while (it.hasNext()) { val e = it.next(); val v = e.value * 0.9f; if (v < 0.35f) it.remove() else { e.setValue(v); tot += v } }
            if (r.isEmpty()) { itR.remove(); rowTotal.remove(p) } else rowTotal[p] = tot
        }
    }

    /** Mixes the personal cache into [lp] (log-probabilities after token [prev]). */
    @Synchronized fun apply(prev: Int, lp: FloatArray) {
        val r = rows[prev] ?: return
        val tot = rowTotal[prev] ?: return
        if (tot <= 0f) return
        val lambda = 0.6f * tot / (tot + 3f)
        val keep = ln(1f - lambda)
        for (v in lp.indices) lp[v] += keep
        for ((t, c) in r) lp[t] = ln(exp(lp[t]) + lambda * c / tot)
    }

    @Synchronized fun clear() { rows.clear(); rowTotal.clear(); dirty = true; save(null) }

    @Synchronized fun save(tok: MtkTokenizer?) {
        val f = file ?: return
        if (!dirty) return
        try {
            if (rows.isEmpty()) { f.delete(); dirty = false; return }
            val t = tok ?: return
            val sb = StringBuilder("#matraki-ai 1\n")
            for ((p, r) in rows) for ((n, c) in r) sb.append(t.pieces[p]).append('\t').append(t.pieces[n]).append('\t').append("%.2f".format(java.util.Locale.US, c)).append('\n')
            WordDict.writeAtomic(f, sb.toString()); dirty = false
        } catch (_: Exception) {}
    }

    @Synchronized fun load(tok: MtkTokenizer) {
        rows.clear(); rowTotal.clear(); dirty = false; updates = 0
        val f = file ?: return
        if (!f.exists()) return
        try {
            f.forEachLine { l ->
                if (l.startsWith("#")) return@forEachLine
                val a = l.split('\t'); if (a.size != 3) return@forEachLine
                val p = tok.id(a[0]); val n = tok.id(a[1]); val c = a[2].toFloatOrNull() ?: return@forEachLine
                if (p < 0 || n < 0) return@forEachLine
                rows.getOrPut(p) { HashMap() }[n] = c; rowTotal[p] = (rowTotal[p] ?: 0f) + c
            }
        } catch (_: Exception) {}
    }
}

/**
 * Facade used by the keyboard. All model work runs on the caller's (background) thread under one lock; the
 * keyboard calls it from its suggestion worker and checks for staleness between steps.
 */
class MatraAi(private val load: () -> ByteBuffer, personalFile: File?) {
    @Volatile var lm: TinyLm? = null; private set
    val personal = AiPersonal(personalFile)
    @Volatile var enabled = true
    @Volatile var lastInferMs = 0f; private set
    @Volatile var avgStepMs = 0f; private set
    private val lock = Any()

    val ready get() = lm != null

    fun ensureLoaded(): Boolean {
        if (lm != null) return true
        synchronized(lock) {
            if (lm != null) return true
            return try { val m = TinyLm(load()); personal.load(m.tok); lm = m; true } catch (_: Throwable) { false }
        }
    }

    /** onTrimMemory: drops the weights (~9.6 MB) and every cached state; they come back on next use. */
    fun release() { synchronized(lock) { saveIfDirty(); lm = null; root = null; rootKey = null; nodes.clear(); ctxState = null; ctxToks = IntArray(0) } }

    fun saveIfDirty() { val m = lm ?: return; if (personal.dirty) personal.save(m.tok) }

    // ---------------------------------------------------------------- context state cache
    private class Node(val h: FloatArray, val lp: FloatArray)
    private var rootKey: String? = null
    private var root: Node? = null
    /** token path below the root → state + next-token log-probs (lives while the context stays the same) */
    private val nodes = object : LinkedHashMap<String, Node>(32, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Node>?) = size > 48
    }
    private var steps = 0; private var stepNs = 0L

    private fun timedLogProbs(m: TinyLm, h: FloatArray, prev: Int): FloatArray {
        val t0 = System.nanoTime()
        val lp = FloatArray(m.V); m.logProbs(h, lp)
        personal.apply(prev, lp)
        val dt = System.nanoTime() - t0; stepNs += dt; steps++
        if (steps >= 8) { avgStepMs = stepNs / 1e6f / steps; steps = 0; stepNs = 0 }
        return lp
    }

    /** Context words → state after them (sentence start = BOS). Incremental: a context that only grew by a word
     *  or two continues from the previous state instead of re-reading the sentence. */
    private var ctxToks = IntArray(0)
    private var ctxState: FloatArray? = null
    private fun rootFor(m: TinyLm, context: List<String>): Node {
        val key = context.joinToString(" ")
        val r = root
        if (r != null && key == rootKey) return r
        val toks = ArrayList<Int>(); toks.add(m.bos)
        for (w in context) for (t in m.tok.word(w)) toks.add(t)
        val old = ctxToks; val st = ctxState
        var same = 0
        if (st != null) while (same < old.size && same < toks.size && old[same] == toks[same]) same++
        val h: FloatArray
        if (st != null && same == old.size && same > 0) { h = st.copyOf(); for (i in same until toks.size) m.step(toks[i], h) }
        else { h = m.newState(); for (t in toks) m.step(t, h) }
        val arr = toks.toIntArray()
        ctxToks = arr; ctxState = h.copyOf()
        val last = arr.last()
        val n = Node(h, timedLogProbs(m, h, last))
        root = n; rootKey = key; nodes.clear(); lastTok = last
        return n
    }
    private var lastTok = 0

    private fun child(m: TinyLm, base: Node, path: IntArray, upto: Int): Node {
        if (upto == 0) return base
        val sb = StringBuilder(); for (i in 0 until upto) sb.append(path[i]).append(','); val key = sb.toString()
        nodes[key]?.let { return it }
        val parent = child(m, base, path, upto - 1)
        val h = parent.h.copyOf(); m.step(path[upto - 1], h)
        val n = Node(h, timedLogProbs(m, h, path[upto - 1]))
        nodes[key] = n
        return n
    }

    /**
     * Log-probability that the next word is exactly [w]: its pieces, then a word boundary. [budget] bounds the
     * model steps (cached nodes are free); beyond it the remaining pieces get a fixed penalty.
     */
    private fun wordLogProb(m: TinyLm, base: Node, w: String, budget: IntArray): Float {
        val toks = m.tok.word(w)
        if (toks.isEmpty()) return -30f
        var lp = 0f; var node = base
        for (i in toks.indices) {
            lp += node.lp[toks[i]]
            if (i == toks.size - 1) break
            val cached = hasChild(toks, i + 1)
            if (!cached && budget[0] <= 0) return lp - 2.5f * (toks.size - 1 - i)
            if (!cached) budget[0]--
            node = child(m, base, toks, i + 1)
        }
        // the word boundary after the last piece is not expanded (one model step less per word)
        return lp
    }

    private fun hasChild(path: IntArray, upto: Int): Boolean {
        val sb = StringBuilder(); for (i in 0 until upto) sb.append(path[i]).append(','); return nodes.containsKey(sb.toString())
    }

    private fun boundaryLp(m: TinyLm, lp: FloatArray): Float {
        var s = 0.0; for (v in m.tok.boundary) s += exp(lp[v].toDouble())
        return ln(s.coerceAtLeast(1e-9)).toFloat()
    }

    /**
     * v3.13 next-word prediction: the model's most likely next words after [context] (greedy piece extension),
     * plus [extra] candidates (e.g. the dictionary's bigrams) scored by the model. Returns words with log-prob,
     * best first. [stale] aborts early when a newer key arrived.
     */
    fun predictNext(context: List<String>, extra: List<String>, n: Int, stale: () -> Boolean): List<Pair<String, Float>> {
        if (!enabled || !ensureLoaded()) return emptyList()
        val m = lm ?: return emptyList()
        synchronized(lock) {
            val t0 = System.nanoTime()
            val base = rootFor(m, context)
            val out = HashMap<String, Float>()
            // top word-start pieces
            val top = topK(base.lp, 10) { m.tok.wordStart[it] }
            val budget = intArrayOf(6)
            for ((rank, t) in top.withIndex()) {
                if (stale()) return emptyList()
                var path = intArrayOf(t); var lp = base.lp[t]
                // extend with continuation pieces while one is more likely than a word boundary
                while (path.size < 4 && rank < 4 && budget[0] > 0) {
                    budget[0]--
                    val node = child(m, base, path, path.size)
                    var bestC = -1; var bestLp = Float.NEGATIVE_INFINITY
                    val cont = m.tok.isCont
                    for (v in 0 until m.V) { val p = node.lp[v]; if (p > bestLp && cont[v]) { bestLp = p; bestC = v } }
                    val bMass = exp(boundaryLp(m, node.lp).toDouble())
                    if (bestC < 0 || exp(bestLp.toDouble()) < bMass) break
                    path += bestC; lp += bestLp
                }
                val w = m.tok.decode(path)
                if (w.isNotEmpty() && w.none { it.isDigit() } && (w.length > 1 || w in ONE_LETTER)) out[w] = max(out[w] ?: Float.NEGATIVE_INFINITY, lp)
            }
            for (w in extra) {
                if (stale()) return emptyList()
                if (w !in out) out[w] = wordLogProb(m, base, w, budget)
            }
            lastInferMs = (System.nanoTime() - t0) / 1e6f
            return out.entries.sortedByDescending { it.value }.take(n).map { it.key to it.value }
        }
    }

    /** Model log-probabilities of candidate words for the current word slot (completion / spell-check / phonetic rescoring). */
    fun scoreWords(context: List<String>, cands: List<String>, stale: () -> Boolean = { false }, budget: Int = 6): FloatArray? {
        if (!enabled || cands.isEmpty() || !ensureLoaded()) return null
        val m = lm ?: return null
        synchronized(lock) {
            val t0 = System.nanoTime()
            val base = rootFor(m, context)
            val b = intArrayOf(budget)
            val r = FloatArray(cands.size)
            for (i in cands.indices) { if (stale()) return null; r[i] = wordLogProb(m, base, cands[i], b) }
            lastInferMs = (System.nanoTime() - t0) / 1e6f
            return r
        }
    }

    /**
     * Phrase completion: continues greedily after [context] + [first] for up to [words] more words. Returns the
     * continuation (without [first]) and its mean log-prob per piece, or null when the model is unsure.
     */
    fun phrase(context: List<String>, first: String, words: Int, stale: () -> Boolean): Pair<String, Float>? {
        if (!enabled || !ensureLoaded()) return null
        val m = lm ?: return null
        synchronized(lock) {
            val h = rootFor(m, context).h.copyOf()
            var prev = lastTok
            for (t in m.tok.word(first)) { m.step(t, h); prev = t }
            val got = ArrayList<Int>(); var sum = 0f; var cnt = 0; var wordsDone = 0
            val lp = FloatArray(m.V)
            while (got.size < 10) {
                if (stale()) return null
                m.logProbs(h, lp); personal.apply(prev, lp)
                var best = -1; var bl = Float.NEGATIVE_INFINITY
                for (v in 0 until m.V) if (lp[v] > bl && v != m.tok.unk && v != m.bos) { bl = lp[v]; best = v }
                if (best < 0 || best == m.eos) break
                val startsWord = m.tok.startsWithWb[best]
                if (startsWord) { if (wordsDone >= words) break; if (!m.tok.wordStart[best]) break; wordsDone++ }
                else if (got.isEmpty() || !m.tok.isCont[best]) break
                got.add(best); sum += bl; cnt++
                m.step(best, h); prev = best
            }
            if (got.isEmpty() || wordsDone == 0) return null
            val text = m.tok.decode(got.toIntArray())
            return text to sum / cnt
        }
    }

    /** Log-prob per word of a whole sentence after [context] (voice N-best rescoring). */
    fun sentenceScore(context: List<String>, sentence: String): Float? {
        if (!enabled || !ensureLoaded()) return null
        val m = lm ?: return null
        synchronized(lock) {
            val base = rootFor(m, context)
            val toks = m.tok.encode(sentence)
            if (toks.isEmpty()) return null
            val h = base.h.copyOf(); var lp = base.lp; var sum = 0f; var prev = lastTok
            val buf = FloatArray(m.V)
            for ((i, t) in toks.withIndex()) {
                sum += lp[t]
                if (i == toks.size - 1) break
                m.step(t, h); m.logProbs(h, buf); personal.apply(t, buf); lp = buf; prev = t
            }
            // per word (not per piece): a misspelt hypothesis splits into more, rarer pieces
            val words = sentence.split(' ').count { it.isNotBlank() }.coerceAtLeast(1)
            return sum / words
        }
    }

    /** Learns a committed word (after [prev], the previous word or "" at a sentence start). */
    fun learn(word: String, prev: String) {
        if (!enabled) return
        val m = lm ?: return
        val toks = m.tok.word(word)
        val p = if (prev.isEmpty()) m.bos else m.tok.word(prev).lastOrNull() ?: m.bos
        personal.learn(toks, p)
        synchronized(lock) { root = null; rootKey = null; nodes.clear() }
    }

    fun clearPersonal() { personal.clear(); synchronized(lock) { root = null; rootKey = null; nodes.clear() } }

    /**
     * Re-reads ai_personal.txt now (after a backup restore replaced it) and drops every cached prediction, so
     * stale learning can neither be shown nor be written back over the restored file by a pending save.
     * When the model is not loaded yet there is nothing cached and nothing pending: [ensureLoaded] reads the
     * restored file on first use.
     */
    fun reloadPersonal() {
        synchronized(lock) {
            lm?.let { personal.load(it.tok) }
            root = null; rootKey = null; nodes.clear(); ctxState = null; ctxToks = IntArray(0)
        }
    }

    private inline fun topK(a: FloatArray, k: Int, ok: (Int) -> Boolean): List<Int> {
        val idx = IntArray(k) { -1 }; val sc = FloatArray(k) { Float.NEGATIVE_INFINITY }
        for (v in a.indices) {
            val s = a[v]
            if (s <= sc[k - 1] || !ok(v)) continue
            var p = k - 1
            while (p > 0 && sc[p - 1] < s) { sc[p] = sc[p - 1]; idx[p] = idx[p - 1]; p-- }
            sc[p] = s; idx[p] = v
        }
        return idx.filter { it >= 0 }
    }

    companion object {
        const val ASSET = "matraki_lm.lm"
        const val PERSONAL = "ai_personal.txt"
        /** Single letters that are real words (others are just a model guessing the start of a word). */
        private val ONE_LETTER = setOf("ও", "এ", "a", "i")
    }
}
