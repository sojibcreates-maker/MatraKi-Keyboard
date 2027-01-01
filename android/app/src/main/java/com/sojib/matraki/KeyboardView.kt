package com.sojib.matraki

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot

interface KeyListener {
    fun onText(text: String)
    fun onSpecial(k: Key)
    fun onCursor(delta: Int)
    fun onDeleteWord()
    fun onLongSpecial(k: Key)
    fun feedback(k: Key?)
    fun onGesture(xs: FloatArray, ys: FloatArray, n: Int, centers: Map<Char, Pair<Float, Float>>, keyW: Float)
    fun onOneHand(action: Int) // 0 exit, 1 swap side, 2 floating keyboard
}

class KeyboardView(ctx: Context, private val listener: KeyListener) : View(ctx) {
    var theme: Theme = Themes.onyx; set(v) { field = v; invalidateBase() }
    var rows: List<List<Key>> = emptyList(); set(v) { if (v === field) return; field = v; animKey = null; flatKeys = v.flatten(); targets = null; requestLayout(); layoutKeys(); invalidateBase(); a11y.reset() }
    var shift = 0; set(v) { if (field != v) { field = v; targets = null; invalidateBase() } }
    var enterLabel = "⏎"; set(v) { if (field != v) { field = v; invalidateBase() } }
    var spaceLabel = ""; set(v) { if (field != v) { field = v; invalidateBase() } }
    var showPreview = true
    var keyHeightPx = dp(54f)
    var numberRowIndex = -1; set(v) { if (field != v) { field = v; requestLayout() } }
    var glideEnabled = false
    var glideTrail = true
    var borders = true
    var longPressMs = 320L
    var deleteRepeatMs = 45L
    var oneHand = 0; set(v) { field = v; layoutKeys(); invalidateBase() }
    var banglaFace: Typeface? = null; set(v) { field = v; invalidateBase() }
    var incognito = false; set(v) { if (field != v) { field = v; invalidateBase() } }
    /** v3.21 split keyboard (wide screens): the two halves move apart, keys keep their look ([SplitLayout]). */
    var split = false; set(v) { if (field != v) { field = v; layoutKeys(); invalidateBase() } }

    // v3.13: the idle keyboard (every key unpressed) is drawn once into a bitmap and reused; a frame draws that
    // bitmap plus only what changed (the pressed key, preview, popup, glide trail). onDraw allocates nothing.
    private var baseBmp: Bitmap? = null
    private var baseCanvas: Canvas? = null
    private var baseValid = false
    private val cellRect = RectF()
    /** Call after changing anything that changes how idle keys look (KeyboardView setters do it themselves). */
    fun invalidateBase() { baseValid = false; invalidate() }
    /** Memory trim / keyboard hidden: drop the cached bitmap (redrawn on the next frame). */
    // (never recycle(): the last frame's display list may still reference the bitmap; the GC frees it)
    fun releaseCache() { baseBmp = null; baseCanvas = null; baseValid = false }
    // v4.7 (I3): detach mid-hold must not leave delete-repeat/long-press running into the next field
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); cancelAll(); releaseCache() }
    var textScale = 1f
    var radiusDp = 9f
    /** v3.14: visible gap between neighbouring keys, in dp (Settings › কী-এর মাঝের ফাঁক); 5.6 × 8.4 is the v3.13 look */
    var gapHdp = 5.6f
    var gapVdp = 8.4f
    var spaceCursor = true
    private var lookSig = 0
    /**
     * v3.14: called after the IME copies the settings in (every time the keyboard opens). The cached idle bitmap is
     * redrawn only when a setting that changes how keys look actually changed, instead of on every open.
     */
    fun commitLook() {
        var h = if (borders) 1 else 0
        h = h * 31 + (if (showHints) 1 else 0)
        h = h * 31 + textScale.toBits(); h = h * 31 + radiusDp.toBits()
        h = h * 31 + gapHdp.toBits(); h = h * 31 + gapVdp.toBits(); h = h * 31 + keyHeightPx.toBits()
        h = h * 31 + backlight; h = h * 31 + backlightLevel; h = h * 31 + keyStyle
        h = h * 31 + keyShape; h = h * 31 + (if (rgbLabels) 1 else 0)
        if (h != lookSig) { lookSig = h; invalidateBase() }
    }
    /** v3.24 «ব্যাকলাইট» ([Backlight] id), its brightness 1..3, and the key style (0 classic, 1 modern). */
    var backlight = Backlight.OFF
    var backlightLevel = 2
    var keyStyle = 1
    /** v4.1 «কী-গুলোর শেপ» ([KeyShape]), «পপ-আপ ও সাব-কী শেপ» ([PopupShape]), «RGB Wave ফন্ট ইফেক্ট». */
    var keyShape = KeyShape.NORMAL
    var popupShape = PopupShape.AUTO
    var rgbLabels = false
    /** The phone's animator scale (0 = still rainbow, no frames). */
    var animScale = 1f
    private val shapes = ShapePainter(ctx.resources.displayMetrics.density)
    /** v4.2: the theme as the key shape draws it (outline / glass / neumorphic / flat change the fills), made once per change. */
    private var ftSrc: Theme? = null; private var ftShape = -1; private var ftOut: Theme? = null
    private fun faceTheme(): Theme {
        val t = theme; val o = ftOut
        if (o != null && ftSrc === t && ftShape == keyShape) return o
        return ShapeTheme.adapt(t, keyShape).also { ftSrc = t; ftShape = keyShape; ftOut = it }
    }
    private var rgbShader: Shader? = null
    private var rgbW = 0; private var rgbDark = false
    private val rgbMatrix = Matrix()
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glowBlur = -1f
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val blRect = RectF()
    private fun keyBox(k: Key, out: RectF): Float {
        val mx = minOf(dp(gapHdp) / 2f, k.w * 0.3f); val my = minOf(dp(gapVdp) / 2f, k.h * 0.3f)
        out.set(k.x + mx, k.y + my, k.x + k.w - mx, k.y + k.h - my)
        return minOf(dp(radiusDp), (k.h - 2 * my) / 2f)
    }
    /** Soft light spilling out around every key (under the keys; cached in the idle bitmap). */
    private fun drawGlow(c: Canvas) {
        val bl = dp(5f + backlightLevel * 2f)
        if (bl != glowBlur) { glowBlur = bl; glowPaint.maskFilter = BlurMaskFilter(bl, BlurMaskFilter.Blur.NORMAL) }
        val w = width.coerceAtLeast(1).toFloat(); val a = Backlight.glowAlpha(backlightLevel)
        for (row in rows) for (k in row) {
            val r = keyBox(k, blRect); blRect.inset(-dp(1.5f), -dp(1.5f))
            glowPaint.color = Backlight.withAlpha(Backlight.colorAt(backlight, (k.x + k.w / 2) / w, 0), a)
            c.drawRoundRect(blRect, r, r, glowPaint)
        }
    }
    /** Thin lit rim on a key's edge; [tMs] moves the rainbow wave. */
    private fun drawRim(c: Canvas, k: Key, tMs: Long) {
        val r = keyBox(k, blRect); blRect.inset(dp(0.6f), dp(0.6f))
        rimPaint.strokeWidth = dp(1.3f)
        rimPaint.color = Backlight.withAlpha(Backlight.colorAt(backlight, (k.x + k.w / 2) / width.coerceAtLeast(1), tMs), Backlight.rimAlpha(backlightLevel))
        c.drawRoundRect(blRect, r, r, rimPaint)
    }
    var swipeDelete = true
    var showHints = true
    var swipeUp = true

    // v3.16 key-press animation ([KeyAnim]): set by the IME (already off when the system animation scale is 0).
    // v3.17: the effect grows while the key is held and fades out after the finger lifts (animUp), so it is seen.
    var animStyle = KeyAnim.NONE; set(v) { field = v; if (v == KeyAnim.NONE) animKey = null }
    var animMs = KeyAnim.BASE_MS
    private var animKey: Key? = null
    private var animStart = 0L
    private var animUp = 0L
    private var animX = 0f; private var animY = 0f
    private val animPainter = KeyAnimPainter(ctx.resources.displayMetrics.density)
    private val animRect = RectF()
    private fun animT(): Float = KeyAnim.frame(android.os.SystemClock.uptimeMillis(), animStart, animUp, animMs)
    /** The finger left the animating key: start its fade-out now. */
    private fun animRelease() { if (animKey != null && animUp == 0L) { animUp = android.os.SystemClock.uptimeMillis(); invalidate() } }

    /** What a swipe-up on a key types: its first digit/symbol alternate, else its first alternate. */
    private fun swipeChar(k: Key): String? {
        if (k.type != KType.CHAR && k.type != KType.PUNCT) return null
        return k.swipeAlt(shift > 0)
    }
    private var origKey: Key? = null
    private var origX = 0f; private var origY = 0f
    private var swipedUp = false

    private val sansFace = Typeface.create("sans-serif", Typeface.NORMAL)
    private val sansBold = Typeface.create("sans-serif", Typeface.BOLD)
    /** v3.15: number-row digits are drawn bold */
    private var boldDigits = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val rect = RectF()
    private val h = Handler(Looper.getMainLooper())

    private var pressed: Key? = null
    private var downX = 0f; private var downY = 0f
    private var pointerId = -1
    private var popupKey: Key? = null
    private var popupItems: List<String> = emptyList()
    private var popupSel = 0
    private val popupRect = RectF()
    private var cursorMode = false; private var cursorAnchor = 0f
    private var deleteSwipe = false
    private var repeated = false
    private var consumed = false

    // glide
    private var gliding = false
    private val gx = FloatArray(600); private val gy = FloatArray(600); private var gn = 0
    private val trailPath = Path()
    private val fadeRunnable = Runnable { gn = 0; trailPath.reset(); invalidate() }

    // one-hand side panel
    private val sidePanel = RectF()

    // ---- v4.3 TalkBack (KeyAccessibility.kt): every key is a virtual view with a Bangla / English name
    private var flatKeys: List<Key> = emptyList()
    /** Spoken key names in English (the app's language is English). */
    var a11yEnglish = false
    private val a11y = KeyA11y(this, { flatKeys }, { k -> KeyAccessibility.description(k.type, labelFor(k), shift, enterLabel, a11yEnglish,
        (if (shift > 0) k.shiftPopup else k.popup).any { it.isNotEmpty() }) }, { k -> clickKey(k) })
    override fun getAccessibilityNodeProvider(): android.view.accessibility.AccessibilityNodeProvider = a11y
    override fun dispatchHoverEvent(e: MotionEvent): Boolean = a11y.hover(e) || super.dispatchHoverEvent(e)
    /** A key activated by TalkBack (double-tap): typed as if tapped. */
    private fun clickKey(k: Key) {
        listener.feedback(k)
        when (k.type) {
            KType.CHAR -> listener.onText(labelFor(k))
            else -> listener.onSpecial(k)
        }
    }

    // ---- v4.3 «স্মার্ট টাচ» (TouchResolver.kt): touches between letter keys go to the likelier letter; per-user offsets
    /** Settings › «স্মার্ট টাচ» (touch correction). */
    var touchCorrection = true
    /** False in password / private fields: nothing is learned there. The IME enables it per field. */
    var learnTouch = false // v4.7 (I8): privacy by default, incl. a freshly rebuilt (floating) view
    /** How likely each letter is next in the word being typed (set by the IME; null = no prediction). */
    var nextChars: (() -> NextChars?)? = null
    val calibration = TouchCalibration()
    /** Called when the calibration learned something (the IME saves it now and then). */
    var onCalibrated: (() -> Unit)? = null
    private var targets: List<TouchTarget>? = null
    private fun touchTargets(): List<TouchTarget> = targets ?: flatKeys.map { k ->
        val l = if (k.type == KType.CHAR) labelFor(k) else ""
        val c = if (l.length == 1 && (l[0].isLetter() || l[0] in '\u0980'..'\u09FF')) l[0].lowercaseChar() else null
        TouchTarget(k.x, k.y, k.x + k.w, k.y + k.h, c)
    }.also { targets = it }
    private fun targetChar(k: Key): Char? = flatKeys.indexOf(k).let { if (it >= 0) touchTargets().getOrNull(it)?.char else null }
    /** The key a tap at ([x], [y]) on [direct] means. */
    private fun resolveTap(x: Float, y: Float, direct: Key): Key {
        if (!touchCorrection || direct.type != KType.CHAR || gliding) return direct
        val i = flatKeys.indexOf(direct); if (i < 0) return direct
        val t = touchTargets()
        if (t.size != flatKeys.size || t[i].char == null) return direct
        val next = try { nextChars?.invoke() } catch (_: Exception) { null }
        val j = TouchResolver.resolve(t, x, y, i, next, calibration)
        return flatKeys.getOrNull(j) ?: direct
    }
    // last plain letter tap (for learning from corrections: typed a letter, deleted it, typed its neighbour)
    private var lastTapChar: Char? = null; private var lastTapX = 0f; private var lastTapY = 0f; private var lastTapAt = 0L
    private var deletedTap = false
    private fun learnTap(k: Key, x: Float, y: Float) {
        if (!touchCorrection || !learnTouch) { lastTapChar = null; return }
        val c = targetChar(k) ?: run { lastTapChar = null; return }
        val now = android.os.SystemClock.uptimeMillis()
        // corrected: the previous letter was deleted and a neighbour typed instead, soon after
        val prev = lastTapChar
        if (deletedTap && prev != null && prev != c && now - lastTapAt < 4000 && k.w > 0f && k.h > 0f) {
            val dx = (lastTapX - (k.x + k.w / 2)) / k.w; val dy = (lastTapY - (k.y + k.h / 2)) / k.h
            if (kotlin.math.abs(dx) <= 1f && kotlin.math.abs(dy) <= 1f) calibration.learn(c, dx, dy, TouchCalibration.CORRECTION_RATE)
        }
        if (k.w > 0f && k.h > 0f) calibration.learn(c, (x - (k.x + k.w / 2)) / k.w, (y - (k.y + k.h / 2)) / k.h, TouchCalibration.TAP_RATE)
        lastTapChar = c; lastTapX = x; lastTapY = y; lastTapAt = now; deletedTap = false
        onCalibrated?.invoke()
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun sp(v: Float) = v * resources.displayMetrics.scaledDensity

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        var total = 0f
        rows.indices.forEach { total += rowH(it) }
        setMeasuredDimension(w, (total + dp(8f)).toInt())
    }

    private fun rowH(i: Int) = if (i == numberRowIndex) keyHeightPx * 0.78f else keyHeightPx

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutKeys(); baseValid = false }

    // v3.14: glide inputs (letter centres, average letter width) are worked out once per layout, not on every glide
    private var centersCache: Map<Char, Pair<Float, Float>>? = null
    private var letterW = 0f

    private fun layoutKeys() {
        grid = null
        val full = width.toFloat(); if (full <= 0) return
        val Wfull = if (oneHand != 0) full * 0.84f else full
        val x0 = if (oneHand == 2) full - Wfull else 0f
        val sgap = if (split && oneHand == 0) SplitLayout.gap(full) else 0f
        val W = Wfull - sgap
        val mid = x0 + W / 2f
        if (oneHand != 0) sidePanel.set(if (oneHand == 1) W else 0f, 0f, if (oneHand == 1) full else full - W, height.toFloat()) else sidePanel.setEmpty()
        var y = dp(4f)
        val charUnits = rows.filterIndexed { i, r -> i != numberRowIndex && r.all { it.type == KType.CHAR } }
            .maxOfOrNull { r -> r.sumOf { it.weight.toDouble() } }?.toFloat() ?: 10f
        rows.forEachIndexed { ri, row ->
            val units = row.sumOf { it.weight.toDouble() }.toFloat()
            val allChar = row.all { it.type == KType.CHAR }
            val unitW = if (allChar && ri != numberRowIndex) W / maxOf(units, charUnits) else W / units
            var x = x0 + (W - unitW * units) / 2f
            val rh = rowH(ri)
            for (k in row) {
                k.x = x; k.y = y; k.w = unitW * k.weight; k.h = rh; k.row = ri; x += k.w
                if (sgap > 0f) { val pl = SplitLayout.place(k.x, k.w, mid, sgap, k.type == KType.SPACE); k.x = pl[0]; k.w = pl[1] }
            }
            y += rh
        }
        centersCache = null; letterW = 0f; targets = null
        grid = KeyGrid(rows)
    }
    private var grid: KeyGrid? = null

    private fun isSpecial(k: Key) = k.type != KType.CHAR && k.type != KType.SPACE && k.type != KType.PUNCT

    private fun labelFor(k: Key): String = when (k.type) {
        KType.CHAR, KType.PUNCT -> if (shift > 0) k.shiftLabel else k.label
        KType.ENTER -> enterLabel
        KType.SPACE -> if (k.label == " ") "" else spaceLabel
        KType.SHIFT -> if (shift == 2) "⇪" else "⇧"
        else -> k.label
    }

    private val sansMedium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private fun faceFor(s: String): Typeface? = if (banglaFace != null && s.any { it in '\u0980'..'\u09FF' }) banglaFace else if (boldDigits) sansBold else if (keyStyle == 1) sansMedium else sansFace

    /** Vowel signs / hasanta drawn on a no-break space so no dotted circle appears (display only; output is untouched). */
    private val dispCache = HashMap<String, String>()
    private val langRect = RectF()
    private val globe: android.graphics.drawable.Drawable? by lazy { runCatching { context.getDrawable(R.drawable.lc_globe)?.mutate() }.getOrNull() }
    private val iconCache = HashMap<Int, android.graphics.drawable.Drawable?>()
    private fun ic(id: Int) = iconCache.getOrPut(id) { runCatching { context.getDrawable(id)?.mutate() }.getOrNull() }
    private fun enterIcon(): Int = when (enterLabel) {
        "🔍" -> R.drawable.lc_search; "➤" -> R.drawable.lc_send; "➜" -> R.drawable.lc_arrow_right
        "⇥" -> R.drawable.lc_arrow_right; "✓" -> R.drawable.lc_check; else -> R.drawable.lc_corner_down_left
    }
    /** full-background modern key: diagonal gradient + soft top gloss */
    // v3.11: gradients are cached per key geometry + colours (no LinearGradient/RectF allocation in onDraw)
    private class Grad(val a: Int, val b: Int, val sh: Shader)
    private val shaderCache = android.util.LongSparseArray<Grad>()
    private val glossRect = RectF()
    private fun gradKey(c: Canvas, rr: RectF, r: Float, c1: Int, c2: Int, pressed: Boolean, gloss: Int = 0x22FFFFFF) {
        val a = if (pressed) c2 else c1; val b = if (pressed) c1 else c2
        val k = ((rr.left.toInt().toLong() and 0xFFFF) shl 48) or ((rr.top.toInt().toLong() and 0xFFFF) shl 32) or
            ((rr.right.toInt().toLong() and 0xFFFF) shl 16) or (rr.bottom.toInt().toLong() and 0xFFFF)
        var g = shaderCache.get(k)
        if (g == null || g.a != a || g.b != b) {
            if (shaderCache.size() > 64) shaderCache.clear()
            g = Grad(a, b, LinearGradient(rr.left, rr.top, rr.right, rr.bottom, a, b, Shader.TileMode.CLAMP)); shaderCache.put(k, g)
        }
        val sh = g.sh
        paint.shader = sh
        c.drawRoundRect(rr, r, r, paint); paint.shader = null
        if (gloss != 0) { paint.color = gloss; glossRect.set(rr.left + dp(2f), rr.top + dp(1.5f), rr.right - dp(2f), rr.centerY()); c.drawRoundRect(glossRect, r * 0.8f, r * 0.8f, paint) }
    }
    private fun drawIcon(c: Canvas, id: Int, cx: Float, cy: Float, size: Float, tint: Int) {
        val d = ic(id) ?: return
        d.setTint(tint); d.setBounds((cx - size / 2).toInt(), (cy - size / 2).toInt(), (cx + size / 2).toInt(), (cy + size / 2).toInt()); d.draw(c)
    }

    private fun disp(s: String): String = dispCache.getOrPut(s) {
        val f = s.firstOrNull() ?: return@getOrPut s
        val mark = f in '\u09BE'..'\u09CD' || f in '\u0981'..'\u0983' || f == '\u09D7' || f == '\u09BC' || f in '\u09E2'..'\u09E3'
        // v3.17 Arabic harakat (U+064B–U+0652) and dagger alef: shown on a tatweel «ـَ» (output stays the bare mark)
        val arMark = f in '\u064B'..'\u0652' || f == '\u0670'
        if (mark) "\u00A0" + s else if (arMark) "\u0640" + s else s
    }

    private fun drawLabel(c: Canvas, raw: String, cx: Float, cy: Float) {
        val s = disp(raw)
        text.typeface = faceFor(s)
        if (s.isNotEmpty() && s[0] == '\u00A0') {
            // vowel signs have odd side-bearings: center on the real ink bounds, not the advance
            text.getTextBounds(s, 0, s.length, inkBounds)
            val a = text.textAlign; text.textAlign = Paint.Align.LEFT
            c.drawText(s, cx - inkBounds.exactCenterX(), cy - inkBounds.exactCenterY(), text)
            text.textAlign = a
        } else c.drawText(s, cx, cy - (text.descent() + text.ascent()) / 2f, text)
    }
    private val inkBounds = Rect()
    private val tmpRect = RectF()
    private var incogSrc = ""; private var incogOut = ""
    private fun incogLabel(l: String): String { if (l != incogSrc) { incogSrc = l; incogOut = "🕶 $l" }; return incogOut }
    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(a shr 16 and 255, b shr 16 and 255) shl 16) or (ch(a shr 8 and 255, b shr 8 and 255) shl 8) or ch(a and 255, b and 255)
    }

    /** One key; [isPressed] draws its pressed state. Shared by the cached idle bitmap and the live pressed key. */
    private fun drawKey(c: Canvas, k: Key, ri: Int, isPressed: Boolean) {
        // v3.14: half the user's gap on each side (capped so a key never collapses); the touch area stays the full cell
        val mx = minOf(dp(gapHdp) / 2f, k.w * 0.3f); val my = minOf(dp(gapVdp) / 2f, k.h * 0.3f)
        var r = minOf(dp(radiusDp), (k.h - 2 * my) / 2f)
        rect.set(k.x + mx, k.y + my, k.x + k.w - mx, k.y + k.h - my)
        val shp = keyShape
        if (shp == KeyShape.NORMAL) { drawFace(c, k, ri, isPressed, r, true); return }
        // v4.1 key shapes: the face is reshaped (pill, rectangle, round typewriter letters…) over its 3D skirt
        val accentKey = k.type == KType.ENTER || (k.type == KType.SHIFT && shift > 0) || k.type == KType.LANG
        val ft = faceTheme()
        val under = when { isPressed -> ft.keyPressed; accentKey -> ft.accent; isSpecial(k) -> ft.special; else -> ft.key }
        val letter = (k.type == KType.CHAR || k.type == KType.PUNCT) && ri != numberRowIndex
        r = shapes.face(c, shp, rect, dp(radiusDp), letter, under, theme.text, theme.dark, isPressed)
        val clipped = shapes.clip(c, shp, rect)
        drawFace(c, k, ri, isPressed, r, !KeyShape.ownShadow(shp))
        if (clipped) c.restore()
        shapes.outline(c, shp, rect, r, ft.border, theme.dark, theme.text)
    }

    /** The key face in [rect] with corner [r] (the v4.0 drawing); [shadow] = draw the soft drop shadow. */
    private fun drawFace(c: Canvas, k: Key, ri: Int, isPressed: Boolean, r: Float, shadow: Boolean) {
        val ft = faceTheme()
        val accentKey = k.type == KType.ENTER || (k.type == KType.SHIFT && shift > 0)
        val fill = when {
            isPressed -> ft.keyPressed
            accentKey -> theme.accent
            isSpecial(k) -> ft.special
            else -> ft.key
        }
        val modern = keyStyle == 1 && keyShape != KeyShape.FLAT
        if (ft.shadow != 0 && shadow) { val o = if (modern) dp(1.6f) else dp(1.2f); paint.color = ft.shadow; rect.offset(0f, o); c.drawRoundRect(rect, r, r, paint); rect.offset(0f, -o) }
        if (k.type == KType.ENTER || k.type == KType.SHIFT || k.type == KType.DELETE) {
            val brass1 = theme.accent; val brass2 = blend(theme.accent, 0xFF000000.toInt(), 0.24f)
            val sp1 = blend(ft.special, 0xFFFFFFFF.toInt(), 0.06f); val sp2 = blend(ft.special, 0xFF000000.toInt(), 0.10f)
            val gold = k.type == KType.ENTER || (k.type == KType.SHIFT && shift > 0)
            if (gold) gradKey(c, rect, r, brass1, brass2, isPressed)
            else {
                if ((ft.special ushr 24) != 0xFF) { paint.color = if (isPressed) ft.keyPressed else ft.special; if (paint.color != 0) c.drawRoundRect(rect, r, r, paint) }
                else gradKey(c, rect, r, if (isPressed) ft.keyPressed else sp1, if (isPressed) ft.keyPressed else sp2, false, 0x0FFFFFFF)
                if (borders && ft.border != 0) { stroke.color = ft.border; c.drawRoundRect(rect, r, r, stroke) }
            }
            val tint = if (gold) theme.accentText else theme.text
            val icon = when (k.type) {
                KType.ENTER -> enterIcon()
                KType.SHIFT -> if (shift == 2) R.drawable.lc_arrow_big_up_dash else R.drawable.lc_arrow_big_up
                else -> R.drawable.lc_delete
            }
            drawIcon(c, icon, rect.centerX(), rect.centerY(), dp(21f), tint)
            if (k.type == KType.SHIFT && shift == 2) { paint.color = tint; c.drawCircle(rect.centerX(), rect.bottom - dp(6f), dp(1.8f), paint) }
            return
        }
        if (ri == numberRowIndex && k.type == KType.CHAR) {
            // v3.15 number row: a full, filled key (soft top-to-bottom gradient like the other keys) with bold digits
            val top = if (isPressed) ft.keyPressed else Themes.lift(ft.key, theme.text, theme.dark)
            val bot = if (isPressed) ft.keyPressed else ft.key
            gradKey(c, rect, r, top, bot, false, 0)
            if (borders && ft.border != 0) { stroke.color = ft.border; c.drawRoundRect(rect, r, r, stroke) }
            val d = labelFor(k)
            text.color = theme.text
            text.textSize = sp(19f) * textScale
            boldDigits = true; text.isFakeBoldText = false // v4.0: no faux-bold Bangla
            if (!isPressed) { k.lx = rect.centerX(); k.ly = rect.centerY(); k.ls = text.textSize }
            if (!rgbLabels) drawLabel(c, d, rect.centerX(), rect.centerY())
            boldDigits = false; text.isFakeBoldText = false
            return
        }
        // v3.24 modern keys: a soft top-lit gradient instead of a flat fill, medium-weight Latin letters
        if (modern && !accentKey && (fill ushr 24) == 0xFF) gradKey(c, rect, r, if (isPressed) fill else Themes.lift(fill, theme.text, theme.dark), fill, false, 0)
        else { paint.color = fill; c.drawRoundRect(rect, r, r, paint) }
        if (borders && ft.border != 0 && !accentKey) { stroke.color = ft.border; c.drawRoundRect(rect, r, r, stroke) }
        val lbl = labelFor(k)
        text.color = if (accentKey) theme.accentText else theme.text
        text.isFakeBoldText = false
        text.textSize = when {
            k.type == KType.SPACE -> sp(12.5f)
            lbl.codePointCount(0, lbl.length) >= 3 && k.type != KType.CHAR -> sp(14f)
            ri == numberRowIndex -> sp(16f) * textScale
            k.type == KType.CHAR && lbl.any { it in '\u0980'..'\u09FF' } -> sp(23f) * textScale
            else -> sp(21f) * textScale
        }
        if (k.type == KType.LANG) {
            // modern language key: solid brass gradient fill, globe + layout name, soft highlight
            val lr = langRect; lr.set(rect)
            gradKey(c, lr, r, theme.accent, blend(theme.accent, 0xFF000000.toInt(), 0.24f), isPressed)
            val fg = theme.accentText
            text.textSize = if (lbl.length > 6) sp(10.5f) else sp(12f)
            text.typeface = faceFor(lbl); text.isFakeBoldText = lbl.none { it in '\u0980'..'\u09FF' }
            val gs = dp(15f); val tw = text.measureText(lbl); val gap = dp(5f)
            val g = globe
            if (g != null && gs + gap + tw <= lr.width() - dp(10f)) {
                // one line: globe then name, centered as a group
                val sx = lr.centerX() - (gs + gap + tw) / 2f
                g.setTint(fg); g.setBounds(sx.toInt(), (lr.centerY() - gs / 2).toInt(), (sx + gs).toInt(), (lr.centerY() + gs / 2).toInt()); g.draw(c)
                text.color = fg; drawLabel(c, lbl, sx + gs + gap + tw / 2f, lr.centerY())
            } else {
                if (g != null) { val gx = lr.centerX(); val gy = lr.centerY() - dp(7f); g.setTint(fg); g.setBounds((gx - gs / 2).toInt(), (gy - gs / 2).toInt(), (gx + gs / 2).toInt(), (gy + gs / 2).toInt()); g.draw(c) }
                text.textSize = if (lbl.length > 5) sp(9.5f) else sp(11f)
                text.color = fg; drawLabel(c, lbl, lr.centerX(), lr.centerY() + dp(10f))
            }
            text.isFakeBoldText = false
        } else if (k.type == KType.SPACE) {
            text.color = theme.hint
            drawLabel(c, if (incognito) incogLabel(lbl) else lbl, rect.centerX(), rect.centerY())
            // brass underline like the MatraKi pill
            paint.color = theme.accent; val lw = dp(22f)
            c.drawRoundRect(rect.centerX() - lw / 2, rect.bottom - dp(7f), rect.centerX() + lw / 2, rect.bottom - dp(5f), dp(1f), dp(1f), paint)
        } else {
            if (!isPressed) { k.lx = rect.centerX(); k.ly = rect.centerY(); k.ls = text.textSize }
            // v4.1 RGB-wave labels: letters are drawn live over the cached keys (see onDraw)
            if (!(rgbLabels && (k.type == KType.CHAR || k.type == KType.PUNCT))) drawLabel(c, lbl, rect.centerX(), rect.centerY())
        }
        val hint = if (showHints && (k.type == KType.CHAR || k.type == KType.PUNCT)) k.hint(shift > 0) else null
        if (hint != null && hint != lbl && ri != numberRowIndex) {
            text.textSize = if (hint.codePointAt(0) > 0x2000 && hint[0] !in '\u0980'..'\u09FF') sp(8f) else sp(10f)
            text.color = theme.hint; text.typeface = faceFor(hint)
            drawLabel(c, hint, rect.right - dp(10f), rect.top + dp(9.5f))
        }
    }

    private fun drawBase(c: Canvas) {
        c.drawColor(theme.bg)
        stroke.strokeWidth = dp(1f)
        if (backlight != Backlight.OFF) drawGlow(c)
        for (ri in rows.indices) { val row = rows[ri]; for (ki in row.indices) drawKey(c, row[ki], ri, false) }
        if (backlight != Backlight.OFF && !Backlight.animated(backlight)) for (row in rows) for (k in row) drawRim(c, k, 0)
        if (oneHand != 0) {
            paint.color = theme.special; c.drawRect(sidePanel, paint)
            text.color = theme.accent; text.textSize = sp(22f)
            drawLabel(c, "⇆", sidePanel.centerX(), sidePanel.top + sidePanel.height() * 0.2f)
            // v3.12: floating keyboard switch (one-handed side panel)
            drawLabel(c, "⧉", sidePanel.centerX(), sidePanel.top + sidePanel.height() * 0.5f)
            drawLabel(c, "⤢", sidePanel.centerX(), sidePanel.top + sidePanel.height() * 0.8f)
        }
    }

    private fun rowOf(k: Key): Int = k.row

    override fun onDraw(c: Canvas) {
        val w = width; val h = height
        if (w <= 0 || h <= 0) return
        var bmp = baseBmp
        if (bmp == null || bmp.width != w || bmp.height != h) {
            bmp = try { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) } catch (_: Throwable) { null }
            baseBmp = bmp; baseCanvas = bmp?.let { Canvas(it) }; baseValid = false
        }
        val bc = baseCanvas
        val live = pressed?.takeIf { popupKey == null && !gliding }
        // v3.16 «পপ»: the animating key is drawn live (scaled) until its short burst ends, pressed or not
        val ak = animKey
        val at = if (ak != null) animT() else 1f
        val popK = if (ak != null && animStyle == KeyAnim.POP && (at < 1f || animUp == 0L)) ak else null
        val popS = if (popK != null) KeyAnim.popScale(at) else 1f
        if (bmp == null || bc == null) { drawBase(c); if (live != null) drawKey(c, live, rowOf(live), true) }
        else {
            if (!baseValid) { bmp.eraseColor(0); drawBase(bc); baseValid = true }
            if (live == null && popK == null) c.drawBitmap(bmp, 0f, 0f, null)
            else {
                c.save()
                if (live != null) clipOutKey(c, live)
                if (popK != null && popK !== live) clipOutKey(c, popK)
                c.drawBitmap(bmp, 0f, 0f, null)
                c.restore()
                if (popK != null && popK !== live) drawCell(c, popK, false, popS)
                if (live != null) drawCell(c, live, true, if (live === popK) popS else 1f)
            }
        }
        if (Backlight.animated(backlight)) {
            val tm = android.os.SystemClock.uptimeMillis()
            for (row in rows) for (k in row) drawRim(c, k, tm)
            postInvalidateDelayed(40)
        }
        if (ak != null) {
            if (animUp != 0L && at >= 1f) animKey = null
            else { drawAnim(c, ak, at); if (KeyAnim.needsFrame(at, animUp != 0L)) postInvalidateOnAnimation() }
        }
        if (rgbLabels) drawRgbLabels(c)
        val r = dp(radiusDp)
        if (gn > 1 && glideTrail) {
            trail.color = theme.accent; trail.strokeWidth = dp(5f); trail.alpha = 200
            c.drawPath(trailPath, trail)
        }
        val p = pressed
        if (showPreview && p != null && popupKey == null && !cursorMode && !gliding && (p.type == KType.CHAR || p.type == KType.PUNCT)) {
            // v4.1 popup shape: auto follows the key shape, or the user's own (rectangle, large, pill…)
            val ps = PopupShape.resolve(popupShape, keyShape)
            val pw = p.w * PopupShape.previewW(ps); val ph = p.h * PopupShape.previewH(ps)
            val top = (p.y - ph + dp(8f)).coerceAtLeast(0f)
            val left = (p.x + p.w / 2 - pw / 2).coerceIn(0f, (width - pw).coerceAtLeast(0f))
            rect.set(left, top, left + pw, top + ph)
            val pr = PopupShape.radius(ps, pw, ph, r, resources.displayMetrics.density)
            paint.color = theme.shadow; rect.offset(0f, dp(2f)); c.drawRoundRect(rect, pr, pr, paint); rect.offset(0f, -dp(2f))
            paint.color = (theme.key and 0x00FFFFFF) or 0xFF000000.toInt(); c.drawRoundRect(rect, pr, pr, paint)
            stroke.color = theme.accent; c.drawRoundRect(rect, pr, pr, stroke)
            if (ps == PopupShape.LARGE_RECT || ps == PopupShape.LARGE_ROUND) rect.bottom = rect.top + rect.height() * 0.62f
            text.textSize = sp(30f); text.color = theme.text
            drawLabel(c, (if (swipedUp) swipeChar(p) else null) ?: labelFor(p), rect.centerX(), rect.centerY())
        }
        if (popupKey != null) {
            val ps = PopupShape.resolve(popupShape, keyShape); val dn = resources.displayMetrics.density
            val rr = PopupShape.radius(ps, popupRect.width(), popupRect.height(), r, dn)
            paint.color = theme.shadow; val pr = tmpRect; pr.set(popupRect); pr.offset(0f, dp(3f)); c.drawRoundRect(pr, rr, rr, paint)
            paint.color = (theme.key and 0x00FFFFFF) or 0xFF000000.toInt(); c.drawRoundRect(popupRect, rr, rr, paint)
            stroke.color = theme.border; c.drawRoundRect(popupRect, rr, rr, stroke)
            val cw = popupRect.width() / popupItems.size
            for (i in popupItems.indices) { val s = popupItems[i]
                val cell = tmpRect; cell.set(popupRect.left + i * cw, popupRect.top, popupRect.left + (i + 1) * cw, popupRect.bottom)
                if (i == popupSel) { paint.color = theme.accent; cell.inset(dp(2f), dp(2f)); val cr = PopupShape.radius(ps, cell.width(), cell.height(), r, dn); c.drawRoundRect(cell, cr, cr, paint) }
                text.color = if (i == popupSel) theme.accentText else theme.text
                text.textSize = if (s.length > 2) sp(15f) else sp(22f)
                drawLabel(c, s, cell.centerX(), cell.centerY())
            }
        }
        if (cursorMode) {
            text.textSize = sp(12f); text.color = theme.accent
            pressed?.let { drawLabel(c, "◀  কার্সর  ▶", it.x + it.w / 2, it.y + it.h / 2) }
        }
    }

    /** v4.1 «RGB Wave»: every letter in one sliding rainbow shader (made once per width; the matrix moves it). */
    private fun drawRgbLabels(c: Canvas) {
        val w = width
        var sh = rgbShader
        if (sh == null || rgbW != w || rgbDark != theme.dark) {
            sh = LinearGradient(0f, 0f, w * 0.8f, 0f, RgbLabels.stops(theme.dark), null, Shader.TileMode.MIRROR)
            rgbShader = sh; rgbW = w; rgbDark = theme.dark
        }
        rgbMatrix.setTranslate(RgbLabels.shift(android.os.SystemClock.uptimeMillis(), w * 1.6f, animScale), 0f)
        sh.setLocalMatrix(rgbMatrix)
        text.shader = sh; text.color = 0xFF000000.toInt(); text.isFakeBoldText = false
        for (row in rows) for (k in row) {
            if ((k.type != KType.CHAR && k.type != KType.PUNCT) || k.ls <= 0f) continue
            if (k === popupKey) continue
            text.textSize = k.ls
            drawLabel(c, labelFor(k), k.lx, k.ly)
        }
        text.shader = null
        if (KeyAnim.sane(animScale) != 0f) postInvalidateDelayed(RgbLabels.FRAME_MS)
    }

    private fun clipOutKey(c: Canvas, k: Key) {
        cellRect.set(k.x, k.y, k.x + k.w, k.y + k.h)
        if (android.os.Build.VERSION.SDK_INT >= 26) c.clipOutRect(cellRect) else @Suppress("DEPRECATION") c.clipRect(cellRect, Region.Op.DIFFERENCE)
    }
    /** One key drawn live over its own cell (pressed state and/or the «পপ» scale). */
    private fun drawCell(c: Canvas, k: Key, isPressed: Boolean, scale: Float) {
        cellRect.set(k.x, k.y, k.x + k.w, k.y + k.h)
        c.save(); c.clipRect(cellRect); c.drawColor(theme.bg); c.restore()
        stroke.strokeWidth = dp(1f)
        // v3.17: a «পপ» key may grow a little past its cell (into the gap), so the scaled key is not clipped
        c.save()
        if (scale != 1f) c.scale(scale, scale, cellRect.centerX(), cellRect.centerY())
        drawKey(c, k, rowOf(k), isPressed)
        if (backlight != Backlight.OFF && !Backlight.animated(backlight)) drawRim(c, k, 0)
        c.restore()
    }
    /** Ripple / glow / sparkle over key [k] at progress [t] (0..1); preallocated paints only ([KeyAnimPainter]). */
    private fun drawAnim(c: Canvas, k: Key, t: Float) {
        if (animStyle == KeyAnim.POP || animStyle == KeyAnim.NONE) return
        val mx = minOf(dp(gapHdp) / 2f, k.w * 0.3f); val my = minOf(dp(gapVdp) / 2f, k.h * 0.3f)
        val r = minOf(dp(radiusDp), (k.h - 2 * my) / 2f)
        animRect.set(k.x + mx, k.y + my, k.x + k.w - mx, k.y + k.h - my)
        animPainter.draw(c, animStyle, animRect, r, animX, animY, t, theme.accent)
    }

    private fun keyAt(x: Float, y: Float): Key? {
        grid?.let { return it.find(x, y) }
        for (row in rows) for (k in row) if (x >= k.x && x < k.x + k.w && y >= k.y && y < k.y + k.h) return k
        var best: Key? = null; var bd = Float.MAX_VALUE
        for (row in rows) for (k in row) {
            val dx = (k.x + k.w / 2) - x; val dy = (k.y + k.h / 2) - y; val d = dx * dx + dy * dy
            if (d < bd) { bd = d; best = k }
        }
        return best
    }

    fun letterCenters(): Map<Char, Pair<Float, Float>> {
        centersCache?.let { return it }
        val m = HashMap<Char, Pair<Float, Float>>()
        for (row in rows) for (k in row) if (k.type == KType.CHAR && k.label.length == 1 && k.label[0] in 'a'..'z') m[k.label[0]] = (k.x + k.w / 2) to (k.y + k.h / 2)
        centersCache = m
        return m
    }
    private fun letterWidth(): Float {
        if (letterW > 0f) return letterW
        var sum = 0f; var n = 0
        for (row in rows) for (k in row) if (isLetterKey(k)) { sum += k.w; n++ }
        letterW = if (n > 0) sum / n else 0f
        return letterW
    }

    private val longPressRunnable = Runnable { onLongPress() }
    private val repeatRunnable = object : Runnable {
        override fun run() {
            val k = pressed ?: return
            if (k.type == KType.DELETE && !deleteSwipe) { repeated = true; listener.onSpecial(k); h.postDelayed(this, deleteRepeatMs) }
        }
    }

    private fun onLongPress() {
        val k = pressed ?: return
        if (cursorMode || deleteSwipe || gliding) return
        when (k.type) {
            KType.CHAR, KType.PUNCT -> {
                val items = (if (shift > 0) k.shiftPopup else k.popup).filter { it.isNotEmpty() }
                if (items.isEmpty()) return
                popupItems = items; popupKey = k; popupSel = 0
                val cw = k.w.coerceAtMost(dp(44f)); val pw = cw * items.size
                val left = (k.x + k.w / 2 - cw / 2).coerceIn(0f, (width - pw).coerceAtLeast(0f))
                val ph = k.h * PopupShape.rowH(PopupShape.resolve(popupShape, keyShape))
                val top = (k.y - ph * 1.05f).coerceAtLeast(0f)
                popupRect.set(left, top, left + pw, top + ph)
                listener.feedback(k); invalidate()
            }
            KType.SPACE, KType.LANG, KType.ENTER, KType.SYMBOLS -> { listener.feedback(k); listener.onLongSpecial(k); pressed = null; invalidate(); consumed = true }
            else -> {}
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (oneHand != 0 && sidePanel.contains(e.x, e.y)) {
                    val f = (e.y - sidePanel.top) / sidePanel.height().coerceAtLeast(1f)
                    listener.onOneHand(if (f < 0.35f) 1 else if (f < 0.65f) 2 else 0); return true
                }
                startPointer(e, 0)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (gliding) return true
                if (pressed != null) release()
                startPointer(e, e.actionIndex)
            }
            MotionEvent.ACTION_MOVE -> {
                val idx = e.findPointerIndex(pointerId); if (idx < 0) return true
                if (gliding) for (hI in 0 until e.historySize) addGlide(e.getHistoricalX(idx, hI), e.getHistoricalY(idx, hI))
                move(e.getX(idx), e.getY(idx))
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (e.getPointerId(e.actionIndex) == pointerId) {
                    release()
                    // v4.7 (I15): a finger still down takes over instead of going dead; it is marked
                    // consumed so its already-typed key is not typed again unless it slides to a new key
                    if (e.pointerCount > 1) {
                        val rest = (0 until e.pointerCount).firstOrNull { it != e.actionIndex }
                        if (rest != null) { startPointer(e, rest); consumed = true }
                    }
                }
            }
            MotionEvent.ACTION_UP -> { if (pressed != null || gliding) release() }
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        return true
    }

    private fun startPointer(e: MotionEvent, index: Int) {
        pointerId = e.getPointerId(index)
        downX = e.getX(index); downY = e.getY(index)
        val k0 = keyAt(downX, downY) ?: return
        val k = resolveTap(downX, downY, k0)
        pressed = k; cursorMode = false; deleteSwipe = false; repeated = false; consumed = false; gliding = false
        origKey = k; origX = downX; origY = downY; swipedUp = false
        popupKey = null
        h.removeCallbacksAndMessages(null)
        gn = 0; trailPath.reset()
        if (animStyle != KeyAnim.NONE && animMs > 0) { animKey = k; animStart = android.os.SystemClock.uptimeMillis(); animUp = 0L; animX = downX; animY = downY }
        // v3.20: the pressed key is scheduled for drawing first; the haptic / sound call (a binder call to the
        // vibrator service) comes after, so it never delays the frame that shows the press
        invalidate()
        if (k.type == KType.DELETE) h.postDelayed(repeatRunnable, 380) else h.postDelayed(longPressRunnable, longPressMs)
        listener.feedback(k)
    }

    private fun addGlide(x: Float, y: Float) {
        if (gn > 0 && hypot(x - gx[gn - 1], y - gy[gn - 1]) < dp(4f)) return
        if (gn >= gx.size) return
        gx[gn] = x; gy[gn] = y
        if (gn == 0) trailPath.moveTo(x, y) else trailPath.lineTo(x, y)
        gn++
    }

    private fun isLetterKey(k: Key) = k.type == KType.CHAR && k.label.length == 1 && k.label[0] in 'a'..'z'

    private fun move(x: Float, y: Float) {
        val k = pressed ?: return
        if (gliding) { addGlide(x, y); invalidate(); return }
        if (popupKey != null) {
            val cw = popupRect.width() / popupItems.size
            val sel = ((x - popupRect.left) / cw).toInt().coerceIn(0, popupItems.size - 1)
            if (sel != popupSel) { popupSel = sel; invalidate() }
            return
        }
        val dx = x - downX
        if (k.type == KType.SPACE) {
            if (spaceCursor && !cursorMode && abs(dx) > dp(18f)) { cursorMode = true; cursorAnchor = x; h.removeCallbacks(longPressRunnable); invalidate() }
            if (cursorMode) {
                val step = dp(11f)
                while (x - cursorAnchor > step) { listener.onCursor(1); cursorAnchor += step }
                while (cursorAnchor - x > step) { listener.onCursor(-1); cursorAnchor -= step }
            }
            return
        }
        if (k.type == KType.DELETE) {
            if (swipeDelete && !deleteSwipe && dx < -dp(45f)) { deleteSwipe = true; h.removeCallbacks(repeatRunnable); invalidate() }
            return
        }
        if (isSpecial(k)) return
        val ok = origKey
        if (swipedUp) return
        if (swipeUp && ok != null && origY - y > ok.h * 0.6f && abs(x - origX) < ok.w * 0.9f && swipeChar(ok) != null && !(glideEnabled && isLetterKey(ok))) {
            swipedUp = true; pressed = ok; h.removeCallbacks(longPressRunnable); invalidate(); return
        }
        if (glideEnabled && isLetterKey(k) && hypot(dx, y - downY) > k.w * 0.75f) {
            gliding = true; h.removeCallbacks(longPressRunnable)
            gn = 0; trailPath.reset(); addGlide(downX, downY); addGlide(x, y); invalidate(); return
        }
        val nk = keyAt(x, y)
        if (nk != null && nk !== k && (abs(dx) > dp(10f) || abs(y - downY) > dp(10f))) {
            pressed = nk; downX = x; downY = y; consumed = false // v4.7 (I15)
            if (animKey != null && animUp == 0L) { animKey = nk; animStart = android.os.SystemClock.uptimeMillis(); animX = x; animY = y }
            h.removeCallbacks(longPressRunnable); h.postDelayed(longPressRunnable, longPressMs); invalidate()
        }
    }

    private fun release() {
        h.removeCallbacksAndMessages(null)
        animRelease()
        if (gliding) {
            gliding = false; pressed = null
            // a short straight swipe up from a letter is the swipe-up alternate, not a glide word
            val ok = origKey
            if (swipeUp && ok != null && gn >= 2) {
                var maxDx = 0f; for (i in 0 until gn) maxDx = maxOf(maxDx, abs(gx[i] - origX))
                val rise = origY - gy[gn - 1]
                val ch = swipeChar(ok)
                if (ch != null && maxDx < ok.w * 0.9f && rise > ok.h * 0.6f && rise < ok.h * 1.6f) {
                    gn = 0; trailPath.reset(); listener.onText(ch); invalidate(); return
                }
            }
            val cs = letterCenters()
            val kw = letterWidth()
            listener.onGesture(gx.copyOf(gn), gy.copyOf(gn), gn, cs, kw)
            h.postDelayed(fadeRunnable, 220); invalidate(); return
        }
        val k = pressed
        if (k != null && !consumed) {
            when {
                popupKey != null -> popupItems.getOrNull(popupSel)?.let { listener.onText(it) }
                swipedUp -> swipeChar(k)?.let { listener.onText(it) }
                cursorMode -> {}
                deleteSwipe -> listener.onDeleteWord()
                k.type == KType.DELETE -> { if (!repeated) listener.onSpecial(k); deletedTap = lastTapChar != null && !repeated }
                k.type == KType.CHAR -> { if (k === origKey) learnTap(k, origX, origY) else lastTapChar = null; listener.onText(labelFor(k)) }
                else -> listener.onSpecial(k)
            }
        }
        pressed = null; popupKey = null; cursorMode = false; deleteSwipe = false; consumed = false; swipedUp = false
        invalidate()
    }

    private fun cancelAll() {
        animRelease(); h.removeCallbacksAndMessages(null)
        pressed = null; popupKey = null; cursorMode = false; gliding = false; gn = 0; trailPath.reset()
        pointerId = -1; repeated = false; consumed = false; deleteSwipe = false; swipedUp = false; origKey = null
        invalidate()
    }
}
