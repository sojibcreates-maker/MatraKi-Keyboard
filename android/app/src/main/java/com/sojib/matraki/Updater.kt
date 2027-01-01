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
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * v4.0 built-in updater («github» flavor; [enabled] is false in the «store» flavor, where the store updates the app).
 *
 *  - Checks android/update.json on GitHub when the app opens (at most every 30 min) and every ~12 h (JobScheduler).
 *  - A newer build shows «নতুন আপডেট» in Settings and a notification.
 *  - «ডাউনলোড» downloads the APK inside the app with progress; a broken download resumes (HTTP Range) next time,
 *    partial files of other versions are deleted.
 *  - Before installing, the file must match the feed's size and SHA-256, be this app's package with a higher
 *    versionCode, and be signed with the MatraKi release certificate ([BuildConfig.UPDATE_CERT_SHA256]).
 *  - Installs through a PackageInstaller session (Android asks the user to confirm); Android 8+ first needs
 *    «অজানা অ্যাপ ইনস্টল» for MatraKi, which Settings explains in Bangla. Fallback: ACTION_VIEW through
 *    [UpdateFileProvider].
 * Never called from the keyboard's typing path.
 */
object Updater {
    const val JOB_CHECK = 7701
    private const val JOB_OLD_DOWNLOAD = 7702   // v3.6's download job; cancelled if still pending
    const val CHANNEL = "updates"
    const val NOTIF_ID = 7703
    const val NOTIF_PROGRESS = 7704
    const val EXTRA_OPEN = "matraki_open_update"
    const val EXTRA_START = "matraki_start_update"
    private const val CHECK_EVERY_MS = 12 * 3_600_000L
    private const val OPEN_THROTTLE_MS = 30 * 60_000L
    private const val MAX_FEED = 64 * 1024
    const val APK_MIME = "application/vnd.android.package-archive"

    /** False in the «store» flavor: no checks, no downloads, no install permission. */
    val enabled: Boolean get() = BuildConfig.UPDATER_ENABLED
    val expectedCert: String get() = BuildConfig.UPDATE_CERT_SHA256

    enum class Phase { IDLE, CHECKING }
    @Volatile var phase = Phase.IDLE
    /** Last check error key: net. */
    @Volatile var lastError: String? = null

    enum class Dl { IDLE, DOWNLOADING, VERIFYING, READY, NEED_PERMISSION, INSTALLING, FAILED }
    @Volatile var dl = Dl.IDLE; private set
    @Volatile var dlDone = 0L; private set
    @Volatile var dlTotal = 0L; private set
    /** Download / install error key (see [UpdatePlan.errorText]). */
    @Volatile var dlError: String? = null; private set
    @Volatile var dlFile: File? = null; private set
    @Volatile private var dlCode = 0
    @Volatile private var cancel = false

    // ------------------------------------------------------------ versions
    @Suppress("DEPRECATION")
    fun installedCode(ctx: Context): Long = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    } catch (_: Exception) { 0L }

    fun installedName(ctx: Context): String = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?" } catch (_: Exception) { "?" }

    @Volatile private var certCache: String? = null
    /** SHA-256 of the installed app's signing certificate ("" when it can't be read). */
    fun installedCert(ctx: Context): String = certCache ?: try {
        @Suppress("DEPRECATION")
        val pi = if (Build.VERSION.SDK_INT >= 28) ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                 else ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES)
        certOf(pi).firstOrNull() ?: ""
    } catch (_: Exception) { "" }.also { certCache = it }

    /** Certificate digests of a package (the current signer first). */
    @Suppress("DEPRECATION")
    fun certOf(pi: PackageInfo?): List<String> {
        if (pi == null) return emptyList()
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val si = pi.signingInfo ?: return emptyList()
            if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory?.reversedArray()
        } else pi.signatures
        return sigs?.map { UpdateFeed.hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray())) } ?: emptyList()
    }

    /** The last feed read from GitHub, if any. */
    fun cached(ctx: Context): UpdateInfo? = UpdateFeed.parse(Prefs(ctx).updFeed)

    /** Cached feed when it is newer than the installed app. */
    fun available(ctx: Context): UpdateInfo? = if (!enabled) null else cached(ctx)?.takeIf { UpdateFeed.applies(it, installedCode(ctx), Build.VERSION.SDK_INT) }

    /** This install can't take the update in place (it was signed with the old key): uninstall once, then install. */
    fun needsReinstall(ctx: Context, info: UpdateInfo) = UpdateFeed.needsReinstall(info, installedCode(ctx), installedCert(ctx))

    /** The update can be downloaded and installed inside the app. */
    fun canInApp(ctx: Context, info: UpdateInfo) = enabled && UpdateFeed.inApp(info, expectedCert) && !needsReinstall(ctx, info)

    /** Opens the release page in the browser (fallback, and for the one-time reinstall). */
    fun downloadIntent(info: UpdateInfo): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(UpdateFeed.downloadUrl(info))).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun dir(ctx: Context) = File(if (Build.VERSION.SDK_INT >= 21) ctx.noBackupFilesDir else ctx.filesDir, "updates")

    /** Removes v3.6 leftovers and every update file except the current feed's (a finished or partial download). */
    fun cleanup(ctx: Context, all: Boolean = false) {
        try { File(ctx.cacheDir, "updates").deleteRecursively() } catch (_: Exception) {}
        Prefs(ctx).dropOldUpdateKeys()
        try {
            val keep = if (all) null else available(ctx)?.let { UpdateFeed.fileName(it) }
            dir(ctx).listFiles()?.forEach { f -> if (keep == null || !f.name.startsWith(keep)) f.delete() }
            if (all || keep == null) { if (dl != Dl.DOWNLOADING && dl != Dl.VERIFYING) { dl = Dl.IDLE; dlFile = null; dlError = null } }
        } catch (_: Exception) {}
    }

    // ------------------------------------------------------------ network
    private fun open(url: String, connect: Int, read: Int, follow: Boolean = true): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = connect; readTimeout = read; instanceFollowRedirects = follow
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
        if (!enabled) return null
        val p = Prefs(ctx)
        phase = Phase.CHECKING; lastError = null
        try {
            val r = fetchFeed()
            if (r == null) { lastError = "net"; return null }
            p.updFeed = r.first; p.updLastCheck = System.currentTimeMillis()
            return r.second.takeIf { UpdateFeed.applies(it, installedCode(ctx), Build.VERSION.SDK_INT) }
        } finally { if (phase == Phase.CHECKING) phase = Phase.IDLE }
    }

    // ------------------------------------------------------------ scheduling
    /** Schedules (or cancels) the 12-hour background check. Cheap and idempotent. */
    fun schedule(ctx: Context) {
        try {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (js.allPendingJobs.any { it.id == JOB_OLD_DOWNLOAD }) js.cancel(JOB_OLD_DOWNLOAD)
            if (!enabled || !Prefs(ctx).updAuto) { js.cancel(JOB_CHECK); return }
            val cur = js.allPendingJobs.firstOrNull { it.id == JOB_CHECK }
            if (cur != null && cur.isPeriodic && cur.intervalMillis == CHECK_EVERY_MS) return
            js.schedule(JobInfo.Builder(JOB_CHECK, ComponentName(ctx, UpdateJob::class.java))
                .setPeriodic(CHECK_EVERY_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build())
        } catch (_: Exception) {}
    }

    /** Check when the settings app opens (at most every 30 minutes). */
    fun checkOnOpen(ctx: Context, done: (() -> Unit)? = null) {
        if (!enabled) return
        val p = Prefs(ctx)
        if (!p.updAuto || System.currentTimeMillis() - p.updLastCheck < OPEN_THROTTLE_MS || phase != Phase.IDLE) return
        val app = ctx.applicationContext
        Thread { try { background(app) } catch (_: Exception) {}; done?.invoke() }.apply { name = "matraki-update-check" }.start()
    }

    /** Shared background flow: check, then notify. */
    fun background(ctx: Context) {
        val info = check(ctx) ?: return
        notify(ctx, info)
    }

    // ------------------------------------------------------------ download
    /** Starts (or resumes) downloading [info] on a background thread. No-op while one is running. */
    @Synchronized
    fun startDownload(ctx: Context, info: UpdateInfo) {
        if (!canInApp(ctx, info)) return
        if (dl == Dl.DOWNLOADING || dl == Dl.VERIFYING || dl == Dl.INSTALLING) return
        val app = ctx.applicationContext
        cancel = false; dlError = null; dlCode = info.versionCode; dl = Dl.DOWNLOADING; dlDone = 0; dlTotal = info.size
        Thread {
            try { runDownload(app, info) } catch (e: Exception) { fail(app, if (e is java.io.IOException) "net" else "install") }
        }.apply { name = "matraki-update-download"; priority = Thread.NORM_PRIORITY - 1 }.start()
    }

    fun cancelDownload() { cancel = true }

    private fun fail(ctx: Context, key: String) {
        dlError = key; dl = Dl.FAILED
        progressNotif(ctx, null)
    }

    private fun runDownload(ctx: Context, info: UpdateInfo) {
        val d = dir(ctx).apply { mkdirs() }
        // other versions' files go away
        val name = UpdateFeed.fileName(info)
        d.listFiles()?.forEach { if (!it.name.startsWith(name)) it.delete() }
        val done = File(d, name)
        val part = File(d, "$name.part")
        val meta = File(d, "$name.sha")
        // the partial file belongs to this exact build (same checksum), else start over
        if (meta.exists() && meta.readText().trim() != info.sha256) { part.delete(); done.delete() }
        meta.writeText(info.sha256)
        if (done.exists() && done.length() == info.size) { verify(ctx, info, done); return }
        done.delete()
        if (d.usableSpace in 1 until info.size + 4 * 1024 * 1024 - part.length()) { fail(ctx, "space"); return }
        var attempt = 0
        while (true) {
            val from = UpdatePlan.resumeFrom(part.length(), info.size)
            if (from == 0L && part.exists()) part.delete()
            val r = fetchRange(ctx, info, part, from)
            if (cancel) { dl = Dl.IDLE; progressNotif(ctx, null); return }
            if (r == null) break
            attempt++
            if (attempt >= 3) { fail(ctx, r); return }
            Thread.sleep(1500L * attempt)
        }
        if (part.length() != info.size) { part.delete(); fail(ctx, "sha"); return }
        if (!part.renameTo(done)) { fail(ctx, "space"); return }
        verify(ctx, info, done)
    }

    /** Downloads [part] from byte [from]; null when complete, else an error key. */
    private fun fetchRange(ctx: Context, info: UpdateInfo, part: File, from: Long): String? {
        var c: HttpURLConnection? = null
        try {
            // redirects are followed by hand, checking the host before each connection is made, so a redirect
            // to an unknown site is never even requested (the checksum/cert gate still decides the install)
            var url = info.apkDirect
            var code = -1
            var hops = 0
            while (true) {
                if (!UpdateFeed.isTrustedHost(url)) return "host"
                val conn = open(url, 15_000, 30_000, follow = false)
                c = conn
                conn.setRequestProperty("Accept", "application/octet-stream")
                if (from > 0) conn.setRequestProperty("Range", "bytes=$from-")
                code = conn.responseCode
                if (code !in intArrayOf(301, 302, 303, 307, 308)) break
                val loc = conn.getHeaderField("Location") ?: return "host"
                conn.disconnect(); c = null
                if (++hops > 5) return "host"
                url = try { URL(URL(url), loc).toString() } catch (_: Exception) { return "host" }
            }
            val c2 = c ?: return "net"
            val append = when {
                code == 206 && UpdatePlan.rangeStart(c2.getHeaderField("Content-Range")) == from -> true
                code == 200 -> false
                code == 416 -> { part.delete(); return "net" }
                else -> return "net"
            }
            var have = if (append) from else 0L
            dlDone = have; dlTotal = info.size
            RandomAccessFile(part, "rw").use { raf ->
                if (!append) raf.setLength(0)
                raf.seek(have)
                c2.inputStream.use { inp ->
                    val buf = ByteArray(64 * 1024)
                    var lastNotif = 0L
                    while (true) {
                        if (cancel) return "cancel"
                        val n = inp.read(buf); if (n < 0) break
                        if (have + n > info.size) { part.delete(); return "sha" }
                        raf.write(buf, 0, n); have += n; dlDone = have
                        val now = System.currentTimeMillis()
                        if (now - lastNotif > 700) { lastNotif = now; progressNotif(ctx, info) }
                    }
                }
            }
            return if (have == info.size) null else "net"
        } catch (_: java.io.IOException) {
            return "net"
        } finally { try { c?.disconnect() } catch (_: Exception) {} }
    }

    private fun verify(ctx: Context, info: UpdateInfo, f: File) {
        dl = Dl.VERIFYING
        progressNotif(ctx, null)
        val sha = try { FileInputStream(f).use { UpdatePlan.sha256(it) } } catch (_: Exception) { "" }
        if (sha != info.sha256 || f.length() != info.size) { f.delete(); fail(ctx, "sha"); return }
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val pi = try {
            if (Build.VERSION.SDK_INT >= 28) pm.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNING_CERTIFICATES)
            else pm.getPackageArchiveInfo(f.path, PackageManager.GET_SIGNATURES)
        } catch (_: Exception) { null }
        if (pi == null || pi.packageName != ctx.packageName) { f.delete(); fail(ctx, "pkg"); return }
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        if (code <= installedCode(ctx)) { f.delete(); fail(ctx, "old"); return }
        val certs = certOf(pi)
        if (!UpdatePlan.certOk(certs, expectedCert, installedCert(ctx))) { f.delete(); fail(ctx, "cert"); return }
        dlFile = f; dlDone = f.length(); dl = Dl.READY
        notifyReady(ctx, info)
    }

    // ------------------------------------------------------------ install
    /** Android 8+: MatraKi may install apps («অজানা অ্যাপ ইনস্টল»). */
    fun mayInstall(ctx: Context): Boolean = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** The system page where the user allows MatraKi to install apps. */
    fun permissionIntent(ctx: Context): Intent =
        if (Build.VERSION.SDK_INT >= 26) Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
        else Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)

    /** Installs the verified file. Returns false when the permission is missing (state NEED_PERMISSION). */
    fun install(ctx: Context): Boolean {
        val f = dlFile?.takeIf { it.exists() && dl in setOf(Dl.READY, Dl.NEED_PERMISSION, Dl.FAILED, Dl.INSTALLING) } ?: return false
        if (!mayInstall(ctx)) { dl = Dl.NEED_PERMISSION; return false }
        dl = Dl.INSTALLING; dlError = null
        clearNotification(ctx)
        val app = ctx.applicationContext
        Thread {
            try { sessionInstall(app, f) } catch (_: Exception) {
                // a phone without a working PackageInstaller session: the classic installer screen
                if (!viewInstall(app, f)) { dl = Dl.READY; dlError = "install" }
            }
        }.apply { name = "matraki-update-install" }.start()
        return true
    }

    private fun sessionInstall(ctx: Context, f: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(f.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= 33) setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
        }
        val id = pi.createSession(params)
        val s = pi.openSession(id)
        try {
            s.openWrite("matraki.apk", 0, f.length()).use { out -> FileInputStream(f).use { it.copyTo(out, 64 * 1024) }; s.fsync(out) }
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= 31) flags = flags or PendingIntent.FLAG_MUTABLE
            val pending = PendingIntent.getBroadcast(ctx, id, Intent(ctx, UpdateInstallReceiver::class.java).setPackage(ctx.packageName), flags)
            s.commit(pending.intentSender)
        } catch (e: Exception) { try { s.abandon() } catch (_: Exception) {}; throw e }
        finally { s.close() }
    }

    /** ACTION_VIEW through [UpdateFileProvider]: the phone's installer screen. */
    fun viewInstall(ctx: Context, f: File? = dlFile): Boolean {
        val file = f ?: return false
        return try {
            val uri = Uri.parse("content://" + UpdateFileProvider.AUTHORITY + "/" + file.name)
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, APK_MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            dl = Dl.READY; true
        } catch (_: Exception) { false }
    }

    /** Called by [UpdateInstallReceiver] with the session's status. */
    fun onInstallStatus(ctx: Context, status: Int, confirm: Intent?) {
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                if (confirm == null) { dl = Dl.READY; dlError = "install"; return }
                try { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (_: Exception) { confirmNotif(ctx, confirm) }
            }
            PackageInstaller.STATUS_SUCCESS -> { dl = Dl.IDLE; dlFile = null }
            else -> { dl = Dl.READY; dlError = UpdatePlan.statusKey(status) }
        }
    }

    // ------------------------------------------------------------ notification
    private fun channel(ctx: Context, nm: NotificationManager, en: Boolean) {
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, if (en) "Updates" else "আপডেট", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = if (en) "New MatraKi versions" else "মাত্রা-কী-র নতুন সংস্করণ"
        })
    }

    @Suppress("DEPRECATION")
    private fun builder(ctx: Context) = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL) else Notification.Builder(ctx)

    /** Opens Settings › আপডেট (and starts the download when [start]). */
    fun openIntent(ctx: Context, start: Boolean): Intent = Intent(ctx, SettingsActivity::class.java)
        .putExtra(EXTRA_OPEN, true).putExtra(EXTRA_START, start).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    private fun allowed(ctx: Context, nm: NotificationManager) = Build.VERSION.SDK_INT < 24 || nm.areNotificationsEnabled()

    fun notify(ctx: Context, info: UpdateInfo) {
        val p = Prefs(ctx)
        if (!p.updNotify) return
        val key = "${info.versionCode}:inapp"
        if (p.updNotified == key) return
        val en = p.uiEnglish
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!allowed(ctx, nm)) return
            channel(ctx, nm, en)
            val reinstall = needsReinstall(ctx, info)
            val inApp = canInApp(ctx, info)
            val target = if (inApp) openIntent(ctx, true) else if (reinstall) openIntent(ctx, false) else downloadIntent(info)
            val pi = PendingIntent.getActivity(ctx, 77, target, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val title = if (en) "New update — MatraKi ${info.versionName}" else "নতুন আপডেট — মাত্রা-কী ${info.versionName}"
            val text = when {
                reinstall -> if (en) "One-time reinstall needed (new signing key). Tap for the steps." else "এবার একবার আনইনস্টল করে নতুনটা ইনস্টল করতে হবে (নতুন সাইনিং কী)। ধাপগুলো দেখতে ট্যাপ করুন।"
                inApp -> if (en) "Tap to download and install it in the app (${UpdatePlan.mb(info.size)})." else "ট্যাপ করুন, অ্যাপের ভেতরেই ডাউনলোড ও ইনস্টল হবে (${UpdatePlan.mb(info.size)})।"
                else -> if (en) "Tap to open the download page." else "ডাউনলোডের পেজ খুলতে ট্যাপ করুন।"
            }
            val notes = UpdateFeed.noteLines(if (en) info.notesEn.ifBlank { info.notesBn } else info.notesBn.ifBlank { info.notesEn })
            val b = builder(ctx)
            b.setSmallIcon(R.drawable.lc_download).setContentTitle(title).setContentText(text).setContentIntent(pi).setAutoCancel(true)
                .setStyle(Notification.BigTextStyle().bigText(text + if (notes.isEmpty()) "" else "\n• " + notes.take(4).joinToString("\n• ")))
            nm.notify(NOTIF_ID, b.build())
            p.updNotified = key
        } catch (_: Exception) {}
    }

    private fun notifyReady(ctx: Context, info: UpdateInfo) {
        progressNotif(ctx, null)
        val en = Prefs(ctx).uiEnglish
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!allowed(ctx, nm)) return
            channel(ctx, nm, en)
            val pi = PendingIntent.getActivity(ctx, 78, openIntent(ctx, false), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val b = builder(ctx).setSmallIcon(R.drawable.lc_download)
                .setContentTitle(if (en) "MatraKi ${info.versionName} is ready to install" else "মাত্রা-কী ${info.versionName} ইনস্টলের জন্য তৈরি")
                .setContentText(if (en) "Downloaded and verified. Tap to install." else "ডাউনলোড ও যাচাই শেষ। ইনস্টল করতে ট্যাপ করুন।")
                .setContentIntent(pi).setAutoCancel(true)
            nm.notify(NOTIF_ID, b.build())
        } catch (_: Exception) {}
    }

    /** The system's «install?» screen could not be opened from the background: a tap opens it. */
    private fun confirmNotif(ctx: Context, confirm: Intent) {
        val en = Prefs(ctx).uiEnglish
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            channel(ctx, nm, en)
            val pi = PendingIntent.getActivity(ctx, 79, confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            nm.notify(NOTIF_ID, builder(ctx).setSmallIcon(R.drawable.lc_download)
                .setContentTitle(if (en) "Tap to install the MatraKi update" else "মাত্রা-কী আপডেট ইনস্টল করতে ট্যাপ করুন")
                .setContentIntent(pi).setAutoCancel(true).build())
            dl = Dl.READY
        } catch (_: Exception) {}
    }

    /** Download progress in the notification shade (null = remove it). */
    private fun progressNotif(ctx: Context, info: UpdateInfo?) {
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (info == null) { nm.cancel(NOTIF_PROGRESS); return }
            if (!allowed(ctx, nm)) return
            val en = Prefs(ctx).uiEnglish
            channel(ctx, nm, en)
            val pct = UpdatePlan.percent(dlDone, dlTotal)
            val pi = PendingIntent.getActivity(ctx, 80, openIntent(ctx, false), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val b = builder(ctx).setSmallIcon(R.drawable.lc_download).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(pi)
                .setContentTitle(if (en) "Downloading MatraKi ${info.versionName}" else "মাত্রা-কী ${info.versionName} ডাউনলোড হচ্ছে")
                .setContentText(if (en) "$pct%" else SmartTools.bnDigits("$pct") + "%")
                .setProgress(100, pct, dlTotal <= 0)
            if (Build.VERSION.SDK_INT >= 26) b.setChannelId(CHANNEL)
            nm.notify(NOTIF_PROGRESS, b.build())
        } catch (_: Exception) {}
    }

    fun clearNotification(ctx: Context) { try { (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID) } catch (_: Exception) {} }
}

/**
 * v4.0 updater logic without Android classes (unit-tested on the JVM).
 */
object UpdatePlan {
    /** Where to resume a partial download of a [total]-byte file (0 = start over). */
    fun resumeFrom(partLen: Long, total: Long) = if (partLen in 1 until total) partLen else 0L

    /** First byte of a «Content-Range: bytes 100-999/1000» header (-1 when missing or malformed). */
    fun rangeStart(h: String?): Long {
        val m = Regex("""^\s*bytes\s+(\d+)-(\d+)/(\d+|\*)\s*$""").find(h ?: return -1L) ?: return -1L
        return m.groupValues[1].toLongOrNull() ?: -1L
    }

    fun sha256(inp: java.io.InputStream): String {
        val md = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(64 * 1024)
        while (true) { val n = inp.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        return UpdateFeed.hex(md.digest())
    }

    /** The APK is signed with the release certificate (and, when it can be read, the installed app's one too). */
    fun certOk(apkCerts: List<String>, expected: String, installed: String): Boolean {
        if (apkCerts.isEmpty() || expected.isEmpty()) return false
        val cur = apkCerts.first()
        if (cur != expected.lowercase()) return false
        return installed.isEmpty() || installed == cur || apkCerts.contains(installed)
    }

    fun percent(done: Long, total: Long) = if (total <= 0) 0 else ((done * 100) / total).toInt().coerceIn(0, 100)

    fun mb(b: Long) = "%.1f MB".format(java.util.Locale.US, b / 1048576.0)

    /** PackageInstaller status → error key. */
    fun statusKey(status: Int) = when (status) {
        PackageInstallerStatus.CONFLICT -> "conflict"
        PackageInstallerStatus.ABORTED -> "aborted"
        PackageInstallerStatus.STORAGE -> "space"
        PackageInstallerStatus.INVALID -> "sha"
        PackageInstallerStatus.INCOMPATIBLE -> "pkg"
        PackageInstallerStatus.BLOCKED -> "blocked"
        else -> "install"
    }

    /** Bangla / English text for an error key. */
    fun errorText(k: String?, en: Boolean): String? = when (k) {
        null -> null
        "net" -> if (en) "Download stopped (no internet?). Tap again: it continues where it stopped." else "ডাউনলোড থেমে গেছে (ইন্টারনেট নেই?)। আবার চাপুন, যেখানে থেমেছিল সেখান থেকে চলবে।"
        "space" -> if (en) "Not enough free storage for the update." else "আপডেটের জন্য ফোনে যথেষ্ট জায়গা নেই।"
        "sha" -> if (en) "The downloaded file was damaged (checksum mismatch) and was deleted. Try again." else "নামানো ফাইলটা ঠিক ছিল না (SHA-256 মেলেনি), মুছে ফেলা হয়েছে। আবার চেষ্টা করুন।"
        "cert" -> if (en) "The file is not signed by MatraKi, so it was not installed." else "ফাইলটা মাত্রা-কী-র নিজের সাইন করা নয়, তাই ইনস্টল করা হয়নি।"
        "pkg" -> if (en) "This file is not a MatraKi update for this phone." else "এই ফাইলটা এই ফোনের জন্য মাত্রা-কী আপডেট নয়।"
        "old" -> if (en) "This version is not newer than the installed one." else "এই সংস্করণটা ইনস্টল করা সংস্করণের চেয়ে নতুন নয়।"
        "host" -> if (en) "The download was redirected to an unknown site and stopped." else "ডাউনলোড অচেনা সাইটে চলে যাচ্ছিল, তাই থামানো হয়েছে।"
        "conflict" -> if (en) "Android refused the update: the installed MatraKi is signed with an older key. Uninstall it once, then install the new one." else "অ্যান্ড্রয়েড আপডেট নেয়নি: ইনস্টল করা মাত্রা-কী পুরোনো কী-তে সাইন করা। একবার আনইনস্টল করে নতুনটা ইনস্টল করুন।"
        "aborted" -> if (en) "Installation cancelled." else "ইনস্টল বাতিল করা হয়েছে।"
        "blocked" -> if (en) "Installation was blocked on this phone." else "এই ফোনে ইনস্টল আটকে দেওয়া হয়েছে।"
        "cancel" -> null
        else -> if (en) "Couldn't install. Try again, or install from the download page." else "ইনস্টল করা যায়নি। আবার চেষ্টা করুন, অথবা ডাউনলোড পেজ থেকে ইনস্টল করুন।"
    }
}

/** PackageInstaller.STATUS_* values (constants, so [UpdatePlan] stays testable on the JVM). */
object PackageInstallerStatus {
    const val SUCCESS = 0; const val FAILURE = 1; const val BLOCKED = 2; const val ABORTED = 3
    const val INVALID = 4; const val CONFLICT = 5; const val STORAGE = 6; const val INCOMPATIBLE = 7
    const val PENDING_USER_ACTION = -1
}

/** The periodic 12-hour check. */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        Thread {
            try { if (params.jobId == Updater.JOB_CHECK) Updater.background(app) } catch (_: Exception) {}
            jobFinished(params, false)
        }.start()
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean = false
}

/** Re-schedules the check after a reboot or after the app itself was updated (and deletes the used update file). */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Updater.schedule(ctx)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) { Updater.cleanup(ctx, all = true); Updater.clearNotification(ctx) }
    }
}

/** The PackageInstaller session's result («github» flavor). */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        @Suppress("DEPRECATION")
        val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)
        Updater.onInstallStatus(ctx, status, confirm)
    }
}

/**
 * Read-only access to the verified update file for the ACTION_VIEW installer («github» flavor). Serves only files
 * in the updater's own folder, by name, never paths.
 */
class UpdateFileProvider : ContentProvider() {
    companion object { const val AUTHORITY = "com.sojib.matraki.updates" }
    private fun file(uri: Uri): File? {
        val ctx = context ?: return null
        val name = uri.lastPathSegment ?: return null
        if (name.contains('/') || name.contains("..") || !name.endsWith(".apk")) return null
        val d = File(if (Build.VERSION.SDK_INT >= 21) ctx.noBackupFilesDir else ctx.filesDir, "updates")
        return File(d, name).takeIf { it.exists() }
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
        return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf<Any>(f.name, f.length())) }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
