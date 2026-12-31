package com.sojib.matraki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v4.4: launch splash (sprite table, easing) and the adaptive shapla icon. */
class V44Test {
    private fun f(p: String) = listOf(File(p), File("app/$p")).first { it.exists() }

    @Test fun atlasTableMatchesSprites() {
        // v4.5: 7 ints per sprite (… , s), soft shadows at 1/4 → about half the decoded size of the 4.4 atlas
        val S = SplashAtlas.STRIDE
        assertEquals(7, S); assertEquals(43 * S, SplashAtlas.ROWS.size)
        assertTrue(f("src/main/assets/splash/matraki_splash.png").length() > 100_000)
        assertTrue("decoded < 8 MB", SplashAtlas.W.toLong() * SplashAtlas.H * 4 < 8_000_000)
        for (i in 0 until 43) {
            val k = i * S
            assertTrue(SplashAtlas.ROWS[k + 2] > 0 && SplashAtlas.ROWS[k + 3] > 0)
            assertTrue(SplashAtlas.ROWS[k] + SplashAtlas.ROWS[k + 2] <= SplashAtlas.W && SplashAtlas.ROWS[k + 1] + SplashAtlas.ROWS[k + 3] <= SplashAtlas.H)
            assertTrue(SplashAtlas.ROWS[k + 6] in setOf(1, 4))
        }
        assertEquals(4, SplashAtlas.ROWS[SplashView.TILE_SH * S + 6]); assertEquals(1, SplashAtlas.ROWS[SplashView.TILE * S + 6])
        assertTrue(SplashAtlas.MA_X0 < SplashAtlas.MA_X1)
    }

    @Test fun easingEndpoints() {
        for (fn in listOf<(Float) -> Float>({ SplashView.eOut3(it) }, { SplashView.eIo3(it) }, { SplashView.eBack(it) })) {
            assertEquals(0f, fn(0f), 1e-5f); assertEquals(1f, fn(1f), 1e-5f)
        }
        assertTrue(SplashView.eBack(0.7f, 1.5f) > 1f)   // overshoot
        assertEquals(0.5f, SplashView.prog(1.5f, 1f, 2f), 1e-6f)
        assertTrue(SplashView.PLAY_END + SplashView.FADE <= 4.5f)
    }

    @Test fun noSplashWithoutLauncherIntent() {
        SplashView.shownInProcess = false
        assertEquals(false, SplashView.shouldShow(null, null))
    }

    @Test fun adaptiveIconAndLaunchTheme() {
        val xml = f("src/main/res/mipmap-anydpi-v26/ic_launcher.xml").readText()
        assertTrue(xml.contains("ic_launcher_foreground") && xml.contains("ic_launcher_background") && xml.contains("<monochrome"))
        for (d in listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"))
            for (n in listOf("foreground", "background", "monochrome")) assertTrue(f("src/main/res/mipmap-$d/ic_launcher_$n.png").exists())
        assertTrue(f("src/main/AndroidManifest.xml").readText().contains("@style/MatraKi.Launch"))
        assertTrue(f("src/main/res/values-v31/themes.xml").readText().contains("windowSplashScreenAnimatedIcon"))
    }
}
