package com.sojib.matraki

/**
 * v3.13 typing performance counters shown in Settings › Typing stats: key-press-to-render latency (from the key
 * event to the frame that shows the new suggestions) and the on-device model's inference time. Counts and
 * timings only, never text.
 */
object Perf {
    private val ring = FloatArray(128); private var n = 0; private var pos = 0
    @Volatile var aiMs = 0f; @Volatile var aiStepMs = 0f
    private var sinceSave = 0

    @Synchronized fun key(ms: Float) { ring[pos] = ms; pos = (pos + 1) % ring.size; if (n < ring.size) n++ }

    @Synchronized fun summary(): Triple<Float, Float, Int>? {
        if (n == 0) return null
        val a = ring.copyOf(n); a.sort()
        return Triple(a.average().toFloat(), a[((n - 1) * 0.95f).toInt()], n)
    }

    /** Writes the summary to prefs every 32 keys (the settings screen runs in another process state). */
    fun maybeSave(p: Prefs) {
        if (++sinceSave < 32) return
        sinceSave = 0
        val s = summary() ?: return
        p.sp.edit().putString("perf_key", "%.1f|%.1f|%d".format(java.util.Locale.US, s.first, s.second, s.third))
            .putString("perf_ai", "%.1f|%.1f".format(java.util.Locale.US, aiMs, aiStepMs)).apply()
    }
}
