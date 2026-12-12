package com.manoj.swipegallery

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.manoj.swipegallery.data.MediaStorePhotoRepository
import com.manoj.swipegallery.data.SavedAlbumSelection
import com.manoj.swipegallery.data.SessionPreferencesStore
import com.manoj.swipegallery.data.TrashConsentPreparation
import com.manoj.swipegallery.data.model.DeletionOutcome
import com.manoj.swipegallery.data.model.PermissionAccessState
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.data.model.SwipeDecision
import com.manoj.swipegallery.data.model.SwipeRecord
import com.manoj.swipegallery.ui.GalleryUiState
import com.manoj.swipegallery.ui.GalleryViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RefreshConcurrencyTest {

    private lateinit var application: Application
    private lateinit var sessionStore: SessionPreferencesStore
    private lateinit var repository: ConcurrentTestRepository

    private val photo1 = PhotoItem(
        id = 1L,
        contentUri = Uri.parse("content://media/external/images/media/1"),
        displayName = "p1.jpg",
        dateTakenMillis = 4_000L,
        sizeBytes = 1_000L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )
    private val photo2 = PhotoItem(
        id = 2L,
        contentUri = Uri.parse("content://media/external/images/media/2"),
        displayName = "p2.jpg",
        dateTakenMillis = 3_000L,
        sizeBytes = 2_000L,
        bucketId = "scr",
        bucketDisplayName = "Screenshots"
    )
    private val photo3 = PhotoItem(
        id = 3L,
        contentUri = Uri.parse("content://media/external/images/media/3"),
        displayName = "p3.jpg",
        dateTakenMillis = 2_000L,
        sizeBytes = 3_000L,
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
        repository = ConcurrentTestRepository(application)
    }

    @After
    fun tearDown() = runBlocking {
        sessionStore.clearHistory()
        sessionStore.clearPendingDeletion()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        Dispatchers.resetMain()
    }

    @Test
    fun `duplicate initial permission callbacks coalesce into a single MediaStore query`() =
        runBlocking {
            val gate = CompletableDeferred<List<PhotoItem>>()
            repository.loadPhotosAction = { gate.await() }

            val viewModel = GalleryViewModel(application, repository, sessionStore)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)

            assertEquals(1, repository.loadPhotosCalls)

            gate.complete(listOf(photo1, photo2))
            val state = awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }
            assertEquals(2, state.libraryTotalCount)
        }

    @Test
    fun `two overlapping refreshes completing in reverse order keep newest inventory`() =
        runBlocking {
            val firstGate = CompletableDeferred<List<PhotoItem>>()
            val secondGate = CompletableDeferred<List<PhotoItem>>()
            var callIndex = 0
            repository.loadPhotosAction = {
                callIndex++
                if (callIndex == 1) {
                    // Simulate non-cancellable I/O returning stale data late
                    try {
                        firstGate.await()
                    } catch (_: CancellationException) {
                        firstGate.getCompleted()
                    }
                } else {
                    secondGate.await()
                }
            }

            val viewModel = GalleryViewModel(application, repository, sessionStore)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            awaitState(viewModel) { it.isLoading }

            // Start second refresh while first is suspended
            viewModel.refreshGallery()
            secondGate.complete(listOf(photo3))
            val afterSecond = awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }
            assertEquals(listOf(photo3), afterSecond.allPhotos)

            // Now complete first (stale) refresh late
            firstGate.complete(listOf(photo1, photo2))
            kotlinx.coroutines.delay(50)

            assertEquals(listOf(photo3), viewModel.uiState.value.allPhotos)
            assertFalse(viewModel.uiState.value.loadError)
        }

    @Test
    fun `refresh overlapping with swipe action preserves newer swipe decision`() = runBlocking {
        repository.loadPhotosAction = { listOf(photo1, photo2) }
        val viewModel = GalleryViewModel(application, repository, sessionStore)
        viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }

        val refreshGate = CompletableDeferred<List<PhotoItem>>()
        repository.loadPhotosAction = { refreshGate.await() }
        viewModel.refreshGallery(silent = true)

        // Swipe while refresh is in flight
        viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)
        assertEquals(listOf(photo1), viewModel.uiState.value.deletionQueue)

        // Complete refresh afterward
        refreshGate.complete(listOf(photo1, photo2, photo3))
        awaitCondition { viewModel.uiState.value.libraryTotalCount == 3 }

        assertEquals(listOf(photo1), viewModel.uiState.value.deletionQueue)
        assertEquals(
            listOf(SwipeRecord(photo1.id, SwipeDecision.DELETE)),
            sessionStore.getHistorySnapshot()
        )
    }

    @Test
    fun `refresh overlapping with album selection change preserves newer selection`() = runBlocking {
        repository.loadPhotosAction = { listOf(photo1, photo2) }
        val viewModel = GalleryViewModel(application, repository, sessionStore)
        viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }

        val refreshGate = CompletableDeferred<List<PhotoItem>>()
        repository.loadPhotosAction = { refreshGate.await() }
        viewModel.refreshGallery(silent = true)

        // Deselect "scr" while refresh is in flight
        viewModel.toggleAlbumSelection("scr")
        assertEquals(setOf("cam"), viewModel.uiState.value.selectedAlbumIds)

        refreshGate.complete(listOf(photo1, photo2, photo3))
        awaitCondition { viewModel.uiState.value.libraryTotalCount == 3 }

        assertEquals(setOf("cam"), viewModel.uiState.value.selectedAlbumIds)
        assertEquals(
            SavedAlbumSelection(hasCustomSelection = true, selectedBucketIds = setOf("cam")),
            sessionStore.getAlbumSelectionSnapshot()
        )
    }

    @Test
    fun `refresh overlapping with deletion reconciliation does not restore deleted photo`() =
        runBlocking {
            repository.loadPhotosAction = { listOf(photo1, photo2) }
            val viewModel = GalleryViewModel(application, repository, sessionStore)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }

            viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)

            // Start a slow refresh carrying stale [photo1, photo2]
            val staleRefreshGate = CompletableDeferred<List<PhotoItem>>()
            repository.loadPhotosAction = { staleRefreshGate.await() }
            viewModel.refreshGallery(silent = true)

            // Start deletion while stale refresh is still pending
            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()

            repository.loadPhotosAction = { listOf(photo2) }
            viewModel.onConsentResult(granted = true)
            val afterDelete = awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.Success }

            // Even if the cancelled stale gate resolves afterward, deleted photo1 must not reappear
            staleRefreshGate.complete(listOf(photo1, photo2))
            kotlinx.coroutines.delay(50)

            assertEquals(listOf(photo2), afterDelete.allPhotos)
            assertEquals(listOf(photo2), viewModel.uiState.value.allPhotos)
            assertTrue(viewModel.uiState.value.deletionQueue.isEmpty())
        }

    @Test
    fun `ON_RESUME permission sync is skipped while deletion operation is active`() = runBlocking {
        repository.loadPhotosAction = { listOf(photo1, photo2) }
        val viewModel = GalleryViewModel(application, repository, sessionStore)
        viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }
        assertEquals(1, repository.loadPhotosCalls)

        viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)
        viewModel.confirmAndStartDeletion()
        awaitState(viewModel) { it.pendingConsentRequest != null }
        viewModel.onConsentRequestLaunched()

        // Simulate ON_RESUME firing before consent result arrives
        viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        kotlinx.coroutines.delay(30)

        assertEquals(1, repository.loadPhotosCalls)

        repository.loadPhotosAction = { listOf(photo2) }
        viewModel.onConsentResult(granted = true)
        awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.Success }
        assertEquals(2, repository.loadPhotosCalls)
    }

    @Test
    fun `cancelling older refresh does not set loadError or prematurely clear isLoading`() =
        runBlocking {
            val firstGate = CompletableDeferred<List<PhotoItem>>()
            val secondGate = CompletableDeferred<List<PhotoItem>>()
            var callCount = 0
            repository.loadPhotosAction = {
                callCount++
                if (callCount == 1) firstGate.await() else secondGate.await()
            }

            val viewModel = GalleryViewModel(application, repository, sessionStore)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            assertTrue(viewModel.uiState.value.isLoading)

            // Supersede with second refresh
            viewModel.refreshGallery()
            assertTrue(viewModel.uiState.value.isLoading)
            assertFalse(viewModel.uiState.value.loadError)

            secondGate.complete(listOf(photo1))
            val finalState = awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }
            assertFalse(finalState.loadError)
            assertEquals(listOf(photo1), finalState.allPhotos)
        }

    @Test
    fun `transient refresh failure does not wipe existing inventory or swipe history`() = runBlocking {
        repository.loadPhotosAction = { listOf(photo1, photo2) }
        val viewModel = GalleryViewModel(application, repository, sessionStore)
        viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }

        viewModel.recordDecision(photo1.id, SwipeDecision.DELETE)
        awaitCondition {
            sessionStore.getHistorySnapshot() == listOf(SwipeRecord(photo1.id, SwipeDecision.DELETE))
        }

        repository.loadPhotosAction = { throw IllegalStateException("Transient MediaStore error") }
        viewModel.refreshGallery()
        val errorState = awaitState(viewModel) { !it.isLoading && it.loadError }

        assertTrue(errorState.loadError)
        assertEquals(listOf(photo1, photo2), errorState.allPhotos)
        assertEquals(listOf(photo1), errorState.deletionQueue)
        assertEquals(
            listOf(SwipeRecord(photo1.id, SwipeDecision.DELETE)),
            sessionStore.getHistorySnapshot()
        )
    }

    private suspend fun awaitState(
        viewModel: GalleryViewModel,
        predicate: (GalleryUiState) -> Boolean
    ): GalleryUiState = withTimeout(5_000) {
        viewModel.uiState.first(predicate)
    }

    private suspend fun awaitCondition(predicate: suspend () -> Boolean) {
        withTimeout(5_000) {
            while (!predicate()) {
                kotlinx.coroutines.delay(10)
            }
        }
    }

    private class ConcurrentTestRepository(
        private val app: Application
    ) : MediaStorePhotoRepository(app) {
        var loadPhotosCalls = 0
        var loadPhotosAction: suspend () -> List<PhotoItem> = { emptyList() }

        override suspend fun loadPhotos(): List<PhotoItem> {
            loadPhotosCalls++
            return loadPhotosAction()
        }

        override suspend fun prepareTrashConsentRequest(photos: List<PhotoItem>): TrashConsentPreparation {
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
    }
}
