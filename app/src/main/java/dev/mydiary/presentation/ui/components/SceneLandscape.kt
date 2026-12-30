package dev.mydiary.presentation.ui.components

import android.animation.ValueAnimator
import android.database.ContentObserver
import android.graphics.drawable.AnimatedVectorDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.mydiary.presentation.ui.theme.*

@Composable
internal fun SceneLandscape(modifier: Modifier, contentScale: ContentScale = ContentScale.FillBounds, alpha: Float = 1f, banner: Boolean = false) {
    val scene = LocalDiaryScene.current
    if (scene == DiaryScene.SPRING || scene == DiaryScene.NIGHT_SAKURA) {
        val drift = if (LocalSceneMotion.current && systemMotionEnabled()) {
            rememberInfiniteTransition(label = "spring").animateFloat(1f, 1.045f,
                infiniteRepeatable(tween(13000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "mist")
        } else null
        // The two paintings have different horizons. Keep the moon in frame as the banner moves.
        val moonlit = scene == DiaryScene.NIGHT_SAKURA
        val focus = when {
            !banner -> BiasAlignment(0f, 0f)
            moonlit -> BiasAlignment(0f, .09f)
            else -> BiasAlignment(0f, -.055f)
        }
        Image(painterResource(scene.image), null, modifier.graphicsLayer {
            val zoom = drift?.value ?: 1f
            if (banner) transformOrigin = TransformOrigin(if (moonlit) .12f else .69f, .32f)
            scaleX = if (banner && moonlit) 1.02f + (zoom - 1f) * .15f else zoom
            scaleY = scaleX
        }, alignment = focus, contentScale = ContentScale.Crop, alpha = alpha)
        return
    }
    // Keep the same view across the transition. LifecycleResumeEffect pauses the drawable.
    if (!LocalSceneMotion.current || !systemMotionEnabled()) {
        Image(painterResource(scene.image), null, modifier, contentScale = contentScale, alpha = alpha)
        return
    }
    val context = LocalContext.current
    key(scene) {
        val artwork = remember(context) { context.getDrawable(scene.animatedImage)!!.mutate() as AnimatedVectorDrawable }
        LifecycleResumeEffect(artwork) {
            artwork.start()
            onPauseOrDispose { artwork.stop() }
        }
        AndroidView(modifier = modifier.alpha(alpha), factory = { context ->
            ImageView(context).apply {
                importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO
                scaleType = when (contentScale) {
                    ContentScale.Crop -> ImageView.ScaleType.CENTER_CROP
                    ContentScale.Fit -> ImageView.ScaleType.FIT_CENTER
                    else -> ImageView.ScaleType.FIT_XY
                }
                setImageDrawable(artwork)
            }
        })
    }
}

@Composable
private fun systemMotionEnabled(): Boolean {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { enabled = ValueAnimator.areAnimatorsEnabled() }
        }
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        context.contentResolver.registerContentObserver(uri, false, observer)
        enabled = ValueAnimator.areAnimatorsEnabled()
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return enabled
}
