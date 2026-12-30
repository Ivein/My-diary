package dev.mydiary.presentation.ui.theme

import dev.mydiary.tr

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mydiary.R

@OptIn(ExperimentalTextApi::class)
private fun semiboldFamily(resource: Int) = FontFamily(
    Font(resource, weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)))
)

@OptIn(ExperimentalTextApi::class)
internal val CardTypeface = FontFamily(
    *listOf(FontWeight.Medium, FontWeight(550), FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold).map { weight ->
        Font(R.font.montserrat, weight = weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(when (weight) {
                FontWeight.SemiBold -> 650
                FontWeight.Bold -> 740
                else -> weight.weight
            })))
    }.toTypedArray()
)

val Handwriting = FontFamily(Font(R.font.caveat))

enum class HeadingStyle(private val caption: () -> String, private val fontName: () -> String, family: FontFamily) {
    BOOK({ tr("Книжный", "Book") }, { "Lora" }, semiboldFamily(R.font.lora)),
    MODERN({ tr("Современный", "Modern") }, { tr("Системный", "System") }, FontFamily.SansSerif),
    SCRIPT({ tr("Рукописный", "Handwriting") }, { "Caveat" }, semiboldFamily(R.font.caveat));

    val label get() = caption()
    val face get() = fontName()

    val page = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp, lineHeight = 36.sp)
    val entryTitle = if (family == FontFamily.SansSerif)
        TextStyle(fontFamily = CardTypeface, fontWeight = FontWeight.Bold, fontSize = 25.sp,
            letterSpacing = (-.35).sp, lineHeight = 32.sp)
    else page
    val card = if (family == FontFamily.SansSerif)
        TextStyle(fontFamily = CardTypeface, fontSize = 18.sp, lineHeight = 23.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 0.sp)
    else page.copy(fontSize = 19.sp, lineHeight = 23.sp)
}

val LocalHeadingStyle = staticCompositionLocalOf { HeadingStyle.MODERN }
val LocalSelectHeading = staticCompositionLocalOf<(HeadingStyle) -> Unit> { {} }

internal fun diaryTypography() = Typography(
    headlineLarge = HeadingStyle.MODERN.page,
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold,
        fontSize = 30.sp, lineHeight = 36.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 30.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 17.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 24.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp)
)

internal val diaryShapes = Shapes(
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

object DiarySpacing {
    val touch = 48.dp
    val readingWidth = 720.dp
    val leafMargin = 20.dp
    val feedMargin = 14.dp
    val compact = 8.dp
    val block = 12.dp
    val card = 16.dp
    val section = 20.dp
    val pageMargin = 16.dp
    val screenMargin = 24.dp
}
