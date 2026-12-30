package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * v4.0: built-in updater logic and feed, the one-time move to the new signing key, clipboard guard, candidate-bar
 * tap resolution, the Bangla Wikipedia corpus merge, the new light/dark look and the no-faux-bold rule.
 */
class V40Test {
    private val cert = "d76a7101c3fbe0dad741c4b43ae2064d605eff5f0ae2afedd32057edbdd12e00"
    private val oldCert = "cb26030bff0d02d2af884f4fd5f6f470855c757da2370ac91af652fdd22552e0"
    private fun src(n: String) = File("src/main/java/com/sojib/matraki/$n").readText()

    private val feed = """
        { "versionCode": 38, "versionName": "4.0",
          "apkUrl": "https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/tag/android-v4.0",
          "apkMirror": "",
          "apkDirect": "https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/android-v4.0/MatraKi-Keyboard-v4.0.apk",
          "certSha256": "${cert.uppercase()}", "resignedAfter": 37, "minSdk": 24, "date": "2026-12-29",
          "notes_bn": "⚠ একবারের জন্য\nনতুন আপডেটার", "notes_en": "One time only", "sha256": "${"b".repeat(64)}", "size": 15000000 }
    """.trimIndent()

    @Test fun feedV4() {
        val i = UpdateFeed.parse(feed); assertNotNull(i); i!!
        assertEquals(38, i.versionCode); assertEquals(cert, i.certSha256); assertEquals(37, i.resignedAfter)
        assertTrue(i.apkDirect.endsWith("MatraKi-Keyboard-v4.0.apk"))
        // v3.24 opens apkUrl in the browser: it must be the release page (reinstall steps), not the APK
        assertTrue(UpdateFeed.downloadUrl(i).contains("/releases/tag/"))
        assertTrue(UpdateFeed.inApp(i, cert)); assertFalse(UpdateFeed.inApp(i, oldCert))
        // a 3.24 install (old key, code 37) must reinstall; a 4.0 install updates in place
        assertTrue(UpdateFeed.needsReinstall(i, 37, oldCert)); assertTrue(UpdateFeed.needsReinstall(i, 37, ""))
        assertFalse(UpdateFeed.needsReinstall(i, 38, cert)); assertFalse(UpdateFeed.needsReinstall(i, 38, ""))
        assertTrue("debug build signed differently", UpdateFeed.needsReinstall(i, 38, "c".repeat(64)))
        // only GitHub hosts for the in-app download
        for (u in listOf("https://github.com/x", "https://objects.githubusercontent.com/y", "https://release-assets.githubusercontent.com/z")) assertTrue(u, UpdateFeed.isTrustedHost(u))
        for (u in listOf("https://evil.com/github.com", "https://github.com.evil.com/a", "https://cdn.jsdelivr.net/gh/a")) assertFalse(u, UpdateFeed.isTrustedHost(u))
        assertEquals("", UpdateFeed.parse(feed.replace("https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download", "https://evil.com"))!!.apkDirect)
        // an older feed without the new fields still parses (and is not installable in the app)
        val old = UpdateFeed.parse(File("../update.json").readText()); assertNotNull(old)
        assertEquals("MatraKi-4.0-38.apk", UpdateFeed.fileName(i))
    }

    @Test fun updatePlan() {
        assertEquals(0L, UpdatePlan.resumeFrom(0, 100)); assertEquals(40L, UpdatePlan.resumeFrom(40, 100))
        assertEquals(0L, UpdatePlan.resumeFrom(100, 100)); assertEquals(0L, UpdatePlan.resumeFrom(150, 100))
        assertEquals(100L, UpdatePlan.rangeStart("bytes 100-999/1000")); assertEquals(5L, UpdatePlan.rangeStart("bytes 5-9/*"))
        assertEquals(-1L, UpdatePlan.rangeStart(null)); assertEquals(-1L, UpdatePlan.rangeStart("items 1-2/3"))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", UpdatePlan.sha256("".byteInputStream()))
        assertTrue(UpdatePlan.certOk(listOf(cert), cert, cert)); assertTrue(UpdatePlan.certOk(listOf(cert), cert, ""))
        assertFalse(UpdatePlan.certOk(listOf(oldCert), cert, oldCert)); assertFalse(UpdatePlan.certOk(emptyList(), cert, ""))
        assertFalse("installed with another key", UpdatePlan.certOk(listOf(cert), cert, oldCert))
        assertEquals(62, UpdatePlan.percent(62, 100)); assertEquals(0, UpdatePlan.percent(5, 0)); assertEquals(100, UpdatePlan.percent(200, 100))
        assertEquals("conflict", UpdatePlan.statusKey(PackageInstallerStatus.CONFLICT)); assertEquals("aborted", UpdatePlan.statusKey(PackageInstallerStatus.ABORTED))
        for (k in listOf("net", "space", "sha", "cert", "pkg", "old", "host", "conflict", "aborted", "blocked", "install"))
            assertTrue(k, UpdatePlan.errorText(k, false)!!.any { it in '\u0980'..'\u09FF' })
    }

    @Test fun signingAndFlavors() {
        val gradle = File("build.gradle.kts").readText()
        assertTrue((Regex("versionCode = (\\d+)").find(gradle)!!.groupValues[1].toInt()) >= 38); assertTrue(Regex("versionName = \"4\\.").containsMatchIn(gradle))
        assertTrue(gradle.contains(cert)); assertTrue(gradle.contains("create(\"github\")") && gradle.contains("create(\"store\")"))
        // the install permission only in the GitHub build; the main manifest keeps the same 6 permissions
        val gh = File("src/github/AndroidManifest.xml").readText()
        assertTrue(gh.contains("REQUEST_INSTALL_PACKAGES") && gh.contains("UpdateInstallReceiver") && gh.contains("UpdateFileProvider"))
        assertFalse(File("src/main/AndroidManifest.xml").readText().contains("REQUEST_INSTALL_PACKAGES"))
        // no signing key in the repository
        val root = File("..")
        val keys = root.walkTopDown().filter { it.isFile && (it.extension in setOf("jks", "keystore", "p12", "pfx")) && !it.path.contains("/build/") }.toList()
        assertTrue("key files committed: $keys", keys.isEmpty())
        // the v4.0 notes tell v3.24 users what to do in their first 4 lines (the v3.24 notification shows 4)
        val notes = File("../notes/v4.0.json").readText()
        val n = (MiniJson(notes).parse() as Map<*, *>)["notes_bn"] as String
        val first4 = UpdateFeed.noteLines(n).take(4).joinToString(" ")
        assertTrue(first4.contains("আনইনস্টল") && first4.contains("ব্যাকআপ"))
    }

    @Test fun clipGuard() {
        assertTrue(ClipGuard.looksSecret("4111 1111 1111 1111".replace(" ", "")))
        assertTrue(ClipGuard.looksSecret("Xk9#pL2!vQ7%wE4\$tR"))
        for (t in listOf("hello world", "আমার পাসওয়ার্ড", "https://example.com/a?b=C1!", "matraki@gmail.com", "123456", "Bangladesh2026", "4111111111111112"))
            assertFalse(t, ClipGuard.looksSecret(t))
        assertFalse(ClipGuard.sensitive(null))
        val ime = src("MatraKiIME.kt")
        assertTrue(ime.contains("ClipGuard.sensitive(cm?.primaryClipDescription?.extras)"))
        assertTrue(ime.contains("ClipGuard.sensitive(clip.description?.extras)"))
        assertTrue(ime.contains("if (privateOn || privAuto || restricted || passwordField || !prefs.clipHistory) return@OnPrimaryClipChangedListener"))
        assertEquals("android.content.extra.IS_SENSITIVE", ClipGuard.EXTRA_IS_SENSITIVE)
    }

    @Test fun candidateTap() {
        val before = listOf("যাবো", "যাচ্ছি", "যেতে"); val after = listOf("যাবে", "যাবো", "যাব")
        assertEquals(0, CandPick.index(before, 0, "যাবো"))
        assertEquals("strip refreshed under the finger", 1, CandPick.index(after, 0, "যাবো"))
        assertEquals(-1, CandPick.index(after, 1, "যেতে"))
        val ime = src("MatraKiIME.kt")
        assertTrue(ime.contains("{ i, w -> pickCandidate(CandPick.index(candWords, i, w), w) }"))
        assertTrue(src("Panels.kt").contains("downWord[k] = lastWords.getOrNull(k)"))
        // the suggestion worker can't take the keyboard down
        assertTrue(ime.contains("sg = SafeHandler(it.looper, applicationContext)"))
        assertFalse(ime.contains("a.lm!!"))
    }

    @Test fun corpusMerged() {
        val d = WordDict(TestAssets.open, File(System.getProperty("java.io.tmpdir"), "v40_" + System.nanoTime()).apply { mkdirs() },
            "bn_index.bin", "bn_bigrams.bin", false, true, "u.txt", TestAssets.map).also { it.load() }
        assertTrue(d.size > 158_000)
        for (w in listOf("যাইহোক", "উসমানীয়")) assertTrue(w, d.contains(w))
        assertFalse("fragment of ৪র্থ", d.contains("র্থ"))
        assertEquals("হল", d.next("দ্রাঘিমাংশ", 3).firstOrNull())
        // the strong old predictions stay first
        assertEquals("হয়", d.next("করা", 1).first())
        val about = src("SettingsActivity.kt")
        assertTrue(about.contains("CC BY-SA 4.0") && about.contains("উইকিপিডিয়া"))
        assertTrue(File("../ai/merge_corpus.py").exists())
    }

    @Test fun lookAndFonts() {
        assertTrue(Themes.groups.first { it.id == "modern" }.ids.containsAll(listOf("auto", "m4_light", "m4_dark")))
        assertTrue(AppTheme.contrast(Themes.m4Light.text, Themes.m4Light.key) >= 7.0)
        assertTrue(AppTheme.contrast(Themes.m4Dark.text, Themes.m4Dark.key) >= 7.0)
        assertTrue(AppTheme.contrast(Themes.m4Light.accentText, Themes.m4Light.accent) >= 4.5)
        assertTrue(AppTheme.contrast(Themes.m4Dark.accentText, Themes.m4Dark.accent) >= 4.5)
        for (p in listOf(AppTheme.modernLight, AppTheme.modernDark)) {
            for (bg in listOf(p.page, p.surface, p.surface2)) { assertTrue(AppTheme.contrast(p.ink, bg) >= 7.0); assertTrue(AppTheme.contrast(p.mut, bg) >= 4.5); assertTrue(AppTheme.contrast(p.accent, bg) >= 4.5) }
            for (g in p.gold) assertTrue(AppTheme.contrast(p.onGold, g) >= 4.5)
        }
        assertEquals(AppTheme.modernLight, AppTheme.look("light", true)); assertEquals(AppTheme.modernDark, AppTheme.look("auto", true))
        assertEquals(AppTheme.modernLight, AppTheme.look("auto", false)); assertEquals(AppTheme.lux, AppTheme.look("lux", false))
        // Tiro Bangla Regular only: no faux bold in the settings app or the drawn UI
        assertFalse(src("SettingsActivity.kt").contains("Typeface.create(tiro, Typeface.BOLD)"))
        assertTrue(src("LuxViews.kt").contains("tp.isFakeBoldText = false"))
    }
}
