package dev.mydiary.presentation.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin

// Distances are fractions of the viewport. Compose applies Android's animator duration scale.
internal object NavigationMotion {
    private const val OPEN = 335
    private const val PAGE_OPEN = 440
    private const val PAGE_CLOSE = 345
    private val pageCurve = CubicBezierEasing(.22f, .06f, .23f, 1f)
    private const val CLOSE = 235
    private const val TAB = 245

    fun enter(route: String?) = when {
        route?.startsWith("edit/") == true ->
            slideInVertically(tween(PAGE_OPEN, easing = pageCurve)) { it / 12 } +
                fadeIn(tween(260)) + scaleIn(tween(PAGE_OPEN, easing = pageCurve), .99f, TransformOrigin(.5f, 1f))
        route?.startsWith("view/") == true ->
            slideInHorizontally(tween(PAGE_OPEN, easing = pageCurve)) { it / 9 } +
                fadeIn(tween(300, easing = pageCurve))
        else -> arrive(1, OPEN)
    }

    fun exit(to: String? = null) = if (to?.startsWith("view/") == true)
        slideOutHorizontally(tween(PAGE_OPEN, easing = pageCurve)) { -it / 22 } +
            fadeOut(tween(330, easing = pageCurve))
    else fadeOut(tween(150)) + scaleOut(tween(190), .975f)

    // NavHost seeks both layers on predictive back, including cancellation.
    fun reveal(from: String?) = if (from?.startsWith("view/") == true) {
        slideInHorizontally(tween(PAGE_CLOSE, easing = pageCurve)) { -it / 10 }
    } else {
        fadeIn(tween(195)) + scaleIn(tween(CLOSE, easing = LinearOutSlowInEasing), .975f)
    }

    fun dismiss(route: String?) = when {
        route?.startsWith("edit/") == true ->
            slideOutVertically(tween(CLOSE, easing = FastOutLinearInEasing)) { it / 8 } + fadeOut(tween(190))
        route?.startsWith("view/") == true ->
            slideOutHorizontally(tween(PAGE_CLOSE, easing = pageCurve)) { it }
        else -> depart(-1)
    }

    private fun arrive(direction: Int, duration: Int) =
        slideInHorizontally(tween(duration, easing = LinearOutSlowInEasing)) { direction * it / 8 } +
            fadeIn(tween(165, delayMillis = 35))

    private fun depart(direction: Int) =
        slideOutHorizontally(tween(175, easing = FastOutLinearInEasing)) { -direction * it / 12 } +
            fadeOut(tween(135))

    fun section(forward: Boolean): ContentTransform {
        val direction = if (forward) 1 else -1
        return arrive(direction, TAB) togetherWith depart(direction)
    }
}

@Composable
internal fun <T> SectionSwitch(
    target: T,
    rank: (T) -> Int,
    content: @Composable (T) -> Unit
) {
    AnimatedContent(
        targetState = target,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        transitionSpec = { NavigationMotion.section(rank(targetState) > rank(initialState)) using null },
        label = "Diary section"
    ) { visible -> content(visible) }
}
