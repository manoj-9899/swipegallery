package com.manoj.swipegallery.data.model

import android.net.Uri
import androidx.compose.runtime.Immutable

/**
 * Lightweight immutable metadata representing a local photo in Android MediaStore.
 * Never holds Bitmap references to keep memory consumption flat across large galleries.
 */
@Immutable
data class PhotoItem(
    val id: Long,
    val contentUri: Uri,
    val displayName: String,
    val dateTakenMillis: Long,
    val sizeBytes: Long,
    val bucketId: String,
    val bucketDisplayName: String
)

/**
 * Represents a dynamic photo album discovered from Android MediaStore via stable BUCKET_ID.
 */
@Immutable
data class PhotoAlbum(
    val bucketId: String,
    val displayName: String,
    val photoCount: Int,
    val thumbnailUri: Uri,
    val latestTimestampMillis: Long
)

enum class SwipeDecision {
    KEEP,
    DELETE
}

@Immutable
data class SwipeRecord(
    val photoId: Long,
    val decision: SwipeDecision
)

sealed interface PermissionAccessState {
    data object NotRequested : PermissionAccessState
    data object GrantedFull : PermissionAccessState
    data object GrantedPartial : PermissionAccessState
    data object Denied : PermissionAccessState
    data object PermanentlyDenied : PermissionAccessState

    val hasAnyAccess: Boolean
        get() = this is GrantedFull || this is GrantedPartial
}

sealed interface DeletionOutcome {
    data object Idle : DeletionOutcome
    data object InProgress : DeletionOutcome
    data class Success(
        val deletedCount: Int,
        val freedBytes: Long,
        val movedToTrash: Boolean
    ) : DeletionOutcome
    data object Cancelled : DeletionOutcome
    data class Error(val message: String) : DeletionOutcome
}
