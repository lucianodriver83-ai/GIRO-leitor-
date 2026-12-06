package com.example.domain

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Enriquecimento do JSON exportado pelo Giro Leitor para importação no
 * GIRO PRO NEXUS (integração offline por arquivo, sem Firebase/servidor).
 *
 * O formato base continua sendo o de [RideShareFormatter.toFinancialExportJson]
 * (origemApp=GiroLeitor, versao=2, formato="giro-leitor-corridas"). Aqui só
 * acrescentamos, em cada corrida, os campos que o Nexus precisa para importar
 * sem adivinhar nada — sem mudar o formato e sem quebrar quem já lê o
 * arquivo antigo (campos novos são ignorados por quem não os conhece):
 *
 * - "diaTurno": dia do turno ao qual a corrida pertence ("yyyy-MM-dd").
 *   Regra do Luciano: o turno vale pelo dia em que começou. A 99 vira o dia
 *   à meia-noite e a Uber às 4h, então uma corrida lida entre 00:00 e 03:59
 *   pertence ao turno do dia anterior.
 * - "valorBrutoCentavos": valor bruto em centavos (inteiro), para o Nexus
 *   não depender de arredondamento de número com vírgula.
 * - "horaLocal": hora do dia (0-23, horário local) em que a oferta foi lida,
 *   para a análise de rentabilidade por horário no Nexus.
 */
object LeitorNexusExport {

    /** Dia do turno de uma leitura, aplicando a regra da virada (00:00–03:59 = dia anterior). */
    fun shiftDay(millis: Long, zone: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(zone).apply { timeInMillis = millis }
        if (cal.get(Calendar.HOUR_OF_DAY) < 4) cal.add(Calendar.DAY_OF_YEAR, -1)
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }.format(cal.time)
    }

    /** Hora do dia (0-23, horário local) de uma leitura. */
    fun hourOfDay(millis: Long, zone: TimeZone = TimeZone.getDefault()): Int =
        Calendar.getInstance(zone).apply { timeInMillis = millis }.get(Calendar.HOUR_OF_DAY)

    /** Lê um "dataHoraIso" (yyyy-MM-dd'T'HH:mm:ss±HH:mm) e devolve o instante em ms. */
    fun parseIsoWithOffset(iso: String): Long? = runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(iso)?.time
    }.getOrNull()

    /**
     * Acrescenta "diaTurno", "valorBrutoCentavos" e "horaLocal" a um objeto de
     * corrida como o produzido por [RideShareFormatter.toJson]. Não remove nem
     * altera nenhum campo existente.
     */
    fun enrichRideJson(rideJson: JSONObject): JSONObject {
        val millis = parseIsoWithOffset(rideJson.optString("dataHoraIso", ""))
        if (millis != null) {
            rideJson.put("diaTurno", shiftDay(millis))
            rideJson.put("horaLocal", hourOfDay(millis))
        }
        val valorBruto = rideJson.optDouble("valorBruto", Double.NaN)
        if (!valorBruto.isNaN()) {
            rideJson.put("valorBrutoCentavos", (valorBruto * 100.0).roundToInt())
        }
        return rideJson
    }

    /**
     * Pacote de exportação completo no formato que o GIRO PRO NEXUS importa:
     * mesmo envelope de [RideShareFormatter.toFinancialExportJson], com cada
     * corrida enriquecida por [enrichRideJson].
     */
    fun toNexusBundleJson(
        rides: List<ParsedRide>,
        expenses: List<ExpenseEntry>,
        targets: DriverTargets,
        period: RideShareFormatter.ExportPeriod = RideShareFormatter.ExportPeriod.ALL,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val base = JSONObject(
            RideShareFormatter.toFinancialExportJson(rides, expenses, targets, period, nowMillis)
        )
        val arr = base.optJSONArray("corridas") ?: return base.toString(2)
        for (i in 0 until arr.length()) {
            enrichRideJson(arr.getJSONObject(i))
        }
        return base.toString(2)
    }
}
