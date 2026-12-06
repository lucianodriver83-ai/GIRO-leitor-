package com.example

import com.example.domain.DriverTargets
import com.example.domain.ReadSource
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import com.example.domain.RideShareFormatter
import com.example.domain.RideVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    // Referências do Luciano (06/12/2026): tarifa mínima R$ 2,00/km,
    // meta R$ 57/h, custo R$ 0,99/km.
    private val lucianoTargets = DriverTargets(
        minRsPerKm = 2.00,
        idealRsPerKm = 2.50,
        minRsPerHour = 57.0,
        idealRsPerHour = 65.0,
        costPerKm = 0.99,
        useDetailedExpenseCalc = false,
        includePickupInCalc = true
    )

    @Test
    fun parsesUberExclusiveOfferWithSummaryLineFirst() {
        // Oferta real UberX Exclusivo (print do Luciano, 06/12/2026): a primeira
        // linha "31 min • 12.5 km" é o TOTAL da corrida, e não o embarque.
        // Sem o tratamento da linha-resumo, o leitor lia embarque 12,5 km / 31 min
        // e mostrava R$ 2,21/km e R$ 51,53/h ("MAIS OU MENOS") em vez dos
        // valores certos (R$ 2,40/km e R$ 58,17/h, "BOA").
        val sample = """
            UberX
            Exclusivo
            R$ 30,06
            31 min • 12.5 km • Est. de R$2,40/km
            +R$ 2,50 incluído
            4 min • 1.1 km
            Rua Manoel de Abreu, Vila Arbame, Ferraz de Vasconcelos
            4,86 (3958)
            27 minutos • 11.4 km
            R. Cajueiro, 194, Revista, Suzano
            Aceitar
        """.trimIndent()

        val result = RideOfferParser.parse(
            sample, defaultTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(result)
        result!!
        assertEquals(RidePlatform.UBER, result.platform)
        assertEquals(30.06, result.totalFare, 0.01)
        assertEquals(0.0, result.bonusBrl, 0.01)
        assertEquals(1.1, result.pickupKm, 0.01)
        assertEquals(11.4, result.tripKm, 0.01)
        assertEquals(12.5, result.totalKm, 0.01)
        assertEquals(4, result.pickupMinutes)
        assertEquals(27, result.tripMinutes)
        assertEquals(31, result.totalMinutes)
        assertEquals(2.40, result.rsPerKm, 0.02)
        assertEquals(58.17, result.rsPerHour, 0.05)
        assertEquals(RideVerdict.BOA, result.verdict)
        assertEquals(4.86, result.passengerRating ?: 0.0, 0.01)
        assertEquals("Rua Manoel de Abreu, Vila Arbame, Ferraz de Vasconcelos", result.originAddress)
        assertEquals("R. Cajueiro, 194, Revista, Suzano", result.destinationAddress)
    }

    @Test
    fun parsesUberExclusiveOfferWithCommaDecimals() {
        // Mesma oferta, com vírgula decimal ("12,5 km") — tem que dar igual.
        val sample = """
            UberX
            Exclusivo
            R$ 30,06
            31 min • 12,5 km • Est. de R$ 2,40/km
            +R$ 2,50 incluído
            4 min • 1,1 km
            Rua Manoel de Abreu, Vila Arbame, Ferraz de Vasconcelos
            4,86 (3958)
            27 minutos • 11,4 km
            R. Cajueiro, 194, Revista, Suzano
            Aceitar
        """.trimIndent()

        val result = RideOfferParser.parse(
            sample, defaultTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(result)
        result!!
        assertEquals(30.06, result.totalFare, 0.01)
        assertEquals(1.1, result.pickupKm, 0.01)
        assertEquals(11.4, result.tripKm, 0.01)
        assertEquals(12.5, result.totalKm, 0.01)
        assertEquals(31, result.totalMinutes)
        assertEquals(2.40, result.rsPerKm, 0.02)
        assertEquals(58.17, result.rsPerHour, 0.05)
    }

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

        val result = RideOfferParser.parse(sample, defaultTargets, ReadSource.ACCESSIBILITY)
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

        val result = RideOfferParser.parse(sample, defaultTargets, ReadSource.ACCESSIBILITY)
        assertNotNull(result)
        result!!
        assertEquals(22.50, result.totalFare, 0.01)
        assertEquals(10.0, result.totalKm, 0.01)
        assertEquals(20, result.totalMinutes)
    }

    @Test
    fun isolatesSplitScreenLeftAndRightAppsWithoutMixingValues() {
        // Rodada 5: o divisor de painéis do OCR foi removido junto com a
        // captura de tela — em tela dividida, a acessibilidade entrega
        // cada janela (Uber à esquerda, 99 à direita) como um texto
        // separado. O parser continua sem misturar os valores de um
        // painel com os do outro: cada texto vira a sua corrida.
        val leftPane = """
            UberX
            R$ 32,00
            1,5 km (4 min)
            Av. Paulista, 1000
            8,5 km (16 min)
            Rua Vergueiro, 2100
        """.trimIndent()
        val rightPane = """
            99Pop
            R$ 12,00
            2,0 km (6 min)
            Av. Brasil, 400
            8,0 km (24 min)
            Rua Augusta, 1500
        """.trimIndent()

        val leftRide = RideOfferParser.parse(leftPane, defaultTargets, ReadSource.ACCESSIBILITY)!!
        val rightRide = RideOfferParser.parse(rightPane, defaultTargets, ReadSource.ACCESSIBILITY)!!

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
        assertNull(RideOfferParser.parse(activeTripScreen, defaultTargets, ReadSource.ACCESSIBILITY))

        val navigationScreen = """
            99Motorista
            Em 250 m, vire à direita na Av. Brasil
            3,8 km • 9 min
            + R$ 4,00
        """.trimIndent()
        assertNull(RideOfferParser.parse(navigationScreen, defaultTargets, ReadSource.ACCESSIBILITY))
        assertNull(RideOfferParser.parse(navigationScreen, defaultTargets, ReadSource.ACCESSIBILITY))

        val idleOnlineScreen = """
            Uber Driver
            Você está online
            Procurando corridas
            Ir para área de alta demanda • 2,4 km
            R$ 12,00
            Ficar offline
        """.trimIndent()
        assertNull(RideOfferParser.parse(idleOnlineScreen, defaultTargets, ReadSource.ACCESSIBILITY))
        assertNull(RideOfferParser.parse(idleOnlineScreen, defaultTargets, ReadSource.ACCESSIBILITY))

        val noOriginDestAddresses = """
            UberX
            R$ 28,00
            4,95 ★
            2,0 km (5 min)
            8,0 km (15 min)
        """.trimIndent()
        assertNull(RideOfferParser.parse(noOriginDestAddresses, defaultTargets, ReadSource.ACCESSIBILITY))
        assertNull(RideOfferParser.parse(noOriginDestAddresses, defaultTargets, ReadSource.ACCESSIBILITY))

        val onlyOneAddressWithoutOfferButton = """
            99Pop
            R$ 24,00
            1,5 km (4 min)
            Av. Paulista, 1000 - Bela Vista
            6,5 km (15 min)
        """.trimIndent()
        assertNull(RideOfferParser.parse(onlyOneAddressWithoutOfferButton, defaultTargets, ReadSource.ACCESSIBILITY))
        assertNull(RideOfferParser.parse(onlyOneAddressWithoutOfferButton, defaultTargets, ReadSource.ACCESSIBILITY))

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
        assertNull(RideOfferParser.parse(giroLeitorOverlayOrCard, defaultTargets, ReadSource.ACCESSIBILITY))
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
        assertNull(RideOfferParser.parse(completedTripReceipt, defaultTargets, ReadSource.ACCESSIBILITY))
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
        val parsedOcr = RideOfferParser.parse(queuedOfferOverTrip, defaultTargets, ReadSource.ACCESSIBILITY)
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
        assertNotNull(RideOfferParser.parse(compactPhoneOffer, defaultTargets, ReadSource.ACCESSIBILITY))

        // Without Aceitar/Recusar/Ofereça, 1 address alone is still rejected automatically
        val withoutActionButton = """
            UberX
            R$ 24,00
            1,5 km (4 min)
            Av. Paulista, 1000 - Bela Vista
            6,5 km (15 min)
        """.trimIndent()
        assertNull(RideOfferParser.parse(withoutActionButton, defaultTargets, ReadSource.ACCESSIBILITY))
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
        val parsedOcr = RideOfferParser.parse(ocrDroppedSymbol, defaultTargets, ReadSource.ACCESSIBILITY)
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
        val parsed99 = RideOfferParser.parse(stacked99Negocia, defaultTargets, ReadSource.ACCESSIBILITY)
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
        val parsedUber = RideOfferParser.parse(twoLineWalletHeader, defaultTargets, ReadSource.ACCESSIBILITY)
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
        // Depois da correção do inDrive (06/12/2026): dados incompletos não
        // geram R$/km, R$/h, lucro nem veredito — o "R$ 540,00/h ÓTIMA" de
        // 1 trecho só não pode mais acontecer.
        assertEquals(0.0, parsed.rsPerKm, 0.001)
        assertEquals(0.0, parsed.rsPerHour, 0.001)
        assertEquals(0.0, parsed.netProfit, 0.001)
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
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
        val parsedChips = RideOfferParser.parse(chipBarInDrive, defaultTargets, ReadSource.ACCESSIBILITY)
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

    @Test
    fun inDrive27AccessibilityShowsIncompleteWithoutRatesOrVerdict() {
        // Foto 1000146339 (print do Luciano, 06/12/2026): a bolha mostrava
        // "Dados incompletos" E AO MESMO TEMPO "R$ 14,21/km", "R$ 540,00/h"
        // e "ÓTIMA" — calculados de um trecho só (1,9 km • 3 min). Os
        // rótulos do mapa (6 min / 1,9 km e 38 min / 12,4 km) não estão na
        // árvore de acessibilidade: só o cartão chega ao leitor. Depois da
        // correção, 1 trecho só = sem R$/km, sem R$/h, sem selo de veredito.
        val sample = """
            Pedido de viagem
            R$ 1,9/km ~1,9 km
            R$ 27
            katia
            4.83
            (119)
            3 min.
            Rua Cláudio Ptolomeu 968 (Jardim Coimbra)
            Rua Manoel de Castilho, 218 (Itaim Paulista, São Paulo - SP)
            PIX
            Aceitar por R$ 27
            Ofereça sua tarifa
            R$ 30
            R$ 33
            R$ 36
            Fechar
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.ACCESSIBILITY, "sinet.startup.inDriver"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.INDRIVE, parsed.platform)
        assertEquals(27.00, parsed.totalFare, 0.01)
        assertTrue(parsed.hasIncompleteData)
        assertEquals(0.0, parsed.pickupKm, 0.001)
        assertEquals(1.9, parsed.tripKm, 0.01)
        assertEquals(0, parsed.pickupMinutes)
        assertEquals(3, parsed.tripMinutes)
        assertEquals(0.0, parsed.rsPerKm, 0.001)
        assertEquals(0.0, parsed.rsPerHour, 0.001)
        assertEquals(0.0, parsed.netProfit, 0.001)
        // Veredito interno neutro; a bolha esconde o selo quando incompleto.
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
        assertEquals(4.83, parsed.passengerRating ?: 0.0, 0.01)
        assertEquals("Rua Cláudio Ptolomeu 968 (Jardim Coimbra)", parsed.originAddress)
        assertEquals("Rua Manoel de Castilho, 218 (Itaim Paulista, São Paulo - SP)", parsed.destinationAddress)
    }

    @Test
    fun inDrive27WithBothMapLegsCalculatesCorrectTotals() {
        // Mesma oferta da foto 1000146340 (sem a bolha): com os 2 trechos
        // visíveis (OCR da tela inteira, ordem de leitura de cima para
        // baixo — viagem antes do embarque), a conta certa é 14,3 km /
        // 44 min → R$ 1,89/km e R$ 36,82/h. Abaixo das referências do
        // Luciano (R$ 2,00/km e R$ 57/h): não compensa. O "~1,9 km" do
        // cartão diz qual par é o embarque.
        val sample = """
            Pedido de viagem
            38 min
            12,4 km
            6 min
            1,9 km
            R$ 1,9/km ~1,9 km
            R$ 27
            katia
            4.83
            (119)
            3 min.
            Rua Cláudio Ptolomeu 968 (Jardim Coimbra)
            Rua Manoel de Castilho, 218 (Itaim Paulista, São Paulo - SP)
            PIX
            Aceitar por R$ 27
            Ofereça sua tarifa
            R$ 30
            R$ 33
            R$ 36
            Fechar
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.PHOTO_OCR, "sinet.startup.inDriver"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.INDRIVE, parsed.platform)
        assertEquals(27.00, parsed.totalFare, 0.01)
        assertEquals(false, parsed.hasIncompleteData)
        assertEquals(1.9, parsed.pickupKm, 0.01)
        assertEquals(12.4, parsed.tripKm, 0.01)
        assertEquals(6, parsed.pickupMinutes)
        assertEquals(38, parsed.tripMinutes)
        assertEquals(14.3, parsed.totalKm, 0.01)
        assertEquals(44, parsed.totalMinutes)
        assertEquals(1.89, parsed.rsPerKm, 0.01)
        assertEquals(36.82, parsed.rsPerHour, 0.05)
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
        assertEquals(4.83, parsed.passengerRating ?: 0.0, 0.01)
    }

    @Test
    fun inDrive88WithBothMapLegsCalculatesCorrectTotals() {
        // Foto 1000146163 (print do Luciano, 06/12/2026): inDrive R$ 88,
        // "R$ 1,6/km ~823 m", embarque 3 min / 823 m, viagem 70 min /
        // 55,8 km → 56,6 km / 73 min → R$ 1,55/km e R$ 72,33/h. R$/h ok,
        // mas R$/km abaixo da mínima de R$ 2,00 — e viagem longa, com risco
        // de volta vazia.
        val sample = """
            Pedido de viagem
            3 min
            823 m
            70 min
            55,8 km
            R$ 1,6/km ~823 m
            R$ 88
            Preço justo
            Talyta
            5.0 (6)
            3 min.
            Rua João Barbosa Ortiz, 196 (Vila Buenos Aires, São Paulo - SP)
            Estrada Elias Alves da Costa, 1000
            Aceitar por R$ 88
            Ofereça sua tarifa
            Fechar
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.PHOTO_OCR, "sinet.startup.inDriver"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.INDRIVE, parsed.platform)
        assertEquals(88.00, parsed.totalFare, 0.01)
        assertEquals(false, parsed.hasIncompleteData)
        assertEquals(0.823, parsed.pickupKm, 0.01)
        assertEquals(55.8, parsed.tripKm, 0.01)
        assertEquals(3, parsed.pickupMinutes)
        assertEquals(70, parsed.tripMinutes)
        assertEquals(56.62, parsed.totalKm, 0.01)
        assertEquals(73, parsed.totalMinutes)
        assertEquals(1.55, parsed.rsPerKm, 0.01)
        assertEquals(72.33, parsed.rsPerHour, 0.05)
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
        assertEquals(5.0, parsed.passengerRating ?: 0.0, 0.01)
        assertEquals("Rua João Barbosa Ortiz, 196 (Vila Buenos Aires, São Paulo - SP)", parsed.originAddress)
        assertEquals("Estrada Elias Alves da Costa, 1000", parsed.destinationAddress)
    }

    @Test
    fun nineNineLongRideWithConflictingLegsIsMarkedIncomplete() {
        // Foto 1000146165 (print do Luciano, 06/12/2026): 99 "Corrida
        // longa" R$ 54,89, "R$ 2,20 por km", x2,0, "R$ 15,50 incluídos",
        // embarque 5Min (2,5km), viagem 32Min (6,3km). Os trechos somam
        // 8,8 km, mas R$ 54,89 ÷ R$ 2,20 daria ~25 km: a taxa do cartão é
        // o valor BASE, antes do multiplicador e do valor incluído, então
        // valor ÷ taxa não bate com os trechos. O leitor não chuta: marca
        // incompleto (sem R$/km, sem R$/h, sem veredito) em vez de mostrar
        // o "ÓTIMA" de R$ 6,24/km que mostrava antes.
        val sample = """
            Corrida longa
            R$54,89
            R$2,20 por km
            x2,0
            R$15,50 incluídos
            4,8
            12 corridas
            Cartão Verif.
            5Min (2,5km)
            Shopping Penha, R. Dr. João Ribeiro, 304 - Penha de França
            32Min (6,3km)
            Área de risco
            Estação Prefeito Saladino
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.ACCESSIBILITY, "com.taxis99"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.NINE_NINE, parsed.platform)
        assertEquals(54.89, parsed.totalFare, 0.01)
        assertTrue(parsed.hasIncompleteData)
        assertEquals(2.5, parsed.pickupKm, 0.01)
        assertEquals(6.3, parsed.tripKm, 0.01)
        assertEquals(5, parsed.pickupMinutes)
        assertEquals(32, parsed.tripMinutes)
        assertEquals(0.0, parsed.rsPerKm, 0.001)
        assertEquals(0.0, parsed.rsPerHour, 0.001)
        assertEquals(0.0, parsed.netProfit, 0.001)
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
        assertEquals("Shopping Penha, R. Dr. João Ribeiro, 304 - Penha de França", parsed.originAddress)
        assertEquals("Estação Prefeito Saladino", parsed.destinationAddress)
    }

    @Test
    fun nineNineLongRideCroppedCardIsAlsoMarkedIncomplete() {
        // Foto 1000146164: o mesmo cartão da 99, cortado (sem o destino
        // visível e com "Recorrente / CPF/Cartão" no lugar de "12 corridas
        // / Cartão Verif."). A inconsistência é a mesma e o resultado
        // também: incompleto, sem taxas e sem veredito.
        val sample = """
            Corrida longa
            R$54,89
            R$2,20 por km
            x2,0
            R$15,50 incluídos
            4,8
            Recorrente
            CPF/Cartão
            5Min (2,5km)
            Shopping Penha, R. Dr. João Ribeiro, 304 - Penha de França
            32Min (6,3km)
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.PHOTO_OCR, "com.taxis99"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.NINE_NINE, parsed.platform)
        assertEquals(54.89, parsed.totalFare, 0.01)
        assertTrue(parsed.hasIncompleteData)
        assertEquals(2.5, parsed.pickupKm, 0.01)
        assertEquals(6.3, parsed.tripKm, 0.01)
        assertEquals(0.0, parsed.rsPerKm, 0.001)
        assertEquals(0.0, parsed.rsPerHour, 0.001)
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
        assertEquals("Shopping Penha, R. Dr. João Ribeiro, 304 - Penha de França", parsed.originAddress)
        assertEquals("", parsed.destinationAddress)
    }

    @Test
    fun uberExclusiveWithoutSummaryLineDoesNotDropLegs() {
        // Foto 1000146162 (print do Luciano, 06/12/2026): UberX Exclusivo
        // R$ 13,13 SEM linha-resumo — só 2 pares ("7 minutos (3.0 km)" e
        // "Viagem de 10 minutos (5.6 km)"). A correção da rodada anterior
        // (tirar a linha-resumo) só age com 3+ valores e não pode disparar
        // aqui: embarque 3,0 km / 7 min, viagem 5,6 km / 10 min → 8,6 km /
        // 17 min → R$ 1,53/km e R$ 46,34/h, abaixo das referências do
        // Luciano: não compensa.
        val sample = """
            UberX
            Exclusivo
            R$ 13,13
            4,83
            7 minutos (3.0 km) de distância
            Av. Lineu Machado, Henrique Jorge, Bonsucesso e arredores
            Viagem de 10 minutos (5.6 km)
            Rua São Francisco, 763 - Siqueira - Fortaleza - CE, 60546-120
            Aceitar
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.UBER, parsed.platform)
        assertEquals(13.13, parsed.totalFare, 0.01)
        assertEquals(false, parsed.hasIncompleteData)
        assertEquals(3.0, parsed.pickupKm, 0.01)
        assertEquals(5.6, parsed.tripKm, 0.01)
        assertEquals(7, parsed.pickupMinutes)
        assertEquals(10, parsed.tripMinutes)
        assertEquals(8.6, parsed.totalKm, 0.01)
        assertEquals(17, parsed.totalMinutes)
        assertEquals(1.53, parsed.rsPerKm, 0.01)
        assertEquals(46.34, parsed.rsPerHour, 0.05)
        assertEquals(RideVerdict.RECUSAR, parsed.verdict)
        assertEquals(4.83, parsed.passengerRating ?: 0.0, 0.01)
        assertEquals("Av. Lineu Machado, Henrique Jorge, Bonsucesso e arredores", parsed.originAddress)
        assertEquals("Rua São Francisco, 763 - Siqueira - Fortaleza - CE, 60546-120", parsed.destinationAddress)
    }

    // ---- Exemplos coletados nas redes sociais (06/12/2026) ----

    @Test
    fun parsesSocialUberExclusiveDotDecimals2765() {
        // UberX Exclusivo, print de matéria do 55content (verificação de
        // passageiros): decimais com PONTO ("0.3 km", "5.9 km"), sem
        // linha-resumo. Total 6,2 km / 25 min -> R$ 4,46/km, R$ 66,36/h.
        val sample = """
            UberX
            Exclusivo
            R$ 27,65
            4.94
            Verificado
            1 min (0.3 km)
            Avenida Thomas Edison 1001, Barra Funda
            24 min (5.9 km)
            Avenida Angélica, 366, Santa Cecília
            Aceitar
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.UBER, parsed.platform)
        assertEquals(27.65, parsed.totalFare, 0.01)
        assertEquals(false, parsed.hasIncompleteData)
        assertEquals(0.3, parsed.pickupKm, 0.01)
        assertEquals(5.9, parsed.tripKm, 0.01)
        assertEquals(6.2, parsed.totalKm, 0.01)
        assertEquals(1, parsed.pickupMinutes)
        assertEquals(24, parsed.tripMinutes)
        assertEquals(25, parsed.totalMinutes)
        assertEquals(4.46, parsed.rsPerKm, 0.01)
        assertEquals(66.36, parsed.rsPerHour, 0.05)
        assertEquals(RideVerdict.OTIMA, parsed.verdict)
        assertEquals(4.94, parsed.passengerRating ?: 0.0, 0.01)
    }

    @Test
    fun parsesSocialUberExclusiveDotDecimals1961() {
        // UberX, print da Pegga (Porto Alegre): decimais com PONTO
        // ("4.7 km", "11.6 km"), sem linha-resumo. Total 16,3 km / 34 min
        // -> R$ 1,20/km, R$ 34,61/h: abaixo da mínima e da meta (RUIM).
        // Os R$ 1,20/km e R$ 34,61/h do selo vermelho da Pegga no print
        // batem com a conta do leitor.
        val sample = """
            UberX
            R$ 19,61
            4,94 (331)
            Verificado
            +10% de ganhos Uber Pro
            9 minutos (4.7 km) de distância
            Avenida Bento Gonçalves, Zona Leste
            Viagem de 25 minutos (11.6 km)
            Beco Império, 241 - Vila Nova, Porto Alegre - RS, 91750-730, Brasil
            Selecionar
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.UBER, parsed.platform)
        assertEquals(19.61, parsed.totalFare, 0.01)
        assertEquals(false, parsed.hasIncompleteData)
        assertEquals(4.7, parsed.pickupKm, 0.01)
        assertEquals(11.6, parsed.tripKm, 0.01)
        assertEquals(16.3, parsed.totalKm, 0.01)
        assertEquals(9, parsed.pickupMinutes)
        assertEquals(25, parsed.tripMinutes)
        assertEquals(34, parsed.totalMinutes)
        assertEquals(1.20, parsed.rsPerKm, 0.01)
        assertEquals(34.61, parsed.rsPerHour, 0.05)
        assertEquals(RideVerdict.RECUSAR, parsed.verdict)
    }

    @Test
    fun parsesSocialUberExclusiveCommaDecimals700() {
        // UberX Exclusivo, print da Pegga (Santa Maria/DF): decimais com
        // VÍRGULA ("0,3 km", "1,9 km"). Total 2,2 km / 7 min -> R$ 3,18/km,
        // R$ 60,00/h: seria BOA, mas a nota 4,63 (< 4,70) rebaixa para
        // MAIS OU MENOS.
        val sample = """
            UberX
            Exclusivo
            R$ 7
            4,63 (316)
            2 minutos (0,3 km) de distância
            QR 213 Conjunto D E, Santa Maria Norte
            Viagem de 5 minutos (1,9 km)
            CL 417 - Lt A - Santa Maria, Brasília - DF, 72547-240, Brasil
            Aceitar
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.UBER, parsed.platform)
        assertEquals(7.0, parsed.totalFare, 0.01)
        assertEquals(false, parsed.hasIncompleteData)
        assertEquals(0.3, parsed.pickupKm, 0.01)
        assertEquals(1.9, parsed.tripKm, 0.01)
        assertEquals(2.2, parsed.totalKm, 0.01)
        assertEquals(2, parsed.pickupMinutes)
        assertEquals(5, parsed.tripMinutes)
        assertEquals(7, parsed.totalMinutes)
        assertEquals(3.18, parsed.rsPerKm, 0.01)
        assertEquals(60.00, parsed.rsPerHour, 0.05)
        assertEquals(4.63, parsed.passengerRating ?: 0.0, 0.01)
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
    }

    @Test
    fun flagsSocial99LongRideStatedRateMismatchAsIncomplete() {
        // 99 "Corrida Longa", mockup oficial da 99 (mesmo cartão do print
        // do Luciano): R$ 54,89 com "R$2,20 por km", x2,0 e "+R$15,50".
        // A taxa é a BASE, antes do multiplicador e do valor incluído:
        // R$ 54,89 ÷ 2,20 daria ~25 km, mas os trechos somam 8,8 km.
        // Como não dá para saber qual número está certo, marca incompleto
        // e zera as taxas — e os R$ 15,50 NÃO somam na tarifa (já estão
        // dentro dos R$ 54,89).
        val sample = """
            Corrida Longa
            R$54,89
            R$2,20 por km
            x2,0
            +R$15,50
            4,8
            Recorrente
            CPF/Cartão
            5Min (2,5km)
            Shopping Penha, R. Dr. João Ribeiro, 304 - Penha de França
            32Min (6,3km)
            Estação Prefeito Saladino Tamanduateí 4, Santo André
            Aceitar
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.ACCESSIBILITY, "com.taxis99"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.NINE_NINE, parsed.platform)
        assertEquals(54.89, parsed.totalFare, 0.01)
        assertEquals(0.0, parsed.bonusBrl, 0.01)
        assertEquals(2.5, parsed.pickupKm, 0.01)
        assertEquals(6.3, parsed.tripKm, 0.01)
        assertEquals(8.8, parsed.totalKm, 0.01)
        assertEquals(37, parsed.totalMinutes)
        assertTrue(parsed.hasIncompleteData)
        assertEquals(0.0, parsed.rsPerKm, 0.001)
        assertEquals(0.0, parsed.rsPerHour, 0.001)
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
    }

    @Test
    fun parsesSocial99OfferWithMeters662() {
        // 99, print de matéria (Diadema/SP): embarque em METROS ("662m") e
        // taxa declarada "R$2,03/km" que bate com os trechos (R$ 7,66 ÷
        // 3,762 km = R$ 2,04/km). Os "R$0,16 incluídos" e "R$1,55" não
        // viram tarifa: a tarifa é R$ 7,66. Total 3,762 km / 17 min ->
        // R$ 2,04/km, R$ 27,04/h (MAIS OU MENOS: km ok, hora baixa).
        val sample = """
            Toque para aceitar a corrida
            R$7,66
            R$2,03/km
            R$0,16 incluídos
            R$1,55
            Passageiro novo
            5min (662m)
            Hospital Estadual de Diadema, Rua José Bonifácio, 1641 - Serraria
            12min (3,1km)
            Shopping Praça da Moça, R. Manoel da Nóbrega, 712 - Centro
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.ACCESSIBILITY, "com.taxis99"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.NINE_NINE, parsed.platform)
        assertEquals(7.66, parsed.totalFare, 0.01)
        assertEquals(false, parsed.hasIncompleteData)
        assertEquals(0.662, parsed.pickupKm, 0.01)
        assertEquals(3.1, parsed.tripKm, 0.01)
        assertEquals(3.762, parsed.totalKm, 0.01)
        assertEquals(5, parsed.pickupMinutes)
        assertEquals(12, parsed.tripMinutes)
        assertEquals(17, parsed.totalMinutes)
        assertEquals(2.04, parsed.rsPerKm, 0.01)
        assertEquals(27.04, parsed.rsPerHour, 0.05)
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
    }

    @Test
    fun parsesSocial99PopLowFareAreaRisco() {
        // 99Pop, print real (São Gonçalo/RJ): "Locais em áreas perigosas",
        // R$ 7,50 com "R$1,73 por km" declarado (trechos: 4,4 km -> R$ 1,70/km,
        // dentro da tolerância). Total 4,4 km / 15 min -> R$ 1,70/km,
        // R$ 30,00/h (MAIS OU MENOS, no limite da mínima).
        val sample = """
            Locais em áreas perigosas
            4,88 ★
            755 corridas
            99Pop
            CPF
            Cartão verif.
            R$7,50
            R$1,73 por km
            5min · 1,4km
            rua emílio monte verde, 365, São Gonçalo
            10min · 3km
            R. Francisco José da Cunha - Salgueiro
            Aceitar
            9 s
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.ACCESSIBILITY, "com.taxis99"
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.NINE_NINE, parsed.platform)
        assertEquals(7.50, parsed.totalFare, 0.01)
        assertEquals(false, parsed.hasIncompleteData)
        assertEquals(1.4, parsed.pickupKm, 0.01)
        assertEquals(3.0, parsed.tripKm, 0.01)
        assertEquals(4.4, parsed.totalKm, 0.01)
        assertEquals(5, parsed.pickupMinutes)
        assertEquals(10, parsed.tripMinutes)
        assertEquals(15, parsed.totalMinutes)
        assertEquals(1.70, parsed.rsPerKm, 0.01)
        assertEquals(30.00, parsed.rsPerHour, 0.05)
        assertEquals(4.88, parsed.passengerRating ?: 0.0, 0.01)
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
    }

    @Test
    fun flagsUnsupportedAppWithoutTimesAsIncomplete() {
        // Mob Simples (app de BH, fora do escopo Uber/99/inDrive), print do
        // blog bhmob: R$ 37,35, viagem 12,7 km e embarque 0,5 km, mas SEM
        // nenhum tempo na tela. Sem tempos não há R$/h honesto: marca
        // incompleto e zera as taxas. Os trechos vêm trocados (a viagem
        // aparece antes do embarque no texto), mas o total 13,2 km está
        // certo. Limitação conhecida, sem correção: o app não é suportado.
        val sample = """
            VOCÊ RECEBE
            R$ 37,35
            R$ 2,94/km
            12,7 km de viagem
            ATÉ O PASSAGEIRO 0,5 km
            Av. Afonso Pena, 1500 - Centro, Belo Horizonte
            DESTINO
            Praça da Savassi, Belo Horizonte
            Larissa Campos
            Selfie enviada
            Recusar
            Aceitar corrida
            24 segundos
        """.trimIndent()

        val parsed = RideOfferParser.parse(
            sample, lucianoTargets, ReadSource.PHOTO_OCR, null
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(RidePlatform.GENERIC, parsed.platform)
        assertEquals(37.35, parsed.totalFare, 0.01)
        assertEquals(13.2, parsed.totalKm, 0.01)
        assertTrue(parsed.hasIncompleteData)
        assertEquals(0.0, parsed.rsPerKm, 0.001)
        assertEquals(0.0, parsed.rsPerHour, 0.001)
        assertEquals(RideVerdict.ATENCAO, parsed.verdict)
    }

    // Rodada 5 (06/12/2026): o Leitor não lia em tela dividida no tablet
    // do Luciano (Tab A9). A bolha ficava presa numa leitura velha de
    // inDrive enquanto ofertas da Uber apareciam no painel da direita.
    // Fotos reais do tablet dele, em paisagem: mapa à esquerda, card da
    // oferta à direita.

    @Test
    fun parsesUberNegociaOfferWithCounterOfferChips() {
        // Foto 1: card "Negocia · Dinheiro" R$ 27,66 com botões de
        // contraproposta (R$ 29,04 / R$ 29,87 / R$ 30,43). A tarifa é
        // R$ 27,66 — os chips NÃO somam nem substituem a tarifa.
        val sample = """
            Não afeta a TA
            Negocia · Dinheiro
            R$ 27,66
            1,2x
            R$ 2,39/km
            4,94 · 367 corridas · Perfil Premium
            6 min (1,6 km)
            Rua Ribeira de Iguape, 1, Vila das Nacoes
            28 min (10 km)
            Rua Cosme dos Santos, 200, Jardim Sao Martinho
            Aceitar por R$ 27,66
            R$ 29,04
            R$ 29,87
            R$ 30,43
        """.trimIndent()

        val result = RideOfferParser.parse(
            sample, defaultTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(result)
        result!!
        assertEquals(RidePlatform.UBER, result.platform)
        assertEquals(27.66, result.totalFare, 0.01)
        assertEquals(0.0, result.bonusBrl, 0.01)
        assertEquals(1.6, result.pickupKm, 0.01)
        assertEquals(10.0, result.tripKm, 0.01)
        assertEquals(11.6, result.totalKm, 0.01)
        assertEquals(6, result.pickupMinutes)
        assertEquals(28, result.tripMinutes)
        assertEquals(34, result.totalMinutes)
        assertEquals(2.38, result.rsPerKm, 0.02)
        assertEquals(48.82, result.rsPerHour, 0.05)
        assertFalse(result.hasIncompleteData)
        assertEquals(RideVerdict.BOA, result.verdict)
        assertEquals("Rua Ribeira de Iguape, 1, Vila das Nacoes", result.originAddress)
        assertEquals("Rua Cosme dos Santos, 200, Jardim Sao Martinho", result.destinationAddress)
    }

    @Test
    fun parsesUberRadarOffer1108TenhoInteresse() {
        // Foto 2 (card da direita): UberX Radar R$ 11,08, botão
        // "Tenho interesse" (não "Aceitar"). O "+R$ 5,00 incluído" já
        // está dentro dos R$ 11,08 — não soma.
        val sample = """
            UberX
            R$ 11,08
            12 min · 3.2 km · Est. de R$3,46/km
            +R$ 5,00 incluído
            8 min · 2.5 km
            Rua Vitor Barbosa Guisar, Vila Áurea, Cidade Kemel, Poá
            4,90 (39)
            4 minutos · 0.7 km
            R. Maria do Rosario, 76, Jardim Ivonete, São Paulo
            Tenho interesse
        """.trimIndent()

        val result = RideOfferParser.parse(
            sample, defaultTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(result)
        result!!
        assertEquals(RidePlatform.UBER, result.platform)
        assertEquals(11.08, result.totalFare, 0.01)
        assertEquals(0.0, result.bonusBrl, 0.01)
        assertEquals(2.5, result.pickupKm, 0.01)
        assertEquals(0.7, result.tripKm, 0.01)
        assertEquals(3.2, result.totalKm, 0.01)
        assertEquals(8, result.pickupMinutes)
        assertEquals(4, result.tripMinutes)
        assertEquals(12, result.totalMinutes)
        assertEquals(3.46, result.rsPerKm, 0.02)
        assertEquals(55.40, result.rsPerHour, 0.05)
        assertFalse(result.hasIncompleteData)
        assertEquals(RideVerdict.BOA, result.verdict)
        assertEquals(4.90, result.passengerRating ?: 0.0, 0.01)
        assertEquals("Rua Vitor Barbosa Guisar, Vila Áurea, Cidade Kemel, Poá", result.originAddress)
        assertEquals("R. Maria do Rosario, 76, Jardim Ivonete, São Paulo", result.destinationAddress)
    }

    @Test
    fun parsesUberRadarOffer2507() {
        // Foto 5 (card da direita): Radar R$ 25,07, "Est. de R$2,43/km",
        // "+R$ 6,50 incluído" e "+R$ 2,28 incluída para retirada
        // prioritária" — os dois "incluído" já estão nos R$ 25,07.
        val sample = """
            Radar de Viagens
            R$ 25,07
            10.3 km · Est. de R$2,43/km
            +R$ 6,50 incluído
            +R$ 2,28 incluída para retirada prioritária
            12 min · 3.9 km
            Rua Maria dos Anjos Aguiar Gonçalves, Ferraz de Vasconcelos, Ferraz de Vasconcelos
            4,93 (60)
            Verificado
            19 minutos · 6.4 km
            R. Jaborandi, 15, Jardim Debora, Poá
            Tenho interesse
        """.trimIndent()

        val result = RideOfferParser.parse(
            sample, defaultTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(result)
        result!!
        assertEquals(RidePlatform.UBER, result.platform)
        assertEquals(25.07, result.totalFare, 0.01)
        assertEquals(0.0, result.bonusBrl, 0.01)
        assertEquals(3.9, result.pickupKm, 0.01)
        assertEquals(6.4, result.tripKm, 0.01)
        assertEquals(10.3, result.totalKm, 0.01)
        assertEquals(12, result.pickupMinutes)
        assertEquals(19, result.tripMinutes)
        assertEquals(31, result.totalMinutes)
        assertEquals(2.43, result.rsPerKm, 0.02)
        assertEquals(48.52, result.rsPerHour, 0.05)
        assertFalse(result.hasIncompleteData)
        assertEquals(RideVerdict.BOA, result.verdict)
        assertEquals(4.93, result.passengerRating ?: 0.0, 0.01)
        assertEquals("Rua Maria dos Anjos Aguiar Gonçalves, Ferraz de Vasconcelos, Ferraz de Vasconcelos", result.originAddress)
        assertEquals("R. Jaborandi, 15, Jardim Debora, Poá", result.destinationAddress)
    }

    @Test
    fun parsesUberRadarOffer4101WithAdolescenteBadge() {
        // Foto 6 (card da direita): UberX Radar R$ 41,01, selo
        // "Adolescente" junto da nota do passageiro. O selo NÃO é o
        // destino — o destino é o Shopping Metrô Itaquera.
        val sample = """
            UberX
            R$ 41,01
            58 min · 20.3 km · Est. de R$2,02/km
            +R$ 6,00 incluído
            14 min · 4.5 km
            Rua Visconde de Guedes Teixeira, Itaim Paulista, São Paulo
            5,00 (23)
            Adolescente
            44 minutos · 15.8 km
            Shopping Metrô Itaquera, Mall Parking, Itaquera
            Tenho interesse
        """.trimIndent()

        val result = RideOfferParser.parse(
            sample, defaultTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(result)
        result!!
        assertEquals(RidePlatform.UBER, result.platform)
        assertEquals(41.01, result.totalFare, 0.01)
        assertEquals(0.0, result.bonusBrl, 0.01)
        assertEquals(4.5, result.pickupKm, 0.01)
        assertEquals(15.8, result.tripKm, 0.01)
        assertEquals(20.3, result.totalKm, 0.01)
        assertEquals(14, result.pickupMinutes)
        assertEquals(44, result.tripMinutes)
        assertEquals(58, result.totalMinutes)
        assertEquals(2.02, result.rsPerKm, 0.02)
        assertEquals(42.43, result.rsPerHour, 0.05)
        assertFalse(result.hasIncompleteData)
        assertEquals(RideVerdict.ATENCAO, result.verdict)
        assertEquals(5.00, result.passengerRating ?: 0.0, 0.01)
        assertEquals("Rua Visconde de Guedes Teixeira, Itaim Paulista, São Paulo", result.originAddress)
        assertEquals("Shopping Metrô Itaquera, Mall Parking, Itaquera", result.destinationAddress)
    }

    @Test
    fun tabletTwoPaneWindowDoesNotUseEarningsPillAsFare() {
        // Foto 5, janela INTEIRA do tablet: painel do mapa à esquerda
        // (pílula de ganhos "R$ 86,88" e "cobertura de até R$ 4000") +
        // card do Radar à direita. A tarifa tem que ser R$ 25,07 — a
        // pílula de ganhos e o valor do plano de proteção não são tarifa.
        // Antes da correção, o leitor pegava R$ 86,88 (primeiro valor em
        // R$ da tela) e marcava a leitura como incompleta, e a assinatura
        // errada "UBER|86.88|10.3" ainda bloqueava as próximas ofertas.
        val sample = """
            R$86,88
            Felipe e Jéssica
            CHACARA QUINZE DE NOVEMBRO
            POA
            Pendências (1)
            Seu plano de proteção: cobertura de até R$4000 para furto, roubo ou transferências sob coação, com a cobra...
            Agora
            Buscando somente corridas Negocia
            Radar de Viagens
            R$ 25,07
            10.3 km · Est. de R$2,43/km
            +R$ 6,50 incluído
            +R$ 2,28 incluída para retirada prioritária
            12 min · 3.9 km
            Rua Maria dos Anjos Aguiar Gonçalves, Ferraz de Vasconcelos, Ferraz de Vasconcelos
            4,93 (60)
            Verificado
            19 minutos · 6.4 km
            R. Jaborandi, 15, Jardim Debora, Poá
            Tenho interesse
        """.trimIndent()

        val result = RideOfferParser.parse(
            sample, defaultTargets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
        )
        assertNotNull(result)
        result!!
        assertEquals(RidePlatform.UBER, result.platform)
        assertEquals(25.07, result.totalFare, 0.01)
        assertEquals(0.0, result.bonusBrl, 0.01)
        assertEquals(3.9, result.pickupKm, 0.01)
        assertEquals(6.4, result.tripKm, 0.01)
        assertEquals(10.3, result.totalKm, 0.01)
        assertEquals(12, result.pickupMinutes)
        assertEquals(19, result.tripMinutes)
        assertEquals(31, result.totalMinutes)
        assertEquals(2.43, result.rsPerKm, 0.02)
        assertEquals(48.52, result.rsPerHour, 0.05)
        assertFalse(result.hasIncompleteData)
        assertEquals(RideVerdict.BOA, result.verdict)
        assertEquals("Rua Maria dos Anjos Aguiar Gonçalves, Ferraz de Vasconcelos, Ferraz de Vasconcelos", result.originAddress)
        assertEquals("R. Jaborandi, 15, Jardim Debora, Poá", result.destinationAddress)
    }
}
