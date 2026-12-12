package com.manoj.swipegallery.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.manoj.swipegallery.data.model.SwipeDecision
import com.manoj.swipegallery.data.model.SwipeRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.swipeSessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "swipe_gallery_session",
    corruptionHandler = SessionPreferencesStore.createCorruptionHandler()
)

data class SavedAlbumSelection(
    val hasCustomSelection: Boolean,
    val selectedBucketIds: Set<String>
)

enum class PendingDeletionStage {
    AWAITING_TRASH_CONSENT,
    LEGACY_BATCH_IN_PROGRESS
}

data class PendingDeletionRecord(
    val operationId: String,
    val targetIds: List<Long>,
    val preMissingIds: Set<Long> = emptySet(),
    val confirmedDeletedIds: Set<Long> = emptySet(),
    val confirmedFreedBytes: Long = 0L,
    val stage: PendingDeletionStage,
    val createdAtEpochMillis: Long
)

sealed interface PendingDeletionReadResult {
    data object None : PendingDeletionReadResult
    data object Malformed : PendingDeletionReadResult
    data class Found(val record: PendingDeletionRecord) : PendingDeletionReadResult
}

/**
 * Persists the user's ordered review session (kept photos, deletion queue, and undo stack)
 * and selected source album BUCKET_IDs locally in Jetpack DataStore so state survives
 * temporary app closures and process death.
 */
open class SessionPreferencesStore internal constructor(
    private val dataStore: DataStore<Preferences>
) {

    constructor(context: Context) : this(context.applicationContext.swipeSessionDataStore)

    val historyFlow: Flow<List<SwipeRecord>> = dataStore.data.map { prefs ->
        decodeHistory(prefs[KEY_SWIPE_HISTORY].orEmpty())
    }

    open suspend fun getHistorySnapshot(): List<SwipeRecord> = try {
        historyFlow.first()
    } catch (e: Exception) {
        SafeLogger.error("datastore_read_history_failed", mapOf("error" to e))
        throw e
    }

    open suspend fun getAlbumSelectionSnapshot(): SavedAlbumSelection = try {
        val prefs = dataStore.data.first()
        val hasCustom = prefs[KEY_HAS_CUSTOM_ALBUM_SELECTION] ?: false
        val bucketIds = prefs[KEY_SELECTED_ALBUM_IDS] ?: emptySet()
        SavedAlbumSelection(
            hasCustomSelection = hasCustom,
            selectedBucketIds = bucketIds
        )
    } catch (e: Exception) {
        SafeLogger.error("datastore_read_selection_failed", mapOf("error" to e))
        throw e
    }

    open suspend fun saveHistory(records: List<SwipeRecord>) {
        val encoded = encodeHistory(records)
        dataStore.edit { prefs ->
            if (encoded.isEmpty()) {
                prefs.remove(KEY_SWIPE_HISTORY)
            } else {
                prefs[KEY_SWIPE_HISTORY] = encoded
            }
        }
    }

    open suspend fun saveAlbumSelection(selectedBucketIds: Set<String>, hasCustomSelection: Boolean = true) {
        dataStore.edit { prefs ->
            prefs[KEY_HAS_CUSTOM_ALBUM_SELECTION] = hasCustomSelection
            prefs[KEY_SELECTED_ALBUM_IDS] = selectedBucketIds
        }
    }

    open suspend fun clearHistory() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SWIPE_HISTORY)
        }
    }

    open suspend fun savePendingDeletion(record: PendingDeletionRecord) {
        val encoded = encodePendingDeletion(record)
        dataStore.edit { prefs ->
            prefs[KEY_PENDING_DELETION] = encoded
        }
    }

    open suspend fun readPendingDeletion(): PendingDeletionReadResult {
        val raw = try {
            dataStore.data.first()[KEY_PENDING_DELETION]
        } catch (e: Exception) {
            SafeLogger.error("datastore_read_pending_failed", mapOf("error" to e))
            throw e
        }
        if (raw.isNullOrBlank()) return PendingDeletionReadResult.None
        val decoded = decodePendingDeletion(raw)
        return if (decoded != null) {
            PendingDeletionReadResult.Found(decoded)
        } else {
            SafeLogger.warn("pending_deletion_malformed")
            PendingDeletionReadResult.Malformed
        }
    }

    open suspend fun clearPendingDeletion() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_PENDING_DELETION)
        }
    }

    internal suspend fun writeRawPendingDeletionForTest(raw: String) {
        dataStore.edit { prefs ->
            prefs[KEY_PENDING_DELETION] = raw
        }
    }

    private fun encodeHistory(records: List<SwipeRecord>): String {
        if (records.isEmpty()) return ""
        return records.joinToString(separator = ",") { record ->
            val flag = if (record.decision == SwipeDecision.DELETE) "D" else "K"
            "${record.photoId}:$flag"
        }
    }

    private fun decodeHistory(raw: String): List<SwipeRecord> {
        if (raw.isBlank()) return emptyList()
        val seenIds = HashSet<Long>()
        val result = ArrayList<SwipeRecord>()
        raw.split(",").forEach { entry ->
            val parts = entry.split(":")
            if (parts.size == 2) {
                val id = parts[0].toLongOrNull() ?: return@forEach
                val decision = when (parts[1]) {
                    "D" -> SwipeDecision.DELETE
                    "K" -> SwipeDecision.KEEP
                    else -> return@forEach
                }
                if (seenIds.add(id)) {
                    result.add(SwipeRecord(photoId = id, decision = decision))
                }
            }
        }
        return result
    }

    private fun encodePendingDeletion(record: PendingDeletionRecord): String {
        val targets = record.targetIds.joinToString(",")
        val preMissing = record.preMissingIds.joinToString(",")
        val confirmed = record.confirmedDeletedIds.joinToString(",")
        return listOf(
            PENDING_DELETION_FORMAT_VERSION,
            record.operationId,
            record.stage.name,
            record.createdAtEpochMillis.toString(),
            record.confirmedFreedBytes.toString(),
            targets,
            preMissing,
            confirmed
        ).joinToString("|")
    }

    private fun decodePendingDeletion(raw: String): PendingDeletionRecord? {
        val parts = raw.split("|")
        if (parts.size != 8) return null
        if (parts[0] != PENDING_DELETION_FORMAT_VERSION) return null
        val operationId = parts[1].trim()
        if (operationId.isEmpty()) return null
        val stage = PendingDeletionStage.entries.firstOrNull { it.name == parts[2] } ?: return null
        val createdAt = parts[3].toLongOrNull() ?: return null
        val freedBytes = parts[4].toLongOrNull()?.takeIf { it >= 0L } ?: return null
        val targetIds = parseIdList(parts[5]) ?: return null
        if (targetIds.isEmpty()) return null
        val preMissingIds = parseIdSet(parts[6]) ?: return null
        val confirmedIds = parseIdSet(parts[7]) ?: return null
        return PendingDeletionRecord(
            operationId = operationId,
            targetIds = targetIds,
            preMissingIds = preMissingIds,
            confirmedDeletedIds = confirmedIds,
            confirmedFreedBytes = freedBytes,
            stage = stage,
            createdAtEpochMillis = createdAt
        )
    }

    private fun parseIdList(raw: String): List<Long>? {
        if (raw.isEmpty()) return emptyList()
        val result = ArrayList<Long>()
        val seen = HashSet<Long>()
        for (token in raw.split(",")) {
            val id = token.toLongOrNull() ?: return null
            if (seen.add(id)) {
                result.add(id)
            }
        }
        return result
    }

    private fun parseIdSet(raw: String): Set<Long>? {
        if (raw.isEmpty()) return emptySet()
        val result = LinkedHashSet<Long>()
        for (token in raw.split(",")) {
            val id = token.toLongOrNull() ?: return null
            result.add(id)
        }
        return result
    }

    companion object {
        internal fun createCorruptionHandler(): ReplaceFileCorruptionHandler<Preferences> =
            ReplaceFileCorruptionHandler { ex ->
                SafeLogger.error("datastore_corrupt_recovered", mapOf("error" to ex))
                emptyPreferences()
            }

        private const val PENDING_DELETION_FORMAT_VERSION = "v1"
        private val KEY_SWIPE_HISTORY = stringPreferencesKey("swipe_history_v1")
        private val KEY_SELECTED_ALBUM_IDS = stringSetPreferencesKey("selected_album_ids_v1")
        private val KEY_HAS_CUSTOM_ALBUM_SELECTION = booleanPreferencesKey("has_custom_album_selection_v1")
        private val KEY_PENDING_DELETION = stringPreferencesKey("pending_deletion_v1")
    }
}
