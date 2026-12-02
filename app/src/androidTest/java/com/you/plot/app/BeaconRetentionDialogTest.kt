package com.you.plot.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.you.plot.core.ui.beacon.BeaconRetentionDialog
import com.you.plot.core.designsystem.theme.AppTheme
import com.you.plot.core.ui.R as CoreUiR
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Verifies beacon retention choices and immediate-delete confirmation in Compose.
@RunWith(AndroidJUnit4::class)
class BeaconRetentionDialogTest {
    @get:Rule
    @OptIn(ExperimentalCoroutinesApi::class)
    val composeRule = createComposeRule(UnconfinedTestDispatcher())

    // Uses the recommended seven-day replay window when confirmed without changes.
    @Test
    fun defaultsToSevenDayRetention() {
        var selectedRetention: Int? = null
        composeRule.setContent {
            AppTheme {
                BeaconRetentionDialog(onDismiss = {}, onSelect = { selectedRetention = it })
            }
        }

        composeRule.onNodeWithText(string(CoreUiR.string.beacon_retention_keep)).performClick()

        assertEquals(168, selectedRetention)
    }

    // Applies the one-hour replay choice to the owner action.
    @Test
    fun appliesOneHourRetention() = assertRetentionChoice(CoreUiR.string.beacon_retention_one_hour, 1)

    // Applies the 24-hour replay choice to the owner action.
    @Test
    fun appliesOneDayRetention() = assertRetentionChoice(CoreUiR.string.beacon_retention_one_day, 24)

    // Requires a second confirmation before selecting immediate deletion.
    @Test
    fun confirmsBeforeDeletingBeacon() {
        var selectedRetention: Int? = null
        composeRule.setContent {
            AppTheme {
                BeaconRetentionDialog(onDismiss = {}, onSelect = { selectedRetention = it })
            }
        }

        composeRule.onNodeWithText(string(CoreUiR.string.beacon_retention_delete_now)).performClick()
        composeRule.onNodeWithText(string(CoreUiR.string.beacon_retention_delete_message)).assertIsDisplayed()
        composeRule.onNodeWithText(string(CoreUiR.string.beacon_retention_delete_now)).performClick()

        assertEquals(0, selectedRetention)
    }

    private fun assertRetentionChoice(labelResource: Int, expectedHours: Int) {
        var selectedRetention: Int? = null
        composeRule.setContent {
            AppTheme {
                BeaconRetentionDialog(onDismiss = {}, onSelect = { selectedRetention = it })
            }
        }

        composeRule.onNodeWithText(string(labelResource)).performClick()
        composeRule.onNodeWithText(string(CoreUiR.string.beacon_retention_keep)).performClick()

        assertEquals(expectedHours, selectedRetention)
    }

    private fun string(resourceId: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(resourceId)
}
