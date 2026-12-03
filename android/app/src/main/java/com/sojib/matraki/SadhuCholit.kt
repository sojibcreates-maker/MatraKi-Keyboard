package com.sojib.matraki

/**
 * v3.12: সাধু ⇄ চলিত converter (offline, word by word). Regular verbs are conjugated from their roots
 * (করিয়াছি ↔ করেছি, করিতেছে ↔ করছে, করিল ↔ করল, করিব ↔ করব …), irregular verbs (যা, হ, খা, দে, নে, আস, পা, চা, গা, শো, ধু, ছুঁ)
 * and pronouns/indeclinables (তাহার ↔ তার, যাহা ↔ যা, অদ্য ↔ আজ, সহিত ↔ সাথে …) come from lists.
 * Forms that are the same in both styles (করি, করে, করেন) are never changed, and a চলিত form that could come from
 * two সাধু forms is converted to the commoner one only when it is not itself a valid সাধু word.
 */
object SadhuCholit {
    private const val I = "\u09BF" // ি

    /** consonant-final roots in সাধু spelling (চলিত = same root) */
    private val roots = listOf(
        "কর", "বল", "চল", "পড়", "লিখ", "দেখ", "শুন", "বস", "ধর", "মর", "রাখ", "থাক", "হাস", "ডাক", "ভাব", "জান", "বুঝ", "খুল",
        "ফির", "মিল", "উঠ", "নাম", "ফেল", "কাট", "চিন", "পার", "লাগ", "ছাড়", "ঘুর", "খেল", "শিখ", "ভুল", "পৌঁছ", "মান", "হার", "জিত",
        "বাঁচ", "ভাঙ", "গড়", "ছুট", "দৌড়", "তুল", "আন", "কাঁদ", "নাচ", "বাজ", "সাজ", "মার", "ঢুক", "জাগ", "ভাস", "টান",
        "খুঁজ", "বেড়", "পুড়", "উড়", "হাঁট", "বাঁধ", "রাঁধ", "ঝর", "শিখ", "ধুল", "লুক", "সর", "ভর", "গল", "জ্বল", "নড়", "বাড়",
        "পাক", "ফাট", "মুছ", "চাপ", "বুন", "গুন", "ছিঁড়", "জুড়", "ভিজ", "শুক", "ঢাক", "চড়", "ফুট")
        .filter { it.isNotEmpty() && it.last() != 'া' }.distinct()

    /** সাধু ending → চলিত ending (after the root). Perfect forms («িয়া…») change a first-syllable আ to এ (রাখিয়া → রেখে). */
    private val endings = listOf(
        // perfect participle + present/past perfect
        "িয়া" to "ে", "িয়াছি" to "েছি", "িয়াছ" to "েছ", "িয়াছে" to "েছে", "িয়াছেন" to "েছেন", "িয়াছিস" to "েছিস",
        "িয়াছিলাম" to "েছিলাম", "িয়াছিলে" to "েছিলে", "িয়াছিল" to "েছিল", "িয়াছিলেন" to "েছিলেন", "িয়াছিলি" to "েছিলি",
        // present / past continuous
        "িতেছি" to "ছি", "িতেছ" to "ছ", "িতেছে" to "ছে", "িতেছেন" to "ছেন", "িতেছিস" to "ছিস",
        "িতেছিলাম" to "ছিলাম", "িতেছিলে" to "ছিলে", "িতেছিল" to "ছিল", "িতেছিলেন" to "ছিলেন",
        // simple past
        "িলাম" to "লাম", "িলে" to "লে", "িল" to "ল", "িলেন" to "লেন", "িলি" to "লি",
        // future
        "িব" to "ব", "িবে" to "বে", "িবেন" to "বেন", "িবি" to "বি", "িবার" to "বার",
        // habitual past / infinitive
        "িতাম" to "তাম", "িতে" to "তে", "িত" to "ত", "িতেন" to "তেন", "িতিস" to "তিস",
        // imperative
        "িও" to "ো", "িয়ো" to "ো")

    private val perfect = setOf("িয়া", "িয়াছি", "িয়াছ", "িয়াছে", "িয়াছেন", "িয়াছিস", "িয়াছিলাম", "িয়াছিলে", "িয়াছিল", "িয়াছিলেন", "িয়াছিলি")

    private fun cholitRoot(root: String, ending: String): String {
        if (ending !in perfect) return root
        // রাখিয়া → রেখে, আসিয়া → এসে: a first-syllable আ-কার / আ becomes এ-কার / এ
        if (root.startsWith("আ")) return "এ" + root.substring(1)
        val k = root.indexOf('া')
        if (k in 1..2 && root.length - k <= 3) return root.substring(0, k) + "ে" + root.substring(k + 1)
        return root
    }

    private val irregular = listOf(
        // যাওয়া
        "যাইতেছি" to "যাচ্ছি", "যাইতেছ" to "যাচ্ছ", "যাইতেছে" to "যাচ্ছে", "যাইতেছেন" to "যাচ্ছেন", "যাইতেছিল" to "যাচ্ছিল", "যাইতেছিলাম" to "যাচ্ছিলাম",
        "গিয়াছি" to "গিয়েছি", "গিয়াছে" to "গিয়েছে", "গিয়াছেন" to "গিয়েছেন", "গিয়াছিল" to "গিয়েছিল", "গিয়াছিলাম" to "গিয়েছিলাম", "গিয়াছ" to "গিয়েছ",
        "গিয়া" to "গিয়ে", "যাইব" to "যাব", "যাইবে" to "যাবে", "যাইবেন" to "যাবেন", "যাইতে" to "যেতে", "যাইত" to "যেত", "যাইতাম" to "যেতাম",
        "যাইয়া" to "গিয়ে", "যাইলে" to "গেলে", "যাইবার" to "যাবার", "যাইও" to "যেয়ো",
        // হওয়া
        "হইয়া" to "হয়ে", "হইয়াছি" to "হয়েছি", "হইয়াছে" to "হয়েছে", "হইয়াছেন" to "হয়েছেন", "হইয়াছিল" to "হয়েছিল", "হইয়াছিলাম" to "হয়েছিলাম", "হইয়াছ" to "হয়েছ",
        "হইতেছি" to "হচ্ছি", "হইতেছে" to "হচ্ছে", "হইতেছেন" to "হচ্ছেন", "হইতেছিল" to "হচ্ছিল", "হইতেছ" to "হচ্ছ",
        "হইল" to "হল", "হইলাম" to "হলাম", "হইলেন" to "হলেন", "হইলে" to "হলে", "হইব" to "হব", "হইবে" to "হবে", "হইবেন" to "হবেন",
        "হইত" to "হত", "হইতাম" to "হতাম", "হইতে" to "হতে", "হইবার" to "হবার", "হইয়াছিলেন" to "হয়েছিলেন", "হইও" to "হয়ো",
        // খাওয়া
        "খাইয়া" to "খেয়ে", "খাইয়াছি" to "খেয়েছি", "খাইয়াছে" to "খেয়েছে", "খাইয়াছেন" to "খেয়েছেন", "খাইয়াছিল" to "খেয়েছিল",
        "খাইতেছি" to "খাচ্ছি", "খাইতেছে" to "খাচ্ছে", "খাইতেছেন" to "খাচ্ছেন", "খাইল" to "খেল", "খাইলাম" to "খেলাম", "খাইলেন" to "খেলেন",
        "খাইব" to "খাব", "খাইবে" to "খাবে", "খাইবেন" to "খাবেন", "খাইতে" to "খেতে", "খাইত" to "খেত", "খাইতাম" to "খেতাম",
        // দেওয়া / নেওয়া
        "দিয়া" to "দিয়ে", "দিয়াছি" to "দিয়েছি", "দিয়াছে" to "দিয়েছে", "দিয়াছেন" to "দিয়েছেন", "দিয়াছিল" to "দিয়েছিল",
        "দিতেছি" to "দিচ্ছি", "দিতেছে" to "দিচ্ছে", "দিতেছেন" to "দিচ্ছেন", "দিতেছিল" to "দিচ্ছিল", "দিবে" to "দেবে", "দিবেন" to "দেবেন", "দিব" to "দেব",
        "নিয়া" to "নিয়ে", "নিয়াছি" to "নিয়েছি", "নিয়াছে" to "নিয়েছে", "নিয়াছেন" to "নিয়েছেন", "নিয়াছিল" to "নিয়েছিল",
        "নিতেছি" to "নিচ্ছি", "নিতেছে" to "নিচ্ছে", "নিতেছেন" to "নিচ্ছেন", "নিবে" to "নেবে", "নিবেন" to "নেবেন", "নিব" to "নেব",
        // আসা
        "আসিয়া" to "এসে", "আসিয়াছি" to "এসেছি", "আসিয়াছে" to "এসেছে", "আসিয়াছেন" to "এসেছেন", "আসিয়াছিল" to "এসেছিল", "আসিয়াছিলাম" to "এসেছিলাম",
        "আসিতেছি" to "আসছি", "আসিতেছে" to "আসছে", "আসিতেছেন" to "আসছেন", "আসিল" to "এল", "আসিলাম" to "এলাম", "আসিলেন" to "এলেন",
        // পাওয়া / চাওয়া / গাওয়া
        "পাইয়া" to "পেয়ে", "পাইয়াছি" to "পেয়েছি", "পাইয়াছে" to "পেয়েছে", "পাইয়াছেন" to "পেয়েছেন", "পাইয়াছিল" to "পেয়েছিল",
        "পাইতেছি" to "পাচ্ছি", "পাইতেছে" to "পাচ্ছে", "পাইল" to "পেল", "পাইলাম" to "পেলাম", "পাইলেন" to "পেলেন", "পাইব" to "পাব", "পাইবে" to "পাবে",
        "পাইতে" to "পেতে", "পাইত" to "পেত",
        "চাহিয়া" to "চেয়ে", "চাহিয়াছি" to "চেয়েছি", "চাহিয়াছে" to "চেয়েছে", "চাহিতেছি" to "চাইছি", "চাহিতেছে" to "চাইছে", "চাহিল" to "চাইল",
        "চাহিলাম" to "চাইলাম", "চাহিব" to "চাইব", "চাহিবে" to "চাইবে", "চাহিতে" to "চাইতে", "চাহিলেন" to "চাইলেন", "চাহেন" to "চান", "চাহে" to "চায়",
        "গাহিয়া" to "গেয়ে", "গাহিতেছে" to "গাইছে", "গাহিল" to "গাইল", "গাহিতে" to "গাইতে",
        // শোয়া, ধোয়া, ছোঁয়া, দেখা-যাওয়া style
        "শুইয়া" to "শুয়ে", "শুইল" to "শুল", "শুইতে" to "শুতে", "ধুইয়া" to "ধুয়ে", "ধুইতে" to "ধুতে", "ছুঁইয়া" to "ছুঁয়ে",
        // থাকা exceptions already regular; বলা-কহা
        "কহিল" to "বলল", "কহিলেন" to "বললেন", "কহিয়া" to "বলে", "কহিতে" to "বলতে",
        // আছ-
        "আছিল" to "ছিল", "আছিলেন" to "ছিলেন")

    private val words = listOf(
        "তাহার" to "তার", "তাহারা" to "তারা", "তাহাকে" to "তাকে", "তাহাদের" to "তাদের", "তাহাদিগকে" to "তাদের", "তাহাদিগের" to "তাদের",
        "তাহা" to "তা", "তাঁহার" to "তাঁর", "তাঁহারা" to "তাঁরা", "তাঁহাকে" to "তাঁকে", "তাঁহাদের" to "তাঁদের",
        "যাহা" to "যা", "যাহার" to "যার", "যাহারা" to "যারা", "যাহাকে" to "যাকে", "যাহাদের" to "যাদের", "যাঁহার" to "যাঁর", "যাঁহারা" to "যাঁরা",
        "কাহার" to "কার", "কাহাকে" to "কাকে", "কাহারা" to "কারা", "কাহাদের" to "কাদের", "কেহ" to "কেউ",
        "ইহা" to "এটা", "ইহার" to "এর", "ইহারা" to "এরা", "ইহাকে" to "একে", "ইহাদের" to "এদের", "ইঁহার" to "এঁর",
        "উহা" to "ওটা", "উহার" to "ওর", "উহারা" to "ওরা", "উহাকে" to "ওকে", "উহাদের" to "ওদের",
        "আমাদিগকে" to "আমাদের", "আমাদিগের" to "আমাদের", "তোমাদিগকে" to "তোমাদের", "তোমাদিগের" to "তোমাদের",
        "অদ্য" to "আজ", "কল্য" to "কাল", "সহিত" to "সাথে", "নিকট" to "কাছে", "নিকটে" to "কাছে", "হইতে" to "হতে", "পর্যন্ত" to "পর্যন্ত",
        "উপর" to "ওপর", "উপরে" to "ওপরে", "ভিতর" to "ভেতর", "ভিতরে" to "ভেতরে", "এক্ষণে" to "এখন", "তখন" to "তখন", "যদ্যপি" to "যদিও",
        "এইরূপ" to "এরকম", "সেইরূপ" to "সেরকম", "কিরূপ" to "কেমন", "অতিশয়" to "খুব", "কদাচ" to "কখনো", "সর্বদা" to "সবসময়", "পুনরায়" to "আবার",
        "এই সকল" to "এসব", "সেই সকল" to "সেসব", "দেখিয়া শুনিয়া" to "দেখেশুনে", "মস্তক" to "মাথা", "অগ্নি" to "আগুন", "চন্দ্র" to "চাঁদ",
        "হস্ত" to "হাত", "কর্ণ" to "কান", "সর্প" to "সাপ", "ঘৃত" to "ঘি", "শূকর" to "শুয়োর", "শৃগাল" to "শেয়াল", "তৈল" to "তেল", "অদ্যাবধি" to "আজও",
        "দেখিতে দেখিতে" to "দেখতে দেখতে", "যেরূপ" to "যেমন", "সেরূপ" to "তেমন", "কেন না" to "কেননা", "নচেৎ" to "নইলে", "পশ্চাৎ" to "পেছনে")

    /** সাধু → চলিত */
    val toCholitMap: Map<String, String> by lazy {
        val m = LinkedHashMap<String, String>()
        for (r in roots) for ((s, c) in endings) m.putIfAbsent(r + s, cholitRoot(r, s) + c)
        for ((s, c) in irregular) m[s] = c
        for ((s, c) in words) if (!s.contains(' ')) m[s] = c
        m
    }

    /** words identical in both styles: present simple and verbal nouns (করি, করে, করেন, করিস, করা, করো) */
    private val same: Set<String> by lazy {
        val s = HashSet<String>()
        for (r in roots) for (e in listOf("ি", "ে", "েন", "িস", "া", "ো", "")) s.add(r + e)
        s.addAll(listOf("হয়", "হই", "হন", "যাই", "যায়", "যান", "খাই", "খায়", "খান", "দেই", "দেয়", "দেন", "নেই", "নেয়", "নেন", "পাই", "পায়", "পান"))
        s
    }

    /** চলিত → সাধু (first সাধু form wins; never turns a word that is the same in both styles) */
    val toSadhuMap: Map<String, String> by lazy {
        val m = LinkedHashMap<String, String>()
        // irregular and word lists first so they win over generated forms
        for ((s, c) in irregular) m.putIfAbsent(c, s)
        for ((s, c) in words) if (!s.contains(' ')) m.putIfAbsent(c, s)
        for (r in roots) for ((s, c) in endings) m.putIfAbsent(cholitRoot(r, s) + c, r + s)
        for (k in same) m.remove(k)
        // ambiguous short forms: «কাল» (time/yesterday), «তা», «এর», «কার» and «ওর» stay; context can't be guessed safely
        for (k in listOf("কাল", "হতে", "কাছে")) m.remove(k)
        m
    }

    private val phrasesC = words.filter { it.first.contains(' ') }
    private val phrasesS = words.filter { it.first.contains(' ') }.map { it.second to it.first }

    private val token = Regex("[\\u0980-\\u09FF\\u200C\\u200D]+")

    private fun norm(s: String) = s.replace("\u09DF", "\u09AF\u09BC").replace("\u09DC", "\u09A1\u09BC").replace("\u09DD", "\u09A2\u09BC")

    private fun convert(text: String, map: Map<String, String>, phrases: List<Pair<String, String>>): String {
        var t = norm(text)
        for ((a, b) in phrases) t = t.replace(norm(a), norm(b))
        val nm = HashMap<String, String>(map.size * 2)
        for ((k, v) in map) nm[norm(k)] = norm(v)
        return token.replace(t) { m ->
            val w = m.value
            nm[w] ?: run {
                // keep common suffixes: তাহারই → তারই, করিয়াও → করেও
                for (suf in listOf("ই", "ও", "টি", "টা", "রা")) if (w.length > suf.length + 1 && w.endsWith(suf)) {
                    nm[w.dropLast(suf.length)]?.let { return@run it + suf }
                }
                w
            }
        }
    }

    fun toCholit(text: String) = convert(text, toCholitMap, phrasesC)
    fun toSadhu(text: String) = convert(text, toSadhuMap, phrasesS)

    /** Rough style detection: সাধু verb/pronoun endings present. */
    fun looksSadhu(text: String): Boolean {
        val t = norm(text)
        return token.findAll(t).any { toCholitMap.containsKey(it.value) }
    }

    val size get() = toCholitMap.size
}
