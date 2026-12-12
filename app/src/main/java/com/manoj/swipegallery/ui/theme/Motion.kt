package com.manoj.swipegallery.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext

/**
 * Centralized restrained motion constants for SwipeGallery.
 * Designed for calm, natural 150-300ms interactions with zero decorative bounce.
 */
object SwipeMotion {
    const val DURATION_MICRO = 150
    const val DURATION_SHORT = 200
    const val DURATION_STANDARD = 240
    const val DURATION_SCREEN = 270
    const val STAGGER_STEP_MS = 65L

    val StandardEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    val ExitEasing = FastOutSlowInEasing

    fun <T> gentleSpring(reducedMotion: Boolean) = if (reducedMotion) {
        snap<T>()
    } else {
        spring<T>(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        )
    }

    fun <T> crispSpring(reducedMotion: Boolean) = if (reducedMotion) {
        snap<T>()
    } else {
        spring<T>(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessMedium
        )
    }

    fun <T> shortTween(reducedMotion: Boolean) = if (reducedMotion) {
        snap<T>()
    } else {
        tween<T>(durationMillis = DURATION_SHORT, easing = StandardEasing)
    }

    fun <T> standardTween(reducedMotion: Boolean) = if (reducedMotion) {
        snap<T>()
    } else {
        tween<T>(durationMillis = DURATION_STANDARD, easing = StandardEasing)
    }
}

/**
 * Checks Android's system animator scale preference so reduced-motion / remove-animations
 * settings are respected across all custom transitions.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Applies a subtle GPU-composited scale-down micro-interaction while pressed.
 * Respects reduced-motion and avoids layout invalidation.
 */
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val reducedMotion = rememberReducedMotion()
    val isPressed by interactionSource.collectIsPressedAsState()
    val targetScale = if (enabled && isPressed && !reducedMotion) pressedScale else 1f
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = SwipeMotion.crispSpring(reducedMotion),
        label = "press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
