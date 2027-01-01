package com.sojib.matraki

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast

/**
 * Voice typing without RECORD_AUDIO: a transparent activity asks the phone's own speech recognizer
 * (usually Google) through RecognizerIntent. The recognizer records with its own permission and shows its own UI.
 * The text comes back here, is cleaned up, and the keyboard commits it when the field gets focus again.
 */
object VoiceInput {
    private var text: String? = null
    private var pkg: String? = null
    private var at = 0L
    @Volatile var targetPkg: String? = null

    @Synchronized fun deliver(t: String) { text = t; pkg = targetPkg; at = System.currentTimeMillis() }

    /** Returns the waiting result once, if it is fresh (20 s) and meant for this app. */
    @Synchronized fun take(forPkg: String?): String? {
        val t = text ?: return null
        val fresh = System.currentTimeMillis() - at < 20_000
        if (!fresh) { text = null; return null }
        if (pkg != null && forPkg != null && pkg != forPkg) return null
        text = null; return t
    }

    fun intent(lang: String): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        .putExtra(RecognizerIntent.EXTRA_PROMPT, if (lang.startsWith("bn")) "বলুন…" else "Speak now…")
}

class VoiceActivity : Activity() {
    private var lang = "bn-BD"
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lang = intent.getStringExtra("lang") ?: "bn-BD"
        if (savedInstanceState != null) return
        try { startActivityForResult(VoiceInput.intent(lang), 7) }
        catch (_: ActivityNotFoundException) { noRecognizer() }
        catch (_: SecurityException) { noRecognizer() }
    }

    private fun noRecognizer() {
        Toast.makeText(this, if (Prefs(this).uiEnglish) "No voice typing found. Turn on the Google app or a speech service." else "ভয়েস টাইপিং পাওয়া যায়নি। Google অ্যাপ বা স্পিচ সার্ভিস চালু করুন।", Toast.LENGTH_LONG).show()
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val alts = if (resultCode == RESULT_OK) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty() else emptyList()
        val raw = alts.firstOrNull()
        if (raw.isNullOrBlank()) { close(); return }
        val prefs = Prefs(this)
        val offline = if (prefs.voiceClean) VoiceClean.clean(raw) else raw.trim()
        val key = prefs.activeKey
        if (!prefs.voiceAiClean || key.isBlank()) { if (offline.isNotEmpty()) VoiceInput.deliver(offline); close(); return }
        // v3.10: AI cleanup (Groq) before the keyboard commits; this invisible activity stays up until it answers
        // (at most 6 s, then the offline tidy-up is used) so the text is ready when the field gets focus again.
        val h = android.os.Handler(android.os.Looper.getMainLooper())
        var sent = false
        fun send(t: String) { if (sent) return; sent = true; if (t.isNotEmpty()) VoiceInput.deliver(t); close() }
        h.postDelayed({ send(offline) }, 6000)
        Thread {
            val out = try { Groq.cleanup(key, raw, VoiceText.Ctx(alts = alts)) } catch (_: Exception) { null }
            h.post { send(out ?: offline) }
        }.start()
    }

    private fun close() { if (!isFinishing) { finish(); overridePendingTransition(0, 0) } }
}

/** Wispr-Flow-style tidy-up of dictated text: drops fillers and stutters, fixes case, ends the sentence. */
object VoiceClean {
    private val bnFill = setOf("উম", "উমম", "উমমম", "উমমমম", "উঁ", "উঁম", "উঁহু", "আ", "আআ", "আআআ", "হুম", "হুমম", "হুমমম", "হুমমমম",
        "অ্যা", "অ্যাঁ", "এ্যা", "ইয়ে", "ইহি", "হি", "হিহি", "হিহিহি", "এহ", "এহে", "হুঁ", "হুঁম")
    private val enFill = setOf("um", "umm", "ummm", "uh", "uhh", "uhm", "er", "erm", "ah", "ahh", "hmm", "hm", "mm", "mmm")
    private const val TRAIL = ",.।!?;:"

    private fun core(tok: String) = tok.trimEnd { it in TRAIL }.lowercase()
    private fun isBn(s: String) = s.any { it in '\u0980'..'\u09FF' }

    fun clean(input: String, end: Boolean = true): String {
        val toks = input.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var i = 0
        while (i < toks.size) {
            val t = toks[i]; val c = core(t)
            // «মানে মানে» is a filler pair
            if (c == "মানে" && i + 1 < toks.size && core(toks[i + 1]) == "মানে") { i += 2; continue }
            if (c in bnFill || c in enFill) {
                // keep sentence punctuation the filler carried
                val p = t.takeLastWhile { it in ".।!?" }
                if (p.isNotEmpty() && out.isNotEmpty()) out[out.size - 1] = out.last().trimEnd { it in TRAIL } + p
                i++; continue
            }
            // stutters: "the the", "আমি আমি"
            if (out.isNotEmpty() && core(out.last()) == c && c.isNotEmpty()) { out[out.size - 1] = t; i++; continue }
            out.add(t); i++
        }
        var s = out.joinToString(" ").trim().trimStart { it in TRAIL || it.isWhitespace() }
        if (s.isEmpty()) return ""
        s = s.replace(Regex("\\s+([,.।!?;:])"), "$1")
        val bangla = isBn(s)
        // v4.7 (V2): collapse doubled terminal marks («কথা।.») and দাঁড়ি-ify sentence-final '.' in Bangla
        s = VoiceNorm.offline(s, bangla)
        if (!bangla || s.any { it in 'a'..'z' }) {
            // English: capital I and capital sentence starts
            s = s.replace(Regex("(?<![A-Za-z'])i(?=('m|'ve|'ll|'d)?(?![A-Za-z]))"), "I")
            val sb = StringBuilder(s); var cap = true
            for (k in sb.indices) {
                val ch = sb[k]
                if (cap && ch.isLetter()) { if (ch in 'a'..'z') sb.setCharAt(k, ch.uppercaseChar()); cap = false }
                else if (ch in ".!?।") cap = true
            }
            s = sb.toString()
        }
        if (!end) return s
        val last = s.last()
        if (last !in ".।!?") s = s.trimEnd { it in ",;:" } + if (bangla) "।" else "."
        return s
    }
}
