package com.sojib.matraki

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/*
 * v4.6 «অফলাইন ভয়েস»: Bangla voice typing fully on the phone with tinyasr (github.com/dkaraush/tinyasr, Apache-2.0,
 * INT4 Zipformer; models: huggingface.co/TelegramMessenger/TinyASR, Apache-2.0, trained on YODAS v3 CC BY 3.0;
 * Silero VAD, MIT). The native recognizer is libmatraki_asr.so (android/asr, Rust, built by CI with cargo-ndk).
 * The model is NOT in the APK: it is downloaded once (Settings › ভয়েস, or the first offline mic tap), checked against
 * a pinned size + SHA-256, unpacked into the app's private files and can be removed again («মডেল মুছুন»).
 * Nothing leaves the phone while recognizing, so private mode allows it.
 */

/** JNI bridge to libmatraki_asr.so. [available] is false on the JVM (unit tests) or a phone without the library. */
object TinyAsrNative {
    val available: Boolean by lazy {
        try { System.loadLibrary("matraki_asr"); nativeVersion() >= 10 } catch (_: Throwable) { false }
    }
    @JvmStatic external fun nativeVersion(): Int
    @JvmStatic external fun nativeLastError(): ByteArray?
    @JvmStatic external fun nativePinBigCores(): Int
    @JvmStatic external fun nativeLoad(asr: String, vad: String, threads: Int): Long
    @JvmStatic external fun nativeFree(m: Long)
    @JvmStatic external fun nativeLangs(m: Long): ByteArray?
    @JvmStatic external fun nativeSessionNew(m: Long, lang: String, beam: Int, lowCpu: Int): Long
    @JvmStatic external fun nativeSessionContext(s: Long, words: String)
    @JvmStatic external fun nativePush(s: Long, pcm: ShortArray, n: Int): ByteArray?
    @JvmStatic external fun nativeFinish(s: Long): ByteArray?
    @JvmStatic external fun nativeSessionFree(s: Long)

    fun text(b: ByteArray?): String = if (b == null) "" else String(b, Charsets.UTF_8)
    fun lastError(): String = runCatching { text(nativeLastError()) }.getOrDefault("")
}

/** The downloadable Bangla model: pinned files, download with checks, removal. */
object TinyModel {
    /** Hugging Face revision the URLs are pinned to (files there never change under a fixed revision). */
    const val REV = "0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239"
    private const val BASE = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/$REV/models/"

    /** One file: [gz] on the server (its size and SHA-256), unpacked to [name] (its size and SHA-256). */
    class Part(val name: String, val gz: String, val gzSize: Long, val gzSha: String, val size: Long, val sha: String, val url: String = BASE + gz)
    val ASR = Part("bn.tzf", "bn.tzf.gz", 35_834_382L, "acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791",
        40_115_488L, "4ffebaba81f6b29ea4a17e36c7027469b582ef53bd813c640176db3418bb8d04")
    val VAD = Part("silero_vad.onnx", "silero_vad.onnx.gz", 1_936_861L, "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
        2_204_103L, "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31")
    /** The files, VAD first (small). Replaced only by unit tests (a local server). */
    @Volatile internal var PARTS = listOf(VAD, ASR)
    /** Bytes to download (≈ 36 MiB) and to keep on the phone (≈ 40 MiB). */
    val downloadBytes get() = PARTS.sumOf { it.gzSize }
    val diskBytes get() = PARTS.sumOf { it.size }
    const val LANG = "bn"
    private const val MARK = "ok-v1"

    fun dir(ctx: Context) = File(ctx.filesDir, "tinyasr")
    fun file(ctx: Context, p: Part) = File(dir(ctx), p.name)

    /** Downloaded and fully checked (the marker is written only after every SHA-256 matched). */
    fun ready(ctx: Context): Boolean {
        val d = dir(ctx)
        return File(d, MARK).exists() && PARTS.all { File(d, it.name).length() == it.size }
    }

    /** The files look right by size but the native load failed (damaged in place): drop the marker so «ready»
     *  turns false and the next download re-checks every SHA-256 and replaces only the bad file. */
    fun invalidate(ctx: Context) { runCatching { File(dir(ctx), MARK).delete() } }

    fun remove(ctx: Context): Boolean {
        TinyEngine.unload()
        val d = dir(ctx)
        d.listFiles()?.forEach { it.delete() }
        return !d.exists() || d.delete() || d.listFiles().isNullOrEmpty()
    }

    fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /** SHA-256 of a stream (pure; unit tested). */
    fun sha256(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(1 shl 16)
        while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        return hex(md.digest())
    }

    enum class Result { OK, NO_NET, HTTP, BAD_SIZE, BAD_SHA, NO_SPACE, CANCELLED, IO }

    fun resultText(r: Result, en: Boolean): String = when (r) {
        Result.OK -> if (en) "✓ Offline voice model is ready" else "✓ অফলাইন ভয়েস মডেল তৈরি"
        Result.NO_NET -> if (en) "No internet. Try again on Wi-Fi or mobile data." else "ইন্টারনেট নেই। Wi-Fi বা মোবাইল ডেটায় আবার চেষ্টা করুন।"
        Result.HTTP -> if (en) "The download server didn't answer properly. Try again later." else "ডাউনলোড সার্ভার ঠিকমতো সাড়া দেয়নি। পরে আবার চেষ্টা করুন।"
        Result.BAD_SIZE, Result.BAD_SHA -> if (en) "The downloaded file was damaged and was deleted. Try again." else "নামানো ফাইলটা ঠিক ছিল না, মুছে ফেলা হয়েছে। আবার চেষ্টা করুন।"
        Result.NO_SPACE -> if (en) "Not enough storage: about 80 MB free space is needed." else "ফোনে জায়গা কম: প্রায় ৮০ MB খালি জায়গা লাগবে।"
        Result.CANCELLED -> if (en) "Download stopped" else "ডাউনলোড থামানো হয়েছে"
        Result.IO -> if (en) "Couldn't save the model. Try again." else "মডেল রাখা গেল না। আবার চেষ্টা করুন।"
    }

    // ---- one download at a time for the whole process; Settings and the keyboard both watch it
    interface Watcher { fun progress(done: Long, total: Long); fun finished(r: Result) }
    private val watchers = java.util.concurrent.CopyOnWriteArrayList<Watcher>()
    @Volatile var running = false; private set
    @Volatile private var cancel = false
    @Volatile private var activeConn: HttpURLConnection? = null
    @Volatile var done = 0L; private set
    private val main by lazy { Handler(Looper.getMainLooper()) }

    fun watch(w: Watcher) { watchers.addIfAbsent(w) }
    fun unwatch(w: Watcher) { watchers.remove(w) }
    /** Stop now: flag it and drop the live connection, so a stalled read doesn't wait out its timeout. */
    fun cancel() { cancel = true; runCatching { activeConn?.disconnect() } }

    /** Starts the download in the background (no-op when one is running or the model is ready). */
    @Synchronized fun start(ctx: Context): Boolean {
        val app = ctx.applicationContext
        if (running) return true
        if (ready(app)) { main.post { watchers.forEach { it.finished(Result.OK) } }; return false }
        running = true; cancel = false; done = 0
        Thread {
            val r = try { downloadAll(app) } catch (_: Throwable) { Result.IO }
            running = false
            Log.i("MatraKiAsr", "model download: $r")
            main.post { watchers.forEach { it.finished(r) } }
        }.apply { name = "matraki-asr-dl"; priority = Thread.NORM_PRIORITY - 1 }.start()
        return true
    }

    /** Blocking download of every part (resumes a cut .part file with an HTTP Range request). */
    fun downloadAll(ctx: Context, onProgress: ((Long, Long) -> Unit)? = null): Result {
        val d = dir(ctx); d.mkdirs()
        // only the space still missing: resuming a nearly-complete .part must not demand the full ~86 MB again
        var need = 8_000_000L
        for (p in PARTS) {
            if (File(d, p.name).length() == p.size) continue
            val part = File(d, p.gz + ".part")
            val have = if (part.exists()) part.length().coerceAtMost(p.gzSize) else 0L
            need += (p.gzSize - have) + p.size
        }
        if (d.usableSpace < need) return Result.NO_SPACE
        File(d, MARK).delete()
        var base = 0L
        val total = downloadBytes
        for (p in PARTS) {
            if (cancel) return Result.CANCELLED
            val out = File(d, p.name)
            if (out.length() == p.size && FileInputStream(out).use { sha256(it) } == p.sha) { base += p.gzSize; continue }
            if (cancel) return Result.CANCELLED
            val r = fetch(p, File(d, p.gz + ".part")) { n ->
                done = base + n
                onProgress?.invoke(done, total)
                main.post { watchers.forEach { it.progress(done, total) } }
            }
            if (r != Result.OK) return r
            if (cancel) return Result.CANCELLED
            val u = unpack(File(d, p.gz + ".part"), out, p)
            if (u != Result.OK) return u
            if (cancel) return Result.CANCELLED
            File(d, p.gz + ".part").delete()
            base += p.gzSize
        }
        if (cancel) return Result.CANCELLED
        File(d, MARK).writeText("tinyasr bn $REV\n")
        return Result.OK
    }

    private fun fetch(p: Part, part: File, progress: (Long) -> Unit): Result {
        var have = if (part.exists()) part.length() else 0L
        if (have > p.gzSize) { part.delete(); have = 0 }
        if (have == p.gzSize) {
            if (cancel) return Result.CANCELLED
            return if (FileInputStream(part).use { sha256(it) } == p.gzSha) Result.OK else { part.delete(); Result.BAD_SHA }
        }
        var redirects = 0
        var restarts = 0
        var url = URL(p.url)
        while (true) {
            if (cancel) return Result.CANCELLED
            val c = try { url.openConnection() as HttpURLConnection } catch (_: Exception) { return if (cancel) Result.CANCELLED else Result.NO_NET }
            try {
                activeConn = c
                c.connectTimeout = 20_000; c.readTimeout = 30_000; c.instanceFollowRedirects = false
                c.setRequestProperty("User-Agent", "MatraKi-Android")
                if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                val code = try { c.responseCode } catch (_: java.io.IOException) { return if (cancel) Result.CANCELLED else Result.NO_NET }
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: return Result.HTTP
                    if (++redirects > 8) return Result.HTTP
                    val next = URL(url, loc)
                    if (url.protocol == "https" && next.protocol != "https") return Result.HTTP // never downgrade (SHA still protects, but don't go there)
                    url = next; continue
                }
                if (code == 416) { part.delete(); have = 0; if (++redirects > 8) return Result.HTTP; url = URL(p.url); continue }
                if (code != 200 && code != 206) return Result.HTTP
                if (code == 206) {
                    // a resume must start exactly where the .part ends, else appending corrupts it: restart this part in the same run
                    val range = c.getHeaderField("Content-Range")
                    val startAt = range?.substringAfter("bytes ", "")?.substringBefore('-')?.trim()?.toLongOrNull()
                    val total = range?.substringAfter('/', "")?.trim()?.toLongOrNull()
                    if (startAt != have || (total != null && total != p.gzSize)) {
                        if (++restarts > 2) return Result.HTTP
                        part.delete(); have = 0; url = URL(p.url); continue
                    }
                }
                val append = code == 206 && have > 0
                if (!append) have = 0
                try {
                    c.inputStream.use { inp ->
                        FileOutputStream(part, append).use { o ->
                            val buf = ByteArray(1 shl 16)
                            var n = have
                            var last = 0L
                            while (true) {
                                if (cancel) return Result.CANCELLED
                                val k = try { inp.read(buf) } catch (_: java.io.IOException) { return if (cancel) Result.CANCELLED else Result.NO_NET }
                                if (k < 0) break
                                o.write(buf, 0, k); n += k
                                if (n > p.gzSize) { o.close(); part.delete(); return Result.BAD_SIZE }
                                val now = SystemClock.elapsedRealtime()
                                if (now - last > 200) { last = now; progress(n) }
                            }
                            progress(n)
                        }
                    }
                } catch (_: java.io.IOException) { return if (cancel) Result.CANCELLED else Result.IO } // e.g. storage full writing the .part (kept, so it resumes)
                if (cancel) return Result.CANCELLED
                if (part.length() != p.gzSize) return if (part.length() < p.gzSize) Result.NO_NET else { part.delete(); Result.BAD_SIZE }
                if (FileInputStream(part).use { sha256(it) } != p.gzSha) { part.delete(); return Result.BAD_SHA }
                return Result.OK
            } finally { if (activeConn === c) activeConn = null; c.disconnect() }
        }
    }

    /** gunzip [gz] to [out] through a temp file, checking the unpacked size and SHA-256. */
    fun unpack(gz: File, out: File, p: Part): Result {
        val tmp = File(out.path + ".tmp")
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            var n = 0L
            var cancelled = false
            GZIPInputStream(FileInputStream(gz), 1 shl 16).use { i ->
                FileOutputStream(tmp).use { o ->
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        if (cancel) { cancelled = true; break }
                        val k = i.read(buf); if (k < 0) break; md.update(buf, 0, k); o.write(buf, 0, k); n += k; if (n > p.size) break
                    }
                }
            }
            if (cancelled) { tmp.delete(); return Result.CANCELLED }
            when {
                n != p.size -> { tmp.delete(); gz.delete(); Result.BAD_SIZE }
                hex(md.digest()) != p.sha -> { tmp.delete(); gz.delete(); Result.BAD_SHA }
                !tmp.renameTo(out) -> { tmp.delete(); Result.IO }
                else -> Result.OK
            }
        } catch (_: java.io.IOException) {
            // keep the .part: its SHA was already checked, so this is a transient write failure (storage full…)
            // and the next run can unpack again without a full re-download. Size/SHA mismatch above still deletes it.
            tmp.delete(); Result.IO
        }
    }
}

/**
 * The loaded recognizer, shared by the process: loaded on first use on its own thread (pinned to the big cores, as
 * tinyasr advises), freed after [IDLE_MS] without a session or when Android asks for memory (~120 MiB while loaded).
 */
object TinyEngine {
    private const val IDLE_MS = 90_000L
    @Volatile private var models = 0L
    @Volatile private var threads = 1
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    // atomic: started on the main thread, ended on the worker; a lost update could free the models under a live session
    private val sessionCount = java.util.concurrent.atomic.AtomicInteger(0)
    val sessions get() = sessionCount.get()

    @Synchronized fun worker(): Handler {
        handler?.let { return it }
        val t = HandlerThread("matraki-asr", android.os.Process.THREAD_PRIORITY_FOREGROUND).apply { start() }
        thread = t
        return Handler(t.looper).also { handler = it }
    }

    private val idle = Runnable { if (sessionCount.get() == 0) freeNow() }

    /** On the worker thread: the models handle (loads them if needed); 0 with [lastError] when they can't be loaded. */
    fun modelsOnWorker(ctx: Context): Long {
        worker().removeCallbacks(idle)
        if (models != 0L) return models
        if (!TinyAsrNative.available) { lastError = "native library missing"; return 0 }
        if (!TinyModel.ready(ctx)) { lastError = "model not downloaded"; return 0 }
        val big = runCatching { TinyAsrNative.nativePinBigCores() }.getOrDefault(0)
        threads = if (big > 0) big.coerceAtMost(4) else 2.coerceAtMost(Runtime.getRuntime().availableProcessors())
        val t0 = SystemClock.elapsedRealtime()
        val m = runCatching { TinyAsrNative.nativeLoad(TinyModel.file(ctx, TinyModel.ASR).path, TinyModel.file(ctx, TinyModel.VAD).path, threads) }
            .getOrElse { Log.w("MatraKiAsr", "load threw: $it"); 0L }
        if (m == 0L) {
            lastError = TinyAsrNative.lastError().ifBlank { "load failed" }; Log.w("MatraKiAsr", "load failed: $lastError")
            TinyModel.invalidate(ctx) // same-size damaged model: stop claiming «ready», let the next download repair it
            return 0
        }
        models = m // publish before anything else can throw, so the handle is never leaked
        Log.i("MatraKiAsr", "models loaded in ${SystemClock.elapsedRealtime() - t0} ms, threads $threads, langs ${runCatching { TinyAsrNative.text(TinyAsrNative.nativeLangs(m)) }.getOrDefault("")}")
        return m
    }
    @Volatile var lastError = ""

    fun sessionStarted() { sessionCount.incrementAndGet() }
    fun sessionEnded() {
        while (true) {
            val c = sessionCount.get()
            if (c <= 0 || sessionCount.compareAndSet(c, c - 1)) {
                if (c <= 1) { val h = worker(); h.removeCallbacks(idle); h.postDelayed(idle, IDLE_MS) }
                return
            }
        }
    }

    private fun freeNow() {
        if (sessionCount.get() != 0) return // re-check: never free under a live session (runs on the worker, like loads)
        val m = models; if (m == 0L) return
        models = 0; runCatching { TinyAsrNative.nativeFree(m) }
        Log.i("MatraKiAsr", "models freed")
    }

    /** Frees the models when no session is running (memory pressure, model removed). */
    fun unload() { val h = handler ?: return; h.removeCallbacks(idle); h.post { if (sessionCount.get() == 0) freeNow() } }
}

/** Which recognizer a voice session uses (pure; unit tested). */
object AsrChoice {
    enum class Pick { TINY, PHONE, NEED_MODEL, NONE }

    /**
     * [mode]: «auto» (tinyasr when the Bangla model is on the phone, else the phone's recognizer), «tiny» (always
     * tinyasr for Bangla; the model is downloaded first), «google» (the phone's recognizer / Whisper as before).
     * tinyasr has only the Bangla model here, so English always goes the old way. Private mode allows tinyasr (nothing
     * leaves the phone); without it private mode falls back to the phone's on-device recognizer ([PHONE], checked by
     * the caller) and [NONE] means neither is possible.
     */
    fun pick(mode: String, bangla: Boolean, modelReady: Boolean, native: Boolean, privateOn: Boolean, phoneOnDevice: Boolean): Pick {
        val tinyOk = bangla && native
        return when {
            !tinyOk -> if (privateOn && !phoneOnDevice) Pick.NONE else Pick.PHONE
            mode == "google" -> if (privateOn && !phoneOnDevice) (if (modelReady) Pick.TINY else Pick.NONE) else Pick.PHONE
            modelReady -> Pick.TINY
            mode == "tiny" -> Pick.NEED_MODEL
            privateOn && !phoneOnDevice -> Pick.NEED_MODEL
            else -> Pick.PHONE
        }
    }
}

/** tinyasr's JSON events (pure; unit tested). */
object AsrEvents {
    class Ev(val type: String, val text: String, val tail: String = "", val p: Float = 0f)

    private fun words(a: org.json.JSONArray?): String {
        if (a == null) return ""
        val sb = StringBuilder()
        for (i in 0 until a.length()) {
            val w = a.optJSONObject(i) ?: continue
            val t = w.optString("text")
            if (t.isEmpty()) continue
            if (t == "\n" || t == "\n\n") { sb.append(t); continue }
            if (sb.isNotEmpty() && !w.optBoolean("join", false) && sb.last() != '\n') sb.append(' ')
            sb.append(t)
        }
        return sb.toString()
    }

    fun parse(json: String): List<Ev> {
        if (json.isBlank()) return emptyList()
        val a = try { org.json.JSONArray(json) } catch (_: Exception) { return emptyList() }
        val out = ArrayList<Ev>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            when (val t = o.optString("type")) {
                "commit", "replace" -> out.add(Ev(t, words(o.optJSONArray("words"))))
                "partial" -> out.add(Ev(t, words(o.optJSONArray("open")), words(o.optJSONArray("tail"))))
                "eou" -> out.add(Ev(t, "", p = o.optDouble("p", 0.0).toFloat()))
            }
        }
        return out
    }

    fun join(a: String, b: String) = when { a.isEmpty() -> b; b.isEmpty() -> a; else -> "$a $b" }
}

/** 16-bit PCM helpers (pure; unit tested). */
object Pcm {
    class Wav(val rate: Int, val channels: Int, val bits: Int, val pcm: ShortArray)

    /** Reads a RIFF/WAVE file; null when it isn't 16-bit PCM. */
    fun readWav(b: ByteArray): Wav? {
        if (b.size < 44 || String(b, 0, 4, Charsets.US_ASCII) != "RIFF" || String(b, 8, 4, Charsets.US_ASCII) != "WAVE") return null
        fun u16(i: Int) = (b[i].toInt() and 255) or ((b[i + 1].toInt() and 255) shl 8)
        fun u32(i: Int) = u16(i).toLong() or (u16(i + 2).toLong() shl 16)
        var i = 12; var rate = 0; var ch = 0; var bits = 0; var fmt = 0
        while (i + 8 <= b.size) {
            val id = String(b, i, 4, Charsets.US_ASCII); val len = u32(i + 4).toInt().coerceAtLeast(0)
            if (id == "fmt ") { fmt = u16(i + 8); ch = u16(i + 10); rate = u32(i + 12).toInt(); bits = u16(i + 22) }
            if (id == "data") {
                if (fmt != 1 || bits != 16 || ch < 1) return null
                val n = (minOf(len, b.size - i - 8) / 2)
                val s = ShortArray(n) { k -> (u16(i + 8 + 2 * k)).toShort() }
                return Wav(rate, ch, bits, s)
            }
            i += 8 + len + (len and 1)
        }
        return null
    }

    /** Mono (first channel) at 16 kHz: linear resampling from any rate. */
    fun to16k(w: Wav): ShortArray {
        val mono = if (w.channels == 1) w.pcm else ShortArray(w.pcm.size / w.channels) { w.pcm[it * w.channels] }
        return resample(mono, mono.size, w.rate)
    }

    fun resample(x: ShortArray, n: Int, rate: Int): ShortArray {
        if (rate == 16000 || n == 0) return x.copyOf(n)
        val outN = (n.toLong() * 16000 / rate).toInt()
        val step = rate / 16000.0
        return ShortArray(outN) { k ->
            val pos = k * step; val i = pos.toInt(); val f = pos - i
            val a = x[i.coerceAtMost(n - 1)].toDouble(); val b = x[(i + 1).coerceAtMost(n - 1)].toDouble()
            (a + (b - a) * f).toInt().toShort()
        }
    }

    /** Loudness of a chunk for the panel's level meter, 0…1 (≈ −50…−10 dBFS). */
    fun level(x: ShortArray, n: Int): Float {
        if (n <= 0) return 0f
        var s = 0.0
        for (i in 0 until n) { val v = x[i] / 32768.0; s += v * v }
        val db = 10 * Math.log10(s / n + 1e-10)
        return ((db + 50) / 40).toFloat().coerceIn(0f, 1f)
    }
}

/**
 * A live tinyasr voice session with the same callbacks as [PhoneVoice]: the microphone (16 kHz mono 16-bit, else the
 * phone's rate resampled) is read on its own thread, the recognizer runs on [TinyEngine]'s thread; partial text
 * streams to [onPartial], every finished sentence goes to [onSegment]. Without [continuous] the first sentence ends
 * the session; with it the session runs until ✓, [quietMs] without speech or [maxMs]. Create / start / stop / cancel
 * on the main thread; callbacks come on the main thread.
 */
class TinyVoice(private val ctx: Context,
                private val onReady: () -> Unit,
                private val onLevel: (Float) -> Unit,
                private val onPartial: (String) -> Unit,
                private val onSegment: (List<String>, FloatArray?) -> Unit,
                private val onEnd: (heard: Boolean) -> Unit,
                private val onPermission: () -> Unit,
                private val onUnavailable: (String) -> Unit,
                private val bias: List<String> = emptyList(),
                private val continuous: Boolean = false,
                private val quietMs: Long = 3000,
                private val maxMs: Long = 5 * 60_000L) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var done = false
    @Volatile private var stopping = false
    private var rec: AudioRecord? = null
    private var reader: Thread? = null
    private var session = 0L
    private var segments = 0
    private var lastText = ""
    @Volatile private var lastVoiceAt = 0L
    private var started = 0L
    /** Chunks waiting for the decoder; bounded so a slow phone can't build an unbounded backlog (V8). */
    private val queued = java.util.concurrent.atomic.AtomicInteger(0)
    /** If native finish (or the queue ahead of it) hangs, end with the partial text instead of sticking on «লিখছি…». */
    private val finishWatchdog = Runnable { if (!done) { Log.w("MatraKiAsr", "finish watchdog: ending with partial text"); end() } }
    /** Sample rate actually recorded (16000 unless the phone refused it). */
    var rate = 0; private set

    fun start(): Boolean {
        if (ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) { main.post { onPermission() }; return true }
        if (!TinyAsrNative.available || !TinyModel.ready(ctx)) return false
        TinyEngine.sessionStarted()
        started = SystemClock.elapsedRealtime(); lastVoiceAt = started
        TinyEngine.worker().post {
            try {
                val m = TinyEngine.modelsOnWorker(ctx)
                // low_cpu on phones with few cores: fewer full-context re-decodes while speaking (same final text)
                val low = if (Runtime.getRuntime().availableProcessors() <= 4) 1 else 0
                val s = if (m != 0L) TinyAsrNative.nativeSessionNew(m, TinyModel.LANG, 0, low) else 0L
                if (s == 0L) { val why = TinyEngine.lastError.ifBlank { TinyAsrNative.lastError() }; main.post { fail(why) }; return@post }
                if (bias.isNotEmpty()) runCatching { TinyAsrNative.nativeSessionContext(s, bias.take(100).joinToString(" ")) }
                if (done) { runCatching { TinyAsrNative.nativeSessionFree(s) }; return@post }
                session = s
                // ✓ may already have been tapped while the model loaded: never open the mic then (it would leak, V1)
                main.post { if (!done && !stopping) openMic() }
            } catch (_: Throwable) { main.post { fail("native session failed") } }
        }
        return true
    }

    private fun openMic() {
        if (done || stopping) return
        val r = try { record() } catch (_: SecurityException) { null }
        if (r == null) { fail("microphone unavailable"); return }
        rec = r
        try { r.startRecording() } catch (_: Exception) { fail("microphone busy"); return }
        if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) { fail("microphone busy"); return }
        Log.i("MatraKiAsr", "mic ${r.sampleRate} Hz, ${r.channelCount} ch")
        onReady()
        val rate = r.sampleRate
        reader = Thread {
            val buf = ShortArray(rate / 10) // 100 ms
            var loudRun = 0
            var dropLogged = false
            while (!done && !stopping) {
                val n = try { r.read(buf, 0, buf.size) } catch (_: Exception) { -1 }
                if (n < 0) { main.post { if (!done && !stopping) { if (segments > 0 || lastText.isNotBlank()) stop() else fail("microphone read error $n") } }; break }
                if (n == 0) continue
                val lvl = Pcm.level(buf, n)
                // speech-level sound counts as voice even when the partial text doesn't change (quiet or
                // non-Bangla speech), so the quiet timeout doesn't cut the user off mid-sentence (V19)
                if (lvl > 0.30f) { if (++loudRun >= 3) lastVoiceAt = SystemClock.elapsedRealtime() } else loudRun = 0
                main.post { if (!done) onLevel(lvl) }
                val chunk = Pcm.resample(buf, n, rate)
                // bound the decode queue at ~5 s of audio: past that the decoder is hopelessly behind and
                // dropping chunks keeps ✓ responsive instead of queueing minutes of PCM (V8)
                if (queued.incrementAndGet() <= 50) {
                    TinyEngine.worker().post { try { push(chunk) } finally { queued.decrementAndGet() } }
                } else {
                    queued.decrementAndGet()
                    if (!dropLogged) { dropLogged = true; Log.w("MatraKiAsr", "decoder behind, dropping audio chunks") }
                }
                val now = SystemClock.elapsedRealtime()
                if (now - started > maxMs) { main.post { stop() }; break }
                if (now - lastVoiceAt > quietMs + 800 && (continuous || segments > 0 || lastText.isNotBlank() || now - started > 6000)) {
                    main.post { if (!done && !stopping) stop() }; break
                }
            }
        }.apply { name = "matraki-asr-mic"; priority = Thread.MAX_PRIORITY }
        reader?.start()
    }

    private fun record(): AudioRecord? {
        for (rate in intArrayOf(16000, 48000, 44100)) {
            val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) continue
            val r = try { AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 2, rate / 2 * 2)) } catch (_: IllegalArgumentException) { null }
            if (r != null && r.state == AudioRecord.STATE_INITIALIZED) { this.rate = r.sampleRate; return r }
            r?.release()
        }
        return null
    }

    /** Worker thread. */
    private fun push(chunk: ShortArray) {
        val s = session; if (s == 0L || done) return
        try {
            handle(TinyAsrNative.text(TinyAsrNative.nativePush(s, chunk, chunk.size)))
        } catch (_: Throwable) {
            // a native throw must fail the session (fallback), not kill the process; while stopping, finish/end still runs
            main.post { if (!done && !stopping) fail("native push failed") }
        }
    }

    /** Worker thread: events → main thread. */
    private fun handle(json: String) {
        val evs = AsrEvents.parse(json)
        if (evs.isEmpty()) return
        main.post {
            if (done) return@post
            for (e in evs) when (e.type) {
                // "replace" (paragraph-formatted final text from nativeFinish) is deliberately not applied: the
                // keyboard API has no replace callback, and sending it as another segment would duplicate the
                // sentences already committed. Raw per-sentence commits are kept; paragraph formatting is lost
                // until the IME grows a replace path and the native replace semantics are confirmed (V18).
                "commit" -> if (e.text.isNotBlank()) { segments++; lastText = ""; lastVoiceAt = SystemClock.elapsedRealtime(); onSegment(listOf(e.text.trim()), null)
                    if (!continuous && !stopping) stop() }
                "partial" -> { val t = AsrEvents.join(e.text, e.tail).trim(); if (t != lastText) { if (t.isNotEmpty()) lastVoiceAt = SystemClock.elapsedRealtime(); lastText = t; onPartial(t) } }
            }
        }
    }

    /** ✓: stop recording, finish the recognizer (the last words become final), then end. */
    fun stop() {
        if (done || stopping) return
        stopping = true
        releaseMic()
        TinyEngine.worker().post {
            val s = session
            if (s != 0L) {
                // a native throw here keeps the partial text (end() below) instead of crashing (V21)
                runCatching { handle(TinyAsrNative.text(TinyAsrNative.nativeFinish(s))) }
                    .onFailure { Log.w("MatraKiAsr", "native finish failed: $it") }
            }
            main.post { end() }
        }
        // load + queued decode + finish get 15 s; after that end() keeps the partial text (V8). A late
        // nativeFinish result is then ignored (done), and freeing the session queues behind it on the worker.
        main.postDelayed(finishWatchdog, 15_000)
    }

    fun cancel() {
        if (done) return
        done = true; main.removeCallbacksAndMessages(null); releaseMic(); freeSession()
    }

    private fun releaseMic() {
        val r = rec ?: return
        rec = null
        runCatching { r.stop() }; runCatching { r.release() }
    }

    private fun freeSession() {
        TinyEngine.worker().post {
            val s = session; session = 0
            if (s != 0L) runCatching { TinyAsrNative.nativeSessionFree(s) }
            TinyEngine.sessionEnded()
        }
    }

    private fun end() {
        if (done) return
        main.removeCallbacks(finishWatchdog)
        // a sentence the recognizer never made final (cut off at ✓) is kept
        if (lastText.isNotBlank()) { segments++; val t = lastText; lastText = ""; onSegment(listOf(t), null) }
        done = true; releaseMic(); freeSession() // releaseMic here too: ✓ during model load must not leak the recorder (V1)
        onEnd(segments > 0)
    }

    private fun fail(why: String) {
        if (done) return
        main.removeCallbacks(finishWatchdog)
        Log.w("MatraKiAsr", "voice failed: $why")
        done = true; releaseMic(); freeSession()
        onUnavailable(why)
    }
}

/**
 * Debug self-test for CI (android-smoke.yml): does nothing unless the system property debug.matraki.asrtest is 1
 * (adb shell setprop; apps can't set it). Then it downloads the model like Settings does, transcribes
 * <external files>/asrtest.wav (16 kHz mono 16-bit, pushed by adb) in 100 ms chunks like the keyboard, checks that the
 * microphone opens at 16 kHz, and writes the result to <external files>/asrtest.txt and logcat (tag MatraKiAsr).
 */
class AsrSelfTestActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val on = runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java, String::class.java).invoke(null, "debug.matraki.asrtest", "0") as String
        }.getOrDefault("0") == "1"
        if (!on || savedInstanceState != null) { finish(); return }
        val app = applicationContext
        val out = File(getExternalFilesDir(null), "asrtest.txt")
        Thread { val r = runCatching { run(app) }.getOrElse { "ASRTEST error ${it}" }; runCatching { out.writeText(r + "\n") }; Log.i("MatraKiAsr", "ASRTEST done"); runOnUiThread { finish() } }.start()
    }

    private fun log(sb: StringBuilder, s: String) { Log.i("MatraKiAsr", s); sb.append(s).append('\n') }

    private fun run(ctx: Context): String {
        val sb = StringBuilder()
        log(sb, "ASRTEST native=${TinyAsrNative.available} abi=${android.os.Build.SUPPORTED_ABIS.joinToString()}")
        if (!TinyAsrNative.available) return sb.append("ASRTEST FAIL native library").toString()
        if (!TinyModel.ready(ctx)) {
            val t0 = SystemClock.elapsedRealtime()
            var lastPct = -1
            val r = TinyModel.downloadAll(ctx) { d, t -> val p = (d * 100 / t).toInt(); if (p / 10 != lastPct / 10) { lastPct = p; Log.i("MatraKiAsr", "ASRTEST download $p%") } }
            log(sb, "ASRTEST download $r in ${SystemClock.elapsedRealtime() - t0} ms")
            if (r != TinyModel.Result.OK) return sb.append("ASRTEST FAIL download").toString()
        } else log(sb, "ASRTEST model already present")
        log(sb, "ASRTEST ready=${TinyModel.ready(ctx)} files=${TinyModel.dir(ctx).listFiles()?.joinToString { it.name + ":" + it.length() }}")
        // microphone (the emulator's is silent; this checks it opens at 16 kHz)
        runCatching {
            val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 2, 16000))
            val ok = r.state == AudioRecord.STATE_INITIALIZED
            var n = 0
            if (ok) { r.startRecording(); val b = ShortArray(1600); repeat(10) { n += maxOf(0, r.read(b, 0, b.size)) }; r.stop() }
            log(sb, "ASRTEST mic init=$ok rate=${r.sampleRate} ch=${r.channelCount} read=$n")
            r.release()
        }.onFailure { log(sb, "ASRTEST mic error $it") }
        // adb pushes the test recording after this activity created its external files folder
        val cands = listOf(File(getExternalFilesDir(null), "asrtest.wav"), File("/data/local/tmp/asrtest.wav"))
        var wavF: File? = null
        for (i in 0 until 60) { wavF = cands.firstOrNull { it.canRead() && it.length() > 44 }; if (wavF != null) break; Thread.sleep(1000) }
        if (wavF == null) return sb.append("ASRTEST FAIL no asrtest.wav").toString()
        Thread.sleep(1000) // let a push still being written finish
        val w = Pcm.readWav(wavF.readBytes()) ?: return sb.append("ASRTEST FAIL bad wav").toString()
        log(sb, "ASRTEST wav rate=${w.rate} ch=${w.channels} bits=${w.bits} samples=${w.pcm.size}")
        val pcm = Pcm.to16k(w)
        val h = TinyEngine.worker()
        val res = java.util.concurrent.LinkedBlockingQueue<String>()
        h.post {
            val text = StringBuilder(); var partials = 0
            val t0 = SystemClock.elapsedRealtime()
            val m = TinyEngine.modelsOnWorker(ctx)
            val t1 = SystemClock.elapsedRealtime()
            if (m == 0L) { res.put("ASRTEST FAIL load ${TinyEngine.lastError}"); return@post }
            val s = TinyAsrNative.nativeSessionNew(m, TinyModel.LANG, 0, 0)
            if (s == 0L) { res.put("ASRTEST FAIL session ${TinyAsrNative.lastError()}"); return@post }
            var i = 0
            fun take(json: String) { for (e in AsrEvents.parse(json)) { if (e.type == "commit") text.append(if (text.isEmpty()) "" else " ").append(e.text); if (e.type == "partial") partials++ } }
            while (i < pcm.size) { val n = minOf(1600, pcm.size - i); take(TinyAsrNative.text(TinyAsrNative.nativePush(s, pcm.copyOfRange(i, i + n), n))); i += n }
            take(TinyAsrNative.text(TinyAsrNative.nativeFinish(s)))
            TinyAsrNative.nativeSessionFree(s)
            val t2 = SystemClock.elapsedRealtime()
            val secs = pcm.size / 16000.0
            res.put("ASRTEST load ${t1 - t0} ms, decode ${t2 - t1} ms for ${"%.1f".format(secs)} s audio (RTF ${"%.2f".format((t2 - t1) / 1000.0 / secs)}), partials $partials\nASRTEST TEXT $text")
        }
        val r = res.poll(10, java.util.concurrent.TimeUnit.MINUTES) ?: "ASRTEST FAIL timeout"
        log(sb, r)
        val bangla = r.substringAfter("ASRTEST TEXT ", "").count { it in '\u0980'..'\u09FF' }
        log(sb, if (bangla >= 10) "ASRTEST PASS" else "ASRTEST FAIL no bangla text")
        TinyEngine.unload()
        return sb.toString()
    }
}
