package com.sojib.matraki

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.inputmethod.EditorInfo
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * v4.0 screenshots of the real views (Robolectric native graphics), written to build/screens/. Runs only when
 * MATRAKI_SHOTS=1 (CI's screenshot step), so the normal unit-test run stays fast and independent of it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    private val out = File("build/screens").apply { mkdirs() }

    private fun shot(v: View, w: Int, name: String, h: Int = 0) {
        val ws = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val hs = if (h > 0) View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY) else View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        v.measure(ws, hs); v.layout(0, 0, v.measuredWidth, v.measuredHeight)
        val b = Bitmap.createBitmap(v.measuredWidth.coerceAtLeast(1), v.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun keyboard(theme: String, name: String) {
        val ctx = RuntimeEnvironment.getApplication()
        Prefs(ctx).theme = theme
        val ime = Robolectric.buildService(MatraKiIME::class.java).create().get()
        val v = ime.onCreateInputView()
        ime.setInputView(v)
        ime.onStartInputView(EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT; packageName = "com.example" }, false)
        val f = MatraKiIME::class.java.getDeclaredField("bar").apply { isAccessible = true }
        (f.get(ime) as CandidateBar).showCandidates(listOf("যাবো", "যাচ্ছি", "যেতে"), 0)
        shot(v, 1080, name)
    }

    /** v4.1: a failing shot leaves its stack trace next to the pictures (the CI step keeps only build/screens/). */
    private inline fun logged(name: String, body: () -> Unit) {
        try { body() } catch (t: Throwable) { File(out, "error-$name.txt").writeText(t.stackTraceToString()); throw t }
    }

    @Test fun keyboards() {
        assumeTrue(System.getenv("MATRAKI_SHOTS") == "1")
        logged("keyboards") {
            keyboard("m4_light", "v40-keyboard-light")
            keyboard("m4_dark", "v40-keyboard-dark")
        }
    }

    /** v4.1: key shapes, toolbar rim, RGB letters, the all-tools panel and the new Themes / Toolbar pages. */
    @Test fun v41() { assumeTrue(System.getenv("MATRAKI_SHOTS") == "1"); logged("v41") { v41Shots() } }
    private fun v41Shots() {
        val ctx = RuntimeEnvironment.getApplication()
        val p = Prefs(ctx)
        fun kb(theme: String, shape: Int, name: String, rim: Int = RimFx.OFF, rgb: Boolean = false, popup: Int = PopupShape.AUTO) {
            p.theme = theme; p.keyShape = shape; p.rimOn = rim != RimFx.OFF; p.rimStyle = if (rim == RimFx.OFF) RimFx.AURORA else rim; p.rgbLabels = rgb; p.popupShape = popup
            keyboard(theme, name)
        }
        kb("c_typewriter", KeyShape.TYPEWRITER, "v41-keyboard-typewriter", RimFx.AURORA)
        kb("m4_dark", KeyShape.KEYCAP, "v41-keyboard-keycap-dark", RimFx.LAVA, rgb = true)
        kb("c_pixel", KeyShape.PIXEL, "v41-keyboard-pixel", RimFx.SNOW)
        kb("c_cyber", KeyShape.CYBER, "v41-keyboard-cyber", RimFx.DESK)
        kb("m4_light", KeyShape.PILL, "v41-keyboard-pill", RimFx.LIQUID)
        kb("c_pink", KeyShape.SOFT3D, "v41-keyboard-soft3d")
        // the all-tools panel inside the keyboard
        p.theme = "m4_light"; p.keyShape = KeyShape.NORMAL; p.rimOn = false; p.rgbLabels = false
        val ime = Robolectric.buildService(MatraKiIME::class.java).create().get()
        val v = ime.onCreateInputView(); ime.setInputView(v)
        ime.onStartInputView(EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT; packageName = "com.example" }, false)
        shot(v, 1080, "v41-keyboard-toolbar")
        MatraKiIME::class.java.getDeclaredMethod("openTools").apply { isAccessible = true }.invoke(ime)
        shot(v, 1080, "v41-tools-panel")
        // Settings › Themes (whole page) and Settings › Toolbar
        p.introSeen = true; p.appLook = "light"; p.theme = "c_typewriter"; p.keyShape = KeyShape.TYPEWRITER; p.rimOn = true
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val show = SettingsActivity::class.java.getDeclaredMethod("show", Int::class.javaPrimitiveType).apply { isAccessible = true }
        show.invoke(a, 1)
        val body = SettingsActivity::class.java.getDeclaredField("body").apply { isAccessible = true }.get(a) as android.widget.FrameLayout
        val page = (body.getChildAt(0) as android.widget.ScrollView).getChildAt(0)
        shot(page, 1080, "v41-settings-themes")
        show.invoke(a, 2)
        val entries = SettingsActivity::class.java.getDeclaredField("entries").apply { isAccessible = true }.get(a) as List<*>
        val e = entries.first { it.toString().contains("id=toolbar") }
        SettingsActivity::class.java.declaredMethods.first { it.name == "openSub" }.apply { isAccessible = true }.invoke(a, e)
        shot(a.window.decorView, 1080, "v41-settings-toolbar", 2340)
    }

    /** v4.2: Themes tab (categories, search), key-shape picker, «আমার তথ্য» page and tool, an info chip in the bar, new shapes. */
    @Test fun v42() { assumeTrue(System.getenv("MATRAKI_SHOTS") == "1"); logged("v42") { v42Shots() } }
    private fun v42Shots() {
        val ctx = RuntimeEnvironment.getApplication()
        InfoStore.keyOverride = javax.crypto.KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(); InfoStore.reset()
        InfoStore.save(ctx, listOf(InfoEntry("n1", InfoType.NAME, "", "Md Sojib Hossain"), InfoEntry("n2", InfoType.NAME, "বাড়ি", "মোঃ সজীব হোসেন"),
            InfoEntry("p1", InfoType.PHONE, "কাতার", "+880 1700-000000"), InfoEntry("e1", InfoType.EMAIL, "", "sojib@example.com"),
            InfoEntry("e2", InfoType.EMAIL, "অফিস", "sojib.office@example.com"), InfoEntry("a1", InfoType.ADDR, "বাসা", "Ezdan Village 29, Al Wukair, Al Wakrah")))
        val p = Prefs(ctx)
        p.introSeen = true; p.appLook = "light"; p.theme = "rose"; p.keyShape = KeyShape.SQUIRCLE; p.rimOn = false; p.rgbLabels = false
        p.themeFavs = listOf("m4_dark", "aurora", "c_pixel"); p.themeRecent = listOf("rose", "m4_light", "ocean")
        val show = SettingsActivity::class.java.getDeclaredMethod("show", Int::class.javaPrimitiveType).apply { isAccessible = true }
        fun themesPage(cat: String, q: String, name: String): android.widget.LinearLayout {
            p.themeCat = cat
            val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
            SettingsActivity::class.java.getDeclaredField("themeQuery").apply { isAccessible = true }.set(a, q)
            show.invoke(a, 1)
            val body = SettingsActivity::class.java.getDeclaredField("body").apply { isAccessible = true }.get(a) as android.widget.FrameLayout
            val page = (body.getChildAt(0) as android.widget.ScrollView).getChildAt(0) as android.widget.LinearLayout
            shot(page, 1080, name)
            return page
        }
        val page = themesPage(ThemeCats.ALL, "", "v42-settings-themes")
        themesPage(ThemeCats.DARK, "", "v42-settings-themes-dark")
        themesPage(ThemeCats.ALL, "eid", "v42-settings-themes-search")
        // the key-shape picker card on its own
        for (i in 0 until page.childCount) {
            val c = page.getChildAt(i) as? android.widget.LinearLayout ?: continue
            val t = (c.getChildAt(0) as? android.widget.TextView)?.text?.toString() ?: continue
            if (t == "কী-গুলোর শেপ") { shot(c, 1040, "v42-keyshape-picker"); break }
        }
        // Settings › «আমার তথ্য»
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        show.invoke(a, 2)
        val entries = SettingsActivity::class.java.getDeclaredField("entries").apply { isAccessible = true }.get(a) as List<*>
        SettingsActivity::class.java.declaredMethods.first { it.name == "openSub" }.apply { isAccessible = true }.invoke(a, entries.first { it.toString().contains("id=myinfo,") })
        shot(a.window.decorView, 1080, "v42-settings-myinfo", 2340)
        // the keyboard with an info chip in the bar, the «আমার তথ্য» tool, and new shapes
        p.theme = "m4_light"; p.keyShape = KeyShape.NORMAL; p.mode = "ENGLISH"; p.startMode = "LAST"
        fun kbIn(type: Int): Pair<MatraKiIME, View> {
            val act = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
            val et = android.widget.EditText(act).apply { inputType = type }; act.setContentView(et)
            val info = EditorInfo().apply { inputType = type; packageName = "com.example" }
            val ic = et.onCreateInputConnection(EditorInfo().apply { inputType = type })
            val ime = Robolectric.buildService(MatraKiIME::class.java).create().get()
            val v = ime.onCreateInputView(); ime.setInputView(v)
            for ((n, value) in listOf("mStartedInputConnection" to ic, "mInputEditorInfo" to info))
                android.inputmethodservice.InputMethodService::class.java.getDeclaredField(n).apply { isAccessible = true }.set(ime, value)
            ime.onStartInputView(info, false)
            return ime to v
        }
        val flush = MatraKiIME::class.java.getDeclaredMethod("flushSugg").apply { isAccessible = true }
        val (ime, v) = kbIn(android.text.InputType.TYPE_CLASS_TEXT)
        for (ch in "Hi Md So") { ime.onText(ch.toString()); flush.invoke(ime) }
        shot(v, 1080, "v42-candidate-info-chip")
        val (ime2, v2) = kbIn(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        shot(v2, 1080, "v42-candidate-email-field")
        for (ch in "abc@g") { ime2.onText(ch.toString()) }
        shot(v2, 1080, "v42-candidate-email-domain")
        MatraKiIME::class.java.getDeclaredMethod("onTool", String::class.java).apply { isAccessible = true }.invoke(ime, "myinfo")
        shot(v, 1080, "v42-myinfo-tool")
        for ((shape, theme) in listOf(KeyShape.SQUIRCLE to "m4_light", KeyShape.HEXAGON to "m4_dark", KeyShape.BUBBLE to "c_pink", KeyShape.NEUMORPH to "m4_light",
                KeyShape.OUTLINE to "m4_dark", KeyShape.GLASS to "aurora", KeyShape.FLAT to "snow", KeyShape.OCTAGON to "graphite", KeyShape.MECH to "c_choco")) {
            p.keyShape = shape; keyboard(theme, "v42-keyboard-" + KeyShape.labels[shape].second.lowercase().replace(Regex("[^a-z0-9]+"), "-"))
        }
        p.keyShape = KeyShape.NORMAL
    }

    /** v4.1.1: the redesigned intro, every slide, light and dark (voice button on; slide 3 with it off). */
    @Test fun intro() { assumeTrue(System.getenv("MATRAKI_SHOTS") == "1"); logged("intro") { introShots() } }
    private fun introShots() {
        val ctx = RuntimeEnvironment.getApplication()
        val tiro = Ui.bnFont(ctx, "tiro")
        for ((look, pal) in listOf("light" to AppTheme.modernLight, "dark" to AppTheme.modernDark)) for (i in 0 until LuxIntro.slides.size) {
            Prefs(ctx).voiceGuide = i != 2
            val v = IntroView(ctx, tiro, false, {}, {}, pal = pal)
            v.showSlide(i)
            shot(v, 1080, "v411-intro-$look-${i + 1}", 2340)
        }
        Prefs(ctx).voiceGuide = true
        // Settings › ভয়েস with the «ভয়েস গাইড» switch
        val p = Prefs(ctx); p.introSeen = true; p.appLook = "light"
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        SettingsActivity::class.java.getDeclaredMethod("show", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(a, 2)
        val entries = SettingsActivity::class.java.getDeclaredField("entries").apply { isAccessible = true }.get(a) as List<*>
        val e = entries.first { it.toString().contains("id=voice,") }
        SettingsActivity::class.java.declaredMethods.first { it.name == "openSub" }.apply { isAccessible = true }.invoke(a, e)
        shot(a.window.decorView, 1080, "v411-settings-voice", 2340)
    }

    @Test fun settingsWithUpdate() {
        assumeTrue(System.getenv("MATRAKI_SHOTS") == "1")
        val ctx = RuntimeEnvironment.getApplication()
        val p = Prefs(ctx)
        p.introSeen = true
        p.updFeed = """{"versionCode": 99, "versionName": "4.1", "apkUrl": "https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/tag/android-v4.1",
            "apkDirect": "https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/android-v4.1/MatraKi-Keyboard-v4.1.apk",
            "certSha256": "${BuildConfig.UPDATE_CERT_SHA256}", "resignedAfter": 37, "minSdk": 24, "date": "2027-01-10",
            "notes_bn": "দ্রুত সাজেশন ও বাগ ফিক্স", "notes_en": "Faster suggestions and bug fixes", "sha256": "${"a".repeat(64)}", "size": 13000000}"""
        for (look in listOf("light", "dark")) {
            p.appLook = look
            val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
            val show = SettingsActivity::class.java.getDeclaredMethod("show", Int::class.javaPrimitiveType).apply { isAccessible = true }
            show.invoke(a, 2)
            shot(a.window.decorView, 1080, "v40-settings-$look", 2340)
        }
    }

    /** v4.3: the clipboard panel under light, dark, classic, photo, gradient and custom themes (all colours from the theme). */
    @Test fun v43() { assumeTrue(System.getenv("MATRAKI_SHOTS") == "1"); logged("v43") { v43Shots() } }
    private fun v43Shots() {
        val ctx = RuntimeEnvironment.getApplication()
        val p = Prefs(ctx)
        p.uiEnglish = false; p.clipExpireH = 0; p.clipHideSensitive = true
        p.clips = emptyList(); p.pins = emptyList()
        for (t in listOf("আমার নতুন ঠিকানা: Ezdan Village 29, Al Wakrah", "https://sojib.is-a.dev/MatraKi-Keyboard/", "Your MatraKi code is 482913",
            "+880 1700-000000", "sojib@example.com", "কাল সকাল ৯টায় অফিসে মিটিং, ফাইলগুলো সঙ্গে আনবেন")) p.addClip(t)
        p.pins = listOf("https://sojib.is-a.dev/MatraKi-Keyboard/")
        fun a(c: Int, al: Int) = (c and 0x00FFFFFF) or (al shl 24)
        fun photo(b: Theme) = Theme(0, a(b.key, 0xB8), a(b.keyPressed, 0xE0), a(b.special, 0xC8), b.text, b.hint, b.accent, b.accentText, a(b.strip, 0x8C), 0, a(b.border, 0x99), b.dark)
        val themes = linkedMapOf<String, Theme>()
        for (id in listOf("m4_light", "m4_dark", "onyx", "paper", "c_typewriter", "c_pink", "c_cyber", "c_rgb", "c_frost", "c_matcha"))
            Themes.all[id]?.let { themes[id] = Themes.overlay(it.second) }
        themes["photo-light"] = photo(Themes.m4Light); themes["photo-dark"] = photo(Themes.m4Dark)
        themes["custom-pastel"] = Themes.custom(0xFFF6E7F0.toInt(), 0xFFFFFFFF.toInt(), 0xFFF2F2F2.toInt(), 0xFFFFC0CB.toInt()) // poor text colour on purpose
        themes["custom-gradient"] = Themes.overlay(Themes.custom(0xFF3A1C71.toInt(), 0xFFD76D77.toInt(), 0xFFFFAF7B.toInt(), 0xFFFFFFFF.toInt()))
        val h = (300 * ctx.resources.displayMetrics.density).toInt()
        val report = StringBuilder()
        for ((name, th) in themes) {
            val v = ClipPanel(ctx, th, h, p, {}, {}, {})
            shot(v, 1080, "v43-clipboard-$name", h)
            val pal = ClipPal.of(th)
            report.append(name).append(": ").append(ClipPal.pairs(pal).joinToString { (w, f, b) -> "$w %.1f".format(AppTheme.contrast(f, b)) }).append('\n')
        }
        // picking several (paste together / merge)
        val v = ClipPanel(ctx, Themes.m4Light, h, p, {}, {}, {})
        v.act("select"); v.act("card:1"); v.act("card:2")
        shot(v, 1080, "v43-clipboard-select", h)
        File(out, "v43-clipboard-contrast.txt").writeText(report.toString())
    }

    /** v4.5: the five shapla themes (with the key shape each brings) and frames of the toolbar logo loop. */
    @Test fun v45() { assumeTrue(System.getenv("MATRAKI_SHOTS") == "1"); logged("v45") { v45Shots() } }
    private fun v45Shots() {
        val ctx = RuntimeEnvironment.getApplication()
        val p = Prefs(ctx)
        p.rimOn = false; p.rgbLabels = false; p.logoAnim = true
        for (id in Themes.groups.first { it.id == "shapla" }.ids) {
            p.keyShape = Themes.shaplaLook[id] ?: KeyShape.NORMAL
            keyboard(id, "v45-keyboard-$id")
        }
        p.keyShape = KeyShape.NORMAL
        val atlas = ctx.assets.open("splash/matraki_toolbar.png").use { android.graphics.BitmapFactory.decodeStream(it) }
        val v = ToolbarLogoView(ctx)
        val cell = 132; val times = listOf(0L, 700L, 820L, 1000L, 1300L, 1600L, 1900L, 2150L, 2400L, 2700L, 3000L, 3300L, 3600L, 3900L)
        val sheet = Bitmap.createBitmap(cell * 7, cell * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet); c.drawColor(0xFFF8F0F1.toInt())
        times.forEachIndexed { i, ms -> v.paintFrame(c, atlas, ms, (i % 7) * cell + 16f, (i / 7) * cell + 16f, cell - 32, cell - 32) }
        File(out, "v45-toolbar-logo-frames.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // the splash atlas (v4.5: shadows at 1/4) through the same painter: icon at 6 moments + the final texts
        val sa = ctx.assets.open("splash/matraki_splash.png").use { android.graphics.BitmapFactory.decodeStream(it) }
        val lp = LogoPainter(SplashAtlas.ROWS).apply { bmp = sa }
        val sp = Bitmap.createBitmap(6 * 300, 380, Bitmap.Config.ARGB_8888); val sc = Canvas(sp); sc.drawColor(SplashView.BG)
        listOf(0.5f, 1.0f, 1.5f, 2.0f, 2.6f, 4.5f).forEachIndexed { i, t ->
            sc.save(); sc.translate(i * 300f + 30f, 20f); sc.scale(240f / SplashAtlas.CANVAS, 240f / SplashAtlas.CANVAS)
            lp.icon(sc, t, 1f, 1f, 1f, true); lp.sparkles(sc, t, 1f); sc.restore()
            if (i == 5) { lp.text(sc, SplashView.TEXT_BN, i * 300f + 150f, 300f, 240f / SplashAtlas.CANVAS, 1f); lp.text(sc, SplashView.TEXT_EN, i * 300f + 150f, 345f, 240f / SplashAtlas.CANVAS, 1f) }
        }
        File(out, "v45-splash-frames.png").outputStream().use { sp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
