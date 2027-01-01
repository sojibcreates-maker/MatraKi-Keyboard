package com.sojib.matraki

import java.util.Calendar
import kotlin.math.pow

/** MatraKi smart tools: inline calculator, unit converter, snippets, Bangla dates, currency, ordinals, emoji shortcodes, spelling fixes. */
object SmartTools {
    private const val BN = "০১২৩৪৫৬৭৮৯"
    fun bnDigits(s: String): String = buildString { for (c in s) append(if (c in '0'..'9') BN[c - '0'] else c) }
    fun asciiDigits(s: String): String = buildString { for (c in s) append(if (c in '০'..'৯') '0' + (c - '০') else c) }

    fun fmt(v: Double, bangla: Boolean): String {
        val a = kotlin.math.abs(v)
        val r = when {
            v == 0.0 -> "0"
            // tiny results must not round to ০ and huge ones must not saturate a Long
            a < 0.0001 || a >= 1e21 -> sci(v)
            v == Math.rint(v) -> if (a < 1e15) Math.rint(v).toLong().toString()
                else java.math.BigDecimal.valueOf(v).toPlainString()
            else -> String.format(java.util.Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
        }
        return if (bangla) bnDigits(r) else r
    }

    /** 3.33333e-05 / 1e+21: six significant digits, no trailing zeros. */
    internal fun sci(v: Double): String {
        val s = String.format(java.util.Locale.US, "%.6g", v)
        val e = s.indexOf('e')
        return if (e < 0) s.trimEnd('0').trimEnd('.')
        else s.substring(0, e).trimEnd('0').trimEnd('.') + s.substring(e)
    }

    // ------------------------------------------------ calculator
    private class P(val s: String) {
        var i = 0
        private var depth = 0   // nesting cap: long ((((( / ----- / ^^^^ must not overflow the stack
        fun peek() = if (i < s.length) s[i] else '\u0000'
        private fun enter() { if (++depth > 64) throw IllegalArgumentException() }
        fun expr(): Double { var v = term(); while (true) { when (peek()) { '+' -> { i++; v += term() }; '-' -> { i++; v -= term() }; else -> return v } } }
        fun term(): Double {
            var v = unary()
            while (true) {
                when (peek()) {
                    '*', 'x', '×' -> { i++; val f = unary(); v *= f }
                    '/', '÷' -> { i++; val f = unary(); v /= f }
                    else -> return v
                }
            }
        }
        // unary minus sits outside the power: -2^2 = -(2^2) = -4, while 2^-2 still works
        fun unary(): Double = when (peek()) {
            '-' -> { i++; enter(); val v = -unary(); depth--; v }
            '+' -> { i++; enter(); val v = unary(); depth--; v }
            else -> power()
        }
        fun power(): Double {
            var b = postfix()
            if (peek() == '^') { i++; enter(); val e = unary(); depth--; b = b.pow(e) }
            return b
        }
        fun postfix(): Double { var v = atom(); while (peek() == '%') { i++; v /= 100.0 }; return v }
        fun atom(): Double {
            if (peek() == '(') { i++; enter(); val v = expr(); depth--; if (peek() == ')') i++; return v }
            val st = i
            while (peek().isDigit() || peek() == '.') i++
            if (st == i) throw IllegalArgumentException()
            return s.substring(st, i).toDouble()
        }
    }

    fun calc(expr: String): Double? = try {
        val s = asciiDigits(expr).replace(" ", "").replace(",", "")
        if (s.isEmpty() || s.none { it.isDigit() }) null else { val p = P(s); val v = p.expr(); if (p.i != s.length || v.isNaN() || v.isInfinite()) null else v }
    } catch (e: Exception) { null } catch (e: StackOverflowError) { null }

    // ------------------------------------------------ units
    private data class U(val from: String, val to: String, val label: String, val f: (Double) -> Double)
    private val units = listOf(
        U("km", "mi", "মাইল") { it * 0.621371 }, U("mi", "km", "কিমি") { it * 1.609344 }, U("mile", "km", "কিমি") { it * 1.609344 },
        U("m", "ft", "ফুট") { it * 3.28084 }, U("ft", "m", "মিটার") { it * 0.3048 }, U("cm", "in", "ইঞ্চি") { it / 2.54 },
        U("in", "cm", "সেমি") { it * 2.54 }, U("inch", "cm", "সেমি") { it * 2.54 },
        U("kg", "lb", "পাউন্ড") { it * 2.20462 }, U("lb", "kg", "কেজি") { it * 0.453592 }, U("g", "oz", "আউন্স") { it / 28.3495 },
        U("mon", "kg", "কেজি") { it * 37.3242 }, U("tola", "g", "গ্রাম") { it * 11.6638 }, U("vori", "g", "গ্রাম") { it * 11.6638 },
        U("c", "f", "°ফারেনহাইট") { it * 9 / 5 + 32 }, U("f", "c", "°সেলসিয়াস") { (it - 32) * 5 / 9 },
        U("l", "gal", "গ্যালন") { it * 0.264172 }, U("gal", "l", "লিটার") { it * 3.78541 },
        U("bigha", "shotok", "শতক") { it * 33.0 }, U("katha", "sqft", "বর্গফুট") { it * 720.0 }, U("shotok", "sqft", "বর্গফুট") { it * 435.6 },
        U("acre", "shotok", "শতক") { it * 100.0 }, U("decimal", "sqft", "বর্গফুট") { it * 435.6 }, U("sqft", "sqm", "বর্গমিটার") { it * 0.092903 }
    )

    fun unit(expr: String, bangla: Boolean): String? {
        val m = Regex("^([-−]?[0-9০-৯.]+)\\s*([a-zA-Z]+)$").find(expr.trim()) ?: return null
        val v = asciiDigits(m.groupValues[1]).replace('−', '-').toDoubleOrNull() ?: return null
        val u = units.firstOrNull { it.from.equals(m.groupValues[2], true) } ?: return null
        return if (bangla) "${fmt(u.f(v), true)} ${u.label}" else "${fmt(u.f(v), false)} ${u.to}"
    }

    // ------------------------------------------------ dates
    private val bnMonths = listOf("জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন", "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর")
    private val bnDays = listOf("রবিবার", "সোমবার", "মঙ্গলবার", "বুধবার", "বৃহস্পতিবার", "শুক্রবার", "শনিবার")
    private val bongMonths = listOf("বৈশাখ", "জ্যৈষ্ঠ", "আষাঢ়", "শ্রাবণ", "ভাদ্র", "আশ্বিন", "কার্তিক", "অগ্রহায়ণ", "পৌষ", "মাঘ", "ফাল্গুন", "চৈত্র")

    fun banglaDate(c: Calendar = Calendar.getInstance()): String =
        "${bnDigits(c.get(Calendar.DAY_OF_MONTH).toString())} ${bnMonths[c.get(Calendar.MONTH)]} ${bnDigits(c.get(Calendar.YEAR).toString())}, ${bnDays[c.get(Calendar.DAY_OF_WEEK) - 1]}"

    /** Bangladesh revised (2019) Bangla calendar. */
    fun bongabdo(c: Calendar = Calendar.getInstance()): String {
        val y = c.get(Calendar.YEAR)
        val start = Calendar.getInstance().apply { clear(); set(y, Calendar.APRIL, 14) }
        val today = Calendar.getInstance().apply { clear(); set(y, c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)) }
        val baseYear = if (today.before(start)) y - 1 else y
        val s = Calendar.getInstance().apply { clear(); set(baseYear, Calendar.APRIL, 14) }
        // day-of-year arithmetic, not local-midnight milliseconds: a DST spring-forward would
        // otherwise truncate the division and shift the date by one (minSdk 24: no java.time)
        var days = if (baseYear == y) today.get(Calendar.DAY_OF_YEAR) - s.get(Calendar.DAY_OF_YEAR)
            else today.get(Calendar.DAY_OF_YEAR) + s.getActualMaximum(Calendar.DAY_OF_YEAR) - s.get(Calendar.DAY_OF_YEAR)
        val gYearOfFalgun = baseYear + 1
        val leap = (gYearOfFalgun % 4 == 0 && gYearOfFalgun % 100 != 0) || gYearOfFalgun % 400 == 0
        val lens = IntArray(12) { if (it < 6) 31 else if (it == 10) (if (leap) 30 else 29) else 30 }
        var mo = 0
        while (mo < 11 && days >= lens[mo]) { days -= lens[mo]; mo++ }
        return "${bnDigits((days + 1).toString())} ${bongMonths[mo]} ${bnDigits((baseYear - 593).toString())} বঙ্গাব্দ"
    }

    // ------------------------------------------------ snippets & emoji
    val builtInSnippets = linkedMapOf(
        "salam" to "আসসালামু আলাইকুম", "walaikum" to "ওয়ালাইকুম আসসালাম", "bismillah" to "বিসমিল্লাহির রাহমানির রাহিম",
        "alhamdulillah" to "আলহামদুলিল্লাহ", "inshallah" to "ইনশাআল্লাহ", "mashallah" to "মাশাআল্লাহ", "subhanallah" to "সুবহানাল্লাহ",
        "jazakallah" to "জাযাকাল্লাহু খাইরান", "dhonnobad" to "অসংখ্য ধন্যবাদ", "thanks" to "অসংখ্য ধন্যবাদ।",
        "gm" to "শুভ সকাল ☀️", "gn" to "শুভ রাত্রি 🌙", "eid" to "ঈদ মোবারক! 🌙", "birthday" to "শুভ জন্মদিন! 🎂 অনেক অনেক শুভেচ্ছা।",
        "noboborsho" to "শুভ নববর্ষ! 🎉", "sorry" to "আন্তরিকভাবে দুঃখিত।",
        "jobbn" to "বরাবর,\nব্যবস্থাপনা পরিচালক\n[প্রতিষ্ঠানের নাম]\n[ঠিকানা]\n\nবিষয়: [পদের নাম] পদে চাকরির আবেদন।\n\nজনাব,\nবিনীত নিবেদন এই যে, বিশ্বস্ত সূত্রে জানতে পারলাম আপনার প্রতিষ্ঠানে উক্ত পদে লোক নিয়োগ দেওয়া হবে। আমি উক্ত পদের একজন প্রার্থী হিসেবে আবেদন করছি। আমার শিক্ষাগত যোগ্যতা ও অভিজ্ঞতার বিবরণ সংযুক্ত জীবনবৃত্তান্তে দেওয়া হলো।\n\nঅতএব, মহোদয়ের নিকট বিনীত প্রার্থনা, আমাকে উক্ত পদে নিয়োগ দানে বাধিত করবেন।\n\nবিনীত নিবেদক,\n[আপনার নাম]\n[মোবাইল]",
        "leavebn" to "বরাবর,\n[কর্তৃপক্ষের পদবি]\n[প্রতিষ্ঠানের নাম]\n\nবিষয়: ছুটির আবেদন।\n\nজনাব,\nসবিনয় নিবেদন এই যে, [কারণ] এর জন্য আমি আগামী [তারিখ] থেকে [তারিখ] পর্যন্ত মোট [সংখ্যা] দিন অফিসে উপস্থিত থাকতে পারব না।\n\nঅতএব, উক্ত দিনগুলোর ছুটি মঞ্জুর করার জন্য বিনীত অনুরোধ করছি।\n\nবিনীত,\n[আপনার নাম]"
    )

    val emoji = mapOf(
        "smile" to "😊", "happy" to "😄", "laugh" to "😂", "lol" to "🤣", "love" to "❤️", "heart" to "❤️", "kiss" to "😘", "wink" to "😉",
        "cool" to "😎", "sad" to "😢", "cry" to "😭", "angry" to "😠", "shock" to "😱", "think" to "🤔", "pray" to "🤲", "dua" to "🤲",
        "ok" to "👌", "like" to "👍", "thumbsup" to "👍", "clap" to "👏", "fire" to "🔥", "star" to "⭐", "sun" to "☀️", "moon" to "🌙",
        "rose" to "🌹", "flower" to "🌸", "cake" to "🎂", "party" to "🎉", "gift" to "🎁", "tea" to "☕", "rice" to "🍚", "money" to "💰",
        "bd" to "🇧🇩", "flag" to "🇧🇩", "book" to "📖", "phone" to "📱", "home" to "🏠", "car" to "🚗", "ball" to "⚽", "cricket" to "🏏",
        "sleep" to "😴", "hug" to "🤗", "eyes" to "👀", "check" to "✅", "x" to "❌", "100" to "💯", "muscle" to "💪", "wave" to "👋",
        "kaaba" to "🕋", "mosque" to "🕌", "rain" to "🌧️", "gold" to "🥇"
    )

    /** word -> emoji suggestions shown at the end of the strip */
    val wordEmoji = mapOf(
        "ভালোবাসা" to "❤️", "ভালোবাসি" to "❤️", "হাসি" to "😄", "খুশি" to "😊", "দুঃখ" to "😢", "কান্না" to "😭", "রাগ" to "😠",
        "ধন্যবাদ" to "🙏", "আলহামদুলিল্লাহ" to "🤲", "ঈদ" to "🌙", "জন্মদিন" to "🎂", "ফুল" to "🌸", "বৃষ্টি" to "🌧️", "চা" to "☕",
        "ভাত" to "🍚", "টাকা" to "💰", "বাংলাদেশ" to "🇧🇩", "বই" to "📖", "বাড়ি" to "🏠", "সোনা" to "🥇", "ঘুম" to "😴", "ক্রিকেট" to "🏏",
        "love" to "❤️", "happy" to "😊", "sad" to "😢", "thanks" to "🙏", "birthday" to "🎂", "party" to "🎉", "coffee" to "☕", "money" to "💰",
        "good" to "👍", "ok" to "👌", "fire" to "🔥", "sleep" to "😴", "home" to "🏠", "car" to "🚗", "cool" to "😎", "lol" to "😂"
    )

    val spelling = mapOf(
        "সান্তনা" to "সান্ত্বনা", "পুরষ্কার" to "পুরস্কার", "শারিরীক" to "শারীরিক", "শারিরিক" to "শারীরিক", "মুহুর্ত" to "মুহূর্ত",
        "ইতিপূর্বে" to "ইতঃপূর্বে", "কৃতিত্ত্ব" to "কৃতিত্ব", "দারিদ্রতা" to "দারিদ্র্য", "উজ্বল" to "উজ্জ্বল", "সমিচীন" to "সমীচীন",
        "আকাংখা" to "আকাঙ্ক্ষা", "আকাঙ্খা" to "আকাঙ্ক্ষা", "স্বায়ত্বশাসন" to "স্বায়ত্তশাসন", "মনোকষ্ট" to "মনঃকষ্ট", "নিরব" to "নীরব",
        "প্রতিযোগীতা" to "প্রতিযোগিতা", "ব্যাবহার" to "ব্যবহার", "অত্যাধিক" to "অত্যধিক", "পৈত্রিক" to "পৈতৃক", "সুস্বাগতম" to "স্বাগতম",
        "ভূল" to "ভুল", "স্বরস্বতী" to "সরস্বতী", "শ্রদ্ধাঞ্জলী" to "শ্রদ্ধাঞ্জলি", "দূরাবস্থা" to "দুরবস্থা", "দুরাবস্থা" to "দুরবস্থা",
        "অনুবাদিত" to "অনূদিত", "নির্দোষী" to "নির্দোষ", "সহযোগীতা" to "সহযোগিতা", "উপরোক্ত" to "উপর্যুক্ত", "ইতিমধ্যে" to "ইতোমধ্যে",
        "আশির্বাদ" to "আশীর্বাদ", "মন্ত্রি" to "মন্ত্রী", "দূর্নীতি" to "দুর্নীতি", "দূর্ঘটনা" to "দুর্ঘটনা", "দূর্বল" to "দুর্বল",
        "বুদ্ধিজিবী" to "বুদ্ধিজীবী", "শিক্ষিকারা" to "শিক্ষিকারা", "স্বত্তেও" to "সত্ত্বেও", "সত্বেও" to "সত্ত্বেও", "ব্যাথা" to "ব্যথা",
        "পরিস্কার" to "পরিষ্কার", "নমষ্কার" to "নমস্কার", "স্বাক্ষ্য" to "সাক্ষ্য", "উচিৎ" to "উচিত"
    )


    private val W100 = "শূন্য এক দুই তিন চার পাঁচ ছয় সাত আট নয় দশ এগারো বারো তেরো চৌদ্দ পনেরো ষোলো সতেরো আঠারো উনিশ বিশ একুশ বাইশ তেইশ চব্বিশ পঁচিশ ছাব্বিশ সাতাশ আটাশ উনত্রিশ ত্রিশ একত্রিশ বত্রিশ তেত্রিশ চৌত্রিশ পঁয়ত্রিশ ছত্রিশ সাঁইত্রিশ আটত্রিশ উনচল্লিশ চল্লিশ একচল্লিশ বিয়াল্লিশ তেতাল্লিশ চুয়াল্লিশ পঁয়তাল্লিশ ছেচল্লিশ সাতচল্লিশ আটচল্লিশ উনপঞ্চাশ পঞ্চাশ একান্ন বাহান্ন তিপ্পান্ন চুয়ান্ন পঞ্চান্ন ছাপ্পান্ন সাতান্ন আটান্ন উনষাট ষাট একষট্টি বাষট্টি তেষট্টি চৌষট্টি পঁয়ষট্টি ছেষট্টি সাতষট্টি আটষট্টি উনসত্তর সত্তর একাত্তর বাহাত্তর তিয়াত্তর চুয়াত্তর পঁচাত্তর ছিয়াত্তর সাতাত্তর আটাত্তর উনআশি আশি একাশি বিরাশি তিরাশি চুরাশি পঁচাশি ছিয়াশি সাতাশি আটাশি উননব্বই নব্বই একানব্বই বিরানব্বই তিরানব্বই চুরানব্বই পঁচানব্বই ছিয়ানব্বই সাতানব্বই আটানব্বই নিরানব্বই".split(' ')
    /** 1250000 -> বারো লক্ষ পঞ্চাশ হাজার (Bangladeshi system: কোটি, লক্ষ, হাজার, শত). */
    fun bnWords(n0: Long): String {
        if (n0 == 0L) return W100[0]
        if (n0 < 0) return "ঋণাত্মক " + bnWords(-n0)
        var n = n0; val parts = ArrayList<String>()
        if (n >= 10_000_000L) { parts.add(bnWords(n / 10_000_000L) + " কোটি"); n %= 10_000_000L }
        if (n >= 100_000L) { parts.add(W100[(n / 100_000L).toInt()] + " লক্ষ"); n %= 100_000L }
        if (n >= 1000L) { parts.add(W100[(n / 1000L).toInt()] + " হাজার"); n %= 1000L }
        if (n >= 100L) { parts.add(W100[(n / 100L).toInt()] + "শত"); n %= 100L }
        if (n > 0) parts.add(W100[n.toInt()])
        return parts.joinToString(" ")
    }

    private val hijriMonths = listOf("মুহাররম", "সফর", "রবিউল আউয়াল", "রবিউস সানি", "জমাদিউল আউয়াল", "জমাদিউস সানি", "রজব", "শাবান", "রমজান", "শাওয়াল", "জিলকদ", "জিলহজ")
    fun hijriDate(): String? = try {
        val c = android.icu.util.IslamicCalendar()
        c.calculationType = android.icu.util.IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
        bnDigits(c.get(android.icu.util.Calendar.DAY_OF_MONTH).toString()) + " " + hijriMonths[c.get(android.icu.util.Calendar.MONTH)] + " " + bnDigits(c.get(android.icu.util.Calendar.YEAR).toString()) + " হিজরি"
    } catch (_: Throwable) { null }

    /** Results for a smart token typed after a trigger char (=, !, @, :). */
    /** v3.20 «আমার তথ্য»: @name / @phone / @email / @addr (and short forms) give the user's own details. */
    val meAliases = linkedMapOf("name" to listOf("name", "naam", "nam", "me"), "phone" to listOf("phone", "mobile", "fon", "number", "num", "mob"),
        "email" to listOf("email", "mail", "gmail"), "addr" to listOf("addr", "address", "thikana", "home"))
    fun meLookup(body: String, me: Map<String, String>): List<String> {
        val b = body.lowercase()
        if (b.length < 2) return emptyList()
        return meAliases.filter { (k, al) -> me[k].orEmpty().isNotBlank() && al.any { it.startsWith(b) } }.keys.mapNotNull { me[it] }
    }

    fun smart(token: String, bangla: Boolean, user: List<Pair<String, String>>, me: Map<String, String> = emptyMap(),
              rates: Currency.Rates? = null, privateOn: Boolean = false): List<String> {
        if (token.length < 2) return emptyList()
        val body = token.substring(1)
        return when (token[0]) {
            '=' -> {
                // v3.21 currency: =100 qar, =100qar to bdt, =৫০ ডলার, =1000 টাকা in QAR
                Currency.results(body, rates, bangla, privateOn)?.let { return it }
                val v = calc(body)
                val words = if (v != null && v == Math.floor(v) && Math.abs(v) < 1e15) bnWords(v.toLong()) else null
                listOfNotNull(unit(body, bangla), unit(body, !bangla), v?.let { fmt(it, bangla) }, v?.let { fmt(it, !bangla) },
                    words, words?.let { "$it টাকা মাত্র" }).distinct()
            }
            '!' -> {
                val out = ArrayList<String>()
                user.filter { it.first.equals(body, true) }.forEach { out.add(it.second) }
                builtInSnippets[body.lowercase()]?.let { out.add(it) }
                user.filter { it.first.startsWith(body, true) && !it.first.equals(body, true) }.take(2).forEach { out.add(it.second) }
                builtInSnippets.filterKeys { it.startsWith(body.lowercase()) && it != body.lowercase() }.values.take(2).forEach { out.add(it) }
                out.distinct()
            }
            '@' -> when (body.lowercase()) {
                "today", "date", "aj" -> listOfNotNull(banglaDate(), bongabdo(), hijriDate(), java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.US).format(java.util.Date()))
                "hijri", "arbi", "islamic" -> listOfNotNull(hijriDate())
                "bong", "bangla" -> listOf(bongabdo())
                "time", "somoy" -> { val c = Calendar.getInstance(); listOf(bnDigits(String.format(java.util.Locale.US, "%d:%02d", c.get(Calendar.HOUR).let { if (it == 0) 12 else it }, c.get(Calendar.MINUTE))) + if (c.get(Calendar.AM_PM) == 0) " (সকাল)" else " (বিকাল/রাত)") }
                "tomorrow", "kal" -> listOf(banglaDate(Calendar.getInstance().apply { add(Calendar.DATE, 1) }))
                else -> meLookup(body, me)
            }
            ':' -> {
                val e = emoji[body.lowercase()]
                (listOfNotNull(e) + emoji.filterKeys { it.startsWith(body.lowercase()) && it != body.lowercase() }.values.take(4)).distinct()
            }
            else -> emptyList()
        }
    }

    /** Roman patterns typed in phonetic mode that should become special text: 500tk, 1la, 21she. */
    fun phoneticSpecial(roman: String): String? {
        Regex("^(\\d+(?:\\.\\d+)?)(tk|taka)$", RegexOption.IGNORE_CASE).find(roman)?.let { return "৳" + bnDigits(it.groupValues[1]) }
        Regex("^(\\d+)(la|ra|tha|i|she|shey|e|o)$", RegexOption.IGNORE_CASE).find(roman)?.let {
            val suf = when (it.groupValues[2].lowercase()) { "la" -> "লা"; "ra" -> "রা"; "tha" -> "ঠা"; "i" -> "ই"; "she", "shey" -> "শে"; "e" -> "এ"; else -> "ও" }
            return bnDigits(it.groupValues[1]) + suf
        }
        return null
    }
}
