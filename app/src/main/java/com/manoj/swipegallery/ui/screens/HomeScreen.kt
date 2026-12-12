package com.manoj.swipegallery.ui.screens

import androidx.compose.animation.core.animateIntAsState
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manoj.swipegallery.R
import com.manoj.swipegallery.data.FormatUtils
import com.manoj.swipegallery.data.model.DeletionOutcome
import com.manoj.swipegallery.data.model.PermissionAccessState
import com.manoj.swipegallery.ui.GalleryUiState
import com.manoj.swipegallery.ui.theme.SwipeMotion
import com.manoj.swipegallery.ui.theme.SwipeTheme
import com.manoj.swipegallery.ui.theme.pressScale
import com.manoj.swipegallery.ui.theme.rememberReducedMotion

@Composable
fun HomeScreen(
    uiState: GalleryUiState,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRefreshGallery: () -> Unit,
    onOpenAlbumSelection: () -> Unit,
    onStartCleaning: () -> Unit,
    onOpenSummary: () -> Unit,
    onResetAndStartFresh: () -> Unit,
    onDismissRecoveryBanner: () -> Unit = {}
) {
    val semantic = SwipeTheme.semantic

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
                .padding(horizontal = 24.dp)
        ) {
            // Minimal editorial top header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                if (uiState.permissionState.hasAnyAccess) {
                    IconButton(
                        onClick = onRefreshGallery,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("home_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.home_refresh_gallery),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }
            }

            // Main scrollable editorial content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = stringResource(R.string.home_eyebrow),
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = semantic.mutedText
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.home_headline),
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = stringResource(R.string.home_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(32.dp))

                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                Spacer(modifier = Modifier.height(24.dp))

                val recoveredOutcome = uiState.deletionOutcome as? DeletionOutcome.Recovered
                if (recoveredOutcome != null) {
                    val recoveryText = when {
                        recoveredOutcome.confirmedDeletedCount > 0 ->
                            stringResource(
                                R.string.summary_recovered_confirmed_banner,
                                recoveredOutcome.confirmedDeletedCount,
                                recoveredOutcome.remainingPendingCount
                            )
                        recoveredOutcome.remainingPendingCount > 0 && recoveredOutcome.noLongerPresentCount > 0 ->
                            stringResource(
                                R.string.summary_recovered_missing_banner,
                                recoveredOutcome.remainingPendingCount,
                                recoveredOutcome.noLongerPresentCount
                            )
                        recoveredOutcome.remainingPendingCount > 0 ->
                            stringResource(
                                R.string.summary_recovered_pending_banner,
                                recoveredOutcome.remainingPendingCount
                            )
                        else ->
                            stringResource(R.string.summary_recovered_all_gone_banner)
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_recovery_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = recoveryText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDismissRecoveryBanner,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.dialog_confirm_cancel),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Dynamic library / permission status section
                when {
                    !uiState.permissionState.hasAnyAccess -> {
                        PermissionGuidanceBlock(
                            permissionState = uiState.permissionState
                        )
                    }

                    uiState.isLoading && !uiState.hasLoadedOnce -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 12.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = stringResource(R.string.home_loading_photos),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    uiState.loadError -> {
                        Text(
                            text = stringResource(R.string.home_error_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = semantic.trash
                        )
                    }

                    uiState.libraryTotalCount == 0 -> {
                        if (uiState.permissionState is PermissionAccessState.GrantedPartial) {
                            PartialEmptyGalleryBlock()
                        } else {
                            EmptyGalleryBlock()
                        }
                    }

                    else -> {
                        LibraryStatsBlock(
                            uiState = uiState,
                            onOpenAlbumSelection = onOpenAlbumSelection,
                            onOpenSummary = onOpenSummary,
                            onManageAccess = onRequestPermission
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }

            // Anchored bottom primary CTA block
            HomeActionFooter(
                uiState = uiState,
                onRequestPermission = onRequestPermission,
                onOpenAppSettings = onOpenAppSettings,
                onRefreshGallery = onRefreshGallery,
                onStartCleaning = onStartCleaning,
                onOpenSummary = onOpenSummary,
                onResetAndStartFresh = onResetAndStartFresh
            )
        }
    }
}

@Composable
private fun PermissionGuidanceBlock(
    permissionState: PermissionAccessState
) {
    val bodyRes = if (permissionState is PermissionAccessState.PermanentlyDenied) {
        R.string.home_permission_permanent_subtitle
    } else {
        R.string.home_permission_denied_subtitle
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.PhotoLibrary,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(
                text = stringResource(R.string.home_permission_denied_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PartialEmptyGalleryBlock() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_partial_empty_block"),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.PhotoLibrary,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(
                text = stringResource(R.string.home_partial_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.home_partial_empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyGalleryBlock() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Outlined.PhotoLibrary,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(
                text = stringResource(R.string.home_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.home_empty_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun LibraryStatsBlock(
    uiState: GalleryUiState,
    onOpenAlbumSelection: () -> Unit,
    onOpenSummary: () -> Unit,
    onManageAccess: () -> Unit
) {
    val semantic = SwipeTheme.semantic
    val reducedMotion = rememberReducedMotion()
    val isPartial = uiState.permissionState is PermissionAccessState.GrantedPartial
    val animatedTotalCount by animateIntAsState(
        targetValue = uiState.totalCount,
        animationSpec = SwipeMotion.standardTween(reducedMotion),
        label = "home_photo_count_anim"
    )
    val albumRowInteraction = remember { MutableInteractionSource() }
    val queueRowInteraction = remember { MutableInteractionSource() }
    val formattedQueueSize = remember(uiState.estimatedBytesToFree) {
        FormatUtils.formatFileSize(uiState.estimatedBytesToFree)
    }

    val selectedAlbumSummary = remember(uiState.albums, uiState.selectedAlbumIds) {
        val selectedNames = uiState.albums
            .filter { it.bucketId in uiState.selectedAlbumIds }
            .map { it.displayName }
        when {
            selectedNames.isEmpty() -> null
            selectedNames.size == uiState.albums.size -> null
            selectedNames.size <= 2 -> selectedNames.joinToString(", ")
            else -> "${selectedNames[0]}, ${selectedNames[1]} +${selectedNames.size - 2}"
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column {
                Text(
                    text = animatedTotalCount.toString(),
                    style = MaterialTheme.typography.displayMedium,
                    color = if (uiState.hasSelectedAlbums) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        semantic.mutedText
                    },
                    modifier = Modifier.testTag("home_photo_count")
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = when {
                        !uiState.hasSelectedAlbums -> stringResource(R.string.home_source_albums_none)
                        !uiState.areAllAlbumsSelected -> stringResource(
                            R.string.home_source_albums_selected_count,
                            uiState.selectedAlbumIds.size,
                            uiState.albums.size
                        )
                        isPartial -> stringResource(R.string.home_selected_photo_count_label)
                        else -> stringResource(R.string.home_photo_count_label)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (uiState.hasSessionProgress) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(
                            R.string.review_progress_format,
                            uiState.reviewedCount,
                            uiState.totalCount
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.summary_metric_kept) + ": ${uiState.keptCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.keep
                    )
                }
            }
        }

        // Source Album Selection trigger row integrated cleanly into Home
        if (uiState.albums.isNotEmpty()) {
            Spacer(modifier = Modifier.height(20.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (uiState.hasSelectedAlbums) {
                        MaterialTheme.colorScheme.outlineVariant
                    } else {
                        semantic.trashBorder
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(albumRowInteraction, pressedScale = 0.985f)
                    .clip(RoundedCornerShape(14.dp))
                    .testTag("home_choose_albums_button")
                    .clickable(
                        interactionSource = albumRowInteraction,
                        indication = ripple(),
                        onClick = onOpenAlbumSelection
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        tint = if (uiState.hasSelectedAlbums) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            semantic.trash
                        },
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.home_source_albums_label),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        val detailText = when {
                            !uiState.hasSelectedAlbums ->
                                stringResource(R.string.home_source_albums_none)
                            uiState.areAllAlbumsSelected ->
                                stringResource(R.string.home_source_albums_all, uiState.albums.size)
                            selectedAlbumSummary != null -> selectedAlbumSummary
                            else -> stringResource(
                                R.string.home_source_albums_selected_count,
                                uiState.selectedAlbumIds.size,
                                uiState.albums.size
                            )
                        }
                        Text(
                            text = detailText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (uiState.hasSelectedAlbums) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                semantic.trash
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.home_source_albums_change),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Persisted deletion queue quick-access row (scoped to selected albums)
        if (uiState.deletionQueue.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressScale(queueRowInteraction, pressedScale = 0.985f)
                    .clip(RoundedCornerShape(14.dp))
                    .testTag("home_queue_banner")
                    .clickable(
                        interactionSource = queueRowInteraction,
                        indication = ripple(),
                        onClick = onOpenSummary
                    ),
                shape = RoundedCornerShape(14.dp),
                color = semantic.trashContainer,
                border = BorderStroke(1.dp, semantic.trashBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = semantic.trash,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                R.string.home_queue_banner_title,
                                uiState.deletionQueue.size
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = semantic.trash
                        )
                        Text(
                            text = stringResource(
                                R.string.home_queue_banner_subtitle,
                                formattedQueueSize,
                                uiState.reviewedCount
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = semantic.trash,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else if (uiState.allReviewed) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.home_all_reviewed_title) + " · " +
                    stringResource(R.string.home_all_reviewed_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = semantic.keep
            )
        }

        if (isPartial) {
            Spacer(modifier = Modifier.height(10.dp))
            TextButton(
                onClick = onManageAccess,
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                modifier = Modifier.testTag("home_manage_access_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.home_manage_access_button),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HomeActionFooter(
    uiState: GalleryUiState,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRefreshGallery: () -> Unit,
    onStartCleaning: () -> Unit,
    onOpenSummary: () -> Unit,
    onResetAndStartFresh: () -> Unit,
    onDismissRecoveryBanner: () -> Unit = {}
) {
    val semantic = SwipeTheme.semantic

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            uiState.permissionState is PermissionAccessState.PermanentlyDenied -> {
                PrimaryEditorialButton(
                    label = stringResource(R.string.home_open_settings_button),
                    onClick = onOpenAppSettings,
                    testTag = "home_open_settings_button"
                )
            }

            !uiState.permissionState.hasAnyAccess -> {
                PrimaryEditorialButton(
                    label = stringResource(R.string.home_grant_access_button),
                    onClick = onRequestPermission,
                    testTag = "home_grant_access_button"
                )
            }

            uiState.loadError -> {
                PrimaryEditorialButton(
                    label = stringResource(R.string.home_refresh_gallery),
                    onClick = onRefreshGallery,
                    testTag = "home_retry_button"
                )
            }

            uiState.libraryTotalCount == 0 && !uiState.isLoading -> {
                if (uiState.permissionState is PermissionAccessState.GrantedPartial) {
                    PrimaryEditorialButton(
                        label = stringResource(R.string.home_manage_access_button),
                        onClick = onRequestPermission,
                        testTag = "home_manage_access_button"
                    )
                }
                OutlinedButton(
                    onClick = onRefreshGallery,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("home_empty_refresh_button")
                ) {
                    Text(
                        text = stringResource(R.string.home_refresh_gallery),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            !uiState.hasSelectedAlbums && !uiState.isLoading -> {
                Text(
                    text = stringResource(R.string.home_select_albums_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.mutedText,
                    textAlign = TextAlign.Center
                )
                PrimaryEditorialButton(
                    label = stringResource(R.string.home_start_cleaning),
                    enabled = false,
                    onClick = {},
                    testTag = "start_cleaning_button"
                )
            }

            uiState.allReviewed && uiState.deletionQueue.isNotEmpty() -> {
                PrimaryEditorialButton(
                    label = stringResource(R.string.home_review_queue_action, uiState.deletionQueue.size),
                    onClick = onOpenSummary,
                    testTag = "start_cleaning_button"
                )
                TextButton(
                    onClick = onResetAndStartFresh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("home_start_fresh_button")
                ) {
                    Text(
                        text = stringResource(R.string.home_start_fresh_button),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            uiState.allReviewed -> {
                PrimaryEditorialButton(
                    label = stringResource(R.string.home_start_fresh_button),
                    onClick = onResetAndStartFresh,
                    testTag = "start_cleaning_button"
                )
            }

            else -> {
                val ctaLabel = if (uiState.hasSessionProgress) {
                    stringResource(R.string.home_resume_cleaning)
                } else {
                    stringResource(R.string.home_start_cleaning)
                }
                PrimaryEditorialButton(
                    label = ctaLabel,
                    enabled = uiState.canStartSession,
                    onClick = onStartCleaning,
                    testTag = "start_cleaning_button"
                )
            }
        }
    }
}

@Composable
private fun PrimaryEditorialButton(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .pressScale(interactionSource, enabled = enabled, pressedScale = 0.98f)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
        )
    }
}
