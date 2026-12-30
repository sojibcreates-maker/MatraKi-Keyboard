package com.sojib.matraki

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * v4.1 drawing: key shapes ([ShapePainter], shared by the keyboard and the Settings previews), the toolbar rim
 * ([RimPainter]), the all-tools panel with its Hold & drag toolbar editor ([ToolsView]), the QR / secret-message panel
 * ([InfoPanel]) and the Settings previews. Paints, paths and shaders are made once; a frame allocates nothing.
 */
class ShapePainter(private val density: Float) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val tmp = RectF()
    private fun dp(v: Float) = v * density
    /** v4.2: face paths (squircle, hexagon, cut corners, cyber) made once per shape and key size, drawn translated. */
    private val paths = HashMap<Long, Path>()
    private var cur: Path? = null
    private var curX = 0f; private var curY = 0f
    private val squircle by lazy { KeyShape.squirclePoints() }
    private fun cached(shape: Int, w: Float, h: Float): Path {
        val k = (shape.toLong() shl 48) or ((w * 4f).toLong().coerceIn(0, 0xFFFFFF) shl 24) or (h * 4f).toLong().coerceIn(0, 0xFFFFFF)
        paths[k]?.let { return it }
        if (paths.size > 96) paths.clear()
        val q = Path()
        fun poly(pt: FloatArray) { q.moveTo(pt[0] * w, pt[1] * h); var i = 2; while (i < pt.size) { q.lineTo(pt[i] * w, pt[i + 1] * h); i += 2 }; q.close() }
        when (shape) {
            KeyShape.CYBER -> { val c = KeyShape.chamfer(w, h); q.moveTo(0f, 0f); q.lineTo(w - c, 0f); q.lineTo(w, c); q.lineTo(w, h); q.lineTo(c, h); q.lineTo(0f, h - c); q.close() }
            KeyShape.HEXAGON -> poly(KeyShape.hexPoints(w, h))
            KeyShape.OCTAGON -> poly(KeyShape.octPoints(w, h))
            else -> {
                // squircle: a superellipse over the short side, stretched flat along the long one
                val m = minOf(w, h); val sq = squircle; val n = sq.size / 2
                for (i in 0 until n) {
                    var x = sq[i * 2] * m; var y = sq[i * 2 + 1] * m
                    if (w > m) { if (x > m / 2f) x += w - m }
                    if (h > m) { if (y > m / 2f) y += h - m }
                    if (i == 0) q.moveTo(x, y) else q.lineTo(x, y)
                }
                q.close()
            }
        }
        paths[k] = q; return q
    }
    /** How many face paths are cached (tests / perf checks). */
    val cachedPaths: Int get() = paths.size

    /** The darker skirt colour under a 3D key face (keeps the face's alpha, for photo themes). */
    fun skirt(fill: Int, dark: Boolean, shape: Int): Int {
        val k = when (shape) { KeyShape.PIXEL -> if (dark) 0.55f else 0.38f; KeyShape.SOFT3D -> if (dark) 0.38f else 0.16f; KeyShape.MECH -> if (dark) 0.52f else 0.30f; else -> if (dark) 0.48f else 0.26f }
        fun ch(v: Int) = (v * (1f - k)).toInt().coerceIn(0, 255)
        return (fill and 0xFF000000.toInt()) or (ch(fill shr 16 and 255) shl 16) or (ch(fill shr 8 and 255) shl 8) or ch(fill and 255)
    }
    /** The metal ring of a typewriter key. */
    fun ring(fill: Int, text: Int, dark: Boolean): Int {
        fun mix(a: Int, b: Int, t: Float) = (a + (b - a) * t).toInt().coerceIn(0, 255)
        val t = if (dark) 0.35f else 0.45f
        return (0xFF shl 24) or (mix(fill shr 16 and 255, text shr 16 and 255, t) shl 16) or (mix(fill shr 8 and 255, text shr 8 and 255, t) shl 8) or mix(fill and 255, text and 255, t)
    }

    /**
     * Turns [rect] (the key's visible box) into the face of [shape] and draws what lies under it (3D skirt, typewriter
     * ring, neumorphic light and shade). Returns the face's corner radius. [letter] = a letter key (round letters).
     */
    fun face(c: Canvas, shape: Int, rect: RectF, userR: Float, letter: Boolean, fill: Int, text: Int, dark: Boolean, pressed: Boolean): Float {
        if (KeyShape.round(shape, letter)) {
            val d = minOf(rect.width(), rect.height()); val cx = rect.centerX(); val cy = rect.centerY()
            rect.set(cx - d / 2f, cy - d / 2f, cx + d / 2f, cy + d / 2f)
        }
        val depth = dp(KeyShape.depthDp(shape))
        val r = KeyShape.radius(shape, userR, rect.width(), rect.height() - depth, density)
        if (depth > 0f) {
            p.color = skirt(fill, dark, shape)
            if (shape == KeyShape.PIXEL) c.drawRect(rect, p) else c.drawRoundRect(rect, r, r, p)
            if (pressed) { rect.top += depth * 0.7f; rect.bottom -= depth * 0.3f } else rect.bottom -= depth
            if (shape == KeyShape.KEYCAP && !pressed) rect.inset(dp(1.2f), 0f)
            // mechanical: the sculpted top sits inside the cap (sides and a sliver of the top show the cap's body)
            if (shape == KeyShape.MECH) { rect.left += dp(2.6f); rect.right -= dp(2.6f); rect.top += dp(1f) }
        }
        if (shape == KeyShape.NEUMORPH && !pressed) {
            val o = dp(2.2f)
            p.color = if (dark) 0x8C000000.toInt() else 0x33223355
            tmp.set(rect); tmp.offset(o, o); c.drawRoundRect(tmp, r, r, p)
            p.color = if (dark) 0x14FFFFFF else 0xD9FFFFFF.toInt()
            tmp.set(rect); tmp.offset(-o * 0.8f, -o * 0.8f); c.drawRoundRect(tmp, r, r, p)
        }
        if (shape == KeyShape.TYPEWRITER) {
            p.color = ring(fill, text, dark); c.drawRoundRect(rect, r, r, p)
            rect.inset(dp(2.4f), dp(2.4f))
            return minOf(rect.width(), rect.height()) / 2f
        }
        return r
    }
    /** Path-faced shapes (cyber, squircle, hexagon, cut corners): the face is clipped to its path (caller restores). */
    fun clip(c: Canvas, shape: Int, rect: RectF): Boolean {
        if (!KeyShape.pathFace(shape)) { cur = null; return false }
        val q = cached(shape, rect.width(), rect.height()); cur = q; curX = rect.left; curY = rect.top
        c.save(); c.translate(curX, curY); c.clipPath(q); c.translate(-curX, -curY); return true
    }
    private fun strokeCur(c: Canvas) { val q = cur ?: return; c.save(); c.translate(curX, curY); c.drawPath(q, s); c.restore() }
    /** Edges that belong to the shape (path outlines, pixel frame, top lights, glass rim, bubble gloss). */
    fun outline(c: Canvas, shape: Int, rect: RectF, r: Float, border: Int, dark: Boolean, text: Int = if (dark) -1 else 0xFF000000.toInt()) {
        when (shape) {
            KeyShape.CYBER -> { s.strokeWidth = dp(1.3f); s.color = if (border != 0) border else 0x55888888; strokeCur(c) }
            KeyShape.HEXAGON, KeyShape.OCTAGON -> { s.strokeWidth = dp(1.2f); s.color = if (border != 0) border else (text and 0x00FFFFFF) or 0x3D000000; strokeCur(c) }
            KeyShape.SQUIRCLE -> if (border != 0) { s.strokeWidth = dp(1f); s.color = border; strokeCur(c) }
            KeyShape.PIXEL -> { s.strokeWidth = dp(1.5f); s.color = if (dark) 0xCC000000.toInt() else 0x99000000.toInt(); c.drawRect(rect, s) }
            KeyShape.KEYCAP, KeyShape.SOFT3D -> {
                s.strokeWidth = dp(1f); s.color = if (dark) 0x1FFFFFFF else 0x66FFFFFF
                c.drawLine(rect.left + r, rect.top + dp(1f), rect.right - r, rect.top + dp(1f), s)
            }
            KeyShape.MECH -> {
                s.strokeWidth = dp(1f); s.color = if (dark) 0x26FFFFFF else 0x80FFFFFF.toInt()
                c.drawLine(rect.left + r, rect.top + dp(1f), rect.right - r, rect.top + dp(1f), s)
                // the dish of a sculpted keycap: a faint inner ring
                s.color = if (dark) 0x1AFFFFFF else 0x14000000
                tmp.set(rect); tmp.inset(dp(3f), dp(3f)); if (tmp.width() > 0f && tmp.height() > 0f) c.drawRoundRect(tmp, r, r, s)
            }
            KeyShape.OUTLINE -> { s.strokeWidth = dp(1.5f); s.color = (text and 0x00FFFFFF) or 0x99000000.toInt(); tmp.set(rect); tmp.inset(dp(0.75f), dp(0.75f)); c.drawRoundRect(tmp, r, r, s) }
            KeyShape.GLASS -> {
                s.strokeWidth = dp(1f); s.color = if (dark) 0x40FFFFFF else 0xE6FFFFFF.toInt()
                tmp.set(rect); tmp.inset(dp(0.5f), dp(0.5f)); c.drawRoundRect(tmp, r, r, s)
                s.color = if (dark) 0x33FFFFFF else 0xFFFFFFFF.toInt()
                c.drawLine(rect.left + r, rect.top + dp(1.2f), rect.right - r, rect.top + dp(1.2f), s)
            }
            KeyShape.BUBBLE -> {
                // a small shine on the bubble's upper left
                p.color = if (dark) 0x26FFFFFF else 0x99FFFFFF.toInt()
                val gw = rect.width() * 0.34f; val gh = rect.height() * 0.2f
                tmp.set(rect.left + rect.width() * 0.16f, rect.top + rect.height() * 0.1f, rect.left + rect.width() * 0.16f + gw, rect.top + rect.height() * 0.1f + gh)
                c.drawOval(tmp, p)
            }
        }
    }
}

/**
 * «টুলবার আউটলাইন কানেক্টর»: the rim along the toolbar's top edge. One gradient shader per width, slid with a reused
 * matrix; the liquid wave reuses one path. [draw] returns true when another frame is wanted.
 */
class RimPainter(private val density: Float) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val f = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val m = Matrix()
    private var shader: Shader? = null
    private var shW = 0f; private var shStyle = -1
    private var pathW = 0f; private var pathH = 0f; private var pathStyle = -1
    private fun dp(v: Float) = v * density
    private val snowX = floatArrayOf(0.06f, 0.17f, 0.29f, 0.38f, 0.51f, 0.62f, 0.71f, 0.83f, 0.92f, 0.45f)

    private fun build(w: Float, h: Float, style: Int, ph: Float) {
        val inset = dp(2f); val top = dp(1.6f); val R = minOf(dp(16f), h * 0.6f); val down = minOf(h * 0.55f, dp(22f))
        path.reset()
        path.moveTo(inset, top + down)
        path.lineTo(inset, top + R); path.quadTo(inset, top, inset + R, top)
        if (style == RimFx.LIQUID) {
            val n = 36; val amp = dp(1.6f)
            for (i in 1 until n) { val x = inset + R + (w - 2 * inset - 2 * R) * i / n; path.lineTo(x, top + amp + amp * RimFx.wave(i / n.toFloat(), ph)) }
        }
        path.lineTo(w - inset - R, top); path.quadTo(w - inset, top, w - inset, top + R); path.lineTo(w - inset, top + down)
        pathW = w; pathH = h; pathStyle = style
    }

    fun draw(c: Canvas, w: Float, h: Float, style0: Int, tMs: Long, scale: Float): Boolean {
        if (style0 == RimFx.OFF || w <= 0f || h <= 0f) return false
        val style = RimFx.valid(style0)
        val ph = RimFx.phase(style, tMs, scale)
        if (style == RimFx.LIQUID || pathW != w || pathH != h || pathStyle != style) build(w, h, style, ph)
        if (shader == null || shW != w || shStyle != style) {
            shader = LinearGradient(0f, 0f, w * 0.7f, 0f, RimFx.stops(style), null, Shader.TileMode.MIRROR); shW = w; shStyle = style
        }
        val sh = shader!!
        m.setTranslate(ph * w * 1.4f, 0f); sh.setLocalMatrix(m)
        p.shader = sh
        // soft glow under the line, then the line itself
        p.strokeWidth = dp(5f); p.alpha = 0x40; c.drawPath(path, p)
        p.strokeWidth = dp(2.1f); p.alpha = 0xFF; c.drawPath(path, p)
        p.shader = null
        val top = dp(1.6f)
        when (style) {
            RimFx.AURORA -> {
                val x = dp(18f) + (w - dp(36f)) * ph
                f.color = 0x66FFFFFF; c.drawCircle(x, top, dp(6f), f); f.color = 0xFFFFFFFF.toInt(); c.drawCircle(x, top, dp(2.2f), f)
            }
            RimFx.LAVA -> {
                p.strokeWidth = dp(1.6f)
                for (i in 0 until 26) {
                    val fx = (i + 0.5f) / 26f; val x = dp(18f) + (w - dp(36f)) * fx; val hh = dp(1f) + dp(5f) * RimFx.flame(fx, ph)
                    p.color = if (i % 2 == 0) 0xCCFF9100.toInt() else 0xB3FFD54F.toInt(); c.drawLine(x, top, x, top + hh, p)
                }
            }
            RimFx.DESK -> {
                // a tiny desk buddy walks along the rim
                val x = dp(24f) + (w - dp(48f)) * (if (ph < 0.5f) ph * 2f else 2f - ph * 2f)
                val bob = dp(1f) * kotlin.math.abs(kotlin.math.sin(ph * 40f))
                f.color = 0xFF00E5FF.toInt(); c.drawCircle(x, top + dp(5f) - bob, dp(4.2f), f)
                f.color = 0xFF0B1220.toInt(); c.drawCircle(x - dp(1.4f), top + dp(4.6f) - bob, dp(0.8f), f); c.drawCircle(x + dp(1.4f), top + dp(4.6f) - bob, dp(0.8f), f)
            }
            RimFx.SNOW -> {
                for (i in snowX.indices) {
                    val q = (ph * 2f + i * 0.13f) % 1f
                    f.color = (((1f - q) * 220).toInt() shl 24) or 0xFFFFFF
                    c.drawCircle(dp(10f) + (w - dp(20f)) * snowX[i], top + dp(2f) + q * h * 0.45f, dp(1.5f), f)
                }
            }
        }
        return KeyAnim.sane(scale) != 0f
    }
}

/** Icons of the toolbar tools (Lucide-style vectors in res/drawable). */
object ToolIcons {
    fun res(id: String): Int = when (id) {
        "emoji" -> R.drawable.lc_smile; "clip" -> R.drawable.lc_clipboard; "mic" -> R.drawable.lc_mic; "translate" -> R.drawable.lc_languages
        "onehand" -> R.drawable.lc_hand; "settings" -> R.drawable.lc_settings; "theme" -> R.drawable.lc_palette; "font" -> R.drawable.lc_type
        "resize" -> R.drawable.lc_move_vertical; "floating" -> R.drawable.lc_floating; "layouts" -> R.drawable.lc_globe; "ai" -> R.drawable.lc_sparkles
        "qr" -> R.drawable.lc_qr; "find" -> R.drawable.lc_replace; "secret" -> R.drawable.lc_lock; "incognito" -> R.drawable.lc_eye_off
        "cursor" -> R.drawable.lc_text_cursor; "calc" -> R.drawable.lc_calculator; "convert" -> R.drawable.lc_wand
        "myinfo" -> R.drawable.lc_id_card
        "undo" -> R.drawable.lc_undo; "redo" -> R.drawable.lc_redo
        else -> R.drawable.lc_layout_grid
    }
}

/** Colours the tools view draws with (from the keyboard theme, or from the app's palette in Settings). */
class ToolPal(val bg: Int, val card: Int, val text: Int, val mut: Int, val accent: Int, val onAccent: Int, val line: Int) {
    companion object {
        fun of(t: Theme): ToolPal {
            val bg = if (android.graphics.Color.alpha(t.bg) < 0xF0) (if (t.dark) 0xFF16181D.toInt() else 0xFFE8EBF1.toInt()) else t.bg
            val card = (t.key and 0x00FFFFFF) or 0xFF000000.toInt()
            return ToolPal(bg, card, t.text, t.hint, t.accent, t.accentText, if (t.border != 0) (t.border or 0xFF000000.toInt()) else t.hint)
        }
    }
}

/**
 * The all-tools panel. The top row is the toolbar (at most [ToolbarTools.MAX]); below it every tool. In the keyboard
 * a tap runs a tool; in Settings a tap adds or removes it. Hold any tool and drag it onto a toolbar slot to place it
 * there; drag a toolbar tool off the row to remove it; hold and let go to add or remove. «রিসেট» brings the default back.
 */
@SuppressLint("ViewConstructor")
class ToolsView(ctx: Context, private val pal: ToolPal, private val en: Boolean, private val face: Typeface?, initial: List<String>,
                private val inKeyboard: Boolean, private val onChange: (List<String>) -> Unit, private val onRun: (String) -> Unit,
                private val onBack: (() -> Unit)?) : View(ctx) {
    var chosen: List<String> = initial; private set
    private val d = resources.displayMetrics.density
    private fun dp(v: Float) = v * d
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.2f) }
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(1.2f); pathEffect = DashPathEffect(floatArrayOf(dp(4f), dp(3f)), 0f) }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val icons = HashMap<String, Drawable?>()
    private fun icon(id: String) = icons.getOrPut(id) { runCatching { context.getDrawable(ToolIcons.res(id))?.mutate() }.getOrNull() }
    private val tools = ToolbarTools.all
    private val chevron: Drawable? by lazy { runCatching { context.getDrawable(R.drawable.lc_chevron_left)?.mutate() }.getOrNull() }
    private fun L(bn: String, e: String) = if (en) e else bn

    private val headH get() = dp(46f)
    private val slotH get() = dp(58f)
    private val cellH get() = dp(86f)
    private fun cols() = if (width >= dp(420f)) 5 else 4
    private val slotRects = Array(ToolbarTools.MAX) { RectF() }
    private val cellRects = Array(tools.size) { RectF() }
    private val resetRect = RectF(); private val backRect = RectF()
    private val tmp = RectF()

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val c = if (w >= dp(420f)) 5 else 4
        val rows = (tools.size + c - 1) / c
        setMeasuredDimension(w, (headH + slotH + dp(14f) + rows * cellH + dp(10f)).toInt())
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { lay() }
    private fun lay() {
        val w = width.toFloat(); val pad = dp(12f)
        backRect.set(0f, 0f, if (onBack != null) dp(44f) else 0f, headH)
        resetRect.set(w - pad - dp(92f), dp(8f), w - pad, headH - dp(8f))
        val sw = (w - pad * 2) / ToolbarTools.MAX
        for (i in slotRects.indices) slotRects[i].set(pad + i * sw + dp(3f), headH + dp(4f), pad + (i + 1) * sw - dp(3f), headH + slotH - dp(4f))
        val c = cols(); val cw = (w - pad * 2) / c; val y0 = headH + slotH + dp(14f)
        for (i in tools.indices) { val r = i / c; val k = i % c; cellRects[i].set(pad + k * cw, y0 + r * cellH, pad + (k + 1) * cw, y0 + (r + 1) * cellH) }
    }

    private fun drawIcon(c: Canvas, id: String, cx: Float, cy: Float, size: Float, tint: Int) {
        val dr = icon(id) ?: return
        dr.setTint(tint); dr.setBounds((cx - size / 2).toInt(), (cy - size / 2).toInt(), (cx + size / 2).toInt(), (cy + size / 2).toInt()); dr.draw(c)
    }
    private fun label(c: Canvas, s: String, cx: Float, y: Float, size: Float, color: Int, maxW: Float) {
        txt.typeface = if (face != null && s.any { it in '\u0980'..'\u09FF' }) face else Typeface.DEFAULT
        txt.textSize = size; txt.color = color; txt.isFakeBoldText = false
        var sz = size; while (txt.measureText(s) > maxW && sz > size * 0.7f) { sz -= d * 0.5f; txt.textSize = sz }
        c.drawText(s, cx, y, txt)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(pal.bg)
        if (onBack != null) { chevron?.let { it.setTint(pal.text); val s = dp(22f); it.setBounds((backRect.centerX() - s / 2).toInt(), (backRect.centerY() - s / 2).toInt(), (backRect.centerX() + s / 2).toInt(), (backRect.centerY() + s / 2).toInt()); it.draw(c) } }
        val hx = if (onBack != null) backRect.right + dp(4f) else dp(14f)
        txt.textAlign = Paint.Align.LEFT
        label(c, L("টুলবারে সর্বোচ্চ ৬টি (চেপে ধরে টেনে আনুন)", "Max 6 in the toolbar (hold & drag)"), hx, headH / 2 + dp(5f), dp(13f), pal.mut, resetRect.left - hx - dp(8f))
        txt.textAlign = Paint.Align.CENTER
        fill.color = (pal.accent and 0x00FFFFFF) or 0x2A000000; c.drawRoundRect(resetRect, resetRect.height() / 2, resetRect.height() / 2, fill)
        label(c, "↺ " + L("রিসেট", "Reset"), resetRect.centerX(), resetRect.centerY() + dp(5f), dp(13.5f), pal.accent, resetRect.width() - dp(8f))
        // toolbar row
        for (i in slotRects.indices) {
            val r = slotRects[i]; val id = chosen.getOrNull(i)
            val hot = dragging && hoverSlot == i
            if (id == null || (dragging && dragFromSlot == i)) {
                dash.color = if (hot) pal.accent else pal.line; c.drawRoundRect(r, dp(14f), dp(14f), dash)
                if (id == null) label(c, "+", r.centerX(), r.centerY() + dp(6f), dp(18f), pal.mut, r.width())
            } else {
                fill.color = if (hot) (pal.accent and 0x00FFFFFF) or 0x33000000 else pal.card; c.drawRoundRect(r, dp(14f), dp(14f), fill)
                stroke.color = if (hot) pal.accent else pal.line; c.drawRoundRect(r, dp(14f), dp(14f), stroke)
                drawIcon(c, id, r.centerX(), r.centerY(), dp(22f), pal.text)
            }
        }
        // every tool
        for (i in tools.indices) {
            val t = tools[i]; val r = cellRects[i]
            val cx = r.centerX(); val cy = r.top + dp(30f); val rad = dp(24f)
            val on = t.id in chosen
            fill.color = if (pressedCell == i) (pal.accent and 0x00FFFFFF) or 0x40000000 else pal.card
            c.drawCircle(cx, cy, rad, fill)
            stroke.color = pal.line; c.drawCircle(cx, cy, rad, stroke)
            drawIcon(c, t.id, cx, cy, dp(22f), pal.text)
            if (on) { fill.color = pal.accent; c.drawCircle(cx + rad * 0.72f, cy - rad * 0.72f, dp(7f), fill); label(c, "✓", cx + rad * 0.72f, cy - rad * 0.72f + dp(3.5f), dp(10f), pal.onAccent, dp(14f)) }
            label(c, L(t.bn, t.en), cx, r.top + dp(72f), dp(12f), pal.text, r.width() - dp(4f))
        }
        if (dragging) {
            val id = dragId ?: return
            fill.color = pal.accent; c.drawCircle(dragX, dragY - dp(26f), dp(24f), fill)
            drawIcon(c, id, dragX, dragY - dp(26f), dp(22f), pal.onAccent)
        }
    }

    // ---------------------------------------------------------------- touch
    private var downX = 0f; private var downY = 0f
    private var moved = false
    private var pressedCell = -1
    private var pressedSlot = -1
    private var dragging = false
    private var dragId: String? = null
    private var dragFromSlot = -1
    private var dragX = 0f; private var dragY = 0f
    private var hoverSlot = -1
    private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private val longPress = Runnable {
        val id = when { pressedSlot >= 0 -> chosen.getOrNull(pressedSlot); pressedCell >= 0 -> tools[pressedCell].id; else -> null } ?: return@Runnable
        dragging = true; dragId = id; dragFromSlot = pressedSlot; dragX = downX; dragY = downY; hoverSlot = -1
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); invalidate()
    }
    private fun slotAt(x: Float, y: Float): Int {
        val top = slotRects[0].top - dp(26f); val bot = slotRects[0].bottom + dp(26f)
        if (y < top || y > bot) return -1
        for (i in slotRects.indices) { val r = slotRects[i]; if (x >= r.left - dp(3f) && x <= r.right + dp(3f)) return i }
        return -1
    }
    private fun cellAt(x: Float, y: Float): Int { for (i in cellRects.indices) if (cellRects[i].contains(x, y)) return i; return -1 }
    private fun set(l: List<String>) { chosen = l; onChange(l); invalidate() }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; moved = false; dragging = false
                pressedSlot = slotAt(e.x, e.y).takeIf { it >= 0 && chosen.getOrNull(it) != null && slotRects[it].contains(e.x, e.y) } ?: -1
                pressedCell = if (pressedSlot < 0) cellAt(e.x, e.y) else -1
                if (pressedSlot >= 0 || pressedCell >= 0) postDelayed(longPress, 380)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging) { dragX = e.x; dragY = e.y; hoverSlot = slotAt(e.x, e.y); invalidate() }
                else if (!moved && (kotlin.math.abs(e.x - downX) > slop || kotlin.math.abs(e.y - downY) > slop)) {
                    moved = true; removeCallbacks(longPress); pressedCell = -1; pressedSlot = -1; invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                if (dragging) {
                    val id = dragId; val to = slotAt(e.x, e.y)
                    if (id != null) {
                        val still = kotlin.math.abs(e.x - downX) < slop * 2 && kotlin.math.abs(e.y - downY) < slop * 2
                        when {
                            still -> set(ToolbarTools.toggle(chosen, id))
                            to >= 0 && dragFromSlot >= 0 -> set(ToolbarTools.move(chosen, dragFromSlot, to))
                            to >= 0 -> set(ToolbarTools.insert(chosen, id, to))
                            dragFromSlot >= 0 -> set(chosen - id)
                        }
                    }
                    dragging = false; dragId = null; dragFromSlot = -1; hoverSlot = -1
                } else if (!moved) {
                    when {
                        resetRect.contains(e.x, e.y) -> set(ToolbarTools.DEFAULT)
                        onBack != null && backRect.contains(e.x, e.y) -> onBack.invoke()
                        pressedSlot >= 0 -> chosen.getOrNull(pressedSlot)?.let { if (inKeyboard) onRun(it) else set(chosen - it) }
                        pressedCell >= 0 -> tools[pressedCell].id.let { if (inKeyboard) onRun(it) else set(ToolbarTools.toggle(chosen, it)) }
                    }
                }
                pressedCell = -1; pressedSlot = -1; invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(longPress); dragging = false; dragId = null; pressedCell = -1; pressedSlot = -1; invalidate() }
        }
        return true
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(longPress) }
}

/** A keyboard panel with a header, a picture (the QR code) or a text, and a row of buttons. */
@SuppressLint("ViewConstructor")
class InfoPanel(ctx: Context, th: Theme, h: Int, title: String, image: Bitmap?, body: String?, actions: List<Pair<String, () -> Unit>>, onBack: () -> Unit) : LinearLayout(ctx) {
    init {
        orientation = VERTICAL
        setBackgroundColor(ToolPal.of(th).bg)
        val d = { v: Float -> Ui.dp(ctx, v) }
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(Ui.icon(ctx, R.drawable.lc_chevron_left, th.text) { onBack() }, LayoutParams(d(44f), d(42f)))
        head.addView(TextView(ctx).apply { text = title; setTextColor(th.text); textSize = 15f; typeface = Ui.bangla ?: ClipPanel.tiroFace(ctx); isSingleLine = true }, LayoutParams(0, -2, 1f))
        addView(head, LayoutParams(-1, d(42f)))
        if (image != null) {
            val box = FrameLayout(ctx)
            box.addView(ImageView(ctx).apply {
                setImageBitmap(image); scaleType = ImageView.ScaleType.FIT_CENTER
                background = Ui.bg(0xFFFFFFFF.toInt(), d(12f).toFloat()); val p = d(8f); setPadding(p, p, p, p)
                contentDescription = "QR"
            }, FrameLayout.LayoutParams(-2, -1, Gravity.CENTER))
            addView(box, LayoutParams(-1, 0, 1f).apply { setMargins(d(10f), 0, d(10f), d(6f)) })
        }
        if (body != null) {
            val tv = TextView(ctx).apply {
                text = body; setTextColor(th.text); textSize = 15.5f; typeface = Ui.bangla ?: ClipPanel.tiroFace(ctx)
                setPadding(d(14f), d(10f), d(14f), d(10f)); setTextIsSelectable(false)
            }
            val sv = ScrollView(ctx).apply { addView(tv); background = Ui.bgStroke(th.key or 0xFF000000.toInt(), d(14f).toFloat(), th.border, d(1f)) }
            addView(sv, LayoutParams(-1, 0, if (image == null) 1f else 0.6f).apply { setMargins(d(10f), 0, d(10f), d(6f)) })
        }
        val row = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER }
        actions.forEachIndexed { i, (label, fn) ->
            row.addView(Ui.chip(ctx, label, th, 14f).apply {
                if (i == 0) { setTextColor(th.accentText); background = Ui.bg(th.accent, d(18f).toFloat()) } else background = Ui.bg(th.special, d(18f).toFloat())
                setPadding(d(16f), 0, d(16f), 0); setOnClickListener { fn() }
            }, LayoutParams(-2, d(36f)).apply { setMargins(d(4f), 0, d(4f), 0) })
        }
        addView(row, LayoutParams(-1, d(46f)).apply { bottomMargin = d(4f) })
        layoutParams = LayoutParams(-1, h)
    }
}

/** QR code bitmap of a text (ZXing encoder; generated on the phone, no camera, no network). */
object QrMaker {
    /** Bytes that fit (UTF-8) at error correction L, version 40 is 2953; MatraKi keeps a margin. */
    const val MAX_BYTES = 2200
    fun matrix(text: String): com.google.zxing.common.BitMatrix? {
        val bytes = text.toByteArray(Charsets.UTF_8).size
        if (text.isEmpty() || bytes > MAX_BYTES) return null
        val hints = mapOf(com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8", com.google.zxing.EncodeHintType.MARGIN to 2,
            com.google.zxing.EncodeHintType.ERROR_CORRECTION to if (bytes > 900) com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.L else com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M)
        return runCatching { com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0, hints) }.getOrNull()
    }
    fun bitmap(text: String, px: Int): Bitmap? {
        val m = matrix(text) ?: return null
        val n = m.width; val scale = maxOf(1, px / n); val s = n * scale
        val pixels = IntArray(s * s)
        for (y in 0 until n) for (x in 0 until n) if (m.get(x, y)) {
            for (dy in 0 until scale) { val row = (y * scale + dy) * s + x * scale; for (dx in 0 until scale) pixels[row + dx] = 0xFF000000.toInt() }
        } else for (dy in 0 until scale) { val row = (y * scale + dy) * s + x * scale; for (dx in 0 until scale) pixels[row + dx] = 0xFFFFFFFF.toInt() }
        return Bitmap.createBitmap(pixels, s, s, Bitmap.Config.ARGB_8888)
    }
}

// =================================================================== Settings previews

/**
 * «কী-গুলোর শেপ» tile: a few large keys drawn with the shape (same painter as the keyboard). v4.2: a fixed
 * high-contrast card (mid blue-grey page, white keys with letters, slate specials, blue enter) instead of the
 * keyboard theme, so pale themes no longer wash the previews out; the chosen card gets a blue ring and a tick.
 */
class ShapePreviewView(ctx: Context, @Suppress("UNUSED_PARAMETER") t: Theme, private val shape: Int, private val selected: Boolean, private val accent: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val sp = ShapePainter(d)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val tx = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private val r = RectF(); private val bg = RectF()
    private val pal = ShapePreview.palette(shape)
    private val letters = arrayOf("q", "w", "e", "r", "t", "a", "s", "d", "f", "g")
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f) return
        bg.set(d * 2, d * 2, w - d * 2, h - d * 2)
        p.color = pal.page; c.drawRoundRect(bg, d * 14, d * 14, p)
        s.color = if (selected) accent else pal.frame; s.strokeWidth = d * (if (selected) 3f else 1f)
        c.drawRoundRect(bg, d * 14, d * 14, s)
        val pad = d * 9; val rh = (h - pad * 2) / 3f; val unit = (w - pad * 2) / 5f
        val gx = d * 2.2f; val gy = d * 2.6f
        for (ri in 0 until 2) for (k in 0 until 5) {
            r.set(pad + k * unit + gx, pad + ri * rh + gy, pad + (k + 1) * unit - gx, pad + (ri + 1) * rh - gy)
            key(c, r, pal.key, true, letters[ri * 5 + k], pal.text)
        }
        val y = pad + 2 * rh
        r.set(pad + gx, y + gy, pad + unit - gx, y + rh - gy); key(c, r, pal.special, false, "⇧", pal.text)
        r.set(pad + unit + gx, y + gy, pad + 4 * unit - gx, y + rh - gy); key(c, r, pal.key, false, "", pal.text)
        r.set(pad + 4 * unit + gx, y + gy, w - pad - gx, y + rh - gy); key(c, r, pal.enter, false, "↵", 0xFFFFFFFF.toInt())
        if (selected) {
            val cx = w - d * 13; val cy = d * 13
            p.color = accent; c.drawCircle(cx, cy, d * 9, p)
            s.color = 0xFFFFFFFF.toInt(); s.strokeWidth = d * 2f; s.strokeCap = Paint.Cap.ROUND
            c.drawLine(cx - d * 4, cy, cx - d * 1, cy + d * 3, s); c.drawLine(cx - d * 1, cy + d * 3, cx + d * 4.5f, cy - d * 3, s)
            s.strokeCap = Paint.Cap.BUTT
        }
    }
    private fun key(c: Canvas, rr: RectF, fill0: Int, letter: Boolean, label: String, ink: Int) {
        val fill = if (fill0 == pal.enter) fill0 else KeyShape.fill(shape, fill0, pal.page, pal.text, false)
        if (!KeyShape.ownShadow(shape)) { p.color = 0x33000000; rr.offset(0f, d * 1.2f); c.drawRoundRect(rr, d * 5, d * 5, p); rr.offset(0f, -d * 1.2f) }
        val rad = sp.face(c, shape, rr, d * 5f, letter, if (fill == 0) pal.key else fill, pal.text, false, false)
        val clip = sp.clip(c, shape, rr)
        if (fill != 0) { p.color = fill; c.drawRoundRect(rr, rad, rad, p) }
        if (clip) c.restore()
        sp.outline(c, shape, rr, rad, if (shape == KeyShape.CYBER || shape == KeyShape.SQUIRCLE) pal.frame else 0, false, pal.text)
        if (label.isNotEmpty()) {
            tx.color = ink; tx.textSize = minOf(rr.height(), rr.width()) * 0.5f
            c.drawText(label, rr.centerX(), rr.centerY() - (tx.descent() + tx.ascent()) / 2f, tx)
        }
    }
}

/** «পপ-আপ ও সাব-কী শেপ» tile: three keys, the letter bubble and the long-press row in the chosen popup shape. */
class PopupPreviewView(ctx: Context, private val t: Theme, private val popup: Int, private val keyShape: Int, private val selected: Boolean, private val accent: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val r = RectF(); private val bg = RectF()
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f) return
        val ps = PopupShape.resolve(popup, keyShape)
        bg.set(d * 3, d * 3, w - d * 3, h - d * 3)
        p.color = if (t.dark) 0xFF20242B.toInt() else 0xFFE6EAF0.toInt(); c.drawRoundRect(bg, d * 14, d * 14, p)
        if (selected) { s.color = accent; s.strokeWidth = d * 2.5f; c.drawRoundRect(bg, d * 14, d * 14, s) }
        val kw = minOf(w / 9f, d * 26f); val kh = kw * 1.15f; val baseY = h - d * 10 - kh
        val key = if (t.dark) 0xFF3A3F48.toInt() else 0xFFD6DCE5.toInt()
        // left: the letter bubble over the middle key
        val lx = w * 0.27f
        for (i in -1..1) { r.set(lx + i * (kw + d * 3) - kw / 2, baseY, lx + i * (kw + d * 3) + kw / 2, baseY + kh); p.color = key; c.drawRoundRect(r, d * 4, d * 4, p) }
        val pw = kw * PopupShape.previewW(ps); val ph = kh * PopupShape.previewH(ps)
        r.set(lx - pw / 2, baseY - ph + kh * 0.35f, lx + pw / 2, baseY + kh * 0.35f)
        val pr = PopupShape.radius(ps, pw, ph, d * 6, d)
        p.color = 0xFFFFFFFF.toInt(); c.drawRoundRect(r, pr, pr, p); s.color = 0xFFB8C0CC.toInt(); s.strokeWidth = d; c.drawRoundRect(r, pr, pr, s)
        p.color = accent; c.drawRoundRect(lx - kw * 0.22f, r.top + ph * 0.3f, lx + kw * 0.22f, r.top + ph * 0.3f + d * 3, d, d, p)
        // right: the long-press row
        val rx = w * 0.72f
        for (i in -1..1) { r.set(rx + i * (kw + d * 3) - kw / 2, baseY, rx + i * (kw + d * 3) + kw / 2, baseY + kh); p.color = key; c.drawRoundRect(r, d * 4, d * 4, p) }
        val cw = kw * 1.05f; val rowH = kh * PopupShape.rowH(ps)
        r.set(rx - cw * 1.5f, baseY - rowH - d * 4, rx + cw * 1.5f, baseY - d * 4)
        val rr = PopupShape.radius(ps, r.width(), r.height(), d * 6, d)
        p.color = 0xFFFFFFFF.toInt(); c.drawRoundRect(r, rr, rr, p); c.drawRoundRect(r, rr, rr, s)
        val cell = RectF(rx - cw / 2 + d * 2, r.top + d * 2, rx + cw / 2 - d * 2, r.bottom - d * 2)
        val cr = PopupShape.radius(ps, cell.width(), cell.height(), d * 5, d)
        p.color = accent; c.drawRoundRect(cell, cr, cr, p)
    }
}

/** «টুলবার আউটলাইন কানেক্টর» tile: a dark mini keyboard with the animated rim (runs only while on screen). */
class RimPreviewView(ctx: Context, private val style: Int, private val selected: Boolean, private val accent: Int, private val scale: Float) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val rim = RimPainter(d)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val r = RectF()
    private val t0 = SystemClock.uptimeMillis()
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f) return
        r.set(d * 3, d * 3, w - d * 3, h - d * 3)
        p.color = 0xFF1E2128.toInt(); c.drawRoundRect(r, d * 14, d * 14, p)
        if (selected) { s.color = accent; s.strokeWidth = d * 2.5f; c.drawRoundRect(r, d * 14, d * 14, s) }
        val pad = d * 10; val top = d * 16; val rh = (h - top - pad) / 4f; val unit = (w - pad * 2) / 10f
        p.color = 0xFF3A3F48.toInt()
        for (ri in 0 until 4) for (k in 0 until 10) {
            if (ri == 3 && k in 3..6) continue
            r.set(pad + k * unit + d, top + ri * rh + d * 1.3f, pad + (k + 1) * unit - d, top + (ri + 1) * rh - d * 1.3f)
            c.drawRoundRect(r, d * 2.5f, d * 2.5f, p)
        }
        r.set(pad + 3 * unit + d, top + 3 * rh + d * 1.3f, pad + 7 * unit - d, top + 4 * rh - d * 1.3f); c.drawRoundRect(r, d * 2.5f, d * 2.5f, p)
        c.save(); c.translate(d * 5, d * 6)
        val more = rim.draw(c, w - d * 10, top, style, SystemClock.uptimeMillis() - t0, scale)
        c.restore()
        if (more) postInvalidateDelayed(RimFx.FRAME_MS)
    }
}
