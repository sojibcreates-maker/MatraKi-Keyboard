package com.sojib.matraki

import android.content.Context
import android.content.Intent
import android.speech.SpeechRecognizer

/**
 * v3.21 «অফলাইন বাংলা ভয়েস». No model is bundled: the phone's own on-device recognizer is used
 * (SpeechRecognizer.createOnDeviceSpeechRecognizer, Android 12+) when Google's Bangla offline pack is installed
 * (checked with checkRecognitionSupport on Android 13+), else the normal recognizer with EXTRA_PREFER_OFFLINE, else
 * online. Settings › ভয়েস shows the state and starts the pack download (Android 13+) or opens the phone's voice
 * settings. [choose] and [status] are pure (unit tested).
 */
object OfflineVoice {
    enum class Engine { ON_DEVICE, PREFER_OFFLINE, ONLINE, NONE }
    enum class Status { INSTALLED, DOWNLOADING, DOWNLOADABLE, UNSUPPORTED, UNKNOWN, NO_ON_DEVICE }

    fun langMatch(list: Collection<String>?, lang: String): Boolean {
        if (list == null) return false
        val l = lang.lowercase().replace('_', '-')
        return list.any { val x = it.lowercase().replace('_', '-'); x == l || (l.startsWith("bn") && x.startsWith("bn")) }
    }

    /**
     * Which recognizer a voice session uses. [installed] = languages installed on the device (Android 13+, null =
     * unknown). In private mode only the on-device recognizer is allowed (nothing leaves the phone).
     */
    fun choose(sdk: Int, wantOffline: Boolean, onDeviceAvailable: Boolean, installed: Collection<String>?, lang: String, privateOn: Boolean): Engine {
        val inst = langMatch(installed, lang)
        val onDevice = sdk >= 31 && onDeviceAvailable && (if (sdk >= 33) inst else true)
        if (privateOn) return if (onDevice && (sdk < 33 || inst)) Engine.ON_DEVICE else Engine.NONE
        if (!wantOffline) return Engine.ONLINE
        if (onDevice && (sdk >= 33 && inst)) return Engine.ON_DEVICE
        if (onDevice && sdk in 31..32) return Engine.ON_DEVICE
        return Engine.PREFER_OFFLINE
    }

    fun status(sdk: Int, onDeviceAvailable: Boolean, installed: Collection<String>?, pending: Collection<String>?, supported: Collection<String>?, lang: String): Status = when {
        sdk < 31 -> Status.UNKNOWN
        !onDeviceAvailable -> Status.NO_ON_DEVICE
        sdk < 33 || installed == null -> Status.UNKNOWN
        langMatch(installed, lang) -> Status.INSTALLED
        langMatch(pending, lang) -> Status.DOWNLOADING
        langMatch(supported, lang) -> Status.DOWNLOADABLE
        else -> Status.UNSUPPORTED
    }

    fun statusText(s: Status, en: Boolean): String = when (s) {
        Status.INSTALLED -> if (en) "✓ Bangla offline voice is installed: Bangla voice typing works without internet." else "✓ বাংলা অফলাইন ভয়েস আছে: ইন্টারনেট ছাড়াও বাংলায় বলে লেখা যাবে।"
        Status.DOWNLOADING -> if (en) "The Bangla offline pack is downloading. It works once it's done." else "বাংলা অফলাইন প্যাক নামছে। শেষ হলেই কাজ করবে।"
        Status.DOWNLOADABLE -> if (en) "Bangla offline voice can be downloaded (about 50–80 MB). Tap the button below." else "বাংলা অফলাইন ভয়েস নামানো যায় (প্রায় ৫০–৮০ MB)। নিচের বোতাম চাপুন।"
        Status.UNSUPPORTED -> if (en) "This phone's speech service has no offline Bangla yet, so voice uses the internet." else "এই ফোনের স্পিচ সার্ভিসে এখনো অফলাইন বাংলা নেই, তাই ভয়েসে ইন্টারনেট লাগবে।"
        Status.NO_ON_DEVICE -> if (en) "This phone has no on-device speech recognizer, so voice uses the internet." else "এই ফোনে অন-ডিভাইস স্পিচ নেই, তাই ভয়েসে ইন্টারনেট লাগবে।"
        Status.UNKNOWN -> if (en) "Android can't tell MatraKi whether the offline pack is installed. If it is, voice uses it first." else "অফলাইন প্যাক আছে কিনা Android জানায় না। থাকলে ভয়েস আগে সেটাই ব্যবহার করবে।"
    }

    fun onDeviceAvailable(ctx: Context): Boolean = android.os.Build.VERSION.SDK_INT >= 31 &&
        runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) }.getOrDefault(false)

    class Probe(val installed: List<String>?, val pending: List<String>?, val supported: List<String>?)

    @Volatile private var probeGen = 0

    /** Android 13+: asks the on-device recognizer what it has (callback on the main thread; null lists = unknown). */
    fun probe(ctx: Context, lang: String, done: (Probe) -> Unit) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        if (android.os.Build.VERSION.SDK_INT < 33 || !onDeviceAvailable(ctx)) { main.post { done(Probe(null, null, null)) }; return }
        val gen = ++probeGen
        var r: SpeechRecognizer? = null
        try {
            val rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx); r = rec
            var sent = false
            // once only (callback or timeout); a stale probe destroys its recognizer but doesn't answer over a newer probe
            fun finish(p: Probe) {
                if (sent) return; sent = true
                runCatching { rec.destroy() }
                if (probeGen == gen) done(p)
            }
            rec.checkRecognitionSupport(PhoneVoice.intent(ctx, lang, 2000), ctx.mainExecutor, object : android.speech.RecognitionSupportCallback {
                override fun onSupportResult(s: android.speech.RecognitionSupport) {
                    val p = Probe(s.installedOnDeviceLanguages, s.pendingOnDeviceLanguages, s.supportedOnDeviceLanguages)
                    if (probeGen == gen) PhoneVoice.offlineLangs = s.installedOnDeviceLanguages.map { it.lowercase() }.toSet()
                    main.post { finish(p) }
                }
                override fun onError(error: Int) { main.post { finish(Probe(null, null, null)) } }
            })
            main.postDelayed({ finish(Probe(null, null, null)) }, 5000)
        } catch (_: Throwable) {
            runCatching { r?.destroy() } // created but the check threw: don't leak the recognizer
            main.post { if (probeGen == gen) done(Probe(null, null, null)) }
        }
    }

    /** Android 13+: asks the on-device recognizer to download the pack. False when it can't. */
    fun download(ctx: Context, lang: String): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 33 || !onDeviceAvailable(ctx)) return false
        var r: SpeechRecognizer? = null
        return try {
            val rec = SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx); r = rec
            rec.triggerModelDownload(PhoneVoice.intent(ctx, lang, 2000))
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { rec.destroy() } }, 3000)
            true
        } catch (_: Throwable) { runCatching { r?.destroy() }; false }
    }

    /** The phone's voice / offline speech settings: the first of these that opens. */
    fun openSettings(ctx: Context): Boolean {
        val tries = listOf(
            Intent().setClassName("com.google.android.googlequicksearchbox", "com.google.android.voicesearch.greco3.languagepack.InstallActivity"),
            Intent("com.android.settings.ON_DEVICE_SPEECH_RECOGNITION_SETTINGS"),
            Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(android.provider.Settings.ACTION_LOCALE_SETTINGS))
        for (i in tries) {
            try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: Exception) {}
        }
        return false
    }
}
