package dev.mydiary.presentation.ui.theme

import dev.mydiary.tr

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import dev.mydiary.R

val PaperColor: Color @Composable get() = MaterialTheme.colorScheme.surface

enum class DiaryScene(private val caption: () -> String, val image: Int, val animatedImage: Int, val accent: Color, val page: Color, val night: Boolean = false) {
    SPRING({ tr("Весенний свет", "Spring light") }, R.drawable.spring_moon, 0, Color(0xFF385A7A), Color(0xFFE7F2FB)),
    NIGHT_SAKURA({ tr("Ночная сакура", "Night blossoms") }, R.drawable.sakura_night, 0, Color(0xFFDCEAFF), Color(0xFF0F2031), night = true),
    ALPINE({ tr("Альпийское озеро", "Alpine lake") }, R.drawable.landscape_alpine, R.drawable.live_alpine, Color(0xFF2969A2), Color(0xFFD7E4F1)),
    COAST({ tr("Тихий берег", "Quiet shore") }, R.drawable.landscape_coast, R.drawable.live_coast, Color(0xFF984F42), Color(0xFFEFDBC9)),
    FOREST({ tr("Хвойный лес", "Pine forest") }, R.drawable.landscape_forest, R.drawable.live_forest, Color(0xFF326B59), Color(0xFFDCE8DA)),
    FIREFLIES({ tr("Лес светлячков", "Firefly forest") }, R.drawable.landscape_fireflies, R.drawable.live_fireflies, Color(0xFFE5E990), Color(0xFF102729), night = true),
    MOON_PEAKS({ tr("Лунные вершины", "Moonlit peaks") }, R.drawable.landscape_moon_peaks, R.drawable.live_moon_peaks, Color(0xFFBEBAF3), Color(0xFF181D32), night = true),
    RIVERBOAT({ tr("Лодка на реке", "River boat") }, R.drawable.landscape_riverboat, R.drawable.live_riverboat, Color(0xFFF5C59F), Color(0xFF142739), night = true),
    SAKURA({ tr("Цветение сакуры", "Cherry blossoms") }, R.drawable.landscape_sakura, R.drawable.live_sakura, Color(0xFF97435F), Color(0xFFF7DFE6)),
    LAVENDER({ tr("Лавандовое поле", "Lavender field") }, R.drawable.landscape_lavender, R.drawable.live_lavender, Color(0xFF704897), Color(0xFFEAE0F5)),
    BALLOONS({ tr("Над дюнами", "Above the dunes") }, R.drawable.landscape_balloons, R.drawable.live_balloons, Color(0xFF994523), Color(0xFFFAE2CB)),
    AURORA({ tr("Северное сияние", "Northern lights") }, R.drawable.landscape_aurora, R.drawable.live_aurora, Color(0xFF76E7C5), Color(0xFF0D2334), night = true),
    ROOFTOPS({ tr("Кот на крыше", "Rooftop cat") }, R.drawable.landscape_rooftops, R.drawable.live_rooftops, Color(0xFFF4ABC8), Color(0xFF211A32), night = true),
    BEACON({ tr("Свет маяка", "Lighthouse") }, R.drawable.landscape_beacon, R.drawable.live_beacon, Color(0xFFFFD498), Color(0xFF102337), night = true);

    val label get() = caption()
}

val LocalDiaryScene = compositionLocalOf { DiaryScene.SPRING }
val LocalSceneMotion = compositionLocalOf { true }
val LocalSetSceneMotion = compositionLocalOf<(Boolean) -> Unit> { {} }
val LocalSelectScene = compositionLocalOf<(DiaryScene) -> Unit> { {} }

internal fun DiaryScene.colors(): ColorScheme {
    val sakura = this == DiaryScene.NIGHT_SAKURA
    val card = if (sakura) Color(0xFF232F45) else if (night) lerp(page, accent, .105f) else Color.White
    val primary = if (this == DiaryScene.SPRING) Color(0xFF19191C) else accent
    val text = if (sakura) Color(0xFFF9FAFF) else if (night) lerp(page, Color.White, .86f) else Color(0xFF141315)
    val container = if (sakura) Color(0xFF344760) else if (this == DiaryScene.SPRING) Color(0xFFD3E3F0)
        else if (night) lerp(page, accent, .17f) else lerp(page, accent, .12f)
    return (if (night) darkColorScheme() else lightColorScheme()).copy(
        primary = primary, onPrimary = if (night) page else Color.White,
        secondary = primary, onSecondary = if (night) page else Color.White,
        outline = if (night) Color(0xFFA5B4CD) else Color(0xFF73747D),
        error = if (night) Color(0xFFFFB4AB) else Color(0xFFAB2630),
        onError = if (night) Color(0xFF690005) else Color.White,
        primaryContainer = container, secondaryContainer = container,
        onPrimaryContainer = text, onSecondaryContainer = text,
        background = page, onBackground = text, surface = card, onSurface = text,
        surfaceContainerLowest = card, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = container, surfaceContainerHighest = card, surfaceVariant = container,
        onSurfaceVariant = if (sakura) Color(0xFFCAD2E6) else if (night) lerp(text, card, .22f) else Color(0xFF65646A), outlineVariant = lerp(card, text, .25f)
    )
}

@Composable fun DiaryTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("appearance", Context.MODE_PRIVATE) }
    var restored by remember { mutableLongStateOf(prefs.getLong("restored", 0L)) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "restored") restored = prefs.getLong("restored", 0L)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val defaultScene = if (isSystemInDarkTheme()) DiaryScene.NIGHT_SAKURA else DiaryScene.SPRING
    var scene by remember(prefs, restored, defaultScene) {
        mutableStateOf(DiaryScene.entries.find { it.name == prefs.getString("scene", null) } ?: defaultScene)
    }
    var heading by remember(prefs, restored) {
        mutableStateOf(HeadingStyle.entries.find { it.name == prefs.getString("heading", null) } ?: HeadingStyle.MODERN)
    }
    var motion by remember(prefs, restored) { mutableStateOf(prefs.getBoolean("sceneMotion", true)) }
    val typography = remember { diaryTypography() }
    CompositionLocalProvider(
        LocalDiaryScene provides scene,
        LocalSceneMotion provides motion,
        LocalSetSceneMotion provides { enabled ->
            motion = enabled
            prefs.edit().putBoolean("sceneMotion", enabled).apply()
        },
        LocalSelectScene provides { selection ->
            scene = selection
            prefs.edit().putString("scene", selection.name).apply()
        },
        LocalHeadingStyle provides heading,
        LocalSelectHeading provides { selection ->
            heading = selection
            prefs.edit().putString("heading", selection.name).apply()
        }
    ) {
        MaterialTheme(colorScheme = scene.colors(), typography = typography, shapes = diaryShapes) {
            PaperPreferences(restored, content)
        }
    }
}
