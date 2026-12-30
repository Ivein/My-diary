package dev.mydiary.presentation.ui.screens

import dev.mydiary.tr

import android.content.Context
import androidx.compose.ui.draw.clip
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.mydiary.presentation.ui.theme.LocalDiaryScene
import kotlinx.coroutines.launch

internal enum class FeedMode(private val caption: () -> String, val icon: ImageVector) {
    CLASSIC({ tr("Классический", "Classic") }, Icons.Rounded.ViewAgenda),
    COMPACT({ tr("Компактный", "Compact") }, Icons.Rounded.ViewList),
    GALLERY({ tr("Галерея", "Gallery") }, Icons.Rounded.PhotoLibrary);

    val title get() = caption()
}

@Composable
internal fun DiaryMenu(section: (String) -> Unit, settings: () -> Unit, trash: () -> Unit, library: () -> Unit, themes: () -> Unit,
    content: @Composable (FeedMode, () -> Unit) -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    var mode by remember(prefs) {
        mutableStateOf(FeedMode.entries.find { it.name == prefs.getString("feedMode", null) } ?: FeedMode.CLASSIC)
    }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    fun choose(action: () -> Unit) {
        scope.launch {
            drawer.close()
            action()
        }
    }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    ModalNavigationDrawer(drawerState = drawer, gesturesEnabled = drawer.isOpen, drawerContent = {
        ModalDrawerSheet(Modifier.widthIn(max = 320.dp)) {
            Column(Modifier.journalBackground().verticalScroll(rememberScrollState())) {
                Image(painterResource(LocalDiaryScene.current.image), null,
                    Modifier.padding(14.dp).fillMaxWidth().height(90.dp).clip(MaterialTheme.shapes.extraLarge), contentScale = ContentScale.Crop)
                Column(Modifier.padding(12.dp)) {
                    NavigationDrawerItem({ Text(tr("Дневники", "Diaries")) }, false, { choose { section("books") } },
                        icon = { Icon(Icons.Rounded.CollectionsBookmark, null) })
                    NavigationDrawerItem({ Text(tr("Капсула времени", "Time capsule")) }, false, { choose { section("capsules") } },
                        icon = { Icon(Icons.Rounded.HourglassEmpty, null) })
                    NavigationDrawerItem({ Text(tr("Мой год", "My year")) }, false, { choose { section("year") } },
                        icon = { Icon(Icons.Rounded.AutoAwesome, null) })
                    HorizontalDivider(Modifier.padding(12.dp))
                    Text(tr("Вид ленты", "Feed layout"), Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    FeedMode.entries.forEach { option ->
                        NavigationDrawerItem(
                            label = { Text(option.title) },
                            icon = { Icon(option.icon, null) },
                            selected = option == mode,
                            onClick = { choose {
                                mode = option
                                prefs.edit().putString("feedMode", option.name).apply()
                            } }
                        )
                    }
                    HorizontalDivider(Modifier.padding(12.dp))
                    NavigationDrawerItem({ Text(tr("Медиатека", "Media library")) }, false, { choose(library) },
                        icon = { Icon(Icons.Rounded.PermMedia, null) })
                    NavigationDrawerItem({ Text(tr("Тема дневника", "Diary theme")) }, false, { choose(themes) },
                        icon = { Icon(Icons.Rounded.Palette, null) })
                    NavigationDrawerItem({ Text(tr("Настройки", "Settings")) }, false, { choose(settings) },
                        icon = { Icon(Icons.Rounded.Settings, null) })
                    NavigationDrawerItem({ Text(tr("Корзина", "Trash")) }, false, { choose(trash) },
                        icon = { Icon(Icons.Rounded.DeleteOutline, null) })
                }
            }
        }
    }) {
        content(mode) { scope.launch { drawer.open() } }
    }
}
