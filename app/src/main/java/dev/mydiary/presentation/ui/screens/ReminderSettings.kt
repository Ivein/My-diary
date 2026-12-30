package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.mydiary.reminder.Reminder
import java.time.LocalTime

@Composable
internal fun ReminderSettings() {
    val context = LocalContext.current
    val reminder = remember(context) { Reminder(context.applicationContext) }
    var active by remember { mutableStateOf(reminder.enabled) }
    var time by remember { mutableStateOf(reminder.time) }
    var allowed by remember { mutableStateOf(reminder.allowed) }
    var denied by remember { mutableStateOf(false) }
    LifecycleResumeEffect(reminder) {
        allowed = reminder.allowed
        onPauseOrDispose { }
    }
    fun save(enabled: Boolean, at: LocalTime = time) {
        reminder.configure(enabled, at)
        active = enabled
        time = at
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = reminder.allowed
        denied = !granted
        if (granted) save(true)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tr("Каждый день", "Every day"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(active, { enable ->
            if (enable && Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else save(enable)
        })
    }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        TimePickerDialog(context, { _, h, m -> save(active, LocalTime.of(h, m)) },
            time.hour, time.minute, true).show()
    }) { Text(tr("Время · $time", "Time · $time")) }
    if (!allowed && (active || denied)) {
        Text(tr("Уведомления отключены в Android. Разрешите напоминания в настройках приложения.", "Android notifications are off. Allow reminders in app settings."),
            style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }) { Text(tr("Открыть настройки уведомлений", "Open notification settings")) }
    } else {
        Text(tr("По местному времени. Android может задержать доставку в режиме энергосбережения.", "Local time. Battery saver may delay reminders."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
