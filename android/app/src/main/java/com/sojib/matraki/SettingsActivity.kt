package com.sojib.matraki

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.*

/**
 * MatraKi app — three tabs (লেআউট / থিম / সেটিংস). v3.17 premium light design ([Lux], intro design 11): ivory page,
 * white frosted cards with warm hairlines and soft shadows, deep ink text, champagne-gold buttons, toggles, sliders
 * and segmented pills, drawn line icons and chevrons, big headers on an 8 dp grid. «অ্যাপের রং কিবোর্ডের থিমে» (off by
 * default) recolours the same design from the keyboard theme ([AppTheme.from]).
 */
class SettingsActivity : Activity() {
    companion object {
        /** v4.1: the keyboard's «থিম» shortcut opens this tab directly. */
        const val EXTRA_TAB = "matraki_tab"
        /** v4.2: the keyboard's «আমার তথ্য» › «সম্পাদনা» opens that settings page directly. */
        const val EXTRA_SUB = "matraki_sub"
    }
    private lateinit var prefs: Prefs
    private lateinit var th: Theme
    private var tiro: Typeface? = null
    private lateinit var body: FrameLayout
    private lateinit var nav: LinearLayout
    private var tab = 0
    private var subPage: String? = null
    private val PHOTO_MAX = 1600

    // v3.17: the app follows the keyboard theme ([AppTheme]: theme colours, text pushed to ≥ 4.5:1 on every surface;
    // Onyx / Paper keep their exact palette)
    private var pal: AppPalette = AppTheme.onyx
    private val surface get() = pal.surface
    private val surface2 get() = pal.surface2
    private val line get() = pal.line
    private val page get() = pal.page
    private val soft get() = pal.soft
    private val ink get() = pal.ink
    private val mut get() = pal.mut
    private val brass get() = pal.accent
    private val onAcc get() = pal.onAccent
    private val gold get() = pal.gold
    private val onGold get() = pal.onGold
    /** Error / destructive text, readable on the current cards. */
    private val errC get() = pal.danger
    private var animDemo = false
    /** v3.21 backup: put the Groq key in the file too (off by default, not remembered) */
    private var backupKey = false
    /** v4.2 backup: put «আমার তথ্য» in the file too (off by default, not remembered; warned) */
    private var backupInfo = false
    /** v4.2 Settings › থিম search text (kept while the tab is rebuilt) */
    private var themeQuery = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        prefs = Prefs(this)
        tiro = Ui.bnFont(this, "tiro")
        tab = savedInstanceState?.getInt("tab") ?: intent?.getIntExtra(EXTRA_TAB, 0)?.coerceIn(0, 2) ?: 0
        // v3.15: a short intro slideshow the first time the app opens (again from Settings › «পরিচিতি আবার দেখুন»)
        // v4.2: also once after an update from a version before the 4.1.1 voice intro ([IntroGate])
        // v4.2.2: recreated mid-intro (rotation, dark mode, a config change right after the first launch): the intro
        // comes back on its slide; 4.2.1 dropped it, showed the notification prompt and never spoke
        val savedIntro = savedInstanceState?.getBoolean("intro_on", false) == true
        // v4.4: the shapla logo animation on a cold start from the launcher ([SplashView]); the shell is built
        // underneath right away. The first-run intro (it speaks) waits until the splash is gone.
        val splash = SplashView.shouldShow(intent, savedInstanceState)
        if (savedIntro) showIntro(savedInstanceState?.getInt("intro_slide", 0) ?: 0)
        else if (IntroGate.shouldShow(prefs.introSeen, prefs.introVersion) && savedInstanceState == null) {
            if (splash) { introOn = true; introPending = true; setContentView(View(this).apply { setBackgroundColor(SplashView.BG) }) }
            else showIntro()
        } else buildShell()
        if (splash && !SplashView.show(this) { if (introPending && !isFinishing) { introPending = false; showIntro() } } && introPending) {
            introPending = false; showIntro()
        }
        Updater.schedule(this)
        Updater.cleanup(this)
        // v4.2.1: the Android 13+ notification prompt pauses the activity, which stopped the intro's first clip (the
        // Nothing Phone (3a) heard nothing): it is asked only once the intro is gone ([maybeAskNotif] in onDone / closeIntro)
        if (!introOn) maybeAskNotif()
        handleUpdateIntent(intent)
        handleSubIntent(intent)
        Updater.checkOnOpen(this) { runOnUiThread { if (subPage == "update") renderUpdate() } }
    }

    override fun onNewIntent(i: Intent?) {
        super.onNewIntent(i); setIntent(i)
        val t = i?.getIntExtra(EXTRA_TAB, -1) ?: -1
        if (t in 0..2 && !introOn && ::body.isInitialized) { i?.removeExtra(EXTRA_TAB); show(t) }
        handleUpdateIntent(i)
        handleSubIntent(i)
    }

    private fun handleSubIntent(i: Intent?) {
        val id = i?.getStringExtra(EXTRA_SUB) ?: return
        i.removeExtra(EXTRA_SUB)
        val e = entries.firstOrNull { it.id == id } ?: return
        if (introOn) closeIntro()
        tab = 2; show(2); openSub(e)
    }

    /** Opens the Updates page when asked (older notifications did this). */
    private fun handleUpdateIntent(i: Intent?) {
        if (i?.getBooleanExtra(Updater.EXTRA_OPEN, false) != true) return
        i.removeExtra(Updater.EXTRA_OPEN)
        val start = i.getBooleanExtra(Updater.EXTRA_START, false); i.removeExtra(Updater.EXTRA_START)
        if (introOn) closeIntro()
        tab = 2; show(2); openSub(entries.first { it.id == "update" })
        if (start) Updater.available(this)?.let { if (Updater.canInApp(this, it) && (Updater.dl == Updater.Dl.IDLE || Updater.dl == Updater.Dl.FAILED)) startDl(it) }
    }

    private var introOn = false
    /** v4.4: the first-run intro is held back until the launch splash has played */
    private var introPending = false
    private var introView: IntroView? = null
    /** v4.1.1 «ভয়েস গাইড»: the spoken intro and setup clips ([VoiceGuide]). */
    private val voice by lazy { VoiceGuide(this) }
    private val setupVoice = SetupVoice()
    /** 0 = MatraKi off in the phone's keyboard list, 1 = on but not the current keyboard, 2 = the current keyboard. */
    private fun imeState(): Int {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = runCatching { imm.enabledInputMethodList.any { it.packageName == packageName } }.getOrDefault(false)
        if (!enabled) return 0
        val selected = (Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: "").startsWith(packageName)
        return if (selected) 2 else 1
    }
    /** The user started the setup («চালু করুন»): from now on the setup clips follow what the phone reports. */
    private fun watchSetup() { setupVoice.seen(imeState()); setupVoice.watching = true }
    private val setupCheck = Runnable {
        val clip = setupVoice.next(imeState())
        if (clip != null) { introPaused = false; voice.play(clip) }
        // v4.2.1: no setup clip due but the intro's clip was cut by the pause: say the slide again
        else if (introPaused) replayIntro()
    }

    private fun showIntro(start: Int = 0) {
        introOn = true
        // v4.1.1: the intro follows the app look (light by default, dark, or auto with the phone's dark mode)
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val ip = AppTheme.look(if (prefs.appLook == "lux") "light" else prefs.appLook, night)
        window.statusBarColor = ip.page; window.navigationBarColor = ip.page
        window.decorView.setBackgroundColor(ip.page)
        if (android.os.Build.VERSION.SDK_INT >= 26) window.decorView.systemUiVisibility = if (ip.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        else if (android.os.Build.VERSION.SDK_INT >= 23) window.decorView.systemUiVisibility = if (ip.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val v = IntroView(this, tiro, prefs.uiEnglish,
            onEnable = {
                watchSetup()
                val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
                try { if (!enabled) startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) else imm.showInputMethodPicker() } catch (_: Exception) {}
            },
            onDone = { introView = null; prefs.introSeen = true; introOn = false; tab = 0; buildShell(); maybeAskNotif() },
            pal = ip, voice = voice)
        introView = v
        if (start > 0) v.showSlide(start)
        if (start > 0) v.post { v.replay() }
        setContentView(v)
    }

    /** Leaves the intro (back key, update notification): quiet first. */
    private fun closeIntro() { introPending = false; introView?.quiet(); introView = null; prefs.introSeen = true; introOn = false; buildShell(); maybeAskNotif() }

    /** v4.2.1: the one-time notification prompt for update alerts (Android 13+), never while the intro is showing. */
    private fun maybeAskNotif() {
        if (introOn) return
        if (android.os.Build.VERSION.SDK_INT >= 33 && prefs.updNotify && !prefs.updAskedNotif) { prefs.updAskedNotif = true; askNotifPermission() }
    }
    /** v4.2.1: set when the activity paused with the intro up (its clip was stopped); the next resume speaks the slide again. */
    private var introPaused = false
    /** Speaks the intro's current slide again after a pause (clears [introPaused]). */
    private fun replayIntro() { introPaused = false; if (introOn) introView?.takeIf { !it.isFinished }?.replay() }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // back from the phone's keyboard settings or the keyboard picker: say what to do next (once per step)
        ui.removeCallbacks(setupCheck)
        if (hasFocus && setupVoice.watching) ui.postDelayed(setupCheck, 600)
    }

    override fun onPause() { ui.removeCallbacks(setupCheck); if (introOn) introPaused = true; voice.stop(); super.onPause() }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out); out.putInt("tab", tab)
        // v4.2.2: keep the intro (and its slide) across a recreate
        val iv = introView
        if (introOn && iv != null && !iv.isFinished) { out.putBoolean("intro_on", true); out.putInt("intro_slide", iv.slide) }
        // v4.4: recreated while the splash still held the first-run intro back: the new activity opens the intro
        else if (introPending) { out.putBoolean("intro_on", true); out.putInt("intro_slide", 0) }
    }

    private fun buildShell() {
        // v3.17: rebuilding the same tab (e.g. after picking a theme) keeps its scroll position
        val keepY = if (::body.isInitialized && subPage == null) (body.getChildAt(0) as? ScrollView)?.scrollY ?: 0 else 0
        th = prefs.themeObj(this)
        val night = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        pal = if (prefs.appFollowTheme) AppTheme.from(prefs.baseTheme(this)) else AppTheme.look(prefs.appLook, night)
        window.statusBarColor = page; window.navigationBarColor = surface
        window.decorView.setBackgroundColor(page)
        if (android.os.Build.VERSION.SDK_INT >= 26) window.decorView.systemUiVisibility =
            if (pal.dark) 0 else (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
        else if (android.os.Build.VERSION.SDK_INT >= 23) window.decorView.systemUiVisibility = if (pal.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(page) }
        // app bar
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(16), dp(12), dp(8)) }
        bar.addView(ImageView(this).apply { setImageResource(R.drawable.logo); elevation = dp(2).toFloat(); clipToOutline = false }, LinearLayout.LayoutParams(dp(40), dp(40)))
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
        tcol.addView(TextView(this).apply { text = "MatraKi মাত্রা-কী"; setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); setTextColor(ink); typeface = tiro })
        tcol.addView(TextView(this).apply { text = "Type Smarter. Write Better."; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); setTextColor(mut); letterSpacing = 0.02f })
        bar.addView(tcol, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(TextView(this).apply {
            text = if (prefs.uiEnglish) "বাং" else "EN"; typeface = tiro; setTextColor(brass); gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); background = Ui.bgStroke(surface, dp(16).toFloat(), line, dp(1))
            setOnClickListener { prefs.uiEnglish = !prefs.uiEnglish; buildShell() }
        }, LinearLayout.LayoutParams(dp(48), dp(32)).apply { marginEnd = dp(4) })
        bar.addView(iconBtn("help") { help() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        root.addView(bar)
        body = FrameLayout(this)
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(surface); setPadding(dp(12), dp(8), dp(12), dp(12)) }
        root.addView(View(this).apply { setBackgroundColor(line) }, LinearLayout.LayoutParams(-1, dp(1)))
        root.addView(nav)
        setContentView(root)
        show(tab)
        if (keepY > 0) (body.getChildAt(0) as? ScrollView)?.let { sv -> sv.post { sv.scrollTo(0, keepY) } }
    }

    private fun show(t: Int) {
        closeSpot()
        tab = t; subPage = null
        nav.removeAllViews()
        listOf(Triple("keyboard", L("লেআউট", "Layouts"), 0), Triple("palette", L("থিম", "Themes"), 1), Triple("gear", L("সেটিংস", "Settings"), 2)).forEach { (ic, label, i) ->
            val sel = i == tab
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(4), 0, dp(2))
                setOnClickListener { show(i) }
                contentDescription = label
            }
            // v3.17: a brushed-gold pill behind the selected tab's icon
            val ind = FrameLayout(this).apply { background = if (sel) goldBg(dp(16).toFloat()) else null }
            ind.addView(LuxIconView(this, ic, if (sel) onGold else mut, weight = if (sel) 2f else 1.8f), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
            item.addView(ind, LinearLayout.LayoutParams(dp(60), dp(32)))
            item.addView(TextView(this).apply { text = label; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f); setTextColor(if (sel) ink else mut); gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) })
            nav.addView(item, LinearLayout.LayoutParams(0, -2, 1f))
        }
        body.removeAllViews()
        body.addView(when (t) { 0 -> layoutsTab(); 1 -> themesTab(); else -> settingsTab() })
    }

    override fun onBackPressed() {
        if (introOn) { closeIntro(); return }
        if (spot != null) { closeSpot(); return }
        if (subPage == "tips" && tour.tab == 3) { tour.tab = 0; tipsPage(); return }
        if (subPage != null) show(2) else if (tab != 0) show(0) else super.onBackPressed()
    }

    override fun onResume() {
        super.onResume()
        if (!introOn && tab == 0 && subPage == null && ::body.isInitialized) show(0)
        // v4.2.1: back with the intro up (system dialog, another app): its clip was stopped in onPause; speak the
        // current slide again, unless the setup check is watching (it plays a setup clip or replays the slide itself)
        if (introOn && introPaused && !setupVoice.watching) replayIntro()
        // v4.0: back from «অজানা অ্যাপ ইনস্টল» with the permission: the install continues by itself
        if (pendingInstall && Updater.mayInstall(this) && Updater.dlFile != null) { pendingInstall = false; doInstall() }
        if (subPage == "update") renderUpdate()
    }

    override fun onDestroy() { ui.removeCallbacksAndMessages(null); voice.stop(); super.onDestroy() }

    // =============================================================== Layouts tab
    private fun layoutsTab(): View {
        val (sv, col) = scrollCol()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val selected = (Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: "").startsWith(packageName)
        pageHeader(col, L("টাইপিং স্টাইল", "Typing style"), L("যেগুলো চালু রাখবেন, কিবোর্ডের অ/প্র/EN বোতামে সেগুলো পালাক্রমে আসবে।", "Enabled layouts rotate on the keyboard's 🌐 language key."))
        if (!selected) {
            val c = card(col)
            c.addView(title(if (!enabled) L("MatraKi চালু করুন", "Enable MatraKi") else L("MatraKi বেছে নিন", "Select MatraKi"), 18f))
            c.addView(small(if (!enabled) L("সেটিংসে MatraKi-র পাশের সুইচ অন করুন। সতর্কবার্তা এলে OK চাপুন, এটা সব কিবোর্ডেই দেখায়।", "Turn on the switch next to MatraKi. Tap OK on the warning; Android shows it for every keyboard.") else L("প্রায় শেষ! এখন কিবোর্ড তালিকা থেকে MatraKi বেছে নিন।", "Almost done! Now pick MatraKi from the keyboard list.")))
            c.addView(primary(if (!enabled) L("কিবোর্ড চালু করুন", "Enable keyboard") else L("MatraKi বেছে নিন", "Select MatraKi")) {
                watchSetup()
                if (!enabled) startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) else imm.showInputMethodPicker()
            })
        }
        groupLabel(col, L("লেআউট বেছে নিন", "Choose your layouts"))
        val grid = GridLayout(this).apply { columnCount = 2 }
        val modes = listOf(
            Triple(Mode.PHONETIC, L("ফনেটিক  abc → বাংলা", "Phonetic  abc → বাংলা"), listOf(listOf("আমার", "amar", "আমারো"), listOf("q", "w", "e", "r", "t", "y"))),
            Triple(Mode.ENGLISH, "English", listOf(listOf("Beauty", "beautiful"), listOf("q", "w", "e", "r", "t", "y"))),
            Triple(Mode.PROBHAT, L("প্রভাত", "Probhat"), listOf(listOf("দ", "ূ", "ী", "র", "ট", "এ"), listOf("া", "স", "ড", "ত", "গ", "হ"))),
            Triple(Mode.UNIJOY, L("ইউনিজয় (বিজয়ের মতো)", "Unijoy (Bijoy-style)"), listOf(listOf("ঙ", "য", "ড", "প", "ট", "চ"), listOf("ৃ", "ু", "ি", "া", "্", "ব"))),
            Triple(Mode.BORNO, L("বর্ণমালা (সহজ)", "Alphabet (easy)"), listOf(listOf("ক", "খ", "গ", "ঘ", "ঙ", "চ"), listOf("ট", "ঠ", "ড", "ঢ", "ণ", "ত"))),
            Triple(Mode.JATIYA, L("জাতীয় (BCC)", "National (Jatiya)"), listOf(listOf("ঙ", "য", "ড", "প", "ট", "চ"), listOf("ৃ", "ু", "ি", "ব", "্", "া"))),
            Triple(Mode.BIJOY, L("বিজয় (ক্লাসিক)", "Bijoy (classic)"), listOf(listOf("ঙ", "য", "ড", "প", "ট", "চ"), listOf("ৃ", "ু", "ি", "া", "্", "ব"))),
            Triple(Mode.INSCRIPT, L("ইনস্ক্রিপ্ট", "InScript"), listOf(listOf("ৌ", "ৈ", "া", "ী", "ূ", "ব"), listOf("ো", "ে", "্", "ি", "ু", "প"))),
            Triple(Mode.AVRO_EASY, L("অভ্র ইজি", "Avro Easy"), listOf(listOf("ড়", "ং", "য", "র", "ট", "ড"), listOf("ো", "ে", "ু", "ি", "া", "্"))),
            Triple(Mode.HANDWRITING, L("হাতে লেখা (অনলাইন)", "Handwriting (online)"), listOf(listOf("✍  এখানে লিখুন"), listOf("আমি", "hello", "স্পেস"))),
            // v3.17: Arabic (standard 101), off by default; when on it joins the 🌐 language key's cycle
            Triple(Mode.ARABIC, L("আরবি  العربية", "Arabic  العربية"), listOf(listOf("ض", "ص", "ث", "ق", "ف", "غ"), listOf("ش", "س", "ي", "ب", "ل", "ا"))))
        modes.forEach { (m, name, preview) -> grid.addView(modeTile(m, name, preview), gridLp()) }
        grid.addView(voiceTile(), gridLp())
        col.addView(grid)
        groupLabel(col, L("এখানে লিখে দেখুন", "Try it here"))
        col.addView(EditText(this).apply {
            hint = "ami banglay gan gai  ·  =500*15%  ·  @today"; setHintTextColor(mut); setTextColor(ink); typeface = tiro
            background = Ui.bgStroke(surface, dp(18).toFloat(), line, dp(1)); setPadding(dp(16), dp(14), dp(16), dp(14)); minLines = 3; gravity = Gravity.TOP
        }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(4), 0, dp(4), 0) })
        return sv
    }

    private fun modeTile(m: Mode, name: String, preview: List<List<String>>): View {
        val on = m.name in prefs.enabledModes
        val t = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(12), dp(12), dp(12))
            background = if (on) Ui.bgStroke(soft, dp(20).toFloat(), brass, dp(2)) else Ui.bgStroke(surface, dp(20).toFloat(), line, dp(1))
            elevation = dp(if (on) 3 else 1).toFloat(); shadowTint(this)
        }
        val pv = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = Ui.bg(surface2, dp(12).toFloat()); setPadding(dp(5), dp(5), dp(5), dp(5)) }
        preview.forEachIndexed { ri, row ->
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { k ->
                r.addView(TextView(this).apply {
                    text = if (k.length == 1 && k[0] in '\u09BE'..'\u09CD') "\u00A0$k" else k
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (ri == 0 && (m == Mode.PHONETIC || m == Mode.ENGLISH || m == Mode.HANDWRITING)) 11f else 13f); gravity = Gravity.CENTER; setTextColor(ink)
                    typeface = if (m == Mode.ARABIC) Typeface.DEFAULT else tiro; isSingleLine = true
                    background = if (ri == 0 && (m == Mode.PHONETIC || m == Mode.ENGLISH || m == Mode.HANDWRITING)) null else Ui.bgStroke(surface, dp(6).toFloat(), line, dp(1))
                }, LinearLayout.LayoutParams(0, dp(26), 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) })
            }
            pv.addView(r)
        }
        t.addView(pv)
        val foot = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(10), 0, 0) }
        foot.addView(TextView(this).apply { text = luxArrows(name); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTextColor(if (on) brass else ink) }, LinearLayout.LayoutParams(0, -2, 1f))
        if (on) foot.addView(ImageView(this).apply { setImageResource(R.drawable.ic_check_circle); setColorFilter(brass) }, LinearLayout.LayoutParams(dp(22), dp(22)))
        t.addView(foot)
        t.setOnClickListener {
            val s = prefs.enabledModes.toMutableSet()
            if (m.name in s) { if (s.size > 1) s.remove(m.name) else toast(L("অন্তত একটি লেআউট চালু থাকতে হবে", "Keep at least one layout on")) } else s.add(m.name)
            prefs.enabledModes = s; show(0)
        }
        return t
    }

    private fun voiceTile(): View {
        val t = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(12), dp(12), dp(12)); background = Ui.bgStroke(surface, dp(20).toFloat(), line, dp(1)); elevation = dp(1).toFloat(); shadowTint(this) }
        val pv = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = Ui.bg(surface2, dp(12).toFloat()); setPadding(dp(10), dp(10), dp(10), dp(10)) }
        pv.addView(FrameLayout(this).apply { background = goldBg(dp(20).toFloat()); addView(LuxIconView(this@SettingsActivity, "mic", onGold), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        pv.addView(small(L("বলে লিখুন…", "Speak to type…")).apply { setPadding(dp(8), 0, 0, 0) })
        t.addView(pv, LinearLayout.LayoutParams(-1, dp(66)))
        t.addView(TextView(this).apply { text = L("ভয়েস টাইপিং", "Voice typing"); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTextColor(ink); setPadding(dp(2), dp(10), 0, 0) })
        t.setOnClickListener { openSub(entries.first { it.id == "voice" }) }
        return t
    }

    private fun gridLp() = GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply {
        width = 0; setMargins(dp(5), dp(5), dp(5), dp(5))
    }

    // =============================================================== Themes tab
    private fun themesTab(): View {
        val (sv, col) = scrollCol()
        pageHeader(col, L("থিম", "Themes"), L("কিবোর্ডের রং, নিজের ছবি আর অ্যানিমেশন", "Keyboard colours, your own photo and animation"))
        // v3.17: the app has its own premium light look; this switch makes it take the keyboard theme's colours instead
        val ac = card(col)
        // v4.0: the app's own look: light (default), dark, auto (follows the phone) or the v3.17 ivory & gold
        ac.addView(TextView(this).apply { text = L("অ্যাপের চেহারা", "App look"); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f); setTextColor(ink); setPadding(0, dp(4), 0, dp(8)) })
        val looks = listOf("light", "dark", "auto", "lux")
        segmented(ac, listOf(L("হালকা", "Light") to 0, L("গাঢ়", "Dark") to 1, L("অটো", "Auto") to 2, L("সোনালি", "Gold") to 3), looks.indexOf(prefs.appLook).coerceAtLeast(0)) {
            prefs.appLook = looks[it]; tab = 1; ui.postDelayed({ buildShell() }, 120)
        }
        pill(ac, L("অ্যাপের রং কিবোর্ডের থিমে", "App colours follow the keyboard theme"), prefs.appFollowTheme,
            L("চালু করলে এই অ্যাপ কিবোর্ডের থিমের রং নেবে। বন্ধ থাকলে ওপরে বাছা চেহারা।", "On: this app takes the keyboard theme's colours. Off: the look chosen above.")) {
            prefs.appFollowTheme = it; tab = 1; ui.postDelayed({ buildShell() }, 190)
        }
        // v4.2: one browser for every theme: search, categories, favourites and recently used
        themeBrowser(col)
        shapeCards(col)
        // ---- «নিজের ছবি»: custom color theme builder + photo theme
        groupLabel(col, L("নিজের ছবি ও রং", "Your own photo & colours"))
        val cc = card(col)
        cc.addView(title(L("নিজের রঙে থিম", "Make your own theme"), 18f))
        cc.addView(small(L("প্রতিটা সারি থেকে একটা রং বেছে নিন। গ্রেডিয়েন্ট দিলে পটভূমি দুই রঙে মিশে যাবে।", "Pick a color in each row. Add a gradient to blend the background into a second color.")))
        val palette = listOf(0xFF0A0B0C, 0xFF101826, 0xFF0F2A24, 0xFF2A1033, 0xFF3A0F14, 0xFF1C1C1E, 0xFF263238, 0xFF5D4037,
            0xFFEDE9E0, 0xFFFFFFFF, 0xFFE3F2FD, 0xFFFCE4EC, 0xFFE8F5E9, 0xFFFFF8E1).map { it.toInt() }
        val keyPal = listOf(0xFF191C1F, 0xFF1E2A3D, 0xFF173B33, 0xFF3D1A4A, 0xFF4A1A20, 0xFF2C2C2E, 0xFF37474F, 0xFF6D4C41,
            0xFFFAF8F3, 0xFFFFFFFF, 0xFFBBDEFB, 0xFFF8BBD0, 0xFFC8E6C9, 0xFFFFECB3).map { it.toInt() }
        val textPal = listOf(0xFFF2EEE6, 0xFFFFFFFF, 0xFFFFE082, 0xFF80DEEA, 0xFFA5D6A7, 0xFF1A1A18, 0xFF0D47A1, 0xFF4A148C, 0xFF880E4F, 0xFF3E2723).map { it.toInt() }
        val accPal = listOf(0xFFC9A961, 0xFF8A6A2F, 0xFF1E88E5, 0xFF00897B, 0xFF43A047, 0xFFE53935, 0xFFD81B60, 0xFF8E24AA, 0xFFFB8C00, 0xFF6D4C41, 0xFF00ACC1, 0xFF546E7A).map { it.toInt() }
        val gradPal = listOf(0) + listOf(0xFF1A237E, 0xFF4A148C, 0xFF004D40, 0xFFBF360C, 0xFF880E4F, 0xFF0D47A1, 0xFF1B5E20, 0xFF3E2723, 0xFFFFCCBC, 0xFFB3E5FC, 0xFFE1BEE7).map { it.toInt() }
        fun swatchRow(label: String, key: String, pal: List<Int>, def: Int) {
            cc.addView(TextView(this).apply { text = label; typeface = tiro; setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setPadding(0, dp(10), 0, dp(4)) })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val cur = prefs.cColor(key, def)
            pal.forEach { col ->
                val sel = prefs.theme == "custom" && cur == col
                row.addView(TextView(this).apply {
                    text = if (col == 0) "✕" else ""; gravity = Gravity.CENTER; setTextColor(mut)
                    background = Ui.bgStroke(if (col == 0) surface2 else col, dp(17).toFloat(), if (sel) brass else line, dp(if (sel) 3 else 1))
                    setOnClickListener {
                        if (prefs.theme != "custom") listOf("bg" to 0xFF101826.toInt(), "key" to 0xFF1E2A3D.toInt(), "text" to 0xFFF2EEE6.toInt(), "accent" to 0xFFC9A961.toInt()).forEach { (k, d) -> if (!prefs.sp.contains("c_$k")) prefs.setCColor(k, d) }
                        prefs.setCColor(key, col); prefs.theme = "custom"; tab = 1; buildShell()
                    }
                }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(8) })
            }
            cc.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        }
        swatchRow(L("পটভূমি", "Background"), "bg", palette, 0xFF101826.toInt())
        swatchRow(L("কী", "Keys"), "key", keyPal, 0xFF1E2A3D.toInt())
        swatchRow(L("লেখা", "Text"), "text", textPal, 0xFFF2EEE6.toInt())
        swatchRow(L("অ্যাকসেন্ট", "Accent"), "accent", accPal, 0xFFC9A961.toInt())
        swatchRow(L("গ্রেডিয়েন্ট (দ্বিতীয় রং)", "Gradient (second color)"), "grad", gradPal, 0)
        if (prefs.theme == "custom") cc.addView(small(L("✓ আপনার নিজের থিম চালু আছে", "✓ Your own theme is on")).apply { setTextColor(brass); setPadding(0, dp(10), 0, 0) })
        // v4.1: the current look (colours, key shape, effects, photo) as a .matrakitheme file to share
        cc.addView(secondary(L("এই থিম ফাইলে সেভ করুন (.matrakitheme)", "Save this theme as a file (.matrakitheme)")) { exportTheme() })

        val cp = card(col)
        cp.addView(title(L("নিজের ছবি দিয়ে থিম", "Photo theme"), 18f))
        cp.addView(small(L("গ্যালারি থেকে ছবি বেছে নিন, কী-গুলো স্বচ্ছ হয়ে ছবির উপরে বসবে। ওপরের থিমের রং লেখায় থাকবে।", "Pick a photo from your gallery; keys turn see-through on top of it. The theme above sets the text colors.")))
        cp.addView(primary(if (prefs.bgImage) L("ছবি বদলান", "Change photo") else L("+ ছবি বেছে নিন", "+ Choose photo")) {
            try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 43) }
            catch (_: Exception) { try { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 43) } catch (_: Exception) { toast(L("গ্যালারি খোলা যায়নি", "Couldn't open gallery")) } }
        })
        if (prefs.bgImage) {
            slider(cp, L("ছবি গাঢ় করুন", "Dim photo"), 0, 80, prefs.bgDim, "%") { prefs.bgDim = it }
            // v3.15: which part of the photo shows (the keyboard keeps its own size; the photo is cropped to it)
            cp.addView(small(L("ছবির কোন অংশ দেখাবে", "Photo position")).apply { setTextColor(ink); setPadding(0, dp(12), 0, dp(6)) })
            segmented(cp, listOf(L("উপর", "Top") to 1, L("মাঝখান", "Middle") to 0, L("নিচ", "Bottom") to 2), prefs.bgFocus) { prefs.bgFocus = it; prefs.bgStamp = System.currentTimeMillis(); tab = 1; buildShell() }
            pill(cp, L("ছবি ঝাপসা (নরম) করুন", "Soften (blur) photo"), prefs.bgBlur) { prefs.bgBlur = it; prefs.bgStamp = System.currentTimeMillis() }
            cp.addView(danger(L("ছবি সরিয়ে ফেলুন", "Remove photo")) { prefs.bgImage = false; java.io.File(filesDir, "kb_bg.jpg").delete(); prefs.bgStamp = System.currentTimeMillis(); show(1) })
        }
        // ---- «অ্যানিমেশন»: key-press effects drawn by the keyboard itself (v3.17: 180–250 ms, fade after the finger lifts)
        val ca = card(col)
        ca.addView(title(L("অ্যানিমেশন", "Animation"), 18f))
        ca.addView(small(L("কী চাপলে স্পষ্ট কিন্তু হালকা একটা ইফেক্ট। ফোনের «অ্যানিমেশন স্কেল» পুরো বন্ধ থাকলে নিজে থেকেই বন্ধ থাকে।", "A clear but light effect when you press a key. Turns itself off only when the phone's animation scale is fully off.")))
        pill(ca, L("অ্যানিমেশন চালু", "Animations on"), prefs.animOn) { prefs.animOn = it; tab = 1; buildShell() }
        if (prefs.animOn) {
            ca.addView(small(L("কী চাপার ইফেক্ট", "Key press effect")).apply { setTextColor(ink); setPadding(0, dp(10), 0, dp(6)) })
            // v4.1: ten effects (circuit pulse, particle burst, flame, spider web, colour wave added), any theme
            chipGrid(ca, KeyAnim.ids.map { L(KeyAnim.labels[it].first, KeyAnim.labels[it].second) }, KeyAnim.ids.indexOf(prefs.keyAnim), 3) { prefs.keyAnim = KeyAnim.ids[it]; animDemo = true; tab = 1; buildShell() }
            // v3.17 live preview: mini keys in the keyboard theme; tap one to see the effect
            val sc = runCatching { Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
            val dur = KeyAnim.duration(sc)
            ca.addView(small(L("নিচের কী-তে চেপে দেখুন", "Tap a key below to try it")).apply { setPadding(0, dp(12), 0, dp(6)) })
            val pv = AnimPreviewView(this, prefs.baseTheme(this), tiro, KeyAnim.effective(true, prefs.keyAnim, sc), dur)
            ca.addView(pv, LinearLayout.LayoutParams(-1, -2))
            if (dur == 0L) ca.addView(small(L("ফোনের «অ্যানিমেশন স্কেল» বন্ধ, তাই ইফেক্ট দেখা যাবে না (ডেভেলপার অপশন)", "The phone's animation scale is off, so effects are hidden (Developer options)")).apply { setTextColor(errC); setPadding(0, dp(6), 0, 0) })
            if (animDemo) { animDemo = false; pv.post { pv.demo() } }
            pill(ca, L("খোলার সময় নিচ থেকে উঠে আসবে", "Slide up when the keyboard opens"), prefs.animOpen) { prefs.animOpen = it }
        }
        pill(ca, L("RGB Wave ফন্ট ইফেক্ট", "RGB wave letters"), prefs.rgbLabels,
            L("যেকোনো থিম ও যেকোনো ইফেক্টের সাথে চলে: কী-র লেখার ওপর রঙিন ঢেউ বইবে", "Works with any theme and effect: a rainbow flows over the key letters")) { prefs.rgbLabels = it }
        rimCard(col)
        // ---- v3.24 «ব্যাকলাইট»: coloured light around the keys
        val cb = card(col)
        cb.addView(title(L("ব্যাকলাইট", "Backlight"), 18f))
        cb.addView(small(L("কী-এর চারপাশে রঙিন আলো। একটা রং বেছে নিন, বা রংধনু। «রংধনু ঢেউ» চলমান, তাই একটু বেশি ব্যাটারি লাগে।",
            "A coloured light around the keys. Pick a colour or rainbow. «Rainbow wave» moves, so it uses a little more battery.")))
        val br = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(4)) }
        Backlight.ids.forEach { id ->
            val sel = prefs.backlight == id
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(4), 0, dp(4), 0)
                setOnClickListener { prefs.backlight = id; tab = 1; buildShell() } }
            val dot = View(this).apply {
                background = when (id) {
                    Backlight.OFF -> Ui.bgStroke(surface2, dp(20).toFloat(), line, dp(1))
                    Backlight.RAINBOW, Backlight.WAVE -> android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                        intArrayOf(0xFFFF3B4E.toInt(), 0xFFFFC857.toInt(), 0xFF39FF88.toInt(), 0xFF3D8BFF.toInt(), 0xFFB45CFF.toInt())).apply { cornerRadius = dp(20).toFloat() }
                    else -> android.graphics.drawable.GradientDrawable().apply { setColor(Backlight.swatch(id)); cornerRadius = dp(20).toFloat(); setStroke(dp(1), line) }
                }
                if (sel) { foreground = Ui.bgStroke(0, dp(20).toFloat(), brass, dp(3)) }
            }
            cell.addView(dot, LinearLayout.LayoutParams(dp(40), dp(40)))
            cell.addView(TextView(this).apply { text = Backlight.label(id, prefs.uiEnglish); typeface = tiro
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f); setTextColor(if (sel) ink else mut); gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) }, LinearLayout.LayoutParams(dp(58), -2))
            br.addView(cell)
        }
        cb.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(br) })
        if (prefs.backlight != Backlight.OFF) {
            cb.addView(small(L("উজ্জ্বলতা", "Brightness")).apply { setTextColor(ink); setPadding(0, dp(10), 0, dp(6)) })
            segmented(cb, listOf(L("হালকা", "Soft") to 1, L("মাঝারি", "Medium") to 2, L("উজ্জ্বল", "Bright") to 3), prefs.backlightLevel) { prefs.backlightLevel = it; tab = 1; buildShell() }
        }
        val c2 = card(col)
        c2.addView(title(L("কিবোর্ডের চেহারা", "Keyboard look"), 18f))
        c2.addView(small(L("কী-এর ধরন", "Key style")).apply { setTextColor(ink); setPadding(0, dp(6), 0, dp(6)) })
        segmented(c2, listOf(L("মডার্ন", "Modern") to 1, L("ক্লাসিক", "Classic") to 0), prefs.keyStyle) { prefs.keyStyle = it; tab = 1; buildShell() }
        pill(c2, L("কী-এর বর্ডার", "Key borders"), prefs.keyBorders) { prefs.keyBorders = it }
        pill(c2, L("বিশেষ বাংলা ফন্টে কী দেখান", "Custom Bangla font on keys"), prefs.banglaFont) { prefs.banglaFont = it; tab = 1; buildShell() }
        if (prefs.banglaFont) {
            c2.addView(small(L("কী আর সাজেশনের ফন্ট (লেখা অ্যাপের নিজের ফন্টেই যাবে)", "Font for keys and suggestions (typed text uses the app's own font)")).apply { setPadding(0, dp(4), 0, dp(6)) })
            val fr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            Ui.bnFonts.keys.forEach { k ->
                val sel = prefs.bnFontName == k
                fr.addView(TextView(this).apply {
                    text = "অআক"; typeface = Ui.bnFont(this@SettingsActivity, k); setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); gravity = Gravity.CENTER
                    setTextColor(if (sel) onGold else ink); background = if (sel) goldBg(dp(12).toFloat()) else Ui.bgStroke(surface2, dp(12).toFloat(), line, dp(1))
                    setPadding(dp(14), dp(8), dp(14), dp(8)); setOnClickListener { prefs.bnFontName = k; tab = 1; buildShell() }
                }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
            }
            c2.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(fr) })
        }
        c2.addView(small(L("ইমোজির গায়ের রং", "Emoji skin tone")).apply { setTextColor(ink); setPadding(0, dp(12), 0, dp(6)) })
        segmented(c2, listOf("👋" to 0, "👋🏻" to 1, "👋🏼" to 2, "👋🏽" to 3, "👋🏾" to 4, "👋🏿" to 5), prefs.skinTone) { prefs.skinTone = it; tab = 1; buildShell() }
        pill(c2, L("সংখ্যার সারি", "Number row"), prefs.numberRow) { prefs.numberRow = it }
        pill(c2, L("ইমোজি সারি (বেশি ব্যবহৃত ইমোজি)", "Emoji row (most-used emoji)"), prefs.emojiRow) { prefs.emojiRow = it }
        pill(c2, L("চাপলে বড় অক্ষর প্রিভিউ", "Key press preview"), prefs.popup) { prefs.popup = it }
        pill(c2, L("কী-এর কোণে বিকল্প অক্ষর", "Show alternate letters on keys"), prefs.showHints) { prefs.showHints = it }
        heightControl(c2)
        slider(c2, L("অক্ষরের আকার", "Letter size"), 80, 125, prefs.textScale, "%") { prefs.textScale = it }
        slider(c2, L("কী-এর কোণ গোলাকার", "Key corner roundness"), 0, 22, prefs.keyRadius, " dp") { prefs.keyRadius = it }
        // v3.14: key spacing in dp, horizontal and vertical separately; the open keyboard updates as the value moves
        c2.addView(title(L("কী-এর মাঝের ফাঁক", "Key spacing"), 16f).apply { setPadding(0, dp(18), 0, dp(2)) })
        c2.addView(small(L("ফাঁক বাড়াতে-কমাতে স্লাইডার টানুন বা − / + চাপুন। নিচের ঘরে লিখে সাথে সাথে দেখুন।",
            "Drag the slider or tap − / + to widen or narrow the gaps. Type in the box below to see it live.")))
        gapControl(c2, L("পাশাপাশি ফাঁক (↔)", "Horizontal gap (↔)"), 100, prefs.keyGapH) { prefs.keyGapH = it }
        gapControl(c2, L("উপর-নিচে ফাঁক (↕)", "Vertical gap (↕)"), 140, prefs.keyGapV) { prefs.keyGapV = it }
        c2.addView(secondary(L("ফাঁক আগের মতো করুন", "Reset spacing")) { prefs.resetKeyGaps(); tab = 1; buildShell() })
        c2.addView(EditText(this).apply {
            hint = L("এখানে লিখে দেখুন", "Try it here"); setHintTextColor(mut); setTextColor(ink); typeface = tiro
            background = Ui.bgStroke(surface, dp(16).toFloat(), line, dp(1)); setPadding(dp(16), dp(12), dp(16), dp(12))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        return sv
    }

    private fun themeTile(id: String, name: String, t: Theme): View {
        val sel = prefs.theme == id
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val tile = FrameLayout(this).apply {
            foreground = if (sel) Ui.bgStroke(0, dp(14).toFloat(), brass, dp(2)) else Ui.bgStroke(0, dp(14).toFloat(), line, dp(1))
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND; background = Ui.bg(surface2, dp(14).toFloat()); clipToOutline = true
        }
        // v3.15: a live mini keyboard drawn by the same code as the keyboard background (auto = Onyx | Paper)
        tile.addView(ThemeTileView(this, if (id == "auto") Themes.m4Dark else t, if (id == "auto") Themes.m4Light else null, tiro), FrameLayout.LayoutParams(-1, -1))
        if (sel) tile.addView(ImageView(this).apply { setImageResource(R.drawable.ic_check_circle); setColorFilter(brass); background = Ui.bg(surface, dp(11).toFloat()) },
            FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(5), dp(5), 0) })
        // v4.2: favourites carry a star (long-press a tile to add or remove it)
        if (id in prefs.themeFavs) tile.addView(ImageView(this).apply { setImageResource(R.drawable.lc_star); setColorFilter(0xFFF5A623.toInt()); background = Ui.bg(surface, dp(11).toFloat()); setPadding(dp(3), dp(3), dp(3), dp(3)) },
            FrameLayout.LayoutParams(dp(22), dp(22), Gravity.TOP or Gravity.START).apply { setMargins(dp(5), dp(5), 0, 0) })
        wrap.addView(tile, LinearLayout.LayoutParams(-1, dp(84)))
        wrap.addView(TextView(this).apply { text = if (prefs.uiEnglish) Themes.en[id] ?: name else name; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f); setTextColor(if (sel) brass else ink); gravity = Gravity.CENTER; setPadding(0, dp(5), 0, dp(4)); maxLines = 2 })
        wrap.setOnLongClickListener {
            val favs = ThemeCats.toggleFav(prefs.themeFavs, id); prefs.themeFavs = favs
            toast(if (id in favs) L("★ প্রিয় থিমে যোগ হলো", "★ Added to favourites") else L("প্রিয় থেকে সরানো হলো", "Removed from favourites"))
            tab = 1; buildShell(); true
        }
        wrap.contentDescription = (if (prefs.uiEnglish) Themes.en[id] ?: name else name) + if (id in prefs.themeFavs) " ★" else ""
        wrap.setOnClickListener {
            prefs.theme = id; prefs.themeRecent = ThemeCats.pushRecent(prefs.themeRecent, id)
            Themes.classicLook[id]?.let { (shape, rgb) -> prefs.keyShape = shape; if (rgb) prefs.rgbLabels = true }
            Themes.shaplaLook[id]?.let { prefs.keyShape = it }
            tab = 1; buildShell()
        }
        return wrap
    }

    // =============================================================== Settings tab
    private data class Entry(val id: String, val icon: Int, val title: String, val sub: String, val keys: String, val titleEn: String, val subEn: String)

    private val entries = listOf(
        Entry("typing", R.drawable.ic_keyboard, "টাইপিং ও সাজেশন", "স্মার্ট অভিধান, অটো-কারেক্ট, প্রেডিকশন", "typing suggestion autocorrect dictionary বানান prediction digits সংখ্যা", "Typing & suggestions", "Smart dictionary, autocorrect, prediction"),
        Entry("glide", R.drawable.ic_gesture, "গ্লাইড ও জেসচার", "আঙুল টেনে লেখা, কার্সর ও মুছে ফেলা", "glide swipe gesture cursor delete", "Glide & gestures", "Swipe typing, cursor and delete gestures"),
        Entry("voice", R.drawable.ic_mic, "ভয়েস", "বাংলায় Google, ইংরেজিতে Whisper, অফলাইন বাংলা", "voice whisper google groq mic speech dictation offline guide narration ভয়েস মাইক বলে লেখা অফলাইন ভয়েস গাইড", "Voice", "Google for Bangla, Whisper for English, offline Bangla"),
        Entry("smart", R.drawable.ic_auto_fix_high, "স্মার্ট টুলস", "ক্যালকুলেটর, মুদ্রা, ইউনিট, তারিখ, রিরাইট", "calculator currency qar bdt dollar riyal taka rate unit date emoji rewrite ai @today = smart মুদ্রা টাকা রিয়াল ডলার রিরাইট", "Smart tools", "Calculator, currency, units, date, rewrite"),
        Entry("myinfo", R.drawable.ic_edit, "আমার তথ্য", "নাম, ফোন, ইমেইল, ঠিকানা: লেখার সময় এক ট্যাপে", "my details personal info name phone email address autofill quick fill আমার তথ্য নাম ফোন ইমেইল ঠিকানা", "My details", "Names, phones, e-mails, addresses in one tap"),
        Entry("snippets", R.drawable.ic_edit, "নিজের শর্টকাট", "!salam, !jobbn ও আপনার নিজস্ব লেখা", "snippet shortcut text expansion !", "My shortcuts", "!salam, !jobbn and your own text"),
        Entry("layout", R.drawable.ic_view_compact, "উচ্চতা ও এক হাতের মোড", "কিবোর্ডের আকার, ভাগ করা কিবোর্ড, লং-প্রেস", "height size split tablet landscape one hand number row emoji row long press ইমোজি উচ্চতা ভাগ ট্যাবলেট logo animation লোগো এনিমেশন শাপলা", "Height & one-handed mode", "Size, split keyboard, long press"),
        Entry("toolbar", R.drawable.ic_view_compact, "টুলবার", "কোন ৬টি শর্টকাট থাকবে, কোন ক্রমে", "toolbar shortcut tools qr find replace secret টুলবার শর্টকাট কিউআর খুঁজুন গোপন", "Toolbar", "Which 6 shortcuts, in which order"),
        Entry("sound", R.drawable.ic_volume_up, "শব্দ ও কম্পন", "হ্যাপটিক ও কী-এর শব্দ", "sound vibration haptic", "Sound & vibration", "Haptic feedback and key sound"),
        Entry("privacy", R.drawable.ic_visibility_off, "প্রাইভেসি ও ডেটা", "প্রাইভেট মোড, শেখা শব্দ ও ক্লিপবোর্ড মুছুন", "privacy private incognito clear data clipboard translate অনুবাদ ক্লিপবোর্ড প্রাইভেট ইনকগনিটো তালা পাসওয়ার্ড", "Privacy & data", "Private mode, clear learned words & clipboard"),
        Entry("dict", R.drawable.ic_keyboard, "আমার অভিধান", "শেখা শব্দ দেখুন, যোগ করুন বা মুছুন", "dictionary words learned অভিধান শব্দ", "My dictionary", "See, add or remove learned words"),
        Entry("tips", R.drawable.ic_info, "কীভাবে ব্যবহার করবেন", "সব ফিচারের ছোট গাইড", "help tips tutorial guide গাইড translate অনুবাদ", "How to use", "A short guide to every feature"),
        Entry("stats", R.drawable.ic_auto_fix_high, "টাইপিং পরিসংখ্যান", "কত শব্দ লিখলেন, সাজেশন কতটা কাজে লাগল", "stats statistics words count পরিসংখ্যান", "Typing stats", "Words typed and suggestions used"),
        Entry("backup", R.drawable.ic_edit, "ব্যাকআপ ও রিস্টোর", "সেটিংস, থিম, শর্টকাট ও শেখা শব্দ এক ফাইলে", "backup restore export import matraki file ব্যাকআপ রিস্টোর ফাইল নতুন ফোন", "Backup & restore", "Settings, theme, shortcuts and learned words in one file"),
        Entry("update", R.drawable.lc_circle_arrow_up, "আপডেট", "নতুন সংস্করণ, অটো আপডেট", "update updates version upgrade new আপডেট সংস্করণ নতুন", "Updates", "New versions, automatic updates"),
        Entry("lang", R.drawable.ic_translate, "অ্যাপের ভাষা", "বাংলা বা English", "language english bangla", "App language", "Bangla or English"),
        Entry("intro", R.drawable.ic_help_outline, "পরিচিতি আবার দেখুন", "শুরুর ছোট স্লাইডশো: চালু করা, ফনেটিক, থিম, এআই", "intro welcome slideshow onboarding tour পরিচিতি শুরু", "Show the intro again", "The short welcome slideshow: setup, phonetic, themes, AI"),
        Entry("about", R.drawable.ic_info, "সম্পর্কে", "সংস্করণ, ওয়েবসাইট, লাইসেন্স", "about version website support facebook সাপোর্ট ফেসবুক", "About", "Version, website, licenses"))

    /** v3.17: drawn line icon for each settings page ([Lux.icon]). */
    private val entryIcon = mapOf("typing" to "keyboard", "glide" to "glide", "voice" to "mic", "smart" to "sparkle", "myinfo" to "pen", "snippets" to "pen", "layout" to "layout", "toolbar" to "layout",
        "sound" to "sound", "privacy" to "shield", "dict" to "book", "tips" to "help", "stats" to "chart", "backup" to "backup", "update" to "update",
        "lang" to "lang", "intro" to "play", "about" to "info")
    /** v3.17: the settings list in grouped cards. */
    private val entryGroups = listOf(
        Triple("লেখা ও টাইপিং", "Writing & typing", listOf("typing", "glide", "voice", "smart", "myinfo", "snippets", "dict")),
        Triple("চেহারা ও অনুভূতি", "Look & feel", listOf("layout", "toolbar", "sound")),
        Triple("প্রাইভেসি ও ডেটা", "Privacy & data", listOf("privacy", "backup", "stats")),
        Triple("অ্যাপ", "App", listOf("update", "lang", "tips", "intro", "about")))

    private fun iconTile(id: String, size: Int = 40) = LuxIconView(this, id, brass, intArrayOf(AppTheme.mix(soft, surface, 0.45f), soft, line))
        .apply { layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)) }

    private fun settingsTab(): View {
        val (sv, col) = scrollCol()
        pageHeader(col, L("সেটিংস", "Settings"), L("কিবোর্ড একদম আপনার মতো করে সাজান", "Make the keyboard exactly yours"))
        updateBanner(col)
        val search = EditText(this).apply {
            hint = L("সেটিংস খুঁজুন", "Search settings"); setHintTextColor(mut); setTextColor(ink); typeface = tiro; isSingleLine = true
            background = Ui.bgStroke(surface, dp(26).toFloat(), line, dp(1)); setPadding(dp(18), dp(14), dp(18), dp(14))
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0); compoundDrawablePadding = dp(12)
            compoundDrawablesRelative[0]?.setTint(mut)
            elevation = dp(1).toFloat(); shadowTint(this)
        }
        col.addView(search, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8); leftMargin = dp(2); rightMargin = dp(2) })
        class G(val label: View, val card: LinearLayout, val rows: List<Pair<Entry, View>>)
        val groups = entryGroups.map { (bn, en, ids) ->
            val label = groupLabel(col, L(bn, en))
            val listCard = card(col, pad = 6)
            val rows = ids.mapNotNull { id -> entries.firstOrNull { it.id == id } }.map { e ->
                val r = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), dp(12), dp(8), dp(12))
                    background = ripple(); setOnClickListener { if (e.id == "intro") showIntro() else openSub(e) }
                }
                r.addView(iconTile(entryIcon[e.id] ?: "info"))
                val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(8), 0) }
                tx.addView(TextView(this).apply { text = L(e.title, e.titleEn); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); setTextColor(ink) })
                tx.addView(small(L(e.sub, e.subEn)))
                r.addView(tx, LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(chevron(), LinearLayout.LayoutParams(dp(18), dp(18)))
                addRow(listCard, r, inset = 64); e to (r as View)
            }
            G(label, listCard, rows)
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s.toString().trim().lowercase()
                groups.forEach { g ->
                    var any = false
                    g.rows.forEach { (e, r) ->
                        val vis = q.isEmpty() || (e.title + " " + e.sub + " " + e.titleEn + " " + e.subEn + " " + e.keys).lowercase().contains(q)
                        r.visibility = if (vis) View.VISIBLE else View.GONE; if (vis) any = true
                    }
                    // hairlines between rows: show only those that sit between two visible rows
                    for (i in 0 until g.card.childCount) {
                        val v = g.card.getChildAt(i); if (v.tag != "div") continue
                        val prevVis = (0 until i).any { g.card.getChildAt(it).let { c -> c.tag != "div" && c.visibility == View.VISIBLE } }
                        val next = g.card.getChildAt(i + 1)
                        v.visibility = if (prevVis && next?.visibility == View.VISIBLE) View.VISIBLE else View.GONE
                    }
                    g.label.visibility = if (any) View.VISIBLE else View.GONE; g.card.visibility = if (any) View.VISIBLE else View.GONE
                }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        return sv
    }

    private fun openSub(e: Entry) {
        if (e.id == "tips") { tipsPage(); return }
        subPage = e.id
        val (sv, col) = scrollCol()
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(4), 0, dp(4)) }
        head.addView(FrameLayout(this).apply {
            background = Ui.bgStroke(surface, dp(22).toFloat(), line, dp(1)); elevation = dp(1).toFloat(); shadowTint(this)
            contentDescription = L("ফিরে যান", "Back"); setOnClickListener { show(2) }
            addView(LuxIconView(this@SettingsActivity, "back", ink, weight = 2f), FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        head.addView(iconTile(entryIcon[e.id] ?: "info", 36).apply { (layoutParams as LinearLayout.LayoutParams).leftMargin = dp(14) })
        head.addView(TextView(this).apply { text = L(e.title, e.titleEn); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f); setTextColor(ink); setPadding(dp(12), 0, 0, 0) },
            LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(head)
        col.addView(goldHair(), LinearLayout.LayoutParams(dp(48), dp(2)).apply { setMargins(dp(4), dp(12), 0, dp(18)) })
        val c = card(col)
        when (e.id) {
            "toolbar" -> {
                c.addView(small(L("ট্যাপ করে যোগ করুন বা সরান। চেপে ধরে টেনে ওপরের সারিতে যেখানে চান বসান। কিবোর্ডে টুলবারের শেষের ▦ বোতামে সব টুল।",
                    "Tap to add or remove. Hold and drag onto the top row to place it. On the keyboard, the ▦ button at the end of the toolbar shows every tool.")).apply { setPadding(0, 0, 0, dp(8)) })
                c.addView(ToolsView(this, ToolPal(surface, surface2, ink, mut, brass, onAcc, line), prefs.uiEnglish, tiro, prefs.toolbar, false, { prefs.toolbar = it }, {}, null), LinearLayout.LayoutParams(-1, -2))
            }
            "typing" -> {
                pill(c, L("ফনেটিকে ইংরেজি শব্দও সাজেশনে", "English words in phonetic suggestions"), prefs.mixEnglish, "frien → ফ্রেন · friend") { prefs.mixEnglish = it }
                pill(c, L("স্মার্ট অভিধান", "Smart dictionary"), prefs.phoneticDict, "amra → আমরা, khoma → ক্ষমা") { prefs.phoneticDict = it }
                pill(c, L("পরের শব্দের প্রেডিকশন", "Next-word prediction"), prefs.nextWord) { prefs.nextWord = it }
                // v3.13 on-device language model
                pill(c, L("মাত্রাকি এআই", "MatraKi AI"), prefs.aiOn, L("ফোনের ভেতরেই চলা ছোট ভাষা-মডেল: পরের শব্দ, শব্দ ও বাক্যাংশ পূরণ, ভয়েস ও বানানের সেরা বিকল্প বাছাই। আপনার লেখা থেকে ফোনেই শেখে; কিছুই বাইরে যায় না, ইন্টারনেট লাগে না।",
                    "A small language model that runs on the phone: next word, word and phrase completion, better voice and spelling picks. It learns from your typing on the phone only; nothing leaves the phone, no internet needed.")) {
                    prefs.aiOn = it; MatraKiIME.ai?.enabled = it
                }
                c.addView(danger(L("এআই-এর শেখা মুছুন", "Reset AI learning")) {
                    confirm(L("মাত্রাকি এআই আপনার লেখা থেকে যা শিখেছে তা মুছে যাবে।", "Everything MatraKi AI learned from your typing will be deleted.")) {
                        MatraKiIME.ai?.clearPersonal(); java.io.File(filesDir, MatraAi.PERSONAL).delete(); prefs.aiStamp = System.currentTimeMillis()
                        toast(L("মুছে ফেলা হয়েছে", "Cleared"))
                    }
                })
                pill(c, L("বাংলা একাডেমি বানান সংশোধন", "Bangla Academy spelling fixes"), prefs.spellFix, L("পুরষ্কার → পুরস্কার", "পুরষ্কার → পুরস্কার")) { prefs.spellFix = it }
                pill(c, L("বাংলা বানান যাচাই", "Bangla spell check"), prefs.spellCheck, L("ভুল বানানের শব্দের পর সাজেশন বারে সঠিক বানান (দিন/দীন, কুল/কূল, ন/ণ, শ/ষ/স, কি/কী)", "After a misspelled word its corrections show in the suggestion bar")) { prefs.spellCheck = it }
                pill(c, L("শব্দের সাথে ইমোজি সাজেশন", "Emoji suggestions"), prefs.emojiSuggest, L("খুশি 😊, ভালোবাসা ❤️, ঈদ 🌙, ধন্যবাদ 🙏, অভিনন্দন 🎉, happy 😊 … প্রায় ৪০০ শব্দ, খুশিতে বা ঈদের মতো রূপেও। চাপলে শব্দের পরে ইমোজি বসে।",
                    "খুশি 😊, ভালোবাসা ❤️, ঈদ 🌙, thanks 🙏, congrats 🎉 … about 400 words, also in forms like খুশিতে or smiling. A tap puts the emoji after the word.")) { prefs.emojiSuggest = it }
                pill(c, L("ইংরেজি অটো-কারেক্ট", "English autocorrect"), prefs.autoCorrect, L("⌫ চাপলে আগের শব্দ ফিরে আসে", "Backspace undoes a correction")) { prefs.autoCorrect = it }
                pill(c, L("বাক্যের শুরুতে বড় হাতের অক্ষর", "Auto-capitalization"), prefs.autoCap) { prefs.autoCap = it }
                // v4.3
                pill(c, L("স্মার্ট টাচ (টাচ সংশোধন)", "Smart touch (touch correction)"), prefs.touchCorrection,
                    L("দুই কী-এর মাঝখানে চাপলে যে অক্ষরটা শব্দে বেশি মানায় সেটা বসে, আর আপনি কী-এর কোথায় চাপেন কিবোর্ড তা শিখে নেয়। কী দেখতে একই থাকে; গ্লাইড টাইপিং বদলায় না।",
                        "A tap between two keys types the letter that fits the word better, and the keyboard learns where you tap each key. Keys look the same; glide typing is unchanged.")) { prefs.touchCorrection = it }
                c.addView(danger(L("টাচের শেখা মুছুন", "Reset touch learning")) {
                    prefs.touchCal = ""; prefs.dictStamp = System.currentTimeMillis(); toast(L("মুছে ফেলা হয়েছে", "Cleared"))
                })
                pill(c, L("আনডু বোতাম", "Undo button"), prefs.undoButton,
                    L("টুলবারে ↶ আনডু: শব্দ, পেস্ট, মুছে ফেলা ফেরায়, যেকোনো অ্যাপে। চেপে ধরলে রিডু।", "↶ Undo in the toolbar: brings back words, pastes and deletions in any app. Hold it to redo.")) { prefs.undoButton = it }
                pill(c, L("ভয়েস ক্লিনআপ", "Voice cleanup"), prefs.voiceClean, L("বলা লেখা থেকে উম, আ, মানে মানে বাদ দেয়; বাক্যের শেষে । বা . বসায়", "Drops um/uh and repeats, capitalizes English, ends sentences with । or .")) { prefs.voiceClean = it }
                pill(c, L("দুইবার স্পেস = দাঁড়ি", "Double-space period"), prefs.doubleSpace, L("বাংলায় । , ইংরেজিতে .", "। in Bangla, . in English")) { prefs.doubleSpace = it }
                pill(c, L("বাংলা সংখ্যা ১২৩", "Bangla digits ১২৩"), prefs.banglaDigits) { prefs.banglaDigits = it }
                // v3.20: the fancy letter style had no off switch once its toolbar button was gone
                c.addView(small(L("ফ্যান্সি অক্ষর (শুধু ইংরেজি লেআউটে)", "Fancy letters (English layout only)")).apply { setTextColor(ink); setPadding(0, dp(12), 0, dp(4)) })
                chipGrid(c, listOf(L("বন্ধ", "Off")) + Fancy.names.drop(1), prefs.fancy.coerceIn(0, Fancy.names.size - 1)) { prefs.fancy = it; openSub(e) }
                c.addView(small(if (prefs.fancy == 0) L("ইংরেজি শব্দ সাধারণ অক্ষরেই লেখা হয়।", "English words are typed in normal letters.")
                    else L("ইংরেজি সাজেশন এই স্টাইলে বসে। বন্ধ করতে «বন্ধ» চাপুন।", "English suggestions are typed in this style. Tap «Off» to stop.")).apply { setPadding(0, dp(6), 0, 0) })
                c.addView(small(L("কিবোর্ড খুললে শুরু হবে", "Start the keyboard in")).apply { setPadding(0, dp(12), 0, dp(4)) })
                val sm = listOf("LAST", "PHONETIC", "ENGLISH", "PROBHAT", "UNIJOY", "BORNO", "JATIYA", "BIJOY", "INSCRIPT", "AVRO_EASY", "HANDWRITING") +
                    (if (Mode.ARABIC.name in prefs.enabledModes) listOf("ARABIC") else emptyList())
                chipGrid(c, listOf(L("শেষটা", "Last"), L("ফনেটিক", "Phonetic"), "English", L("প্রভাত", "Probhat"), L("ইউনিজয়", "Unijoy"), L("বর্ণমালা", "Alphabet"),
                    L("জাতীয়", "National"), L("বিজয়", "Bijoy"), L("ইনস্ক্রিপ্ট", "Inscript"), L("অভ্র ইজি", "Avro Easy"), L("হাতে লেখা", "Handwriting")) +
                    (if (Mode.ARABIC.name in prefs.enabledModes) listOf(L("আরবি", "Arabic")) else emptyList()),
                    sm.indexOf(prefs.startMode).coerceAtLeast(0)) { prefs.startMode = sm[it]; openSub(e) }
                c.addView(small(L("সাজেশন বারে কোনো শব্দ চেপে ধরলে সেটা আর আসবে না।", "Long-press a suggestion to never see it again.")).apply { setPadding(0, dp(8), 0, 0) })
            }
            "voice" -> voicePage(c, col, e)
            "glide" -> {
                pill(c, L("গ্লাইড টাইপিং", "Glide typing"), prefs.glide, L("ইংরেজি ও ফনেটিকে আঙুল টেনে লিখুন", "Swipe across letters in English and Phonetic")) { prefs.glide = it }
                pill(c, L("গ্লাইডের রেখা দেখান", "Show glide trail"), prefs.glideTrail) { prefs.glideTrail = it }
                pill(c, L("স্পেসবার টেনে কার্সর সরান", "Space bar cursor control"), prefs.spaceCursor) { prefs.spaceCursor = it }
                pill(c, L("⌫ থেকে বামে টেনে শব্দ মুছুন", "Swipe left on ⌫ to delete a word"), prefs.swipeDelete) { prefs.swipeDelete = it }
                pill(c, L("কী থেকে উপরে টেনে সংখ্যা/চিহ্ন", "Swipe up on a key for its number/symbol"), prefs.swipeUp, L("কী-এর কোণে যে সংখ্যা বা চিহ্ন দেখায় সেটা আসবে", "Types the number or symbol shown in the key's corner")) { prefs.swipeUp = it }
                c.addView(small(L("স্পেস চেপে ধরলে সাজেশন বারে সব লেআউট, «অন্য কিবোর্ড», «কার্সর ও এডিট» আর প্রাইভেট মোড আসবে। «কার্সর ও এডিট»-এ তীর, শুরু/শেষ, শব্দ বা সব বাছাই, কপি, কাট, পেস্ট, আনডু-রিডু।",
                    "Long-press space for your layouts, «Other keyboard», «Cursor & edit» and private mode. «Cursor & edit» has arrows, start/end, select word or all, copy, cut, paste, undo and redo.")).apply { setPadding(0, dp(8), 0, 0) })
            }
            "smart" -> {
                pill(c, L("স্মার্ট টুলস চালু", "Smart tools on"), prefs.smartTools) { prefs.smartTools = it }
                listOf("=500*15%" to L("ক্যালকুলেটর → ৭৫", "Calculator → ৭৫"), "=10km" to L("ইউনিট → ৬.২১ মাইল", "Units → ৬.২১ miles"), "=5kg" to L("→ ১১.০২ পাউন্ড", "→ ১১.০২ lb"),
                    "=1bigha" to L("জমি → ৩৩ শতক", "Land → ৩৩ decimals"), "@today" to L("আজকের বাংলা ও বঙ্গাব্দ তারিখ", "Today in Bangla + Bangla calendar"), "@time" to L("এখনকার সময়", "Current time"), "@hijri" to L("আজকের হিজরি তারিখ", "Today's Hijri date"), "=1250000" to L("কথায়: বারো লক্ষ পঞ্চাশ হাজার টাকা মাত্র", "In words: বারো লক্ষ পঞ্চাশ হাজার"),
                    "500tk" to "৳৫০০", "1la · 21she" to "১লা · ২১শে", ":smile" to "😊")
                    .forEach { (k, v) -> c.addView(shortcutRow(k, v)) }
                // v3.21 currency
                val cu = card(col)
                cu.addView(title(L("মুদ্রা রূপান্তর", "Currency"), 16f).apply { setPadding(0, dp(2), 0, dp(4)) })
                listOf("=100 qar" to L("কাতারি রিয়াল থেকে টাকা ও ডলার", "Qatari riyal to taka and dollars"), "=100qar to bdt" to L("যে মুদ্রায় চান", "Into the currency you name"),
                    "=50 dollar" to L("ডলার থেকে টাকা", "Dollars to taka"), "=1000 taka in sar" to L("টাকা থেকে সৌদি রিয়াল", "Taka to Saudi riyal"))
                    .forEach { (k, v) -> cu.addView(shortcutRow(k, v)) }
                val r = prefs.rates()
                cu.addView(small(L("QAR, BDT, USD, SAR, AED, KWD, OMR, MYR, SGD, EUR, GBP, INR। বাংলা লেআউটে «ডলার», «টাকা», «রিয়াল» লিখলেও হয়। হার আসে open.er-api.com থেকে (৬ ঘণ্টায় একবার), ইন্টারনেট না থাকলে শেষ হারই চলে আর তারিখ দেখায়। প্রাইভেট মোডে হার আনা হয় না।",
                    "QAR, BDT, USD, SAR, AED, KWD, OMR, MYR, SGD, EUR, GBP, INR; Bangla words like «ডলার», «টাকা», «রিয়াল» work too. Rates come from open.er-api.com (at most every 6 hours); offline the last rates are used and their date is shown. Never fetched in private mode.") +
                    (if (r != null) L("\nশেষ হার: ", "\nLast rates: ") + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(r.at)) else "")).apply { setPadding(0, dp(8), 0, 0) })
                val t2 = card(col)
                t2.addView(title(L("লেখার টুলস (টুলবারের অনুবাদ বোতাম)", "Text tools (toolbar translate button)"), 16f).apply { setPadding(0, dp(2), 0, dp(4)) })
                listOf(L("রিরাইট (এআই)", "Rewrite (AI)") to L("ভদ্র, ছোট, ফরমাল, বন্ধুসুলভ, বানান ঠিক, English polish", "Polite, shorter, formal, friendly, fix spelling, English polish"),
                    L("বিজয় → ইউনিকোড", "Bijoy → Unicode") to "Avgvi †mvbvi evsjv → আমার সোনার বাংলা", L("ইউনিকোড → বিজয়", "Unicode → Bijoy") to "ধর্ম → ag©",
                    L("সাধু → চলিত", "Sadhu → Cholit") to "তাহারা যাইতেছে → তারা যাচ্ছে", L("চলিত → সাধু", "Cholit → Sadhu") to "করেছি → করিয়াছি",
                    L("আজকের তারিখ", "Today's date") to L("বাংলায়, বঙ্গাব্দসহ", "In Bangla, with the Bangabda date"), "১২৩ ⇄ 123" to L("সংখ্যা বদল", "Flip digits"))
                    .forEach { (k, v) -> t2.addView(shortcutRow(k, v)) }
                t2.addView(small(L("লেখা সিলেক্ট করুন, বা লাইন লিখুন, বা কপি করুন, তারপর টুলবারের অনুবাদ বোতাম। বিজয় আর সাধু-চলিত ইন্টারনেট ছাড়াই চলে। «রিরাইট» ট্যাবে এআই লেখাটা নতুন করে লেখে, আগে দেখায়, «বসান» চাপলে বদলায়; এতে ইন্টারনেট লাগে, পাসওয়ার্ডের ঘরে আর প্রাইভেট মোডে বন্ধ।",
                    "Select text, type a line or copy it, then tap the toolbar's translate button. Bijoy and Sadhu-Cholit work offline. The «Rewrite» tab has AI rewrite your text, shows it first and replaces it on «Insert»; it needs internet and is off in password fields and private mode.")).apply { setPadding(0, dp(8), 0, 0) })
            }
            "myinfo" -> myInfoPage(c, col, e)
            "snippets" -> {
                c.addView(small(L("! লিখে শর্টকাট দিন, যেমন !salam → আসসালামু আলাইকুম। নিজেরটা যোগ করুন, বদলাতে ট্যাপ করুন, মুছতে চেপে ধরুন।",
                    "Type ! and a shortcut, e.g. !salam → আসসালামু আলাইকুম. Add your own; tap to edit, long-press to delete.")))
                c.addView(primary(L("+ নতুন শর্টকাট", "+ New shortcut")) { addSnippet() })
                pill(c, L("! ছাড়াও শর্টকাট", "Shortcuts without !"), prefs.snipSuggest, L("নিজের কোনো শর্টকাট (যেমন addr) সাধারণভাবে লিখলেও তার লেখাটা সাজেশন বারে প্রথমে আসে, চাপলে বসে।", "Typing one of your shortcuts (e.g. addr) as a normal word offers its text first in the bar; tap to use it.")) { prefs.snipSuggest = it }
                prefs.snippets.forEach { (k, v) ->
                    c.addView(shortcutRow("!$k", v).apply {
                        setOnClickListener { addSnippet(k, v) }
                        setOnLongClickListener { confirm(L("«!$k» শর্টকাট মুছে যাবে।", "Delete the «!$k» shortcut?")) { prefs.snippets = prefs.snippets.filter { it.first != k }; openSub(e) }; true }
                    })
                }
                // v4.2: «আমার তথ্য» has its own page now (many entries, sealed on the phone)
                val me = card(col)
                navRow(me, "pen", L("আমার তথ্য", "My details"), L("@name, @phone, @email, @addr ও লেখার সময় সাজেশন", "@name, @phone, @email, @addr and suggestions while typing")) { openSub(entries.first { it.id == "myinfo" }) }
                c.addView(title(L("বিল্ট-ইন", "Built-in"), 15f).apply { setPadding(0, dp(14), 0, dp(4)) })
                SmartTools.builtInSnippets.forEach { (k, v) -> c.addView(shortcutRow("!$k", v)) }
            }
            "layout" -> {
                heightControl(c)
                pill(c, L("সংখ্যার সারি", "Number row"), prefs.numberRow) { prefs.numberRow = it }
                pill(c, L("মাত্রা-কী লোগো (টুলবারের বাম পাশে)", "MatraKi logo (left of toolbar)"), prefs.showLogo) { prefs.showLogo = it }
                pill(c, L("লোগো এনিমেশন", "Logo animation"), prefs.logoAnim, L("কিবোর্ড খোলা থাকলে টুলবারের শাপলা লোগো বারবার ফোটে। ফোনে এনিমেশন বন্ধ বা ব্যাটারি সেভার চালু থাকলে স্থির লোগো", "The shapla logo on the toolbar keeps blooming while the keyboard is open. A still logo when the phone's animations are off or battery saver is on")) { prefs.logoAnim = it }
                pill(c, L("ইমোজি সারি", "Emoji row"), prefs.emojiRow, L("যে ইমোজি বেশি ব্যবহার করেন সেগুলো আগে আসবে", "Your most-used emoji come first")) { prefs.emojiRow = it }
                c.addView(small(L("এক হাতের মোড", "One-handed mode")).apply { setPadding(0, dp(12), 0, dp(4)) })
                segmented(c, listOf(L("বন্ধ", "Off") to 0, L("বাম হাত", "Left") to 1, L("ডান হাত", "Right") to 2), prefs.oneHand) { prefs.oneHand = it; openSub(e) }
                pill(c, L("ভাসমান কিবোর্ড", "Floating keyboard"), prefs.floating, L("ছোট কিবোর্ড, উপরের দাগ ধরে টেনে যেখানে খুশি সরান; চারপাশে অ্যাপ ব্যবহার করা যায়। এক হাতের মোডের পাশের বোতাম থেকেও চালু/বন্ধ।", "A smaller keyboard you drag by its top handle; the app stays usable around it. Also from the one-handed side panel.")) { prefs.floating = it; openSub(e) }
                if (prefs.floating) {
                    slider(c, L("ভাসমান কিবোর্ডের চওড়া", "Floating keyboard width"), 55, 95, prefs.floatW, "%") { prefs.floatW = it }
                    c.addView(secondary(L("ভাসমান কিবোর্ড নিচে ফেরান", "Reset floating position")) { prefs.floatX = -1; prefs.floatY = -1; toast(L("হয়েছে", "Done")) })
                }
                slider(c, L("লং-প্রেসের সময়", "Long-press delay"), 200, 700, prefs.longPressMs, " ms") { prefs.longPressMs = it }
                slider(c, L("⌫ চেপে ধরলে মোছার গতি", "Backspace repeat speed"), 25, 120, prefs.deleteRepeatMs, " ms") { prefs.deleteRepeatMs = it }
                slider(c, L("ইমোজি সারিতে কয়টি ইমোজি", "Emoji in the emoji row"), 5, 12, prefs.emojiCount, "") { prefs.emojiCount = it }
                slider(c, L("নিচে ফাঁকা জায়গা", "Bottom padding"), 0, 40, prefs.bottomPad, " dp") { prefs.bottomPad = it }
                pill(c, L("স্পেসবারে লেআউটের নাম", "Layout name on space bar"), prefs.spaceLabel) { prefs.spaceLabel = it }
            }
            "sound" -> {
                pill(c, L("হ্যাপটিক ফিডব্যাক", "Haptic feedback"), prefs.vibrate, L("প্রতিটি কী চাপলে হালকা কম্পন", "A short buzz on every key press")) { prefs.vibrate = it }
                c.addView(small(L("কম্পনের ধরন", "Vibration strength")).apply { setPadding(0, dp(12), 0, dp(4)) })
                segmented(c, listOf(L("সিস্টেম", "System") to 0, L("হালকা", "Light") to 1, L("মাঝারি", "Medium") to 2, L("জোরালো", "Strong") to 3, L("কাস্টম", "Custom") to 4), prefs.hapticLevel) {
                    prefs.hapticLevel = it; previewHaptic(it); openSub(e)
                }
                if (prefs.hapticLevel == 4) slider(c, L("কম্পনের সময়", "Vibration length"), 5, 60, prefs.vibrateMs, " ms") { prefs.vibrateMs = it }
                pill(c, L("চাপার শব্দ", "Key press sound"), prefs.sound) { prefs.sound = it }
                slider(c, L("শব্দের মাত্রা", "Sound volume"), 5, 100, prefs.soundVol, "%") { prefs.soundVol = it }
            }
            "privacy" -> {
                prefs.pruneClips() // expired clipboard items go now, not whenever the panel next opens
                pill(c, L("প্রাইভেট মোড", "Private mode"), prefs.incognito, L("কিছু শিখবে না, ক্লিপবোর্ড সেভ হবে না, এআই/অনুবাদ/অনলাইন ভয়েস বা মুদ্রার হার আনতে কিছুই বাইরে যাবে না। চালু থাকলে লোগোর কোণে ছোট তালা দেখায়। স্পেস চেপে ধরেও চালু-বন্ধ করা যায়।",
                    "Learns nothing, saves no clipboard, sends nothing out (AI, translation, online voice, currency rates). A small lock shows on the logo. Also from long-press space.")) { prefs.incognito = it }
                pill(c, L("পাসওয়ার্ড ও প্রাইভেট ঘরে নিজে থেকে", "Automatically in password & private fields"), prefs.privateAuto,
                    L("পাসওয়ার্ডের ঘরে আর যে ঘর শেখা বারণ করে (যেমন ব্রাউজারের ইনকগনিটো ট্যাব) সেখানে প্রাইভেট মোড নিজে চালু হয়।", "Turns private mode on by itself in password fields and fields that ask not to be learned from (like a browser's incognito tab).")) { prefs.privateAuto = it }
                pill(c, L("কপি করা OTP কোড এক ট্যাপে", "One-tap copied OTP codes"), prefs.otpCards, L("২ মিনিটের মধ্যে কপি করা কোড সাজেশনে দেখায়", "Shows a code copied in the last 2 minutes")) { prefs.otpCards = it }
                pill(c, L("ক্লিপবোর্ড হিস্টরি রাখুন", "Keep clipboard history"), prefs.clipHistory, L("শেষ ৩০টি কপি। পাসওয়ার্ড ও প্রাইভেট ঘর থেকে কিছু রাখা হয় না।", "Last 30 copied items. Nothing from password or private fields.")) { prefs.clipHistory = it }
                // v4.3
                pill(c, L("সংবেদনশীল ক্লিপ লুকান", "Hide sensitive clips"), prefs.clipHideSensitive,
                    L("OTP/যাচাই কোড ক্লিপবোর্ডে ঢাকা থাকে (ট্যাপে বসে) আর ১০ মিনিট পরে নিজে মুছে যায়; পাসওয়ার্ড বা কার্ড নম্বরের মতো লেখা রাখা হয় না।",
                        "OTP / verification codes are masked in the clipboard (a tap still pastes) and removed after 10 minutes; password- or card-number-like text is never kept.")) { prefs.clipHideSensitive = it }
                c.addView(small(L("ক্লিপবোর্ডের পুরোনো লেখা নিজে থেকে মুছে যাবে (পিন করা থাকবে)", "Auto-delete old clipboard items (pinned stay)")).apply { setTextColor(ink); setPadding(0, dp(10), 0, dp(6)) })
                val exp = listOf(0, 1, 24, 168)
                segmented(c, listOf(L("কখনো না", "Never") to 0, L("১ ঘণ্টা", "1 hour") to 1, L("১ দিন", "1 day") to 2, L("৭ দিন", "7 days") to 3), exp.indexOf(prefs.clipExpireH).coerceAtLeast(0)) {
                    prefs.clipExpireH = exp[it]; prefs.pruneClips(); openSub(e)
                }
                pill(c, L("অনুবাদ (ইন্টারনেট লাগে)", "Translation (needs internet)"), prefs.translateOn,
                    L("টুলবারের অনুবাদ বোতামে চাপলে শুধু সেই লেখাটা অনুবাদের জন্য Google-এ পাঠানো হয়। প্রাইভেট মোডে অনুবাদ বন্ধ থাকে।", "Only the text you translate is sent to Google, and only when you tap the translate button. Off in private mode.")) { prefs.translateOn = it }
                c.addView(small(L("পাসওয়ার্ড ও ইমেইল ঘরে MatraKi নিজে থেকেই কিছু শেখে না।", "MatraKi never learns from password or email fields.")).apply { setPadding(0, dp(6), 0, 0) })
                linkRow(c, R.drawable.lc_external_link, brass, L("প্রাইভেসি নীতি", "Privacy policy"), L("কী ফোনে থাকে, কী বাইরে যায়", "What stays on the phone, what goes out"), "https://sojibcreates-maker.github.io/MatraKi-Keyboard/privacy.html")
                c.addView(danger(L("শেখা শব্দ মুছে ফেলুন", "Clear learned words")) {
                    confirm(L("শেখা সব শব্দ মুছে যাবে।", "All learned words will be deleted.")) {
                        MatraKiIME.bn?.clearUser(); MatraKiIME.en?.clearUser(); MatraKiIME.mem?.clear(); MatraKiIME.ai?.clearPersonal()
                        listOf("user_bn.txt", "user_en.txt", "phonetic_memory.txt", "user_bn_bg.txt", "user_en_bg.txt",
                            "user_bn_seen.txt", "user_en_seen.txt", MatraAi.PERSONAL).forEach { java.io.File(filesDir, it).delete() }
                        prefs.aiStamp = System.currentTimeMillis()
                        toast(L("মুছে ফেলা হয়েছে", "Cleared"))
                    }
                })
                c.addView(danger(L("ক্লিপবোর্ড হিস্টরি মুছুন", "Clear clipboard history")) { prefs.clearClips(keepPinned = false); toast(L("মুছে ফেলা হয়েছে", "Cleared")) })
                c.addView(danger(L("সব সেটিংস ডিফল্টে ফেরান", "Reset all settings")) {
                    confirm(L("সব সেটিংস আগের মতো হয়ে যাবে। শর্টকাট, শেখা শব্দ আর «আমার তথ্য» থেকে যাবে।",
                        "All settings go back to default. Shortcuts, learned words and «My details» are kept.")) {
                        val keep = prefs.snippets; prefs.sp.edit().clear().apply(); prefs.snippets = keep; buildShell()
                    }
                })
            }
            "dict" -> {
                // flush the keyboard's pending learning first, so the lists below are current; after an edit the
                // in-memory copies reload at once, so a pending debounced save cannot undo the edit
                MatraKiIME.bn?.saveUser(); MatraKiIME.en?.saveUser(); MatraKiIME.mem?.save()
                val fBn = java.io.File(filesDir, "user_bn.txt"); val fEn = java.io.File(filesDir, "user_en.txt"); val fMem = java.io.File(filesDir, "phonetic_memory.txt")
                fun read(f: java.io.File) = if (f.exists()) f.readLines().mapNotNull { val p = it.split('\t'); if (p.size == 2) p[0] to p[1] else null }.toMutableList() else mutableListOf()
                fun write(f: java.io.File, l: List<Pair<String, String>>) {
                    WordDict.writeAtomic(f, l.joinToString("\n") { "${it.first}\t${it.second}" })
                    MatraKiIME.bn?.reloadUser(); MatraKiIME.en?.reloadUser(); MatraKiIME.mem?.reload()
                    prefs.dictStamp = System.currentTimeMillis()
                }
                val input = EditText(this).apply { hint = L("নতুন শব্দ লিখুন (বাংলা বা English)", "Type a new word (Bangla or English)"); typeface = tiro; setTextColor(ink); setHintTextColor(mut); background = Ui.bgStroke(surface2, dp(12).toFloat(), line, dp(1)); setPadding(dp(12), dp(10), dp(12), dp(10)); isSingleLine = true }
                c.addView(input)
                c.addView(primary(L("অভিধানে যোগ করুন", "Add to dictionary")) {
                    val w = input.text.toString().trim()
                    if (w.isEmpty() || w.contains(' ')) { toast(L("একটা শব্দ লিখুন", "Type one word")); return@primary }
                    val f = if (w.any { it in '\u0980'..'\u09FF' }) fBn else fEn
                    val l = read(f).filter { it.first != w }.toMutableList(); l.add(w to "8"); write(f, l)
                    toast(L("যোগ হয়েছে: $w", "Added: $w")); openSub(e)
                })
                listOf(L("বাংলা শব্দ", "Bangla words") to fBn, L("ইংরেজি শব্দ", "English words") to fEn).forEach { (label, f) ->
                    val words = read(f).filter { (it.second.toIntOrNull() ?: 0) > 0 }.sortedByDescending { it.second.toIntOrNull() ?: 0 }
                    c.addView(title(label + " (" + (if (prefs.uiEnglish) "${words.size}" else SmartTools.bnDigits("${words.size}")) + ")", 15f).apply { setPadding(0, dp(16), 0, dp(4)) })
                    if (words.isEmpty()) c.addView(small(L("এখনো কিছু শেখেনি", "Nothing learned yet")))
                    words.take(200).forEach { (w, _) ->
                        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
                        row.addView(TextView(this).apply { text = w; typeface = tiro; setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f) }, LinearLayout.LayoutParams(0, -2, 1f))
                        row.addView(TextView(this).apply { text = "✕"; setTextColor(mut); setPadding(dp(14), dp(4), dp(6), dp(4)); setOnClickListener {
                            write(f, read(f).map { if (it.first == w) w to "-1" else it }); openSub(e) } })
                        c.addView(row)
                    }
                }
                val mem = read(fMem)
                c.addView(title(L("মনে রাখা বানান", "Remembered spellings") + " (" + (if (prefs.uiEnglish) "${mem.size}" else SmartTools.bnDigits("${mem.size}")) + ")", 15f).apply { setPadding(0, dp(16), 0, dp(4)) })
                mem.take(200).forEach { (r, w) ->
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(4)) }
                    row.addView(TextView(this).apply { text = "$r → $w"; typeface = tiro; setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f) }, LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(TextView(this).apply { text = "✕"; setTextColor(mut); setPadding(dp(14), dp(4), dp(6), dp(4)); setOnClickListener { write(fMem, read(fMem).filter { it.first != r }); openSub(e) } })
                    c.addView(row)
                }
            }
            "stats" -> {
                fun n(k: String) = prefs.stat(k).let { if (prefs.uiEnglish) "%,d".format(it) else SmartTools.bnDigits("%,d".format(it)) }
                infoRow(c, L("আজ লিখেছেন", "Today"), n("stat_today") + L(" শব্দ", " words"))
                infoRow(c, L("মোট শব্দ", "Total words"), n("stat_words"))
                infoRow(c, L("বাংলা শব্দ", "Bangla words"), n("stat_bn"))
                infoRow(c, L("ইংরেজি শব্দ", "English words"), n("stat_en"))
                infoRow(c, L("সাজেশন থেকে নেওয়া", "Picked from suggestions"), n("stat_sugg"))
                prefs.sp.getString("dict_load_log", null)?.let { infoRow(c, L("অভিধান লোড", "Dictionary load"), it) }
                // v3.13 performance: key press → suggestions on screen, and the on-device model's inference time
                fun num(v: String) = if (prefs.uiEnglish) v else SmartTools.bnDigits(v)
                prefs.sp.getString("perf_key", null)?.split('|')?.takeIf { it.size == 3 }?.let { p ->
                    infoRow(c, L("কী চাপা → স্ক্রিনে", "Key press → on screen"), num("${p[0]} ms") + L(" গড়, ", " avg, ") + num("${p[1]} ms") + L(" (৯৫%) · শেষ ", " p95 · last ") + num(p[2]) + L("টি কী", " keys"))
                }
                prefs.sp.getString("perf_ai", null)?.split('|')?.takeIf { it.size == 2 }?.let { p ->
                    infoRow(c, L("এআই ইনফারেন্স", "AI inference"), num("${p[0]} ms") + L(" প্রতি সাজেশন, ", " per suggestion, ") + num("${p[1]} ms") + L(" প্রতি ধাপ", " per step"))
                }
                val saved = prefs.stat("stat_sugg") * 3
                c.addView(small(L("সাজেশনের জন্য আনুমানিক ${SmartTools.bnDigits(saved.toString())}টি কী চাপা বেঁচেছে। শুধু সংখ্যা রাখা হয়, কোনো লেখা নয়।", "Suggestions saved you about $saved key taps. Only counts are kept, never your text.")).apply { setPadding(0, dp(8), 0, 0) })
                c.addView(danger(L("পরিসংখ্যান শূন্য করুন", "Reset stats")) {
                    prefs.sp.edit().remove("stat_words").remove("stat_bn").remove("stat_en").remove("stat_sugg").remove("stat_today").apply(); openSub(e)
                })
            }
            "backup" -> {
                // v3.21: one .matraki file through the system file picker (no storage permission)
                c.addView(small(L("সেটিংস ও থিম, নিজের শর্টকাট, «আমার তথ্য», ভয়েসের «আমার শব্দ», শেখা শব্দ ও শব্দজোড়া, মনে রাখা বানান আর মাত্রাকি এআই-এর শেখা একটা .matraki ফাইলে সেভ হয়। ফাইল কোথায় রাখবেন আপনি বাছবেন (ফোন, Drive …), কোনো অনুমতি লাগে না। ক্লিপবোর্ড, ছবি-থিমের ছবি আর OTP কোড ফাইলে যায় না। ফোনের ক্লাউড ব্যাকআপ বা নতুন ফোনে সরানোর সময়ও এগুলোর কিছুই যায় না — নতুন ফোনে নিতে এই ফাইলটাই ব্যবহার করুন।",
                    "Settings and theme, your shortcuts, «My details», voice «My words», learned words and word pairs, remembered spellings and MatraKi AI learning go into one .matraki file. You choose where it goes (phone, Drive …); no permission needed. Clipboard, the photo-theme picture and OTP codes are never included. None of this goes into the phone's cloud backup or device transfer either — use this file to move to a new phone.")))
                pill(c, L("«আমার তথ্য»-ও রাখুন", "Include «My details»"), backupInfo, L("সাধারণত বন্ধ রাখুন: ফোনে তথ্যগুলো তালাবদ্ধ থাকে, কিন্তু ফাইলে খোলা লেখা হিসেবে যাবে; ফাইলটা যে পাবে সে পড়তে পারবে।",
                    "Keep this off unless you need it: on the phone they are locked, but in the file they are plain text that anyone with the file can read.")) { on ->
                    backupInfo = false
                    if (on) { openSub(e); confirm(L("«আমার তথ্য» (নাম, ফোন, ইমেইল, ঠিকানা) ব্যাকআপ ফাইলে খোলা লেখা হিসেবে যাবে। ফাইলটা নিরাপদ জায়গায় রাখুন। রাখবেন?",
                        "«My details» (names, phones, e-mails, addresses) will be in the backup file as plain text. Keep the file somewhere safe. Include them?")) { backupInfo = true; openSub(e) } }
                }
                pill(c, L("Groq কী-ও রাখুন", "Include my Groq key"), backupKey, L("সাধারণত বন্ধ রাখুন: ফাইলটা কেউ পেলে আপনার কী ব্যবহার করতে পারবে।", "Keep this off unless you need it: anyone with the file could use your key.")) { backupKey = it }
                c.addView(primary(L("ব্যাকআপ ফাইল সেভ করুন", "Save backup file")) {
                    try { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, Backup.fileName(System.currentTimeMillis())), 41) }
                    catch (_: Exception) { toast(L("ফাইল সেভ করা যায়নি", "Couldn't save file")) }
                })
                c.addView(secondary(L("ব্যাকআপ থেকে রিস্টোর", "Restore from backup")) {
                    try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 42) }
                    catch (_: Exception) { toast(L("ফাইল খোলা যায়নি", "Couldn't open file")) }
                }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) } })
                c.addView(small(L("রিস্টোরের আগে ফাইলটা যাচাই হয়, তারপর বাছবেন: «মিলিয়ে নিন» (এই ফোনের সেটিংস থাকবে, ফাইলের শব্দ ও শর্টকাট যোগ হবে) বা «পুরোটা বদলান» (ফাইলের সবকিছু)।",
                    "The file is checked before restoring, then you choose: «Merge» (this phone's settings stay, the file's words and shortcuts are added) or «Replace all» (everything from the file).")).apply { setPadding(0, dp(10), 0, 0) })
            }
            "update" -> {
                updBox = c
                renderUpdate()
                val t = card(col)
                t.addView(title(L("অটো আপডেট", "Automatic updates"), 16f).apply { setPadding(0, dp(2), 0, dp(2)) })
                pill(t, L("অটো আপডেট চেক", "Check for updates automatically"), prefs.updAuto, L("প্রতি ১২ ঘণ্টায় আর অ্যাপ খুললে GitHub-এ নতুন সংস্করণ খোঁজে", "Every 12 hours and when you open the app")) {
                    prefs.updAuto = it; Updater.schedule(this)
                }
                pill(t, L("নোটিফিকেশন", "Notifications"), prefs.updNotify, L("নতুন সংস্করণ এলে জানাবে", "Tell me when a new version arrives")) {
                    prefs.updNotify = it; if (it) askNotifPermission()
                }
                t.addView(small(L("নতুন সংস্করণ এলে মাত্রা-কী জানিয়ে দেয়। আপনি «ডাউনলোড» চাপলে তবেই GitHub থেকে অ্যাপের ভেতরে নামে, SHA-256 আর মাত্রা-কী-র সাইন মিলিয়ে তারপর ইনস্টল হয় (অ্যান্ড্রয়েড একবার নিশ্চিত করতে বলবে)। সেটিংস, থিম আর শেখা শব্দ সব থাকবে।",
                    "When a new version is out, MatraKi tells you. Only when you tap «Download» it downloads from GitHub inside the app, checks the SHA-256 and MatraKi's signature, then installs (Android asks you to confirm). Your settings, themes and learned words stay.")).apply { setPadding(0, dp(10), 0, 0) })
            }
            "lang" -> {
                segmented(c, listOf("বাংলা" to 0, "English" to 1), if (prefs.uiEnglish) 1 else 0) { prefs.uiEnglish = it == 1; buildShell(); show(2) }
            }
            "about" -> {
                // developer card
                val dev = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(14)) }
                dev.addView(ImageView(this).apply { setImageResource(R.drawable.logo); background = Ui.bgStroke(surface2, dp(18).toFloat(), brass, dp(1)); setPadding(dp(6), dp(6), dp(6), dp(6)) }, LinearLayout.LayoutParams(dp(60), dp(60)))
                val dt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
                dt.addView(TextView(this).apply { text = "MatraKi Keyboard"; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); setTextColor(ink) })
                dt.addView(small(L("ডেভেলপার: Md Sojib Hossain (মোঃ সজীব হোসেন)", "Developer: Md Sojib Hossain")).apply { setTextColor(ink) })
                dt.addView(TextView(this).apply { text = "v${Updater.installedName(this@SettingsActivity)} · Android"; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); setTextColor(brass); typeface = tiro; setPadding(0, dp(3), 0, 0) })
                dev.addView(dt, LinearLayout.LayoutParams(0, -2, 1f))
                c.addView(dev)
                c.addView(View(this).apply { setBackgroundColor(line) }, LinearLayout.LayoutParams(-1, dp(1)))
                // developer profile (modern hero card)
                val prof = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(16), dp(22), dp(16), dp(18))
                    background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf((brass and 0x00FFFFFF) or 0x33000000, (brass and 0x00FFFFFF) or 0x0A000000, 0x00000000)).apply { cornerRadius = dp(22).toFloat() }
                }
                prof.addView(DevAvatar(this, brass, surface), LinearLayout.LayoutParams(dp(116), dp(116)))
                prof.addView(TextView(this).apply { text = L("মোঃ সজীব হোসেন", "Md Sojib Hossain"); gravity = Gravity.CENTER; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f); setTextColor(ink); setPadding(0, dp(12), 0, 0) })
                prof.addView(small(L("Md Sojib Hossain", "মোঃ সজীব হোসেন")).apply { gravity = Gravity.CENTER })
                val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0) }
                for (t in listOf(L("ডেভেলপার", "Developer"), L("ডিজাইনার", "Designer"), L("মাত্রা-কী স্রষ্টা", "MatraKi creator"))) {
                    chips.addView(TextView(this).apply {
                        text = t; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f); setTextColor(brass)
                        setPadding(dp(11), dp(4), dp(11), dp(5))
                        background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor((brass and 0x00FFFFFF) or 0x1F000000); setStroke(dp(1), (brass and 0x00FFFFFF) or 0x66000000) }
                    }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(3); rightMargin = dp(3) })
                }
                prof.addView(chips)
                c.addView(prof, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12); bottomMargin = dp(10) })
                c.addView(View(this).apply { setBackgroundColor(line) }, LinearLayout.LayoutParams(-1, dp(1)))
                navRow(c, "update", L("আপডেট", "Updates"),
                    if (Updater.available(this) != null) L("নতুন সংস্করণ ${Updater.available(this)!!.versionName} এসেছে", "New version ${Updater.available(this)!!.versionName} available")
                    else L("অটো আপডেট · আপডেট চেক করুন", "Automatic updates · check now")) { openSub(entries.first { it.id == "update" }) }
                linkRow(c, R.drawable.lc_globe, brass, L("অফিসিয়াল ওয়েবসাইট", "Official website"), "sojibcreates-maker.github.io/MatraKi-Keyboard", "https://sojibcreates-maker.github.io/MatraKi-Keyboard/")
                linkRow(c, R.drawable.lc_facebook, 0xFF1877F2.toInt(), L("ফেসবুকে যোগাযোগ", "Connect on Facebook"), "facebook.com/hossain.sojibs", "https://www.facebook.com/hossain.sojibs")
                linkRow(c, R.drawable.lc_coffee, 0xFFD96A55.toInt(), L("ডেভেলপারকে সাপোর্ট করুন", "Support the developer"), "supportkori.com/sojib", "https://www.supportkori.com/sojib")
                c.addView(View(this).apply { setBackgroundColor(line) }, LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(4) })
                infoRow(c, L("ডেভেলপার", "Developer"), "Md Sojib Hossain")
                infoRow(c, L("বাংলা অভিধান", "Bangla dictionary"), L("১,৫৮,২৩৫ শব্দ", "158,235 words"))
                infoRow(c, L("প্রেডিকশন", "Prediction"), L("২৮,৫১৩ শব্দের পরে ১,১৬,৬৪৩ শব্দজোড়া", "116,643 next-word pairs after 28,513 words"))
                infoRow(c, L("লেআউট", "Layouts"), L("ফনেটিক · প্রভাত · ইউনিজয় · বর্ণমালা · জাতীয় · বিজয় · ইনস্ক্রিপ্ট · অভ্র ইজি · হাতে লেখা · English", "Phonetic · Probhat · Unijoy · Alphabet · National · Bijoy · Inscript · Avro Easy · Handwriting · English"))
                linkRow(c, R.drawable.lc_external_link, brass, L("ওপেন সোর্স (GPL-3.0)", "Open source (GPL-3.0)"), "github.com/sojibcreates-maker/MatraKi-Keyboard", "https://github.com/sojibcreates-maker/MatraKi-Keyboard")
                linkRow(c, R.drawable.lc_external_link, brass, L("প্রাইভেসি নীতি", "Privacy policy"), L("কী ফোনে থাকে, কী বাইরে যায়", "What stays on the phone, what goes out"), "https://sojibcreates-maker.github.io/MatraKi-Keyboard/privacy.html")
                c.addView(small("wmkeyboard-data (MIT), AOSP LatinIME (Apache 2.0), Tiro Bangla (OFL), Material Icons (Apache 2.0), Lucide (ISC), bijoy2unicode table (MPL-2.0), tinyasr (Apache 2.0, github.com/dkaraush/tinyasr)").apply { setPadding(0, dp(10), 0, 0) })
                // v4.6 offline voice: the downloadable model and its training data
                c.addView(small(L("অফলাইন ভয়েস: tinyasr লাইব্রেরি ও বাংলা মডেল TelegramMessenger/TinyASR (Apache License 2.0), মডেল শেখানো হয়েছে YODAS v3 ডেটায় (ESPnet, CC BY 3.0, creativecommons.org/licenses/by/3.0), কথা শনাক্ত করে Silero VAD (MIT)। মডেল অ্যাপের ভেতরে নেই, প্রথমবার ব্যবহারে নামে।",
                    "Offline voice: the tinyasr library and the Bangla model TelegramMessenger/TinyASR (Apache License 2.0); the model was trained on YODAS v3 (ESPnet, CC BY 3.0, creativecommons.org/licenses/by/3.0); speech detection by Silero VAD (MIT). The model is not inside the app; it is downloaded on first use.")).apply { setPadding(0, dp(6), 0, 0) })
                // v4.0: the Bangla Wikipedia word and next-word statistics are CC BY-SA 4.0
                c.addView(small(L("বাংলা শব্দ ও পরের-শব্দের পরিসংখ্যানের একাংশ বাংলা উইকিপিডিয়া থেকে (উইকিপিডিয়া অবদানকারীগণ, CC BY-SA 4.0, creativecommons.org/licenses/by-sa/4.0)। এআই মডেলের ডেটা: FineWeb-2 (ODC-BY 1.0), Tatoeba (CC BY 2.0 FR), উইকিপিডিয়া (CC BY-SA 4.0)।",
                    "Part of the Bangla word and next-word statistics comes from Bangla Wikipedia (Wikipedia contributors, CC BY-SA 4.0, creativecommons.org/licenses/by-sa/4.0). AI model data: FineWeb-2 (ODC-BY 1.0), Tatoeba (CC BY 2.0 FR), Wikipedia (CC BY-SA 4.0).")).apply { setPadding(0, dp(6), 0, 0) })
                val cr = card(col)
                cr.addView(title(L("ক্র্যাশ লগ", "Crash log"), 16f).apply { setPadding(0, dp(2), 0, dp(4)) })
                val log = CrashLog.read(this)
                if (log.isNullOrBlank()) cr.addView(small(L("কোনো ক্র্যাশ হয়নি। কিবোর্ড বন্ধ হয়ে গেলে শেষ ত্রুটিটা এখানে থাকবে (শুধু এই ফোনে, কোথাও পাঠানো হয় না)।", "No crash so far. If the keyboard ever closes by itself, the last error is kept here (only on this phone, never sent).")))
                else {
                    cr.addView(TextView(this).apply { text = log.take(1500); typeface = Typeface.MONOSPACE; setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f); setTextColor(mut); setTextIsSelectable(true)
                        background = Ui.bg(surface2, dp(10).toFloat()); setPadding(dp(10), dp(8), dp(10), dp(8)) })
                    val rr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    rr.addView(primary(L("কপি করুন", "Copy")) {
                        runCatching { (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("MatraKi crash", log)) }
                        toast(L("কপি হয়েছে, ডেভেলপারকে পাঠাতে পারেন", "Copied; you can send it to the developer"))
                    }, LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(10); rightMargin = dp(6) })
                    rr.addView(danger(L("মুছুন", "Clear")) { CrashLog.clear(this); openSub(e) }, LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(10); leftMargin = dp(6) })
                    cr.addView(rr)
                }
            }
        }
        body.removeAllViews(); body.addView(sv)
    }

    private fun previewHaptic(level: Int) {
        val v = if (android.os.Build.VERSION.SDK_INT >= 31) (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
                else @Suppress("DEPRECATION") (getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator)
        try {
            if (level == 0) { window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); return }
            if (android.os.Build.VERSION.SDK_INT >= 29 && level in 1..3)
                v?.vibrate(android.os.VibrationEffect.createPredefined(when (level) { 1 -> android.os.VibrationEffect.EFFECT_TICK; 3 -> android.os.VibrationEffect.EFFECT_HEAVY_CLICK; else -> android.os.VibrationEffect.EFFECT_CLICK }))
            else if (android.os.Build.VERSION.SDK_INT >= 26) v?.vibrate(android.os.VibrationEffect.createOneShot(when (level) { 1 -> 8L; 3 -> 30L; 4 -> prefs.vibrateMs.toLong(); else -> 16L }, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {}
    }

    /** Wrapping grid of choices (for lists too long for one segmented row). */
    private fun chipGrid(c: LinearLayout, items: List<String>, cur: Int, cols: Int = 4, on: (Int) -> Unit) {
        val g = GridLayout(this).apply { columnCount = cols; background = Ui.bgStroke(surface2, dp(18).toFloat(), line, dp(1)); setPadding(dp(4), dp(4), dp(4), dp(4)) }
        items.forEachIndexed { i, l ->
            val sel = i == cur
            g.addView(TextView(this).apply {
                text = l; typeface = tiro; gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(if (sel) onGold else ink); background = if (sel) goldBg(dp(15).toFloat()) else null
                if (sel) typeface = tiro
                setPadding(dp(2), dp(9), dp(2), dp(9)); setOnClickListener { on(i) }
            }, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply { width = 0 })
        }
        c.addView(g)
    }

    // =============================================================== v4.6 offline voice (tinyasr)
    private fun offlineVoiceCard(col: LinearLayout, e: Entry, before: View) {
        val k = card(col)
        // first card of the voice page, above the voice guide / online engine card
        val at = col.indexOfChild(before)
        if (at >= 0) { val lp = k.layoutParams; col.removeView(k); col.addView(k, at, lp) }
        k.addView(title(L("অফলাইন ভয়েস (ইন্টারনেট ছাড়া)", "Offline voice (no internet)"), 16f).apply { setPadding(0, dp(2), 0, dp(4)) })
        k.addView(small(L("বাংলায় বলে লেখা পুরোপুরি ফোনের ভেতরে: কথা কোথাও যায় না, দাঁড়ি-কমা নিজেই বসে। প্রাইভেট মোডেও চলে।",
            "Bangla voice typing entirely on the phone: your speech goes nowhere, punctuation is added by itself. Works in private mode too.")).apply { setPadding(0, 0, 0, dp(8)) })
        val modes = listOf("auto", "tiny", "google")
        chipGrid(k, listOf(L("অটো", "Auto"), L("অফলাইন (tinyasr)", "Offline (tinyasr)"), L("অনলাইন (Google)", "Online (Google)")), modes.indexOf(prefs.voiceAsr).coerceAtLeast(0), cols = 3) {
            prefs.voiceAsr = modes[it]; openSub(e)
        }
        k.addView(small(when (prefs.voiceAsr) {
            "tiny" -> L("বাংলা ভয়েস সবসময় অফলাইনে। মডেল না থাকলে প্রথমবার মাইক চাপলে নামানোর কথা বলবে। ইংরেজি ভয়েস আগের মতো।",
                "Bangla voice is always offline. Without the model, the first mic tap offers to download it. English voice works as before.")
            "google" -> L("আগের মতো: ফোনের Google ভয়েস বা Whisper (নিচের সেটিং)। প্রাইভেট মোডে মডেল থাকলে তবুও অফলাইন ভয়েস চলে।",
                "As before: the phone's Google voice or Whisper (settings below). In private mode the offline model is still used when it's there.")
            else -> L("মডেল নামানো থাকলে বাংলা ভয়েস অফলাইনে, না থাকলে ফোনের Google ভয়েস। ইংরেজি ভয়েস আগের মতো।",
                "Bangla voice runs offline once the model is downloaded, else the phone's Google voice. English voice works as before.")
        }).apply { setPadding(0, dp(8), 0, dp(6)) })
        val mb = { b: Long -> (b + 524_288) / 1_048_576 }
        val n = { v: Long -> if (prefs.uiEnglish) v.toString() else SmartTools.bnDigits(v.toString()) }
        val state = small("").apply { setPadding(0, dp(8), 0, 0); setTextColor(ink) }
        val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; visibility = View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(brass)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(line)
        }
        val get = primary(L("মডেল নামান (${n(mb(TinyModel.downloadBytes))} MB)", "Download model (${mb(TinyModel.downloadBytes)} MB)")) {}
        val stop = secondary(L("ডাউনলোড থামান", "Stop download")) { TinyModel.cancel() }
        val del = danger(L("মডেল মুছুন", "Remove model")) {}
        k.addView(state); k.addView(bar, LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(10) })
        k.addView(get); k.addView(stop); k.addView(del)
        fun show(msg: String? = null) {
            val native = TinyAsrNative.available
            val ready = TinyModel.ready(this)
            val running = TinyModel.running
            bar.visibility = if (running) View.VISIBLE else View.GONE
            get.visibility = if (native && !ready && !running) View.VISIBLE else View.GONE
            stop.visibility = if (running) View.VISIBLE else View.GONE
            del.visibility = if (ready && !running) View.VISIBLE else View.GONE
            state.setTextColor(if (ready) brass else ink)
            state.text = luxArrows(when {
                !native -> L("এই ফোনের প্রসেসরের জন্য অফলাইন ভয়েস নেই, তাই ফোনের ভয়েস চলবে।", "Offline voice isn't available for this phone's processor, so the phone's voice is used.")
                running -> { val d = TinyModel.done; bar.progress = (d * 1000 / TinyModel.downloadBytes).toInt()
                    L("নামছে… ${n(d * 100 / TinyModel.downloadBytes)}% (${n(mb(d))}/${n(mb(TinyModel.downloadBytes))} MB)", "Downloading… ${d * 100 / TinyModel.downloadBytes}% (${mb(d)}/${mb(TinyModel.downloadBytes)} MB)") }
                ready -> (msg?.let { "$it\n" } ?: "") + L("✓ বাংলা মডেল ফোনে আছে (${n(mb(TinyModel.diskBytes))} MB)। ইন্টারনেট ছাড়াই বলে লেখা যাবে।", "✓ The Bangla model is on the phone (${mb(TinyModel.diskBytes)} MB). Voice typing works without internet.")
                else -> (msg?.let { "$it\n" } ?: "") + L("মডেল এখনো নামানো হয়নি। একবার ${n(mb(TinyModel.downloadBytes))} MB নামাতে হবে (Wi-Fi ভালো), ফোনে ${n(mb(TinyModel.diskBytes))} MB জায়গা নেবে।",
                    "The model isn't downloaded yet: a one-time ${mb(TinyModel.downloadBytes)} MB download (Wi-Fi is best), ${mb(TinyModel.diskBytes)} MB on the phone.")
            })
        }
        val w = object : TinyModel.Watcher {
            override fun progress(done: Long, total: Long) { show() }
            override fun finished(r: TinyModel.Result) { show(if (r == TinyModel.Result.OK) null else TinyModel.resultText(r, prefs.uiEnglish)) }
        }
        get.setOnClickListener { TinyModel.watch(w); TinyModel.start(this); show() }
        del.setOnClickListener {
            TinyModel.remove(this); toast(L("মডেল মুছে গেছে", "Model removed")); show()
        }
        k.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { TinyModel.watch(w); show() }
            override fun onViewDetachedFromWindow(v: View) { TinyModel.unwatch(w) }
        })
        show()
        k.addView(small(L("tinyasr (Apache-2.0) · মডেল: TelegramMessenger/TinyASR (Apache-2.0), YODAS v3 ডেটায় শেখানো (CC BY 3.0) · Silero VAD (MIT)",
            "tinyasr (Apache-2.0) · model: TelegramMessenger/TinyASR (Apache-2.0), trained on YODAS v3 (CC BY 3.0) · Silero VAD (MIT)")).apply { setPadding(0, dp(12), 0, 0); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f) })
    }

    // =============================================================== voice (v3.8; v3.9 built-in key)
    private fun voicePage(c: LinearLayout, col: LinearLayout, e: Entry) {
        // v4.1.1: spoken Bangla help in the intro and while setting the keyboard up
        pill(c, L("ভয়েস গাইড", "Voice guide"), prefs.voiceGuide, L("পরিচিতি আর কিবোর্ড চালু করার সময় বাংলায় বলে দেয় কী করতে হবে। ফোন সাইলেন্ট, ভাইব্রেট বা «বিরক্ত করবেন না» মোডে থাকলে চুপ থাকে।",
            "Speaks short Bangla tips in the intro and while you turn the keyboard on. Stays quiet when the phone is on silent, vibrate or Do Not Disturb.")) {
            prefs.voiceGuide = it; if (!it) voice.stop()
        }
        offlineVoiceCard(col, e, c)
        c.addView(title(L("অনলাইন ভয়েস ইঞ্জিন", "Online voice engine"), 16f).apply { setPadding(0, dp(2), 0, dp(8)) })
        val engines = listOf("smart", "phone", "whisper")
        chipGrid(c, listOf(L("স্মার্ট (বাংলায় Google, ইংরেজিতে Whisper)", "Smart (Google for Bangla, Whisper for English)"),
            L("শুধু ফোনের ভয়েস", "Phone voice only"), L("শুধু Whisper", "Whisper only")), engines.indexOf(prefs.voiceEngine).coerceAtLeast(0), cols = 1) {
            prefs.voiceEngine = engines[it]; openSub(e)
        }
        c.addView(small(when (prefs.voiceEngine) {
            "phone" -> L("ফোনের নিজের স্পিচ সার্ভিস (সাধারণত Google) কিবোর্ডের ভেতরেই কথা শুনে লেখে, বাংলা ও ইংরেজি দুটোতেই। AI ক্লিনআপ চালু থাকলে দাঁড়ি-কমা ঠিক করে।",
                "Your phone's own speech service (usually Google) listens right inside the keyboard, for Bangla and English. AI cleanup fixes the punctuation when it's on.")
            "whisper" -> if (prefs.whisperReady) L("সব ভাষায় Whisper AI: মাত্রা-কী নিজে কথা রেকর্ড করে OpenAI Whisper-এ (Groq) পাঠায়। Whisper ব্যস্ত থাকলে বা ইন্টারনেট না পেলে ফোনের ভয়েস নিজে চালু হয়।",
                "Whisper AI for every language: MatraKi records your speech and sends it to OpenAI Whisper on Groq. If Whisper is busy or unreachable, the phone's voice takes over.")
                else L("এই বিল্ডে বিল্ট-ইন কী নেই। নিচে নিজের Groq কী দিন, নইলে ফোনের ভয়েস চলবে।", "This build has no built-in key. Add your own Groq key below, or the phone's voice is used.")
            else -> L("বাংলায় ফোনের Google ভয়েস কিবোর্ডের ভেতরেই শোনে (বাংলায় সবচেয়ে নির্ভুল), তারপর AI ক্লিনআপ দাঁড়ি-কমা বসায়। ইংরেজিতে Whisper AI। কোনো সেটআপ লাগবে না।",
                "Bangla: your phone's Google voice listens right inside the keyboard (the most accurate for Bangla), then AI cleanup adds the punctuation. English: Whisper AI. No setup needed.")
        }).apply { setPadding(0, dp(10), 0, 0) })

        val k = card(col)
        k.addView(title(L("নিজের কী (ঐচ্ছিক)", "Your own key (optional)"), 16f).apply { setPadding(0, dp(2), 0, dp(4)) })
        k.addView(small(L("দরকার নেই, বিল্ট-ইন কী দিয়েই চলে। নিজের ফ্রি Groq কী দিলে সেটাই ব্যবহার হবে, শেয়ার করা সীমায় আটকাবেন না।",
            "Not needed: the built-in key works. Add your own free Groq key and it is used instead, so the shared limit never blocks you.")).apply { setPadding(0, 0, 0, dp(8)) })
        val keyField = EditText(this).apply {
            hint = "gsk_…"; setText(prefs.groqKey); typeface = Typeface.MONOSPACE; setTextColor(ink); setHintTextColor(mut); isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            background = Ui.bgStroke(surface2, dp(12).toFloat(), line, dp(1)); setPadding(dp(12), dp(11), dp(12), dp(11))
        }
        k.addView(keyField, LinearLayout.LayoutParams(-1, -2))
        val state = small("").apply { setPadding(0, dp(8), 0, 0) }
        fun showState() {
            state.setTextColor(mut)
            state.text = when {
                prefs.usingOwnKey -> L("আপনার নিজের কী ব্যবহার হচ্ছে (শুধু এই ফোনে)", "Using your own key (on this phone only)")
                prefs.hasBuiltInKey -> L("বিল্ট-ইন কী ব্যবহার হচ্ছে", "Using the built-in key")
                else -> L("কোনো কী নেই, ফোনের ভয়েস চলবে", "No key: the phone's voice is used")
            }
        }
        showState()
        keyField.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { prefs.groqKey = s.toString(); showState() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
        })
        k.addView(state)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        var testing = false
        val test = primary(L("টেস্ট", "Test")) {}
        test.setOnClickListener {
            val key = prefs.activeKey
            if (key.isBlank()) { toast(L("আগে কী লিখুন", "Enter a key first")); return@setOnClickListener }
            if (testing) return@setOnClickListener
            val own = prefs.usingOwnKey
            testing = true; state.setTextColor(mut); state.text = L("পরীক্ষা হচ্ছে…", "Testing…")
            Thread {
                val msg = try { Groq.testKey(key); null } catch (x: GroqError) { x } catch (x: Exception) { GroqError(GroqError.Kind.OTHER, 0, x.toString()) }
                runOnUiThread {
                    testing = false
                    if (msg == null) { state.setTextColor(brass); state.text = if (own) L("✓ আপনার কী কাজ করছে। Whisper AI তৈরি।", "✓ Your key works. Whisper AI is ready.") else L("✓ বিল্ট-ইন কী কাজ করছে। Whisper AI তৈরি।", "✓ The built-in key works. Whisper AI is ready.") }
                    else { state.setTextColor(errC); state.text = when (msg.kind) {
                        GroqError.Kind.KEY -> if (own) L("✕ কী ঠিক নেই (${msg.code})। আবার কপি করে বসান।", "✕ Invalid key (${msg.code}). Copy it again.") else L("✕ বিল্ট-ইন কী এখন কাজ করছে না (${msg.code})। নিজের কী দিন বা ফোনের ভয়েস ব্যবহার করুন।", "✕ The built-in key isn't working (${msg.code}). Add your own key or use phone voice.")
                        GroqError.Kind.NET -> L("✕ ইন্টারনেট সংযোগ নেই", "✕ No internet connection")
                        GroqError.Kind.RATE -> L("Whisper ব্যস্ত (429), কী ঠিক আছে। একটু পরে চেষ্টা করুন।", "Whisper is busy (429); the key is fine. Try again later.")
                        else -> L("✕ সমস্যা হয়েছে (কোড ${msg.code})", "✕ Something went wrong (code ${msg.code})")
                    } }
                }
            }.start()
        }
        row.addView(test, LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(12); rightMargin = dp(6) })
        row.addView(secondary(L("বিল্ট-ইন কী ব্যবহার করুন", "Use built-in key")) {
            keyField.setText(""); prefs.groqKey = ""; showState()
            toast(L("নিজের কী মুছে গেছে, বিল্ট-ইন কী চালু", "Your key was removed; the built-in key is on"))
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(12); leftMargin = dp(6) })
        k.addView(row)
        linkRow(k, R.drawable.lc_external_link, brass, L("কী পাবেন: console.groq.com/keys", "Get a key: console.groq.com/keys"),
            L("ফ্রি অ্যাকাউন্ট খুলে «Create API Key» চাপুন", "Make a free account, tap «Create API Key»"), "https://console.groq.com/keys")
        k.addView(small(L("নিজের কী শুধু এই ফোনের অ্যাপের ভেতরে থাকে; ব্যাকআপ ফাইলে বা ফোনের ক্লাউড ব্যাকআপে যায় না। কথা লেখায় রূপান্তরের সময় রেকর্ডিং Groq-এ যায়, তারপর ফোন থেকে মুছে যায়।",
            "Your key stays inside the app on this phone and is never put in backup files or the phone's cloud backup. Recordings go to Groq only to be transcribed, then are deleted from the phone.")).apply { setPadding(0, dp(6), 0, 0) })

        val o = card(col)
        o.addView(title(L("ভয়েসের ভাষা", "Voice language"), 16f).apply { setPadding(0, dp(2), 0, dp(8)) })
        val langs = listOf("layout", "auto", "bn", "en")
        chipGrid(o, listOf(L("লেআউট অনুযায়ী", "Follow layout"), L("অটো", "Auto"), L("বাংলা", "Bangla"), "English"), langs.indexOf(prefs.voiceLang).coerceAtLeast(0)) { prefs.voiceLang = langs[it]; openSub(e) }
        o.addView(small(L("«লেআউট অনুযায়ী»: বাংলা লেআউটে বাংলা, English লেআউটে English। «বাংলা» বাছলে স্মার্ট মোডে সবসময় Google ভয়েস। «অটো»: Whisper নিজে ভাষা চিনে নেয়।", "«Follow layout»: Bangla on Bangla layouts, English on English. «Bangla» always uses Google voice in Smart mode. «Auto»: Whisper detects the language.")).apply { setPadding(0, dp(8), 0, dp(4)) })
        pill(o, L("AI ক্লিনআপ", "AI cleanup"), prefs.voiceAiClean, L("Google বা Whisper-এর লেখা Groq AI গুছিয়ে দেয়: উম/আ/মানে বাদ, «৬টায়, না না ৭টায়» → «৭টায়», ঠিক দাঁড়ি (।), প্রশ্নবোধক (?) আর কমা, শুধু স্পষ্ট বানান ভুল ঠিক। ভাষা বা অর্থ বদলায় না।", "Groq AI tidies Google's or Whisper's text: drops um/uh, applies self-corrections, adds । ? and commas, fixes only obvious spelling. Never translates or adds words.")) { prefs.voiceAiClean = it }
        o.addView(small(L("অনলাইন ভয়েসে রেকর্ডিং বা তৈরি লেখার সাথে কার্সরের আগের কিছু লেখা আর আপনার বেশি ব্যবহৃত শব্দও Groq-এ যায়, যাতে লেখাটা প্রসঙ্গ বুঝে গুছিয়ে দেওয়া যায়। পাসওয়ার্ডের ঘরে ভয়েস চলে না।",
            "With online voice, the recording or transcript goes to Groq together with some text before the cursor and your most-used words, so it can be tidied up in context. Voice never runs in password fields.")).apply { setPadding(0, dp(2), 0, dp(4)) })
        pill(o, L("দ্রুত মোড", "Fast mode"), prefs.voiceFast, L("সব রেকর্ডিংয়ে whisper-large-v3-turbo: বেশি দ্রুত, বাংলায় একটু কম নির্ভুল। ৩০ সেকেন্ডের বেশি লম্বা রেকর্ডিংয়ে এটা এমনিতেই চলে।", "whisper-large-v3-turbo for every clip: faster, slightly less accurate for Bangla. Clips over 30 s always use it.")) { prefs.voiceFast = it }
        slider(o, L("চুপ থাকলে নিজে থামবে (সেকেন্ড, ০ = বন্ধ)", "Auto-stop after silence (s, 0 = off)"), 0, 6, prefs.voiceSilenceS, "") { prefs.voiceSilenceS = it }
        slider(o, L("একবারে সর্বোচ্চ রেকর্ডিং (সেকেন্ড)", "Longest recording (s)"), 15, 120, prefs.voiceMaxS, "") { prefs.voiceMaxS = it }
        val g = card(col)
        g.addView(title(L("কিবোর্ডের ভেতরে Google ভয়েস", "Google voice inside the keyboard"), 16f).apply { setPadding(0, dp(2), 0, dp(6)) })
        pill(g, L("লম্বা ডিক্টেশন", "Long dictation"), prefs.voiceLong, L("থামলেও শুনতে থাকে, ✓ চাপলে বা অনেকক্ষণ চুপ থাকলে শেষ", "Keeps listening through pauses; ends on ✓ or a long silence")) { prefs.voiceLong = it }
        pill(g, L("বলার সাথে সাথে ঘরে লেখা দেখাও", "Show words in the field while speaking"), prefs.voiceLive) { prefs.voiceLive = it }
        pill(g, L("ভয়েস কমান্ড", "Voice commands"), prefs.voiceCommands, L("«দাঁড়ি» → ।  «কমা» → ,  «প্রশ্নবোধক» → ?  «বিস্ময়সূচক» → !  «নতুন লাইন»  «মুছে ফেলো» (শেষ শব্দ)", "\"full stop\" \"comma\" \"question mark\" \"exclamation mark\" \"new line\" \"delete that\"; in Bangla «দাঁড়ি» «কমা» «নতুন লাইন» «মুছে ফেলো»")) { prefs.voiceCommands = it }
        pill(g, L("বাক্যের শেষে নিজে দাঁড়ি/প্রশ্নবোধক", "Automatic sentence ends"), prefs.voiceAutoPunct, L("কি, কেন, কোথায়, কে, কখন, কীভাবে থাকলে ?, নইলে ।", "? for questions (কি, কেন, কোথায়…, what/why/how…), else । or .")) { prefs.voiceAutoPunct = it }
        g.addView(small(L("Android 13+ এ আপনার বেশি লেখা শব্দ আর সাধারণ শব্দগুলো Google-কে ইঙ্গিত হিসেবে দেওয়া হয়, যাতে ঠিক বানানে লেখে।", "On Android 13+ your most-typed words and common words are passed to Google as hints for better spelling.")).apply { setPadding(0, dp(6), 0, 0) })
        // v3.21 offline Bangla voice: the phone's own on-device recognizer (no model bundled in MatraKi)
        val ov = card(col)
        ov.addView(title(L("অফলাইন বাংলা ভয়েস", "Offline Bangla voice"), 16f).apply { setPadding(0, dp(2), 0, dp(4)) })
        pill(ov, L("অফলাইনে চেষ্টা করুন", "Try offline first"), prefs.voiceOffline, L("ফোনে Google-এর বাংলা অফলাইন প্যাক থাকলে ভয়েস ইন্টারনেট ছাড়াই ফোনের ভেতরে চলে; না থাকলে নিজে অনলাইনে যায়। প্রাইভেট মোডে শুধু অফলাইন।",
            "With Google's Bangla offline pack on the phone, voice runs on the phone without internet; otherwise it goes online by itself. Private mode uses offline only.")) { prefs.voiceOffline = it }
        val ovState = small(L("দেখা হচ্ছে…", "Checking…")).apply { setPadding(0, dp(6), 0, 0); setTextColor(ink) }
        ov.addView(ovState)
        val ovBtn = primary(L("বাংলা অফলাইন প্যাক নামান", "Download Bangla offline pack")) {}
        ovBtn.setOnClickListener {
            if (OfflineVoice.download(this, "bn-BD")) { toast(L("ডাউনলোড শুরু হয়েছে; শেষ হলে অফলাইনে চলবে", "Download started; voice works offline when it's done")); ovState.text = OfflineVoice.statusText(OfflineVoice.Status.DOWNLOADING, prefs.uiEnglish) }
            else if (!OfflineVoice.openSettings(this)) toast(L("ফোনের ভয়েস সেটিংস খোলা যায়নি; নিচের ধাপগুলো দেখুন", "Couldn't open the phone's voice settings; see the steps below"))
        }
        ov.addView(ovBtn)
        ov.addView(secondary(L("ফোনের ভয়েস সেটিংস খুলুন", "Open the phone's voice settings")) {
            if (!OfflineVoice.openSettings(this)) toast(L("ফোনের ভয়েস সেটিংস খোলা যায়নি", "Couldn't open the phone's voice settings"))
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) } })
        ov.addView(small(L("নিজে নামাতে: ফোনের সেটিংস › সিস্টেম › ভাষা › অন-ডিভাইস স্পিচ রিকগনিশন › বাংলা (বাংলাদেশ)। পুরোনো ফোনে: Google অ্যাপ › সেটিংস › ভয়েস › অফলাইন স্পিচ রিকগনিশন › সব › বাংলা। Wi-Fi-তে নামানো ভালো (প্রায় ৫০–৮০ MB)।",
            "To get it yourself: phone Settings › System › Languages › On-device speech recognition › Bangla (Bangladesh). On older phones: Google app › Settings › Voice › Offline speech recognition › All › Bangla. Best over Wi-Fi (about 50–80 MB).")).apply { setPadding(0, dp(10), 0, 0) })
        OfflineVoice.probe(this, "bn-BD") { pr ->
            val st = OfflineVoice.status(android.os.Build.VERSION.SDK_INT, OfflineVoice.onDeviceAvailable(this), pr.installed, pr.pending, pr.supported, "bn-BD")
            ovState.text = luxArrows(OfflineVoice.statusText(st, prefs.uiEnglish))
            ovState.setTextColor(if (st == OfflineVoice.Status.INSTALLED) brass else ink)
            ovBtn.visibility = if (st == OfflineVoice.Status.INSTALLED) View.GONE else View.VISIBLE
        }
        // v3.20: tech / AI names and the user's own words
        val nv = card(col)
        nv.addView(title(L("নাম ও ব্র্যান্ডের বানান", "Names & brands"), 16f).apply { setPadding(0, dp(2), 0, dp(6)) })
        nv.addView(small(L("ChatGPT, Gemini, Claude, Copilot, Grok, DeepSeek, Perplexity, Meta AI, Midjourney, YouTube, WhatsApp-এর মতো নাম বললে ঠিক বানানে লেখে।",
            "Says ChatGPT, Gemini, Claude, Copilot, Grok, DeepSeek, Perplexity, Meta AI, Midjourney, YouTube, WhatsApp and writes them right.")).apply { setPadding(0, 0, 0, dp(8)) })
        val styles = listOf("en", "bn", "off")
        chipGrid(nv, listOf(L("ইংরেজি বানানে", "English spelling"), L("বাংলা হরফে", "Bangla script"), L("বন্ধ", "Off")), styles.indexOf(prefs.voiceBrandStyle).coerceAtLeast(0), cols = 3) { prefs.voiceBrandStyle = styles[it]; openSub(e) }
        nv.addView(small(when (prefs.voiceBrandStyle) {
            "bn" -> L("বাংলা বাক্যে: «চ্যাটজিপিটি দিয়ে লিখলাম»। ইংরেজি বাক্যে ইংরেজি বানানই থাকে।", "In Bangla sentences: «চ্যাটজিপিটি দিয়ে লিখলাম». English sentences keep the English spelling.")
            "off" -> L("শুধু নিচের নিজের শব্দগুলো ঠিক করা হবে।", "Only your own words below are corrected.")
            else -> L("যেমন «চ্যাট জিপিটি দিয়ে লিখলাম» হয়ে যায় «ChatGPT দিয়ে লিখলাম»। «ক্লাউড» শুধু এআই-এর কথার মধ্যে Claude হয়।", "E.g. «চ্যাট জিপিটি দিয়ে লিখলাম» becomes «ChatGPT দিয়ে লিখলাম». «ক্লাউড» turns into Claude only next to AI words.")
        }).apply { setPadding(0, dp(8), 0, dp(10)) })
        nv.addView(title(L("আমার শব্দ", "My words"), 15f).apply { setPadding(0, dp(6), 0, dp(4)) })
        nv.addView(small(L("নাম, জায়গা বা যে শব্দ ভয়েস ভুল লেখে, সেটা যোগ করুন। ভুলভাবে যা লেখে সেটাও দিলে নিজে ঠিক হয়ে যাবে।",
            "Add names, places or words voice gets wrong. Add how it mishears them too and they are fixed automatically.")))
        val mine = TechVocab.parseCustom(prefs.voiceCustomVocab)
        if (mine.isEmpty()) nv.addView(small(L("এখনো কিছু নেই", "Nothing yet")).apply { setPadding(0, dp(8), 0, 0) })
        mine.forEachIndexed { i, cu ->
            nv.addView(shortcutRow(cu.write, if (cu.heard.isEmpty()) L("শুধু ইঙ্গিত", "Hint only") else cu.heard.joinToString(", ")).apply {
                setOnClickListener { addVoiceWord(i) }
                setOnLongClickListener { confirm(L("«${cu.write}» মুছে যাবে।", "Delete «${cu.write}»?")) { saveVoiceWords(mine.filterIndexed { j, _ -> j != i }); openSub(e) }; true }
            })
        }
        nv.addView(primary(L("+ নতুন শব্দ", "+ New word")) { addVoiceWord(-1) })
        o.addView(small(L("স্বাভাবিক ৬০ সেকেন্ড, সর্বোচ্চ ২ মিনিট। কিছু শোনা না গেলে রেকর্ডিং পাঠানো হয় না। পাসওয়ার্ডের ঘরে ভয়েস বন্ধ; প্রাইভেট মোডে শুধু ফোনের অফলাইন ভয়েস চলে।", "60 s by default, 2 minutes at most. Silent recordings are never sent. Voice is off in password fields; private mode allows only the phone's offline voice.")).apply { setPadding(0, dp(8), 0, 0) })
    }

    // =============================================================== v4.2 themes browser
    /** Search, category chips (সব, ★ প্রিয়, সাধারণ/লাইট, ডার্ক, রঙিন/গ্রেডিয়েন্ট, ক্লাসিক, ছবি/কাস্টম), recently used, favourites. */
    private fun themeBrowser(col: LinearLayout) {
        val subs = mapOf("shapla" to L("নতুন আইকনের শাপলা: দিনের পুকুর, রাতের জোনাকি, লাল সূর্য, কৃষ্ণচূড়া, পদ্মপাতা; প্রতিটার সাথে মানানসই কী-শেপ", "The new icon's water lily: a day pond, fireflies at night, the red sun, krishnachura, lily pads; each sets a matching key shape"),
            "modern" to L("পরিষ্কার, আধুনিক রং ও গ্রেডিয়েন্ট", "Clean modern colours and gradients"),
            "color" to L("হালকা ও গাঢ় রঙিন থিম", "Soft and deep colour themes"),
            "bd" to L("শহীদ মিনার, স্মৃতিসৌধ, বিজয়ের আতশবাজি; পতাকার সবুজ ও লাল", "Shaheed Minar, National Memorial, victory fireworks; flag green and red"),
            "fest" to L("আলপনা, গাঁদা ফুল, কদম ফুল, ধানের শীষ, ঘুড়ি", "Alpona, marigolds, kadam flowers, paddy, kites"),
            "islamic" to L("চাঁদ-তারা, লণ্ঠন, জ্যামিতিক নকশা, মসজিদের গম্বুজ", "Crescent and stars, lanterns, geometric patterns, domes"),
            "minimal" to L("শান্ত, হালকা, ছবি ছাড়া সমতল রং", "Quiet, light, flat colours without artwork"),
            "classic" to L("ডট পপ, পিক্সেল রেট্রো, টাইপরাইটার ও মেকানিক্যাল থিম; প্রতিটার সাথে নিজের কী-শেপ", "Dot pop, pixel retro, typewriters and mechanical looks; each sets its own key shape"),
            "love" to L("হৃদয়, গোলাপ, গোলাপি আভা, ভালোবাসার রেখা", "Hearts, roses, pink glow, a love line"),
            "mukti" to L("লাল সূর্য ও ধানক্ষেত, শিখা চিরন্তন, শহীদ বুদ্ধিজীবী স্মৃতিসৌধ, বিজয়ের মানচিত্র", "Red sun over paddy, the eternal flame, Martyred Intellectuals Memorial, the victory map"),
            "qatar" to L("মেরুন-সাদা পতাকার খাঁজকাটা রেখা, দোহার রাতের আকাশরেখা, মরুভূমি, ১৮ ডিসেম্বরের আতশবাজি, মুক্তা ও ধাও নৌকা", "The maroon-and-white flag's serrated edge, Doha's night skyline, dunes, 18 December fireworks, pearls and a dhow"))
        val head = card(col)
        head.addView(title(L("থিম বেছে নিন", "Choose a theme"), 19f))
        head.addView(small(L("ট্যাপ করে চালু করুন · চেপে ধরে ★ প্রিয়তে রাখুন", "Tap to use · long-press to star a favourite")).apply { setPadding(0, dp(2), 0, dp(10)) })
        val search = EditText(this).apply {
            hint = L("থিম খুঁজুন: নীল, ঈদ, dark", "Search: blue, eid, dark"); setHintTextColor(mut); setTextColor(ink); typeface = tiro; isSingleLine = true
            setText(themeQuery); setSelection(themeQuery.length)
            background = Ui.bgStroke(surface2, dp(22).toFloat(), line, dp(1)); setPadding(dp(16), dp(11), dp(16), dp(11))
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0); compoundDrawablePadding = dp(10)
            compoundDrawablesRelative[0]?.setTint(mut)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        head.addView(search, LinearLayout.LayoutParams(-1, -2))
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        head.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(holder, LinearLayout.LayoutParams(-1, -2))
        fun grid(parent: LinearLayout, ids: List<String>) {
            val g = GridLayout(this).apply { columnCount = 3 }
            ids.forEach { id -> Themes.all[id]?.let { pair -> g.addView(themeTile(id, pair.first, pair.second), gridLp()) } }
            parent.addView(g)
        }
        fun section(t: String, sub: String?, ids: List<String>) {
            if (ids.isEmpty()) return
            val c = card(holder)
            c.addView(title(t, 18f))
            if (sub != null) c.addView(small(sub).apply { setPadding(0, dp(2), 0, dp(6)) })
            grid(c, ids)
        }
        lateinit var render: () -> Unit
        fun drawChips() {
            chips.removeAllViews()
            for (id in ThemeCats.ids) {
                val sel = prefs.themeCat == id && themeQuery.isBlank()
                val lb = ThemeCats.labels[id]!!
                chips.addView(TextView(this).apply {
                    text = L(lb.first, lb.second); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); gravity = Gravity.CENTER
                    setTextColor(if (sel) onAcc else ink); setPadding(dp(14), 0, dp(14), 0)
                    background = if (sel) Ui.bg(brass, dp(17).toFloat()) else Ui.bgStroke(surface, dp(17).toFloat(), line, dp(1))
                    setOnClickListener { prefs.themeCat = id; if (themeQuery.isNotBlank()) { themeQuery = ""; search.setText("") }; render() }
                }, LinearLayout.LayoutParams(-2, dp(34)).apply { rightMargin = dp(8) })
            }
        }
        render = {
            drawChips(); holder.removeAllViews()
            val q = themeQuery.trim()
            val catOf = { id: String -> Themes.all[id]?.let { ThemeCats.of(id, it.second) } }
            when {
                q.isNotEmpty() -> {
                    val hits = ThemeCats.search(q, Themes.all, Themes.en)
                    if (hits.isEmpty()) card(holder).addView(small(L("«$q» নামে কোনো থিম পাওয়া যায়নি", "No theme matches «$q»")))
                    else section(L("খোঁজের ফল", "Results") + " · " + (if (prefs.uiEnglish) hits.size.toString() else SmartTools.bnDigits(hits.size.toString())), null, hits)
                }
                prefs.themeCat == ThemeCats.FAV -> {
                    val f = prefs.themeFavs.filter { it in Themes.all }
                    if (f.isEmpty()) card(holder).addView(small(L("এখনো কোনো প্রিয় থিম নেই। যেকোনো থিমে চেপে ধরলে ★ যোগ হবে।", "No favourites yet. Long-press any theme to star it.")))
                    else section(L("প্রিয় থিম", "Favourites"), null, f)
                }
                prefs.themeCat == ThemeCats.CUSTOM -> {
                    creatorCard(holder)
                    card(holder).addView(small(L("নিজের রং, গ্রেডিয়েন্ট আর ছবির থিম নিচের «নিজের ছবি ও রং» অংশে।", "Your own colours, gradient and photo theme are in «Your own photo & colours» below.")))
                }
                prefs.themeCat == ThemeCats.ALL -> {
                    section(L("সম্প্রতি ব্যবহৃত", "Recently used"), null, prefs.themeRecent.filter { it in Themes.all })
                    section(L("★ প্রিয়", "★ Favourites"), null, prefs.themeFavs.filter { it in Themes.all })
                    creatorCard(holder)
                    for (g in Themes.groups) section(L(g.bn, g.en), subs[g.id], g.ids)
                }
                else -> {
                    val ids = Themes.all.keys.filter { catOf(it) == prefs.themeCat }
                    val lb = ThemeCats.labels[prefs.themeCat]!!
                    section(L(lb.first, lb.second) + " · " + (if (prefs.uiEnglish) ids.size.toString() else SmartTools.bnDigits(ids.size.toString())), null, ids)
                }
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun afterTextChanged(e: Editable?) { val t = e?.toString() ?: ""; if (t != themeQuery) { themeQuery = t; render() } }
        })
        render()
    }

    // =============================================================== v4.2 «আমার তথ্য»
    private fun myInfoPage(c: LinearLayout, col: LinearLayout, e: Entry) {
        val list = InfoStore.load(this)
        c.addView(small(L("নাম, ফোন নম্বর, ইমেইল আর ঠিকানা সেভ করুন, যতগুলো খুশি (যেমন বাড়ি / অফিস)। লেখার সময় কোনোটার প্রথম ২টি অক্ষর বা সংখ্যা মিললেই উপরের বারে চিপ আসে, চাপলে পুরোটা বসে। ইমেইলের ঘরে ইমেইল, ফোনের ঘরে নম্বর আগে আসে। টুলবারের «আমার তথ্য» টুলে সব একসাথে।",
            "Save names, phone numbers, e-mails and addresses, as many as you like (e.g. home / office). While you type, two matching letters or digits bring a chip to the bar; tap it for the whole thing. E-mail fields show e-mails first, phone fields numbers. The «My details» toolbar tool lists them all.")))
        c.addView(TextView(this).apply {
            text = L("🔒 শুধু এই ফোনে, Android Keystore-এর চাবিতে তালাবদ্ধ (AES-GCM)। কোথাও পাঠানো বা সিঙ্ক হয় না, ফোনের ক্লাউড ব্যাকআপেও যায় না। পাসওয়ার্ডের ঘরে আর প্রাইভেট মোডে কিছুই দেখানো হয় না।",
                "🔒 Only on this phone, locked with a key in the Android Keystore (AES-GCM). Never sent or synced, and left out of the phone's cloud backup. Nothing shows in password fields or in private mode.")
            typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setTextColor(ink); setLineSpacing(0f, 1.18f)
            background = Ui.bg(soft, dp(14).toFloat()); setPadding(dp(14), dp(10), dp(14), dp(10))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        pill(c, L("লেখার সময় সাজেশনে দেখান", "Suggest while typing"), prefs.infoChips, L("বন্ধ করলে শুধু টুলবারের «আমার তথ্য» আর @name, @phone, @email, @addr", "Off: only the «My details» tool and @name, @phone, @email, @addr")) { prefs.infoChips = it }
        if (InfoStore.unreadable) c.addView(small(L("আগে সেভ করা তথ্য এই ফোনে খোলা গেল না (অন্য ফোন থেকে আসা?)। নতুন করে যোগ করুন।", "The details saved earlier can't be opened on this phone (copied from another phone?). Add them again.")).apply { setTextColor(errC); setPadding(0, dp(8), 0, 0) })
        for (t in InfoType.values()) {
            val tc = card(col)
            val hr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            hr.addView(FrameLayout(this).apply {
                background = Ui.bg(soft, dp(18).toFloat())
                addView(ImageView(this@SettingsActivity).apply { setImageResource(MyInfoPanel.iconOf(t)); setColorFilter(brass) }, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            }, LinearLayout.LayoutParams(dp(36), dp(36)))
            hr.addView(title(L(t.bn, t.en), 17f).apply { setPadding(dp(12), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
            hr.addView(small("@" + t.code))
            tc.addView(hr)
            val mine = list.filter { it.type == t }
            if (mine.isEmpty()) tc.addView(small(L("এখনো নেই", "None yet")).apply { setPadding(0, dp(8), 0, 0) })
            for (en in mine) tc.addView(infoRow(en).apply {
                setOnClickListener { editInfo(t, en, e) }
                setOnLongClickListener { confirm(L("«${en.value.take(40)}» মুছে যাবে।", "Delete «${en.value.take(40)}»?")) { if (!InfoStore.save(this@SettingsActivity, InfoStore.cached().filter { it.id != en.id })) toast(L("মুছা যায়নি", "Couldn't delete")); openSub(e) }; true }
            })
            tc.addView(secondary("+ " + L(t.bn + " যোগ করুন", "Add " + t.en.lowercase())) { editInfo(t, null, e) })
        }
        if (list.isNotEmpty()) card(col).addView(danger(L("সব «আমার তথ্য» মুছে ফেলুন", "Delete all «My details»")) {
            confirm(L("সব নাম, ফোন, ইমেইল আর ঠিকানা এই ফোন থেকে মুছে যাবে।", "Every saved name, phone, e-mail and address will be deleted from this phone.")) { InfoStore.clear(this); openSub(e) }
        }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = 0 })
    }

    private fun infoRow(en: InfoEntry) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(9), 0, dp(9)); background = ripple()
        if (en.label.isNotEmpty()) addView(TextView(this@SettingsActivity).apply {
            text = en.label; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f); setTextColor(brass); typeface = tiro
            background = Ui.bgStroke(soft, dp(8).toFloat(), AppTheme.mix(soft, brass, 0.2f), dp(1)); setPadding(dp(8), dp(3), dp(8), dp(3))
        })
        addView(TextView(this@SettingsActivity).apply {
            text = en.value.replace('\n', ' '); typeface = if (en.value.any { it in '\u0980'..'\u09FF' }) tiro else Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTextColor(ink); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(if (en.label.isNotEmpty()) 12 else 2), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(chevron(), LinearLayout.LayoutParams(dp(16), dp(16)))
    }

    /** New entry of [t], or edit [old]: a label (quick chips বাড়ি / অফিস …) and the value. */
    private fun editInfo(t: InfoType, old: InfoEntry?, page: Entry) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), 0) }
        val v = EditText(this).apply {
            hint = when (t) { InfoType.NAME -> L("পুরো নাম", "Full name"); InfoType.PHONE -> "+880 1…"; InfoType.EMAIL -> "name@gmail.com"; InfoType.ADDR -> L("পুরো ঠিকানা", "Full address") }
            setText(old?.value ?: ""); typeface = tiro
            inputType = when (t) {
                InfoType.PHONE -> InputType.TYPE_CLASS_PHONE
                InfoType.EMAIL -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                InfoType.ADDR -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_WORDS
                InfoType.NAME -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            }
            if (t != InfoType.ADDR) isSingleLine = true
        }
        val lb = EditText(this).apply { hint = L("লেবেল (ইচ্ছে হলে): বাড়ি, অফিস …", "Label (optional): home, office …"); setText(old?.label ?: ""); isSingleLine = true; typeface = tiro
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(4)) }
        InfoCodec.labelChips.forEach { (bn, enL) -> val w = L(bn, enL)
            chipRow.addView(TextView(this).apply { text = w; typeface = tiro; setTextColor(brass); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); gravity = Gravity.CENTER
                background = Ui.bgStroke(soft, dp(14).toFloat(), AppTheme.mix(soft, brass, 0.3f), dp(1)); setPadding(dp(12), 0, dp(12), 0)
                setOnClickListener { lb.setText(w); lb.setSelection(w.length) } }, LinearLayout.LayoutParams(-2, dp(30)).apply { rightMargin = dp(6) }) }
        box.addView(v); box.addView(lb); box.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chipRow) })
        for (x in listOf(v, lb)) { x.setTextColor(ink); x.setHintTextColor(mut); x.backgroundTintList = ColorStateList.valueOf(brass) }
        val b = dialog().setTitle(L(t.bn, t.en)).setView(box).setPositiveButton(L("সেভ", "Save")) { _, _ ->
            val value = v.text.toString().trim(); val label = lb.text.toString().trim().take(24)
            val bad = when {
                value.isEmpty() -> L("কিছু লিখুন", "Type something")
                t == InfoType.EMAIL && !Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(value) -> L("ইমেইলটা ঠিক নেই", "That e-mail doesn't look right")
                t == InfoType.PHONE && value.count { it.isDigit() } < 5 -> L("ফোন নম্বরটা ঠিক নেই", "That phone number doesn't look right")
                else -> null
            }
            if (bad != null) { toast(bad); return@setPositiveButton }
            val cur = InfoStore.load(this)
            val ne = InfoEntry(old?.id ?: InfoCodec.newId(System.currentTimeMillis(), cur.size), t, label, value)
            val next = if (old != null) cur.map { if (it.id == old.id) ne else it } else cur + ne
            if (next.size > InfoCodec.MAX) { toast(L("সর্বোচ্চ ${SmartTools.bnDigits(InfoCodec.MAX.toString())}টি", "At most ${InfoCodec.MAX}")); return@setPositiveButton }
            val doSave = {
                if (!InfoStore.save(this, next, force = InfoStore.unreadable)) toast(L("ফোনের নিরাপদ চাবি (Keystore) কাজ করছে না, তাই সেভ হয়নি", "The phone's secure key store isn't working, so nothing was saved"))
                openSub(page)
            }
            // the saved list could not be opened: saving would replace it for good, so ask first
            if (InfoStore.unreadable) confirm(L("আগে সেভ করা তথ্য এই ফোনে খোলা যাচ্ছে না। এখন সেভ করলে আগের তালিকাটা মুছে যাবে। সেভ করবেন?",
                "The details saved earlier can't be opened on this phone. Saving now deletes that list for good. Save anyway?")) { doSave() }
            else doSave()
        }.setNegativeButton(L("বাতিল", "Cancel"), null)
        if (old != null) b.setNeutralButton(L("মুছুন", "Delete")) { _, _ -> InfoStore.save(this, InfoStore.cached().filter { it.id != old.id }); openSub(page) }
        b.themed()
    }

    private fun saveVoiceWords(l: List<TechVocab.Custom>) {
        prefs.voiceCustomVocab = l.joinToString("\n") { if (it.heard.isEmpty()) it.write else it.heard.joinToString(", ") + " = " + it.write }
    }

    /** v3.20 voice word: what to write, and (optional) how voice mishears it. [idx] −1 = new. */
    private fun addVoiceWord(idx: Int) {
        val list = TechVocab.parseCustom(prefs.voiceCustomVocab)
        val cur = list.getOrNull(idx)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), 0) }
        val w = EditText(this).apply { hint = L("যেভাবে লিখতে চান (যেমন: সজীব)", "How to write it (e.g. Sojib)"); isSingleLine = true; setText(cur?.write ?: "") }
        val h = EditText(this).apply { hint = L("ভয়েস যা ভুল লেখে, কমা দিয়ে (না দিলেও চলে)", "What voice writes instead, comma-separated (optional)"); setText(cur?.heard?.joinToString(", ") ?: "") }
        box.addView(w); box.addView(h)
        for (x in listOf(w, h)) { x.setTextColor(ink); x.setHintTextColor(mut); x.typeface = tiro; x.backgroundTintList = ColorStateList.valueOf(brass) }
        val d = dialog().setTitle(if (cur == null) L("নতুন শব্দ", "New word") else L("শব্দ বদলান", "Edit word")).setView(box)
            .setPositiveButton(L("সেভ", "Save")) { _, _ ->
                val write = w.text.toString().trim().replace("=", "").replace(",", " ")
                if (write.length < 2) { toast(L("শব্দটা লিখুন", "Type the word")); return@setPositiveButton }
                val heard = h.text.toString().split(',').map { it.trim().replace("=", "") }.filter { it.isNotEmpty() && !it.equals(write, true) }
                val n = TechVocab.Custom(write, heard)
                saveVoiceWords(if (cur == null) list + n else list.mapIndexed { j, x -> if (j == idx) n else x })
                openSub(entries.first { it.id == "voice" })
            }.setNegativeButton(L("বাতিল", "Cancel"), null)
        if (cur != null) d.setNeutralButton(L("মুছুন", "Delete")) { _, _ -> saveVoiceWords(list.filterIndexed { j, _ -> j != idx }); openSub(entries.first { it.id == "voice" }) }
        d.themed()
    }

    private fun segmented(c: LinearLayout, items: List<Pair<String, Int>>, cur: Int, on: (Int) -> Unit) {
        val seg = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; background = Ui.bgStroke(surface2, dp(22).toFloat(), line, dp(1)); setPadding(dp(4), dp(4), dp(4), dp(4)) }
        items.forEach { (l, v) ->
            val sel = cur == v
            seg.addView(TextView(this).apply {
                text = l; typeface = tiro; gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); isSingleLine = true
                setTextColor(if (sel) onGold else ink); background = if (sel) goldBg(dp(18).toFloat()) else null
                if (sel) { elevation = dp(2).toFloat(); shadowTint(this) }
                setPadding(0, dp(9), 0, dp(9)); setOnClickListener { on(v) }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        c.addView(seg, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4); bottomMargin = dp(4) })
    }

    // =============================================================== v3.19 «কীভাবে ব্যবহার করবেন»: keyboard tour (design গ)
    private val tour = HelpTour.State()
    private val tourFind = HelpTour.SearchState()
    private var tourOpenedAt = 0L
    private var spot: SpotView? = null
    private var tourView: TourView? = null

    /** Tab 0-2 of the tour, or 3 = the search with «সব ফিচার». Drawn by [HelpTour] (the same code renders the previews). */
    private fun tipsPage() {
        subPage = "tips"
        val en = prefs.uiEnglish
        val tp = TourPal.of(pal)
        val (sv, col) = scrollCol()
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(4), 0, dp(10)) }
        head.addView(FrameLayout(this).apply {
            background = Ui.bgStroke(surface, dp(22).toFloat(), line, dp(1)); elevation = dp(1).toFloat(); shadowTint(this)
            contentDescription = L("ফিরে যান", "Back"); setOnClickListener { if (tour.tab == 3) { tour.tab = 0; tipsPage() } else show(2) }
            addView(LuxIconView(this@SettingsActivity, "back", ink, weight = 2f), FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        head.addView(TextView(this).apply {
            text = if (tour.tab == 3) L("ট্যুর", "Tour") else L("সেটিংস", "Settings"); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTextColor(mut); setPadding(dp(12), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        if (tour.tab != 3) head.addView(iconBtn("search") { tour.tab = 3; tipsPage() }.apply { contentDescription = L("ফিচার খুঁজুন", "Search features") }, LinearLayout.LayoutParams(dp(44), dp(44)))
        col.addView(head)
        if (tour.tab == 3) {
            col.addView(TourView(this, tiro, { false }, { p, w, _, _, _ -> HelpTour.drawSearchHead(p, tp, w, en) }, {}).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO })
            lateinit var list: TourView
            val field = EditText(this).apply {
                hint = L("যেমন: লেখা, তারিখ, মুছা, ইমোজি", "e.g. date, delete, emoji, voice"); setHintTextColor(mut); setTextColor(ink); typeface = tiro; isSingleLine = true
                background = Ui.bgStroke(surface, dp(26).toFloat(), line, dp(1)); setPadding(dp(18), dp(14), dp(18), dp(14))
                setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0); compoundDrawablePadding = dp(12)
                compoundDrawablesRelative[0]?.setTint(mut)
                elevation = dp(1).toFloat(); shadowTint(this)
                setText(tourFind.query)
                addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) { tourFind.query = s?.toString() ?: ""; list.refresh() }
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                })
            }
            col.addView(field, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12); leftMargin = dp(2); rightMargin = dp(2) })
            list = TourView(this, tiro, { false }, { p, w, _, _, hits -> HelpTour.drawSearch(p, tp, w, tourFind, en, hits) }) { a -> tourAction(a) }
            list.en = en
            col.addView(list)
        } else {
            tourOpenedAt = android.os.SystemClock.uptimeMillis()
            val v = TourView(this, tiro, { true }, { p, w, t, m, hits ->
                tour.opened = (android.os.SystemClock.uptimeMillis() - tourOpenedAt) / 1000f
                HelpTour.drawTour(p, tp, w, tour, en, t, m, hits)
            }) { a -> tourAction(a) }
            v.en = en
            v.contentDescription = HelpTour.describe(tour, en)
            tourView = v
            col.addView(v)
        }
        body.removeAllViews(); body.addView(sv)
    }

    private fun tourAction(a: String) {
        val arg = a.substringAfter(':', "")
        when {
            a.startsWith("tab:") -> { tour.tab = arg.toIntOrNull() ?: 0; tipsPage() }
            a.startsWith("spot:") -> openSpot(arg.toIntOrNull() ?: 0)
            a == "search" -> { tour.tab = 3; tipsPage() }
            a.startsWith("gest:") -> { val i = arg.toIntOrNull() ?: -1; tour.gest = if (tour.gest == i) -1 else i; tourView?.let { it.contentDescription = HelpTour.gestures.getOrNull(i)?.how?.of(prefs.uiEnglish) ?: HelpTour.describe(tour, prefs.uiEnglish); it.refresh() } }
            a.startsWith("smart:") -> { tour.smart = arg.toIntOrNull() ?: 0; tourView?.let { it.contentDescription = HelpTour.smartHow(tour.smart, prefs.uiEnglish); it.refresh() } }
            a.startsWith("group:") -> { val g = arg.toIntOrNull() ?: -1; tourFind.open = if (tourFind.open == g) -1 else g; (body.getChildAt(0) as? ScrollView)?.let { sv -> ((sv.getChildAt(0) as? LinearLayout)?.let { c -> c.getChildAt(c.childCount - 1) } as? TourView)?.refresh() } }
            a.startsWith("go:") -> {
                val it = HelpTour.items.firstOrNull { x -> x.id == arg } ?: return
                val t = it.target; val n = t.substringAfter(':').toIntOrNull() ?: 0
                when {
                    t.startsWith("tool:") -> { tour.tab = 0; tipsPage(); openSpot(n) }
                    t.startsWith("gest:") -> { tour.tab = 1; tour.gest = n; tipsPage() }
                    t.startsWith("smart:") -> { tour.tab = 2; tour.smart = n; tipsPage() }
                    t == "page:themes" -> show(1)
                    t == "page:layouts" -> show(0)
                    t == "page:layout" -> entries.firstOrNull { e -> e.id == "layout" }?.let { e -> openSub(e) }
                    t.startsWith("page:sub:") -> entries.firstOrNull { e -> e.id == t.removePrefix("page:sub:") }?.let { e -> openSub(e) }
                }
            }
        }
    }

    private fun openSpot(step: Int) {
        closeSpot()
        val root = findViewById<FrameLayout>(android.R.id.content) ?: return
        val v = SpotView(this, tiro, TourPal.of(pal), prefs.uiEnglish, step) { closeSpot() }
        spot = v
        root.addView(v, FrameLayout.LayoutParams(-1, -1))
        v.requestFocus()
    }

    private fun closeSpot() {
        val v = spot ?: return
        spot = null
        (v.parent as? ViewGroup)?.removeView(v)
    }

    // =============================================================== updates
    private var updBox: LinearLayout? = null
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (subPage != "update") return
            renderUpdate()
            if (Updater.phase != Updater.Phase.IDLE || Updater.dl == Updater.Dl.DOWNLOADING || Updater.dl == Updater.Dl.VERIFYING || Updater.dl == Updater.Dl.INSTALLING) ui.postDelayed(this, 400)
        }
    }

    private fun num(s: String) = if (prefs.uiEnglish) s else SmartTools.bnDigits(s)
    private fun mb(b: Long) = num("%.1f".format(java.util.Locale.US, b / 1048576.0)) + " MB"

    private fun errText(k: String?) = when (k) {
        "net" -> L("ইন্টারনেট পাওয়া যায়নি, পরে আবার চেষ্টা হবে", "No internet connection; will try again later")
        else -> null
    }

    /** Fills the Updates page's status card from the updater's current state. */
    private fun renderUpdate() {
        val c = updBox ?: return
        if (subPage != "update") return
        c.removeAllViews()
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(8)) }
        head.addView(ImageView(this).apply { setImageResource(R.drawable.logo); background = Ui.bgStroke(surface2, dp(14).toFloat(), brass, dp(1)); setPadding(dp(5), dp(5), dp(5), dp(5)) }, LinearLayout.LayoutParams(dp(48), dp(48)))
        val ht = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0) }
        ht.addView(title("MatraKi " + num(Updater.installedName(this)), 17f))
        val lc = prefs.updLastCheck
        ht.addView(small(if (lc == 0L) L("এখনো চেক করা হয়নি", "Not checked yet")
            else L("সর্বশেষ চেক: ", "Last checked: ") + num(java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.US).format(java.util.Date(lc)))))
        head.addView(ht, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(head)
        c.addView(View(this).apply { setBackgroundColor(line) }, LinearLayout.LayoutParams(-1, dp(1)))

        val st = TextView(this).apply { typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); setTextColor(ink); setPadding(0, dp(12), 0, dp(4)) }
        c.addView(st)
        if (!Updater.enabled) {
            st.text = L("এই সংস্করণ অ্যাপ স্টোর থেকে আপডেট হয়", "This version is updated by the app store")
            return
        }
        val info = Updater.available(this)
        when {
            Updater.phase == Updater.Phase.CHECKING && info == null -> { st.text = L("চেক করা হচ্ছে…", "Checking…"); c.addView(ProgressBar(this).apply { isIndeterminate = true; indeterminateTintList = ColorStateList.valueOf(brass) }, LinearLayout.LayoutParams(dp(28), dp(28))) }
            info != null -> {
                st.text = L("নতুন আপডেট — ${num(info.versionName)}", "New update — ${info.versionName}"); st.setTextColor(brass)
                c.addView(small(L("সংস্করণ ", "Version ") + num(info.versionName) + " · " + mb(info.size) + (if (info.date.isNotBlank()) " · " + num(info.date) else "")))
                notes(c, info)
                updateActions(c, info)
            }
            else -> {
                val err = errText(Updater.lastError)
                st.text = err ?: if (lc == 0L) L("আপডেট আছে কি না দেখতে চেক করুন", "Check whether an update is available") else L("আপনার মাত্রা-কী সর্বশেষ সংস্করণ ✓", "MatraKi is up to date ✓")
                if (err != null) st.setTextColor(errC)
                Updater.cached(this)?.takeIf { it.versionCode.toLong() == Updater.installedCode(this) }?.let { notes(c, it, L("এই সংস্করণে নতুন", "New in this version")) }
            }
        }
        if (Updater.phase == Updater.Phase.IDLE && Updater.dl !in setOf(Updater.Dl.DOWNLOADING, Updater.Dl.VERIFYING, Updater.Dl.INSTALLING))
            c.addView(secondary(L("আপডেট চেক করুন", "Check for updates")) { doCheck() })
    }

    /** v4.0: progress bar, «ডাউনলোড» / «ইনস্টল» and the permission explanation for [info]. */
    private fun updateActions(c: LinearLayout, info: UpdateInfo) {
        if (Updater.needsReinstall(this, info) || !UpdateFeed.inApp(info, Updater.expectedCert)) {
            // the one-time move to the new signing key (or a feed without a direct APK): the release page
            c.addView(small(L("এই আপডেটটা একবার হাতে ইনস্টল করতে হবে: আগে সেটিংস › ব্যাকআপ থেকে ব্যাকআপ রাখুন, পুরোনো মাত্রা-কী আনইনস্টল করুন, তারপর নতুনটা ইনস্টল করে ব্যাকআপ রিস্টোর করুন। এরপরের আপডেটগুলো অ্যাপের ভেতরেই হবে।",
                "This update has to be installed by hand once: save a backup (Settings › Backup), uninstall the old MatraKi, install the new one and restore the backup. Later updates install inside the app.")).apply { setTextColor(ink); setPadding(0, dp(10), 0, 0) })
            c.addView(primary(L("ডাউনলোড পেজ খুলুন", "Open the download page")) { openDownload(info) })
            return
        }
        val err = UpdatePlan.errorText(Updater.dlError, prefs.uiEnglish)
        when (Updater.dl) {
            Updater.Dl.DOWNLOADING, Updater.Dl.VERIFYING -> {
                val pct = UpdatePlan.percent(Updater.dlDone, Updater.dlTotal)
                c.addView(progress(pct))
                c.addView(small(if (Updater.dl == Updater.Dl.VERIFYING) L("যাচাই হচ্ছে (SHA-256 ও সাইন)…", "Verifying (SHA-256 and signature)…")
                    else L("ডাউনলোড হচ্ছে… ", "Downloading… ") + num("$pct") + "% · " + mb(Updater.dlDone) + " / " + mb(Updater.dlTotal)).apply { setPadding(0, dp(6), 0, 0) })
                if (Updater.dl == Updater.Dl.DOWNLOADING) c.addView(secondary(L("থামান", "Pause")) { Updater.cancelDownload(); ui.postDelayed(tick, 300) })
                ui.removeCallbacks(tick); ui.postDelayed(tick, 400)
            }
            Updater.Dl.READY, Updater.Dl.INSTALLING, Updater.Dl.NEED_PERMISSION -> {
                c.addView(progress(100))
                c.addView(small(L("ডাউনলোড ও যাচাই শেষ ✓ (SHA-256 মিলেছে, মাত্রা-কী-র নিজের সাইন)", "Downloaded and verified ✓ (SHA-256 matches, signed by MatraKi)")).apply { setPadding(0, dp(6), 0, 0) })
                if (err != null) c.addView(small(err).apply { setTextColor(errC); setPadding(0, dp(6), 0, 0) })
                if (!Updater.mayInstall(this)) permissionNote(c)
                else c.addView(primary(L("ইনস্টল", "Install")) { doInstall() })
                if (Updater.dlError != null) c.addView(secondary(L("ফোনের ইনস্টলার দিয়ে খুলুন", "Open with the phone's installer")) { if (!Updater.viewInstall(this)) openDownload(info) })
                c.addView(small(L("সেটিংস, থিম আর শেখা শব্দ সব থাকবে।", "Your settings, themes and learned words stay.")).apply { setPadding(0, dp(8), 0, 0) })
            }
            else -> {
                if (err != null) c.addView(small(err).apply { setTextColor(errC); setPadding(0, dp(8), 0, 0) })
                c.addView(primary(L("ডাউনলোড", "Download") + " (" + mb(info.size) + ")") { startDl(info) })
                c.addView(small(L("অ্যাপের ভেতরেই নামবে; নামা শেষে ফাইলের SHA-256 আর সাইন যাচাই করে তারপর ইনস্টল। মাঝপথে থামলে পরে সেখান থেকেই চলবে।",
                    "Downloads inside the app; the file's SHA-256 and signature are checked before installing. A stopped download continues where it stopped.")).apply { setPadding(0, dp(8), 0, 0) })
                if (Updater.dlError != null) c.addView(secondary(L("ব্রাউজারে ডাউনলোড পেজ", "Download page in the browser")) { openDownload(info) })
            }
        }
    }

    private fun progress(pct: Int) = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100; this.progress = pct; isIndeterminate = false
        progressTintList = ColorStateList.valueOf(brass); progressBackgroundTintList = ColorStateList.valueOf(AppTheme.mix(surface2, brass, 0.18f))
        layoutParams = LinearLayout.LayoutParams(-1, dp(10)).apply { topMargin = dp(14) }
    }

    /** Android 8+: why MatraKi needs «অজানা অ্যাপ ইনস্টল», and the button to the system page. */
    private fun permissionNote(c: LinearLayout) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = Ui.bg(surface2, dp(14).toFloat()); setPadding(dp(14), dp(12), dp(14), dp(12)) }
        box.addView(TextView(this).apply { text = L("একটা অনুমতি লাগবে", "One permission needed"); typeface = tiro; setTextColor(brass); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f) })
        box.addView(small(L("নিরাপত্তার জন্য অ্যান্ড্রয়েড জানতে চায়, মাত্রা-কী আপডেট ইনস্টল করতে পারবে কি না। পরের পাতায় «এই উৎস থেকে অনুমতি দিন» চালু করে ফিরে আসুন, তারপর ইনস্টল নিজেই শুরু হবে। মাত্রা-কী শুধু নিজের যাচাই করা আপডেটই ইনস্টল করে, অন্য কোনো অ্যাপ নয়।",
            "For your safety Android asks whether MatraKi may install its updates. On the next page turn on «Allow from this source» and come back; the install then starts by itself. MatraKi only installs its own verified updates, never other apps.")).apply { setTextColor(ink); setPadding(0, dp(4), 0, 0) })
        c.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        c.addView(primary(L("অনুমতি দিন", "Allow")) {
            pendingInstall = true
            try { startActivity(Updater.permissionIntent(this)) } catch (_: Exception) { toast(L("সেটিংস খোলা যায়নি", "Couldn't open settings")) }
        })
    }

    private var pendingInstall = false

    private fun startDl(info: UpdateInfo) {
        Updater.clearNotification(this)
        Updater.startDownload(this, info)
        ui.removeCallbacks(tick); ui.post(tick)
    }

    private fun doInstall() {
        if (!Updater.install(this)) { pendingInstall = true; renderUpdate(); return }
        pendingInstall = false
        ui.removeCallbacks(tick); ui.postDelayed(tick, 500)
    }

    /** v4.0 «নতুন আপডেট» card on top of the Settings tab (mock-up design): title, notes, size, progress, button. */
    private fun updateBanner(col: LinearLayout) {
        if (!Updater.enabled) return
        val info = Updater.available(this) ?: return
        val c = card(col)
        c.background = Ui.bgStroke(AppTheme.mix(surface, brass, if (pal.dark) 0.14f else 0.07f), dp(20).toFloat(), AppTheme.mix(line, brass, 0.35f), dp(1))
        c.addView(TextView(this).apply { text = L("নতুন আপডেট — v", "New update — v") + num(info.versionName); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f); setTextColor(brass) })
        val first = UpdateFeed.noteLines(if (prefs.uiEnglish) info.notesEn.ifBlank { info.notesBn } else info.notesBn.ifBlank { info.notesEn }).firstOrNull { !it.startsWith("MatraKi") && !it.startsWith("মাত্রা") }
        c.addView(small((first?.let { if (it.length > 70) it.take(68) + "…" else it } ?: "") + " • " + mb(info.size)).apply { setPadding(0, dp(4), 0, 0) })
        val busy = Updater.dl == Updater.Dl.DOWNLOADING || Updater.dl == Updater.Dl.VERIFYING
        if (busy || Updater.dl == Updater.Dl.READY) c.addView(progress(if (Updater.dl == Updater.Dl.READY) 100 else UpdatePlan.percent(Updater.dlDone, Updater.dlTotal)))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, 0) }
        row.addView(small(when {
            busy -> L("ডাউনলোড হচ্ছে… ", "Downloading… ") + num("${UpdatePlan.percent(Updater.dlDone, Updater.dlTotal)}") + "%"
            Updater.dl == Updater.Dl.READY -> L("ইনস্টলের জন্য তৈরি", "Ready to install")
            else -> L("ট্যাপ করে বিস্তারিত দেখুন", "Tap for details")
        }), LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = if (Updater.dl == Updater.Dl.READY) L("ইনস্টল", "Install") else if (busy) L("দেখুন", "View") else L("আপডেট", "Update")
            typeface = tiro; gravity = Gravity.CENTER; setTextColor(onGold); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            background = goldBg(dp(22).toFloat()); setPadding(dp(22), dp(10), dp(22), dp(10))
            setOnClickListener {
                openSub(entries.first { it.id == "update" })
                if (Updater.dl == Updater.Dl.READY) doInstall() else if (!busy && Updater.canInApp(this@SettingsActivity, info)) startDl(info)
            }
        })
        c.addView(row)
        c.setOnClickListener { openSub(entries.first { it.id == "update" }) }
        if (busy) { ui.removeCallbacks(bannerTick); ui.postDelayed(bannerTick, 700) }
    }

    private val bannerTick = Runnable { if (tab == 2 && subPage == null && !isFinishing) show(2) }

    private fun notes(c: LinearLayout, info: UpdateInfo, head: String = L("কী নতুন", "What's new")) {
        val lines = UpdateFeed.noteLines(if (prefs.uiEnglish) info.notesEn.ifBlank { info.notesBn } else info.notesBn.ifBlank { info.notesEn })
        if (lines.isEmpty()) return
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = Ui.bg(surface2, dp(14).toFloat()); setPadding(dp(14), dp(10), dp(14), dp(10)) }
        box.addView(TextView(this).apply { text = head; typeface = tiro; setTextColor(brass); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f) })
        lines.take(12).forEach { box.addView(small("•  $it").apply { setTextColor(ink); setPadding(0, dp(3), 0, 0) }) }
        c.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
    }

    private fun doCheck() {
        if (Updater.phase != Updater.Phase.IDLE) return
        val app = applicationContext
        Updater.phase = Updater.Phase.CHECKING
        Thread { try { Updater.check(app) } catch (_: Exception) {} finally { Updater.phase = Updater.Phase.IDLE }; ui.post(tick) }.start()
        ui.removeCallbacks(tick); ui.post(tick)
    }

    /** Opens the download link in the browser; the user installs the file themselves. */
    private fun openDownload(info: UpdateInfo) {
        try { Updater.clearNotification(this); startActivity(Updater.downloadIntent(info)) }
        catch (_: Exception) { toast(L("ব্রাউজার খোলা যায়নি", "Couldn't open the browser")) }
        renderUpdate()
    }

    private fun askNotifPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            try { requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 51) } catch (_: Exception) {}
    }

    private fun navRow(c: LinearLayout, icon: String, t: String, sub: String, on: () -> Unit) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(12), dp(2), dp(12))
            background = ripple(); setOnClickListener { on() }
        }
        r.addView(iconTile(icon))
        val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(8), 0) }
        tx.addView(TextView(this).apply { text = t; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f); setTextColor(ink) })
        tx.addView(small(sub))
        r.addView(tx, LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(chevron(), LinearLayout.LayoutParams(dp(18), dp(18)))
        addRow(c, r, inset = 54)
    }

    // =============================================================== dialogs
    /** v3.17: dialogs in the app palette (light or dark frame, card colour, theme accent buttons). */
    private fun dialog(): AlertDialog.Builder = AlertDialog.Builder(this,
        if (pal.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
    private fun AlertDialog.Builder.themed(): AlertDialog {
        val d = show()
        runCatching {
            d.window?.setBackgroundDrawable(android.graphics.drawable.InsetDrawable(Ui.bgStroke(surface, dp(24).toFloat(), line, dp(1)), dp(16)))
            d.findViewById<TextView>(android.R.id.message)?.apply { setTextColor(ink); typeface = tiro }
            val tid = resources.getIdentifier("alertTitle", "id", "android")
            if (tid != 0) d.findViewById<TextView>(tid)?.apply { setTextColor(ink); typeface = tiro }
            for (w in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) d.getButton(w)?.setTextColor(brass)
        }
        return d
    }
    private fun help() {
        dialog().setTitle(L("দ্রুত সাহায্য", "Quick help")).setMessage(luxArrows(L(
            "• টুলবার: পছন্দের সর্বোচ্চ ৬টি টুল বেছে নিন (সেটিংস › «টুলবার»), চেপে ধরে টেনে সাজান, «রিসেট» চাপলে আগের মতো; টুলবারের শেষের ▦ বোতামে সব টুল (ইমোজি, ক্লিপবোর্ড, ভয়েস, অনুবাদ, QR, খুঁজে বদলান …)\n• লেআউট বদলাতে: স্পেসের বাঁয়ের «বাং/EN» কী\n• স্পেস চেপে ধরুন: সব লেআউট, অন্য কিবোর্ড, «কার্সর ও এডিট», প্রাইভেট মোড\n" +
            "• কার্সর সরাতে: স্পেসবারে আঙুল টানুন · শব্দ মুছতে: মুছার কী থেকে বামে টানুন\n• হিসাব: =500*15%  · মুদ্রা: =100 qar  · তারিখ: @today  · শর্টকাট: !salam  · নিজের তথ্য: @email\n" +
            "• এআই রিরাইট: ▦ › «এআই রিরাইট» বা অনুবাদ › «রিরাইট» (ভদ্র, ছোট, ফরমাল, বানান ঠিক …)\n• শব্দের পরে ইমোজি: খুশি, ঈদ, ধন্যবাদ লিখলে বারের শেষে\n" +
            "• ক্লিপবোর্ডে খুঁজুন, পিন দিন, বামে টেনে মুছুন\n• কোনো সাজেশন সরাতে: সেটা চেপে ধরুন\n• ব্যাকআপ: সেটিংস › «ব্যাকআপ ও রিস্টোর» · অফলাইন বাংলা ভয়েস: সেটিংস › «ভয়েস»\n• সব ফিচার: সেটিংস › «কীভাবে ব্যবহার করবেন»",
            "• Toolbar: pick up to 6 tools (Settings › «Toolbar»), hold & drag to order them, «Reset» puts the default back; the ▦ button at the end of the toolbar opens every tool (emoji, clipboard, voice, translate, QR, find & replace …)\n• Switch layout: the «বাং/EN» key left of space\n• Long-press space: layouts, another keyboard, «Cursor & edit», private mode\n" +
            "• Move the cursor: slide on the space bar · Delete a word: swipe left from delete\n• Calculator: =500*15%  · Currency: =100 qar  · Date: @today  · Shortcut: !salam  · Your details: @email\n" +
            "• AI rewrite: ▦ › «AI rewrite» or translate › «Rewrite» (polite, shorter, formal, fix spelling …)\n• Emoji after words: type happy, eid, thanks and it's at the end of the bar\n" +
            "• Clipboard: search, pin, swipe left to delete\n• Remove a suggestion: long-press it\n• Backup: Settings › «Backup & restore» · Offline Bangla voice: Settings › «Voice»\n• Every feature: Settings › «How to use»"))).setPositiveButton(L("ঠিক আছে", "OK"), null).themed()
    }

    private fun confirm(msg: String, yes: () -> Unit) {
        dialog().setMessage(msg).setPositiveButton(L("হ্যাঁ", "Yes")) { _, _ -> yes() }.setNegativeButton(L("বাতিল", "Cancel"), null).themed()
    }

    /** New shortcut, or edit an existing one when oldKey is given. */
    private fun addSnippet(oldKey: String? = null, oldValue: String = "") {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), 0) }
        val k = EditText(this).apply { hint = L("শর্টকাট (যেমন: addr)", "Shortcut (e.g. addr)"); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; isSingleLine = true; setText(oldKey ?: "") }
        val v = EditText(this).apply { hint = L("লেখা (যেমন: আমার পুরো ঠিকানা)", "Text (e.g. my full address)"); minLines = 2; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; setText(oldValue) }
        box.addView(k); box.addView(v)
        for (e in listOf(k, v)) { e.setTextColor(ink); e.setHintTextColor(mut); e.backgroundTintList = ColorStateList.valueOf(brass) }
        val b = dialog().setTitle(if (oldKey == null) L("নতুন শর্টকাট", "New shortcut") else L("শর্টকাট বদলান", "Edit shortcut")).setView(box)
            .setPositiveButton(L("সেভ", "Save")) { _, _ ->
                val key = k.text.toString().trim().removePrefix("!").replace(" ", ""); val value = v.text.toString()
                if (key.isEmpty() || value.isBlank()) { toast(L("শর্টকাট আর লেখা দুটোই দিন", "Give both a shortcut and its text")); return@setPositiveButton }
                val rest = prefs.snippets.filter { it.first != key && it.first != oldKey }
                val idx = prefs.snippets.indexOfFirst { it.first == oldKey }
                prefs.snippets = if (idx >= 0) rest.toMutableList().apply { add(minOf(idx, size), key to value) } else rest + (key to value)
                openSub(entries.first { it.id == "snippets" })
            }.setNegativeButton(L("বাতিল", "Cancel"), null)
        if (oldKey != null) b.setNeutralButton(L("মুছুন", "Delete")) { _, _ -> prefs.snippets = prefs.snippets.filter { it.first != oldKey }; openSub(entries.first { it.id == "snippets" }) }
        b.themed()
    }

    // =============================================================== building blocks
    private fun L(bn: String, en: String) = if (prefs.uiEnglish) en else bn
    @Deprecated("platform API")
    // =============================================================== v4.1 theme creator, shapes, rim
    /** «কালার»: new theme (the colour builder below), import a .matrakitheme file, a theme made from a photo/screenshot. */
    private fun creatorCard(col: LinearLayout) {
        val c = card(col)
        c.addView(title(L("থিম বানান", "Create a theme"), 19f))
        c.addView(small(L("নিজের রঙে নতুন থিম, বন্ধুর পাঠানো থিম ফাইল, বা ছবি/স্ক্রিনশট থেকে থিম", "A new theme in your colours, a theme file from a friend, or a theme from a photo or screenshot")).apply { setPadding(0, dp(2), 0, dp(8)) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun tile(icon: Int, tint: Int, label: String, sub: String?, on: () -> Unit) {
            val w = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setOnClickListener { on() } }
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = GradientDrawable().apply { setColor((tint and 0x00FFFFFF) or 0x14000000); cornerRadius = dp(16).toFloat(); setStroke(dp(1), (tint and 0x00FFFFFF) or 0x99000000.toInt(), dp(6).toFloat(), dp(4).toFloat()) }
            }
            val ic = FrameLayout(this).apply { background = Ui.bgStroke((tint and 0x00FFFFFF) or 0x22000000, dp(22).toFloat(), (tint and 0x00FFFFFF) or 0x88000000.toInt(), dp(1)) }
            ic.addView(ImageView(this).apply { setImageResource(icon); setColorFilter(tint) }, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            box.addView(ic, LinearLayout.LayoutParams(dp(44), dp(44)))
            if (sub != null) box.addView(TextView(this).apply { text = sub; setTextColor(tint); setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f); gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) })
            w.addView(box, LinearLayout.LayoutParams(-1, dp(92)))
            w.addView(TextView(this).apply { text = label; typeface = tiro; setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) })
            row.addView(w, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        }
        tile(R.drawable.lc_plus, 0xFFE0457B.toInt(), L("নতুন থিম", "New theme"), null) {
            if (prefs.theme != "custom") { val b = prefs.baseTheme(this); listOf("bg" to b.bg, "key" to b.key, "text" to b.text, "accent" to b.accent).forEach { (k, v) -> prefs.setCColor(k, v or 0xFF000000.toInt()) }; prefs.setCColor("grad", b.bg2) }
            prefs.theme = "custom"; toast(L("নিচের «নিজের রঙে থিম» থেকে রং বদলান", "Change the colours in «Make your own theme» below")); tab = 1; buildShell()
        }
        tile(R.drawable.lc_file_import, 0xFF1E88E5.toInt(), L("থিম ইমপোর্ট", "Import theme"), ".${ThemeFile.EXT}") {
            try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 46) } catch (_: Exception) { toast(L("ফাইল খোলা যায়নি", "Couldn't open files")) }
        }
        tile(R.drawable.lc_image_plus, 0xFF12A36B.toInt(), L("ছবি/স্ক্রিনশট থিম", "Photo theme"), null) {
            try { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 44) }
            catch (_: Exception) { try { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 44) } catch (_: Exception) { toast(L("গ্যালারি খোলা যায়নি", "Couldn't open gallery")) } }
        }
        c.addView(row)
    }

    /** «কী-গুলোর শেপ» and «পপ-আপ ও সাব-কী শেপ» with live mini previews. */
    private fun shapeCards(col: LinearLayout) {
        val t = prefs.baseTheme(this)
        val c = card(col)
        c.addView(title(L("কী-গুলোর শেপ", "Key shape"), 19f))
        c.addView(small(L("কিবোর্ডের কী-গুলোর ধরন প্রিভিউ দেখে সরাসরি বেছে নিন", "Pick how the keys look from the previews")).apply { setPadding(0, dp(2), 0, dp(8)) })
        val g = GridLayout(this).apply { columnCount = 3 }
        for (id in KeyShape.ids) {
            val sel = prefs.keyShape == id
            val w = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setOnClickListener { prefs.keyShape = id; tab = 1; buildShell() } }
            w.addView(ShapePreviewView(this, t, id, sel, brass), LinearLayout.LayoutParams(-1, dp(84)))
            w.addView(TextView(this).apply { text = (if (sel) "✓ " else "") + L(KeyShape.labels[id].first, KeyShape.labels[id].second); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(if (sel) brass else ink); gravity = Gravity.CENTER; setPadding(0, dp(5), 0, dp(6)) })
            g.addView(w, gridLp())
        }
        c.addView(g)
        val c2 = card(col)
        c2.addView(title(L("পপ-আপ ও সাব-কী শেপ", "Popup & sub-key shape"), 19f))
        c2.addView(small(L("অটো রাখলে কী-শেপ অনুযায়ী চলবে, অথবা আলাদাভাবে শেপ বেছে নিন", "Auto follows the key shape, or pick one of your own")).apply { setPadding(0, dp(2), 0, dp(8)) })
        val g2 = GridLayout(this).apply { columnCount = 2 }
        for (id in PopupShape.ids) {
            val sel = prefs.popupShape == id
            val w = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setOnClickListener { prefs.popupShape = id; tab = 1; buildShell() } }
            w.addView(PopupPreviewView(this, t, id, prefs.keyShape, sel, brass), LinearLayout.LayoutParams(-1, dp(96)))
            val sub = if (id == PopupShape.AUTO) " · " + L(PopupShape.labels[PopupShape.resolve(0, prefs.keyShape)].first, PopupShape.labels[PopupShape.resolve(0, prefs.keyShape)].second) else ""
            w.addView(TextView(this).apply { text = (if (sel) "✓ " else "") + L(PopupShape.labels[id].first, PopupShape.labels[id].second) + sub; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(if (sel) brass else ink); gravity = Gravity.CENTER; setPadding(0, dp(5), 0, dp(6)) })
            g2.addView(w, gridLp())
        }
        c2.addView(g2)
    }

    /** «টুলবার আউটলাইন কানেক্টর»: animated rim on the toolbar's top edge, five styles. */
    private fun rimCard(col: LinearLayout) {
        val c = card(col)
        c.addView(title(L("টুলবার আউটলাইন কানেক্টর", "Toolbar outline rim"), 19f))
        c.addView(small(L("শুধু টুলবারের উপরের বর্ডার জুড়ে অ্যানিমেশন; যেকোনো থিম ও কী-প্রেস ইফেক্টের সাথে চলে। ফোনের অ্যানিমেশন স্কেল বন্ধ থাকলে স্থির থাকে।",
            "An animation along the toolbar's top edge only; works with any theme and key effect. Stays still when the phone's animation scale is off.")).apply { setPadding(0, dp(2), 0, dp(4)) })
        pill(c, L("টুলবার রিম চালু", "Toolbar rim on"), prefs.rimOn) { prefs.rimOn = it; tab = 1; buildShell() }
        val sc = runCatching { Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
        val g = GridLayout(this).apply { columnCount = 3 }
        for (id in RimFx.ids) {
            val sel = prefs.rimOn && prefs.rimStyle == id
            val w = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setOnClickListener { prefs.rimStyle = id; prefs.rimOn = true; tab = 1; buildShell() } }
            w.addView(RimPreviewView(this, id, sel, brass, sc), LinearLayout.LayoutParams(-1, dp(84)))
            val lb = RimFx.labels[id]!!
            w.addView(TextView(this).apply { text = (if (sel) "✓ " else "") + L(lb.first, lb.second); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(if (sel) brass else ink); gravity = Gravity.CENTER; setPadding(0, dp(5), 0, dp(6)); maxLines = 2 })
            g.addView(w, gridLp())
        }
        c.addView(g)
    }

    private fun exportTheme() {
        val name = if (prefs.uiEnglish) Themes.en[prefs.theme] ?: "my-theme" else Themes.all[prefs.theme]?.first ?: "my-theme"
        try { startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, ThemeFile.fileName(name)), 45) }
        catch (_: Exception) { toast(L("ফাইল সেভ করা যায়নি", "Couldn't save the file")) }
    }
    /** The keyboard's current look as a theme file. */
    private fun currentThemeData(): ThemeFile.Data {
        val b = prefs.baseTheme(this)
        val custom = prefs.theme == "custom"
        val img = java.io.File(filesDir, "kb_bg.jpg").takeIf { prefs.bgImage && it.exists() && it.length() in 4..ThemeFile.MAX_IMAGE.toLong() }?.readBytes()
        val name = if (custom) L("আমার থিম", "My theme") else (if (prefs.uiEnglish) Themes.en[prefs.theme] else Themes.all[prefs.theme]?.first) ?: "MatraKi"
        return ThemeFile.Data(name, if (custom || prefs.theme == "auto") null else prefs.theme, b.bg or 0xFF000000.toInt(), b.key or 0xFF000000.toInt(), b.text, b.accent,
            if (custom) prefs.gradient() else b.bg2, prefs.keyShape, prefs.popupShape, prefs.keyAnim, prefs.rimStyle, prefs.rimOn, prefs.rgbLabels,
            prefs.backlight, prefs.keyRadius, prefs.keyBorders, img, prefs.bgDim, prefs.bgFocus, prefs.bgBlur)
    }
    private fun applyThemeFile(d: ThemeFile.Data) {
        if (d.baseId != null) prefs.theme = d.baseId
        else { prefs.setCColor("bg", d.bg); prefs.setCColor("key", d.key); prefs.setCColor("text", d.text); prefs.setCColor("accent", d.accent); prefs.setCColor("grad", d.grad); prefs.theme = "custom" }
        prefs.keyShape = d.keyShape; prefs.popupShape = d.popupShape; prefs.keyAnim = d.keyAnim
        prefs.rimOn = d.rimOn; prefs.rimStyle = d.rim; prefs.rgbLabels = d.rgbLabels; prefs.backlight = d.backlight
        prefs.keyRadius = d.radius; prefs.keyBorders = d.borders
        val img = d.image
        if (img != null) {
            java.io.File(filesDir, "kb_bg.jpg").writeBytes(img)
            prefs.bgImage = true; prefs.bgDim = d.dim; prefs.bgFocus = d.focus; prefs.bgBlur = d.blur; prefs.bgStamp = System.currentTimeMillis()
        }
    }
    /** «ছবি/স্ক্রিনশট থিম»: colours taken from the saved photo (average for keys, the most vivid one for the accent). */
    private fun photoPalette() {
        val f = java.io.File(filesDir, "kb_bg.jpg"); if (!f.exists()) return
        val bmp = android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = 16 }) ?: return
        val small = android.graphics.Bitmap.createScaledBitmap(bmp, 24, 24, true)
        val px = IntArray(24 * 24); small.getPixels(px, 0, 24, 0, 0, 24, 24)
        if (small !== bmp) small.recycle(); bmp.recycle()
        val pal = PhotoPalette.from(px)
        prefs.setCColor("bg", pal[0]); prefs.setCColor("key", pal[1]); prefs.setCColor("text", pal[2]); prefs.setCColor("accent", pal[3]); prefs.setCColor("grad", 0)
    }

    /** Saves a picked photo as the keyboard background (≤ 1600 px, upright) and turns the photo theme on. */
    private fun savePhoto(uri: Uri) {
        // v3.15: decode small (power-of-two sampling, then exact scale to ≤ 1600 px), turn upright from the
        // photo's EXIF orientation, save as JPEG. The keyboard crops it to its own size later.
        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) throw IllegalStateException()
        val sample = CropMath.sampleToFit(opts.outWidth, opts.outHeight, PHOTO_MAX)
        var bmp = contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: throw IllegalStateException()
        val fit = CropMath.fitSize(bmp.width, bmp.height, PHOTO_MAX)
        if (fit[0] != bmp.width || fit[1] != bmp.height) { val sc = android.graphics.Bitmap.createScaledBitmap(bmp, fit[0], fit[1], true); if (sc !== bmp) bmp.recycle(); bmp = sc }
        val deg = runCatching { contentResolver.openInputStream(uri)?.use { CropMath.exifDegrees(android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) } ?: 0 }.getOrDefault(0)
        if (deg != 0) {
            val rot = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(deg.toFloat()) }, true)
            if (rot !== bmp) bmp.recycle(); bmp = rot
        }
        java.io.File(filesDir, "kb_bg.jpg").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, it) }
        bmp.recycle()
        prefs.bgImage = true; prefs.bgStamp = System.currentTimeMillis()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data ?: return
        if (res != RESULT_OK) return
        try {
            when (req) {
                43 -> { savePhoto(uri); toast(L("ছবি থিম চালু হয়েছে", "Photo theme on")); show(1) }
                44 -> { savePhoto(uri); photoPalette(); prefs.theme = "custom"; toast(L("ছবি থেকে থিম বানানো হয়েছে", "Theme made from your photo")); show(1) }
                45 -> {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(ThemeFile.write(currentThemeData()).toByteArray(Charsets.UTF_8)) } ?: throw IllegalStateException()
                    toast(L("থিম ফাইল সেভ হয়েছে", "Theme file saved"))
                }
                46 -> {
                    val txt = contentResolver.openInputStream(uri)?.use { ins ->
                        val b = ins.readBytes(); if (b.size > ThemeFile.MAX_BYTES) throw ThemeFile.Bad("ফাইলটা অনেক বড়", "The file is too big"); String(b, Charsets.UTF_8)
                    } ?: throw IllegalStateException()
                    applyThemeFile(ThemeFile.parse(txt, Themes.all.keys))
                    toast(L("থিম ইমপোর্ট হয়েছে", "Theme imported")); show(1)
                }
                41 -> {
                    MatraKiIME.ai?.saveIfDirty(); MatraKiIME.bn?.saveUser(); MatraKiIME.en?.saveUser(); MatraKiIME.mem?.save()
                    val files = Backup.FILES.mapNotNull { f -> java.io.File(filesDir, f).takeIf { it.exists() }?.let { f to it.readText() } }.toMap()
                    val txt = Backup.export(prefs.sp.all, files, backupKey, Updater.installedName(this), System.currentTimeMillis(), if (backupInfo) InfoStore.load(this) else null)
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(txt.toByteArray(Charsets.UTF_8)) } ?: throw IllegalStateException()
                    toast(L("ব্যাকআপ সেভ হয়েছে", "Backup saved"))
                }
                42 -> {
                    val txt = contentResolver.openInputStream(uri)?.use { ins ->
                        val b = ins.readBytes(); if (b.size > Backup.MAX_BYTES) throw Backup.Bad("ফাইলটা অনেক বড়, এটা মাত্রাকির ব্যাকআপ নয়", "The file is too big to be a MatraKi backup"); String(b, Charsets.UTF_8)
                    } ?: throw IllegalStateException()
                    val d = Backup.parse(txt)
                    dialog().setTitle(L("ব্যাকআপ রিস্টোর", "Restore backup")).setMessage(Backup.summary(d, prefs.uiEnglish) + "\n\n" +
                        L("«মিলিয়ে নিন»: এই ফোনের সেটিংস থাকবে, ফাইলের শব্দ, শর্টকাট আর নতুন সেটিং যোগ হবে।\n«পুরোটা বদলান»: ফাইলের সবকিছু বসবে।", "«Merge»: this phone's settings stay; the file's words, shortcuts and missing settings are added.\n«Replace all»: everything from the file."))
                        .setPositiveButton(L("মিলিয়ে নিন", "Merge")) { _, _ -> applyBackup(d, false) }
                        .setNeutralButton(L("পুরোটা বদলান", "Replace all")) { _, _ -> applyBackup(d, true) }
                        .setNegativeButton(L("বাতিল", "Cancel"), null).themed()
                }
            }
        } catch (e: ThemeFile.Bad) { toast(L(e.bn, e.en))
        } catch (e: Backup.Bad) { toast(L(e.bn, e.en))
        } catch (_: Exception) { toast(L("কিছু একটা ভুল হয়েছে, আবার চেষ্টা করুন", "Something went wrong, try again")) }
        catch (_: OutOfMemoryError) { toast(L("ছবিটা খুব বড়, অন্য ছবি দিন", "That picture is too big, try another")) }
    }

    /** v3.21: writes a checked backup (merge keeps this phone's settings, replace takes everything from the file). */
    private fun applyBackup(d: Backup.Data, replace: Boolean) {
        try {
            val curFiles = Backup.FILES.mapNotNull { f -> java.io.File(filesDir, f).takeIf { it.exists() }?.let { f to it.readText() } }.toMap()
            val plan = Backup.plan(prefs.sp.all, curFiles, d, replace)
            var ok = true
            // files first; replace also deletes learned files the backup does not have, so nothing from this
            // phone survives a «পুরোটা বদলান» (an old backup without the seen files clears recency too)
            for ((n, c) in plan.files) if (n in Backup.FILES) WordDict.writeAtomic(java.io.File(filesDir, n), c)
            if (replace) for (n in Backup.FILES) if (n !in plan.files) java.io.File(filesDir, n).delete()
            // reload the in-memory copies now, before any pending debounced save can write stale learning back
            // over the restored files (the reloads also clear the dirty flags those saves check)
            MatraKiIME.bn?.reloadUser(); MatraKiIME.en?.reloadUser(); MatraKiIME.mem?.reload(); MatraKiIME.ai?.reloadPersonal()
            val ed = prefs.sp.edit()
            if (plan.removeOthers) for (k in prefs.sp.all.keys) if (!Backup.keepOnReplace(k) && k !in plan.prefs) ed.remove(k)
            for ((k, v) in plan.prefs) when (v) {
                is Boolean -> ed.putBoolean(k, v); is Int -> ed.putInt(k, v); is Long -> ed.putLong(k, v); is Float -> ed.putFloat(k, v)
                is String -> ed.putString(k, v); is Set<*> -> ed.putStringSet(k, v.filterIsInstance<String>().toSet())
            }
            if (!ed.commit()) ok = false // flushed to disk before success is reported
            // v4.2 «আমার তথ্য» from the file; replace takes the file's list exactly (none saved = cleared here)
            InfoStore.reset()
            val cur = InfoStore.load(this)
            if ((replace || d.info.isNotEmpty()) && !InfoStore.save(this, Backup.mergeInfo(cur, d.info, replace), force = replace)) ok = false
            prefs.dictStamp = System.currentTimeMillis(); prefs.aiStamp = System.currentTimeMillis()
            toast(when {
                !ok -> L("রিস্টোর আংশিক হয়েছে, আবার চেষ্টা করুন", "Restore only partly worked; try again")
                replace -> L("রিস্টোর হয়েছে (পুরোটা)", "Restored (replaced)")
                else -> L("রিস্টোর হয়েছে (মিলিয়ে)", "Restored (merged)")
            }); buildShell()
        } catch (_: Exception) { toast(L("রিস্টোর করা যায়নি", "Couldn't restore")) }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun scrollCol(): Pair<ScrollView, LinearLayout> {
        val sv = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(32)); clipToPadding = false; clipChildren = false }
        sv.addView(col); return sv to col
    }

    // ---- v3.17 lux building blocks
    private fun goldBg(radius: Float) = GradientDrawable(GradientDrawable.Orientation.TL_BR, gold).apply { cornerRadius = radius; setStroke(dp(1), if (pal.dark) 0x22FFFFFF else 0x40FFFFFF) }
    private fun goldHair() = View(this).apply { background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(gold[2], gold[1], gold[1] and 0x00FFFFFF)).apply { cornerRadius = dp(1).toFloat() } }
    /** Warm, soft elevation shadows on light pages (Android 9+). */
    private fun shadowTint(v: View) {
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            v.outlineSpotShadowColor = if (pal.dark) 0xFF000000.toInt() else 0xFF7A5A22.toInt()
            v.outlineAmbientShadowColor = if (pal.dark) 0xFF000000.toInt() else 0xFFB49A6A.toInt()
        }
    }
    private fun ripple() = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf((brass and 0x00FFFFFF) or 0x22000000), null, Ui.bg(0xFFFFFFFF.toInt(), dp(14).toFloat()))
    private fun chevron() = LuxIconView(this, "chev", mut, weight = 2f)

    /** Big page header: 30 sp title, muted line, short gold hairline (design 11). */
    private fun pageHeader(col: LinearLayout, t: String, sub: String?) {
        col.addView(TextView(this).apply { text = t; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f); setTextColor(ink); setPadding(dp(4), dp(8), dp(4), 0) })
        if (sub != null) col.addView(small(sub).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setPadding(dp(4), dp(4), dp(4), 0) })
        col.addView(goldHair(), LinearLayout.LayoutParams(dp(48), dp(2)).apply { setMargins(dp(4), dp(14), 0, dp(20)) })
    }

    /** Small gold label above a group of cards. */
    private fun groupLabel(col: LinearLayout, t: String): TextView = TextView(this).apply {
        text = t; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); setTextColor(brass); letterSpacing = 0.03f
        setPadding(dp(6), dp(8), 0, dp(8))
    }.also { col.addView(it) }

    /** Adds a row to a card, with an inset hairline between it and the row before. */
    private fun addRow(c: LinearLayout, row: View, inset: Int = 0) {
        val last = if (c.childCount > 0) c.getChildAt(c.childCount - 1) else null
        if (last != null && last.tag == "row") c.addView(View(this).apply { tag = "div"; setBackgroundColor(line) }, LinearLayout.LayoutParams(-1, maxOf(1, dp(1) / 2 + 1)).apply { leftMargin = dp(inset) })
        row.tag = "row"; c.addView(row)
    }

    private fun card(parent: LinearLayout, pad: Int = 20): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(surface, if (pal.dark) surface else AppTheme.mix(surface, page, 0.22f))).apply { cornerRadius = dp(20).toFloat(); setStroke(dp(1), line) }
            elevation = dp(2).toFloat(); shadowTint(this)
            setPadding(dp(pad), dp(if (pad < 12) pad else 16), dp(pad), dp(if (pad < 12) pad else 16))
        }
        parent.addView(c, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16); leftMargin = dp(2); rightMargin = dp(2) }); return c
    }

    private fun title(t: String, size: Float) = TextView(this).apply { text = luxArrows(t); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(ink) }
    private fun small(t: String) = TextView(this).apply { text = luxArrows(t); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setTextColor(mut); setLineSpacing(0f, 1.18f) }

    private fun iconBtn(icon: String, on: () -> Unit) = FrameLayout(this).apply {
        setOnClickListener { on() }
        val out = TypedValue(); theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true); if (out.resourceId != 0) setBackgroundResource(out.resourceId)
        addView(LuxIconView(this@SettingsActivity, icon, ink, weight = 1.9f), FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
    }

    private fun pill(c: LinearLayout, label: String, v: Boolean, sub: String? = null, on: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(12), 0, dp(12)) }
        val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, dp(16), 0) }
        tx.addView(TextView(this).apply { text = luxArrows(label); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f); setTextColor(ink) })
        if (sub != null) tx.addView(small(sub).apply { setPadding(0, dp(2), 0, 0) })
        row.addView(tx, LinearLayout.LayoutParams(0, -2, 1f))
        val sw = LuxSwitch(this, v, gold, pal.switchOff, pal.thumbOff, line) { on(it) }
        sw.contentDescription = label
        row.addView(sw)
        row.setOnClickListener { sw.toggle() }
        addRow(c, row)
    }

    private fun primary(t: String, on: () -> Unit) = TextView(this).apply {
        text = t; gravity = Gravity.CENTER; setTextColor(onGold); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f); typeface = tiro
        background = goldBg(dp(26).toFloat()); setPadding(dp(16), dp(14), dp(16), dp(14)); setOnClickListener { on() }
        elevation = dp(3).toFloat(); shadowTint(this)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
    }

    private fun secondary(t: String, on: () -> Unit) = TextView(this).apply {
        text = t; gravity = Gravity.CENTER; setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); typeface = tiro
        background = Ui.bgStroke(surface, dp(26).toFloat(), AppTheme.mix(line, brass, 0.25f), dp(1)); setPadding(dp(16), dp(13), dp(16), dp(13)); setOnClickListener { on() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
    }

    /** Destructive action (clear, reset, remove): red text on a red-tinted hairline. */
    private fun danger(t: String, on: () -> Unit) = secondary(t, on).apply {
        setTextColor(errC); background = Ui.bgStroke(surface, dp(26).toFloat(), AppTheme.mix(surface, errC, 0.45f), dp(1))
    }

    private fun shortcutRow(k: String, v: String) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(7), 0, dp(7))
        addView(TextView(this@SettingsActivity).apply {
            text = k; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setTextColor(brass); typeface = Typeface.MONOSPACE
            background = Ui.bgStroke(soft, dp(8).toFloat(), AppTheme.mix(soft, brass, 0.2f), dp(1)); setPadding(dp(8), dp(4), dp(8), dp(4))
        })
        addView(TextView(this@SettingsActivity).apply {
            text = luxArrows(v.replace('\n', ' ')); typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f); setTextColor(ink); maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(12), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
    }

    /** Opens a link reliably: browser/app chooser, Facebook app fallback, else copies the link. */
    private fun openLink(u: String) {
        val uri = Uri.parse(u)
        val tries = mutableListOf(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        if (u.contains("facebook.com")) tries.add(0, Intent(Intent.ACTION_VIEW, Uri.parse("fb://facewebmodal/f?href=$u")))
        for (it in tries) {
            try { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(it); return } catch (_: Exception) {}
        }
        try { startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, uri), u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) {}
        (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("link", u))
        toast(L("লিংক কপি হয়েছে, ব্রাউজারে পেস্ট করুন", "Link copied, paste it in your browser"))
    }

    private fun linkRow(c: LinearLayout, icon: Int, tint: Int, t: String, sub: String, url: String) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(2), dp(12), dp(2), dp(12))
            isClickable = true; isFocusable = true; background = ripple()
            setOnClickListener { openLink(url) }
        }
        r.addView(ImageView(this).apply { setImageResource(icon); setColorFilter(tint); background = Ui.bgStroke(AppTheme.mix(surface, tint, 0.1f), dp(12).toFloat(), line, dp(1)); setPadding(dp(10), dp(10), dp(10), dp(10)) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        val tx = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(8), 0) }
        tx.addView(TextView(this).apply { text = t; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f); setTextColor(ink) })
        tx.addView(TextView(this).apply { text = sub; setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f); setTextColor(mut); isSingleLine = true; ellipsize = android.text.TextUtils.TruncateAt.END })
        r.addView(tx, LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(LuxIconView(this, "link", mut, weight = 1.9f), LinearLayout.LayoutParams(dp(18), dp(18)))
        addRow(c, r, inset = 54)
    }

    private fun infoRow(c: LinearLayout, k: String, v: String) {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, dp(10)) }
        r.addView(small(k).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f) }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(14) })
        r.addView(TextView(this).apply { text = luxArrows(v); typeface = tiro; gravity = Gravity.END; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f); setTextColor(ink) }, LinearLayout.LayoutParams(0, -2, 1f))
        addRow(c, r)
    }

    /** Label on the left, current value in gold on the right (sliders). */
    private fun valueRow(c: LinearLayout, t: String, v: String): TextView {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(14), 0, dp(2)) }
        row.addView(TextView(this).apply { text = t; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f); setTextColor(ink) }, LinearLayout.LayoutParams(0, -2, 1f))
        val vt = TextView(this).apply {
            text = v; typeface = tiro; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f); setTextColor(brass)
            background = Ui.bgStroke(soft, dp(12).toFloat(), AppTheme.mix(soft, brass, 0.18f), dp(1)); setPadding(dp(10), dp(3), dp(10), dp(4))
        }
        row.addView(vt); c.addView(row); return vt
    }

    /** v3.14 key-gap control: value in tenths of a dp, 0..[max], slider in 0.2 dp steps plus − / + buttons. */
    private fun gapControl(c: LinearLayout, t: String, max: Int, v0: Int, on: (Int) -> Unit) {
        fun fmt(v: Int) = "${"%.1f".format(java.util.Locale.US, v / 10f)} dp" + if (v == 0) L(" (ফাঁক নেই)", " (no gap)") else ""
        val lbl = valueRow(c, t, fmt(v0))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, 0) }
        var cur = v0.coerceIn(0, max)
        lateinit var bar: LuxSlider
        fun set(v: Int, fromBar: Boolean) {
            val nv = v.coerceIn(0, max); if (nv == cur && fromBar) return
            cur = nv; lbl.text = fmt(nv); on(nv)
            if (!fromBar) bar.set((nv + 1) / 2, false)
        }
        bar = LuxSlider(this, gold, pal.switchOff, pal.thumbOff, max / 2, (cur + 1) / 2) { p, user -> if (user) set(p * 2, true) }
        bar.contentDescription = t
        fun step(minus: Boolean, d: Int) = FrameLayout(this).apply {
            background = Ui.bgStroke(surface, dp(19).toFloat(), line, dp(1)); contentDescription = if (minus) "−" else "+"
            setOnClickListener { set(cur + d, false) }
            addView(object : View(this@SettingsActivity) {
                val pn = AndroidLuxPen(this@SettingsActivity, null)
                override fun onDraw(cv: android.graphics.Canvas) {
                    pn.c = cv; val w = width.toFloat(); val h = height.toFloat(); val s = dp(6).toFloat(); val sw = dp(2).toFloat()
                    pn.line(w / 2 - s, h / 2, w / 2 + s, h / 2, sw, brass); if (!minus) pn.line(w / 2, h / 2 - s, w / 2, h / 2 + s, sw, brass); pn.c = null
                }
            }, FrameLayout.LayoutParams(-1, -1))
        }
        row.addView(step(true, -5), LinearLayout.LayoutParams(dp(38), dp(38)))
        row.addView(bar, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(8); rightMargin = dp(8) })
        row.addView(step(false, 5), LinearLayout.LayoutParams(dp(38), dp(38)))
        c.addView(row)
    }

    /**
     * v3.21 keyboard height 80–130 % with a live drawn preview (the open keyboard follows too), and the split keyboard
     * switch for wide screens. The keys themselves look the same at every height.
     */
    private fun heightControl(c: LinearLayout) {
        val prev = HeightPreview(this, prefs.themeObj(this), prefs.uiEnglish).apply { pct = prefs.heightPct; split = prefs.splitKeys && resources.configuration.screenWidthDp >= SplitLayout.MIN_DP }
        slider(c, L("কিবোর্ডের উচ্চতা", "Keyboard height"), 80, 130, prefs.heightPct, "%") { prefs.heightPct = it; prev.pct = it }
        c.addView(prev, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(4) })
        val wide = resources.configuration.screenWidthDp >= SplitLayout.MIN_DP
        pill(c, L("চওড়া স্ক্রিনে ভাগ করা কিবোর্ড", "Split keyboard on wide screens"), prefs.splitKeys,
            L("ট্যাবলেটে বা ফোন আড়াআড়ি রাখলে (চওড়া ৬০০ dp বা বেশি) কিবোর্ড দুই ভাগ হয়ে দুই পাশে যায়, দুই বুড়ো আঙুলে লেখা সহজ।" + (if (wide) " এখন এই স্ক্রিনে চালু হবে।" else " এই স্ক্রিন এখন সরু, তাই এখানে পুরো কিবোর্ডই থাকবে।"),
              "On tablets or a phone held sideways (600 dp or wider) the keyboard splits into two halves for thumb typing." + (if (wide) " It applies on this screen now." else " This screen is narrow now, so the keyboard stays whole here."))) {
            prefs.splitKeys = it; prev.split = it && wide
        }
    }

    private fun slider(c: LinearLayout, t: String, min: Int, max: Int, v: Int, unit: String, on: (Int) -> Unit) {
        val lbl = valueRow(c, t, "$v$unit")
        c.addView(LuxSlider(this, gold, pal.switchOff, pal.thumbOff, max - min, v - min) { p, _ -> lbl.text = "${p + min}$unit"; on(p + min) }.apply { contentDescription = t })
    }
}

/** Round developer photo with a brass gradient ring and soft glow. */
class DevAvatar(ctx: android.content.Context, private val accent: Int, private val bgc: Int) : View(ctx) {
    private val bmp = android.graphics.BitmapFactory.decodeResource(ctx.resources, R.drawable.dev_photo)
    private val photo = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    private val ring = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
    private val glow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val gap = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = bgc }
    override fun onDraw(c: android.graphics.Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f; val cy = height / 2f; val r = minOf(width, height) / 2f
        glow.shader = android.graphics.RadialGradient(cx, cy, r, intArrayOf((accent and 0x00FFFFFF) or 0x55000000, (accent and 0x00FFFFFF)), floatArrayOf(0.7f, 1f), android.graphics.Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, glow)
        val ringR = r - 6 * d
        ring.strokeWidth = 3f * d
        ring.shader = android.graphics.SweepGradient(cx, cy, intArrayOf(0xFFE8D29A.toInt(), accent, 0xFF8A6A2F.toInt(), accent, 0xFFE8D29A.toInt()), null)
        c.drawCircle(cx, cy, ringR, ring)
        c.drawCircle(cx, cy, ringR - 1.5f * d, gap)
        val pr = ringR - 4.5f * d
        val s = (2 * pr) / minOf(bmp.width, bmp.height)
        val m = android.graphics.Matrix().apply { setScale(s, s); postTranslate(cx - bmp.width * s / 2, cy - bmp.height * s / 2) }
        photo.shader = android.graphics.BitmapShader(bmp, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
        c.drawCircle(cx, cy, pr, photo)
    }
}
