package com.example

import com.example.domain.OfferCooldown
import com.example.domain.RidePlatform
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferCooldownTest {

    private val t0 = 1_700_000_000_000L
    private val uberFare = "UBER|25.07|10.3"
    private val uberOtherFare = "UBER|41.01|20.3"

    @Test
    fun firstOfferOfPlatformAlwaysShows() {
        val cooldown = OfferCooldown()
        assertTrue(cooldown.shouldShow(RidePlatform.UBER, uberFare, t0))
    }

    @Test
    fun sameOfferDoesNotReshowBeforeTwoMinutes() {
        val cooldown = OfferCooldown()
        cooldown.recordShown(RidePlatform.UBER, uberFare, t0)
        assertFalse(cooldown.shouldShow(RidePlatform.UBER, uberFare, t0 + 10_000L))
        assertFalse(cooldown.shouldShow(RidePlatform.UBER, uberFare, t0 + 119_000L))
        assertTrue(cooldown.shouldShow(RidePlatform.UBER, uberFare, t0 + 121_000L))
    }

    @Test
    fun differentOfferWaitsFiveSecondsAfterPreviousCard() {
        val cooldown = OfferCooldown()
        cooldown.recordShown(RidePlatform.UBER, uberFare, t0)
        // Oferta diferente 3 s depois do card anterior: segura (pisca).
        assertFalse(cooldown.shouldShow(RidePlatform.UBER, uberOtherFare, t0 + 3_000L))
        // 6 s depois: pode mostrar — oferta de verdade não se perde.
        assertTrue(cooldown.shouldShow(RidePlatform.UBER, uberOtherFare, t0 + 6_000L))
    }

    @Test
    fun platformsAreIndependent() {
        val cooldown = OfferCooldown()
        cooldown.recordShown(RidePlatform.UBER, uberFare, t0)
        assertTrue(cooldown.shouldShow(RidePlatform.NINE_NINE, "NINE_NINE|12.0|3.2", t0 + 1_000L))
        assertTrue(cooldown.shouldShow(RidePlatform.INDRIVE, "INDRIVE|10.18|2.1", t0 + 1_000L))
    }

    @Test
    fun emptySignatureNeverBlocked() {
        val cooldown = OfferCooldown()
        cooldown.recordShown(RidePlatform.UBER, uberFare, t0)
        assertTrue(cooldown.shouldShow(RidePlatform.UBER, "", t0 + 1_000L))
    }

    @Test
    fun recordShownMovesTheWindow() {
        val cooldown = OfferCooldown()
        cooldown.recordShown(RidePlatform.UBER, uberFare, t0)
        // Mostrou de novo 2 min depois (nova ocorrência) — a janela anda.
        assertTrue(cooldown.shouldShow(RidePlatform.UBER, uberFare, t0 + 121_000L))
        cooldown.recordShown(RidePlatform.UBER, uberFare, t0 + 121_000L)
        assertFalse(cooldown.shouldShow(RidePlatform.UBER, uberFare, t0 + 121_000L + 10_000L))
    }
}
