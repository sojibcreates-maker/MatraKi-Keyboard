package com.sojib.matraki

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhisperTest {
    private fun le32(b: ByteArray, at: Int) = (b[at].toInt() and 255) or ((b[at + 1].toInt() and 255) shl 8) or ((b[at + 2].toInt() and 255) shl 16) or ((b[at + 3].toInt() and 255) shl 24)
    private fun le16(b: ByteArray, at: Int) = (b[at].toInt() and 255) or ((b[at + 1].toInt() and 255) shl 8)

    @Test fun wavHeader() {
        val h = Wav.header(32000)
        assertEquals(44, h.size)
        assertEquals("RIFF", String(h, 0, 4, Charsets.US_ASCII))
        assertEquals(36 + 32000, le32(h, 4))
        assertEquals("WAVE", String(h, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(h, 12, 4, Charsets.US_ASCII))
        assertEquals(16, le32(h, 16)); assertEquals(1, le16(h, 20)); assertEquals(1, le16(h, 22))
        assertEquals(16000, le32(h, 24)); assertEquals(32000, le32(h, 28)); assertEquals(2, le16(h, 32)); assertEquals(16, le16(h, 34))
        assertEquals("data", String(h, 36, 4, Charsets.US_ASCII))
        assertEquals(32000, le32(h, 40))
        // byte-for-byte what Python's wave module writes for 1 s of 16 kHz mono PCM16
        val py = intArrayOf(82,73,70,70,36,125,0,0,87,65,86,69,102,109,116,32,16,0,0,0,1,0,1,0,-128,62,0,0,0,125,0,0,2,0,16,0,100,97,116,97,0,125,0,0)
        assertArrayEquals(ByteArray(44) { py[it].toByte() }, h)
    }

    @Test fun wavFinalizeAndPcm() {
        val f = java.io.File.createTempFile("wavtest", ".wav")
        try {
            val s = shortArrayOf(1, -1, 0x1234, -32768)
            f.outputStream().use { it.write(ByteArray(44)); it.write(Wav.pcmBytes(s, 4)) }
            Wav.finalize(f)
            val b = f.readBytes()
            assertEquals(52, b.size); assertEquals(8, le32(b, 40)); assertEquals(44, le32(b, 4))
            assertArrayEquals(byteArrayOf(1, 0, -1, -1, 0x34, 0x12, 0, -128), b.copyOfRange(44, 52))
        } finally { f.delete() }
    }

    @Test fun multipart() {
        val mp = Multipart("BOUND")
        val file = byteArrayOf(0, 1, 2, -1)
        val body = mp.build(listOf("model" to "whisper-large-v3", "language" to "bn", "prompt" to "আমি বাংলায়"), "file", "speech.wav", "audio/wav", file)
        assertEquals("multipart/form-data; boundary=BOUND", mp.contentType)
        val head = "--BOUND\r\nContent-Disposition: form-data; name=\"model\"\r\n\r\nwhisper-large-v3\r\n" +
            "--BOUND\r\nContent-Disposition: form-data; name=\"language\"\r\n\r\nbn\r\n" +
            "--BOUND\r\nContent-Disposition: form-data; name=\"prompt\"\r\n\r\nআমি বাংলায়\r\n" +
            "--BOUND\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n"
        val expect = head.toByteArray(Charsets.UTF_8) + file + "\r\n--BOUND--\r\n".toByteArray(Charsets.UTF_8)
        assertArrayEquals(expect, body)
        // a random boundary never repeats and has no characters that need quoting
        assertTrue(Multipart().boundary.matches(Regex("----MatraKi[0-9a-f]{32}")))
    }

    @Test fun cleanupGuard() {
        assertEquals("কাল ৭টায় আসব।", VoiceText.acceptCleanup("কাল ৬টায় না না ৭টায় আসব", "«কাল ৭টায় আসব।»"))
        assertEquals("Meet at 6.", VoiceText.acceptCleanup("meet at 5 no wait 6", "\"Meet at 6.\""))
        assertNull(VoiceText.acceptCleanup("আমি ভাত খাব", "I will eat rice."))          // translated
        assertNull(VoiceText.acceptCleanup("hello there", "হ্যালো দেয়ার"))             // changed script
        assertNull(VoiceText.acceptCleanup("hi", "Sure! Here is the cleaned text: Hi. Let me know if you need anything else at all."))
        assertNull(VoiceText.acceptCleanup("hello", "  "))
        assertNull(VoiceText.acceptCleanup("hello", null))
    }

    @Test fun contextHint() {
        assertEquals("আমি ভালো আছি", VoiceText.contextHint("  আমি\nভালো   আছি "))
        val long = (1..60).joinToString(" ") { "word$it" }
        val h = VoiceText.contextHint(long)
        assertTrue(h.length <= 120); assertTrue(long.endsWith(h)); assertTrue(h.startsWith("word"))
        assertEquals("", VoiceText.contextHint(null))
    }

    @Test fun sttModelChoice() {
        assertEquals("whisper-large-v3", VoiceText.sttModel(false, 8_000))
        assertEquals("whisper-large-v3", VoiceText.sttModel(false, 30_000))
        assertEquals("whisper-large-v3-turbo", VoiceText.sttModel(false, 30_100))
        assertEquals("whisper-large-v3-turbo", VoiceText.sttModel(true, 5_000))
    }
}
