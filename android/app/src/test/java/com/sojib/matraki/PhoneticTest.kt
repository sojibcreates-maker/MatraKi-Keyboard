package com.sojib.matraki

import org.junit.Test
import java.io.File
import kotlin.math.ln

class PhoneticTest {
    @Test fun buildIndex() {
        val src = File("../data/bn_words.txt")
        val rows = src.readLines().mapNotNull { val p = it.split('\t'); if (p.size == 2) Triple(p[0], ln(p[1].toFloat() + 1f), Phonetic.signature(p[0])) else null }
        val sorted = rows.sortedWith(compareBy<Triple<String, Float, String>> { Phonetic.keyOf(it.third) }.thenByDescending { it.second })
        File("src/main/assets/bn_index.txt").writeText(sorted.joinToString("\n") { "${it.first}\t${"%.3f".format(java.util.Locale.US, it.second)}\t${it.third}" })
    }

    @Test fun smart() {
        val out = StringBuilder()
        for (t in listOf("=500*15%", "=10km", "=5kg", "=100c", "=1bigha", "=(2+3)*4", "!salam", "!sa", "@today", ":smile", ":ha")) out.append("$t -> ${SmartTools.smart(t, true, emptyList())}\n")
        for (r in listOf("500tk", "1la", "21she", "2ra", "ami")) out.append("$r -> ${SmartTools.phoneticSpecial(r)}\n")
        File("build/smart_out.txt").writeText(out.toString())
    }
}
