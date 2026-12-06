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
        assertEquals("Giro Leitor", appName)
    }

    @Test
    fun `launch main activity simulate ride and navigate tabs`() {
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Giro Leitor").assertIsDisplayed()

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
        val pendingRide = com.example.domain.RideOfferParser.parse(
            "UberX\nR$ 26,80\n★ 4,90\n1,4 km (4 min)\nAv. Paulista, 1000 - Bela Vista\n8,2 km (18 min)\nRua dos Pinheiros, 450 - Pinheiros",
            targets,
            com.example.domain.ReadSource.ACCESSIBILITY
        )!!.copy(id = 10L, decisionStatus = com.example.domain.RideDecisionStatus.PENDING, timestampMillis = now)

        val acceptedRide = pendingRide.copy(decisionStatus = com.example.domain.RideDecisionStatus.ACCEPTED)
        val completedRide = pendingRide.copy(decisionStatus = com.example.domain.RideDecisionStatus.COMPLETED)
        val rejectedRide = pendingRide.copy(decisionStatus = com.example.domain.RideDecisionStatus.REJECTED)

        val oldRide = completedRide.copy(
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
            rides = listOf(completedRide, oldRide),
            expenses = listOf(expense),
            targets = targets,
            period = com.example.domain.RideShareFormatter.ExportPeriod.WEEK,
            nowMillis = now
        )
        val obj = org.json.JSONObject(weekJson)
        assertEquals("GiroLeitor", obj.getString("origemApp"))
        assertEquals(2, obj.getInt("versao"))
        assertEquals("giro-leitor-corridas", obj.getString("formato"))
        assertEquals(1, obj.getJSONArray("corridas").length())

        val exportedRide = obj.getJSONArray("corridas").getJSONObject(0)
        val idUnico = exportedRide.getString("idUnico")
        org.junit.Assert.assertTrue(idUnico.startsWith("gl1-"))
        assertEquals(24, idUnico.length)
        assertEquals("CONCLUIDA", exportedRide.getString("situacao"))
        org.junit.Assert.assertTrue(exportedRide.getBoolean("receitaConfirmada"))
        assertEquals("Bela Vista", exportedRide.getString("regiao"))
        org.junit.Assert.assertTrue(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}""").matches(exportedRide.getString("dataHora")))
        org.junit.Assert.assertTrue(exportedRide.getString("dataHoraIso").length > 19)

        // idUnico must remain 100% identical across status transitions
        val pendingObj = org.json.JSONObject(com.example.domain.RideShareFormatter.toJson(pendingRide))
        val acceptedObj = org.json.JSONObject(com.example.domain.RideShareFormatter.toJson(acceptedRide))
        val rejectedObj = org.json.JSONObject(com.example.domain.RideShareFormatter.toJson(rejectedRide))
        assertEquals(idUnico, pendingObj.getString("idUnico"))
        assertEquals(idUnico, acceptedObj.getString("idUnico"))
        assertEquals(idUnico, rejectedObj.getString("idUnico"))

        assertEquals("VISUALIZADA", pendingObj.getString("situacao"))
        org.junit.Assert.assertFalse(pendingObj.getBoolean("receitaConfirmada"))
        assertEquals("ACEITA", acceptedObj.getString("situacao"))
        org.junit.Assert.assertFalse(acceptedObj.getBoolean("receitaConfirmada"))
        assertEquals("RECUSADA", rejectedObj.getString("situacao"))
        org.junit.Assert.assertFalse(rejectedObj.getBoolean("receitaConfirmada"))
    }

    @Test
    fun `overlay signature ignores address flicker and enforces 90s deduplication`() {
        val targets = com.example.domain.DriverTargets()
        val offerA = com.example.domain.RideOfferParser.parse(
            "inDrive\nR$ 24,50\n1,5 km (4 min) até embarque\nAv. Brasil, 100\n7,0 km (15 min)\nRua das Palmeiras, 300\nOfereça",
            targets,
            com.example.domain.ReadSource.ACCESSIBILITY
        )!!
        // Same offer 10s later where OCR misread street number & minute countdown changed
        val offerAFlickered = com.example.domain.RideOfferParser.parse(
            "inDrive\nR$ 24,50\n1,5 km (3 min) até embarque\nAv Brasil 1OO\n7,0 km (14 min)\nRua das Palmeiras, 300\nOfereça",
            targets,
            com.example.domain.ReadSource.ACCESSIBILITY
        )!!

        val sigA = com.example.service.OverlayHudManager.buildRideSignature(offerA)
        val sigFlicker = com.example.service.OverlayHudManager.buildRideSignature(offerAFlickered)
        assertEquals(sigA, sigFlicker)

        val t0 = 1_700_000_000_000L
        org.junit.Assert.assertTrue(
            com.example.service.OverlayHudManager.tryClaimOfferIfFresh(offerA.platform, sigA, nowMillis = t0)
        )
        // Duplicate read 30s later must be suppressed
        org.junit.Assert.assertFalse(
            com.example.service.OverlayHudManager.tryClaimOfferIfFresh(offerA.platform, sigFlicker, nowMillis = t0 + 30_000L)
        )
        // Same offer after 95s cooldown is allowed again
        org.junit.Assert.assertTrue(
            com.example.service.OverlayHudManager.tryClaimOfferIfFresh(offerA.platform, sigFlicker, nowMillis = t0 + 95_000L)
        )
    }

    @Test
    fun `toggles battery saver pause and shows daily goal bar`() {
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("reader_list")
            .performScrollToNode(hasTestTag("daily_goal_battery_card"))
        composeTestRule.onNodeWithTag("daily_goal_battery_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("shift_pause_toggle_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5000L) {
            runCatching {
                composeTestRule.onNodeWithText("Retomar").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }
        composeTestRule.onNodeWithText("⏸ MODO ECONOMIA").assertIsDisplayed()

        // Resume reading
        composeTestRule.onNodeWithTag("shift_pause_toggle_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5000L) {
            runCatching {
                composeTestRule.onNodeWithText("Pausar").assertIsDisplayed()
                true
            }.getOrDefault(false)
        }

        // Check daily goal input in Settings
        composeTestRule.onNodeWithTag("nav_settings_tab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("daily_goal_input"))
        composeTestRule.onNodeWithTag("daily_goal_input").performScrollTo().assertIsDisplayed()

        // Check quick Meta edit button on ReaderScreen
        composeTestRule.onNodeWithTag("nav_reader_tab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("reader_list")
            .performScrollToNode(hasTestTag("edit_daily_goal_button"))
        composeTestRule.onNodeWithTag("edit_daily_goal_button").assertIsDisplayed()

        // Check floating pill remaining goal formatting & 40dp bubble percentage formatting
        assertEquals(
            "40%",
            com.example.service.OverlayHudManager.buildFloatingBubbleText(
                isReadingActive = true,
                isShiftPaused = false,
                showDailyGoal = true,
                dailyGoalBrl = 250.0,
                todayAcceptedGross = 100.0
            )
        )
        assertEquals(
            "⏸",
            com.example.service.OverlayHudManager.buildFloatingBubbleText(
                isReadingActive = false,
                isShiftPaused = true,
                showDailyGoal = true,
                dailyGoalBrl = 250.0,
                todayAcceptedGross = 100.0
            )
        )
        assertEquals(
            "● GIRO • Falta R$ 150",
            com.example.service.OverlayHudManager.buildFloatingPillText(
                isReadingActive = true,
                isShiftPaused = false,
                showDailyGoal = true,
                dailyGoalBrl = 250.0,
                todayAcceptedGross = 100.0
            )
        )
        assertEquals(
            "⏸ PAUSA • Meta ✓",
            com.example.service.OverlayHudManager.buildFloatingPillText(
                isReadingActive = false,
                isShiftPaused = true,
                showDailyGoal = true,
                dailyGoalBrl = 250.0,
                todayAcceptedGross = 260.0
            )
        )
    }

    @Test
    fun `notification channel uses low importance silent ride_alert_v2 and deletes legacy channel`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        val legacyChannel = android.app.NotificationChannel(
            com.example.service.RideNotificationHelper.CHANNEL_ALERT_LEGACY,
            "Legacy",
            android.app.NotificationManager.IMPORTANCE_HIGH
        )
        manager.createNotificationChannel(legacyChannel)

        com.example.service.RideNotificationHelper.createNotificationChannels(context)

        assertEquals(null, manager.getNotificationChannel(com.example.service.RideNotificationHelper.CHANNEL_ALERT_LEGACY))
        val v2Channel = manager.getNotificationChannel(com.example.service.RideNotificationHelper.CHANNEL_ALERT)
        org.junit.Assert.assertNotNull(v2Channel)
        assertEquals(android.app.NotificationManager.IMPORTANCE_LOW, v2Channel!!.importance)
        assertEquals(null, v2Channel.sound)
        org.junit.Assert.assertFalse(v2Channel.shouldVibrate())
    }

    @Test
    fun `diagnostic copy button in settings copies raw text and extracted calculations`() {
        composeTestRule.waitForIdle()

        // Simulate a ride offer so diagnostic data exists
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

        // Open Settings & click diagnostic copy button
        composeTestRule.onNodeWithTag("nav_settings_tab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_list")
            .performScrollToNode(hasTestTag("copy_last_raw_offer_button"))
        composeTestRule.onNodeWithTag("copy_last_raw_offer_button").performClick()
        composeTestRule.waitForIdle()

        val clipboard = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        org.junit.Assert.assertTrue(copied.contains("DIAGNÓSTICO GIRO LEITOR"))
        org.junit.Assert.assertTrue(copied.contains("Km embarque:"))
        org.junit.Assert.assertTrue(copied.contains("Km viagem:"))
        org.junit.Assert.assertTrue(copied.contains("UberX"))
    }
}

