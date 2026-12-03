package com.sojib.matraki

/** Decomposed nukta letters (য + ়) like the keyboard's dictionary; Google's recognizer may send the precomposed ones. */
object BnNorm {
    fun nukta(s: String): String = if (s.none { it == '\u09DC' || it == '\u09DD' || it == '\u09DF' }) s
        else s.replace("\u09DF", "\u09AF\u09BC").replace("\u09DC", "\u09A1\u09BC").replace("\u09DD", "\u09A2\u09BC")
    fun isBangla(s: String) = s.any { it in '\u0980'..'\u09FF' }
}

/**
 * v3.12 Bangla spell check. An IME can't underline words in the app, so a misspelled Bangla word gets its corrections in
 * the suggestion strip right after it is typed. Sources, best first: the Bangla Academy fixes ([SmartTools.spelling]),
 * one-letter swaps of the classic confusions (ি/ী, ু/ূ, ন/ণ, শ/ষ/স, জ/য, ড়/র) that are dictionary words, then the
 * dictionary's own edit-distance matches. Plus the কি/কী rule: «কি» before a noun like নাম/খবর/ব্যাপার means "what" → «কী».
 */
object BnSpell {
    private val swaps: Map<Char, CharArray> = mapOf(
        'ি' to charArrayOf('ী'), 'ী' to charArrayOf('ি'), 'ু' to charArrayOf('ূ'), 'ূ' to charArrayOf('ু'),
        'ই' to charArrayOf('ঈ'), 'ঈ' to charArrayOf('ই'), 'উ' to charArrayOf('ঊ'), 'ঊ' to charArrayOf('উ'),
        'ন' to charArrayOf('ণ'), 'ণ' to charArrayOf('ন'),
        'শ' to charArrayOf('ষ', 'স'), 'ষ' to charArrayOf('শ', 'স'), 'স' to charArrayOf('শ', 'ষ'),
        'জ' to charArrayOf('য'), 'য' to charArrayOf('জ'), 'ত' to charArrayOf('ৎ'), 'ৎ' to charArrayOf('ত'))

    /** Words after which a preceding «কি» means "what" and should be «কী». */
    val whatNouns = setOf("নাম", "খবর", "ব্যাপার", "অবস্থা", "দরকার", "জিনিস", "কথা", "সমস্যা", "কারণ", "উত্তর", "মানে", "হয়েছে", "হলো", "হল",
        "চাও", "চান", "চাস", "লাগবে", "খাবে", "খাবেন", "খেলে", "করছ", "করছো", "করছেন", "করছিস", "বলছ", "বলছো", "বলছেন", "ভাবছ", "ভাবছো", "ভাবছেন")

    /** Single-swap variants of [w] (one position changed). */
    fun variants(w: String): List<String> {
        val out = ArrayList<String>()
        for (i in w.indices) {
            val alts = swaps[w[i]] ?: continue
            for (a in alts) out.add(w.substring(0, i) + a + w.substring(i + 1))
        }
        // ই-কার at the end of common nouns/adjectives (শ্রদ্ধাঞ্জলী → শ্রদ্ধাঞ্জলি) and doubled hasanta forms are covered above
        return out
    }

    /**
     * Corrections for a word that is not in the dictionary (empty when it is known, too short or not Bangla).
     * [known] dictionary/learned membership, [freq] word score, [edits] dictionary edit-distance matches.
     */
    fun suggest(word0: String, known: (String) -> Boolean, freq: (String) -> Float, edits: (String) -> List<String>, limit: Int = 4): List<String> {
        val word = BnNorm.nukta(word0)
        if (word.length < 2 || !word.all { it in '\u0980'..'\u09FF' || it == '\u200C' || it == '\u200D' } || word.any { it in '০'..'৯' }) return emptyList()
        val fix = SmartTools.spelling[word]
        if (fix == null && known(word)) return emptyList()
        val out = LinkedHashSet<String>()
        if (fix != null) out.add(fix)
        variants(word).filter { known(it) }.sortedByDescending { freq(it) }.forEach { out.add(it) }
        // two swaps (e.g. শারিরিক → শারীরিক needs one, মুহুর্ত → মুহূর্ত one; দূর্বল → দুর্বল one) — keep it cheap: only when nothing yet
        if (out.isEmpty()) for (v in variants(word)) for (v2 in variants(v)) if (v2 != word && known(v2)) out.add(v2)
        if (out.size < limit) for (e in edits(word)) { if (e != word) out.add(e); if (out.size >= limit) break }
        return out.take(limit)
    }

    /** «কি» + a "what" noun → suggest «কী» (returns the corrected pair or null). */
    fun kiKi(prev: String, word: String): String? =
        if (prev == "কি" && BnNorm.nukta(word) in whatNouns) "কী" else null
}

/**
 * v3.12 voice commands and automatic sentence ends, applied to each recognized utterance before it joins the text.
 * Bangla: «দাঁড়ি» → । «কমা» → , «প্রশ্নবোধক (চিহ্ন)» → ? «বিস্ময়সূচক (চিহ্ন)» → ! «নতুন লাইন» → newline «মুছে ফেলো» → delete last word.
 * English: full stop/period, comma, question mark, exclamation mark/point, new line, delete that/delete last word.
 */
object VoiceCmd {
    private sealed class Op { class T(val s: String) : Op(); class P(val p: String) : Op(); object NL : Op(); object DEL : Op() }

    private val bn = listOf(
        listOf("দাঁড়ি") to "।", listOf("দাড়ি") to "।", listOf("পূর্ণচ্ছেদ") to "।", listOf("কমা") to ",",
        listOf("প্রশ্নবোধক", "চিহ্ন") to "?", listOf("প্রশ্নবোধক") to "?", listOf("প্রশ্নচিহ্ন") to "?",
        listOf("বিস্ময়সূচক", "চিহ্ন") to "!", listOf("বিস্ময়সূচক") to "!", listOf("আশ্চর্যবোধক", "চিহ্ন") to "!", listOf("আশ্চর্যবোধক") to "!",
        listOf("নতুন", "লাইন") to "\n", listOf("নতুন", "লাইনে") to "\n", listOf("নিউ", "লাইন") to "\n",
        listOf("মুছে", "ফেলো") to "\u0008", listOf("মুছে", "ফেল") to "\u0008", listOf("মুছে", "দাও") to "\u0008")
    private val en = listOf(
        listOf("full", "stop") to ".", listOf("period") to ".", listOf("comma") to ",", listOf("question", "mark") to "?",
        listOf("exclamation", "mark") to "!", listOf("exclamation", "point") to "!", listOf("new", "line") to "\n", listOf("next", "line") to "\n",
        listOf("delete", "that") to "\u0008", listOf("delete", "last", "word") to "\u0008", listOf("delete", "word") to "\u0008")
    private val cmds by lazy { (bn.map { it.first.map { w -> BnNorm.nukta(w) } to it.second } + en).sortedByDescending { it.first.size } }

    private val qBn = setOf("কি", "কী", "কেন", "কোথায়", "কে", "কখন", "কীভাবে", "কিভাবে", "কেমন", "কোন", "কোনটা", "কয়টা", "কত", "কাকে", "কার", "কিসের", "কীসের", "নাকি").map { BnNorm.nukta(it) }.toSet()
    private val qEn = setOf("what", "why", "where", "who", "whom", "whose", "when", "which", "how", "is", "are", "am", "do", "does", "did", "can", "could",
        "will", "would", "should", "shall", "may", "might", "have", "has", "was", "were", "isn't", "aren't", "don't", "doesn't", "didn't", "can't", "won't")
    private const val ENDS = "।?!.,;:"

    private fun core(t: String) = t.trim { it in ENDS || it.isWhitespace() || it == '"' || it == '\'' }.lowercase()

    /** । or ? (Bangla), . or ? (English) for a sentence that has no end mark. */
    fun endMark(sentence: String, bangla: Boolean): String {
        val toks = sentence.split(Regex("\\s+")).map { core(BnNorm.nukta(it)) }.filter { it.isNotEmpty() }
        if (toks.isEmpty()) return ""
        return if (bangla) { if (toks.any { it in qBn }) "?" else "।" } else { if (toks.first() in qEn) "?" else "." }
    }

    private fun parse(seg: String, commands: Boolean): List<Op> {
        val toks = BnNorm.nukta(seg).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val ops = ArrayList<Op>()
        var i = 0
        while (i < toks.size) {
            if (commands) {
                var hit: Pair<List<String>, String>? = null
                for (c in cmds) {
                    val n = c.first.size
                    if (i + n > toks.size) continue
                    var ok = true
                    for (k in 0 until n) if (core(toks[i + k]) != c.first[k]) { ok = false; break }
                    if (ok) { hit = c; break }
                }
                if (hit != null) {
                    ops.add(when (hit.second) { "\n" -> Op.NL; "\u0008" -> Op.DEL; else -> Op.P(hit.second) })
                    i += hit.first.size; continue
                }
            }
            ops.add(Op.T(toks[i])); i++
        }
        return ops
    }

    class Result(val text: String, val deleteBefore: Int)

    /**
     * Appends one utterance to the dictated text [buf]. Returns the new text and how many words before the dictation
     * must be deleted from the field («মুছে ফেলো» with nothing dictated yet).
     */
    fun apply(buf: String, seg: String, bangla: Boolean, commands: Boolean = true, autoPunct: Boolean = true): Result {
        val sb = StringBuilder(buf)
        var del = 0
        var sentenceStart = lastSentenceStart(sb)
        fun lastChar() = sb.lastOrNull { it != ' ' }
        fun closeSentence() {
            if (!autoPunct) return
            val c = lastChar() ?: return
            if (c in ENDS || c == '\n') return
            val s = sb.substring(sentenceStart).trim()
            val m = endMark(s, bangla)
            while (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1)
            sb.append(m)
        }
        for (op in parse(seg, commands)) when (op) {
            is Op.T -> { if (sb.isNotEmpty() && sb.last() != ' ' && sb.last() != '\n') sb.append(' '); sb.append(op.s) }
            is Op.P -> {
                while (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1)
                if (sb.isNotEmpty() && sb.last() in ENDS) sb.setLength(sb.length - 1)
                sb.append(if (!bangla && op.p == "।") "." else op.p)
                if (op.p != ",") sentenceStart = sb.length
            }
            is Op.NL -> { closeSentence(); while (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1); sb.append('\n'); sentenceStart = sb.length }
            is Op.DEL -> {
                while (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1)
                if (sb.isEmpty()) del++
                else {
                    var k = sb.length
                    while (k > 0 && sb[k - 1] in ENDS) k--
                    while (k > 0 && sb[k - 1] != ' ' && sb[k - 1] != '\n') k--
                    sb.setLength(k)
                    while (sb.isNotEmpty() && sb.last() == ' ') sb.setLength(sb.length - 1)
                    sentenceStart = minOf(sentenceStart, sb.length).let { lastSentenceStart(sb) }
                }
            }
        }
        closeSentence()
        return Result(sb.toString(), del)
    }

    private fun lastSentenceStart(sb: CharSequence): Int {
        var k = sb.length
        while (k > 0 && sb[k - 1] !in "।?!.\n") k--
        return k
    }
}
