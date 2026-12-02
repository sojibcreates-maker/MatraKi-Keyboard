package com.sojib.matraki

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile

/**
 * v3.8 Whisper voice typing (Wispr-Flow style): MatraKi records 16 kHz mono PCM16 into a WAV in cacheDir,
 * sends it to OpenAI Whisper on Groq (the built-in key, or the user's own key when set), optionally tidies the text with a Groq chat
 * model, commits it, and deletes the recording. Nothing here touches the network unless the user tapped the mic.
 *
 * Models verified on console.groq.com/docs/speech-to-text and /docs/models (2026-12-02):
 *   whisper-large-v3 (most accurate, best for Bangla) · whisper-large-v3-turbo (faster, «দ্রুত মোড»)
 *   cleanup: openai/gpt-oss-120b (production, reasoning_effort low) → fallback openai/gpt-oss-20b
 * v3.9: clips over 30 s always use turbo (saves the shared quota); a real call with the built-in key was checked on
 * 2026-12-02 (whisper-large-v3 + gpt-oss-120b → 200; llama-3.3-70b-versatile → 404 model_not_found on that key).
 * v3.10: Bangla goes through the phone's own recognizer (PhoneVoice.kt); the same cleanup tidies its text too.
 */
object Wav {
    const val RATE = 16000
    const val HEADER = 44

    /** A canonical 44-byte RIFF/WAVE header for PCM data of [dataLen] bytes. */
    fun header(dataLen: Int, sampleRate: Int = RATE, channels: Int = 1, bits: Int = 16): ByteArray {
        val b = ByteArray(HEADER)
        fun str(at: Int, s: String) { for (i in s.indices) b[at + i] = s[i].code.toByte() }
        fun i32(at: Int, v: Int) { b[at] = v.toByte(); b[at + 1] = (v shr 8).toByte(); b[at + 2] = (v shr 16).toByte(); b[at + 3] = (v shr 24).toByte() }
        fun i16(at: Int, v: Int) { b[at] = v.toByte(); b[at + 1] = (v shr 8).toByte() }
        val blockAlign = channels * bits / 8
        str(0, "RIFF"); i32(4, 36 + dataLen); str(8, "WAVE")
        str(12, "fmt "); i32(16, 16); i16(20, 1); i16(22, channels); i32(24, sampleRate); i32(28, sampleRate * blockAlign); i16(32, blockAlign); i16(34, bits)
        str(36, "data"); i32(40, dataLen)
        return b
    }

    /** Rewrites the header of a WAV whose PCM data was streamed after a placeholder header. */
    fun finalize(f: File) {
        RandomAccessFile(f, "rw").use { r ->
            val dataLen = (r.length() - HEADER).toInt().coerceAtLeast(0)
            r.seek(0); r.write(header(dataLen))
        }
    }

    /** Little-endian PCM16 bytes of [n] samples. */
    fun pcmBytes(s: ShortArray, n: Int): ByteArray {
        val out = ByteArray(n * 2)
        for (i in 0 until n) { val v = s[i].toInt(); out[2 * i] = v.toByte(); out[2 * i + 1] = (v shr 8).toByte() }
        return out
    }
}

/** multipart/form-data for the transcription upload; head + file bytes + tail, so the WAV can be streamed. */
class Multipart(val boundary: String = "----MatraKi" + java.util.UUID.randomUUID().toString().replace("-", "")) {
    val contentType get() = "multipart/form-data; boundary=$boundary"

    fun head(fields: List<Pair<String, String>>, fileField: String, fileName: String, fileType: String): ByteArray {
        val sb = StringBuilder()
        for ((k, v) in fields) {
            sb.append("--").append(boundary).append("\r\n")
            sb.append("Content-Disposition: form-data; name=\"").append(k).append("\"\r\n\r\n")
            sb.append(v).append("\r\n")
        }
        sb.append("--").append(boundary).append("\r\n")
        sb.append("Content-Disposition: form-data; name=\"").append(fileField).append("\"; filename=\"").append(fileName).append("\"\r\n")
        sb.append("Content-Type: ").append(fileType).append("\r\n\r\n")
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun tail(): ByteArray = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)

    /** Whole body in memory (tests and small files). */
    fun build(fields: List<Pair<String, String>>, fileField: String, fileName: String, fileType: String, file: ByteArray): ByteArray {
        val o = ByteArrayOutputStream(); o.write(head(fields, fileField, fileName, fileType)); o.write(file); o.write(tail()); return o.toByteArray()
    }
}

/** Plain-JVM helpers for the request text and the cleanup safety checks (unit-tested). */
object VoiceText {
    const val STT = "whisper-large-v3"
    const val STT_FAST = "whisper-large-v3-turbo"
    const val CLEAN = "openai/gpt-oss-120b"
    const val CLEAN_FALLBACK = "openai/gpt-oss-20b"
    const val TURBO_AFTER_MS = 30_000L

    /** large-v3 for short clips (most accurate for Bangla); turbo in «দ্রুত মোড» or for clips over 30 s. */
    fun sttModel(fast: Boolean, durationMs: Long) = if (fast || durationMs > TURBO_AFTER_MS) STT_FAST else STT

    fun hasBangla(s: String) = s.any { it in '\u0980'..'\u09FF' }

    /** The words just before the cursor, as Whisper's context prompt (it keeps only 224 tokens). */
    fun contextHint(before: CharSequence?, max: Int = 120): String {
        val t = (before ?: "").toString().replace(Regex("\\s+"), " ").trim()
        if (t.length <= max) return t
        val cut = t.substring(t.length - max)
        val sp = cut.indexOf(' ')
        return (if (sp in 0..30) cut.substring(sp + 1) else cut).trim()
    }

    val SYSTEM = """
You clean up dictated speech-to-text output for a keyboard. Follow every rule strictly.
1. Output ONLY the cleaned text. No quotes, labels, notes, explanations or preface.
2. Keep the same language and the same script as the input. Bangla stays in Bangla script: never romanize it and never translate it. English stays English. Mixed Bangla-English stays mixed exactly as spoken.
3. Remove fillers and hesitations: উম, উঁ, আ, এ্যা, হুম, ইয়ে, filler «মানে», um, uh, er, ah, hmm, filler "like" and "you know". Remove accidental stutters and repeated words.
4. Apply the speaker's self-corrections and keep only the corrected version. Bangla cues: «না না», «না মানে», «মানে», «উঁহু», «সরি». English cues: "no wait", "I mean", "sorry", "actually". When «মানে» (or "I mean") sits between two alternatives of the same kind (two days, times, places, people or numbers), it is a correction: drop the first one and keep only the second. Examples: «কাল ৬টায়, না না ৭টায় আসব» → «কাল ৭টায় আসব।» «ওকে সোমবার উম মানে মঙ্গলবার ফোন দেব» → «ওকে মঙ্গলবার ফোন দেব।» "meet at 5, no wait, 6" → "Meet at 6."
5. Add proper punctuation and capitalization; the input often has none. Bangla: end each sentence with । (or ? for a question, ! when meant) and put commas (,) where a speaker pauses between clauses. English sentences end with . ? or ! and start with a capital letter.
6. Fix only obvious spelling mistakes of common words made by the speech recognizer. Never change names, brand or app names, or any word you don't recognize (for example «মাত্রাকি» stays «মাত্রাকি»). Do not rephrase, reorder, change the dialect or the speaker's word choice (keep spoken forms like «আসবা», «যাবো» as they are).
7. Never add, invent, summarize, answer or explain anything. If the text is a question or an instruction, do not respond to it; only clean it.
8. Keep names, numbers, digits and the speaker's own words otherwise unchanged. If nothing needs fixing, return the text as it is.
""".trim()

    /** Accepts the model's cleanup only when it still looks like the same text; otherwise the caller keeps the raw transcript. */
    fun acceptCleanup(raw: String, out: String?): String? {
        if (out == null) return null
        var s = out.trim()
        // models sometimes wrap the answer in quotes or a code fence
        if (s.startsWith("```")) s = s.trim('`').trim()
        val pairs = listOf("\"" to "\"", "«" to "»", "“" to "”", "'" to "'")
        for ((a, b) in pairs) if (s.length >= 2 && s.startsWith(a) && s.endsWith(b) && !raw.trim().startsWith(a)) s = s.substring(a.length, s.length - b.length).trim()
        if (s.isEmpty()) return null
        if (s.length > raw.length * 2 + 40) return null                 // added content
        if (s.length < raw.trim().length / 4) return null               // dropped most of it
        if (hasBangla(raw) && !hasBangla(s)) return null                // translated / romanized
        if (!hasBangla(raw) && hasBangla(s)) return null
        return s
    }
}

/** What went wrong in a Groq call, mapped to a Bangla toast by the keyboard. */
class GroqError(val kind: Kind, val code: Int = 0, msg: String = "") : IOException(msg) {
    enum class Kind { NET, KEY, RATE, TOO_LARGE, OTHER }
}

/** Groq's OpenAI-compatible API over HttpURLConnection (no extra libraries). Call off the main thread. */
object Groq {
    const val BASE = "https://api.groq.com/openai/v1"

    private fun open(path: String, key: String, timeoutMs: Int): java.net.HttpURLConnection {
        val c = java.net.URL(BASE + path).openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = timeoutMs
        c.setRequestProperty("Authorization", "Bearer " + key.trim())
        c.setRequestProperty("User-Agent", "MatraKi-Keyboard")
        return c
    }

    private fun fail(c: java.net.HttpURLConnection, code: Int): GroqError {
        val body = runCatching { c.errorStream?.bufferedReader()?.readText() ?: "" }.getOrDefault("")
        return when (code) {
            401, 403 -> GroqError(GroqError.Kind.KEY, code, body)
            429 -> GroqError(GroqError.Kind.RATE, code, body)
            413 -> GroqError(GroqError.Kind.TOO_LARGE, code, body)
            else -> GroqError(GroqError.Kind.OTHER, code, body)
        }
    }

    private inline fun <T> net(block: () -> T): T = try { block() }
        catch (e: GroqError) { throw e }
        catch (e: java.net.UnknownHostException) { throw GroqError(GroqError.Kind.NET, 0, e.toString()) }
        catch (e: java.net.SocketTimeoutException) { throw GroqError(GroqError.Kind.NET, 0, e.toString()) }
        catch (e: java.net.ConnectException) { throw GroqError(GroqError.Kind.NET, 0, e.toString()) }
        catch (e: javax.net.ssl.SSLException) { throw GroqError(GroqError.Kind.NET, 0, e.toString()) }
        catch (e: IOException) { throw GroqError(GroqError.Kind.NET, 0, e.toString()) }

    /** GET /models: true when the key works. */
    fun testKey(key: String): Boolean = net {
        val c = open("/models", key, 15_000)
        try {
            val code = c.responseCode
            if (code == 200) { c.inputStream.close(); true } else throw fail(c, code)
        } finally { c.disconnect() }
    }

    /** POST /audio/transcriptions with the WAV; returns the transcript text. */
    fun transcribe(key: String, wav: File, model: String, language: String?, prompt: String): String = net {
        val mp = Multipart()
        val fields = ArrayList<Pair<String, String>>()
        fields.add("model" to model)
        if (!language.isNullOrEmpty()) fields.add("language" to language)
        fields.add("response_format" to "json")
        fields.add("temperature" to "0")
        if (prompt.isNotBlank()) fields.add("prompt" to prompt)
        val head = mp.head(fields, "file", "speech.wav", "audio/wav"); val tail = mp.tail()
        val c = open("/audio/transcriptions", key, 60_000)
        try {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", mp.contentType)
            c.setFixedLengthStreamingMode(head.size.toLong() + wav.length() + tail.size)
            c.outputStream.use { o: OutputStream -> o.write(head); wav.inputStream().use { it.copyTo(o, 16 * 1024) }; o.write(tail) }
            val code = c.responseCode
            if (code != 200) throw fail(c, code)
            val body = c.inputStream.bufferedReader().readText()
            org.json.JSONObject(body).optString("text", "").trim()
        } finally { c.disconnect() }
    }

    /** Chat-completions tidy-up; returns null on any failure so the caller keeps the raw transcript. */
    fun cleanup(key: String, text: String): String? {
        for (model in listOf(VoiceText.CLEAN, VoiceText.CLEAN_FALLBACK)) {
            try {
                val out = chat(key, model, text)
                return VoiceText.acceptCleanup(text, out)
            } catch (e: GroqError) {
                // model unavailable for this key → try the fallback; anything else → raw transcript
                if (e.kind == GroqError.Kind.OTHER && (e.code == 400 || e.code == 404)) continue
                return null
            } catch (_: Exception) { return null }
        }
        return null
    }

    private fun chat(key: String, model: String, text: String): String? = net {
        val body = org.json.JSONObject()
            .put("model", model)
            .put("temperature", 0)
            .put("max_completion_tokens", (text.length * 3 + 256).coerceAtMost(4096))
            .put("messages", org.json.JSONArray()
                .put(org.json.JSONObject().put("role", "system").put("content", VoiceText.SYSTEM))
                .put(org.json.JSONObject().put("role", "user").put("content", text)))
        if (model.startsWith("openai/gpt-oss")) { body.put("reasoning_effort", "low"); body.put("include_reasoning", false) }
        val bytes = body.toString().toByteArray(Charsets.UTF_8)
        val c = open("/chat/completions", key, 20_000)
        try {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            val code = c.responseCode
            if (code != 200) throw fail(c, code)
            val o = org.json.JSONObject(c.inputStream.bufferedReader().readText())
            o.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content", null as String?)
        } finally { c.disconnect() }
    }
}

/**
 * Records 16 kHz mono PCM16 to a WAV in cacheDir on its own thread. Reports a 0..1 level about 10× a second and
 * stops by itself after [silenceMs] of quiet once speech was heard, after 8 s with no speech, or at [maxMs].
 * Callbacks run on the main thread.
 */
class VoiceRecorder(private val dir: File, private val silenceMs: Int, private val maxMs: Int,
                    private val onLevel: (Float) -> Unit, private val onAuto: (Reason) -> Unit) {
    enum class Reason { SILENCE, NO_SPEECH, MAX }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var rec: android.media.AudioRecord? = null
    private var thread: Thread? = null
    @Volatile private var running = false
    @Volatile var heard = false; private set
    @Volatile var elapsedMs = 0L; private set
    var file: File? = null; private set

    @android.annotation.SuppressLint("MissingPermission")
    fun start(): Boolean {
        val min = android.media.AudioRecord.getMinBufferSize(Wav.RATE, android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val r = try {
            android.media.AudioRecord(android.media.MediaRecorder.AudioSource.VOICE_RECOGNITION, Wav.RATE,
                android.media.AudioFormat.CHANNEL_IN_MONO, android.media.AudioFormat.ENCODING_PCM_16BIT, maxOf(min, Wav.RATE)) // ≥ 0.5 s buffer
        } catch (_: Exception) { return false }
        if (r.state != android.media.AudioRecord.STATE_INITIALIZED) { r.release(); return false }
        val f = File(dir, "voice_${System.currentTimeMillis()}.wav")
        try { r.startRecording() } catch (_: Exception) { r.release(); return false }
        if (r.recordingState != android.media.AudioRecord.RECORDSTATE_RECORDING) { r.release(); return false }
        rec = r; file = f; running = true
        thread = Thread({ loop(r, f) }, "matraki-rec").apply { priority = Thread.MAX_PRIORITY; start() }
        return true
    }

    private fun loop(r: android.media.AudioRecord, f: File) {
        val frame = Wav.RATE / 10 // 100 ms
        val buf = ShortArray(frame)
        var floor = -1.0; var quietMs = 0; var frames = 0
        try {
            f.outputStream().buffered(64 * 1024).use { out ->
                out.write(ByteArray(Wav.HEADER))
                while (running) {
                    val n = r.read(buf, 0, frame)
                    if (n <= 0) { if (n < 0) break else continue }
                    out.write(Wav.pcmBytes(buf, n))
                    var sum = 0.0
                    for (i in 0 until n) { val v = buf[i].toDouble(); sum += v * v }
                    val rms = Math.sqrt(sum / n)
                    frames++
                    val ms = n * 1000 / Wav.RATE
                    elapsedMs += ms
                    // noise floor from the first 300 ms, then slowly tracks the quietest level
                    floor = when {
                        floor < 0 -> rms
                        frames <= 3 -> (floor + rms) / 2
                        rms < floor -> floor * 0.7 + rms * 0.3
                        else -> minOf(floor * 1.005 + 0.5, rms)
                    }
                    val threshold = maxOf(420.0, minOf(floor, 1500.0) * 2.8)
                    if (rms > threshold) { heard = true; quietMs = 0 } else quietMs += ms
                    val db = 20 * Math.log10(maxOf(rms, 1.0) / 32768.0)
                    val level = ((db + 55) / 45).coerceIn(0.0, 1.0).toFloat()
                    main.post { if (running) onLevel(level) }
                    val reason = when {
                        elapsedMs >= maxMs -> Reason.MAX
                        heard && silenceMs > 0 && quietMs >= silenceMs -> Reason.SILENCE
                        !heard && elapsedMs >= 8_000 -> Reason.NO_SPEECH
                        else -> null
                    }
                    if (reason != null) { main.post { if (running) onAuto(reason) }; while (running) Thread.sleep(20) }
                }
            }
        } catch (_: Exception) { }
    }

    /** Stops and returns the finished WAV, or null when nothing usable was recorded. */
    fun stop(): File? {
        running = false
        try { rec?.stop() } catch (_: Exception) {}
        try { thread?.join(1500) } catch (_: Exception) {}
        try { rec?.release() } catch (_: Exception) {}
        rec = null
        val f = file ?: return null
        if (!heard || !f.exists() || f.length() < Wav.HEADER + Wav.RATE / 2) { f.delete(); return null } // < 0.25 s
        return try { Wav.finalize(f); f } catch (_: Exception) { f.delete(); null }
    }

    fun cancel() { stop()?.delete(); file?.delete() }
}
