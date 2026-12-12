package com.manoj.swipegallery.ui.components

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import coil.size.Size
import com.manoj.swipegallery.R
import com.manoj.swipegallery.data.FormatUtils
import com.manoj.swipegallery.data.SwipeImageLoaderProvider
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.data.model.SwipeDecision
import com.manoj.swipegallery.ui.theme.PhotoOverlayScrim
import com.manoj.swipegallery.ui.theme.SwipeMotion
import com.manoj.swipegallery.ui.theme.SwipeTheme
import com.manoj.swipegallery.ui.theme.rememberReducedMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

private val CARD_CORNER_RADIUS = 24.dp
private const val MAX_SWIPE_DECODE_PX = 2048

/**
 * Full-screen editorial swipeable photo card deck.
 * Renders the complete uncropped photo with smooth drag translation, rotation, subtle scaling,
 * fade-out exit transitions, peeking next-card promotion, and gentle Undo re-entry.
 */
@Composable
fun SwipePhotoDeck(
    currentPhoto: PhotoItem,
    nextPhoto: PhotoItem?,
    upcomingPreviewUris: List<Uri>,
    pendingProgrammaticSwipe: Pair<Long, SwipeDecision>?,
    onProgrammaticSwipeConsumed: () -> Unit,
    undoRevealToken: Int,
    onDragDirectionChanged: (Float) -> Unit,
    onSwiped: (PhotoItem, SwipeDecision) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { SwipeImageLoaderProvider.get(context) }
    val reducedMotion = rememberReducedMotion()

    // Prefetch only the next 1-2 upcoming photos at bounded decode resolution preserving aspect ratio
    LaunchedEffect(upcomingPreviewUris) {
        upcomingPreviewUris.forEach { uri ->
            val request = ImageRequest.Builder(context)
                .data(uri)
                .size(Size(MAX_SWIPE_DECODE_PX, MAX_SWIPE_DECODE_PX))
                .scale(Scale.FIT)
                .precision(Precision.INEXACT)
                .build()
            imageLoader.enqueue(request)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val cardWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val swipeThresholdPx = cardWidthPx * 0.28f

        // Track whether the current card appeared due to an Undo action
        var lastHandledUndoToken by remember { mutableStateOf(undoRevealToken) }

        // Key the active card's Animatable state to currentPhoto.id so transitions snap cleanly
        key(currentPhoto.id) {
            val isUndoEntry = undoRevealToken != lastHandledUndoToken
            val scope = rememberCoroutineScope()
            val haptics = LocalHapticFeedback.current
            val offsetX = remember { Animatable(0f) }
            val offsetY = remember { Animatable(0f) }
            val exitAlpha = remember { Animatable(1f) }
            val entryScale = remember { Animatable(if (isUndoEntry && !reducedMotion) 0.95f else 1f) }
            val entryAlpha = remember { Animatable(if (isUndoEntry && !reducedMotion) 0.45f else 1f) }
            var isAnimatingOut by remember { mutableStateOf(false) }
            var crossedThresholdHaptic by remember { mutableStateOf(false) }

            LaunchedEffect(currentPhoto.id, undoRevealToken) {
                onDragDirectionChanged(0f)
                if (isUndoEntry) {
                    lastHandledUndoToken = undoRevealToken
                    if (!reducedMotion) {
                        coroutineScope {
                            launch {
                                entryScale.animateTo(
                                    targetValue = 1f,
                                    animationSpec = spring(
                                        dampingRatio = 0.80f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                            launch {
                                entryAlpha.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = SwipeMotion.DURATION_SHORT,
                                        easing = SwipeMotion.StandardEasing
                                    )
                                )
                            }
                        }
                    }
                }
            }

            val dragProgress = (abs(offsetX.value) / swipeThresholdPx).coerceIn(0f, 1f)
            val exitProgress = (abs(offsetX.value) / (cardWidthPx * 1.2f)).coerceIn(0f, 1f)
            val nextCardPromotion = maxOf(dragProgress, exitProgress)

            fun triggerExitAnimation(decision: SwipeDecision) {
                if (isAnimatingOut) return
                isAnimatingOut = true
                scope.launch {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDragDirectionChanged(if (decision == SwipeDecision.KEEP) 1f else -1f)
                    if (reducedMotion) {
                        exitAlpha.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = 100)
                        )
                    } else {
                        val targetX = if (decision == SwipeDecision.KEEP) {
                            cardWidthPx * 1.38f
                        } else {
                            -cardWidthPx * 1.38f
                        }
                        coroutineScope {
                            launch {
                                offsetX.animateTo(
                                    targetValue = targetX,
                                    animationSpec = tween(
                                        durationMillis = 230,
                                        easing = SwipeMotion.ExitEasing
                                    )
                                )
                            }
                            launch {
                                exitAlpha.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(
                                        durationMillis = 210,
                                        easing = SwipeMotion.ExitEasing
                                    )
                                )
                            }
                        }
                    }
                    onDragDirectionChanged(0f)
                    onSwiped(currentPhoto, decision)
                }
            }

            // Support bottom Keep/Trash buttons triggering the exact same swipe-out physics
            LaunchedEffect(pendingProgrammaticSwipe) {
                if (pendingProgrammaticSwipe != null &&
                    pendingProgrammaticSwipe.first == currentPhoto.id &&
                    !isAnimatingOut
                ) {
                    val decision = pendingProgrammaticSwipe.second
                    onProgrammaticSwipeConsumed()
                    triggerExitAnimation(decision)
                }
            }

            // Peeking next photo card smoothly gliding into position behind the active card
            if (nextPhoto != null) {
                val peekScale = if (reducedMotion) 1f else 0.96f + (0.04f * nextCardPromotion)
                val peekTranslationY = if (reducedMotion) {
                    0f
                } else {
                    with(density) { (10.dp * (1f - nextCardPromotion)).toPx() }
                }
                val peekAlpha = if (reducedMotion) 0.9f else 0.76f + (0.24f * nextCardPromotion)

                PhotoCardSurface(
                    photo = nextPhoto,
                    showMetadata = false,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = peekScale
                            scaleY = peekScale
                            translationY = peekTranslationY
                            alpha = peekAlpha
                        }
                )
            }

            // Active swipeable photo card
            val rotationDegrees = if (reducedMotion) 0f else (offsetX.value / cardWidthPx) * 9.5f
            val dragScale = if (reducedMotion) 1f else 1f - (0.025f * dragProgress)
            val combinedScale = dragScale * entryScale.value
            val combinedAlpha = (exitAlpha.value * entryAlpha.value).coerceIn(0f, 1f)

            val semantic = SwipeTheme.semantic
            val isKeepDirection = offsetX.value > 0f
            val tintAlpha = dragProgress * 0.13f
            val directionTint = when {
                offsetX.value > 6f -> semantic.keep.copy(alpha = tintAlpha)
                offsetX.value < -6f -> semantic.trash.copy(alpha = tintAlpha)
                else -> Color.Transparent
            }
            val borderColor = when {
                offsetX.value > 12f -> semantic.keep.copy(alpha = dragProgress * 0.62f)
                offsetX.value < -12f -> semantic.trash.copy(alpha = dragProgress * 0.62f)
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("swipe_photo_card")
                    .graphicsLayer {
                        translationX = offsetX.value
                        translationY = offsetY.value
                        rotationZ = rotationDegrees
                        scaleX = combinedScale
                        scaleY = combinedScale
                        alpha = combinedAlpha
                    }
                    .pointerInput(currentPhoto.id) {
                        detectDragGestures(
                            onDragEnd = {
                                if (isAnimatingOut) return@detectDragGestures
                                val currentX = offsetX.value
                                when {
                                    currentX >= swipeThresholdPx -> triggerExitAnimation(SwipeDecision.KEEP)
                                    currentX <= -swipeThresholdPx -> triggerExitAnimation(SwipeDecision.DELETE)
                                    else -> {
                                        crossedThresholdHaptic = false
                                        onDragDirectionChanged(0f)
                                        scope.launch {
                                            launch {
                                                offsetX.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = SwipeMotion.gentleSpring(reducedMotion)
                                                )
                                            }
                                            launch {
                                                offsetY.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = SwipeMotion.gentleSpring(reducedMotion)
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                if (isAnimatingOut) return@detectDragGestures
                                crossedThresholdHaptic = false
                                onDragDirectionChanged(0f)
                                scope.launch {
                                    launch {
                                        offsetX.animateTo(
                                            targetValue = 0f,
                                            animationSpec = SwipeMotion.gentleSpring(reducedMotion)
                                        )
                                    }
                                    launch {
                                        offsetY.animateTo(
                                            targetValue = 0f,
                                            animationSpec = SwipeMotion.gentleSpring(reducedMotion)
                                        )
                                    }
                                }
                            },
                            onDrag = { change, dragAmount ->
                                if (isAnimatingOut) return@detectDragGestures
                                change.consume()
                                scope.launch {
                                    val nextX = offsetX.value + dragAmount.x
                                    val nextY = (offsetY.value + dragAmount.y * 0.22f)
                                        .coerceIn(-100f, 100f)
                                    offsetX.snapTo(nextX)
                                    offsetY.snapTo(nextY)

                                    val signedProgress = (nextX / swipeThresholdPx).coerceIn(-1f, 1f)
                                    onDragDirectionChanged(signedProgress)

                                    val nowCrossed = abs(nextX) >= swipeThresholdPx
                                    if (nowCrossed && !crossedThresholdHaptic) {
                                        crossedThresholdHaptic = true
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (!nowCrossed && crossedThresholdHaptic) {
                                        crossedThresholdHaptic = false
                                    }
                                }
                            }
                        )
                    }
            ) {
                PhotoCardSurface(
                    photo = currentPhoto,
                    showMetadata = true,
                    borderColor = borderColor,
                    overlayTint = directionTint,
                    modifier = Modifier.fillMaxSize()
                )

                // Directional KEEP / DELETE stamp overlays
                val stampVisible = abs(offsetX.value) > 18f
                val stampScale = if (reducedMotion) 1f else 0.92f + (0.08f * dragProgress)

                AnimatedVisibility(
                    visible = stampVisible && isKeepDirection,
                    enter = fadeIn(tween(110)),
                    exit = fadeOut(tween(110)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(20.dp)
                ) {
                    SwipeStampBadge(
                        label = stringResource(R.string.review_stamp_keep),
                        isKeep = true,
                        alpha = (dragProgress * 1.15f).coerceIn(0.28f, 1f),
                        scale = stampScale
                    )
                }

                AnimatedVisibility(
                    visible = stampVisible && !isKeepDirection,
                    enter = fadeIn(tween(110)),
                    exit = fadeOut(tween(110)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(20.dp)
                ) {
                    SwipeStampBadge(
                        label = stringResource(R.string.review_stamp_trash),
                        isKeep = false,
                        alpha = (dragProgress * 1.15f).coerceIn(0.28f, 1f),
                        scale = stampScale
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoCardSurface(
    photo: PhotoItem,
    showMetadata: Boolean,
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    overlayTint: Color = Color.Transparent
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { SwipeImageLoaderProvider.get(context) }
    val semantic = SwipeTheme.semantic
    val formattedDate = remember(photo.dateTakenMillis) {
        FormatUtils.formatPhotoDate(photo.dateTakenMillis)
    }
    val formattedSize = remember(photo.sizeBytes) {
        FormatUtils.formatFileSize(photo.sizeBytes)
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(CARD_CORNER_RADIUS),
        color = semantic.photoBackdrop,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 2.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(CARD_CORNER_RADIUS))
                .background(semantic.photoBackdrop)
        ) {
            val request = remember(photo.contentUri) {
                ImageRequest.Builder(context)
                    .data(photo.contentUri)
                    .size(Size(MAX_SWIPE_DECODE_PX, MAX_SWIPE_DECODE_PX))
                    .scale(Scale.FIT)
                    .precision(Precision.INEXACT)
                    .crossfade(false)
                    .build()
            }

            // Inner frame keeps all four edges and corners of the original photo completely unclipped
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                SubcomposeAsyncImage(
                    model = request,
                    imageLoader = imageLoader,
                    contentDescription = stringResource(R.string.review_photo_cd, formattedDate),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(semantic.photoBackdrop)
                        )
                    },
                    error = {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(semantic.photoBackdrop)
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BrokenImage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = stringResource(R.string.review_photo_error),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            }

            if (overlayTint != Color.Transparent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(overlayTint)
                )
            }

            // Subtle date & file size pill along bottom edge
            if (showMetadata && (formattedDate.isNotEmpty() || photo.sizeBytes > 0L)) {
                val metadataText = buildString {
                    if (formattedDate.isNotEmpty()) append(formattedDate)
                    if (formattedDate.isNotEmpty() && photo.sizeBytes > 0L) append("  ·  ")
                    if (photo.sizeBytes > 0L) append(formattedSize)
                }
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp),
                    shape = RoundedCornerShape(100.dp),
                    color = PhotoOverlayScrim
                ) {
                    Text(
                        text = metadataText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.2.sp
                        ),
                        color = Color.White.copy(alpha = 0.94f),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeStampBadge(
    label: String,
    isKeep: Boolean,
    alpha: Float,
    scale: Float
) {
    val semantic = SwipeTheme.semantic
    val accent = if (isKeep) semantic.keep else semantic.trash
    val container = if (isKeep) semantic.keepContainer else semantic.trashContainer
    val border = if (isKeep) semantic.keepBorder else semantic.trashBorder

    Surface(
        modifier = Modifier.graphicsLayer {
            this.alpha = alpha
            scaleX = scale
            scaleY = scale
        },
        shape = RoundedCornerShape(100.dp),
        color = container.copy(alpha = 0.95f),
        border = BorderStroke(1.5.dp, border),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isKeep) Icons.Rounded.Check else Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                ),
                color = accent
            )
        }
    }
}
