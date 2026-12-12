package com.manoj.swipegallery.data

import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.os.Build
import android.provider.MediaStore
import com.manoj.swipegallery.R
import com.manoj.swipegallery.data.model.PhotoAlbum
import com.manoj.swipegallery.data.model.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface LegacyDeleteResult {
    data class Completed(val deletedIds: Set<Long>, val failedCount: Int) : LegacyDeleteResult
    data class NeedsConsent(
        val intentSender: IntentSender,
        val targetPhotoId: Long,
        val deletedIdsSoFar: Set<Long>
    ) : LegacyDeleteResult
}

data class TrashConsentPreparation(
    val intentSender: IntentSender?,
    val requestedTargets: List<PhotoItem>,
    val alreadyMissingTargets: List<PhotoItem>
)

/**
 * Thrown when Android MediaStore fails to provide a query cursor (distinct from an empty gallery).
 */
class MediaStoreQueryException(
    message: String,
    cause: Throwable? = null
) : IllegalStateException(message, cause)

/**
 * Repository wrapping Android MediaStore queries, dynamic album grouping via BUCKET_ID,
 * and supported consent-based Trash/Delete APIs.
 */
open class MediaStorePhotoRepository(context: Context) {

    private val appContext = context.applicationContext
    private val contentResolver: ContentResolver = appContext.contentResolver

    /**
     * Queries local device photos (strictly excluding videos, trashed, and pending items)
     * in deterministic reverse chronological order (newest first), deduplicated by MediaStore _ID.
     */
    open suspend fun loadPhotos(): List<PhotoItem> = withContext(Dispatchers.IO) {
        val photos = ArrayList<PhotoItem>()
        val seenIds = HashSet<Long>()
        val fallbackAlbumName = appContext.getString(R.string.albums_fallback_name)

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE
        )

        val mimeExcludeVideo =
            "(${MediaStore.Images.Media.MIME_TYPE} IS NULL OR ${MediaStore.Images.Media.MIME_TYPE} NOT LIKE 'video/%')"

        val selection = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                "${MediaStore.Images.Media.IS_TRASHED} = 0 AND ${MediaStore.Images.Media.IS_PENDING} = 0 AND $mimeExcludeVideo"
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> {
                "${MediaStore.Images.Media.IS_PENDING} = 0 AND $mimeExcludeVideo"
            }
            else -> mimeExcludeVideo
        }

        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC"

        val cursor = try {
            contentResolver.query(
                collection,
                projection,
                selection,
                null,
                sortOrder
            )
        } catch (e: Exception) {
            SafeLogger.error("mediastore_query_failed", mapOf("error" to e))
            throw e
        }
        if (cursor == null) {
            SafeLogger.error("mediastore_query_null_cursor")
            throw MediaStoreQueryException("MediaStore query returned a null cursor.")
        }

        cursor.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
            val dateTakenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
            val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
            val bucketIdCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                if (!seenIds.add(id)) continue

                val mimeType = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) {
                    cursor.getString(mimeCol).orEmpty()
                } else {
                    ""
                }
                if (mimeType.startsWith("video/", ignoreCase = true)) continue

                val name = if (nameCol >= 0 && !cursor.isNull(nameCol)) {
                    cursor.getString(nameCol).orEmpty()
                } else {
                    ""
                }
                val dateTaken = if (dateTakenCol >= 0 && !cursor.isNull(dateTakenCol)) {
                    cursor.getLong(dateTakenCol)
                } else {
                    0L
                }
                val dateAddedSec = if (dateAddedCol >= 0 && !cursor.isNull(dateAddedCol)) {
                    cursor.getLong(dateAddedCol)
                } else {
                    0L
                }
                val effectiveTimestamp = when {
                    dateTaken > 0L -> dateTaken
                    dateAddedSec > 0L -> dateAddedSec * 1000L
                    else -> 0L
                }
                val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) {
                    cursor.getLong(sizeCol).coerceAtLeast(0L)
                } else {
                    0L
                }

                val rawBucketId = if (bucketIdCol >= 0 && !cursor.isNull(bucketIdCol)) {
                    cursor.getString(bucketIdCol)?.trim().orEmpty()
                } else {
                    ""
                }
                val rawBucketName = if (bucketNameCol >= 0 && !cursor.isNull(bucketNameCol)) {
                    cursor.getString(bucketNameCol)?.trim().orEmpty()
                } else {
                    ""
                }

                val bucketId = rawBucketId.ifEmpty { UNKNOWN_BUCKET_ID }
                val bucketDisplayName = rawBucketName.ifEmpty { fallbackAlbumName }

                val uri = ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    id
                )

                photos.add(
                    PhotoItem(
                        id = id,
                        contentUri = uri,
                        displayName = name,
                        dateTakenMillis = effectiveTimestamp,
                        sizeBytes = size,
                        bucketId = bucketId,
                        bucketDisplayName = bucketDisplayName
                    )
                )
            }
        }

        // Enforce deterministic reverse chronological ordering across all OEM MediaStore providers.
        photos.sortWith(
            compareByDescending<PhotoItem> { it.dateTakenMillis }
                .thenByDescending { it.id }
        )
        photos
    }

    /**
     * Groups live newest-first photos into albums keyed strictly by stable BUCKET_ID.
     * Uses the newest photo in each album as its thumbnail and sorts Camera first (when present)
     * followed by largest albums descending.
     */
    fun buildAlbums(sortedPhotosNewestFirst: List<PhotoItem>): List<PhotoAlbum> {
        if (sortedPhotosNewestFirst.isEmpty()) return emptyList()

        val accumulators = LinkedHashMap<String, AlbumAccumulator>()
        for (photo in sortedPhotosNewestFirst) {
            val existing = accumulators[photo.bucketId]
            if (existing == null) {
                accumulators[photo.bucketId] = AlbumAccumulator(
                    bucketId = photo.bucketId,
                    displayName = photo.bucketDisplayName,
                    photoCount = 1,
                    thumbnailUri = photo.contentUri,
                    latestTimestampMillis = photo.dateTakenMillis
                )
            } else {
                existing.photoCount++
            }
        }

        return accumulators.values
            .map { acc ->
                PhotoAlbum(
                    bucketId = acc.bucketId,
                    displayName = acc.displayName,
                    photoCount = acc.photoCount,
                    thumbnailUri = acc.thumbnailUri,
                    latestTimestampMillis = acc.latestTimestampMillis
                )
            }
            .sortedWith(
                compareBy<PhotoAlbum> { !it.displayName.equals("Camera", ignoreCase = true) }
                    .thenByDescending { it.photoCount }
                    .thenByDescending { it.latestTimestampMillis }
                    .thenBy { it.displayName.lowercase() }
            )
    }

    /**
     * Builds an Android 11+ (API 30+) MediaStore Trash consent request for the provided photos,
     * distinguishing live URIs sent for Trash consent from items already missing in MediaStore.
     */
    open suspend fun prepareTrashConsentRequest(photos: List<PhotoItem>): TrashConsentPreparation =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || photos.isEmpty()) {
                return@withContext TrashConsentPreparation(
                    intentSender = null,
                    requestedTargets = emptyList(),
                    alreadyMissingTargets = emptyList()
                )
            }
            val presentTargets = ArrayList<PhotoItem>(photos.size)
            val missingTargets = ArrayList<PhotoItem>()
            for (photo in photos) {
                if (uriExists(photo.contentUri)) {
                    presentTargets.add(photo)
                } else {
                    missingTargets.add(photo)
                }
            }
            if (presentTargets.isEmpty()) {
                return@withContext TrashConsentPreparation(
                    intentSender = null,
                    requestedTargets = emptyList(),
                    alreadyMissingTargets = missingTargets
                )
            }
            val sender = MediaStore.createTrashRequest(
                contentResolver,
                presentTargets.map { it.contentUri },
                true
            ).intentSender
            TrashConsentPreparation(
                intentSender = sender,
                requestedTargets = presentTargets,
                alreadyMissingTargets = missingTargets
            )
        }

    /**
     * Builds an Android 11+ (API 30+) MediaStore Trash consent request for the provided photos.
     * Filters to URIs that still exist in MediaStore to prevent IllegalArgumentException.
     */
    open suspend fun createTrashConsentRequest(photos: List<PhotoItem>): IntentSender? =
        prepareTrashConsentRequest(photos).intentSender

    /**
     * Deletes photos on Android 7–10 (API 24–29) AFTER explicit in-app user confirmation.
     * On Android 10 (API 29), surfaces RecoverableSecurityException as a system consent IntentSender.
     */
    open suspend fun deletePhotosLegacy(photos: List<PhotoItem>): LegacyDeleteResult =
        withContext(Dispatchers.IO) {
            if (photos.isEmpty()) {
                return@withContext LegacyDeleteResult.Completed(deletedIds = emptySet(), failedCount = 0)
            }
            if (!PhotoPermissionHelper.hasLegacyWriteStoragePermission(appContext)) {
                SafeLogger.warn(
                    "legacy_delete_missing_write_permission",
                    mapOf("targetCount" to photos.size)
                )
                return@withContext LegacyDeleteResult.Completed(
                    deletedIds = emptySet(),
                    failedCount = photos.size
                )
            }
            val deletedIds = mutableSetOf<Long>()
            var failedCount = 0

            for (photo in photos) {
                try {
                    val rows = contentResolver.delete(photo.contentUri, null, null)
                    if (rows > 0 || !uriExists(photo.contentUri)) {
                        deletedIds.add(photo.id)
                    } else {
                        failedCount++
                    }
                } catch (securityException: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        securityException is RecoverableSecurityException
                    ) {
                        return@withContext LegacyDeleteResult.NeedsConsent(
                            intentSender = securityException.userAction.actionIntent.intentSender,
                            targetPhotoId = photo.id,
                            deletedIdsSoFar = deletedIds
                        )
                    } else {
                        SafeLogger.warn(
                            "legacy_delete_security_exception",
                            mapOf("error" to securityException)
                        )
                        failedCount++
                    }
                } catch (e: Exception) {
                    SafeLogger.error("legacy_delete_item_failed", mapOf("error" to e))
                    failedCount++
                }
            }

            LegacyDeleteResult.Completed(deletedIds = deletedIds, failedCount = failedCount)
        }

    private fun uriExists(uri: android.net.Uri): Boolean {
        return try {
            contentResolver.query(
                uri,
                arrayOf(MediaStore.Images.Media._ID),
                null,
                null,
                null
            )?.use { it.moveToFirst() } ?: false
        } catch (e: Exception) {
            SafeLogger.warn("mediastore_uri_exists_failed", mapOf("error" to e))
            false
        }
    }

    private class AlbumAccumulator(
        val bucketId: String,
        val displayName: String,
        var photoCount: Int,
        val thumbnailUri: android.net.Uri,
        val latestTimestampMillis: Long
    )

    companion object {
        private const val UNKNOWN_BUCKET_ID = "__unknown_bucket__"
    }
}
