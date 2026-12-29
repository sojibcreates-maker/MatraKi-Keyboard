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
        fun audible(ctx: Context): Boolean = runCatching {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            allowed(am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL, nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL,
                am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 1)
        }.getOrDefault(false)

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

    /** Plays [name] (stopping any clip before it). False when silent, off, or the clip is missing / unreadable. */
    fun play(name: String): Boolean {
        stop()
        if (!prefs.voiceGuide || !audible(app)) return false
        val afd = try { app.assets.openFd(path(name)) } catch (_: Throwable) { return false }
        var m: MediaPlayer? = null
        return try {
            m = MediaPlayer()
            m.setAudioAttributes(attrs)
            afd.use { m.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val p = m
            p.setOnPreparedListener { if (mp === it) { if (takeFocus()) it.start() else stop() } }
            p.setOnCompletionListener { if (mp === it) stop() }
            p.setOnErrorListener { mp2, _, _ -> if (mp === mp2) stop() else runCatching { mp2.release() }; true }
            mp = p; current = name
            p.prepareAsync()
            true
        } catch (_: Throwable) {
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
