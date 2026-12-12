package com.example.ui

import android.app.Application
import android.os.Build
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LegacyDeleteResult
import com.example.data.MediaStorePhotoRepository
import com.example.data.SessionPreferencesStore
import com.example.data.model.DeletionOutcome
import com.example.data.model.PermissionAccessState
import com.example.data.model.PhotoItem
import com.example.data.model.SwipeDecision
import com.example.data.model.SwipeRecord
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

    val hasSessionProgress: Boolean
        get() = reviewedCount > 0

    val allReviewed: Boolean
        get() = totalCount > 0 && unreviewedPhotos.isEmpty()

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
            _uiState.update {
                it.copy(
                    isLoading = false,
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
                val savedHistory = sessionStore.getHistorySnapshot()
                val liveIds = photos.mapTo(HashSet(photos.size)) { it.id }

                val reconciledHistory = savedHistory.filter { it.photoId in liveIds }
                if (reconciledHistory.size != savedHistory.size) {
                    sessionStore.saveHistory(reconciledHistory)
                }

                allLoadedPhotos = photos
                swipeHistory = reconciledHistory
                emitDerivedState(isLoading = false, hasLoadedOnce = true, loadError = false)
            } catch (_: SecurityException) {
                _uiState.update { it.copy(isLoading = false, loadError = true) }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false, loadError = true) }
            }
        }
    }

    fun recordDecision(photoId: Long, decision: SwipeDecision) {
        if (swipeHistory.any { it.photoId == photoId }) return
        if (allLoadedPhotos.none { it.id == photoId }) return

        val updated = swipeHistory + SwipeRecord(photoId = photoId, decision = decision)
        swipeHistory = updated
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            sessionStore.saveHistory(updated)
        }
    }

    fun undoLastSwipe() {
        if (swipeHistory.isEmpty()) return
        val updated = swipeHistory.dropLast(1)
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
        swipeHistory = emptyList()
        emitDerivedState(clearOutcome = true)
        viewModelScope.launch {
            sessionStore.clearHistory()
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
     * Initiates safe MediaStore Trash (API 30+) or legacy consent deletion (API 24-29).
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
                        // Photos were already removed externally; refresh and reconcile cleanly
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
        allLoadedPhotos = freshPhotos
        val liveIds = freshPhotos.mapTo(HashSet(freshPhotos.size)) { it.id }
        swipeHistory = swipeHistory.filter { it.photoId in liveIds }
        sessionStore.saveHistory(swipeHistory)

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

        val updatedHistory = swipeHistory.filter { it.photoId in liveIds && it.photoId !in deletedIdSet }
        allLoadedPhotos = freshPhotos
        swipeHistory = updatedHistory
        sessionStore.saveHistory(updatedHistory)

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

    private fun emitDerivedState(
        isLoading: Boolean = _uiState.value.isLoading,
        hasLoadedOnce: Boolean = _uiState.value.hasLoadedOnce,
        loadError: Boolean = _uiState.value.loadError,
        clearOutcome: Boolean = false
    ) {
        val decisionMap = HashMap<Long, SwipeDecision>(swipeHistory.size)
        swipeHistory.forEach { decisionMap[it.photoId] = it.decision }

        val unreviewed = ArrayList<PhotoItem>()
        val deletionQueue = ArrayList<PhotoItem>()
        var keptCount = 0

        for (photo in allLoadedPhotos) {
            when (decisionMap[photo.id]) {
                SwipeDecision.KEEP -> keptCount++
                SwipeDecision.DELETE -> deletionQueue.add(photo)
                null -> unreviewed.add(photo)
            }
        }

        val estimatedBytes = deletionQueue.sumOf { it.sizeBytes }
        val reviewedCount = keptCount + deletionQueue.size

        _uiState.update { current ->
            current.copy(
                isLoading = isLoading,
                hasLoadedOnce = hasLoadedOnce,
                loadError = loadError,
                allPhotos = allLoadedPhotos,
                unreviewedPhotos = unreviewed,
                deletionQueue = deletionQueue,
                keptCount = keptCount,
                reviewedCount = reviewedCount,
                totalCount = allLoadedPhotos.size,
                estimatedBytesToFree = estimatedBytes,
                canUndo = swipeHistory.isNotEmpty(),
                deletionOutcome = if (clearOutcome) DeletionOutcome.Idle else current.deletionOutcome
            )
        }
    }
}
