// Adapted from Nokshi Keyboard (Apache-2.0), modified — see android/third_party/nokshi/NOTICE
package com.sojib.matraki

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln

/**
 * v4.3 «স্মার্ট টাচ» (touch correction). Pure Kotlin, unit-tested in V43Test.
 *
 * When a tap lands near the edge between two letter keys, the keyboard picks the key by where the finger landed
 * AND how likely each letter is next in the word being typed ([NextChars], from the dictionary and learned
 * words). It also learns, per user, where they actually hit each key ([TouchCalibration]). The keys you see never
 * move. Glide typing is untouched: it reads the raw finger path, not the resolved key.
 */

/** A key's rectangle. [char] is the lower-case character a letter key types, else null (never re-assigned). */
class TouchTarget(val left: Float, val top: Float, val right: Float, val bottom: Float, val char: Char?) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2
    val centerY: Float get() = (top + bottom) / 2
}

/** How likely each character is to be typed next after [prefix] (whatever is left over: the word ends). */
class NextChars(val prefix: String, private val probabilities: Map<Char, Float>) {
    fun probability(c: Char): Float = probabilities[c] ?: 0f
    val chars: Set<Char> get() = probabilities.keys
    val isEmpty: Boolean get() = probabilities.isEmpty()

    companion object {
        val NONE = NextChars("", emptyMap())

        /**
         * From candidate words that start with [prefix] and their scores (log-scale, higher = more likely, as
         * MatraKi's dictionary gives them): each word votes for its next character with weight e^(score − best).
         */
        fun fromWords(prefix: String, words: List<Pair<String, Float>>, caseFold: Boolean = true): NextChars {
            if (prefix.isEmpty() || words.isEmpty()) return NONE
            val p = if (caseFold) prefix.lowercase() else prefix
            val best = words.maxOf { it.second }
            val w = HashMap<Char, Float>()
            var whole = 0f
            for ((word0, s) in words) {
                val word = if (caseFold) word0.lowercase() else word0
                if (!word.startsWith(p)) continue
                val weight = exp((s - best).coerceAtLeast(-20f))
                if (word.length == p.length) whole += weight
                else { val c = word[p.length]; w[c] = (w[c] ?: 0f) + weight }
            }
            val total = w.values.sum() + whole
            if (total <= 0f || w.isEmpty()) return NONE
            return NextChars(prefix, w.mapValues { it.value / total })
        }
    }
}

/**
 * Where this user actually touches each letter key, as an offset from the key's centre in key sizes. Learned slowly
 * from ordinary taps and faster from corrections (typed a letter, deleted it, typed its neighbour). Limited to
 * [LIMIT] so a key's region only drifts a little. Stores one average offset per key, nothing typed.
 */
class TouchCalibration {
    private val offsets = HashMap<Char, FloatArray>()
    fun offsetX(c: Char): Float = offsets[c]?.get(0) ?: 0f
    fun offsetY(c: Char): Float = offsets[c]?.get(1) ?: 0f
    val isEmpty: Boolean get() = offsets.isEmpty()
    val size: Int get() = offsets.size

    /** Moves [c]'s offset towards a touch at ([dx], [dy]) key sizes from its centre, by [rate] (0–1). */
    fun learn(c: Char, dx: Float, dy: Float, rate: Float) {
        if (abs(dx) > 1f || abs(dy) > 1f) return
        val o = offsets.getOrPut(c) { FloatArray(2) }
        o[0] = (o[0] + (dx - o[0]) * rate).coerceIn(-LIMIT, LIMIT)
        o[1] = (o[1] + (dy - o[1]) * rate).coerceIn(-LIMIT, LIMIT)
    }

    fun clear() = offsets.clear()

    /** "code:dx:dy;…" for storage. */
    fun encode(): String = offsets.entries.joinToString(";") { (c, o) -> "${c.code}:${o[0]}:${o[1]}" }

    fun decode(text: String?) {
        offsets.clear()
        (text ?: "").split(';').forEach { part ->
            val f = part.split(':')
            if (f.size != 3) return@forEach
            val code = f[0].toIntOrNull() ?: return@forEach
            val x = f[1].toFloatOrNull() ?: return@forEach
            val y = f[2].toFloatOrNull() ?: return@forEach
            if (x.isNaN() || y.isNaN()) return@forEach
            offsets[code.toChar()] = floatArrayOf(x.coerceIn(-LIMIT, LIMIT), y.coerceIn(-LIMIT, LIMIT))
        }
    }

    companion object {
        const val LIMIT = 0.3f
        const val TAP_RATE = 0.03f
        const val CORRECTION_RATE = 0.15f
    }
}

/**
 * Predictive touch targets: for each letter key near the touch, score = log P(touch | key) + log P(key), where
 * P(touch | key) is a Gaussian around the key's (calibrated) centre and P(key) the next-letter probability. Safeguards
 * so typing stays predictable:
 * - a touch in the inner [CORE] of a key always types that key;
 * - a key only wins touches within [MAX_EXPAND] of a key size beyond its own edge;
 * - only letter keys compete: Space, Shift, ⌫, Enter … are never re-assigned, and a letter never becomes one of them.
 */
object TouchResolver {
    const val CORE = 0.4f
    const val MAX_EXPAND = 0.45f
    private const val SIGMA = 0.32f
    private const val FLOOR = 0.02f

    /** The index of the key meant by a touch at ([x], [y]); [direct] (the key under the finger) when unsure. */
    fun resolve(targets: List<TouchTarget>, x: Float, y: Float, direct: Int, next: NextChars?, calibration: TouchCalibration? = null): Int {
        if (direct !in targets.indices) return direct
        val noPrediction = next == null || next.isEmpty
        if (noPrediction && (calibration == null || calibration.isEmpty)) return direct
        val d = targets[direct]
        val dc = d.char ?: return direct
        val dcx = d.centerX + (calibration?.offsetX(dc) ?: 0f) * d.width
        val dcy = d.centerY + (calibration?.offsetY(dc) ?: 0f) * d.height
        if (abs(x - dcx) <= d.width * CORE / 2 && abs(y - dcy) <= d.height * CORE / 2) return direct
        var best = direct
        var bestScore = Float.NEGATIVE_INFINITY
        val reach = 0.5f + MAX_EXPAND
        for (i in targets.indices) {
            val t = targets[i]
            val c = t.char ?: continue
            if (t.width <= 0f || t.height <= 0f) continue
            val cx = t.centerX + (calibration?.offsetX(c) ?: 0f) * t.width
            val cy = t.centerY + (calibration?.offsetY(c) ?: 0f) * t.height
            val dx = (x - cx) / t.width
            val dy = (y - cy) / t.height
            if (i != direct) {
                if (abs(dx) > reach || abs(dy) > reach) continue
                // calibration alone (no prediction) may only move the boundary between direct neighbours
                if (noPrediction && (abs(dx) > 0.5f + LIMIT_SHIFT || abs(dy) > 0.5f + LIMIT_SHIFT)) continue
            }
            val prior = if (noPrediction) 1f else next!!.probability(c) + FLOOR
            val score = -(dx * dx + dy * dy) / (2 * SIGMA * SIGMA) + ln(prior)
            if (score > bestScore) { bestScore = score; best = i }
        }
        return best
    }
    private const val LIMIT_SHIFT = TouchCalibration.LIMIT
}
