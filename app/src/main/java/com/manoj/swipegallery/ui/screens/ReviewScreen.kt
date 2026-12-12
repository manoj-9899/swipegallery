package com.manoj.swipegallery.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.manoj.swipegallery.R
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.data.model.SwipeDecision
import com.manoj.swipegallery.ui.GalleryUiState
import com.manoj.swipegallery.ui.components.SwipePhotoDeck
import com.manoj.swipegallery.ui.theme.SwipeMotion
import com.manoj.swipegallery.ui.theme.SwipeTheme
import com.manoj.swipegallery.ui.theme.rememberReducedMotion
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(
    uiState: GalleryUiState,
    onBack: () -> Unit,
    onFinishEarly: () -> Unit,
    onPhotoSwiped: (PhotoItem, SwipeDecision) -> Unit,
    onUndo: () -> Unit,
    onSessionCompleted: () -> Unit
) {
    val semantic = SwipeTheme.semantic
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
    val scope = rememberCoroutineScope()

    var pendingProgrammaticSwipe by remember { mutableStateOf<Pair<Long, SwipeDecision>?>(null) }
    var undoRevealToken by remember { mutableIntStateOf(0) }
    val dragDirectionState = remember { mutableFloatStateOf(0f) }
    val undoIconRecoil = remember { Animatable(0f) }

    val progressFraction = if (uiState.totalCount > 0) {
        uiState.reviewedCount.toFloat() / uiState.totalCount.toFloat()
    } else {
        0f
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction.coerceIn(0f, 1f),
        animationSpec = SwipeMotion.gentleSpring(reducedMotion),
        label = "review_progress"
    )

    val currentPhoto = uiState.currentPhoto
    val displayedIndex = if (currentPhoto != null) {
        (uiState.reviewedCount + 1).coerceAtMost(uiState.totalCount)
    } else {
        uiState.totalCount
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
        ) {
            // Minimal top progress header + early Finish action
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("review_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.review_back_cd),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Smooth rolling counter transition when advancing or undoing
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testTag("review_progress_text")
                    ) {
                        AnimatedContent(
                            targetState = displayedIndex,
                            transitionSpec = {
                                if (reducedMotion) {
                                    fadeIn(tween(100)) togetherWith fadeOut(tween(100))
                                } else {
                                    val direction = if (targetState >= initialState) 1 else -1
                                    (fadeIn(tween(SwipeMotion.DURATION_SHORT)) +
                                        slideInVertically(tween(SwipeMotion.DURATION_SHORT)) { direction * it / 3 })
                                        .togetherWith(
                                            fadeOut(tween(SwipeMotion.DURATION_MICRO)) +
                                                slideOutVertically(tween(SwipeMotion.DURATION_MICRO)) { -direction * it / 3 }
                                        )
                                }.using(SizeTransform(clip = false))
                            },
                            label = "progress_index_counter"
                        ) { index ->
                            Text(
                                text = index.toString(),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Text(
                            text = " / ${uiState.totalCount}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    AnimatedVisibility(
                        visible = uiState.deletionQueue.isNotEmpty(),
                        enter = fadeIn(tween(SwipeMotion.DURATION_SHORT)),
                        exit = fadeOut(tween(SwipeMotion.DURATION_MICRO))
                    ) {
                        AnimatedContent(
                            targetState = uiState.deletionQueue.size,
                            transitionSpec = {
                                fadeIn(tween(SwipeMotion.DURATION_SHORT)) togetherWith
                                    fadeOut(tween(SwipeMotion.DURATION_MICRO))
                            },
                            label = "queued_count_transition"
                        ) { count ->
                            Text(
                                text = stringResource(R.string.review_queued_indicator, count),
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.trash
                            )
                        }
                    }
                }

                // Early Finish button with smooth color & count transition
                val finishTextColor by animateColorAsState(
                    targetValue = if (uiState.deletionQueue.isNotEmpty()) {
                        semantic.trash
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    animationSpec = SwipeMotion.shortTween(reducedMotion),
                    label = "finish_text_color"
                )

                TextButton(
                    onClick = onFinishEarly,
                    enabled = uiState.hasSessionProgress,
                    shape = RoundedCornerShape(100.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = finishTextColor,
                        disabledContentColor = semantic.mutedText.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("review_finish_button")
                ) {
                    val label = if (uiState.deletionQueue.isNotEmpty()) {
                        stringResource(R.string.review_finish_with_count, uiState.deletionQueue.size)
                    } else {
                        stringResource(R.string.review_finish_button)
                    }
                    AnimatedContent(
                        targetState = label,
                        transitionSpec = {
                            fadeIn(tween(SwipeMotion.DURATION_MICRO)) togetherWith
                                fadeOut(tween(SwipeMotion.DURATION_MICRO))
                        },
                        label = "finish_label"
                    ) { currentLabel ->
                        Text(
                            text = currentLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }

            // Whisper-thin animated progress line
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                strokeCap = StrokeCap.Round
            )

            // Large edge-to-edge swipeable photo stage
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (currentPhoto != null) {
                    SwipePhotoDeck(
                        currentPhoto = currentPhoto,
                        nextPhoto = uiState.nextPhoto,
                        upcomingPreviewUris = uiState.upcomingPreviewUris,
                        pendingProgrammaticSwipe = pendingProgrammaticSwipe,
                        onProgrammaticSwipeConsumed = { pendingProgrammaticSwipe = null },
                        undoRevealToken = undoRevealToken,
                        onDragDirectionChanged = { dragDirectionState.floatValue = it },
                        onSwiped = { swipedPhoto, decision ->
                            val isLastPhoto = uiState.unreviewedPhotos.size <= 1
                            onPhotoSwiped(swipedPhoto, decision)
                            if (isLastPhoto) {
                                onSessionCompleted()
                            }
                        }
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.home_all_reviewed_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        TextButton(onClick = onFinishEarly) {
                            Text(
                                text = stringResource(R.string.summary_eyebrow),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            // Subtle first-swipe gesture hint
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !uiState.hasSessionProgress && currentPhoto != null,
                    enter = fadeIn(tween(SwipeMotion.DURATION_SHORT)),
                    exit = fadeOut(tween(SwipeMotion.DURATION_SHORT))
                ) {
                    Text(
                        text = stringResource(R.string.review_hint_swipe),
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.mutedText
                    )
                }
            }

            // Balanced editorial action controls: Trash · Undo · Keep
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ReviewCircleAction(
                    icon = Icons.Rounded.DeleteOutline,
                    label = stringResource(R.string.review_action_trash),
                    iconTint = semantic.trash,
                    containerColor = semantic.trashContainer,
                    borderColor = semantic.trashBorder,
                    buttonSize = 60.dp,
                    enabled = currentPhoto != null && pendingProgrammaticSwipe == null,
                    emphasisProvider = { (-dragDirectionState.floatValue).coerceIn(0f, 1f) },
                    testTag = "review_trash_button",
                    onClick = {
                        currentPhoto?.let {
                            pendingProgrammaticSwipe = it.id to SwipeDecision.DELETE
                        }
                    }
                )

                ReviewCircleAction(
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    label = stringResource(R.string.review_action_undo),
                    iconTint = MaterialTheme.colorScheme.onBackground,
                    containerColor = MaterialTheme.colorScheme.surface,
                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                    buttonSize = 48.dp,
                    enabled = uiState.canUndo && pendingProgrammaticSwipe == null,
                    iconRotationProvider = { undoIconRecoil.value },
                    testTag = "review_undo_button",
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        undoRevealToken++
                        if (!reducedMotion) {
                            scope.launch {
                                undoIconRecoil.snapTo(-38f)
                                undoIconRecoil.animateTo(
                                    targetValue = 0f,
                                    animationSpec = SwipeMotion.crispSpring(reducedMotion = false)
                                )
                            }
                        }
                        onUndo()
                    }
                )

                ReviewCircleAction(
                    icon = Icons.Rounded.Check,
                    label = stringResource(R.string.review_action_keep),
                    iconTint = semantic.keep,
                    containerColor = semantic.keepContainer,
                    borderColor = semantic.keepBorder,
                    buttonSize = 60.dp,
                    enabled = currentPhoto != null && pendingProgrammaticSwipe == null,
                    emphasisProvider = { dragDirectionState.floatValue.coerceIn(0f, 1f) },
                    testTag = "review_keep_button",
                    onClick = {
                        currentPhoto?.let {
                            pendingProgrammaticSwipe = it.id to SwipeDecision.KEEP
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ReviewCircleAction(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    containerColor: Color,
    borderColor: Color,
    buttonSize: Dp,
    enabled: Boolean,
    testTag: String,
    emphasisProvider: () -> Float = { 0f },
    iconRotationProvider: () -> Float = { 0f },
    onClick: () -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !reducedMotion) 0.91f else 1f,
        animationSpec = SwipeMotion.crispSpring(reducedMotion),
        label = "action_press_scale"
    )
    val contentAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.36f,
        animationSpec = SwipeMotion.shortTween(reducedMotion),
        label = "action_enabled_alpha"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            shape = CircleShape,
            color = containerColor.copy(alpha = contentAlpha),
            border = BorderStroke(1.dp, borderColor.copy(alpha = contentAlpha)),
            modifier = Modifier
                .size(buttonSize)
                .graphicsLayer {
                    val emphasisBoost = if (reducedMotion) 0f else emphasisProvider() * 0.08f
                    val finalScale = pressScale * (1f + emphasisBoost)
                    scaleX = finalScale
                    scaleY = finalScale
                }
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint.copy(alpha = contentAlpha),
                    modifier = Modifier
                        .size(if (buttonSize >= 56.dp) 26.dp else 21.dp)
                        .graphicsLayer {
                            val emphasisIconBoost = if (reducedMotion) 0f else emphasisProvider() * 0.12f
                            scaleX = 1f + emphasisIconBoost
                            scaleY = 1f + emphasisIconBoost
                            rotationZ = iconRotationProvider()
                        }
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)
        )
    }
}
