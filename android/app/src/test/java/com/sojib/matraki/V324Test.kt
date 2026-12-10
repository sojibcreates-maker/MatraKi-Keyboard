package com.sojib.matraki

import org.junit.Assert.*
import org.junit.Test

class V324Test {
    @Test fun winterThemesRegistered() {
        val g = Themes.groups.first { it.id == "winter" }
        assertEquals(5, g.ids.size)
        for (id in g.ids) { assertTrue(id, Themes.all.containsKey(id)); assertTrue(id, Themes.en.containsKey(id)) }
        val every = Themes.groups.flatMap { it.ids }
        assertEquals(every.size, every.toSet().size)
    }
    @Test fun backlightColours() {
        assertEquals(0xFFFF0000.toInt(), Backlight.hsv(0f))
        assertEquals(0xFF00FF00.toInt(), Backlight.hsv(120f))
        assertEquals(0xFF0000FF.toInt(), Backlight.hsv(240f))
        for (id in Backlight.ids) if (id != Backlight.OFF) assertTrue(Backlight.colorAt(id, 0.5f, 1234) ushr 24 == 0xFF)
        assertTrue(Backlight.hue(0.3f, 0) in 0f..360f)
        assertNotEquals(Backlight.colorAt(Backlight.WAVE, 0.2f, 0), Backlight.colorAt(Backlight.WAVE, 0.2f, 1000))
        assertEquals(Backlight.colorAt(Backlight.RAINBOW, 0.2f, 0), Backlight.colorAt(Backlight.RAINBOW, 0.2f, 1000))
    }
}
