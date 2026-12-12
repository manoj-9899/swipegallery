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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PartialDeletionAndCancellationTest {

    private lateinit var application: Application
    private lateinit var sessionStore: SessionPreferencesStore
    private lateinit var repository: PartialTestRepository

    private val photo1 = PhotoItem(
        id = 1L,
        contentUri = Uri.parse("content://media/external/images/media/1"),
        displayName = "p1.jpg",
        dateTakenMillis = 4_000L,
        sizeBytes = 1_024L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )
    private val photo2 = PhotoItem(
        id = 2L,
        contentUri = Uri.parse("content://media/external/images/media/2"),
        displayName = "p2.jpg",
        dateTakenMillis = 3_000L,
        sizeBytes = 2_048L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )
    private val photo3 = PhotoItem(
        id = 3L,
        contentUri = Uri.parse("content://media/external/images/media/3"),
        displayName = "p3.jpg",
        dateTakenMillis = 2_000L,
        sizeBytes = 4_096L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        application = ApplicationProvider.getApplicationContext()
        sessionStore = SessionPreferencesStore(application)
        sessionStore.clearHistory()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        repository = PartialTestRepository(application)
    }

    @After
    fun tearDown() = runBlocking {
        sessionStore.clearHistory()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        Dispatchers.resetMain()
    }

    @Test
    fun `complete deletion emits Success and empties deletion queue`() = runBlocking {
        val viewModel = createLoadedViewModel(listOf(photo1, photo2))
        viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)
        viewModel.recordDecision(photo2.id, SwipeDecision.KEEP)

        viewModel.confirmAndStartDeletion()
        awaitState(viewModel) { it.pendingConsentRequest != null }
        viewModel.onConsentRequestLaunched()

        repository.loadPhotosAction = { listOf(photo2) }
        viewModel.onConsentResult(granted = true)
        val finalState = awaitState(viewModel) { it.deletionOutcome !is DeletionOutcome.InProgress }

        assertEquals(
            DeletionOutcome.Success(
                deletedCount = 1,
                freedBytes = photo1.sizeBytes,
                movedToTrash = true
            ),
            finalState.deletionOutcome
        )
        assertTrue(finalState.deletionQueue.isEmpty())
    }

    @Test
    fun `partial deletion on API 30+ emits Partial and retains remaining queued photo`() = runBlocking {
        val viewModel = createLoadedViewModel(listOf(photo1, photo2, photo3))
        viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)
        viewModel.recordDecision(photo2.id, SwipeDecision.DELETE)
        viewModel.recordDecision(photo3.id, SwipeDecision.KEEP)

        viewModel.confirmAndStartDeletion()
        awaitState(viewModel) { it.pendingConsentRequest != null }
        viewModel.onConsentRequestLaunched()

        // Only photo1 was trashed; photo2 remains live in MediaStore
        repository.loadPhotosAction = { listOf(photo2, photo3) }
        viewModel.onConsentResult(granted = true)
        val finalState = awaitState(viewModel) { it.deletionOutcome !is DeletionOutcome.InProgress }

        assertEquals(
            DeletionOutcome.Partial(
                deletedCount = 1,
                freedBytes = photo1.sizeBytes,
                remainingCount = 1,
                movedToTrash = true
            ),
            finalState.deletionOutcome
        )
        assertEquals(listOf(photo2), finalState.deletionQueue)
        assertEquals(
            listOf(
                SwipeRecord(photo2.id, SwipeDecision.DELETE),
                SwipeRecord(photo3.id, SwipeDecision.KEEP)
            ),
            sessionStore.getHistorySnapshot()
        )
    }

    @Test
    @Config(sdk = [29])
    fun `cancellation after partial legacy deletes emits Partial with wasCancelled and preserves remaining queue`() =
        runBlocking {
            val viewModel = createLoadedViewModel(listOf(photo1, photo2, photo3))
            viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)
            viewModel.recordDecision(photo2.id, SwipeDecision.DELETE)

            // photo1 deletes automatically; photo2 requires consent
            repository.deleteLegacyAction = {
                LegacyDeleteResult.NeedsConsent(
                    intentSender = dummyIntentSender(),
                    targetPhotoId = photo2.id,
                    deletedIdsSoFar = setOf(photo1.id)
                )
            }

            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()

            // User cancels consent on photo2; MediaStore still contains photo2 and photo3
            repository.loadPhotosAction = { listOf(photo2, photo3) }
            viewModel.onConsentResult(granted = false)
            val finalState = awaitState(viewModel) { it.deletionOutcome !is DeletionOutcome.InProgress }

            assertEquals(
                DeletionOutcome.Partial(
                    deletedCount = 1,
                    freedBytes = photo1.sizeBytes,
                    remainingCount = 1,
                    movedToTrash = false,
                    wasCancelled = true
                ),
                finalState.deletionOutcome
            )
            assertEquals(listOf(photo2), finalState.deletionQueue)
        }

    @Test
    fun `cancellation without deletions reconciles external removal without counting it as SwipeGallery delete`() =
        runBlocking {
            val viewModel = createLoadedViewModel(listOf(photo1, photo2))
            viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)
            viewModel.recordDecision(photo2.id, SwipeDecision.DELETE)

            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()

            // photo1 was deleted by an external Gallery app while the consent dialog was open; user cancels
            repository.loadPhotosAction = { listOf(photo2) }
            viewModel.onConsentResult(granted = false)
            val finalState = awaitState(viewModel) { it.deletionOutcome !is DeletionOutcome.InProgress }

            assertEquals(
                DeletionOutcome.Cancelled(
                    remainingCount = 1,
                    externallyRemovedCount = 1
                ),
                finalState.deletionOutcome
            )
            assertEquals(listOf(photo2), finalState.deletionQueue)
        }

    @Test
    @Config(sdk = [29])
    fun `reconciliation failure after partial legacy deletion marks unverified items unknown and never reports Success`() =
        runBlocking {
            val viewModel = createLoadedViewModel(listOf(photo1, photo2))
            viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)
            viewModel.recordDecision(photo2.id, SwipeDecision.DELETE)

            repository.deleteLegacyAction = {
                LegacyDeleteResult.NeedsConsent(
                    intentSender = dummyIntentSender(),
                    targetPhotoId = photo2.id,
                    deletedIdsSoFar = setOf(photo1.id)
                )
            }

            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()

            // Post-delete loadPhotos fails
            repository.loadPhotosAction = { throw MediaStoreQueryException("null cursor") }
            viewModel.onConsentResult(granted = false)
            val finalState = awaitState(viewModel) { it.deletionOutcome !is DeletionOutcome.InProgress }

            assertEquals(
                DeletionOutcome.Partial(
                    deletedCount = 1,
                    freedBytes = photo1.sizeBytes,
                    remainingCount = 1,
                    unknownCount = 1,
                    movedToTrash = false,
                    wasCancelled = true,
                    reconciliationFailed = true
                ),
                finalState.deletionOutcome
            )
            assertEquals(listOf(photo2), finalState.deletionQueue)
        }

    @Test
    fun `pre-missing external photo is distinguished from SwipeGallery trashed photo`() = runBlocking {
        val viewModel = createLoadedViewModel(listOf(photo1, photo2, photo3))
        viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)
        viewModel.recordDecision(photo2.id, SwipeDecision.DELETE)

        // Before consent is created, photo1 was already removed externally; only photo2 is sent to Trash dialog
        repository.prepareTrashAction = {
            TrashConsentPreparation(
                intentSender = dummyIntentSender(),
                requestedTargets = listOf(photo2),
                alreadyMissingTargets = listOf(photo1)
            )
        }

        viewModel.confirmAndStartDeletion()
        awaitState(viewModel) { it.pendingConsentRequest != null }
        viewModel.onConsentRequestLaunched()

        // After consent, only photo3 remains
        repository.loadPhotosAction = { listOf(photo3) }
        viewModel.onConsentResult(granted = true)
        val finalState = awaitState(viewModel) { it.deletionOutcome !is DeletionOutcome.InProgress }

        assertEquals(
            DeletionOutcome.Success(
                deletedCount = 1,
                freedBytes = photo2.sizeBytes,
                movedToTrash = true,
                externallyRemovedCount = 1
            ),
            finalState.deletionOutcome
        )
        assertTrue(finalState.deletionQueue.isEmpty())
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

    private fun dummyIntentSender(): IntentSender = PendingIntent.getActivity(
        application,
        0,
        Intent(),
        PendingIntent.FLAG_IMMUTABLE
    ).intentSender

    private class PartialTestRepository(
        private val app: Application
    ) : MediaStorePhotoRepository(app) {
        var loadPhotosAction: () -> List<PhotoItem> = { emptyList() }
        var prepareTrashAction: (List<PhotoItem>) -> TrashConsentPreparation = { photos ->
            TrashConsentPreparation(
                intentSender = PendingIntent.getActivity(
                    app,
                    0,
                    Intent(),
                    PendingIntent.FLAG_IMMUTABLE
                ).intentSender,
                requestedTargets = photos,
                alreadyMissingTargets = emptyList()
            )
        }
        var deleteLegacyAction: suspend (List<PhotoItem>) -> LegacyDeleteResult = {
            LegacyDeleteResult.Completed(emptySet(), 0)
        }

        override suspend fun loadPhotos(): List<PhotoItem> = loadPhotosAction()

        override suspend fun prepareTrashConsentRequest(photos: List<PhotoItem>): TrashConsentPreparation =
            prepareTrashAction(photos)

        override suspend fun deletePhotosLegacy(photos: List<PhotoItem>): LegacyDeleteResult =
            deleteLegacyAction(photos)
    }
}
