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
}
