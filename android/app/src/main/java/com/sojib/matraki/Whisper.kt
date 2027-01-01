package com.sojib.matraki

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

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
1. Output ONLY the cleaned TRANSCRIPT. No quotes, labels, notes, explanations or preface. Never output the CONTEXT, the USER WORDS or the ALTERNATIVES themselves.
2. Keep the meaning and EVERY word the speaker said, except fillers, stutters and the replaced part of a clear self-correction. Never drop, shorten or summarize anything else, even a word at the end that seems redundant: «আজকে সোনার দাম কত টাকা ভরি» → «আজকে সোনার দাম কত টাকা ভরি?», "so I think we should meet" keeps "so I think we should". Keep the same language and script: Bangla stays in Bangla script (never romanize, never translate), English stays English, mixed Bangla-English stays mixed exactly as spoken.
3. Fix obvious mis-recognitions: a word that sounds like the intended word but makes no sense in the sentence. Use the CONTEXT (text already typed before the cursor), the USER WORDS (the speaker's own vocabulary and names: when a word sounds like a USER WORD, write it exactly as the USER WORD, e.g. USER WORDS «সজীব» turns «সজিব» into «সজীব») and the ALTERNATIVES (other hypotheses from the recognizer; pick or merge the words that fit best). Apart from USER WORDS, never change names, brands or words you don't recognize (for example «মাত্রাকি» stays «মাত্রাকি»), the dialect or spoken forms («আসবা», «যাবো» stay).
4. Remove fillers and hesitations: উম, উঁ, আ, আ…, এ্যা, হুম, ইয়ে, um, uh, er, ah, hmm, filler "like" and "you know". Remove stutters and accidentally repeated words.
5. Self-corrections: only when the speaker clearly replaces one value with another of the same kind (day, time, place, person, number), keep only the new one. Cues: «না না», «না মানে», «উঁহু», «সরি», "no wait", "sorry", "I mean". Examples: «কাল ৬টায়, না না ৭টায় আসব» → «কাল ৭টায় আসব।» «ওকে সোমবার উম মানে মঙ্গলবার ফোন দেব» → «ওকে মঙ্গলবার ফোন দেব।» "meet at 5, no wait, 6" → "Meet at 6." "send it by tomorrow I mean by Friday" → "Send it by Friday." When «মানে» explains or rephrases (not two values of the same kind), it is NOT a correction: keep both parts, e.g. «অফিসে যাবো না মানে বাসা থেকে কাজ করবো» → «অফিসে যাবো না, মানে বাসা থেকে কাজ করবো।»
6. Punctuate: the input usually has none. Bangla: end each sentence with । ; a question (with কি, কী, কেন, কোথায়, কখন, কত, কে, কেমন, নাকি, or a questioning tone) ends with ? ; ! when exclaimed; commas (,) at natural pauses between clauses. English: capital letter at the start (and "I"), . ? or ! at the end.
7. Digits: in Bangla sentences write numbers with Bangla digits (০-৯), e.g. «৫টা», «২০২৬». In English sentences keep 0-9 and never insert Bangla words or digits.
8. Never add, invent, answer or explain anything. If the text is a question or an instruction, do not respond to it; only clean it. If nothing needs fixing, return it as it is (with punctuation).
""".trim()

    /** v3.11: what the speaker already typed, their own vocabulary and the recognizer's other hypotheses. */
    class Ctx(val before: String = "", val vocab: List<String> = emptyList(), val alts: List<String> = emptyList())

    /** The user message for the cleanup: optional CONTEXT / USER WORDS / ALTERNATIVES blocks, then the TRANSCRIPT. */
    fun userMessage(text: String, c: Ctx?): String {
        if (c == null) return text
        val sb = StringBuilder()
        val before = contextHint(c.before, 200)
        if (before.isNotEmpty()) sb.append("CONTEXT (already typed, do not repeat): ").append(before).append('\n')
        val v = c.vocab.filter { it.length in 2..30 }.take(40)
        if (v.isNotEmpty()) sb.append("USER WORDS: ").append(v.joinToString(", ")).append('\n')
        val alts = c.alts.map { it.trim() }.filter { it.isNotEmpty() && it != text.trim() }.distinct().take(4)
        if (alts.isNotEmpty()) { sb.append("ALTERNATIVES:\n"); alts.forEachIndexed { i, a -> sb.append(i + 1).append(") ").append(a).append('\n') } }
        if (sb.isEmpty()) return text
        sb.append("TRANSCRIPT: ").append(text)
        return sb.toString()
    }

    /** Whisper's `prompt` (it keeps ~224 tokens): the user's own words first, then the text before the cursor. */
    fun whisperPrompt(before: CharSequence?, vocab: List<String>): String {
        val v = vocab.filter { it.length in 2..30 }.take(25).joinToString(", ")
        val ctx = contextHint(before, 160)
        return listOf(v, ctx).filter { it.isNotEmpty() }.joinToString(". ").take(400)
    }

    private val bnDigit = "০১২৩৪৫৬৭৮৯"
    /** ASCII digits → Bangla digits in Bangla text (not inside Latin words like "MP3" or URLs). */
    fun bnDigits(s: String): String {
        if (!hasBangla(s)) return s
        val out = StringBuilder(s.length)
        for ((i, ch) in s.withIndex()) {
            val latinAround = (i > 0 && s[i - 1].let { it in 'a'..'z' || it in 'A'..'Z' || it == '/' || it == ':' }) ||
                (i + 1 < s.length && s[i + 1].let { it in 'a'..'z' || it in 'A'..'Z' })
            out.append(if (ch in '0'..'9' && !latinAround) bnDigit[ch - '0'] else ch)
        }
        return out.toString()
    }

    /** Accepts the model's cleanup only when it still looks like the same text; otherwise the caller keeps the raw transcript. */
    fun acceptCleanup(raw: String, out: String?, ctx: Ctx? = null): String? {
        if (out == null) return null
        var s = out.trim()
        // a label the model copied from the request
        for (lbl in listOf("TRANSCRIPT:", "Transcript:", "Cleaned:", "Output:")) if (s.startsWith(lbl)) s = s.substring(lbl.length).trim()
        // models sometimes wrap the answer in quotes or a code fence
        if (s.startsWith("```")) s = s.trim('`').trim()
        val pairs = listOf("\"" to "\"", "«" to "»", "“" to "”", "'" to "'")
        for ((a, b) in pairs) if (s.length >= 2 && s.startsWith(a) && s.endsWith(b) && !raw.trim().startsWith(a)) s = s.substring(a.length, s.length - b.length).trim()
        if (s.isEmpty()) return null
        if (s.length > raw.length * 2 + 40) return null                 // added content
        if (s.length < raw.trim().length / 4) return null               // dropped most of it
        if (hasBangla(raw) && !hasBangla(s)) return null                // translated / romanized
        if (!hasBangla(raw) && hasBangla(s)) return null
        // the model repeated the text before the cursor
        val before = ctx?.let { contextHint(it.before, 200) }.orEmpty()
        if (before.length >= 12 && s.contains(before.takeLast(24)) && !raw.contains(before.takeLast(24))) return null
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
        // v3.13: no idle keep-alive socket after a dictation (the network is released as soon as the reply is read)
        c.setRequestProperty("Connection", "close")
        return c
    }

    // v3.13: small LRU of cleanup results (same words → no second request) and a back-off after HTTP 429.
    // The back-off is per API key (keyed by its SHA-256, never the key itself): the built-in key hitting its
    // limit must not block the user's own key, or the other way round.
    private val cleanCache = NetCache<String>(24)
    private val backoffs = LinkedHashMap<String, Backoff>()
    private fun backoffFor(key: String): Backoff = synchronized(backoffs) {
        val h = MessageDigest.getInstance("SHA-256").digest(key.trim().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        backoffs[h] ?: Backoff().also { if (backoffs.size >= 8) backoffs.clear(); backoffs[h] = it }
    }
    /** True while Groq asked us to slow down (HTTP 429) on any key: the caller keeps the phone recognizer's text. */
    val rateLimited get() = synchronized(backoffs) { backoffs.values.any { it.active() } }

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

    /** v3.11: large-v3 when asked for, falling back to turbo if this key can't use it (400/404 model error). */
    fun transcribeBest(key: String, wav: File, model: String, language: String?, prompt: String): String =
        try { transcribe(key, wav, model, language, prompt) }
        catch (e: GroqError) {
            if (model != VoiceText.STT_FAST && e.kind == GroqError.Kind.OTHER && (e.code == 400 || e.code == 404)) transcribe(key, wav, VoiceText.STT_FAST, language, prompt)
            else throw e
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
    fun cleanup(key: String, text: String, ctx: VoiceText.Ctx? = null): String? {
        val backoff = backoffFor(key)
        if (backoff.active()) return null
        val ck = VoiceText.userMessage(text, ctx)
        cleanCache.get(ck)?.let { return it }
        for (model in listOf(VoiceText.CLEAN, VoiceText.CLEAN_FALLBACK)) {
            try {
                val out = chat(key, model, ck, text.length)
                backoff.ok()
                val accepted = VoiceText.acceptCleanup(text, out, ctx)
                if (accepted != null) { cleanCache.put(ck, accepted); return accepted }
                // the primary's output was rejected by the safety check: try the fallback model before giving up
            } catch (e: GroqError) {
                if (e.kind == GroqError.Kind.RATE) { backoff.hit(); return null }
                // model unavailable for this key → try the fallback; anything else → raw transcript
                if (e.kind == GroqError.Kind.OTHER && (e.code == 400 || e.code == 404)) continue
                return null
            } catch (_: Exception) { return null }
        }
        return null
    }

    /** v3.21: POST a ready-made chat-completions body (see [Rewrite.requestJson]); returns the reply's content. */
    fun chatBody(key: String, json: String): String? = net {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val c = open("/chat/completions", key, 25_000)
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

    private fun chat(key: String, model: String, text: String, rawLen: Int = text.length): String? = net {
        val body = org.json.JSONObject()
            .put("model", model)
            .put("temperature", 0)
            .put("max_completion_tokens", (rawLen * 3 + 384).coerceAtMost(4096))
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
        var failed = false
        try {
            f.outputStream().buffered(64 * 1024).use { out ->
                out.write(ByteArray(Wav.HEADER))
                while (running) {
                    val n = r.read(buf, 0, frame)
                    if (n <= 0) { if (n < 0) { failed = true; break } else continue }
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
        } catch (_: Exception) { failed = true }
        // A read/write error (mic taken, storage full…) must not leave the panel listening forever with the
        // mic held: hand over like a normal auto-stop — finish with what was recorded, or «nothing heard».
        // The running check inside the post keeps a ✓/✕ that raced us from being overridden.
        if (failed && running) {
            val reason = if (heard) Reason.SILENCE else Reason.NO_SPEECH
            main.post { if (running) onAuto(reason) }
        }
    }

    /** Stops and returns the finished WAV, or null when nothing usable was recorded. */
    fun stop(): File? {
        running = false
        try { rec?.stop() } catch (_: Exception) {}
        // Release before joining: release is what unblocks a reader stuck in read(). The join is short
        // because stop() runs on the main thread (finish/cancel/onDestroy) — a stuck reader must not ANR;
        // if it is still alive after that, the file is discarded rather than uploaded half-written.
        try { rec?.release() } catch (_: Exception) {}
        rec = null
        val t = thread
        if (t != null) {
            val deadline = android.os.SystemClock.elapsedRealtime() + 1500
            while (t.isAlive && android.os.SystemClock.elapsedRealtime() < deadline) {
                try { t.join(100) } catch (_: Exception) { break }
            }
        }
        val f = file ?: return null
        if (t != null && t.isAlive) { f.delete(); return null }
        thread = null
        if (!heard || !f.exists() || f.length() < Wav.HEADER + Wav.RATE / 2) { f.delete(); return null } // < 0.25 s
        return try { Wav.finalize(f); f } catch (_: Exception) { f.delete(); null }
    }

    fun cancel() { stop()?.delete(); file?.delete() }
}

/** v3.13 tiny thread-safe LRU for network results (translation, voice cleanup). */
class NetCache<V>(private val max: Int) {
    private val m = object : LinkedHashMap<String, V>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, V>?) = size > max
    }
    @Synchronized fun get(k: String): V? = m[k]
    @Synchronized fun put(k: String, v: V) { m[k] = v }
}

/** v3.13 exponential back-off after HTTP 429: 30 s, 60 s, 2 min … up to 10 min; reset by a success. */
class Backoff {
    @Volatile private var until = 0L
    @Volatile private var step = 0
    fun active() = android.os.SystemClock.elapsedRealtime() < until
    fun hit() { step = minOf(step + 1, 5); until = android.os.SystemClock.elapsedRealtime() + 15_000L * (1L shl step) }
    fun ok() { step = 0; until = 0 }
}
