package com.sojib.matraki

enum class KType { CHAR, SHIFT, DELETE, ENTER, SPACE, LANG, SYMBOLS, SYMBOLS2, ALPHA, EMOJI, PUNCT }

class Key(
    val label: String,
    val type: KType = KType.CHAR,
    val shiftLabel: String = label.uppercase(),
    val popup: List<String> = emptyList(),
    val weight: Float = 1f,
    val shiftPopup: List<String> = popup
) {
    // runtime geometry
    var x = 0f; var y = 0f; var w = 0f; var h = 0f
    fun hint(shift: Boolean): String? = (if (shift) shiftPopup else popup).firstOrNull()
}

enum class Mode(val short: String, val title: String) {
    ENGLISH("EN", "English"), PHONETIC("ফনেটিক", "ফনেটিক"), PROBHAT("প্রভাত", "প্রভাত"),
    UNIJOY("ইউনিজয়", "ইউনিজয়"), BORNO("বর্ণমালা", "বর্ণমালা")
}

object Layouts {
    private fun c(l: String, s: String = l.uppercase(), pop: String = "", spop: String? = null) =
        Key(l, KType.CHAR, s, pop.split(' ').filter { it.isNotEmpty() }, 1f,
            (spop ?: pop).split(' ').filter { it.isNotEmpty() })

    private val bnDigits = "১২৩৪৫৬৭৮৯০"
    private val enDigits = "1234567890"

    fun numberRow(bangla: Boolean): List<Key> = (0 until 10).map {
        val d = (if (bangla) bnDigits else enDigits)[it].toString()
        val alt = (if (bangla) enDigits else bnDigits)[it].toString()
        Key(d, KType.CHAR, d, listOf(alt))
    }

    private fun bottom(mode: Mode, punct: String, punctPop: String): List<Key> = listOf(
        Key("?123", KType.SYMBOLS, weight = 1.5f),
        Key(",", KType.CHAR, ",", listOf("😊", "?", "!", ";", ":", "'", "\""), 1f),
        Key(mode.short, KType.LANG, weight = 1.1f),
        Key(if (mode == Mode.ENGLISH) "English" else "বাংলা", KType.SPACE, weight = 4.4f),
        Key(punct, KType.PUNCT, punct, punctPop.split(' '), 1f),
        Key("⏎", KType.ENTER, weight = 1.5f)
    )

    private fun qwertyRows(): List<List<Key>> = listOf(
        listOf(c("q", pop = "1"), c("w", pop = "2"), c("e", pop = "3 é è ê ë"), c("r", pop = "4"), c("t", pop = "5"),
            c("y", pop = "6 ý"), c("u", pop = "7 ú ü û"), c("i", pop = "8 í ï î"), c("o", pop = "9 ó ö ô"), c("p", pop = "0")),
        listOf(c("a", pop = "@ á à â ä"), c("s", pop = "# ß"), c("d", pop = "$ ৳"), c("f", pop = "%"), c("g", pop = "&"),
            c("h", pop = "-"), c("j", pop = "+"), c("k", pop = "("), c("l", pop = ")")),
        listOf(Key("⇧", KType.SHIFT, weight = 1.5f), c("z", pop = "*"), c("x", pop = "\""), c("c", pop = "' ç"), c("v", pop = ":"),
            c("b", pop = ";"), c("n", pop = "! ñ"), c("m", pop = "?"), Key("⌫", KType.DELETE, weight = 1.5f))
    )

    fun english(): List<List<Key>> = qwertyRows() + listOf(bottom(Mode.ENGLISH, ".", ". ? ! , ' \" - @ / :"))

    /** Phonetic uses QWERTY with Bangla hints so the user sees what each key gives. */
    fun phonetic(): List<List<Key>> {
        val hints = mapOf("q" to "ক", "w" to "ও", "e" to "এ", "r" to "র", "t" to "ত", "y" to "য়", "u" to "উ", "i" to "ই", "o" to "অ", "p" to "প",
            "a" to "আ", "s" to "স", "d" to "দ", "f" to "ফ", "g" to "গ", "h" to "হ", "j" to "জ", "k" to "ক", "l" to "ল",
            "z" to "য", "x" to "ক্স", "c" to "চ", "v" to "ভ", "b" to "ব", "n" to "ন", "m" to "ম")
        val shiftHints = mapOf("T" to "ট", "D" to "ড", "N" to "ণ", "S" to "শ", "R" to "ড়", "O" to "ও", "I" to "ঈ", "U" to "ঊ", "Z" to "্য")
        val rows = qwertyRows().map { row ->
            row.map { k ->
                if (k.type != KType.CHAR) k else Key(k.label, KType.CHAR, k.shiftLabel,
                    listOfNotNull(hints[k.label]) + k.popup.take(1), 1f,
                    listOfNotNull(shiftHints[k.shiftLabel] ?: hints[k.label]) + k.popup.take(1))
            }
        }
        return rows + listOf(bottom(Mode.PHONETIC, "।", "। ? ! , ৳ - ঃ ঁ ্"))
    }

    private fun pc(l: String, s: String, pop: String = "", spop: String? = null) =
        c(l, s, if (pop.isEmpty()) s else pop, spop ?: "")

    /** Probhat — same key order as the standard Probhat layout (user's reference screenshot). */
    fun probhat(): List<List<Key>> = listOf(
        listOf(pc("দ", "ধ"), pc("ূ", "ঊ"), pc("ী", "ঈ"), pc("র", "ড়", "ড় ৰ র্য ৱ ্র র্", "ড় ৰ র্য ৱ ্র র্"), pc("ট", "ঠ"), pc("এ", "ঐ"),
            pc("ু", "উ"), pc("ি", "ই"), pc("ও", "ঔ"), pc("প", "ফ"), pc("ে", "ৈ"), pc("ো", "ৌ")),
        listOf(pw("া", "অ"), pw("স", "ষ"), pw("ড", "ঢ"), pw("ত", "থ", "থ ৎ", "ত ৎ"), pw("গ", "ঘ"), pw("হ", "ঃ"),
            pw("জ", "ঝ", "ঝ ঞ", "জ ঞ"), pw("ক", "খ", "খ ক্ষ", "ক ক্ষ"), pw("ল", "ং", "ং ঁ", "ল ঁ")),
        listOf(Key("⇧", KType.SHIFT, weight = 1.45f), pc("য়", "য", "্য য", "্য য়"), pc("শ", "ঢ়"), pc("চ", "ছ"), pc("আ", "ঋ"), pc("ব", "ভ"),
            pc("ন", "ণ", "ণ ঞ", "ন ঞ"), pc("ম", "ঙ"), pc("ৃ", "ৃ", "ঁ ৄ", "ঁ ৄ"), pc("্", "ঁ", "ৎ ঁ", "ৎ ্"), Key("⌫", KType.DELETE, weight = 1.45f)),
        bottom(Mode.PROBHAT, "।", ". । ? ! ৳ - ঃ ঁ ৎ")
    )

    /** Unijoy (Bijoy-style key positions, Unicode order). g = হসন্ত; হসন্ত + কার = স্বরবর্ণ (g f → আ). */
    fun unijoy(): List<List<Key>> = listOf(
        listOf(pc("ঙ", "ং", "ং ঁ"), pc("য", "য়"), pc("ড", "ঢ"), pc("প", "ফ"), pc("ট", "ঠ"), pc("চ", "ছ"), pc("জ", "ঝ"), pc("হ", "ঞ", "ঞ ঃ"), pc("গ", "ঘ"), pc("ড়", "ঢ়")),
        listOf(pc("ৃ", "র্", "র্ ঋ"), pc("ু", "ূ", "ূ উ ঊ"), pc("ি", "ী", "ী ই ঈ"), pc("া", "অ", "অ আ"), pc("্", "।"), pc("ব", "ভ"), pc("ক", "খ", "খ ক্ষ"), pc("ত", "থ", "থ ৎ"), pc("দ", "ধ")),
        listOf(Key("⇧", KType.SHIFT, weight = 1.45f), pc("্র", "্য"), pc("ও", "ৗ", "ৗ ঔ ো ৌ"), pc("ে", "ৈ", "ৈ এ ঐ"), pc("র", "ল"), pc("ন", "ণ"),
            pc("স", "ষ"), pc("ম", "শ"), Key("⌫", KType.DELETE, weight = 1.45f)),
        bottom(Mode.UNIJOY, "।", ". । ? ! ৳ - ঃ ঁ ৎ")
    )

    /** বর্ণমালা: letters in alphabet order — easiest for beginners. ⇧ = স্বরবর্ণ ও কার. */
    fun borno(): List<List<Key>> = listOf(
        "ক খ গ ঘ ঙ চ ছ জ ঝ ঞ".split(' ').zip("অ আ ই ঈ উ ঊ ঋ এ ঐ ও".split(' ')).map { (a, b) -> pc(a, b) },
        "ট ঠ ড ঢ ণ ত থ দ ধ ন".split(' ').zip("ঔ া ি ী ু ূ ৃ ে ৈ ো".split(' ')).map { (a, b) -> pc(a, b) },
        "প ফ ব ভ ম য র ল শ ষ".split(' ').zip("ৌ ্ ্য ্র র্ ক্ষ জ্ঞ শ্র ত্র ঙ্গ".split(' ')).map { (a, b) -> pc(a, b) },
        listOf(Key("⇧", KType.SHIFT, weight = 1.45f)) + "স হ ড় ঢ় য় ৎ ং ঃ".split(' ').zip("া ি ী ু ূ ে ো ঁ".split(' ')).map { (a, b) -> pc(a, b) } +
            Key("⌫", KType.DELETE, weight = 1.45f),
        bottom(Mode.BORNO, "।", ". । ? ! ৳ - ঃ ঁ ৎ")
    )

    private fun pw(l: String, s: String, pop: String = "", spop: String? = null): Key {
        val k = pc(l, s, pop, spop); return Key(k.label, k.type, k.shiftLabel, k.popup, 1.2f, k.shiftPopup)
    }

    fun symbols(mode: Mode): List<List<Key>> {
        val bn = mode != Mode.ENGLISH
        return listOf(
            numberRow(bn),
            "@ # ৳ & - + ( ) / _".split(' ').map { Key(it, KType.CHAR, it, if (it == "৳") listOf("$", "€", "£", "₹", "¥") else emptyList()) },
            listOf(Key("=\\<", KType.SYMBOLS2, weight = 1.5f)) +
                listOf("=", "*", "%", "\"", ":", ";").map { Key(it, KType.CHAR, it, if (it == "\"") listOf("'", "“", "”") else emptyList()) } +
                Key("!", KType.CHAR, "!", listOf("?", "¡", "¿")) + Key("?", KType.CHAR, "?", listOf("!", "'")) + Key("⌫", KType.DELETE, weight = 1.5f),
            listOf(Key("ABC", KType.ALPHA, weight = 1.5f), Key(",", KType.CHAR, ","), Key("😊", KType.EMOJI, weight = 1.1f),
                Key(" ", KType.SPACE, weight = 4.4f), Key(if (bn) "।" else ".", KType.CHAR, "."), Key("⏎", KType.ENTER, weight = 1.5f))
        )
    }

    /** Number pad for number / phone / date fields: always ASCII digits (apps reject Bangla digits there). */
    fun numpad(phone: Boolean): List<List<Key>> {
        fun d(l: String, pop: String = "") = Key(l, KType.CHAR, l, pop.split(' ').filter { it.isNotEmpty() })
        return if (phone) listOf(
            listOf(d("1"), d("2"), d("3"), d("+", "( )")),
            listOf(d("4"), d("5"), d("6"), d("-", "( )")),
            listOf(d("7"), d("8"), d("9"), Key("⌫", KType.DELETE)),
            listOf(d("*", "#"), d("0", "+"), d("#", "*"), Key("⏎", KType.ENTER)))
        else listOf(
            listOf(d("1"), d("2"), d("3"), d("-", "/ :")),
            listOf(d("4"), d("5"), d("6"), d(",", "/")),
            listOf(d("7"), d("8"), d("9"), Key("⌫", KType.DELETE)),
            listOf(Key("ABC", KType.ALPHA), d("0"), d(".", ": /"), Key("⏎", KType.ENTER)))
    }

    fun symbols2(mode: Mode): List<List<Key>> = listOf(
        "~ ` | • √ π ÷ × ¶ ∆".split(' ').map { Key(it, KType.CHAR, it) },
        "£ € $ ¢ ^ ° = { } \\".split(' ').map { Key(it, KType.CHAR, it) },
        listOf(Key("?123", KType.SYMBOLS, weight = 1.5f)) + "% © ® ™ ✓ [ ]".split(' ').map { Key(it, KType.CHAR, it) } +
            Key("⌫", KType.DELETE, weight = 1.5f),
        listOf(Key("ABC", KType.ALPHA, weight = 1.5f), Key("<", KType.CHAR, "<"), Key(">", KType.CHAR, ">"),
            Key(" ", KType.SPACE, weight = 4.4f), Key("…", KType.CHAR, "…"), Key("⏎", KType.ENTER, weight = 1.5f))
    )
}
