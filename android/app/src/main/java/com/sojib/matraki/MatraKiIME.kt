package com.sojib.matraki

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class MatraKiIME : InputMethodService(), KeyListener, HwHost {
    companion object {
        @Volatile var bn: WordDict? = null
        @Volatile var en: WordDict? = null
        @Volatile var mem: PhoneticMemory? = null
        @Volatile var enGlide: GlideDecoder? = null
        @Volatile var bnGlide: GlideDecoder? = null
        @Volatile var dictLog = ""
        /** v3.13 «মাত্রাকি এআই», the on-device language model (loaded lazily, released on memory pressure). */
        @Volatile var ai: MatraAi? = null
        @Volatile var enRequested = false
        fun writeDictLog(p: Prefs) {
            val b = bn; val e = en
            dictLog = "bn ${b?.loadMs ?: 0} ms + bigrams ${b?.bigramMs ?: 0} ms · en " +
                (if (e != null && e.ready) "${e.loadMs} ms + bigrams ${e.bigramMs} ms" else "lazy (not needed yet)")
            p.sp.edit().putString("dict_load_log", dictLog).apply()
        }
    }

    private lateinit var prefs: Prefs
    private lateinit var theme: Theme
    private var viewSig = ""
    private var bar: CandidateBar? = null
    private var kb: KeyboardView? = null
    private var content: FrameLayout? = null

    private var mode = Mode.PHONETIC
    private var layer = 0 // 0 alpha, 1 symbols, 2 symbols2
    private var shift = 0
    private var lastShiftTap = 0L
    private val roman = StringBuilder()      // phonetic buffer
    private val word = StringBuilder()       // english / probhat buffer
    private val smart = StringBuilder()      // =calc  !snippet  @date  :emoji
    private var candWords: List<String> = emptyList()
    private var defaultIdx = -1
    private var predictions = false
    private var fromGlide = false
    private var lastWord = ""
    private var undo: Pair<String, String>? = null
    private var lastSpaceAt = 0L
    private var lastEdit = 0L
    /** v4.7 (I10): composing-end selection last reported by the editor; a move away from it is a real cursor move. */
    private var expectedSelEnd = -1
    private var restricted = false
    private var selecting = false
    private var vib: Vibrator? = null
    private var audio: AudioManager? = null
    private var clipListener: ClipboardManager.OnPrimaryClipChangedListener? = null

    private val composing get() = roman.isNotEmpty() || word.isNotEmpty() || smart.isNotEmpty() || bijoyKar != null
    // Bijoy: a pre-base kar (ি ে ৈ) typed before its consonant waits here until the consonant cluster is complete
    private var bijoyKar: String? = null
    private var bijoyAt = -1
    private fun clearWord() { word.clear(); bijoyKar = null; bijoyAt = -1 }
    private var hw: HandwritingPanel? = null
    private var passwordField = false
    private var noSuggestField = false
    /** v3.21 the field asks for privacy (password / IME_FLAG_NO_PERSONALIZED_LEARNING) */
    private var privAuto = false
    /** v3.21 «প্রাইভেট মোড»: the user's switch, or by itself in private fields ([PrivateMode]) */
    private val privateOn get() = PrivateMode.active(prefs.incognito, prefs.privateAuto, privAuto)
    private val noLearn get() = restricted || noSuggestField || privateOn || privAuto || !policy.learn
    /** v4.7: private mode, or a field that itself asks for privacy: no learned history may surface (I7). */
    private val noHistory get() = privateOn || privAuto
    private var destroyed = false
    /** v4.3 what this field allows ([FieldPolicy]): suggestions are shown in «no suggestions» fields, but never auto-change text. */
    private var policy = FieldPolicy.FULL

    // ---- v4.3 «আনডু / রিডু» ([UndoHistory]): MatraKi's own history, works in any app; never in password fields
    private val undoHist = UndoHistory()
    private val undoEd = object : UndoEditor {
        override fun textBeforeCursor(n: Int): String = currentInputConnection?.getTextBeforeCursor(n, 0)?.toString() ?: ""
        override fun selectedText(): String = currentInputConnection?.getSelectedText(0)?.toString() ?: ""
        override fun replaceBefore(deleteCount: Int, insert: String) {
            val ic = currentInputConnection ?: return
            ic.beginBatchEdit(); ic.finishComposingText()
            if (deleteCount > 0) ic.deleteSurroundingText(deleteCount, 0)
            if (insert.isNotEmpty()) ic.commitText(insert, 1)
            ic.endBatchEdit()
        }
    }
    private val undoOn get() = !passwordField && currentInputConnection != null
    private fun uhBefore(k: UndoHistory.Kind) { if (k != UndoHistory.Kind.OTHER && undoOn) runCatching { undoHist.before(k, undoEd, android.os.SystemClock.uptimeMillis()) } }
    private fun uhAfter() { if (undoOn) runCatching { undoHist.after(undoEd) } }
    private inline fun withUndo(k: UndoHistory.Kind, body: () -> Unit) { uhBefore(k); try { body() } finally { uhAfter() } }
    private val queryOpen get() = emojiQuery != null || clipQuery != null || barQ != null
    /** Toolbar undo / redo (and «কার্সর ও এডিট»): our history first, else the app's own undo. */
    private fun doUndo(redo: Boolean) {
        val ic = currentInputConnection ?: return
        if (composing) { cancelSugg(); roman.clear(); clearWord(); smart.clear(); ic.finishComposingText() }
        undo = null; dropOffer()
        val ok = undoOn && runCatching { if (redo) undoHist.redo(undoEd) else undoHist.undo(undoEd) }.getOrDefault(false)
        if (!ok) {
            val done = runCatching { ic.performContextMenuAction(if (redo) android.R.id.redo else android.R.id.undo) }.getOrDefault(false)
            if (!done) CursorActions.key(if (redo) "redo" else "undo", false)?.let { k ->
                val t = android.os.SystemClock.uptimeMillis()
                ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, k.code, 0, k.meta)); ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, k.code, 0, k.meta))
            }
        }
        afterNonWord()
    }

    // ---- v4.3 «স্মার্ট টাচ»: next-letter odds for the word being typed (TouchResolver)
    private var ncKey = ""; private var ncVal: NextChars? = null
    private fun nextCharsNow(): NextChars? {
        if (restricted || noHistory || passwordField || layer != 0 || !prefs.touchCorrection) return null
        val key: String; val compute: () -> NextChars?
        when (mode) {
            Mode.ENGLISH -> { val p = word.toString().lowercase(); if (p.isEmpty()) return null; key = "e$p"
                compute = { val d = en; if (d == null || !d.ready) null else NextChars.fromWords(p, d.complete(p, 16).map { it.word to it.score }) } }
            Mode.PHONETIC -> { val p = roman.toString().lowercase(); if (p.isEmpty() || privateOn) return null; key = "p$p"
                compute = { mem?.withPrefix(p, 24)?.let { l -> NextChars.fromWords(p, l.map { it to 0f }) } } }
            Mode.PROBHAT, Mode.BORNO, Mode.JATIYA, Mode.AVRO_EASY, Mode.UNIJOY, Mode.INSCRIPT -> { val p = word.toString(); if (p.isEmpty()) return null; key = "b$p"
                compute = { val d = bn; if (d == null || !d.ready) null else NextChars.fromWords(p, d.complete(p, 16).map { it.word to it.score }, caseFold = false) } }
            else -> return null
        }
        if (key == ncKey) return ncVal
        val v = runCatching { compute() }.getOrNull()
        ncKey = key; ncVal = v
        return v
    }
    private var calDirty = false

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        prefs = Prefs(this)
        // v4.7 (I1): OTP codes are memory-only now; remove any plaintext copies older versions saved
        if (prefs.sp.contains("otp_seen") || prefs.sp.contains("otp_used"))
            prefs.sp.edit().remove("otp_seen").remove("otp_used").apply()
        prefs.sp.registerOnSharedPreferenceChangeListener(lookListener)
        // keep the 12-hour update check scheduled (off the typing path, on its own thread; never checks the network here)
        Thread { Updater.schedule(applicationContext) }.apply { priority = Thread.MIN_PRIORITY }.start()
        // v4.2 «আমার তথ্য»: opened once off the main thread (Keystore), then read from memory while typing
        Thread { runCatching { InfoStore.load(applicationContext) } }.apply { priority = Thread.NORM_PRIORITY - 1; name = "matraki-info" }.start()
        vib = if (Build.VERSION.SDK_INT >= 31) (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
              else @Suppress("DEPRECATION") (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
        audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        mode = runCatching { Mode.valueOf(prefs.mode) }.getOrDefault(Mode.PHONETIC)
        sgThread = android.os.HandlerThread("matraki-suggest").also { it.start(); sg = SafeHandler(it.looper, applicationContext) }
        if (ai == null) ai = MatraAi({ DictBin.mapAsset(applicationContext, MatraAi.ASSET) }, java.io.File(applicationContext.filesDir, MatraAi.PERSONAL))
        ai?.enabled = prefs.aiOn
        if (bn == null) {
            val b = WordDict(applicationContext, "bn_index.bin", "bn_bigrams.bin", false, true, "user_bn.txt")
            val e = WordDict(applicationContext, "en_words.bin", "en_bigrams.bin", true, false, "user_en.txt")
            val m = PhoneticMemory(applicationContext)
            val eg = GlideDecoder(applicationContext, "en_words.bin", true, 40000)
            val bg = GlideDecoder(applicationContext, "bn_rom.txt", false, 30000)
            bn = b; en = e; mem = m; enGlide = eg; bnGlide = bg
            // v3.11: off the IME's main thread; the dictionary of the layout in use loads first, glide decoders last
            val enFirst = mode == Mode.ENGLISH
            Thread {
                m.load()
                // v3.13: memory-mapped binary dictionaries; English loads only once an English layout (or English
                // words in phonetic suggestions) needs it (ensureEn)
                if (enFirst) { enRequested = true; e.load(false) }
                b.load(false)
                if (enFirst) e.loadBigrams()
                b.loadBigrams()
                EmojiData.warm(applicationContext)
                EmojiSuggest.load(applicationContext)
                // v3.12: the glide decoders load only when glide typing is on; otherwise on the first glide
                if (prefs.glide) { if (enFirst) { eg.load(); bg.load() } else bg.load() }
                writeDictLog(prefs)
                if (prefs.aiOn) ai?.ensureLoaded()
            }.apply { priority = Thread.NORM_PRIORITY - 1; name = "matraki-dict" }.start()
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipListener = ClipboardManager.OnPrimaryClipChangedListener {
            try {
                // v4.0: nothing copied from a password field, and nothing the copying app marked sensitive
                // (Android 13+ ClipDescription.EXTRA_IS_SENSITIVE: password managers, banking codes)
                if (privateOn || privAuto || restricted || passwordField || !prefs.clipHistory) return@OnPrimaryClipChangedListener
                if (ClipGuard.sensitive(cm?.primaryClipDescription?.extras)) return@OnPrimaryClipChangedListener
                val clip = cm?.primaryClip ?: return@OnPrimaryClipChangedListener
                if (ClipGuard.sensitive(clip.description?.extras)) return@OnPrimaryClipChangedListener
                if (clip.itemCount == 0) return@OnPrimaryClipChangedListener
                val t = clip.getItemAt(0)?.coerceToText(this)?.toString() ?: return@OnPrimaryClipChangedListener
                if (ClipGuard.looksSecret(t)) return@OnPrimaryClipChangedListener
                if (t.isNotBlank() && t.length <= 20000) { prefs.addClip(t); prefs.pruneClips() }
            } catch (_: Exception) {}
        }
        cm?.addPrimaryClipChangedListener(clipListener)
    }

    override fun onDestroy() {
        // v4.7 (I11): invalidate every async job first, so nothing posts into a field (or the clipboard)
        // after the user has switched keyboards
        destroyed = true
        voiceJob++; voiceGen++; secretJob++; voiceQueued = 0; vLive = false
        otp = null; secretPass = null; clearVoiceContext()
        cancelSugg(); ui.removeCallbacksAndMessages(null); sg?.removeCallbacksAndMessages(null)
        prefs.sp.unregisterOnSharedPreferenceChangeListener(lookListener)
        (getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.removePrimaryClipChangedListener(clipListener)
        recorder?.cancel(); recorder = null
        phoneVoice?.cancel(); phoneVoice = null
        tinyVoice?.cancel(); tinyVoice = null; TinyModel.unwatch(modelWatcher)
        saveLearning(); sgThread?.quitSafely(); super.onDestroy()
    }

    private fun saveLearning() { Thread { bn?.saveUser(); en?.saveUser(); mem?.save(); ai?.saveIfDirty() }.start() }

    // ---------------------------------------------------------------- v3.13 memory + background work
    /** Suggestion worker: one background thread; stale work is dropped when a newer key arrives. */
    private var sgThread: android.os.HandlerThread? = null
    private var sg: android.os.Handler? = null
    private val SG_TOKEN = Any()
    private val saveRunnable = Runnable { bn?.saveUser(); en?.saveUser(); mem?.save(); ai?.saveIfDirty() }
    /** Learned words are written in one batch 15 s after the last change (and when the keyboard closes). */
    private fun scheduleSave() { val h = sg ?: return; h.removeCallbacks(saveRunnable); h.postDelayed(saveRunnable, 15_000) }

    /** English dictionary on first need (an English layout, English words in phonetic suggestions). */
    private fun ensureEn() {
        val e = en ?: return
        if (e.ready || enRequested) return
        enRequested = true
        Thread { e.load(false); e.loadBigrams(); writeDictLog(prefs) }.apply { priority = Thread.NORM_PRIORITY - 1; name = "matraki-en" }.start()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) kb?.releaseCache()
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND || level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            saveLearning()
            rowsCache.clear()
            bn?.trimMemory(); en?.trimMemory()
            ai?.release()
            TinyEngine.unload() // v4.6: the offline voice model (~120 MB) reloads on the next mic tap
            // the English list and the glide decoders reload on next use (mapped files: a few ms)
            if (mode != Mode.ENGLISH && en?.ready == true) { en = WordDict(applicationContext, "en_words.bin", "en_bigrams.bin", true, false, "user_en.txt"); enRequested = false }
            if (enGlide?.ready == true) enGlide = GlideDecoder(applicationContext, "en_words.bin", true, 40000)
            if (bnGlide?.ready == true && !prefs.glide) bnGlide = GlideDecoder(applicationContext, "bn_rom.txt", false, 30000)
        }
    }

    // ---------------------------------------------------------------- views
    private fun currentSig() = "${prefs.theme}|${ThemeSig.of(prefs.baseTheme(this))}|${prefs.banglaFont}|${prefs.bottomPad}|${prefs.bgImage}|${prefs.bgDim}|${prefs.bgStamp}|${prefs.bgFocus}|${prefs.bgBlur}|${prefs.customSig()}|${prefs.bnFontName}|${prefs.showLogo}|${prefs.floating}|${prefs.floatW}"

    override fun onCreateInputView(): View {
        floatCard = null; floatHost = null
        val root = buildInputView()
        return if (prefs.floating) floatWrap(root) else root
    }

    private fun buildInputView(): View {
        theme = prefs.themeObj(this); viewSig = currentSig(); hw = null
        Ui.bangla = if (prefs.banglaFont) Ui.bnFont(this, prefs.bnFontName) else null
        val r = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(theme.bg); setPadding(0, 0, 0, Ui.dp(this@MatraKiIME, prefs.bottomPad.toFloat())) }
        val barH = Ui.dp(this, 46f)
        bar = CandidateBar(this, theme, barH, { i, w -> pickCandidate(CandPick.index(candWords, i, w), w) }, { id -> onTool(id) }, { i, w -> CandPick.index(candWords, i, w).let { j -> if (j >= 0) removeSuggestion(j) } }, prefs.showLogo)
        bar!!.incognito = privateOn; bar!!.fancyOn = prefs.fancy != 0
        bar!!.toolIds = prefs.toolbar; bar!!.undoButton = prefs.undoButton; bar!!.rim = if (prefs.rimOn) prefs.rimStyle else RimFx.OFF; bar!!.animScale = animScale(); bar!!.showTools()
        r.addView(bar, LinearLayout.LayoutParams(-1, barH))
        content = FrameLayout(this)
        kb = KeyboardView(this, this).also { it.theme = theme; it.banglaFace = Ui.bangla; configureKb(it) }
        strip = EmojiStrip(this, theme, Ui.dp(this, 40f), { e -> useEmoji(e) }, { showEmoji() })
        kbBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(strip, LinearLayout.LayoutParams(-1, Ui.dp(this@MatraKiIME, 40f)))
            addView(kb, LinearLayout.LayoutParams(-1, -2))
        }
        refreshStrip()
        content!!.addView(kbBox)
        r.addView(content, LinearLayout.LayoutParams(-1, -2))
        applyLayout()
        // v3.15: one background drawable for gradient, art and photo themes. It has no size of its own, so the
        // keyboard's height comes only from its keys (a photo of any shape no longer changes it).
        val base = prefs.baseTheme(this)
        val bgFile = java.io.File(filesDir, "kb_bg.jpg")
        val photo = if (prefs.bgImage && bgFile.exists()) decodeSampled(bgFile, prefs.bgBlur) else null
        val grad = prefs.gradient()
        if (photo != null) r.background = Backdrop(base, 0, false, 0, photo, prefs.bgFocus, prefs.bgDim * 255 / 100, if (theme.dark) 0 else 0xFFFFFF)
        else if (grad != 0) r.background = Backdrop(base, grad, true, 0, null, 0, 0, 0)
        else if (base.bg2 != 0 || base.art != 0) r.background = Backdrop(base, base.bg2, false, base.art, null, 0, 0, 0)
        return r
    }

    /**
     * Decodes the photo theme picture just big enough to cover the keyboard (power-of-two sampling, so a huge photo
     * never runs out of memory); «ঝাপসা» decodes it 8× smaller and lets bilinear scaling soften it.
     */
    private fun decodeSampled(f: java.io.File, soft: Boolean): android.graphics.Bitmap? = runCatching {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(f.path, o)
        val reqW = resources.displayMetrics.widthPixels.coerceAtLeast(480)
        var sample = CropMath.sampleToCover(o.outWidth, o.outHeight, reqW, reqW / 2)
        if (soft) sample *= 8
        android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    private fun configureKb(v: KeyboardView) {
        v.showPreview = prefs.popup
        val kh = Ui.dp(this, 54f) * prefs.heightPct / 100f
        if (kh != v.keyHeightPx) { v.keyHeightPx = kh; v.requestLayout() }
        v.borders = prefs.keyBorders
        v.glideTrail = prefs.glideTrail
        v.longPressMs = prefs.longPressMs.toLong()
        v.deleteRepeatMs = prefs.deleteRepeatMs.toLong()
        v.oneHand = prefs.oneHand
        v.incognito = prefs.incognito
        v.textScale = prefs.textScale / 100f
        v.radiusDp = prefs.keyRadius.toFloat()
        v.gapHdp = prefs.keyGapH / 10f
        v.gapVdp = prefs.keyGapV / 10f
        v.spaceCursor = prefs.spaceCursor
        v.swipeDelete = prefs.swipeDelete
        v.showHints = prefs.showHints
        v.swipeUp = prefs.swipeUp
        v.backlight = prefs.backlight; v.backlightLevel = prefs.backlightLevel; v.keyStyle = prefs.keyStyle
        // v3.21 split keyboard on wide screens (tablets, landscape)
        v.split = SplitLayout.active(prefs.splitKeys, resources.configuration.screenWidthDp, prefs.oneHand, prefs.floating)
        val sc = animScale()
        v.animStyle = KeyAnim.effective(prefs.animOn, prefs.keyAnim, sc)
        v.animMs = KeyAnim.duration(sc)
        // v4.1 key shape, popup shape, RGB-wave letters; toolbar shortcuts and its animated rim
        v.keyShape = prefs.keyShape; v.popupShape = prefs.popupShape; v.rgbLabels = prefs.rgbLabels; v.animScale = sc
        bar?.let { b -> b.toolIds = prefs.toolbar; b.undoButton = prefs.undoButton; b.rim = if (prefs.rimOn) prefs.rimStyle else RimFx.OFF; b.animScale = sc }
        logoAllowed = LogoLoop.allowed(prefs.logoAnim, sc, powerSave())
        bar?.logoAnim(logoAllowed, kbShown)
        // v4.3 TalkBack names, «স্মার্ট টাচ» and its learned tap offsets
        v.a11yEnglish = prefs.uiEnglish
        v.touchCorrection = prefs.touchCorrection
        v.learnTouch = !noLearn // v4.7 (I8): also on a floating rebuild, not only in onStartInputView
        if (v.nextChars == null) {
            v.nextChars = { nextCharsNow() }
            v.calibration.decode(prefs.touchCal)
            v.onCalibrated = { calDirty = true }
        }
        v.commitLook()
    }
    /** v4.5: the toolbar logo loop ([ToolbarLogoView]) runs only while the keyboard is on screen. */
    private var logoAllowed = false
    private var kbShown = false
    private fun powerSave(): Boolean = runCatching { (getSystemService(POWER_SERVICE) as android.os.PowerManager).isPowerSaveMode }.getOrDefault(false)
    private fun logoShown(on: Boolean) { kbShown = on; bar?.logoAnim(logoAllowed, on) }
    /** The phone's animator duration scale (Developer options › «অ্যানিমেশন স্কেল»); 0 turns MatraKi's animations off. */
    private fun animScale(): Float = runCatching {
        android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)

    /**
     * Optional slide-up of the keys when the keyboard opens (off by default). v3.17: it was a 36 dp, ≤ 150 ms nudge
     * that finished while Android's own keyboard-window animation was still running, so it was never seen; now the
     * keys rise about a third of their height from transparent over 200–320 ms, after the window is on screen.
     */
    override fun onWindowShown() {
        super.onWindowShown()
        logoShown(true)
        val v = content ?: return
        val sc = animScale()
        val ms = KeyAnim.openDuration(sc)
        if (!prefs.animOn || !prefs.animOpen || ms <= 0L) return
        runCatching {
            v.animate().cancel()
            val dist = maxOf(Ui.dp(this, 56f).toFloat(), (if (v.height > 0) v.height else Ui.dp(this, 240f)) * 0.35f)
            v.translationY = dist; v.alpha = 0f
            v.animate().translationY(0f).alpha(1f).setStartDelay(60).setDuration(ms)
                .setInterpolator(android.view.animation.DecelerateInterpolator(1.8f)).withLayer().start()
        }
    }
    override fun onWindowHidden() {
        super.onWindowHidden()
        logoShown(false)
        content?.let { runCatching { it.animate().cancel(); it.translationY = 0f; it.alpha = 1f } }
    }

    /**
     * v3.14: key spacing, corner roundness, letter size, height, borders and hints apply to a keyboard that is already
     * showing (e.g. Settings › «এখানে লিখে দেখুন» while moving the sliders), without reopening it.
     */
    private val lookKeys = setOf("key_gap_h", "key_gap_v", "key_gap", "key_radius", "text_scale", "height", "key_borders", "show_hints", "popup", "anim_on", "key_anim", "split_keys",
        "key_shape", "popup_shape", "rgb_labels", "rim_on", "rim_style", "toolbar_tools", "logo_anim")
    private val lookListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != null && key in lookKeys) kb?.let { v -> v.post { configureKb(v); if (key == "toolbar_tools" && barQ == null && candWords.isEmpty()) bar?.showTools() } }
    }

    private var strip: EmojiStrip? = null
    private val STRIP_MAX = 48
    private var kbBox: LinearLayout? = null
    private fun showKeyboard() { selecting = false; content?.removeAllViews(); content?.addView(kbBox); refreshStrip(); applyLayout() }
    /** Swaps the key area for a panel: commits the word being typed and leaves emoji search first. */
    private fun openPanel(v: View) {
        commitComposing(false)
        barQ = null
        if (emojiQuery != null) endEmojiSearch()
        if (clipQuery != null) endClipSearch()
        val h = panelHeight()
        content?.removeAllViews(); content?.addView(v, FrameLayout.LayoutParams(-1, h))
    }
    /**
     * v3.16: builds and opens a panel; any error is written to the crash log (Settings › About) and the keys come
     * back, so a panel can never take the keyboard down.
     */
    private inline fun safePanel(where: String, build: () -> View) {
        try { openPanel(build()) }
        catch (t: Throwable) {
            CrashLog.record(this, "panel $where", t)
            runCatching { showKeyboard() }
            toast(L("প্যানেলটি খোলা যায়নি", "Couldn't open that panel"))
        }
    }
    private fun panelHeight(): Int = kbBox?.height?.takeIf { it > 0 } ?: Ui.dp(this, 260f)

    /** Emoji row above the keys: the user's most-used emoji (frequency ranked), falling back to popular defaults. */
    private fun refreshStrip() {
        val s = strip ?: return
        // v4.7 (I7): recent/top emoji are suggestion history: no strip in private or password fields
        s.visibility = if (prefs.emojiRow && layer == 0 && !noHistory && !passwordField) android.view.View.VISIBLE else android.view.View.GONE
        if (s.visibility == android.view.View.VISIBLE) {
            // v3.15: most-used first (as many as «কয়টা ইমোজি» shows), then recent and popular ones a swipe away
            val n = prefs.emojiCount
            val seen = HashSet<String>(); val l = ArrayList<String>(STRIP_MAX)
            fun add(e: String) { if (l.size < STRIP_MAX && seen.add(e)) l.add(e) }
            prefs.topEmoji(n).forEach(::add); prefs.recentEmoji.forEach(::add); EmojiData.top().forEach(::add)
            s.setEmoji(l, n)
        }
    }
    private fun useEmoji(e: String) {
        commitComposing(false)
        currentInputConnection?.commitText(e, 1)
        if (!noLearn) prefs.countEmoji(e)
        refreshStrip()
    }

    private fun onTool(id: String) {
        when (id) {
            "emoji" -> showEmoji()
            "clip" -> safePanel("clip") { ClipPanel(this, theme, panelHeight(), prefs, { t -> withUndo(UndoHistory.Kind.INSERT) { currentInputConnection?.commitText(t, 1) } }, { showKeyboard() }, { startClipSearch() }) }
            "voice", "mic" -> startVoice()
            "mode" -> { commitComposing(false); cycleMode() }
            "undo" -> doUndo(false)
            "redo" -> doUndo(true)
            "select", "cursor" -> openCursorBar()
            "onehand" -> { prefs.oneHand = if (prefs.oneHand == 0) 2 else 0; kb?.oneHand = prefs.oneHand }
            "incognito" -> {
                prefs.incognito = !prefs.incognito; kb?.incognito = prefs.incognito; bar?.incognito = privateOn
                kb?.learnTouch = !noLearn; refreshStrip() // v4.7 (I8/I7)
                if (prefs.incognito) { otp = null; pickList = null; predictions = false; cancelSugg() }
                bar?.showTools()
                toast(if (prefs.incognito) L("প্রাইভেট মোড চালু: কিছু শেখা, সেভ বা বাইরে পাঠানো হবে না", "Private mode on: nothing is learned, saved or sent out") else L("প্রাইভেট মোড বন্ধ", "Private mode off"))
            }
            "settings" -> startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "hide" -> requestHideSelf(0)
            "convert" -> convertBanglish()
            "translate" -> openTranslate()
            "calc" -> safePanel("calc") { CalcPanel(this, theme, panelHeight(), prefs.banglaDigits, { t -> currentInputConnection?.commitText(t, 1) }, { showKeyboard() }) }
            // ---- v4.1 customizable toolbar
            "more" -> openTools()
            "theme" -> startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(SettingsActivity.EXTRA_TAB, 1))
            "resize" -> startResize()
            "floating" -> setFloating(!prefs.floating)
            "layouts" -> showLayoutPicker()
            "ai" -> openTranslate(rewrite = true)
            "qr" -> showQr()
            "myinfo" -> showMyInfo()
            "find" -> startFind()
            "secret" -> startSecret()
            "font" -> {
                prefs.fancy = (prefs.fancy + 1) % Fancy.names.size
                bar?.fancyOn = prefs.fancy != 0; bar?.showTools()
                toast(if (prefs.fancy == 0) "Normal" else Fancy.names[prefs.fancy] + if (mode != Mode.ENGLISH) "  · English লেআউটে" else "")
            }
        }
    }

    // ---------------------------------------------------------------- v4.1 tools panel, QR, find & replace, secret message
    /** «সব টুল»: every tool; the toolbar row on top is edited by Hold & drag ([ToolsView]). */
    private fun openTools() = safePanel("tools") {
        val tv = ToolsView(this, ToolPal.of(theme), prefs.uiEnglish, Ui.bangla ?: ClipPanel.tiroFace(this), prefs.toolbar, true,
            { l -> prefs.toolbar = l; bar?.toolIds = l },
            { id -> showKeyboard(); bar?.showTools(); onTool(id) },
            { showKeyboard(); bar?.showTools() })
        ScrollView(this).apply { isVerticalScrollBarEnabled = false; setBackgroundColor(ToolPal.of(theme).bg); addView(tv) }
    }

    /** A small text the bar collects from the keys (find, replace, passphrase) or the resize stepper. */
    private class BarQ(val kind: Int) {
        val raw = StringBuilder()
        var fixed = ""
        var find = ""
        var count = 0
        var secretSrc = ""
        var open = false
        var selOnly = false
        companion object { const val FIND = 1; const val REPLACE = 2; const val SECRET = 3; const val RESIZE = 4 }
    }
    private var barQ: BarQ? = null
    /** «গোপন বার্তা»: the passphrase used last in this field (memory only, gone when the keyboard closes). */
    private var secretPass: String? = null
    /** v4.7 (I4): bumped per secret run and on field change/destroy, so a slow seal/open can't land elsewhere. */
    private var secretJob = 0
    private fun barText(q: BarQ): String {
        val r = q.raw.toString()
        val typed = if (q.kind != BarQ.SECRET && mode == Mode.PHONETIC && r.any { it in 'a'..'z' || it in 'A'..'Z' }) Phonetic.convert(r, prefs.banglaDigits) else r
        return q.fixed + typed
    }
    private fun fieldText(): Pair<String, Int>? {
        val ic = currentInputConnection ?: return null
        val et = ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest().apply { hintMaxChars = 100_000 }, 0) ?: return null
        val t = et.text?.toString() ?: return null
        return t to et.startOffset
    }
    private fun replaceField(newText: String, start: Int, oldLen: Int) {
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit(); ic.setSelection(start, start + oldLen); ic.commitText(newText, 1); ic.endBatchEdit()
    }
    private fun endBarQ() { barQ = null; candWords = emptyList(); defaultIdx = -1; bar?.showTools() }
    private fun showBar(l: List<String>, def: Int) { candWords = l; defaultIdx = def; predictions = false; bar?.showCandidates(l, def) }
    private fun updateBarQ() {
        val q = barQ ?: return
        when (q.kind) {
            BarQ.FIND -> {
                val t = barText(q)
                q.count = if (t.isEmpty()) 0 else FindReplace.count(fieldText()?.first ?: "", t)
                showBar(listOf("✕ 🔍 " + t.ifEmpty { L("কী খুঁজবেন লিখুন…", "Type what to find…") },
                    L("পরের ধাপ › ${SmartTools.bnDigits(q.count.toString())}টি মিল", "Next › ${q.count} found")), if (q.count > 0) 1 else -1)
            }
            BarQ.REPLACE -> {
                val t = barText(q)
                showBar(listOf("✕ ${q.find} → " + t.ifEmpty { L("নতুন লেখা…", "new text…") },
                    L("✓ সব বদলান (${SmartTools.bnDigits(q.count.toString())})", "✓ Replace all (${q.count})"), L("‹ আবার খুঁজুন", "‹ Find again")), 1)
            }
            BarQ.SECRET -> {
                val n = q.raw.length
                showBar(listOf("✕ 🔒 " + (if (n == 0) L("পাসফ্রেজ লিখুন…", "Type the passphrase…") else "•".repeat(minOf(n, 16))),
                    if (q.open) L("🔓 খুলে পড়ুন", "🔓 Open") else L("🔒 লুকিয়ে ফেলুন", "🔒 Lock it")), if (q.open || n >= 8) 1 else -1)
            }
            BarQ.RESIZE -> showBar(listOf("✕", L("− ছোট", "− Smaller"), num(prefs.heightPct) + "%", L("+ বড়", "+ Bigger"), L("↺ আগের মতো", "↺ Reset")), -1)
        }
    }
    private fun num(n: Int) = if (prefs.uiEnglish) n.toString() else SmartTools.bnDigits(n.toString())
    private fun barQAction(i: Int) {
        val q = barQ ?: return
        if (i == 0) { endBarQ(); return }
        when (q.kind) {
            BarQ.FIND -> if (i == 1) {
                val t = barText(q)
                if (q.count <= 0) { toast(L("এই ঘরে «$t» পাওয়া যায়নি", "«$t» isn't in this field")); return }
                barQ = BarQ(BarQ.REPLACE).also { it.find = t; it.count = q.count }; updateBarQ()
            }
            BarQ.REPLACE -> when (i) {
                1 -> {
                    val (txt, start) = fieldText() ?: run { toast(L("এই ঘরের লেখা পড়া গেল না", "Couldn't read this field")); return }
                    val (out, n) = FindReplace.replaceAll(txt, q.find, barText(q))
                    if (n > 0) replaceField(out, start, txt.length)
                    toast(L("${SmartTools.bnDigits(n.toString())}টি বদলানো হয়েছে", "$n replaced")); endBarQ()
                }
                2 -> { barQ = BarQ(BarQ.FIND).also { it.fixed = q.find }; updateBarQ() }
            }
            BarQ.SECRET -> if (i == 1) runSecret(q)
            BarQ.RESIZE -> {
                prefs.heightPct = when (i) { 1 -> prefs.heightPct - 5; 3 -> prefs.heightPct + 5; 4 -> 100; else -> prefs.heightPct }
                kb?.let { configureKb(it) }; updateBarQ()
            }
        }
    }
    private fun startResize() { commitComposing(false); showKeyboard(); barQ = BarQ(BarQ.RESIZE); updateBarQ() }
    private fun startFind() {
        commitComposing(false); showKeyboard()
        if (passwordField) { toast(L("পাসওয়ার্ডের ঘরে খোঁজা যায় না", "Not in password fields")); return }
        val sel = currentInputConnection?.getSelectedText(0)?.toString()
        barQ = BarQ(BarQ.FIND).also { if (!sel.isNullOrEmpty() && sel.length <= 60 && '\n' !in sel) it.fixed = sel }
        updateBarQ()
    }
    /** v4.2 «আমার তথ্য» tool: every saved detail (one tap types it) and the date / time chips. */
    private fun showMyInfo() {
        commitComposing(false)
        val f = infoFieldNow()
        val blocked = when {
            passwordField -> L("পাসওয়ার্ডের ঘরে «আমার তথ্য» দেখানো হয় না", "«My details» are hidden in password fields")
            privateOn -> L("প্রাইভেট মোড চালু, তাই «আমার তথ্য» লুকানো", "Private mode is on, so «My details» are hidden")
            else -> null
        }
        val dates = runCatching { SmartTools.smart("@today", true, emptyList()) + SmartTools.smart("@time", true, emptyList()) }.getOrDefault(emptyList()).distinct()
        val list = InfoStore.load(applicationContext)
        safePanel("myinfo") { MyInfoPanel(this, theme, panelHeight(), prefs.uiEnglish, list, blocked, dates,
            { t -> showKeyboard(); currentInputConnection?.commitText(if (f == Field.PHONE || f == Field.NUMBER) list.firstOrNull { it.value == t }?.let { InfoMatch.insertText(it, f) } ?: t else t, 1); afterNonWord() },
            { showKeyboard(); startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra(SettingsActivity.EXTRA_SUB, "myinfo")) },
            { showKeyboard() }) }
    }

    private fun showQr() {
        commitComposing(false)
        if (passwordField) { toast(L("পাসওয়ার্ডের QR বানানো হয় না", "No QR codes of passwords")); return }
        val ic = currentInputConnection ?: return
        val sel = ic.getSelectedText(0)?.toString()
        val text = (if (!sel.isNullOrBlank()) sel else fieldText()?.first ?: ((ic.getTextBeforeCursor(3000, 0) ?: "").toString() + (ic.getTextAfterCursor(3000, 0) ?: ""))).trim()
        if (text.isEmpty()) { toast(L("QR বানাতে আগে কিছু লিখুন বা বাছাই করুন", "Type or select something to make a QR code")); return }
        if (text.toByteArray(Charsets.UTF_8).size > QrMaker.MAX_BYTES) { toast(L("লেখাটা QR-এর জন্য অনেক বড়; একটা অংশ বাছাই করুন", "Too long for a QR code; select a part")); return }
        val h = panelHeight()
        val px = maxOf(240, minOf(h - Ui.dp(this, 100f), resources.displayMetrics.widthPixels - Ui.dp(this, 40f)))
        val bmp = QrMaker.bitmap(text, px) ?: run { toast(L("QR বানানো গেল না", "Couldn't make the QR code")); return }
        safePanel("qr") { InfoPanel(this, theme, h, L("QR কোড · অন্য ফোনের ক্যামেরায় স্ক্যান করুন", "QR code · scan it with another phone"), bmp, null,
            listOf(L("কিবোর্ডে ফিরুন", "Back to keys") to { showKeyboard() }), { showKeyboard() }) }
    }
    private fun startSecret() {
        commitComposing(false); showKeyboard()
        if (passwordField) { toast(L("পাসওয়ার্ডের ঘরে গোপন বার্তা চলে না", "Not in password fields")); return }
        val ic = currentInputConnection ?: return
        val sel = ic.getSelectedText(0)?.toString()
        val clip = runCatching { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() }.getOrNull()
        val field = fieldText()?.first ?: ""
        val q = BarQ(BarQ.SECRET)
        when {
            !sel.isNullOrBlank() -> { q.secretSrc = sel; q.open = SecretBox.isSecret(sel); q.selOnly = true }
            clip != null && SecretBox.isSecret(clip) -> { q.secretSrc = clip; q.open = true }
            SecretBox.isSecret(field) -> { q.secretSrc = field; q.open = true }
            field.isNotBlank() -> { q.secretSrc = field; q.open = false }
            else -> { toast(L("আগে বার্তাটা লিখুন (লুকাতে), বা পাওয়া গোপন বার্তা কপি করুন (খুলতে)", "Write a message first (to lock it), or copy a secret message you got (to open it)")); return }
        }
        secretPass?.let { q.raw.append(it) }
        barQ = q; updateBarQ()
        toast(if (q.open) L("গোপন বার্তা পাওয়া গেছে: পাসফ্রেজ লিখে খুলুন", "Secret message found: type the passphrase to open it")
              else L("গোপন বার্তা: দুজনের জানা একটা পাসফ্রেজ লিখুন", "Secret message: type a passphrase you both know"))
    }
    /** v4.7 (D7): copy marked sensitive, so our own clipboard listener (and other apps) never store it. */
    private fun copySensitive(label: String, text: String) {
        runCatching {
            val clip = android.content.ClipData.newPlainText(label, text)
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean(ClipGuard.EXTRA_IS_SENSITIVE, true)
                putBoolean(ClipGuard.EXTRA_SENSITIVE_COMPAT, true)
            }
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
        }
    }

    private fun runSecret(q: BarQ) {
        val pass = q.raw.toString()
        if (pass.isEmpty()) { toast(L("পাসফ্রেজ লিখুন", "Type the passphrase")); return }
        // v4.7 (D15-IME): new seals need 8+ characters; opening an old message has no floor
        if (!q.open && pass.length < SecretBox.MIN_PASS) { toast(L("পাসফ্রেজ কমপক্ষে ৮ অক্ষরের দিন", "Use at least 8 characters")); return }
        secretPass = pass
        val src = q.secretSrc; val open = q.open; val selOnly = q.selOnly
        // v4.7 (I4): remember which field this belongs to; PBKDF is slow and the user may move meanwhile
        val field = fieldKey(currentInputEditorInfo); val job = ++secretJob
        endBarQ()
        val main = android.os.Handler(mainLooper)
        Thread {
            val res = runCatching { if (open) SecretBox.open(src, pass) else SecretBox.seal(src.trim(), pass) }
            main.post {
                val e = res.exceptionOrNull()
                if (e != null) { toast(if (e is SecretBox.Bad) L(e.bn, e.en) else L("কাজটা হলো না", "That didn't work")); return@post }
                val out = res.getOrThrow()
                val sameField = !destroyed && job == secretJob && !passwordField && fieldKey(currentInputEditorInfo) == field
                if (!sameField) {
                    // never replace (or reveal in) whatever field is focused now
                    if (open) toast(L("ঘর বদলে গেছে, গোপন বার্তাটা আবার খুলুন", "The field changed; open the secret message again"))
                    else { copySensitive("MatraKi", out); toast(L("ঘর বদলে গেছে, লুকানো বার্তাটা কপি হয়েছে", "The field changed; the locked message was copied")) }
                    return@post
                }
                if (open) {
                    safePanel("secret") { InfoPanel(this, theme, panelHeight(), L("🔓 গোপন বার্তা (শুধু আপনি দেখছেন)", "🔓 Secret message (only you see this)"), null, out,
                        listOf(L("কপি", "Copy") to {
                            copySensitive("MatraKi", out) // v4.7 (D7): decrypted text never enters clipboard history
                            toast(L("কপি হয়েছে", "Copied"))
                        }, L("বন্ধ", "Close") to { showKeyboard() }), { showKeyboard() }) }
                } else {
                    val ic = currentInputConnection
                    // the field must still hold exactly what was sealed; edits meanwhile are not overwritten
                    val unchanged = if (selOnly) ic?.getSelectedText(0)?.toString() == src else fieldText()?.first == src
                    if (ic != null && unchanged) {
                        if (selOnly) ic.commitText(out, 1)
                        else fieldText()?.let { (t, st) -> replaceField(out, st, t.length) }
                        toast(L("লুকানো হয়েছে। পাঠান; যিনি পাবেন তিনি মাত্রা-কী-তে একই পাসফ্রেজ দিয়ে খুলবেন", "Locked. Send it; the other person opens it in MatraKi with the same passphrase"))
                    } else {
                        copySensitive("MatraKi", out)
                        toast(L("লেখা বদলে গেছে, লুকানো বার্তাটা কপি হয়েছে", "The text changed; the locked message was copied"))
                    }
                }
            }
        }.apply { name = "matraki-secret" }.start()
    }

    override fun onOneHand(action: Int) {
        if (action == 2) { prefs.oneHand = 0; setFloating(true); return }
        prefs.oneHand = if (action == 0) 0 else if (prefs.oneHand == 1) 2 else 1
        kb?.oneHand = prefs.oneHand
    }

    // ---------------------------------------------------------------- v3.12 floating keyboard
    private var floatCard: View? = null
    private var floatHost: FrameLayout? = null

    private fun setFloating(on: Boolean) {
        commitComposing(false)
        prefs.floating = on
        toast(if (on) L("ভাসমান কিবোর্ড: উপরের দাগ ধরে টেনে সরান", "Floating keyboard: drag the top handle to move it") else L("কিবোর্ড আবার নিচে", "Keyboard docked"))
        setInputView(onCreateInputView())
    }

    /** Wraps the keyboard in a transparent full-width host: a smaller card the user drags by its handle. */
    private fun floatWrap(root: View): View {
        val dm = resources.displayMetrics
        val hostH = (dm.heightPixels * 0.62f).toInt()
        val cardW = dm.widthPixels * prefs.floatW / 100
        val host = FrameLayout(this).apply { setBackgroundColor(0) }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.bgStroke(theme.bg.let { if (android.graphics.Color.alpha(it) == 0) 0xFF0A0B0C.toInt() else it }, Ui.dp(this@MatraKiIME, 16f).toFloat(), theme.border, Ui.dp(this@MatraKiIME, 1f))
            clipToOutline = true
            elevation = Ui.dp(this@MatraKiIME, 8f).toFloat()
        }
        val handleH = Ui.dp(this, 26f)
        val handle = FrameLayout(this)
        handle.addView(View(this).apply { background = Ui.bg(theme.hint, Ui.dp(this@MatraKiIME, 3f).toFloat()) },
            FrameLayout.LayoutParams(Ui.dp(this, 46f), Ui.dp(this, 5f), android.view.Gravity.CENTER))
        handle.addView(android.widget.TextView(this).apply {
            text = "⤓"; setTextColor(theme.accent); gravity = android.view.Gravity.CENTER; textSize = 17f
            contentDescription = L("কিবোর্ড নিচে ফেরান", "Dock the keyboard"); setOnClickListener { setFloating(false) }
        }, FrameLayout.LayoutParams(Ui.dp(this, 44f), -1, android.view.Gravity.END))
        card.addView(handle, LinearLayout.LayoutParams(-1, handleH))
        card.addView(root, LinearLayout.LayoutParams(-1, -2))
        val lp = FrameLayout.LayoutParams(cardW, -2)
        host.addView(card, lp)
        floatHost = host; floatCard = card
        bar?.availW = cardW; bar?.showTools()
        fun place() {
            val maxX = (host.width - card.width).coerceAtLeast(0)
            val maxY = (host.height - card.height).coerceAtLeast(0)
            val x = if (prefs.floatX < 0) maxX / 2 else prefs.floatX.coerceIn(0, maxX)
            val y = if (prefs.floatY < 0) maxY else prefs.floatY.coerceIn(0, maxY)
            if (lp.leftMargin != x || lp.topMargin != y) { lp.leftMargin = x; lp.topMargin = y; card.layoutParams = lp }
        }
        host.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place() }
        var dx = 0f; var dy = 0f
        handle.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { dx = ev.rawX - lp.leftMargin; dy = ev.rawY - lp.topMargin; true }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val maxX = (host.width - card.width).coerceAtLeast(0); val maxY = (host.height - card.height).coerceAtLeast(0)
                    lp.leftMargin = (ev.rawX - dx).toInt().coerceIn(0, maxX); lp.topMargin = (ev.rawY - dy).toInt().coerceIn(0, maxY)
                    card.layoutParams = lp; true
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> { prefs.floatX = lp.leftMargin; prefs.floatY = lp.topMargin; true }
                else -> false
            }
        }
        host.layoutParams = android.view.ViewGroup.LayoutParams(-1, hostH)
        return host
    }

    /** Floating: the app is not resized and only the card takes touches; the rest of the host passes through. */
    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        val card = floatCard; val host = floatHost
        if (!prefs.floating || card == null || host == null || !card.isAttachedToWindow || isFullscreenMode) return
        val decor = window?.window?.decorView ?: return
        val h = decor.height
        if (h <= 0) return
        val loc = IntArray(2); card.getLocationInWindow(loc)
        outInsets.contentTopInsets = h
        outInsets.visibleTopInsets = h
        outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(loc[0], loc[1], loc[0] + card.width, loc[1] + card.height)
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    /**
     * v3.12 «লেখার টুলস»: translation (online) plus offline Bijoy ⇄ Unicode and সাধু ⇄ চলিত of the selection, the current
     * line or the clipboard, and quick Bangla date / digit tools. The online part is blocked in incognito, when
     * translation is off and in restricted fields; the offline converters always work.
     */
    private fun openTranslate(rewrite: Boolean = false) {
        commitComposing(false)
        val ic = currentInputConnection ?: return
        val sel = ic.getSelectedText(0)?.toString()
        val line = (ic.getTextBeforeCursor(4000, 0)?.toString() ?: "").substringAfterLast('\n')
        val clip = if (restricted || passwordField) null else runCatching {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        }.getOrNull()?.takeIf { it.isNotBlank() && it.length <= 20000 }
        val block = when {
            privateOn -> L("প্রাইভেট মোড চালু, তাই অনুবাদ বন্ধ (লেখা বাইরে পাঠানো হয় না)। বিজয় ও সাধু-চলিত রূপান্তর অফলাইনে চলে।", "Private mode is on, so translation is off (nothing leaves the phone). Bijoy and Sadhu-Cholit work offline.")
            !prefs.translateOn -> L("অনুবাদ বন্ধ আছে। চালু করুন: সেটিংস › প্রাইভেসি ও ডেটা", "Translation is off. Turn it on: Settings › Privacy & data")
            restricted -> L("এই ঘরে অনুবাদ চলে না", "Translation doesn't work in this field")
            else -> null
        }
        val wholeSel = !sel.isNullOrBlank()
        // v3.21 «রিরাইট»: the text before the cursor (up to Rewrite.MAX_CHARS); never in password fields or private mode
        val before = if (passwordField) "" else (ic.getTextBeforeCursor(Rewrite.MAX_CHARS + 400, 0)?.toString() ?: "")
        val rwBlock = Rewrite.blocked(passwordField, privateOn, prefs.uiEnglish)
        val en = prefs.uiEnglish
        safePanel("translate") { SmartPanel(this, theme, panelHeight(), prefs.uiEnglish, if (passwordField) null else sel, if (passwordField) "" else line, clip, block, { out, fromClip, src ->
            val c = currentInputConnection
            if (c != null) {
                when {
                    fromClip -> c.commitText(out, 1)
                    wholeSel -> c.commitText(out, 1)
                    else -> {
                        if (c.getTextBeforeCursor(src.length, 0)?.toString() == src) c.deleteSurroundingText(src.length, 0)
                        c.commitText(out, 1)
                    }
                }
            }
            showKeyboard(); afterNonWord()
        }, { out ->
            runCatching { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("MatraKi", out)) }
            toast(L("কপি হয়েছে", "Copied"))
        }, { q -> quickTool(q) }, { showKeyboard() },
            before = before, rewriteBlock = rwBlock, rewriteMode = prefs.sp.getString("rewrite_mode", "polite") ?: "polite",
            saveRewriteMode = { m -> prefs.sp.edit().putString("rewrite_mode", m).apply() },
            rewriter = { m, text, cb -> if (privateOn || passwordField) cb(null, rwBlock) else Rewrite.run(prefs.activeKey, m, text, en, cb) },
            onRewriteInsert = { out, fromSel, src ->
                val c = currentInputConnection
                if (c != null) {
                    if (fromSel) c.commitText(out, 1)
                    else {
                        c.beginBatchEdit()
                        if (c.getTextBeforeCursor(src.length, 0)?.toString() == src) c.deleteSurroundingText(src.length, 0)
                        c.commitText(out, 1); c.endBatchEdit()
                    }
                }
                showKeyboard(); afterNonWord()
            }, startRewrite = rewrite) }
    }

    /** Quick tools of the smart panel: today's date (Bangla, Gregorian + বঙ্গাব্দ), the Bangabda date, ১২৩ ⇄ 123. */
    private fun quickTool(q: String) {
        val ic = currentInputConnection ?: return
        when (q) {
            "date" -> { ic.commitText(SmartTools.banglaDate() + " (" + SmartTools.bongabdo() + ")", 1); showKeyboard(); afterNonWord() }
            "bong" -> { ic.commitText(SmartTools.bongabdo(), 1); showKeyboard(); afterNonWord() }
            "digits" -> {
                val sel = ic.getSelectedText(0)?.toString()
                if (!sel.isNullOrEmpty() && sel.any { it in '0'..'9' || it in '০'..'৯' }) {
                    ic.commitText(if (sel.any { it in '০'..'৯' }) SmartTools.asciiDigits(sel) else SmartTools.bnDigits(sel), 1)
                } else {
                    // the number right before the cursor flips too
                    val before = ic.getTextBeforeCursor(40, 0)?.toString().orEmpty()
                    val m = Regex("[0-9০-৯][0-9০-৯.,:/-]*$").find(before)
                    if (m != null) {
                        val n = m.value
                        ic.deleteSurroundingText(n.length, 0)
                        ic.commitText(if (n.any { it in '০'..'৯' }) SmartTools.asciiDigits(n) else SmartTools.bnDigits(n), 1)
                    }
                }
                prefs.banglaDigits = !prefs.banglaDigits
                toast(if (prefs.banglaDigits) L("এখন থেকে বাংলা সংখ্যা ১২৩", "Bangla digits ১২৩ from now") else L("এখন থেকে ইংরেজি সংখ্যা 123", "English digits 123 from now"))
                showKeyboard(); applyLayout()
            }
        }
    }

    /** Banglish → বাংলা: converts the selected text, or the current line before the cursor. */
    private fun convertBanglish() {
        commitComposing(false)
        val ic = currentInputConnection ?: return
        val sel = ic.getSelectedText(0)?.toString()
        val src = if (!sel.isNullOrEmpty()) sel else (ic.getTextBeforeCursor(2000, 0)?.toString() ?: "").substringAfterLast('\n')
        if (src.none { it in 'a'..'z' || it in 'A'..'Z' }) { toast("রূপান্তর করার মতো Banglish লেখা নেই"); return }
        val out = Regex("[A-Za-z]+").replace(src) { m -> banglishWord(m.value) }
        if (sel.isNullOrEmpty()) ic.deleteSurroundingText(src.length, 0)
        ic.commitText(out, 1)
        toast("বাংলায় রূপান্তর হয়েছে")
    }
    private fun banglishWord(r: String): String {
        SmartTools.phoneticSpecial(r)?.let { return it }
        if (!noHistory) mem?.get(r)?.let { return it } // v4.7 (I7)
        val raw = Phonetic.convert(r, prefs.banglaDigits)
        val d = bn?.phonetic(raw, 1)?.firstOrNull()?.takeIf { !noHistory || bn?.isLearned(it.word) != true }
        val w = if (d != null && d.dist <= 1.0f) d.word else raw
        return if (prefs.spellFix) SmartTools.spelling[w] ?: w else w
    }

    // ---------------------------------------------------------------- emoji search
    private var emojiQuery: StringBuilder? = null
    private fun startEmojiSearch() { commitComposing(false); showKeyboard(); emojiQuery = StringBuilder(); updateEmojiSearch() }
    private fun endEmojiSearch() { emojiQuery = null; candWords = emptyList(); bar?.showTools() }

    // ---------------------------------------------------------------- v3.20 clipboard search (typed on the keys, results in the bar)
    private var clipQuery: StringBuilder? = null
    private var clipHits: List<String> = emptyList()
    private fun startClipSearch() { commitComposing(false); showKeyboard(); clipQuery = StringBuilder(); updateClipSearch() }
    private fun endClipSearch() { clipQuery = null; clipHits = emptyList(); candWords = emptyList(); bar?.showTools() }
    private fun updateClipSearch() {
        val q = clipQuery ?: return
        val pins = prefs.pins
        val all = pins + prefs.clips.filter { it !in pins }
        val qs = q.toString().trim()
        clipHits = (if (qs.isEmpty()) all else all.filter { it.contains(qs, true) || SmartTools.asciiDigits(it).contains(SmartTools.asciiDigits(qs)) }).take(12)
        val head = "✕ 🔍 " + (if (q.isEmpty()) L("ক্লিপবোর্ডে খুঁজুন…", "Search clipboard…") else q.toString())
        candWords = listOf(head) + clipHits.map { c -> c.replace(Regex("\\s+"), " ").trim().let { if (it.length > 26) it.take(25) + "…" else it } }
        defaultIdx = -1
        bar?.showCandidates(candWords, -1)
    }
    private fun updateEmojiSearch() {
        val q = emojiQuery ?: return
        val res = if (q.isBlank()) (if (noHistory || passwordField) EmojiData.top().take(12) else prefs.topEmoji(12)) else EmojiKw.search(this, q.toString())
        candWords = listOf("✕ 🔍 " + (if (q.isEmpty()) "ইমোজি খুঁজুন…" else q.toString())) + res
        defaultIdx = -1
        bar?.showCandidates(candWords, -1)
    }

    private fun showEmoji() {
        // v4.7 (I7): the panel lists recent/top emoji, so it stays shut in private and password fields
        if (passwordField) { toast(L("পাসওয়ার্ডের ঘরে ইমোজি চলে না", "No emoji in password fields")); return }
        if (noHistory) { toast(L("প্রাইভেট মোডে সাম্প্রতিক ইমোজি দেখানো হয় না", "Recent emoji are hidden in private mode")); return }
        safePanel("emoji") {
        EmojiPanel(this, theme, panelHeight(), prefs, { e -> withUndo(UndoHistory.Kind.INSERT) { currentInputConnection?.commitText(e, 1) }; if (!noLearn && e.isNotBlank() && !e.contains(' ')) prefs.countEmoji(e) },
            { sendKey(KeyEvent.KEYCODE_DEL) }, { showKeyboard() }, { startEmojiSearch() }) }
    }

    /** v3.21 «কার্সর ও এডিট»: drawn arrows, home/end, select word/all, copy, cut, paste, undo/redo, delete. */
    private fun openCursorBar() {
        selecting = false
        safePanel("cursor") { CursorPanel(this, theme, panelHeight(), prefs.uiEnglish, { selecting }) { a -> if (a == "back") showKeyboard() else cursorAction(a) } }
    }

    private fun cursorAction(a: String) {
        val ic = currentInputConnection ?: return
        if (a == "undo" || a == "redo") { doUndo(a == "redo"); return }
        if (a == "paste" || a == "cut") { if (composing) commitComposing(false); uhBefore(UndoHistory.Kind.INSERT); cursorAction0(a, ic); uhAfter(); return }
        cursorAction0(a, ic)
    }
    private fun cursorAction0(a: String, ic: android.view.inputmethod.InputConnection) {
        if (composing) commitComposing(false)
        when (a) {
            "select" -> { selecting = !selecting; return }
            "word" -> {
                val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: ""; val after = ic.getTextAfterCursor(64, 0)?.toString() ?: ""
                val r = CursorActions.wordAt(before, after)
                val et = ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
                if (et != null && (r[0] != 0 || r[1] != 0)) {
                    val cur = et.startOffset + maxOf(et.selectionStart, et.selectionEnd)
                    ic.setSelection(cur - r[0], cur + r[1]); selecting = true
                }
                return
            }
            "del" -> { val sel = ic.getSelectedText(0); if (!sel.isNullOrEmpty()) ic.commitText("", 1) else sendKey(KeyEvent.KEYCODE_DEL); return }
            "copy", "cut" -> { if (ic.getSelectedText(0).isNullOrEmpty()) { toast(L("আগে লেখা বাছাই করুন («শব্দ» বা «সব»)", "Select some text first («Word» or «All»)")); return } }
        }
        val menu = CursorActions.menu(a)
        if (menu != null) {
            val ok = ic.performContextMenuAction(menu)
            if (a == "copy" || a == "cut") toast(L(if (a == "copy") "কপি হয়েছে" else "কাট হয়েছে", if (a == "copy") "Copied" else "Cut"))
            if (ok || (a != "undo" && a != "redo")) { if (a == "all") selecting = true; if (a == "cut" || a == "paste") selecting = false; return }
        }
        val k = CursorActions.key(a, selecting) ?: return
        val t = android.os.SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, k.code, 0, k.meta))
        ic.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, k.code, 0, k.meta))
    }

    private fun editAction(a: String) {
        val ic = currentInputConnection ?: return
        fun arrow(code: Int) {
            if (selecting) {
                ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, KeyEvent.META_SHIFT_ON))
                ic.sendKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, KeyEvent.META_SHIFT_ON))
            } else sendKey(code)
        }
        when (a) {
            "left" -> arrow(KeyEvent.KEYCODE_DPAD_LEFT); "right" -> arrow(KeyEvent.KEYCODE_DPAD_RIGHT)
            "up" -> arrow(KeyEvent.KEYCODE_DPAD_UP); "down" -> arrow(KeyEvent.KEYCODE_DPAD_DOWN)
            "home" -> arrow(KeyEvent.KEYCODE_MOVE_HOME); "end" -> arrow(KeyEvent.KEYCODE_MOVE_END)
            "select" -> selecting = !selecting
            "selectall" -> ic.performContextMenuAction(android.R.id.selectAll)
            "copy" -> ic.performContextMenuAction(android.R.id.copy)
            "cut" -> ic.performContextMenuAction(android.R.id.cut)
            "paste" -> ic.performContextMenuAction(android.R.id.paste)
            "del" -> { val sel = ic.getSelectedText(0); if (!sel.isNullOrEmpty()) ic.commitText("", 1) else sendKey(KeyEvent.KEYCODE_DEL) }
            "case" -> transformSelection { t ->
                if (t.none { it.isLetter() && it.lowercaseChar() != it.uppercaseChar() }) { toast("বাংলা লেখায় বড়/ছোট হাতের অক্ষর নেই"); null }
                else {
                    val title = t.split(' ').joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }
                    when { t == t.uppercase() -> t.lowercase(); t == title -> t.uppercase(); else -> title }
                }
            }
            "digits" -> transformSelection { t ->
                if (t.none { it in '0'..'9' || it in '০'..'৯' }) { toast("সিলেক্ট করা লেখায় কোনো সংখ্যা নেই"); null }
                else if (t.any { it in '০'..'৯' }) SmartTools.asciiDigits(t) else SmartTools.bnDigits(t)
            }
            "count" -> {
                val sel = ic.getSelectedText(0)?.toString()
                val t = if (!sel.isNullOrEmpty()) sel else ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)?.text?.toString()
                    ?: ((ic.getTextBeforeCursor(10000, 0)?.toString() ?: "") + (ic.getTextAfterCursor(10000, 0)?.toString() ?: ""))
                val words = t.split(Regex("\\s+")).count { w -> w.any { it.isLetterOrDigit() } }
                val chars = t.codePointCount(0, t.length)
                toast((if (!sel.isNullOrEmpty()) "সিলেক্ট করা অংশ · " else "") + "শব্দ: ${SmartTools.bnDigits(words.toString())} · অক্ষর: ${SmartTools.bnDigits(chars.toString())}")
            }
            "date" -> ic.commitText(if (mode == Mode.ENGLISH) java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.US).format(java.util.Date()) else SmartTools.banglaDate(), 1)
            "time" -> ic.commitText(if (mode == Mode.ENGLISH) java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date())
                else SmartTools.smart("@time", true, emptyList()).firstOrNull() ?: "", 1)
        }
    }

    /** Replaces the selected text with f(text) and keeps it selected. */
    private fun transformSelection(f: (String) -> String?) {
        val ic = currentInputConnection ?: return
        val sel = ic.getSelectedText(0)?.toString()
        if (sel.isNullOrEmpty()) { toast("আগে লেখা সিলেক্ট করুন (সিলেক্ট বা সব সিলেক্ট)"); return }
        val out = f(sel) ?: return
        val et = ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        val start = if (et != null) et.startOffset + minOf(et.selectionStart, et.selectionEnd) else -1
        ic.beginBatchEdit(); ic.commitText(out, 1); if (start >= 0) ic.setSelection(start, start + out.length); ic.endBatchEdit()
    }

    private fun L(bn: String, e: String) = if (prefs.uiEnglish) e else bn

    /** Bangla voice: the voice language is বাংলা, or it follows the layout and a Bangla layout is on. */
    private fun voiceBangla(): Boolean = when (prefs.voiceLang) {
        "bn" -> true
        "en" -> false
        else -> if (mode == Mode.HANDWRITING) prefs.hwLang != "en" else mode != Mode.ENGLISH && mode != Mode.ARABIC
    }

    /**
     * Voice typing (v3.10 hybrid). «স্মার্ট» (default): Bangla through the phone's own recognizer (Google) inside the
     * keyboard, English through Whisper on Groq. «শুধু ফোনের ভয়েস» / «শুধু Whisper» force one engine.
     * Whisper falls back to the phone's voice when there is no key or it is cooling down after a 429 / bad key.
     */
    private fun startVoice() {
        if (passwordField) { toast(L("পাসওয়ার্ডের ঘরে ভয়েস টাইপিং বন্ধ", "Voice typing is off in password fields")); return }
        if (recorder != null) { finishWhisper(); return }
        if (phoneVoice != null) { phoneVoice?.stop(); return }
        if (tinyVoice != null) { tinyVoice?.stop(); return }
        if (voicePanel != null) return
        commitComposing(false)
        // v4.6 offline voice (tinyasr): Settings › ভয়েস «অটো» / «অফলাইন (tinyasr)» / «অনলাইন (Google)»
        val vb = voiceBangla()
        when (AsrChoice.pick(prefs.voiceAsr, vb, TinyModel.ready(this), TinyAsrNative.available, privateOn,
            privateOn && voiceEngineFor(vb) == OfflineVoice.Engine.ON_DEVICE)) {
            AsrChoice.Pick.TINY -> { startTinyVoice(); return }
            AsrChoice.Pick.NEED_MODEL -> { askModel(); return }
            AsrChoice.Pick.NONE -> { toast(L("প্রাইভেট মোডে শুধু অফলাইন ভয়েস চলে। সেটিংস › ভয়েস থেকে অফলাইন ভয়েস মডেল নামান।", "Private mode allows only offline voice. Download the offline voice model in Settings › Voice.")); return }
            AsrChoice.Pick.PHONE -> {}
        }
        // v3.21 private mode: only the phone's on-device recognizer (nothing leaves the phone)
        if (privateOn) {
            if (voiceEngineFor(voiceBangla()) == OfflineVoice.Engine.ON_DEVICE) { startPhoneVoice(); return }
            toast(L("প্রাইভেট মোডে শুধু ফোনের অফলাইন ভয়েস চলে, সেটা এই ফোনে পাওয়া যায়নি", "Private mode allows only the phone's offline voice, which isn't available here")); return
        }
        val whisperOk = prefs.whisperReady && android.os.SystemClock.elapsedRealtime() >= whisperPausedUntil
        val wantWhisper = when (prefs.voiceEngine) {
            "whisper" -> true
            "phone" -> false
            else -> !voiceBangla() // smart: Google for Bangla, Whisper for English
        }
        if (wantWhisper && whisperOk) { startWhisper(); return }
        startPhoneVoice()
    }

    private fun micAllowed() = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun askMic() {
        try {
            startActivity(Intent(this, MicPermissionActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS))
        } catch (_: Exception) { toast(L("মাইকের অনুমতি দিন: ফোনের সেটিংস › অ্যাপ › মাত্রা-কী › অনুমতি", "Allow the microphone: phone Settings › Apps › MatraKi › Permissions")) }
    }

    // v3.12 live dictation state: the text said so far (after commands / auto punctuation) shown as composing text
    private val vText = StringBuilder()
    private var vLead = ""
    private var vLive = false
    private var vBangla = true
    private val vAlts = ArrayList<String>()

    /** The phone's own recognizer (Google): inside the keyboard's VoicePanel, else the RecognizerIntent activity. */
    /** v3.21 which recognizer: on-device (offline pack), the normal one preferring offline, or none (private mode). */
    private fun voiceEngineFor(bangla: Boolean): OfflineVoice.Engine {
        val lang = if (bangla) "bn-BD" else "en-US"
        val sdk = Build.VERSION.SDK_INT
        return OfflineVoice.choose(sdk, prefs.voiceOffline, OfflineVoice.onDeviceAvailable(this), PhoneVoice.offlineLangs, lang, privateOn)
    }

    private fun startPhoneVoice() {
        val bangla = voiceBangla()
        val lang = if (bangla) "bn-BD" else "en-US"
        if (!micAllowed()) { askMic(); return }
        val engine = voiceEngineFor(bangla)
        val strict = privateOn
        if (strict && engine != OfflineVoice.Engine.ON_DEVICE) return
        if (!strict && !PhoneVoice.available(this) && engine != OfflineVoice.Engine.ON_DEVICE) { startVoiceActivity(lang); return }
        val silence = prefs.voiceSilenceS.coerceIn(0, 10)
        lateinit var panel: VoicePanel
        lateinit var pv: PhoneVoice
        val long = prefs.voiceLong
        panel = VoicePanel(this, theme, panelHeight(), prefs.banglaDigits, silence, { pv.stop() }, { cancelPhoneVoice(keep = false) }, prefs.uiEnglish, google = true, long = long)
        vText.setLength(0); vAlts.clear(); vBangla = bangla; vOffline = false; voiceGen++; voiceQueued = 0
        val ic0 = currentInputConnection
        val b1 = ic0?.getTextBeforeCursor(1, 0)
        vLead = if (!b1.isNullOrEmpty() && !b1[0].isWhitespace()) " " else ""
        vLive = prefs.voiceLive && !restricted && ic0 != null
        pv = PhoneVoice(this, lang, if (silence > 0) silence * 1000 else 3000,
            onReady = { panel.listening() },
            onLevel = { l -> panel.level(l) },
            onPartial = { t -> panel.partial(t); if (phoneVoice === pv) livePartial(t) },
            onSegment = { alts, conf -> if (phoneVoice === pv) voiceSegment(alts, conf, bangla) },
            onEnd = { heard -> if (phoneVoice === pv) { phoneVoice = null; voiceSessionEnd(heard, bangla) } },
            // v4.7 (V16-IME): PhoneVoice flushes the partial first; deliver it like other terminal errors
            onPermission = { if (phoneVoice === pv) { phoneVoice = null
                if (vText.isNotEmpty() || voiceQueued > 0) voiceSessionEnd(true, bangla) else { dropLive(); closeWhisper() }
                askMic() } },
            onUnavailable = { _ -> if (phoneVoice === pv) { phoneVoice = null; dropLive(); closeWhisper()
                if (strict) toast(L("ফোনের অফলাইন বাংলা ভয়েস চালু হলো না", "The phone's offline voice didn't start")) else startVoiceActivity(lang) } },
            bias = voiceBias(bangla), continuous = long, preferOffline = prefs.voiceOffline,
            onDevice = engine == OfflineVoice.Engine.ON_DEVICE, strictOffline = strict)
        voiceField = fieldKey(currentInputEditorInfo)
        voiceBefore = currentInputConnection?.getTextBeforeCursor(200, 0)?.toString().orEmpty()
        phoneVoice = pv; voicePanel = panel
        panel.onGone = { if (voicePanel === panel) { if (phoneVoice != null) cancelPhoneVoice(keep = true) else voicePanel = null } }
        openPanel(panel)
        if (!pv.start()) { phoneVoice = null; closeWhisper(); if (strict) toast(L("ফোনের অফলাইন বাংলা ভয়েস চালু হলো না", "The phone's offline voice didn't start")) else startVoiceActivity(lang) }
    }

    /** Recognizer hints (Android 13+): the user's most-typed words, then the most common dictionary words (≤ 100). */
    private fun voiceBias(bangla: Boolean): ArrayList<String> {
        val out = LinkedHashSet<String>()
        // v3.20: the user's own spellings and tech / AI names first (ChatGPT, Gemini, Claude …)
        TechVocab.biasWords(customVocab(), bangla, 40).forEach { out.add(it) }
        voiceVocab(bangla).take(40).forEach { out.add(it) }
        val d = if (bangla) bn else en
        runCatching { d?.topWords(100) }.getOrNull()?.forEach { if (out.size < 100 && it.length > 1) out.add(it) }
        return ArrayList(out)
    }

    private var vocabSrc: String? = null
    private var vocabParsed: List<TechVocab.Custom> = emptyList()
    /** v3.20: the user's own voice words (Settings › ভয়েস), parsed once per change. */
    private fun customVocab(): List<TechVocab.Custom> {
        val t = prefs.voiceCustomVocab
        if (t != vocabSrc) { vocabSrc = t; vocabParsed = TechVocab.parseCustom(t) }
        return vocabParsed
    }
    /** v3.20: ChatGPT, Gemini, Claude … spelled one way (and the user's «heard = write» corrections). */
    private fun fixNames(t: String): String = runCatching { TechVocab.correct(t, prefs.voiceBrandStyle, customVocab()) }.getOrDefault(t)

    /** The user's most-typed words for the voice language (recognizer biasing, Whisper prompt, cleanup vocabulary). */
    private fun voiceVocab(bangla: Boolean): List<String> =
        if (noHistory) emptyList() else runCatching { (if (bangla) bn else en)?.topUser(60) ?: emptyList() }.getOrDefault(emptyList())

    private fun showLive(extra: String) {
        if (!vLive) return
        val ic = currentInputConnection ?: return
        if (!sameVoiceFieldLive(extra.length)) return
        val body = vText.toString() + (if (extra.isNotEmpty()) (if (vText.isNotEmpty() && vText.last() != '\n') " " else "") + extra else "")
        ic.setComposingText(if (body.isEmpty()) "" else vLead + body, 1)
    }
    private fun livePartial(t: String) = showLive(VoiceNorm.offline(fixNames(BnNorm.nukta(t)), vBangla))

    /** One finished utterance: best of the N alternatives, voice commands, auto end mark, Bangla digits. */
    private fun voiceSegment(alts: List<String>, conf: FloatArray?, bangla: Boolean) {
        // v3.13: with the on-device model on, every segment goes through the worker (keeps their order) and the
        // model scores the alternatives by how well they continue the text before them
        val h = sg
        if (h != null && aiOn && (alts.size > 1 || voiceQueued > 0)) {
            voiceQueued++
            val gen = voiceGen // v4.7 (V4): a cancelled session's segments must not reappear
            val a = ai; val ctx = contextWords().let { c -> if (bangla) c else c.map { it.lowercase() } }
            h.post {
                val sc = if (alts.size > 1 && a != null) FloatArray(alts.size) { i -> if (i < 5) a.sentenceScore(ctx, if (bangla) alts[i] else alts[i].lowercase()) ?: Float.NaN else Float.NaN } else null
                ui.post { if (gen == voiceGen && !destroyed) { voiceQueued--; voiceSegmentPicked(alts, conf, bangla, sc) } }
            }
            return
        }
        voiceSegmentPicked(alts, conf, bangla, null)
    }
    private var voiceQueued = 0
    /** v4.7 (V4): bumped on every voice start/cancel; async segment posts check it before applying. */
    private var voiceGen = 0

    private fun voiceSegmentPicked(alts: List<String>, conf: FloatArray?, bangla: Boolean, aiScores: FloatArray?) {
        val d = if (bangla) bn else en
        val pick = if (d != null && d.ready && alts.size > 1) VoiceRank.pick(alts, conf,
            { w -> d.contains(if (bangla) w else w.lowercase()) }, { w -> d.freqOf(if (bangla) w else w.lowercase()) },
            { a, b -> d.bigramCount(if (bangla) a else a.lowercase(), if (bangla) b else b.lowercase()) }, aiScores) else 0
        var raw = fixNames(BnNorm.nukta(alts.getOrElse(pick) { alts.firstOrNull().orEmpty() }).trim())
        if (raw.isEmpty()) return
        vAlts.clear(); vAlts.addAll(alts)
        if (prefs.voiceClean) raw = VoiceClean.clean(raw, end = false)
        if (prefs.banglaDigits && bangla) raw = VoiceText.bnDigits(raw)
        if (vOffline) raw = VoiceNorm.offline(raw, bangla) // v4.7 (V2): «।.» / fillers, no AI cleanup offline
        val r = VoiceCmd.apply(vText.toString(), raw, bangla, prefs.voiceCommands, prefs.voiceAutoPunct)
        vText.setLength(0); vText.append(r.text)
        if (r.deleteBefore > 0) deleteWordsBefore(r.deleteBefore)
        if (vLive) showLive("") else voicePanel?.partial(vText.toString())
    }

    /** «মুছে ফেলো» with nothing dictated yet: deletes words before the cursor (outside the dictation). */
    private fun deleteWordsBefore(n: Int) {
        val ic = currentInputConnection ?: return
        if (vLive) ic.setComposingText("", 1)
        repeat(n) {
            val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
            var k = before.length
            while (k > 0 && before[k - 1].isWhitespace()) k--
            while (k > 0 && !before[k - 1].isWhitespace()) k--
            if (before.length - k > 0) ic.deleteSurroundingText(before.length - k, 0)
        }
        val b1 = ic.getTextBeforeCursor(1, 0)
        vLead = if (!b1.isNullOrEmpty() && !b1[0].isWhitespace()) " " else ""
        voiceBefore = ic.getTextBeforeCursor(200, 0)?.toString().orEmpty()
    }

    /** End of the session: AI cleanup of everything said (else the local result), then it is committed. */
    private fun voiceSessionEnd(heard: Boolean, bangla: Boolean, gen: Int = voiceGen) {
        if (gen != voiceGen || destroyed) return // v4.7 (V4): cancelled while segments were queued
        // segments still being scored on the worker come first (same queue order)
        if (voiceQueued > 0) { val h = sg; if (h != null) { h.post { ui.post { voiceSessionEnd(heard, bangla, gen) } }; return } }
        if (!vOffline) PhoneVoice.probeOffline(this, if (bangla) "bn-BD" else "en-US")
        val said = vText.toString().trim()
        if (!heard || said.isEmpty()) { dropLive(); clearVoiceContext(); toast(L("কিছু শোনা যায়নি", "Nothing was heard")); closeWhisper(); return }
        val key = prefs.activeKey
        // v4.6: offline (tinyasr) dictation stays on the phone: no AI cleanup online (tinyasr adds । , ? itself)
        val ai = prefs.voiceAiClean && key.isNotBlank() && !noHistory && !vOffline
        val digits = prefs.banglaDigits
        fun finalize(t: String) = fixNames(VoiceNorm.offline(if (digits) VoiceText.bnDigits(t) else t, bangla))
        if (!ai) { closeWhisper(); deliverVoice(finalize(said)); return }
        voicePanel?.busy(cleanup = true)
        val id = ++voiceJob
        val ctx = VoiceText.Ctx(voiceBefore, (customVocab().map { it.write } + voiceVocab(bangla)).distinct(), if (said.length < 400) ArrayList(vAlts) else emptyList())
        Thread {
            val out = (try { Groq.cleanup(key, said, ctx) } catch (_: Exception) { null }) ?: said
            ui.post {
                if (id != voiceJob) return@post
                closeWhisper()
                deliverVoice(finalize(out.ifBlank { said }))
            }
        }.start()
    }

    /** Puts the final dictation in place of the live composing text (or commits it when nothing was shown live). */
    private fun deliverVoice(t: String) {
        if (destroyed) { vText.setLength(0); vLive = false; clearVoiceContext(); return }
        val ic = currentInputConnection
        if (vLive && ic != null && !passwordField && sameVoiceFieldLive(t.length)) {
            val end = if (t.endsWith("\n")) "" else " "
            ic.setComposingText(vLead + t + end, 1); ic.finishComposingText()
            vText.setLength(0); vLive = false; clearVoiceContext(); afterNonWord(); return
        }
        vText.setLength(0); vLive = false
        deliverWhisper(t)
    }

    /** Removes the live composing text (✕ cancel). */
    private fun dropLive() {
        if (vLive && fieldKey(currentInputEditorInfo) == voiceField) currentInputConnection?.let { it.setComposingText("", 1); it.finishComposingText() }
        vText.setLength(0); vLive = false
    }

    // ---------------------------------------------------------------- v4.6 offline voice (tinyasr)
    private var tinyVoice: TinyVoice? = null
    /** The dictation running now is tinyasr's: its text never goes to the AI cleanup (nothing leaves the phone). */
    private var vOffline = false
    private var modelAskAt = 0L

    private fun startTinyVoice() {
        if (!micAllowed()) { askMic(); return }
        val bangla = true
        val silence = prefs.voiceSilenceS.coerceIn(0, 10)
        val long = prefs.voiceLong
        lateinit var panel: VoicePanel
        lateinit var tv: TinyVoice
        panel = VoicePanel(this, theme, panelHeight(), prefs.banglaDigits, silence, { tv.stop() }, { cancelTinyVoice(keep = false) }, prefs.uiEnglish,
            google = true, long = long, engineName = L("অফলাইন ভয়েস", "Offline voice"))
        vText.setLength(0); vAlts.clear(); vBangla = bangla; vOffline = true; voiceGen++; voiceQueued = 0
        val ic0 = currentInputConnection
        val b1 = ic0?.getTextBeforeCursor(1, 0)
        vLead = if (!b1.isNullOrEmpty() && !b1[0].isWhitespace()) " " else ""
        vLive = prefs.voiceLive && !restricted && ic0 != null
        val bias = (TechVocab.biasWords(customVocab(), true, 40) + voiceVocab(true).take(40)).distinct()
        tv = TinyVoice(this,
            onReady = { panel.listening() },
            onLevel = { l -> panel.level(l) },
            onPartial = { t -> panel.partial(VoiceNorm.offline(t, bangla)); if (tinyVoice === tv) livePartial(t) },
            onSegment = { alts, conf -> if (tinyVoice === tv) voiceSegment(alts, conf, bangla) },
            onEnd = { heard -> if (tinyVoice === tv) { tinyVoice = null; voiceSessionEnd(heard, bangla) } },
            onPermission = { if (tinyVoice === tv) { tinyVoice = null; dropLive(); closeWhisper(); askMic() } },
            onUnavailable = { _ -> if (tinyVoice === tv) { tinyVoice = null; dropLive(); closeWhisper(); tinyFallback() } },
            bias = bias, continuous = long,
            quietMs = if (long) 8000L else (if (silence > 0) silence * 1000L else 3000L).coerceAtLeast(1500L))
        voiceField = fieldKey(currentInputEditorInfo)
        // fingerprint for same-field delivery (I9); offline dictation never sends it anywhere (D5)
        voiceBefore = currentInputConnection?.getTextBeforeCursor(200, 0)?.toString().orEmpty()
        tinyVoice = tv; voicePanel = panel
        panel.onGone = { if (voicePanel === panel) { if (tinyVoice != null) cancelTinyVoice(keep = true) else voicePanel = null } }
        openPanel(panel)
        if (!tv.start()) { tinyVoice = null; closeWhisper(); tinyFallback() }
    }

    /** tinyasr couldn't start (no library for this phone, model damaged…): the phone's recognizer, unless private. */
    private fun tinyFallback() {
        vOffline = false
        if (privateOn) { toast(L("অফলাইন ভয়েস চালু হলো না", "Offline voice didn't start")); return }
        toast(L("অফলাইন ভয়েস চালু হলো না, ফোনের ভয়েস চালু হলো", "Offline voice didn't start; using the phone's voice"))
        startPhoneVoice()
    }

    private fun cancelTinyVoice(keep: Boolean = false) {
        voiceJob++; voiceGen++; voiceQueued = 0
        tinyVoice?.cancel(); tinyVoice = null
        if (keep && vText.isNotEmpty() && vLive) { currentInputConnection?.finishComposingText(); vText.setLength(0) } else dropLive()
        vLive = false; clearVoiceContext()
        closeWhisper(); vOffline = false
    }

    private val modelWatcher = object : TinyModel.Watcher {
        override fun progress(done: Long, total: Long) {}
        override fun finished(r: TinyModel.Result) {
            TinyModel.unwatch(this)
            if (r == TinyModel.Result.OK) Toast.makeText(this@MatraKiIME, L("✓ অফলাইন ভয়েস তৈরি। মাইক চাপুন, ইন্টারনেট ছাড়াই বাংলায় বলুন।", "✓ Offline voice is ready. Tap the mic and speak Bangla, no internet needed."), Toast.LENGTH_LONG).show()
            else Toast.makeText(this@MatraKiIME, TinyModel.resultText(r, prefs.uiEnglish), Toast.LENGTH_LONG).show()
        }
    }

    /** The model isn't on the phone yet: the first tap explains (size), a second tap within 15 s starts the download. */
    private fun askModel() {
        val mb = SmartTools.bnDigits(((TinyModel.downloadBytes + 524_288) / 1_048_576).toString())
        if (TinyModel.running) { toast(L("অফলাইন ভয়েস মডেল নামছে (${SmartTools.bnDigits((TinyModel.done * 100 / TinyModel.downloadBytes).toString())}%)…", "Downloading the offline voice model (${TinyModel.done * 100 / TinyModel.downloadBytes}%)…")); return }
        val now = android.os.SystemClock.elapsedRealtime()
        if (modelAskAt != 0L && now - modelAskAt < 15_000) {
            modelAskAt = 0
            TinyModel.watch(modelWatcher); TinyModel.start(this)
            Toast.makeText(this, L("অফলাইন ভয়েস মডেল নামছে ($mb MB)। শেষ হলে জানাব।", "Downloading the offline voice model (${(TinyModel.downloadBytes + 524_288) / 1_048_576} MB). I'll tell you when it's ready."), Toast.LENGTH_LONG).show()
            return
        }
        modelAskAt = now
        Toast.makeText(this, L("ইন্টারনেট ছাড়া বাংলায় বলে লিখতে একবার $mb MB মডেল নামাতে হবে। নামাতে আবার মাইক চাপুন (Wi-Fi ভালো)। সেটিংস › ভয়েস থেকেও নামানো যায়।",
            "Offline Bangla voice needs a one-time ${(TinyModel.downloadBytes + 524_288) / 1_048_576} MB model. Tap the mic again to download it (Wi-Fi is best), or use Settings › Voice."), Toast.LENGTH_LONG).show()
    }

    /** ✕ drops what was said; hiding the keyboard keeps what was already dictated. */
    private fun cancelPhoneVoice(keep: Boolean = false) {
        voiceJob++; voiceGen++; voiceQueued = 0
        phoneVoice?.cancel(); phoneVoice = null
        if (keep && vText.isNotEmpty() && vLive) { currentInputConnection?.finishComposingText(); vText.setLength(0) } else dropLive()
        vLive = false; clearVoiceContext()
        closeWhisper()
        PhoneVoice.probeOffline(this, if (vBangla) "bn-BD" else "en-US")
    }

    /** The old full-screen RecognizerIntent dialog (v3.7), for phones whose recognizer can't run inside the keyboard. */
    private fun startVoiceActivity(lang: String) {
        val probe = VoiceInput.intent(lang)
        if (packageManager.queryIntentActivities(probe, 0).isEmpty()) {
            Toast.makeText(this, L("ভয়েস টাইপিং পাওয়া যায়নি। Google অ্যাপ বা স্পিচ সার্ভিস চালু করুন।", "No voice typing found. Turn on the Google app or a speech service."), Toast.LENGTH_LONG).show(); return
        }
        VoiceInput.targetPkg = currentInputEditorInfo?.packageName
        voiceField = fieldKey(currentInputEditorInfo) // v4.7 (I9): commitVoice checks this, not just the package
        voiceBefore = currentInputConnection?.getTextBeforeCursor(200, 0)?.toString().orEmpty()
        try {
            startActivity(Intent(this, VoiceActivity::class.java).putExtra("lang", lang)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS))
        } catch (_: Exception) { toast(L("ভয়েস টাইপিং চালু করা গেল না", "Couldn't start voice typing")) }
    }

    // ---------------------------------------------------------------- Whisper voice (v3.8)
    private var voicePanel: VoicePanel? = null
    private var recorder: VoiceRecorder? = null
    private var phoneVoice: PhoneVoice? = null
    private var voiceJob = 0
    private var voiceField: String? = null
    private var voiceHint = ""
    private var voiceBefore = ""
    private var voiceVocabW: List<String> = emptyList()
    /** After a 429 or a rejected key, mic taps go straight to the phone's voice until this time (elapsedRealtime). */
    private var whisperPausedUntil = 0L
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    /** v4.7 (I9): package + field id + input type + field name/hint (fieldId alone is -1/shared in many apps). */
    private fun fieldKey(i: EditorInfo?) = if (i == null) null
        else "${i.packageName}/${i.fieldId}/${i.inputType}/${i.fieldName ?: ""}/${i.hintText?.toString() ?: ""}"
    /** Drops captured field context (D5) once a voice session is over. */
    private fun clearVoiceContext() { voiceBefore = ""; voiceHint = ""; voiceVocabW = emptyList() }
    /**
     * v4.7 (I9): is the focused field still the one dictation started in? Static identity plus, when we
     * captured text before the cursor, that text must still be there (live composing sits after it).
     */
    private fun sameVoiceFieldLive(extraLen: Int = 0): Boolean {
        if (fieldKey(currentInputEditorInfo) != voiceField) return false
        if (voiceBefore.isEmpty()) return true
        val before = currentInputConnection?.getTextBeforeCursor(voiceBefore.length + vLead.length + vText.length + extraLen + 16, 0)?.toString() ?: return true
        return before.contains(voiceBefore)
    }
    /** Non-live delivery: the text before the cursor must be unchanged since dictation started. */
    private fun sameVoiceFieldExact(lenientEmpty: Boolean = false): Boolean {
        if (fieldKey(currentInputEditorInfo) != voiceField) return false
        if (voiceBefore.isEmpty()) {
            if (lenientEmpty) return true
            return currentInputConnection?.getTextBeforeCursor(1, 0).isNullOrEmpty()
        }
        val before = currentInputConnection?.getTextBeforeCursor(maxOf(200, voiceBefore.length), 0)?.toString()
        if (before.isNullOrEmpty()) return lenientEmpty
        return before == voiceBefore || before.endsWith(voiceBefore) || voiceBefore.endsWith(before)
    }

    private fun voiceLangCode(): String? = when (prefs.voiceLang) {
        "auto" -> null
        "bn" -> "bn"
        "en" -> "en"
        else -> if (mode == Mode.ARABIC) null else if (if (mode == Mode.HANDWRITING) prefs.hwLang != "en" else mode != Mode.ENGLISH) "bn" else "en"
    }

    private fun startWhisper() {
        if (!micAllowed()) { askMic(); return }
        val silence = prefs.voiceSilenceS.coerceIn(0, 10)
        lateinit var panel: VoicePanel
        panel = VoicePanel(this, theme, panelHeight(), prefs.banglaDigits, silence, { finishWhisper() }, { cancelWhisper() }, prefs.uiEnglish)
        val maxS = prefs.voiceMaxS
        val rec = VoiceRecorder(cacheDir, silence * 1000, maxS * 1000, { l -> panel.level(l) }) { reason ->
            when (reason) {
                VoiceRecorder.Reason.NO_SPEECH -> { toast("কিছু শোনা যায়নি"); cancelWhisper() }
                VoiceRecorder.Reason.MAX -> { toast("${if (prefs.banglaDigits) SmartTools.bnDigits(maxS.toString()) else maxS} সেকেন্ড পূর্ণ, এবার লিখছি"); finishWhisper() }
                VoiceRecorder.Reason.SILENCE -> finishWhisper()
            }
        }
        if (!rec.start()) { toast("মাইক চালু করা গেল না। অন্য কোনো অ্যাপ মাইক ব্যবহার করছে কি না দেখুন।"); return }
        recorder = rec; voicePanel = panel; voiceGen++; voiceQueued = 0; vLive = false
        voiceField = fieldKey(currentInputEditorInfo)
        voiceBefore = currentInputConnection?.getTextBeforeCursor(200, 0)?.toString().orEmpty()
        val wBangla = voiceLangCode() == "bn"
        voiceVocabW = (customVocab().map { it.write } + voiceVocab(wBangla)).distinct()
        // v3.20: Whisper's prompt also names the tech / AI brands so it spells them (ChatGPT, not «চ্যাট জিপিটি»)
        voiceHint = VoiceText.whisperPrompt(voiceBefore, (TechVocab.promptWords(customVocab()) + voiceVocabW).distinct())
        panel.onGone = { if (voicePanel === panel) { if (recorder != null) cancelWhisper() else voicePanel = null } }
        openPanel(panel)
    }

    /** ✓ / silence: stop recording, transcribe (and tidy) off the main thread, then commit. */
    private fun finishWhisper() {
        val rec = recorder ?: return
        recorder = null
        val durMs = rec.elapsedMs
        val f = rec.stop() // null when no voice level was ever detected: silent clips are never uploaded
        if (f == null) { toast("কিছু শোনা যায়নি"); closeWhisper(); return }
        voicePanel?.busy()
        val id = ++voiceJob
        val key = prefs.activeKey; val own = prefs.usingOwnKey; val model = VoiceText.sttModel(prefs.voiceFast, durMs)
        val lang = voiceLangCode(); val hint = voiceHint; val ai = prefs.voiceAiClean; val local = prefs.voiceClean
        val cctx = VoiceText.Ctx(voiceBefore, voiceVocabW); val digits = prefs.banglaDigits; val cmds = prefs.voiceCommands
        val brandStyle = prefs.voiceBrandStyle; val custom = customVocab()
        Thread {
            var out: String? = null; var err: GroqError? = null
            try {
                val raw0 = Groq.transcribeBest(key, f, model, lang, hint)
                // v3.12: spoken commands («comma», «new line», «দাঁড়ি» …) also work with Whisper
                val raw = if (cmds && raw0.isNotBlank()) VoiceCmd.apply("", raw0, lang == "bn" || Translator.hasBangla(raw0), true, false).text else raw0
                out = if (raw.isBlank()) "" else (if (ai) Groq.cleanup(key, raw, cctx) else null) ?: if (local) VoiceClean.clean(raw) else raw.trim()
                out = runCatching { TechVocab.correct(out!!, brandStyle, custom) }.getOrDefault(out)
                if (digits) out = VoiceText.bnDigits(out!!)
            } catch (e: GroqError) { err = e } catch (e: Exception) { err = GroqError(GroqError.Kind.OTHER, 0, e.toString()) }
            finally { f.delete() }
            ui.post {
                if (id != voiceJob) return@post
                closeWhisper()
                val e = err
                when {
                    e != null -> whisperFailed(e, own)
                    out.isNullOrBlank() -> toast("কিছু শোনা যায়নি")
                    else -> deliverWhisper(out!!)
                }
            }
        }.start()
    }

    /** 401/403, 429 and network errors fall back to the phone's voice (the user just says it again); others only toast. */
    private fun whisperFailed(e: GroqError, own: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        val msg = when (e.kind) {
            GroqError.Kind.RATE -> { whisperPausedUntil = now + 60_000; "Whisper ব্যস্ত, ফোনের ভয়েস চালু হলো" }
            GroqError.Kind.KEY -> { whisperPausedUntil = now + 10 * 60_000
                if (own) "আপনার Groq কী কাজ করছে না (সেটিংস › ভয়েস), ফোনের ভয়েস চালু হলো" else "Whisper এখন পাওয়া যাচ্ছে না, ফোনের ভয়েস চালু হলো" }
            GroqError.Kind.NET -> "Whisper-এ পৌঁছানো গেল না, ফোনের ভয়েস চালু হলো"
            GroqError.Kind.TOO_LARGE -> { toast("রেকর্ডিং খুব বড়, ছোট করে বলুন।"); return }
            GroqError.Kind.OTHER -> { Toast.makeText(this, "লেখা বানানো গেল না" + (if (e.code > 0) " (কোড ${e.code})" else "") + "। আবার চেষ্টা করুন।", Toast.LENGTH_LONG).show(); return }
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        if (!passwordField && fieldKey(currentInputEditorInfo) == voiceField) startPhoneVoice()
    }

    private fun deliverWhisper(t: String) {
        val ic = currentInputConnection
        if (destroyed) { clearVoiceContext(); return }
        if (ic == null || passwordField || !sameVoiceFieldExact()) {
            // the user moved to another field meanwhile: don't type into it, keep the text on the clipboard
            copySensitive("MatraKi voice", t) // same sensitive copy as commitVoice: dictated text stays out of clipboard history
            clearVoiceContext()
            toast("লেখাটা কপি হয়েছে, যেখানে চান পেস্ট করুন"); return
        }
        val b = ic.getTextBeforeCursor(1, 0)
        val lead = if (!b.isNullOrEmpty() && !b[0].isWhitespace()) " " else ""
        ic.commitText(lead + t + " ", 1)
        clearVoiceContext()
        afterNonWord()
    }

    private fun closeWhisper() {
        val p = voicePanel
        voicePanel = null
        val c = content
        if (p != null && c != null && c.childCount > 0 && c.getChildAt(0) === p) showKeyboard()
    }

    private fun cancelWhisper() {
        voiceJob++; voiceGen++; voiceQueued = 0; vLive = false
        recorder?.cancel(); recorder = null
        clearVoiceContext()
        closeWhisper()
    }

    /** Commits a finished voice result into the field that has focus again. */
    private fun commitVoice(info: EditorInfo?) {
        if (destroyed) return
        val t = VoiceInput.take(info?.packageName)?.let { fixNames(it) } ?: return
        // v4.7 (I9): same field as when dictation started, not merely the same app; never a password field
        if (passwordField || (info != null && PrivateMode.isPassword(info.inputType)) || !sameVoiceFieldExact(lenientEmpty = true)) {
            copySensitive("MatraKi voice", t); clearVoiceContext()
            toast(L("লেখাটা কপি হয়েছে, যেখানে চান পেস্ট করুন", "Copied; paste it where you want it")); return
        }
        val ic = currentInputConnection ?: run { copySensitive("MatraKi voice", t); clearVoiceContext(); return }
        val b = ic.getTextBeforeCursor(1, 0)
        val lead = if (!b.isNullOrEmpty() && !b[0].isWhitespace()) " " else ""
        ic.commitText(lead + t + " ", 1)
        clearVoiceContext()
        afterNonWord()
    }

    // ---------------------------------------------------------------- handwriting (HwHost)
    private fun hwHeight(): Int {
        val h = kbBox?.height ?: 0
        if (h > 0) return h
        val keyH = Ui.dp(this, 54f) * prefs.heightPct / 100f
        return (keyH * (if (prefs.numberRow) 5 else 4) + if (prefs.emojiRow) Ui.dp(this, 40f) else 0).toInt()
    }
    override fun hwStrokeStart() { if (composing) commitComposing(false) }
    override fun hwResult(cands: List<String>) {
        val ic = currentInputConnection ?: return
        clearWord(); word.append(cands[0])
        lastEdit = System.currentTimeMillis(); ic.setComposingText(cands[0], 1)
        candWords = cands; defaultIdx = 0; predictions = false
        bar?.showCandidates(cands, 0)
    }
    override fun hwBlocked(): String? = when {
        passwordField -> "পাসওয়ার্ডের ঘরে হাতে লেখা বন্ধ"
        privateOn -> L("প্রাইভেট মোড চালু: হাতে লেখা অনলাইনে চেনা হয়, তাই বন্ধ", "Private mode is on: handwriting is recognised online, so it's off")
        else -> null
    }
    override fun hwSpace() { hw?.pad?.clear(); doSpace() }
    override fun hwDelete() { doDelete() }
    override fun hwEnter() { hw?.pad?.clear(); onSpecial(Key("⏎", KType.ENTER)) }
    override fun hwCycleMode() { commitComposing(false); cycleMode() }
    override fun hwPicker() { showLayoutPicker() }
    override fun hwSymbols() { commitComposing(false); hw?.pad?.clear(); layer = 1; applyLayout() }
    override fun hwLangChanged(lang: String) { commitComposing(false) } // v3.16: no popup (the pad's own language button shows it)
    override fun hwFeedback() { feedback(null) }

    private val rowsCache = HashMap<String, List<List<Key>>>()
    private fun applyLayout() {
        val v = kb ?: return
        val c = content
        if (mode == Mode.HANDWRITING && layer == 0 && c != null) {
            val p = hw ?: HandwritingPanel(this, this, prefs, Ui.bangla ?: Ui.bnFont(this, "tiro")).also { hw = it }
            if (c.childCount == 0 || c.getChildAt(0) !== p) {
                c.removeAllViews(); (p.parent as? android.view.ViewGroup)?.removeView(p)
                c.addView(p, FrameLayout.LayoutParams(-1, hwHeight()))
            }
            p.refreshLang()
            return
        }
        if (c != null && hw != null && c.childCount > 0 && c.getChildAt(0) === hw) { hw?.pad?.clear(); c.removeAllViews(); c.addView(kbBox) }
        if (mode == Mode.ENGLISH) ensureEn()
        // v3.14: each layout is built once per keyboard session and reused (switching ABC ⇄ 123 or reopening the
        // keyboard no longer rebuilds every Key, and an unchanged layout keeps its cached key bitmap)
        val rk = "$layer|$mode|${prefs.numberRow}|${prefs.banglaDigits}|$phoneField"
        val rows = rowsCache.getOrPut(rk) { when (layer) {
            1 -> Layouts.symbols(mode)
            2 -> Layouts.symbols2(mode)
            3 -> Layouts.numpad(phoneField)
            else -> {
                val base = when (mode) { Mode.ENGLISH -> Layouts.english(); Mode.PHONETIC -> Layouts.phonetic(); Mode.PROBHAT -> Layouts.probhat(); Mode.UNIJOY -> Layouts.unijoy(); Mode.BORNO -> Layouts.borno()
                    Mode.JATIYA -> Layouts.jatiya(); Mode.BIJOY -> Layouts.bijoy(); Mode.INSCRIPT -> Layouts.inscript(); Mode.AVRO_EASY -> Layouts.avroEasy()
                    Mode.HANDWRITING -> Layouts.english(); Mode.ARABIC -> Layouts.arabic() }
                if (!prefs.numberRow) base
                else if (mode == Mode.ARABIC) listOf(Layouts.arabicNumberRow(prefs.banglaDigits)) + base
                else listOf(Layouts.numberRow(mode != Mode.ENGLISH && prefs.banglaDigits)) + base
            }
        } }
        v.numberRowIndex = if (layer == 0 && prefs.numberRow) 0 else -1
        refreshStrip()
        v.rows = rows
        v.shift = shift
        v.glideEnabled = prefs.glide && layer == 0 && !restricted && (mode == Mode.ENGLISH || mode == Mode.PHONETIC)
        v.spaceLabel = if (!prefs.spaceLabel) "" else if (mode == Mode.ENGLISH) "MatraKi · English" else if (mode == Mode.ARABIC) "MatraKi · العربية" else "মাত্রা-কী · ${mode.title}"
    }

    // ---------------------------------------------------------------- lifecycle
    /** Would [info] be a restricted field (password / e-mail / URI / number / phone / date)? */
    private fun fieldRestricted(info: EditorInfo): Boolean {
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val v = info.inputType and InputType.TYPE_MASK_VARIATION
        return cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME ||
            (cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_URI ||
                v == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || v == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS))
    }

    /**
     * v4.7 (V3): switching fields while dictating (keyboard view stays up) cancels the session and drops
     * the text — above all into a password/restricted field, where it must not land on the clipboard either.
     */
    private fun cancelVoiceIfFieldChanged(info: EditorInfo, restarting: Boolean) {
        val active = recorder != null || phoneVoice != null || tinyVoice != null
        val asyncOnly = !active && voicePanel != null // Whisper transcription / AI cleanup still running
        if (!active && !asyncOnly) return
        val changed = fieldKey(info) != voiceField
        val intoRestricted = !restarting && fieldRestricted(info)
        // a live session cannot survive a fresh input start (hide already cancels it), so !restarting
        // with a live recorder/recognizer means the field changed even if the identity looks the same
        if (active && !restarting || changed || intoRestricted) {
            if (recorder != null || asyncOnly) cancelWhisper()
            if (phoneVoice != null) cancelPhoneVoice(keep = false)
            if (tinyVoice != null) cancelTinyVoice(keep = false)
            voiceJob++; voiceGen++; voiceQueued = 0; vLive = false; vText.setLength(0); clearVoiceContext()
        }
    }

    /** v4.7 (I13): no candidate/picker/spell/offer state may leak into the next field. */
    private fun clearStaleCandidates() {
        candWords = emptyList(); defaultIdx = -1; predictions = false; pickList = null
        spellList = null; spellOffer = null; snipChip = null; xchips = emptyList()
        offerChip = null; offerText = null; expectedSelEnd = -1
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        // v4.7 (I5): finish the composing word in the editor before clearing our buffers, so the next
        // keystroke cannot replace it; (I12) the secret passphrase does not travel to a new field
        if (composing) runCatching { currentInputConnection?.finishComposingText() }
        cancelSugg()
        if (!restarting) secretPass = null
        roman.clear(); clearWord(); smart.clear(); undo = null; lastWord = ""; fromGlide = false
        undoHist.clear(); ncKey = ""; ncVal = null
        // a voice result may come back while the keyboard view stays hidden: commit it into the refocused field
        val v = (attribute?.inputType ?: 0) and InputType.TYPE_MASK_VARIATION
        val pw = PrivateMode.isPassword(attribute?.inputType ?: 0)
        // v4.0: known before the keyboard view shows, so a copy in a password field never reaches the history
        passwordField = pw
        if (!pw && attribute != null && attribute.inputType != 0) commitVoice(attribute)
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        cancelVoiceIfFieldChanged(info, restarting) // v4.7 (V3)
        if (!restarting) { secretPass = null; secretJob++ } // v4.7 (I12/I4)
        clearStaleCandidates() // v4.7 (I13)
        if (viewSig.isNotEmpty() && viewSig != currentSig()) setInputView(onCreateInputView())
        kb?.let { configureKb(it) }
        cacheFeedback(); cancelSugg(); wordCtx = null; xCtx = null
        ai?.enabled = prefs.aiOn
        if (prefs.aiStamp != seenAiStamp) { seenAiStamp = prefs.aiStamp; sg?.post { ai?.let { a -> val lm = a.lm; if (a.ready && lm != null) a.personal.load(lm.tok) } } }
        val cls = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        restricted = false; layer = 0; phoneField = false; passwordField = false
        noSuggestField = cls == InputType.TYPE_CLASS_TEXT && (info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        emojiQuery = null; clipQuery = null; barQ = null; selecting = false; otp = null; pickList = null
        privAuto = PrivateMode.fieldAsks(info.inputType, info.imeOptions)
        policy = FieldPolicy.of(info.inputType, info.imeOptions)
        if (!restarting) undoHist.clear()
        bar?.incognito = privateOn; bar?.fancyOn = prefs.fancy != 0
        var forceEnglish = false
        when (cls) {
            // number / phone / date fields: number pad with ASCII digits, no suggestions or learning
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_DATETIME -> { layer = 3; restricted = true; passwordField = PrivateMode.isPassword(info.inputType) }
            InputType.TYPE_CLASS_PHONE -> { layer = 3; restricted = true; phoneField = true }
            InputType.TYPE_CLASS_TEXT -> {
                if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_URI ||
                    variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) { restricted = true; forceEnglish = true }
                passwordField = variation == InputType.TYPE_TEXT_VARIATION_PASSWORD || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            }
        }
        kb?.learnTouch = !noLearn
        mode = if (forceEnglish) Mode.ENGLISH else runCatching { Mode.valueOf(if (prefs.startMode != "LAST" && !restarting) prefs.startMode else prefs.mode) }.getOrDefault(Mode.PHONETIC)
        kb?.enterLabel = enterLabel(info)
        shift = 0; updateAutoCap()
        val c = content; if (c != null && (c.childCount == 0 || c.getChildAt(0) !== kbBox)) { c.removeAllViews(); c.addView(kbBox); refreshStrip() }
        applyLayout()
        bar?.showTools()
        logoShown(true)
        if (prefs.dictStamp != seenDictStamp) { seenDictStamp = prefs.dictStamp; bn?.reloadUser(); en?.reloadUser(); mem?.reload(); kb?.calibration?.decode(prefs.touchCal); calDirty = false }
        if (!restricted || cls == InputType.TYPE_CLASS_NUMBER) showOtp()
        // v4.2 «আমার তথ্য»: an empty e-mail / phone / address / name field offers the saved ones of that kind
        offerChip = null; offerText = null; xchips = emptyList()
        if (otp == null) {
            val f = infoFieldNow()
            val empty = currentInputConnection?.getTextBeforeCursor(1, 0).isNullOrEmpty()
            if (empty && f != Field.BLOCKED && prefs.infoChips) {
                val l = InfoMatch.offers(InfoStore.cached(), f).map { e -> Xchip(InfoCodec.chip(e), InfoMatch.insertText(e, f), 0, e.type.ordinal + 1) }
                if (l.isNotEmpty()) showX(l)
            }
        }
        // v3.20 pre-warm: load the model (if needed) and run it once on the text before the cursor, off the main thread,
        // so the first suggestion in this field doesn't pay for it
        if (aiOn) { val ctx0 = runCatching { contextWords() }.getOrDefault(emptyList()); val a0 = ai
            sg?.post { runCatching { if (a0 != null && a0.ensureLoaded()) a0.predictNext(ctx0, emptyList(), 3) { false } } } }
        commitVoice(info)
    }
    private var phoneField = false

    private var seenDictStamp = -1L
    private var seenAiStamp = -1L
    private var otp: String? = null
    // v4.7 (I1): OTP seen/used state is memory-only (never SharedPreferences / cloud backup), cleared on use/expiry
    private var otpSeenCode: String? = null; private var otpSeenAt = 0L
    private var otpUsedCode: String? = null; private var otpUsedAt = 0L
    /** A verification code copied in the last 2 minutes (v4.2, was 3) shows as a one-tap chip. */
    private fun showOtp() {
        otp = null
        // never in password/PIN, private or no-personalized-learning fields (normal number fields still get it)
        if (!prefs.otpCards || passwordField || noHistory || noSuggestField) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
        if (ClipGuard.sensitive(cm.primaryClipDescription?.extras)) return // password-manager clips are not mined
        val clip = runCatching { cm.primaryClip }.getOrNull() ?: return
        if (ClipGuard.sensitive(clip.description?.extras) || clip.itemCount == 0) return
        val t = runCatching { clip.getItemAt(0)?.text?.toString() }.getOrNull() ?: return
        if (t.length > 400) return
        val code = Regex("(?<![0-9])[0-9]{4,8}(?![0-9])").find(SmartTools.asciiDigits(t))?.value ?: return
        val now = System.currentTimeMillis()
        if (otpUsedCode == code) {
            if (Smart42.otpFresh(now, otpUsedAt)) return
            otpUsedCode = null; otpUsedAt = 0L // expired: the same digits may be a fresh code later
        }
        val first = if (otpSeenCode == code) otpSeenAt else now.also { otpSeenCode = code; otpSeenAt = now }
        if (!Smart42.otpFresh(now, first)) { otpSeenCode = null; otpSeenAt = 0L; return }
        otp = code
        candWords = listOf("📋 $code"); defaultIdx = -1
        bar?.showCandidates(candWords, -1)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        logoShown(false)
        // keyboard hidden while recording: drop the recording (a transcription already under way still finishes)
        if (recorder != null) cancelWhisper()
        if (phoneVoice != null) cancelPhoneVoice(keep = true)
        if (tinyVoice != null) cancelTinyVoice(keep = true)
        // keep what is shown: finish the composing word instead of dropping it
        if (composing) currentInputConnection?.finishComposingText()
        roman.clear(); clearWord(); smart.clear(); emojiQuery = null; clipQuery = null; barQ = null; secretPass = null; selecting = false
        cancelSugg(); wordCtx = null; xCtx = null
        super.onFinishInputView(finishingInput); saveLearning()
        if (calDirty) { calDirty = false; kb?.let { prefs.touchCal = it.calibration.encode() } }
    }
    override fun onFinishInput() {
        if (composing) currentInputConnection?.finishComposingText()
        super.onFinishInput(); roman.clear(); clearWord(); smart.clear(); emojiQuery = null; clipQuery = null
        secretPass = null; clearStaleCandidates() // v4.7 (I12/I13)
    }

    override fun onUpdateSelection(oss: Int, ose: Int, nss: Int, nse: Int, cs: Int, ce: Int) {
        super.onUpdateSelection(oss, ose, nss, nse, cs, ce)
        if (!composing) { expectedSelEnd = -1; return }
        // v4.7 (I10): our own composing edits report the cursor at the composing end; remember it, so a
        // genuine tap elsewhere is recognised at once instead of being ignored for 300 ms
        if (cs != -1 && nss == ce && nse == ce) { expectedSelEnd = ce; return }
        val moved = cs == -1 || nss != ce || nse != ce
        if (moved && (expectedSelEnd >= 0 || System.currentTimeMillis() - lastEdit > 300)) {
            cancelSugg(); wordCtx = null; xCtx = null; expectedSelEnd = -1
            roman.clear(); clearWord(); smart.clear(); currentInputConnection?.finishComposingText()
            bar?.showTools()
        }
    }

    private fun enterLabel(info: EditorInfo): String {
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "⏎"
        return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEARCH -> "🔍"; EditorInfo.IME_ACTION_SEND -> "➤"; EditorInfo.IME_ACTION_GO -> "➜"
            EditorInfo.IME_ACTION_NEXT -> "⇥"; EditorInfo.IME_ACTION_DONE -> "✓"; else -> "⏎"
        }
    }

    // ---------------------------------------------------------------- feedback
    // v3.13: feedback settings cached per input session (no SharedPreferences reads on touch-down)
    private var fbVibrate = true; private var fbSound = false; private var fbVol = 0.5f; private var fbLevel = 2; private var fbMs = 18L
    private fun cacheFeedback() { fbVibrate = prefs.vibrate; fbSound = prefs.sound; fbVol = prefs.soundVol / 100f; fbLevel = prefs.hapticLevel; fbMs = prefs.vibrateMs.toLong(); lastFx = null }

    /** Runs on touch-down (KeyboardView.startPointer), before the key is drawn pressed. */
    override fun feedback(k: Key?) {
        if (fbVibrate) haptic()
        if (fbSound) {
            val fx = when (k?.type) { KType.DELETE -> AudioManager.FX_KEYPRESS_DELETE; KType.SPACE -> AudioManager.FX_KEYPRESS_SPACEBAR; KType.ENTER -> AudioManager.FX_KEYPRESS_RETURN; else -> AudioManager.FX_KEYPRESS_STANDARD }
            audio?.playSoundEffect(fx, fbVol)
        }
    }

    /** Crisp haptics: predefined click effects on Android 10+, tuned one-shots below that. */
    private var lastFx: VibrationEffect? = null
    private var lastLevel = -1
    private fun haptic() {
        val level = fbLevel
        if (level == 0) { kb?.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP, android.view.HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING); return }
        val v = vib ?: return
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                if (lastFx == null || level != lastLevel || level == 4) {
                    lastLevel = level
                    lastFx = when {
                        level == 4 -> VibrationEffect.createOneShot(fbMs.coerceAtLeast(5), VibrationEffect.DEFAULT_AMPLITUDE)
                        Build.VERSION.SDK_INT >= 29 -> VibrationEffect.createPredefined(when (level) { 1 -> VibrationEffect.EFFECT_TICK; 3 -> VibrationEffect.EFFECT_HEAVY_CLICK; else -> VibrationEffect.EFFECT_CLICK })
                        else -> VibrationEffect.createOneShot(when (level) { 1 -> 8L; 3 -> 30L; else -> 16L }, if (v.hasAmplitudeControl()) when (level) { 1 -> 70; 3 -> 255; else -> 160 } else VibrationEffect.DEFAULT_AMPLITUDE)
                    }
                }
                v.vibrate(lastFx)
            } else @Suppress("DEPRECATION") v.vibrate(when (level) { 1 -> 8L; 3 -> 30L; 4 -> fbMs; else -> 16L })
        } catch (_: Exception) {}
    }

    // ---------------------------------------------------------------- input
    private fun isAsciiLetter(s: String) = s.length == 1 && (s[0] in 'a'..'z' || s[0] in 'A'..'Z')
    private fun isDigit(s: String) = s.length == 1 && (s[0] in '0'..'9' || s[0] in '০'..'৯')
    private fun isBangla(s: String) = s.isNotEmpty() && s.all { it in '\u0980'..'\u09FF' || it == '\u200C' || it == '\u200D' } && s.none { it in '০'..'৯' } && s != "।"

    override fun onText(text: String) {
        val k = when {
            queryOpen -> UndoHistory.Kind.OTHER
            text.length == 1 && (text[0].isLetterOrDigit() || text[0] in '\u0980'..'\u09FF') && text != "।" -> UndoHistory.Kind.TYPE
            isBangla(text) -> UndoHistory.Kind.TYPE
            else -> UndoHistory.Kind.WORD_END
        }
        withUndo(k) { onText0(text) }
    }

    private fun onText0(text: String) {
        keyT0 = System.nanoTime()
        undo = null; dropOffer(); pickList = null; spellList = null; spellOffer = null // v4.7 (I13)
        val ic = currentInputConnection ?: return
        emojiQuery?.let { q -> q.append(text.lowercase()); updateEmojiSearch(); return }
        barQ?.let { q -> if (q.kind != BarQ.RESIZE) { q.raw.append(text); updateBarQ() }; return }
        clipQuery?.let { q -> q.append(text); updateClipSearch(); return }
        // smart tools (=calc, !snippet, @date, :emoji)
        if (smart.isNotEmpty()) { smart.append(if (text == "।") "." else SmartTools.asciiDigits(text)); updateSmart(); return }
        if (prefs.smartTools && !restricted && !composing && text.length == 1 && text[0] in "=!@:") {
            val before = ic.getTextBeforeCursor(1, 0)
            if (before.isNullOrEmpty() || before[0].isWhitespace()) { smart.append(text); updateSmart(); return }
        }
        if (layer != 0) { commitComposing(false); ic.commitText(text, 1); afterNonWord(); xAfter(); return }
        // a new letter after a glided word: auto space like Gboard
        if (fromGlide && (isAsciiLetter(text) || isBangla(text))) { commitComposing(true, " "); fromGlide = false }
        when (mode) {
            Mode.PHONETIC -> when {
                isAsciiLetter(text) && !restricted -> { roman.append(text); updatePhonetic() }
                isDigit(text) && !restricted -> { roman.append(SmartTools.asciiDigits(text)); updatePhonetic() }
                else -> plainText(text)
            }
            Mode.ENGLISH -> if ((isAsciiLetter(text) || (text == "'" && word.isNotEmpty())) && !restricted) { word.append(text); updateEnglish() } else plainText(text)
            // v4.7 (I2): in restricted fields every layout commits plainly — no composing, no suggestions,
            // so a password can never show in the suggestion bar
            Mode.PROBHAT -> if (isBangla(text) && !restricted) { probhatAppend(text); updateProbhat() } else plainText(text)
            Mode.BORNO -> if (isBangla(text) && !restricted) { word.append(text); updateProbhat() } else plainText(text)
            Mode.UNIJOY -> if (isBangla(text) && !restricted) { unijoyAppend(text); updateProbhat() } else plainText(text)
            Mode.JATIYA, Mode.AVRO_EASY -> if (isBangla(text) && !restricted) { autoVowelAppend(text); updateProbhat() } else plainText(text)
            Mode.INSCRIPT -> if (isBangla(text) && !restricted) { inscriptAppend(text); updateProbhat() } else plainText(text)
            Mode.BIJOY -> if (isBangla(text) && !restricted) { bijoyAppend(text); updateProbhat() } else plainText(text)
            Mode.HANDWRITING -> plainText(text)
            // v3.17 Arabic: letters, harakat and punctuation are committed as typed (RTL is the editor's job);
            // no Bangla/English word buffer, so no suggestions, AI or autocorrect run on Arabic text
            Mode.ARABIC -> { commitComposing(false); ic.commitText(text, 1); afterNonWord() }
        }
        if (shift == 1) { shift = 0; kb?.shift = 0 }
        if (!composing) xAfter()
    }

    /** Probhat (v3.11): kar at word start / after হসন্ত / after a vowel → full vowel; ে + া → ো (ProbhatCompose). */
    private fun probhatAppend(t: String) {
        val after = word.isEmpty() && ProbhatCompose.karToVowel.containsKey(t.firstOrNull() ?: ' ') && composingAfterLetter()
        val nw = ProbhatCompose.append(word.toString(), t, after)
        word.setLength(0); word.append(nw)
    }

    /** Unijoy rules: হসন্ত/শব্দের শুরু + কার → স্বরবর্ণ; ে + া → ো, ে + ৗ → ৌ. */
    // v3.14: built once (it was a new map on every Unijoy key press)
    private val unijoyVowel = mapOf("া" to "আ", "ি" to "ই", "ী" to "ঈ", "ু" to "উ", "ূ" to "ঊ", "ৃ" to "ঋ", "ে" to "এ", "ৈ" to "ঐ", "ৗ" to "ঔ")
    private fun unijoyAppend(t: String) {
        val v = unijoyVowel[t]
        when {
            v != null && word.endsWith("্") -> { word.setLength(word.length - 1); word.append(v) }
            v != null && word.isEmpty() && !composingAfterLetter() -> word.append(v)
            t == "া" && word.endsWith("ে") -> { word.setLength(word.length - 1); word.append("ো") }
            t == "ৗ" && word.endsWith("ে") -> { word.setLength(word.length - 1); word.append("ৌ") }
            else -> word.append(t)
        }
    }
    private val kar2vowel = mapOf("া" to "আ", "ি" to "ই", "ী" to "ঈ", "ু" to "উ", "ূ" to "ঊ", "ৃ" to "ঋ", "ে" to "এ", "ৈ" to "ঐ", "ো" to "ও", "ৌ" to "ঔ")

    /** জাতীয় / অভ্র ইজি: a kar at the start of a word becomes its vowel (Avro's automatic vowel forming). */
    private fun autoVowelAppend(t: String) {
        val v = kar2vowel[t]
        if (v != null && word.isEmpty() && !composingAfterLetter()) word.append(v) else word.append(t)
    }

    /** InScript: ় after ড ঢ য gives the single letters ড় ঢ় য়. */
    private fun inscriptAppend(t: String) {
        val nukta = mapOf('ড' to "ড়", 'ঢ' to "ঢ়", 'য' to "য়")
        val n = if (t == "়" && word.isNotEmpty()) nukta[word.last()] else null
        if (n != null) { word.setLength(word.length - 1); word.append(n) } else word.append(t)
    }

    private fun isConsonant(ch: Char) = ch in 'ক'..'হ' || ch in 'ড়'..'য়' || ch == 'ৎ'
    private fun isMark(ch: Char) = ch in 'া'..'ৌ' || ch == 'ৗ' || ch in 'ঁ'..'ঃ'

    /** Start index of the last consonant cluster (ক, ক্ষ, স্ত্র) in word, skipping trailing kars; -1 if none. */
    private fun clusterStart(): Int {
        var i = word.length
        // v4.7 (L15): a trailing nukta (ড়া/য়া = ড/য + ় + া) belongs to its consonant, so র্ goes before it
        while (i > 0 && (isMark(word[i - 1]) || word[i - 1] == '়')) i--
        if (i == 0 || !isConsonant(word[i - 1])) return -1
        i--
        while (i >= 2 && word[i - 1] == '্') {
            when {
                isConsonant(word[i - 2]) -> i -= 2
                word[i - 2] == '়' && i >= 3 && isConsonant(word[i - 3]) -> i -= 3
                else -> break
            }
        }
        return i
    }

    /**
     * Bijoy classic order: ি ে ৈ are typed before the consonant and wait until its cluster is complete
     * (ে ক → কে, ে ক ্ ষ → ক্ষে, ে ক া → কো); র্ is typed after the consonant (ম র্ → র্ম); হসন্ত + কার → স্বরবর্ণ.
     */
    private fun bijoyAppend(t: String) {
        val vowel = mapOf("া" to "আ", "ি" to "ই", "ী" to "ঈ", "ু" to "উ", "ূ" to "ঊ", "ৃ" to "ঋ", "ে" to "এ", "ৈ" to "ঐ", "ৗ" to "ঔ")
        val v = vowel[t]
        if (v != null && bijoyKar == null && word.endsWith("্")) { word.setLength(word.length - 1); word.append(v); return }
        val kar = bijoyKar
        if (kar != null) {
            if (bijoyAt < 0) {
                if (t.isNotEmpty() && isConsonant(t[0])) { bijoyAt = word.length; word.append(t); return }
                word.append(kar); bijoyKar = null
            } else {
                if (t == "্" || t.startsWith("্") || (word.endsWith("্") && t.isNotEmpty() && isConsonant(t[0]))) { word.append(t); return }
                if (t == "র্") { word.insert(bijoyAt, "র্"); return }
                word.append(kar); bijoyKar = null; bijoyAt = -1
            }
        }
        when {
            t == "ি" || t == "ে" || t == "ৈ" -> { bijoyKar = t; bijoyAt = -1 }
            t == "র্" -> { val st = clusterStart(); if (st >= 0) word.insert(st, "র্") else word.append(t) }
            t == "া" && word.endsWith("ে") -> { word.setLength(word.length - 1); word.append("ো") }
            t == "ৗ" && word.endsWith("ে") -> { word.setLength(word.length - 1); word.append("ৌ") }
            else -> word.append(t)
        }
    }
    /** Puts a waiting Bijoy kar into the word (after its consonant, or as typed when none came). */
    private fun flushBijoy() { bijoyKar?.let { word.append(it) }; bijoyKar = null; bijoyAt = -1 }

    private fun composingAfterLetter(): Boolean {
        val b = currentInputConnection?.getTextBeforeCursor(1, 0)?.toString() ?: return false
        return b.isNotEmpty() && b[0] in '\u0980'..'\u09FF'
    }

    private fun plainText(text: String) {
        val ic = currentInputConnection ?: return
        val hadWord = composing
        commitComposing(mode != Mode.ENGLISH)
        if (mode != Mode.ENGLISH && !hadWord && text.length == 1 && text[0] in ",.?!;:।" && lastWord.isNotEmpty() && ic.getTextBeforeCursor(1, 0)?.toString() == " ")
            ic.deleteSurroundingText(1, 0)
        ic.commitText(text, 1); afterNonWord()
    }

    private fun afterNonWord() { xchips = emptyList(); cancelSugg(); wordCtx = null; xCtx = null; lastWord = ""; predictions = false; fromGlide = false; bar?.showTools(); updateAutoCap() }

    override fun onSpecial(k: Key) {
        val kind = if (queryOpen) UndoHistory.Kind.OTHER else when (k.type) {
            KType.DELETE -> UndoHistory.Kind.DELETE
            KType.SPACE, KType.PUNCT, KType.ENTER -> UndoHistory.Kind.WORD_END
            else -> UndoHistory.Kind.OTHER
        }
        if (kind == UndoHistory.Kind.OTHER) onSpecial0(k) else withUndo(kind) { onSpecial0(k) }
    }

    private fun onSpecial0(k: Key) {
        dropOffer(); pickList = null; spellList = null; spellOffer = null // v4.7 (I13)
        val ic = currentInputConnection
        barQ?.let { q ->
            when (k.type) {
                KType.DELETE -> if (q.raw.isEmpty() || q.kind == BarQ.RESIZE) endBarQ() else { q.raw.setLength(q.raw.length - 1); updateBarQ() }
                KType.SPACE -> { if (q.kind != BarQ.RESIZE) { q.raw.append(' '); updateBarQ() } }
                KType.ENTER -> barQAction(1)
                KType.EMOJI, KType.LANG -> endBarQ()
                else -> {}
            }
            if (k.type == KType.SHIFT || k.type == KType.SYMBOLS || k.type == KType.ALPHA || k.type == KType.SYMBOLS2) { /* fall through below */ } else return
        }
        clipQuery?.let { q ->
            when (k.type) {
                KType.DELETE -> if (q.isEmpty()) endClipSearch() else { q.setLength(q.length - 1); updateClipSearch() }
                KType.SPACE -> { q.append(' '); updateClipSearch() }
                KType.ENTER, KType.EMOJI, KType.LANG -> endClipSearch()
                else -> {}
            }
            if (k.type == KType.SHIFT || k.type == KType.SYMBOLS || k.type == KType.ALPHA || k.type == KType.SYMBOLS2) { /* fall through below */ } else return
        }
        emojiQuery?.let { q ->
            when (k.type) {
                KType.DELETE -> if (q.isEmpty()) endEmojiSearch() else { q.setLength(q.length - 1); updateEmojiSearch() }
                KType.SPACE -> { q.append(' '); updateEmojiSearch() }
                KType.ENTER, KType.EMOJI, KType.LANG -> endEmojiSearch()
                else -> {}
            }
            if (k.type == KType.SHIFT || k.type == KType.SYMBOLS || k.type == KType.ALPHA || k.type == KType.SYMBOLS2) { /* fall through below */ } else return
        }
        when (k.type) {
            KType.DELETE -> doDelete()
            KType.SPACE -> doSpace()
            KType.PUNCT -> {
                if (smart.isNotEmpty()) { smart.append(if (k.label == "।") "." else k.label); updateSmart(); return }
                // English: punctuation keeps exactly what was typed (no autocorrect, no forced space) so URLs/emails like angle.com work
                commitComposing(mode != Mode.ENGLISH)
                val before = ic?.getTextBeforeCursor(1, 0)?.toString()
                if (before == " " && lastWord.isNotEmpty() && mode != Mode.ENGLISH) ic?.deleteSurroundingText(1, 0)
                ic?.commitText(if (shift > 0) k.shiftLabel else k.label, 1)
                if (k.label == "।" && prefs.autoSpace) ic?.commitText(" ", 1)
                afterNonWord()
            }
            KType.ENTER -> {
                commitComposing(true)
                val info = currentInputEditorInfo
                val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
                val noEnterAction = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
                val multiline = (info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
                if (!noEnterAction && !multiline && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) ic?.performEditorAction(action)
                else sendKey(KeyEvent.KEYCODE_ENTER)
                afterNonWord()
            }
            KType.SHIFT -> {
                val now = System.currentTimeMillis()
                shift = when { shift == 0 -> 1; shift == 1 && now - lastShiftTap < 400 -> 2; else -> 0 }
                lastShiftTap = now; kb?.shift = shift
            }
            KType.SYMBOLS -> { if (smart.isEmpty()) commitComposing(false); layer = 1; applyLayout() }
            KType.SYMBOLS2 -> { layer = 2; applyLayout() }
            // v4.7 (I2): the numpad's ABC must not escape a restricted number/phone field into a letter layout
            KType.ALPHA -> if (!(restricted && layer == 3)) { layer = 0; applyLayout() }
            KType.LANG -> { commitComposing(false); cycleMode() }
            KType.EMOJI -> showEmoji()
            else -> {}
        }
    }

    override fun onLongSpecial(k: Key) {
        when (k.type) {
            KType.SPACE -> showLayoutPicker()
            KType.LANG -> onTool("settings")
            KType.SYMBOLS -> showEmoji()
            KType.ENTER -> { commitComposing(true); sendKey(KeyEvent.KEYCODE_ENTER) }
            else -> {}
        }
    }

    private var pickList: List<String>? = null
    private var pickModes: List<Mode> = emptyList()
    /** Long-press space: the suggestion bar lists the enabled layouts plus «অন্য কিবোর্ড». */
    private fun showLayoutPicker() {
        commitComposing(false)
        if (emojiQuery != null) endEmojiSearch()
        pickModes = if (restricted) emptyList() else LangCycle.enabled(prefs.enabledModes) // v4.7 (I2)
        // v3.21: plus «কার্সর ও এডিট» and the private-mode switch
        val l = pickModes.map { (if (it == mode) "✓ " else "") + it.title } + "⌨ অন্য কিবোর্ড" + L("কার্সর ও এডিট", "Cursor & edit") +
            (if (prefs.incognito) L("🔒 প্রাইভেট মোড বন্ধ করুন", "🔒 Private mode off") else L("🔒 প্রাইভেট মোড", "🔒 Private mode"))
        candWords = l; pickList = l; defaultIdx = pickModes.indexOf(mode); predictions = false
        bar?.showCandidates(l, defaultIdx)
    }

    private fun cycleMode() {
        if (restricted) { toast(L("এই ঘরে লেআউট বদলানো যায় না", "The layout can't be changed in this field")); return } // v4.7 (I2)
        mode = LangCycle.next(prefs.enabledModes, mode)
        prefs.mode = mode.name
        layer = 0; shift = 0; updateAutoCap(); applyLayout()
        // v3.16: no popup on a language switch (the LANG key itself shows the new layout's name)
    }

    private fun sendKey(code: Int) { currentInputConnection?.let { it.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); it.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) } }

    private fun doDelete() {
        keyT0 = System.nanoTime()
        val ic = currentInputConnection ?: return
        fromGlide = false
        when {
            smart.isNotEmpty() -> { smart.setLength(smart.length - 1); if (smart.isEmpty()) clearComposing() else updateSmart() }
            roman.isNotEmpty() -> { roman.setLength(roman.length - 1); if (roman.isEmpty()) clearComposing() else updatePhonetic() }
            word.isNotEmpty() || bijoyKar != null -> {
                if (bijoyKar != null && (bijoyAt < 0 || word.length <= bijoyAt)) { bijoyKar = null; bijoyAt = -1 }
                else {
                    val cp = word.codePointBefore(word.length); word.setLength(word.length - Character.charCount(cp))
                    if (bijoyAt >= 0 && word.length <= bijoyAt) bijoyAt = -1
                }
                when {
                    word.isEmpty() && bijoyKar == null -> clearComposing()
                    mode == Mode.ENGLISH -> updateEnglish()
                    mode == Mode.HANDWRITING -> { lastEdit = System.currentTimeMillis(); ic.setComposingText(word.toString(), 1) }
                    else -> updateProbhat()
                }
            }
            undo != null -> {
                val (orig, committed) = undo!!; undo = null
                val before = ic.getTextBeforeCursor(committed.length, 0)?.toString()
                if (before == committed) {
                    ic.deleteSurroundingText(committed.length, 0); ic.commitText(orig, 1)
                    // the user rejected the correction: learn what they typed so it is not corrected again
                    learn(orig); lastWord = ""
                } else sendKey(KeyEvent.KEYCODE_DEL)
            }
            else -> {
                val sel = ic.getSelectedText(0)
                val hadX = xchips.isNotEmpty()
                if (sel != null && sel.isNotEmpty()) ic.commitText("", 1) else sendKey(KeyEvent.KEYCODE_DEL)
                predictions = false; xchips = emptyList(); bar?.showTools()
                // v4.2: e-mail / phone fields (typed straight in) keep their «আমার তথ্য» chips up to date
                if (hadX || restricted) xAfter()
            }
        }
        updateAutoCap()
    }

    override fun onDeleteWord() = withUndo(UndoHistory.Kind.DELETE) { onDeleteWord0() }
    private fun onDeleteWord0() {
        val ic = currentInputConnection ?: return
        if (composing) { clearComposing(); return }
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
        if (before.isEmpty()) return
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        val gone = before.substring(i)
        ic.deleteSurroundingText(before.length - i, 0)
        afterNonWord()
        // v3.20: the deleted word comes back with one tap (until the next key)
        if (gone.isNotBlank() && !passwordField) showOffer("↶ " + gone.trim().take(24), gone)
    }

    override fun onCursor(delta: Int) {
        if (composing) commitComposing(false)
        sendKey(if (delta > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
    }

    private fun clearComposing() {
        cancelSugg()
        roman.clear(); clearWord(); smart.clear(); fromGlide = false
        currentInputConnection?.setComposingText("", 1); currentInputConnection?.finishComposingText()
        bar?.showTools()
    }

    private fun doSpace() {
        val ic = currentInputConnection ?: return
        val now = System.currentTimeMillis()
        if (!composing) {
            if (prefs.doubleSpace && now - lastSpaceAt < 450 && layer == 0) {
                val b = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
                if (b.length == 2 && b[1] == ' ' && !b[0].isWhitespace() && b[0] != '.' && b[0] != '।') {
                    ic.deleteSurroundingText(1, 0); ic.commitText(if (mode == Mode.ENGLISH || mode == Mode.ARABIC) ". " else "। ", 1)
                    lastSpaceAt = 0; afterNonWord(); return
                }
            }
            ic.commitText(" ", 1); lastSpaceAt = now; updateAutoCap(); return
        }
        // v3.21: «=100 qar to bdt» keeps composing through its spaces
        if (smart.isNotEmpty() && Currency.wantsSpace(smart.toString())) { smart.append(' '); updateSmart(); return }
        commitComposing(true, " ")
        lastSpaceAt = now
    }

    // ---------------------------------------------------------------- gesture typing
    override fun onGesture(xs: FloatArray, ys: FloatArray, n: Int, centers: Map<Char, Pair<Float, Float>>, keyW: Float) =
        withUndo(UndoHistory.Kind.INSERT) { onGesture0(xs, ys, n, centers, keyW) }
    private fun onGesture0(xs: FloatArray, ys: FloatArray, n: Int, centers: Map<Char, Pair<Float, Float>>, keyW: Float) {
        val dec = if (mode == Mode.ENGLISH) enGlide else bnGlide
        if (dec != null && !dec.ready) { Thread { dec.load() }.start(); toast(L("গ্লাইড তৈরি হচ্ছে, আবার টানুন", "Glide is getting ready, swipe again")); return }
        val res = dec?.decode(xs, ys, n, centers, keyW, 6) ?: emptyList()
        if (res.isEmpty()) { toast("শব্দ চেনা যায়নি, আবার চেষ্টা করুন"); return }
        val ic = currentInputConnection ?: return
        if (composing) commitComposing(true, " ")
        else {
            val b = ic.getTextBeforeCursor(1, 0)
            if (!b.isNullOrEmpty() && !b[0].isWhitespace()) ic.commitText(" ", 1)
        }
        if (mode == Mode.ENGLISH) {
            val cased = res.map { if (shift == 2) it.uppercase() else if (shift == 1) it.replaceFirstChar { c -> c.uppercase() } else it }
            word.append(cased[0])
            lastEdit = System.currentTimeMillis(); ic.setComposingText(cased[0], 1)
            candWords = cased; defaultIdx = 0; predictions = false
            bar?.showCandidates(cased, 0)
        } else {
            roman.append(res[0]); updatePhonetic(sync = true)
            val extra = res.drop(1).map { r -> val raw = Phonetic.convert(r, prefs.banglaDigits); bn?.phonetic(raw, 1)?.firstOrNull()?.takeIf { it.dist <= 1f }?.word ?: raw }
            candWords = (candWords + extra).distinct(); bar?.showCandidates(candWords, defaultIdx)
        }
        fromGlide = true
        if (shift == 1) { shift = 0; kb?.shift = 0 }
    }

    // ---------------------------------------------------------------- suggestions
    /** v3.21: an emoji for the word (Bangla / English, inflected forms, two-word phrases) at the end of the bar. */
    private fun withExtras(list: MutableList<String>, def: String) {
        if (prefs.emojiSuggest && !restricted) EmojiSuggest.lookup(def, lastWord)?.let { if (it !in list) list.add(it) }
    }

    private fun meMap(): Map<String, String> = if (noHistory || passwordField) emptyMap() else InfoCodec.firstOf(InfoStore.cached())

    // ---------------------------------------------------------------- v4.2 special chips
    /** A chip at the front of the strip: [replace] characters before the cursor (outside the composing word) give way to [insert]. */
    private class Xchip(val label: String, val insert: String, val replace: Int, val kind: Int)
    private var xchips: List<Xchip> = emptyList()
    /** The committed text before the word being composed (read once per word). */
    private var xCtx: String? = null
    private fun infoFieldNow(): Field {
        if (passwordField) return Field.BLOCKED
        val info = currentInputEditorInfo ?: return Field.TEXT
        return InfoMatch.field(info.inputType, noHistory)
    }
    private fun xKinds(n: Int, total: Int): IntArray = IntArray(total) { if (it < n) xchips[it].kind else 0 }
    private fun showX(l: List<Xchip>) {
        xchips = l
        candWords = l.map { it.label }; defaultIdx = -1; predictions = false
        bar?.showCandidates(candWords, -1, xKinds(l.size, l.size))
    }
    /**
     * The chips for what is being typed: the answer of «12*5=», saved details the text starts, e-mail domains after
     * «name@». [committed] is the text before the composing word, [typed] that word as shown, [raw] its letters
     * before phonetic conversion.
     */
    private fun xFor(committed: String, typed: String, raw: String?): List<Xchip> {
        val out = ArrayList<Xchip>()
        val f = infoFieldNow()
        if (typed.isEmpty() && committed.endsWith("=") && prefs.smartTools && !passwordField)
            Smart42.trailingCalc(committed)?.let { r -> out.add(Xchip("= $r", if (mode != Mode.ENGLISH && prefs.banglaDigits && committed.any { it in '০'..'৯' }) SmartTools.bnDigits(r) else r, 0, 6)) }
        if (f != Field.BLOCKED && prefs.infoChips) {
            val entries = InfoStore.cached()
            if (entries.isNotEmpty()) for (h in InfoMatch.match(entries, committed, typed, raw, f))
                out.add(Xchip(InfoCodec.chip(h.entry), InfoMatch.insertText(h.entry, f), h.replace, h.entry.type.ordinal + 1))
            val text = committed + (raw ?: typed)
            if ('@' in text.takeLast(40)) {
                val own = if (noHistory) emptyList() else entries.filter { it.type == InfoType.EMAIL }.map { it.value }
                val dom = text.substringAfterLast('@'); val typedPart = raw ?: typed
                for ((label, _) in Smart42.emailDomains(text, own)) out.add(Xchip(label, label.substring(1), (dom.length - typedPart.length).coerceAtLeast(0), 5))
            }
        }
        return out.take(4)
    }
    /** After a key that was committed straight away (symbols, number pad, e-mail / phone fields): chips for the text before the cursor. */
    private fun xAfter() {
        if (composing || barQ != null || emojiQuery != null || clipQuery != null || pickList != null) return
        val before = currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() ?: return
        if (before.isEmpty()) return
        val l = xFor(before, "", null)
        if (l.isNotEmpty()) showX(l) else xchips = emptyList()
    }
    private fun useX(x: Xchip) {
        val ic = currentInputConnection ?: return
        xchips = emptyList()
        if (composing) { cancelSugg(); roman.clear(); clearWord(); smart.clear(); ic.setComposingText("", 1); ic.finishComposingText() }
        if (x.replace > 0) ic.deleteSurroundingText(x.replace, 0)
        ic.commitText(x.insert, 1)
        // a name or address typed in running text gets its space; e-mail / phone / number fields stay exact
        if (x.kind in 1..4 && infoFieldNow() == Field.TEXT) ic.commitText(" ", 1)
        afterNonWord()
    }

    // v3.20 one-tap chips outside normal suggestions: the user's email / phone in such fields, a deleted word back
    private var offerChip: String? = null
    private var offerText: String? = null
    private fun showOffer(label: String, text: String) {
        offerChip = label; offerText = text
        candWords = listOf(label); defaultIdx = -1; predictions = false
        bar?.showCandidates(candWords, -1)
    }
    private fun dropOffer() {
        val c = offerChip ?: return
        offerChip = null; offerText = null
        if (candWords.firstOrNull() == c) { candWords = emptyList(); bar?.showTools() }
    }

    // v3.20 a typed word that is one of the user's shortcuts offers its text (cached: the prefs string is parsed once)
    private var snipSrc: String? = null
    private var snipMap: Map<String, String> = emptyMap()
    private var snipChip: String? = null
    private fun snipFor(typed: String): String? {
        if (!prefs.snipSuggest || typed.length < 2 || restricted || noHistory || passwordField) return null
        val raw = prefs.sp.getString("snippets", "") ?: ""
        if (raw != snipSrc) { snipSrc = raw; snipMap = prefs.snippets.associate { it.first.lowercase() to it.second } }
        return snipMap[typed.lowercase()]
    }

    private fun updateSmart() {
        val s = smart.toString()
        // v3.21 currency: fetch rates (≤ every 6 h, never in private mode) and show the cached ones meanwhile
        if (s.startsWith("=") && Currency.parse(s.substring(1)) != null) Currency.Fetch.ensure(prefs, privateOn) { if (smart.toString() == s) updateSmart() }
        var res = SmartTools.smart(s, mode != Mode.ENGLISH, prefs.snippets, meMap(), prefs.rates(), privateOn)
        // v4.2: every saved entry of the kind (@phone → all saved numbers), never in private mode or password fields
        if (s.startsWith("@") && !noHistory && !passwordField) res = (res + InfoMatch.alias(s.substring(1), InfoStore.cached())).distinct()
        val list = ArrayList(res); if (s !in list) list.add(s)
        candWords = list; defaultIdx = if (res.isNotEmpty()) 0 else list.indexOf(s)
        lastEdit = System.currentTimeMillis(); currentInputConnection?.setComposingText(s, 1)
        predictions = false
        bar?.showCandidates(list, defaultIdx)
    }

    // ---------------------------------------------------------------- v3.13 suggestions on the worker thread
    /** A computed suggestion strip: the list, the auto-pick index and (phonetic) the composing text to show. */
    private class Sugg(val list: List<String>, val def: Int, val composing: String?)
    @Volatile private var sgGen = 0
    /** Same computation without the model, run on the IME thread when a commit needs the result right now. */
    private var pendingSync: (() -> Sugg)? = null
    private var keyT0 = 0L
    /** The words before the one being typed (model context), read once per word. */
    private var wordCtx: List<String>? = null
    private val aiOn get() = prefs.aiOn && !restricted && !noSuggestField && !passwordField && !noHistory // v4.7 (I7)

    private fun cancelSugg() { sgGen++; pendingSync = null; sg?.removeCallbacksAndMessages(SG_TOKEN) }

    private fun schedule(sync: Boolean, compute: (useAi: Boolean, stale: () -> Boolean) -> Sugg) {
        val g = ++sgGen
        val now = { compute(false) { false } }
        pendingSync = now
        val h = sg
        if (sync || h == null) { applySugg(now()); return }
        val useAi = aiOn
        h.removeCallbacksAndMessages(SG_TOKEN)
        h.postAtTime({
            if (g != sgGen) return@postAtTime
            val r = try { compute(useAi) { g != sgGen } } catch (_: Exception) { null } ?: return@postAtTime
            if (g != sgGen) return@postAtTime
            ui.post { if (g == sgGen && pendingSync != null && composing) applySugg(r) }
        }, SG_TOKEN, android.os.SystemClock.uptimeMillis())
    }

    /** Before a commit: the suggestions for the latest key, computed now if the worker hasn't delivered yet. */
    private fun flushSugg() { val p = pendingSync ?: return; applySugg(p()) }

    private fun applySugg(s0: Sugg) {
        pendingSync = null
        if (restricted || passwordField) { candWords = emptyList(); defaultIdx = -1; bar?.showTools(); return } // v4.7 (I2)
        var s = s0
        snipChip = null
        val typed = if (roman.isNotEmpty()) roman.toString() else word.toString()
        snipFor(typed)?.let { v -> if (v !in s.list) { snipChip = v; s = Sugg(listOf(v) + s.list, if (s.def >= 0) s.def + 1 else -1, s.composing) } }
        if (s.composing != null) { lastEdit = System.currentTimeMillis(); currentInputConnection?.setComposingText(s.composing, 1) }
        // v4.2 «আমার তথ্য» / e-mail domain chips first
        xchips = emptyList()
        if (!passwordField && (InfoStore.cached().isNotEmpty() || typed.isNotEmpty())) {
            val shown = s.composing ?: word.toString()
            val committed = xCtx ?: run {
                val b = currentInputConnection?.getTextBeforeCursor(64 + shown.length, 0)?.toString() ?: ""
                (if (b.endsWith(shown)) b.dropLast(shown.length) else b).also { xCtx = it }
            }
            val x = xFor(committed, shown, if (roman.isNotEmpty()) roman.toString() else null)
            if (x.isNotEmpty()) { xchips = x; s = Sugg(x.map { it.label } + s.list.filter { w -> x.none { it.label == w } }, if (s.def >= 0) s.def + x.size else -1, s.composing) }
        }
        candWords = s.list; defaultIdx = s.def; predictions = false
        bar?.showCandidates(s.list, s.def, if (xchips.isEmpty()) null else xKinds(xchips.size, s.list.size))
        uhAfter()
        markRendered()
    }

    /** Key-press-to-render: from the key event to the start of the frame that draws the new strip. */
    private fun markRendered() {
        val t0 = keyT0; if (t0 == 0L) return
        keyT0 = 0L
        android.view.Choreographer.getInstance().postFrameCallback { Perf.key((System.nanoTime() - t0) / 1e6f); ai?.let { Perf.aiStepMs = it.avgStepMs; Perf.aiMs = it.lastInferMs }; Perf.maybeSave(prefs) }
    }

    /** Up to 8 words before the cursor in the current sentence (the model's context). */
    private fun contextWords(): List<String> {
        val b = currentInputConnection?.getTextBeforeCursor(160, 0)?.toString() ?: return emptyList()
        var cut = -1
        for (i in b.indices.reversed()) if (b[i] in "।.?!\n") { cut = i; break }
        return b.substring(cut + 1).split(' ', '\t').map { it.trim(',', ';', ':', '"', '\'', '«', '»', '(', ')', '-', '“', '”') }.filter { it.isNotEmpty() }.takeLast(8)
    }
    private fun ctxForWord(): List<String> { if (!aiOn) return emptyList(); return wordCtx ?: contextWords().also { wordCtx = it } }

    /** Model reorder of the dictionary words after the auto-pick ([fixed] entries and non-words stay in place). */
    private fun aiTail(list: List<String>, fixed: Int, ctx: List<String>, useAi: Boolean, stale: () -> Boolean, d: WordDict?): List<String> {
        if (!useAi || d == null || list.size - fixed < 2) return list
        val a = ai ?: return list
        val slots = (fixed until list.size).filter { d.contains(list[it]) }.take(8).toIntArray()
        if (slots.size < 2) return list
        val sc = a.scoreWords(ctx, slots.map { list[it] }, stale) ?: return list
        return AiBlend.rerank(list, slots, sc)
    }

    /** English: the model was trained on lower case; the shown (cased) words keep their case. */
    private fun aiTailEn(list: List<String>, fixed: Int, ctx: List<String>, useAi: Boolean, stale: () -> Boolean, d: WordDict): List<String> {
        if (!useAi || list.size - fixed < 2) return list
        val a = ai ?: return list
        val slots = (fixed until list.size).filter { d.contains(list[it].lowercase()) }.take(8).toIntArray()
        if (slots.size < 2) return list
        val sc = a.scoreWords(ctx.map { it.lowercase() }, slots.map { list[it].lowercase() }, stale) ?: return list
        return AiBlend.rerank(list, slots, sc)
    }

    private fun updatePhonetic(sync: Boolean = false) {
        if (restricted) { cancelSugg(); bar?.showTools(); return } // v4.7 (I2)
        val r = roman.toString()
        val raw = Phonetic.convert(r, prefs.banglaDigits)
        if (r.length == 1) { wordCtx = null; xCtx = null }
        val ctx = ctxForWord()
        // what was typed shows at once; the dictionary pick replaces it when the worker is done (same frame, usually)
        lastEdit = System.currentTimeMillis(); currentInputConnection?.setComposingText(raw, 1)
        if (prefs.mixEnglish && r.length >= 2) ensureEn()
        val prev = lastWord
        schedule(sync) { useAi, stale -> phoneticSugg(r, raw, prev, ctx, useAi, stale) }
    }

    private fun phoneticSugg(r: String, raw: String, prevW: String, ctx: List<String>, useAi: Boolean, stale: () -> Boolean): Sugg {
        val list = ArrayList<String>()
        var def = raw
        val special = SmartTools.phoneticSpecial(r)
        val hist = noHistory // v4.7 (I7): no learned history in private fields
        val remembered = if (hist) null else mem?.get(r)
        val dict = (if (prefs.phoneticDict) bn?.phonetic(raw, 9) ?: emptyList() else emptyList())
            .filter { !hist || bn?.isLearned(it.word) != true }
        // v4.3 «no suggestions» fields: words are offered, but the plain spelling stays unless one is tapped
        val autoPick = policy.dictionaryDefault
        when {
            special != null -> { def = special; list.add(special) }
            !autoPick -> { remembered?.let { list.add(it) } }
            remembered != null -> { def = remembered; list.add(remembered) }
            dict.isNotEmpty() && dict[0].dist <= 1.0f -> {
                // v3.11: among the close matches, the previous word's bigrams / learned pairs break the tie
                def = if (prevW.isEmpty()) dict[0].word
                    else dict.filter { it.dist <= 1.0f }.maxByOrNull { it.score + (if (hist) 0f else bn?.context(prevW, it.word) ?: 0f) }?.word ?: dict[0].word
            }
        }
        if (prefs.spellFix && autoPick) SmartTools.spelling[def]?.let { def = it }
        if (def !in list) list.add(0, def)
        // next-word predictions that start with what is being typed (v3.11)
        if (!hist && prevW.isNotEmpty() && raw.isNotEmpty()) bn?.next(prevW, 24)?.filter { it.length > raw.length && it.startsWith(raw) }?.take(2)?.forEach { if (it !in list) list.add(it) }
        if (raw !in list) list.add(raw)
        val ranked = if (prevW.isEmpty() || hist) dict else dict.sortedByDescending { it.score + (bn?.context(prevW, it.word) ?: 0f) }
        for (c in ranked) if (c.word !in list) list.add(c.word)
        val lower = Phonetic.convert(r.lowercase(), prefs.banglaDigits)
        if (lower !in list) list.add(lower)
        if (prefs.mixEnglish && r.length >= 3) en?.complete(r.lowercase(), 3)?.filter { !hist || en?.isLearned(it.word) != true }?.forEach { c ->
            val w2 = if (r[0].isUpperCase()) c.word.replaceFirstChar { it.uppercase() } else c.word
            if (w2 !in list && list.size < 14) list.add(w2)
        }
        if (r.length > 1 && r.any { it.isLetter() } && r !in list) list.add(r)
        withExtras(list, def)
        val di = list.indexOf(def)
        val out = aiTail(list, di + 1, ctx, useAi, stale, bn)
        return Sugg(out, di, def)
    }

    /** True when the word being typed is part of a URL, email, handle or file name: never autocorrect there. */
    private fun inLinkContext(): Boolean {
        val b = currentInputConnection?.getTextBeforeCursor(48, 0)?.toString() ?: return false
        val tail = b.substringAfterLast(' ').substringAfterLast('\n')
        val tok = if (composing && tail.endsWith(word)) tail.dropLast(word.length) else tail
        return tok.isNotEmpty() && (tok.last() in "./@:_-#" || tok.contains("://") || tok.contains("www"))
    }

    private fun applyCase(typed: String, w: String): String = when {
        typed.length > 1 && typed.all { it.isUpperCase() } -> w.uppercase()
        typed.firstOrNull()?.isUpperCase() == true -> w.replaceFirstChar { it.uppercase() }
        else -> w
    }

    /**
     * v3.11 English: contractions (dont → don't, im → I'm) and i → I, proximity-weighted autocorrect (neighbouring keys
     * cost less), and up to 8 ranked suggestions: completions + typo matches + next-word predictions for the previous
     * word, learned words ranked up. ⌫ right after an autocorrect restores the typed word and learns it.
     * v3.13: computed on the suggestion worker; the model reorders the suggestions after the auto-pick.
     */
    private fun updateEnglish() {
        if (restricted) { cancelSugg(); bar?.showTools(); return } // v4.7 (I2)
        val t = word.toString()
        if (t.length == 1) { wordCtx = null; xCtx = null }
        val ctx = ctxForWord()
        lastEdit = System.currentTimeMillis(); currentInputConnection?.setComposingText(t, 1)
        ensureEn()
        val prev = lastWord.lowercase()
        val autoOk = prefs.autoCorrect && policy.autoCorrect && !inLinkContext()
        schedule(false) { useAi, stale -> englishSugg(t, prev, autoOk, ctx, useAi, stale) }
    }

    private fun englishSugg(t: String, prev: String, autoOk: Boolean, ctx: List<String>, useAi: Boolean, stale: () -> Boolean): Sugg {
        val d = en
        val list = ArrayList<String>(); list.add(t)
        var def = t
        if (d != null && d.ready) {
            val hist = noHistory // v4.7 (I7)
            val lower = t.lowercase()
            val known = d.contains(lower) || d.contains(t)
            val comps = d.complete(lower, 16).filter { !hist || !d.isLearned(it.word) }
            val corr = (if (!known && t.length >= 2) d.corrections(lower, 4) else emptyList()).filter { !hist || !d.isLearned(it.word) }
            val fix = if (autoOk && !d.isLearned(lower)) EnAuto.fix(t) else null
            if (fix != null) { if (fix.second) def = fix.first; if (fix.first !in list) list.add(fix.first) }
            else if (autoOk) EnAuto.decide(t, known, corr)?.let { def = EnAuto.applyCase(t, it) }
            if (def !in list) list.add(def)
            val ranked = Suggest.rank(lower, comps, corr, if (hist) emptyList() else d.next(prev, 24),
                { if (hist) 0f else d.context(prev, it) }, Suggest.MAX, { d.freqOf(it) })
            for (w0 in ranked) { val w = EnAuto.applyCase(t, w0); if (w !in list && list.size < 11) list.add(w) }
        }
        withExtras(list, def)
        val di = list.indexOf(def)
        return Sugg(if (d != null) aiTailEn(list, maxOf(di, 0) + 1, ctx, useAi, stale, d) else list, di, null)
    }

    /**
     * Probhat and the other fixed Bangla layouts (v3.11): what was typed stays the default; up to 8 ranked Bangla
     * completions, typo-tolerant matches (ি/ী, ু/ূ, ন/ণ, স/শ/ষ … cost less) and next-word predictions follow.
     */
    private fun updateProbhat() {
        if (restricted) { cancelSugg(); bar?.showTools(); return } // v4.7 (I2)
        val t = word.toString() + (bijoyKar ?: "")
        if (t.length <= 1) { wordCtx = null; xCtx = null }
        val ctx = ctxForWord()
        lastEdit = System.currentTimeMillis(); currentInputConnection?.setComposingText(t, 1)
        val prev = lastWord
        schedule(false) { useAi, stale -> probhatSugg(t, prev, ctx, useAi, stale) }
    }

    private fun probhatSugg(t: String, prev: String, ctx: List<String>, useAi: Boolean, stale: () -> Boolean): Sugg {
        val list = ArrayList<String>()
        val fix = if (prefs.spellFix) SmartTools.spelling[t] else null
        // v4.3: the spelling fix is the auto-pick only where the field allows changing the text
        if (fix != null && policy.dictionaryDefault) list.add(fix)
        list.add(t)
        if (fix != null && !policy.dictionaryDefault) list.add(fix)
        val d = bn
        if (d != null && d.ready && t.isNotEmpty()) {
            val hist = noHistory // v4.7 (I7)
            val comps = d.complete(t, 16).filter { !hist || !d.isLearned(it.word) }
            val typos = (if (comps.size < 4 && t.length >= 3) d.corrections(t, 3, Int.MAX_VALUE) else emptyList())
                .filter { !hist || !d.isLearned(it.word) }
            val ranked = Suggest.rank(t, comps, typos, if (hist) emptyList() else d.next(prev, 24),
                { if (hist) 0f else d.context(prev, it) }, Suggest.MAX, { d.freqOf(it) })
            for (w in ranked) if (w !in list && list.size < 11) list.add(w)
        }
        withExtras(list, t)
        return Sugg(aiTail(list, list.indexOf(t) + 1, ctx, useAi, stale, d), 0, null)
    }

    private fun isEmojiOnly(s: String) = s.isNotEmpty() && s.none { it.isLetterOrDigit() }

    /** Commits what is being composed. useDefault=true applies the auto pick (dictionary / autocorrect / smart result). */
    private fun commitComposing(useDefault: Boolean, suffix: String = "") {
        val ic = currentInputConnection ?: return
        flushSugg()
        if (!composing) { if (suffix.isNotEmpty()) ic.commitText(suffix, 1); return }
        if (bijoyKar != null) flushBijoy()
        if (smart.isNotEmpty()) {
            val chosen = if (useDefault) candWords.getOrNull(defaultIdx) ?: smart.toString() else smart.toString()
            smart.clear(); finishWord(chosen, suffix, null, learn = false); return
        }
        val typed = if (roman.isNotEmpty()) Phonetic.convert(roman.toString(), prefs.banglaDigits) else word.toString()
        val chosen = if (useDefault && defaultIdx in candWords.indices) candWords[defaultIdx]
            else if (roman.isNotEmpty()) (candWords.getOrNull(defaultIdx) ?: typed) else word.toString()
        finishWord(chosen, suffix, originalForUndo = if (mode == Mode.ENGLISH && chosen != word.toString()) word.toString() else null)
    }

    private fun pickCandidate(i: Int, tapped: String? = null) = withUndo(UndoHistory.Kind.INSERT) { pickCandidate0(i, tapped) }
    private fun pickCandidate0(i: Int, tapped: String? = null) {
        // v4.0: the strip changed under the finger and the tapped word is gone: commit what the user saw
        if (i < 0) { if (tapped != null && composing && !predictions && smart.isEmpty() && barQ == null && clipQuery == null && emojiQuery == null && pickList == null && spellList == null) finishWord(tapped, " ", null); return }
        val w = candWords.getOrNull(i) ?: return
        if (spellList != null && candWords === spellList) { applySpell(i); return }
        if (pickList != null && candWords === pickList) {
            pickList = null
            val m = pickModes.getOrNull(i)
            val extra = i - pickModes.size
            if (extra == 1) { bar?.showTools(); openCursorBar(); return }
            if (extra == 2) { bar?.showTools(); onTool("incognito"); return }
            if (m == null) (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            else if (!restricted) { mode = m; prefs.mode = m.name; layer = 0; shift = 0; updateAutoCap(); applyLayout() } // v4.7 (I2)
            bar?.showTools(); return
        }
        xchips.getOrNull(i)?.let { x -> if (w == x.label) { useX(x); return } }
        offerChip?.let { label ->
            val t = offerText
            dropOffer()
            if (i == 0 && w == label && t != null) { currentInputConnection?.commitText(t, 1); bar?.showTools(); return }
        }
        if (snipChip != null && w == snipChip && composing) {
            // the shortcut's text replaces the typed word and is not learned as a word
            snipChip = null; finishWord(w, if (w.endsWith("\n")) "" else " ", null, learn = false); return
        }
        if (otp != null && i == 0 && w == "📋 $otp") {
            currentInputConnection?.commitText(otp, 1)
            otpUsedCode = otp; otpUsedAt = System.currentTimeMillis(); otpSeenCode = null; otpSeenAt = 0L // v4.7 (I1) memory only
            otp = null; bar?.showTools(); return
        }
        otp = null
        if (barQ != null) { barQAction(i); return }
        if (clipQuery != null) {
            if (i > 0) clipHits.getOrNull(i - 1)?.let { currentInputConnection?.commitText(it, 1) }
            endClipSearch(); return
        }
        if (emojiQuery != null) {
            if (i > 0) { currentInputConnection?.commitText(w, 1); if (!noLearn) prefs.countEmoji(w); refreshStrip() }
            endEmojiSearch(); return
        }
        if (!noLearn) prefs.countSugg()
        if (predictions) {
            currentInputConnection?.commitText("$w ", 1)
            // v3.13: a phrase chip («আমি ভালো আছি») commits every word and learns them in order
            if (w.contains(' ')) { var p = lastWord; for (x in w.split(' ')) { learn(x, p); p = x }; lastWord = p } else { learn(w); lastWord = w }
            wordCtx = null; xCtx = null; showPredictions(); return
        }
        if (smart.isNotEmpty() && Currency.isRateChip(w)) { prefs.rates()?.let { r -> toast(L("হার আনা হয়েছে: ", "Rates fetched: ") + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(r.at)) + " · open.er-api.com") } ?: toast(w); return }
        if (smart.isNotEmpty()) { smart.clear(); finishWord(w, if (w.contains('\n')) "" else " ", null, learn = false); return }
        if (isEmojiOnly(w) && composing) {
            val base = candWords.getOrNull(defaultIdx) ?: ""
            finishWord(base, " ", null); currentInputConnection?.commitText("$w ", 1); return
        }
        if (mode == Mode.HANDWRITING && word.isNotEmpty()) { finishWord(w, "", null); hw?.pad?.clear(); return }
        if (roman.isNotEmpty() && !noLearn && i != defaultIdx) mem?.put(roman.toString(), w) // v4.7 (I6)
        finishWord(w, " ", null)
    }

    private fun removeSuggestion(i: Int) {
        val w = candWords.getOrNull(i) ?: return
        if (spellList != null && candWords === spellList) return
        if (predictions || composing) {
            val d = if (w.any { it in '\u0980'..'\u09FF' }) bn else en
            val key = if (d === en) w.lowercase() else w
            val learned = d?.isLearned(key) == true
            d?.forget(key)
            mem?.forgetWord(w)
            toast(if (learned) L("“$w” শেখা শব্দ থেকে মুছে ফেলা হলো", "“$w” removed from learned words") else L("“$w” সাজেশন থেকে সরানো হলো", "“$w” removed from suggestions"))
            // refresh the strip without the removed word
            val rest = candWords.filterIndexed { j, _ -> j != i }
            // v4.0: the strip is refreshed for every chip (the auto-pick too: the next one becomes the default)
            if (rest.isNotEmpty()) {
                candWords = rest
                val wasDefault = defaultIdx == i
                defaultIdx = when { defaultIdx > i -> defaultIdx - 1; wasDefault -> if (composing) 0 else -1; else -> defaultIdx }
                // the removed word was shown in the text as the auto-pick: show the new one instead
                if (wasDefault && roman.isNotEmpty()) { lastEdit = System.currentTimeMillis(); currentInputConnection?.setComposingText(rest[0], 1) }
                bar?.showCandidates(rest, defaultIdx)
            } else if (predictions) { predictions = false; candWords = emptyList(); bar?.showTools() }
        }
    }

    private fun finishWord(w: String, suffix: String, originalForUndo: String?, learn: Boolean = true) {
        val ic = currentInputConnection ?: return
        cancelSugg(); wordCtx = null; xCtx = null
        val prevW = lastWord
        val shown = if (mode == Mode.ENGLISH && prefs.fancy != 0 && !restricted) Fancy.apply(w, prefs.fancy) else w
        lastEdit = System.currentTimeMillis(); ic.setComposingText(shown, 1); ic.finishComposingText()
        if (w.isNotBlank() && !noLearn) prefs.countWord(w.any { it in '\u0980'..'\u09FF' })
        if (suffix.isNotEmpty()) ic.commitText(suffix, 1)
        undo = if (originalForUndo != null) originalForUndo to (w + suffix) else null
        roman.clear(); clearWord(); smart.clear()
        if (learn) learn(w, lastWord)
        lastWord = if (learn) w else ""
        updateAutoCap()
        if (!(learn && offerSpell(w, suffix, prevW))) showPredictions()
    }

    // ---------------------------------------------------------------- v3.12 Bangla spell check
    private class SpellOffer(val target: String, val repl: List<String>)
    private var spellOffer: SpellOffer? = null
    private var spellList: List<String>? = null

    /** After a Bangla word + space: if it looks misspelled, its corrections replace the predictions in the strip. */
    private fun offerSpell(w: String, suffix: String, prev: String): Boolean {
        spellOffer = null; spellList = null
        if (!prefs.spellCheck || restricted || noSuggestField || passwordField || noHistory || mode == Mode.ENGLISH || suffix != " " || !BnNorm.isBangla(w)) return false // v4.7 (I7)
        val d = bn ?: return false
        if (!d.ready) return false
        val ki = BnSpell.kiKi(prev, w)
        val labels: List<String>; val offer: SpellOffer
        if (ki != null) {
            labels = listOf("কি → কী")
            offer = SpellOffer("কি $w$suffix", listOf("কী $w$suffix"))
        } else {
            val sug = runCatching { BnSpell.suggest(w, { d.contains(it) }, { d.freqOf(it) }, { t -> d.corrections(t, 3, 60000).map { it.word } }) }.getOrDefault(emptyList())
            if (sug.isEmpty()) return false
            labels = sug.map { "✓ $it" }
            offer = SpellOffer(w + suffix, sug.map { it + suffix })
        }
        spellOffer = offer; spellList = labels
        candWords = labels; defaultIdx = -1; predictions = false
        bar?.showCandidates(labels, -1)
        // v3.13: the on-device model reorders the corrections by what fits after the previous words
        if (aiOn && ki == null && offer.repl.size > 1) {
            val a = ai; val g = ++sgGen; pendingSync = null
            val ctx = contextWords().dropLast(1)
            val cands = offer.repl.map { it.trim() }
            sg?.postAtTime({
                val sc = a?.scoreWords(ctx, cands, { g != sgGen }) ?: return@postAtTime
                val order = cands.indices.sortedByDescending { -0.5f * it + 0.6f * sc[it] }
                if (order == cands.indices.toList()) return@postAtTime
                ui.post {
                    if (g != sgGen || spellOffer !== offer) return@post
                    val o2 = SpellOffer(offer.target, order.map { offer.repl[it] }); val l2 = order.map { labels[it] }
                    spellOffer = o2; spellList = l2; candWords = l2; bar?.showCandidates(l2, -1)
                }
            }, SG_TOKEN, android.os.SystemClock.uptimeMillis())
        }
        return true
    }

    private fun applySpell(i: Int) {
        val o = spellOffer ?: return
        val r = o.repl.getOrNull(i) ?: return
        spellOffer = null; spellList = null
        val ic = currentInputConnection ?: return
        if (ic.getTextBeforeCursor(o.target.length, 0)?.toString() == o.target) {
            ic.beginBatchEdit(); ic.deleteSurroundingText(o.target.length, 0); ic.commitText(r, 1); ic.endBatchEdit()
            val nw = r.trim().substringAfterLast(' ')
            if (!noLearn) bn?.learn(nw)
            lastWord = nw
            showPredictions()
        } else { candWords = emptyList(); bar?.showTools() }
    }

    private fun learn(w: String, prev: String = "") {
        if (noLearn) return
        if (w.any { it in '\u0980'..'\u09FF' }) bn?.learn(w, if (prev.any { it in '\u0980'..'\u09FF' }) prev else "")
        else if (w.all { it.isLetter() || it == '\'' }) { ensureEn(); en?.learn(w.lowercase(), if (prev.all { it.isLetter() || it == '\'' }) prev.lowercase() else "") }
        // v3.13 personal learning of the on-device model (small tokens, local only, never in private fields)
        if (aiOn && w.any { it.isLetter() }) { val a = ai; sg?.post { if (a?.ensureLoaded() == true) a.learn(if (w.any { it in '\u0980'..'\u09FF' }) w else w.lowercase(), prev) } }
        scheduleSave()
    }

    private fun showPredictions() {
        if (!prefs.nextWord || restricted || noHistory || passwordField || lastWord.isEmpty()) { predictions = false; bar?.showTools(); return } // v4.7 (I7)
        val bangla = lastWord.any { it in '\u0980'..'\u09FF' }
        if (!bangla) ensureEn()
        val d = if (bangla) bn else en
        val nx = d?.next(lastWord, 9) ?: emptyList()
        val cap = mode == Mode.ENGLISH && shift > 0
        fun cased(l: List<String>) = if (cap) l.map { it.replaceFirstChar { c -> c.uppercase() } } else l
        if (nx.isEmpty() && !aiOn) { predictions = false; bar?.showTools(); return }
        if (nx.isNotEmpty()) { val list = cased(nx); candWords = list; defaultIdx = -1; predictions = true; bar?.showCandidates(list, -1) }
        else { predictions = false; bar?.showTools() }
        // v3.13: the on-device model re-ranks / adds next words and offers a 2–3 word phrase, on the worker
        if (!aiOn || d == null) return
        val a = ai ?: return
        val g = ++sgGen; pendingSync = null
        val ctx = contextWords().map { if (bangla) it else it.lowercase() }
        val prev = if (bangla) lastWord else lastWord.lowercase()
        sg?.postAtTime({
            if (g != sgGen) return@postAtTime
            val stale = { g != sgGen }
            val pinned = nx.indexOfFirst { d.learnedPair(prev, it) < 2 }.let { if (it < 0) nx.size else it }
            val preds = a.predictNext(ctx, nx.drop(pinned).take(6), 12, stale)
            if (preds.isEmpty() || stale()) return@postAtTime
            val known = { w: String -> d.contains(w) }
            val list = ArrayList(AiBlend.next(nx, pinned, preds, known, 9))
            if (list.isNotEmpty()) a.phrase(ctx, list[0], 2, stale)?.let { (more, lp) ->
                val ws = more.split(' ').filter { it.isNotEmpty() }
                if (AiBlend.phraseOk(lp, ws, known)) list.add(minOf(2, list.size), list[0] + " " + more)
            }
            Perf.aiMs = a.lastInferMs
            ui.post {
                if (g != sgGen || composing || lastWord.isEmpty()) return@post
                val shown = cased(list)
                candWords = shown; defaultIdx = -1; predictions = true
                bar?.showCandidates(shown, -1)
            }
        }, SG_TOKEN, android.os.SystemClock.uptimeMillis())
    }

    private fun updateAutoCap() {
        if (mode != Mode.ENGLISH || layer != 0 || !prefs.autoCap || shift == 2) return
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo ?: return
        if (info.inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT || restricted) return
        val v = info.inputType and InputType.TYPE_MASK_VARIATION
        val flags = if (v == 0 || v == InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE || v == InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE ||
            v == InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT) info.inputType or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES else info.inputType
        val ns = if (ic.getCursorCapsMode(flags) != 0) 1 else 0
        if (ns != shift) { shift = ns; kb?.shift = shift }
    }
}
