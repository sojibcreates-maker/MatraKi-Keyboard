package com.sojib.matraki

import android.content.Context
import android.content.SharedPreferences
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * v4.2 «আমার তথ্য» storage: the list of names, phone numbers, e-mails and addresses, sealed with AES-256-GCM under a
 * key that never leaves the phone's Android Keystore. Kept in its own prefs file (matraki_info.xml), which the
 * phone's cloud / device-transfer backup leaves out (res/xml/backup_rules.xml, data_extraction_rules.xml); MatraKi's
 * own «ব্যাকআপ ও রিস্টোর» writes it only when the user ticks it. Nothing here is ever logged.
 *
 * The decrypted list is kept in memory ([cached]); the keyboard reads it without touching the Keystore while typing.
 * The v3.20 single fields (me_name …) move into the sealed list the first time it loads and are then deleted.
 */
object InfoStore {
    const val FILE = "matraki_info"
    private const val BLOB = "sealed"
    private const val ALIAS = "matraki_info_v1"
    private val LEGACY = listOf("me_name", "me_phone", "me_email", "me_addr")
    @Volatile private var cache: List<InfoEntry>? = null
    /** Changes whenever the list changes (the keyboard re-reads its copy). */
    @Volatile var stamp = 0L; private set
    /** The saved list exists but could not be opened (e.g. restored onto another phone without its key). */
    @Volatile var unreadable = false; private set
    /** Tests: a software key instead of the Keystore (Robolectric has no AndroidKeyStore). */
    @Volatile var keyOverride: SecretKey? = null

    fun cached(): List<InfoEntry> = cache ?: emptyList()
    val isLoaded get() = cache != null
    private fun sp(ctx: Context): SharedPreferences = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun key(): SecretKey? {
        keyOverride?.let { return it }
        return try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: run {
                val g = KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                g.init(android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).setRandomizedEncryptionRequired(true).build())
                g.generateKey()
            }
        } catch (_: Throwable) { null }
    }

    /** Reads (and on first use migrates) the list. Safe on any thread; the Keystore is touched once per process. */
    fun load(ctx: Context): List<InfoEntry> {
        cache?.let { return it }
        synchronized(this) {
            cache?.let { return it }
            val sp = sp(ctx)
            val sealed = sp.getString(BLOB, null)
            var list: List<InfoEntry> = emptyList()
            unreadable = false
            if (sealed != null) {
                val k = key()
                val plain = if (k != null) AesGcm.open(k, sealed) else null
                if (plain != null) list = InfoCodec.decode(plain) else unreadable = true
            }
            val main = ctx.applicationContext.getSharedPreferences("matraki", Context.MODE_PRIVATE)
            val legacy = InfoCodec.fromLegacy(main.getString("me_name", "") ?: "", main.getString("me_phone", "") ?: "",
                main.getString("me_email", "") ?: "", main.getString("me_addr", "") ?: "")
            if (legacy.isNotEmpty()) {
                val add = legacy.filter { l -> list.none { it.type == l.type && it.value == l.value } }
                    .mapIndexed { i, e -> e.copy(id = InfoCodec.newId(System.currentTimeMillis(), i)) }
                val merged = list + add
                // never overwrite a sealed list that could not be opened (a transient Keystore failure must not
                // destroy it): the legacy fields stay where they were and are only shown from memory
                if (!unreadable && write(ctx, merged)) { main.edit().apply { LEGACY.forEach { remove(it) } }.apply(); list = merged }
                else list = merged
            }
            cache = list; stamp++
            return list
        }
    }

    private fun write(ctx: Context, l: List<InfoEntry>): Boolean {
        val k = key() ?: return false
        val sealed = try { AesGcm.seal(k, InfoCodec.encode(l)) } catch (_: Throwable) { return false }
        return sp(ctx).edit().putString(BLOB, sealed).commit()
    }

    /**
     * Saves the whole list; false when the phone's Keystore could not seal it (nothing is written in the clear).
     * While the saved list is [unreadable] a save would overwrite it for good, so it is refused unless [force]
     * (the user explicitly confirmed replacing a list this phone cannot open).
     */
    fun save(ctx: Context, l: List<InfoEntry>, force: Boolean = false): Boolean {
        synchronized(this) {
            if (unreadable && !force) return false
            if (!write(ctx, l)) return false
            cache = l; unreadable = false; stamp++
            return true
        }
    }

    fun clear(ctx: Context) {
        synchronized(this) { sp(ctx).edit().clear().commit(); cache = emptyList(); unreadable = false; stamp++ }
    }

    /** Tests: forget the in-memory copy. */
    fun reset() { cache = null; unreadable = false; stamp++ }
}
