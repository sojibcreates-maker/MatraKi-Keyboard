package com.sojib.matraki

/**
 * The update feed (android/update.json in the GitHub repo) and its parsing.
 * Pure Kotlin, no Android classes, so it is covered by plain JVM unit tests.
 */
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val apkMirror: String,
    val minSdk: Int,
    val date: String,
    val notesBn: String,
    val notesEn: String,
    val sha256: String,
    val size: Long,
    /** v4.0: the APK itself (GitHub release asset). [apkUrl] is the release page, which v3.24 opens in the browser. */
    val apkDirect: String = "",
    /** v4.0: SHA-256 of the certificate the APK is signed with (lower-case hex). */
    val certSha256: String = "",
    /** v4.0: installs up to this versionCode were signed with the old key: they must uninstall once. */
    val resignedAfter: Int = 0
)

object UpdateFeed {
    const val URL_RAW = "https://raw.githubusercontent.com/sojibcreates-maker/MatraKi-Keyboard/main/android/update.json"
    const val URL_CDN = "https://cdn.jsdelivr.net/gh/sojibcreates-maker/MatraKi-Keyboard@main/android/update.json"
    val urls = listOf(URL_RAW, URL_CDN)

    private val hex64 = Regex("^[0-9a-f]{64}$")

    /** Parses the feed; null when it is malformed or misses a required field. */
    fun parse(json: String): UpdateInfo? = try {
        @Suppress("UNCHECKED_CAST")
        val m = MiniJson(json).parse() as? Map<String, Any?> ?: throw IllegalArgumentException("not an object")
        fun str(k: String) = when (val v = m[k]) { is String -> v; is List<*> -> v.filterNotNull().joinToString("\n"); null -> ""; else -> v.toString() }
        fun num(k: String) = (m[k] as? Number)?.toDouble() ?: (m[k] as? String)?.trim()?.toDoubleOrNull()
        val code = num("versionCode")?.toInt() ?: 0
        val url = str("apkUrl").trim()
        val sha = str("sha256").trim().lowercase()
        val size = num("size")?.toLong() ?: 0L
        val cert = str("certSha256").trim().lowercase().replace(":", "")
        if (code <= 0 || !isHttps(url) || !hex64.matches(sha) || size <= 0L) null
        else UpdateInfo(code, str("versionName").ifBlank { code.toString() }, url, str("apkMirror").trim().takeIf { isHttps(it) } ?: "",
            num("minSdk")?.toInt() ?: 1, str("date"), str("notes_bn"), str("notes_en"), sha, size,
            str("apkDirect").trim().takeIf { isHttps(it) && isTrustedHost(it) } ?: "",
            cert.takeIf { hex64.matches(it) } ?: "", num("resignedAfter")?.toInt() ?: 0)
    } catch (_: Exception) { null }

    fun isHttps(u: String) = u.startsWith("https://") && u.length > 10

    /** v4.0: the in-app download only goes to GitHub (release assets redirect to its CDN, which is followed by host).
     *  Parsed as a URI so userinfo cannot fake the host («https://github.com:443@evil.example/x» is evil.example). */
    fun isTrustedHost(u: String): Boolean {
        val uri = try { java.net.URI(u) } catch (_: Exception) { return false }
        if (uri.scheme != "https" || uri.userInfo != null) return false
        val host = uri.host?.lowercase() ?: return false
        return host == "github.com" || host.endsWith(".github.com") || host.endsWith(".githubusercontent.com")
    }

    /** v4.0: true when this feed can be installed by the built-in updater (direct APK, checksum, certificate). */
    fun inApp(info: UpdateInfo, expectedCert: String) = info.apkDirect.isNotEmpty() && info.certSha256 == expectedCert.lowercase()

    /** v4.0: the installed build was signed with the old key, so Android refuses the update: uninstall first. */
    fun needsReinstall(info: UpdateInfo, installedCode: Long, installedCert: String) =
        (info.resignedAfter > 0 && installedCode <= info.resignedAfter) || (installedCert.isNotEmpty() && info.certSha256.isNotEmpty() && installedCert != info.certSha256)

    /** True when the feed's build is newer than the installed one. */
    fun isNewer(feedCode: Int, installedCode: Long) = feedCode.toLong() > installedCode

    /** Newer and installable on this Android version. */
    fun applies(info: UpdateInfo?, installedCode: Long, sdk: Int) = info != null && isNewer(info.versionCode, installedCode) && sdk >= info.minSdk

    /** Note lines without the leading bullet characters. */
    fun noteLines(notes: String) = notes.split('\n').map { it.trim().trimStart('-', '•', '*').trim() }.filter { it.isNotEmpty() }

    /** The page the browser opens (v4.0: the GitHub release page; older feeds: the APK). */
    fun downloadUrl(info: UpdateInfo) = info.apkUrl

    /** Name of the partial / finished download for [info]. */
    fun fileName(info: UpdateInfo) = "MatraKi-" + info.versionName.filter { it.isLetterOrDigit() || it == '.' || it == '-' } + "-" + info.versionCode + ".apk"

    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}

/** A small strict JSON reader (objects, arrays, strings, numbers, true/false/null). */
internal class MiniJson(private val s: String) {
    private var i = 0
    fun parse(): Any? { val v = value(); ws(); if (i != s.length) err(); return v }
    private fun err(): Nothing = throw IllegalArgumentException("bad json at $i")
    private fun ws() { while (i < s.length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t' || s[i] == '\uFEFF')) i++ }
    private fun value(): Any? {
        ws(); if (i >= s.length) err()
        return when (s[i]) {
            '{' -> obj(); '[' -> arr(); '"' -> str()
            't' -> lit("true", true); 'f' -> lit("false", false); 'n' -> lit("null", null)
            else -> num()
        }
    }
    private fun lit(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) err(); i += w.length; return v }
    private fun obj(): Map<String, Any?> {
        i++; val m = LinkedHashMap<String, Any?>(); ws()
        if (i < s.length && s[i] == '}') { i++; return m }
        while (true) {
            ws(); if (i >= s.length || s[i] != '"') err()
            val k = str(); ws(); if (i >= s.length || s[i] != ':') err(); i++
            m[k] = value(); ws()
            if (i >= s.length) err()
            when (s[i]) { ',' -> i++; '}' -> { i++; return m }; else -> err() }
        }
    }
    private fun arr(): List<Any?> {
        i++; val l = ArrayList<Any?>(); ws()
        if (i < s.length && s[i] == ']') { i++; return l }
        while (true) {
            l.add(value()); ws()
            if (i >= s.length) err()
            when (s[i]) { ',' -> i++; ']' -> { i++; return l }; else -> err() }
        }
    }
    private fun str(): String {
        i++; val b = StringBuilder()
        while (true) {
            if (i >= s.length) err()
            val c = s[i++]
            when (c) {
                '"' -> return b.toString()
                '\\' -> {
                    if (i >= s.length) err()
                    when (val e = s[i++]) {
                        '"', '\\', '/' -> b.append(e)
                        'b' -> b.append('\b'); 'f' -> b.append('\u000C'); 'n' -> b.append('\n'); 'r' -> b.append('\r'); 't' -> b.append('\t')
                        'u' -> { if (i + 4 > s.length) err(); b.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> err()
                    }
                }
                else -> b.append(c)
            }
        }
    }
    private fun num(): Double {
        val st = i
        while (i < s.length && s[i] in "+-0123456789.eE") i++
        if (st == i) err()
        return s.substring(st, i).toDouble()
    }
}
