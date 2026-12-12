package com.manoj.swipegallery

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CancellationException
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.manoj.swipegallery.data.PhotoPermissionHelper
import com.manoj.swipegallery.data.SafeLogger
import com.manoj.swipegallery.ui.GalleryViewModel
import com.manoj.swipegallery.ui.screens.AlbumSelectionScreen
import com.manoj.swipegallery.ui.screens.HomeScreen
import com.manoj.swipegallery.ui.screens.ReviewScreen
import com.manoj.swipegallery.ui.screens.SummaryScreen
import com.manoj.swipegallery.ui.theme.SwipeGalleryTheme
import com.manoj.swipegallery.ui.theme.SwipeMotion
import com.manoj.swipegallery.ui.theme.rememberReducedMotion

const val ROUTE_HOME = "home"
const val ROUTE_ALBUMS = "albums"
const val ROUTE_REVIEW = "review"
const val ROUTE_SUMMARY = "summary"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent {
            SwipeGalleryTheme {
                SwipeGalleryApp(activity = this)
            }
        }
    }
}

@Composable
internal fun SwipeGalleryApp(
    activity: Activity,
    viewModel: GalleryViewModel = viewModel(),
    navController: androidx.navigation.NavHostController = rememberNavController()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentBackStackEntry?.destination?.route

    // Pop secondary routes back to Home if photo permissions are revoked while away
    LaunchedEffect(uiState.permissionState, currentRoute) {
        if (!uiState.permissionState.hasAnyAccess &&
            currentRoute != null &&
            currentRoute != ROUTE_HOME
        ) {
            navController.popBackStack(ROUTE_HOME, inclusive = false)
        }
    }

    var hasRequestedPermissionOnce by rememberSaveable { mutableStateOf(false) }
    var skipNextResumePermissionSync by remember { mutableStateOf(false) }

    // Modern multi-permission launcher (supports Android 14+ Selected Photos Access)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasRequestedPermissionOnce = true
        skipNextResumePermissionSync = true
        val evaluated = PhotoPermissionHelper.evaluateState(
            context = context,
            activity = activity,
            hasRequestedOnce = true
        )
        viewModel.onPermissionStateUpdated(evaluated)
    }

    // Android MediaStore Trash / Delete consent launcher
    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onConsentResult(granted = result.resultCode == Activity.RESULT_OK)
    }

    // Launch system consent dialog whenever ViewModel emits a pending IntentSenderRequest
    val pendingConsent = uiState.pendingConsentRequest
    LaunchedEffect(pendingConsent) {
        if (pendingConsent != null) {
            viewModel.onConsentRequestLaunched()
            try {
                consentLauncher.launch(pendingConsent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLogger.error("consent_launch_failed", mapOf("error" to e))
                viewModel.onConsentLaunchFailed("Unable to open system confirmation dialog.")
            }
        }
    }

    // Re-check permissions and refresh gallery on initial mount & whenever returning from Settings
    DisposableEffect(lifecycleOwner, hasRequestedPermissionOnce) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (skipNextResumePermissionSync) {
                    skipNextResumePermissionSync = false
                    return@LifecycleEventObserver
                }
                val evaluated = PhotoPermissionHelper.evaluateState(
                    context = context,
                    activity = activity,
                    hasRequestedOnce = hasRequestedPermissionOnce
                )
                viewModel.onPermissionStateUpdated(evaluated)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
        context.startActivity(intent)
    }

    val reducedMotion = rememberReducedMotion()
    val screenSpec = tween<Float>(
        durationMillis = if (reducedMotion) 110 else SwipeMotion.DURATION_SCREEN,
        easing = SwipeMotion.StandardEasing
    )
    val slideSpec = tween<androidx.compose.ui.unit.IntOffset>(
        durationMillis = SwipeMotion.DURATION_SCREEN,
        easing = SwipeMotion.StandardEasing
    )

    NavHost(
        navController = navController,
        startDestination = ROUTE_HOME,
        enterTransition = {
            if (reducedMotion) {
                fadeIn(animationSpec = screenSpec)
            } else {
                fadeIn(animationSpec = screenSpec) +
                    slideInHorizontally(animationSpec = slideSpec) { fullWidth -> fullWidth / 16 }
            }
        },
        exitTransition = {
            if (reducedMotion) {
                fadeOut(animationSpec = screenSpec)
            } else {
                fadeOut(animationSpec = tween(SwipeMotion.DURATION_SHORT, easing = SwipeMotion.StandardEasing)) +
                    slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> -fullWidth / 24 }
            }
        },
        popEnterTransition = {
            if (reducedMotion) {
                fadeIn(animationSpec = screenSpec)
            } else {
                fadeIn(animationSpec = screenSpec) +
                    slideInHorizontally(animationSpec = slideSpec) { fullWidth -> -fullWidth / 16 }
            }
        },
        popExitTransition = {
            if (reducedMotion) {
                fadeOut(animationSpec = screenSpec)
            } else {
                fadeOut(animationSpec = tween(SwipeMotion.DURATION_SHORT, easing = SwipeMotion.StandardEasing)) +
                    slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> fullWidth / 16 }
            }
        }
    ) {
        composable(ROUTE_HOME) {
            HomeScreen(
                uiState = uiState,
                onRequestPermission = {
                    permissionLauncher.launch(PhotoPermissionHelper.requiredPermissions())
                },
                onOpenAppSettings = ::openAppSettings,
                onRefreshGallery = { viewModel.refreshGallery() },
                onOpenAlbumSelection = {
                    viewModel.refreshGallery(silent = true)
                    navController.navigate(ROUTE_ALBUMS)
                },
                onStartCleaning = {
                    if (uiState.canStartSession) {
                        viewModel.clearDeletionOutcome()
                        navController.navigate(ROUTE_REVIEW)
                    }
                },
                onOpenSummary = {
                    viewModel.clearDeletionOutcome()
                    navController.navigate(ROUTE_SUMMARY)
                },
                onResetAndStartFresh = {
                    if (uiState.hasSelectedAlbums) {
                        viewModel.resetSession()
                        navController.navigate(ROUTE_REVIEW)
                    }
                },
                onDismissRecoveryBanner = { viewModel.dismissDeletionBanner() }
            )
        }

        composable(ROUTE_ALBUMS) {
            AlbumSelectionScreen(
                uiState = uiState,
                onBack = { navController.popBackStack() },
                onRefresh = { viewModel.refreshGallery() },
                onToggleAlbum = { bucketId -> viewModel.toggleAlbumSelection(bucketId) },
                onSelectAll = { viewModel.selectAllAlbums() },
                onDeselectAll = { viewModel.deselectAllAlbums() },
                onStartCleaning = {
                    if (uiState.canStartSession) {
                        viewModel.clearDeletionOutcome()
                        navController.navigate(ROUTE_REVIEW) {
                            popUpTo(ROUTE_HOME) { inclusive = false }
                        }
                    }
                },
                onOpenSummary = {
                    viewModel.clearDeletionOutcome()
                    navController.navigate(ROUTE_SUMMARY) {
                        popUpTo(ROUTE_HOME) { inclusive = false }
                    }
                },
                onResetAndStartFresh = {
                    if (uiState.hasSelectedAlbums) {
                        viewModel.resetSession()
                        navController.navigate(ROUTE_REVIEW) {
                            popUpTo(ROUTE_HOME) { inclusive = false }
                        }
                    }
                }
            )
        }

        composable(ROUTE_REVIEW) {
            ReviewScreen(
                uiState = uiState,
                onBack = { navController.popBackStack() },
                onFinishEarly = {
                    viewModel.clearDeletionOutcome()
                    navController.navigate(ROUTE_SUMMARY)
                },
                onPhotoSwiped = { photo, decision ->
                    viewModel.recordDecision(photo.id, decision)
                },
                onUndo = { viewModel.undoLastSwipe() },
                onSessionCompleted = {
                    viewModel.clearDeletionOutcome()
                    navController.navigate(ROUTE_SUMMARY) {
                        popUpTo(ROUTE_REVIEW) { inclusive = true }
                    }
                }
            )
        }

        composable(ROUTE_SUMMARY) {
            SummaryScreen(
                uiState = uiState,
                onBack = {
                    viewModel.clearDeletionOutcome()
                    navController.popBackStack()
                },
                onUnmarkPhoto = { photoId -> viewModel.unmarkFromDeletion(photoId) },
                onConfirmDeletion = { viewModel.confirmAndStartDeletion() },
                onDismissBanner = { viewModel.dismissDeletionBanner() },
                onContinueCleaning = {
                    viewModel.clearDeletionOutcome()
                    val poppedToReview = navController.popBackStack(ROUTE_REVIEW, inclusive = false)
                    if (!poppedToReview) {
                        navController.navigate(ROUTE_REVIEW) {
                            popUpTo(ROUTE_HOME) { inclusive = false }
                        }
                    }
                },
                onReturnHome = {
                    viewModel.clearDeletionOutcome()
                    navController.popBackStack(ROUTE_HOME, inclusive = false)
                },
                onStartFreshSession = {
                    if (uiState.hasSelectedAlbums) {
                        viewModel.resetSession()
                        navController.navigate(ROUTE_REVIEW) {
                            popUpTo(ROUTE_HOME) { inclusive = false }
                        }
                    }
                }
            )
        }
    }
}
