package com.manoj.swipegallery

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.manoj.swipegallery.data.LegacyDeleteResult
import com.manoj.swipegallery.data.MediaStorePhotoRepository
import com.manoj.swipegallery.data.PhotoPermissionHelper
import com.manoj.swipegallery.data.SavedAlbumSelection
import com.manoj.swipegallery.data.SessionPreferencesStore
import com.manoj.swipegallery.data.model.DeletionOutcome
import com.manoj.swipegallery.data.model.PermissionAccessState
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.data.model.SwipeDecision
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
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StoragePermissionAndLegacyDeleteTest {

    private lateinit var application: Application
    private lateinit var sessionStore: SessionPreferencesStore

    private val photoOne = PhotoItem(
        id = 10L,
        contentUri = Uri.parse("content://media/external/images/media/10"),
        displayName = "legacy.jpg",
        dateTakenMillis = 2_000L,
        sizeBytes = 2_048L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )
    private val photoTwo = PhotoItem(
        id = 20L,
        contentUri = Uri.parse("content://media/external/images/media/20"),
        displayName = "other.jpg",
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
    }

    @After
    fun tearDown() = runBlocking {
        sessionStore.clearHistory()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        Dispatchers.resetMain()
    }

    @Test
    @Config(sdk = [28])
    fun `API 28 requires both READ_EXTERNAL_STORAGE and WRITE_EXTERNAL_STORAGE`() {
        assertTrue(PhotoPermissionHelper.requiresLegacyWriteStoragePermission())
        assertArrayEquals(
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ),
            PhotoPermissionHelper.requiredPermissions()
        )
    }

    @Test
    @Config(sdk = [28])
    fun `API 28 evaluateState requires WRITE_EXTERNAL_STORAGE as well as READ_EXTERNAL_STORAGE`() {
        val shadowApp = Shadows.shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)

        assertEquals(
            PermissionAccessState.PermanentlyDenied,
            PhotoPermissionHelper.evaluateState(application, activity = null, hasRequestedOnce = true)
        )
        assertFalse(PhotoPermissionHelper.hasLegacyWriteStoragePermission(application))

        shadowApp.grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE)

        assertTrue(PhotoPermissionHelper.hasLegacyWriteStoragePermission(application))
        assertEquals(
            PermissionAccessState.GrantedFull,
            PhotoPermissionHelper.evaluateState(application, activity = null, hasRequestedOnce = true)
        )
    }

    @Test
    @Config(sdk = [29])
    fun `API 29 does not request WRITE_EXTERNAL_STORAGE and grants with READ_EXTERNAL_STORAGE`() {
        assertFalse(PhotoPermissionHelper.requiresLegacyWriteStoragePermission())
        assertArrayEquals(
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            PhotoPermissionHelper.requiredPermissions()
        )

        Shadows.shadowOf(application).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
        assertTrue(PhotoPermissionHelper.hasLegacyWriteStoragePermission(application))
        assertEquals(
            PermissionAccessState.GrantedFull,
            PhotoPermissionHelper.evaluateState(application, activity = null, hasRequestedOnce = true)
        )
    }

    @Test
    @Config(sdk = [33])
    fun `API 33 requests only READ_MEDIA_IMAGES`() {
        assertFalse(PhotoPermissionHelper.requiresLegacyWriteStoragePermission())
        assertArrayEquals(
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES),
            PhotoPermissionHelper.requiredPermissions()
        )
        Shadows.shadowOf(application).grantPermissions(Manifest.permission.READ_MEDIA_IMAGES)
        assertEquals(
            PermissionAccessState.GrantedFull,
            PhotoPermissionHelper.evaluateState(application, activity = null, hasRequestedOnce = true)
        )
    }

    @Test
    @Config(sdk = [36])
    fun `API 36 supports partial and full access without WRITE_EXTERNAL_STORAGE`() {
        assertFalse(PhotoPermissionHelper.requiresLegacyWriteStoragePermission())
        assertArrayEquals(
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            ),
            PhotoPermissionHelper.requiredPermissions()
        )

        val shadowApp = Shadows.shadowOf(application)
        shadowApp.grantPermissions(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        assertEquals(
            PermissionAccessState.GrantedPartial,
            PhotoPermissionHelper.evaluateState(application, activity = null, hasRequestedOnce = true)
        )

        shadowApp.grantPermissions(Manifest.permission.READ_MEDIA_IMAGES)
        assertEquals(
            PermissionAccessState.GrantedFull,
            PhotoPermissionHelper.evaluateState(application, activity = null, hasRequestedOnce = true)
        )
    }

    @Test
    @Config(sdk = [28])
    fun `API 28 deletePhotosLegacy skips ContentResolver delete when WRITE_EXTERNAL_STORAGE is denied`() =
        runBlocking {
            val provider = TrackingDeleteProvider()
            ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, provider)
            Shadows.shadowOf(application).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)

            val repository = MediaStorePhotoRepository(application)
            val result = repository.deletePhotosLegacy(listOf(photoOne))

            assertEquals(0, provider.deleteCallCount)
            assertEquals(
                LegacyDeleteResult.Completed(deletedIds = emptySet(), failedCount = 1),
                result
            )
        }

    @Test
    @Config(sdk = [28])
    fun `API 28 deletePhotosLegacy deletes via ContentResolver when WRITE_EXTERNAL_STORAGE is granted`() =
        runBlocking {
            val provider = TrackingDeleteProvider().apply { deleteRowsToReturn = 1 }
            ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, provider)
            Shadows.shadowOf(application).grantPermissions(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )

            val repository = MediaStorePhotoRepository(application)
            val result = repository.deletePhotosLegacy(listOf(photoOne))

            assertEquals(1, provider.deleteCallCount)
            assertEquals(
                LegacyDeleteResult.Completed(deletedIds = setOf(photoOne.id), failedCount = 0),
                result
            )
        }

    @Test
    @Config(sdk = [28])
    fun `API 28 ViewModel emits Error and preserves queue when WRITE_EXTERNAL_STORAGE is denied`() =
        runBlocking {
            Shadows.shadowOf(application).grantPermissions(Manifest.permission.READ_EXTERNAL_STORAGE)
            var deleteLegacyCalled = false
            val fakeRepo = object : MediaStorePhotoRepository(application) {
                override suspend fun loadPhotos(): List<PhotoItem> = listOf(photoOne, photoTwo)
                override suspend fun deletePhotosLegacy(photos: List<PhotoItem>): LegacyDeleteResult {
                    deleteLegacyCalled = true
                    return LegacyDeleteResult.Completed(emptySet(), photos.size)
                }
            }

            val viewModel = GalleryViewModel(application, fakeRepo, sessionStore)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            withTimeout(5_000) { viewModel.uiState.first { it.hasLoadedOnce && !it.isLoading } }

            viewModel.toggleAlbumSelection("scr")
            viewModel.recordDecision(photoOne.id, SwipeDecision.DELETE)
            viewModel.confirmAndStartDeletion()

            val state = withTimeout(5_000) {
                viewModel.uiState.first { it.deletionOutcome !is DeletionOutcome.InProgress }
            }

            assertFalse(deleteLegacyCalled)
            assertTrue(state.deletionOutcome is DeletionOutcome.Error)
            assertEquals(listOf(photoOne), state.deletionQueue)
            assertEquals(setOf("cam"), state.selectedAlbumIds)
            assertEquals(
                SavedAlbumSelection(hasCustomSelection = true, selectedBucketIds = setOf("cam")),
                sessionStore.getAlbumSelectionSnapshot()
            )
        }

    private class TrackingDeleteProvider : ContentProvider() {
        var deleteCallCount = 0
        var deleteRowsToReturn = 0

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? = null

        override fun getType(uri: Uri): String? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
            deleteCallCount++
            return deleteRowsToReturn
        }

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0
    }
}
