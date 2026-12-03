package com.sojib.matraki

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * v3.10: the phone's own speech recognizer (usually Google) running directly inside the keyboard's VoicePanel,
 * instead of the full-screen RecognizerIntent dialog. Google is far more accurate than Whisper for Bangla.
 * Live partial text and the level meter go to the panel; the final text is handed to [onFinal].
 * [onUnavailable] means "this phone can't do it in-panel, use the RecognizerIntent activity instead".
 * Create, start, stop and cancel on the main thread.
 */
class PhoneVoice(private val ctx: Context, private var lang: String, private val silenceMs: Int,
                 private val onReady: () -> Unit,
                 private val onLevel: (Float) -> Unit,
                 private val onPartial: (String) -> Unit,
                 private val onFinal: (List<String>, FloatArray?) -> Unit,
                 private val onNothing: () -> Unit,
                 private val onPermission: () -> Unit,
                 private val onUnavailable: (Int) -> Unit,
                 private val bias: ArrayList<String> = ArrayList()) {
    private val main = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null
    private var done = false
    private var heardAnything = false
    private var lastPartial = ""
    private val watchdog = Runnable { if (!heardAnything && !done) fail(-1) }

    companion object {
        fun available(ctx: Context) = try { SpeechRecognizer.isRecognitionAvailable(ctx) } catch (_: Exception) { false }

        /**
         * v3.11: 5 alternatives with confidence scores (re-scored with the dictionary by the keyboard), longer pauses
         * before the utterance ends, the recognizer's own punctuation/formatting where it offers it (Android 13+), and
         * the user's own words as biasing hints.
         */
        fun intent(ctx: Context, lang: String, silenceMs: Int, bias: ArrayList<String> = ArrayList()): Intent {
            val quiet = silenceMs.coerceIn(1500, 6000).toLong()
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                .putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.packageName)
                // longer pauses before the recognizer ends the utterance (honoured where the service supports it)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, (quiet + 800).coerceAtMost(7000L))
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, quiet)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 4000L)
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                i.putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
                if (bias.isNotEmpty()) i.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, bias)
            }
            return i
        }

        // SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED / ERROR_LANGUAGE_UNAVAILABLE (API 31)
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13

        /** onRmsChanged reports roughly −2…10 dB; map it to the panel's 0…1 level. */
        fun level(rmsdB: Float) = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
    }

    /** False when the recognizer could not even be created (caller falls back to the activity). */
    fun start(): Boolean {
        val r = try { SpeechRecognizer.createSpeechRecognizer(ctx) } catch (_: Exception) { null } ?: return false
        sr = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { heardAnything = true; main.removeCallbacks(watchdog); if (!done) onReady() }
            override fun onBeginningOfSpeech() { heardAnything = true; main.removeCallbacks(watchdog) }
            override fun onRmsChanged(rmsdB: Float) { if (!done) onLevel(level(rmsdB)) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) { fail(error) }
            override fun onResults(results: Bundle?) {
                val alts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
                val conf = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                if (alts.isEmpty()) finish(lastPartial) else finishAll(alts, conf)
            }
            override fun onPartialResults(partial: Bundle?) {
                val t = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                if (t.isNotEmpty() && !done) { lastPartial = t; onPartial(t) }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        try { r.startListening(intent(ctx, lang, silenceMs, bias)) } catch (_: Exception) { destroy(); return false }
        // some services never answer at all: after 5 s without onReadyForSpeech use the activity instead
        main.postDelayed(watchdog, 5000)
        return true
    }

    /** ✓: stop listening; the recognizer then delivers its final result. */
    fun stop() {
        if (done) return
        try { sr?.stopListening() } catch (_: Exception) { finish(lastPartial) }
        // if the service doesn't answer after stop, use what was already heard
        main.postDelayed({ if (!done) finish(lastPartial) }, 3500)
    }

    fun cancel() { done = true; destroy() }

    private fun finish(t: String) {
        if (done) return
        done = true; destroy()
        if (t.isBlank()) onNothing() else onFinal(listOf(t.trim()), null)
    }

    private fun finishAll(alts: List<String>, conf: FloatArray?) {
        if (done) return
        done = true; destroy()
        onFinal(alts, conf)
    }

    private var retried = false
    /** bn-BD not offered by this phone's recognizer: try bn-IN once (same language, Indian locale). */
    private fun retryLang(): Boolean {
        if (retried || heardAnything && lastPartial.isNotBlank() || !lang.equals("bn-BD", true)) return false
        retried = true; lang = "bn-IN"
        destroy(); done = false
        return start()
    }

    private fun fail(error: Int) {
        if (done) return
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(lastPartial)
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { done = true; destroy(); onPermission() }
            ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE -> if (!retryLang()) { if (lastPartial.isNotBlank()) finish(lastPartial) else { done = true; destroy(); onUnavailable(error) } }
            else -> {
                // whatever was already heard is kept; otherwise the RecognizerIntent activity takes over
                if (lastPartial.isNotBlank()) { finish(lastPartial); return }
                done = true; destroy(); onUnavailable(error)
            }
        }
    }

    private fun destroy() {
        main.removeCallbacks(watchdog)
        val r = sr ?: return
        sr = null
        try { r.cancel() } catch (_: Exception) {}
        try { r.destroy() } catch (_: Exception) {}
    }
}
