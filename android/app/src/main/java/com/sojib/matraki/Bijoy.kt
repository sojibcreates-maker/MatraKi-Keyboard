package com.sojib.matraki

/**
 * v3.12: Bijoy (SutonnyMJ ASCII) ⇄ Unicode Bangla converter, both directions, offline.
 * Glyph table: the widely used Abdullah Ibne Alam mapping (via bijoy2unicode, MPL-2.0), with the SutonnyMJ fixes
 * æ → ু (রু), ø → ্ল, ÿ → ক্ষ and Ö → ্র. The reordering (pre-base kars ি ে ৈ typed before their consonant cluster,
 * the reph © typed after it, ো/ৌ split into two glyphs) is MatraKi's own.
 * Unicode output uses the decomposed nukta forms (য + ়) like the keyboard's dictionary.
 * Glyph readings checked against real SutonnyMJ text: ² = ক্ষ্ম (লক্ষ্মী = j²x), è = ণ-fola (হ্ণ = nè, ক্ষ্ণ = ¶è).
 */
object Bijoy {
    private const val H = '\u09CD'      // হসন্ত
    private const val NUKTA = '\u09BC'
    private const val REPH = '\uE000'   // internal marker for © while reordering
    private const val ZWNJ = '\u200C'
    private const val ZWJ = '\u200D'

    private val fwd: Map<String, String> = linkedMapOf(
        "Av" to "\u0986", "A" to "\u0985", "B" to "\u0987", "C" to "\u0988", "D" to "\u0989", "E" to "\u098A", "F" to "\u098B", "G" to "\u098F",
        "H" to "\u0990", "I" to "\u0993", "J" to "\u0994", "K" to "\u0995", "L" to "\u0996", "M" to "\u0997", "N" to "\u0998", "O" to "\u0999",
        "P" to "\u099A", "Q" to "\u099B", "R" to "\u099C", "S" to "\u099D", "T" to "\u099E", "U" to "\u099F", "V" to "\u09A0", "W" to "\u09A1",
        "X" to "\u09A2", "Y" to "\u09A3", "Z" to "\u09A4", "_" to "\u09A5", "`" to "\u09A6", "a" to "\u09A7", "b" to "\u09A8", "c" to "\u09AA",
        "d" to "\u09AB", "e" to "\u09AC", "f" to "\u09AD", "g" to "\u09AE", "h" to "\u09AF", "i" to "\u09B0", "j" to "\u09B2", "k" to "\u09B6",
        "l" to "\u09B7", "m" to "\u09B8", "n" to "\u09B9", "o" to "\u09DC", "p" to "\u09DD", "q" to "\u09DF", "r" to "\u09CE", "s" to "\u0982",
        "t" to "\u0983", "u" to "\u0981", "0" to "\u09E6", "1" to "\u09E7", "2" to "\u09E8", "3" to "\u09E9", "4" to "\u09EA", "5" to "\u09EB",
        "6" to "\u09EC", "7" to "\u09ED", "8" to "\u09EE", "9" to "\u09EF", "\u2022" to "\u0999\u09CD", "v" to "\u09BE", "w" to "\u09BF",
        "x" to "\u09C0", "y" to "\u09C1", "z" to "\u09C1", "\u201C" to "\u09C1", "\u2013" to "\u09C1", "~" to "\u09C2", "\u0192" to "\u09C2",
        "\u201A" to "\u09C2", "\u201E\u201E" to "\u09C3", "\u201E" to "\u09C3", "\u2026" to "\u09C3", "\u2020" to "\u09C7", "\u2021" to "\u09C7",
        "\u02C6" to "\u09C8", "\u2030" to "\u09C8", "\u0160" to "\u09D7", "|" to "\u0964", "&" to "\u09CD\u200C", "^" to "\u09CD\u09AC",
        "\u2018" to "\u09CD\u09A4\u09C1", "\u2019" to "\u09CD\u09A5", "\u2039" to "\u09CD\u0995", "\u0152" to "\u09CD\u0995\u09CD\u09B0",
        "\u201D" to "\u099A\u09CD", "\u2014" to "\u09CD\u09A4", "\u02DC" to "\u09A6\u09CD", "\u2122" to "\u09A6\u09CD", "\u0161" to "\u09A8\u09CD",
        "\u203A" to "\u09A8\u09CD", "\u0153" to "\u09CD\u09A8", "\u0178" to "\u09CD\u09AC", "\u00A1" to "\u09CD\u09AC", "\u00A2" to "\u09CD\u09AD",
        "\u00A3" to "\u09CD\u09AD\u09CD\u09B0", "\u00A4" to "\u09AE\u09CD", "\u00A5" to "\u09CD\u09AE", "\u00A6" to "\u09CD\u09AC",
        "\u00A7" to "\u09CD\u09AE", "\u00A8" to "\u09CD\u09AF", "\u00A9" to "\u09B0\u09CD", "\u00AA" to "\u09CD\u09B0", "\u00AB" to "\u09CD\u09B0",
        "\u00AC" to "\u09CD\u09B2", "\u00AD" to "\u09CD\u09B2", "\u00AE" to "\u09B7\u09CD", "\u00AF" to "\u09B8\u09CD",
        "\u00B0" to "\u0995\u09CD\u0995", "\u00B1" to "\u0995\u09CD\u099F", "\u00B2" to "\u0995\u09CD\u09B7\u09CD\u09AE",
        "\u00B3" to "\u0995\u09CD\u09A4", "\u00B4" to "\u0995\u09CD\u09AE", "\u00B5" to "\u0995\u09CD\u09B0", "\u00B6" to "\u0995\u09CD\u09B7",
        "\u00B7" to "\u0995\u09CD\u09B8", "\u00B8" to "\u0997\u09C1", "\u00B9" to "\u099C\u09CD\u099E", "\u00BA" to "\u0997\u09CD\u09A6",
        "\u00BB" to "\u0997\u09CD\u09A7", "\u00BC" to "\u0999\u09CD\u0995", "\u00BD" to "\u0999\u09CD\u0997", "\u00BE" to "\u099C\u09CD\u099C",
        "\u00BF" to "\u09CD\u09A4\u09CD\u09B0", "\u00C0" to "\u099C\u09CD\u099D", "\u00C1" to "\u099C\u09CD\u099E", "\u00C2" to "\u099E\u09CD\u099A",
        "\u00C3" to "\u099E\u09CD\u099B", "\u00C4" to "\u099E\u09CD\u099C", "\u00C5" to "\u099E\u09CD\u099D", "\u00C6" to "\u099F\u09CD\u099F",
        "\u00C7" to "\u09A1\u09CD\u09A1", "\u00C8" to "\u09A3\u09CD\u099F", "\u00C9" to "\u09A3\u09CD\u09A0", "\u00CA" to "\u09A3\u09CD\u09A1",
        "\u00CB" to "\u09A4\u09CD\u09A4", "\u00CC" to "\u09A4\u09CD\u09A5", "\u00CD" to "\u09A4\u09CD\u09AE", "\u00CE" to "\u09A4\u09CD\u09B0",
        "\u00CF" to "\u09A6\u09CD\u09A6", "\u00D0" to "-", "\u00D1" to "-", "\u00D2" to "\u0022", "\u00D3" to "\u0022", "\u00D4" to "'",
        "\u00D5" to "'", "\u00D6" to "\u09CD\u09B0", "\u00D7" to "\u09A6\u09CD\u09A7", "\u00D8" to "\u09A6\u09CD\u09AC",
        "\u00D9" to "\u09A6\u09CD\u09AE", "\u00DA" to "\u09A8\u09CD\u09A0", "\u00DB" to "\u09A8\u09CD\u09A1", "\u00DC" to "\u09A8\u09CD\u09A7",
        "\u00DD" to "\u09A8\u09CD\u09B8", "\u00DE" to "\u09AA\u09CD\u099F", "\u00DF" to "\u09AA\u09CD\u09A4", "\u00E0" to "\u09AA\u09CD\u09AA",
        "\u00E1" to "\u09AA\u09CD\u09B8", "\u00E2" to "\u09AC\u09CD\u099C", "\u00E3" to "\u09AC\u09CD\u09A6", "\u00E4" to "\u09AC\u09CD\u09A7",
        "\u00E5" to "\u09AD\u09CD\u09B0", "\u00E6" to "\u09C1", "\u00E7" to "\u09AE\u09CD\u09AB", "\u00E8" to "\u09CD\u09A3",
        "\u00E9" to "\u09B2\u09CD\u0995", "\u00EA" to "\u09B2\u09CD\u0997", "\u00EB" to "\u09B2\u09CD\u099F", "\u00EC" to "\u09B2\u09CD\u09A1",
        "\u00ED" to "\u09B2\u09CD\u09AA", "\u00EE" to "\u09B2\u09CD\u09AB", "\u00EF" to "\u09B6\u09C1", "\u00F0" to "\u09B6\u09CD\u099A",
        "\u00F1" to "\u09B6\u09CD\u099B", "\u00F2" to "\u09B7\u09CD\u09A3", "\u00F3" to "\u09B7\u09CD\u099F", "\u00F4" to "\u09B7\u09CD\u09A0",
        "\u00F5" to "\u09B7\u09CD\u09AB", "\u00F6" to "\u09B8\u09CD\u0996", "\u00F7" to "\u09B8\u09CD\u099F", "\u00F8" to "\u09CD\u09B2",
        "\u00F9" to "\u09B8\u09CD\u09AB", "\u00FA" to "\u09CD\u09AA", "\u00FB" to "\u09B9\u09C1", "\u00FC" to "\u09B9\u09C3",
        "\u00FD" to "\u09B9\u09CD\u09A8", "\u00FE" to "\u09B9\u09CD\u09AE", "\u00FF" to "\u0995\u09CD\u09B7"
    ).also {
        // decomposed nukta letters (the dictionary and the keyboard write them this way)
        it["o"] = "\u09A1\u09BC"; it["p"] = "\u09A2\u09BC"; it["q"] = "\u09AF\u09BC"
        it["\u00A9"] = REPH.toString()
    }

    private val rev: Map<String, String> = linkedMapOf(
        "\u0964" to "|", "\u2018" to "\u00D4", "\u2019" to "\u00D5", "\u201C" to "\u00D2", "\u201D" to "\u00D3",
        "\u09CD\u09B0\u09CD\u09AF" to "\u00AA\u00A8", "\u09AE\u09CD\u09AA\u09CD\u09B0" to "\u00A4c\u00D6", "\u09B0\u200C\u09CD\u09AF" to "i\u00A8",
        "\u0995\u09CD\u09B7\u09CD\u09AE" to "\u00B2", "\u0995\u09CD\u09B7\u09CD\u09A3" to "\u00B6\u00E8", "\u0995\u09CD\u0995" to "\u00B0", "\u0995\u09CD\u099F" to "\u00B1",
        "\u0995\u09CD\u09A4" to "\u00B3", "\u0995\u09CD\u09AC" to "K\u00A1", "\u09B8\u09CD\u0995\u09CD\u09B0" to "\u00AF\u0152",
        "\u0995\u09CD\u09B0" to "\u00B5", "\u0995\u09CD\u09B2" to "K\u00AC", "\u0995\u09CD\u09B7" to "\u00FF", "\u0995\u09CD\u09B8" to "\u00B7",
        "\u0997\u09C1" to "\u00B8", "\u0997\u09CD\u09A7" to "\u00BB", "\u0997\u09CD\u09A8" to "M\u0153", "\u0997\u09CD\u09AE" to "M\u00A5",
        "\u0997\u09CD\u09B2" to "M\u00AD", "\u0997\u09CD\u09B0\u09C1" to "M\u00AAy", "\u0999\u09CD\u0995" to "\u00BC",
        "\u0999\u09CD\u0995\u09CD\u09B7" to "\u2022\u00B6", "\u0999\u09CD\u0996" to "\u2022L", "\u0999\u09CD\u0997" to "\u00BD",
        "\u0999\u09CD\u0998" to "\u2022N", "\u099A\u09CD\u099B\u09CD\u09AC" to "\u201DQ\u00A1", "\u099A\u09CD\u099A" to "\u201DP",
        "\u099A\u09CD\u099B" to "\u201DQ", "\u099A\u09CD\u099E" to "\u201DT", "\u099C\u09CD\u099C\u09CD\u09AC" to "\u00BE\u00A1",
        "\u099C\u09CD\u099C" to "\u00BE", "\u099C\u09CD\u099D" to "\u00C0", "\u099C\u09CD\u099E" to "\u00C1", "\u099C\u09CD\u09AC" to "R\u00A1",
        "\u099E\u09CD\u099A" to "\u00C2", "\u099E\u09CD\u099B" to "\u00C3", "\u099E\u09CD\u099C" to "\u00C4", "\u099E\u09CD\u099D" to "\u00C5",
        "\u099F\u09CD\u099F" to "\u00C6", "\u099F\u09CD\u09AC" to "U\u00A1", "\u099F\u09CD\u09AE" to "U\u00A5", "\u09A1\u09CD\u09A1" to "\u00C7",
        "\u09A3\u09CD\u099F" to "\u00C8", "\u09A3\u09CD\u09A3" to "Y\u00E8", "\u09A3\u09CD\u09A0" to "\u00C9", "\u09A8\u09CD\u09B8" to "\u00DD", "\u09A3\u09CD\u09A1" to "\u00CA",
        "\u09A8\u09CD\u09A4\u09C1" to "\u0161\u2018", "\u09A3\u09CD\u09AC" to "Y^", "\u09A4\u09CD\u09A4\u09CD\u09AC" to "\u00CB\u00A1",
        "\u09A4\u09CD\u09A4" to "\u00CB", "\u09A4\u09CD\u09A5" to "\u00CC", "\u09A4\u09CD\u09A8" to "Z\u0153", "\u09A4\u09CD\u09AE" to "Z\u00A5",
        "\u09A8\u09CD\u09A4\u09CD\u09AC" to "\u0161\u2014\u00A1", "\u09A4\u09CD\u09AC" to "Z\u00A1", "\u09A5\u09CD\u09AC" to "_\u00A1",
        "\u09A6\u09CD\u0997" to "\u02DCM", "\u09A6\u09CD\u0998" to "\u02DCN", "\u09A6\u09CD\u09A6" to "\u00CF", "\u09A6\u09CD\u09A7" to "\u00D7",
        "\u09A6\u09CD\u09AC" to "\u00D8", "\u09A6\u09CD\u09AD" to "\u2122\u00A2", "\u09A6\u09CD\u09AE" to "\u00D9",
        "\u09A6\u09CD\u09B0\u09C1" to "`\u00AA\u201C", "\u09A7\u09CD\u09AC" to "a\u0178", "\u09A7\u09CD\u09AE" to "a\u00A5",
        "\u09A8\u09CD\u099F" to "\u203AU", "\u09A8\u09CD\u09A0" to "\u00DA", "\u09A8\u09CD\u09A1" to "\u00DB",
        "\u09A8\u09CD\u09A4\u09CD\u09B0" to "\u0161\u00BF", "\u09A8\u09CD\u09A4" to "\u0161\u2014", "\u09B8\u09CD\u09A4\u09CD\u09B0" to "\u00AF\u00BF",
        "\u09A4\u09CD\u09B0" to "\u00CE", "\u09A8\u09CD\u09A5" to "\u0161\u2019", "\u09A8\u09CD\u09A6" to "\u203A`",
        "\u09A8\u09CD\u09A6\u09CD\u09AC" to "\u203A\u00D8", "\u09A8\u09CD\u09A7" to "\u00DC", "\u09A8\u09CD\u09A8" to "b\u0153",
        "\u09A8\u09CD\u09AC" to "\u0161^", "\u09A8\u09CD\u09AE" to "b\u00A5", "\u09AA\u09CD\u099F" to "\u00DE", "\u09AA\u09CD\u09A4" to "\u00DF",
        "\u09AA\u09CD\u09A8" to "c\u0153", "\u09AA\u09CD\u09AA" to "\u00E0", "\u09AA\u09CD\u09B2" to "c\u00AD", "\u09AA\u09CD\u09B8" to "\u00E1",
        "\u09AB\u09CD\u09B2" to "d\u00AC", "\u09AC\u09CD\u099C" to "\u00E2", "\u09AC\u09CD\u09A6" to "\u00E3", "\u09AC\u09CD\u09A7" to "\u00E4",
        "\u09AC\u09CD\u09AC" to "e\u0178", "\u09AC\u09CD\u09B2" to "e\u00AD", "\u09AD\u09CD\u09B0" to "\u00E5", "\u09AE\u09CD\u09A8" to "g\u0153",
        "\u09AE\u09CD\u09AA" to "\u00A4\u00FA", "\u09AE\u09CD\u09AB" to "\u00E7", "\u09AE\u09CD\u09AC" to "\u00A4^",
        "\u09AE\u09CD\u09AD" to "\u00A4\u00A2", "\u09AE\u09CD\u09AD\u09CD\u09B0" to "\u00A4\u00A3", "\u09AE\u09CD\u09AE" to "\u00A4\u00A7",
        "\u09AE\u09CD\u09B2" to "\u00A4\u00AD", "\u09CD\u09B0" to "\u00D6", "\u09B0\u09C1" to "i\u201C", "\u09B0\u09C2" to "i\u0192",
        "\u09B2\u09CD\u0995" to "\u00E9", "\u09B2\u09CD\u0997" to "\u00EA", "\u09B2\u09CD\u099F" to "\u00EB", "\u09B2\u09CD\u09A1" to "\u00EC",
        "\u09B2\u09CD\u09AA" to "\u00ED", "\u09B2\u09CD\u09AB" to "\u00EE", "\u09B2\u09CD\u09AC" to "j\u00A6", "\u09B2\u09CD\u09AE" to "j\u00A5",
        "\u09B2\u09CD\u09B2" to "j\u00AD", "\u09B6\u09C1" to "\u00EF", "\u09B6\u09CD\u099A" to "\u00F0", "\u09B6\u09CD\u09A8" to "k\u0153",
        "\u09B6\u09CD\u09AC" to "k\u00A6", "\u09B6\u09CD\u09AE" to "k\u00A5", "\u09B6\u09CD\u09B2" to "k\u00AD",
        "\u09B7\u09CD\u0995" to "\u00AE\u2039", "\u09B7\u09CD\u0995\u09CD\u09B0" to "\u00AE\u0152", "\u09B7\u09CD\u099F" to "\u00F3",
        "\u09B7\u09CD\u09A0" to "\u00F4", "\u09B7\u09CD\u09A3" to "\u00F2", "\u09B7\u09CD\u09AA" to "\u00AE\u00FA", "\u09B7\u09CD\u09AB" to "\u00F5",
        "\u09B7\u09CD\u09AE" to "\u00AE\u00A7", "\u09B8\u09CD\u0995" to "\u00AF\u2039", "\u09B8\u09CD\u099F" to "\u00F7",
        "\u09B8\u09CD\u0996" to "\u00F6", "\u09B8\u09CD\u09A4" to "\u00AF\u2014", "\u09B8\u09CD\u09A4\u09C1" to "\u00AF\u2018",
        "\u09B8\u09CD\u09A5" to "\u00AF\u2019", "\u09B8\u09CD\u09A8" to "m\u0153", "\u09B8\u09CD\u09AA" to "\u00AF\u00FA",
        "\u09B8\u09CD\u09AB" to "\u00F9", "\u09B8\u09CD\u09AC" to "\u00AF^", "\u09B8\u09CD\u09AE" to "\u00AF\u00A7",
        "\u09B8\u09CD\u09B2" to "\u00AF\u00AD", "\u09B9\u09C1" to "\u00FB", "\u09B9\u09CD\u09A3" to "n\u00E8", "\u09B9\u09CD\u09AC" to "n\u0178",
        "\u09B9\u09CD\u09A8" to "\u00FD", "\u09B9\u09CD\u09AE" to "\u00FE", "\u09B9\u09CD\u09B2" to "n\u00AC", "\u09B9\u09C3" to "\u00FC",
        "\u09B0\u09CD" to "\u00A9", "\u09CD\u09AF" to "\u00A8", "\u09CD" to "&", "\u0986" to "Av", "\u0985" to "A", "\u0987" to "B", "\u0988" to "C",
        "\u0989" to "D", "\u098A" to "E", "\u098B" to "F", "\u098F" to "G", "\u0990" to "H", "\u0993" to "I", "\u0994" to "J", "\u0995" to "K",
        "\u0996" to "L", "\u0997" to "M", "\u0998" to "N", "\u0999" to "O", "\u099A" to "P", "\u099B" to "Q", "\u099C" to "R", "\u099D" to "S",
        "\u099E" to "T", "\u099F" to "U", "\u09A0" to "V", "\u09A1" to "W", "\u09A2" to "X", "\u09A3" to "Y", "\u09A4" to "Z", "\u09A5" to "_",
        "\u09A6" to "`", "\u09A7" to "a", "\u09A8" to "b", "\u09AA" to "c", "\u09AB" to "d", "\u09AC" to "e", "\u09AD" to "f", "\u09AE" to "g",
        "\u09AF" to "h", "\u09B0" to "i", "\u09B2" to "j", "\u09B6" to "k", "\u09B7" to "l", "\u09B8" to "m", "\u09B9" to "n", "\u09DC" to "o",
        "\u09DD" to "p", "\u09DF" to "q", "\u09CE" to "r", "\u09E6" to "0", "\u09E7" to "1", "\u09E8" to "2", "\u09E9" to "3", "\u09EA" to "4",
        "\u09EB" to "5", "\u09EC" to "6", "\u09ED" to "7", "\u09EE" to "8", "\u09EF" to "9", "\u09BE" to "v", "\u09BF" to "w", "\u09C0" to "x",
        "\u09C1" to "y", "\u09C2" to "~", "\u09C3" to "\u2026", "\u09C7" to "\u2021", "\u09C8" to "\u02C6", "\u09D7" to "\u0160", "\u0982" to "s",
        "\u0983" to "t", "\u0981" to "u"
    ).also {
        it["\u09A1\u09BC"] = "o"; it["\u09A2\u09BC"] = "p"; it["\u09AF\u09BC"] = "q"
        it["\u09DC"] = "o"; it["\u09DD"] = "p"; it["\u09DF"] = "q"
        it["\u09CD"] = "&"
    }

    private val fwdMax = fwd.keys.maxOf { it.length }
    private val revMax = rev.keys.maxOf { it.length }

    private val pre = listOf("yy" to "y", "vv" to "v", "\u201E\u201E" to "\u201E", "\u00AD\u00AD" to "\u00AD", "y&" to "y", "\u201E&" to "\u201E",
        "uy" to "yu", "u\u201C" to "\u201Cu", "u\u2013" to "\u2013u", "u\u0192" to "\u0192u", "u\u201A" to "\u201Au", "uv" to "vu",
        "u\u2026" to "\u2026u", "u\u201E" to "\u201Eu", "uz" to "zu", "ux" to "xu", "u~" to "~u", "\u2021u" to "u\u2021", "\u2020u" to "u\u2020", "wu" to "uw")

    fun isConsonant(c: Char) = c in '\u0995'..'\u09B9' || c == '\u09CE' || c in '\u09DC'..'\u09DF'
    private fun isPreKar(c: Char) = c == '\u09BF' || c == '\u09C7' || c == '\u09C8'
    private fun isPostKar(c: Char) = c == '\u09BE' || c == '\u09C0' || c == '\u09C1' || c == '\u09C2' || c == '\u09C3' || c == '\u09D7' || c == '\u09CB' || c == '\u09CC'
    private fun isKar(c: Char) = isPreKar(c) || isPostKar(c)
    private fun isSign(c: Char) = c == '\u0981' || c == '\u0982' || c == '\u0983'

    // ordinary English words full of kar-looking letters (v w x y z) that are not Bijoy
    private val englishWords = setOf(
        "yes", "no", "wow", "sorry", "my", "very", "happy", "family", "hello", "thanks", "thank", "you", "please",
        "ok", "okay", "bye", "good", "morning", "night", "love", "way", "away", "why", "how", "what", "when", "where",
        "who", "this", "that", "the", "and", "for", "are", "was", "with", "have", "will", "your", "yours", "welcome",
        "yellow", "window", "yesterday", "today", "tomorrow", "birthday", "xyz", "lol", "omg", "haha", "hmm", "yeah",
        "yep", "nope", "wax", "cow", "new", "now", "few", "saw", "law", "own", "two", "six", "fix", "box", "next",
        "text", "every", "over", "ever", "never", "always", "really", "only", "any", "many", "day", "may", "say",
        "try", "buy", "guy", "boy", "toy", "joy", "key", "eye", "wowy", "yoyo"
    )

    /**
     * Looks like Bijoy text: no Bangla, and enough kar letters (v w x y z), Bijoy-only glyphs (‡ † ¨ ¶ ÿ …)
     * or Bijoy punctuation (_ ` ~ |) that ordinary English ("very happy", "my family", "wow") does not pass.
     * A non-Latin glyph counts double; a Latin-1 letter (é in "café") only single, since è/é/ÿ are also glyphs.
     */
    fun looksBijoy(s: String): Boolean {
        if (s.any { it in '\u0980'..'\u09FF' }) return false
        var ascii = 0; var glyphs = 0; var score = 0
        for (c in s) {
            when {
                c in 'a'..'z' -> { ascii++; if (c in "vwxyz") score++ }
                c in 'A'..'Z' -> ascii++
                c.code in 0xA1..0xBF || (c.code in 0xD0..0xDF && c != '\u00D7') ||
                    c in "\u2021\u2020\u02C6\u2030\u0160\u2039\u0152\u0161\u203A\u0153\u0178\u2022\u2026" -> { glyphs++; score += 2 }
                c.code in 0xC0..0xCF || c.code in 0xE0..0xFF -> { glyphs++; score++ }
                c in "_`~|" -> score++
            }
        }
        val letters = ascii + glyphs
        if (letters < 2) return false
        if (glyphs == 0) {
            val words = s.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
            if (words.isNotEmpty() && words.all { it in englishWords }) return false
        }
        return score * 20 >= letters * 7
    }

    /** End index (exclusive) of the consonant cluster starting at i: C(়)(্C(়))* */
    private fun clusterEnd(s: CharSequence, i: Int): Int {
        var j = i
        if (j >= s.length || !isConsonant(s[j])) return i
        j++
        if (j < s.length && s[j] == NUKTA) j++
        while (j + 1 < s.length && s[j] == H && isConsonant(s[j + 1])) {
            j += 2
            if (j < s.length && s[j] == NUKTA) j++
        }
        return j
    }

    fun toUnicode(src: String): String {
        if (src.isEmpty()) return src
        var s = src
        for ((a, b) in pre) s = s.replace(a, b)
        // greedy longest match
        val m = StringBuilder(s.length * 2)
        var i = 0
        while (i < s.length) {
            var done = false
            var len = minOf(fwdMax, s.length - i)
            while (len > 0) {
                val v = fwd[s.substring(i, i + len)]
                if (v != null) { m.append(v); i += len; done = true; break }
                len--
            }
            if (!done) { m.append(s[i]); i++ }
        }
        // half-forms followed by a phala glyph («¤» ম্ + «ú» ্প) give a double হসন্ত
        run { var k = m.indexOf("\u09CD\u09CD"); while (k >= 0) { m.deleteCharAt(k); k = m.indexOf("\u09CD\u09CD") } }
        // «&» is a plain explicit হসন্ত: the ZWNJ in its glyph value would block conjunct formation
        // (অ্যাপ → অ্‌যাপ) and stop pre-kar reordering at the first consonant (বিঘ্নিত → বিঘি্‌নত)
        run { var k = m.indexOf("\u09CD\u200C"); while (k >= 0) { m.deleteCharAt(k + 1); k = m.indexOf("\u09CD\u200C", k) } }
        // pre-base kars: move after the consonant cluster (keeping ঁ after the kar), ে+া → ো, ে+ৗ → ৌ
        val a = StringBuilder(m.length)
        i = 0
        while (i < m.length) {
            val c = m[i]
            if (isPreKar(c)) {
                var k = i + 1
                val signs = StringBuilder()
                while (k < m.length && m[k] == '\u0981') { signs.append(m[k]); k++ }
                val e = clusterEnd(m, k)
                if (e > k) {
                    a.append(m, k, e)
                    var next = e
                    // a reph typed right after the cluster stays after the kar (moved later)
                    val reph = next < m.length && m[next] == REPH
                    if (reph) next++
                    when {
                        c == '\u09C7' && next < m.length && m[next] == '\u09BE' -> { a.append('\u09CB'); next++ }
                        c == '\u09C7' && next < m.length && m[next] == '\u09D7' -> { a.append('\u09CC'); next++ }
                        else -> a.append(c)
                    }
                    if (reph) a.append(REPH)
                    a.append(signs)
                    i = next; continue
                }
                a.append(c); a.append(signs); i = k; continue
            }
            a.append(c); i++
        }
        // reph: «র্» goes in front of the cluster it was typed after
        val b = StringBuilder(a)
        var p = b.indexOf(REPH.toString())
        while (p >= 0) {
            b.deleteCharAt(p)
            var q = p
            while (q > 0 && (isKar(b[q - 1]) || isSign(b[q - 1]))) q--
            // walk back over C(়)(্C(়))*
            var st = q
            while (true) {
                var t = st
                if (t > 0 && b[t - 1] == NUKTA) t--
                if (t > 0 && isConsonant(b[t - 1])) t-- else break
                st = t
                if (st >= 2 && b[st - 1] == H) {
                    var t2 = st - 1
                    if (t2 > 0 && b[t2 - 1] == NUKTA) t2--
                    if (t2 > 0 && isConsonant(b[t2 - 1])) { st -= 1; continue }
                }
                break
            }
            b.insert(st, "\u09B0\u09CD")
            p = b.indexOf(REPH.toString())
        }
        var out = b.toString()
            .replace("\u09CD\u09CD", "\u09CD")
            .replace("\u0985\u09BE", "\u0986")
        // kar typed before a phala: «কা্য» → «ক্যা»
        out = Regex("([\u09BE\u09C0\u09C1\u09C2\u09C3])\u09CD([\u0995-\u09B9])").replace(out) { "\u09CD" + it.groupValues[2] + it.groupValues[1] }
        // ঃ used as a colon after digits or a space
        out = Regex("([\u09E6-\u09EF ])\u0983").replace(out) { it.groupValues[1] + ":" }
        return out
    }

    private fun revLookup(s: String, from: Int, to: Int, out: StringBuilder) {
        var i = from
        while (i < to) {
            var len = minOf(revMax, to - i)
            var done = false
            while (len > 0) {
                val v = rev[s.substring(i, i + len)]
                if (v != null) { out.append(v); i += len; done = true; break }
                len--
            }
            if (!done) { out.append(s[i]); i++ }
        }
    }

    fun toBijoy(src: String): String {
        if (src.isEmpty()) return src
        val s = src.replace("\u09DC", "\u09A1\u09BC").replace("\u09DD", "\u09A2\u09BC").replace("\u09DF", "\u09AF\u09BC")
            .replace("\u09CB", "\u09C7\u09BE").replace("\u09CC", "\u09C7\u09D7")
            .replace("\u09B0\u200C\u09CD\u09AF", "\u09B0\u09CD\u200C\u09AF") // র‌্য
        val out = StringBuilder(s.length * 2)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == ZWJ) { i++; continue }
            if (c == '\u09B0' && i + 2 < s.length && s[i + 1] == H && s[i + 2] == ZWNJ) { // র‌্য
                out.append("i"); i += 3; continue
            }
            var reph = false
            var st = i
            if (c == '\u09B0' && i + 2 < s.length && s[i + 1] == H && isConsonant(s[i + 2])) { reph = true; st = i + 2 }
            if (isConsonant(s[st])) {
                val e = clusterEnd(s, st)
                var k = e
                var preKar: Char? = null; var postKar: Char? = null
                if (k < s.length && isPreKar(s[k])) {
                    preKar = s[k]; k++
                    if (preKar == '\u09C7' && k < s.length && (s[k] == '\u09BE' || s[k] == '\u09D7')) { postKar = s[k]; k++ }
                } else if (k < s.length && isPostKar(s[k])) { postKar = s[k]; k++ }
                if (preKar != null) out.append(rev[preKar.toString()])
                val withKar = if (postKar != null && preKar == null) rev[s.substring(st, e) + postKar] else null
                if (withKar != null) {
                    out.append(withKar); if (reph) out.append('\u00A9')
                } else {
                    revLookup(s, st, e, out)
                    if (reph) out.append('\u00A9')
                    if (postKar != null) out.append(rev[postKar.toString()])
                }
                i = k; continue
            }
            if (c == ZWNJ) { i++; continue }
            revLookup(s, i, i + 1, out); i++
        }
        return out.toString()
    }
}
