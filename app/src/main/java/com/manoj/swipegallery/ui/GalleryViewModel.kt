package com.manoj.swipegallery.ui

import android.app.Application
import android.os.Build
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.manoj.swipegallery.data.LegacyDeleteResult
import com.manoj.swipegallery.data.MediaStorePhotoRepository
import com.manoj.swipegallery.data.SessionPreferencesStore
import com.manoj.swipegallery.data.model.DeletionOutcome
import com.manoj.swipegallery.data.model.PermissionAccessState
import com.manoj.swipegallery.data.model.PhotoAlbum
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.data.model.SwipeDecision
import com.manoj.swipegallery.data.model.SwipeRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GalleryUiState(
    val permissionState: PermissionAccessState = PermissionAccessState.NotRequested,
    val isLoading: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val loadError: Boolean = false,
    val albums: List<PhotoAlbum> = emptyList(),
    val selectedAlbumIds: Set<String> = emptySet(),
    val libraryTotalCount: Int = 0,
    val allPhotos: List<PhotoItem> = emptyList(),
    val unreviewedPhotos: List<PhotoItem> = emptyList(),
    val deletionQueue: List<PhotoItem> = emptyList(),
    val keptCount: Int = 0,
    val reviewedCount: Int = 0,
    val totalCount: Int = 0,
    val estimatedBytesToFree: Long = 0L,
    val canUndo: Boolean = false,
    val pendingConsentRequest: IntentSenderRequest? = null,
    val deletionOutcome: DeletionOutcome = DeletionOutcome.Idle
) {
    val isTrashSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    val hasSelectedAlbums: Boolean
        get() = selectedAlbumIds.isNotEmpty()

    val areAllAlbumsSelected: Boolean
        get() = albums.isNotEmpty() && selectedAlbumIds.size == albums.size

    val canStartSession: Boolean
        get() = hasSelectedAlbums && totalCount > 0 && !isLoading

    val hasSessionProgress: Boolean
        get() = reviewedCount > 0

    val allReviewed: Boolean
        get() = hasSelectedAlbums && totalCount > 0 && unreviewedPhotos.isEmpty()

    val currentPhoto: PhotoItem?
        get() = unreviewedPhotos.firstOrNull()

    val nextPhoto: PhotoItem?
        get() = unreviewedPhotos.getOrNull(1)

    val upcomingPreviewUris: List<android.net.Uri>
        get() = unreviewedPhotos.drop(1).take(2).map { it.contentUri }
}

class GalleryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MediaStorePhotoRepository(application)
    private val sessionStore = SessionPreferencesStore(application)

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private var swipeHistory: List<SwipeRecord> = emptyList()
    private var allLoadedPhotos: List<PhotoItem> = emptyList()
    private var loadedAlbums: List<PhotoAlbum> = emptyList()
    private var selectedAlbumIds: Set<String> = emptySet()
    private var hasCustomAlbumSelection: Boolean = false

    // State held across system consent ActivityResult round-trip
    private var pendingDeletionTargets: List<PhotoItem> = emptyList()
    private var legacyAccumulatedDeletedIds: MutableSet<Long> = mutableSetOf()
    private var legacyAccumulatedFreedBytes: Long = 0L

    fun onPermissionStateUpdated(state: PermissionAccessState) {
        val previousHadAccess = _uiState.value.permissionState.hasAnyAccess
        _uiState.update { it.copy(permissionState = state) }

        if (state.hasAnyAccess) {
            if (!previousHadAccess || !_uiState.value.hasLoadedOnce) {
                refreshGallery()
            } else {
                // Re-sync in case user changed Selected Photos on Android 14+ or edited gallery externally
                refreshGallery(silent = true)
            }
        } else {
            allLoadedPhotos = emptyList()
            loadedAlbums = emptyList()
            selectedAlbumIds = emptySet()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    albums = emptyList(),
                    selectedAlbumIds = emptySet(),
                    libraryTotalCount = 0,
                    allPhotos = emptyList(),
                    unreviewedPhotos = emptyList(),
                    deletionQueue = emptyList(),
                    keptCount = 0,
                    reviewedCount = 0,
                    totalCount = 0,
                    estimatedBytesToFree = 0L,
                    canUndo = false
                )
            }
        }
    }

    fun refreshGallery(silent: Boolean = false) {
        if (!_uiState.value.permissionState.hasAnyAccess) return
        viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isLoading = true, loadError = false) }
            }
            try {
                val photos = repository.loadPhotos()
                val albums = repository.buildAlbums(photos)
                val savedHistory = sessionStore.getHistorySnapshot()
                val savedSelection = sessionStore.getAlbumSelectionSnapshot()

                val livePhotoIds = photos.mapTo(HashSet(photos.size)) { it.id }
                val reconciledHistory = savedHistory.filter { it.photoId in livePhotoIds }
                if (reconciledHistory.size != savedHistory.size) {
                    sessionStore.saveHistory(reconciledHistory)
                }

                val liveBucketIds = albums.mapTo(LinkedHashSet(albums.size)) { it.bucketId }
                hasCustomAlbumSelection = savedSelection.hasCustomSelection

                val resolvedSelection = if (!savedSelection.hasCustomSelection) {
                    liveBucketIds
                } else {
                    savedSelection.selectedBucketIds.filterTo(LinkedHashSet()) { it in liveBucketIds }
                }

                if (savedSelection.hasCustomSelection && resolvedSelection != savedSelection.selectedBucketIds) {
                    sessionStore.saveAlbumSelection(resolvedSelection, hasCustomSelection = true)
                }

                allLoadedPhotos = photos
                loadedAlbums = albums
                swipeHistory = reconciledHistory
                selectedAlbumIds = resolvedSelection
                emitDerivedState(isLoading = false, hasLoadedOnce = true, loadError = false)
            } catch (_: SecurityException) {
                _uiState.update { it.copy(isLoading = false, loadError = true) }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = true) }
            }
        }
    }

    fun toggleAlbumSelection(bucketId: String) {
        if (loadedAlbums.none { it.bucketId == bucketId }) return
        val updated = LinkedHashSet(selectedAlbumIds)
        if (!updated.add(bucketId)) {
            updated.remove(bucketId)
        }
        hasCustomAlbumSelection = true
        selectedAlbumIds = updated
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            sessionStore.saveAlbumSelection(updated, hasCustomSelection = true)
        }
    }

    fun selectAllAlbums() {
        val allIds = loadedAlbums.mapTo(LinkedHashSet(loadedAlbums.size)) { it.bucketId }
        if (selectedAlbumIds == allIds && !hasCustomAlbumSelection) return
        hasCustomAlbumSelection = false
        selectedAlbumIds = allIds
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            sessionStore.saveAlbumSelection(allIds, hasCustomSelection = false)
        }
    }

    fun deselectAllAlbums() {
        if (selectedAlbumIds.isEmpty() && hasCustomAlbumSelection) return
        hasCustomAlbumSelection = true
        selectedAlbumIds = emptySet()
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = true)
        }
    }

    fun recordDecision(photoId: Long, decision: SwipeDecision) {
        if (swipeHistory.any { it.photoId == photoId }) return
        val photo = allLoadedPhotos.firstOrNull { it.id == photoId } ?: return
        if (photo.bucketId !in selectedAlbumIds) return

        val updated = swipeHistory + SwipeRecord(photoId = photoId, decision = decision)
        swipeHistory = updated
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            sessionStore.saveHistory(updated)
        }
    }

    fun undoLastSwipe() {
        val scopedIds = currentScopedPhotoIds()
        val lastScopedIndex = swipeHistory.indexOfLast { it.photoId in scopedIds }
        if (lastScopedIndex < 0) return

        val updated = swipeHistory.toMutableList().apply { removeAt(lastScopedIndex) }
        swipeHistory = updated
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            sessionStore.saveHistory(updated)
        }
    }

    fun unmarkFromDeletion(photoId: Long) {
        val index = swipeHistory.indexOfFirst { it.photoId == photoId && it.decision == SwipeDecision.DELETE }
        if (index < 0) return

        val mutable = swipeHistory.toMutableList()
        mutable[index] = SwipeRecord(photoId = photoId, decision = SwipeDecision.KEEP)
        swipeHistory = mutable
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            sessionStore.saveHistory(mutable)
        }
    }

    fun resetSession() {
        val scopedIds = currentScopedPhotoIds()
        val updated = swipeHistory.filterNot { it.photoId in scopedIds }
        swipeHistory = updated
        emitDerivedState(clearOutcome = true)
        viewModelScope.launch {
            if (updated.isEmpty()) {
                sessionStore.clearHistory()
            } else {
                sessionStore.saveHistory(updated)
            }
        }
    }

    fun dismissDeletionBanner() {
        _uiState.update {
            if (it.deletionOutcome is DeletionOutcome.Cancelled || it.deletionOutcome is DeletionOutcome.Error) {
                it.copy(deletionOutcome = DeletionOutcome.Idle)
            } else {
                it
            }
        }
    }

    fun clearDeletionOutcome() {
        _uiState.update { it.copy(deletionOutcome = DeletionOutcome.Idle) }
    }

    /**
     * Initiates safe MediaStore Trash (API 30+) or legacy consent deletion (API 24-29)
     * strictly for photos in the active selected albums' deletion queue.
     * Must only be invoked after explicit user confirmation in the UI dialog.
     */
    fun confirmAndStartDeletion() {
        val targets = _uiState.value.deletionQueue
        if (targets.isEmpty()) return

        _uiState.update { it.copy(deletionOutcome = DeletionOutcome.InProgress) }

        viewModelScope.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val intentSender = repository.createTrashConsentRequest(targets)
                    if (intentSender == null) {
                        reconcileAfterDeletion(
                            attemptedTargets = targets,
                            movedToTrash = true
                        )
                    } else {
                        pendingDeletionTargets = targets
                        _uiState.update {
                            it.copy(
                                pendingConsentRequest = IntentSenderRequest.Builder(intentSender).build()
                            )
                        }
                    }
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(
                            deletionOutcome = DeletionOutcome.Error(
                                e.localizedMessage ?: "Unable to request Trash confirmation."
                            )
                        )
                    }
                }
            } else {
                legacyAccumulatedDeletedIds = mutableSetOf()
                legacyAccumulatedFreedBytes = 0L
                pendingDeletionTargets = targets
                runLegacyDeletionBatch(targets)
            }
        }
    }

    fun onConsentRequestLaunched() {
        _uiState.update { it.copy(pendingConsentRequest = null) }
    }

    fun onConsentResult(granted: Boolean) {
        val targets = pendingDeletionTargets
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pendingDeletionTargets = emptyList()
            if (granted) {
                viewModelScope.launch {
                    reconcileAfterDeletion(
                        attemptedTargets = targets,
                        movedToTrash = true
                    )
                }
            } else {
                _uiState.update { it.copy(deletionOutcome = DeletionOutcome.Cancelled) }
            }
        } else {
            if (granted && targets.isNotEmpty()) {
                viewModelScope.launch {
                    runLegacyDeletionBatch(targets)
                }
            } else {
                pendingDeletionTargets = emptyList()
                viewModelScope.launch {
                    if (legacyAccumulatedDeletedIds.isNotEmpty()) {
                        finalizeLegacyDeletion(failedCount = 0)
                    } else {
                        _uiState.update { it.copy(deletionOutcome = DeletionOutcome.Cancelled) }
                    }
                }
            }
        }
    }

    private suspend fun runLegacyDeletionBatch(remaining: List<PhotoItem>) {
        when (val result = repository.deletePhotosLegacy(remaining)) {
            is LegacyDeleteResult.NeedsConsent -> {
                result.deletedIdsSoFar.forEach { id ->
                    if (legacyAccumulatedDeletedIds.add(id)) {
                        legacyAccumulatedFreedBytes += remaining.firstOrNull { it.id == id }?.sizeBytes ?: 0L
                    }
                }
                val startIndex = remaining.indexOfFirst { it.id == result.targetPhotoId }.coerceAtLeast(0)
                pendingDeletionTargets = remaining.subList(startIndex, remaining.size)
                _uiState.update {
                    it.copy(
                        pendingConsentRequest = IntentSenderRequest.Builder(result.intentSender).build()
                    )
                }
            }
            is LegacyDeleteResult.Completed -> {
                result.deletedIds.forEach { id ->
                    if (legacyAccumulatedDeletedIds.add(id)) {
                        legacyAccumulatedFreedBytes += remaining.firstOrNull { it.id == id }?.sizeBytes ?: 0L
                    }
                }
                pendingDeletionTargets = emptyList()
                finalizeLegacyDeletion(failedCount = result.failedCount)
            }
        }
    }

    private suspend fun finalizeLegacyDeletion(failedCount: Int) {
        val deletedIds = legacyAccumulatedDeletedIds.toSet()
        val freedBytes = legacyAccumulatedFreedBytes
        legacyAccumulatedDeletedIds.clear()
        legacyAccumulatedFreedBytes = 0L

        if (deletedIds.isNotEmpty()) {
            val updatedHistory = swipeHistory.filterNot { it.photoId in deletedIds }
            swipeHistory = updatedHistory
            sessionStore.saveHistory(updatedHistory)
        }

        val freshPhotos = try {
            repository.loadPhotos()
        } catch (_: Exception) {
            allLoadedPhotos.filterNot { it.id in deletedIds }
        }
        reconcileInventoryAndAlbums(freshPhotos, deletedIds)

        emitDerivedState()
        _uiState.update {
            it.copy(
                deletionOutcome = if (deletedIds.isNotEmpty()) {
                    DeletionOutcome.Success(
                        deletedCount = deletedIds.size,
                        freedBytes = freedBytes,
                        movedToTrash = false
                    )
                } else {
                    DeletionOutcome.Error(
                        if (failedCount > 0) "Unable to remove selected photos." else "No photos were removed."
                    )
                }
            )
        }
    }

    private suspend fun reconcileAfterDeletion(
        attemptedTargets: List<PhotoItem>,
        movedToTrash: Boolean
    ) {
        val freshPhotos = try {
            repository.loadPhotos()
        } catch (_: Exception) {
            emptyList()
        }
        val liveIds = freshPhotos.mapTo(HashSet(freshPhotos.size)) { it.id }
        val actuallyDeleted = attemptedTargets.filter { it.id !in liveIds }
        val deletedIdSet = actuallyDeleted.mapTo(HashSet()) { it.id }

        reconcileInventoryAndAlbums(freshPhotos, deletedIdSet)
        emitDerivedState()

        val freedBytes = actuallyDeleted.sumOf { it.sizeBytes }
        _uiState.update {
            it.copy(
                deletionOutcome = if (actuallyDeleted.isNotEmpty()) {
                    DeletionOutcome.Success(
                        deletedCount = actuallyDeleted.size,
                        freedBytes = freedBytes,
                        movedToTrash = movedToTrash
                    )
                } else {
                    DeletionOutcome.Error("Photos could not be moved to Trash.")
                }
            )
        }
    }

    private suspend fun reconcileInventoryAndAlbums(
        freshPhotos: List<PhotoItem>,
        deletedIdSet: Set<Long>
    ) {
        val freshAlbums = repository.buildAlbums(freshPhotos)
        val livePhotoIds = freshPhotos.mapTo(HashSet(freshPhotos.size)) { it.id }
        val liveBucketIds = freshAlbums.mapTo(LinkedHashSet(freshAlbums.size)) { it.bucketId }

        val updatedHistory = swipeHistory.filter { it.photoId in livePhotoIds && it.photoId !in deletedIdSet }
        val updatedSelection = if (!hasCustomAlbumSelection) {
            liveBucketIds
        } else {
            selectedAlbumIds.filterTo(LinkedHashSet()) { it in liveBucketIds }
        }

        allLoadedPhotos = freshPhotos
        loadedAlbums = freshAlbums
        swipeHistory = updatedHistory
        selectedAlbumIds = updatedSelection

        sessionStore.saveHistory(updatedHistory)
        if (hasCustomAlbumSelection) {
            sessionStore.saveAlbumSelection(updatedSelection, hasCustomSelection = true)
        }
    }

    private fun currentScopedPhotoIds(): Set<Long> {
        if (selectedAlbumIds.isEmpty()) return emptySet()
        val ids = HashSet<Long>()
        for (photo in allLoadedPhotos) {
            if (photo.bucketId in selectedAlbumIds) {
                ids.add(photo.id)
            }
        }
        return ids
    }

    private fun emitDerivedState(
        isLoading: Boolean = _uiState.value.isLoading,
        hasLoadedOnce: Boolean = _uiState.value.hasLoadedOnce,
        loadError: Boolean = _uiState.value.loadError,
        clearOutcome: Boolean = false
    ) {
        val decisionMap = HashMap<Long, SwipeDecision>(swipeHistory.size)
        swipeHistory.forEach { decisionMap[it.photoId] = it.decision }

        val scopedPhotos = ArrayList<PhotoItem>()
        val seenScopedIds = HashSet<Long>()
        val unreviewed = ArrayList<PhotoItem>()
        val deletionQueue = ArrayList<PhotoItem>()
        var keptCount = 0

        if (selectedAlbumIds.isNotEmpty()) {
            for (photo in allLoadedPhotos) {
                if (photo.bucketId !in selectedAlbumIds) continue
                if (!seenScopedIds.add(photo.id)) continue

                scopedPhotos.add(photo)
                when (decisionMap[photo.id]) {
                    SwipeDecision.KEEP -> keptCount++
                    SwipeDecision.DELETE -> deletionQueue.add(photo)
                    null -> unreviewed.add(photo)
                }
            }
        }

        val estimatedBytes = deletionQueue.sumOf { it.sizeBytes }
        val reviewedCount = keptCount + deletionQueue.size
        val canUndoScoped = swipeHistory.any { it.photoId in seenScopedIds }

        _uiState.update { current ->
            current.copy(
                isLoading = isLoading,
                hasLoadedOnce = hasLoadedOnce,
                loadError = loadError,
                albums = loadedAlbums,
                selectedAlbumIds = selectedAlbumIds,
                libraryTotalCount = allLoadedPhotos.size,
                allPhotos = scopedPhotos,
                unreviewedPhotos = unreviewed,
                deletionQueue = deletionQueue,
                keptCount = keptCount,
                reviewedCount = reviewedCount,
                totalCount = scopedPhotos.size,
                estimatedBytesToFree = estimatedBytes,
                canUndo = canUndoScoped,
                deletionOutcome = if (clearOutcome) DeletionOutcome.Idle else current.deletionOutcome
            )
        }
    }
}
