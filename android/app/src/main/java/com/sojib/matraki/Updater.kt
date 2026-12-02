package com.sojib.matraki

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.provider.Settings
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Self-update from GitHub: reads android/update.json, downloads the newer APK, checks its
 * SHA-256, package name, version and signing certificate, then hands it to the system installer.
 * Android never lets a sideloaded app install silently, so the last step is one tap on «Install».
 * Never called from the keyboard's typing path: only the settings app, the job and the receiver use it.
 */
object Updater {
    const val JOB_CHECK = 7701
    const val JOB_DOWNLOAD = 7702
    const val CHANNEL = "updates"
    const val NOTIF_ID = 7703
    const val APK_MIME = "application/vnd.android.package-archive"
    const val EXTRA_OPEN = "matraki_open_update"
    const val EXTRA_INSTALL = "matraki_install_update"
    private const val CHECK_EVERY_MS = 12 * 3_600_000L
    private const val OPEN_THROTTLE_MS = 3 * 3_600_000L
    private const val MAX_FEED = 64 * 1024
    private const val MAX_APK = 60L * 1024 * 1024

    enum class Phase { IDLE, CHECKING, DOWNLOADING }
    @Volatile var phase = Phase.IDLE
    @Volatile var progress = 0
    /** Last error key: net, feed, sha, size, sig, pkg, space. */
    @Volatile var lastError: String? = null
    @Volatile var cancel = false
    private val lock = Any()

    // ------------------------------------------------------------ versions
    @Suppress("DEPRECATION")
    fun installedCode(ctx: Context): Long = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    } catch (_: Exception) { 0L }

    fun installedName(ctx: Context): String = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?" } catch (_: Exception) { "?" }

    /** The last feed read from GitHub, if any. */
    fun cached(ctx: Context): UpdateInfo? = UpdateFeed.parse(Prefs(ctx).updFeed)

    /** Cached feed when it is newer than the installed app. */
    fun available(ctx: Context): UpdateInfo? = cached(ctx)?.takeIf { UpdateFeed.applies(it, installedCode(ctx), Build.VERSION.SDK_INT) }

    // ------------------------------------------------------------ files
    fun apkFile(ctx: Context) = File(File(ctx.cacheDir, "updates").apply { mkdirs() }, "matraki-update.apk")

    /** The verified, downloaded APK when it is still newer than the installed app. */
    fun readyFile(ctx: Context): File? {
        val p = Prefs(ctx); val f = apkFile(ctx); val info = available(ctx) ?: return null
        return if (p.updReadyCode == info.versionCode && f.exists() && f.length() == info.size) f else null
    }

    /** Removes an APK that is already installed or stale. */
    fun cleanup(ctx: Context) {
        val p = Prefs(ctx)
        if (p.updReadyCode.toLong() <= installedCode(ctx)) { apkFile(ctx).delete(); File(apkFile(ctx).path + ".part").delete(); p.updReadyCode = 0 }
    }

    // ------------------------------------------------------------ network
    fun isMetered(ctx: Context): Boolean = try {
        (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    } catch (_: Exception) { true }

    private fun open(url: String, connect: Int, read: Int): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = connect; readTimeout = read; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MatraKi-Android-Updater")
            setRequestProperty("Cache-Control", "no-cache")
        }

    /** Reads the feed (GitHub raw, then jsDelivr). Blocking: call off the main thread. */
    fun fetchFeed(): Pair<String, UpdateInfo>? {
        for (u in UpdateFeed.urls) {
            try {
                val c = open(u + "?t=" + System.currentTimeMillis() / 60_000, 10_000, 15_000)
                try {
                    if (c.responseCode != 200) continue
                    val bytes = c.inputStream.use { inp ->
                        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192)
                        while (true) { val n = inp.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > MAX_FEED) throw IllegalStateException("feed too big") }
                        out.toByteArray()
                    }
                    val txt = String(bytes, Charsets.UTF_8)
                    UpdateFeed.parse(txt)?.let { return txt to it }
                } finally { c.disconnect() }
            } catch (_: Exception) {}
        }
        return null
    }

    /** Checks GitHub now. Returns the newer build, or null when up to date or offline (lastError says which). */
    fun check(ctx: Context): UpdateInfo? {
        val p = Prefs(ctx)
        phase = Phase.CHECKING; lastError = null
        try {
            val r = fetchFeed()
            if (r == null) { lastError = "net"; return null }
            p.updFeed = r.first; p.updLastCheck = System.currentTimeMillis()
            cleanup(ctx)
            return r.second.takeIf { UpdateFeed.applies(it, installedCode(ctx), Build.VERSION.SDK_INT) }
        } finally { if (phase == Phase.CHECKING) phase = Phase.IDLE }
    }

    /** Downloads and verifies the APK. True when it is ready to install. Blocking. */
    fun download(ctx: Context, info: UpdateInfo): Boolean = synchronized(lock) {
        val p = Prefs(ctx)
        phase = Phase.DOWNLOADING; progress = 0; lastError = null; cancel = false
        val dst = apkFile(ctx); val part = File(dst.path + ".part")
        try {
            if (readyFile(ctx) != null) { progress = 100; return true }
            if (info.size > MAX_APK) { lastError = "size"; return false }
            if (ctx.cacheDir.usableSpace < info.size + 5_000_000L) { lastError = "space"; return false }
            var ok = false
            for (url in listOf(info.apkUrl, info.apkMirror).filter { it.isNotEmpty() }) {
                part.delete(); progress = 0
                try {
                    val c = open(url, 15_000, 30_000)
                    try {
                        if (c.responseCode != 200) continue
                        val md = MessageDigest.getInstance("SHA-256"); var got = 0L
                        c.inputStream.use { inp -> part.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (cancel) throw InterruptedException("cancelled")
                                val n = inp.read(buf); if (n < 0) break
                                got += n; if (got > info.size) throw IllegalStateException("too big")
                                out.write(buf, 0, n); md.update(buf, 0, n)
                                progress = ((got * 100) / info.size).toInt().coerceIn(0, 100)
                            }
                        } }
                        if (got != info.size) { lastError = "size"; continue }
                        if (UpdateFeed.hex(md.digest()) != info.sha256) { lastError = "sha"; continue }
                        ok = true
                    } finally { c.disconnect() }
                } catch (e: InterruptedException) { lastError = "net"; return false }
                catch (_: Exception) { lastError = lastError ?: "net" }
                if (ok) break
            }
            if (!ok) { part.delete(); if (lastError == null) lastError = "net"; return false }
            val v = verifyApk(ctx, part, info)
            if (v != null) { lastError = v; part.delete(); return false }
            dst.delete()
            if (!part.renameTo(dst)) { part.copyTo(dst, true); part.delete() }
            dst.setReadable(true, false)
            p.updReadyCode = info.versionCode; lastError = null; progress = 100
            return true
        } finally { phase = Phase.IDLE }
    }

    /** Null when the APK is our package, the announced version and signed with the installed app's key. */
    @Suppress("DEPRECATION")
    fun verifyApk(ctx: Context, f: File, info: UpdateInfo): String? {
        val pm = ctx.packageManager
        val flags = PackageManager.GET_SIGNATURES or (if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0)
        val arc = pm.getPackageArchiveInfo(f.path, flags) ?: return "pkg"
        if (arc.packageName != ctx.packageName) return "pkg"
        val code = if (Build.VERSION.SDK_INT >= 28) arc.longVersionCode else arc.versionCode.toLong()
        if (code != info.versionCode.toLong()) return "pkg"
        val mine = certs(try { pm.getPackageInfo(ctx.packageName, flags) } catch (_: Exception) { null })
        val theirs = certs(arc)
        if (mine.isEmpty() || theirs.isEmpty() || theirs.intersect(mine).isEmpty()) return "sig"
        return null
    }

    @Suppress("DEPRECATION")
    private fun certs(pi: PackageInfo?): Set<String> {
        if (pi == null) return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        val sigs = (if (Build.VERSION.SDK_INT >= 28) pi.signingInfo?.apkContentsSigners else null)?.takeIf { it.isNotEmpty() } ?: pi.signatures
        return sigs?.map { UpdateFeed.hex(md.digest(it.toByteArray())) }?.toSet() ?: emptySet()
    }

    // ------------------------------------------------------------ install
    fun canInstall(ctx: Context) = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun unknownSourcesIntent(ctx: Context): Intent =
        if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
        else Intent(Settings.ACTION_SECURITY_SETTINGS)

    /** The system installer for the downloaded APK (one tap on «Install»). */
    @Suppress("DEPRECATION")
    fun installIntent(ctx: Context): Intent = Intent(Intent.ACTION_INSTALL_PACKAGE)
        .setDataAndType(UpdateProvider.uri(ctx), APK_MIME)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        .putExtra(Intent.EXTRA_RETURN_RESULT, false)

    // ------------------------------------------------------------ scheduling
    /** Schedules (or cancels) the 12-hour background check. Cheap and idempotent. */
    fun schedule(ctx: Context) {
        try {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (!Prefs(ctx).updAuto) { js.cancel(JOB_CHECK); js.cancel(JOB_DOWNLOAD); return }
            val cur = js.allPendingJobs.firstOrNull { it.id == JOB_CHECK }
            if (cur != null && cur.isPeriodic && cur.intervalMillis == CHECK_EVERY_MS) return
            js.schedule(JobInfo.Builder(JOB_CHECK, ComponentName(ctx, UpdateJob::class.java))
                .setPeriodic(CHECK_EVERY_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build())
        } catch (_: Exception) {}
    }

    /** One-shot background download, waiting for Wi-Fi (unmetered) when asked. */
    fun scheduleDownload(ctx: Context) {
        try {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            js.schedule(JobInfo.Builder(JOB_DOWNLOAD, ComponentName(ctx, UpdateJob::class.java))
                .setRequiredNetworkType(if (Prefs(ctx).updWifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build())
        } catch (_: Exception) {}
    }

    /** Check when the settings app opens, at most every few hours. */
    fun checkOnOpen(ctx: Context, done: (() -> Unit)? = null) {
        val p = Prefs(ctx)
        if (!p.updAuto || System.currentTimeMillis() - p.updLastCheck < OPEN_THROTTLE_MS || phase != Phase.IDLE) return
        val app = ctx.applicationContext
        Thread { try { background(app, fromJob = false) } catch (_: Exception) {}; done?.invoke() }.start()
    }

    /** Shared background flow: check, auto-download if allowed, then notify. */
    fun background(ctx: Context, fromJob: Boolean, downloadOnly: Boolean = false) {
        val p = Prefs(ctx)
        val info = (if (downloadOnly) available(ctx) else check(ctx)) ?: return
        if (p.updAutoDownload) {
            if (p.updWifiOnly && isMetered(ctx)) { scheduleDownload(ctx); notify(ctx, info, ready = false); return }
            if (download(ctx, info)) { notify(ctx, info, ready = true); return }
        }
        notify(ctx, info, ready = false)
    }

    // ------------------------------------------------------------ notification
    fun notify(ctx: Context, info: UpdateInfo, ready: Boolean) {
        val p = Prefs(ctx)
        if (!p.updNotify) return
        val key = "${info.versionCode}:${if (ready) 1 else 0}"
        if (p.updNotified == key) return
        val en = p.uiEnglish
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 24 && !nm.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, if (en) "Updates" else "আপডেট", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = if (en) "New MatraKi versions" else "MatraKi-র নতুন সংস্করণ"
            })
            val open = Intent(ctx, SettingsActivity::class.java).putExtra(EXTRA_OPEN, true).putExtra(EXTRA_INSTALL, ready)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pi = PendingIntent.getActivity(ctx, 77, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val title = if (ready) (if (en) "MatraKi ${info.versionName} is ready to install" else "MatraKi ${info.versionName} ইনস্টলের জন্য তৈরি")
                        else (if (en) "MatraKi ${info.versionName} is available" else "MatraKi ${info.versionName} এসেছে")
            val notes = UpdateFeed.noteLines(if (en) info.notesEn.ifBlank { info.notesBn } else info.notesBn.ifBlank { info.notesEn })
            val text = if (ready) (if (en) "Tap to install. Your settings and words stay." else "ট্যাপ করে ইনস্টল করুন। সেটিংস ও শেখা শব্দ সব থাকবে।")
                       else (if (en) "Tap to download and install." else "ট্যাপ করে ডাউনলোড ও ইনস্টল করুন।")
            @Suppress("DEPRECATION")
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL) else Notification.Builder(ctx)
            b.setSmallIcon(R.drawable.lc_download).setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true)
                .setStyle(Notification.BigTextStyle().bigText(text + if (notes.isEmpty()) "" else "\n• " + notes.take(4).joinToString("\n• ")))
            nm.notify(NOTIF_ID, b.build())
            p.updNotified = key
        } catch (_: Exception) {}
    }

    fun clearNotification(ctx: Context) { try { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID) } catch (_: Exception) {} }
}

/** Periodic check (JOB_CHECK) and Wi-Fi download (JOB_DOWNLOAD). */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            var retry = false
            try {
                Updater.background(app, fromJob = true, downloadOnly = params.jobId == Updater.JOB_DOWNLOAD)
                retry = params.jobId == Updater.JOB_DOWNLOAD && Updater.readyFile(app) == null && Updater.lastError == "net"
            } catch (_: Exception) {}
            jobFinished(params, retry)
        }.start()
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { Updater.cancel = true; return params.jobId == Updater.JOB_DOWNLOAD }
}

/** Re-schedules the check after a reboot or after the app itself was updated. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Updater.schedule(ctx)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) { Updater.cleanup(ctx); Updater.clearNotification(ctx) }
    }
}

/** Serves only the downloaded update APK to the system installer (no AndroidX FileProvider). */
class UpdateProvider : ContentProvider() {
    companion object {
        fun authority(ctx: Context) = ctx.packageName + ".updates"
        fun uri(ctx: Context): Uri = Uri.parse("content://" + authority(ctx) + "/matraki-update.apk")
    }
    private fun file(uri: Uri): File? {
        val c = context ?: return null
        return if (uri.lastPathSegment == "matraki-update.apk") Updater.apkFile(c).takeIf { it.exists() } else null
    }
    override fun onCreate() = true
    override fun getType(uri: Uri) = Updater.APK_MIME
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException("read only")
        val f = file(uri) ?: throw java.io.FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val f = file(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val c = MatrixCursor(cols)
        c.addRow(cols.map { when (it) { OpenableColumns.DISPLAY_NAME -> f.name; OpenableColumns.SIZE -> f.length(); else -> null } }.toTypedArray())
        return c
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
}
