package com.sojib.matraki

import android.content.Context

/** Emoji search by English, Banglish or Bangla keyword (emojibase CLDR data + Bangla words). */
object EmojiKw {
    @Volatile private var data: List<Pair<String, String>>? = null
    fun load(ctx: Context): List<Pair<String, String>> = data ?: synchronized(this) {
        data ?: runCatching {
            ctx.assets.open("emoji_kw.txt").bufferedReader().readLines().mapNotNull { l ->
                val i = l.indexOf('\t'); if (i <= 0) null else l.substring(0, i) to l.substring(i + 1)
            }
        }.getOrDefault(emptyList()).also { data = it }
    }

    fun search(ctx: Context, q: String, n: Int = 14): List<String> {
        val terms = q.lowercase().trim().split(' ').filter { it.isNotEmpty() }
        if (terms.isEmpty()) return emptyList()
        return load(ctx).mapNotNull { (e, kw) ->
            if (!terms.all { kw.contains(it) }) return@mapNotNull null
            val words = kw.split(' ')
            val score = when {
                words.firstOrNull() == terms[0] -> 0
                words.any { it == terms[0] } -> 1
                words.any { it.startsWith(terms[0]) } -> 2
                else -> 3
            }
            Triple(e, score, kw.length)
        }.sortedWith(compareBy({ it.second }, { it.third })).take(n).map { it.first }
    }
}

/** Fancy Unicode letter styles for English text. */
object Fancy {
    val names = listOf("Normal", "𝐁𝐨𝐥𝐝", "𝘐𝘵𝘢𝘭𝘪𝘤", "𝓢𝓬𝓻𝓲𝓹𝓽", "𝔻𝕠𝕦𝕓𝕝𝕖", "𝙼𝚘𝚗𝚘", "Ⓒⓘⓡⓒⓛⓔ")
    private val upper = intArrayOf(0, 0x1D400, 0x1D608, 0x1D4D0, 0x1D538, 0x1D670, 0x24B6)
    private val lower = intArrayOf(0, 0x1D41A, 0x1D622, 0x1D4EA, 0x1D552, 0x1D68A, 0x24D0)
    private val digit = intArrayOf(0, 0x1D7CE, 0, 0, 0x1D7D8, 0x1D7F6, 0)
    private val dsHoles = mapOf('C' to 0x2102, 'H' to 0x210D, 'N' to 0x2115, 'P' to 0x2119, 'Q' to 0x211A, 'R' to 0x211D, 'Z' to 0x2124)

    fun apply(s: String, style: Int): String {
        if (style <= 0 || style >= names.size) return s
        val sb = StringBuilder()
        for (ch in s) {
            val cp = when {
                style == 4 && ch in dsHoles -> dsHoles[ch]!!
                ch in 'A'..'Z' -> upper[style] + (ch - 'A')
                ch in 'a'..'z' -> lower[style] + (ch - 'a')
                ch in '0'..'9' && digit[style] != 0 -> digit[style] + (ch - '0')
                else -> ch.code
            }
            sb.appendCodePoint(cp)
        }
        return sb.toString()
    }
}
