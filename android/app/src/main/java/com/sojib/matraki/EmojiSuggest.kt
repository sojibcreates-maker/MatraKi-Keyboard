package com.sojib.matraki

/**
 * v3.21 «ইমোজি সাজেশন»: a Bangla or English word (also inflected: খুশিতে, ঈদের, ভালোবাসার, smiles, laughing) gives an
 * emoji at the end of the suggestion bar; a tap puts the word and the emoji after it. Offline map in
 * assets/emoji_words.txt (≈ 390 words, two-word phrases such as «শুভ সকাল» matched with the previous word).
 * Settings › টাইপিং «শব্দের সাথে ইমোজি সাজেশন» (on by default). Pure apart from [load].
 */
object EmojiSuggest {
    const val ASSET = "emoji_words.txt"
    @Volatile private var map: Map<String, String>? = null

    fun parse(lines: Sequence<String>): Map<String, String> {
        val m = HashMap<String, String>(512)
        for (ln in lines) {
            if (ln.isBlank() || ln.startsWith("#")) continue
            val i = ln.indexOf('\t'); if (i <= 0) continue
            val k = ln.substring(0, i).trim().lowercase(); val e = ln.substring(i + 1).trim()
            if (k.isNotEmpty() && e.isNotEmpty() && k !in m) m[k] = e
        }
        for ((k, v) in SmartTools.wordEmoji) m.putIfAbsent(k.lowercase(), v)
        return m
    }

    fun load(ctx: android.content.Context): Map<String, String> = map ?: synchronized(this) {
        map ?: (runCatching { ctx.assets.open(ASSET).bufferedReader(Charsets.UTF_8).useLines { parse(it) } }.getOrNull() ?: parse(emptySequence())).also { map = it }
    }
    /** For tests and the JVM renderer. */
    fun use(m: Map<String, String>) { map = m }
    fun ready() = map

    // Bangla case endings and plurals, longest first (খুশিতে → খুশি, ঈদের → ঈদ, বন্ধুদের → বন্ধু, ফুলগুলো → ফুল)
    private val bnSuffix = listOf("গুলোতে", "গুলোর", "গুলোকে", "গুলো", "গুলি", "দেরকে", "দের", "েরা", "রাও", "য়ের", "েতে", "তেই", "কেও", "কে", "তে", "ের", "রা", "য়", "টা", "টি", "টার", "টাকে", "ও", "ই", "র", "ে", "য়")
    private val enSuffix = listOf("ing", "ies", "es", "ed", "s", "ly", "y")

    /** Candidate keys for a typed word: itself, then stems with common endings removed. */
    fun stems(w0: String): List<String> {
        val w = w0.trim().lowercase().trim('.', ',', '!', '?', '।', '"', '\'', '«', '»')
        if (w.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>(); out.add(w)
        val bangla = w.any { it in '\u0980'..'\u09FF' }
        if (bangla) {
            for (s in bnSuffix) if (w.length - s.length >= 2 && w.endsWith(s)) out.add(w.dropLast(s.length))
            // ভালোবাসার → ভালোবাসা (stem + র), খুশিতে → খুশি
        } else {
            for (s in enSuffix) if (w.length - s.length >= 3 && w.endsWith(s)) {
                val st = w.dropLast(s.length); out.add(st)
                if (s == "ing" || s == "ed") { out.add(st + "e"); if (st.length >= 2 && st[st.length - 1] == st[st.length - 2]) out.add(st.dropLast(1)) }
                if (s == "ies") out.add(st + "y")
            }
        }
        return out.toList()
    }

    /** The emoji for [word] (two-word phrases with [prev] first), or null. */
    fun lookup(word: String, prev: String = "", m: Map<String, String>? = map): String? {
        val mm = m ?: return SmartTools.wordEmoji[word.lowercase()]
        val w = word.trim().lowercase()
        if (w.isEmpty() || w.any { it.isDigit() }) return null
        if (prev.isNotBlank()) mm[prev.trim().lowercase() + " " + w]?.let { return it }
        for (k in stems(w)) mm[k]?.let { return it }
        return null
    }
}
