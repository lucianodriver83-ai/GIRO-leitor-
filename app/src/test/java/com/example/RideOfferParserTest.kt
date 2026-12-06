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
            Rua Augusta, 200 - Consolação
            4,15 km (16 min) entrega
            Alameda Santos, 900 - Cerqueira César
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
            Av. Rebouças, 500 - Pinheiros
            8,5 km (16 min)
            Rua Oscar Freire, 800 - Jardins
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
            com.example.service.OcrTextBlockBox("1,5 km (4 min)\nAv. Paulista, 1000\n8,5 km (16 min)\nRua Vergueiro, 2100", left = 40, top = 250, right = 430, bottom = 360),
            com.example.service.OcrTextBlockBox("99Pop\nR$ 12,00", left = 620, top = 130, right = 980, bottom = 220),
            com.example.service.OcrTextBlockBox("2,0 km (6 min)\nAv. Brasil, 400\n8,0 km (24 min)\nRua Augusta, 1500", left = 620, top = 260, right = 990, bottom = 360)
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
            Av. Paulista, 900 - Bela Vista
            8,0 km (15 min)
            Rua Haddock Lobo, 300 - Cerqueira César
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
            Bela Vista
            8,0 km (15 min)
            Pinheiros
        """.trimIndent()

        val goodResult = RideOfferParser.parse(highRatingSample, defaultTargets, ReadSource.ACCESSIBILITY)!!
        assertEquals(4.92, goodResult.passengerRating ?: 0.0, 0.01)
        assertEquals(com.example.domain.RatingStatus.GOOD, RideOfferParser.evaluateRatingStatus(goodResult.passengerRating, defaultTargets))
        assertEquals(RideVerdict.OTIMA, goodResult.verdict)
    }

    @Test
    fun automaticReadersIgnoreActiveTripsNavigationAndIdleScreens() {
        val activeTripScreen = """
            Uber
            Passageiro a bordo
            Finalizar viagem
            4,2 km (11 min)
            R$ 18,90
            Rua das Flores, 120 - Centro
        """.trimIndent()
        assertNull(RideOfferParser.parse(activeTripScreen, defaultTargets, ReadSource.ACCESSIBILITY))
        assertNull(RideOfferParser.parse(activeTripScreen, defaultTargets, ReadSource.SCREEN_SHARE))

        val navigationScreen = """
            99Motorista
            Em 250 m, vire à direita na Av. Brasil
            3,8 km • 9 min
            + R$ 4,00
        """.trimIndent()
        assertNull(RideOfferParser.parse(navigationScreen, defaultTargets, ReadSource.ACCESSIBILITY))
        assertNull(RideOfferParser.parse(navigationScreen, defaultTargets, ReadSource.SCREEN_SHARE))

        val idleOnlineScreen = """
            Uber Driver
            Você está online
            Procurando corridas
            Ir para área de alta demanda • 2,4 km
            R$ 12,00
            Ficar offline
        """.trimIndent()
        assertNull(RideOfferParser.parse(idleOnlineScreen, defaultTargets, ReadSource.ACCESSIBILITY))
        assertNull(RideOfferParser.parse(idleOnlineScreen, defaultTargets, ReadSource.SCREEN_SHARE))

        val noOriginDestAddresses = """
            UberX
            R$ 28,00
            4,95 ★
            2,0 km (5 min)
            8,0 km (15 min)
        """.trimIndent()
        assertNull(RideOfferParser.parse(noOriginDestAddresses, defaultTargets, ReadSource.ACCESSIBILITY))
        assertNull(RideOfferParser.parse(noOriginDestAddresses, defaultTargets, ReadSource.SCREEN_SHARE))

        val onlyOneAddressWithoutOfferButton = """
            99Pop
            R$ 24,00
            1,5 km (4 min)
            Av. Paulista, 1000 - Bela Vista
            6,5 km (15 min)
        """.trimIndent()
        assertNull(RideOfferParser.parse(onlyOneAddressWithoutOfferButton, defaultTargets, ReadSource.ACCESSIBILITY))
        assertNull(RideOfferParser.parse(onlyOneAddressWithoutOfferButton, defaultTargets, ReadSource.SCREEN_SHARE))

        // Manual paste still works for partial/quick calculations
        assertNotNull(RideOfferParser.parse(onlyOneAddressWithoutOfferButton, defaultTargets, ReadSource.MANUAL_PASTE))
    }

    @Test
    fun automaticReadersIgnoreGiroLeitorUiAndCompletedReceipts() {
        val giroLeitorOverlayOrCard = """
            Giro Leitor
            Uber • R$ 26,80
            GANHO / KM
            R$ 2,79/km
            Av. Paulista, 1000 - Bela Vista
            Rua dos Pinheiros, 450 - Pinheiros
            9,6 km • 22 min
            Arraste para mover • Toque para fechar
        """.trimIndent()
        assertNull(RideOfferParser.parse(giroLeitorOverlayOrCard, defaultTargets, ReadSource.SCREEN_SHARE))
        assertNull(RideOfferParser.parse(giroLeitorOverlayOrCard, defaultTargets, ReadSource.ACCESSIBILITY))

        val completedTripReceipt = """
            Uber
            Viagem concluída
            Você ganhou R$ 26,80
            1,4 km (4 min)
            Av. Paulista, 1000 - Bela Vista
            8,2 km (18 min)
            Rua dos Pinheiros, 450 - Pinheiros
        """.trimIndent()
        assertNull(RideOfferParser.parse(completedTripReceipt, defaultTargets, ReadSource.ACCESSIBILITY))
        assertNull(RideOfferParser.parse(completedTripReceipt, defaultTargets, ReadSource.SCREEN_SHARE))
    }

    @Test
    fun automaticReadersStillParseQueuedOfferOverActiveOrOnlineScreen() {
        val queuedOfferOverTrip = """
            Você está online
            Nova corrida UberX
            R$ 29,40
            ★ 4,91
            1,6 km (4 min) até embarque
            Av. Paulista, 1000 - Bela Vista
            7,8 km (16 min)
            Rua dos Pinheiros, 450 - Pinheiros
            Aceitar
            Recusar
        """.trimIndent()

        val parsedAcc = RideOfferParser.parse(queuedOfferOverTrip, defaultTargets, ReadSource.ACCESSIBILITY)
        val parsedOcr = RideOfferParser.parse(queuedOfferOverTrip, defaultTargets, ReadSource.SCREEN_SHARE)
        assertNotNull(parsedAcc)
        assertNotNull(parsedOcr)
        assertEquals(RidePlatform.UBER, parsedAcc!!.platform)
        assertEquals(29.40, parsedAcc.totalFare, 0.01)
    }

    @Test
    fun parsesRealOfferWithPaymentBadgeBetweenKmAndNeighborhoodOrSingleAddressWithAceitar() {
        val offerWithBadgesBetweenLines = """
            99Pop
            R$ 23,40
            ★ 4,88
            1,3 km (4 min)
            Dinheiro
            Bela Vista
            7,2 km (16 min)
            Pinheiros
            Aceitar
        """.trimIndent()
        val parsed = RideOfferParser.parse(offerWithBadgesBetweenLines, defaultTargets, ReadSource.ACCESSIBILITY)
        assertNotNull(parsed)
        assertEquals("Bela Vista", parsed!!.originAddress)
        assertEquals("Pinheiros", parsed.destinationAddress)

        // Compact phone offer where OCR caught 1 address + pickup/trip km + Aceitar
        val compactPhoneOffer = """
            UberX
            R$ 24,00
            1,5 km (4 min)
            Av. Paulista, 1000 - Bela Vista
            6,5 km (15 min)
            Aceitar
        """.trimIndent()
        assertNotNull(RideOfferParser.parse(compactPhoneOffer, defaultTargets, ReadSource.SCREEN_SHARE))

        // Without Aceitar/Recusar/Ofereça, 1 address alone is still rejected automatically
        val withoutActionButton = """
            UberX
            R$ 24,00
            1,5 km (4 min)
            Av. Paulista, 1000 - Bela Vista
            6,5 km (15 min)
        """.trimIndent()
        assertNull(RideOfferParser.parse(withoutActionButton, defaultTargets, ReadSource.SCREEN_SHARE))
    }

    @Test
    fun parsesSplitCurrencyNodesAndStandalone99AndOcrDroppedCurrency() {
        val splitAccessibilityNodes = """
            99
            Você está online
            R$
            25,80
            1,4 km
            4 min
            Av. Paulista, 1000
            8,6 km
            18 min
            Rua Augusta, 400
            Confirmar
        """.trimIndent()
        val parsedAcc = RideOfferParser.parse(splitAccessibilityNodes, defaultTargets, ReadSource.ACCESSIBILITY)
        assertNotNull(parsedAcc)
        assertEquals(RidePlatform.NINE_NINE, parsedAcc!!.platform)
        assertEquals(25.80, parsedAcc.totalFare, 0.01)

        // OCR dropped "R$" next to bright card, but Aceitar + address + km are present
        val ocrDroppedSymbol = """
            UberX
            27,50
            ★ 4,90
            1,5 km (4 min)
            Av. Brasil, 200
            8,5 km (16 min)
            Rua Pinheiros, 500
            Aceitar
        """.trimIndent()
        val parsedOcr = RideOfferParser.parse(ocrDroppedSymbol, defaultTargets, ReadSource.SCREEN_SHARE)
        assertNotNull(parsedOcr)
        assertEquals(27.50, parsedOcr!!.totalFare, 0.01)
    }

    @Test
    fun parsesGanhoEstimadoAndPaymentBadgeBetweenDistanceAndNeighborhood() {
        val sample = """
            Ganho estimado: R$ 24,90
            ★ 4,94
            1,2 km (3 min)
            Pagamento em dinheiro
            Moema
            7,8 km (17 min)
            Vila Olímpia
            Fazer oferta
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            rawText = sample,
            targets = defaultTargets,
            source = ReadSource.ACCESSIBILITY,
            packageName = "com.app99.driver"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.NINE_NINE, parsed.platform)
        assertEquals(24.90, parsed.totalFare, 0.01)
        assertEquals("Moema", parsed.originAddress)
        assertEquals("Vila Olímpia", parsed.destinationAddress)
    }

    @Test
    fun parsesStackedNeighborhoodsWalletTwoLinesOcrSpaceAndReadAllApps() {
        // 1. Stacked Origin + Destination after metric lines (99Pop / inDrive layout)
        val stacked99Negocia = """
            Negocia
            R $ 22,50
            1,4 km (4 min)
            6,8 km (16 min)
            Pagamento no app
            Jardim América
            Centro
            Aceitar
        """.trimIndent()
        val parsed99 = RideOfferParser.parse(stacked99Negocia, defaultTargets, ReadSource.SCREEN_SHARE)
        assertNotNull(parsed99)
        parsed99!!
        assertEquals(RidePlatform.NINE_NINE, parsed99.platform)
        assertEquals(22.50, parsed99.totalFare, 0.01)
        assertEquals("Jardim América", parsed99.originAddress)
        assertEquals("Centro", parsed99.destinationAddress)

        // 2. Two-line wallet header ("Ganhos\nR$ 185,00") must NOT override ride fare
        val twoLineWalletHeader = """
            UberX
            Ganhos
            R$ 185,00
            R$ 21,90
            ★ 4,90
            1,5 km (4 min)
            Av. Paulista, 1000 - Bela Vista
            7,5 km (16 min)
            Rua Augusta, 400 - Consolação
            Aceitar
        """.trimIndent()
        val parsedUber = RideOfferParser.parse(twoLineWalletHeader, defaultTargets, ReadSource.SCREEN_SHARE)
        assertNotNull(parsedUber)
        assertEquals(21.90, parsedUber!!.totalFare, 0.01)

        // 3. Regional app (GENERIC platform) only read automatically when readAllApps = true
        val regionalAppOffer = """
            BoraJá
            R$ 26,00
            1,2 km (3 min)
            Av. Brasil, 500
            8,8 km (19 min)
            Rua das Flores, 200
            Aceitar
        """.trimIndent()
        assertNull(RideOfferParser.parse(regionalAppOffer, defaultTargets.copy(readAllApps = false), ReadSource.ACCESSIBILITY))
        assertNotNull(RideOfferParser.parse(regionalAppOffer, defaultTargets.copy(readAllApps = true), ReadSource.ACCESSIBILITY))
    }

    @Test
    fun provesExactMathFormulasOrderOfDurationsAndNoiseExclusion() {
        // Total = 40,00; pickup = 2,0 km (4 min); trip = 14,0 km (1 h 16 min = 76 min)
        // totalKm = 16,0 km; totalMinutes = 80 min (1.3333 h)
        // R$/km = 40 / 16 = 2.50
        // Líquido = 40 - (16 * 0.75) = 28.00
        // R$/hora = 40 / (80 / 60) = 30.00
        val customTargets = defaultTargets.copy(
            useDetailedExpenseCalc = false,
            costPerKm = 0.75,
            includePickupInCalc = true
        )
        val sample = """
            UberX
            Saldo do dia: R$ 310,00
            Velocidade 78 km/h
            R$ 40,00
            R$ 3,10/km
            2,0 km (4 min) até embarque
            Av. Paulista, 1000 - Bela Vista
            14,0 km (1 h 16 min) viagem
            Aeroporto de Congonhas - Vila Congonhas
            Aceitar
        """.trimIndent()

        val parsed = RideOfferParser.parse(sample, customTargets, ReadSource.ACCESSIBILITY)
        assertNotNull(parsed)
        parsed!!
        assertEquals(40.00, parsed.totalFare, 0.001)
        assertEquals(2.0, parsed.pickupKm, 0.001)
        assertEquals(14.0, parsed.tripKm, 0.001)
        assertEquals(16.0, parsed.totalKm, 0.001)
        assertEquals(4, parsed.pickupMinutes)
        assertEquals(76, parsed.tripMinutes)
        assertEquals(80, parsed.totalMinutes)
        assertEquals(2.50, parsed.rsPerKm, 0.001)
        assertEquals(12.00, parsed.estimatedCost, 0.001)
        assertEquals(28.00, parsed.netProfit, 0.001)
        assertEquals(30.00, parsed.rsPerHour, 0.01)
        assertEquals(false, parsed.hasIncompleteData)
        assertEquals(false, parsed.isFareUncertain)
    }

    @Test
    fun flagsDadosIncompletosWhenOnlyOneDistanceOrTimePairAppears() {
        val singlePairOffer = """
            99Pop
            R$ 24,00
            8,0 km (20 min)
            Av. Paulista, 1000 - Bela Vista
            Rua Augusta, 900 - Consolação
            Aceitar
        """.trimIndent()

        val parsed = RideOfferParser.parse(singlePairOffer, defaultTargets, ReadSource.ACCESSIBILITY)
        assertNotNull(parsed)
        parsed!!
        assertTrue(parsed.hasIncompleteData)
        assertEquals(0.0, parsed.pickupKm, 0.001)
        assertEquals(8.0, parsed.tripKm, 0.001)
        assertEquals(20, parsed.totalMinutes)
    }

    @Test
    fun indriveIgnoresCounterOfferButtonsAndMarksUncertainWhenAmbiguous() {
        // Case 1: Passenger main offer R$ 22,00 above + counter-offer buttons below (higher values R$ 25, R$ 28, R$ 31)
        val clearInDriveOffer = """
            inDrive
            R$ 22,00
            ★ 4,90
            1,5 km (4 min)
            Av. Brasil, 200 - Jardim América
            6,5 km (16 min)
            Rua Vergueiro, 1500 - Vila Mariana
            Ofereça sua tarifa
            R$ 25
            R$ 28
            R$ 31
        """.trimIndent()
        val parsedClear = RideOfferParser.parse(clearInDriveOffer, defaultTargets, ReadSource.ACCESSIBILITY)
        assertNotNull(parsedClear)
        parsedClear!!
        assertEquals(RidePlatform.INDRIVE, parsedClear.platform)
        assertEquals(false, parsedClear.isFareUncertain)
        assertEquals(22.00, parsedClear.totalFare, 0.01)

        // Case 2: Explicit "Aceitar por R$ 23,50" with horizontal counter-offer chip bar
        val chipBarInDrive = """
            inDrive
            1,2 km (4 min)
            Centro
            7,8 km (16 min)
            Pinheiros
            R$ 26,00  R$ 28,00  R$ 30,00
            Aceitar por R$ 23,50
        """.trimIndent()
        val parsedChips = RideOfferParser.parse(chipBarInDrive, defaultTargets, ReadSource.SCREEN_SHARE)
        assertNotNull(parsedChips)
        parsedChips!!
        assertEquals(false, parsedChips.isFareUncertain)
        assertEquals(23.50, parsedChips.totalFare, 0.01)

        // Case 3: Ambiguous conflicting primary values on inDrive -> "valor incerto", no math computed
        val ambiguousInDrive = """
            inDrive
            R$ 21,00
            R$ 31,00
            1,5 km (4 min)
            Av. Brasil, 200 - Jardim América
            6,5 km (16 min)
            Rua Vergueiro, 1500 - Vila Mariana
            Aceitar
        """.trimIndent()
        val parsedUncertain = RideOfferParser.parse(ambiguousInDrive, defaultTargets, ReadSource.ACCESSIBILITY)
        assertNotNull(parsedUncertain)
        parsedUncertain!!
        assertTrue(parsedUncertain.isFareUncertain)
        assertEquals(0.0, parsedUncertain.totalFare, 0.001)
        assertEquals(0.0, parsedUncertain.rsPerKm, 0.001)
        assertEquals(0.0, parsedUncertain.rsPerHour, 0.001)
        assertEquals(0.0, parsedUncertain.netProfit, 0.001)
    }

    @Test
    fun nineNineIgnoresPromoBonusGoalAndDailyBalanceBanners() {
        val ninetyNineWithPromos = """
            99Pop
            Saldo do dia: R$ 192,40
            Promoção da semana: ganhe + R$ 65,00 extra em 10 corridas
            Meta diária: R$ 280,00
            Bônus R$ 45,00
            Ganhe até R$ 80,00
            R$ 19,50
            ★ 4,88
            1,5 km (4 min)
            Moema
            6,5 km (16 min)
            Itaim Bibi
            Aceitar
        """.trimIndent()
        val parsed = RideOfferParser.parse(ninetyNineWithPromos, defaultTargets, ReadSource.ACCESSIBILITY)
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.NINE_NINE, parsed.platform)
        assertEquals(19.50, parsed.totalFare, 0.01)
        assertEquals(0.0, parsed.bonusBrl, 0.01)

        // Ride-specific bonus "+ R$ 4,00 dinâmico" counts while promo banner is ignored
        val ninetyNineRideBonus = """
            99Pop
            Ganhe extra + R$ 50,00 no desafio
            R$ 19,50
            + R$ 4,00 dinâmico
            1,5 km (4 min)
            Moema
            6,5 km (16 min)
            Itaim Bibi
            Aceitar
        """.trimIndent()
        val parsedWithRideBonus = RideOfferParser.parse(ninetyNineRideBonus, defaultTargets, ReadSource.ACCESSIBILITY)
        assertNotNull(parsedWithRideBonus)
        parsedWithRideBonus!!
        assertEquals(23.50, parsedWithRideBonus.totalFare, 0.01)
        assertEquals(4.00, parsedWithRideBonus.bonusBrl, 0.01)
    }

    @Test
    fun buildsDiagnosticTextPreservingRawOrderAndExtractedFields() {
        val raw = "inDrive\nR$ 24,00\n1,5 km (5 min)\nCentro\n6,5 km (15 min)\nPinheiros\nOfereça sua tarifa\nR$ 27"
        val parsed = RideOfferParser.parse(raw, defaultTargets, ReadSource.ACCESSIBILITY, packageName = "sinet.startup.inDriver")!!
        val diag = com.example.domain.OfferDiagnosticRecord(
            packageName = "sinet.startup.inDriver",
            source = ReadSource.ACCESSIBILITY,
            platform = RidePlatform.INDRIVE,
            rawText = raw,
            parsedRide = parsed
        )
        val formatted = RideShareFormatter.buildDiagnosticText(diag, parsed)!!
        assertTrue(formatted.contains("sinet.startup.inDriver"))
        assertTrue(formatted.contains("Km embarque: 1,50 km"))
        assertTrue(formatted.contains("Km viagem: 6,50 km"))
        assertTrue(formatted.contains("Minutos totais: 20 min"))
        assertTrue(formatted.contains(raw))
    }

    @Test
    fun parsesRealWorldBrazilianUber99AndInDriveEdgeCases() {
        // 1. inDrive with house number "99" in address, BRL currency, and counter-offer chips after "Aceitar"
        val indriveWithStreet99AndTrailingChips = """
            inDrive
            1,4 km (4 min)
            Av Brasil 99
            6,6 km (16 min)
            Rua Augusta 450
            BRL 24,00
            Aceitar
            R$ 27
            R$ 30
            R$ 33
        """.trimIndent()
        val parsedInDrive = RideOfferParser.parse(
            rawText = indriveWithStreet99AndTrailingChips,
            targets = defaultTargets,
            source = ReadSource.ACCESSIBILITY,
            packageName = "sinet.startup.inDriver"
        )!!
        assertEquals(RidePlatform.INDRIVE, parsedInDrive.platform)
        assertEquals(false, parsedInDrive.isFareUncertain)
        assertEquals(24.00, parsedInDrive.totalFare, 0.01)
        assertEquals("Av Brasil 99", parsedInDrive.originAddress)
        assertEquals("Rua Augusta 450", parsedInDrive.destinationAddress)

        // 2. Active Uber offer popup over background map header mentioning "Última viagem"
        val offerOverSummaryHeader = """
            Última viagem: R$ 15,00
            Ganhe R$ 28,00
            ★ 4,90
            1,2 km (4 min) até o passageiro
            Av. Paulista, 1000
            6,8 km (16 min)
            Rua Pinheiros, 300
            Aceitar
        """.trimIndent()
        val parsedUber = RideOfferParser.parse(
            rawText = offerOverSummaryHeader,
            targets = defaultTargets,
            source = ReadSource.ACCESSIBILITY,
            packageName = "com.ubercab.driver"
        )!!
        assertEquals(RidePlatform.UBER, parsedUber.platform)
        assertEquals(28.00, parsedUber.totalFare, 0.01)

        // 3. 99 Brazil package com.didi.brazil.driver
        val didi99Sample = """
            R$ 21,60
            1,5 km (4 min)
            Bela Vista
            6,5 km (16 min)
            Pinheiros
            Corresponder
        """.trimIndent()
        val parsed99 = RideOfferParser.parse(
            rawText = didi99Sample,
            targets = defaultTargets,
            source = ReadSource.ACCESSIBILITY,
            packageName = "com.didi.brazil.driver"
        )!!
        assertEquals(RidePlatform.NINE_NINE, parsed99.platform)
        assertEquals(21.60, parsed99.totalFare, 0.01)
    }
}
