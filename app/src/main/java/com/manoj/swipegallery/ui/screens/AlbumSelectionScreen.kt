package com.manoj.swipegallery.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import coil.size.Size
import com.manoj.swipegallery.R
import com.manoj.swipegallery.data.SwipeImageLoaderProvider
import com.manoj.swipegallery.data.model.PhotoAlbum
import com.manoj.swipegallery.ui.GalleryUiState
import com.manoj.swipegallery.ui.theme.SwipeMotion
import com.manoj.swipegallery.ui.theme.SwipeTheme
import com.manoj.swipegallery.ui.theme.pressScale
import com.manoj.swipegallery.ui.theme.rememberReducedMotion

private const val ALBUM_THUMB_DECODE_PX = 240

@Composable
fun AlbumSelectionScreen(
    uiState: GalleryUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onToggleAlbum: (String) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onStartCleaning: () -> Unit,
    onOpenSummary: () -> Unit,
    onResetAndStartFresh: () -> Unit
) {
    val semantic = SwipeTheme.semantic
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()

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
            // Minimal editorial top bar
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
                        .testTag("albums_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.albums_back_cd),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }

                Text(
                    text = stringResource(R.string.albums_eyebrow),
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = semantic.mutedText,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp)
                )

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("albums_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.albums_refresh_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Title, animated selection summary, and Select All / Deselect All actions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.albums_title),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Spacer(modifier = Modifier.height(6.dp))

                val summaryText = if (uiState.hasSelectedAlbums) {
                    stringResource(
                        R.string.albums_summary_selected,
                        uiState.selectedAlbumIds.size,
                        uiState.albums.size,
                        uiState.totalCount
                    )
                } else {
                    stringResource(R.string.albums_summary_none)
                }

                val summaryColor by animateColorAsState(
                    targetValue = if (uiState.hasSelectedAlbums) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        semantic.trash
                    },
                    animationSpec = SwipeMotion.shortTween(reducedMotion),
                    label = "albums_summary_color"
                )

                AnimatedContent(
                    targetState = summaryText,
                    transitionSpec = {
                        fadeIn(tween(SwipeMotion.DURATION_MICRO)) togetherWith
                            fadeOut(tween(SwipeMotion.DURATION_MICRO))
                    },
                    label = "albums_summary_text"
                ) { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = summaryColor,
                        modifier = Modifier.testTag("albums_selection_summary")
                    )
                }

                if (uiState.albums.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AlbumSelectionActionChip(
                            label = stringResource(R.string.albums_select_all),
                            enabled = !uiState.areAllAlbumsSelected,
                            testTag = "albums_select_all_button",
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectAll()
                            }
                        )
                        AlbumSelectionActionChip(
                            label = stringResource(R.string.albums_deselect_all),
                            enabled = uiState.hasSelectedAlbums,
                            testTag = "albums_deselect_all_button",
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDeselectAll()
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Dynamic album list
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    uiState.isLoading && uiState.albums.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    uiState.albums.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhotoLibrary,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.albums_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.albums_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("albums_list"),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                items = uiState.albums,
                                key = { it.bucketId }
                            ) { album ->
                                val isSelected = album.bucketId in uiState.selectedAlbumIds
                                AlbumRowItem(
                                    album = album,
                                    isSelected = isSelected,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleAlbum(album.bucketId)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Sticky bottom Start Cleaning footer
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AlbumSelectionFooter(
                uiState = uiState,
                onStartCleaning = onStartCleaning,
                onOpenSummary = onOpenSummary,
                onResetAndStartFresh = onResetAndStartFresh
            )
        }
    }
}

@Composable
private fun AlbumSelectionActionChip(
    label: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }

    val containerColor by animateColorAsState(
        targetValue = if (enabled) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        animationSpec = SwipeMotion.shortTween(reducedMotion),
        label = "chip_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (enabled) {
            MaterialTheme.colorScheme.outlineVariant
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = SwipeMotion.shortTween(reducedMotion),
        label = "chip_border"
    )
    val textColor by animateColorAsState(
        targetValue = if (enabled) {
            MaterialTheme.colorScheme.onBackground
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        },
        animationSpec = SwipeMotion.shortTween(reducedMotion),
        label = "chip_text"
    )

    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(100.dp),
        color = containerColor,
        border = BorderStroke(width = 1.dp, color = borderColor),
        modifier = Modifier
            .height(40.dp)
            .pressScale(interactionSource, enabled = enabled, pressedScale = 0.96f)
            .testTag(testTag)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = textColor
            )
        }
    }
}

@Composable
private fun AlbumRowItem(
    album: PhotoAlbum,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { SwipeImageLoaderProvider.get(context) }
    val semantic = SwipeTheme.semantic
    val reducedMotion = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }

    val containerColor by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.background
        },
        animationSpec = SwipeMotion.shortTween(reducedMotion),
        label = "album_card_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            semantic.keepBorder
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.8f)
        },
        animationSpec = SwipeMotion.shortTween(reducedMotion),
        label = "album_card_border"
    )
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 1.5.dp else 1.dp,
        animationSpec = SwipeMotion.shortTween(reducedMotion),
        label = "album_card_border_width"
    )
    val checkFillColor by animateColorAsState(
        targetValue = if (isSelected) semantic.keep else Color.Transparent,
        animationSpec = SwipeMotion.shortTween(reducedMotion),
        label = "album_check_fill"
    )
    val checkBorderColor by animateColorAsState(
        targetValue = if (isSelected) semantic.keep else MaterialTheme.colorScheme.outline,
        animationSpec = SwipeMotion.shortTween(reducedMotion),
        label = "album_check_border"
    )
    val thumbAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0.86f,
        animationSpec = SwipeMotion.shortTween(reducedMotion),
        label = "album_thumb_alpha"
    )

    val thumbRequest = remember(album.thumbnailUri, reducedMotion) {
        ImageRequest.Builder(context)
            .data(album.thumbnailUri)
            .size(Size(ALBUM_THUMB_DECODE_PX, ALBUM_THUMB_DECODE_PX))
            .scale(Scale.FILL)
            .crossfade(if (reducedMotion) 0 else SwipeMotion.DURATION_SHORT)
            .build()
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(borderWidth, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interactionSource, pressedScale = 0.985f)
            .testTag("album_item_${album.bucketId}")
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Album thumbnail with subtle focus alpha transition
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(semantic.photoBackdrop)
            ) {
                AsyncImage(
                    model = thumbRequest,
                    imageLoader = imageLoader,
                    contentDescription = album.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = thumbAlpha }
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Album title and count
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.displayName,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (album.photoCount == 1) {
                        stringResource(R.string.albums_photo_count_single)
                    } else {
                        stringResource(R.string.albums_photo_count_plural, album.photoCount)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Smooth circular checkmark indicator
            Surface(
                shape = CircleShape,
                color = checkFillColor,
                border = BorderStroke(width = 1.5.dp, color = checkBorderColor),
                modifier = Modifier.size(26.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = isSelected,
                        enter = if (reducedMotion) {
                            fadeIn(tween(80))
                        } else {
                            fadeIn(tween(SwipeMotion.DURATION_MICRO)) +
                                scaleIn(
                                    initialScale = 0.65f,
                                    animationSpec = SwipeMotion.crispSpring(reducedMotion = false)
                                )
                        },
                        exit = if (reducedMotion) {
                            fadeOut(tween(80))
                        } else {
                            fadeOut(tween(110)) + scaleOut(targetScale = 0.72f, animationSpec = tween(110))
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.albums_selected_cd),
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumSelectionFooter(
    uiState: GalleryUiState,
    onStartCleaning: () -> Unit,
    onOpenSummary: () -> Unit,
    onResetAndStartFresh: () -> Unit
) {
    val semantic = SwipeTheme.semantic
    val ctaInteraction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AnimatedVisibility(
            visible = !uiState.hasSelectedAlbums,
            enter = fadeIn(tween(SwipeMotion.DURATION_SHORT)),
            exit = fadeOut(tween(SwipeMotion.DURATION_MICRO))
        ) {
            Text(
                text = stringResource(R.string.albums_none_selected_hint),
                style = MaterialTheme.typography.bodySmall,
                color = semantic.mutedText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 10.dp)
            )
        }

        when {
            uiState.allReviewed && uiState.deletionQueue.isNotEmpty() -> {
                Button(
                    onClick = onOpenSummary,
                    interactionSource = ctaInteraction,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .pressScale(ctaInteraction, pressedScale = 0.98f)
                        .testTag("albums_start_cleaning_button")
                ) {
                    Text(
                        text = stringResource(R.string.home_review_queue_action, uiState.deletionQueue.size),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = onResetAndStartFresh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("albums_review_again_button")
                ) {
                    Text(
                        text = stringResource(R.string.home_start_fresh_button),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            uiState.allReviewed -> {
                Button(
                    onClick = onResetAndStartFresh,
                    interactionSource = ctaInteraction,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .pressScale(ctaInteraction, pressedScale = 0.98f)
                        .testTag("albums_start_cleaning_button")
                ) {
                    Text(
                        text = stringResource(R.string.home_start_fresh_button),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                    )
                }
            }

            else -> {
                val buttonLabel = when {
                    !uiState.hasSelectedAlbums || uiState.totalCount == 0 ->
                        stringResource(R.string.home_start_cleaning)
                    uiState.hasSessionProgress ->
                        stringResource(R.string.albums_resume_cleaning_count, uiState.unreviewedPhotos.size)
                    else ->
                        stringResource(R.string.albums_start_cleaning_count, uiState.totalCount)
                }

                Button(
                    onClick = onStartCleaning,
                    enabled = uiState.canStartSession,
                    interactionSource = ctaInteraction,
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
                        .pressScale(ctaInteraction, enabled = uiState.canStartSession, pressedScale = 0.98f)
                        .testTag("albums_start_cleaning_button")
                ) {
                    AnimatedContent(
                        targetState = buttonLabel,
                        transitionSpec = {
                            fadeIn(tween(SwipeMotion.DURATION_MICRO)) togetherWith
                                fadeOut(tween(SwipeMotion.DURATION_MICRO))
                        },
                        label = "albums_cta_label"
                    ) { label ->
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)
                        )
                    }
                }
            }
        }
    }
}
