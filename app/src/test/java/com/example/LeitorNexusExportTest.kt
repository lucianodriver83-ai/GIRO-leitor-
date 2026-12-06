package com.example

import com.example.domain.DriverTargets
import com.example.domain.ExpenseEntry
import com.example.domain.LeitorNexusExport
import com.example.domain.ReadSource
import com.example.domain.RideDecisionStatus
import com.example.domain.RideOfferParser
import com.example.domain.RideShareFormatter
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Testes da integração offline Giro Leitor -> GIRO PRO NEXUS (arquivo JSON).
 *
 * Contrato testado aqui (ver INTEGRACAO.md):
 * - O pacote exportado tem formato "giro-leitor-corridas" e cada corrida traz
 *   "idUnico", "situacao", "receitaConfirmada", "diaTurno",
 *   "valorBrutoCentavos" e "horaLocal".
 * - Na importação, SÓ entra no faturamento o que é "CONCLUIDA" com
 *   "receitaConfirmada" verdadeira. Oferta vista, aceita-não-concluída e
 *   recusada nunca viram receita. Um "idUnico" já importado é ignorado.
 *
 * A função [simulateNexusImport] é um espelho, em Kotlin, das regras
 * propostas para a ação "importleitor" do Nexus (ainda a aprovar pelo
 * Luciano) — ela existe para provar que o arquivo exportado carrega tudo o
 * que a importação precisa, e não é o código do Nexus em si.
 */
class LeitorNexusExportTest {

    private val saoPaulo = TimeZone.getTimeZone("America/Sao_Paulo")

    // O Leitor usa o fuso do aparelho (no celular do Luciano, America/Sao_Paulo).
    // Na JVM do teste o padrão é UTC, então fixamos o padrão aqui para simular o celular.
    init {
        TimeZone.setDefault(saoPaulo)
    }

    private val targets = DriverTargets(
        minRsPerKm = 2.00,
        idealRsPerKm = 2.50,
        minRsPerHour = 57.0,
        idealRsPerHour = 65.0,
        costPerKm = 0.99,
        useDetailedExpenseCalc = false,
        includePickupInCalc = true
    )

    /** Instante em milissegundos para dia/hora locais em São Paulo. */
    private fun millis(day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(saoPaulo).apply {
            set(2026, Calendar.DECEMBER, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun parseUberExclusive3006() = RideOfferParser.parse(
        """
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
        """.trimIndent(),
        targets, ReadSource.ACCESSIBILITY, "com.ubercab.driver"
    )!!

    private fun parseUber2680() = RideOfferParser.parse(
        """
            UberX
            R$ 26,80
            1,4 km (4 min) até embarque
            Av. Paulista, 1000 - Bela Vista
            8,2 km (18 min) viagem
            Rua dos Pinheiros, 450 - Pinheiros
        """.trimIndent(),
        targets, ReadSource.ACCESSIBILITY
    )!!

    private fun parseUber3200() = RideOfferParser.parse(
        """
            UberX
            R$ 32,00
            1,5 km (4 min)
            Av. Paulista, 1000
            8,5 km (16 min)
            Rua Vergueiro, 2100
        """.trimIndent(),
        targets, ReadSource.ACCESSIBILITY
    )!!

    private fun parse99_1120() = RideOfferParser.parse(
        """
            99Pop
            R$ 11,20
            2,3 km (7 min)
            7,9 km (21 min)
        """.trimIndent(),
        targets, ReadSource.MANUAL_PASTE
    )!!

    private fun parse99_1200() = RideOfferParser.parse(
        """
            99Pop
            R$ 12,00
            2,0 km (6 min)
            Av. Brasil, 400
            8,0 km (24 min)
            Rua Augusta, 1500
        """.trimIndent(),
        targets, ReadSource.ACCESSIBILITY
    )!!

    @Test
    fun shiftDayAppliesMidnightRollover() {
        // 01:30 de 06/12 pertence ao turno de 05/12 (99 vira à meia-noite, Uber às 4h).
        assertEquals("2026-12-05", LeitorNexusExport.shiftDay(millis(6, 1, 30), saoPaulo))
        // 03:59 ainda é do dia anterior; 04:00 já é do próprio dia.
        assertEquals("2026-12-05", LeitorNexusExport.shiftDay(millis(6, 3, 59), saoPaulo))
        assertEquals("2026-12-06", LeitorNexusExport.shiftDay(millis(6, 4, 0), saoPaulo))
        assertEquals("2026-12-06", LeitorNexusExport.shiftDay(millis(6, 15, 0), saoPaulo))
        assertEquals(1, LeitorNexusExport.hourOfDay(millis(6, 1, 30), saoPaulo))
        assertEquals(15, LeitorNexusExport.hourOfDay(millis(6, 15, 0), saoPaulo))
    }

    @Test
    fun enrichedRideJsonCarriesNexusFields() {
        val ride = parseUberExclusive3006()
            .copy(decisionStatus = RideDecisionStatus.COMPLETED, timestampMillis = millis(5, 15, 0))
        val obj = LeitorNexusExport.enrichRideJson(JSONObject(RideShareFormatter.toJson(ride)))
        assertEquals("2026-12-05", obj.getString("diaTurno"))
        assertEquals(15, obj.getInt("horaLocal"))
        assertEquals(3006, obj.getInt("valorBrutoCentavos"))
        assertEquals("CONCLUIDA", obj.getString("situacao"))
        assertTrue(obj.getBoolean("receitaConfirmada"))
        // Campos originais continuam intactos.
        assertEquals(30.06, obj.getDouble("valorBruto"), 0.001)
        assertEquals(12.5, obj.getDouble("kmTotal"), 0.001)
    }

    private data class NexusImportResult(
        val imported: Int,
        val duplicatesIgnored: Int,
        val skippedAccepted: Int,
        val skippedRefused: Int,
        val skippedSeen: Int,
        val totalsCents: Map<String, Int>,
        val ridesPerDayApp: Map<String, Int>
    )

    /**
     * Espelho das regras propostas para a ação "importleitor" do Nexus.
     * NÃO é o código do Nexus: serve para provar que o arquivo exportado
     * permite aplicar as regras sem adivinhar nada.
     */
    private fun simulateNexusImport(bundleJson: String, alreadyImported: MutableSet<String>): NexusImportResult {
        val root = JSONObject(bundleJson)
        assertEquals("giro-leitor-corridas", root.getString("formato"))
        val arr = root.getJSONArray("corridas")
        var imported = 0
        var duplicates = 0
        var skippedAccepted = 0
        var skippedRefused = 0
        var skippedSeen = 0
        val totalsCents = mutableMapOf<String, Int>()
        val ridesPerDayApp = mutableMapOf<String, Int>()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            val situacao = r.getString("situacao")
            val idUnico = r.getString("idUnico")
            if (situacao != "CONCLUIDA" || !r.getBoolean("receitaConfirmada")) {
                when (situacao) {
                    "ACEITA" -> skippedAccepted++
                    "RECUSADA" -> skippedRefused++
                    else -> skippedSeen++
                }
                continue
            }
            if (idUnico in alreadyImported) {
                duplicates++
                continue
            }
            alreadyImported.add(idUnico)
            val app = when (r.getString("app")) {
                "Uber" -> "uber"
                "99" -> "99"
                "inDrive" -> "indrive"
                else -> "other"
            }
            val key = "${r.getString("diaTurno")}|$app"
            totalsCents[key] = (totalsCents[key] ?: 0) + r.getInt("valorBrutoCentavos")
            ridesPerDayApp[key] = (ridesPerDayApp[key] ?: 0) + 1
            imported++
        }
        return NexusImportResult(
            imported, duplicates, skippedAccepted, skippedRefused, skippedSeen,
            totalsCents, ridesPerDayApp
        )
    }

    @Test
    fun roundTripOnlyCompletedRidesCountAndDuplicateIsIgnored() {
        val completedUber = parseUberExclusive3006()
            .copy(decisionStatus = RideDecisionStatus.COMPLETED, timestampMillis = millis(5, 15, 0))
        val completed99 = parse99_1120()
            .copy(decisionStatus = RideDecisionStatus.COMPLETED, timestampMillis = millis(5, 16, 30))
        val acceptedNotCompleted = parseUber2680()
            .copy(decisionStatus = RideDecisionStatus.ACCEPTED, timestampMillis = millis(5, 17, 0))
        val refused = parse99_1200()
            .copy(decisionStatus = RideDecisionStatus.REJECTED, timestampMillis = millis(5, 18, 0))
        // Oferta vista de madrugada: pertence ao turno de 04/12 e não é receita.
        val seenOvernight = parseUber3200()
            .copy(decisionStatus = RideDecisionStatus.PENDING, timestampMillis = millis(5, 1, 30))

        val rides = listOf(completedUber, completed99, acceptedNotCompleted, refused, seenOvernight)
        val bundle = LeitorNexusExport.toNexusBundleJson(
            rides = rides,
            expenses = emptyList<ExpenseEntry>(),
            targets = targets,
            period = RideShareFormatter.ExportPeriod.ALL,
            nowMillis = millis(6, 12, 0)
        )

        val root = JSONObject(bundle)
        assertEquals("GiroLeitor", root.getString("origemApp"))
        assertEquals(2, root.getInt("versao"))
        assertEquals(5, root.getJSONArray("corridas").length())
        // A oferta da madrugada cai no turno do dia anterior.
        val seenJson = root.getJSONArray("corridas").getJSONObject(4)
        assertEquals("2026-12-04", seenJson.getString("diaTurno"))

        // Simula que a corrida 99 concluída já tinha sido importada antes.
        val alreadyImported = mutableSetOf<String>()
        val completed99Id = root.getJSONArray("corridas").getJSONObject(1).getString("idUnico")
        alreadyImported.add(completed99Id)

        val result = simulateNexusImport(bundle, alreadyImported)

        // Só a Uber concluída nova entra: a 99 concluída é duplicata, a aceita,
        // a recusada e a vista ficam de fora do faturamento.
        assertEquals(1, result.imported)
        assertEquals(1, result.duplicatesIgnored)
        assertEquals(1, result.skippedAccepted)
        assertEquals(1, result.skippedRefused)
        assertEquals(1, result.skippedSeen)
        assertEquals(mapOf("2026-12-05|uber" to 3006), result.totalsCents)
        assertEquals(mapOf("2026-12-05|uber" to 1), result.ridesPerDayApp)

        // Reimportar o mesmo arquivo não muda nada: tudo vira duplicata.
        val second = simulateNexusImport(bundle, alreadyImported)
        assertEquals(0, second.imported)
        assertEquals(2, second.duplicatesIgnored)
        assertEquals(1, second.skippedAccepted)
        assertEquals(1, second.skippedRefused)
        assertEquals(1, second.skippedSeen)
        assertTrue(second.totalsCents.isEmpty())
    }
}
