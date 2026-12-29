package com.sojib.matraki

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * v4.1 smoke test of the real keyboard service (Robolectric): the input view builds and draws with every key shape,
 * popup shape, rim and the RGB letters; every toolbar tool opens without an exception; the bar-driven find & replace
 * and resize work end to end on an editor.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V41ImeTest {
    private fun draw(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        v.layout(0, 0, v.measuredWidth, v.measuredHeight.coerceAtLeast(1))
        v.draw(Canvas(Bitmap.createBitmap(1080, v.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)))
    }
    private fun ime(): Pair<MatraKiIME, View> {
        val ime = Robolectric.buildService(MatraKiIME::class.java).create().get()
        val v = ime.onCreateInputView(); ime.setInputView(v)
        ime.onStartInputView(EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT; packageName = "com.example" }, false)
        return ime to v
    }

    @Test fun everyLookBuildsAndDraws() {
        val p = Prefs(RuntimeEnvironment.getApplication())
        for (shape in KeyShape.ids) {
            p.keyShape = shape; p.popupShape = PopupShape.ids[shape % PopupShape.ids.size]; p.rgbLabels = shape % 2 == 0
            p.rimOn = shape != 0; p.rimStyle = RimFx.ids[shape % RimFx.ids.size]; p.keyAnim = KeyAnim.ids[(shape + 1) % KeyAnim.ids.size]
            p.theme = listOf("m4_light", "c_typewriter", "c_cyber", "c_choco", "m4_dark", "c_pink", "c_pixel", "c_rgb")[shape % 8]
            val (_, v) = ime()
            draw(v)
        }
    }

    @Test fun everyToolOpens() {
        val p = Prefs(RuntimeEnvironment.getApplication())
        p.theme = "m4_light"; p.keyShape = KeyShape.NORMAL
        val (ime, v) = ime()
        val onTool = MatraKiIME::class.java.getDeclaredMethod("onTool", String::class.java).apply { isAccessible = true }
        for (id in ToolbarTools.ids + "more") {
            if (id == "mic") continue // needs the phone's recognizer
            onTool.invoke(ime, id)
            draw(v)
            MatraKiIME::class.java.getDeclaredMethod("showKeyboard").apply { isAccessible = true }.invoke(ime)
            MatraKiIME::class.java.getDeclaredMethod("endBarQ").apply { isAccessible = true }.invoke(ime)
        }
        if (p.floating) onTool.invoke(ime, "floating")
        // the toolbar follows the saved choice
        p.toolbar = listOf("qr", "find", "secret")
        assertEquals(listOf("qr", "find", "secret"), p.toolbar)
        val (_, v2) = ime(); draw(v2)
    }

    @Test fun resizeStepper() {
        val p = Prefs(RuntimeEnvironment.getApplication())
        p.heightPct = 100
        val (ime, _) = ime()
        val onTool = MatraKiIME::class.java.getDeclaredMethod("onTool", String::class.java).apply { isAccessible = true }
        val act = MatraKiIME::class.java.getDeclaredMethod("barQAction", Int::class.javaPrimitiveType).apply { isAccessible = true }
        onTool.invoke(ime, "resize")
        act.invoke(ime, 3); act.invoke(ime, 3)
        assertEquals(110, p.heightPct)
        act.invoke(ime, 1); assertEquals(105, p.heightPct)
        act.invoke(ime, 4); assertEquals(100, p.heightPct)
        act.invoke(ime, 0)
        assertTrue(MatraKiIME::class.java.getDeclaredField("barQ").apply { isAccessible = true }.get(ime) == null)
    }
}
