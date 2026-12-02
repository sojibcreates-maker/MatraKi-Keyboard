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
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Update check against GitHub (android/update.json). Since v3.6.1 the app never downloads or
 * installs anything itself: when a newer version exists it shows a notification and an
 * «ডাউনলোড করুন» button that open the download link in the browser, and the user installs it.
 * Never called from the keyboard's typing path: only the settings app, the job and the receiver use it.
 */
object Updater {
    const val JOB_CHECK = 7701
    private const val JOB_OLD_DOWNLOAD = 7702   // v3.6's download job; cancelled if still pending
    const val CHANNEL = "updates"
    const val NOTIF_ID = 7703
    const val EXTRA_OPEN = "matraki_open_update"
    private const val CHECK_EVERY_MS = 12 * 3_600_000L
    private const val OPEN_THROTTLE_MS = 3 * 3_600_000L
    private const val MAX_FEED = 64 * 1024

    enum class Phase { IDLE, CHECKING }
    @Volatile var phase = Phase.IDLE
    /** Last error key: net. */
    @Volatile var lastError: String? = null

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

    /** Opens the new version's download link in the browser; the user installs it themselves. */
    fun downloadIntent(info: UpdateInfo): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(UpdateFeed.downloadUrl(info))).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Removes what v3.6 left behind (its cache folder and old settings keys). */
    fun cleanup(ctx: Context) {
        try { File(ctx.cacheDir, "updates").deleteRecursively() } catch (_: Exception) {}
        Prefs(ctx).dropOldUpdateKeys()
    }

    // ------------------------------------------------------------ network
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
            return r.second.takeIf { UpdateFeed.applies(it, installedCode(ctx), Build.VERSION.SDK_INT) }
        } finally { if (phase == Phase.CHECKING) phase = Phase.IDLE }
    }

    // ------------------------------------------------------------ scheduling
    /** Schedules (or cancels) the 12-hour background check. Cheap and idempotent. */
    fun schedule(ctx: Context) {
        try {
            val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (js.allPendingJobs.any { it.id == JOB_OLD_DOWNLOAD }) js.cancel(JOB_OLD_DOWNLOAD)
            if (!Prefs(ctx).updAuto) { js.cancel(JOB_CHECK); return }
            val cur = js.allPendingJobs.firstOrNull { it.id == JOB_CHECK }
            if (cur != null && cur.isPeriodic && cur.intervalMillis == CHECK_EVERY_MS) return
            js.schedule(JobInfo.Builder(JOB_CHECK, ComponentName(ctx, UpdateJob::class.java))
                .setPeriodic(CHECK_EVERY_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build())
        } catch (_: Exception) {}
    }

    /** Check when the settings app opens, at most every few hours. */
    fun checkOnOpen(ctx: Context, done: (() -> Unit)? = null) {
        val p = Prefs(ctx)
        if (!p.updAuto || System.currentTimeMillis() - p.updLastCheck < OPEN_THROTTLE_MS || phase != Phase.IDLE) return
        val app = ctx.applicationContext
        Thread { try { background(app) } catch (_: Exception) {}; done?.invoke() }.start()
    }

    /** Shared background flow: check, then notify. */
    fun background(ctx: Context) {
        val info = check(ctx) ?: return
        notify(ctx, info)
    }

    // ------------------------------------------------------------ notification
    fun notify(ctx: Context, info: UpdateInfo) {
        val p = Prefs(ctx)
        if (!p.updNotify) return
        val key = "${info.versionCode}:link"
        if (p.updNotified == key) return
        val en = p.uiEnglish
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 24 && !nm.areNotificationsEnabled()) return
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, if (en) "Updates" else "আপডেট", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = if (en) "New MatraKi versions" else "মাত্রা-কী-র নতুন সংস্করণ"
            })
            val pi = PendingIntent.getActivity(ctx, 77, downloadIntent(info), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val title = if (en) "MatraKi ${info.versionName} is out — tap to download" else "মাত্রা-কী ${info.versionName} এসেছে — ডাউনলোড করতে ট্যাপ করুন"
            val text = if (en) "Opens the download in your browser; then open the file to install it." else "ব্রাউজারে ডাউনলোড খুলবে; তারপর ফাইলটা খুলে ইনস্টল করুন।"
            val notes = UpdateFeed.noteLines(if (en) info.notesEn.ifBlank { info.notesBn } else info.notesBn.ifBlank { info.notesEn })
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

/** Re-schedules the check after a reboot or after the app itself was updated. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Updater.schedule(ctx)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) { Updater.cleanup(ctx); Updater.clearNotification(ctx) }
    }
}
