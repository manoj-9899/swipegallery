package com.manoj.swipegallery

import android.Manifest
import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.manoj.swipegallery.data.MediaStorePhotoRepository
import com.manoj.swipegallery.data.SessionPreferencesStore
import com.manoj.swipegallery.data.model.PermissionAccessState
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.data.model.SwipeDecision
import com.manoj.swipegallery.ui.GalleryUiState
import com.manoj.swipegallery.ui.GalleryViewModel
import com.manoj.swipegallery.ui.screens.HomeScreen
import com.manoj.swipegallery.ui.theme.SwipeGalleryTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PermissionRevocationNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var application: Application
    private lateinit var sessionStore: SessionPreferencesStore

    private val samplePhoto = PhotoItem(
        id = 501L,
        contentUri = Uri.parse("content://media/external/images/media/501"),
        displayName = "revoked.jpg",
        dateTakenMillis = 5_000L,
        sizeBytes = 2_048L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )

    @Before
    fun setUp() = runBlocking {
        application = ApplicationProvider.getApplicationContext()
        sessionStore = SessionPreferencesStore(application)
        sessionStore.clearHistory()
        sessionStore.clearPendingDeletion()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
    }

    @After
    fun tearDown() = runBlocking {
        sessionStore.clearHistory()
        sessionStore.clearPendingDeletion()
        sessionStore.saveAlbumSelection(emptySet(), hasCustomSelection = false)
    }

    @Test
    fun `revoking permission while on Review pops back to Home`() {
        Shadows.shadowOf(application).grantPermissions(Manifest.permission.READ_MEDIA_IMAGES)
        val fakeRepo = object : MediaStorePhotoRepository(application) {
            override suspend fun loadPhotos(): List<PhotoItem> = listOf(samplePhoto)
        }
        val viewModel = GalleryViewModel(application, fakeRepo, sessionStore)
        lateinit var navController: NavHostController

        composeRule.setContent {
            SwipeGalleryTheme {
                navController = rememberNavController()
                SwipeGalleryApp(
                    activity = composeRule.activity,
                    viewModel = viewModel,
                    navController = navController
                )
            }
        }

        composeRule.runOnIdle {
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            viewModel.uiState.value.hasLoadedOnce && !viewModel.uiState.value.isLoading
        }
        composeRule.runOnIdle {
            navController.navigate(ROUTE_REVIEW)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            navController.currentDestination?.route == ROUTE_REVIEW
        }

        // Revoke permission while user is on ReviewScreen
        Shadows.shadowOf(application).denyPermissions(Manifest.permission.READ_MEDIA_IMAGES)
        composeRule.runOnIdle {
            viewModel.onPermissionStateUpdated(PermissionAccessState.PermanentlyDenied)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            navController.currentDestination?.route == ROUTE_HOME
        }

        assertEquals(ROUTE_HOME, navController.currentDestination?.route)
        composeRule.onNodeWithTag("home_open_settings_button").assertIsDisplayed()
    }

    @Test
    fun `revoking permission while on Summary pops back to Home`() {
        Shadows.shadowOf(application).grantPermissions(Manifest.permission.READ_MEDIA_IMAGES)
        val fakeRepo = object : MediaStorePhotoRepository(application) {
            override suspend fun loadPhotos(): List<PhotoItem> = listOf(samplePhoto)
        }
        val viewModel = GalleryViewModel(application, fakeRepo, sessionStore)
        lateinit var navController: NavHostController

        composeRule.setContent {
            SwipeGalleryTheme {
                navController = rememberNavController()
                SwipeGalleryApp(
                    activity = composeRule.activity,
                    viewModel = viewModel,
                    navController = navController
                )
            }
        }

        composeRule.runOnIdle {
            viewModel.onPermissionStateUpdated(PermissionAccessState.GrantedFull)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            viewModel.uiState.value.hasLoadedOnce && !viewModel.uiState.value.isLoading
        }
        composeRule.runOnIdle {
            viewModel.recordDecision(samplePhoto.id, SwipeDecision.DELETE)
            navController.navigate(ROUTE_SUMMARY)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            navController.currentDestination?.route == ROUTE_SUMMARY
        }

        Shadows.shadowOf(application).denyPermissions(Manifest.permission.READ_MEDIA_IMAGES)
        composeRule.runOnIdle {
            viewModel.onPermissionStateUpdated(PermissionAccessState.Denied)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            navController.currentDestination?.route == ROUTE_HOME
        }

        assertEquals(ROUTE_HOME, navController.currentDestination?.route)
        composeRule.onNodeWithTag("home_grant_access_button").assertIsDisplayed()
    }

    @Test
    fun `GrantedPartial with zero accessible photos shows Manage Photo Access instead of permanent empty state`() {
        var manageAccessClicks = 0
        composeRule.setContent {
            SwipeGalleryTheme {
                HomeScreen(
                    uiState = GalleryUiState(
                        permissionState = PermissionAccessState.GrantedPartial,
                        hasLoadedOnce = true,
                        libraryTotalCount = 0
                    ),
                    onRequestPermission = { manageAccessClicks++ },
                    onOpenAppSettings = {},
                    onRefreshGallery = {},
                    onOpenAlbumSelection = {},
                    onStartCleaning = {},
                    onOpenSummary = {},
                    onResetAndStartFresh = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_partial_empty_block").assertIsDisplayed()
        composeRule.onNodeWithText("No selected photos accessible").assertIsDisplayed()
        composeRule.onNodeWithTag("home_manage_access_button").assertIsDisplayed().performClick()
        assertEquals(1, manageAccessClicks)
    }
}
