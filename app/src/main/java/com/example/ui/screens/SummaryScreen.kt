package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import com.example.R
import com.example.data.FormatUtils
import com.example.data.SwipeImageLoaderProvider
import com.example.data.model.DeletionOutcome
import com.example.data.model.PhotoItem
import com.example.ui.GalleryUiState
import com.example.ui.theme.PhotoOverlayScrim
import com.example.ui.theme.SwipeTheme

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
    var showConfirmDialog by remember { mutableStateOf(false) }

    val formattedStorage = remember(uiState.estimatedBytesToFree) {
        FormatUtils.formatFileSize(uiState.estimatedBytesToFree)
    }

    val outcome = uiState.deletionOutcome
    val isDeleting = outcome is DeletionOutcome.InProgress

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

            if (outcome is DeletionOutcome.Success) {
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

                            // Optional cancellation / error feedback banner
                            if (outcome is DeletionOutcome.Cancelled || outcome is DeletionOutcome.Error) {
                                val message = when (outcome) {
                                    is DeletionOutcome.Cancelled -> stringResource(R.string.summary_cancelled_banner)
                                    is DeletionOutcome.Error -> stringResource(R.string.summary_error_banner)
                                    else -> ""
                                }
                                StatusBanner(
                                    message = message,
                                    isError = outcome is DeletionOutcome.Error,
                                    onDismiss = onDismissBanner
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                            }

                            // Editorial metrics bar separated by delicate hairlines
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SummaryMetricColumn(
                                    value = uiState.keptCount.toString(),
                                    label = stringResource(R.string.summary_metric_kept),
                                    valueColor = semantic.keep,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("summary_kept_count")
                                )
                                SummaryMetricColumn(
                                    value = uiState.deletionQueue.size.toString(),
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
                                SummaryMetricColumn(
                                    value = formattedStorage,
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

                    // Tappable deletion queue thumbnail tiles
                    items(
                        items = uiState.deletionQueue,
                        key = { it.id }
                    ) { photo ->
                        QueuedPhotoThumbnailTile(
                            photo = photo,
                            enabled = !isDeleting,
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
    if (showConfirmDialog && uiState.deletionQueue.isNotEmpty()) {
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
                        formattedStorage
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

@Composable
private fun SummaryMetricColumn(
    value: String,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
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
    onUnmark: () -> Unit
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { SwipeImageLoaderProvider.get(context) }
    val semantic = SwipeTheme.semantic

    val request = remember(photo.contentUri) {
        ImageRequest.Builder(context)
            .data(photo.contentUri)
            .size(Size(THUMB_DECODE_PX, THUMB_DECODE_PX))
            .scale(Scale.FILL)
            .crossfade(true)
            .build()
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .background(semantic.photoBackdrop)
            .testTag("summary_queued_photo_${photo.id}")
            .clickable(enabled = enabled, onClick = onUnmark)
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
                Text(
                    text = buttonLabel,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                )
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
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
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
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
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
    val formattedFreed = remember(outcome.freedBytes) {
        FormatUtils.formatFileSize(outcome.freedBytes)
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
            modifier = Modifier.size(64.dp)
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

        Spacer(modifier = Modifier.height(36.dp))

        if (remainingCount > 0) {
            Button(
                onClick = onContinueCleaning,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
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
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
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
