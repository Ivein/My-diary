package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import dev.mydiary.presentation.ui.components.SceneLandscape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.mydiary.BuildConfig
import dev.mydiary.presentation.ui.components.ScenePicker
import dev.mydiary.presentation.ui.components.dateLabel
import dev.mydiary.presentation.ui.theme.*
import dev.mydiary.presentation.viewmodel.AppState
import dev.mydiary.reminder.Reminder

internal enum class SettingsPage(private val caption: () -> String, val icon: ImageVector) {
    APPEARANCE({ tr("Оформление", "Appearance") }, Icons.Rounded.Palette),
    EDITOR({ tr("Редактор", "Editor") }, Icons.Rounded.EditNote),
    PRIVACY({ tr("Конфиденциальность", "Privacy") }, Icons.Rounded.Lock),
    REMINDERS({ tr("Напоминания", "Reminders") }, Icons.Rounded.NotificationsNone),
    SYNC({ tr("Синхронизация", "Sync") }, Icons.Rounded.Sync),
    BACKUP({ tr("Резервные копии", "Backups") }, Icons.Rounded.CloudQueue),
    TRANSFER({ tr("Импорт и экспорт", "Import and export") }, Icons.Rounded.SwapVert),
    TRASH({ tr("Корзина", "Trash") }, Icons.Rounded.DeleteOutline),
    ABOUT({ tr("О приложении", "About") }, Icons.Rounded.Info);

    val title get() = caption()
}

@Composable
internal fun SettingsMenu(state: AppState, open: (SettingsPage) -> Unit, logout: () -> Unit) {
    val context = LocalContext.current
    val reminder = remember(context) { Reminder(context.applicationContext) }
    fun reminderLabel() = when {
        !reminder.enabled -> tr("Выключены", "Off")
        !reminder.allowed -> tr("Уведомления отключены в Android", "Android notifications are off")
        else -> tr("Ежедневно в ${reminder.time}", "Daily at ${reminder.time}")
    }
    var schedule by remember { mutableStateOf(reminderLabel()) }
    LifecycleResumeEffect(reminder) {
        schedule = reminderLabel()
        onPauseOrDispose { }
    }
    val paper = LocalPaper.current
    val lastStore = state.stores.maxByOrNull { it.value.last }
    val failed = state.stores.entries.firstOrNull { it.value.automatic && it.value.error != null }
    val driveFailed = state.automatic && state.backupError != null
    val groups = listOf(
        listOf(SettingsPage.APPEARANCE, SettingsPage.EDITOR, SettingsPage.PRIVACY, SettingsPage.REMINDERS),
        listOf(SettingsPage.SYNC, SettingsPage.BACKUP, SettingsPage.TRANSFER, SettingsPage.TRASH),
        listOf(SettingsPage.ABOUT)
    )
    groups.forEach { group ->
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column {
                group.forEachIndexed { index, page ->
                    val description = when (page) {
                        SettingsPage.APPEARANCE -> "${LocalDiaryScene.current.label} · ${LocalHeadingStyle.current.face}"
                        SettingsPage.EDITOR -> "${paper.paper.label} · ${paper.size} sp · ${paper.spacing}%"
                        SettingsPage.PRIVACY -> (if (state.pattern) tr("Графический ключ", "Pattern") else tr("Вход по PIN", "PIN unlock")) + if (state.biometric) tr(" и биометрия", " and biometrics") else ""
                        SettingsPage.REMINDERS -> schedule
                        SettingsPage.SYNC -> if (state.syncLinked) tr("WebDAV · вручную", "WebDAV · manual") else tr("Связать устройства", "Link devices")
                        SettingsPage.BACKUP -> when {
                            failed != null -> tr("Ошибка копирования · ${failed.key.title}", "Backup failed · ${failed.key.title}")
                            driveFailed -> tr("Ошибка копирования в Google Drive", "Google Drive backup failed")
                            lastStore != null && lastStore.value.last > state.lastBackup ->
                                "${lastStore.key.title} · ${dateLabel(lastStore.value.last)}"
                            state.lastBackup > 0L -> "Google Drive · ${dateLabel(state.lastBackup)}"
                            else -> tr("Облако, WebDAV и файл", "Cloud, WebDAV and file")
                        }
                        SettingsPage.TRANSFER -> tr("My Diary, PDF и Markdown", "My Diary, PDF and Markdown")
                        SettingsPage.TRASH -> tr("Хранение до 30 дней", "Kept for up to 30 days")
                        SettingsPage.ABOUT -> tr("Версия ${BuildConfig.VERSION_NAME}", "Version ${BuildConfig.VERSION_NAME}")
                    }
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 72.dp, end = 18.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = .07f))
                    Row(Modifier.fillMaxWidth().clickable { open(page) }.padding(horizontal = 16.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        val tint = when (page.ordinal % 4) {
                            0 -> androidx.compose.ui.graphics.Color(0xFFFFDFE7)
                            1 -> androidx.compose.ui.graphics.Color(0xFFDCEFFF)
                            2 -> androidx.compose.ui.graphics.Color(0xFFDBF5E4)
                            else -> androidx.compose.ui.graphics.Color(0xFFFFEDD0)
                        }
                        Surface(shape = androidx.compose.foundation.shape.CircleShape,
                            color = if (MaterialTheme.colorScheme.surface == androidx.compose.ui.graphics.Color.White)
                                tint else MaterialTheme.colorScheme.primaryContainer) {
                            Icon(page.icon, null, Modifier.size(42.dp).padding(10.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(page.title, style = MaterialTheme.typography.titleMedium)
                            Text(description, style = MaterialTheme.typography.bodySmall,
                                color = if (page == SettingsPage.BACKUP && (failed != null || driveFailed))
                                    MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    OutlinedButton(onClick = logout, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.AutoMirrored.Rounded.Logout, null)
        Spacer(Modifier.width(8.dp))
        Text(tr("Выйти и заблокировать", "Sign out and lock"))
    }
}

@Composable
internal fun AppearanceSettings() {
    val scene = LocalDiaryScene.current
    var picker by rememberSaveable { mutableStateOf(false) }
    Card(onClick = { picker = true }, shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        SceneLandscape(Modifier.fillMaxWidth().height(120.dp).testTag("scene-preview"), contentScale = ContentScale.FillBounds)
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Тема дневника", "Diary theme"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(scene.label, style = MaterialTheme.typography.titleMedium)
            }
            Icon(Icons.Rounded.ChevronRight, tr("Сменить тему", "Change theme"))
        }
    }
    val motion = LocalSceneMotion.current
    val changeMotion = LocalSetSceneMotion.current
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().toggleable(motion, role = Role.Switch, onValueChange = changeMotion)
            .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Анимация пейзажей", "Animated landscapes"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(motion, onCheckedChange = null)
        }
    }
    if (picker) ScenePicker { picker = false }
    SettingsCard(tr("Шрифт заголовков", "Heading font")) { HeadingPicker() }
}

@Composable
internal fun AboutSettings() {
    val context = LocalContext.current
    var license by rememberSaveable { mutableStateOf<String?>(null) }
    SettingsCard("My diary") {
        Text(tr("Версия ${BuildConfig.VERSION_NAME}", "Version ${BuildConfig.VERSION_NAME}"), color = MaterialTheme.colorScheme.primary)
        Text(tr("Записи и фотографии хранятся в зашифрованной базе на устройстве. Копирование в облако настраивается в разделе «Резервные копии».", "Entries and photos are encrypted on this device. Set up cloud storage in Backups."))
    }
    SettingsCard(tr("Лицензии", "Licenses")) {
        Text("My diary · Apache-2.0")
        Text("Twemoji © 2019 Twitter, Inc and other contributors · CC BY 4.0")
        Text(tr("Стикеры адаптированы для Android в оттенках серого.", "Stickers adapted for Android in grayscale."))
        Text("https://github.com/twitter/twemoji/tree/v14.0.2")
        Text("https://creativecommons.org/licenses/by/4.0/")
        listOf("Montserrat-OFL", "Lora-OFL", "Caveat-OFL", "Twemoji-CC-BY-4.0", "Apache-2.0", "SQLCipher", "SQLCipher-Android").forEach { name ->
            OutlinedButton({ license = name }, Modifier.fillMaxWidth()) { Text(name.replace("-OFL", " · SIL OFL 1.1")) }
        }
    }
    license?.let { name ->
        val terms = remember(name) { context.assets.open("licenses/$name.txt").bufferedReader().use { it.readText() } }
        AlertDialog(onDismissRequest = { license = null }, title = { Text(name) },
            text = { Text(terms, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton({ license = null }) { Text(tr("Закрыть", "Close")) } })
    }
}
