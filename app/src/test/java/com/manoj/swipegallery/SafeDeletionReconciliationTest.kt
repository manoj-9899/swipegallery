package com.manoj.swipegallery

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.manoj.swipegallery.data.MediaStorePhotoRepository
import com.manoj.swipegallery.data.MediaStoreQueryException
import com.manoj.swipegallery.data.SavedAlbumSelection
import com.manoj.swipegallery.data.SessionPreferencesStore
import com.manoj.swipegallery.data.TrashConsentPreparation
import com.manoj.swipegallery.data.model.DeletionOutcome
import com.manoj.swipegallery.data.model.PermissionAccessState
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.data.model.SwipeDecision
import com.manoj.swipegallery.data.model.SwipeRecord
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
class SafeDeletionReconciliationTest {

    private lateinit var application: Application
    private lateinit var sessionStore: SessionPreferencesStore
    private lateinit var repository: FakePhotoRepository

    private val photoCamDelete = PhotoItem(
        id = 101L,
        contentUri = Uri.parse("content://media/external/images/media/101"),
        displayName = "cam_delete.jpg",
        dateTakenMillis = 3_000L,
        sizeBytes = 2_048L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )
    private val photoCamKeep = PhotoItem(
        id = 102L,
        contentUri = Uri.parse("content://media/external/images/media/102"),
        displayName = "cam_keep.jpg",
        dateTakenMillis = 2_000L,
        sizeBytes = 4_096L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )
    private val photoScreenshots = PhotoItem(
        id = 201L,
        contentUri = Uri.parse("content://media/external/images/media/201"),
        displayName = "screen.png",
        dateTakenMillis = 1_000L,
        sizeBytes = 1_024L,
        bucketId = "scr",
        bucketDisplayName = "Screenshots"
    )

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        application = ApplicationProvider.getApplicationContext()
        sessionStore = SessionPreferencesStore(application)
        sessionStore.clearHistory()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        repository = FakePhotoRepository(application)
    }

    @After
    fun tearDown() = runBlocking {
        sessionStore.clearHistory()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        Dispatchers.resetMain()
    }

    @Test
    fun `reconcileAfterDeletion preserves state and emits Error when loadPhotos throws SecurityException`() =
        runBlocking {
            val viewModel = createLoadedViewModel(
                initialPhotos = listOf(photoCamDelete, photoCamKeep, photoScreenshots)
            )
            prepareCustomAlbumAndDecisions(viewModel)

            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()

            repository.loadPhotosAction = {
                throw SecurityException("Permission denied during post-delete refresh")
            }

            viewModel.onConsentResult(granted = true)
            val finalState = awaitState(viewModel) {
                it.deletionOutcome !is DeletionOutcome.InProgress
            }

            assertTrue(finalState.deletionOutcome is DeletionOutcome.Error)
            assertEquals(setOf("cam"), finalState.selectedAlbumIds)
            assertEquals(listOf(photoCamDelete), finalState.deletionQueue)
            assertEquals(1, finalState.keptCount)
            assertEquals(2, finalState.totalCount)
            assertEquals(3, finalState.libraryTotalCount)
            assertEquals(
                listOf(
                    SwipeRecord(photoCamDelete.id, SwipeDecision.DELETE),
                    SwipeRecord(photoCamKeep.id, SwipeDecision.KEEP)
                ),
                sessionStore.getHistorySnapshot()
            )
            assertEquals(
                SavedAlbumSelection(hasCustomSelection = true, selectedBucketIds = setOf("cam")),
                sessionStore.getAlbumSelectionSnapshot()
            )
        }

    @Test
    fun `reconcileAfterDeletion preserves state and emits Error when loadPhotos throws MediaStoreQueryException`() =
        runBlocking {
            val viewModel = createLoadedViewModel(
                initialPhotos = listOf(photoCamDelete, photoCamKeep, photoScreenshots)
            )
            prepareCustomAlbumAndDecisions(viewModel)

            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()

            repository.loadPhotosAction = {
                throw MediaStoreQueryException("MediaStore query returned a null cursor.")
            }

            viewModel.onConsentResult(granted = true)
            val finalState = awaitState(viewModel) {
                it.deletionOutcome !is DeletionOutcome.InProgress
            }

            assertTrue(finalState.deletionOutcome is DeletionOutcome.Error)
            assertEquals(listOf(photoCamDelete), finalState.deletionQueue)
            assertEquals(setOf("cam"), finalState.selectedAlbumIds)
            assertEquals(
                listOf(
                    SwipeRecord(photoCamDelete.id, SwipeDecision.DELETE),
                    SwipeRecord(photoCamKeep.id, SwipeDecision.KEEP)
                ),
                sessionStore.getHistorySnapshot()
            )
            assertEquals(
                SavedAlbumSelection(hasCustomSelection = true, selectedBucketIds = setOf("cam")),
                sessionStore.getAlbumSelectionSnapshot()
            )
        }

    @Test
    fun `reconcileAfterDeletion succeeds when MediaStore returns valid updated inventory`() =
        runBlocking {
            val viewModel = createLoadedViewModel(
                initialPhotos = listOf(photoCamDelete, photoCamKeep, photoScreenshots)
            )
            prepareCustomAlbumAndDecisions(viewModel)

            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()

            repository.loadPhotosAction = { listOf(photoCamKeep, photoScreenshots) }

            viewModel.onConsentResult(granted = true)
            val finalState = awaitState(viewModel) {
                it.deletionOutcome !is DeletionOutcome.InProgress
            }

            assertEquals(
                DeletionOutcome.Success(
                    deletedCount = 1,
                    freedBytes = photoCamDelete.sizeBytes,
                    movedToTrash = true
                ),
                finalState.deletionOutcome
            )
            assertTrue(finalState.deletionQueue.isEmpty())
            assertEquals(1, finalState.keptCount)
            assertEquals(1, finalState.totalCount)
            assertEquals(setOf("cam"), finalState.selectedAlbumIds)
            assertEquals(
                listOf(SwipeRecord(photoCamKeep.id, SwipeDecision.KEEP)),
                sessionStore.getHistorySnapshot()
            )
        }

    @Test
    fun `reconcileAfterDeletion succeeds when MediaStore returns legitimate empty inventory`() =
        runBlocking {
            val viewModel = createLoadedViewModel(initialPhotos = listOf(photoCamDelete))
            viewModel.recordDecision(photoCamDelete.id, SwipeDecision.DELETE)
            awaitCondition {
                sessionStore.getHistorySnapshot() == listOf(SwipeRecord(photoCamDelete.id, SwipeDecision.DELETE))
            }

            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()

            repository.loadPhotosAction = { emptyList() }

            viewModel.onConsentResult(granted = true)
            val finalState = awaitState(viewModel) {
                it.deletionOutcome !is DeletionOutcome.InProgress
            }

            assertEquals(
                DeletionOutcome.Success(
                    deletedCount = 1,
                    freedBytes = photoCamDelete.sizeBytes,
                    movedToTrash = true
                ),
                finalState.deletionOutcome
            )
            assertTrue(finalState.allPhotos.isEmpty())
            assertTrue(finalState.deletionQueue.isEmpty())
            assertTrue(sessionStore.getHistorySnapshot().isEmpty())
        }

    private suspend fun createLoadedViewModel(initialPhotos: List<PhotoItem>): GalleryViewModel {
        repository.loadPhotosAction = { initialPhotos }
        val viewModel = GalleryViewModel(application, repository, sessionStore)
        viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }
        return viewModel
    }

    private suspend fun prepareCustomAlbumAndDecisions(viewModel: GalleryViewModel) {
        viewModel.toggleAlbumSelection("scr") // Keeps only "cam" selected with custom selection = true
        viewModel.recordDecision(photoCamDelete.id, SwipeDecision.DELETE)
        viewModel.recordDecision(photoCamKeep.id, SwipeDecision.KEEP)
        awaitCondition {
            sessionStore.getAlbumSelectionSnapshot() ==
                SavedAlbumSelection(hasCustomSelection = true, selectedBucketIds = setOf("cam")) &&
                sessionStore.getHistorySnapshot() == listOf(
                SwipeRecord(photoCamDelete.id, SwipeDecision.DELETE),
                SwipeRecord(photoCamKeep.id, SwipeDecision.KEEP)
            )
        }
    }

    private suspend fun awaitState(
        viewModel: GalleryViewModel,
        predicate: (com.manoj.swipegallery.ui.GalleryUiState) -> Boolean
    ): com.manoj.swipegallery.ui.GalleryUiState = withTimeout(5_000) {
        viewModel.uiState.first(predicate)
    }

    private suspend fun awaitCondition(predicate: suspend () -> Boolean) {
        withTimeout(5_000) {
            while (!predicate()) {
                kotlinx.coroutines.delay(10)
            }
        }
    }

    private class FakePhotoRepository(
        private val app: Application
    ) : MediaStorePhotoRepository(app) {
        var loadPhotosAction: () -> List<PhotoItem> = { emptyList() }

        override suspend fun loadPhotos(): List<PhotoItem> = loadPhotosAction()

        override suspend fun prepareTrashConsentRequest(photos: List<PhotoItem>): TrashConsentPreparation {
            return TrashConsentPreparation(
                intentSender = createTrashConsentRequest(photos),
                requestedTargets = photos,
                alreadyMissingTargets = emptyList()
            )
        }

        override suspend fun createTrashConsentRequest(photos: List<PhotoItem>): IntentSender {
            return PendingIntent.getActivity(
                app,
                0,
                Intent(),
                PendingIntent.FLAG_IMMUTABLE
            ).intentSender
        }
    }
}
