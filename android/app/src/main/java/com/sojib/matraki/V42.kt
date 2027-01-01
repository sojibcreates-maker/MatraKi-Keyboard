package com.sojib.matraki

import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * v4.2 pure logic (unit-tested on the JVM, see V42Test): «আমার তথ্য» entries, their matching while typing and the
 * field rules, the AES-GCM sealing of the saved list, smart chips (trailing «=» calculator, e-mail domains, the
 * one-time-code window), theme categories / search / favourites / recents, and the key-shape colours and previews.
 * Nothing here touches android.* (the Keystore key itself lives in [InfoStore]).
 */

// =================================================================== «আমার তথ্য»

enum class InfoType(val code: String, val bn: String, val en: String) {
    NAME("name", "নাম", "Name"), PHONE("phone", "ফোন", "Phone"), EMAIL("email", "ইমেইল", "Email"), ADDR("addr", "ঠিকানা", "Address");
    companion object { fun of(code: String?): InfoType? = values().firstOrNull { it.code == code } }
}

/** One saved detail: a name, phone number, e-mail or address, with the user's own label («বাড়ি», «অফিস»…). */
data class InfoEntry(val id: String, val type: InfoType, val label: String, val value: String)

/** The saved list as JSON (only ever stored sealed by [AesGcm], or written into a backup the user chose). */
object InfoCodec {
    const val MAX = 40
    val labelChips = listOf("নিজের" to "Own", "বাড়ি" to "Home", "অফিস" to "Office", "অন্য" to "Other")
    fun encode(l: List<InfoEntry>): String = JsonLite.write(l.take(MAX).map { linkedMapOf("id" to it.id, "t" to it.type.code, "l" to it.label, "v" to it.value) })
    fun decode(s: String?): List<InfoEntry> {
        if (s.isNullOrBlank()) return emptyList()
        val arr = try { JsonLite.parse(s) } catch (_: Exception) { null } as? List<*> ?: return emptyList()
        val out = ArrayList<InfoEntry>()
        for (o in arr) {
            val m = o as? Map<*, *> ?: continue
            val t = InfoType.of(m["t"] as? String) ?: continue
            val v = (m["v"] as? String)?.trim().orEmpty(); if (v.isEmpty()) continue
            var id = (m["id"] as? String).orEmpty().ifEmpty { "e${out.size}" }
            if (out.any { it.id == id }) { var n = out.size; do { id = newId(System.currentTimeMillis(), n++) } while (out.any { it.id == id }) } // ids must stay unique for edit/delete
            out.add(InfoEntry(id, t, (m["l"] as? String).orEmpty().trim(), v))
            if (out.size >= MAX) break
        }
        return out
    }
    /** v3.20 single fields (me_name, me_phone, me_email, me_addr) → entries (moved into the sealed list once). */
    fun fromLegacy(name: String, phone: String, email: String, addr: String): List<InfoEntry> =
        listOf(InfoType.NAME to name, InfoType.PHONE to phone, InfoType.EMAIL to email, InfoType.ADDR to addr)
            .filter { it.second.isNotBlank() }.mapIndexed { i, (t, v) -> InfoEntry("m$i", t, "", v.trim()) }
    fun newId(now: Long, n: Int) = "e" + java.lang.Long.toString(now, 36) + n
    /** What @name / @phone / @email / @addr use: the first entry of each type. */
    fun firstOf(l: List<InfoEntry>): Map<String, String> = InfoType.values().associate { t -> t.code to (l.firstOrNull { it.type == t }?.value ?: "") }
    /** Chip text: «label · value» (one line, shortened). */
    fun chip(e: InfoEntry): String {
        val v = e.value.replace('\n', ' ').replace(Regex("\\s+"), " ")
        val t = if (e.label.isNotEmpty()) e.label + " · " + v else v
        return if (t.length > 30) t.take(28) + "…" else t
    }
}

/** What kind of field the keyboard is typing into (from EditorInfo.inputType), for «আমার তথ্য». */
/** NUMBER = a plain number field (matches phone numbers as digits are typed, offers nothing when empty). */
enum class Field { TEXT, EMAIL, PHONE, ADDRESS, NAME, NUMBER, BLOCKED }

object InfoMatch {
    // android.text.InputType values (kept here so this file stays pure)
    private const val CLASS_MASK = 0x0F; private const val VAR_MASK = 0xFF0
    private const val CLASS_TEXT = 1; private const val CLASS_NUMBER = 2; private const val CLASS_PHONE = 3; private const val CLASS_DATETIME = 4
    private const val V_EMAIL = 0x20; private const val V_PERSON = 0x60; private const val V_POSTAL = 0x70; private const val V_PASSWORD = 0x80
    private const val V_VISIBLE_PW = 0x90; private const val V_WEB_EMAIL = 0xD0; private const val V_WEB_PW = 0xE0; private const val V_URI = 0x10
    private const val N_PASSWORD = 0x10
    const val MIN = 2
    const val MAX_CHIPS = 3

    /** Field kind; password fields, PIN / number-password fields and private mode give [Field.BLOCKED] (nothing shown). */
    fun field(inputType: Int, privateOn: Boolean): Field {
        if (privateOn) return Field.BLOCKED
        val cls = inputType and CLASS_MASK; val v = inputType and VAR_MASK
        return when (cls) {
            CLASS_TEXT -> when (v) {
                V_PASSWORD, V_VISIBLE_PW, V_WEB_PW -> Field.BLOCKED
                V_EMAIL, V_WEB_EMAIL -> Field.EMAIL
                V_POSTAL -> Field.ADDRESS
                V_PERSON -> Field.NAME
                V_URI -> Field.TEXT
                else -> Field.TEXT
            }
            CLASS_PHONE -> Field.PHONE
            CLASS_NUMBER -> if (v == N_PASSWORD) Field.BLOCKED else Field.NUMBER
            CLASS_DATETIME -> Field.BLOCKED
            else -> if (inputType == 0) Field.TEXT else Field.BLOCKED
        }
    }
    private fun prefers(f: Field): InfoType? = when (f) { Field.EMAIL -> InfoType.EMAIL; Field.PHONE -> InfoType.PHONE; Field.ADDRESS -> InfoType.ADDR; Field.NAME -> InfoType.NAME; else -> null }
    /** Types a field shows at all: an e-mail field only e-mails, a phone/number field only phone numbers; others all. */
    private fun allowed(f: Field, t: InfoType): Boolean = when (f) { Field.BLOCKED -> false; Field.EMAIL -> t == InfoType.EMAIL; Field.PHONE, Field.NUMBER -> t == InfoType.PHONE; else -> true }

    /** A hit: the entry, and how many characters of the committed text before the cursor it replaces. */
    class Hit(val entry: InfoEntry, val replace: Int)

    private fun sep(c: Char) = c.isWhitespace() || c in ",;:/()[]<>\"'|।"
    private fun norm(s: String): String = buildString { var sp = false; for (c in s.lowercase()) { if (c.isWhitespace()) { if (!sp && isNotEmpty()) append(' '); sp = true } else { append(if (c in '০'..'৯') '0' + (c - '০') else c); sp = false } } }.trimEnd()
    private fun alnum(s: String) = s.count { it.isLetterOrDigit() }
    private fun digits(s: String) = buildString { for (c in s) { if (c in '0'..'9') append(c) else if (c in '০'..'৯') append('0' + (c - '০')) } }
    /** Word starts of [s]: 0 and every position after a separator. */
    private fun starts(s: String): List<Int> { val o = ArrayList<Int>(); for (i in s.indices) if ((i == 0 || sep(s[i - 1])) && !sep(s[i])) o.add(i); return o }

    /**
     * Saved entries that the text being typed starts. [committed] is the text before the cursor outside the word
     * being composed (its last ~64 characters), [typed] the word being composed as shown ("" when nothing is
     * composed), [roman] the phonetic letters before conversion (null outside phonetic). A hit needs [MIN]+ letters or
     * digits; it may start at any word of the entry and may reach back over words already committed ("Md Soj").
     * Phone numbers match on digits only (spaces, +, - ignored), also from a group start or, with 4+ digits, anywhere.
     */
    fun match(entries: List<InfoEntry>, committed: String, typed: String, roman: String?, f: Field): List<Hit> {
        if (f == Field.BLOCKED || entries.isEmpty()) return emptyList()
        val tails = ArrayList<Pair<String, Int>>() // (full text, committed length)
        tails.add(committed + typed to committed.length)
        if (!roman.isNullOrEmpty() && roman != typed) tails.add(committed + roman to committed.length)
        val pref = prefers(f)
        val hits = ArrayList<Pair<Hit, Int>>() // hit, rank
        for (e in entries) {
            if (!allowed(f, e.type)) continue
            var best: Hit? = null
            for ((full, cl) in tails) {
                val h = if (e.type == InfoType.PHONE) phoneHit(e, full, cl) else textHit(e, full, cl)
                if (h != null && (best == null || h.replace > best.replace)) best = h
            }
            if (best != null) hits.add(best to (if (e.type == pref) 0 else 1))
        }
        return hits.sortedBy { it.second }.map { it.first }.take(MAX_CHIPS)
    }

    private fun textHit(e: InfoEntry, full: String, cl: Int): Hit? {
        if (full.isEmpty() || sep(full.last())) return null
        val v = norm(e.value); val vStarts = starts(v)
        val st = starts(full)
        // the whole value is already there: nothing to offer
        if (st.takeLast(6).any { norm(full.substring(it)) == v }) return null
        // the longest tail first (more words), at most the last four words
        for (p in st.takeLast(4)) {
            val tail = full.substring(p)
            if (alnum(tail) < MIN) continue
            val t = norm(tail)
            if (t.isEmpty() || t == v) continue
            if (vStarts.any { v.startsWith(t, it) }) return Hit(e, (cl - p).coerceAtLeast(0))
        }
        return null
    }

    private fun phoneHit(e: InfoEntry, full: String, cl: Int): Hit? {
        // the run of digits / + / - / spaces at the end (a space may sit inside a number: "01303 468")
        var i = full.length
        while (i > 0 && (full[i - 1].isDigit() || full[i - 1] in "+- ()")) i--
        while (i < full.length && full[i] == ' ') i++
        val tail = full.substring(i); val d = digits(tail)
        if (d.length < MIN || (tail.isNotEmpty() && !tail.last().isDigit())) return null
        val pd = digits(e.value); if (pd.isEmpty() || d == pd) return null
        val groups = HashSet<Int>(); var n = 0; var prevDigit = false
        for (c in e.value) { val dg = c.isDigit(); if (dg) { if (!prevDigit) groups.add(n); n++ }; prevDigit = dg }
        val ok = pd.startsWith(d) || groups.any { pd.startsWith(d, it) } || (d.length >= 4 && pd.contains(d)) ||
            // local form of an international number: 01303… against +880 1303…
            (d.startsWith("0") && d.length >= 3 && pd.indexOf(d.substring(1)).let { it in 1..3 })
        return if (ok) Hit(e, (cl - i).coerceAtLeast(0)) else null
    }

    /** An empty field of a known kind offers its entries straight away (e-mail field → saved e-mails). */
    fun offers(entries: List<InfoEntry>, f: Field): List<InfoEntry> {
        val t = prefers(f) ?: return emptyList()
        return entries.filter { it.type == t }.take(MAX_CHIPS)
    }
    /** «@mail», «@phone» …: every saved entry of the type the alias names (the v3.20 aliases, [SmartTools.meAliases]). */
    fun alias(body: String, entries: List<InfoEntry>): List<String> {
        val b = body.lowercase(); if (b.length < MIN) return emptyList()
        val types = SmartTools.meAliases.filter { (_, al) -> al.any { it.startsWith(b) } }.keys
        return entries.filter { it.type.code in types }.map { it.value }
    }
    /** What a chip types into the field: phone fields get the digits (and a leading +) only. */
    fun insertText(e: InfoEntry, f: Field): String =
        if (e.type == InfoType.PHONE && (f == Field.PHONE || f == Field.NUMBER)) (if (e.value.trim().startsWith("+")) "+" else "") + digits(e.value) else e.value
}

/** AES-256-GCM sealing of the «আমার তথ্য» list: "v1:" + base64(iv) + ":" + base64(ciphertext+tag). */
object AesGcm {
    fun seal(key: SecretKey, plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key)
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return "v1:" + B64.encode(c.iv) + ":" + B64.encode(ct)
    }
    fun open(key: SecretKey, sealed: String): String? {
        val p = sealed.split(':'); if (p.size != 3 || p[0] != "v1") return null
        return try {
            val iv = B64.decode(p[1]) ?: return null; val ct = B64.decode(p[2]) ?: return null
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(c.doFinal(ct), Charsets.UTF_8)
        } catch (_: Exception) { null }
    }
}

// =================================================================== smart chips

object Smart42 {
    /** v4.2: a copied one-time code shows for 2 minutes (was 3). */
    const val OTP_WINDOW_MS = 120_000L
    fun otpFresh(now: Long, first: Long) = now - first in 0..OTP_WINDOW_MS

    private val exprTail = Regex("([0-9০-৯.,+\\-*/×÷%^() ]+)=$")
    /**
     * «12*5=» → "60": the arithmetic right before a typed «=» (needs a digit and an operator, not a lone number or a
     * date like 12/5). Returns the result in Bangla digits when the expression used them.
     */
    fun trailingCalc(before: String): String? {
        val m = exprTail.find(before.takeLast(64)) ?: return null
        val e = m.groupValues[1].trim()
        if (e.isEmpty() || e.none { it.isDigit() } || e.none { it in "+-*/×÷%^" }) return null
        if (Regex("^[0-9০-৯]{1,2}[/\\-][0-9০-৯]{1,2}([/\\-][0-9০-৯]{2,4})?$").matches(e.replace(" ", ""))) return null // a date
        if (Regex("^[+\\-]?[0-9০-৯.,]+%?$").matches(e.replace(" ", ""))) return null
        val v = SmartTools.calc(e) ?: return null
        return SmartTools.fmt(v, e.any { it in '০'..'৯' })
    }

    val domains = listOf("gmail.com", "yahoo.com", "outlook.com", "hotmail.com", "icloud.com", "proton.me", "live.com")
    private val emailTail = Regex("(?:^|[\\s<(,;:])[A-Za-z0-9._%+\\-]+@([A-Za-z0-9.\\-]*)$")
    /**
     * After «name@» or «name@gm»: the domains that complete it, the user's own saved domains first. Each pair is
     * (chip label "@gmail.com", text to add after what was typed "mail.com").
     */
    fun emailDomains(before: String, saved: List<String> = emptyList()): List<Pair<String, String>> {
        val m = emailTail.find(before.takeLast(80)) ?: return emptyList()
        val typed = m.groupValues[1].lowercase()
        val own = saved.mapNotNull { it.substringAfter('@', "").lowercase().trim().ifEmpty { null } }
        return (own + domains).distinct().filter { it.startsWith(typed) && it != typed }.take(3).map { "@$it" to it.substring(typed.length) }
    }
}

// =================================================================== themes tab

object ThemeCats {
    const val ALL = "all"; const val LIGHT = "light"; const val DARK = "dark"; const val COLOR = "color"; const val CLASSIC = "classic"; const val CUSTOM = "custom"; const val FAV = "fav"
    /** Category chips of Settings › থিম, in order. */
    val ids = listOf(ALL, FAV, LIGHT, DARK, COLOR, CLASSIC, CUSTOM)
    val labels = mapOf(ALL to ("সব" to "All"), FAV to ("★ প্রিয়" to "★ Favourites"), LIGHT to ("সাধারণ / লাইট" to "Plain / light"), DARK to ("ডার্ক" to "Dark"),
        COLOR to ("রঙিন / গ্রেডিয়েন্ট" to "Colourful / gradient"), CLASSIC to ("ক্লাসিক" to "Classic"), CUSTOM to ("ছবি / কাস্টম" to "Photo / custom"))
    /** The one category of a theme: classic ids, art or gradient themes, then light or dark by the theme's own flag. */
    fun of(id: String, t: Theme): String = when {
        id.startsWith("c_") -> CLASSIC
        id == "auto" -> LIGHT
        t.art != 0 || t.bg2 != 0 -> COLOR
        id in setOf("rose", "sky", "mint", "lavender", "sand", "plum", "coffee", "teal", "green", "crimson") -> COLOR
        t.dark -> DARK
        else -> LIGHT
    }
    /** Search over the Bangla name, English name and id (case-insensitive, every word must match). */
    fun search(q: String, all: Map<String, Pair<String, Theme>>, en: Map<String, String>): List<String> {
        val words = q.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return all.keys.toList()
        return all.keys.filter { id -> val hay = (id + " " + all[id]!!.first + " " + (en[id] ?: "")).lowercase(); words.all { hay.contains(it) } }
    }
    fun parseList(raw: String?): List<String> = raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    fun toggleFav(l: List<String>, id: String): List<String> = if (id in l) l - id else l + id
    /** Recently used: the picked theme first, no repeats, at most [max]. */
    fun pushRecent(l: List<String>, id: String, max: Int = 6): List<String> = (listOf(id) + l.filter { it != id }).take(max)
}

// =================================================================== key shapes

object ShapePreview {
    class Pal(val page: Int, val key: Int, val special: Int, val enter: Int, val text: Int, val frame: Int)
    /** v4.2 preview card colours: one high-contrast palette for every shape (white keys on a mid blue-grey page). */
    fun palette(@Suppress("UNUSED_PARAMETER") shape: Int) = Pal(0xFFA3B1C6.toInt(), 0xFFFFFFFF.toInt(), 0xFF5F6F87.toInt(), 0xFF1A73E8.toInt(), 0xFF141B26.toInt(), 0xFF56647A.toInt())
}

object ShapeTheme {
    /** The keyboard theme as a key shape needs it (outline: no fills, glass: frost, neumorphic: page-coloured keys). */
    fun adapt(t: Theme, s: Int): Theme {
        if (s != KeyShape.OUTLINE && s != KeyShape.GLASS && s != KeyShape.NEUMORPH && s != KeyShape.FLAT) return t
        val key = KeyShape.fill(s, t.key, t.bg, t.text, t.dark)
        val special = when (s) {
            KeyShape.OUTLINE -> 0
            KeyShape.GLASS -> if (t.dark) 0x1FFFFFFF else 0x66FFFFFF
            KeyShape.NEUMORPH -> key
            else -> t.special
        }
        val pressed = when (s) {
            KeyShape.OUTLINE -> (t.text and 0x00FFFFFF) or 0x26000000
            KeyShape.GLASS -> if (t.dark) 0x4DFFFFFF else 0xCCFFFFFF.toInt()
            KeyShape.NEUMORPH -> dim(key, if (t.dark) 0.18f else 0.06f)
            else -> t.keyPressed
        }
        return Theme(t.bg, key, pressed, special, t.text, t.hint, t.accent, t.accentText, t.strip, 0, if (s == KeyShape.FLAT) 0 else t.border, t.dark, t.bg2, t.art, t.ink1, t.ink2, t.stripA)
    }
    private fun dim(c: Int, k: Float): Int {
        fun ch(v: Int) = (v * (1f - k)).toInt().coerceIn(0, 255)
        return (c and 0xFF000000.toInt()) or (ch(c shr 16 and 255) shl 16) or (ch(c shr 8 and 255) shl 8) or ch(c and 255)
    }
}

/**
 * v4.2 startup fix: the keyboard compares a signature of its look on every field it opens in. It used the theme
 * object's identity hash, and the custom-colour theme is a new object on every read, so the whole input view was
 * rebuilt each time the keyboard came up with a custom theme. This hashes the colours instead.
 */
object ThemeSig {
    fun of(t: Theme): Int {
        var h = 17
        for (v in intArrayOf(t.bg, t.key, t.keyPressed, t.special, t.text, t.hint, t.accent, t.accentText, t.strip, t.shadow, t.border, if (t.dark) 1 else 0, t.bg2, t.art, t.ink1, t.ink2, t.stripA)) h = h * 31 + v
        return h
    }
}

/**
 * v4.2: the intro shows on the first open, and once more after an update from a version without the 4.1.1 voice intro
 * (versionCode < 41: [Prefs.introVersion] < [CURRENT]), so updated users hear the guide.
 */
object IntroGate {
    const val CURRENT = 41
    fun shouldShow(seen: Boolean, version: Int) = !seen || version < CURRENT
}
