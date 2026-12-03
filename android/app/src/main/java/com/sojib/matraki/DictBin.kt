package com.sojib.matraki

import android.content.Context
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.IntBuffer
import java.nio.channels.FileChannel

/**
 * v3.13 compact binary dictionaries.
 *
 * The plain-text word lists (bn_index.txt, en_words.txt) and bigram lists are converted once, by the committed
 * generator (test DictBinGen, `MATRAKI_GEN_DICT=1`), into `*.bin` files that are stored uncompressed in the APK
 * (`noCompress "bin"`) and memory-mapped at run time. Nothing is parsed, sorted or transliterated at start-up:
 * frequencies, key masks, sort orders, phonetic signatures and keys are precomputed; strings stay UTF-16 in the
 * mapped file and are compared in place, and only the words a lookup actually returns become Java Strings.
 *
 * Strings are stored one byte per character (ASCII as is, U+0980–U+09FF as 0x80–0xFF: every dictionary word
 * is ASCII or Bangla; the generator checks this), so the mapped Bangla list is half the size of UTF-16.
 * Phonetic signatures are not stored: they are Phonetic.signature(word), computed on first use (the few that
 * differ in the source list are stored as exceptions); the phonetic keys used for the sorted search are stored.
 *
 * Words file ("MKD1" v2, little-endian): header 8 ints [magic, version, n, flags(1 = phonetic), wBytes, kBytes,
 * nExc, excBytes], float freq[n], int masks[n], int byWord[n], (phonetic: int byKey[n], int excIdx[nExc]), then
 * bytes: wLen[n], (kLen[n], excLen[nExc]), words, (keys, exc).
 * Bigrams file ("MKB1" v2): header 8 ints [magic, version, nStr, nFirst, nPairs, bytes, 0, 0], int first[nFirst]
 * (string ids, sorted by string), int start[nFirst+1], int next[nPairs] (string ids, best first), int count[nPairs],
 * bytes len[nStr], pool. Every word is stored once and referenced by id.
 */
object DictBin {
    const val WORDS_MAGIC = 0x314B444D  // "MDK1" read little-endian
    const val BIGRAM_MAGIC = 0x31424B4D
    const val VERSION = 2

    /**
     * Memory-maps an asset: straight from the APK when it is stored uncompressed; otherwise it is copied once
     * (per app install/update) into no-backup storage and mapped from there. Falls back to a direct buffer.
     */
    fun mapAsset(ctx: Context, name: String): ByteBuffer = try {
        ctx.assets.openFd(name).use { afd ->
            FileInputStream(afd.fileDescriptor).channel.use { ch -> ch.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.length) }
        }.order(ByteOrder.LITTLE_ENDIAN)
    } catch (_: Exception) {
        try {
            val stamp = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime }.getOrDefault(0L)
            val dir = File(if (android.os.Build.VERSION.SDK_INT >= 21) ctx.noBackupFilesDir else ctx.filesDir, "dict")
            val f = File(dir, "$stamp-$name")
            if (!f.exists()) {
                dir.mkdirs(); dir.listFiles()?.forEach { if (it.name.endsWith("-$name")) it.delete() }
                val tmp = File(dir, "$name.tmp")
                ctx.assets.open(name).use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 16) } }
                tmp.renameTo(f)
            }
            mapFile(f)
        } catch (_: Exception) { ctx.assets.open(name).use { readDirect(it) } }
    }

    fun mapFile(f: File): ByteBuffer =
        FileInputStream(f).channel.use { it.map(FileChannel.MapMode.READ_ONLY, 0, it.size()) }.order(ByteOrder.LITTLE_ENDIAN)

    fun readDirect(s: InputStream): ByteBuffer { val b = s.readBytes(); return ByteBuffer.allocateDirect(b.size).order(ByteOrder.LITTLE_ENDIAN).apply { put(b); flip() } }

    internal fun ints(b: ByteBuffer, pos: Int, n: Int): IntBuffer {
        val d = b.duplicate().order(ByteOrder.LITTLE_ENDIAN); d.position(pos); d.limit(pos + n * 4)
        return d.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    }
    internal fun intArray(b: ByteBuffer, pos: Int, n: Int): IntArray = IntArray(n).also { ints(b, pos, n).get(it) }
    internal fun floatArray(b: ByteBuffer, pos: Int, n: Int): FloatArray {
        val d = b.duplicate().order(ByteOrder.LITTLE_ENDIAN); d.position(pos); d.limit(pos + n * 4)
        return FloatArray(n).also { d.slice().order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
    }

    // ------------------------------------------------------------------ writing (generator only)
    private class LeOut(f: File) : AutoCloseable {
        private val o = DataOutputStream(f.outputStream().buffered(1 shl 16))
        fun int(v: Int) = o.writeInt(Integer.reverseBytes(v))
        fun float(v: Float) = int(java.lang.Float.floatToRawIntBits(v))
        fun byte(v: Int) = o.writeByte(v)
        fun str(s: String) { for (c in s) o.writeByte(enc(c)) }
        override fun close() = o.close()
    }
    /** One byte per character: ASCII, or U+0980–U+09FF as 0x80–0xFF. */
    fun enc(c: Char): Int = when {
        c.code < 0x80 -> c.code
        c.code in 0x0980..0x09FF -> c.code - 0x0980 + 0x80
        else -> throw IllegalArgumentException("character U+%04X cannot be stored in a binary dictionary".format(c.code))
    }
    fun dec(b: Byte): Char { val v = b.toInt() and 0xFF; return if (v < 0x80) v.toChar() else (0x0980 + v - 0x80).toChar() }
    private fun bytesOf(xs: List<String>) = xs.sumOf { it.length }
    private fun lens(o: LeOut, xs: List<String>) = xs.forEach { require(it.length < 256) { "too long: $it" }; o.byte(it.length) }

    fun writeWords(f: File, words: List<String>, freq: FloatArray, masks: IntArray, byWord: IntArray, sigs: List<String>?, keys: List<String>?, byKey: IntArray?) {
        val n = words.size; val ph = sigs != null && keys != null && byKey != null
        val exc = if (ph) (0 until n).filter { sigs!![it] != Phonetic.signature(words[it]) } else emptyList()
        val excS = exc.map { sigs!![it] }
        LeOut(f).use { o ->
            o.int(WORDS_MAGIC); o.int(VERSION); o.int(n); o.int(if (ph) 1 else 0)
            o.int(bytesOf(words)); o.int(if (ph) bytesOf(keys!!) else 0); o.int(exc.size); o.int(bytesOf(excS))
            for (i in 0 until n) o.float(freq[i])
            for (i in 0 until n) o.int(masks[i])
            for (i in 0 until n) o.int(byWord[i])
            if (ph) { byKey!!.forEach { o.int(it) }; exc.forEach { o.int(it) } }
            lens(o, words); if (ph) { lens(o, keys!!); lens(o, excS) }
            words.forEach { o.str(it) }
            if (ph) { keys!!.forEach { o.str(it) }; excS.forEach { o.str(it) } }
        }
    }

    fun writeBigrams(f: File, first: List<String>, start: IntArray, next: List<String>, count: IntArray) {
        val strs = (first + next).toSortedSet().toList()
        val id = HashMap<String, Int>(strs.size * 2); strs.forEachIndexed { i, s -> id[s] = i }
        LeOut(f).use { o ->
            o.int(BIGRAM_MAGIC); o.int(VERSION); o.int(strs.size); o.int(first.size); o.int(next.size); o.int(bytesOf(strs)); o.int(0); o.int(0)
            first.forEach { o.int(id[it]!!) }
            start.forEach { o.int(it) }
            next.forEach { o.int(id[it]!!) }
            count.forEach { o.int(it) }
            lens(o, strs)
            strs.forEach { o.str(it) }
        }
    }

    /** Reads [n] length bytes at [pos] into prefix offsets (n + 1 ints). */
    internal fun offsets(b: ByteBuffer, pos: Int, n: Int): IntArray {
        val o = IntArray(n + 1); for (i in 0 until n) o[i + 1] = o[i] + (b.get(pos + i).toInt() and 0xFF); return o
    }
    internal fun bytes(b: ByteBuffer, pos: Int, n: Int): ByteBuffer { val d = b.duplicate(); d.position(pos); d.limit(pos + n); return d.slice() }
}

/** One-byte-per-character strings in a mapped pool (see [DictBin.enc]), compared and tested in place. */
class StrPool(private val off: IntArray, private val b: ByteBuffer) {
    val size: Int get() = off.size - 1
    fun len(i: Int) = off[i + 1] - off[i]
    fun get(i: Int): String {
        val s = off[i]; val n = off[i + 1] - s
        val a = CharArray(n); for (k in 0 until n) a[k] = DictBin.dec(b.get(s + k))
        return String(a)
    }
    /** Same result sign as String.compareTo (UTF-16 code units, then length). */
    fun cmp(i: Int, key: String): Int {
        val s = off[i]; val n = off[i + 1] - s; val m = key.length; val lim = if (n < m) n else m
        for (k in 0 until lim) { val a = DictBin.dec(b.get(s + k)); val c = key[k]; if (a != c) return a - c }
        return n - m
    }
    fun startsWith(i: Int, p: String): Boolean {
        val s = off[i]; val n = off[i + 1] - s; val m = p.length
        if (n < m) return false
        for (k in 0 until m) if (DictBin.dec(b.get(s + k)) != p[k]) return false
        return true
    }
}

/**
 * A string table that is either plain (all Strings in memory) or backed by a [StrPool]; [ids] optionally
 * indirects (bigram word ids). Decoded strings are memoised per pool entry, so only words that are actually
 * used ever exist as Strings.
 */
class Strs(private val pool: StrPool?, private val memo: Array<String?>, private val ids: IntArray? = null,
           private val compute: ((Int) -> String)? = null, private val computedBase: Int = 0) {
    val size: Int get() = ids?.size ?: memo.size
    private fun j(i: Int) = if (ids != null) ids[i] else i
    operator fun get(i: Int): String { val k = j(i); return memo[k] ?: (pool?.get(k) ?: compute!!(k)).also { memo[k] = it } }
    fun cmp(i: Int, s: String): Int { val k = j(i); val m = memo[k]; return m?.compareTo(s) ?: pool!!.cmp(k, s) }
    fun eq(i: Int, s: String) = cmp(i, s) == 0
    fun startsWith(i: Int, p: String): Boolean { val k = j(i); val m = memo[k]; return m?.startsWith(p) ?: pool!!.startsWith(k, p) }
    fun len(i: Int): Int { val k = j(i); val m = memo[k]; return m?.length ?: pool!!.len(k) }
    /** Drops decoded strings that came from the pool (memory trim); in-memory-only entries stay. */
    fun trim() { val base = pool?.size ?: if (compute != null) computedBase else 0; for (k in 0 until minOf(memo.size, base)) memo[k] = null }
    companion object {
        fun of(a: Array<String>) = Strs(null, a.copyOf().let { @Suppress("UNCHECKED_CAST") (it as Array<String?>) })
        val EMPTY = Strs(null, arrayOfNulls(0))
    }
}
