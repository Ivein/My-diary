package dev.mydiary.presentation.ui.components

import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import java.time.DayOfWeek

internal const val DEFAULT_WEEKEND = 96 // Monday is bit 0.
internal fun Int.isWeekend(day: DayOfWeek) = this and (1 shl day.ordinal) != 0
internal val LocalWeekend = compositionLocalOf { mutableIntStateOf(DEFAULT_WEEKEND) }

@Composable internal fun rememberWeekend(): MutableIntState {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("calendar", 0) }
    val mask = remember { mutableIntStateOf(prefs.getInt("weekend", DEFAULT_WEEKEND)) }
    LaunchedEffect(mask.intValue) { prefs.edit().putInt("weekend", mask.intValue).apply() }
    return mask
}

@Composable internal fun dateRibbon(day: DayOfWeek) =
    if (LocalWeekend.current.intValue.isWeekend(day)) Color(0xFFFF8187) else Color(0xFF91B9FA)
