package dev.mydiary.data.local

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import dev.mydiary.tr

/** No credentials or filenames in intents or notifications. */
class BackupService : Service() {
    private var wake: PowerManager.WakeLock? = null
    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        val channel = "diary-transfers"
        val title = tr("Резервные копии", "Backups")
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, title, NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, channel)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title).setOngoing(true).setProgress(0, 0, true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(Intent.ACTION_MAIN)
                .setClassName(packageName, "dev.mydiary.MainActivity"), PendingIntent.FLAG_IMMUTABLE))
            .setVisibility(Notification.VISIBILITY_SECRET).build()
        startForeground(2841, notification)
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MyDiary:Backup")
            .apply { acquire(60 * 60 * 1000L) }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY
    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }
    override fun onDestroy() {
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    companion object {
        suspend fun during(context: Context, action: suspend () -> Unit) {
            val intent = Intent(context, BackupService::class.java)
            val started = runCatching { context.startForegroundService(intent) != null }.getOrDefault(false)
            try { action() } finally { if (started) context.stopService(intent) }
        }
    }
}
