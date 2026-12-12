package com.manoj.swipegallery.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.manoj.swipegallery.data.model.SwipeDecision
import com.manoj.swipegallery.data.model.SwipeRecord
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.swipeSessionDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "swipe_gallery_session"
)

data class SavedAlbumSelection(
    val hasCustomSelection: Boolean,
    val selectedBucketIds: Set<String>
)

/**
 * Persists the user's ordered review session (kept photos, deletion queue, and undo stack)
 * and selected source album BUCKET_IDs locally in Jetpack DataStore so state survives
 * temporary app closures and process death.
 */
class SessionPreferencesStore(context: Context) {

    private val dataStore = context.applicationContext.swipeSessionDataStore

    val historyFlow: Flow<List<SwipeRecord>> = dataStore.data.map { prefs ->
        decodeHistory(prefs[KEY_SWIPE_HISTORY].orEmpty())
    }

    suspend fun getHistorySnapshot(): List<SwipeRecord> = historyFlow.first()

    suspend fun getAlbumSelectionSnapshot(): SavedAlbumSelection {
        val prefs = dataStore.data.first()
        val hasCustom = prefs[KEY_HAS_CUSTOM_ALBUM_SELECTION] ?: false
        val bucketIds = prefs[KEY_SELECTED_ALBUM_IDS] ?: emptySet()
        return SavedAlbumSelection(
            hasCustomSelection = hasCustom,
            selectedBucketIds = bucketIds
        )
    }

    suspend fun saveHistory(records: List<SwipeRecord>) {
        val encoded = encodeHistory(records)
        dataStore.edit { prefs ->
            if (encoded.isEmpty()) {
                prefs.remove(KEY_SWIPE_HISTORY)
            } else {
                prefs[KEY_SWIPE_HISTORY] = encoded
            }
        }
    }

    suspend fun saveAlbumSelection(selectedBucketIds: Set<String>, hasCustomSelection: Boolean = true) {
        dataStore.edit { prefs ->
            prefs[KEY_HAS_CUSTOM_ALBUM_SELECTION] = hasCustomSelection
            prefs[KEY_SELECTED_ALBUM_IDS] = selectedBucketIds
        }
    }

    suspend fun clearHistory() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SWIPE_HISTORY)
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

    companion object {
        private val KEY_SWIPE_HISTORY = stringPreferencesKey("swipe_history_v1")
        private val KEY_SELECTED_ALBUM_IDS = stringSetPreferencesKey("selected_album_ids_v1")
        private val KEY_HAS_CUSTOM_ALBUM_SELECTION = booleanPreferencesKey("has_custom_album_selection_v1")
    }
}
