package com.smarttvsafety.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Keeps a download going while the app is closed, and survives the process being killed: the record
 * it writes is what the app reopens onto. The notification is silent and never vibrates.
 */
class UpdateDownloadService : Service() {
    private val running = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        channel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val info = infoFrom(intent)
        if (info == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground(info.version, 0)
        if (running.compareAndSet(false, true)) {
            Thread({ transfer(info) }, "update-download").apply { isDaemon = true }.start()
        }
        // Redelivered with the same intent if Android kills the process: the transfer resumes from the part file.
        return START_REDELIVER_INTENT
    }

    private fun transfer(info: UpdateInfo) {
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_RECORD, DownloadRecord.of(info, DownloadRecord.RUNNING).toJson()).apply()
        val meter = SpeedMeter()
        var attempt = 0
        var lastBytes = 0L
        while (true) {
            val result = Updater.downloadWithReason(this, info) { bytes, total ->
                lastBytes = bytes
                val speed = meter.sample(bytes, android.os.SystemClock.elapsedRealtime())
                DownloadCenter.publish(DownloadUiState.Running(info.version, bytes, total, speed, waitingForNetwork = false))
                notifyProgress(info.version, TransferFormat.percent(bytes, total))
            }
            when (result) {
                is DownloadResult.Ok -> {
                    prefs.edit().putString(KEY_RECORD, DownloadRecord.of(info, DownloadRecord.READY).toJson()).apply()
                    DownloadCenter.publish(DownloadUiState.Ready(info.version))
                    notifyText(info.version, "التحديث نزل. اضغط عشان تثبته.", 100, ongoing = false)
                    finish()
                    return
                }
                is DownloadResult.Failed -> {
                    // A dropped line holds the partial and tries again by itself; anything else is the end.
                    if (DownloadRetry.hold(result.failure) && attempt < DownloadRetry.MAX_ATTEMPTS) {
                        attempt++
                        DownloadCenter.publish(DownloadUiState.Running(info.version, lastBytes, info.size, 0L, waitingForNetwork = true))
                        notifyText(info.version, "الشبكة قطعت. بنستنى ترجع وبنكمل من نفس المكان.", percent(lastBytes, info.size), ongoing = true)
                        try {
                            Thread.sleep(DownloadRetry.delayMs(attempt))
                        } catch (_: InterruptedException) {
                            break
                        }
                        meter.reset()
                        continue
                    }
                    prefs.edit().putString(KEY_RECORD, DownloadRecord.of(info, DownloadRecord.FAILED, result.failure).toJson()).apply()
                    DownloadCenter.publish(DownloadUiState.Failed(info.version, result.failure))
                    notifyText(info.version, "التنزيل وقف: ${result.failure.message}", 0, ongoing = false)
                    finish()
                    return
                }
            }
        }
        finish()
    }

    private fun percent(bytes: Long, total: Long) = TransferFormat.percent(bytes, total)

    private fun finish() {
        running.set(false)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startInForeground(version: String, percent: Int) {
        val n = build(version, percent, "بنزّل التحديث…", ongoing = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    private fun notifyProgress(version: String, percent: Int) =
        notifyText(version, "بنزّل التحديث… ${fmtPercent(percent)}", percent, ongoing = true)

    private fun notifyText(version: String, text: String, percent: Int, ongoing: Boolean) {
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIFICATION_ID, build(version, percent, text, ongoing))
    }

    private fun build(version: String, percent: Int, text: String, ongoing: Boolean): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_update_bell)
            .setContentTitle("Smart TV · $version")
            .setContentText(text)
            .setProgress(100, percent.coerceIn(0, 100), false)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()

    /** Silent by construction: no sound, no vibration, no badge. */
    private fun channel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val c = NotificationChannel(CHANNEL, "تنزيل التحديث", NotificationManager.IMPORTANCE_LOW).apply {
            description = "بيبان وقت تنزيل تحديث التطبيق."
            setSound(null, null)
            enableVibration(false)
            vibrationPattern = null
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(c)
    }

    companion object {
        private const val CHANNEL = "update_download"
        private const val NOTIFICATION_ID = 4102
        const val PREFS = "update_download"
        const val KEY_RECORD = "record"

        fun intentFor(ctx: Context, info: UpdateInfo): Intent =
            Intent(ctx, UpdateDownloadService::class.java)
                .putExtra("version", info.version)
                .putExtra("versionCode", info.versionCode ?: 0)
                .putExtra("apkUrl", info.apkUrl)
                .putExtra("size", info.size)
                .putExtra("sha256", info.sha256)
                .putExtra("signerUrl", info.signerUrl)

        fun infoFrom(intent: Intent?): UpdateInfo? {
            val i = intent ?: return null
            val version = i.getStringExtra("version") ?: return null
            val url = i.getStringExtra("apkUrl") ?: return null
            val size = i.getLongExtra("size", 0L)
            val sha = i.getStringExtra("sha256") ?: return null
            val signerUrl = i.getStringExtra("signerUrl")?.takeIf(UpdateLogic::isAllowedReleaseUrl)
            if (!UpdateLogic.isAllowedReleaseUrl(url) || size <= 0L || sha.isEmpty()) return null
            return UpdateInfo(version, "", url, size, sha, i.getIntExtra("versionCode", 0).takeIf { it > 0 }, signerUrl)
        }

        fun record(ctx: Context): DownloadRecord? =
            DownloadRecord.fromJson(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RECORD, null))

        fun forget(ctx: Context) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_RECORD).apply()
        }
    }
}
