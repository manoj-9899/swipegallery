package com.manoj.swipegallery

import android.app.Application
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.manoj.swipegallery.data.MediaStorePhotoRepository
import com.manoj.swipegallery.data.SavedAlbumSelection
import com.manoj.swipegallery.data.SessionPreferencesStore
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DataStoreAndPartialAccessHardeningTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var application: Application
    private lateinit var sessionStore: SessionPreferencesStore
    private lateinit var repository: HardeningTestRepository

    private val camPhoto = PhotoItem(
        id = 1L,
        contentUri = Uri.parse("content://media/external/images/media/1"),
        displayName = "cam.jpg",
        dateTakenMillis = 3_000L,
        sizeBytes = 1_000L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )
    private val scrPhoto = PhotoItem(
        id = 2L,
        contentUri = Uri.parse("content://media/external/images/media/2"),
        displayName = "scr.png",
        dateTakenMillis = 2_000L,
        sizeBytes = 2_000L,
        bucketId = "scr",
        bucketDisplayName = "Screenshots"
    )

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        application = ApplicationProvider.getApplicationContext()
        sessionStore = SessionPreferencesStore(application)
        sessionStore.clearHistory()
        sessionStore.clearPendingDeletion()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        repository = HardeningTestRepository(application)
    }

    @After
    fun tearDown() = runBlocking {
        sessionStore.clearHistory()
        sessionStore.clearPendingDeletion()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        Dispatchers.resetMain()
    }

    @Test
    fun `partial access does not prune unseen swipe history or custom album selection`() = runBlocking {
        sessionStore.saveAlbumSelection(setOf("cam", "scr"), hasCustomSelection = true)
        sessionStore.saveHistory(
            listOf(
                SwipeRecord(camPhoto.id, SwipeDecision.DELETE),
                SwipeRecord(scrPhoto.id, SwipeDecision.KEEP)
            )
        )

        repository.loadPhotosAction = { listOf(camPhoto) }
        val viewModel = GalleryViewModel(application, repository, sessionStore)
        viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedPartial)
        val partialState = awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }

        assertEquals(setOf("cam"), partialState.selectedAlbumIds)
        assertTrue(partialState.areAllAlbumsSelected)
        assertEquals(listOf(camPhoto), partialState.deletionQueue)

        assertEquals(
            listOf(
                SwipeRecord(camPhoto.id, SwipeDecision.DELETE),
                SwipeRecord(scrPhoto.id, SwipeDecision.KEEP)
            ),
            sessionStore.getHistorySnapshot()
        )
        assertEquals(
            SavedAlbumSelection(hasCustomSelection = true, selectedBucketIds = setOf("cam", "scr")),
            sessionStore.getAlbumSelectionSnapshot()
        )
    }

    @Test
    fun `temporary empty storage unavailability does not wipe persisted history or album selection`() =
        runBlocking {
            repository.loadPhotosAction = { listOf(camPhoto, scrPhoto) }
            val viewModel = GalleryViewModel(application, repository, sessionStore)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }

            viewModel.toggleAlbumSelection("scr")
            viewModel.recordDecision(camPhoto.id, SwipeDecision.DELETE)
            awaitCondition {
                sessionStore.getHistorySnapshot() == listOf(SwipeRecord(camPhoto.id, SwipeDecision.DELETE)) &&
                    sessionStore.getAlbumSelectionSnapshot() ==
                    SavedAlbumSelection(hasCustomSelection = true, selectedBucketIds = setOf("cam"))
            }

            repository.loadPhotosAction = { emptyList() }
            viewModel.refreshGallery()
            val emptyState = awaitState(viewModel) { !it.isLoading && it.libraryTotalCount == 0 }
            assertTrue(emptyState.albums.isEmpty())

            assertEquals(
                listOf(SwipeRecord(camPhoto.id, SwipeDecision.DELETE)),
                sessionStore.getHistorySnapshot()
            )
            assertEquals(
                SavedAlbumSelection(hasCustomSelection = true, selectedBucketIds = setOf("cam")),
                sessionStore.getAlbumSelectionSnapshot()
            )

            repository.loadPhotosAction = { listOf(camPhoto, scrPhoto) }
            viewModel.refreshGallery()
            val restoredState = awaitState(viewModel) { !it.isLoading && it.libraryTotalCount == 2 }
            assertEquals(setOf("cam"), restoredState.selectedAlbumIds)
            assertEquals(listOf(camPhoto), restoredState.deletionQueue)
        }

    @Test
    fun `query failure does not prune persisted history or album selection`() = runBlocking {
        repository.loadPhotosAction = { listOf(camPhoto, scrPhoto) }
        val viewModel = GalleryViewModel(application, repository, sessionStore)
        viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }

        viewModel.toggleAlbumSelection("scr")
        viewModel.recordDecision(camPhoto.id, SwipeDecision.DELETE)
        awaitCondition {
            sessionStore.getHistorySnapshot().isNotEmpty()
        }

        repository.loadPhotosAction = { throw IOException("Provider failure") }
        viewModel.refreshGallery()
        val errorState = awaitState(viewModel) { !it.isLoading && it.loadError }

        assertTrue(errorState.loadError)
        assertEquals(
            listOf(SwipeRecord(camPhoto.id, SwipeDecision.DELETE)),
            sessionStore.getHistorySnapshot()
        )
        assertEquals(
            SavedAlbumSelection(hasCustomSelection = true, selectedBucketIds = setOf("cam")),
            sessionStore.getAlbumSelectionSnapshot()
        )
    }

    @Test
    fun `corrupted DataStore preferences file recovers to empty defaults without crashing`() =
        runBlocking {
            val corruptFile = File(tempFolder.root, "corrupt_session.preferences_pb")
            corruptFile.writeBytes(byteArrayOf(0x01, 0x02, 0x03, 0x7F, -1, -2, -3))

            val dataStore = PreferenceDataStoreFactory.create(
                corruptionHandler = SessionPreferencesStore.createCorruptionHandler(),
                scope = this,
                produceFile = { corruptFile }
            )
            val store = SessionPreferencesStore(dataStore)

            assertTrue(store.getHistorySnapshot().isEmpty())
            assertEquals(
                SavedAlbumSelection(hasCustomSelection = false, selectedBucketIds = emptySet()),
                store.getAlbumSelectionSnapshot()
            )
        }

    @Test
    fun `DataStore write failure sets observable persistenceError without crashing or losing in-memory state`() =
        runBlocking {
            var failWrites = true
            val failingStore = object : SessionPreferencesStore(application) {
                override suspend fun saveHistory(records: List<SwipeRecord>) {
                    if (failWrites) throw IOException("Disk full")
                    super.saveHistory(records)
                }

                override suspend fun saveAlbumSelection(
                    selectedBucketIds: Set<String>,
                    hasCustomSelection: Boolean
                ) {
                    if (failWrites) throw IOException("Disk full")
                    super.saveAlbumSelection(selectedBucketIds, hasCustomSelection)
                }
            }

            repository.loadPhotosAction = { listOf(camPhoto, scrPhoto) }
            val viewModel = GalleryViewModel(application, repository, failingStore)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            awaitState(viewModel) { it.hasLoadedOnce && !it.isLoading }

            viewModel.recordDecision(camPhoto.id, SwipeDecision.DELETE)
            val failedWriteState = awaitState(viewModel) { it.persistenceError }

            assertTrue(failedWriteState.persistenceError)
            assertEquals(listOf(camPhoto), failedWriteState.deletionQueue)

            failWrites = false
            viewModel.recordDecision(scrPhoto.id, SwipeDecision.KEEP)
            val recoveredWriteState = awaitState(viewModel) { !it.persistenceError && it.keptCount == 1 }
            assertFalse(recoveredWriteState.persistenceError)
            assertEquals(listOf(camPhoto), recoveredWriteState.deletionQueue)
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

    private class HardeningTestRepository(app: Application) : MediaStorePhotoRepository(app) {
        var loadPhotosAction: () -> List<PhotoItem> = { emptyList() }
        override suspend fun loadPhotos(): List<PhotoItem> = loadPhotosAction()
    }
}
