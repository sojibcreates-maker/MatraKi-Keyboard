package com.sojib.matraki

import kotlin.math.abs

/**
 * v3.21 «মুদ্রা রূপান্তর» in the = calculator: «=100 QAR», «=100qar to bdt», «=৫০ ডলার», «=1000 টাকা in QAR».
 * Rates (USD based) come from open.er-api.com (free, no key), fetched at most every 6 hours and kept with their date;
 * offline the cached rates are used and the bar shows their date. Private mode never fetches. Everything here except
 * [Rates.fetch] is pure and unit tested.
 */
object Currency {
    val CODES = listOf("QAR", "BDT", "USD", "SAR", "AED", "KWD", "OMR", "MYR", "SGD", "EUR", "GBP", "INR")
    const val URL = "https://open.er-api.com/v6/latest/USD"
    const val MAX_AGE_MS = 6 * 3_600_000L

    private val bnName = mapOf("QAR" to "কাতারি রিয়াল", "BDT" to "টাকা", "USD" to "ডলার", "SAR" to "সৌদি রিয়াল", "AED" to "দিরহাম", "KWD" to "কুয়েতি দিনার",
        "OMR" to "ওমানি রিয়াল", "MYR" to "রিংগিত", "SGD" to "সিঙ্গাপুর ডলার", "EUR" to "ইউরো", "GBP" to "পাউন্ড", "INR" to "রুপি")
    fun nameBn(code: String) = bnName[code] ?: code

    /** Words (Latin as typed in Phonetic/English, Bangla as typed in Probhat & co.) → currency code. */
    private val alias: Map<String, String> = HashMap<String, String>().apply {
        for (c in CODES) put(c.lowercase(), c)
        fun a(code: String, vararg w: String) = w.forEach { put(it, code) }
        a("QAR", "riyal", "riyals", "rial", "qr", "qatari riyal", "qatar riyal", "রিয়াল", "রিয়েল", "কাতারি রিয়াল", "কাতার রিয়াল", "রিয়াল", "কাতারি রিয়াল")
        a("BDT", "taka", "tk", "tk.", "টাকা", "টাকায়", "৳")
        a("USD", "dollar", "dollars", "dolar", "us dollar", "usd$", "$", "ডলার", "ডলারে")
        a("SAR", "saudi riyal", "saudi rial", "saudi", "সৌদি রিয়াল", "সৌদি রিয়াল", "সৌদি")
        a("AED", "dirham", "dirhams", "uae dirham", "দিরহাম")
        a("KWD", "dinar", "kuwaiti dinar", "kd", "দিনার", "কুয়েতি দিনার")
        a("OMR", "omani riyal", "omani rial", "ro", "ওমানি রিয়াল", "ওমানি রিয়াল")
        a("MYR", "ringgit", "rm", "রিংগিত")
        a("SGD", "singapore dollar", "sgd$", "সিঙ্গাপুর ডলার")
        a("EUR", "euro", "euros", "€", "ইউরো")
        a("GBP", "pound", "pounds", "sterling", "£", "পাউন্ড")
        a("INR", "rupee", "rupees", "rupi", "₹", "রুপি", "রুপী")
    }

    fun code(word: String): String? = alias[word.trim().lowercase().replace(Regex("\\s+"), " ")]

    class Query(val amount: Double, val from: String, val to: String?)

    private const val W = "[A-Za-z\\u0980-\\u09FF$€£₹৳.]+"
    private val joiners = setOf("to", "in", "into", "=", "থেকে", "টু", "ইন", "এ", "তে")
    private val num = Regex("^[0-9০-৯][0-9০-৯,]*(\\.[0-9০-৯]+)?$")

    /** «100 qar», «100qar to bdt», «৳500», «$20 in qar», «1000 টাকা in QAR» → amount + from (+ to). */
    fun parse(body0: String): Query? {
        var b = SmartTools.asciiDigits(body0).trim().replace(Regex("\\s+"), " ")
        if (b.isEmpty() || b.length > 60) return null
        // a currency sign before the number: $20, ৳500, €5
        var pre: String? = null
        if (b[0] in "$৳€£₹") { pre = code(b[0].toString()); b = b.substring(1).trim() }
        val m = Regex("^([0-9][0-9,]*(?:\\.[0-9]+)?)\\s*(.*)$").find(b) ?: return null
        val amount = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        val rest = m.groupValues[2].trim()
        if (pre != null) {
            if (rest.isEmpty()) return Query(amount, pre, null)
            val t = toPart(rest) ?: return null
            return Query(amount, pre, t)
        }
        if (rest.isEmpty()) return null
        val words = rest.split(' ')
        // the from-currency is one or two words; then an optional joiner and the to-currency
        for (n in minOf(2, words.size) downTo 1) {
            val from = code(words.take(n).joinToString(" ")) ?: continue
            val tail = words.drop(n).joinToString(" ")
            if (tail.isEmpty()) return Query(amount, from, null)
            val t = toPart(tail) ?: continue
            return Query(amount, from, t)
        }
        return null
    }
    private fun toPart(s: String): String? {
        val w = s.trim().split(' ').filter { it.isNotEmpty() }
        if (w.isEmpty()) return null
        val body = if (w[0].lowercase() in joiners) w.drop(1) else w
        if (body.isEmpty() || body.size > 2) return null
        return code(body.joinToString(" "))
    }

    /** True while the typed = token could still be growing into a currency expression (space keeps composing). */
    fun wantsSpace(token: String): Boolean {
        if (!token.startsWith("=") || token.endsWith(" ")) return false
        val b = SmartTools.asciiDigits(token.substring(1))
        if (num.matches(b)) return true
        val words = b.trim().split(' ')
        if (words.lastOrNull()?.lowercase() in setOf("to", "in", "into", "টু", "ইন")) return true
        val q = parse(b) ?: return Regex("^[0-9][0-9,.]*\\s*(saudi|omani|qatari|qatar|kuwaiti|singapore|us|uae|সৌদি|ওমানি|কাতারি|কাতার|কুয়েতি|সিঙ্গাপুর)$", RegexOption.IGNORE_CASE).matches(b.trim())
        return q.to == null
    }

    /** Rates against USD (1 USD = r[code]), with when they were fetched. */
    class Rates(val r: Map<String, Double>, val at: Long) {
        fun has(c: String) = (r[c] ?: 0.0) > 0.0
        fun convert(v: Double, from: String, to: String): Double? { val a = r[from] ?: return null; val b = r[to] ?: return null; if (a <= 0 || b <= 0) return null; return v / a * b }
        fun encode() = CODES.filter { has(it) }.joinToString(";") { "$it=${r[it]}" }
        companion object {
            fun decode(s: String?, at: Long): Rates? {
                if (s.isNullOrBlank()) return null
                val m = HashMap<String, Double>()
                s.split(';').forEach { val i = it.indexOf('='); if (i > 0) it.substring(i + 1).toDoubleOrNull()?.let { v -> if (v > 0) m[it.substring(0, i)] = v } }
                return if (m.isEmpty()) null else Rates(m, at)
            }
            /** open.er-api.com JSON → our 12 currencies (pure: a regex over the "rates" object). */
            fun parseApi(json: String, at: Long): Rates? {
                if (!json.contains("\"result\":\"success\"") && !json.contains("\"result\": \"success\"")) return null
                val block = json.substringAfter("\"rates\"", "").substringAfter('{', "").substringBefore('}')
                if (block.isEmpty()) return null
                val m = HashMap<String, Double>()
                Regex("\"([A-Z]{3})\"\\s*:\\s*([0-9.eE+-]+)").findAll(block).forEach { x -> if (x.groupValues[1] in CODES) x.groupValues[2].toDoubleOrNull()?.let { if (it > 0) m[x.groupValues[1]] = it } }
                if (m["USD"] == null) m["USD"] = 1.0
                return if (m.size < 3) null else Rates(m, at)
            }
        }
    }

    fun fresh(r: Rates?, now: Long) = r != null && now - r.at in 0 until MAX_AGE_MS

    /** Where the converted amount goes when no target is named: BDT, or QAR when it is already taka. */
    fun targets(q: Query): List<String> {
        if (q.to != null) return listOf(q.to)
        val first = if (q.from == "BDT") "QAR" else "BDT"
        val second = if (q.from != "USD" && first != "USD") "USD" else if (q.from != "QAR" && first != "QAR") "QAR" else "SAR"
        return listOf(first, second)
    }

    /** 2 decimals (none for whole numbers), comma groups; lakh/crore grouping for টাকা and রুপি. */
    fun fmt(v: Double, code: String, bangla: Boolean): String {
        val neg = v < 0; val a = abs(v)
        // huge amounts would saturate the Long cents and sub-cent ones round to ০: scientific instead
        if (a >= 9e15 || (a > 0.0 && a < 0.005)) {
            val s = SmartTools.sci(v)
            return if (bangla) SmartTools.bnDigits(s) else s
        }
        val cents = Math.round(a * 100)
        val whole = cents / 100; val frac = (cents % 100).toInt()
        val ws = whole.toString()
        val grouped = if (code == "BDT" || code == "INR") {
            if (ws.length <= 3) ws else {
                val last3 = ws.takeLast(3); var head = ws.dropLast(3); val parts = ArrayList<String>()
                while (head.length > 2) { parts.add(0, head.takeLast(2)); head = head.dropLast(2) }
                if (head.isNotEmpty()) parts.add(0, head)
                parts.joinToString(",") + "," + last3
            }
        } else ws.reversed().chunked(3).joinToString(",").reversed()
        val s = (if (neg) "-" else "") + grouped + if (frac != 0) "." + frac.toString().padStart(2, '0') else ""
        return if (bangla) SmartTools.bnDigits(s) else s
    }

    private val bnMonthsShort = listOf("জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন", "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর")
    /** «হার: ৪ ডিসেম্বর» (the day the cached rates were fetched). */
    fun rateChip(r: Rates, bangla: Boolean): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = r.at }
        val d = c.get(java.util.Calendar.DAY_OF_MONTH)
        return if (bangla) "হার: " + SmartTools.bnDigits(d.toString()) + " " + bnMonthsShort[c.get(java.util.Calendar.MONTH)]
        else "Rate: " + java.text.SimpleDateFormat("d MMM", java.util.Locale.US).format(java.util.Date(r.at))
    }
    fun isRateChip(s: String) = s.startsWith("হার: ") || s.startsWith("Rate: ") || s.startsWith("হার পাওয়া") || s.startsWith("No rate")

    /**
     * The bar for a currency token (null = not a currency expression): converted amounts (Bangla digits and words
     * first when [bangla]), then the rate-date chip, or a note when there are no rates yet.
     */
    fun results(body: String, rates: Rates?, bangla: Boolean, privateOn: Boolean): List<String>? {
        val q = parse(body) ?: return null
        if (rates == null) return listOf(if (bangla) (if (privateOn) "হার পাওয়া যায়নি (প্রাইভেট মোডে হার আনা হয় না)" else "হার পাওয়া যায়নি, ইন্টারনেট চালু করুন")
            else (if (privateOn) "No rates (private mode doesn't fetch)" else "No rates yet, turn on internet"))
        val out = ArrayList<String>()
        for (t in targets(q)) {
            if (t == q.from) continue
            val v = rates.convert(q.amount, q.from, t) ?: continue
            if (bangla) out.add(fmt(v, t, true) + " " + nameBn(t))
            out.add(fmt(v, t, false) + " " + t)
        }
        if (out.isEmpty()) return null
        out.add(rateChip(rates, bangla))
        return out
    }

    /** Fetches fresh rates off the main thread unless they are fresh, private mode is on, or one ran a minute ago. */
    object Fetch {
        @Volatile private var lastTry = 0L
        @Volatile private var running = false
        fun ensure(prefs: Prefs, privateOn: Boolean, done: () -> Unit) {
            val now = System.currentTimeMillis()
            if (privateOn || running || fresh(prefs.rates(), now) || now - lastTry < 60_000L) return
            lastTry = now; running = true
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            Thread {
                var ok = false
                var conn: java.net.HttpURLConnection? = null
                try {
                    conn = java.net.URL(URL).openConnection() as java.net.HttpURLConnection
                    conn.connectTimeout = 8000; conn.readTimeout = 8000
                    conn.setRequestProperty("User-Agent", "MatraKi-Keyboard"); conn.setRequestProperty("Connection", "close")
                    if (conn.responseCode == 200) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        Rates.parseApi(body, System.currentTimeMillis())?.let { prefs.saveRates(it); ok = true }
                    }
                } catch (_: Exception) {
                } finally { runCatching { conn?.disconnect() }; running = false }
                if (ok) main.post(done)
            }.apply { isDaemon = true; name = "matraki-rates" }.start()
        }
    }
}
