package com.manoj.swipegallery.ui

import android.app.Application
import android.os.Build
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.manoj.swipegallery.data.LegacyDeleteResult
import com.manoj.swipegallery.data.MediaStorePhotoRepository
import com.manoj.swipegallery.data.PendingDeletionReadResult
import com.manoj.swipegallery.data.PendingDeletionRecord
import com.manoj.swipegallery.data.PendingDeletionStage
import com.manoj.swipegallery.data.PhotoPermissionHelper
import com.manoj.swipegallery.data.SafeLogger
import com.manoj.swipegallery.data.SessionPreferencesStore
import java.util.UUID
import com.manoj.swipegallery.data.model.DeletionOutcome
import com.manoj.swipegallery.data.model.PermissionAccessState
import com.manoj.swipegallery.data.model.PhotoAlbum
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.data.model.SwipeDecision
import com.manoj.swipegallery.data.model.SwipeRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
    val persistenceError: Boolean = false,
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

class GalleryViewModel internal constructor(
    application: Application,
    private val repository: MediaStorePhotoRepository,
    private val sessionStore: SessionPreferencesStore
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        repository = MediaStorePhotoRepository(application),
        sessionStore = SessionPreferencesStore(application)
    )

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private val statePersistenceMutex = Mutex()
    private var refreshJob: Job? = null
    private var activeRefreshGeneration: Long = 0L
    private var historyMutationVersion: Long = 0L
    private var selectionMutationVersion: Long = 0L

    private var swipeHistory: List<SwipeRecord> = emptyList()
    private var allLoadedPhotos: List<PhotoItem> = emptyList()
    private var loadedAlbums: List<PhotoAlbum> = emptyList()
    private var selectedAlbumIds: Set<String> = emptySet()
    private var hasCustomAlbumSelection: Boolean = false

    // State held across system consent ActivityResult round-trip
    private var isDeletionActive: Boolean = false
    private var isAwaitingConsentResult: Boolean = false
    private var activePendingOperation: PendingDeletionRecord? = null
    private var pendingDeletionTargets: List<PhotoItem> = emptyList()
    private var pendingPreMissingIds: Set<Long> = emptySet()
    private var legacyAttemptedTargets: List<PhotoItem> = emptyList()
    private var legacyAccumulatedDeletedIds: MutableSet<Long> = mutableSetOf()
    private var legacyAccumulatedFreedBytes: Long = 0L

    fun onPermissionStateUpdated(state: PermissionAccessState) {
        val previousState = _uiState.value.permissionState
        val previousHadAccess = previousState.hasAnyAccess
        if (state != previousState) {
            SafeLogger.info(
                "permission_state_updated",
                mapOf(
                    "from" to previousState::class.simpleName,
                    "to" to state::class.simpleName,
                    "hasAccess" to state.hasAnyAccess
                )
            )
        }
        _uiState.update { it.copy(permissionState = state) }

        if (state.hasAnyAccess) {
            if (isDeletionActive ||
                isAwaitingConsentResult ||
                _uiState.value.deletionOutcome is DeletionOutcome.InProgress
            ) {
                return
            }
            if (!previousHadAccess || !_uiState.value.hasLoadedOnce) {
                if (refreshJob?.isActive == true && !_uiState.value.hasLoadedOnce) {
                    return
                }
                refreshGallery()
            } else {
                // Re-sync in case user changed Selected Photos on Android 14+ or edited gallery externally
                refreshGallery(silent = true)
            }
        } else {
            cancelActiveRefresh()
            resetDeletionRuntimeState()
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
                    canUndo = false,
                    pendingConsentRequest = null,
                    deletionOutcome = DeletionOutcome.Idle
                )
            }
        }
    }

    fun refreshGallery(silent: Boolean = false) {
        if (!_uiState.value.permissionState.hasAnyAccess) return
        refreshJob?.cancel()
        val myGeneration = ++activeRefreshGeneration
        val startHasLoadedOnce = _uiState.value.hasLoadedOnce
        val startHistoryVersion = historyMutationVersion
        val startSelectionVersion = selectionMutationVersion

        if (!silent) {
            _uiState.update { it.copy(isLoading = true, loadError = false) }
        }

        refreshJob = viewModelScope.launch {
            try {
                val photos = repository.loadPhotos()
                ensureActive()
                if (myGeneration != activeRefreshGeneration) return@launch

                val albums = repository.buildAlbums(photos)
                statePersistenceMutex.withLock {
                    ensureActive()
                    if (myGeneration != activeRefreshGeneration) return@launch

                    val livePhotoIds = photos.mapTo(HashSet(photos.size)) { it.id }
                    val liveBucketIds = albums.mapTo(LinkedHashSet(albums.size)) { it.bucketId }
                    val canPruneMissingHistory =
                        _uiState.value.permissionState is PermissionAccessState.GrantedFull &&
                            photos.isNotEmpty()

                    val useSavedHistory = !startHasLoadedOnce && historyMutationVersion == startHistoryVersion
                    val baseHistory = if (useSavedHistory) {
                        sessionStore.getHistorySnapshot()
                    } else {
                        swipeHistory
                    }

                    val pendingRead = if (!isDeletionActive) {
                        sessionStore.readPendingDeletion()
                    } else {
                        PendingDeletionReadResult.None
                    }
                    val confirmedRecoveredIds = (pendingRead as? PendingDeletionReadResult.Found)
                        ?.record
                        ?.confirmedDeletedIds
                        .orEmpty()

                    val reconciledHistory = when {
                        canPruneMissingHistory -> baseHistory.filter { it.photoId in livePhotoIds }
                        confirmedRecoveredIds.isNotEmpty() -> baseHistory.filter { it.photoId !in confirmedRecoveredIds }
                        else -> baseHistory
                    }
                    if (reconciledHistory.size != baseHistory.size) {
                        persistSafely { sessionStore.saveHistory(reconciledHistory) }
                    }

                    val useSavedSelection = !startHasLoadedOnce && selectionMutationVersion == startSelectionVersion
                    val effectiveCustomSelection: Boolean
                    val rawSelection: Set<String>
                    if (useSavedSelection) {
                        val savedSelection = sessionStore.getAlbumSelectionSnapshot()
                        effectiveCustomSelection = savedSelection.hasCustomSelection
                        rawSelection = savedSelection.selectedBucketIds
                    } else {
                        effectiveCustomSelection = hasCustomAlbumSelection
                        rawSelection = selectedAlbumIds
                    }

                    val nextSelectedAlbumIds = if (!effectiveCustomSelection) {
                        liveBucketIds
                    } else {
                        rawSelection
                    }

                    var recoveredOutcome: DeletionOutcome.Recovered? = null
                    when (pendingRead) {
                        is PendingDeletionReadResult.Malformed -> {
                            persistSafely { sessionStore.clearPendingDeletion() }
                        }
                        is PendingDeletionReadResult.Found -> {
                            val record = pendingRead.record
                            val uncertainIds = record.targetIds.filter {
                                it !in record.confirmedDeletedIds && it !in record.preMissingIds
                            }
                            val stillPresentCount = uncertainIds.count { it in livePhotoIds }
                            val noLongerPresentCount = uncertainIds.count { it !in livePhotoIds }
                            persistSafely { sessionStore.clearPendingDeletion() }
                            SafeLogger.info(
                                "pending_deletion_recovered",
                                mapOf(
                                    "stage" to record.stage.name,
                                    "confirmedCount" to record.confirmedDeletedIds.size,
                                    "remainingCount" to stillPresentCount,
                                    "missingCount" to noLongerPresentCount
                                )
                            )
                            recoveredOutcome = DeletionOutcome.Recovered(
                                confirmedDeletedCount = record.confirmedDeletedIds.size,
                                remainingPendingCount = stillPresentCount,
                                noLongerPresentCount = noLongerPresentCount
                            )
                        }
                        PendingDeletionReadResult.None -> Unit
                    }

                    allLoadedPhotos = photos
                    loadedAlbums = albums
                    swipeHistory = reconciledHistory
                    hasCustomAlbumSelection = effectiveCustomSelection
                    selectedAlbumIds = nextSelectedAlbumIds
                    emitDerivedState(
                        isLoading = false,
                        hasLoadedOnce = true,
                        loadError = false,
                        overrideOutcome = recoveredOutcome
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                SafeLogger.error(
                    "gallery_refresh_failed",
                    mapOf("silent" to silent, "error" to e)
                )
                if (myGeneration == activeRefreshGeneration) {
                    _uiState.update { it.copy(isLoading = false, loadError = true) }
                }
            } catch (e: Exception) {
                SafeLogger.error(
                    "gallery_refresh_failed",
                    mapOf("silent" to silent, "error" to e)
                )
                if (myGeneration == activeRefreshGeneration) {
                    _uiState.update { it.copy(isLoading = false, loadError = true) }
                }
            }
        }
    }

    private fun cancelActiveRefresh() {
        activeRefreshGeneration++
        refreshJob?.cancel()
        refreshJob = null
    }

    fun toggleAlbumSelection(bucketId: String) {
        if (loadedAlbums.none { it.bucketId == bucketId }) return
        val baseSelection = if (hasCustomAlbumSelection) {
            selectedAlbumIds
        } else {
            loadedAlbums.mapTo(LinkedHashSet(loadedAlbums.size)) { it.bucketId }
        }
        val updated = LinkedHashSet(baseSelection)
        if (!updated.add(bucketId)) {
            updated.remove(bucketId)
        }
        hasCustomAlbumSelection = true
        selectedAlbumIds = updated
        val targetVersion = ++selectionMutationVersion
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            statePersistenceMutex.withLock {
                if (targetVersion == selectionMutationVersion) {
                    persistSafely {
                        sessionStore.saveAlbumSelection(updated, hasCustomSelection = true)
                    }
                }
            }
        }
    }

    fun selectAllAlbums() {
        val allIds = loadedAlbums.mapTo(LinkedHashSet(loadedAlbums.size)) { it.bucketId }
        if (selectedAlbumIds == allIds && !hasCustomAlbumSelection) return
        hasCustomAlbumSelection = false
        selectedAlbumIds = allIds
        val targetVersion = ++selectionMutationVersion
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            statePersistenceMutex.withLock {
                if (targetVersion == selectionMutationVersion) {
                    persistSafely {
                        sessionStore.saveAlbumSelection(allIds, hasCustomSelection = false)
                    }
                }
            }
        }
    }

    fun deselectAllAlbums() {
        if (selectedAlbumIds.isEmpty() && hasCustomAlbumSelection) return
        hasCustomAlbumSelection = true
        selectedAlbumIds = emptySet()
        val targetVersion = ++selectionMutationVersion
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            statePersistenceMutex.withLock {
                if (targetVersion == selectionMutationVersion) {
                    persistSafely {
                        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = true)
                    }
                }
            }
        }
    }

    fun recordDecision(photoId: Long, decision: SwipeDecision) {
        if (swipeHistory.any { it.photoId == photoId }) return
        val photo = allLoadedPhotos.firstOrNull { it.id == photoId } ?: return
        if (photo.bucketId !in visibleSelectedAlbumIds()) return

        val updated = swipeHistory + SwipeRecord(photoId = photoId, decision = decision)
        swipeHistory = updated
        val targetVersion = ++historyMutationVersion
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            statePersistenceMutex.withLock {
                if (targetVersion == historyMutationVersion) {
                    persistSafely {
                        sessionStore.saveHistory(updated)
                    }
                }
            }
        }
    }

    fun undoLastSwipe() {
        val scopedIds = currentScopedPhotoIds()
        val lastScopedIndex = swipeHistory.indexOfLast { it.photoId in scopedIds }
        if (lastScopedIndex < 0) return

        val updated = swipeHistory.toMutableList().apply { removeAt(lastScopedIndex) }
        swipeHistory = updated
        val targetVersion = ++historyMutationVersion
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            statePersistenceMutex.withLock {
                if (targetVersion == historyMutationVersion) {
                    persistSafely {
                        sessionStore.saveHistory(updated)
                    }
                }
            }
        }
    }

    fun unmarkFromDeletion(photoId: Long) {
        val index = swipeHistory.indexOfFirst { it.photoId == photoId && it.decision == SwipeDecision.DELETE }
        if (index < 0) return

        val mutable = swipeHistory.toMutableList()
        mutable[index] = SwipeRecord(photoId = photoId, decision = SwipeDecision.KEEP)
        swipeHistory = mutable
        val targetVersion = ++historyMutationVersion
        emitDerivedState(clearOutcome = true)

        viewModelScope.launch {
            statePersistenceMutex.withLock {
                if (targetVersion == historyMutationVersion) {
                    persistSafely {
                        sessionStore.saveHistory(mutable)
                    }
                }
            }
        }
    }

    fun resetSession() {
        val scopedIds = currentScopedPhotoIds()
        val updated = swipeHistory.filterNot { it.photoId in scopedIds }
        swipeHistory = updated
        val targetVersion = ++historyMutationVersion
        emitDerivedState(clearOutcome = true)
        viewModelScope.launch {
            statePersistenceMutex.withLock {
                if (targetVersion == historyMutationVersion) {
                    persistSafely {
                        if (updated.isEmpty()) {
                            sessionStore.clearHistory()
                        } else {
                            sessionStore.saveHistory(updated)
                        }
                    }
                }
            }
        }
    }

    fun dismissDeletionBanner() {
        _uiState.update {
            if (it.deletionOutcome is DeletionOutcome.Cancelled ||
                it.deletionOutcome is DeletionOutcome.Error ||
                it.deletionOutcome is DeletionOutcome.Partial ||
                it.deletionOutcome is DeletionOutcome.Recovered
            ) {
                it.copy(deletionOutcome = DeletionOutcome.Idle)
            } else {
                it
            }
        }
    }

    fun clearDeletionOutcome() {
        if (isDeletionActive || _uiState.value.deletionOutcome is DeletionOutcome.InProgress) return
        _uiState.update {
            if (it.deletionOutcome is DeletionOutcome.Recovered) {
                it
            } else {
                it.copy(deletionOutcome = DeletionOutcome.Idle)
            }
        }
    }

    /**
     * Initiates safe MediaStore Trash (API 30+) or legacy consent deletion (API 24-29)
     * strictly for photos in the active selected albums' deletion queue.
     * Must only be invoked after explicit user confirmation in the UI dialog.
     */
    fun confirmAndStartDeletion() {
        if (isDeletionActive ||
            _uiState.value.deletionOutcome is DeletionOutcome.InProgress ||
            _uiState.value.pendingConsentRequest != null
        ) {
            return
        }
        val targets = _uiState.value.deletionQueue
        if (targets.isEmpty()) return

        cancelActiveRefresh()
        isDeletionActive = true
        isAwaitingConsentResult = false
        SafeLogger.info(
            "deletion_started",
            mapOf(
                "targetCount" to targets.size,
                "mode" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "trash" else "legacy"
            )
        )
        _uiState.update { it.copy(deletionOutcome = DeletionOutcome.InProgress) }

        viewModelScope.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    val prep = repository.prepareTrashConsentRequest(targets)
                    if (prep.intentSender == null) {
                        reconcilePreMissingOnly(
                            attemptedTargets = targets,
                            preMissingTargets = prep.alreadyMissingTargets
                        )
                    } else {
                        val preMissingIdSet = prep.alreadyMissingTargets.mapTo(HashSet()) { it.id }
                        val record = PendingDeletionRecord(
                            operationId = UUID.randomUUID().toString(),
                            targetIds = prep.requestedTargets.map { it.id },
                            preMissingIds = preMissingIdSet,
                            stage = PendingDeletionStage.AWAITING_TRASH_CONSENT,
                            createdAtEpochMillis = System.currentTimeMillis()
                        )
                        statePersistenceMutex.withLock {
                            sessionStore.savePendingDeletion(record)
                        }
                        activePendingOperation = record
                        pendingDeletionTargets = prep.requestedTargets
                        pendingPreMissingIds = preMissingIdSet
                        isAwaitingConsentResult = true
                        _uiState.update {
                            it.copy(
                                pendingConsentRequest = IntentSenderRequest.Builder(prep.intentSender).build()
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    resetDeletionRuntimeState()
                    throw e
                } catch (e: Exception) {
                    SafeLogger.error("deletion_start_failed", mapOf("mode" to "trash", "error" to e))
                    finishDeletionWithError(
                        message = safeUserErrorMessage(e, "Unable to request Trash confirmation."),
                        remainingCount = targets.size
                    )
                }
            } else {
                if (!PhotoPermissionHelper.hasLegacyWriteStoragePermission(getApplication())) {
                    SafeLogger.warn(
                        "deletion_blocked_missing_write_permission",
                        mapOf("targetCount" to targets.size)
                    )
                    finishDeletionWithError(
                        message = "Storage permission is required to delete photos.",
                        remainingCount = targets.size
                    )
                    return@launch
                }
                try {
                    val record = PendingDeletionRecord(
                        operationId = UUID.randomUUID().toString(),
                        targetIds = targets.map { it.id },
                        stage = PendingDeletionStage.LEGACY_BATCH_IN_PROGRESS,
                        createdAtEpochMillis = System.currentTimeMillis()
                    )
                    statePersistenceMutex.withLock {
                        sessionStore.savePendingDeletion(record)
                    }
                    activePendingOperation = record
                    legacyAttemptedTargets = targets
                    legacyAccumulatedDeletedIds = mutableSetOf()
                    legacyAccumulatedFreedBytes = 0L
                    pendingDeletionTargets = targets
                    runLegacyDeletionBatch(targets)
                } catch (e: CancellationException) {
                    resetDeletionRuntimeState()
                    throw e
                } catch (e: Exception) {
                    SafeLogger.error("deletion_start_failed", mapOf("mode" to "legacy", "error" to e))
                    finishDeletionWithError(
                        message = safeUserErrorMessage(e, "Unable to remove selected photos."),
                        remainingCount = targets.size
                    )
                }
            }
        }
    }

    fun onConsentRequestLaunched() {
        _uiState.update { it.copy(pendingConsentRequest = null) }
    }

    fun onConsentLaunchFailed(errorMessage: String? = null) {
        if (!isDeletionActive &&
            !isAwaitingConsentResult &&
            _uiState.value.deletionOutcome !is DeletionOutcome.InProgress
        ) {
            return
        }
        val message = errorMessage?.takeIf { it.isNotBlank() }
            ?: "Unable to open system confirmation dialog."
        val alreadyDeleted = legacyAccumulatedDeletedIds.toSet()
        SafeLogger.error(
            "consent_launch_failed_handled",
            mapOf("alreadyDeletedCount" to alreadyDeleted.size)
        )
        if (alreadyDeleted.isEmpty()) {
            isAwaitingConsentResult = false
            pendingDeletionTargets = emptyList()
            pendingPreMissingIds = emptySet()
            legacyAttemptedTargets = emptyList()
            viewModelScope.launch {
                try {
                    sessionStore.clearPendingDeletion()
                } catch (e: CancellationException) {
                    resetDeletionRuntimeState()
                    throw e
                } catch (_: Exception) {
                    // Best-effort clear when consent never launched
                }
                finishDeletionWithError(
                    message = message,
                    remainingCount = _uiState.value.deletionQueue.size
                )
            }
            return
        }

        val unverifiedRemaining = legacyAttemptedTargets.count { it.id !in alreadyDeleted }
        val freedBytes = legacyAccumulatedFreedBytes
        val baseRecord = activePendingOperation
        isAwaitingConsentResult = false
        pendingDeletionTargets = emptyList()
        pendingPreMissingIds = emptySet()
        legacyAttemptedTargets = emptyList()
        legacyAccumulatedDeletedIds.clear()
        legacyAccumulatedFreedBytes = 0L
        viewModelScope.launch {
            var reconcileFailed = false
            try {
                val freshPhotos = try {
                    repository.loadPhotos()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    reconcileFailed = true
                    allLoadedPhotos.filterNot { it.id in alreadyDeleted }
                }
                reconcileInventoryAndAlbums(freshPhotos, alreadyDeleted)
                emitDerivedState()
                if (!reconcileFailed) {
                    sessionStore.clearPendingDeletion()
                    activePendingOperation = null
                } else if (baseRecord != null) {
                    val updated = baseRecord.copy(
                        confirmedDeletedIds = alreadyDeleted,
                        confirmedFreedBytes = freedBytes
                    )
                    sessionStore.savePendingDeletion(updated)
                    activePendingOperation = updated
                }
            } catch (e: CancellationException) {
                isDeletionActive = false
                throw e
            } catch (_: Exception) {
                reconcileFailed = true
            } finally {
                isDeletionActive = false
            }
            val remainingQueueCount = _uiState.value.deletionQueue.size
            _uiState.update {
                it.copy(
                    pendingConsentRequest = null,
                    deletionOutcome = DeletionOutcome.Partial(
                        deletedCount = alreadyDeleted.size,
                        freedBytes = freedBytes,
                        remainingCount = remainingQueueCount,
                        unknownCount = if (reconcileFailed) unverifiedRemaining else 0,
                        movedToTrash = false,
                        reconciliationFailed = reconcileFailed
                    )
                )
            }
        }
    }

    fun onConsentResult(granted: Boolean) {
        if (!isAwaitingConsentResult) return
        isAwaitingConsentResult = false
        val targets = pendingDeletionTargets
        val preMissingIds = pendingPreMissingIds

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pendingDeletionTargets = emptyList()
            pendingPreMissingIds = emptySet()
            viewModelScope.launch {
                try {
                    if (granted) {
                        reconcileAfterDeletion(
                            attemptedTargets = targets,
                            preMissingIds = preMissingIds,
                            movedToTrash = true
                        )
                    } else {
                        reconcileAfterCancellation(
                            attemptedTargets = targets,
                            preMissingIds = preMissingIds
                        )
                    }
                } catch (e: CancellationException) {
                    resetDeletionRuntimeState()
                    throw e
                } catch (e: Exception) {
                    SafeLogger.error("consent_result_reconcile_failed", mapOf("granted" to granted, "error" to e))
                    if (granted) {
                        finishDeletionWithError(
                            message = safeUserErrorMessage(e, "Unable to verify Trash results. Please try again."),
                            remainingCount = _uiState.value.deletionQueue.size,
                            unknownCount = targets.size + preMissingIds.size,
                            isReconciliationFailure = true
                        )
                    } else {
                        resetDeletionRuntimeState()
                        _uiState.update {
                            it.copy(
                                deletionOutcome = DeletionOutcome.Cancelled(
                                    remainingCount = it.deletionQueue.size,
                                    unknownCount = targets.size + preMissingIds.size,
                                    reconciliationFailed = true
                                )
                            )
                        }
                    }
                }
            }
        } else {
            if (granted && targets.isNotEmpty()) {
                viewModelScope.launch {
                    try {
                        runLegacyDeletionBatch(targets)
                    } catch (e: CancellationException) {
                        resetDeletionRuntimeState()
                        throw e
                    } catch (e: Exception) {
                        SafeLogger.error("legacy_batch_failed", mapOf("error" to e))
                        finishDeletionWithError(
                            message = safeUserErrorMessage(e, "Unable to remove selected photos."),
                            remainingCount = _uiState.value.deletionQueue.size
                        )
                    }
                }
            } else {
                pendingDeletionTargets = emptyList()
                val attemptedAll = legacyAttemptedTargets
                viewModelScope.launch {
                    try {
                        if (legacyAccumulatedDeletedIds.isNotEmpty()) {
                            finalizeLegacyDeletion(failedCount = 0, wasCancelled = true)
                        } else {
                            legacyAttemptedTargets = emptyList()
                            reconcileAfterCancellation(
                                attemptedTargets = attemptedAll,
                                preMissingIds = emptySet()
                            )
                        }
                    } catch (e: CancellationException) {
                        resetDeletionRuntimeState()
                        throw e
                    } catch (e: Exception) {
                        SafeLogger.error("legacy_cancel_reconcile_failed", mapOf("error" to e))
                        finishDeletionWithError(
                            message = safeUserErrorMessage(e, "Unable to remove selected photos."),
                            remainingCount = _uiState.value.deletionQueue.size,
                            unknownCount = attemptedAll.size,
                            isReconciliationFailure = true
                        )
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
                activePendingOperation?.let { currentRecord ->
                    val updatedRecord = currentRecord.copy(
                        confirmedDeletedIds = legacyAccumulatedDeletedIds.toSet(),
                        confirmedFreedBytes = legacyAccumulatedFreedBytes
                    )
                    sessionStore.savePendingDeletion(updatedRecord)
                    activePendingOperation = updatedRecord
                }
                isAwaitingConsentResult = true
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
                finalizeLegacyDeletion(failedCount = result.failedCount, wasCancelled = false)
            }
        }
    }

    private suspend fun finalizeLegacyDeletion(
        failedCount: Int,
        wasCancelled: Boolean
    ) {
        val deletedIds = legacyAccumulatedDeletedIds.toSet()
        val attemptedTargets = legacyAttemptedTargets
        val freedBytes = legacyAccumulatedFreedBytes
        legacyAccumulatedDeletedIds.clear()
        legacyAccumulatedFreedBytes = 0L
        legacyAttemptedTargets = emptyList()

        if (deletedIds.isNotEmpty()) {
            val updatedHistory = swipeHistory.filterNot { it.photoId in deletedIds }
            swipeHistory = updatedHistory
            sessionStore.saveHistory(updatedHistory)
        }

        val freshPhotos = try {
            repository.loadPhotos()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLogger.error(
                "legacy_reconcile_failed",
                mapOf("confirmedDeletedCount" to deletedIds.size, "error" to e)
            )
            // Preserve unverified items and persisted pending record on query failure
            if (deletedIds.isNotEmpty()) {
                activePendingOperation?.let { currentRecord ->
                    val updatedRecord = currentRecord.copy(
                        confirmedDeletedIds = deletedIds,
                        confirmedFreedBytes = freedBytes
                    )
                    runCatching { sessionStore.savePendingDeletion(updatedRecord) }
                    activePendingOperation = updatedRecord
                }
            }
            val retainedPhotos = allLoadedPhotos.filterNot { it.id in deletedIds }
            reconcileInventoryAndAlbums(retainedPhotos, deletedIds)
            emitDerivedState()
            val remainingQueueCount = _uiState.value.deletionQueue.size
            val unknownCount = attemptedTargets.count { it.id !in deletedIds }
            isDeletionActive = false
            _uiState.update {
                it.copy(
                    deletionOutcome = if (deletedIds.isNotEmpty()) {
                        DeletionOutcome.Partial(
                            deletedCount = deletedIds.size,
                            freedBytes = freedBytes,
                            remainingCount = remainingQueueCount,
                            unknownCount = unknownCount,
                            movedToTrash = false,
                            wasCancelled = wasCancelled,
                            reconciliationFailed = true
                        )
                    } else {
                        DeletionOutcome.Error(
                            message = "Unable to verify deletion results. Please try again.",
                            remainingCount = remainingQueueCount,
                            unknownCount = unknownCount,
                            isReconciliationFailure = true
                        )
                    }
                )
            }
            return
        }

        val liveIds = freshPhotos.mapTo(HashSet(freshPhotos.size)) { it.id }
        val externallyMissingIds = attemptedTargets
            .asSequence()
            .filter { it.id !in deletedIds && it.id !in liveIds }
            .map { it.id }
            .toSet()
        val allRemovedIds = deletedIds + externallyMissingIds

        reconcileInventoryAndAlbums(freshPhotos, allRemovedIds)
        emitDerivedState()
        sessionStore.clearPendingDeletion()
        activePendingOperation = null

        val remainingQueueCount = _uiState.value.deletionQueue.size
        isDeletionActive = false
        val outcome = when {
            deletedIds.isNotEmpty() && remainingQueueCount == 0 && !wasCancelled -> {
                SafeLogger.info(
                    "deletion_completed",
                    mapOf("deletedCount" to deletedIds.size, "movedToTrash" to false)
                )
                DeletionOutcome.Success(
                    deletedCount = deletedIds.size,
                    freedBytes = freedBytes,
                    movedToTrash = false,
                    externallyRemovedCount = externallyMissingIds.size
                )
            }
            deletedIds.isNotEmpty() -> {
                SafeLogger.warn(
                    "deletion_partial",
                    mapOf(
                        "deletedCount" to deletedIds.size,
                        "remainingCount" to remainingQueueCount,
                        "wasCancelled" to wasCancelled,
                        "movedToTrash" to false
                    )
                )
                DeletionOutcome.Partial(
                    deletedCount = deletedIds.size,
                    freedBytes = freedBytes,
                    remainingCount = remainingQueueCount,
                    externallyRemovedCount = externallyMissingIds.size,
                    movedToTrash = false,
                    wasCancelled = wasCancelled
                )
            }
            wasCancelled -> {
                SafeLogger.warn(
                    "deletion_cancelled",
                    mapOf(
                        "remainingCount" to remainingQueueCount,
                        "externallyRemovedCount" to externallyMissingIds.size
                    )
                )
                DeletionOutcome.Cancelled(
                    remainingCount = remainingQueueCount,
                    externallyRemovedCount = externallyMissingIds.size
                )
            }
            else -> {
                SafeLogger.error(
                    "deletion_failed",
                    mapOf("failedCount" to failedCount, "remainingCount" to remainingQueueCount)
                )
                DeletionOutcome.Error(
                    message = if (failedCount > 0) {
                        "Unable to remove selected photos."
                    } else {
                        "No photos were removed."
                    },
                    remainingCount = remainingQueueCount,
                    externallyRemovedCount = externallyMissingIds.size
                )
            }
        }
        _uiState.update { it.copy(deletionOutcome = outcome) }
    }

    private suspend fun reconcilePreMissingOnly(
        attemptedTargets: List<PhotoItem>,
        preMissingTargets: List<PhotoItem>
    ) {
        val freshPhotos = try {
            repository.loadPhotos()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLogger.error("pre_missing_reconcile_failed", mapOf("error" to e))
            finishDeletionWithError(
                message = safeUserErrorMessage(e, "Unable to verify Trash results. Please try again."),
                remainingCount = _uiState.value.deletionQueue.size,
                unknownCount = attemptedTargets.size,
                isReconciliationFailure = true
            )
            return
        }

        val liveIds = freshPhotos.mapTo(HashSet(freshPhotos.size)) { it.id }
        val knownTargets = preMissingTargets.ifEmpty { attemptedTargets }
        val confirmedMissingIds = knownTargets.filter { it.id !in liveIds }.mapTo(HashSet()) { it.id }

        reconcileInventoryAndAlbums(freshPhotos, confirmedMissingIds)
        emitDerivedState()

        val remainingQueueCount = _uiState.value.deletionQueue.size
        isDeletionActive = false
        _uiState.update {
            it.copy(
                deletionOutcome = DeletionOutcome.Error(
                    message = if (confirmedMissingIds.isNotEmpty()) {
                        "Selected photos were already removed outside SwipeGallery."
                    } else {
                        "Photos could not be moved to Trash."
                    },
                    remainingCount = remainingQueueCount,
                    externallyRemovedCount = confirmedMissingIds.size
                )
            )
        }
    }

    private suspend fun reconcileAfterCancellation(
        attemptedTargets: List<PhotoItem>,
        preMissingIds: Set<Long>
    ) {
        val totalCheckCount = attemptedTargets.size + preMissingIds.size
        val freshPhotos = try {
            repository.loadPhotos()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLogger.error(
                "cancellation_reconcile_failed",
                mapOf("unknownCount" to totalCheckCount, "error" to e)
            )
            isDeletionActive = false
            _uiState.update {
                it.copy(
                    deletionOutcome = DeletionOutcome.Cancelled(
                        remainingCount = it.deletionQueue.size,
                        unknownCount = totalCheckCount,
                        reconciliationFailed = true
                    )
                )
            }
            return
        }

        val liveIds = freshPhotos.mapTo(HashSet(freshPhotos.size)) { it.id }
        val externallyGoneIds = (attemptedTargets.asSequence().map { it.id } + preMissingIds.asSequence())
            .filterTo(HashSet()) { it !in liveIds }

        reconcileInventoryAndAlbums(freshPhotos, externallyGoneIds)
        emitDerivedState()
        sessionStore.clearPendingDeletion()
        activePendingOperation = null

        SafeLogger.warn(
            "deletion_cancelled",
            mapOf(
                "remainingCount" to _uiState.value.deletionQueue.size,
                "externallyRemovedCount" to externallyGoneIds.size
            )
        )
        isDeletionActive = false
        _uiState.update {
            it.copy(
                deletionOutcome = DeletionOutcome.Cancelled(
                    remainingCount = it.deletionQueue.size,
                    externallyRemovedCount = externallyGoneIds.size
                )
            )
        }
    }

    private suspend fun reconcileAfterDeletion(
        attemptedTargets: List<PhotoItem>,
        preMissingIds: Set<Long> = emptySet(),
        movedToTrash: Boolean
    ) {
        val freshPhotos = try {
            repository.loadPhotos()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLogger.error(
                "deletion_reconcile_failed",
                mapOf("unknownCount" to (attemptedTargets.size + preMissingIds.size), "error" to e)
            )
            finishDeletionWithError(
                message = safeUserErrorMessage(e, "Unable to verify Trash results. Please try again."),
                remainingCount = _uiState.value.deletionQueue.size,
                unknownCount = attemptedTargets.size + preMissingIds.size,
                isReconciliationFailure = true
            )
            return
        }
        val liveIds = freshPhotos.mapTo(HashSet(freshPhotos.size)) { it.id }
        val actuallyDeleted = attemptedTargets.filter { it.id !in liveIds }
        val stillPresentRequested = attemptedTargets.filter { it.id in liveIds }
        val externallyGoneIds = preMissingIds.filterTo(HashSet()) { it !in liveIds }
        val allRemovedIds = actuallyDeleted.mapTo(HashSet()) { it.id } + externallyGoneIds

        reconcileInventoryAndAlbums(freshPhotos, allRemovedIds)
        emitDerivedState()
        sessionStore.clearPendingDeletion()
        activePendingOperation = null

        val remainingQueueCount = _uiState.value.deletionQueue.size
        val freedBytes = actuallyDeleted.sumOf { it.sizeBytes }
        isDeletionActive = false
        val outcome = when {
            actuallyDeleted.isEmpty() && stillPresentRequested.isNotEmpty() -> {
                SafeLogger.error(
                    "deletion_failed",
                    mapOf("remainingCount" to remainingQueueCount, "movedToTrash" to movedToTrash)
                )
                DeletionOutcome.Error(
                    message = "Photos could not be moved to Trash.",
                    remainingCount = remainingQueueCount,
                    externallyRemovedCount = externallyGoneIds.size
                )
            }
            actuallyDeleted.isEmpty() -> {
                SafeLogger.warn(
                    "deletion_targets_externally_removed",
                    mapOf("externallyRemovedCount" to externallyGoneIds.size)
                )
                DeletionOutcome.Error(
                    message = "Selected photos were already removed outside SwipeGallery.",
                    remainingCount = remainingQueueCount,
                    externallyRemovedCount = externallyGoneIds.size
                )
            }
            remainingQueueCount > 0 -> {
                SafeLogger.warn(
                    "deletion_partial",
                    mapOf(
                        "deletedCount" to actuallyDeleted.size,
                        "remainingCount" to remainingQueueCount,
                        "movedToTrash" to movedToTrash
                    )
                )
                DeletionOutcome.Partial(
                    deletedCount = actuallyDeleted.size,
                    freedBytes = freedBytes,
                    remainingCount = remainingQueueCount,
                    externallyRemovedCount = externallyGoneIds.size,
                    movedToTrash = movedToTrash
                )
            }
            else -> {
                SafeLogger.info(
                    "deletion_completed",
                    mapOf("deletedCount" to actuallyDeleted.size, "movedToTrash" to movedToTrash)
                )
                DeletionOutcome.Success(
                    deletedCount = actuallyDeleted.size,
                    freedBytes = freedBytes,
                    movedToTrash = movedToTrash,
                    externallyRemovedCount = externallyGoneIds.size
                )
            }
        }
        _uiState.update { it.copy(deletionOutcome = outcome) }
    }

    private fun resetDeletionRuntimeState() {
        activePendingOperation = null
        pendingDeletionTargets = emptyList()
        pendingPreMissingIds = emptySet()
        legacyAttemptedTargets = emptyList()
        legacyAccumulatedDeletedIds.clear()
        legacyAccumulatedFreedBytes = 0L
        isAwaitingConsentResult = false
        isDeletionActive = false
    }

    private fun finishDeletionWithError(
        message: String,
        remainingCount: Int = _uiState.value.deletionQueue.size,
        unknownCount: Int = 0,
        externallyRemovedCount: Int = 0,
        isReconciliationFailure: Boolean = false
    ) {
        resetDeletionRuntimeState()
        _uiState.update {
            it.copy(
                pendingConsentRequest = null,
                deletionOutcome = DeletionOutcome.Error(
                    message = message,
                    remainingCount = remainingCount,
                    unknownCount = unknownCount,
                    externallyRemovedCount = externallyRemovedCount,
                    isReconciliationFailure = isReconciliationFailure
                )
            )
        }
    }

    private fun safeUserErrorMessage(throwable: Throwable, fallback: String): String = when (throwable) {
        is SecurityException -> "Photo or storage permission is required to complete this action."
        else -> fallback
    }

    private suspend fun persistSafely(block: suspend () -> Unit) {
        try {
            block()
            if (_uiState.value.persistenceError) {
                _uiState.update { it.copy(persistenceError = false) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLogger.error("datastore_persist_failed", mapOf("error" to e))
            _uiState.update { it.copy(persistenceError = true) }
        }
    }

    private suspend fun reconcileInventoryAndAlbums(
        freshPhotos: List<PhotoItem>,
        deletedIdSet: Set<Long>
    ) {
        cancelActiveRefresh()
        val freshAlbums = repository.buildAlbums(freshPhotos)
        val livePhotoIds = freshPhotos.mapTo(HashSet(freshPhotos.size)) { it.id }
        val liveBucketIds = freshAlbums.mapTo(LinkedHashSet(freshAlbums.size)) { it.bucketId }
        val canPruneUnseen = _uiState.value.permissionState is PermissionAccessState.GrantedFull &&
            freshPhotos.isNotEmpty()

        statePersistenceMutex.withLock {
            val updatedHistory = swipeHistory.filter {
                it.photoId !in deletedIdSet && (!canPruneUnseen || it.photoId in livePhotoIds)
            }
            val updatedSelection = if (!hasCustomAlbumSelection) {
                liveBucketIds
            } else {
                selectedAlbumIds
            }

            allLoadedPhotos = freshPhotos
            loadedAlbums = freshAlbums
            swipeHistory = updatedHistory
            selectedAlbumIds = updatedSelection
            historyMutationVersion++
            selectionMutationVersion++

            persistSafely { sessionStore.saveHistory(updatedHistory) }
        }
    }

    private fun visibleSelectedAlbumIds(): Set<String> {
        val liveBucketIds = loadedAlbums.mapTo(LinkedHashSet(loadedAlbums.size)) { it.bucketId }
        return if (!hasCustomAlbumSelection) {
            liveBucketIds
        } else {
            selectedAlbumIds.filterTo(LinkedHashSet()) { it in liveBucketIds }
        }
    }

    private fun currentScopedPhotoIds(): Set<Long> {
        val visibleIds = visibleSelectedAlbumIds()
        if (visibleIds.isEmpty()) return emptySet()
        val ids = HashSet<Long>()
        for (photo in allLoadedPhotos) {
            if (photo.bucketId in visibleIds) {
                ids.add(photo.id)
            }
        }
        return ids
    }

    private fun emitDerivedState(
        isLoading: Boolean = _uiState.value.isLoading,
        hasLoadedOnce: Boolean = _uiState.value.hasLoadedOnce,
        loadError: Boolean = _uiState.value.loadError,
        clearOutcome: Boolean = false,
        overrideOutcome: DeletionOutcome? = null
    ) {
        val decisionMap = HashMap<Long, SwipeDecision>(swipeHistory.size)
        swipeHistory.forEach { decisionMap[it.photoId] = it.decision }

        val visibleSelected = visibleSelectedAlbumIds()
        val scopedPhotos = ArrayList<PhotoItem>()
        val seenScopedIds = HashSet<Long>()
        val unreviewed = ArrayList<PhotoItem>()
        val deletionQueue = ArrayList<PhotoItem>()
        var keptCount = 0

        if (visibleSelected.isNotEmpty()) {
            for (photo in allLoadedPhotos) {
                if (photo.bucketId !in visibleSelected) continue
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
                selectedAlbumIds = visibleSelected,
                libraryTotalCount = allLoadedPhotos.size,
                allPhotos = scopedPhotos,
                unreviewedPhotos = unreviewed,
                deletionQueue = deletionQueue,
                keptCount = keptCount,
                reviewedCount = reviewedCount,
                totalCount = scopedPhotos.size,
                estimatedBytesToFree = estimatedBytes,
                canUndo = canUndoScoped,
                deletionOutcome = when {
                    overrideOutcome != null -> overrideOutcome
                    clearOutcome -> DeletionOutcome.Idle
                    else -> current.deletionOutcome
                }
            )
        }
    }
}
