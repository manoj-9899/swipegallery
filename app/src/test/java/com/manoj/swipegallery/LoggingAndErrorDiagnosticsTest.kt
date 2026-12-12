package com.manoj.swipegallery

import android.app.Application
import android.app.PendingIntent
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.IntentSender
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.manoj.swipegallery.data.MediaStorePhotoRepository
import com.manoj.swipegallery.data.MediaStoreQueryException
import com.manoj.swipegallery.data.SafeLogger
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
import com.manoj.swipegallery.ui.screens.resolveErrorBannerMessage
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
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LoggingAndErrorDiagnosticsTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    data class RecordedLog(
        val level: SafeLogger.Level,
        val tag: String,
        val message: String
    )

    private lateinit var application: Application
    private lateinit var sessionStore: SessionPreferencesStore
    private lateinit var repository: ScriptedDiagnosticsRepository
    private val capturedLogs = mutableListOf<RecordedLog>()

    private val privatePhoto = PhotoItem(
        id = 987654L,
        contentUri = Uri.parse("content://media/external/images/media/987654"),
        displayName = "IMG_2026_PRIVATE_PASSPORT.jpg",
        dateTakenMillis = 1_700_000_000_000L,
        sizeBytes = 4_096L,
        bucketId = "bucket_passport_secret",
        bucketDisplayName = "Secret Album"
    )

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        capturedLogs.clear()
        SafeLogger.setSinkForTesting(
            object : SafeLogger.LogSink {
                override fun log(level: SafeLogger.Level, tag: String, message: String) {
                    capturedLogs += RecordedLog(level, tag, message)
                }
            }
        )
        application = ApplicationProvider.getApplicationContext()
        sessionStore = SessionPreferencesStore(application)
        sessionStore.clearHistory()
        sessionStore.clearPendingDeletion()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        repository = ScriptedDiagnosticsRepository(application)
    }

    @After
    fun tearDown() = runBlocking {
        SafeLogger.setSinkForTesting(null)
        sessionStore.clearHistory()
        sessionStore.clearPendingDeletion()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
        Dispatchers.resetMain()
    }

    @Test
    fun `SafeLogger redacts forbidden keys, URIs, paths, and raw throwable messages`() {
        val formatted = SafeLogger.formatEvent(
            event = "test_diagnostic",
            details = mapOf(
                "uri" to "content://media/external/images/media/987654",
                "displayName" to "IMG_2026_PRIVATE_PASSPORT.jpg",
                "photoId" to 987654L,
                "bucketId" to "bucket_passport_secret",
                "albumName" to "Secret Album",
                "rawNote" to "Failed reading /storage/emulated/0/DCIM/IMG_2026_PRIVATE_PASSPORT.jpg",
                "inlineUri" to "content://media/external/images/media/987654",
                "error" to SecurityException("Denied content://media/external/images/media/987654 at /DCIM/IMG.jpg"),
                "stage" to "reconcile",
                "targetCount" to 2
            )
        )

        assertTrue(formatted.contains("event=test_diagnostic"))
        assertTrue(formatted.contains("stage=reconcile"))
        assertTrue(formatted.contains("targetCount=2"))
        assertTrue(formatted.contains("error=SecurityException"))
        assertTrue(formatted.contains("[REDACTED]"))
        assertTrue(formatted.contains("[REDACTED_PATH]"))
        assertTrue(formatted.contains("[REDACTED_URI]"))
        assertNoPrivateMetadata(formatted)
    }

    @Test
    fun `null MediaStore cursor logs mediastore_query_null_cursor with zero photo identifiers`() =
        runBlocking {
            val provider = NullCursorProvider()
            ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, provider)
            val realRepo = MediaStorePhotoRepository(application)

            val threw = try {
                realRepo.loadPhotos()
                false
            } catch (_: MediaStoreQueryException) {
                true
            }

            assertTrue(threw)
            assertTrue(
                capturedLogs.any {
                    it.level == SafeLogger.Level.ERROR &&
                        it.message.contains("event=mediastore_query_null_cursor")
                }
            )
            assertAllLogsPrivacySafe()
        }

    @Test
    fun `representative ViewModel error paths emit structured logs without leaking photo PII`() =
        runBlocking {
            // 1. Gallery refresh failure (exception message contains private path & filename)
            repository.loadPhotosAction = {
                throw SecurityException(
                    "Access denied for /storage/emulated/0/DCIM/IMG_2026_PRIVATE_PASSPORT.jpg (987654)"
                )
            }
            val viewModel = GalleryViewModel(application, repository, sessionStore)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            awaitState(viewModel) { it.loadError && !it.isLoading }

            assertTrue(
                capturedLogs.any {
                    it.level == SafeLogger.Level.INFO &&
                        it.message.contains("event=permission_state_updated")
                }
            )
            assertTrue(
                capturedLogs.any {
                    it.level == SafeLogger.Level.ERROR &&
                        it.message.contains("event=gallery_refresh_failed") &&
                        it.message.contains("error=SecurityException")
                }
            )

            // 2. Load photo then simulate consent-launch failure and reconciliation failure
            repository.loadPhotosAction = { listOf(privatePhoto) }
            viewModel.refreshGallery()
            awaitState(viewModel) { it.allPhotos.size == 1 && !it.isLoading }
            viewModel.recordDecision(privatePhoto.id, SwipeDecision.DELETE)

            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()
            viewModel.onConsentLaunchFailed(
                "java.lang.IllegalStateException: content://media/external/images/media/987654"
            )
            val launchErrorState = awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.Error }
            assertEquals(
                "Some photos could not be removed. Please try again.",
                resolveErrorBannerMessage(
                    (launchErrorState.deletionOutcome as DeletionOutcome.Error).message,
                    "Some photos could not be removed. Please try again."
                )
            )
            assertTrue(
                capturedLogs.any {
                    it.level == SafeLogger.Level.ERROR &&
                        it.message.contains("event=consent_launch_failed_handled")
                }
            )

            // 3. Reconciliation failure during consent result
            viewModel.confirmAndStartDeletion()
            awaitState(viewModel) { it.pendingConsentRequest != null }
            viewModel.onConsentRequestLaunched()
            repository.loadPhotosAction = {
                throw MediaStoreQueryException("Query failed for IMG_2026_PRIVATE_PASSPORT.jpg")
            }
            viewModel.onConsentResult(granted = true)
            awaitState(viewModel) { it.deletionOutcome is DeletionOutcome.Error }

            assertTrue(
                capturedLogs.any {
                    it.level == SafeLogger.Level.ERROR &&
                        it.message.contains("event=deletion_reconcile_failed")
                }
            )
            assertAllLogsPrivacySafe()
        }

    @Test
    fun `DataStore corruption recovery and write failure log privacy-safe structured events`() =
        runBlocking {
            val corruptFile = File(tempFolder.root, "logging_corrupt.preferences_pb")
            corruptFile.writeBytes(byteArrayOf(0x01, 0x05, 0x7F, -1))
            val corruptDataStore = PreferenceDataStoreFactory.create(
                corruptionHandler = SessionPreferencesStore.createCorruptionHandler(),
                scope = this,
                produceFile = { corruptFile }
            )
            val corruptStore = SessionPreferencesStore(corruptDataStore)
            assertTrue(corruptStore.getHistorySnapshot().isEmpty())
            assertTrue(
                capturedLogs.any {
                    it.level == SafeLogger.Level.ERROR &&
                        it.message.contains("event=datastore_corrupt_recovered")
                }
            )

            val failingStore = object : SessionPreferencesStore(application) {
                override suspend fun saveHistory(records: List<SwipeRecord>) {
                    throw IOException("/data/user/0/com.manoj.swipegallery/datastore/secret.pb full")
                }
            }
            repository.loadPhotosAction = { listOf(privatePhoto) }
            val viewModel = GalleryViewModel(application, repository, failingStore)
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
            awaitState(viewModel) { it.allPhotos.size == 1 && !it.isLoading }

            viewModel.recordDecision(privatePhoto.id, SwipeDecision.DELETE)
            awaitState(viewModel) { it.persistenceError }

            assertTrue(
                capturedLogs.any {
                    it.level == SafeLogger.Level.ERROR &&
                        it.message.contains("event=datastore_persist_failed") &&
                        it.message.contains("error=IOException")
                }
            )
            assertAllLogsPrivacySafe()
        }

    @Test
    fun `resolveErrorBannerMessage maps friendly messages and falls back on technical or blank text`() {
        val fallback = "Some photos could not be removed. Please try again."

        assertEquals(
            fallback,
            resolveErrorBannerMessage(null, fallback)
        )
        assertEquals(
            fallback,
            resolveErrorBannerMessage("   ", fallback)
        )
        assertEquals(
            fallback,
            resolveErrorBannerMessage("java.lang.SecurityException: denied", fallback)
        )
        assertEquals(
            fallback,
            resolveErrorBannerMessage("Cannot open content://media/external/images/media/987654", fallback)
        )
        assertEquals(
            fallback,
            resolveErrorBannerMessage("Error reading /storage/emulated/0/DCIM/photo.jpg", fallback)
        )
        assertEquals(
            fallback,
            resolveErrorBannerMessage("Line 1\nLine 2 stack trace", fallback)
        )
        assertEquals(
            "Unable to refresh device photos right now.",
            resolveErrorBannerMessage("  Unable to refresh device photos right now.  ", fallback)
        )
    }

    private fun assertAllLogsPrivacySafe() {
        capturedLogs.forEach { entry ->
            assertNoPrivateMetadata(entry.message)
        }
    }

    private fun assertNoPrivateMetadata(message: String) {
        val forbiddenTokens = listOf(
            "987654",
            "IMG_2026_PRIVATE_PASSPORT",
            "content://media/external",
            "bucket_passport_secret",
            "Secret Album",
            "/storage/emulated",
            "/data/user/0"
        )
        forbiddenTokens.forEach { token ->
            assertFalse(
                "Log output leaked forbidden metadata ($token): $message",
                message.contains(token)
            )
        }
    }

    private suspend fun awaitState(
        viewModel: GalleryViewModel,
        predicate: (GalleryUiState) -> Boolean
    ): GalleryUiState = withTimeout(5_000) {
        viewModel.uiState.first(predicate)
    }

    private class NullCursorProvider : ContentProvider() {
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
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0
    }

    private class ScriptedDiagnosticsRepository(
        private val app: Application
    ) : MediaStorePhotoRepository(app) {
        var loadPhotosAction: () -> List<PhotoItem> = { emptyList() }

        override suspend fun loadPhotos(): List<PhotoItem> = loadPhotosAction()

        override suspend fun prepareTrashConsentRequest(photos: List<PhotoItem>): TrashConsentPreparation {
            val sender: IntentSender = PendingIntent.getActivity(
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
