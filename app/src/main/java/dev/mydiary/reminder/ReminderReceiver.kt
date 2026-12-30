package dev.mydiary.reminder

import dev.mydiary.tr

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import dev.mydiary.MainActivity
import dev.mydiary.R
import java.time.*

internal fun nextReminder(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
    val date = now.toLocalDate()
    val target = date.atTime(time).atZone(now.zone)
    return if (target.isAfter(now)) target else date.plusDays(1).atTime(time).atZone(now.zone)
}

class Reminder(private val context: Context) {
    private val prefs = context.getSharedPreferences("reminder", Context.MODE_PRIVATE)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    val time get() = LocalTime.ofSecondOfDay(prefs.getInt("minute", 21 * 60) * 60L)
    val enabled get() = prefs.getBoolean("enabled", false)
    val allowed get() = notifications.areNotificationsEnabled() &&
        notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun configure(active: Boolean, at: LocalTime = time) {
        prefs.edit().putBoolean("enabled", active).putInt("minute", at.toSecondOfDay() / 60).apply()
        schedule()
    }

    fun schedule() {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION)
        val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        if (!enabled) {
            alarms.cancel(pending)
            notifications.cancel(ID)
            return
        }
        val next = nextReminder(ZonedDateTime.now(), time)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), pending)
    }

    fun deliver() {
        if (!enabled) return
        schedule()
        if (!allowed || (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) return
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, tr("Напоминания", "Reminders"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle("My diary")
            .setContentText(tr("Что хочется запомнить сегодня?", "What would you like to remember today?"))
            .setContentIntent(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setAutoCancel(true)
            .build()
        notifications.notify(ID, notification)
    }

    companion object {
        const val ACTION = "dev.mydiary.REMIND"
        private const val CHANNEL = "daily_reminder"
        private const val ID = 140
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminder = Reminder(context)
        if (!reminder.enabled) return
        if (intent.action == Reminder.ACTION) reminder.deliver() else reminder.schedule()
    }
}
