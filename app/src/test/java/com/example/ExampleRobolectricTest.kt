package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Giro Pró Nexus", appName)
    }

    @Test
    fun `launch main activity simulate ride and navigate tabs`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Giro Pró Nexus").assertIsDisplayed()

        // Scroll LazyColumn to paste_offer_button and simulate a ride offer
        composeTestRule.onNodeWithTag("reader_list").performScrollToNode(hasTestTag("paste_offer_button"))
        composeTestRule.onNodeWithTag("paste_offer_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("UberX Boa").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("calculate_manual_offer_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5000L) {
            runCatching {
                composeTestRule.onNodeWithTag("reader_list")
                    .performScrollToNode(androidx.compose.ui.test.hasText("ÓTIMA"))
                true
            }.getOrDefault(false)
        }
        composeTestRule.onNodeWithText("ÓTIMA").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("passenger_rating_badge").performScrollTo().assertIsDisplayed()

        // Scroll past LatestRideTelemetryCard so accept_ride_button is centered and clear of bottom snackbar
        composeTestRule.onNodeWithTag("reader_list").performScrollToNode(hasTestTag("paste_offer_button"))
        composeTestRule.onNodeWithTag("accept_ride_button").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 5000L) {
            runCatching {
                composeTestRule.onNodeWithText("Aceita ✓").performScrollTo().assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // Navigate to History & Gráficos
        composeTestRule.onNodeWithTag("nav_history_tab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_list").performScrollToNode(hasTestTag("cashflow_summary_card"))
        composeTestRule.onNodeWithTag("cashflow_summary_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_list").performScrollToNode(hasTestTag("export_accepted_json_button"))
        composeTestRule.onNodeWithTag("export_accepted_json_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_list").performScrollToNode(hasTestTag("history_maps_button"))
        composeTestRule.onNodeWithTag("history_maps_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_list").performScrollToNode(hasTestTag("history_best_hours_tab"))
        composeTestRule.onNodeWithTag("history_best_hours_tab").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("history_list").performScrollToNode(hasTestTag("platform_comparison_chart_card"))
        composeTestRule.onNodeWithTag("platform_comparison_chart_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_list").performScrollToNode(hasTestTag("region_earnings_chart_card"))
        composeTestRule.onNodeWithTag("region_earnings_chart_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_list").performScrollToNode(hasTestTag("hourly_earnings_chart_card"))
        composeTestRule.onNodeWithText("Mapa de Ganho por Hora (00h–23h)").performScrollTo().assertIsDisplayed()

        // Navigate to Settings & HTML
        composeTestRule.onNodeWithTag("nav_settings_tab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("effective_cost_summary_box"))
        composeTestRule.onNodeWithTag("effective_cost_summary_box").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("save_targets_button"))
        composeTestRule.onNodeWithTag("save_targets_button").performScrollTo().assertExists()
    }

    @Test
    fun `builds financial export json bundle by period`() {
        val now = System.currentTimeMillis()
        val targets = com.example.domain.DriverTargets()
        val recentRide = com.example.domain.RideOfferParser.parse(
            "UberX\nR$ 26,80\n★ 4,90\n1,4 km (4 min)\n8,2 km (18 min)",
            targets,
            com.example.domain.ReadSource.ACCESSIBILITY
        )!!.copy(id = 10L, decisionStatus = com.example.domain.RideDecisionStatus.ACCEPTED, timestampMillis = now)

        val oldRide = recentRide.copy(
            id = 9L,
            timestampMillis = now - (15L * 24L * 60L * 60L * 1000L)
        )
        val expense = com.example.domain.ExpenseEntry(
            id = 3L,
            category = com.example.domain.ExpenseCategory.FUEL,
            amountBrl = 110.0,
            note = "Posto Centro",
            timestampMillis = now
        )

        val weekJson = com.example.domain.RideShareFormatter.toFinancialExportJson(
            rides = listOf(recentRide, oldRide),
            expenses = listOf(expense),
            targets = targets,
            period = com.example.domain.RideShareFormatter.ExportPeriod.WEEK,
            nowMillis = now
        )
        val obj = org.json.JSONObject(weekJson)
        assertEquals("GiroProNexus", obj.getString("origemApp"))
        assertEquals(1, obj.getJSONArray("corridas").length())
        assertEquals(10L, obj.getJSONArray("corridas").getJSONObject(0).getLong("id"))
        assertEquals(1, obj.getJSONArray("gastos").length())
        org.junit.Assert.assertTrue(obj.getJSONObject("custosConfigurados").has("custoTotalPorKm"))
    }
}
