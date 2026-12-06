package com.example.domain

import java.util.Calendar
import java.util.Locale

object RideAnalytics {

    fun computeHourlyStats(rides: List<ParsedRide>): List<HourlyEarningsStat> {
        if (rides.isEmpty()) return emptyList()
        // Leituras incompletas ou com valor incerto têm R$/km e R$/h zerados:
        // fora das médias, senão puxam "melhores horários" e comparativos
        // para baixo sem motivo.
        val ratedRides = rides.filter { !it.isFareUncertain && !it.hasIncompleteData }
        if (ratedRides.isEmpty()) return emptyList()
        val cal = Calendar.getInstance()
        val byHour = ratedRides.groupBy { ride ->
            cal.timeInMillis = ride.timestampMillis
            cal.get(Calendar.HOUR_OF_DAY)
        }

        return byHour.entries.map { (hour, hourRides) ->
            val byPlatform = hourRides.groupBy { it.platform }
            val topPlatformEntry = byPlatform.maxByOrNull { (_, pRides) ->
                pRides.map { it.rsPerHour }.average()
            }
            val topPlatform = topPlatformEntry?.key ?: RidePlatform.GENERIC
            val topPlatformAvgHour = topPlatformEntry?.value?.map { it.rsPerHour }?.average() ?: 0.0

            HourlyEarningsStat(
                hourOfDay = hour,
                rideCount = hourRides.size,
                avgRsPerKm = hourRides.map { it.rsPerKm }.average(),
                avgRsPerHour = hourRides.map { it.rsPerHour }.average(),
                avgNetProfit = hourRides.map { it.netProfit }.average(),
                topPlatform = topPlatform,
                topPlatformAvgRsPerHour = topPlatformAvgHour
            )
        }.sortedBy { it.hourOfDay }
    }

    fun computeBestHours(hourlyStats: List<HourlyEarningsStat>, limit: Int = 5): List<HourlyEarningsStat> {
        return hourlyStats
            .sortedWith(
                compareByDescending<HourlyEarningsStat> { it.avgRsPerHour }
                    .thenByDescending { it.avgRsPerKm }
            )
            .take(limit)
    }

    fun computePlatformComparison(rides: List<ParsedRide>): List<PlatformComparisonStat> {
        if (rides.isEmpty()) return emptyList()
        // Mesmo motivo do computeHourlyStats: só entram nas médias as
        // corridas com R$/km e R$/h calculados de verdade.
        val ratedRides = rides.filter { !it.isFareUncertain && !it.hasIncompleteData }
        if (ratedRides.isEmpty()) return emptyList()
        val cal = Calendar.getInstance()
        return ratedRides
            .groupBy { it.platform }
            .entries
            .map { (platform, pRides) ->
                val bestHour = pRides
                    .groupBy { ride ->
                        cal.timeInMillis = ride.timestampMillis
                        cal.get(Calendar.HOUR_OF_DAY)
                    }
                    .maxByOrNull { (_, hRides) -> hRides.map { it.rsPerHour }.average() }
                    ?.key

                PlatformComparisonStat(
                    platform = platform,
                    rideCount = pRides.size,
                    avgRsPerKm = pRides.map { it.rsPerKm }.average(),
                    avgRsPerHour = pRides.map { it.rsPerHour }.average(),
                    avgFare = pRides.map { it.totalFare }.average(),
                    bestHourOfDay = bestHour
                )
            }
            .sortedByDescending { it.avgRsPerHour }
    }

    /**
     * Região de uma corrida para estatísticas e exportação: primeiro a
     * região do GPS no momento do aceite (botão "Aceitei", Rodada 6), que
     * é o lugar onde ele realmente estava; depois o bairro do endereço de
     * origem da oferta e, por último, o do destino.
     */
    fun resolveRegionName(ride: ParsedRide): String =
        ride.regionName.ifBlank { extractRegionName(ride.originAddress) }
            .ifBlank { extractRegionName(ride.destinationAddress) }

    fun computeRegionStats(rides: List<ParsedRide>, limit: Int = 8): List<RegionEarningsStat> {
        if (rides.isEmpty()) return emptyList()
        val cal = Calendar.getInstance()
        val grouped = linkedMapOf<String, MutableList<ParsedRide>>()
        val displayNames = hashMapOf<String, String>()

        for (ride in rides.filter { !it.isFareUncertain && !it.hasIncompleteData }) {
            val rawRegion = resolveRegionName(ride)
            if (rawRegion.isBlank()) continue
            val key = rawRegion.lowercase(Locale("pt", "BR"))
            displayNames.putIfAbsent(key, rawRegion)
            grouped.getOrPut(key) { mutableListOf() }.add(ride)
        }

        return grouped.entries.map { (key, regionRides) ->
            val topPlatform = regionRides
                .groupBy { it.platform }
                .maxByOrNull { (_, pRides) -> pRides.map { it.rsPerHour }.average() }
                ?.key ?: RidePlatform.GENERIC

            val bestHour = regionRides
                .groupBy { ride ->
                    cal.timeInMillis = ride.timestampMillis
                    cal.get(Calendar.HOUR_OF_DAY)
                }
                .maxByOrNull { (_, hRides) -> hRides.map { it.rsPerHour }.average() }
                ?.key

            RegionEarningsStat(
                regionName = displayNames[key] ?: key,
                rideCount = regionRides.size,
                avgRsPerKm = regionRides.map { it.rsPerKm }.average(),
                avgRsPerHour = regionRides.map { it.rsPerHour }.average(),
                avgNetProfit = regionRides.map { it.netProfit }.average(),
                topPlatform = topPlatform,
                bestHourOfDay = bestHour
            )
        }.sortedWith(
            compareByDescending<RegionEarningsStat> { it.avgRsPerHour }
                .thenByDescending { it.avgRsPerKm }
        ).take(limit)
    }

    /**
     * Picks the best split-screen offer between two or more simultaneous active offers.
     * Prefers non-rejected rides, then higher net hourly + per-km profitability.
     */
    fun pickBestOfferPlatform(rides: List<ParsedRide>): RidePlatform? {
        val validRides = rides.filter { !it.isFareUncertain && !it.hasIncompleteData && it.totalFare > 0.0 }
        if (validRides.size < 2) return null
        val winner = validRides.maxByOrNull { ride ->
            val verdictBonus = when (ride.verdict) {
                RideVerdict.OTIMA -> 1000.0
                RideVerdict.BOA -> 500.0
                RideVerdict.ATENCAO -> 100.0
                RideVerdict.RECUSAR -> 0.0
            }
            verdictBonus + ride.netRsPerHour + (ride.netRsPerKm * 12.0)
        }
        return winner?.platform
    }

    internal fun extractRegionName(address: String): String {
        val cleaned = address.trim()
        if (cleaned.length < 3) return ""

        // e.g., "Av. Paulista, 1000 - Bela Vista" -> "Bela Vista"
        val dashIdx = cleaned.lastIndexOf(" - ")
        if (dashIdx > 0) {
            val afterDash = cleaned.substring(dashIdx + 3)
                .replace(Regex(""",\s*[A-Z]{2}$"""), "")
                .replace(Regex("""\b\d{5}-?\d{3}\b"""), "")
                .trim()
            val beforeDash = cleaned.substring(0, dashIdx).trim()
            val isGenericTerminal = Regex("""^(terminal|bloco|portão|setor|loja)\b""", RegexOption.IGNORE_CASE)
                .containsMatchIn(afterDash)
            val candidate = if (afterDash.length >= 3 && !isGenericTerminal && afterDash.any { it.isLetter() }) {
                afterDash
            } else {
                beforeDash
            }
            return stripHouseNumberAndCity(candidate)
        }

        // e.g., "Rua Augusta, 1500, Consolação, São Paulo" -> "Consolação"
        val commaParts = cleaned.split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (commaParts.size >= 3) {
            val neighborhood = commaParts.drop(1).firstOrNull { part ->
                part.any { it.isLetter() } &&
                    !part.matches(Regex("""^\d+[A-Za-z]?$""")) &&
                    !part.matches(Regex("""^[A-Z]{2}$"""))
            }
            if (!neighborhood.isNullOrBlank()) {
                return stripHouseNumberAndCity(neighborhood)
            }
        }

        return stripHouseNumberAndCity(commaParts.firstOrNull().orEmpty())
    }

    private fun stripHouseNumberAndCity(raw: String): String {
        return raw
            .replace(Regex(""",\s*\d+.*$"""), "")
            .replace(Regex("""\b\d{5}-?\d{3}\b"""), "")
            .trim()
            .take(32)
    }

    fun computeTodayAcceptedGross(
        rides: List<ParsedRide>,
        nowMillis: Long = System.currentTimeMillis()
    ): Double {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val currentYear = nowCal.get(Calendar.YEAR)
        val currentMonth = nowCal.get(Calendar.MONTH)
        val currentDayOfYear = nowCal.get(Calendar.DAY_OF_YEAR)
        val itemCal = Calendar.getInstance()
        var total = 0.0
        for (ride in rides) {
            if (ride.decisionStatus != RideDecisionStatus.ACCEPTED &&
                ride.decisionStatus != RideDecisionStatus.COMPLETED
            ) continue
            itemCal.timeInMillis = ride.timestampMillis
            if (itemCal.get(Calendar.YEAR) == currentYear &&
                itemCal.get(Calendar.MONTH) == currentMonth &&
                itemCal.get(Calendar.DAY_OF_YEAR) == currentDayOfYear
            ) {
                total += ride.totalFare
            }
        }
        return total
    }

    fun computeCashflowSummary(
        rides: List<ParsedRide>,
        expenses: List<ExpenseEntry>,
        nowMillis: Long = System.currentTimeMillis()
    ): FinanceCashflowSummary {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val currentYear = nowCal.get(Calendar.YEAR)
        val currentMonth = nowCal.get(Calendar.MONTH)
        val currentDayOfYear = nowCal.get(Calendar.DAY_OF_YEAR)
        val itemCal = Calendar.getInstance()

        var todayGross = 0.0
        var todayRideCost = 0.0
        var monthGross = 0.0
        var monthRideCost = 0.0

        for (ride in rides) {
            if (ride.decisionStatus != RideDecisionStatus.ACCEPTED &&
                ride.decisionStatus != RideDecisionStatus.COMPLETED
            ) continue
            itemCal.timeInMillis = ride.timestampMillis
            val y = itemCal.get(Calendar.YEAR)
            val m = itemCal.get(Calendar.MONTH)
            val d = itemCal.get(Calendar.DAY_OF_YEAR)
            if (y == currentYear && m == currentMonth) {
                monthGross += ride.totalFare
                monthRideCost += ride.estimatedCost
                if (d == currentDayOfYear) {
                    todayGross += ride.totalFare
                    todayRideCost += ride.estimatedCost
                }
            }
        }

        var todayExtras = 0.0
        var todayNonFuelExtras = 0.0
        var monthExtras = 0.0
        var monthNonFuelExtras = 0.0

        for (exp in expenses) {
            itemCal.timeInMillis = exp.timestampMillis
            val y = itemCal.get(Calendar.YEAR)
            val m = itemCal.get(Calendar.MONTH)
            val d = itemCal.get(Calendar.DAY_OF_YEAR)
            if (y == currentYear && m == currentMonth) {
                monthExtras += exp.amountBrl
                if (exp.category != ExpenseCategory.FUEL) {
                    monthNonFuelExtras += exp.amountBrl
                }
                if (d == currentDayOfYear) {
                    todayExtras += exp.amountBrl
                    if (exp.category != ExpenseCategory.FUEL) {
                        todayNonFuelExtras += exp.amountBrl
                    }
                }
            }
        }

        return FinanceCashflowSummary(
            todayAcceptedGross = todayGross,
            todayEstimatedRideCosts = todayRideCost,
            todayLoggedExpenses = todayExtras,
            todayNetProfit = todayGross - todayRideCost - todayNonFuelExtras,
            monthAcceptedGross = monthGross,
            monthEstimatedRideCosts = monthRideCost,
            monthLoggedExpenses = monthExtras,
            monthNetProfit = monthGross - monthRideCost - monthNonFuelExtras
        )
    }
}
