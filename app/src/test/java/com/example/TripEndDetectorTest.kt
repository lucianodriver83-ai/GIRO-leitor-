package com.example

import com.example.domain.DriverTargets
import com.example.domain.ParsedRide
import com.example.domain.ReadSource
import com.example.domain.RideDecisionStatus
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import com.example.domain.RideShareFormatter
import com.example.domain.TripEndDetector
import com.example.domain.TripEndEventKind
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Testes da conclusão automática de corrida (detector de fim de viagem).
 *
 * Textos de tela usados aqui (ver TripEndDetector.kt para as fontes):
 * - Uber: ao fim da viagem o motorista avalia o passageiro de 1 a 5
 *   estrelas ("Como foi a viagem com [nome]?") e vê o resumo
 *   "Detalhes da corrida" com "Você ganhou R$ X" (uber.com).
 * - 99: "ao final de cada corrida você avalie o passageiro"
 *   (motoristas.99app.com); resumo "Você ganhou R$ X" / "Seus ganhos" /
 *   "Pago pelo passageiro" (prints reais de motoristas).
 * - inDrive: "No final da corrida... podem deixar uma avaliação... de 1
 *   estrela a 5 estrelas" (indrive.com); "Avaliar corrida".
 *
 * Regras provadas aqui: a oferta sozinha nunca conclui; só a corrida
 * ACEITA mais recente da mesma plataforma é marcada; sem corrida aceita
 * correspondente, nada acontece; cancelamento marca RECUSADA (o teste do
 * marcador é via [TripEndDetector.detect] + matching — a gravação em si
 * passa pelo repositório e só roda no aparelho / build do Actions).
 */
class TripEndDetectorTest {

    private val defaultTargets = DriverTargets(
        minRsPerKm = 2.00,
        idealRsPerKm = 2.50,
        minRsPerHour = 57.0,
        idealRsPerHour = 65.0,
        costPerKm = 0.99,
        useDetailedExpenseCalc = false,
        includePickupInCalc = true
    )

    private val now = 1_766_000_000_000L // ~dez/2026, fixo para os testes

    // Oferta real UberX Exclusivo (print do Luciano, 06/12/2026).
    private val uberOfferText = """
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

    // Oferta real 99 (Diadema/SP, print de matéria): R$ 7,66, 3,762 km.
    private val nineNineOfferText = """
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

    // Oferta real inDrive (print do Luciano, 06/12/2026): R$ 27.
    private val inDriveOfferText = """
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

    private fun acceptedRide(
        offerText: String,
        pkg: String,
        id: Long,
        acceptedMinutesAgo: Long
    ): ParsedRide {
        val parsed = RideOfferParser.parse(
            offerText, defaultTargets, ReadSource.ACCESSIBILITY, pkg
        )
        assertNotNull(parsed)
        return parsed!!.copy(
            id = id,
            decisionStatus = RideDecisionStatus.ACCEPTED,
            timestampMillis = now - acceptedMinutesAgo * 60 * 1000L
        )
    }

    // ---------- Tela de avaliação ----------

    @Test
    fun uberRatingScreenIsDetected() {
        val screen = """
            Como foi a viagem com Katia?
            Avalie sua passageira
            ★★★★★
            Enviar avaliação
        """.trimIndent()
        val event = TripEndDetector.detect(screen, "com.ubercab.driver")
        assertNotNull(event)
        event!!
        assertEquals(TripEndEventKind.RATING_SCREEN, event.kind)
        assertEquals(RidePlatform.UBER, event.platform)
        assertEquals("Katia", event.passengerName)
        assertNull(event.finalFareBrl)
    }

    @Test
    fun nineNineRatingScreenIsDetected() {
        val screen = """
            Avalie o passageiro
            Como foi a viagem?
            1 estrela
            2 estrelas
            3 estrelas
            4 estrelas
            5 estrelas
            Enviar
        """.trimIndent()
        val event = TripEndDetector.detect(screen, "com.taxis99")
        assertNotNull(event)
        event!!
        assertEquals(TripEndEventKind.RATING_SCREEN, event.kind)
        assertEquals(RidePlatform.NINE_NINE, event.platform)
        assertNull(event.finalFareBrl)
    }

    @Test
    fun inDriveRatingScreenIsDetected() {
        val screen = """
            Avaliar corrida
            Como foi a viagem?
            ★★★★★
            Enviar
        """.trimIndent()
        val event = TripEndDetector.detect(screen, "sinet.startup.inDriver")
        assertNotNull(event)
        event!!
        assertEquals(TripEndEventKind.RATING_SCREEN, event.kind)
        assertEquals(RidePlatform.INDRIVE, event.platform)
    }

    // ---------- Tela de resumo ("Você ganhou") ----------

    @Test
    fun uberTripSummaryIsDetectedWithFinalFare() {
        val screen = """
            Detalhes da corrida
            Você ganhou R$ 42,30
            Seus ganhos
            Valor da corrida R$ 42,30
            Pago pelo passageiro
        """.trimIndent()
        val event = TripEndDetector.detect(screen, "com.ubercab.driver")
        assertNotNull(event)
        event!!
        assertEquals(TripEndEventKind.TRIP_SUMMARY, event.kind)
        assertEquals(RidePlatform.UBER, event.platform)
        assertEquals(42.30, event.finalFareBrl ?: 0.0, 0.01)
    }

    @Test
    fun nineNineTripSummaryIsDetectedWithFinalFare() {
        // Resumo real da 99 (print de motorista): "Você ganhou R$ 261,46".
        val screen = """
            Você ganhou R$ 261,46
            Detalhes da corrida
            Seus ganhos
            Valor da corrida R$ 141,60
            Preço dinâmico R$ 57,50
            Tarifa de deslocamento R$ 1,20
            Devolução Taxa99 R$ 41,76
            Pedágios R$ 19,40
            Pago pelo passageiro
        """.trimIndent()
        val event = TripEndDetector.detect(screen, "com.taxis99")
        assertNotNull(event)
        event!!
        assertEquals(TripEndEventKind.TRIP_SUMMARY, event.kind)
        assertEquals(RidePlatform.NINE_NINE, event.platform)
        assertEquals(261.46, event.finalFareBrl ?: 0.0, 0.01)
    }

    @Test
    fun earningsHistoryListAloneIsNotATripSummary() {
        // A lista de ganhos/histórico também mostra "Seus ganhos", mas sem
        // "Detalhes da corrida" e sem "Pago pelo passageiro": abrir um
        // resumo antigo não pode concluir a corrida atual.
        val screen = """
            Histórico de ganhos
            Seus ganhos
            Hoje
            R$ 261,46
            R$ 42,30
        """.trimIndent()
        assertNull(TripEndDetector.detect(screen, "com.ubercab.driver"))
    }

    // ---------- Cancelamento ----------

    @Test
    fun uberCancellationScreenIsDetected() {
        val screen = """
            A viagem foi cancelada
            O passageiro cancelou a viagem
        """.trimIndent()
        val event = TripEndDetector.detect(screen, "com.ubercab.driver")
        assertNotNull(event)
        event!!
        assertEquals(TripEndEventKind.CANCELLATION, event.kind)
        assertEquals(RidePlatform.UBER, event.platform)
    }

    @Test
    fun nineNineCancellationScreenIsDetected() {
        val screen = """
            Corrida cancelada
            O passageiro cancelou
        """.trimIndent()
        val event = TripEndDetector.detect(screen, "com.taxis99")
        assertNotNull(event)
        event!!
        assertEquals(TripEndEventKind.CANCELLATION, event.kind)
        assertEquals(RidePlatform.NINE_NINE, event.platform)
    }

    // ---------- A oferta sozinha nunca conclui ----------

    @Test
    fun offerScreenAloneNeverCompletes() {
        assertNull(TripEndDetector.detect(uberOfferText, "com.ubercab.driver"))
        assertNull(TripEndDetector.detect(nineNineOfferText, "com.taxis99"))
        assertNull(TripEndDetector.detect(inDriveOfferText, "sinet.startup.inDriver"))
    }

    @Test
    fun navigationScreenIsNotATripEnd() {
        val screen = """
            Viagem em andamento
            Siga em frente
            Em 200 metros, vire à direita
            Passageiro a bordo
            Finalizar corrida
        """.trimIndent()
        assertNull(TripEndDetector.detect(screen, "com.ubercab.driver"))
    }

    // ---------- Correspondência com a corrida aceita ----------

    @Test
    fun ratingScreenMatchesMostRecentAcceptedRideOfSamePlatform() {
        val uberOld = acceptedRide(uberOfferText, "com.ubercab.driver", 1L, 300L)
        val uberNew = acceptedRide(uberOfferText, "com.ubercab.driver", 2L, 30L)
        val nineNine = acceptedRide(nineNineOfferText, "com.taxis99", 3L, 10L)
        val event = TripEndDetector.detect(
            "Como foi a viagem com Katia?\nAvalie sua passageira\n★★★★★\nEnviar avaliação",
            "com.ubercab.driver"
        )!!
        val match = TripEndDetector.findMatchingAcceptedRide(
            event, listOf(uberOld, uberNew, nineNine), now
        )
        assertNotNull(match)
        // A mais recente da Uber — não a da 99 (mais recente ainda) e não a velha.
        assertEquals(2L, match!!.id)
    }

    @Test
    fun ratingScreenWithNoAcceptedRideDoesNothing() {
        val pending = acceptedRide(uberOfferText, "com.ubercab.driver", 1L, 30L)
            .copy(decisionStatus = RideDecisionStatus.PENDING)
        val rejected = acceptedRide(uberOfferText, "com.ubercab.driver", 2L, 20L)
            .copy(decisionStatus = RideDecisionStatus.REJECTED)
        val completed = acceptedRide(uberOfferText, "com.ubercab.driver", 3L, 10L)
            .copy(decisionStatus = RideDecisionStatus.COMPLETED)
        val event = TripEndDetector.detect(
            "Como foi a viagem com Katia?\nAvalie sua passageira\n★★★★★\nEnviar avaliação",
            "com.ubercab.driver"
        )!!
        // Vista, recusada e já concluída: nenhuma é tocada.
        assertNull(
            TripEndDetector.findMatchingAcceptedRide(
                event, listOf(pending, rejected, completed), now
            )
        )
    }

    @Test
    fun acceptedRideOlderThan8HoursIsNotMatched() {
        val old = acceptedRide(uberOfferText, "com.ubercab.driver", 1L, 9 * 60L)
        val event = TripEndDetector.detect(
            "Como foi a viagem com Katia?\nAvalie sua passageira\n★★★★★\nEnviar avaliação",
            "com.ubercab.driver"
        )!!
        assertNull(TripEndDetector.findMatchingAcceptedRide(event, listOf(old), now))
    }

    @Test
    fun acceptedRideFromAnotherPlatformIsNotMatched() {
        val nineNine = acceptedRide(nineNineOfferText, "com.taxis99", 1L, 10L)
        val event = TripEndDetector.detect(
            "Como foi a viagem com Katia?\nAvalie sua passageira\n★★★★★\nEnviar avaliação",
            "com.ubercab.driver"
        )!!
        assertNull(TripEndDetector.findMatchingAcceptedRide(event, listOf(nineNine), now))
    }

    // ---------- Valor final ----------

    @Test
    fun finalFareWithinRangeIsConfirmed() {
        // Oferta R$ 30,06, "Você ganhou" R$ 24,50 (líquido, ~82%): confirma.
        val (fare, confirmed) = TripEndDetector.resolveFinalFare(30.06, 24.50)
        assertEquals(24.50, fare, 0.01)
        assertTrue(confirmed)
    }

    @Test
    fun finalFareWithoutValueKeepsOfferFareUnconfirmed() {
        // Tela de avaliação não traz valor: mantém a oferta, sem confirmar.
        val (fare, confirmed) = TripEndDetector.resolveFinalFare(30.06, null)
        assertEquals(30.06, fare, 0.01)
        assertFalse(confirmed)
    }

    @Test
    fun finalFareOutOfRangeKeepsOfferFareUnconfirmed() {
        // R$ 5,00 para uma oferta de R$ 30,06 (17%): número não confiável.
        val (fare, confirmed) = TripEndDetector.resolveFinalFare(30.06, 5.00)
        assertEquals(30.06, fare, 0.01)
        assertFalse(confirmed)
        // R$ 45,00 (150% da oferta): também não confiável.
        val (fare2, confirmed2) = TripEndDetector.resolveFinalFare(30.06, 45.00)
        assertEquals(30.06, fare2, 0.01)
        assertFalse(confirmed2)
    }

    // ---------- Exportação: receita só com valor confirmado ----------

    @Test
    fun exportConfirmsRevenueOnlyWithConfirmedFinalFare() {
        val base = acceptedRide(uberOfferText, "com.ubercab.driver", 1L, 30L)
        // Concluída na mão (valor confirmado): receita confirmada.
        val manual = base.copy(decisionStatus = RideDecisionStatus.COMPLETED)
        val manualJson = JSONObject(RideShareFormatter.toJson(manual))
        assertTrue(manualJson.getBoolean("receitaConfirmada"))
        // Concluída sozinha pela avaliação, sem valor final na tela:
        // CONCLUÍDA, mas receita NÃO confirmada até o usuário confirmar.
        val auto = base.copy(
            decisionStatus = RideDecisionStatus.COMPLETED,
            completedAutomatically = true,
            finalFareUnconfirmed = true
        )
        val autoJson = JSONObject(RideShareFormatter.toJson(auto))
        assertEquals("CONCLUIDA", autoJson.getString("situacao"))
        assertFalse(autoJson.getBoolean("receitaConfirmada"))
        assertTrue(autoJson.getBoolean("concluidaAutomaticamente"))
        assertTrue(autoJson.getBoolean("valorFinalNaoConfirmado"))
        // Concluída sozinha com valor final confirmado: receita confirmada.
        val autoConfirmed = base.copy(
            decisionStatus = RideDecisionStatus.COMPLETED,
            completedAutomatically = true,
            finalFareUnconfirmed = false
        )
        val confirmedJson = JSONObject(RideShareFormatter.toJson(autoConfirmed))
        assertTrue(confirmedJson.getBoolean("receitaConfirmada"))
    }
}
