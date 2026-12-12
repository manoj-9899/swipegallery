package com.manoj.swipegallery.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class SwipeSemanticColors(
    val keep: Color,
    val keepContainer: Color,
    val keepBorder: Color,
    val trash: Color,
    val trashContainer: Color,
    val trashBorder: Color,
    val photoBackdrop: Color,
    val mutedText: Color
)

val LocalSwipeSemanticColors = staticCompositionLocalOf {
    SwipeSemanticColors(
        keep = SageKeep,
        keepContainer = SageKeepSoft,
        keepBorder = SageKeepBorder,
        trash = TerracottaTrash,
        trashContainer = TerracottaTrashSoft,
        trashBorder = TerracottaTrashBorder,
        photoBackdrop = PhotoCanvasBackdrop,
        mutedText = MutedPebble
    )
}

private val SwipeGalleryColorScheme = lightColorScheme(
    primary = CharcoalInk,
    onPrimary = WarmPaper,
    primaryContainer = WarmLinen,
    onPrimaryContainer = CharcoalInk,
    secondary = SageKeep,
    onSecondary = WarmSurfaceElevated,
    secondaryContainer = SageKeepSoft,
    onSecondaryContainer = SageKeep,
    tertiary = TerracottaTrash,
    onTertiary = WarmSurfaceElevated,
    tertiaryContainer = TerracottaTrashSoft,
    onTertiaryContainer = TerracottaTrash,
    error = TerracottaTrash,
    onError = WarmSurfaceElevated,
    errorContainer = TerracottaTrashSoft,
    onErrorContainer = TerracottaTrash,
    background = WarmPaper,
    onBackground = CharcoalInk,
    surface = WarmSurfaceElevated,
    onSurface = CharcoalInk,
    surfaceVariant = WarmLinen,
    onSurfaceVariant = WarmStone,
    outline = MutedPebble,
    outlineVariant = SoftSandBorder
)

val SwipeGalleryShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun SwipeGalleryTheme(
    content: @Composable () -> Unit
) {
    val semanticColors = SwipeSemanticColors(
        keep = SageKeep,
        keepContainer = SageKeepSoft,
        keepBorder = SageKeepBorder,
        trash = TerracottaTrash,
        trashContainer = TerracottaTrashSoft,
        trashBorder = TerracottaTrashBorder,
        photoBackdrop = PhotoCanvasBackdrop,
        mutedText = MutedPebble
    )

    CompositionLocalProvider(LocalSwipeSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = SwipeGalleryColorScheme,
            typography = SwipeGalleryTypography,
            shapes = SwipeGalleryShapes,
            content = content
        )
    }
}

object SwipeTheme {
    val semantic: SwipeSemanticColors
        @Composable
        get() = LocalSwipeSemanticColors.current
}
