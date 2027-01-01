package com.sojib.matraki

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * v4.1 pure logic (unit-tested on the JVM, see V41Test): the customizable toolbar, key and popup shapes, the
 * toolbar rim animation colours, the RGB-wave key labels, find & replace, «গোপন বার্তা» (AES-GCM + PBKDF2) and the
 * .matrakitheme file. Nothing here touches android.* so it runs in plain JUnit.
 */

/** «টুলবার»: up to [MAX] shortcuts the user picks and orders (Hold & drag), the rest in the all-tools panel. */
object ToolbarTools {
    const val MAX = 6
    class Tool(val id: String, val bn: String, val en: String)
    val all = listOf(
        Tool("emoji", "ইমোজি", "Emoji"), Tool("clip", "ক্লিপবোর্ড", "Clipboard"), Tool("mic", "ভয়েস", "Voice"),
        Tool("translate", "অনুবাদ", "Translate"), Tool("onehand", "এক হাতে", "One-handed"), Tool("settings", "সেটিংস", "Settings"),
        Tool("theme", "থিম", "Theme"), Tool("font", "ফন্ট স্টাইল", "Font styles"), Tool("resize", "আকার", "Resize"),
        Tool("floating", "ভাসমান", "Floating"), Tool("layouts", "লেআউট", "Layouts"), Tool("ai", "এআই রিরাইট", "AI rewrite"),
        Tool("qr", "QR কোড", "QR code"), Tool("find", "খুঁজে বদলান", "Find & replace"), Tool("secret", "গোপন বার্তা", "Secret message"),
        Tool("incognito", "প্রাইভেট", "Private"), Tool("cursor", "কার্সর ও এডিট", "Cursor & edit"), Tool("calc", "ক্যালকুলেটর", "Calculator"),
        Tool("convert", "Banglish › বাংলা", "Banglish › Bangla"), Tool("myinfo", "আমার তথ্য", "My details"),
        Tool("undo", "আনডু", "Undo"), Tool("redo", "রিডু", "Redo"))
    val ids = all.map { it.id }
    val DEFAULT = listOf("emoji", "clip", "mic", "translate", "onehand", "settings")
    fun tool(id: String): Tool? = all.firstOrNull { it.id == id }
    /** Stored list: unknown ids dropped, no repeats, at most [MAX]; nothing stored = [DEFAULT]; "-" = an empty toolbar. */
    fun parse(raw: String?): List<String> {
        if (raw == null || raw.isBlank()) return DEFAULT
        if (raw.trim() == "-") return emptyList()
        val out = ArrayList<String>()
        for (p in raw.split(',')) { val id = p.trim(); if (id in ids && id !in out && out.size < MAX) out.add(id) }
        return out
    }
    fun encode(l: List<String>): String = if (l.isEmpty()) "-" else parse(l.joinToString(",")).joinToString(",")
    /** Tap «যোগ/সরান»: removes a chosen tool, or adds it at the end while there is room. */
    fun toggle(l: List<String>, id: String): List<String> = when {
        id in l -> l - id
        id !in ids || l.size >= MAX -> l
        else -> l + id
    }
    /** Drag inside the toolbar row. */
    fun move(l: List<String>, from: Int, to: Int): List<String> {
        if (from !in l.indices) return l
        val m = l.toMutableList(); val x = m.removeAt(from); m.add(to.coerceIn(0, m.size), x); return m
    }
    /**
     * Drag from the grid onto slot [at]: a chosen tool moves there; a new one is inserted while there is room, else it
     * takes the place of the tool in that slot.
     */
    fun insert(l: List<String>, id: String, at: Int): List<String> {
        if (id !in ids) return l
        val i = l.indexOf(id)
        if (i >= 0) return move(l, i, at)
        val m = l.toMutableList()
        if (m.size < MAX) m.add(at.coerceIn(0, m.size), id) else m[at.coerceIn(0, m.size - 1)] = id
        return m
    }
}

/** «কী-গুলোর শেপ»: key shapes drawn by the keyboard ([ShapePainter]); v4.2 adds nine (8..16). */
object KeyShape {
    const val NORMAL = 0; const val PILL = 1; const val RECT = 2; const val KEYCAP = 3
    const val SOFT3D = 4; const val TYPEWRITER = 5; const val PIXEL = 6; const val CYBER = 7
    // v4.2
    const val SQUIRCLE = 8; const val HEXAGON = 9; const val BUBBLE = 10; const val NEUMORPH = 11; const val OUTLINE = 12
    const val GLASS = 13; const val FLAT = 14; const val OCTAGON = 15; const val MECH = 16
    val ids = intArrayOf(NORMAL, PILL, RECT, KEYCAP, SOFT3D, TYPEWRITER, PIXEL, CYBER, SQUIRCLE, HEXAGON, BUBBLE, NEUMORPH, OUTLINE, GLASS, FLAT, OCTAGON, MECH)
    val labels = listOf("সাধারণ" to "Normal", "পিল / রাউন্ড" to "Pill / round", "আয়তক্ষেত্র" to "Rectangle", "3D কীক্যাপ" to "3D keycap",
        "সফট 3D" to "Soft 3D", "টাইপরাইটার" to "Typewriter", "পিক্সেল 3D" to "Pixel 3D", "সাইবার ট্যাব" to "Cyber tab",
        "স্কুইর্কল" to "Squircle", "ষড়ভুজ" to "Hexagon", "বাবল / গোল" to "Bubble", "নিউমরফিক" to "Neumorphic", "শুধু আউটলাইন" to "Outline only",
        "গ্লাস / ফ্রস্টেড" to "Frosted glass", "ফ্ল্যাট মিনিমাল" to "Flat minimal", "কাটা কোণ" to "Cut corners", "মেকানিক্যাল" to "Mechanical")
    fun valid(s: Int) = if (s in ids) s else NORMAL
    /** Depth of the 3D skirt under the key face, in dp (0 = flat). */
    fun depthDp(s: Int): Float = when (s) { KEYCAP -> 3.6f; SOFT3D -> 2.2f; PIXEL -> 3f; MECH -> 4f; else -> 0f }
    /** Corner radius in px for a key face of height [h] and width [w], given the user's own radius [userR]. */
    fun radius(s: Int, userR: Float, w: Float, h: Float, density: Float): Float = when (s) {
        PILL, TYPEWRITER, BUBBLE -> minOf(w, h) / 2f
        RECT -> minOf(2f * density, h / 2f)
        PIXEL, HEXAGON, OCTAGON -> 0f
        CYBER -> minOf(3f * density, h / 2f)
        SOFT3D, NEUMORPH -> minOf(maxOf(userR, 10f * density), h / 2f)
        SQUIRCLE -> minOf(w, h) * 0.42f
        GLASS -> minOf(maxOf(userR, 8f * density), h / 2f)
        FLAT -> minOf(maxOf(userR * 0.5f, 3f * density), h / 2f)
        MECH -> minOf(maxOf(userR * 0.6f, 4f * density), h / 2f)
        else -> minOf(userR, h / 2f)
    }
    /** Typewriter and bubble letter keys are round: the face becomes a centred circle. */
    fun round(s: Int, letter: Boolean) = (s == TYPEWRITER || s == BUBBLE) && letter
    /** Chamfer of a cyber key: cut corners of this size. */
    fun chamfer(w: Float, h: Float) = minOf(w, h) * 0.26f
    /** Shapes whose face is a path (clip + stroke): cyber, squircle, hexagon, cut corners. */
    fun pathFace(s: Int) = s == CYBER || s == SQUIRCLE || s == HEXAGON || s == OCTAGON
    /** Shapes that draw their own shadow / none: the face's soft drop shadow is skipped. */
    fun ownShadow(s: Int) = depthDp(s) > 0f || s == NEUMORPH || s == OUTLINE || s == GLASS || s == FLAT
    /**
     * Key colours a shape needs, from the theme's key fill [key] (ARGB), the page [bg] and the [text] colour:
     * OUTLINE = no fill, GLASS = a see-through frost, NEUMORPH = the page colour itself; others keep [key].
     */
    fun fill(s: Int, key: Int, bg: Int, text: Int, dark: Boolean): Int = when (s) {
        OUTLINE -> 0
        GLASS -> if (dark) 0x2EFFFFFF else 0x8CFFFFFF.toInt()
        NEUMORPH -> if ((bg ushr 24) >= 0xF0) bg else (if (dark) 0xFF23262C.toInt() else 0xFFE6E9EF.toInt())
        else -> key
    }
    /** Hexagon corners: pointy top and bottom on tall keys, pointy sides on wide ones (as x,y fractions of the box). */
    fun hexPoints(w: Float, h: Float): FloatArray = if (w > h * 1.25f) {
        val k = minOf(h * 0.32f, w * 0.25f) / w
        floatArrayOf(k, 0f, 1f - k, 0f, 1f, 0.5f, 1f - k, 1f, k, 1f, 0f, 0.5f)
    } else {
        val k = minOf(w * 0.30f, h * 0.24f) / h
        floatArrayOf(0.5f, 0f, 1f, k, 1f, 1f - k, 0.5f, 1f, 0f, 1f - k, 0f, k)
    }
    /** Octagon (all four corners cut) points as x,y fractions of the box. */
    fun octPoints(w: Float, h: Float): FloatArray {
        val c = minOf(w, h) * 0.22f; val kx = c / w; val ky = c / h
        return floatArrayOf(kx, 0f, 1f - kx, 0f, 1f, ky, 1f, 1f - ky, 1f - kx, 1f, kx, 1f, 0f, 1f - ky, 0f, ky)
    }
    /** Superellipse (n = 4) outline of a squircle, [n] points as x,y fractions of the box. */
    fun squirclePoints(n: Int = 48): FloatArray {
        val out = FloatArray(n * 2)
        for (i in 0 until n) {
            val t = 2.0 * Math.PI * i / n; val c = Math.cos(t); val s = Math.sin(t)
            val x = Math.signum(c) * Math.pow(Math.abs(c), 0.5); val y = Math.signum(s) * Math.pow(Math.abs(s), 0.5)
            out[i * 2] = (0.5 + 0.5 * x).toFloat(); out[i * 2 + 1] = (0.5 + 0.5 * y).toFloat()
        }
        return out
    }
}

/** «পপ-আপ ও সাব-কী শেপ»: the letter preview and long-press popup. Auto follows the key shape. */
object PopupShape {
    const val AUTO = 0; const val RECT = 1; const val LARGE_RECT = 2; const val LARGE_ROUND = 3; const val NORMAL = 4; const val PILL = 5
    val ids = intArrayOf(AUTO, RECT, LARGE_RECT, LARGE_ROUND, NORMAL, PILL)
    val labels = listOf("অটো (কী অনুযায়ী)" to "Auto (follows keys)", "আয়তক্ষেত্র" to "Rectangle", "লার্জ রেক্ট্যাঙ্গেল" to "Large rectangle",
        "লার্জ রাউন্ডেড" to "Large rounded", "সাধারণ" to "Normal", "পিল / গোল" to "Pill / round")
    fun valid(s: Int) = if (s in ids) s else AUTO
    fun resolve(popup: Int, keyShape: Int): Int = if (valid(popup) != AUTO) valid(popup) else when (keyShape) {
        KeyShape.PILL, KeyShape.TYPEWRITER, KeyShape.BUBBLE -> PILL
        KeyShape.RECT, KeyShape.PIXEL, KeyShape.CYBER, KeyShape.HEXAGON, KeyShape.OCTAGON, KeyShape.FLAT -> RECT
        else -> NORMAL
    }
    /** Preview bubble size as multiples of the key: width, height. */
    fun previewW(s: Int) = when (s) { LARGE_RECT, LARGE_ROUND -> 1.34f; else -> 1.18f }
    fun previewH(s: Int) = when (s) { LARGE_RECT, LARGE_ROUND -> 1.95f; else -> 1.28f }
    /** Corner radius of the bubble (w, h in px); [normalR] is the keyboard's own key radius. */
    fun radius(s: Int, w: Float, h: Float, normalR: Float, density: Float): Float = when (s) {
        RECT, LARGE_RECT -> minOf(2f * density, h / 2f)
        LARGE_ROUND -> minOf(14f * density, w / 2f)
        PILL -> minOf(w, h) / 2f
        else -> minOf(normalR, h / 2f)
    }
    /** Long-press popup row height as a multiple of the key height. */
    fun rowH(s: Int) = when (s) { LARGE_RECT, LARGE_ROUND -> 1.25f; else -> 1f }
}

/**
 * «টুলবার আউটলাইন কানেক্টর»: an animated rim along the toolbar's top edge (works with every theme). Colours are
 * pure functions of a position 0..1 along the rim and the time.
 */
object RimFx {
    const val OFF = 0; const val AURORA = 1; const val LIQUID = 2; const val LAVA = 3; const val DESK = 4; const val SNOW = 5
    val ids = intArrayOf(AURORA, LIQUID, LAVA, DESK, SNOW)
    val labels = mapOf(AURORA to ("অরোরা সিল্ক রিম" to "Aurora silk rim"), LIQUID to ("তরল ঝরনা ও ঢেউ" to "Liquid wave"),
        LAVA to ("গলিত লাভা ও শিখা" to "Lava flame"), DESK to ("ডেস্ক বাডি" to "Desk buddy"), SNOW to ("তুষার গ্রাম" to "Snow village"))
    fun valid(s: Int) = if (s in ids) s else AURORA
    /** Gradient stops of each style (drawn as a repeating gradient that slides with time). */
    fun stops(s: Int): IntArray = when (s) {
        LIQUID -> intArrayOf(0xFF1E6BFF.toInt(), 0xFF22D3EE.toInt(), 0xFF14B8A6.toInt(), 0xFF1E6BFF.toInt())
        LAVA -> intArrayOf(0xFFFF3D00.toInt(), 0xFFFF9100.toInt(), 0xFFFFD54F.toInt(), 0xFFFF3D00.toInt())
        DESK -> intArrayOf(0xFF00E5FF.toInt(), 0x0000E5FF, 0xFFFF4FB8.toInt(), 0x00FF4FB8, 0xFF00E5FF.toInt())
        SNOW -> intArrayOf(0xFFE3F2FD.toInt(), 0xFF90CAF9.toInt(), 0xFFFFFFFF.toInt(), 0xFFE3F2FD.toInt())
        else -> intArrayOf(0xFF22D3EE.toInt(), 0xFFA78BFA.toInt(), 0xFFF472B6.toInt(), 0xFF34D399.toInt(), 0xFF22D3EE.toInt())
    }
    /** One loop of the slide, ms (before the phone's animator scale). */
    fun periodMs(s: Int): Long = when (s) { LAVA -> 2200L; DESK -> 2600L; SNOW -> 5200L; LIQUID -> 3200L; else -> 4200L }
    /** Phase 0..1 at [tMs]; the phone's animation scale slows it (0 = still). */
    fun phase(s: Int, tMs: Long, scale: Float): Float {
        val sc = KeyAnim.sane(scale); if (sc == 0f) return 0f
        val p = (periodMs(s) * sc).toLong().coerceAtLeast(200L)
        return (tMs % p).toFloat() / p
    }
    /** Liquid wave: vertical offset (in rim widths) at position [fx] and phase [ph]. */
    fun wave(fx: Float, ph: Float): Float = sin((fx * 3f + ph) * 2 * PI).toFloat()
    /** Lava: flame tongue height 0..1 at [fx] (flickers with [ph]). */
    fun flame(fx: Float, ph: Float): Float {
        val a = sin((fx * 9f + ph * 3f) * 2 * PI).toFloat(); val b = sin((fx * 23f - ph * 5f) * 2 * PI).toFloat()
        return ((a * 0.6f + b * 0.4f) * 0.5f + 0.5f).coerceIn(0f, 1f)
    }
    /** Frame interval while a rim is shown (~30 fps). */
    const val FRAME_MS = 33L
}

/** «RGB Wave ফন্ট ইফেক্ট»: a rainbow that slides over the key letters. */
object RgbLabels {
    const val PERIOD_MS = 3000L
    const val FRAME_MS = 40L
    /** Horizontal slide in px at [tMs] for a keyboard [w] px wide (the gradient repeats every w); 0 when still. */
    fun shift(tMs: Long, w: Float, scale: Float): Float {
        val sc = KeyAnim.sane(scale); if (sc == 0f || w <= 0f) return 0f
        val p = (PERIOD_MS * sc).toLong().coerceAtLeast(300L)
        return (tMs % p).toFloat() / p * w
    }
    /** The rainbow stops (pure HSV, so it reads on dark and light themes; slightly deep for light keys). */
    fun stops(dark: Boolean): IntArray = IntArray(7) { i ->
        val c = Backlight.hsv((i * 60f) % 360f)
        if (dark) c else (0xFF shl 24) or (((c shr 16 and 255) * 0.78f).toInt() shl 16) or (((c shr 8 and 255) * 0.70f).toInt() shl 8) or ((c and 255) * 0.85f).toInt()
    }
}

/** «খুঁজে বদলান» in the current field. */
object FindReplace {
    fun count(text: String, q: String, ignoreCase: Boolean = true): Int {
        if (q.isEmpty()) return 0
        var n = 0; var i = text.indexOf(q, 0, ignoreCase)
        while (i >= 0) { n++; i = text.indexOf(q, i + q.length, ignoreCase) }
        return n
    }
    /** Every match replaced; returns the new text and how many were replaced. */
    fun replaceAll(text: String, q: String, r: String, ignoreCase: Boolean = true): Pair<String, Int> {
        if (q.isEmpty()) return text to 0
        val sb = StringBuilder(); var n = 0; var from = 0; var i = text.indexOf(q, 0, ignoreCase)
        while (i >= 0) { sb.append(text, from, i).append(r); n++; from = i + q.length; i = text.indexOf(q, from, ignoreCase) }
        sb.append(text, from, text.length)
        return sb.toString() to n
    }
}

/** URL-safe Base64 without padding (java.util.Base64 needs API 26; minSdk is 24). */
object B64 {
    private const val A = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private const val S = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val rev = IntArray(128) { -1 }.also { r -> for (i in A.indices) r[A[i].code] = i; r['+'.code] = 62; r['/'.code] = 63 }
    fun encode(b: ByteArray, url: Boolean = true): String {
        val t = if (url) A else S
        val sb = StringBuilder((b.size + 2) / 3 * 4); var i = 0
        while (i + 2 < b.size) {
            val v = (b[i].toInt() and 255 shl 16) or (b[i + 1].toInt() and 255 shl 8) or (b[i + 2].toInt() and 255)
            sb.append(t[v shr 18 and 63]).append(t[v shr 12 and 63]).append(t[v shr 6 and 63]).append(t[v and 63]); i += 3
        }
        val rem = b.size - i
        if (rem == 1) { val v = b[i].toInt() and 255 shl 16; sb.append(t[v shr 18 and 63]).append(t[v shr 12 and 63]); if (!url) sb.append("==") }
        if (rem == 2) { val v = (b[i].toInt() and 255 shl 16) or (b[i + 1].toInt() and 255 shl 8); sb.append(t[v shr 18 and 63]).append(t[v shr 12 and 63]).append(t[v shr 6 and 63]); if (!url) sb.append('=') }
        return sb.toString()
    }
    /** Accepts both alphabets, with or without padding and whitespace; null when it is not Base64. */
    fun decode(s0: String): ByteArray? {
        val out = java.io.ByteArrayOutputStream(s0.length * 3 / 4); var acc = 0; var bits = 0
        for (ch in s0) {
            if (ch == '=' || ch.isWhitespace()) continue
            val v = if (ch.code < 128) rev[ch.code] else -1
            if (v < 0) return null
            acc = (acc shl 6) or v; bits += 6
            if (bits >= 8) { bits -= 8; out.write(acc shr bits and 255) }
        }
        return out.toByteArray()
    }
}

/**
 * «গোপন বার্তা»: the field's text locked with a passphrase both people know (AES-256-GCM, key from PBKDF2 with a
 * random salt). The result is plain text that any chat app can send: «🔒MK3.» + Base64url(salt | iv | ciphertext+tag).
 * Versions 1/3 use PBKDF2-HMAC-SHA256 (Android 8+), versions 2/4 PBKDF2-HMAC-SHA1 (older phones). New seals are
 * 3/4 with [ITER] rounds and an 8-character passphrase floor; 1/2 (60,000 rounds, 4 characters) still open, so
 * messages sealed by older builds keep working. The ciphertext travels through chat apps, where anyone who gets
 * it can guess passphrases offline — the round count and the floor are what slow that down.
 */
object SecretBox {
    const val PREFIX = "🔒MK"
    /** PBKDF2 rounds for new seals (versions 3/4); versions 1/2 used 60,000 and are read with that count. */
    const val ITER = 310_000
    private const val ITER_OLD = 60_000
    /** Shortest passphrase a new seal accepts; opening has no floor, so old messages never lock anyone out. */
    const val MIN_PASS = 8
    const val MAX_CHARS = 4000
    class Bad(val bn: String, val en: String) : Exception(en)
    fun isSecret(t: String?): Boolean = t != null && find(t) != null
    /** The first sealed message inside [t] (a whole chat bubble copied with a name or time around it still works). */
    fun find(t: String): String? = Regex("🔒MK[1234]\\.[A-Za-z0-9_\\-]{40,}").find(t)?.value

    private fun kdf(v: Int): javax.crypto.SecretKeyFactory? = runCatching {
        javax.crypto.SecretKeyFactory.getInstance(if (v == 1 || v == 3) "PBKDF2WithHmacSHA256" else "PBKDF2WithHmacSHA1")
    }.getOrNull()
    private fun key(pass: String, salt: ByteArray, v: Int): javax.crypto.spec.SecretKeySpec {
        val f = kdf(v) ?: throw Bad("এই ফোনে এই বার্তা খোলা যায় না", "This phone can't open this message")
        val rounds = if (v >= 3) ITER else ITER_OLD
        val k = f.generateSecret(javax.crypto.spec.PBEKeySpec(pass.toCharArray(), salt, rounds, 256)).encoded
        return javax.crypto.spec.SecretKeySpec(k, "AES")
    }
    fun seal(plain: String, pass: String, rnd: java.security.SecureRandom = java.security.SecureRandom()): String {
        if (pass.length < MIN_PASS) throw Bad("পাসফ্রেজ কমপক্ষে ৮ অক্ষরের দিন — লম্বা পাসফ্রেজ বেশি নিরাপদ, কারণ বার্তাটা অন্যের হাতে গেলে সে বারবার চেষ্টা করতে পারে",
            "Use a passphrase of at least 8 characters — longer is safer, because anyone who gets the message can keep guessing")
        if (plain.isEmpty()) throw Bad("লুকানোর মতো কোনো লেখা নেই", "There's no text to lock")
        if (plain.length > MAX_CHARS) throw Bad("লেখাটা অনেক বড় (সর্বোচ্চ ৪০০০ অক্ষর)", "The text is too long (4000 characters at most)")
        val v = if (kdf(3) != null) 3 else 4
        val salt = ByteArray(16).also { rnd.nextBytes(it) }; val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, key(pass, salt, v), javax.crypto.spec.GCMParameterSpec(128, iv))
        c.updateAAD(byteArrayOf('M'.code.toByte(), 'K'.code.toByte(), v.toByte()))
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return "$PREFIX$v." + B64.encode(salt + iv + ct)
    }
    fun open(sealed0: String, pass: String): String {
        val sealed = find(sealed0) ?: throw Bad("এটা মাত্রা-কী-র গোপন বার্তা নয়", "This isn't a MatraKi secret message")
        val v = sealed[PREFIX.length] - '0'
        val raw = B64.decode(sealed.substring(PREFIX.length + 2)) ?: throw Bad("বার্তাটা ভাঙা", "The message is damaged")
        if (raw.size < 16 + 12 + 16) throw Bad("বার্তাটা ভাঙা", "The message is damaged")
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.DECRYPT_MODE, key(pass, raw.copyOfRange(0, 16), v), javax.crypto.spec.GCMParameterSpec(128, raw.copyOfRange(16, 28)))
        c.updateAAD(byteArrayOf('M'.code.toByte(), 'K'.code.toByte(), v.toByte()))
        return try { String(c.doFinal(raw, 28, raw.size - 28), Charsets.UTF_8) }
        catch (_: javax.crypto.AEADBadTagException) { throw Bad("পাসফ্রেজ মেলেনি (বা বার্তা বদলে গেছে)", "Wrong passphrase (or the message was changed)") }
    }
}

/**
 * «থিম ফাইল» (.matrakitheme): colours, key and popup shape, effects and an optional background photo (Base64 JPEG),
 * written and read with [JsonLite]. Import checks every value; unknown keys are ignored.
 */
object ThemeFile {
    const val APP = "MatraKi-theme"
    const val VERSION = 1
    const val EXT = "matrakitheme"
    const val MAX_BYTES = 6 * 1024 * 1024
    const val MAX_IMAGE = 4 * 1024 * 1024
    class Bad(val bn: String, val en: String) : Exception(en)
    class Data(val name: String, val baseId: String?, val bg: Int, val key: Int, val text: Int, val accent: Int, val grad: Int,
               val keyShape: Int, val popupShape: Int, val keyAnim: Int, val rim: Int, val rimOn: Boolean, val rgbLabels: Boolean,
               val backlight: Int, val radius: Int, val borders: Boolean, val image: ByteArray?, val dim: Int, val focus: Int, val blur: Boolean)
    fun hex(c: Int) = "#%08X".format(c)
    fun color(v: Any?): Int? {
        val s = (v as? String)?.trim()?.removePrefix("#") ?: return null
        if (!Regex("[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8}").matches(s)) return null
        val n = s.toLong(16).toInt(); return if (s.length == 6) n or (0xFF shl 24) else n
    }
    fun write(d: Data): String {
        val m = linkedMapOf<String, Any?>("app" to APP, "version" to VERSION, "name" to d.name.take(60))
        if (d.baseId != null) m["base"] = d.baseId
        m["colors"] = linkedMapOf("bg" to hex(d.bg), "key" to hex(d.key), "text" to hex(d.text), "accent" to hex(d.accent), "gradient" to if (d.grad == 0) "" else hex(d.grad))
        m["keyShape"] = d.keyShape; m["popupShape"] = d.popupShape; m["keyEffect"] = d.keyAnim
        m["rim"] = if (d.rimOn) d.rim else 0; m["rgbLabels"] = d.rgbLabels; m["backlight"] = d.backlight
        m["radius"] = d.radius; m["borders"] = d.borders
        if (d.image != null) m["image"] = linkedMapOf("jpeg" to B64.encode(d.image, url = false), "dim" to d.dim, "focus" to d.focus, "blur" to d.blur)
        return JsonLite.write(m)
    }
    private fun int(v: Any?, def: Int) = (v as? Long)?.toInt() ?: (v as? Double)?.toInt() ?: def
    fun parse(text: String, knownThemes: Set<String>): Data {
        if (text.length > MAX_BYTES) throw Bad("ফাইলটা অনেক বড়", "The file is too big")
        val root = try { JsonLite.parse(text.trimStart('\uFEFF')) } catch (_: Exception) { null } as? Map<*, *>
            ?: throw Bad("ফাইলটা পড়া গেল না (JSON নয়)", "Couldn't read the file (not JSON)")
        if (root["app"] != APP) throw Bad("এটা মাত্রা-কী থিম ফাইল নয়", "Not a MatraKi theme file")
        val ver = int(root["version"], 0)
        if (ver < 1 || ver > VERSION) throw Bad("থিম ফাইলটা নতুন সংস্করণের, আগে মাত্রা-কী আপডেট করুন", "The theme is from a newer version; update MatraKi first")
        val c = root["colors"] as? Map<*, *> ?: throw Bad("থিমে রং নেই", "The theme has no colours")
        val bg = color(c["bg"]) ?: throw Bad("পটভূমির রং ঠিক নেই", "Bad background colour")
        val key = color(c["key"]) ?: throw Bad("কী-এর রং ঠিক নেই", "Bad key colour")
        val tx = color(c["text"]) ?: throw Bad("লেখার রং ঠিক নেই", "Bad text colour")
        val acc = color(c["accent"]) ?: throw Bad("অ্যাকসেন্ট রং ঠিক নেই", "Bad accent colour")
        val grad = color(c["gradient"]) ?: 0
        val base = (root["base"] as? String)?.takeIf { it in knownThemes }
        val img = root["image"] as? Map<*, *>
        val bytes = (img?.get("jpeg") as? String)?.let { s ->
            if (s.length > MAX_IMAGE * 4 / 3 + 8) throw Bad("থিমের ছবিটা অনেক বড়", "The theme's photo is too big")
            B64.decode(s)?.takeIf { it.size > 3 && it[0] == 0xFF.toByte() && it[1] == 0xD8.toByte() } ?: throw Bad("থিমের ছবিটা পড়া গেল না", "Couldn't read the theme's photo")
        }
        val rim = int(root["rim"], 0)
        return Data((root["name"] as? String)?.take(60) ?: "", base, bg, key, tx, acc, grad,
            KeyShape.valid(int(root["keyShape"], 0)), PopupShape.valid(int(root["popupShape"], 0)),
            int(root["keyEffect"], KeyAnim.RIPPLE).let { if (it in KeyAnim.ids) it else KeyAnim.RIPPLE },
            RimFx.valid(rim), rim in RimFx.ids, root["rgbLabels"] == true,
            int(root["backlight"], 0).let { if (it in Backlight.ids) it else 0 }, int(root["radius"], 12).coerceIn(0, 22),
            root["borders"] != false, bytes, int(img?.get("dim"), 35).coerceIn(0, 80), int(img?.get("focus"), 0).coerceIn(0, 2), img?.get("blur") == true)
    }
    /** File name for the export, e.g. «my-theme.matrakitheme». */
    fun fileName(name: String): String {
        val n = name.lowercase().replace(Regex("[^a-z0-9\\u0980-\\u09FF]+"), "-").trim('-').take(40)
        return (n.ifEmpty { "matraki-theme" }) + "." + EXT
    }
}

/** Precomputed directions for the v4.1 particle burst (no per-frame maths allocation). */
object Burst {
    const val N = 14
    val cos = FloatArray(N) { cos(it * 2 * PI / N + 0.3).toFloat() }
    val sin = FloatArray(N) { sin(it * 2 * PI / N + 0.3).toFloat() }
    /** Each particle's own speed (0.55..1.0) so the burst looks natural. */
    val speed = FloatArray(N) { 0.55f + ((it * 37) % 10) / 22f }
}

/** «ছবি/স্ক্রিনশট থিম»: theme colours from a photo's pixels (bg, key, text, accent). */
object PhotoPalette {
    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(s: Int) = ((((a shr s) and 255) * (1 - t) + ((b shr s) and 255) * t).toInt() and 255) shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }
    fun from(px: IntArray): IntArray {
        if (px.isEmpty()) return intArrayOf(0xFF16181D.toInt(), 0xFF2B2F37.toInt(), 0xFFF1F3F7.toInt(), 0xFF5AAEFF.toInt())
        var r = 0L; var g = 0L; var b = 0L
        var vivid = 0; var best = -1f
        for (c in px) {
            val cr = c shr 16 and 255; val cg = c shr 8 and 255; val cb = c and 255
            r += cr; g += cg; b += cb
            val mx = maxOf(cr, cg, cb); val mn = minOf(cr, cg, cb)
            val score = if (mx == 0) 0f else (mx - mn).toFloat() / mx * (mx / 255f)
            if (score > best) { best = score; vivid = c or 0xFF000000.toInt() }
        }
        val n = px.size
        val avg = (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
        val dark = Themes.lum(avg) < 0.5
        val bg = if (dark) mix(avg, 0xFF000000.toInt(), 0.55f) else mix(avg, 0xFFFFFFFF.toInt(), 0.5f)
        val key = if (dark) mix(avg, 0xFF000000.toInt(), 0.35f) else mix(avg, 0xFFFFFFFF.toInt(), 0.85f)
        val text = if (dark) 0xFFF5F5F5.toInt() else 0xFF1B1F27.toInt()
        val acc = if (best < 0.25f) (if (dark) 0xFF5AAEFF.toInt() else 0xFF1A73E8.toInt()) else vivid
        return intArrayOf(bg, key, text, acc)
    }
}
