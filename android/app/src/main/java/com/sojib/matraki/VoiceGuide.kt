package com.sojib.matraki

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer

/**
 * v4.1.1 «ভয়েস গাইড»: short Bangla voice clips (Ogg Vorbis in assets/voice/) for the intro slides and the setup
 * steps. One clip at a time: a new clip stops the one before it. Silent when the guide is off ([Prefs.voiceGuide]),
 * when the phone's ringer is on silent, when Do Not Disturb filters sound, or when the media volume is 0. v4.2: played
 * on the media stream (USAGE_MEDIA; the v4.1.1 USAGE_ASSISTANCE_SONIFICATION went to the system-sound stream, which
 * many phones keep at 0 or tie to the ringer, so the Nothing Phone (3a) heard nothing), and it plays on vibrate too:
 * the clips are guidance the user asked for. A missing or unreadable clip is
 * skipped without a word (the update-ready / done clips are not recorded yet; their hooks are already called).
 */
class VoiceGuide(ctx: Context) {
    companion object {
        val INTRO = listOf("intro_01_welcome", "intro_02_enable", "intro_03_phonetic", "intro_04_theme", "intro_05_voice_ai")
        const val EVENT_ENABLED = "event_enabled"
        const val EVENT_NOT_SELECTED = "event_not_selected"
        /** Not recorded yet: [play] returns false until the files are added to assets/voice/. */
        const val EVENT_UPDATE_READY = "event_update_ready"
        const val EVENT_DONE = "event_done"
        fun path(name: String) = "voice/$name.ogg"

        /**
         * v4.2 rule: not on silent (vibrate is fine), no Do Not Disturb filter (UNKNOWN = the service could not tell,
         * treated as none), and the media volume above 0.
         */
        fun allowed(ringer: Int, filter: Int, musicVolume: Int): Boolean =
            ringer != AudioManager.RINGER_MODE_SILENT &&
                (filter == NotificationManager.INTERRUPTION_FILTER_ALL || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) &&
                musicVolume > 0

        /** Whether the phone wants the guide's sound now ([allowed] on the phone's current state). */
        fun audible(ctx: Context): Boolean = runCatching { val (r, f, v) = state(ctx); allowed(r, f, v) }.getOrDefault(false)

        /** v4.2.1: [quietReason] on the phone's current state. */
        fun quietReason(ctx: Context): String? = runCatching { val (r, f, v) = state(ctx); quietReason(r, f, v) }.getOrElse { "audio state unreadable: ${it.javaClass.simpleName}" }

        /** v4.2.1: logcat tag of the guide's play / skip lines (the smoke test greps it: «voice: playing intro_01_welcome»). */
        const val TAG = "MatraKiVoice"

        /** v4.2.1: why the phone wants no sound now, or null when it does (logged when a clip is skipped). */
        fun quietReason(ringer: Int, filter: Int, musicVolume: Int): String? = when {
            ringer == AudioManager.RINGER_MODE_SILENT -> "ringer silent"
            !(filter == NotificationManager.INTERRUPTION_FILTER_ALL || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) -> "do not disturb (filter $filter)"
            musicVolume <= 0 -> "media volume 0"
            else -> null
        }

        private fun state(ctx: Context): Triple<Int, Int, Int> {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            return Triple(am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL, nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL,
                am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1)
        }

        /** Whether the clip is bundled (cheap: lists the folder once). */
        fun has(ctx: Context, name: String): Boolean = runCatching { ctx.assets.list("voice")?.contains("$name.ogg") == true }.getOrDefault(false)
    }

    private val app = ctx.applicationContext
    private val prefs = Prefs(app)
    private val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var mp: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focusListener = AudioManager.OnAudioFocusChangeListener { ch -> if (ch < 0) stop() }
    /** The attributes clips play with (media stream, speech). */
    val usage: Int get() = attrs.usage
    /** The clip now playing (or preparing), null when quiet. */
    var current: String? = null; private set
    /** v4.2.1: the last clip that actually started (MediaPlayer.start), and why the last [play] did not play (null = it did). */
    var lastStarted: String? = null; private set
    var lastSkip: String? = null; private set
    /** v4.2.1: how many times a clip was asked for, and the last one (tests: a resume asks for the slide again). */
    var asks = 0; private set
    var lastAsked: String? = null; private set

    private fun log(msg: String, err: Boolean = false) {
        runCatching { if (err) android.util.Log.e(TAG, "voice: $msg") else android.util.Log.w(TAG, "voice: $msg") }
    }
    private fun skip(name: String, why: String, err: Boolean = false): Boolean { lastSkip = why; log("not playing $name: $why", err); return false }

    /** Plays [name] (stopping any clip before it). False when silent, off, or the clip is missing / unreadable. */
    fun play(name: String): Boolean {
        stop()
        asks++; lastAsked = name
        lastSkip = null
        if (!prefs.voiceGuide) return skip(name, "guide off")
        quietReason(app)?.let { return skip(name, it) }
        val afd = try { app.assets.openFd(path(name)) } catch (e: Throwable) { return skip(name, "missing asset ${path(name)} (${e.javaClass.simpleName})") }
        var m: MediaPlayer? = null
        return try {
            m = MediaPlayer()
            m.setAudioAttributes(attrs)
            afd.use { m.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val p = m
            // v4.2.1: focus is best effort; the clip starts even when the phone refuses it (4.2 stayed silent then)
            p.setOnPreparedListener {
                if (mp === it) {
                    val f = takeFocus()
                    try { it.start(); lastStarted = name; log("playing $name" + if (f) "" else " (audio focus refused, playing anyway)") }
                    catch (e: Throwable) { skip(name, "start failed: ${e.javaClass.simpleName}", true); stop() }
                }
            }
            p.setOnCompletionListener { if (mp === it) stop() }
            p.setOnErrorListener { mp2, what, extra ->
                if (mp === mp2) { skip(name, "MediaPlayer error $what/$extra", true); stop() } else runCatching { mp2.release() }; true
            }
            mp = p; current = name
            p.prepareAsync()
            true
        } catch (e: Throwable) {
            skip(name, "MediaPlayer setup failed: ${e.javaClass.simpleName}: ${e.message}", true)
            runCatching { afd.close() }
            if (mp === m) { mp = null; current = null }
            runCatching { m?.release() }
            dropFocus()
            false
        }
    }

    /** Stops and releases the clip now playing, and gives audio focus back. Safe to call any time. */
    fun stop() {
        val m = mp; mp = null; current = null
        if (m != null) { runCatching { m.stop() }; runCatching { m.release() } }
        dropFocus()
    }

    private fun takeFocus(): Boolean {
        val a = am ?: return true
        return runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(focusListener).build()
                focus = r
                a.requestAudioFocus(r) != AudioManager.AUDIOFOCUS_REQUEST_FAILED
            } else {
                @Suppress("DEPRECATION")
                a.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) != AudioManager.AUDIOFOCUS_REQUEST_FAILED
            }
        }.getOrDefault(true)
    }

    private fun dropFocus() {
        val a = am ?: return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 26) focus?.let { a.abandonAudioFocusRequest(it) }
            else @Suppress("DEPRECATION") a.abandonAudioFocus(focusListener)
        }
        focus = null
    }
}

/**
 * v4.1.1: which voice clip the keyboard's setup state calls for. [watching] is set once the user starts the setup
 * («চালু করুন»); each check passes the state now (0 = off, 1 = enabled but not the current keyboard, 2 = current).
 * Pure so it is unit-tested on the JVM.
 */
class SetupVoice {
    var watching = false
    private var last = -1
    private var enabledSaid = false
    private var notSelectedSaid = false
    /** The clip to play for [state], or null. */
    fun next(state: Int): String? {
        val prev = last; last = state
        if (!watching) return null
        return when {
            state >= 2 -> { watching = false; VoiceGuide.EVENT_DONE }
            state == 1 && prev == 0 && !enabledSaid -> { enabledSaid = true; VoiceGuide.EVENT_ENABLED }
            state == 1 && prev == 1 && !notSelectedSaid -> { notSelectedSaid = true; VoiceGuide.EVENT_NOT_SELECTED }
            state == 1 && prev == -1 && !notSelectedSaid -> { notSelectedSaid = true; VoiceGuide.EVENT_NOT_SELECTED }
            else -> null
        }
    }
    /** Remember the state without speaking (e.g. when the setup starts). */
    fun seen(state: Int) { last = state }
}
