package com.manoj.swipegallery

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.manoj.swipegallery.data.model.DeletionOutcome
import com.manoj.swipegallery.data.model.PhotoItem
import com.manoj.swipegallery.ui.GalleryUiState
import com.manoj.swipegallery.ui.screens.SummaryScreen
import com.manoj.swipegallery.ui.theme.SwipeGalleryTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SummaryBackHandlingTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val samplePhoto = PhotoItem(
        id = 10L,
        contentUri = Uri.parse("content://media/external/images/media/10"),
        displayName = "sample.jpg",
        dateTakenMillis = 1_000L,
        sizeBytes = 1_024L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )

    @Test
    fun `system back is blocked while deletion is InProgress`() {
        var fallbackBackCount = 0
        var onBackCount = 0
        composeRule.activity.onBackPressedDispatcher.addCallback(
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    fallbackBackCount++
                }
            }
        )

        composeRule.setContent {
            SwipeGalleryTheme {
                SummaryScreen(
                    uiState = GalleryUiState(
                        deletionQueue = listOf(samplePhoto),
                        deletionOutcome = DeletionOutcome.InProgress
                    ),
                    onBack = { onBackCount++ },
                    onUnmarkPhoto = {},
                    onConfirmDeletion = {},
                    onDismissBanner = {},
                    onContinueCleaning = {},
                    onReturnHome = {},
                    onStartFreshSession = {}
                )
            }
        }

        composeRule.runOnIdle {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }

        assertEquals(0, fallbackBackCount)
        assertEquals(0, onBackCount)
    }

    @Test
    fun `system back behaves normally when no deletion is active`() {
        var fallbackBackCount = 0
        var onBackCount = 0
        composeRule.activity.onBackPressedDispatcher.addCallback(
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    fallbackBackCount++
                }
            }
        )

        composeRule.setContent {
            SwipeGalleryTheme {
                SummaryScreen(
                    uiState = GalleryUiState(
                        deletionQueue = listOf(samplePhoto),
                        deletionOutcome = DeletionOutcome.Idle
                    ),
                    onBack = { onBackCount++ },
                    onUnmarkPhoto = {},
                    onConfirmDeletion = {},
                    onDismissBanner = {},
                    onContinueCleaning = {},
                    onReturnHome = {},
                    onStartFreshSession = {}
                )
            }
        }

        composeRule.runOnIdle {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }

        assertEquals(1, fallbackBackCount)
        assertEquals(0, onBackCount)
    }

    @Test
    fun `system back clears success state via onBack when DeletionOutcome is Success`() {
        var fallbackBackCount = 0
        var onBackCount = 0
        composeRule.activity.onBackPressedDispatcher.addCallback(
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    fallbackBackCount++
                }
            }
        )

        composeRule.setContent {
            SwipeGalleryTheme {
                SummaryScreen(
                    uiState = GalleryUiState(
                        deletionOutcome = DeletionOutcome.Success(
                            deletedCount = 1,
                            freedBytes = 1_024L,
                            movedToTrash = true
                        )
                    ),
                    onBack = { onBackCount++ },
                    onUnmarkPhoto = {},
                    onConfirmDeletion = {},
                    onDismissBanner = {},
                    onContinueCleaning = {},
                    onReturnHome = {},
                    onStartFreshSession = {}
                )
            }
        }

        composeRule.runOnIdle {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }

        assertEquals(1, onBackCount)
        assertEquals(0, fallbackBackCount)
    }

    @Test
    fun `SummaryScreen never shows full success view when deletionQueue is non-empty`() {
        val secondPhoto = samplePhoto.copy(id = 11L, displayName = "second.jpg", sizeBytes = 2_048L)
        composeRule.setContent {
            SwipeGalleryTheme {
                SummaryScreen(
                    uiState = GalleryUiState(
                        deletionQueue = listOf(secondPhoto),
                        deletionOutcome = DeletionOutcome.Partial(
                            deletedCount = 1,
                            freedBytes = samplePhoto.sizeBytes,
                            remainingCount = 1,
                            movedToTrash = true
                        )
                    ),
                    onBack = {},
                    onUnmarkPhoto = {},
                    onConfirmDeletion = {},
                    onDismissBanner = {},
                    onContinueCleaning = {},
                    onReturnHome = {},
                    onStartFreshSession = {}
                )
            }
        }

        composeRule.onNodeWithTag("summary_confirm_delete_button").assertIsDisplayed()
        composeRule.onNodeWithText("Moved 1 photo(s) to Trash (1 KB). 1 photo(s) remain in your queue.")
            .assertIsDisplayed()
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasTestTag("summary_queued_photo_${secondPhoto.id}"))
        composeRule.onNodeWithTag("summary_queued_photo_${secondPhoto.id}")
            .assertIsDisplayed()
    }
}
