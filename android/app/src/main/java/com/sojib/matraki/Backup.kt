package com.sojib.matraki

/**
 * v3.21 «ব্যাকআপ ও রিস্টোর»: one .matraki file (JSON) with the settings and theme, shortcuts, «আমার তথ্য», voice
 * «আমার শব্দ», learned words and word pairs, remembered spellings and the AI's learning. Saved and opened through
 * the system file picker (Storage Access Framework), so no storage permission. The Groq key is left out unless the
 * user ticks it. On import the file is checked first, then «মিলিয়ে নিন» (keep this phone's settings, add the file's
 * words and shortcuts) or «পুরোটা বদলান» (everything from the file). Pure (JsonLite), unit tested.
 */
object Backup {
    const val APP = "MatraKi"
    const val VERSION = 2
    const val MAX_BYTES = 20 * 1024 * 1024
    val FILES = listOf("user_bn.txt", "user_en.txt", "phonetic_memory.txt", "user_bn_bg.txt", "user_en_bg.txt", MatraAi.PERSONAL)
    /** Never in a file: the photo, clipboard history, one-time codes, update state, caches and logs. */
    private val SKIP = setOf("clips", "clip_ts", "otp_seen", "otp_used", "groq_key", "dict_load_log", "cur_rates", "cur_rates_at", "dict_stamp", "ai_stamp")
    fun skip(k: String) = k in SKIP || k.startsWith("bg_") || k.startsWith("perf_") || (k.startsWith("upd_") && k !in setOf("upd_auto", "upd_notify"))
    private val keyOk = Regex("^[A-Za-z0-9_.\\-]{1,64}$")

    class Bad(val bn: String, val en: String) : Exception(en)

    /** [info]: v4.2 «আমার তথ্য» entries, present only when the user ticked «আমার তথ্য-ও রাখুন» while saving. */
    class Data(val prefs: Map<String, Any?>, val files: Map<String, String>, val made: Long, val appVersion: String, val info: List<InfoEntry> = emptyList())

    /** Prefs values: Boolean, Int, Long, Float, String, Set<String>. Longs, floats and sets are tagged (v1 format kept). */
    fun export(prefs: Map<String, *>, files: Map<String, String>, includeKey: Boolean, appVersion: String, now: Long, info: List<InfoEntry>? = null): String {
        val p = LinkedHashMap<String, Any?>()
        for ((k, v) in prefs.entries.sortedBy { it.key }) {
            if (k == "groq_key") { if (includeKey && v is String && v.isNotBlank()) p[k] = v; continue }
            if (skip(k)) continue
            p[k] = when (v) {
                is Set<*> -> mapOf("set" to v.map { it.toString() }.sorted())
                is Long -> mapOf("long" to v)
                is Float -> mapOf("float" to v.toDouble())
                is Boolean, is Int, is String -> v
                else -> continue
            }
        }
        val f = LinkedHashMap<String, Any?>()
        for (n in FILES) files[n]?.let { f[n] = it }
        val root = linkedMapOf<String, Any?>("app" to APP, "version" to VERSION, "made" to now, "appVersion" to appVersion, "prefs" to p, "files" to f)
        // v4.2: «আমার তথ্য» only when asked for (plain text inside the file: the user is warned before saving)
        if (!info.isNullOrEmpty()) root["info"] = InfoCodec.encode(info)
        return JsonLite.write(root)
    }

    /** Reads and checks a backup; throws [Bad] with a Bangla and an English reason. */
    fun parse(text: String): Data {
        if (text.length > MAX_BYTES) throw Bad("ফাইলটা অনেক বড়, এটা মাত্রাকির ব্যাকআপ নয়", "The file is too big to be a MatraKi backup")
        val root = try { JsonLite.parse(text.trimStart('\uFEFF')) } catch (_: Exception) { null } as? Map<*, *>
            ?: throw Bad("ফাইলটা পড়া গেল না (JSON নয়)", "Couldn't read the file (not JSON)")
        if (root["app"] != APP) throw Bad("এটা মাত্রাকির ব্যাকআপ ফাইল নয়", "Not a MatraKi backup file")
        val ver = (root["version"] as? Long)?.toInt() ?: throw Bad("ব্যাকআপের সংস্করণ নেই", "The backup has no version")
        if (ver < 1 || ver > VERSION) throw Bad("এই ব্যাকআপ নতুন সংস্করণের, আগে মাত্রাকি আপডেট করুন", "This backup is from a newer version; update MatraKi first")
        val pin = root["prefs"] as? Map<*, *> ?: throw Bad("ব্যাকআপে সেটিংস নেই", "The backup has no settings")
        val prefs = LinkedHashMap<String, Any?>()
        for ((k0, v) in pin) {
            val k = k0 as? String ?: continue
            if (!keyOk.matches(k) || (skip(k) && k != "groq_key")) continue
            val x: Any? = when (v) {
                is Boolean, is String -> v
                is Long -> if (v in Int.MIN_VALUE..Int.MAX_VALUE) v.toInt() else v
                is Double -> v.toFloat()
                is Map<*, *> -> when {
                    v["set"] is List<*> -> (v["set"] as List<*>).filterIsInstance<String>().toSet()
                    v["long"] is Long -> v["long"]
                    v["float"] is Number -> (v["float"] as Number).toFloat()
                    else -> null
                }
                else -> null
            }
            if (x != null) prefs[k] = x
        }
        if (prefs["groq_key"].let { it != null && (it !is String || !it.startsWith("gsk_") || it.length > 200) }) prefs.remove("groq_key")
        val files = LinkedHashMap<String, String>()
        (root["files"] as? Map<*, *>)?.forEach { (n, c) -> if (n is String && n in FILES && c is String && c.length < MAX_BYTES) files[n] = c }
        val info = InfoCodec.decode(root["info"] as? String)
        return Data(prefs, files, root["made"] as? Long ?: 0L, root["appVersion"] as? String ?: "", info)
    }

    /** Lines "key…\tnumber": the bigger number wins (a negative «forgotten» mark on this phone stays); else this phone's line wins. */
    fun mergeLines(cur: String?, add: String?): String {
        if (add.isNullOrBlank()) return cur ?: ""
        if (cur.isNullOrBlank()) return add
        val out = LinkedHashMap<String, String>()
        val heads = ArrayList<String>()
        fun key(l: String): Pair<String, Double?> {
            val i = l.lastIndexOf('\t'); if (i <= 0) return l to null
            val n = l.substring(i + 1).toDoubleOrNull()
            return if (n != null) l.substring(0, i) to n else l.substring(0, l.indexOf('\t')) to null
        }
        for (l in cur.lines()) { if (l.isBlank()) continue; if (l.startsWith("#")) { if (l !in heads) heads.add(l); continue }; out[key(l).first] = l }
        for (l in add.lines()) {
            if (l.isBlank()) continue
            if (l.startsWith("#")) { if (heads.isEmpty()) heads.add(l); continue }
            val (k, n) = key(l)
            val old = out[k]
            if (old == null) { out[k] = l; continue }
            val on = key(old).second
            if (n != null && on != null && on >= 0 && n > on) out[k] = l
        }
        return (heads + out.values).joinToString("\n")
    }

    /** Shortcuts «key\tvalue» joined by \u0001: this phone's ones stay, the file's new keys are added. */
    fun mergeSnippets(cur: String?, add: String?): String {
        val m = LinkedHashMap<String, String>()
        fun put(s: String?, over: Boolean) = s.orEmpty().split('\u0001').forEach { val i = it.indexOf('\t'); if (i > 0) { val k = it.substring(0, i); if (over || k !in m) m[k] = it } }
        put(cur, true); put(add, false)
        return m.values.joinToString("\u0001")
    }

    /** Voice «আমার শব্দ» lines: union, this phone's order first. */
    fun mergeVocab(cur: String?, add: String?): String {
        val seen = LinkedHashSet<String>()
        (cur.orEmpty().lines() + add.orEmpty().lines()).map { it.trimEnd() }.filter { it.isNotBlank() }.forEach { seen.add(it) }
        return seen.joinToString("\n")
    }

    class Plan(val prefs: Map<String, Any?>, val removeOthers: Boolean, val files: Map<String, String>)

    /**
     * What to write. Replace: every setting and file from the backup (this phone's own photo, clipboard and Groq key
     * stay unless the file has a key). Merge: settings this phone doesn't have yet, «আমার তথ্য» fields that are empty
     * here, shortcuts / voice words / learned words added to what is here.
     */
    fun plan(cur: Map<String, *>, curFiles: Map<String, String>, d: Data, replace: Boolean): Plan {
        if (replace) return Plan(d.prefs, true, d.files)
        val p = LinkedHashMap<String, Any?>()
        for ((k, v) in d.prefs) {
            when {
                k == "snippets" -> p[k] = mergeSnippets(cur[k] as? String, v as? String)
                k == "voice_custom_vocab" -> p[k] = mergeVocab(cur[k] as? String, v as? String)
                k.startsWith("me_") -> if ((cur[k] as? String).isNullOrBlank()) p[k] = v
                k == "groq_key" -> if ((cur[k] as? String).isNullOrBlank()) p[k] = v
                k !in cur -> p[k] = v
            }
        }
        val f = LinkedHashMap<String, String>()
        for ((n, c) in d.files) f[n] = mergeLines(curFiles[n], c)
        return Plan(p, false, f)
    }

    /** Keys a replace keeps from this phone (not in backups). */
    fun keepOnReplace(k: String) = skip(k) || k == "groq_key" || k == "intro_seen"

    /** v4.2 «আমার তথ্য» after a restore: replace takes the file's list (when it has one); merge adds entries not here yet. */
    fun mergeInfo(cur: List<InfoEntry>, add: List<InfoEntry>, replace: Boolean): List<InfoEntry> {
        if (add.isEmpty()) return cur
        if (replace) return add.take(InfoCodec.MAX)
        return (cur + add.filter { a -> cur.none { it.type == a.type && it.value == a.value } }).take(InfoCodec.MAX)
    }

    fun summary(d: Data, en: Boolean): String {
        fun cnt(n: String) = d.files[n]?.lines()?.count { it.isNotBlank() && !it.startsWith("#") } ?: 0
        val words = cnt("user_bn.txt") + cnt("user_en.txt")
        val snips = (d.prefs["snippets"] as? String).orEmpty().split('\u0001').count { it.contains('\t') }
        val date = if (d.made <= 0) "?" else if (en) java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(java.util.Date(d.made))
            else java.util.Calendar.getInstance().apply { timeInMillis = d.made }.let { SmartTools.banglaDate(it).substringBefore(',') }
        fun n(x: Int) = if (en) x.toString() else SmartTools.bnDigits(x.toString())
        return if (en) "Made ${date}${if (d.appVersion.isNotEmpty()) " (v${d.appVersion})" else ""}: ${n(d.prefs.size)} settings, ${n(words)} learned words, ${n(snips)} shortcuts" +
            (if (d.prefs.containsKey("groq_key")) ", includes a Groq key" else "") + (if (d.info.isNotEmpty()) ", ${n(d.info.size)} of «My details»" else "") + "."
        else "তৈরি ${date}${if (d.appVersion.isNotEmpty()) " (v${d.appVersion})" else ""}: ${n(d.prefs.size)}টি সেটিং, ${n(words)}টি শেখা শব্দ, ${n(snips)}টি শর্টকাট" +
            (if (d.prefs.containsKey("groq_key")) ", Groq কী-সহ" else "") + (if (d.info.isNotEmpty()) ", «আমার তথ্য»-এর ${n(d.info.size)}টি" else "") + "।"
    }

    fun fileName(now: Long) = "matraki-backup-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now)) + ".matraki"
}
