package com.sojib.matraki

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test

/** v4.3: undo/redo history, touch correction, TalkBack key names, field policy, word decay, clipboard colours & safety. */
class V43Test {
    /** A text box: [text] with the cursor at its end (or at [cursor]). */
    private class Box(var text: String = "", var cursor: Int = -1) : UndoEditor {
        private fun cur() = if (cursor < 0) text.length else cursor
        override fun textBeforeCursor(n: Int): String { val c = cur(); return text.substring(maxOf(0, c - n), c) }
        override fun selectedText(): String = ""
        override fun replaceBefore(deleteCount: Int, insert: String) {
            val c = cur(); text = text.substring(0, c - deleteCount) + insert + text.substring(c)
            if (cursor >= 0) cursor = c - deleteCount + insert.length
        }
        fun type(h: UndoHistory, s: String, t: Long) {
            for (ch in s) {
                val k = if (ch == ' ' || ch == '.') UndoHistory.Kind.WORD_END else UndoHistory.Kind.TYPE
                h.before(k, this, t); replaceBefore(0, ch.toString()); h.after(this)
            }
        }
        fun del(h: UndoHistory, n: Int, t: Long) { repeat(n) { h.before(UndoHistory.Kind.DELETE, this, t); replaceBefore(1, ""); h.after(this) } }
        fun paste(h: UndoHistory, s: String, t: Long) { h.before(UndoHistory.Kind.INSERT, this, t); replaceBefore(0, s); h.after(this) }
    }

    @Test fun undoWordsDeletesPasteAndRedo() {
        val h = UndoHistory(); val b = Box()
        b.type(h, "ami ", 0); b.type(h, "valo ", 10)
        assertEquals("ami valo ", b.text)
        assertTrue(h.undo(b)); assertEquals("ami ", b.text)
        assertTrue(h.redo(b)); assertEquals("ami valo ", b.text)
        b.del(h, 3, 20); assertEquals("ami va", b.text)
        b.paste(h, "আমি", 30); assertEquals("ami vaআমি", b.text)
        assertTrue(h.undo(b)); assertEquals("ami va", b.text)      // the paste
        assertTrue(h.undo(b)); assertEquals("ami valo ", b.text)   // the run of deletes, as one step
        assertTrue(h.undo(b)); assertEquals("ami ", b.text)
        assertTrue(h.undo(b)); assertEquals("", b.text)
        assertFalse(h.undo(b))
        assertTrue(h.redo(b)); assertEquals("ami ", b.text)
        // a new edit after an undo drops the redo steps
        b.type(h, "x", 40); assertFalse(h.canRedo)
    }

    @Test fun undoForgetsWhenTheCursorMoved() {
        val h = UndoHistory(); val b = Box()
        b.type(h, "hello world", 0)
        b.cursor = 5 // the user tapped somewhere else
        assertFalse(h.undo(b)); assertEquals("hello world", b.text)
    }

    @Test fun undoBanglaAndEmojiSafely() {
        val h = UndoHistory(); val b = Box()
        b.paste(h, "আমি 😀", 0); b.paste(h, "😀", 1)
        assertTrue(h.undo(b)); assertEquals("আমি 😀", b.text)
        assertTrue(h.undo(b)); assertEquals("", b.text)
        val e = TextDiff.between("ab😀", "ab😁", 2000)!!
        assertEquals(2, e.deleteCount); assertEquals("😁", e.insert) // never splits the surrogate pair
    }

    @Test fun longTextUsesTheWindow() {
        val filler = (1..120).joinToString(" ") { "w$it" }
        val h = UndoHistory(window = 100); val b = Box("$filler start ")
        val n = b.text.length
        b.type(h, "word ", 0)
        assertTrue(h.undo(b)); assertEquals("$filler start ", b.text); assertEquals(n, b.text.length)
        // repetitive text where the place can't be found for sure: nothing is changed (the app's undo is asked)
        val h2 = UndoHistory(window = 100); val b2 = Box("x".repeat(500))
        b2.type(h2, "word ", 0)
        assertFalse(h2.undo(b2)); assertEquals("x".repeat(500) + "word ", b2.text)
    }

    private fun row(chars: String, y: Float = 0f): List<TouchTarget> = chars.mapIndexed { i, c -> TouchTarget(i * 100f, y, i * 100f + 100f, y + 150f, c) }

    @Test fun touchPicksTheLikelyLetterOnlyNearEdges() {
        val keys = row("qwertyuiop") + listOf(TouchTarget(0f, 150f, 1000f, 300f, null)) // space bar (never re-assigned)
        val next = NextChars.fromWords("th", listOf("the" to 10f, "then" to 9f, "this" to 8f, "thr" to -5f))
        val e = 2; val r = 3
        // a touch at the right edge of «e» (near «r») after «th»: «e» stays, it is likely
        assertEquals(e, TouchResolver.resolve(keys, 295f, 75f, e, next))
        // a touch at the left edge of «r»: «e» is much likelier than «r», so it wins
        assertEquals(e, TouchResolver.resolve(keys, 305f, 75f, r, next))
        // a clear hit in the middle of «r» always types «r»
        assertEquals(r, TouchResolver.resolve(keys, 350f, 75f, r, next))
        // the space bar is never re-assigned, and no prediction = the key under the finger
        assertEquals(10, TouchResolver.resolve(keys, 300f, 155f, 10, next))
        assertEquals(r, TouchResolver.resolve(keys, 305f, 75f, r, NextChars.NONE))
        assertEquals(r, TouchResolver.resolve(keys, 305f, 75f, r, null))
    }

    @Test fun calibrationLearnsAndRoundTrips() {
        val cal = TouchCalibration()
        repeat(200) { cal.learn('r', -0.4f, 0f, TouchCalibration.TAP_RATE) } // this user hits «r» on its left side
        assertTrue(cal.offsetX('r') < -0.25f && cal.offsetX('r') >= -TouchCalibration.LIMIT)
        val back = TouchCalibration().apply { decode(cal.encode()) }
        assertEquals(cal.offsetX('r'), back.offsetX('r'), 1e-6f)
        back.decode("garbage;;1:x:y;114:9:9"); assertEquals(TouchCalibration.LIMIT, back.offsetX('r'), 1e-6f)
        // with only calibration: a touch just left of «r» (inside «e») goes to «r», which this user hits there
        val keys = row("qwertyuiop")
        assertEquals(3, TouchResolver.resolve(keys, 292f, 75f, 2, null, cal))
        // but never a key two keys away
        assertNotEquals(3, TouchResolver.resolve(keys, 150f, 75f, 1, null, cal))
    }

    @Test fun nextCharsFromBanglaWords() {
        val n = NextChars.fromWords("আম", listOf("আমি" to 5f, "আমার" to 4f, "আম" to 3f), caseFold = false)
        assertTrue(n.probability('ি') > n.probability('া'))
        assertTrue(n.probability('ি') < 1f) // «আম» itself is a word: some odds that the word ends
        assertTrue(NextChars.fromWords("", listOf("a" to 1f)).isEmpty)
    }

    @Test fun talkBackNames() {
        assertEquals("মুছুন", KeyAccessibility.description(KType.DELETE, "⌫", 0, "⏎", false))
        assertEquals("Delete", KeyAccessibility.description(KType.DELETE, "⌫", 0, "⏎", true))
        assertEquals("ক্যাপস লক, চালু", KeyAccessibility.description(KType.SHIFT, "⇧", 2, "⏎", false))
        assertEquals("পাঠান", KeyAccessibility.description(KType.ENTER, "", 0, "➤", false))
        assertEquals("ই-কার", KeyAccessibility.description(KType.CHAR, "ি", 0, "⏎", false))
        assertEquals("হসন্ত", KeyAccessibility.description(KType.CHAR, "্", 0, "⏎", false))
        assertEquals("ক, চেপে ধরলে আরও", KeyAccessibility.description(KType.CHAR, "ক", 0, "⏎", false, hasPopup = true))
        assertEquals("দাঁড়ি", KeyAccessibility.description(KType.PUNCT, "।", 0, "⏎", false))
        assertEquals("Comma", KeyAccessibility.description(KType.PUNCT, ",", 0, "⏎", true))
        for (t in KType.values()) assertTrue(KeyAccessibility.description(t, "a", 0, "⏎", false).isNotBlank())
    }

    @Test fun fieldPolicy() {
        val text = InputType.TYPE_CLASS_TEXT
        assertEquals(FieldPolicy.FULL, FieldPolicy.of(text, 0))
        // «no suggestions»: words still shown, nothing changes by itself, nothing learned
        val ns = FieldPolicy.of(text or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0)
        assertTrue(ns.words); assertFalse(ns.autoCorrect); assertFalse(ns.dictionaryDefault); assertFalse(ns.learn)
        // passwords: nothing at all
        assertEquals(FieldPolicy.OFF, FieldPolicy.of(text or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0))
        assertEquals(FieldPolicy.OFF, FieldPolicy.of(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, 0))
        assertEquals(FieldPolicy.OFF, FieldPolicy.of(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD, 0))
        // incognito: suggestions and auto-correct, but never learning
        val inc = FieldPolicy.of(text, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        assertTrue(inc.words); assertTrue(inc.autoCorrect); assertFalse(inc.learn)
        // e-mail / URL: offered, never auto-corrected or learned
        val mail = FieldPolicy.of(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0)
        assertTrue(mail.words); assertFalse(mail.autoCorrect); assertFalse(mail.learn)
    }

    @Test fun learnedWordsFadeButStay() {
        assertEquals(1f, UserDecay.factor(0), 0f); assertEquals(1f, UserDecay.factor(30), 0f)
        assertEquals(0.5f, UserDecay.factor(120), 0.01f)
        assertEquals(0.35f, UserDecay.factor(5000), 0f)
        assertTrue(UserDecay.factor(60) > UserDecay.factor(90))
    }

    @Test fun wordDictDecayKeepsTheFileFormat() {
        val dir = java.nio.file.Files.createTempDirectory("mk43").toFile()
        java.io.File(dir, "user_t.txt").writeText("ভালো\t5\nপুরোনো\t5")
        java.io.File(dir, "user_t_seen.txt").writeText("ভালো\t20000\nপুরোনো\t19000")
        val d = WordDict({ throw java.io.FileNotFoundException(it) }, dir, "none.txt", "none_bg.txt", true, false, "user_t.txt")
        d.today = { 20000 }
        d.reloadUser()
        assertTrue(d.freqOf("ভালো") > d.freqOf("পুরোনো")) // same count, used long ago: ranks lower
        assertTrue(d.freqOf("পুরোনো") > 0f)               // but it is still a known word
        // a word learned before v4.3 (no date) starts today: nothing fades at once
        java.io.File(dir, "user_t.txt").writeText("ভালো\t5\nপুরোনো\t5\nনতুন\t5")
        d.reloadUser(); assertEquals(d.freqOf("ভালো"), d.freqOf("নতুন"), 1e-4f)
        d.saveUser()
        assertEquals("ভালো\t5\nপুরোনো\t5\nনতুন\t5", java.io.File(dir, "user_t.txt").readText()) // unchanged (nothing new learned)
        assertTrue(java.io.File(dir, "user_t_seen.txt").readText().contains("নতুন\t20000"))
    }

    // ---- clipboard
    private fun photo(b: Theme): Theme { fun a(c: Int, al: Int) = (c and 0x00FFFFFF) or (al shl 24)
        return Theme(0, a(b.key, 0xB8), a(b.keyPressed, 0xE0), a(b.special, 0xC8), b.text, b.hint, b.accent, b.accentText, a(b.strip, 0x8C), 0, a(b.border, 0x99), b.dark) }
    private fun gradient(b: Theme): Theme { fun g(c: Int, al: Int) = (c and 0x00FFFFFF) or (al shl 24)
        return Theme(0, g(b.key, 0xD0), g(b.keyPressed, 0xF0), g(b.special, 0xC0), b.text, b.hint, b.accent, b.accentText, g(b.strip, 0x60), 0, g(b.border, 0x99), b.dark) }

    private fun check(name: String, th: Theme, bad: MutableList<String>) {
        val p = ClipPal.of(th)
        for (c in listOf(p.bg, p.card, p.ink, p.mut, p.chip, p.chipInk, p.accent, p.onAccent, p.danger, p.onDanger, p.toast, p.onToast))
            if ((c ushr 24) != 0xFF) bad.add("$name: translucent colour")
        for ((what, fg, bg) in ClipPal.pairs(p)) { val r = AppTheme.contrast(fg, bg); if (r < 4.5) bad.add("$name $what %.2f".format(r)) }
    }

    @Test fun clipboardIsReadableInEveryTheme() {
        val bad = ArrayList<String>()
        for ((id, v) in Themes.all) {
            val t = v.second
            check(id, t, bad); check("$id/overlay", Themes.overlay(t), bad); check("$id/photo", photo(t), bad); check("$id/gradient", gradient(t), bad)
        }
        // custom / .matrakitheme colours, including poor combinations
        val rnd = java.util.Random(43)
        repeat(400) {
            fun c() = 0xFF000000.toInt() or rnd.nextInt(0x1000000)
            val t = Themes.custom(c(), c(), c(), c())
            check("custom$it", t, bad); check("custom$it/photo", photo(t), bad)
        }
        assertTrue(bad.take(30).joinToString("\n"), bad.isEmpty())
    }

    @Test fun clipboardSafety() {
        val h = 3_600_000L
        assertTrue(ClipSafety.keep("hello", false, 5 * h, 24, 10))
        assertFalse(ClipSafety.keep("hello", false, 25 * h, 24, 10))
        assertTrue(ClipSafety.keep("hello", true, 999 * h, 24, 10))           // pinned stays
        assertFalse(ClipSafety.keep("Your code is 482913", false, 11 * 60_000L, 0, 10)) // codes go after 10 min
        assertTrue(ClipSafety.keep("Your code is 482913", false, 9 * 60_000L, 0, 10))
        assertTrue(ClipSafety.keep("482913", false, 11 * 60_000L, 0, 0))     // setting off
        assertFalse(ClipSafety.keep("4111 1111 1111 1111", false, 0, 0, 0))   // card number
        assertEquals("a\nb", ClipSafety.join(listOf("a ", "  ", "b")))
    }
}
