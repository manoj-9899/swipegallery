package com.example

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.navigation.compose.rememberNavController
import com.example.data.PhotoPermissionHelper
import com.example.ui.GalleryViewModel
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ReviewScreen
import com.example.ui.screens.SummaryScreen
import com.example.ui.theme.SwipeGalleryTheme

const val ROUTE_HOME = "home"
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
private fun SwipeGalleryApp(
    activity: Activity,
    viewModel: GalleryViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var hasRequestedPermissionOnce by rememberSaveable { mutableStateOf(false) }

    // Modern multi-permission launcher (supports Android 14+ Selected Photos Access)
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasRequestedPermissionOnce = true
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
            consentLauncher.launch(pendingConsent)
        }
    }

    // Re-check permissions and refresh gallery on initial mount & whenever returning from Settings
    DisposableEffect(lifecycleOwner, hasRequestedPermissionOnce) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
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

    NavHost(
        navController = navController,
        startDestination = ROUTE_HOME
    ) {
        composable(ROUTE_HOME) {
            HomeScreen(
                uiState = uiState,
                onRequestPermission = {
                    permissionLauncher.launch(PhotoPermissionHelper.requiredPermissions())
                },
                onOpenAppSettings = ::openAppSettings,
                onRefreshGallery = { viewModel.refreshGallery() },
                onStartCleaning = {
                    viewModel.clearDeletionOutcome()
                    navController.navigate(ROUTE_REVIEW)
                },
                onOpenSummary = {
                    viewModel.clearDeletionOutcome()
                    navController.navigate(ROUTE_SUMMARY)
                },
                onResetAndStartFresh = {
                    viewModel.resetSession()
                    navController.navigate(ROUTE_REVIEW)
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
                    viewModel.resetSession()
                    navController.navigate(ROUTE_REVIEW) {
                        popUpTo(ROUTE_HOME) { inclusive = false }
                    }
                }
            )
        }
    }
}
