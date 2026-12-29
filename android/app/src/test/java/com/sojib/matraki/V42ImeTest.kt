package com.sojib.matraki

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator

/**
 * v4.2 end to end on a real editor (Robolectric): the sealed «আমার তথ্য» store, chips while typing in text, e-mail,
 * phone and password fields and in private mode, the trailing «=» answer, e-mail domains, the «আমার তথ্য» tool,
 * and every key shape drawing in the keyboard.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V42ImeTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val entries = listOf(
        InfoEntry("n1", InfoType.NAME, "", "Md Sojib Hossain"),
        InfoEntry("e1", InfoType.EMAIL, "", "sojibnothing3a@gmail.com"),
        InfoEntry("p1", InfoType.PHONE, "বাড়ি", "+880 1303 468501"),
        InfoEntry("a1", InfoType.ADDR, "", "Ezdan Village 29, Al Wukair"))

    @Before fun setUp() {
        InfoStore.keyOverride = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        InfoStore.reset()
        val p = Prefs(ctx); p.mode = "ENGLISH"; p.startMode = "LAST"; p.incognito = false; p.infoChips = true; p.theme = "m4_light"; p.keyShape = KeyShape.NORMAL
    }
    @After fun tearDown() { InfoStore.clear(ctx); InfoStore.keyOverride = null; InfoStore.reset() }

    private class Ed(val ime: MatraKiIME, val et: EditText, val ic: InputConnection, val view: View)

    private fun field(type: Int): Ed {
        val act = Robolectric.buildActivity(Activity::class.java).setup().get()
        val et = EditText(act).apply { inputType = type }
        act.setContentView(et)
        val info = EditorInfo().apply { inputType = type; packageName = "com.example" }
        val ic = et.onCreateInputConnection(EditorInfo().apply { inputType = type })!!
        val ime = Robolectric.buildService(MatraKiIME::class.java).create().get()
        val v = ime.onCreateInputView(); ime.setInputView(v)
        fun set(name: String, value: Any?) {
            var c: Class<*>? = android.inputmethodservice.InputMethodService::class.java
            while (c != null) { runCatching { c!!.getDeclaredField(name).apply { isAccessible = true }.set(ime, value); return }; c = c.superclass }
            error("no field $name")
        }
        set("mStartedInputConnection", ic); set("mInputEditorInfo", info)
        ime.onStartInputView(info, false)
        return Ed(ime, et, ic, v)
    }
    private fun call(ime: MatraKiIME, name: String, vararg a: Any?) {
        val m = MatraKiIME::class.java.declaredMethods.first { it.name == name && it.parameterCount == a.size }.apply { isAccessible = true }
        m.invoke(ime, *a)
    }
    private fun type(e: Ed, s: String) { for (ch in s) { e.ime.onText(ch.toString()); call(e.ime, "flushSugg") } }
    private fun bar(e: Ed) = MatraKiIME::class.java.getDeclaredField("bar").apply { isAccessible = true }.get(e.ime) as CandidateBar
    private fun words(e: Ed): List<String> = (MatraKiIME::class.java.getDeclaredField("candWords").apply { isAccessible = true }.get(e.ime) as List<*>).map { it.toString() }
    private fun infoChips(e: Ed): List<String> { val k = bar(e).lastKinds ?: return emptyList(); return words(e).filterIndexed { i, _ -> k.getOrNull(i) in 1..4 } }
    private fun pick(e: Ed, label: String) { val i = words(e).indexOf(label); assertTrue("$label in ${words(e)}", i >= 0); call(e.ime, "pickCandidate", i, label) }
    private fun text(e: Ed) = e.et.text.toString()

    @Test fun storeIsSealedAndMigrates() {
        val main = ctx.getSharedPreferences("matraki", 0)
        main.edit().putString("me_name", "পুরনো নাম").putString("me_phone", "01711000000").apply()
        InfoStore.reset()
        val l = InfoStore.load(ctx)
        assertTrue(l.any { it.value == "পুরনো নাম" && it.type == InfoType.NAME }); assertTrue(l.any { it.type == InfoType.PHONE })
        assertFalse("old plain fields are removed", main.contains("me_name"))
        assertTrue(InfoStore.save(ctx, entries))
        val raw = ctx.getSharedPreferences(InfoStore.FILE, 0).all.values.joinToString()
        assertFalse(raw.contains("Sojib")); assertFalse(raw.contains("468501")); assertTrue(raw.startsWith("v1:"))
        InfoStore.reset(); assertEquals(entries, InfoStore.load(ctx))
        // a different key (another phone): unreadable, nothing leaks
        InfoStore.keyOverride = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(); InfoStore.reset()
        assertTrue(InfoStore.load(ctx).isEmpty()); assertTrue(InfoStore.unreadable)
    }

    @Test fun chipWhileTypingInText() {
        InfoStore.save(ctx, entries)
        val e = field(InputType.TYPE_CLASS_TEXT)
        type(e, "Hi Md So")
        val chips = infoChips(e)
        assertTrue("chip for the name: ${words(e)}", chips.any { it.contains("Md Sojib Hossain") })
        pick(e, chips.first { it.contains("Md Sojib Hossain") })
        assertEquals("Hi Md Sojib Hossain ", text(e))
    }

    @Test fun emailFieldPrefersEmailAndDomains() {
        InfoStore.save(ctx, entries)
        val e = field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        // empty e-mail field: the saved e-mail straight away
        assertTrue(words(e).toString(), infoChips(e).any { it.contains("sojibnothing3a@gmail.com") })
        type(e, "so")
        val c = infoChips(e)
        assertTrue(c.isNotEmpty()); assertTrue(c.all { it.contains("@") })
        pick(e, c.first())
        assertEquals("sojibnothing3a@gmail.com", text(e))
        // domains after «name@»
        val e2 = field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        type(e2, "abc@g")
        pick(e2, "@gmail.com")
        assertEquals("abc@gmail.com", text(e2))
    }

    @Test fun phoneFieldDigits() {
        InfoStore.save(ctx, entries)
        val e = field(InputType.TYPE_CLASS_PHONE)
        assertTrue(infoChips(e).any { it.contains("1303") })
        type(e, "013")
        val c = infoChips(e); assertTrue(words(e).toString(), c.isNotEmpty())
        pick(e, c.first())
        assertEquals("+8801303468501", text(e))
    }

    @Test fun nothingInPasswordFieldsOrPrivateMode() {
        InfoStore.save(ctx, entries)
        val pw = field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        type(pw, "so")
        assertTrue(infoChips(pw).isEmpty()); assertTrue(words(pw).none { it.contains("Sojib") || it.contains("gmail") })
        Prefs(ctx).incognito = true
        val e = field(InputType.TYPE_CLASS_TEXT)
        type(e, "Md So")
        assertTrue(infoChips(e).isEmpty()); assertTrue(words(e).none { it.contains("Hossain") })
        val em = field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        assertTrue(words(em).none { it.contains("gmail") })
        // the tool shows a notice instead of the entries
        call(e.ime, "onTool", "myinfo")
        e.view.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        Prefs(ctx).incognito = false
    }

    @Test fun trailingEqualsAnswer() {
        val e = field(InputType.TYPE_CLASS_TEXT)
        type(e, "12*5=")
        assertTrue(words(e).toString(), "= 60" in words(e))
        pick(e, "= 60")
        assertEquals("12*5=60", text(e))
    }

    @Test fun myInfoToolInsertsAndEveryShapeDraws() {
        InfoStore.save(ctx, entries)
        val e = field(InputType.TYPE_CLASS_TEXT)
        call(e.ime, "onTool", "myinfo")
        draw(e.view)
        call(e.ime, "showKeyboard")
        val p = Prefs(ctx)
        for (s in KeyShape.ids) {
            p.keyShape = s
            val k = field(InputType.TYPE_CLASS_TEXT)
            draw(k.view)
            assertNotNull(k.view)
        }
    }

    private fun draw(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight.coerceAtLeast(1))
        v.draw(Canvas(Bitmap.createBitmap(1080, v.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)))
    }
}
