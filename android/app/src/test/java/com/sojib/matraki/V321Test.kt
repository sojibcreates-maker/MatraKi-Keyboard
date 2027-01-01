package com.sojib.matraki

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * v3.21: AI rewrite request building (no network), emoji suggestions, private-mode gating, backup round-trip and
 * merge, currency parsing / conversion with cached rates, cursor-bar actions, offline-voice choice, split layout,
 * the new drawn panels (no arrow glyphs, contrast) and the help tour entries.
 */
class V321Test {
    private fun c(a: Int, b: Int) = AppTheme.contrast(a, b)

    // ------------------------------------------------------------------ rewrite
    @Test fun rewriteRequestIsBuiltWithoutNetwork() {
        val text = "আমি কাল আসবো \"ঠিক\" আছে?\nline2\ttab"
        for (m in Rewrite.Mode.values()) {
            val j = Rewrite.requestJson("openai/gpt-oss-120b", m, text)
            val o = JsonLite.parse(j) as Map<*, *>
            assertEquals("openai/gpt-oss-120b", o["model"])
            assertEquals("low", o["reasoning_effort"]); assertEquals(false, o["include_reasoning"])
            val msgs = o["messages"] as List<*>
            assertEquals(2, msgs.size)
            val sys = (msgs[0] as Map<*, *>)["content"] as String
            val user = (msgs[1] as Map<*, *>)["content"] as String
            assertTrue(sys.contains(m.rule)); assertTrue(sys.contains("Return ONLY"))
            assertEquals("<text>\n$text\n</text>", user) // the user's text survives escaping exactly
            assertTrue((o["max_completion_tokens"] as Long) in 256..4096)
        }
        // the 20b fallback is the second model; llama models are never used (404 on this account)
        assertEquals(listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b"), Rewrite.MODELS)
        assertFalse(Rewrite.MODELS.any { it.contains("llama") })
        assertEquals("0", Regex("\"temperature\":([0-9.]+)").find(Rewrite.requestJson("x", Rewrite.Mode.SPELL, "a"))!!.groupValues[1])
        // the Bangla labels the user asked for
        assertEquals(listOf("ভদ্র", "ছোট", "ফরমাল", "বন্ধুসুলভ", "বানান ঠিক", "English polish"), Rewrite.Mode.values().map { it.bn })
    }

    @Test fun rewriteSourceAndGuards() {
        assertEquals("সিলেক্ট" to true, Rewrite.source("সিলেক্ট", "আগের লেখা"))
        assertEquals("আগের লেখা" to false, Rewrite.source(null, "  আগের লেখা"))
        val long = "প্রথম বাক্য। " + "ক".repeat(Rewrite.MAX_CHARS)
        val (s, sel) = Rewrite.source("", long)
        assertFalse(sel); assertTrue(s.length <= Rewrite.MAX_CHARS)
        val long2 = "ক".repeat(Rewrite.MAX_CHARS - 20) + "। শেষ অংশ এখানে"
        assertEquals("শেষ অংশ এখানে", Rewrite.source(null, "আগে। " + "খ".repeat(400) + long2).first.takeLast(13))
        assertNotNull(Rewrite.blocked(password = true, privateOn = false, en = false))
        assertNotNull(Rewrite.blocked(password = false, privateOn = true, en = false))
        assertNull(Rewrite.blocked(password = false, privateOn = false, en = false))
        assertEquals("ভালো আছি", Rewrite.clean("  «ভালো আছি»  "))
        assertEquals("ok", Rewrite.clean("<text>ok</text>"))
        assertNull(Rewrite.clean("  "))
        assertTrue(Rewrite.errorText(GroqError(GroqError.Kind.RATE, 429), false).contains("ব্যস্ত"))
        assertTrue(Rewrite.errorText(GroqError(GroqError.Kind.NET), false).contains("ইন্টারনেট"))
    }

    @Test fun jsonLiteRoundTrip() {
        val v = linkedMapOf("a" to "x\"y\\z\n\u0001ক", "b" to listOf(1L, 2.5, true, null), "c" to mapOf("d" to -3L))
        assertEquals(v, JsonLite.parse(JsonLite.write(v)))
        for (bad in listOf("{", "[1,]", "{\"a\" 1}", "tru", "\"x", "{} x")) try { JsonLite.parse(bad); fail(bad) } catch (_: JsonLite.Bad) {}
    }

    // ------------------------------------------------------------------ emoji suggestions
    private val emoji by lazy { EmojiSuggest.parse(TestAssets.file(EmojiSuggest.ASSET).readLines().asSequence()) }

    @Test fun emojiMapCoversWordsAndForms() {
        assertTrue("entries: ${emoji.size}", emoji.size >= 300)
        fun e(w: String, prev: String = "") = EmojiSuggest.lookup(w, prev, emoji)
        assertEquals("😊", e("খুশি")); assertEquals("❤️", e("ভালোবাসা")); assertEquals("🌙", e("ঈদ")); assertEquals("😂", e("হাসি"))
        assertEquals("🙏", e("ধন্যবাদ")); assertEquals("🎉", e("অভিনন্দন"))
        // inflected Bangla forms
        assertEquals("😊", e("খুশিতে")); assertEquals("🌙", e("ঈদের")); assertEquals("❤️", e("ভালোবাসার")); assertEquals("🤝", e("বন্ধুদের"))
        // English forms and case
        assertEquals("😊", e("Happy")); assertEquals("😂", e("laughing")); assertEquals("🙏", e("thanks")); assertEquals("🎂", e("birthdays"))
        // two-word phrase with the previous word
        assertEquals("☀️", e("সকাল", "শুভ"))
        // nothing for numbers or unknown words; very common words left out on purpose
        assertNull(e("১২৩")); assertNull(e("xyzzy")); assertNull(e("না")); assertNull(e("আমার"))
        // every line is word<TAB>emoji, emoji part has no letters
        for (ln in TestAssets.file(EmojiSuggest.ASSET).readLines()) if (ln.isNotBlank() && !ln.startsWith("#")) {
            val p = ln.split('\t'); assertEquals(ln, 2, p.size); assertTrue(ln, p[1].none { it.isLetterOrDigit() })
        }
    }

    // ------------------------------------------------------------------ private mode
    @Test fun privateModeGating() {
        val pw = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val vis = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        val web = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        val pin = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        val plain = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        for (t in listOf(pw, vis, web, pin)) assertTrue(PrivateMode.fieldAsks(t, 0))
        assertFalse(PrivateMode.fieldAsks(plain, 0))
        assertFalse(PrivateMode.fieldAsks(InputType.TYPE_CLASS_PHONE, 0))
        assertTrue(PrivateMode.fieldAsks(plain, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING))
        assertTrue(PrivateMode.active(manual = true, autoOn = false, fieldAsks = false))
        assertTrue(PrivateMode.active(manual = false, autoOn = true, fieldAsks = true))
        assertFalse(PrivateMode.active(manual = false, autoOn = false, fieldAsks = true))
        assertFalse(PrivateMode.active(manual = false, autoOn = true, fieldAsks = false))
        for (u in PrivateMode.Use.values()) assertTrue(PrivateMode.allows(false, u))
        for (u in listOf(PrivateMode.Use.LEARN, PrivateMode.Use.CLIP_SAVE, PrivateMode.Use.CLOUD_AI, PrivateMode.Use.CLOUD_VOICE, PrivateMode.Use.SUGG_HISTORY, PrivateMode.Use.RATES_FETCH))
            assertFalse(u.name, PrivateMode.allows(true, u))
        assertTrue(PrivateMode.allows(true, PrivateMode.Use.ONDEVICE_VOICE)); assertTrue(PrivateMode.allows(true, PrivateMode.Use.LOCAL_TOOLS))
        // private mode: no rate fetch and a note instead of results when nothing is cached
        assertTrue(Currency.results("100 qar", null, true, privateOn = true)!!.first().contains("প্রাইভেট"))
        // the keyboard really routes everything through privateOn (source check)
        val ime = src("MatraKiIME.kt")
        assertTrue(ime.contains("private val noLearn get() = restricted || noSuggestField || privateOn || privAuto || !policy.learn"))
        assertTrue(ime.contains("if (privateOn || privAuto || restricted || passwordField || !prefs.clipHistory) return@OnPrimaryClipChangedListener"))
        assertTrue(ime.contains("Currency.Fetch.ensure(prefs, privateOn)"))
        assertTrue(ime.contains("prefs.voiceAiClean && key.isNotBlank() && !noHistory"))
        assertTrue(ime.contains("Rewrite.blocked(passwordField, privateOn"))
        assertTrue(ime.contains("if (!noHistory) mem?.get(r)"))
    }

    private fun src(n: String) = listOf(File("src/main/java/com/sojib/matraki/$n"), File("app/src/main/java/com/sojib/matraki/$n")).first { it.exists() }.readText()

    // ------------------------------------------------------------------ backup
    @Test fun backupRoundTripAndMerge() {
        val prefs = linkedMapOf<String, Any?>("theme" to "mukti71", "height" to 115, "bangla_digits" to false, "ai_stamp" to 5L, "dict_stamp" to 7L,
            "big" to 123456789012L, "ratio" to 0.75f, "modes" to setOf("PHONETIC", "ENGLISH"), "snippets" to "addr\tবাসা ১২\u0001hi\tহ্যালো",
            "me_name" to "সজীব", "groq_key" to "gsk_secret123", "clips" to "x", "bg_image" to true, "otp_seen" to "1", "upd_feed" to "{}", "upd_auto" to true,
            "voice_custom_vocab" to "ChatGPT = চ্যাট জিপিটি")
        val files = mapOf("user_bn.txt" to "আমি\t5\nতুমি\t2", "user_bn_bg.txt" to "আমি\tভালো\t3", "phonetic_memory.txt" to "ami\tআমি", MatraAi.PERSONAL to "#matraki-ai 1\nক\tখ\t1.50", "evil.txt" to "x")
        val txt = Backup.export(prefs, files, includeKey = false, appVersion = "3.21", now = 1_800_000_000_000L)
        assertFalse("key leaked", txt.contains("gsk_"))
        for (k in listOf("\"clips\"", "\"bg_image\"", "\"otp_seen\"", "\"upd_feed\"", "evil.txt", "\"ai_stamp\"")) assertFalse(k, txt.contains(k))
        val d = Backup.parse(txt)
        assertEquals("mukti71", d.prefs["theme"]); assertEquals(115, d.prefs["height"]); assertEquals(false, d.prefs["bangla_digits"])
        assertFalse(d.prefs.containsKey("big")); assertFalse(d.prefs.containsKey("ratio")); assertFalse(d.prefs.containsKey("me_name")) // v4.7 allowlist + me_* never exported
        assertEquals(setOf("PHONETIC", "ENGLISH"), d.prefs["modes"])
        assertEquals(prefs["snippets"], d.prefs["snippets"]); assertEquals(true, d.prefs["upd_auto"])
        assertEquals(files - "evil.txt", d.files)
        assertEquals("3.21", d.appVersion)
        // the key only when ticked
        val withKey = Backup.parse(Backup.export(prefs, files, includeKey = true, appVersion = "3.21", now = 0L))
        assertEquals("gsk_secret123", withKey.prefs["groq_key"])
        // validation
        for ((bad, why) in listOf("hello" to "JSON", "{\"app\":\"Other\",\"version\":1,\"prefs\":{}}" to "MatraKi", "{\"app\":\"MatraKi\",\"version\":99,\"prefs\":{}}" to "newer",
                "{\"app\":\"MatraKi\",\"version\":2}" to "settings")) {
            try { Backup.parse(bad); fail(why) } catch (e: Backup.Bad) { assertTrue(e.bn.isNotEmpty()) }
        }
        // v1 files (v3.20 and earlier) still restore
        val v1 = Backup.parse("{\"app\":\"MatraKi\",\"version\":1,\"prefs\":{\"theme\":\"paper\",\"height\":100,\"x\":{\"long\":5}},\"files\":{\"user_en.txt\":\"hi\\t3\"}}")
        assertEquals("paper", v1.prefs["theme"]); assertFalse(v1.prefs.containsKey("x")) // unknown keys skipped, restore still works
        assertEquals("hi\t3", v1.files["user_en.txt"])
        // merge: this phone's settings stay, missing ones and words are added, shortcuts and voice words united
        val cur = mapOf<String, Any?>("theme" to "paper", "snippets" to "addr\tনতুন ঠিকানা", "me_name" to "", "voice_custom_vocab" to "Gemini = জেমিনি")
        val curFiles = mapOf("user_bn.txt" to "আমি\t9\nসে\t-1", "phonetic_memory.txt" to "ami\tআমী")
        val plan = Backup.plan(cur, curFiles, d, replace = false)
        assertFalse(plan.prefs.containsKey("theme"))
        assertEquals(115, plan.prefs["height"])
        assertEquals("addr\tনতুন ঠিকানা\u0001hi\tহ্যালো", plan.prefs["snippets"])
        assertFalse(plan.prefs.containsKey("me_name")) // legacy me_* never restored (v4.7)
        assertEquals("Gemini = জেমিনি\nChatGPT = চ্যাট জিপিটি", plan.prefs["voice_custom_vocab"])
        val bn = plan.files["user_bn.txt"]!!.lines()
        assertTrue(bn.contains("আমি\t9")); assertTrue(bn.contains("তুমি\t2")); assertTrue(bn.contains("সে\t-1"))
        assertEquals("ami\tআমী", plan.files["phonetic_memory.txt"]) // this phone's remembered spelling wins
        assertTrue(plan.files[MatraAi.PERSONAL]!!.startsWith("#matraki-ai 1"))
        // replace: everything from the file
        val rp = Backup.plan(cur, curFiles, d, replace = true)
        assertTrue(rp.removeOthers); assertEquals("mukti71", rp.prefs["theme"]); assertEquals(files["user_bn.txt"], rp.files["user_bn.txt"])
        assertTrue(Backup.keepOnReplace("groq_key")); assertTrue(Backup.keepOnReplace("bg_image")); assertFalse(Backup.keepOnReplace("theme"))
        assertTrue(Backup.fileName(1_800_000_000_000L).matches(Regex("matraki-backup-\\d{4}-\\d{2}-\\d{2}\\.matraki")))
        assertTrue(Backup.summary(d, false).contains("শেখা শব্দ"))
        // no storage permission: Storage Access Framework only
        val set = src("SettingsActivity.kt")
        assertTrue(set.contains("Intent.ACTION_CREATE_DOCUMENT") && set.contains("Intent.ACTION_OPEN_DOCUMENT"))
    }

    // ------------------------------------------------------------------ currency
    private val rates = Currency.Rates(mapOf("USD" to 1.0, "QAR" to 3.64, "BDT" to 122.0, "SAR" to 3.75, "AED" to 3.6725, "INR" to 84.0, "EUR" to 0.92), 1_800_000_000_000L)

    @Test fun currencyParse() {
        fun q(s: String) = Currency.parse(s)?.let { "${it.amount}|${it.from}|${it.to}" }
        assertEquals("100.0|QAR|null", q("100 QAR")); assertEquals("100.0|QAR|null", q("100qar"))
        assertEquals("100.0|QAR|BDT", q("100qar to bdt")); assertEquals("100.0|QAR|BDT", q("100 qar in BDT"))
        assertEquals("50.0|USD|null", q("৫০ ডলার")); assertEquals("1000.0|BDT|QAR", q("1000 টাকা in QAR"))
        assertEquals("1000.0|BDT|QAR", q("১০০০ টাকা in qar")); assertEquals("20.0|USD|QAR", q("$20 in qar"))
        assertEquals("1500.5|SAR|BDT", q("1,500.5 saudi riyal to taka")); assertEquals("5.0|EUR|null", q("5 euro"))
        assertEquals("7.0|QAR|USD", q("7 riyal to dollar"))
        for (code in Currency.CODES) assertEquals(code, Currency.parse("1 $code")?.from)
        // not currency: plain sums and units stay with the calculator
        for (s in listOf("500*15%", "10km", "5kg", "100", "100 in", "1bigha", "abc qar")) assertNull(s, Currency.parse(s))
        // space keeps composing while the expression can still grow
        assertTrue(Currency.wantsSpace("=100")); assertTrue(Currency.wantsSpace("=100 qar")); assertTrue(Currency.wantsSpace("=100 qar to"))
        assertTrue(Currency.wantsSpace("=100 saudi"))
        assertFalse(Currency.wantsSpace("=100 qar to bdt")); assertFalse(Currency.wantsSpace("=100 qar ")); assertFalse(Currency.wantsSpace("=5+3"))
        assertFalse(Currency.wantsSpace("!salam")); assertFalse(Currency.wantsSpace("=10km"))
    }

    @Test fun currencyConvertWithCachedRates() {
        assertEquals(122.0 / 3.64 * 100, rates.convert(100.0, "QAR", "BDT")!!, 1e-9)
        assertEquals(100.0, rates.convert(100.0, "QAR", "QAR")!!, 1e-9)
        assertNull(rates.convert(1.0, "QAR", "GBP"))
        val r = Currency.results("100 qar", rates, true, false)!!
        assertEquals("৩,৩৫১.৬৫ টাকা", r[0]); assertEquals("3,351.65 BDT", r[1])
        assertTrue(r.any { it.endsWith(" USD") }); assertTrue(Currency.isRateChip(r.last()))
        val r2 = Currency.results("1000 টাকা in QAR", rates, false, false)!!
        assertEquals("29.84 QAR", r2[0]); assertTrue(Currency.isRateChip(r2.last()))
        // lakh grouping for taka, western for others; Bangla digits option
        assertEquals("12,34,567.89", Currency.fmt(1234567.891, "BDT", false)); assertEquals("1,234,567.89", Currency.fmt(1234567.891, "USD", false))
        assertEquals("১,০০০", Currency.fmt(1000.0, "QAR", true))
        // through the = smart tool (what the suggestion bar shows)
        assertEquals("৩,৩৫১.৬৫ টাকা", SmartTools.smart("=100qar", true, emptyList(), emptyMap(), rates).first())
        assertEquals("৭৫", SmartTools.smart("=500*15%", true, emptyList(), emptyMap(), rates).first())
        // cache encode/decode, freshness (6 h), API parsing
        val back = Currency.Rates.decode(rates.encode(), rates.at)!!
        assertEquals(rates.r["BDT"]!!, back.r["BDT"]!!, 1e-12)
        assertTrue(Currency.fresh(rates, rates.at + 5 * 3_600_000L)); assertFalse(Currency.fresh(rates, rates.at + 7 * 3_600_000L))
        assertFalse(Currency.fresh(null, 0L))
        val api = "{\"result\":\"success\",\"time_last_update_unix\":1764806551,\"base_code\":\"USD\",\"rates\":{\"USD\":1,\"AED\":3.6725,\"BDT\":122.31,\"QAR\":3.64,\"XYZ\":9,\"SAR\":3.75}}"
        val pr = Currency.Rates.parseApi(api, 42L)!!
        assertEquals(122.31, pr.r["BDT"]!!, 1e-9); assertNull(pr.r["XYZ"]); assertEquals(42L, pr.at)
        assertNull(Currency.Rates.parseApi("{\"result\":\"error\"}", 1L))
        // no rates cached and online: a Bangla note, never a made-up number
        assertTrue(Currency.results("100 qar", null, true, false)!!.single().contains("ইন্টারনেট"))
    }

    // ------------------------------------------------------------------ cursor bar
    @Test fun cursorActionsMapping() {
        val l = CursorActions.key("left", false)!!; assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, l.code); assertEquals(0, l.meta)
        val ls = CursorActions.key("left", true)!!; assertEquals(KeyEvent.META_SHIFT_ON, ls.meta and KeyEvent.META_SHIFT_ON)
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, CursorActions.key("right", false)!!.code)
        assertEquals(KeyEvent.KEYCODE_DPAD_UP, CursorActions.key("up", false)!!.code)
        assertEquals(KeyEvent.KEYCODE_DPAD_DOWN, CursorActions.key("down", false)!!.code)
        assertEquals(KeyEvent.KEYCODE_MOVE_HOME, CursorActions.key("home", false)!!.code)
        assertEquals(KeyEvent.KEYCODE_MOVE_END, CursorActions.key("end", true)!!.code)
        val u = CursorActions.key("undo", false)!!; assertEquals(KeyEvent.KEYCODE_Z, u.code); assertTrue(u.meta and KeyEvent.META_CTRL_ON != 0); assertTrue(u.meta and KeyEvent.META_SHIFT_ON == 0)
        val r = CursorActions.key("redo", false)!!; assertEquals(KeyEvent.KEYCODE_Z, r.code); assertTrue(r.meta and KeyEvent.META_CTRL_ON != 0 && r.meta and KeyEvent.META_SHIFT_ON != 0)
        assertEquals(android.R.id.selectAll, CursorActions.menu("all")); assertEquals(android.R.id.copy, CursorActions.menu("copy"))
        assertEquals(android.R.id.cut, CursorActions.menu("cut")); assertEquals(android.R.id.paste, CursorActions.menu("paste"))
        assertEquals(android.R.id.undo, CursorActions.menu("undo")); assertEquals(android.R.id.redo, CursorActions.menu("redo"))
        assertNull(CursorActions.key("copy", false)); assertNull(CursorActions.menu("left"))
        assertArrayEquals(intArrayOf(2, 3), CursorActions.wordAt("আমি তু", "মিও আছ"))
        assertArrayEquals(intArrayOf(5, 0), CursorActions.wordAt("hi there", " x"))
        // after «word » the previous word is taken (selection end moves back over the space)
        assertArrayEquals(intArrayOf(6, -1), CursorActions.wordAt("hello ", ""))
        assertArrayEquals(intArrayOf(0, 0), CursorActions.wordAt("", ""))
        // every button has an action the keyboard handles and a spoken name
        val ime = src("MatraKiIME.kt").substringAfter("private fun cursorAction(").substringBefore("private fun editAction(")
        for (b in CursorDraw.nav + CursorDraw.edit) {
            val handled = CursorActions.key(b.id, false) != null || CursorActions.menu(b.id) != null || ime.contains("\"${b.id}\"")
            assertTrue(b.id, handled); assertTrue(CursorDraw.label(b.id, false).isNotEmpty())
        }
        assertTrue(CursorActions.repeat.containsAll(listOf("left", "right", "up", "down", "del")))
        // reachable from the long-press-space list
        assertTrue(src("MatraKiIME.kt").contains("L(\"কার্সর ও এডিট\", \"Cursor & edit\")"))
    }

    // ------------------------------------------------------------------ offline voice
    @Test fun offlineVoiceChoice() {
        val bn = listOf("bn-BD")
        assertEquals(OfflineVoice.Engine.ON_DEVICE, OfflineVoice.choose(33, true, true, bn, "bn-BD", false))
        assertEquals(OfflineVoice.Engine.ON_DEVICE, OfflineVoice.choose(34, true, true, listOf("bn-IN"), "bn-BD", false))
        assertEquals(OfflineVoice.Engine.PREFER_OFFLINE, OfflineVoice.choose(33, true, true, listOf("en-US"), "bn-BD", false))
        assertEquals(OfflineVoice.Engine.ON_DEVICE, OfflineVoice.choose(31, true, true, null, "bn-BD", false)) // 12: try, falls back online
        assertEquals(OfflineVoice.Engine.PREFER_OFFLINE, OfflineVoice.choose(30, true, false, null, "bn-BD", false))
        assertEquals(OfflineVoice.Engine.ONLINE, OfflineVoice.choose(33, false, true, bn, "bn-BD", false))
        // private mode: on-device or nothing
        assertEquals(OfflineVoice.Engine.ON_DEVICE, OfflineVoice.choose(33, false, true, bn, "bn-BD", true))
        assertEquals(OfflineVoice.Engine.NONE, OfflineVoice.choose(33, true, true, listOf("en-US"), "bn-BD", true))
        assertEquals(OfflineVoice.Engine.NONE, OfflineVoice.choose(30, true, false, null, "bn-BD", true))
        assertEquals(OfflineVoice.Status.INSTALLED, OfflineVoice.status(33, true, bn, emptyList(), bn, "bn-BD"))
        assertEquals(OfflineVoice.Status.DOWNLOADING, OfflineVoice.status(33, true, emptyList(), bn, bn, "bn-BD"))
        assertEquals(OfflineVoice.Status.DOWNLOADABLE, OfflineVoice.status(33, true, emptyList(), emptyList(), bn, "bn-BD"))
        assertEquals(OfflineVoice.Status.UNSUPPORTED, OfflineVoice.status(33, true, emptyList(), emptyList(), listOf("en-US"), "bn-BD"))
        assertEquals(OfflineVoice.Status.NO_ON_DEVICE, OfflineVoice.status(33, false, null, null, null, "bn-BD"))
        assertEquals(OfflineVoice.Status.UNKNOWN, OfflineVoice.status(28, false, null, null, null, "bn-BD"))
        for (s in OfflineVoice.Status.values()) { assertTrue(OfflineVoice.statusText(s, false).isNotBlank()); assertTrue(OfflineVoice.statusText(s, true).isNotBlank()) }
        // voice results still go through the VoiceVocab corrections
        assertTrue(src("MatraKiIME.kt").contains("fun finalize(t: String) = fixNames("))
    }

    // ------------------------------------------------------------------ manifest: no new permissions
    @Test fun manifestPermissionsUnchanged() {
        val m = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.exists() }.readText()
        val perms = Regex("uses-permission android:name=\"([^\"]+)\"").findAll(m).map { it.groupValues[1] }.toList()
        assertEquals(listOf("android.permission.VIBRATE", "android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE",
            "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.POST_NOTIFICATIONS", "android.permission.RECORD_AUDIO"), perms)
        assertFalse(m.contains("REQUEST_INSTALL_PACKAGES")); assertFalse(m.contains("<provider")); assertFalse(m.contains("STORAGE"))
    }

    // ------------------------------------------------------------------ drawn panels: layout, texts, contrast
    private class Pen : LuxPen {
        val strings = ArrayList<String>()
        override fun save() {}
        override fun saveAlpha(a: Float) {}
        override fun restore() {}
        override fun translate(dx: Float, dy: Float) {}
        override fun clipRRect(l: Float, t: Float, r: Float, b: Float, rad: Float) {}
        override fun tiltY(deg: Float, cx: Float, cy: Float) {}
        override fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) {}
        override fun strokeRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, color: Int) {}
        override fun circle(cx: Float, cy: Float, r: Float, color: Int) {}
        override fun ring(cx: Float, cy: Float, r: Float, w: Float, color: Int) {}
        override fun strokeOval(l: Float, t: Float, r: Float, b: Float, w: Float, color: Int) {}
        override fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, color: Int) {}
        override fun poly(xy: FloatArray, closed: Boolean, fill: Boolean, w: Float, color: Int) {}
        override fun arc(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, w: Float, color: Int) {}
        override fun pie(cx: Float, cy: Float, r: Float, start: Float, sweep: Float, color: Int) {}
        override fun gradRRect(l: Float, t: Float, r: Float, b: Float, rad: Float, g: Grad) {}
        override fun gradStroke(l: Float, t: Float, r: Float, b: Float, rad: Float, w: Float, g: Grad) {}
        override fun gradCircle(cx: Float, cy: Float, r: Float, g: Grad) {}
        override fun gradPoly(xy: FloatArray, g: Grad) {}
        override fun glow(cx: Float, cy: Float, r: Float, color: Int) {}
        override fun text(s: String, x: Float, y: Float, size: Float, bold: Boolean, color: Int, align: Int) { strings.add(s) }
        override fun gradText(s: String, x: Float, y: Float, size: Float, bold: Boolean, align: Int, g: Grad) { strings.add(s) }
        override fun measure(s: String, size: Float, bold: Boolean): Float = s.length * size * 0.55f
        override fun logo(l: Float, t: Float, size: Float) {}
    }

    private fun bnRules(s: String) {
        val lone = Regex("(^|[\\s«(])[\\u0981-\\u0983\\u09BC\\u09BE-\\u09CD\\u09D7]")
        assertFalse("arrow glyph: $s", s.any { it in "→←⇄↔↕⇒" })
        assertFalse("lone vowel sign: $s", lone.containsMatchIn(s))
        assertFalse("Arabic script: $s", s.any { it in '\u0600'..'\u06FF' })
        if (s.any { it in '\u0980'..'\u09FF' }) assertFalse("use «» quotes: $s", s.any { it == '"' || it == '“' || it == '”' })
        assertEquals("«» balanced: $s", s.count { it == '«' }, s.count { it == '»' })
    }

    @Test fun drawnPanelsLayoutAndText() {
        for (th in listOf(Themes.onyx, Themes.paper) + Themes.all.values.map { it.second }.take(20)) {
            val pal = ClipPal.of(th)
            // the colours the panels draw text in
            for (bg in intArrayOf(pal.card, pal.bg)) { assertTrue(c(pal.ink, bg) >= 4.5); assertTrue(c(pal.mut, bg) >= 4.5) }
            assertTrue(c(pal.chipInk, pal.chip) >= 4.5); assertTrue(c(pal.onAccent, pal.accent) >= 4.5)
            for (st in 0..4) for (en in listOf(false, true)) {
                val p = Pen(); val hits = ArrayList<TourHit>()
                val rs = RewriteState().apply { status = st; source = "আমি কাল আসবো"; result = "আমি আগামীকাল আসব।"; message = "এআই এখন ব্যস্ত" }
                RewriteDraw.draw(p, pal, 392f, 250f, rs, en, hits)
                val acts = hits.map { it.action }
                assertTrue(acts.containsAll(listOf("insert", "copy", "cancel", "result")) && acts.count { it.startsWith("mode:") } == 6)
                for (h in hits) assertTrue("${h.action} inside", h.l >= 0f && h.r <= 392f && h.t >= 0f && h.b <= 250f && h.b - h.t >= 28f)
                if (!en) p.strings.forEach { bnRules(it) }
                if (!en) { assertTrue(p.strings.contains("বসান")); assertTrue(p.strings.contains("বাতিল")) }
            }
            for (sel in listOf(false, true)) for (en in listOf(false, true)) {
                val p = Pen(); val hits = ArrayList<TourHit>()
                CursorDraw.draw(p, pal, 392f, 250f, CursorState().apply { selecting = sel }, en, hits)
                assertEquals(16, hits.size)
                for (h in hits) assertTrue("${h.action} size", h.r - h.l >= 40f && h.b - h.t >= 40f && h.r <= 392f && h.b <= 250f)
                if (!en) p.strings.forEach { bnRules(it) }
            }
            val p = Pen(); val hh = KbPreviewDraw.draw(p, th, 340f, 130, true, 0.62f, false)
            assertTrue(hh > KbPreviewDraw.height(80, 0.62f))
        }
        // no arrow glyph is drawn as text anywhere in the cursor bar (the arrows are drawn lines)
        val p = Pen(); CursorDraw.draw(p, ClipPal.of(Themes.onyx), 392f, 250f, CursorState(), false, ArrayList())
        assertFalse(p.strings.any { s -> s.any { it in "→←↑↓▲▼◀▶" } })
    }

    @Test fun splitLayout() {
        assertTrue(SplitLayout.active(true, 700, 0, false)); assertFalse(SplitLayout.active(true, 411, 0, false))
        assertFalse(SplitLayout.active(false, 900, 0, false)); assertFalse(SplitLayout.active(true, 900, 1, false)); assertFalse(SplitLayout.active(true, 900, 0, true))
        val gap = 100f; val mid = 450f
        assertArrayEquals(floatArrayOf(0f, 90f), SplitLayout.place(0f, 90f, mid, gap, false), 0f)
        assertArrayEquals(floatArrayOf(560f, 90f), SplitLayout.place(460f, 90f, mid, gap, false), 0f)
        assertArrayEquals(floatArrayOf(300f, 400f), SplitLayout.place(300f, 300f, mid, gap, true), 0f) // space bar stretches
        // keys never overlap after the split: a 10-key row on 900 px
        val w = 90f; var prevR = 0f
        for (i in 0 until 10) { val pl = SplitLayout.place(i * w, w, mid, gap, false); assertTrue(pl[0] >= prevR - 0.01f); prevR = pl[0] + pl[1] }
        // the height range
        assertTrue(src("SettingsActivity.kt").contains("80, 130, prefs.heightPct"))
        assertTrue(src("Prefs.kt").contains("coerceIn(80, 130)"))
    }

    // ------------------------------------------------------------------ help tour
    @Test fun tourHasTheNewFeatures() {
        val ids = HelpTour.items.map { it.id }.toSet()
        for (need in listOf("rewrite", "offvoice", "cursorbar", "split", "private", "backup", "smart_currency", "smart_emoji")) assertTrue(need, need in ids)
        assertTrue(HelpTour.search("রিরাইট", false).any { it.id == "rewrite" })
        assertTrue(HelpTour.search("মুদ্রা", false).any { it.id == "smart_currency" })
        assertTrue(HelpTour.search("qar", true).any { it.id == "smart_currency" })
        assertTrue(HelpTour.search("ব্যাকআপ", false).any { it.id == "backup" })
        assertTrue(HelpTour.search("প্রাইভেট", false).any { it.id == "private" })
        assertTrue(HelpTour.search("কার্সর", false).any { it.id == "cursorbar" })
        assertTrue(HelpTour.search("অফলাইন", false).any { it.id == "offvoice" })
        assertTrue(HelpTour.search("ইমোজি", false).any { it.id == "smart_emoji" })
        assertEquals(HelpTour.groups.size, HelpTour.groupIcons.size)
        val i = HelpTour.smart.indexOfFirst { it.id == "currency" }
        assertTrue(HelpTour.smartDemo(i).first().endsWith("টাকা"))
        for (it in HelpTour.items) { bnRules(it.title.bn); bnRules(it.sub.bn); bnRules(HelpTour.howOf(it, false)) }
        // the tour draws with the new entries (every smart row, the search groups)
        for (sel in HelpTour.smart.indices) {
            val st = HelpTour.State().apply { tab = 2; smart = sel; opened = 5f }
            HelpTour.drawTour(Pen(), TourPal.of(AppTheme.lux), 380f, st, false, 0f, true, ArrayList())
        }
        HelpTour.drawSearch(Pen(), TourPal.of(AppTheme.lux), 380f, HelpTour.SearchState().apply { query = "" }, false, ArrayList())
        // quick help mentions the new things
        val set = src("SettingsActivity.kt").substringAfter("private fun help()").substringBefore("private fun confirm(")
        for (w in listOf("রিরাইট", "=100 qar", "কার্সর ও এডিট", "প্রাইভেট মোড", "ব্যাকআপ", "অফলাইন বাংলা ভয়েস", "ইমোজি")) assertTrue(w, set.contains(w))
        // v4.1: the default toolbar is still exactly the six tools (the user can change it)
        assertEquals(listOf("emoji", "clip", "mic", "translate", "onehand", "settings"), ToolbarTools.DEFAULT)
    }
}
