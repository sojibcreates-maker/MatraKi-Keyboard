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

    @Test fun keyboards() {
        assumeTrue(System.getenv("MATRAKI_SHOTS") == "1")
        keyboard("m4_light", "v40-keyboard-light")
        keyboard("m4_dark", "v40-keyboard-dark")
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
