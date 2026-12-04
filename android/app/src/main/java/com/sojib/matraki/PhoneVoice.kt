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
 * v3.12: utterance by utterance. Every finished utterance goes to [onSegment] (its N alternatives + confidences);
 * with [continuous] the recognizer starts again after each pause (long dictation) until ✓, a long silence
 * (two empty listens in a row) or [maxMs]; without it the first utterance ends the session. [onEnd] closes the session.
 * [onUnavailable] means "this phone can't do it in-panel, use the RecognizerIntent activity instead".
 * Create, start, stop and cancel on the main thread.
 */
class PhoneVoice(private val ctx: Context, private var lang: String, private val silenceMs: Int,
                 private val onReady: () -> Unit,
                 private val onLevel: (Float) -> Unit,
                 private val onPartial: (String) -> Unit,
                 private val onSegment: (List<String>, FloatArray?) -> Unit,
                 private val onEnd: (heard: Boolean) -> Unit,
                 private val onPermission: () -> Unit,
                 private val onUnavailable: (Int) -> Unit,
                 private val bias: ArrayList<String> = ArrayList(),
                 private val continuous: Boolean = false,
                 private val preferOffline: Boolean = true,
                 private val maxMs: Long = 5 * 60_000L,
                 onDevice: Boolean = false,
                 /** v3.21 private mode: only the on-device recognizer, never the online one. */
                 private val strictOffline: Boolean = false) {
    /** v3.21: the phone's on-device recognizer (Android 12+); falls back to the normal one once unless [strictOffline]. */
    private var onDeviceNow = onDevice && android.os.Build.VERSION.SDK_INT >= 31
    val usingOnDevice get() = onDeviceNow
    private val main = Handler(Looper.getMainLooper())
    private var sr: SpeechRecognizer? = null
    private var done = false
    private var stopping = false
    private var ready = false
    private var segments = 0
    private var emptyRuns = 0
    private var lastPartial = ""
    private val t0 = android.os.SystemClock.elapsedRealtime()
    private val watchdog = Runnable { if (!ready && !done) fail(-1) }

    companion object {
        fun available(ctx: Context) = try { SpeechRecognizer.isRecognitionAvailable(ctx) } catch (_: Exception) { false }

        /** Languages the recognizer can do on the device (Android 13+, learned once per process; null = unknown). */
        @Volatile var offlineLangs: Set<String>? = null
        @Volatile private var probing = false

        /** Asks the recognizer which languages are installed for offline use, with its own short-lived instance. */
        fun probeOffline(ctx: Context, lang: String) {
            if (android.os.Build.VERSION.SDK_INT < 33 || offlineLangs != null || probing) return
            probing = true
            try {
                val r = SpeechRecognizer.createSpeechRecognizer(ctx)
                val main = Handler(Looper.getMainLooper())
                val end = Runnable { try { r.destroy() } catch (_: Throwable) {}; probing = false }
                r.checkRecognitionSupport(intent(ctx, lang, 2000), ctx.mainExecutor, object : android.speech.RecognitionSupportCallback {
                    override fun onSupportResult(s: android.speech.RecognitionSupport) {
                        offlineLangs = s.installedOnDeviceLanguages.map { it.lowercase() }.toSet(); main.post(end)
                    }
                    override fun onError(error: Int) { offlineLangs = emptySet(); main.post(end) }
                })
                main.postDelayed(end, 4000)
            } catch (_: Throwable) { probing = false }
        }

        fun offlineFor(lang: String): Boolean = offlineLangs?.contains(lang.lowercase()) == true

        /**
         * v3.11: 5 alternatives with confidence scores (re-scored with the dictionary by the keyboard), longer pauses
         * before the utterance ends, the recognizer's own punctuation/formatting where it offers it (Android 13+), and
         * the user's own words as biasing hints.
         */
        fun intent(ctx: Context, lang: String, silenceMs: Int, bias: ArrayList<String> = ArrayList(), offline: Boolean = false): Intent {
            val quiet = silenceMs.coerceIn(1500, 6000).toLong()
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                .putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline)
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

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) { ready = true; main.removeCallbacks(watchdog); if (!done) onReady() }
        override fun onBeginningOfSpeech() { ready = true; main.removeCallbacks(watchdog) }
        override fun onRmsChanged(rmsdB: Float) { if (!done) onLevel(level(rmsdB)) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(error: Int) { fail(error) }
        override fun onResults(results: Bundle?) {
            val alts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val conf = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
            if (alts.isEmpty()) segment(if (lastPartial.isBlank()) emptyList() else listOf(lastPartial), null) else segment(alts, conf)
        }
        override fun onPartialResults(partial: Bundle?) {
            val t = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            if (t.isNotEmpty() && !done) { lastPartial = t; onPartial(t) }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    /** False when the recognizer could not even be created (caller falls back to the activity). */
    fun start(): Boolean {
        if (!listen()) return false
        // some services never answer at all: after 5 s without onReadyForSpeech use the activity instead
        main.postDelayed(watchdog, 5000)
        return true
    }

    private fun listen(): Boolean {
        destroy()
        var r: SpeechRecognizer? = null
        if (onDeviceNow && android.os.Build.VERSION.SDK_INT >= 31) {
            r = try { SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) } catch (_: Throwable) { null }
            if (r == null) { if (strictOffline) return false; onDeviceNow = false }
        }
        if (r == null) r = try { SpeechRecognizer.createSpeechRecognizer(ctx) } catch (_: Exception) { null } ?: return false
        sr = r
        r.setRecognitionListener(listener)
        val offline = onDeviceNow || (preferOffline && offlineFor(lang))
        try { r.startListening(intent(ctx, lang, silenceMs, bias, offline)) } catch (_: Exception) { destroy(); return false }
        return true
    }

    /** ✓: stop listening; the recognizer then delivers its final result and the session ends. */
    fun stop() {
        if (done) return
        stopping = true
        if (sr == null) { end(); return }
        try { sr?.stopListening() } catch (_: Exception) { flushPartial(); end(); return }
        // if the service doesn't answer after stop, use what was already heard
        main.postDelayed({ if (!done) { flushPartial(); end() } }, 3500)
    }

    fun cancel() { done = true; main.removeCallbacksAndMessages(null); destroy() }

    private fun flushPartial() {
        val t = lastPartial; lastPartial = ""
        if (t.isNotBlank()) { segments++; onSegment(listOf(t), null) }
    }

    private fun segment(alts: List<String>, conf: FloatArray?) {
        if (done) return
        lastPartial = ""
        if (alts.isNotEmpty()) { segments++; emptyRuns = 0; onSegment(alts, conf) } else emptyRuns++
        next()
    }

    /** After an utterance: end, or (long dictation) listen again. */
    private fun next() {
        if (done) return
        val over = android.os.SystemClock.elapsedRealtime() - t0 > maxMs
        if (stopping || !continuous || over || emptyRuns >= 2 || (emptyRuns >= 1 && segments == 0)) { end(); return }
        destroy()
        main.postDelayed({ if (!done && !stopping) { if (!listen()) end() } else if (!done) end() }, 120)
    }

    private fun end() {
        if (done) return
        done = true; main.removeCallbacksAndMessages(null); destroy()
        onEnd(segments > 0)
    }

    private var retried = false
    /** bn-BD not offered by this phone's recognizer: try bn-IN once (same language, Indian locale). */
    private fun retryLang(): Boolean {
        if (retried || segments > 0 || lastPartial.isNotBlank() || !lang.equals("bn-BD", true)) return false
        retried = true; lang = "bn-IN"
        return listen()
    }

    private fun fail(error: Int) {
        if (done) return
        // v3.21: the on-device recognizer can't do it (pack missing, busy …) before anything was heard: go online once
        if (onDeviceNow && !strictOffline && segments == 0 && lastPartial.isBlank() && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS &&
            error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            onDeviceNow = false
            if (listen()) return
        }
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                if (lastPartial.isNotBlank()) { val t = lastPartial; segment(listOf(t), null) } else segment(emptyList(), null)
            }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { done = true; main.removeCallbacksAndMessages(null); destroy(); onPermission() }
            ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE -> if (!retryLang()) {
                if (segments > 0 || lastPartial.isNotBlank()) { flushPartial(); end() } else { done = true; main.removeCallbacksAndMessages(null); destroy(); onUnavailable(error) }
            }
            else -> {
                // whatever was already heard is kept; otherwise the RecognizerIntent activity takes over
                if (segments > 0 || lastPartial.isNotBlank()) { flushPartial(); end(); return }
                done = true; main.removeCallbacksAndMessages(null); destroy(); onUnavailable(error)
            }
        }
    }

    private fun destroy() {
        val r = sr ?: return
        sr = null
        try { r.cancel() } catch (_: Exception) {}
        try { r.destroy() } catch (_: Exception) {}
    }
}
