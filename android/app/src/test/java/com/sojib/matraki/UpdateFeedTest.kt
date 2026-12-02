package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateFeedTest {
    private val sha = "a".repeat(64)
    private val good = """
        {
          "versionCode": 18,
          "versionName": "3.6",
          "apkUrl": "https://github.com/sojibcreates-maker/MatraKi-Keyboard/raw/main/android/release/MatraKi-Keyboard-v3.6.apk",
          "apkMirror": "https://cdn.jsdelivr.net/gh/sojibcreates-maker/MatraKi-Keyboard@main/android/release/MatraKi-Keyboard-v3.6.apk",
          "minSdk": 24,
          "date": "2026-12-02",
          "notes_bn": "অটো আপডেট\nনতুন «আপডেট» পাতা",
          "notes_en": ["Automatic updates", "New Updates page"],
          "sha256": "${sha.uppercase()}",
          "size": 4300000,
          "extra": {"nested": [1, 2.5e3, true, null, "\u09AE"]}
        }
    """.trimIndent()

    @Test fun parsesFeed() {
        val i = UpdateFeed.parse(good)
        assertNotNull(i); i!!
        assertEquals(18, i.versionCode)
        assertEquals("3.6", i.versionName)
        assertEquals(24, i.minSdk)
        assertEquals(sha, i.sha256)
        assertEquals(4300000L, i.size)
        assertTrue(i.apkMirror.startsWith("https://cdn.jsdelivr.net/"))
        assertEquals(listOf("অটো আপডেট", "নতুন «আপডেট» পাতা"), UpdateFeed.noteLines(i.notesBn))
        assertEquals(listOf("Automatic updates", "New Updates page"), UpdateFeed.noteLines(i.notesEn))
    }

    @Test fun rejectsBadFeeds() {
        assertNull(UpdateFeed.parse(""))
        assertNull(UpdateFeed.parse("<html>404</html>"))
        assertNull(UpdateFeed.parse("[1,2]"))
        assertNull(UpdateFeed.parse(good.replace("\"versionCode\": 18,", "")))
        assertNull(UpdateFeed.parse(good.replace("https://github.com", "http://github.com")))
        assertNull(UpdateFeed.parse(good.replace(sha.uppercase(), "1234")))
        assertNull(UpdateFeed.parse(good.replace("4300000", "0")))
        assertNull(UpdateFeed.parse(good + " trailing"))
        assertNull(UpdateFeed.parse("{\"versionCode\": 18,}"))
    }

    @Test fun stringVersionCodeAccepted() {
        assertEquals(19, UpdateFeed.parse(good.replace("\"versionCode\": 18", "\"versionCode\": \"19\""))?.versionCode)
    }

    @Test fun versionComparison() {
        assertTrue(UpdateFeed.isNewer(18, 17))
        assertFalse(UpdateFeed.isNewer(18, 18))
        assertFalse(UpdateFeed.isNewer(17, 18))
        assertTrue(UpdateFeed.isNewer(100, 99))
        val i = UpdateFeed.parse(good)
        assertTrue(UpdateFeed.applies(i, 17, 34))
        assertFalse(UpdateFeed.applies(i, 18, 34))
        assertFalse(UpdateFeed.applies(i, 17, 23))   // below the feed's minSdk
        assertFalse(UpdateFeed.applies(null, 1, 34))
    }

    @Test fun downloadLinkIsTheFeedsApkUrl() {
        val i = UpdateFeed.parse(good)!!
        assertEquals(i.apkUrl, UpdateFeed.downloadUrl(i))
        assertTrue(UpdateFeed.downloadUrl(i).startsWith("https://"))
    }

    @Test fun hex() { assertEquals("00ff10", UpdateFeed.hex(byteArrayOf(0, -1, 16))) }
}
