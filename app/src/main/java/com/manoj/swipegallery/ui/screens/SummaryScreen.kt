package com.manoj.swipegallery.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import coil.size.Size
import com.manoj.swipegallery.R
import com.manoj.swipegallery.data.FormatUtils
import com.manoj.swipegallery.data.SwipeImageLoaderProvider
import com.manoj.swipegallery.data.model.DeletionOutcome
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.ui.GalleryUiState
import com.manoj.swipegallery.ui.theme.PhotoOverlayScrim
import com.manoj.swipegallery.ui.theme.SwipeMotion
import com.manoj.swipegallery.ui.theme.SwipeTheme
import com.manoj.swipegallery.ui.theme.pressScale
import com.manoj.swipegallery.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val THUMB_DECODE_PX = 360

@Composable
fun SummaryScreen(
    uiState: GalleryUiState,
    onBack: () -> Unit,
    onUnmarkPhoto: (Long) -> Unit,
    onConfirmDeletion: () -> Unit,
    onDismissBanner: () -> Unit,
    onContinueCleaning: () -> Unit,
    onReturnHome: () -> Unit,
    onStartFreshSession: () -> Unit
) {
    val semantic = SwipeTheme.semantic
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
    var showConfirmDialog by rememberSaveable { mutableStateOf(false) }

    // Smoothly animate counts & estimated storage as user unmarks photos
    val animatedKeptCount by animateIntAsState(
        targetValue = uiState.keptCount,
        animationSpec = SwipeMotion.standardTween(reducedMotion),
        label = "summary_kept_anim"
    )
    val animatedTrashCount by animateIntAsState(
        targetValue = uiState.deletionQueue.size,
        animationSpec = SwipeMotion.standardTween(reducedMotion),
        label = "summary_trash_anim"
    )
    val animatedStorageBytes by animateFloatAsState(
        targetValue = uiState.estimatedBytesToFree.toFloat(),
        animationSpec = SwipeMotion.standardTween(reducedMotion),
        label = "summary_storage_anim"
    )

    val formattedAnimatedStorage = FormatUtils.formatFileSize(animatedStorageBytes.toLong())
    val formattedExactStorage = remember(uiState.estimatedBytesToFree) {
        FormatUtils.formatFileSize(uiState.estimatedBytesToFree)
    }

    val outcome = uiState.deletionOutcome
    val isDeleting = outcome is DeletionOutcome.InProgress

    LaunchedEffect(isDeleting) {
        if (isDeleting) {
            showConfirmDialog = false
        }
    }

    BackHandler(enabled = isDeleting) {
        // Prevent bypassing an active deletion or system consent flow with Back
    }
    BackHandler(enabled = outcome is DeletionOutcome.Success && uiState.deletionQueue.isEmpty()) {
        onBack()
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
            // Minimal Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    enabled = !isDeleting,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("summary_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.summary_back_cd),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.summary_eyebrow),
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = semantic.mutedText
                )
            }

            if (outcome is DeletionOutcome.Success && uiState.deletionQueue.isEmpty()) {
                DeletionSuccessView(
                    outcome = outcome,
                    remainingCount = uiState.unreviewedPhotos.size,
                    onContinueCleaning = onContinueCleaning,
                    onReturnHome = onReturnHome,
                    modifier = Modifier.weight(1f)
                )
            } else {
                // Unified scrollable Summary header + tappable deletion thumbnail grid
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = stringResource(
                                    if (uiState.deletionQueue.isNotEmpty()) {
                                        R.string.summary_title
                                    } else {
                                        R.string.summary_title_nothing_to_delete
                                    }
                                ),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )

                            Spacer(modifier = Modifier.height(20.dp))

                            // Optional cancellation / partial-completion / recovery / error feedback banner
                            val isBannerVisible = outcome is DeletionOutcome.Cancelled ||
                                outcome is DeletionOutcome.Error ||
                                outcome is DeletionOutcome.Partial ||
                                outcome is DeletionOutcome.Recovered
                            AnimatedVisibility(
                                visible = isBannerVisible,
                                enter = fadeIn(tween(SwipeMotion.DURATION_SHORT)),
                                exit = fadeOut(tween(SwipeMotion.DURATION_MICRO))
                            ) {
                                Column {
                                    val message = when (outcome) {
                                        is DeletionOutcome.Cancelled -> when {
                                            outcome.reconciliationFailed ->
                                                stringResource(R.string.summary_cancelled_reconcile_failed_banner)
                                            outcome.externallyRemovedCount > 0 ->
                                                stringResource(
                                                    R.string.summary_cancelled_external_banner,
                                                    outcome.externallyRemovedCount,
                                                    outcome.remainingCount
                                                )
                                            else -> stringResource(R.string.summary_cancelled_banner)
                                        }
                                        is DeletionOutcome.Partial -> {
                                            val formattedFreed = FormatUtils.formatFileSize(outcome.freedBytes)
                                            when {
                                                outcome.reconciliationFailed ->
                                                    stringResource(
                                                        R.string.summary_partial_reconcile_failed_banner,
                                                        outcome.deletedCount,
                                                        formattedFreed,
                                                        outcome.unknownCount.coerceAtLeast(outcome.remainingCount)
                                                    )
                                                outcome.wasCancelled ->
                                                    stringResource(
                                                        R.string.summary_partial_cancelled_banner,
                                                        outcome.deletedCount,
                                                        formattedFreed,
                                                        outcome.remainingCount
                                                    )
                                                outcome.movedToTrash ->
                                                    stringResource(
                                                        R.string.summary_partial_trash_banner,
                                                        outcome.deletedCount,
                                                        formattedFreed,
                                                        outcome.remainingCount
                                                    )
                                                else ->
                                                    stringResource(
                                                        R.string.summary_partial_legacy_banner,
                                                        outcome.deletedCount,
                                                        formattedFreed,
                                                        outcome.remainingCount
                                                    )
                                            }
                                        }
                                        is DeletionOutcome.Recovered -> when {
                                            outcome.confirmedDeletedCount > 0 ->
                                                stringResource(
                                                    R.string.summary_recovered_confirmed_banner,
                                                    outcome.confirmedDeletedCount,
                                                    outcome.remainingPendingCount
                                                )
                                            outcome.remainingPendingCount > 0 && outcome.noLongerPresentCount > 0 ->
                                                stringResource(
                                                    R.string.summary_recovered_missing_banner,
                                                    outcome.remainingPendingCount,
                                                    outcome.noLongerPresentCount
                                                )
                                            outcome.remainingPendingCount > 0 ->
                                                stringResource(
                                                    R.string.summary_recovered_pending_banner,
                                                    outcome.remainingPendingCount
                                                )
                                            else ->
                                                stringResource(R.string.summary_recovered_all_gone_banner)
                                        }
                                        is DeletionOutcome.Error -> resolveErrorBannerMessage(
                                            rawMessage = outcome.message,
                                            fallback = stringResource(R.string.summary_error_banner)
                                        )
                                        else -> ""
                                    }
                                    val isErrorBanner = outcome is DeletionOutcome.Error ||
                                        (outcome is DeletionOutcome.Partial && outcome.reconciliationFailed) ||
                                        (outcome is DeletionOutcome.Cancelled && outcome.reconciliationFailed)
                                    StatusBanner(
                                        message = message,
                                        isError = isErrorBanner,
                                        onDismiss = onDismissBanner
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                }
                            }

                            // Editorial metrics bar with calm sequential appearance
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                StaggeredMetricColumn(
                                    staggerIndex = 0,
                                    value = animatedKeptCount.toString(),
                                    label = stringResource(R.string.summary_metric_kept),
                                    valueColor = semantic.keep,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("summary_kept_count")
                                )
                                StaggeredMetricColumn(
                                    staggerIndex = 1,
                                    value = animatedTrashCount.toString(),
                                    label = stringResource(R.string.summary_metric_trash),
                                    valueColor = if (uiState.deletionQueue.isNotEmpty()) {
                                        semantic.trash
                                    } else {
                                        MaterialTheme.colorScheme.onBackground
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("summary_trash_count")
                                )
                                StaggeredMetricColumn(
                                    staggerIndex = 2,
                                    value = formattedAnimatedStorage,
                                    label = stringResource(R.string.summary_metric_storage),
                                    valueColor = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier
                                        .weight(1.25f)
                                        .testTag("summary_storage_estimate")
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Spacer(modifier = Modifier.height(22.dp))

                            if (uiState.deletionQueue.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.summary_grid_heading),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = stringResource(R.string.summary_grid_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.mutedText
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.summary_nothing_queued_body),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                        }
                    }

                    // Tappable deletion queue thumbnail tiles with smooth reflow animation
                    items(
                        items = uiState.deletionQueue,
                        key = { it.id }
                    ) { photo ->
                        QueuedPhotoThumbnailTile(
                            photo = photo,
                            enabled = !isDeleting,
                            modifier = Modifier.animateItem(
                                fadeInSpec = if (reducedMotion) null else tween(SwipeMotion.DURATION_SHORT),
                                fadeOutSpec = if (reducedMotion) null else tween(SwipeMotion.DURATION_MICRO),
                                placementSpec = if (reducedMotion) null else SwipeMotion.gentleSpring(reducedMotion = false)
                            ),
                            onUnmark = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onUnmarkPhoto(photo.id)
                            }
                        )
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }

                // Anchored bottom confirmation footer
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SummaryActionFooter(
                    uiState = uiState,
                    isDeleting = isDeleting,
                    onRequestConfirmDialog = { showConfirmDialog = true },
                    onContinueCleaning = onContinueCleaning,
                    onReturnHome = onReturnHome,
                    onStartFreshSession = onStartFreshSession
                )
            }
        }
    }

    // Explicit in-app confirmation dialog before launching system MediaStore consent
    if (showConfirmDialog && uiState.deletionQueue.isNotEmpty() && !isDeleting) {
        val count = uiState.deletionQueue.size
        val isTrash = uiState.isTrashSupported
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    text = stringResource(
                        if (isTrash) R.string.dialog_confirm_title_trash
                        else R.string.dialog_confirm_title_legacy
                    ),
                    style = MaterialTheme.typography.headlineMedium
                )
            },
            text = {
                Text(
                    text = stringResource(
                        if (isTrash) R.string.dialog_confirm_body_trash
                        else R.string.dialog_confirm_body_legacy,
                        count,
                        formattedExactStorage
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { showConfirmDialog = false },
                    modifier = Modifier.testTag("dialog_cancel_delete_button")
                ) {
                    Text(
                        text = stringResource(R.string.dialog_confirm_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDialog = false
                        onConfirmDeletion()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = semantic.trash,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("dialog_confirm_delete_button")
                ) {
                    Text(
                        text = stringResource(
                            if (isTrash) R.string.dialog_confirm_positive_trash
                            else R.string.dialog_confirm_positive_legacy
                        )
                    )
                }
            }
        )
    }
}

private val TECHNICAL_ERROR_PATTERNS = listOf(
    "\n",
    "\r",
    "Exception",
    "Error:",
    "content://",
    "file://",
    "/",
    "java.",
    "kotlin.",
    "android.",
    "androidx."
)

internal fun resolveErrorBannerMessage(rawMessage: String?, fallback: String): String {
    val trimmed = rawMessage?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed.length > 140) return fallback
    if (TECHNICAL_ERROR_PATTERNS.any { trimmed.contains(it, ignoreCase = false) }) {
        return fallback
    }
    return trimmed
}

@Composable
private fun StaggeredMetricColumn(
    staggerIndex: Int,
    value: String,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    val density = LocalDensity.current
    val initialOffsetPx = with(density) { 8.dp.toPx() }
    val alpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val offsetY = remember { Animatable(if (reducedMotion) 0f else initialOffsetPx) }

    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            delay(staggerIndex * SwipeMotion.STAGGER_STEP_MS)
            launch {
                alpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = SwipeMotion.DURATION_STANDARD,
                        easing = SwipeMotion.StandardEasing
                    )
                )
            }
            launch {
                offsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = SwipeMotion.gentleSpring(reducedMotion = false)
                )
            }
        }
    }

    Column(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha.value
            this.translationY = offsetY.value
        }
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineLarge,
            color = valueColor,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun QueuedPhotoThumbnailTile(
    photo: PhotoItem,
    enabled: Boolean,
    onUnmark: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { SwipeImageLoaderProvider.get(context) }
    val semantic = SwipeTheme.semantic
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }

    val request = remember(photo.contentUri, reducedMotion) {
        ImageRequest.Builder(context)
            .data(photo.contentUri)
            .size(Size(THUMB_DECODE_PX, THUMB_DECODE_PX))
            .scale(Scale.FILL)
            .crossfade(if (reducedMotion) 0 else SwipeMotion.DURATION_SHORT)
            .build()
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .pressScale(interactionSource, enabled = enabled, pressedScale = 0.94f)
            .clip(RoundedCornerShape(12.dp))
            .background(semantic.photoBackdrop)
            .testTag("summary_queued_photo_${photo.id}")
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onUnmark
            )
    ) {
        AsyncImage(
            model = request,
            imageLoader = imageLoader,
            contentDescription = stringResource(R.string.summary_unmark_photo_cd),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle top-right restore/unmark indicator
        Surface(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(24.dp),
            shape = CircleShape,
            color = PhotoOverlayScrim
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusBanner(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit
) {
    val semantic = SwipeTheme.semantic
    val bg = if (isError) semantic.trashContainer else MaterialTheme.colorScheme.surfaceVariant
    val border = if (isError) semantic.trashBorder else MaterialTheme.colorScheme.outlineVariant
    val textColor = if (isError) semantic.trash else MaterialTheme.colorScheme.onSurface

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = textColor,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.dialog_confirm_cancel),
                    tint = textColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SummaryActionFooter(
    uiState: GalleryUiState,
    isDeleting: Boolean,
    onRequestConfirmDialog: () -> Unit,
    onContinueCleaning: () -> Unit,
    onReturnHome: () -> Unit,
    onStartFreshSession: () -> Unit
) {
    val semantic = SwipeTheme.semantic
    val queueCount = uiState.deletionQueue.size
    val remainingCount = uiState.unreviewedPhotos.size
    val primaryInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (queueCount > 0) {
            val buttonLabel = when {
                isDeleting -> stringResource(R.string.summary_deleting_progress)
                uiState.isTrashSupported && queueCount == 1 ->
                    stringResource(R.string.summary_confirm_trash_cta_single)
                uiState.isTrashSupported ->
                    stringResource(R.string.summary_confirm_trash_cta, queueCount)
                queueCount == 1 ->
                    stringResource(R.string.summary_confirm_delete_legacy_cta_single)
                else ->
                    stringResource(R.string.summary_confirm_delete_legacy_cta, queueCount)
            }

            Button(
                onClick = onRequestConfirmDialog,
                enabled = !isDeleting,
                interactionSource = primaryInteraction,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = semantic.trash,
                    contentColor = Color.White,
                    disabledContainerColor = semantic.trashContainer,
                    disabledContentColor = semantic.trash
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .pressScale(primaryInteraction, enabled = !isDeleting, pressedScale = 0.98f)
                    .testTag("summary_confirm_delete_button")
            ) {
                if (isDeleting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = semantic.trash
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                AnimatedContent(
                    targetState = buttonLabel,
                    transitionSpec = {
                        fadeIn(tween(SwipeMotion.DURATION_MICRO)) togetherWith
                            fadeOut(tween(SwipeMotion.DURATION_MICRO))
                    },
                    label = "summary_delete_cta_label"
                ) { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = stringResource(
                    if (uiState.isTrashSupported) R.string.summary_trash_note
                    else R.string.summary_legacy_delete_note
                ),
                style = MaterialTheme.typography.bodySmall,
                color = semantic.mutedText,
                textAlign = TextAlign.Center
            )
        } else if (remainingCount > 0) {
            Button(
                onClick = onContinueCleaning,
                interactionSource = primaryInteraction,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .pressScale(primaryInteraction, pressedScale = 0.98f)
                    .testTag("summary_continue_button")
            ) {
                Text(
                    text = stringResource(R.string.summary_continue_cleaning, remainingCount),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = onReturnHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("summary_home_button")
            ) {
                Text(
                    text = stringResource(R.string.summary_back_home),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Button(
                onClick = onReturnHome,
                interactionSource = primaryInteraction,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .pressScale(primaryInteraction, pressedScale = 0.98f)
                    .testTag("summary_home_button")
            ) {
                Text(
                    text = stringResource(R.string.summary_back_home),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                )
            }
            if (uiState.totalCount > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = onStartFreshSession,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("summary_review_again_button")
                ) {
                    Text(
                        text = stringResource(R.string.summary_start_new_session),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DeletionSuccessView(
    outcome: DeletionOutcome.Success,
    remainingCount: Int,
    onContinueCleaning: () -> Unit,
    onReturnHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = SwipeTheme.semantic
    val reducedMotion = rememberReducedMotion()
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 10.dp.toPx() }
    val formattedFreed = remember(outcome.freedBytes) {
        FormatUtils.formatFileSize(outcome.freedBytes)
    }

    val badgeScale = remember { Animatable(if (reducedMotion) 1f else 0.82f) }
    val badgeAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val copyAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val copyOffsetY = remember { Animatable(if (reducedMotion) 0f else slideOffsetPx) }
    val actionsAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val primaryInteraction = remember { MutableInteractionSource() }

    LaunchedEffect(outcome) {
        if (!reducedMotion) {
            launch {
                badgeAlpha.animateTo(1f, tween(SwipeMotion.DURATION_SHORT, easing = SwipeMotion.StandardEasing))
            }
            launch {
                badgeScale.animateTo(1f, SwipeMotion.crispSpring(reducedMotion = false))
            }
            delay(75L)
            launch {
                copyAlpha.animateTo(1f, tween(SwipeMotion.DURATION_STANDARD, easing = SwipeMotion.StandardEasing))
            }
            launch {
                copyOffsetY.animateTo(0f, SwipeMotion.gentleSpring(reducedMotion = false))
            }
            delay(65L)
            launch {
                actionsAlpha.animateTo(1f, tween(SwipeMotion.DURATION_STANDARD, easing = SwipeMotion.StandardEasing))
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = semantic.keepContainer,
            border = BorderStroke(1.dp, semantic.keepBorder),
            modifier = Modifier
                .size(64.dp)
                .graphicsLayer {
                    scaleX = badgeScale.value
                    scaleY = badgeScale.value
                    alpha = badgeAlpha.value
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = semantic.keep,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                alpha = copyAlpha.value
                translationY = copyOffsetY.value
            }
        ) {
            Text(
                text = stringResource(R.string.summary_title_completed),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(12.dp))

            val bodyText = when {
                !outcome.movedToTrash -> stringResource(
                    R.string.summary_completed_legacy_body,
                    outcome.deletedCount,
                    formattedFreed
                )
                outcome.deletedCount == 1 -> stringResource(
                    R.string.summary_completed_body_single,
                    formattedFreed
                )
                else -> stringResource(
                    R.string.summary_completed_body_plural,
                    outcome.deletedCount,
                    formattedFreed
                )
            }

            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(36.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = actionsAlpha.value }
        ) {
            if (remainingCount > 0) {
                Button(
                    onClick = onContinueCleaning,
                    interactionSource = primaryInteraction,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .pressScale(primaryInteraction, pressedScale = 0.98f)
                        .testTag("summary_success_continue_button")
                ) {
                    Text(
                        text = stringResource(R.string.summary_continue_cleaning, remainingCount),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onReturnHome,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("summary_success_home_button")
                ) {
                    Text(
                        text = stringResource(R.string.summary_back_home),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            } else {
                Button(
                    onClick = onReturnHome,
                    interactionSource = primaryInteraction,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .pressScale(primaryInteraction, pressedScale = 0.98f)
                        .testTag("summary_success_home_button")
                ) {
                    Text(
                        text = stringResource(R.string.summary_back_home),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                    )
                }
            }
        }
    }
}
