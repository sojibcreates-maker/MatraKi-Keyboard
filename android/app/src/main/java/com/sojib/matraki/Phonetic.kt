package com.sojib.matraki

/**
 * Avro-style phonetic transliterator (Roman -> Bangla) plus helpers that turn any
 * Bangla word into a loose "sound key" so dictionary words can be matched against
 * sloppy Roman spelling (e.g. "amra" -> আমরা, "khoma" -> ক্ষমা, "bisshas" -> বিশ্বাস).
 */
object Phonetic {
    const val HASANT = '\u09CD'
    const val NUKTA = '\u09BC'

    private data class V(val full: String, val kar: String)

    private val vowels: Map<String, V> = linkedMapOf(
        "rri" to V("ঋ", "ৃ"),
        "OI" to V("ঐ", "ৈ"), "oi" to V("ঐ", "ৈ"),
        "OU" to V("ঔ", "ৌ"), "ou" to V("ঔ", "ৌ"),
        "ee" to V("ঈ", "ী"), "oo" to V("উ", "ু"),
        "I" to V("ঈ", "ী"), "U" to V("ঊ", "ূ"), "O" to V("ও", "ো"),
        "a" to V("আ", "া"), "A" to V("আ", "া"),
        "i" to V("ই", "ি"), "u" to V("উ", "ু"),
        "e" to V("এ", "ে"), "E" to V("এ", "ে")
    )

    private val consonants: Map<String, String> = linkedMapOf(
        "kkh" to "ক্ষ", "kSh" to "ক্ষ", "kh" to "খ", "Kh" to "খ", "KH" to "খ", "k" to "ক", "q" to "ক", "K" to "খ",
        "gh" to "ঘ", "Gh" to "ঘ", "GH" to "ঘ", "gg" to "জ্ঞ", "g" to "গ", "G" to "গ", "Ng" to "ঙ",
        "ch" to "ছ", "Ch" to "ছ", "CH" to "ছ", "c" to "চ", "C" to "চ",
        "jh" to "ঝ", "Jh" to "ঝ", "JH" to "ঝ", "j" to "জ", "J" to "জ", "NG" to "ঞ",
        "Th" to "ঠ", "T" to "ট", "Dh" to "ঢ", "D" to "ড", "N" to "ণ",
        "th" to "থ", "t``" to "ৎ", "t" to "ত", "dh" to "ধ", "d" to "দ", "n" to "ন",
        "ph" to "ফ", "Ph" to "ফ", "PH" to "ফ", "f" to "ফ", "F" to "ফ", "p" to "প", "P" to "প",
        "bh" to "ভ", "Bh" to "ভ", "BH" to "ভ", "v" to "ভ", "V" to "ভ", "b" to "ব", "B" to "ব",
        "m" to "ম", "M" to "ম", "z" to "য", "r" to "র", "l" to "ল", "L" to "ল",
        "Sh" to "ষ", "sh" to "শ", "S" to "শ", "s" to "স",
        "h" to "হ", "H" to "হ", "Rh" to "ঢ়", "R" to "ড়", "x" to "ক্স", "X" to "ক্স"
    )

    private val conjuncts: Set<String> = (
        "ক্ক ক্ট ক্ত ক্ন ক্ব ক্ম ক্ল ক্ষ ক্স গ্গ গ্ধ গ্ন গ্ব গ্ম গ্ল ঘ্ন ঙ্ক ঙ্খ ঙ্গ ঙ্ঘ চ্চ চ্ছ চ্ঞ জ্জ জ্ঝ জ্ঞ জ্ব " +
        "ঞ্চ ঞ্ছ ঞ্জ ঞ্ঝ ট্ট ড্ড ণ্ট ণ্ঠ ণ্ড ণ্ণ ণ্ম ত্ত ত্থ ত্ন ত্ব ত্ম দ্গ দ্দ দ্ধ দ্ব দ্ভ দ্ম ধ্ন ধ্ব " +
        "ন্ট ন্ঠ ন্ড ন্ত ন্থ ন্দ ন্ধ ন্ন ন্ব ন্ম ন্স প্ট প্ত প্ন প্প প্ল প্স ফ্ল ব্জ ব্দ ব্ধ ব্ব ব্ল ভ্ল " +
        "ম্ন ম্প ম্ফ ম্ব ম্ভ ম্ম ম্ল ল্ক ল্গ ল্ট ল্ড ল্প ল্ফ ল্ব ল্ম ল্ল শ্চ শ্ছ শ্ন শ্ব শ্ম শ্ল " +
        "ষ্ক ষ্ট ষ্ঠ ষ্ণ ষ্প ষ্ফ ষ্ম স্ক স্খ স্ট স্ত স্থ স্ন স্প স্ফ স্ব স্ম স্ল হ্ণ হ্ন হ্ব হ্ম হ্ল"
        ).split(" ").map { "" + it[0] + it[2] }.toSet()

    private val maxTok = 3

    fun isConsonant(c: Char) = c in '\u0995'..'\u09B9' || c == '\u09DC' || c == '\u09DD' || c == '\u09DF' || c == 'ৎ'

    private fun canJoin(a: Char, b: Char): Boolean {
        if (a == 'ৎ' || b == 'ৎ' || a == NUKTA || b == NUKTA) return false
        if (a == 'র' && b != 'র') return true       // reph
        if (b == 'র' && a != 'র') return true       // ro-fola
        return ("" + a + b) in conjuncts
    }

    /** Transliterate a single Roman word to Bangla. */
    fun convert(input: String, banglaDigits: Boolean = true): String {
        val out = StringBuilder()
        // state: 0 = start, 1 = after consonant (kar expected), 2 = after vowel / sign
        var state = 0
        var lastCons: Char = ' '
        var i = 0
        while (i < input.length) {
            var matched = false
            for (len in maxTok downTo 1) {
                if (i + len > input.length) continue
                val tok = input.substring(i, i + len)
                // vowels first for 'o'
                if (tok == "o") {
                    if (state == 1) { state = 3 } // inherent vowel, blocks joining
                    else if (state == 0) { out.append('অ'); state = 2 }
                    else { out.append('ও'); state = 2 }
                    i += 1; matched = true; break
                }
                val v = vowels[tok] ?: if (len == 1) vowels[tok.lowercase()] else null
                if (v != null) {
                    if (state == 1) out.append(v.kar) else out.append(v.full)
                    state = 2; i += len; matched = true; break
                }
                if (tok == "ng") {
                    // ng before a vowel is ঙ্গ (bongo → বঙ্গ, tangail → তাঙ্গাইল), so the dictionary
                    // signature key matches; before a consonant or at the end it stays ং (bangla, rong).
                    // ঙ alone is still typed "Ng" (bhaNga → ভাঙা).
                    val nx = input.getOrNull(i + 2)
                    if (nx != null && nx in "aeiouAEIOU") { out.append("ঙ্গ"); lastCons = 'গ'; state = 1 }
                    else { out.append('ং'); state = 2 }
                    i += 2; matched = true; break
                }
                if (len == 1 && (tok == "w" || tok == "W")) {
                    if (state == 1) { out.append(HASANT).append('ব'); lastCons = 'ব' }
                    else {
                        val nx = input.getOrNull(i + 1)
                        when (nx) {
                            'a' -> { out.append("ওয়া"); i += 1; state = 2 }
                            'e' -> { out.append("ওয়ে"); i += 1; state = 2 }
                            'i' -> { out.append("উই"); i += 1; state = 2 }
                            else -> { out.append('ও'); state = 2 }
                        }
                    }
                    i += 1; matched = true; break
                }
                if (len == 1 && (tok == "y" || tok == "Y")) {
                    if (state == 1) { out.append(HASANT).append('য') }
                    else { out.append("য়"); lastCons = NUKTA }
                    state = 1; i += 1; matched = true; break
                }
                if (len == 1 && tok == "Z") {
                    if (state == 1) out.append(HASANT).append('য') else out.append('য')
                    state = 1; i += 1; matched = true; break
                }
                val c = consonants[tok] ?: if (len == 1) consonants[tok.lowercase()] else null
                if (c != null) {
                    if (state == 1 && NUKTA !in c && canJoin(lastCons, c[0])) out.append(HASANT)
                    out.append(c)
                    lastCons = c.last(); state = if (c == "ৎ") 2 else 1
                    i += len; matched = true; break
                }
            }
            if (!matched) {
                val ch = input[i]
                when {
                    ch.isDigit() && banglaDigits -> out.append(('০'.code + (ch - '0')).toChar())
                    ch == '`' -> {}
                    else -> out.append(ch)
                }
                state = 2; i += 1
            }
        }
        return out.toString()
    }

    // ---------------- sound key / signature ----------------

    private fun consClass(c: Char): Char = when (c) {
        'ক', 'খ' -> 'k'; 'গ', 'ঘ' -> 'g'; 'ঙ', 'ং' -> 'N'
        'চ', 'ছ' -> 'c'; 'জ', 'ঝ', 'য' -> 'j'
        'ট', 'ঠ', 'ত', 'থ', 'ৎ' -> 't'; 'ড', 'ঢ', 'দ', 'ধ' -> 'd'
        'ণ', 'ন', 'ঞ' -> 'n'; 'প', 'ফ' -> 'p'; 'ব', 'ভ' -> 'b'; 'ম' -> 'm'
        'র', '\u09DC', '\u09DD' -> 'r'; 'ল' -> 'l'; 'শ', 'ষ', 'স' -> 's'; 'হ' -> 'h'; '\u09DF' -> 'y'
        else -> '?'
    }

    private fun vowelClass(c: Char): Char = when (c) {
        'অ', 'ও', 'ো' -> '5'; 'আ', 'া' -> '1'; 'ই', 'ঈ', 'ি', 'ী' -> '2'
        'উ', 'ঊ', 'ু', 'ূ' -> '3'; 'এ', 'ে', 'ৈ', 'ঐ' -> '4'; 'ঔ', 'ৌ' -> '7'
        else -> ' '
    }

    private fun isVowelSign(c: Char) = c in '\u09BE'..'\u09CC' || c == '\u09D7'
    private fun isIndepVowel(c: Char) = c in '\u0985'..'\u0994'

    /**
     * Signature: consonant classes (letters) + vowel classes (digits),
     * inherent vowel = '0'. Fola-b / fola-y are dropped (mostly silent),
     * ক্ষ -> k, জ্ঞ -> g.
     */
    fun signature(w: String): String {
        val sb = StringBuilder()
        var i = 0
        val n = w.length
        while (i < n) {
            val c = w[i]
            if (c == 'ক' && i + 2 < n && w[i + 1] == HASANT && w[i + 2] == 'ষ') { sb.append('k'); i += 3; inherent(w, i, sb); continue }
            if (c == 'জ' && i + 2 < n && w[i + 1] == HASANT && w[i + 2] == 'ঞ') { sb.append('g'); i += 3; inherent(w, i, sb); continue }
            if (c == HASANT && i + 1 < n && (w[i + 1] == 'য' || w[i + 1] == 'ব') && !(i > 0 && w[i - 1] == 'র')) { i += 2; inherent(w, i, sb); continue }
            if (c == 'ঋ' || c == 'ৃ') { sb.append('r').append('2'); i++; continue }
            if (c == 'ং') { sb.append('N'); i++; continue }
            if (isConsonant(c)) {
                if (i + 1 < n && w[i + 1] == NUKTA) {
                    sb.append(if (c == 'য') 'y' else if (c == 'ড' || c == 'ঢ') 'r' else consClass(c)); i += 2
                    inherent(w, i, sb); continue
                }
                sb.append(consClass(c)); i++
                if (c != 'ৎ') inherent(w, i, sb)
                continue
            }
            if (isIndepVowel(c) || isVowelSign(c)) {
                val v = vowelClass(c); if (v != ' ') sb.append(v)
                i++; continue
            }
            i++ // hasant, chandrabindu, visarga, zwj ...
        }
        return sb.toString()
    }

    private fun inherent(w: String, i: Int, sb: StringBuilder) {
        if (i >= w.length) { sb.append('0'); return }
        val nx = w[i]
        if (nx == HASANT || isVowelSign(nx) || nx == 'ৃ') return
        // a consonant followed by fola-y/fola-b keeps vowel decided after the fola
        sb.append('0')
    }

    /** Key used for dictionary lookup: initial-vowel marker + collapsed consonant classes. */
    fun keyOf(sig: String): String {
        val sb = StringBuilder()
        if (sig.isNotEmpty() && sig[0].isDigit()) sb.append('V')
        var last = ' '
        for (ch in sig) {
            if (ch.isDigit()) continue
            if (ch == last) continue
            sb.append(ch); last = ch
        }
        return sb.toString()
    }

    private val scratch = ThreadLocal<Array<FloatArray>>()

    /** Weighted edit distance between two signatures ([bLen] = only the first bLen chars of b; no allocation, v3.11). */
    fun distance(a: String, b: String, bLen: Int = b.length): Float {
        val n = a.length; val m = minOf(bLen, b.length)
        var rows = scratch.get()
        if (rows == null || rows[0].size < m + 1) { rows = Array(2) { FloatArray(maxOf(m + 1, 40)) }; scratch.set(rows) }
        var prev = rows[0]; var cur = rows[1]
        prev[0] = 0f
        for (j in 1..m) prev[j] = prev[j - 1] + indel(b[j - 1])
        for (i in 1..n) {
            cur[0] = prev[0] + indel(a[i - 1])
            for (j in 1..m) {
                val s = prev[j - 1] + sub(a[i - 1], b[j - 1])
                val d = prev[j] + indel(a[i - 1])
                val ins = cur[j - 1] + indel(b[j - 1])
                cur[j] = minOf(s, d, ins)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[m]
    }

    private fun indel(c: Char): Float = when {
        c == '0' -> 0.15f
        c.isDigit() -> 0.8f
        else -> 0.6f
    }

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
