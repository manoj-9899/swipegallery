package com.manoj.swipegallery

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.manoj.swipegallery.data.LegacyDeleteResult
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
class DeletionSafetyReentrancyTest {

    private lateinit var application: Application
    private lateinit var sessionStore: SessionPreferencesStore
    private lateinit var repository: ScriptedPhotoRepository

    private val photoOne = PhotoItem(
        id = 1L,
        contentUri = Uri.parse("content://media/external/images/media/1"),
        displayName = "one.jpg",
        dateTakenMillis = 3_000L,
        sizeBytes = 1_500L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )
    private val photoTwo = PhotoItem(
        id = 2L,
        contentUri = Uri.parse("content://media/external/images/media/2"),
        displayName = "two.jpg",
        dateTakenMillis = 2_000L,
        sizeBytes = 2_500L,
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
        repository = ScriptedPhotoRepository(application)
    }

    @After
    fun tearDown() = runBlocking {
        sessionStore.clearHistory()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        Dispatchers.resetMain()
    }

    @Test
    fun `second deletion attempt is rejected while first is InProgress`() = runBlocking {
        val consentGate = CompletableDeferred<IntentSender?>()
        repository.createTrashConsentAction = { consentGate.await() }

        val viewModel = createLoadedViewModel(listOf(photoOne, photoTwo))
        viewModel.recordDecision(photoOne.id, SwipeDecision.DELETE)

        viewModel.confirmAndStartDeletion()
        awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.InProgress }

        // Repeated confirmation while consent creation is still running
        viewModel.confirmAndStartDeletion()
        viewModel.confirmAndStartDeletion()

        assertEquals(1, repository.createTrashRequestCalls)

        val sender = dummyIntentSender()
        consentGate.complete(sender)
        awaitState(viewModel) { it.pendingConsentRequest != null }

        // Repeated confirmation while consent request is pending / awaiting result
        viewModel.confirmAndStartDeletion()
        viewModel.onConsentRequestLaunched()
        viewModel.confirmAndStartDeletion()

        assertEquals(1, repository.createTrashRequestCalls)

        // Duplicate consent callback should only process once
        viewModel.onConsentResult(granted = false)
        val cancelledState = awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.Cancelled }
        viewModel.onConsentResult(granted = true)
        assertEquals(DeletionOutcome.Cancelled(remainingCount = 1), cancelledState.deletionOutcome)
        assertEquals(2, repository.loadPhotosCalls)
    }

    @Test
    fun `consent launch failure transitions out of InProgress and preserves queue and selections`() =
        runBlocking {
            val viewModel = createLoadedViewModel(listOf(photoOne, photoTwo))
            viewModel.toggleAlbumSelection("scr") // keeps only "cam" selected
            viewModel.recordDecision(photoOne.id, SwipeDecision.DELETE)
            awaitCondition {
                sessionStore.getHistorySnapshot() == listOf(SwipeRecord(photoOne.id, SwipeDecision.DELETE)) &&
                    sessionStore.getAlbumSelectionSnapshot() ==
                    SavedAlbumSelection(hasCustomSelection = true, selectedBucketIds = setOf("cam"))
            }

            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()

            viewModel.onConsentLaunchFailed("No activity found to handle Trash consent.")
            val errorState = awaitState(viewModel) { it.deletionOutcome !is DeletionOutcome.InProgress }

            assertEquals(
                DeletionOutcome.Error(
                    message = "No activity found to handle Trash consent.",
                    remainingCount = 1
                ),
                errorState.deletionOutcome
            )
            assertNull(errorState.pendingConsentRequest)
            assertEquals(listOf(photoOne), errorState.deletionQueue)
            assertEquals(setOf("cam"), errorState.selectedAlbumIds)
        }

    @Test
    @Config(sdk = [29])
    fun `legacy deletion failure transitions out of InProgress and releases guard`() = runBlocking {
        repository.deleteLegacyAction = {
            throw IllegalStateException("MediaProvider crashed during legacy delete")
        }

        val viewModel = createLoadedViewModel(listOf(photoOne))
        viewModel.recordDecision(photoOne.id, SwipeDecision.DELETE)

        viewModel.confirmAndStartDeletion()
        val errorState = awaitState(viewModel) { it.deletionOutcome !is DeletionOutcome.InProgress }

        assertEquals(
            DeletionOutcome.Error(
                message = "Unable to remove selected photos.",
                remainingCount = 1
            ),
            errorState.deletionOutcome
        )
        assertEquals(1, repository.deleteLegacyCalls)
        assertEquals(listOf(photoOne), errorState.deletionQueue)

        // Guard must be released so a retry succeeds
        repository.deleteLegacyAction = {
            LegacyDeleteResult.Completed(deletedIds = setOf(photoOne.id), failedCount = 0)
        }
        repository.loadPhotosAction = { emptyList() }

        viewModel.confirmAndStartDeletion()
        val successState = awaitState(viewModel) { it.deletionOutcome !is DeletionOutcome.InProgress }

        assertEquals(2, repository.deleteLegacyCalls)
        assertEquals(
            DeletionOutcome.Success(
                deletedCount = 1,
                freedBytes = photoOne.sizeBytes,
                movedToTrash = false
            ),
            successState.deletionOutcome
        )
    }

    @Test
    fun `guard is released after cancellation, error, and success allowing subsequent deletions`() =
        runBlocking {
            val viewModel = createLoadedViewModel(listOf(photoOne, photoTwo))
            viewModel.recordDecision(photoOne.id, SwipeDecision.DELETE)

            // 1. Cancellation releases guard
            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()
            viewModel.onConsentResult(granted = false)
            awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.Cancelled }

            // 2. Consent creation failure releases guard
            repository.createTrashConsentAction = {
                throw RuntimeException("Binder error")
            }
            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.Error }

            // 3. Subsequent retry succeeds
            repository.createTrashConsentAction = { dummyIntentSender() }
            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()
            repository.loadPhotosAction = { listOf(photoTwo) }
            viewModel.onConsentResult(granted = true)

            val finalState = awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.Success }
            assertEquals(
                DeletionOutcome.Success(
                    deletedCount = 1,
                    freedBytes = photoOne.sizeBytes,
                    movedToTrash = true
                ),
                finalState.deletionOutcome
            )
            assertEquals(3, repository.createTrashRequestCalls)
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

    private suspend fun awaitCondition(predicate: suspend () -> Boolean) {
        withTimeout(5_000) {
            while (!predicate()) {
                kotlinx.coroutines.delay(10)
            }
        }
    }

    private fun dummyIntentSender(): IntentSender = PendingIntent.getActivity(
        application,
        0,
        Intent(),
        PendingIntent.FLAG_IMMUTABLE
    ).intentSender

    private class ScriptedPhotoRepository(
        private val app: Application
    ) : MediaStorePhotoRepository(app) {
        var loadPhotosCalls = 0
        var createTrashRequestCalls = 0
        var deleteLegacyCalls = 0

        var loadPhotosAction: () -> List<PhotoItem> = { emptyList() }
        var createTrashConsentAction: suspend (List<PhotoItem>) -> IntentSender? = {
            PendingIntent.getActivity(app, 0, Intent(), PendingIntent.FLAG_IMMUTABLE).intentSender
        }
        var deleteLegacyAction: suspend (List<PhotoItem>) -> LegacyDeleteResult = {
            LegacyDeleteResult.Completed(emptySet(), 0)
        }

        override suspend fun loadPhotos(): List<PhotoItem> {
            loadPhotosCalls++
            return loadPhotosAction()
        }

        override suspend fun prepareTrashConsentRequest(photos: List<PhotoItem>): TrashConsentPreparation {
            createTrashRequestCalls++
            val sender = createTrashConsentAction(photos)
            return TrashConsentPreparation(
                intentSender = sender,
                requestedTargets = if (sender != null) photos else emptyList(),
                alreadyMissingTargets = if (sender != null) emptyList() else photos
            )
        }

        override suspend fun createTrashConsentRequest(photos: List<PhotoItem>): IntentSender? {
            createTrashRequestCalls++
            return createTrashConsentAction(photos)
        }

        override suspend fun deletePhotosLegacy(photos: List<PhotoItem>): LegacyDeleteResult {
            deleteLegacyCalls++
            return deleteLegacyAction(photos)
        }
    }
}
