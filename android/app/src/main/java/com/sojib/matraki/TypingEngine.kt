package com.sojib.matraki

import kotlin.math.ln

/**
 * v3.11 plain-JVM typing helpers (unit-tested, no Android types):
 *  - [Qwerty]: key-proximity weighted edit distance for English autocorrect (and a Bangla look-alike variant)
 *  - [EnAuto]: contractions (dont → don't, im → I'm), i → I, and the autocorrect decision
 *  - [Suggest]: merges completions, typo matches, next-word predictions and learned words into one ranked list
 *  - [VoiceRank]: re-scores the speech recognizer's N-best alternatives with the dictionary and bigrams
 */
object Qwerty {
    private val rows = arrayOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val offs = floatArrayOf(0f, 0.5f, 1.5f)
    private val near = BooleanArray(26 * 26)

    init {
        val px = FloatArray(26); val py = FloatArray(26)
        for (r in rows.indices) for ((i, c) in rows[r].withIndex()) { px[c - 'a'] = i + offs[r]; py[c - 'a'] = r.toFloat() }
        for (a in 0 until 26) for (b in 0 until 26) {
            if (a == b) continue
            val dx = px[a] - px[b]; val dy = py[a] - py[b]
            near[a * 26 + b] = dx * dx + dy * dy <= 1.3f * 1.3f
        }
    }

    private fun ord(c: Char): Int = if (c in 'a'..'z') c - 'a' else if (c in 'A'..'Z') c - 'A' else -1

    fun neighbours(a: Char, b: Char): Boolean {
        val x = ord(a); if (x < 0) return false
        val y = ord(b); return y >= 0 && near[x * 26 + y]
    }

    // Bangla letters people (and recognizers) confuse: a cheaper substitution between them
    private val bnGroups = listOf("িী", "ুূ", "নণ", "সশষ", "জয", "র\u09DC\u09DD", "ত\u09CE", "ঙং", "ইঈ", "উঊ", "েৈ", "োৌ", "ছচ", "বভ", "দধ", "গঘ", "কখ", "টঠ", "পফ")
    private val bnPair = BooleanArray(128 * 128).apply {
        for (g in bnGroups) for (a in g) for (b in g) if (a != b) this[(a.code - 0x0980) * 128 + (b.code - 0x0980)] = true
    }
    fun bnSimilar(a: Char, b: Char): Boolean {
        val x = a.code - 0x0980; val y = b.code - 0x0980
        return x in 0..127 && y in 0..127 && bnPair[x * 128 + y]
    }

    private fun subCost(a: Char, b: Char): Float = when {
        a == b -> 0f
        a < '\u0980' && a.lowercaseChar() == b.lowercaseChar() -> 0f
        a < '\u0080' -> if (neighbours(a, b)) 0.45f else 1f
        bnSimilar(a, b) -> 0.5f
        else -> 1f
    }

    private val tl = ThreadLocal<Array<FloatArray>>()

    /**
     * Cost of turning what was [typed] into the dictionary [word]: a neighbouring key 0.45, a doubled key 0.45,
     * a missing double letter 0.45, a swap 0.6, a missing apostrophe 0.3, anything else about 1.
     * Returns a value > [cap] as soon as the cost can only exceed it.
     */
    fun distance(typed: String, word: String, cap: Float): Float {
        val n = typed.length; val m = word.length
        if (n == 0) return m.toFloat(); if (m == 0) return n.toFloat()
        var rows = tl.get()
        if (rows == null || rows[0].size < m + 1) { rows = Array(3) { FloatArray(maxOf(m + 1, 48)) }; tl.set(rows) }
        var p2 = rows[0]; var p1 = rows[1]; var cur = rows[2]
        p1[0] = 0f
        for (j in 1..m) p1[j] = p1[j - 1] + insCost(word, j - 1)
        for (i in 1..n) {
            val a = typed[i - 1]
            cur[0] = p1[0] + delCost(typed, i - 1, word, 0)
            var rowMin = cur[0]
            for (j in 1..m) {
                val b = word[j - 1]
                var v = p1[j - 1] + (if (a == b) 0f else subCost(a, b))
                val del = p1[j] + delCost(typed, i - 1, word, j)
                if (del < v) v = del
                val ins = cur[j - 1] + insCost(word, j - 1)
                if (ins < v) v = ins
                if (i > 1 && j > 1 && a == word[j - 2] && typed[i - 2] == b && a != b) { val t = p2[j - 2] + 0.6f; if (t < v) v = t }
                cur[j] = v; if (v < rowMin) rowMin = v
            }
            if (rowMin > cap) return cap + 1f
            val t = p2; p2 = p1; p1 = cur; cur = t
        }
        return p1[m]
    }

    /** The word has a letter the typist missed. */
    private fun insCost(word: String, j: Int): Float {
        val c = word[j]
        return when {
            c == '\'' || c == '-' -> 0.3f
            j > 0 && word[j - 1] == c -> 0.45f      // "leter" → "letter"
            else -> 0.9f
        }
    }

    /** The typist hit an extra key. */
    private fun delCost(typed: String, i: Int, word: String, j: Int): Float {
        val c = typed[i]
        return when {
            i > 0 && typed[i - 1] == c -> 0.45f    // "helllo"
            (j > 0 && neighbours(c, word[j - 1])) || (j < word.length && neighbours(c, word[j])) -> 0.7f
            else -> 1f
        }
    }

    /** Most cost autocorrect may apply for a word of this length. */
    fun maxCost(len: Int): Float = when {
        len <= 2 -> 0.45f
        len == 3 -> 0.6f
        len <= 5 -> 1.0f
        len <= 7 -> 1.5f
        else -> 2.0f
    }

    /** Most cost a correction may have to be shown as a suggestion (not auto-applied). */
    fun maxSuggestCost(len: Int): Float = when {
        len <= 2 -> 0.5f
        len == 3 -> 1.0f
        len <= 5 -> 1.5f
        len <= 7 -> 2.0f
        else -> 2.5f
    }

    /** 32-bit set of the characters in a word (ASCII letters 0–25; other scripts by code point mod 32), for a cheap pre-filter. */
    fun mask(w: String): Int {
        var m = 0
        for (c in w) {
            val l = c.lowercaseChar()
            m = m or (1 shl (if (l in 'a'..'z') l - 'a' else l.code and 31))   // Bangla words: 32 buckets by code point
        }
        return m
    }
}

object EnAuto {
    /** Typed (lower case, no apostrophe) → contraction. Only spellings that are not normal words themselves. */
    val contractions: Map<String, String> = mapOf(
        "dont" to "don't", "cant" to "can't", "wont" to "won't", "im" to "I'm", "ive" to "I've", "isnt" to "isn't",
        "arent" to "aren't", "wasnt" to "wasn't", "werent" to "weren't", "hasnt" to "hasn't", "havent" to "haven't",
        "hadnt" to "hadn't", "doesnt" to "doesn't", "didnt" to "didn't", "couldnt" to "couldn't", "shouldnt" to "shouldn't",
        "wouldnt" to "wouldn't", "mustnt" to "mustn't", "neednt" to "needn't", "youre" to "you're", "youve" to "you've",
        "youll" to "you'll", "youd" to "you'd", "theyre" to "they're", "theyve" to "they've", "theyll" to "they'll",
        "theyd" to "they'd", "thats" to "that's", "whats" to "what's", "wheres" to "where's", "theres" to "there's",
        "heres" to "here's", "whos" to "who's", "hows" to "how's", "whens" to "when's", "whys" to "why's", "shes" to "she's",
        "hes" to "he's", "aint" to "ain't", "yall" to "y'all", "itll" to "it'll", "thatll" to "that'll", "wed" to "we'd",
        "weve" to "we've", "itd" to "it'd", "shouldve" to "should've", "couldve" to "could've", "wouldve" to "would've",
        "mightve" to "might've", "mustve" to "must've", "lets" to "let's", "i'm" to "I'm", "i've" to "I've", "i'll" to "I'll", "i'd" to "I'd"
    )
    // real words that also look like contractions: only offered as a suggestion, never auto-replaced
    private val ambiguous = setOf("cant", "wont", "wed", "lets", "hes", "shes", "whos", "hows", "whens", "whys", "itd", "youd", "theyd")

    /** The cased fix for a typed word (contraction or the pronoun I), or null. [auto] = safe to apply automatically. */
    fun fix(typed: String): Pair<String, Boolean>? {
        if (typed.isEmpty() || typed.length > 12) return null
        val lower = typed.lowercase()
        if (lower == "i") return "I" to true
        val c = contractions[lower] ?: return null
        val cased = when {
            typed.length > 1 && typed.all { it.isUpperCase() || it == '\'' } -> c.uppercase()
            typed[0].isUpperCase() -> c.replaceFirstChar { it.uppercase() }
            else -> c
        }
        return cased to (lower !in ambiguous)
    }

    /**
     * Autocorrect decision for an English word that is not in the dictionary: the best correction when it is close
     * enough for the word's length (proximity-weighted cost in [Candidate.dist]), else null.
     */
    fun decide(typed: String, known: Boolean, corr: List<Candidate>): String? {
        if (known || typed.length < 3 || corr.isEmpty()) return null
        if (typed.drop(1).any { it.isUpperCase() } && !typed.all { it.isUpperCase() }) return null   // iPhone, McDonald: leave alone
        if (typed.any { it.isDigit() }) return null
        // decide on the closest candidate, not the most frequent one: corr is score-ordered, and a
        // frequent-but-far word must not block (or beat) a closer correction; score breaks dist ties
        val best = corr.minWithOrNull(compareBy<Candidate> { it.dist }.thenByDescending { it.score }) ?: return null
        if (best.dist > Qwerty.maxCost(typed.length)) return null
        // two equally likely fixes of a short word: don't guess
        val second = corr.filter { it !== best }.minByOrNull { it.dist }
        if (typed.length <= 4 && second != null && second.dist <= best.dist && best.score - second.score < 0.3f) return null
        return best.word
    }

    fun applyCase(typed: String, w: String): String = when {
        typed.length > 1 && typed.all { it.isUpperCase() } -> w.uppercase()
        typed.firstOrNull()?.isUpperCase() == true -> w.replaceFirstChar { it.uppercase() }
        else -> w
    }
}

object Suggest {
    const val MAX = 8

    /**
     * One ranked suggestion list. [completions] and [typos] already carry dictionary scores (learned words boosted
     * by the dictionary); [context] gives a next-word bonus for a word after the previous one (0 when none);
     * [predicted] are next-word predictions, used when they start with what is typed ([freqOf] = their dictionary score).
     * Returns at most [limit] distinct words, best first.
     */
    fun rank(typed: String, completions: List<Candidate>, typos: List<Candidate>, predicted: List<String>,
             context: (String) -> Float, limit: Int = MAX, freqOf: (String) -> Float = { 6f }): List<String> {
        val best = LinkedHashMap<String, Float>()
        fun add(w: String, s: Float) { val o = best[w]; if (o == null || s > o) best[w] = s }
        for (c in completions) {
            val exact = c.word.equals(typed, ignoreCase = true)
            add(c.word, c.score + context(c.word) + if (exact) 1.5f else 0f)
        }
        for (c in typos) add(c.word, c.score + context(c.word) - 0.5f)
        val lt = typed.lowercase()
        for (p in predicted) if (lt.isNotEmpty() && p.length > lt.length && p.lowercase().startsWith(lt)) add(p, freqOf(p).coerceAtLeast(3f) + context(p) + 0.3f)
        return best.entries.sortedByDescending { it.value }.take(limit).map { it.key }
    }

    /** Next-word bonus from a bigram count (corpus or learned). */
    fun contextBonus(count: Int, learned: Int): Float {
        var b = 0f
        if (count > 0) b += 1.2f + ln(count.toFloat()) * 0.25f
        if (learned > 0) b += 2f + ln(learned.toFloat()) * 0.8f
        return b.coerceAtMost(7f)
    }
}

object VoiceRank {
    private val split = Regex("[\\s,।?!.;:\"'«»()\\-]+")

    fun tokens(s: String) = s.split(split).filter { it.isNotEmpty() }

    /**
     * Score of one recognizer hypothesis: the recognizer's own confidence, plus how much of it is known words
     * and how well the words follow each other in the bigram list. [known] / [freq] / [bigram] come from the dictionary.
     */
    fun score(text: String, conf: Float, known: (String) -> Boolean, freq: (String) -> Float, bigram: (String, String) -> Int): Float {
        val t = tokens(text)
        if (t.isEmpty()) return -100f
        var knownN = 0; var fsum = 0f; var bg = 0
        for (w in t) if (known(w)) { knownN++; fsum += freq(w).coerceAtLeast(0f) }
        for (i in 1 until t.size) if (bigram(t[i - 1], t[i]) > 0) bg++
        val knownRatio = knownN.toFloat() / t.size
        val avgF = if (knownN > 0) fsum / knownN else 0f
        val bgRatio = if (t.size > 1) bg.toFloat() / (t.size - 1) else 0f
        val c = if (conf in 0f..1f) conf else 0.5f
        return c * 4f + knownRatio * 6f + bgRatio * 2.5f + avgF * 0.08f
    }

    /**
     * Index of the best hypothesis. The recognizer's first answer is kept unless another one is clearly better
     * (score margin 0.8), so a confident first result is never thrown away for a small dictionary difference.
     */
    fun pick(alts: List<String>, confs: FloatArray?, known: (String) -> Boolean, freq: (String) -> Float, bigram: (String, String) -> Int,
             ai: FloatArray? = null): Int {
        if (alts.size <= 1) return 0
        // v3.13: the on-device model's mean log-prob per piece of each hypothesis (given the text before it) adds in
        val s = FloatArray(alts.size) { score(alts[it], confs?.getOrNull(it) ?: -1f, known, freq, bigram) + AiBlend.voiceBonus(ai, it) }
        var bi = 0
        for (i in 1 until s.size) if (s[i] > s[bi]) bi = i
        return if (bi != 0 && s[bi] - s[0] >= 0.8f) bi else 0
    }
}

/**
 * v3.11 Probhat typing rules (pure, unit-tested). Probhat types Unicode in logical order; these fix what a phone
 * user means when a vowel sign has no consonant to sit on:
 *  - a kar at the start of a word, right after হসন্ত (্), or after another vowel/kar becomes its full vowel
 *    (া → আ, ি → ই, ক্ + ি → কই, কা + ি → কাই)
 *  - ে + া → ো and ে + ৗ → ৌ (typed in visual order)
 *  - a popup phala (্য, ্র) typed after a kar/sign moves before it (কা + ্য → ক্যা, কাং + ্য → ক্যাং)
 *  - a kar typed after ঁ/ং/ঃ moves before the sign (কং + ি → কিং)
 *  - a second হসন্ত right after one is ignored
 */
object ProbhatCompose {
    val karToVowel = mapOf('া' to 'আ', 'ি' to 'ই', 'ী' to 'ঈ', 'ু' to 'উ', 'ূ' to 'ঊ', 'ৃ' to 'ঋ', 'ে' to 'এ', 'ৈ' to 'ঐ', 'ো' to 'ও', 'ৌ' to 'ঔ')
    private fun isVowel(c: Char) = c in '\u0985'..'\u0994'
    private fun isKar(c: Char) = karToVowel.containsKey(c) || c == 'ৗ'

    /** New word buffer after typing [t] onto [buf]; [afterLetter] = a Bangla letter is right before the word. */
    fun append(buf: String, t: String, afterLetter: Boolean = false): String {
        if (t.length != 1) {
            // popup phala (্য, ্র) after a kar/sign belongs before it: কা + ্য → ক্যা, কাং + ্য → ক্যাং
            if (t.length > 1 && t[0] == '\u09CD') {
                var i = buf.length
                while (i > 0 && buf[i - 1] in "\u0981\u0982\u0983") i--
                if (i > 0 && isKar(buf[i - 1])) i--
                if (i < buf.length) return buf.substring(0, i) + t + buf.substring(i)
            }
            return buf + t
        }
        val ch = t[0]
        val last = buf.lastOrNull()
        if (ch == '্' && last == '্') return buf
        if (ch == 'া' && last == 'ে') return buf.dropLast(1) + "ো"
        if (ch == 'ৗ' && last == 'ে') return buf.dropLast(1) + "ৌ"
        val v = karToVowel[ch] ?: return buf + t
        return when {
            last == null -> if (afterLetter) buf + t else v.toString()
            last == '্' -> buf.dropLast(1) + v
            // kar after ঁ/ং/ঃ goes before the sign (কং + ি → কিং), unless a kar/vowel already sits there
            last in "\u0981\u0982\u0983" -> {
                val prev = buf.getOrNull(buf.length - 2)
                if (prev != null && !isVowel(prev) && !isKar(prev)) buf.dropLast(1) + t + last else buf + v
            }
            isVowel(last) || isKar(last) -> buf + v
            else -> buf + t
        }
    }

    fun type(keys: List<String>): String = keys.fold("") { b, k -> append(b, k) }
}

/**
 * v3.13 how the on-device model («মাত্রাকি এআই», [MatraAi]) is blended with the dictionary. Pure, unit-tested.
 */
object AiBlend {
    /** Dictionary prior for the r-th bigram prediction, in log-prob units (the bigram list is ordered by count).
     *  v3.18: refitted for the larger model on the development set (was 2.2 − 0.3·rank). */
    fun dictPrior(rank: Int) = 1f - 0.1f * rank

    /**
     * Next-word list: the user's own learned pairs ([pinned] first entries of [dict]) stay on top; the rest of the
     * dictionary's bigram predictions and the model's words (only real dictionary words, [known]) are ranked by
     * model log-prob + dictionary prior.
     */
    fun next(dict: List<String>, pinned: Int, ai: List<Pair<String, Float>>, known: (String) -> Boolean, n: Int): List<String> {
        if (ai.isEmpty()) return dict.take(n)
        val aiMap = HashMap<String, Float>(); for ((w, lp) in ai) aiMap[w] = lp
        val score = LinkedHashMap<String, Float>()
        for (i in dict.indices) if (i >= pinned) score[dict[i]] = (aiMap[dict[i]] ?: -14f) + dictPrior(i - pinned)
        for ((w, lp) in ai) if (w !in score && known(w)) score[w] = lp
        val out = ArrayList<String>(n)
        for (i in 0 until minOf(pinned, dict.size)) if (out.size < n) out.add(dict[i])
        for (e in score.entries.sortedByDescending { it.value }) { if (out.size >= n) break; if (e.key !in out) out.add(e.key) }
        return out
    }

    /**
     * Reorders the dictionary words among list[fixed until list.size] (the suggestions after the auto-pick) by
     * position prior + model log-prob. [slots] are the positions that may move (dictionary words; what was typed,
     * Latin input, emoji stay where they are), [ai] their log-probs in the same order (null = model off).
     */
    fun rerank(list: List<String>, slots: IntArray, ai: FloatArray?): List<String> {
        if (ai == null || slots.size < 2) return list
        val order = slots.indices.sortedByDescending { -0.15f * it + 0.6f * ai[it].coerceAtLeast(-20f) }  // v3.18: position prior 0.45 → 0.15
        val out = list.toMutableList()
        for (k in slots.indices) out[slots[k]] = list[slots[order[k]]]
        return out
    }

    /** Voice N-best: the model's log-prob per word, scaled to the dictionary score's units. */
    fun voiceBonus(ai: FloatArray?, i: Int): Float { val v = ai?.getOrNull(i) ?: return 0f; return if (v.isNaN()) 0f else 0.8f * v.coerceAtLeast(-25f) }

    /** Phrase chip only when the model is confident (mean log-prob per piece) and it adds 1–2 real words. */
    fun phraseOk(meanLp: Float, words: List<String>, known: (String) -> Boolean) = meanLp > -1.6f && words.isNotEmpty() && words.size <= 2 && words.all { known(it) }
}
