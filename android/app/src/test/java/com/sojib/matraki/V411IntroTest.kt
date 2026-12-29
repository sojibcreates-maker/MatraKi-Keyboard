package com.sojib.matraki

import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioManager
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * v4.1.1 intro (Robolectric): the slides advance with the button, «এড়িয়ে যান» mid-touch (the v4.0 VelocityTracker
 * crash) and re-entrant cancels don't crash, a missing voice clip is silent, the 🔊/🔇 button and the Settings switch
 * share one saved choice, and the setup clips follow the keyboard's state. Timing only with MATRAKI_PERF=1.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class V411IntroTest {
    private val ctx get() = RuntimeEnvironment.getApplication()
    private val W = 1233; private val H = 2673

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }
    private fun idle() { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(800)) }
    private fun ev(v: View, action: Int, x: Float, y: Float, t: Long) {
        val e = MotionEvent.obtain(t, t, action, x, y, 0); v.onTouchEvent(e); e.recycle()
    }
    /** A tap at the centre of virtual-dp box [b]. */
    private fun tapBox(v: View, b: FloatArray) {
        val f = LuxIntro.frame(W.toFloat(), H.toFloat(), v.resources.displayMetrics.density)
        val x = (b[0] + b[2]) / 2f * f.u; val y = (b[1] + b[3]) / 2f * f.u
        val t = SystemClock.uptimeMillis()
        ev(v, MotionEvent.ACTION_DOWN, x, y, t); ev(v, MotionEvent.ACTION_UP, x, y, t + 60)
        idle()
    }
    private fun frame(v: View) = LuxIntro.frame(W.toFloat(), H.toFloat(), v.resources.displayMetrics.density)

    @Test fun slidesAdvanceAndFinish() {
        var enabled = 0; var done = 0
        val v = IntroView(ctx, null, false, onEnable = { enabled++ }, onDone = { done++ }, voice = VoiceGuide(ctx))
        lay(v)
        for (i in 0 until 4) { assertEquals(i, v.slide); tapBox(v, LuxIntro.buttonBox(frame(v))) }
        assertEquals(4, v.slide); assertEquals(1, enabled); assertEquals(0, done)
        tapBox(v, LuxIntro.buttonBox(frame(v)))
        assertEquals(1, done)
        // a swipe left moves on too
        val w = IntroView(ctx, null, false, {}, {}); lay(w)
        val t = SystemClock.uptimeMillis()
        ev(w, MotionEvent.ACTION_DOWN, 1150f, 1200f, t)
        for (k in 1..8) ev(w, MotionEvent.ACTION_MOVE, 1150f - k * 130f, 1200f, t + k * 10L)
        ev(w, MotionEvent.ACTION_UP, 110f, 1200f, t + 90)
        idle()
        assertEquals(1, w.slide)
        // every slide draws in both looks
        for (pal in listOf(AppTheme.modernLight, AppTheme.modernDark)) {
            val d = IntroView(ctx, null, false, {}, {}, pal = pal); lay(d)
            d.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        }
    }

    @Test fun skipMidTouchDoesNotCrash() {
        // the v4.0 crash: onDone removes the view, which re-enters onTouchEvent with ACTION_CANCEL
        var done = 0
        lateinit var v: IntroView
        v = IntroView(ctx, null, false, {}, {
            done++
            val c = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0f, 0f, 0); v.onTouchEvent(c); c.recycle()
        }, voice = VoiceGuide(ctx))
        lay(v)
        tapBox(v, LuxIntro.skipBox(frame(v)))
        assertEquals(1, done)
        // more touches after the end are ignored, and a second skip doesn't finish twice
        tapBox(v, LuxIntro.skipBox(frame(v)))
        assertEquals(1, done)
        // the real activity: the intro shows on first open, «এড়িয়ে যান» opens the app
        val p = Prefs(ctx); p.introSeen = false
        val a = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val content = a.findViewById<android.view.ViewGroup>(android.R.id.content)
        val intro = content.getChildAt(0) as IntroView
        lay(intro)
        tapBox(intro, LuxIntro.skipBox(frame(intro)))
        assertTrue(p.introSeen)
        assertFalse(content.getChildAt(0) is IntroView)
        a.finish()
        assertEquals(IntroGate.CURRENT, p.introVersion)
        // v4.2: an update from before 4.1.1 (intro seen, no intro version) shows the intro once more, then not again
        p.sp.edit().putBoolean("intro_seen", true).remove("intro_ver").commit()
        assertTrue(IntroGate.shouldShow(p.introSeen, p.introVersion))
        val a2 = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val c2 = a2.findViewById<android.view.ViewGroup>(android.R.id.content)
        val i2 = c2.getChildAt(0) as IntroView
        lay(i2); tapBox(i2, LuxIntro.skipBox(frame(i2)))
        assertFalse(IntroGate.shouldShow(p.introSeen, p.introVersion))
        a2.finish()
        val a3 = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        assertFalse(a3.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) is IntroView)
        a3.finish()
        assertFalse(IntroGate.shouldShow(true, 41)); assertTrue(IntroGate.shouldShow(true, 0)); assertTrue(IntroGate.shouldShow(false, 41))
    }

    @Test fun missingClipIsSilent() {
        val g = VoiceGuide(ctx)
        Prefs(ctx).voiceGuide = true
        assertFalse(g.play(VoiceGuide.EVENT_UPDATE_READY))
        assertFalse(g.play(VoiceGuide.EVENT_DONE))
        assertFalse(g.play("no_such_clip"))
        assertNull(g.current)
        g.stop(); g.stop() // stopping twice is fine
        // real clips: playing may fail on the JVM, but never throws; the next clip / stop releases it
        for (c in VoiceGuide.INTRO + VoiceGuide.EVENT_ENABLED + VoiceGuide.EVENT_NOT_SELECTED) g.play(c)
        g.stop(); assertNull(g.current)
        // the recorded clips are bundled, the two missing ones are not
        for (c in VoiceGuide.INTRO + VoiceGuide.EVENT_ENABLED + VoiceGuide.EVENT_NOT_SELECTED)
            assertTrue(c, File(listOf("src/main/assets", "app/src/main/assets").first { File(it).exists() }, VoiceGuide.path(c)).length() > 1000)
        // v4.2: media stream; silent / DND / media volume 0 / off: nothing plays; vibrate plays
        assertEquals(android.media.AudioAttributes.USAGE_MEDIA, g.usage)
        val am = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)
        am.ringerMode = AudioManager.RINGER_MODE_SILENT
        assertFalse(VoiceGuide.audible(ctx)); assertFalse(g.play(VoiceGuide.INTRO[0]))
        am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        assertTrue(VoiceGuide.audible(ctx))
        am.ringerMode = AudioManager.RINGER_MODE_NORMAL
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        assertFalse(VoiceGuide.audible(ctx))
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0)
        assertTrue(VoiceGuide.audible(ctx))
        val all = android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        assertTrue(VoiceGuide.allowed(AudioManager.RINGER_MODE_VIBRATE, all, 3))
        assertFalse(VoiceGuide.allowed(AudioManager.RINGER_MODE_SILENT, all, 3))
        assertFalse(VoiceGuide.allowed(AudioManager.RINGER_MODE_NORMAL, all, 0))
        assertFalse(VoiceGuide.allowed(AudioManager.RINGER_MODE_NORMAL, android.app.NotificationManager.INTERRUPTION_FILTER_NONE, 3))
        assertTrue(VoiceGuide.allowed(AudioManager.RINGER_MODE_NORMAL, android.app.NotificationManager.INTERRUPTION_FILTER_UNKNOWN, 3))
        val nm = ctx.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        shadowOf(nm).setNotificationPolicyAccessGranted(true)
        nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        assertFalse(VoiceGuide.audible(ctx))
        nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
        assertTrue(VoiceGuide.audible(ctx))
        Prefs(ctx).voiceGuide = false
        assertFalse(g.play(VoiceGuide.INTRO[0]))
        // an intro without any clip still runs
        val v = IntroView(ctx, null, false, {}, {}, voice = g); lay(v)
        tapBox(v, LuxIntro.buttonBox(frame(v)))
        assertEquals(1, v.slide)
    }

    @Test fun soundTogglePersists() {
        val p = Prefs(ctx)
        assertTrue("on by default", p.voiceGuide)
        val v = IntroView(ctx, null, false, {}, {}, voice = VoiceGuide(ctx)); lay(v)
        tapBox(v, LuxIntro.soundBox(frame(v)))
        assertFalse(v.sound); assertFalse(Prefs(ctx).voiceGuide)
        assertEquals("the corner button doesn't move the slides", 0, v.slide)
        // a new intro starts muted
        val w = IntroView(ctx, null, false, {}, {}); lay(w)
        assertFalse(w.sound)
        tapBox(w, LuxIntro.soundBox(frame(w)))
        assertTrue(Prefs(ctx).voiceGuide)
        // the Settings switch writes the same choice
        val s = File(listOf("src/main/java/com/sojib/matraki/SettingsActivity.kt", "app/src/main/java/com/sojib/matraki/SettingsActivity.kt").first { File(it).exists() }).readText()
        assertTrue(s.contains("L(\"ভয়েস গাইড\", \"Voice guide\"), prefs.voiceGuide") && s.contains("prefs.voiceGuide = it"))
        // quick help describes the customizable toolbar
        val help = s.substringAfter("private fun help()").substringBefore("private fun confirm(")
        assertTrue(help.contains("৬টি") && help.contains("চেপে ধরে টেনে") && help.contains("রিসেট") && help.contains("▦"))
        assertFalse(help.contains("এক হাতে, সেটিংস"))
    }

    @Test fun setupClipsFollowTheKeyboard() {
        val s = SetupVoice()
        assertNull("quiet until the setup starts", s.next(0))
        s.seen(0); s.watching = true
        assertNull(s.next(0))
        assertEquals(VoiceGuide.EVENT_ENABLED, s.next(1))
        assertEquals(VoiceGuide.EVENT_NOT_SELECTED, s.next(1))
        assertNull("each clip once", s.next(1))
        assertEquals(VoiceGuide.EVENT_DONE, s.next(2))
        assertNull(s.next(2)); assertFalse(s.watching)
        // already enabled when the setup starts (picker): not selected after it closes
        val t = SetupVoice(); t.seen(1); t.watching = true
        assertEquals(VoiceGuide.EVENT_NOT_SELECTED, t.next(1))
    }

    private fun guideOf(v: IntroView): VoiceGuide =
        IntroView::class.java.getDeclaredField("voice").apply { isAccessible = true }.get(v) as VoiceGuide

    /**
     * v4.2.1 (Nothing Phone 3a: no sound on first open): the notification prompt is not asked while the intro is up
     * (it paused the activity and onPause stopped the first clip), it is asked once the intro ends, and a pause →
     * resume with the intro up asks for the current slide's clip again.
     */
    @Test fun pauseResumeReplaysAndNotifPromptWaits() {
        val p = Prefs(ctx); p.introSeen = false
        assertTrue(p.updNotify); assertFalse(p.updAskedNotif)
        val ctl = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        val a = ctl.get(); idle()
        val content = a.findViewById<android.view.ViewGroup>(android.R.id.content)
        val intro = content.getChildAt(0) as IntroView
        lay(intro)
        assertNull("no notification prompt while the intro is up", shadowOf(a).lastRequestedPermission)
        assertFalse(p.updAskedNotif)
        val g = guideOf(intro)
        assertTrue("first slide asked for its clip", g.asks >= 1)
        assertEquals(VoiceGuide.INTRO[0], g.lastAsked)
        val before = g.asks
        ctl.pause(); idle()
        assertNull(g.current)
        ctl.resume(); idle()
        assertEquals("resume speaks the slide again", before + 1, g.asks)
        assertEquals(VoiceGuide.INTRO[0], g.lastAsked)
        // on slide 2 too
        tapBox(intro, LuxIntro.buttonBox(frame(intro)))
        assertEquals(1, intro.slide); assertEquals(VoiceGuide.INTRO[1], g.lastAsked)
        val b2 = g.asks
        ctl.pause(); ctl.resume(); idle()
        assertEquals(b2 + 1, g.asks); assertEquals(VoiceGuide.INTRO[1], g.lastAsked)
        // the intro ends: now the prompt is asked, once
        tapBox(intro, LuxIntro.skipBox(frame(intro)))
        assertFalse(content.getChildAt(0) is IntroView)
        assertEquals(android.Manifest.permission.POST_NOTIFICATIONS, shadowOf(a).lastRequestedPermission?.requestedPermissions?.firstOrNull())
        assertTrue(p.updAskedNotif)
        // after the intro, pause → resume does not speak
        val b3 = g.asks
        ctl.pause(); ctl.resume(); idle()
        assertEquals(b3, g.asks)
        a.finish()
        // without the intro the prompt is asked at open, as before
        val q = Prefs(ctx); q.updAskedNotif = false
        val a2 = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        assertEquals(android.Manifest.permission.POST_NOTIFICATIONS, shadowOf(a2).lastRequestedPermission?.requestedPermissions?.firstOrNull())
        a2.finish()
    }

    /** v4.2.2: a recreate mid-intro (rotation, config change) keeps the intro on its slide, speaks it, no prompt. */
    @Test fun recreateKeepsIntro() {
        val p = Prefs(ctx); p.introSeen = false
        val ctl = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        idle()
        val i1 = ctl.get().findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as IntroView
        lay(i1); tapBox(i1, LuxIntro.buttonBox(frame(i1)))
        assertEquals(1, i1.slide)
        ctl.recreate(); idle()
        val a = ctl.get()
        val i2 = a.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as? IntroView
        assertTrue("intro still up after recreate", i2 != null)
        assertEquals(1, i2!!.slide)
        assertEquals(VoiceGuide.INTRO[1], guideOf(i2).lastAsked)
        assertNull("no notification prompt mid-intro", shadowOf(a).lastRequestedPermission)
        assertFalse(p.introSeen)
        // slide 0 too
        val c2 = Robolectric.buildActivity(SettingsActivity::class.java).setup(); idle()
        c2.recreate(); idle()
        val j = c2.get().findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as? IntroView
        assertTrue(j != null); assertEquals(0, j!!.slide)
        assertEquals(VoiceGuide.INTRO[0], guideOf(j).lastAsked)
    }

    @Test fun quietReasonsAreNamed() {
        val all = android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        assertNull(VoiceGuide.quietReason(AudioManager.RINGER_MODE_NORMAL, all, 5))
        assertNull(VoiceGuide.quietReason(AudioManager.RINGER_MODE_VIBRATE, all, 5))
        assertEquals("ringer silent", VoiceGuide.quietReason(AudioManager.RINGER_MODE_SILENT, all, 5))
        assertEquals("media volume 0", VoiceGuide.quietReason(AudioManager.RINGER_MODE_NORMAL, all, 0))
        assertTrue(VoiceGuide.quietReason(AudioManager.RINGER_MODE_NORMAL, android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY, 5)!!.startsWith("do not disturb"))
        val g = VoiceGuide(ctx)
        Prefs(ctx).voiceGuide = false
        assertFalse(g.play(VoiceGuide.INTRO[0])); assertEquals("guide off", g.lastSkip)
        Prefs(ctx).voiceGuide = true
        val am = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        assertFalse(g.play(VoiceGuide.INTRO[0])); assertEquals("media volume 0", g.lastSkip)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0); am.ringerMode = AudioManager.RINGER_MODE_NORMAL
        assertFalse(g.play("no_such_clip")); assertTrue(g.lastSkip, g.lastSkip!!.startsWith("missing asset"))
        // the 4.2 bug's source line: the prompt is no longer asked unconditionally in onCreate
        val s = File(listOf("src/main/java/com/sojib/matraki/SettingsActivity.kt", "app/src/main/java/com/sojib/matraki/SettingsActivity.kt").first { File(it).exists() }).readText()
        val create = s.substringAfter("override fun onCreate(").substringBefore("override fun onNewIntent")
        assertTrue(create.contains("if (!introOn) maybeAskNotif()")); assertFalse(create.contains("askNotifPermission()"))
    }

    @Test fun introDrawTime() {
        if (System.getenv("MATRAKI_PERF") != "1") return
        val v = IntroView(ctx, null, false, {}, {}); lay(v)
        val c = Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888))
        repeat(5) { v.draw(c) }
        val t = System.nanoTime(); repeat(30) { v.draw(c) }
        val ms = (System.nanoTime() - t) / 30 / 1e6
        assertTrue("intro frame %.1f ms".format(ms), ms < 16.0)
    }
}
