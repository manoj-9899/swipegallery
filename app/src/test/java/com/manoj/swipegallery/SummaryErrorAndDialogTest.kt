package com.manoj.swipegallery

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class SummaryErrorAndDialogTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val samplePhoto = PhotoItem(
        id = 42L,
        contentUri = Uri.parse("content://media/external/images/media/42"),
        displayName = "sample.jpg",
        dateTakenMillis = 1_000L,
        sizeBytes = 2_048L,
        bucketId = "cam",
        bucketDisplayName = "Camera"
    )

    @Test
    fun `SummaryScreen displays friendly Error message and falls back when message is technical`() {
        var currentState by mutableStateOf(
            GalleryUiState(
                deletionQueue = listOf(samplePhoto),
                deletionOutcome = DeletionOutcome.Error(
                    "Unable to verify photo deletion right now. Your queue has been preserved."
                )
            )
        )

        composeRule.setContent {
            SwipeGalleryTheme {
                SummaryScreen(
                    uiState = currentState,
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

        composeRule
            .onNodeWithText("Unable to verify photo deletion right now. Your queue has been preserved.")
            .assertIsDisplayed()

        composeRule.runOnUiThread {
            currentState = currentState.copy(
                deletionOutcome = DeletionOutcome.Error(
                    "java.lang.SecurityException: /storage/emulated/0/DCIM/private.jpg"
                )
            )
        }
        composeRule.waitForIdle()

        composeRule
            .onNodeWithText("Some photos could not be removed. Please try again.")
            .assertIsDisplayed()
    }

    @Test
    fun `confirmation dialog survives state restoration and does not trigger duplicate deletion`() {
        val restorationTester = StateRestorationTester(composeRule)
        var currentState by mutableStateOf(
            GalleryUiState(
                deletionQueue = listOf(samplePhoto),
                deletionOutcome = DeletionOutcome.Idle
            )
        )
        var confirmCalls = 0

        restorationTester.setContent {
            SwipeGalleryTheme {
                SummaryScreen(
                    uiState = currentState,
                    onBack = {},
                    onUnmarkPhoto = {},
                    onConfirmDeletion = {
                        confirmCalls++
                        currentState = currentState.copy(
                            deletionOutcome = DeletionOutcome.InProgress
                        )
                    },
                    onDismissBanner = {},
                    onContinueCleaning = {},
                    onReturnHome = {},
                    onStartFreshSession = {}
                )
            }
        }

        // Open confirmation dialog
        composeRule.onNodeWithTag("summary_confirm_delete_button").performClick()
        composeRule.onNodeWithTag("dialog_confirm_delete_button").assertIsDisplayed()

        // Simulate configuration change while dialog is visible
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag("dialog_confirm_delete_button").assertIsDisplayed()
        assertEquals(0, confirmCalls)

        // Confirm once -> deletion enters InProgress and dialog closes
        composeRule.onNodeWithTag("dialog_confirm_delete_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, confirmCalls)
        composeRule.onNodeWithTag("dialog_confirm_delete_button").assertDoesNotExist()

        // Simulate another configuration change while deletion is InProgress
        restorationTester.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag("dialog_confirm_delete_button").assertDoesNotExist()
        assertEquals(1, confirmCalls)
    }
}
