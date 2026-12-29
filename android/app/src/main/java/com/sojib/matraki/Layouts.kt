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
    /** v3.14: row index, set by KeyboardView.layoutKeys (no per-frame search for the pressed key's row) */
    var row = -1
    /** v4.1: where the label was drawn (RGB-wave labels are drawn live there); ls = 0 until drawn. */
    var lx = 0f; var ly = 0f; var ls = 0f
    fun hint(shift: Boolean): String? = (if (shift) shiftPopup else popup).firstOrNull()
    // v3.14: what a swipe-up types, worked out once per key and shift state (it was a filtered list on every move event)
    private var swipeDone = 0; private var swipeN: String? = null; private var swipeS: String? = null
    fun swipeAlt(shift: Boolean): String? {
        val bit = if (shift) 2 else 1
        if (swipeDone and bit == 0) {
            val pop = (if (shift) shiftPopup else popup).filter { it.isNotEmpty() }
            val r = pop.firstOrNull { p -> p.none { it.isLetter() } } ?: pop.firstOrNull()
            if (shift) swipeS = r else swipeN = r
            swipeDone = swipeDone or bit
        }
        return if (shift) swipeS else swipeN
    }
}

enum class Mode(val short: String, val title: String) {
    ENGLISH("EN", "English"), PHONETIC("ফনেটিক", "ফনেটিক"), PROBHAT("প্রভাত", "প্রভাত"),
    UNIJOY("ইউনিজয়", "ইউনিজয়"), BORNO("বর্ণমালা", "বর্ণমালা"),
    JATIYA("জাতীয়", "জাতীয়"), BIJOY("বিজয়", "বিজয়"), INSCRIPT("ইনস্ক্রিপ্ট", "ইনস্ক্রিপ্ট"), AVRO_EASY("অভ্র", "অভ্র ইজি"),
    HANDWRITING("হাতে", "হাতে লেখা"),
    /** v3.17 Arabic (standard Arabic 101 positions); in the language cycle only when turned on (default off). */
    ARABIC("عربي", "العربية");
    /** Fixed Bangla layouts whose keys type Bangla letters directly (word buffer + dictionary completions). */
    val fixedBangla get() = this == PROBHAT || this == UNIJOY || this == BORNO || this == JATIYA || this == BIJOY || this == INSCRIPT || this == AVRO_EASY
}

/**
 * v3.17: which layouts the language (🌐) key cycles through. Pure (unit-tested): the enabled set in [Mode] order;
 * when nothing valid is saved, every layout except the opt-in Arabic one, so an existing user's cycle never changes.
 */
object LangCycle {
    val optIn = setOf(Mode.ARABIC)
    fun enabled(saved: Set<String>): List<Mode> =
        Mode.values().filter { it.name in saved }.ifEmpty { Mode.values().filter { it !in optIn } }
    fun next(saved: Set<String>, current: Mode): Mode {
        val l = enabled(saved)
        return l[(l.indexOf(current) + 1).mod(l.size)]
    }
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

    /**
     * Probhat: key map checked against the standard (xkeyboard-config symbols/in, ben_probhat, 2026-12-03):
     * Q row দ/ধ ূ/ঊ ী/ঈ র/ড় ট/ঠ এ/ঐ ু/উ ি/ই ও/ঔ প/ফ ে/ৈ ো/ৌ · A row া/অ স/ষ ড/ঢ ত/থ গ/ঘ হ/ঃ জ/ঝ ক/খ ল/ং ·
     * Z row য়/য শ/ঢ় চ/ছ আ/ঋ ব/ভ ন/ণ ম/ঙ, then the standard ,/ৃ key as ৃ, and ্ (standard /) with ঁ (standard ⇧.).
     * The number-row letters (⇧7 ঞ, ⇧8 ৎ, ⇧4 ৳) and AltGr extras (ৗ ঌ ৠ ৄ ঽ ঢ়) are on long-press, plus common juktakkhor.
     */
    fun probhat(): List<List<Key>> = listOf(
        listOf(pc("দ", "ধ", "ধ দ্ধ দ্দ দ্ব", "দ দ্ধ দ্দ দ্ব"), pc("ূ", "ঊ", "ঊ উ ু", "ূ উ ু"), pc("ী", "ঈ", "ঈ ই ি", "ী ই ি"),
            pc("র", "ড়", "ড় র্ ্র র্য ৰ ৱ", "র র্ ্র র্য ৰ ৱ"), pc("ট", "ঠ", "ঠ ট্ট ট্র", "ট ট্ট ট্র"), pc("এ", "ঐ", "ঐ ে ৈ", "এ ে ৈ"),
            pc("ু", "উ", "উ ঊ ূ", "ু ঊ ূ"), pc("ি", "ই", "ই ঈ ী", "ি ঈ ী"), pc("ও", "ঔ", "ঔ ো ৌ", "ও ো ৌ"), pc("প", "ফ", "ফ প্র প্ত প্প", "প প্র প্ত প্প"),
            pc("ে", "ৈ", "ৈ এ ঐ", "ে এ ঐ"), pc("ো", "ৌ", "ৌ ও ঔ ৗ", "ো ও ঔ ৗ")),
        listOf(pw("া", "অ", "অ আ ঌ ৠ", "া আ ঌ ৠ"), pw("স", "ষ", "ষ স্ত স্থ স্ক", "স স্ত স্থ ষ্ট"), pw("ড", "ঢ", "ঢ ড্ড ৄ", "ড ড্ড ৄ"),
            pw("ত", "থ", "থ ৎ ত্ত ত্র", "ত ৎ ত্ত ত্র"), pw("গ", "ঘ", "ঘ গ্র গ্ন", "গ গ্র গ্ন"), pw("হ", "ঃ", "ঃ ঽ হ্ম", "হ ঽ হ্ম"),
            pw("জ", "ঝ", "ঝ ঞ জ্ঞ জ্জ", "জ ঞ জ্ঞ জ্জ"), pw("ক", "খ", "খ ক্ষ ক্ত ক্র", "ক ক্ষ ক্ত ক্র"), pw("ল", "ং", "ং ঁ ল্ল", "ল ঁ ল্ল")),
        listOf(Key("⇧", KType.SHIFT, weight = 1.45f), pc("য়", "য", "য ্য", "য় ্য"), pc("শ", "ঢ়", "ঢ় শ্র শ্চ", "শ শ্র শ্চ"), pc("চ", "ছ", "ছ চ্চ চ্ছ", "চ চ্চ চ্ছ"),
            pc("আ", "ঋ", "ঋ অ া", "আ অ া"), pc("ব", "ভ", "ভ ব্দ ব্ব ৰ", "ব ব্দ ব্ব ৰ"), pc("ন", "ণ", "ণ ঞ ন্ত ন্দ ন্ন", "ন ঞ ন্ত ন্দ ন্ন"),
            pc("ম", "ঙ", "ঙ ম্প ম্ব ঙ্গ", "ম ম্প ম্ব ঙ্গ"), pc("ৃ", "ঋ", "ঋ ৄ ঁ", "ৃ ৄ ঁ"), pc("্", "ঁ", "ঁ ৎ ঃ", "্ ৎ ঃ"), Key("⌫", KType.DELETE, weight = 1.45f)),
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

    /**
     * জাতীয় (National / Jatiya), the Bangladesh Computer Council standard (BDS 1520).
     * Key map: OpenBangla Keyboard data/National_Jatiya.json (imported from Avro Keyboard). AltGr letters are on long-press.
     */
    fun jatiya(): List<List<Key>> = listOf(
        listOf(pc("ঙ", "ং", "ং ৢ"), pc("য", "য়"), pc("ড", "ঢ", "ঢ ৄ"), pc("প", "ফ"), pc("ট", "ঠ"), pc("চ", "ছ"), pc("জ", "ঝ"), pc("হ", "ঞ", "ঞ ঽ"), pc("গ", "ঘ"), pc("ড়", "ঢ়")),
        listOf(pc("ৃ", "ৗ", "ৗ ঋ ৠ"), pc("ু", "ূ", "ূ উ ঊ"), pc("ি", "ী", "ী ই ঈ"), pc("ব", "ভ", "ভ ৰ ৱ"), pc("্", "।", "। ॥"), pc("া", "অ", "অ আ"),
            pc("ক", "খ", "খ ক্ষ"), pc("ত", "থ", "থ ৎ"), pc("দ", "ধ", "ধ ঌ")),
        listOf(Key("⇧", KType.SHIFT, weight = 1.45f), pc("ঁ", "ঃ", "ঃ ৺"), pc("ো", "ৌ", "ৌ ও ঔ"), pc("ে", "ৈ", "ৈ এ ঐ"), pc("র", "ল"), pc("ন", "ণ"),
            pc("স", "ষ"), pc("ম", "শ"), Key("⌫", KType.DELETE, weight = 1.45f)),
        bottom(Mode.JATIYA, "।", ". । ? ! ৳ - ঃ ঁ ৎ")
    )

    /**
     * বিজয় (Bijoy classic). Same key positions as Unijoy, but typed in Bijoy's visual order:
     * ি ে ৈ are typed before the consonant, র্ (⇧ ৃ) after it, and হসন্ত + কার gives the vowel (g f → আ).
     */
    fun bijoy(): List<List<Key>> = listOf(
        listOf(pc("ঙ", "ং", "ং ঁ"), pc("য", "য়"), pc("ড", "ঢ"), pc("প", "ফ"), pc("ট", "ঠ"), pc("চ", "ছ"), pc("জ", "ঝ"), pc("হ", "ঞ", "ঞ ঃ"), pc("গ", "ঘ"), pc("ড়", "ঢ়")),
        listOf(pc("ৃ", "র্", "র্ ঋ"), pc("ু", "ূ", "ূ উ ঊ"), pc("ি", "ী", "ী ই ঈ"), pc("া", "অ", "অ আ"), pc("্", "।"), pc("ব", "ভ"), pc("ক", "খ", "খ ক্ষ"), pc("ত", "থ", "থ ৎ"), pc("দ", "ধ")),
        listOf(Key("⇧", KType.SHIFT, weight = 1.45f), pc("্র", "্য"), pc("ও", "ৗ", "ৗ ঔ ো ৌ"), pc("ে", "ৈ", "ৈ এ ঐ"), pc("র", "ল"), pc("ন", "ণ"),
            pc("স", "ষ"), pc("ম", "শ"), Key("⌫", KType.DELETE, weight = 1.45f)),
        bottom(Mode.BIJOY, "।", ". । ? ! ৳ - ঃ ঁ ৎ")
    )

    /**
     * ইনস্ক্রিপ্ট (InScript Bengali, the Indian government standard). Key map: xkeyboard-config symbols/in, ben_inscript.
     * The bottom row's , and . keys carry their shifted letters (ষ, ৃ/ঋ) so the phone row stays narrow.
     */
    fun inscript(): List<List<Key>> = listOf(
        listOf(pc("ৌ", "ঔ"), pc("ৈ", "ঐ"), pc("া", "আ"), pc("ী", "ঈ"), pc("ূ", "ঊ"), pc("ব", "ভ"), pc("হ", "ঙ"), pc("গ", "ঘ"), pc("দ", "ধ"),
            pc("জ", "ঝ"), pc("ড", "ঢ"), pc("়", "ঞ")),
        listOf(pc("ো", "ও"), pc("ে", "এ"), pc("্", "অ"), pc("ি", "ই"), pc("ু", "উ"), pc("প", "ফ"), pc("র", "ড়", "ড় ঢ়"), pc("ক", "খ", "খ ক্ষ"),
            pc("ত", "থ"), pc("চ", "ছ"), pc("ট", "ঠ")),
        listOf(Key("⇧", KType.SHIFT, weight = 1.45f), pc("ৎ", "ৎ", "ঃ"), pc("ং", "ঁ"), pc("ম", "ণ"), pc("ন", "ন"), pc("ল", "ল"), pc("স", "শ"),
            pc("ষ", "ষ"), pc("য়", "য"), pc("ৃ", "ঋ"), Key("⌫", KType.DELETE, weight = 1.45f)),
        bottom(Mode.INSCRIPT, "।", ". । ? ! ৳ - ঃ ঁ ৎ")
    )

    /** অভ্র ইজি (Avro Easy fixed layout). Key map: OpenBangla Keyboard data/Avro_Easy.json (imported from Avro Keyboard). */
    fun avroEasy(): List<List<Key>> = listOf(
        listOf(pc("ড়", "ঢ়"), pc("ং", "ঙ", "ঙ ঁ ঃ"), pc("য", "য়"), pc("র", "ল"), pc("ট", "ঠ"), pc("ড", "ঢ"), pc("ত", "থ", "থ ৎ"), pc("দ", "ধ"), pc("চ", "ছ"), pc("প", "ফ")),
        listOf(pc("ো", "ৌ", "ৌ ও ঔ"), pc("ে", "ৈ", "ৈ এ ঐ"), pc("ু", "ূ", "ূ উ ঊ"), pc("ি", "ী", "ী ই ঈ"), pc("া", "অ", "অ আ"), pc("্", "।"),
            pc("জ", "ঝ"), pc("ক", "খ", "খ ক্ষ"), pc("গ", "ঘ")),
        listOf(Key("⇧", KType.SHIFT, weight = 1.45f), pc("ৃ", "র্", "র্ ঋ"), pc("্র", "্য"), pc("শ", "হ"), pc("স", "ষ"), pc("ব", "ভ", "ভ ৱ ৰ"),
            pc("ন", "ণ"), pc("ম", "ঞ"), Key("⌫", KType.DELETE, weight = 1.45f)),
        bottom(Mode.AVRO_EASY, "।", ". । ? ! ৳ - ঃ ঁ ৎ")
    )

    private fun pw(l: String, s: String, pop: String = "", spop: String? = null): Key {
        val k = pc(l, s, pop, spop); return Key(k.label, k.type, k.shiftLabel, k.popup, 1.2f, k.shiftPopup)
    }

    // ---------------------------------------------------------------- v3.17 Arabic
    /** Arabic-Indic digits ١٢٣ (with the digit setting on) or ASCII digits, the other kind on long-press. */
    private const val arDigits = "١٢٣٤٥٦٧٨٩٠"
    fun arabicNumberRow(arabicDigits: Boolean): List<Key> = (0 until 10).map {
        val d = (if (arabicDigits) arDigits else enDigits)[it].toString()
        val alt = (if (arabicDigits) enDigits else arDigits)[it].toString()
        Key(d, KType.CHAR, d, listOf(alt))
    }
    /** Harakat (fatha, damma, kasra, shadda, sukun, tanween ×3): typed as the bare mark, shown on a tatweel. */
    val harakat = listOf("\u064E", "\u064F", "\u0650", "\u0651", "\u0652", "\u064B", "\u064C", "\u064D")
    private fun ar(l: String, s: String, pop: String = "") =
        Key(l, KType.CHAR, s, (listOf(s) + pop.split(' ')).filter { it.isNotEmpty() }.distinct(), 1f,
            (listOf(l) + pop.split(' ')).filter { it.isNotEmpty() }.distinct())
    /**
     * Standard Arabic (101) letter positions: ض ص ث ق ف غ ع ه خ ح ج / ش س ي ب ل ا ت ن م ك ط / ئ ء ؤ ر لا ى ة و ز ظ د.
     * ⇧ gives the harakat and hamza forms (ض→َ ص→ً ث→ُ ق→ٌ … ش→ِ س→ٍ ء→ْ ا→أ ى→آ غ→إ), long-press gives the same plus
     * all eight harakat on ا/و/ي and the alef forms أ إ آ ٱ.
     */
    fun arabic(): List<List<Key>> {
        val h = harakat.joinToString(" ")
        return listOf(
            listOf(ar("ض", "\u064E", h), ar("ص", "\u064B"), ar("ث", "\u064F"), ar("ق", "\u064C"), ar("ف", "لإ", "ڤ"), ar("غ", "إ"),
                ar("ع", "\u0651", h), ar("ه", "÷", "ة"), ar("خ", "×"), ar("ح", "؛"), ar("ج", "ـ", "چ")),
            listOf(ar("ش", "\u0650", h), ar("س", "\u064D"), ar("ي", "ئ", "ى $h"), ar("ب", "پ"), ar("ل", "لأ", "لإ لآ"), ar("ا", "أ", "إ آ ٱ ء $h"),
                ar("ت", "ـ"), ar("ن", "،"), ar("م", "/"), ar("ك", ":", "گ"), ar("ط", "\"")),
            listOf(Key("⇧", KType.SHIFT, weight = 1.2f), ar("ئ", "~"), ar("ء", "\u0652", h), ar("ؤ", "}"), ar("ر", "{"), ar("لا", "لآ", "لأ لإ"),
                ar("ى", "آ"), ar("ة", "'"), ar("و", ",", "ؤ $h"), ar("ز", "."), ar("ظ", "؟"), ar("د", "ذ"), Key("⌫", KType.DELETE, weight = 1.2f)),
            listOf(Key("?123", KType.SYMBOLS, weight = 1.5f), Key("،", KType.CHAR, "،", listOf("؛", "؟", "!", ":", "😊"), 1f),
                Key(Mode.ARABIC.short, KType.LANG, weight = 1.1f), Key("العربية", KType.SPACE, weight = 4.4f),
                Key(".", KType.PUNCT, ".", listOf("؟", "!", "،", "؛", ":", "«", "»"), 1f), Key("⏎", KType.ENTER, weight = 1.5f))
        )
    }

    fun symbols(mode: Mode): List<List<Key>> {
        val bn = mode != Mode.ENGLISH && mode != Mode.ARABIC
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

/**
 * v3.20 touch lookup for [KeyboardView]: the keys as arrays per row, the row found by a binary search over the row
 * tops, then a scan of that row. v3.19 walked every row and key through list iterators on each touch-down and
 * finger move (and a second full walk for the nearest key in a gap). No allocation per lookup.
 */
class KeyGrid(rows: List<List<Key>>) {
    private val rowKeys: Array<Array<Key>> = rows.filter { it.isNotEmpty() }.map { it.toTypedArray() }.toTypedArray()
    private val tops = FloatArray(rowKeys.size) { i -> rowKeys[i].minOf { it.y } }
    private val bottoms = FloatArray(rowKeys.size) { i -> rowKeys[i].maxOf { it.y + it.h } }

    /** The key under (x, y); in a gap, the key of that row whose centre is nearest. */
    fun find(x: Float, y: Float): Key? {
        val n = rowKeys.size
        if (n == 0) return null
        var lo = 0; var hi = n - 1
        while (lo < hi) { val mid = (lo + hi + 1) ushr 1; if (tops[mid] <= y) lo = mid else hi = mid - 1 }
        var r = lo
        if (y >= bottoms[r] && r + 1 < n) r++
        for (k in rowKeys[r]) if (x >= k.x && x < k.x + k.w && y >= k.y && y < k.y + k.h) return k
        // a gap: the nearest key centre in this row and the rows next to it (where the nearest one always is)
        var best: Key? = null; var bd = Float.MAX_VALUE
        for (ri in maxOf(0, r - 1)..minOf(n - 1, r + 1)) for (k in rowKeys[ri]) {
            val dx = (k.x + k.w / 2) - x; val dy = (k.y + k.h / 2) - y; val d = dx * dx + dy * dy
            if (d < bd) { bd = d; best = k }
        }
        return best
    }
}
