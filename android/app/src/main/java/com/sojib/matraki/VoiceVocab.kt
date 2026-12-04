package com.sojib.matraki

/**
 * v3.20 tech / AI brand vocabulary for voice typing. Google's recognizer and Whisper often write ChatGPT as
 * «চ্যাট জিপিটি», "chat gpt" or "chad GPT", Claude as «ক্লাউড», DeepSeek as «ডিপ সিক». This:
 *  - gives the recognizer biasing strings ([biasWords], EXTRA_BIASING_STRINGS on Android 13+) and Whisper a prompt,
 *  - fixes the result after recognition ([correct]) to one spelling: English brand spelling (ChatGPT, default) or
 *    Bangla script (চ্যাটজিপিটি) in Bangla sentences,
 *  - takes the user's own list ([parseCustom]): plain words are hints only, «heard = write» lines also correct.
 * Conservative: words that are also ordinary words («ক্লাউড» cloud, "perplexity", "co pilot") change only when an AI
 * word is close by. Pure Kotlin (unit-tested on the JVM).
 */
object TechVocab {
    /** [en] English spelling, [bn] Bangla-script spelling, [heard] what recognizers write, [ctx] = only near an AI word. */
    class Brand(val en: String, val bn: String, val heard: List<String>, val ctx: List<String> = emptyList())

    val brands = listOf(
        Brand("ChatGPT", "চ্যাটজিপিটি", listOf("chatgpt", "chat gpt", "chat g p t", "chad gpt", "chat gbt", "chat gpd", "chat jipiti", "chat gipiti",
            "চ্যাটজিপিটি", "চ্যাট জিপিটি", "চ্যাট জি পি টি", "চ্যাট জিপিটি", "চাট জিপিটি", "চ্যাট জিবিটি", "চ্যাট জিপিটী", "চ্যাটজিবিটি", "চেট জিপিটি", "চ্যাট জিপিডি")),
        Brand("GPT", "জিপিটি", listOf("জিপিটি", "জি পি টি")),
        Brand("OpenAI", "ওপেনএআই", listOf("openai", "open ai", "open a i", "ওপেন এআই", "ওপেনএআই", "ওপেন এ আই", "ওপেন এয়াই")),
        Brand("Gemini", "জেমিনি", listOf("gemini", "জেমিনি", "জেমিনাই", "জেমিনী", "জেমেনি")),
        Brand("Claude", "ক্লড", listOf("claude", "ক্লড", "ক্লোড", "ক্লদ"), ctx = listOf("cloud", "clawed", "clod", "ক্লাউড")),
        Brand("Anthropic", "অ্যানথ্রপিক", listOf("anthropic", "অ্যানথ্রপিক", "এনথ্রপিক", "অ্যান্থ্রপিক", "এনথ্রোপিক", "অ্যানথ্রোপিক")),
        Brand("Copilot", "কোপাইলট", listOf("copilot", "কোপাইলট", "কো পাইলট", "কোপাইলেট", "কপাইলট"), ctx = listOf("co pilot", "co-pilot")),
        Brand("Grok", "গ্রক", listOf("grok", "গ্রক", "গ্রোক", "গ্রুক")),
        Brand("DeepSeek", "ডিপসিক", listOf("deepseek", "deep seek", "deep sik", "ডিপসিক", "ডিপ সিক", "ডিপসীক", "ডিপ সীক", "ডীপ সিক")),
        Brand("Perplexity", "পারপ্লেক্সিটি", listOf("পারপ্লেক্সিটি", "পারপ্লেক্সিটি", "পারপ্লেক্সিটী", "পার প্লেক্সিটি", "পারপ্লেক্সিটি"), ctx = listOf("perplexity")),
        Brand("Meta AI", "মেটা এআই", listOf("meta ai", "meta a i", "মেটা এআই", "মেটা এ আই", "মেটা এয়াই", "মেটা AI")),
        Brand("Midjourney", "মিডজার্নি", listOf("midjourney", "mid journey", "মিডজার্নি", "মিড জার্নি", "মিডজার্নী", "মিড জার্নী")),
        Brand("Llama", "লামা", emptyList(), ctx = listOf("llama", "lama", "লামা")),
        Brand("YouTube", "ইউটিউব", listOf("youtube", "you tube", "ইউটিউব", "ইউ টিউব", "ইউটিউভ", "ইউটুব")),
        Brand("Facebook", "ফেসবুক", listOf("facebook", "face book", "ফেসবুক", "ফেস বুক", "ফেইসবুক", "ফেইস বুক")),
        Brand("WhatsApp", "হোয়াটসঅ্যাপ", listOf("whatsapp", "whats app", "what's app", "what sapp", "হোয়াটসঅ্যাপ", "হোয়াটস অ্যাপ", "হোয়াটসআপ", "হোয়াটস আপ", "হোয়াটসঅ্যাপ", "ওয়াটসঅ্যাপ", "ওয়াটস অ্যাপ", "ওয়াটসআপ", "হোয়াটসএপ")),
        Brand("Instagram", "ইনস্টাগ্রাম", listOf("instagram", "insta gram", "ইনস্টাগ্রাম", "ইন্সটাগ্রাম", "ইনস্টা গ্রাম", "ইনস্তাগ্রাম")),
        Brand("TikTok", "টিকটক", listOf("tiktok", "tik tok", "টিকটক")),
        Brand("Telegram", "টেলিগ্রাম", listOf("টেলিগ্রাম", "টেলি গ্রাম")),
        Brand("Messenger", "মেসেঞ্জার", listOf("মেসেঞ্জার", "ম্যাসেঞ্জার", "মেসেন্জার")),
        Brand("Gmail", "জিমেইল", listOf("gmail", "g mail", "জিমেইল", "জি মেইল", "জিমেল")),
        Brand("Google", "গুগল", listOf("গুগল", "গুগোল")),
        Brand("LinkedIn", "লিংকডইন", listOf("linkedin", "লিংকডইন", "লিঙ্কডইন", "লিংকড ইন", "লিঙ্কড ইন")),
        Brand("Netflix", "নেটফ্লিক্স", listOf("netflix", "net flix", "নেটফ্লিক্স", "নেট ফ্লিক্স")),
        Brand("bKash", "বিকাশ", listOf("bkash", "b kash")),
        Brand("iPhone", "আইফোন", listOf("iphone", "আইফোন", "আই ফোন")),
        Brand("Android", "অ্যান্ড্রয়েড", listOf("অ্যান্ড্রয়েড", "এন্ড্রয়েড", "অ্যান্ড্রয়েড", "এনড্রয়েড")),
        Brand("Canva", "ক্যানভা", listOf("ক্যানভা")),
        Brand("MatraKi", "মাত্রাকি", listOf("matraki", "matra ki", "মাত্রাকি", "মাত্রা কি"), ctx = emptyList()))

    /** Words that make an ambiguous match ([Brand.ctx]) count as the AI product. */
    private val aiWords = listOf("ai", "a.i.", "এআই", "এ আই", "chatbot", "চ্যাটবট", "চ্যাট বট", "model", "মডেল", "prompt", "প্রম্পট", "প্রমপ্ট",
        "anthropic", "অ্যানথ্রপিক", "openai", "llm", "এলএলএম", "sonnet", "opus", "haiku", "বট", "bot", "copilot", "github", "microsoft", "মাইক্রোসফট",
        "chatgpt", "চ্যাটজিপিটি", "gemini", "জেমিনি", "gpt", "জিপিটি", "deepseek", "ডিপসিক", "grok", "গ্রক", "meta", "মেটা", "llama", "আর্টিফিশিয়াল", "artificial")

    /** «মাত্রা কি» is also an ordinary Bangla question («মাত্রা কী»): MatraKi only from Latin forms or the joined word. */
    private val notLoose = setOf("মাত্রা কি")

    private const val B = "\\u0980-\\u09FF"
    /** Bangla case endings kept after a corrected brand («চ্যাটজিপিটির», «ইউটিউবে»). */
    private const val SUFFIX = "(য়ের|য়ে|দের|তেও|এর|ের|রও|তে|কে|টা|টি|ও|ই|র|ে|য়)?"

    class Rule(val re: Regex, val en: String, val bn: String, val ctx: Boolean)

    private fun pat(v: String): String {
        return v.trim().split(Regex("\\s+")).joinToString("[\\s\\-.]*") { Regex.escape(it) }
    }
    private fun rule(heard: List<String>, en: String, bn: String, ctx: Boolean): Rule? {
        if (heard.isEmpty()) return null
        val alts = heard.distinct().sortedByDescending { it.length }.joinToString("|") { pat(it) }
        return Rule(Regex("(?<![\\p{L}\\p{M}\\p{N}])(?:$alts)$SUFFIX(?![\\p{L}\\p{M}\\p{N}])", RegexOption.IGNORE_CASE), en, bn, ctx)
    }

    private val builtIn: List<Rule> by lazy {
        brands.flatMap { b -> listOfNotNull(rule(b.heard.filter { it !in notLoose }, b.en, b.bn, false), rule(b.ctx, b.en, b.bn, true)) }
    }

    /** A user line: «heard, heard = write» (corrects) or a plain word (a hint only). */
    class Custom(val write: String, val heard: List<String>)

    /** One entry per line (or comma-separated when there is no «=»). */
    fun parseCustom(text: String): List<Custom> {
        val out = ArrayList<Custom>()
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val eq = line.lastIndexOf('=')
            if (eq > 0) {
                val write = line.substring(eq + 1).trim()
                val heard = line.substring(0, eq).split(',').map { it.trim() }.filter { it.isNotEmpty() && !it.equals(write, true) }
                if (write.isNotEmpty() && write.length <= 40) out.add(Custom(write, heard))
            } else line.split(',').map { it.trim() }.filter { it.length in 2..40 }.forEach { out.add(Custom(it, emptyList())) }
        }
        return out
    }

    /** The user's spellings plus the brand names: hints for the recognizer (≤ [max]). */
    fun biasWords(custom: List<Custom>, bangla: Boolean, max: Int = 60): List<String> {
        val out = LinkedHashSet<String>()
        custom.forEach { out.add(it.write) }
        brands.forEach { b -> out.add(b.en); if (bangla) out.add(b.bn) }
        return out.take(max)
    }

    /** For Whisper's prompt: a short list of the names it should spell this way. */
    fun promptWords(custom: List<Custom>): List<String> = (custom.map { it.write } + promptBrands).distinct().take(24)
    private val promptBrands = listOf("ChatGPT", "Gemini", "Claude", "Copilot", "Grok", "DeepSeek", "Perplexity", "Meta AI", "Midjourney", "OpenAI", "YouTube", "WhatsApp")

    // the user's rules compiled once per list (the keyboard keeps one parsed list until the setting changes)
    @Volatile private var lastCustom: List<Custom>? = null
    @Volatile private var customRules: List<Rule?> = emptyList()

    fun hasBangla(s: String) = s.any { it in '\u0980'..'\u09FF' }

    /** Bangla ending after an English spelling: «ChatGPT-এর», «YouTube-এ» (never a lone vowel sign). */
    private fun enEnding(suf: String): String = when (suf) {
        "" -> ""
        "ের", "য়ের" -> "-এর"
        "ে", "য়ে" -> "-এ"
        "য়" -> "-এ"
        else -> "-$suf"
    }

    private fun nearAi(s: String, start: Int, end: Int): Boolean {
        val win = s.substring((start - 48).coerceAtLeast(0), (end + 48).coerceAtMost(s.length)).lowercase()
        val self = s.substring(start, end).lowercase()
        val rest = win.replaceFirst(self, " ")
        return aiWords.any { w -> Regex("(?<![\\p{L}\\p{M}\\p{N}])" + Regex.escape(w) + "(?![\\p{L}\\p{M}])").containsMatchIn(rest) }
    }

    /**
     * Spells tech / AI names the one way. [style]: "en" (ChatGPT, default), "bn" (চ্যাটজিপিটি in Bangla sentences; English
     * sentences keep the English spelling) or "off" (only the user's own corrections). [custom] corrections run first.
     */
    fun correct(text: String, style: String = "en", custom: List<Custom> = emptyList()): String {
        if (text.isBlank()) return text
        var s = text
        if (custom !== lastCustom) { lastCustom = custom; customRules = custom.map { c -> if (c.heard.isEmpty()) null else rule(c.heard, c.write, c.write, false) } }
        val compiled = customRules
        for ((ci, c) in custom.withIndex()) {
            val r = compiled.getOrNull(ci) ?: continue
            s = r.re.replace(s) { m -> c.write + m.groupValues[1].let { if (hasBangla(c.write)) it else enEnding(it) } }
        }
        if (style == "off") return s
        val bnOut = style == "bn" && hasBangla(s)
        for (r in builtIn) {
            if (!r.re.containsMatchIn(s)) continue
            val src = s
            s = r.re.replace(src) { m ->
                if (r.ctx && !nearAi(src, m.range.first, m.range.last + 1)) return@replace m.value
                val suf = m.groupValues[1]
                if (bnOut) r.bn + suf else r.en + enEnding(suf)
            }
        }
        return s
    }
}
