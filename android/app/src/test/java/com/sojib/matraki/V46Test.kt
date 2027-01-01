package com.sojib.matraki

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

/**
 * v4.6 offline voice (tinyasr): engine choice, tinyasr's events, WAV/PCM helpers, the model download (a local HTTP
 * server: size + SHA-256 checks, resume with Range, damaged files deleted), settings default, and the CI self-test
 * staying inert without its debug property. The native library itself is checked on the build host
 * (android/asr example) and on the emulator (android-smoke.yml).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V46Test {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private var server: MiniHttp? = null
    private val savedParts = TinyModel.PARTS

    @After fun tearDown() { server?.close(); TinyModel.PARTS = savedParts; TinyModel.dir(ctx).deleteRecursively() }

    // ------------------------------------------------------------------ engine choice
    @Test fun choice() {
        val P = AsrChoice.Pick.TINY; val PH = AsrChoice.Pick.PHONE; val NM = AsrChoice.Pick.NEED_MODEL; val NO = AsrChoice.Pick.NONE
        // auto: tinyasr once the model is there, else the phone
        assertEquals(P, AsrChoice.pick("auto", true, true, true, false, false))
        assertEquals(PH, AsrChoice.pick("auto", true, false, true, false, false))
        // English never goes to tinyasr (Bangla model only)
        assertEquals(PH, AsrChoice.pick("auto", false, true, true, false, false))
        assertEquals(PH, AsrChoice.pick("tiny", false, true, true, false, false))
        // forced offline: model first
        assertEquals(NM, AsrChoice.pick("tiny", true, false, true, false, false))
        assertEquals(P, AsrChoice.pick("tiny", true, true, true, false, false))
        // online (Google): as before, unless private mode has no phone on-device recognizer
        assertEquals(PH, AsrChoice.pick("google", true, true, true, false, false))
        assertEquals(P, AsrChoice.pick("google", true, true, true, true, false))
        assertEquals(NO, AsrChoice.pick("google", true, false, true, true, false))
        assertEquals(PH, AsrChoice.pick("google", true, false, true, true, true))
        // private mode: tinyasr allowed (nothing leaves the phone)
        assertEquals(P, AsrChoice.pick("auto", true, true, true, true, false))
        assertEquals(NM, AsrChoice.pick("auto", true, false, true, true, false))
        assertEquals(PH, AsrChoice.pick("auto", true, false, true, true, true))
        assertEquals(NO, AsrChoice.pick("auto", false, true, true, true, false))
        // no native library for this CPU: never tinyasr
        assertEquals(PH, AsrChoice.pick("tiny", true, true, false, false, false))
    }

    @Test fun prefsDefaultAuto() {
        val p = Prefs(ctx)
        assertEquals("auto", p.voiceAsr)
        p.voiceAsr = "tiny"; assertEquals("tiny", p.voiceAsr)
        p.sp.edit().putString("voice_asr", "weird").apply(); assertEquals("auto", p.voiceAsr)
        p.voiceAsr = "auto"
    }

    @Test fun nativeAbsentOnJvm() {
        assertFalse(TinyAsrNative.available)
        assertFalse(TinyModel.ready(ctx))
    }

    // ------------------------------------------------------------------ events
    @Test fun events() {
        val j = """[{"type":"partial","open":[{"text":"আমি","start":0.1,"end":0.4}],"tail":[{"text":"ভাত","start":0.5,"end":0.8},{"text":"খাই","start":0.8,"end":1.0}]},
            {"type":"commit","words":[{"text":"আমি","start":0,"end":0.4},{"text":"ভাত","start":0.5,"end":0.8},{"text":"খাই।","start":0.8,"end":1.0}]},
            {"type":"eou","at":1.2,"p":0.93},{"type":"commit","words":[{"text":"中","start":0,"end":0.1},{"text":"文","start":0.1,"end":0.2,"join":true}]},
            {"type":"replace","words":[{"text":"এক","start":0,"end":1},{"text":"\n\n","start":1,"end":1},{"text":"দুই","start":1,"end":2}]}]"""
        val e = AsrEvents.parse(j)
        assertEquals(listOf("partial", "commit", "eou", "commit", "replace"), e.map { it.type })
        assertEquals("আমি", e[0].text); assertEquals("ভাত খাই", e[0].tail)
        assertEquals("আমি ভাত খাই", AsrEvents.join(e[0].text, e[0].tail))
        assertEquals("আমি ভাত খাই।", e[1].text)
        assertEquals(0.93f, e[2].p, 1e-4f)
        assertEquals("中文", e[3].text)
        assertEquals("এক\n\nদুই", e[4].text)
        assertTrue(AsrEvents.parse("").isEmpty()); assertTrue(AsrEvents.parse("not json").isEmpty()); assertTrue(AsrEvents.parse("[]").isEmpty())
        assertEquals("a", AsrEvents.join("a", "")); assertEquals("b", AsrEvents.join("", "b"))
    }

    // ------------------------------------------------------------------ WAV / PCM
    private fun wav(rate: Int, ch: Int, bits: Int, samples: ShortArray): ByteArray {
        val data = samples.size * 2
        val b = java.nio.ByteBuffer.allocate(44 + 12 + data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + 12 + data).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(ch.toShort()).putInt(rate).putInt(rate * ch * bits / 8).putShort((ch * bits / 8).toShort()).putShort(bits.toShort())
        b.put("LIST".toByteArray()).putInt(4).put("INFO".toByteArray()) // an extra chunk before data
        b.put("data".toByteArray()).putInt(data)
        for (s in samples) b.putShort(s)
        return b.array()
    }

    @Test fun wavHeader() {
        val x = ShortArray(1600) { (it * 7).toShort() }
        val w = Pcm.readWav(wav(16000, 1, 16, x))!!
        assertEquals(16000, w.rate); assertEquals(1, w.channels); assertEquals(16, w.bits)
        assertArrayEquals(x, w.pcm)
        assertArrayEquals(x, Pcm.to16k(w))
        // stereo 48 kHz → mono 16 kHz, a third of the frames
        val st = ShortArray(4800 * 2) { if (it % 2 == 0) 1000 else -1000 }
        val w2 = Pcm.readWav(wav(48000, 2, 16, st))!!
        val m = Pcm.to16k(w2)
        assertEquals(1600, m.size); assertTrue(m.all { it.toInt() == 1000 })
        assertNull(Pcm.readWav(ByteArray(10)))
        assertNull(Pcm.readWav(wav(16000, 1, 8, ShortArray(10)).also { it[34] = 8 }))
        // the test recording shipped with the repo (android/asr/testdata) is 16 kHz mono 16-bit
        val f = listOf(File("../asr/testdata/asrtest.wav"), File("asr/testdata/asrtest.wav")).firstOrNull { it.exists() }
        if (f != null) { val t = Pcm.readWav(f.readBytes())!!; assertEquals(16000, t.rate); assertEquals(1, t.channels); assertTrue(t.pcm.size > 16000 * 5) }
    }

    @Test fun resampleAndLevel() {
        val x = ShortArray(4410) { 500 }
        assertEquals(1600, Pcm.resample(x, 4410, 44100).size)
        assertEquals(100, Pcm.resample(x, 100, 16000).size)
        assertEquals(0f, Pcm.level(ShortArray(1600), 1600), 0f)
        assertTrue(Pcm.level(ShortArray(1600) { if (it % 2 == 0) 8000 else -8000 }, 1600) > 0.5f)
        assertEquals(0f, Pcm.level(ShortArray(0), 0), 0f)
    }

    // ------------------------------------------------------------------ model download
    private fun sha(b: ByteArray) = TinyModel.hex(MessageDigest.getInstance("SHA-256").digest(b))
    private fun gz(b: ByteArray) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()

    /** A tiny HTTP/1.1 server on 127.0.0.1 (the JDK's com.sun.net.httpserver is not on the unit-test classpath). */
    class MiniHttp(val routes: Map<String, (String?) -> Triple<Int, Map<String, String>, ByteArray>>) : AutoCloseable {
        private val ss = ServerSocket(0, 16, java.net.InetAddress.getByName("127.0.0.1"))
        val port get() = ss.localPort
        init {
            Thread {
                while (!ss.isClosed) {
                    val c = try { ss.accept() } catch (_: Exception) { break }
                    Thread {
                        c.use { sock ->
                            val r = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                            val line = r.readLine() ?: return@use
                            var range: String? = null
                            while (true) { val h = r.readLine() ?: break; if (h.isEmpty()) break; if (h.lowercase().startsWith("range:")) range = h.substringAfter(':').trim() }
                            val path = line.split(' ')[1]
                            val (code, headers, body) = routes[path]?.invoke(range) ?: Triple(404, emptyMap(), ByteArray(0))
                            val o = sock.getOutputStream()
                            val sb = StringBuilder("HTTP/1.1 $code X\r\nContent-Length: ${body.size}\r\nConnection: close\r\n")
                            headers.forEach { (k, v) -> sb.append("$k: $v\r\n") }
                            sb.append("\r\n")
                            o.write(sb.toString().toByteArray(Charsets.ISO_8859_1)); o.write(body); o.flush()
                        }
                    }.start()
                }
            }.apply { isDaemon = true }.start()
        }
        override fun close() { ss.close() }
    }

    /** Serves /a.gz and /b.gz (b through a redirect); honours Range; [corrupt] flips a byte of b. Returns the parts. */
    private fun serve(corrupt: Boolean = false, hits: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())): List<TinyModel.Part> {
        val a = ByteArray(3000) { (it % 251).toByte() }; val b = ByteArray(200_000) { ((it * 31) % 256).toByte() }
        val ga = gz(a); val gb = gz(b)
        fun route(path: String, body: ByteArray): (String?) -> Triple<Int, Map<String, String>, ByteArray> = { range ->
            hits.add("$path ${range ?: "-"}")
            val send = if (corrupt && path == "/b.gz") body.copyOf().also { x -> x[x.size / 2] = (x[x.size / 2] + 1).toByte() } else body
            if (range != null) {
                val from = range.removePrefix("bytes=").removeSuffix("-").toInt()
                Triple(206, mapOf("Content-Range" to "bytes $from-${send.size - 1}/${send.size}"), send.copyOfRange(from, send.size))
            } else Triple(200, emptyMap(), send)
        }
        val s = MiniHttp(mapOf("/a.gz" to route("/a.gz", ga), "/b.gz" to route("/b.gz", gb),
            "/moved" to { _: String? -> Triple(302, mapOf("Location" to "/b.gz"), ByteArray(0)) }))
        server = s
        val base = "http://127.0.0.1:${s.port}"
        return listOf(TinyModel.Part("a.bin", "a.gz", ga.size.toLong(), sha(ga), a.size.toLong(), sha(a), "$base/a.gz"),
            TinyModel.Part("b.bin", "b.gz", gb.size.toLong(), sha(gb), b.size.toLong(), sha(b), "$base/moved"))
    }

    @Test fun downloadChecksAndResumes() {
        val hits: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())
        val parts = serve(hits = hits); TinyModel.PARTS = parts
        val d = TinyModel.dir(ctx); d.deleteRecursively(); d.mkdirs()
        // half of b.gz is already there from a cut download: it is resumed with a Range request
        val full = java.net.URL(parts[1].url).openStream().use { it.readBytes() }; hits.clear()
        File(d, "b.gz.part").writeBytes(full.copyOf(full.size / 2))
        val prog = ArrayList<Long>()
        assertEquals(TinyModel.Result.OK, TinyModel.downloadAll(ctx) { done, _ -> prog.add(done) })
        assertTrue(TinyModel.ready(ctx))
        assertTrue(hits.any { it.startsWith("/b.gz bytes=${full.size / 2}-") })
        assertEquals(parts.sumOf { it.gzSize }, prog.last())
        assertFalse(File(d, "b.gz.part").exists())
        assertEquals(parts[1].size, File(d, "b.bin").length())
        // a second run finds everything in place
        hits.clear(); assertEquals(TinyModel.Result.OK, TinyModel.downloadAll(ctx)); assertTrue(hits.isEmpty())
        // «মডেল মুছুন»
        TinyModel.remove(ctx); assertFalse(TinyModel.ready(ctx)); assertFalse(File(d, "b.bin").exists())
    }

    @Test fun damagedDownloadIsDeleted() {
        TinyModel.PARTS = serve(corrupt = true)
        TinyModel.dir(ctx).deleteRecursively()
        assertEquals(TinyModel.Result.BAD_SHA, TinyModel.downloadAll(ctx))
        assertFalse(TinyModel.ready(ctx))
        assertFalse(File(TinyModel.dir(ctx), "b.gz.part").exists())
        assertFalse(File(TinyModel.dir(ctx), "b.bin").exists())
    }

    @Test fun unpackChecksUnpackedHash() {
        val raw = "মাত্রা-কী".repeat(500).toByteArray()
        val g = File(ctx.cacheDir, "x.gz").apply { writeBytes(gz(raw)) }
        val out = File(ctx.cacheDir, "x.bin")
        val ok = TinyModel.Part("x.bin", "x.gz", g.length(), "", raw.size.toLong(), sha(raw))
        assertEquals(TinyModel.Result.OK, TinyModel.unpack(g, out, ok)); assertArrayEquals(raw, out.readBytes())
        g.writeBytes(gz(raw)); out.delete()
        val bad = TinyModel.Part("x.bin", "x.gz", g.length(), "", raw.size.toLong(), "0".repeat(64))
        assertEquals(TinyModel.Result.BAD_SHA, TinyModel.unpack(g, out, bad)); assertFalse(out.exists()); assertFalse(g.exists())
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", TinyModel.sha256("abc".byteInputStream()))
    }

    @Test fun pinnedModelIsTheBanglaOne() {
        assertEquals(listOf("silero_vad.onnx", "bn.tzf"), savedParts.map { it.name })
        assertTrue(savedParts.all { it.url.startsWith("https://huggingface.co/TelegramMessenger/TinyASR/resolve/${TinyModel.REV}/models/") && it.gzSha.length == 64 && it.sha.length == 64 })
        assertEquals(37_771_243L, savedParts.sumOf { it.gzSize })
        for (r in TinyModel.Result.values()) { assertTrue(TinyModel.resultText(r, false).isNotBlank()); assertTrue(TinyModel.resultText(r, true).isNotBlank()) }
    }

    // ------------------------------------------------------------------ CI self-test is inert on users' phones
    @Test fun selfTestNeedsDebugProperty() {
        val a = Robolectric.buildActivity(AsrSelfTestActivity::class.java).setup().get()
        assertTrue(a.isFinishing)
        assertFalse(File(a.getExternalFilesDir(null), "asrtest.txt").exists())
    }
}
