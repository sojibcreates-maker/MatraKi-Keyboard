package com.sojib.matraki

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * v3.21 «প্রাইভেট মোড». On by itself in password fields (text, web, visible and number passwords) and in fields
 * that ask for no personalized learning (IME_FLAG_NO_PERSONALIZED_LEARNING, e.g. a browser's incognito tab), or
 * by the user's switch (Settings › প্রাইভেসি ও ডেটা, or the long-press-space menu). While on: nothing is learned, no
 * clipboard history is saved, no AI or voice cloud calls (rewrite, translation, Whisper, AI cleanup, handwriting,
 * online voice), no currency-rate fetch, no suggestion history (remembered spellings, recent emoji). A small lock on
 * the logo shows it. Pure, so it is unit tested.
 */
object PrivateMode {
    enum class Use { LEARN, CLIP_SAVE, CLOUD_AI, CLOUD_VOICE, ONDEVICE_VOICE, SUGG_HISTORY, RATES_FETCH, LOCAL_TOOLS }

    fun isPassword(inputType: Int): Boolean {
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val v = inputType and InputType.TYPE_MASK_VARIATION
        return (cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) || (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    /** The field itself asks for privacy (password, or no personalized learning). */
    fun fieldAsks(inputType: Int, imeOptions: Int): Boolean =
        isPassword(inputType) || (imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0

    fun active(manual: Boolean, autoOn: Boolean, fieldAsks: Boolean) = manual || (autoOn && fieldAsks)

    /** What private mode still allows: local tools and the phone's own offline recognizer. */
    fun allows(active: Boolean, use: Use): Boolean = !active || use == Use.LOCAL_TOOLS || use == Use.ONDEVICE_VOICE
}

/**
 * v4.0 clipboard history guard: a clip is never stored when the copying app marked it sensitive
 * (Android 13+ `ClipDescription.EXTRA_IS_SENSITIVE`, also honoured on older phones when an app sets it), or when it
 * is a single long token that looks like a password / API key / card number (no spaces, mixed character classes).
 */
object ClipGuard {
    const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
    /** The pre-Android-13 key some password managers set. */
    const val EXTRA_SENSITIVE_COMPAT = "android.content.extra.IS_SENSITIVE_DATA"

    fun sensitive(extras: android.os.PersistableBundle?): Boolean = try {
        extras != null && (extras.getBoolean(EXTRA_IS_SENSITIVE, false) || extras.getBoolean(EXTRA_SENSITIVE_COMPAT, false))
    } catch (_: Exception) { false }

    /** A lone token of 16–128 characters with lower- and upper-case letters, digits and symbols (a generated password or key), or a card number. */
    fun looksSecret(t: String): Boolean {
        val s = t.trim()
        if (s.isEmpty()) return false
        // v4.3: a card number written in groups («4111 1111 1111 1111») counts too
        val digits = s.filter { it != '-' && it != ' ' }
        if (digits.length in 13..19 && digits.all { it in '0'..'9' } && luhn(digits)) return true
        if (s.any { it.isWhitespace() }) return false
        if (s.length !in 16..128 || s.startsWith("http") || s.contains('@') || s.contains('.') && s.count { it == '.' } >= 2) return false
        val lower = s.any { it.isLowerCase() }; val upper = s.any { it.isUpperCase() }
        val digit = s.any { it.isDigit() }; val sym = s.any { !it.isLetterOrDigit() }
        return lower && upper && digit && sym && s.none { it in '\u0980'..'\u09FF' }
    }

    private fun luhn(d: String): Boolean {
        var sum = 0; var alt = false
        for (i in d.indices.reversed()) { var n = d[i] - '0'; if (alt) { n *= 2; if (n > 9) n -= 9 }; sum += n; alt = !alt }
        return sum % 10 == 0
    }
}

/** v4.0: the suggestion worker's handler: an error in one background job is logged, not a keyboard crash. */
class SafeHandler(looper: android.os.Looper, private val app: android.content.Context) : android.os.Handler(looper) {
    override fun dispatchMessage(msg: android.os.Message) {
        try { super.dispatchMessage(msg) } catch (e: Throwable) { if (e is VirtualMachineError) throw e; runCatching { CrashLog.record(app, "suggestion worker", e) } }
    }
}
