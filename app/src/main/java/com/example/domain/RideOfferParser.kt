package com.example.domain

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

object RideOfferParser {

    // Matches: R$ 24,50 | R$24.50 | + R$ 4,00 | R$ 15 (excludes rate strings like R$ 2,10/km or R$ 45/h)
    private val currencyRegex = Regex("""(\+\s*)?R\$\s*(\d{1,4}(?:[.,]\d{1,2})?)(?!\s*/\s*(?:km|h|hora|min|m)\b)""", RegexOption.IGNORE_CASE)

    // Fallback currency without R$ if near ride context (e.g., "24,50" standalone on Uber/99 cards)
    private val standaloneDecimalBrlRegex = Regex("""\b(\d{1,3},\d{2})\b(?!\s*/\s*(?:km|h|hora|min|m)\b)""")

    // Matches: 1,8 km | 12.4 km | 850 m | 450 metros (excludes speed like 60 km/h)
    private val distanceRegex = Regex("""(\d{1,4}(?:[.,]\d{1,2})?)\s*(km|m|metros?)\b(?!\s*/\s*h\b)""", RegexOption.IGNORE_CASE)

    // Matches: 1 h 15 min | 1h05 | 22 min | 4 mins | 15 minutos
    private val hourMinRegex = Regex("""(\d{1,2})\s*h(?:oras?)?\s*(?:(\d{1,2})\s*(?:min|m)?)?""", RegexOption.IGNORE_CASE)
    private val minutesRegex = Regex("""(\d{1,3})\s*(?:min(?:uto)?s?)\b""", RegexOption.IGNORE_CASE)

    private val walletOrSummaryNoiseRegex = Regex(
        """\b(hoje|saldo|ganhos?|carteira|faturado|meta|semanal|repasse|total do dia|última viagem|estimativa de ganhos?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val navNoiseRegex = Regex(
        """\b(km/h|velocidade|vire à|rotatória|radar|bateria)\b""",
        RegexOption.IGNORE_CASE
    )

    private val explicitOriginRegex = Regex("""^(?:origem|embarque|coleta|de)\s*[:\-]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val explicitDestRegex = Regex("""^(?:destino|desembarque|entrega|para)\s*[:\-]\s*(.+)$""", RegexOption.IGNORE_CASE)

    // Passenger rating patterns: ★ 4,88 | ⭐ 4.92 | Nota: 4,85 | 4,90 ★ | 4,82 (120) | standalone 4,92
    private val ratingBeforeRegex = Regex("""(?:★|⭐|nota|avalia[çc][ãa]o)\s*[:\-]?\s*([1-5][.,]\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val ratingAfterRegex = Regex("""\b([1-5][.,]\d{1,2})\s*(?:★|⭐|\(\d{1,5}\))""")
    private val standaloneRatingRegex = Regex("""^[★⭐]?\s*([2-5][.,]\d{2})\s*[★⭐]?$""")

    private val streetPrefixRegex = Regex(
        """\b(rua|r\.|av\.|avenida|alameda|al\.|travessa|estrada|rodovia|rod\.|praça|pça|largo|vila|jardim|jd\.|parque|setor|quadra)\b""",
        RegexOption.IGNORE_CASE
    )

    private val uiNoiseRegex = Regex(
        """^(uber|uberx|uber comfort|uber black|99pop|99moto|99plus|99|indrive|ifood|lalamove|aceitar|recusar|ofertar|ofereça|viagem|corrida|até embarque|dinheiro|cartão|pix)$""",
        RegexOption.IGNORE_CASE
    )

    fun parse(
        rawText: String,
        targets: DriverTargets,
        source: ReadSource,
        packageName: String? = null
    ): ParsedRide? {
        val cleaned = rawText.trim()
        if (cleaned.length < 4) return null

        val platform = RidePlatform.fromPackageOrText(packageName, cleaned)

        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val fareSourceText = lines
            .filterNot { walletOrSummaryNoiseRegex.containsMatchIn(it) }
            .joinToString("\n")
            .ifBlank { cleaned }

        val distanceSourceText = lines
            .filterNot { walletOrSummaryNoiseRegex.containsMatchIn(it) || navNoiseRegex.containsMatchIn(it) }
            .joinToString("\n")
            .ifBlank { cleaned }

        // 1. Extract monetary amounts
        val currencyMatches = currencyRegex.findAll(fareSourceText).toList()
        var mainFare = 0.0
        var bonusFare = 0.0

        if (currencyMatches.isNotEmpty()) {
            val regularAmounts = mutableListOf<Double>()
            val bonusAmounts = mutableListOf<Double>()
            for (m in currencyMatches) {
                val isBonus = m.groupValues[1].contains("+")
                val value = parsePtNumber(m.groupValues[2]) ?: continue
                if (value <= 0.0 || value > 5000.0) continue
                if (isBonus) bonusAmounts.add(value) else regularAmounts.add(value)
            }
            mainFare = regularAmounts.maxOrNull() ?: bonusAmounts.firstOrNull() ?: 0.0
            bonusFare = if (regularAmounts.isNotEmpty()) bonusAmounts.sum() else 0.0
        } else {
            val fallbackValues = standaloneDecimalBrlRegex.findAll(fareSourceText)
                .mapNotNull { parsePtNumber(it.groupValues[1]) }
                .filter { it in 4.0..2000.0 }
                .toList()
            if (fallbackValues.isNotEmpty()) {
                mainFare = fallbackValues.maxOrNull() ?: 0.0
            }
        }

        if (mainFare <= 0.0) return null

        // 2. Extract distances in km
        val distancesKm = distanceRegex.findAll(distanceSourceText).mapNotNull { match ->
            val rawNum = parsePtNumber(match.groupValues[1]) ?: return@mapNotNull null
            val unit = match.groupValues[2].lowercase()
            val km = if (unit.startsWith("m")) rawNum / 1000.0 else rawNum
            if (km in 0.05..999.0) km else null
        }.toList()

        if (distancesKm.isEmpty()) return null

        val pickupKm: Double
        val tripKm: Double
        if (distancesKm.size >= 2) {
            pickupKm = distancesKm[0]
            tripKm = distancesKm[1]
        } else {
            pickupKm = 0.0
            tripKm = distancesKm[0]
        }

        val effectiveKm = if (targets.includePickupInCalc) {
            (pickupKm + tripKm).coerceAtLeast(0.1)
        } else {
            tripKm.coerceAtLeast(0.1)
        }

        // 3. Extract durations in minutes
        val durationsMin = mutableListOf<Int>()
        val textWithoutHourBlocks = hourMinRegex.replace(cleaned) { match ->
            val hours = match.groupValues[1].toIntOrNull() ?: 0
            val mins = match.groupValues[2].toIntOrNull() ?: 0
            val total = hours * 60 + mins
            if (total in 1..600) {
                durationsMin.add(total)
            }
            " "
        }
        minutesRegex.findAll(textWithoutHourBlocks).forEach { match ->
            val mins = match.groupValues[1].toIntOrNull()
            if (mins != null && mins in 1..600) {
                durationsMin.add(mins)
            }
        }

        val pickupMinutes: Int
        val tripMinutes: Int
        when {
            durationsMin.size >= 2 -> {
                pickupMinutes = durationsMin[0]
                tripMinutes = durationsMin[1]
            }
            durationsMin.size == 1 -> {
                pickupMinutes = 0
                tripMinutes = durationsMin[0]
            }
            else -> {
                pickupMinutes = 0
                tripMinutes = (effectiveKm * 2.2).roundToInt().coerceAtLeast(2)
            }
        }

        val effectiveMinutes = if (targets.includePickupInCalc) {
            (pickupMinutes + tripMinutes).coerceAtLeast(1)
        } else {
            tripMinutes.coerceAtLeast(1)
        }

        // 4. Extract Origin & Destination addresses/neighborhoods (for notifications & history)
        val (originAddress, destinationAddress) = extractRouteAddresses(cleaned)

        // 5. Extract Passenger Rating (1.00..5.00)
        val passengerRating = extractPassengerRating(lines)

        val totalFare = mainFare + bonusFare
        val rsPerKm = totalFare / effectiveKm
        val rsPerHour = totalFare / (effectiveMinutes / 60.0)
        val rsPerMin = totalFare / effectiveMinutes
        val estimatedCost = effectiveKm * targets.effectiveCostPerKm
        val netProfit = totalFare - estimatedCost
        val netRsPerKm = netProfit / effectiveKm
        val netRsPerHour = netProfit / (effectiveMinutes / 60.0)

        val verdict = evaluateVerdict(rsPerKm, rsPerHour, targets, passengerRating)

        return ParsedRide(
            rawText = cleaned.take(600),
            platform = platform,
            fareBrl = mainFare,
            bonusBrl = bonusFare,
            pickupKm = pickupKm,
            tripKm = tripKm,
            pickupMinutes = pickupMinutes,
            tripMinutes = tripMinutes,
            totalKm = effectiveKm,
            totalMinutes = effectiveMinutes,
            rsPerKm = rsPerKm,
            rsPerHour = rsPerHour,
            rsPerMin = rsPerMin,
            estimatedCost = estimatedCost,
            netProfit = netProfit,
            netRsPerKm = netRsPerKm,
            netRsPerHour = netRsPerHour,
            verdict = verdict,
            source = source,
            originAddress = originAddress,
            destinationAddress = destinationAddress,
            passengerRating = passengerRating
        )
    }

    internal fun extractPassengerRating(lines: List<String>): Double? {
        for (line in lines) {
            if (currencyRegex.containsMatchIn(line) || distanceRegex.containsMatchIn(line)) continue
            val beforeMatch = ratingBeforeRegex.find(line)
            if (beforeMatch != null) {
                val parsed = parsePtNumber(beforeMatch.groupValues[1])
                if (parsed != null && parsed in 1.0..5.0) return parsed
            }
            val afterMatch = ratingAfterRegex.find(line)
            if (afterMatch != null) {
                val parsed = parsePtNumber(afterMatch.groupValues[1])
                if (parsed != null && parsed in 1.0..5.0) return parsed
            }
        }
        for (line in lines) {
            if (currencyRegex.containsMatchIn(line) || distanceRegex.containsMatchIn(line)) continue
            val standalone = standaloneRatingRegex.matchEntire(line)
            if (standalone != null) {
                val parsed = parsePtNumber(standalone.groupValues[1])
                if (parsed != null && parsed in 2.5..5.0) return parsed
            }
        }
        return null
    }

    internal fun extractRouteAddresses(text: String): Pair<String, String> {
        val lines = text.lines()
            .map { it.trim().replace(Regex("""^[•●◦○▪▸\-\*]\s*"""), "") }
            .filter { it.length >= 4 }

        var explicitOrigin = ""
        var explicitDest = ""
        val addressCandidates = mutableListOf<String>()

        for (line in lines) {
            val originMatch = explicitOriginRegex.matchEntire(line)
            if (originMatch != null) {
                explicitOrigin = originMatch.groupValues[1].trim()
                continue
            }
            val destMatch = explicitDestRegex.matchEntire(line)
            if (destMatch != null) {
                explicitDest = destMatch.groupValues[1].trim()
                continue
            }

            if (uiNoiseRegex.matches(line)) continue
            if (currencyRegex.containsMatchIn(line)) continue
            // Skip pure distance/time lines like "1,4 km (4 min) até embarque"
            val isPureMetricLine = distanceRegex.containsMatchIn(line) &&
                !streetPrefixRegex.containsMatchIn(line) &&
                !line.contains(" - ")
            if (isPureMetricLine) continue
            // Skip pure rating lines like "4,92" or "★ 4.95"
            if (line.matches(Regex("""^[★⭐]?\s*\d[.,]\d{1,2}(\s*\(\d+\))?$"""))) continue

            val looksLikeAddress = streetPrefixRegex.containsMatchIn(line) ||
                line.contains(",") ||
                line.contains(" - ")
            if (looksLikeAddress && line.length in 5..120) {
                addressCandidates.add(line)
            }
        }

        val origin = explicitOrigin.ifBlank { addressCandidates.getOrNull(0).orEmpty() }
        val destination = explicitDest.ifBlank {
            if (explicitOrigin.isBlank()) {
                addressCandidates.getOrNull(1).orEmpty()
            } else {
                addressCandidates.firstOrNull { !it.equals(origin, ignoreCase = true) }.orEmpty()
            }
        }
        return origin to destination
    }

    fun evaluateRatingStatus(passengerRating: Double?, targets: DriverTargets): RatingStatus {
        if (passengerRating == null || passengerRating <= 0.0) return RatingStatus.UNKNOWN
        return when {
            passengerRating >= targets.idealPassengerRating -> RatingStatus.GOOD
            passengerRating >= targets.minPassengerRating -> RatingStatus.MEDIUM
            else -> RatingStatus.LOW
        }
    }

    fun evaluateVerdict(
        rsPerKm: Double,
        rsPerHour: Double,
        targets: DriverTargets,
        passengerRating: Double? = null
    ): RideVerdict {
        val baseVerdict = when {
            rsPerKm >= targets.idealRsPerKm && rsPerHour >= targets.idealRsPerHour -> RideVerdict.OTIMA
            rsPerKm >= targets.minRsPerKm && rsPerHour >= targets.minRsPerHour -> RideVerdict.BOA
            rsPerKm >= targets.minRsPerKm * 0.85 || rsPerHour >= targets.minRsPerHour * 0.85 -> RideVerdict.ATENCAO
            else -> RideVerdict.RECUSAR
        }
        if (passengerRating != null && passengerRating > 0.0 && passengerRating < targets.minPassengerRating) {
            return if (passengerRating < (targets.minPassengerRating - 0.25)) {
                RideVerdict.RECUSAR
            } else if (baseVerdict == RideVerdict.OTIMA || baseVerdict == RideVerdict.BOA) {
                RideVerdict.ATENCAO
            } else {
                baseVerdict
            }
        }
        return baseVerdict
    }

    fun recalculate(ride: ParsedRide, targets: DriverTargets): ParsedRide {
        val effectiveKm = if (targets.includePickupInCalc) {
            (ride.pickupKm + ride.tripKm).coerceAtLeast(0.1)
        } else {
            ride.tripKm.coerceAtLeast(0.1)
        }
        val effectiveMinutes = if (targets.includePickupInCalc) {
            (ride.pickupMinutes + ride.tripMinutes).coerceAtLeast(1)
        } else {
            ride.tripMinutes.coerceAtLeast(1)
        }
        val totalFare = ride.totalFare
        val rsPerKm = totalFare / effectiveKm
        val rsPerHour = totalFare / (effectiveMinutes / 60.0)
        val rsPerMin = totalFare / effectiveMinutes
        val estimatedCost = effectiveKm * targets.effectiveCostPerKm
        val netProfit = totalFare - estimatedCost
        val netRsPerKm = netProfit / effectiveKm
        val netRsPerHour = netProfit / (effectiveMinutes / 60.0)
        return ride.copy(
            totalKm = effectiveKm,
            totalMinutes = effectiveMinutes,
            rsPerKm = rsPerKm,
            rsPerHour = rsPerHour,
            rsPerMin = rsPerMin,
            estimatedCost = estimatedCost,
            netProfit = netProfit,
            netRsPerKm = netRsPerKm,
            netRsPerHour = netRsPerHour,
            verdict = evaluateVerdict(rsPerKm, rsPerHour, targets, ride.passengerRating)
        )
    }

    private fun parsePtNumber(raw: String): Double? {
        val normalized = raw.trim().replace(",", ".")
        return normalized.toDoubleOrNull()
    }
}

object RideShareFormatter {
    private val ptBr = Locale("pt", "BR")
    private val brlFormat: NumberFormat = NumberFormat.getCurrencyInstance(ptBr)
    private val timeFormat = SimpleDateFormat("dd/MM HH:mm", ptBr)
    private val isoLocalFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)

    private fun formatLocalIsoWithOffset(millis: Long): String {
        val base = isoLocalFormat.format(Date(millis))
        val offsetMillis = TimeZone.getDefault().getOffset(millis)
        if (offsetMillis == 0) return "${base}Z"
        val sign = if (offsetMillis >= 0) "+" else "-"
        val totalMinutes = abs(offsetMillis) / 60000
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return String.format(Locale.US, "%s%s%02d:%02d", base, sign, hours, minutes)
    }

    fun buildStableRideId(ride: ParsedRide): String {
        val platformKey = ride.platform.displayName.uppercase(Locale.ROOT)
        val valorStr = String.format(Locale.US, "%.2f", round2(ride.totalFare))
        val kmStr = String.format(Locale.US, "%.2f", round2(ride.totalKm))
        val payload = "$platformKey|${ride.timestampMillis}|$valorStr|$kmStr"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(20)
        return "gl1-$hex"
    }

    fun formatBrl(value: Double): String = brlFormat.format(value)

    fun formatDecimal(value: Double, decimals: Int = 2): String =
        String.format(ptBr, "%.${decimals}f", value)

    private fun encodeQueryParam(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    fun buildGoogleMapsUrl(origin: String, destination: String): String? {
        val o = origin.trim()
        val d = destination.trim()
        return when {
            o.isNotEmpty() && d.isNotEmpty() -> {
                "https://www.google.com/maps/dir/?api=1&origin=${encodeQueryParam(o)}&destination=${encodeQueryParam(d)}&travelmode=driving"
            }
            d.isNotEmpty() -> {
                "https://www.google.com/maps/search/?api=1&query=${encodeQueryParam(d)}"
            }
            o.isNotEmpty() -> {
                "https://www.google.com/maps/search/?api=1&query=${encodeQueryParam(o)}"
            }
            else -> null
        }
    }

    fun toShareSummary(ride: ParsedRide): String {
        return buildString {
            val decisionSuffix = if (ride.decisionStatus != RideDecisionStatus.PENDING) {
                " • ${ride.decisionStatus.label}"
            } else {
                ""
            }
            appendLine("Giro Pró Nexus • ${ride.platform.displayName} [${ride.verdict.label}$decisionSuffix]")
            appendLine("Valor: ${formatBrl(ride.totalFare)} | Líq: ${formatBrl(ride.netProfit)}")
            appendLine("Ganho/km: ${formatBrl(ride.rsPerKm)}/km")
            appendLine("Ganho/hora: ${formatBrl(ride.rsPerHour)}/h (${formatBrl(ride.rsPerMin)}/min)")
            append("Rota: ${formatDecimal(ride.totalKm, 1)} km • ${ride.totalMinutes} min")
            ride.passengerRating?.let { rating ->
                append(" • Nota ★ ${formatDecimal(rating, 2)}")
            }
            if (ride.originAddress.isNotBlank()) {
                appendLine()
                append("Origem: ${ride.originAddress}")
            }
            if (ride.destinationAddress.isNotBlank()) {
                appendLine()
                append("Destino: ${ride.destinationAddress}")
            }
        }
    }

    fun toJson(ride: ParsedRide): String {
        val isCompleted = ride.decisionStatus == RideDecisionStatus.COMPLETED
        val isAcceptedOrCompleted = ride.decisionStatus == RideDecisionStatus.ACCEPTED || isCompleted
        val regionName = RideAnalytics.extractRegionName(ride.originAddress)
            .ifBlank { RideAnalytics.extractRegionName(ride.destinationAddress) }

        return JSONObject().apply {
            put("idUnico", buildStableRideId(ride))
            put("situacao", ride.decisionStatus.exportSituacao)
            put("receitaConfirmada", isCompleted && ride.totalFare > 0.0)
            put("dataHora", isoLocalFormat.format(Date(ride.timestampMillis)))
            put("dataHoraIso", formatLocalIsoWithOffset(ride.timestampMillis))
            put("app", ride.platform.displayName)
            put("valorBruto", round2(ride.totalFare))
            put("kmTotal", round2(ride.totalKm))
            put("minutosTotal", ride.totalMinutes)
            put("regiao", regionName)
            put("origemEndereco", ride.originAddress)
            put("destinoEndereco", ride.destinationAddress)
            // Legacy compatibility fields
            put("id", ride.id)
            put("statusDecisao", ride.decisionStatus.label)
            put("aceita", isAcceptedOrCompleted)
            put("bonus", round2(ride.bonusBrl))
            put("rsPorKm", round2(ride.rsPerKm))
            put("rsPorHora", round2(ride.rsPerHour))
            put("rsPorMinuto", round2(ride.rsPerMin))
            put("liquidoPorKm", round2(ride.netRsPerKm))
            put("lucroLiquido", round2(ride.netProfit))
            put("custoEstimado", round2(ride.estimatedCost))
            put("kmDeslocamento", round2(ride.pickupKm))
            put("kmViagem", round2(ride.tripKm))
            put("notaPassageiro", ride.passengerRating?.let { round2(it) } ?: JSONObject.NULL)
            put("veredito", ride.verdict.label)
            put("origem", ride.source.label)
        }.toString(2)
    }

    fun toJsonArray(rides: List<ParsedRide>): String {
        val arr = JSONArray()
        rides.forEach { ride ->
            arr.put(JSONObject(toJson(ride)))
        }
        return arr.toString(2)
    }

    fun toCsv(rides: List<ParsedRide>): String {
        val header = "data_hora,plataforma,veredito,decisao,valor_bruto,lucro_liquido,km_total,minutos_total,rs_por_km,rs_por_hora,rs_por_min,nota_passageiro,origem,destino"
        val rows = rides.joinToString("\n") { ride ->
            listOf(
                timeFormat.format(Date(ride.timestampMillis)),
                ride.platform.displayName,
                ride.verdict.label,
                ride.decisionStatus.label,
                String.format(Locale.US, "%.2f", ride.totalFare),
                String.format(Locale.US, "%.2f", ride.netProfit),
                String.format(Locale.US, "%.2f", ride.totalKm),
                ride.totalMinutes.toString(),
                String.format(Locale.US, "%.2f", ride.rsPerKm),
                String.format(Locale.US, "%.2f", ride.rsPerHour),
                String.format(Locale.US, "%.2f", ride.rsPerMin),
                ride.passengerRating?.let { String.format(Locale.US, "%.2f", it) } ?: "",
                "\"${ride.originAddress.replace("\"", "'")}\"",
                "\"${ride.destinationAddress.replace("\"", "'")}\""
            ).joinToString(",")
        }
        return "$header\n$rows"
    }

    enum class ExportPeriod(val label: String, val daysBack: Int?) {
        TODAY("Hoje", 1),
        WEEK("7 dias", 7),
        MONTH("30 dias", 30),
        ALL("Tudo", null)
    }

    fun toFinancialExportJson(
        rides: List<ParsedRide>,
        expenses: List<ExpenseEntry>,
        targets: DriverTargets,
        period: ExportPeriod = ExportPeriod.ALL,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val cutoffMillis = period.daysBack?.let { days ->
            nowMillis - (days.toLong() * 24L * 60L * 60L * 1000L)
        } ?: Long.MIN_VALUE

        val filteredRides = rides.filter { it.timestampMillis >= cutoffMillis }
        val filteredExpenses = expenses.filter { it.timestampMillis >= cutoffMillis }

        val ridesArr = JSONArray()
        filteredRides.forEach { ride ->
            ridesArr.put(JSONObject(toJson(ride)))
        }

        val expensesArr = JSONArray()
        filteredExpenses.forEach { exp ->
            expensesArr.put(
                JSONObject().apply {
                    put("id", exp.id)
                    put("dataHora", isoLocalFormat.format(Date(exp.timestampMillis)))
                    put("categoria", exp.category.label)
                    put("valor", round2(exp.amountBrl))
                    put("observacao", exp.note)
                }
            )
        }

        val costsObj = JSONObject().apply {
            put("combustivelPorKm", round2(targets.fuelCostPerKm))
            put("custoCarroPorKm", round2(targets.fixedCostPerKm))
            put("custoTotalPorKm", round2(targets.effectiveCostPerKm))
            put("gastoFixoDiario", round2(targets.dailyFixedExpense))
            put("gastoFixoMensal", round2(targets.totalMonthlyFixedExpenses))
        }

        return JSONObject().apply {
            put("origemApp", "GiroLeitor")
            put("versao", 2)
            put("formato", "giro-leitor-corridas")
            put("exportadoEm", formatLocalIsoWithOffset(nowMillis))
            put("periodo", period.label)
            put("corridas", ridesArr)
            put("custosConfigurados", costsObj)
            put("gastos", expensesArr)
        }.toString(2)
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
