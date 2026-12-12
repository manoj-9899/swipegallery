package com.manoj.swipegallery

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.manoj.swipegallery.data.LegacyDeleteResult
import com.manoj.swipegallery.data.MediaStorePhotoRepository
import com.manoj.swipegallery.data.MediaStoreQueryException
import com.manoj.swipegallery.data.PendingDeletionReadResult
import com.manoj.swipegallery.data.PendingDeletionRecord
import com.manoj.swipegallery.data.PendingDeletionStage
import com.manoj.swipegallery.data.SessionPreferencesStore
import com.manoj.swipegallery.data.TrashConsentPreparation
import com.manoj.swipegallery.data.model.DeletionOutcome
import com.manoj.swipegallery.data.model.PermissionAccessState
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.data.model.SwipeDecision
import com.manoj.swipegallery.data.model.SwipeRecord
import com.manoj.swipegallery.ui.GalleryUiState
import com.manoj.swipegallery.ui.GalleryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PendingDeletionRecoveryTest {

    private lateinit var application: Application
    private lateinit var sessionStore: SessionPreferencesStore
    private lateinit var repository: RecoveryTestRepository

    private val photo1 = PhotoItem(
        id = 101L,
        contentUri = Uri.parse("content://media/external/images/media/101"),
        displayName = "p101.jpg",
        dateTakenMillis = 4_000L,
        sizeBytes = 1_500L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )
    private val photo2 = PhotoItem(
        id = 102L,
        contentUri = Uri.parse("content://media/external/images/media/102"),
        displayName = "p102.jpg",
        dateTakenMillis = 3_000L,
        sizeBytes = 2_500L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )
    private val photo3 = PhotoItem(
        id = 103L,
        contentUri = Uri.parse("content://media/external/images/media/103"),
        displayName = "p103.jpg",
        dateTakenMillis = 2_000L,
        sizeBytes = 3_500L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        application = ApplicationProvider.getApplicationContext()
        sessionStore = SessionPreferencesStore(application)
        sessionStore.clearHistory()
        sessionStore.clearPendingDeletion()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        repository = RecoveryTestRepository(application)
    }

    @After
    fun tearDown() = runBlocking {
        sessionStore.clearHistory()
        sessionStore.clearPendingDeletion()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        Dispatchers.resetMain()
    }

    @Test
    fun `pending operation is persisted before consent request is emitted and cleared after completion`() =
        runBlocking {
            val viewModel = createLoadedViewModel(listOf(photo1, photo2))
            viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)
            viewModel.recordDecision(photo2.id, SwipeDecision.DELETE)
            awaitHistoryPersisted(
                listOf(
                    SwipeRecord(photo1.id, SwipeDecision.DELETE),
                    SwipeRecord(photo2.id, SwipeDecision.DELETE)
                )
            )

            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }

            val persistedBeforeConsent = sessionStore.readPendingDeletion()
            assertTrue(persistedBeforeConsent is PendingDeletionReadResult.Found)
            val record = (persistedBeforeConsent as PendingDeletionReadResult.Found).record
            assertEquals(listOf(photo1.id, photo2.id), record.targetIds)
            assertEquals(PendingDeletionStage.AWAITING_TRASH_CONSENT, record.stage)

            viewModel.onConsentRequestLaunched()
            repository.loadPhotosAction = { emptyList() }
            viewModel.onConsentResult(granted = true)
            awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.Success }

            assertEquals(PendingDeletionReadResult.None, sessionStore.readPendingDeletion())
        }

    @Test
    fun `pending metadata is retained when post-consent reconciliation fails`() = runBlocking {
        val viewModel = createLoadedViewModel(listOf(photo1, photo2))
        viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)

        viewModel.confirmAndStartDeletion()
        awaitState(viewModel) { it.pendingConsentRequest != null }
        viewModel.onConsentRequestLaunched()

        repository.loadPhotosAction = { throw MediaStoreQueryException("null cursor") }
        viewModel.onConsentResult(granted = true)
        val state = awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.Error }

        assertTrue((state.deletionOutcome as DeletionOutcome.Error).isReconciliationFailure)
        assertTrue(sessionStore.readPendingDeletion() is PendingDeletionReadResult.Found)
    }

    @Test
    fun `recovery after process death when all target photos still exist`() = runBlocking {
        val firstVm = createLoadedViewModel(listOf(photo1, photo2, photo3))
        firstVm.recordDecision(photo1.id, SwipeDecision.DELETE)
        firstVm.recordDecision(photo2.id, SwipeDecision.DELETE)
        awaitHistoryPersisted(
            listOf(
                SwipeRecord(photo1.id, SwipeDecision.DELETE),
                SwipeRecord(photo2.id, SwipeDecision.DELETE)
            )
        )
        firstVm.confirmAndStartDeletion()
        awaitState(firstVm) { it.pendingConsentRequest != null }

        // Simulate process death & fresh ViewModel creation
        val freshRepo = RecoveryTestRepository(application).apply {
            loadPhotosAction = { listOf(photo1, photo2, photo3) }
        }
        val recoveredVm = GalleryViewModel(application, freshRepo, sessionStore)
        recoveredVm.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        val recoveredState = awaitState(recoveredVm) { it.hasLoadedOnce && !it.isLoading }

        assertEquals(
            DeletionOutcome.Recovered(
                confirmedDeletedCount = 0,
                remainingPendingCount = 2,
                noLongerPresentCount = 0
            ),
            recoveredState.deletionOutcome
        )
        assertEquals(listOf(photo1, photo2), recoveredState.deletionQueue)
        assertNull(recoveredState.pendingConsentRequest)
        assertEquals(0, freshRepo.createTrashRequestCalls)
        assertEquals(0, freshRepo.deleteLegacyCalls)
        assertEquals(PendingDeletionReadResult.None, sessionStore.readPendingDeletion())
    }

    @Test
    fun `recovery when some target photos are missing does not count missing items as deleted by SwipeGallery`() =
        runBlocking {
            val firstVm = createLoadedViewModel(listOf(photo1, photo2, photo3))
            firstVm.recordDecision(photo1.id, SwipeDecision.DELETE)
            firstVm.recordDecision(photo2.id, SwipeDecision.DELETE)
            awaitHistoryPersisted(
                listOf(
                    SwipeRecord(photo1.id, SwipeDecision.DELETE),
                    SwipeRecord(photo2.id, SwipeDecision.DELETE)
                )
            )
            firstVm.confirmAndStartDeletion()
            awaitState(firstVm) { it.pendingConsentRequest != null }

            // Simulate process restart where photo1 is no longer in MediaStore, photo2 remains
            val freshRepo = RecoveryTestRepository(application).apply {
                loadPhotosAction = { listOf(photo2, photo3) }
            }
            val recoveredVm = GalleryViewModel(application, freshRepo, sessionStore)
            recoveredVm.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            val recoveredState = awaitState(recoveredVm) { it.hasLoadedOnce && !it.isLoading }

            assertEquals(
                DeletionOutcome.Recovered(
                    confirmedDeletedCount = 0,
                    remainingPendingCount = 1,
                    noLongerPresentCount = 1
                ),
                recoveredState.deletionOutcome
            )
            assertEquals(listOf(photo2), recoveredState.deletionQueue)
            assertEquals(listOf(SwipeRecord(photo2.id, SwipeDecision.DELETE)), sessionStore.getHistorySnapshot())
            assertNull(recoveredState.pendingConsentRequest)
            assertEquals(0, freshRepo.createTrashRequestCalls)
            assertEquals(PendingDeletionReadResult.None, sessionStore.readPendingDeletion())
        }

    @Test
    @Config(sdk = [29])
    fun `legacy batch persists confirmed deletions before consent pause and recovers accurately`() =
        runBlocking {
            val firstVm = createLoadedViewModel(listOf(photo1, photo2, photo3))
            firstVm.recordDecision(photo1.id, SwipeDecision.DELETE)
            firstVm.recordDecision(photo2.id, SwipeDecision.DELETE)
            awaitHistoryPersisted(
                listOf(
                    SwipeRecord(photo1.id, SwipeDecision.DELETE),
                    SwipeRecord(photo2.id, SwipeDecision.DELETE)
                )
            )

            repository.deleteLegacyAction = {
                LegacyDeleteResult.NeedsConsent(
                    intentSender = dummyIntentSender(),
                    targetPhotoId = photo2.id,
                    deletedIdsSoFar = setOf(photo1.id)
                )
            }
            firstVm.confirmAndStartDeletion()
            awaitState(firstVm) { it.pendingConsentRequest != null }

            val readBeforeKill = sessionStore.readPendingDeletion() as PendingDeletionReadResult.Found
            assertEquals(setOf(photo1.id), readBeforeKill.record.confirmedDeletedIds)
            assertEquals(PendingDeletionStage.LEGACY_BATCH_IN_PROGRESS, readBeforeKill.record.stage)

            // Process dies while photo2 consent dialog is shown; photo1 was confirmed deleted by SwipeGallery
            val freshRepo = RecoveryTestRepository(application).apply {
                loadPhotosAction = { listOf(photo2, photo3) }
            }
            val recoveredVm = GalleryViewModel(application, freshRepo, sessionStore)
            recoveredVm.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            val recoveredState = awaitState(recoveredVm) { it.hasLoadedOnce && !it.isLoading }

            assertEquals(
                DeletionOutcome.Recovered(
                    confirmedDeletedCount = 1,
                    remainingPendingCount = 1,
                    noLongerPresentCount = 0
                ),
                recoveredState.deletionOutcome
            )
            assertEquals(listOf(photo2), recoveredState.deletionQueue)
            assertEquals(0, freshRepo.deleteLegacyCalls)
            assertEquals(PendingDeletionReadResult.None, sessionStore.readPendingDeletion())
        }

    @Test
    fun `recovery failure when MediaStore query throws retains pending metadata for retry`() =
        runBlocking {
            sessionStore.saveHistory(listOf(SwipeRecord(photo1.id, SwipeDecision.DELETE)))
            val pending = PendingDeletionRecord(
                operationId = "op-retry-1",
                targetIds = listOf(photo1.id),
                stage = PendingDeletionStage.AWAITING_TRASH_CONSENT,
                createdAtEpochMillis = 123_456L
            )
            sessionStore.savePendingDeletion(pending)

            repository.loadPhotosAction = { throw SecurityException("Storage temporarily unavailable") }
            val recoveredVm = GalleryViewModel(application, repository, sessionStore)
            recoveredVm.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            val failedLoadState = awaitState(recoveredVm) { !it.isLoading && it.loadError }

            assertTrue(failedLoadState.loadError)
            assertEquals(PendingDeletionReadResult.Found(pending), sessionStore.readPendingDeletion())

            // Next refresh succeeds and clears pending record cleanly
            repository.loadPhotosAction = { listOf(photo1) }
            recoveredVm.refreshGallery()
            val recoveredState = awaitState(recoveredVm) { it.hasLoadedOnce && !it.isLoading }

            assertEquals(
                DeletionOutcome.Recovered(
                    confirmedDeletedCount = 0,
                    remainingPendingCount = 1,
                    noLongerPresentCount = 0
                ),
                recoveredState.deletionOutcome
            )
            assertEquals(PendingDeletionReadResult.None, sessionStore.readPendingDeletion())
        }

    @Test
    fun `malformed pending metadata is cleared safely without crashing or emitting Recovered`() =
        runBlocking {
            sessionStore.writeRawPendingDeletionForTest("corrupt|payload|without|valid|fields")
            repository.loadPhotosAction = { listOf(photo1, photo2) }

            val viewModel = GalleryViewModel(application, repository, sessionStore)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            val state = awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }

            assertEquals(DeletionOutcome.Idle, state.deletionOutcome)
            assertEquals(2, state.totalCount)
            assertEquals(PendingDeletionReadResult.None, sessionStore.readPendingDeletion())
        }

    private suspend fun createLoadedViewModel(initialPhotos: List<PhotoItem>): GalleryViewModel {
        repository.loadPhotosAction = { initialPhotos }
        val viewModel = GalleryViewModel(application, repository, sessionStore)
        viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }
        return viewModel
    }

    private suspend fun awaitState(
        viewModel: GalleryViewModel,
        predicate: (GalleryUiState) -> Boolean
    ): GalleryUiState = withTimeout(5_000) {
        viewModel.uiState.first(predicate)
    }

    private suspend fun awaitHistoryPersisted(expected: List<SwipeRecord>) {
        withTimeout(5_000) {
            sessionStore.historyFlow.first { it == expected }
        }
    }

    private fun dummyIntentSender(): IntentSender = PendingIntent.getActivity(
        application,
        0,
        Intent(),
        PendingIntent.FLAG_IMMUTABLE
    ).intentSender

    private class RecoveryTestRepository(
        private val app: Application
    ) : MediaStorePhotoRepository(app) {
        var createTrashRequestCalls = 0
        var deleteLegacyCalls = 0
        var loadPhotosAction: () -> List<PhotoItem> = { emptyList() }
        var deleteLegacyAction: suspend (List<PhotoItem>) -> LegacyDeleteResult = {
            LegacyDeleteResult.Completed(emptySet(), 0)
        }

        override suspend fun loadPhotos(): List<PhotoItem> = loadPhotosAction()

        override suspend fun prepareTrashConsentRequest(photos: List<PhotoItem>): TrashConsentPreparation {
            createTrashRequestCalls++
            val sender = PendingIntent.getActivity(
                app,
                0,
                Intent(),
                PendingIntent.FLAG_IMMUTABLE
            ).intentSender
            return TrashConsentPreparation(
                intentSender = sender,
                requestedTargets = photos,
                alreadyMissingTargets = emptyList()
            )
        }

        override suspend fun deletePhotosLegacy(photos: List<PhotoItem>): LegacyDeleteResult {
            deleteLegacyCalls++
            return deleteLegacyAction(photos)
        }
    }
}
