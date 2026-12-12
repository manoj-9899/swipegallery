package com.example.ui.components

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import coil.size.Scale
import coil.size.Size
import com.example.R
import com.example.data.FormatUtils
import com.example.data.SwipeImageLoaderProvider
import com.example.data.model.PhotoItem
import com.example.data.model.SwipeDecision
import com.example.ui.theme.PhotoOverlayScrim
import com.example.ui.theme.SwipeTheme
import kotlinx.coroutines.launch
import kotlin.math.abs

private val CARD_CORNER_RADIUS = 24.dp
private const val SWIPE_DECODE_WIDTH = 1440
private const val SWIPE_DECODE_HEIGHT = 1920

/**
 * Full-screen editorial swipeable photo card deck.
 * Renders the peeking next card behind the active draggable card and prefetches only
 * the next 1-2 photos to stay smooth and memory-safe across large galleries.
 */
@Composable
fun SwipePhotoDeck(
    currentPhoto: PhotoItem,
    nextPhoto: PhotoItem?,
    upcomingPreviewUris: List<Uri>,
    pendingProgrammaticSwipe: Pair<Long, SwipeDecision>?,
    onProgrammaticSwipeConsumed: () -> Unit,
    onSwiped: (PhotoItem, SwipeDecision) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { SwipeImageLoaderProvider.get(context) }

    // Prefetch only the next 1-2 upcoming photos at bounded decode resolution
    LaunchedEffect(upcomingPreviewUris) {
        upcomingPreviewUris.forEach { uri ->
            val request = ImageRequest.Builder(context)
                .data(uri)
                .size(Size(SWIPE_DECODE_WIDTH, SWIPE_DECODE_HEIGHT))
                .scale(Scale.FIT)
                .build()
            imageLoader.enqueue(request)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val cardWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val swipeThresholdPx = cardWidthPx * 0.28f

        // Key the active card's Animatable state to currentPhoto.id so transitions snap cleanly
        key(currentPhoto.id) {
            val scope = rememberCoroutineScope()
            val haptics = LocalHapticFeedback.current
            val offsetX = remember { Animatable(0f) }
            val offsetY = remember { Animatable(0f) }
            var isAnimatingOut by remember { mutableStateOf(false) }
            var crossedThresholdHaptic by remember { mutableStateOf(false) }
            var fitFullFrame by remember { mutableStateOf(false) }

            val dragProgress = (abs(offsetX.value) / swipeThresholdPx).coerceIn(0f, 1f)

            fun triggerExitAnimation(decision: SwipeDecision) {
                if (isAnimatingOut) return
                isAnimatingOut = true
                scope.launch {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    val targetX = if (decision == SwipeDecision.KEEP) {
                        cardWidthPx * 1.45f
                    } else {
                        -cardWidthPx * 1.45f
                    }
                    offsetX.animateTo(
                        targetValue = targetX,
                        animationSpec = tween(
                            durationMillis = 220,
                            easing = FastOutSlowInEasing
                        )
                    )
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

            // Peeking next photo card behind active card
            if (nextPhoto != null) {
                val peekScale = 0.955f + (0.045f * dragProgress)
                val peekTranslationY = with(density) { (12.dp * (1f - dragProgress)).toPx() }
                val peekAlpha = 0.72f + (0.28f * dragProgress)

                PhotoCardSurface(
                    photo = nextPhoto,
                    fitFullFrame = false,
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
            val rotationDegrees = (offsetX.value / cardWidthPx) * 11f
            val semantic = SwipeTheme.semantic
            val isKeepDirection = offsetX.value > 0f
            val tintAlpha = dragProgress * 0.14f
            val directionTint = when {
                offsetX.value > 6f -> semantic.keep.copy(alpha = tintAlpha)
                offsetX.value < -6f -> semantic.trash.copy(alpha = tintAlpha)
                else -> Color.Transparent
            }
            val borderColor = when {
                offsetX.value > 12f -> semantic.keep.copy(alpha = dragProgress * 0.65f)
                offsetX.value < -12f -> semantic.trash.copy(alpha = dragProgress * 0.65f)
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
                                        scope.launch {
                                            launch {
                                                offsetX.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.72f,
                                                        stiffness = Spring.StiffnessMediumLow
                                                    )
                                                )
                                            }
                                            launch {
                                                offsetY.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.72f,
                                                        stiffness = Spring.StiffnessMediumLow
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                if (isAnimatingOut) return@detectDragGestures
                                crossedThresholdHaptic = false
                                scope.launch {
                                    launch { offsetX.animateTo(0f, spring(dampingRatio = 0.75f)) }
                                    launch { offsetY.animateTo(0f, spring(dampingRatio = 0.75f)) }
                                }
                            },
                            onDrag = { change, dragAmount ->
                                if (isAnimatingOut) return@detectDragGestures
                                change.consume()
                                scope.launch {
                                    val nextX = offsetX.value + dragAmount.x
                                    val nextY = (offsetY.value + dragAmount.y * 0.25f)
                                        .coerceIn(-120f, 120f)
                                    offsetX.snapTo(nextX)
                                    offsetY.snapTo(nextY)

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
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { fitFullFrame = !fitFullFrame }
                    )
            ) {
                PhotoCardSurface(
                    photo = currentPhoto,
                    fitFullFrame = fitFullFrame,
                    showMetadata = true,
                    borderColor = borderColor,
                    overlayTint = directionTint,
                    modifier = Modifier.fillMaxSize()
                )

                // Directional KEEP / TRASH stamp overlays
                val stampVisible = abs(offsetX.value) > 20f
                AnimatedVisibility(
                    visible = stampVisible && isKeepDirection,
                    enter = fadeIn(tween(90)),
                    exit = fadeOut(tween(90)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(20.dp)
                ) {
                    SwipeStampBadge(
                        label = stringResource(R.string.review_stamp_keep),
                        isKeep = true,
                        alpha = (dragProgress * 1.15f).coerceIn(0.25f, 1f)
                    )
                }

                AnimatedVisibility(
                    visible = stampVisible && !isKeepDirection,
                    enter = fadeIn(tween(90)),
                    exit = fadeOut(tween(90)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(20.dp)
                ) {
                    SwipeStampBadge(
                        label = stringResource(R.string.review_stamp_trash),
                        isKeep = false,
                        alpha = (dragProgress * 1.15f).coerceIn(0.25f, 1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoCardSurface(
    photo: PhotoItem,
    fitFullFrame: Boolean,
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
        ) {
            val request = remember(photo.contentUri) {
                ImageRequest.Builder(context)
                    .data(photo.contentUri)
                    .size(Size(SWIPE_DECODE_WIDTH, SWIPE_DECODE_HEIGHT))
                    .scale(Scale.FIT)
                    .crossfade(false)
                    .build()
            }

            SubcomposeAsyncImage(
                model = request,
                imageLoader = imageLoader,
                contentDescription = stringResource(R.string.review_photo_cd, formattedDate),
                contentScale = if (fitFullFrame) ContentScale.Fit else ContentScale.Crop,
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
    alpha: Float
) {
    val semantic = SwipeTheme.semantic
    val accent = if (isKeep) semantic.keep else semantic.trash
    val container = if (isKeep) semantic.keepContainer else semantic.trashContainer
    val border = if (isKeep) semantic.keepBorder else semantic.trashBorder

    Surface(
        modifier = Modifier.graphicsLayer { this.alpha = alpha },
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
