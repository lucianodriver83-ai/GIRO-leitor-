package com.example

import com.example.domain.ManualAccept
import com.example.domain.ParsedRide
import com.example.domain.ReadSource
import com.example.domain.RideAnalytics
import com.example.domain.RideDecisionStatus
import com.example.domain.RidePlatform
import com.example.domain.RideShareFormatter
import com.example.domain.RideVerdict
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Testes do botão "Aceitei" (Rodada 6, plano B).
 *
 * Regras provadas aqui (ver ManualAccept.kt):
 * - Sem oferta lida, o toque cria um registro mínimo: só plataforma +
 *   hora (+ região do GPS, se houver). Nunca inventa valor, km ou tempo.
 * - Com oferta lida há pouco (no máximo 10 min), marca a oferta certa
 *   como ACEITA — a mais recente, da plataforma certa.
 * - Uber e 99 são independentes: o aceite de uma nunca toca na outra.
 * - Oferta velha (mais de 10 min) não é marcada — pode ser outra corrida.
 * - Segundo toque com uma corrida aceita há pouco não cria outro registro.
 * - A região do GPS vai para a exportação ("regiao") e tem prioridade
 *   sobre o bairro do endereço da oferta.
 */
class ManualAcceptTest {

    private val now = 1_766_000_000_000L // ~dez/2026, fixo para os testes
    private val tenMinutes = 10 * 60 * 1000L

    private fun makeRide(
        platform: RidePlatform,
        status: RideDecisionStatus,
        ageMillis: Long,
        fare: Double = 30.0,
        totalKm: Double = 12.5,
        originAddress: String = "",
        source: ReadSource = ReadSource.ACCESSIBILITY
    ): ParsedRide {
        return ParsedRide(
            rawText = "teste",
            platform = platform,
            fareBrl = fare,
            tripKm = totalKm,
            tripMinutes = 25,
            totalKm = totalKm,
            totalMinutes = 31,
            rsPerKm = 2.40,
            rsPerHour = 58.0,
            rsPerMin = 0.97,
            estimatedCost = 8.0,
            netProfit = fare - 8.0,
            netRsPerKm = 1.76,
            netRsPerHour = 43.0,
            verdict = RideVerdict.BOA,
            source = source,
            decisionStatus = status,
            originAddress = originAddress,
            timestampMillis = now - ageMillis
        )
    }

    @Test
    fun tapWithoutReadOfferCreatesMinimalRecord() {
        val resolution = ManualAccept.resolve(RidePlatform.UBER, emptyList(), now)
        assertEquals(ManualAccept.Resolution.CreateMinimal, resolution)

        val region = ManualAccept.AcceptRegion(name = "Moema", latitude = -23.60, longitude = -46.67)
        val minimal = ManualAccept.buildMinimalRide(RidePlatform.UBER, region, now)

        assertEquals(RidePlatform.UBER, minimal.platform)
        assertEquals(RideDecisionStatus.ACCEPTED, minimal.decisionStatus)
        assertEquals(ReadSource.MANUAL_ACCEPT, minimal.source)
        // Nada inventado: valor, km e tempo zerados.
        assertEquals(0.0, minimal.fareBrl, 0.0)
        assertEquals(0.0, minimal.totalFare, 0.0)
        assertEquals(0.0, minimal.totalKm, 0.0)
        assertEquals(0, minimal.totalMinutes)
        assertEquals(0.0, minimal.rsPerKm, 0.0)
        assertEquals(0.0, minimal.rsPerHour, 0.0)
        assertTrue(minimal.hasIncompleteData)
        assertTrue(minimal.isMinimalManualRecord)
        assertEquals(RideVerdict.ATENCAO, minimal.verdict)
        assertEquals("Moema", minimal.regionName)
        assertTrue(minimal.hasGpsLocation)
        assertEquals(now, minimal.timestampMillis)
    }

    @Test
    fun minimalRecordWithoutRegionHasNoLocation() {
        val minimal = ManualAccept.buildMinimalRide(RidePlatform.NINE_NINE, null, now)
        assertEquals(RidePlatform.NINE_NINE, minimal.platform)
        assertEquals("", minimal.regionName)
        assertFalse(minimal.hasGpsLocation)
        assertTrue(minimal.isMinimalManualRecord)
    }

    @Test
    fun tapWithFreshReadOfferMarksThatOffer() {
        val offer = makeRide(RidePlatform.UBER, RideDecisionStatus.PENDING, ageMillis = 2 * 60 * 1000L)
        val resolution = ManualAccept.resolve(RidePlatform.UBER, listOf(offer), now)
        assertTrue(resolution is ManualAccept.Resolution.MarkExisting)
        assertEquals(offer.timestampMillis, (resolution as ManualAccept.Resolution.MarkExisting).ride.timestampMillis)
    }

    @Test
    fun tapMarksTheNewestPendingOffer() {
        val older = makeRide(RidePlatform.UBER, RideDecisionStatus.PENDING, ageMillis = 5 * 60 * 1000L)
        val newer = makeRide(RidePlatform.UBER, RideDecisionStatus.PENDING, ageMillis = 1 * 60 * 1000L)
        val resolution = ManualAccept.resolve(RidePlatform.UBER, listOf(older, newer), now)
        assertTrue(resolution is ManualAccept.Resolution.MarkExisting)
        assertEquals(newer.timestampMillis, (resolution as ManualAccept.Resolution.MarkExisting).ride.timestampMillis)
    }

    @Test
    fun uberAndNineNineAreIndependent() {
        val uberOffer = makeRide(RidePlatform.UBER, RideDecisionStatus.PENDING, ageMillis = 2 * 60 * 1000L)
        // Toque na 99: a oferta da Uber não é tocada, cria mínimo da 99.
        assertEquals(
            ManualAccept.Resolution.CreateMinimal,
            ManualAccept.resolve(RidePlatform.NINE_NINE, listOf(uberOffer), now)
        )
        // Toque na Uber: marca a oferta da Uber.
        val uberResolution = ManualAccept.resolve(RidePlatform.UBER, listOf(uberOffer), now)
        assertTrue(uberResolution is ManualAccept.Resolution.MarkExisting)
    }

    @Test
    fun staleReadOfferIsNotMarked() {
        val oldOffer = makeRide(RidePlatform.UBER, RideDecisionStatus.PENDING, ageMillis = 11 * 60 * 1000L)
        assertEquals(
            ManualAccept.Resolution.CreateMinimal,
            ManualAccept.resolve(RidePlatform.UBER, listOf(oldOffer), now)
        )
    }

    @Test
    fun secondTapOnRecentlyAcceptedRideCreatesNothing() {
        val accepted = makeRide(RidePlatform.UBER, RideDecisionStatus.ACCEPTED, ageMillis = 5 * 60 * 1000L)
        val resolution = ManualAccept.resolve(RidePlatform.UBER, listOf(accepted), now)
        assertTrue(resolution is ManualAccept.Resolution.AlreadyAccepted)
        assertEquals(
            accepted.timestampMillis,
            (resolution as ManualAccept.Resolution.AlreadyAccepted).ride.timestampMillis
        )
    }

    @Test
    fun secondTapOnRecentlyAcceptedMinimalRecordCreatesNothing() {
        val minimal = ManualAccept.buildMinimalRide(
            RidePlatform.NINE_NINE,
            ManualAccept.AcceptRegion(name = "Pinheiros", latitude = -23.56, longitude = -46.68),
            now - 60 * 1000L
        )
        val resolution = ManualAccept.resolve(RidePlatform.NINE_NINE, listOf(minimal), now)
        assertTrue(resolution is ManualAccept.Resolution.AlreadyAccepted)
    }

    @Test
    fun tapAfterAcceptedRideIsOldCreatesMinimalRecord() {
        val oldAccepted = makeRide(RidePlatform.UBER, RideDecisionStatus.ACCEPTED, ageMillis = tenMinutes + 60 * 1000L)
        assertEquals(
            ManualAccept.Resolution.CreateMinimal,
            ManualAccept.resolve(RidePlatform.UBER, listOf(oldAccepted), now)
        )
    }

    @Test
    fun freshPendingOfferWinsOverStaleAcceptedRide() {
        val oldAccepted = makeRide(RidePlatform.UBER, RideDecisionStatus.ACCEPTED, ageMillis = tenMinutes + 60 * 1000L)
        val freshOffer = makeRide(RidePlatform.UBER, RideDecisionStatus.PENDING, ageMillis = 60 * 1000L)
        val resolution = ManualAccept.resolve(RidePlatform.UBER, listOf(oldAccepted, freshOffer), now)
        assertTrue(resolution is ManualAccept.Resolution.MarkExisting)
        assertEquals(
            freshOffer.timestampMillis,
            (resolution as ManualAccept.Resolution.MarkExisting).ride.timestampMillis
        )
    }

    @Test
    fun stalePendingOfferDoesNotWinOverRecentAcceptedRide() {
        val oldOffer = makeRide(RidePlatform.UBER, RideDecisionStatus.PENDING, ageMillis = 11 * 60 * 1000L)
        val recentAccepted = makeRide(RidePlatform.UBER, RideDecisionStatus.ACCEPTED, ageMillis = 5 * 60 * 1000L)
        val resolution = ManualAccept.resolve(RidePlatform.UBER, listOf(oldOffer, recentAccepted), now)
        assertTrue(resolution is ManualAccept.Resolution.AlreadyAccepted)
    }

    @Test
    fun gpsRegionHasPriorityOverOfferAddressInExport() {
        val ride = makeRide(
            platform = RidePlatform.UBER,
            status = RideDecisionStatus.COMPLETED,
            ageMillis = 0L,
            originAddress = "Av. Paulista, 1000 - Bela Vista"
        ).copy(regionName = "Moema", latitude = -23.60, longitude = -46.67)
        assertEquals("Moema", RideAnalytics.resolveRegionName(ride))

        val json = JSONObject(RideShareFormatter.toJson(ride))
        assertEquals("Moema", json.getString("regiao"))
        assertEquals(-23.6, json.getDouble("latitude"), 0.001)
        assertEquals(-46.67, json.getDouble("longitude"), 0.001)
    }

    @Test
    fun exportFallsBackToOfferAddressWithoutGpsRegion() {
        val ride = makeRide(
            platform = RidePlatform.UBER,
            status = RideDecisionStatus.COMPLETED,
            ageMillis = 0L,
            originAddress = "Av. Paulista, 1000 - Bela Vista"
        )
        assertEquals("Bela Vista", RideAnalytics.resolveRegionName(ride))
        val json = JSONObject(RideShareFormatter.toJson(ride))
        assertEquals("Bela Vista", json.getString("regiao"))
        assertFalse(json.has("latitude"))
    }
}
