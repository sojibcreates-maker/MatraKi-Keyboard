package com.sojib.matraki

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * v4.5: paints the shapla logo animation (the icon layers of the launch splash) from a sprite atlas whose table has
 * [SplashAtlas.STRIDE] ints per sprite — the splash ([SplashAtlas]) and the toolbar loop ([ToolbarLogoAtlas]) share it.
 * Everything is made once: one Matrix, Path, Rect/RectF, and the glint, light-sweep and sparkle shaders, which are moved
 * by their local matrix or the canvas transform and faded with the paint's alpha. Nothing is allocated per frame.
 * Coordinates: the 640 px icon canvas ([SplashAtlas.CANVAS]); sprite indices as in [SplashView].
 */
internal class LogoPainter(private val rows: IntArray) {
    var bmp: Bitmap? = null
    /** splash probe flags ([SplashView.debugMode]): rect clip instead of the rounded tile / ring sweep paths; no glint, sweep, sparkles */
    var noClip = false
    var noFx = false
    private val C = SplashAtlas.CANVAS
    private val S = SplashAtlas.STRIDE
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val src = Rect(); private val dst = RectF()
    private val tileClip = Path().apply { addRoundRect(RectF(0f, 0f, C, C), C * 0.225f, C * 0.225f, Path.Direction.CW) }
    private val pie = Path(); private val pieOval = RectF(-C / 2f, -C / 2f, C * 1.5f, C * 1.5f)
    private val m = Matrix(); private val vals = FloatArray(9)
    private val sweepM = Matrix()
    private val glint = RadialGradient(0f, 0f, 1f, intArrayOf(0xFFFFF2CC.toInt(), 0x5EFFF2CC, 0x05FFF2CC, 0x00FFF2CC), floatArrayOf(0f, 0.33f, 0.66f, 1f), Shader.TileMode.CLAMP)
    private val starFill = RadialGradient(0f, 0f, 0.95f, intArrayOf(0xFFFFFFF7.toInt(), 0xC7FFFFF7.toInt(), 0x00FFFFF7), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    private val starCore = RadialGradient(0f, 0f, 0.34f, intArrayOf(0xFFFFFFF7.toInt(), 0x96FFFFF7.toInt(), 0x00FFFFF7), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    private val star = Path().apply {
        val L = 0.95f; val w = 0.09f
        moveTo(L, 0f); quadTo(w, w, 0f, L); quadTo(-w, w, -L, 0f); quadTo(-w, -w, 0f, -L); quadTo(w, -w, L, 0f); close()
    }
    private val sweepK = C / (1f + 0.55f * 0.55f)
    private val sweep: LinearGradient = run {
        // the band around q = 0, moved along (1, 0.55) by its local matrix
        val n = 33; val cols = IntArray(n); val stops = FloatArray(n)
        for (i in 0 until n) {
            val f = i / (n - 1f); val q = -0.4f + 0.8f * f
            val band = 0.42f * exp(-(q / 0.10f).pow(2)) + 0.35f * exp(-((q - 0.05f) / 0.022f).pow(2))
            cols[i] = ((255 * SplashView.cl(band)).toInt() shl 24) or 0xFFFFFF; stops[i] = f
        }
        LinearGradient(-0.4f * sweepK, -0.4f * sweepK * 0.55f, 0.4f * sweepK, 0.4f * sweepK * 0.55f, cols, stops, Shader.TileMode.CLAMP)
    }
    private val sparks = floatArrayOf(0.33f, -0.33f, 2.52f, 0.060f, -0.30f, 0.33f, 2.66f, 0.048f, 0.07f, -0.16f, 2.80f, 0.040f)

    /** Sprite [i] at its place in the icon canvas (through [mat] when given). */
    fun sprite(cv: Canvas, i: Int, opacity: Float, mat: Matrix? = null) {
        val b = bmp ?: return
        val k = i * S
        if (opacity <= 0.004f || rows[k + 2] == 0) return
        val s = rows[k + 6].toFloat()
        src.set(rows[k], rows[k + 1], rows[k] + rows[k + 2], rows[k + 1] + rows[k + 3])
        dst.set(rows[k + 4].toFloat(), rows[k + 5].toFloat(), rows[k + 4] + rows[k + 2] * s, rows[k + 5] + rows[k + 3] * s)
        bmpPaint.alpha = (255 * min(1f, opacity)).toInt()
        if (mat != null) { cv.save(); cv.concat(mat) }
        cv.drawBitmap(b, src, dst, bmpPaint)
        if (mat != null) cv.restore()
    }
    /** A text sprite centred at (cx, cy) in scene units, its offsets scaled by [f]. */
    fun text(cv: Canvas, i: Int, cx: Float, cy: Float, f: Float, opacity: Float) {
        val b = bmp ?: return
        val k = i * S
        if (opacity <= 0.004f || rows[k + 2] == 0) return
        src.set(rows[k], rows[k + 1], rows[k] + rows[k + 2], rows[k + 1] + rows[k + 3])
        dst.set(cx + rows[k + 4] * f, cy + rows[k + 5] * f, cx + (rows[k + 4] + rows[k + 2]) * f, cy + (rows[k + 5] + rows[k + 3]) * f)
        bmpPaint.alpha = (255 * min(1f, opacity)).toInt()
        cv.drawBitmap(b, src, dst, bmpPaint)
    }
    /** out = piv + M (in - piv) for M = [[a, b], [c, d]] (shared matrix: use it before the next call) */
    private fun about(a: Float, b: Float, c: Float, d: Float, px: Float, py: Float): Matrix {
        vals[0] = a; vals[1] = b; vals[2] = px - (a * px + b * py)
        vals[3] = c; vals[4] = d; vals[5] = py - (c * px + d * py)
        vals[6] = 0f; vals[7] = 0f; vals[8] = 1f
        m.setValues(vals); return m
    }
    /** rot(−38°·(1−e)) · rot(ang) · diag(w·s, s) · rot(ang)ᵀ about the centre (the splash's petal transform) */
    private fun petal(ang: Float, u: Float, px: Float, py: Float): Matrix {
        val s = max(0f, SplashView.eBack(u, 1.5f)); val w = 0.35f + 0.65f * SplashView.eOut3(u)
        val ar = Math.toRadians(ang.toDouble()); val ca = cos(ar).toFloat(); val sa = sin(ar).toFloat()
        val sx = w * s; val sy = s
        val p = ca * ca * sx + sa * sa * sy; val q = ca * sa * (sx - sy); val z = sa * sa * sx + ca * ca * sy
        val sr = Math.toRadians((-38f * (1f - SplashView.eOut3(u))).toDouble()); val cs = cos(sr).toFloat(); val ss = sin(sr).toFloat()
        return about(cs * p - ss * q, cs * q - ss * z, ss * p + cs * q, ss * q + cs * z, px, py)
    }

    /**
     * The icon at time [t] of the splash timeline: tile (with its shadow when [tileShadow]) at opacity [op], the
     * petals, disc, ring, «ম», gloss and light sweep inside the tile, all of those scaled about the centre and faded by
     * [k] (the toolbar loop's fold), everything times [alpha] (the splash's fade-out).
     */
    fun icon(cv: Canvas, t: Float, op: Float, k: Float, alpha: Float, tileShadow: Boolean) {
        val c = C / 2f
        val o0 = op * alpha; val ko = o0 * k
        if (tileShadow) sprite(cv, SplashView.TILE_SH, o0)
        sprite(cv, SplashView.TILE, o0)
        cv.save(); if (noClip) cv.clipRect(0f, 0f, C, C) else cv.clipPath(tileClip)
        if (k < 1f) cv.scale(max(k, 1e-3f), max(k, 1e-3f), c, c)
        for (ring in 0..1) {
            val spr = if (ring == 0) SplashView.BACK0 else SplashView.FRONT0
            val sh = if (ring == 0) SplashView.BACK_SH0 else SplashView.FRONT_SH0
            val n0 = if (ring == 0) 0.40f else 0.80f; val base = if (ring == 0) 22.5f else 0f
            val st = if (ring == 0) 0.055f else 0.05f; val dur = if (ring == 0) 0.55f else 0.50f
            for (i in 0 until 8) {
                val u = SplashView.prog(t, n0 + i * st, n0 + i * st + dur)
                if (u <= 0f) continue
                val mat = petal(base + i * 45f, u, c, c)
                val o = SplashView.cl(u * 4f) * ko
                sprite(cv, sh + i, o * SplashView.cl(u * 1.5f), mat)
                sprite(cv, spr + i, o, mat)
            }
        }
        val ud = SplashView.prog(t, 1.2f, 1.8f)
        if (ud > 0f) {
            val ds = if (ud < 0.6f) 1.08f * SplashView.eOut3(ud / 0.6f) else 1.08f - 0.08f * SplashView.eIo3((ud - 0.6f) / 0.4f)
            val dsc = max(ds, 1e-3f)
            sprite(cv, SplashView.DISC_SH, ko * SplashView.cl(ud * 4f), about(dsc, 0f, 0f, dsc, c, c))
            sprite(cv, SplashView.DISC, ko * SplashView.cl(ud * 6f), about(dsc, 0f, 0f, dsc, c, c))
            val v = SplashView.prog(t, 1.35f, 1.85f)
            if (v > 0f) {
                val sw = SplashView.eIo3(v) * 2f * PI.toFloat()
                if (v < 1f && noClip) sprite(cv, SplashView.RING, ko * v, about(dsc, 0f, 0f, dsc, c, c))
                else if (v < 1f) {
                    cv.save()
                    pie.rewind(); pie.moveTo(c, c); pie.arcTo(pieOval, -90f, Math.toDegrees(sw.toDouble()).toFloat(), false); pie.close()
                    cv.clipPath(pie)
                    sprite(cv, SplashView.RING, ko, about(dsc, 0f, 0f, dsc, c, c))
                    cv.restore()
                    val r2 = 0.215f * C * ds
                    val hx = c + r2 * sin(sw); val hy = c - r2 * cos(sw)
                    if (!noFx) {
                    val rad = 3f * 0.012f * C; val ga = 0.9f * sin(PI.toFloat() * v) * ko
                    fill.shader = glint; fill.alpha = (255 * SplashView.cl(ga)).toInt()
                    cv.save(); cv.translate(hx, hy); cv.scale(rad, rad); cv.drawCircle(0f, 0f, 1f, fill); cv.restore()
                    fill.shader = null; fill.alpha = 255
                    }
                } else sprite(cv, SplashView.RING, ko, about(dsc, 0f, 0f, dsc, c, c))
            }
        }
        val mp = SplashView.prog(t, 1.7f, 2.02f); val bp = SplashView.prog(t, 1.88f, 2.4f)
        if (mp > 0f || bp > 0f) {
            val py = SplashAtlas.MA_CUT
            val bs = if (bp > 0f) 0.55f + 0.45f * SplashView.eBack(bp, 1.6f) else 0.55f
            sprite(cv, SplashView.MA_SH, ko * min(1f, 0.3f * SplashView.cl(mp * 2f) + 0.7f * SplashView.eOut3(bp)), about(bs, 0f, 0f, bs, c, py))
            if (mp > 0f) {
                val x0 = SplashAtlas.MA_X0; val x1 = SplashAtlas.MA_X1; val soft = 0.03f * C
                val xw = x0 - soft + (x1 - x0 + 2f * soft) * SplashView.eIo3(mp)
                cv.save(); cv.clipRect(0f, 0f, xw, C); sprite(cv, SplashView.MA_MATRA, ko); cv.restore()
            }
            if (bp > 0f) sprite(cv, SplashView.MA_BODY, ko * SplashView.eOut3(SplashView.cl(bp * 1.6f)), about(bs, 0f, 0f, bs, c, py))
        }
        sprite(cv, SplashView.GLOSS, ko * SplashView.eOut3(SplashView.prog(t, 2.0f, 2.45f)))
        val us = SplashView.prog(t, 2.4f, 3.0f)
        if (us > 0f && us < 1f && !noFx) {
            val pos = -0.35f + 2.2f * SplashView.eIo3(us)
            sweepM.setTranslate(pos * sweepK, pos * sweepK * 0.55f); sweep.setLocalMatrix(sweepM)
            fill.shader = sweep; fill.alpha = (255 * SplashView.cl(ko)).toInt()
            cv.drawRect(0f, 0f, C, C, fill); fill.shader = null; fill.alpha = 255
        }
        cv.restore()
    }

    /** The three sparkles over the icon (icon canvas units, around its centre), faded by [alpha]. */
    fun sparkles(cv: Canvas, t: Float, alpha: Float) {
        if (noFx) return
        val c = C / 2f
        var j = 0
        while (j < sparks.size) {
            val u = SplashView.prog(t, sparks[j + 2], sparks[j + 2] + 0.5f)
            if (u > 0f && u < 1f) {
                val env = sin(PI.toFloat() * u).pow(1.2f)
                val r = sparks[j + 3] * C * (0.4f + 0.6f * env)
                cv.save()
                cv.translate(c + sparks[j] * C, c + sparks[j + 1] * C); cv.rotate(20f * u); cv.scale(r, r)
                fill.alpha = (255 * SplashView.cl(env * alpha)).toInt()
                fill.shader = starFill; cv.drawPath(star, fill)
                fill.shader = starCore; cv.drawCircle(0f, 0f, 0.34f, fill)
                fill.shader = null; fill.alpha = 255
                cv.restore()
            }
            j += 4
        }
    }
}
