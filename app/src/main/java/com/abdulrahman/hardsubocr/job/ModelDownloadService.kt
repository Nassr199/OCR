package com.abdulrahman.hardsubocr.job

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.abdulrahman.hardsubocr.R
import com.abdulrahman.hardsubocr.data.LocalModelStore
import com.abdulrahman.hardsubocr.data.ModelDownloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 3.0.48: keeps the app's process alive while a local model downloads ([ModelDownloads]) and shows its progress
 * in the notifications; it stops itself when no download is left.
 */
class ModelDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null
    private var loop: kotlinx.coroutines.Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // every start is answered with startForeground (Android requires it after startForegroundService)
        goForeground(notification("تنزيل النموذج", "جارٍ الاتصال…", 0, true))
        // 3.0.49: the notification's buttons (the saved download is the one record the app's screen reads too)
        val store = LocalModelStore(this)
        when (intent?.action) {
            ACTION_PAUSE -> store.saved()?.let { d ->
                store.pause(d)
                Notifications.notify(this, Notifications.ID_DOWNLOAD_PAUSED, pausedNotification(d.name, store.doneOnDisk(d), d.sizes.sum()))
            }
            ACTION_RESUME -> {
                androidx.core.app.NotificationManagerCompat.from(this).cancel(Notifications.ID_DOWNLOAD_PAUSED)
                store.saved()?.let { store.resume(it) }
            }
            ACTION_CANCEL -> {
                androidx.core.app.NotificationManagerCompat.from(this).cancel(Notifications.ID_DOWNLOAD_PAUSED)
                store.cancelSaved()
            }
        }
        if (wakeLock?.isHeld != true) runCatching {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HardSubOCR:download").apply {
                setReferenceCounted(false)
                acquire(3 * 60 * 60 * 1000L)
            }
        }
        if (loop?.isActive != true) {
            loop = scope.launch {
                var lastDone = -1L
                var lastAt = System.currentTimeMillis()
                var speed = 0.0
                while (isActive) {
                    val list = ModelDownloads.running()
                    if (list.isEmpty()) break
                    val done = list.sumOf { it.done }
                    val total = list.sumOf { it.total }
                    val now = System.currentTimeMillis()
                    if (lastDone >= 0 && now > lastAt) speed = speed * 0.6 + 0.4 * ((done - lastDone) / 1048576.0) / ((now - lastAt) / 1000.0)
                    lastDone = done; lastAt = now
                    val pct = if (total > 0) (done * 100 / total).toInt() else 0
                    val text = buildString {
                        append("%.0f / %.0f م.ب".format(java.util.Locale.US, done / 1048576.0, total / 1048576.0))
                        if (speed > 0.05) append("  •  %.1f م.ب/ث".format(java.util.Locale.US, speed))
                    }
                    Notifications.notify(this@ModelDownloadService, Notifications.ID_DOWNLOAD,
                        notification("تنزيل «${list.first().name}» — $pct%", text, pct, total <= 0))
                    delay(1000)
                }
                // no download left: the service goes (a download started after this starts it again)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun action(what: String): android.app.PendingIntent = android.app.PendingIntent.getForegroundService(
        this, what.hashCode(), Intent(this, ModelDownloadService::class.java).setAction(what),
        android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** A paused download stays in the notifications with «متابعة» and «إلغاء» after the service has gone. */
    private fun pausedNotification(name: String, done: Long, total: Long) =
        NotificationCompat.Builder(this, Notifications.CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_ocr)
            .setContentTitle("التنزيل متوقف مؤقتًا: $name")
            .setContentText(if (total > 0) "%.0f / %.0f م.ب".format(java.util.Locale.US, done / 1048576.0, total / 1048576.0) else "يكمل من حيث توقف")
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0, false)
            .setContentIntent(Notifications.openAppIntent(this))
            .addAction(0, "متابعة", action(ACTION_RESUME))
            .addAction(0, "إلغاء", action(ACTION_CANCEL))
            .build()

    private fun notification(title: String, text: String, percent: Int, indeterminate: Boolean) =
        NotificationCompat.Builder(this, Notifications.CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_ocr)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setProgress(100, percent.coerceIn(0, 100), indeterminate)
            .setContentIntent(Notifications.openAppIntent(this))
            .addAction(0, "إيقاف مؤقت", action(ACTION_PAUSE))
            .addAction(0, "إلغاء", action(ACTION_CANCEL))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()

    private fun goForeground(n: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(Notifications.ID_DOWNLOAD, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(Notifications.ID_DOWNLOAD, n)
    }

    /** Android 15: dataSync services get 6 h per day; the download goes on while the app is open, and continues later. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_PAUSE = "com.abdulrahman.hardsubocr.download.PAUSE"
        const val ACTION_RESUME = "com.abdulrahman.hardsubocr.download.RESUME"
        const val ACTION_CANCEL = "com.abdulrahman.hardsubocr.download.CANCEL"

        /** Called with the app in front (the download was asked for there); a refusal leaves the download running. */
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, ModelDownloadService::class.java)) }
        }
    }
}
