package com.example

import com.example.domain.DriverTargets
import com.example.domain.ReadSource
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import com.example.domain.RideShareFormatter
import com.example.domain.RideVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferParserTest {

    private val defaultTargets = DriverTargets(
        minRsPerKm = 1.80,
        idealRsPerKm = 2.50,
        minRsPerHour = 45.0,
        idealRsPerHour = 65.0,
        costPerKm = 0.65,
        includePickupInCalc = true
    )

    @Test
    fun parsesUberOfferWithPickupTripAndAddresses() {
        val sample = """
            UberX
            R$ 26,80
            1,4 km (4 min) até embarque
            Av. Paulista, 1000 - Bela Vista
            8,2 km (18 min) viagem
            Rua dos Pinheiros, 450 - Pinheiros
        """.trimIndent()

        val result = RideOfferParser.parse(sample, defaultTargets, ReadSource.ACCESSIBILITY)
        assertNotNull(result)
        result!!
        assertEquals(RidePlatform.UBER, result.platform)
        assertEquals(26.80, result.totalFare, 0.01)
        assertEquals(9.6, result.totalKm, 0.01)
        assertEquals(22, result.totalMinutes)
        assertEquals(2.79, result.rsPerKm, 0.02)
        assertEquals(73.09, result.rsPerHour, 0.05)
        assertEquals(RideVerdict.OTIMA, result.verdict)
        assertEquals("Av. Paulista, 1000 - Bela Vista", result.originAddress)
        assertEquals("Rua dos Pinheiros, 450 - Pinheiros", result.destinationAddress)

        val mapsUrl = RideShareFormatter.buildGoogleMapsUrl(result.originAddress, result.destinationAddress)
        assertNotNull(mapsUrl)
        assertTrue(mapsUrl!!.contains("google.com/maps/dir/"))
    }

    @Test
    fun parsesMetersAndBonusCorrectly() {
        val sample = """
            iFood Entrega
            R$ 14,50 + R$ 3,00
            850 m (4 min) coleta
            4,15 km (16 min) entrega
        """.trimIndent()

        val result = RideOfferParser.parse(sample, defaultTargets, ReadSource.SCREEN_SHARE)
        assertNotNull(result)
        result!!
        assertEquals(RidePlatform.IFOOD, result.platform)
        assertEquals(17.50, result.totalFare, 0.01)
        assertEquals(5.0, result.totalKm, 0.01)
        assertEquals(20, result.totalMinutes)
        assertEquals(3.50, result.rsPerKm, 0.01)
        assertEquals(52.50, result.rsPerHour, 0.05)
        assertEquals(RideVerdict.BOA, result.verdict)
    }

    @Test
    fun rejectsLowPayOffer() {
        val sample = """
            99Pop
            R$ 11,20
            2,3 km (7 min)
            7,9 km (21 min)
        """.trimIndent()

        val result = RideOfferParser.parse(sample, defaultTargets, ReadSource.MANUAL_PASTE)
        assertNotNull(result)
        result!!
        assertEquals(RidePlatform.NINE_NINE, result.platform)
        assertEquals(RideVerdict.RECUSAR, result.verdict)
    }

    @Test
    fun ignoresNonRideText() {
        val sample = "Configurações de áudio e Bluetooth conectado"
        val result = RideOfferParser.parse(sample, defaultTargets, ReadSource.ACCESSIBILITY)
        assertNull(result)
    }

    @Test
    fun ignoresSpeedRateAndWalletNoise() {
        val sample = """
            UberX
            Hoje: R$ 245,00
            Velocidade 60 km/h
            R$ 22,50
            R$ 2,25/km
            1,5 km (4 min)
            8,5 km (16 min)
        """.trimIndent()

        val result = RideOfferParser.parse(sample, defaultTargets, ReadSource.SCREEN_SHARE)
        assertNotNull(result)
        result!!
        assertEquals(22.50, result.totalFare, 0.01)
        assertEquals(10.0, result.totalKm, 0.01)
        assertEquals(20, result.totalMinutes)
    }

    @Test
    fun isolatesSplitScreenLeftAndRightAppsWithoutMixingValues() {
        val blocks = listOf(
            com.example.service.OcrTextBlockBox("UberX\nR$ 32,00", left = 40, top = 120, right = 420, bottom = 220),
            com.example.service.OcrTextBlockBox("1,5 km (4 min)\n8,5 km (16 min)", left = 40, top = 250, right = 430, bottom = 360),
            com.example.service.OcrTextBlockBox("99Pop\nR$ 12,00", left = 620, top = 130, right = 980, bottom = 220),
            com.example.service.OcrTextBlockBox("2,0 km (6 min)\n8,0 km (24 min)", left = 620, top = 260, right = 990, bottom = 360)
        )

        val panels = com.example.service.OcrHelper.splitBlocksIntoPanels(blocks, width = 1080, height = 720)
        assertEquals(2, panels.size)

        val leftRide = RideOfferParser.parse(panels[0], defaultTargets, ReadSource.SCREEN_SHARE)!!
        val rightRide = RideOfferParser.parse(panels[1], defaultTargets, ReadSource.SCREEN_SHARE)!!

        assertEquals(RidePlatform.UBER, leftRide.platform)
        assertEquals(32.00, leftRide.totalFare, 0.01)
        assertEquals(RideVerdict.OTIMA, leftRide.verdict)

        assertEquals(RidePlatform.NINE_NINE, rightRide.platform)
        assertEquals(12.00, rightRide.totalFare, 0.01)
        assertEquals(RideVerdict.RECUSAR, rightRide.verdict)
    }

    @Test
    fun parsesPassengerRatingAndAppliesRatingTargets() {
        val goodPayLowRating = """
            UberX
            R$ 28,00
            ★ 4,55
            2,0 km (5 min)
            8,0 km (15 min)
        """.trimIndent()

        val result = RideOfferParser.parse(goodPayLowRating, defaultTargets, ReadSource.ACCESSIBILITY)!!
        assertEquals(4.55, result.passengerRating ?: 0.0, 0.01)
        assertEquals(com.example.domain.RatingStatus.LOW, RideOfferParser.evaluateRatingStatus(result.passengerRating, defaultTargets))
        // Even though R$ 2,80/km and R$ 84/h, rating 4.55 < min 4.70 downgrades verdict to ATENCAO
        assertEquals(RideVerdict.ATENCAO, result.verdict)

        val highRatingSample = """
            99Pop
            R$ 28,00
            4,92 (110)
            2,0 km (5 min)
            8,0 km (15 min)
        """.trimIndent()

        val goodResult = RideOfferParser.parse(highRatingSample, defaultTargets, ReadSource.ACCESSIBILITY)!!
        assertEquals(4.92, goodResult.passengerRating ?: 0.0, 0.01)
        assertEquals(com.example.domain.RatingStatus.GOOD, RideOfferParser.evaluateRatingStatus(goodResult.passengerRating, defaultTargets))
        assertEquals(RideVerdict.OTIMA, goodResult.verdict)
    }
}
