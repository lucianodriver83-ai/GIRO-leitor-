package com.example.domain

import kotlinx.serialization.Serializable

enum class RidePlatform(val displayName: String, val packageHints: List<String>) {
    UBER("Uber", listOf("com.ubercab.driver", "com.ubercab", "ubercab")),
    NINE_NINE("99", listOf("com.taxis99", "taxis99", "com.driver99", "app99", "99driver", "99motorista", "com.didiglobal.driver", "com.didi.brazil", "didi", "xiaojukeji", "99taxis", "br.com.99")),
    INDRIVE("inDrive", listOf("sinet.startup.inDriver", "indrive")),
    IFOOD("iFood", listOf("br.com.ifood", "ifood")),
    LALAMOVE("Lalamove", listOf("hk.easyvan", "com.lalamove", "lalamove")),
    GENERIC("Outro App", emptyList());

    companion object {
        val coreRideSharePlatforms = setOf(UBER, NINE_NINE, INDRIVE)
        private val nineNineWordRegex = Regex("""\b99\s*(?:pop|moto|plus|negocia|entrega|comfort|taxi|t[áa]xi|motorista)\b""")
        private val standalone99LineRegex = Regex("""(?m)^\s*99\s*$""")

        fun fromPackageOrText(packageName: String?, text: String): RidePlatform {
            if (!packageName.isNullOrBlank()) {
                entries.firstOrNull { platform ->
                    platform.packageHints.any { hint -> packageName.contains(hint, ignoreCase = true) }
                }?.let { return it }
            }
            val lower = text.lowercase()
            return when {
                "uber" in lower || "uberx" in lower || "comfort" in lower || "vip" in lower ||
                    "radar de viagens" in lower || "tocar para aceitar" in lower -> UBER
                "indrive" in lower || "ofereça" in lower || "sua tarifa" in lower ||
                    "fazer oferta" in lower || "aceitar por" in lower -> INDRIVE
                nineNineWordRegex.containsMatchIn(lower) || standalone99LineRegex.containsMatchIn(lower) ||
                    "99pop" in lower || "99negocia" in lower ||
                    ("negocia" in lower && ("km" in lower || "aceitar" in lower)) -> NINE_NINE
                "ifood" in lower || ("entrega" in lower && "coleta" in lower) -> IFOOD
                "lalamove" in lower -> LALAMOVE
                else -> GENERIC
            }
        }
    }
}

enum class RideVerdict(val label: String, val subtitle: String) {
    OTIMA("ÓTIMA", "Acima da meta ideal"),
    BOA("BOA", "Dentro dos parâmetros"),
    ATENCAO("MAIS OU MENOS", "Perto do limite mínimo"),
    RECUSAR("RUIM", "Abaixo dos parâmetros")
}

enum class ReadSource(val label: String) {
    ACCESSIBILITY("Leitor Automático"),
    PHOTO_OCR("Print / Foto"),
    MANUAL_PASTE("Texto Colado"),
    /**
     * Corrida marcada no botão "Aceitei" (Rodada 6): sem leitura da
     * oferta, só plataforma + hora (+ região do GPS, se houver).
     */
    MANUAL_ACCEPT("Aceite Manual")
}

enum class OverlayPosition(val label: String) {
    TOP_LEFT("Topo Esq"),
    TOP_CENTER("Topo Centro"),
    TOP_RIGHT("Topo Dir"),
    CENTER("Meio"),
    BOTTOM_LEFT("Baixo Esq"),
    BOTTOM_CENTER("Baixo Centro"),
    BOTTOM_RIGHT("Baixo Dir"),
    CUSTOM("Arrastado")
}

enum class RatingStatus {
    GOOD,
    MEDIUM,
    LOW,
    UNKNOWN
}

enum class RideDecisionStatus(val label: String, val exportSituacao: String) {
    PENDING("Visualizada", "VISUALIZADA"),
    ACCEPTED("Aceita", "ACEITA"),
    COMPLETED("Concluída", "CONCLUIDA"),
    REJECTED("Recusada", "RECUSADA")
}

enum class ExpenseCategory(val label: String) {
    FUEL("Combustível"),
    MAINTENANCE("Manutenção"),
    FOOD("Alimentação"),
    OTHER("Outros")
}

@Serializable
data class DriverTargets(
    val minRsPerKm: Double = 1.80,
    val idealRsPerKm: Double = 2.50,
    val minRsPerHour: Double = 45.0,
    val idealRsPerHour: Double = 65.0,
    val costPerKm: Double = 0.65,
    // Editable fuel & car fixed expenses (lightweight, calculated in-memory)
    val useDetailedExpenseCalc: Boolean = true,
    val fuelPricePerLiter: Double = 5.90,
    val kmPerLiter: Double = 10.5,
    val monthlyCarInstallment: Double = 0.0,
    val monthlyInsurance: Double = 0.0,
    val monthlyMaintenance: Double = 350.0,
    val monthlyOtherFixed: Double = 0.0,
    val workDaysPerMonth: Int = 22,
    val avgKmPerDay: Double = 180.0,
    val minPassengerRating: Double = 4.70,
    val idealPassengerRating: Double = 4.85,
    val includePickupInCalc: Boolean = true,
    val autoOverlayEnabled: Boolean = true,
    val readAllApps: Boolean = false,
    val htmlAppUrl: String = "",
    // Editable Floating Card settings
    val overlayScale: Float = 1.0f,
    val overlayAlpha: Float = 0.90f,
    val overlayPosition: OverlayPosition = OverlayPosition.TOP_CENTER,
    val overlayCustomX: Int = 0,
    val overlayCustomY: Int = 120,
    val showOverlayPlatformFare: Boolean = true,
    val showOverlayPassengerRating: Boolean = true,
    val showOverlayRsPerKm: Boolean = true,
    val showOverlayRsPerHour: Boolean = true,
    val showOverlayNetProfit: Boolean = true,
    val showOverlayDistanceTime: Boolean = true,
    val showOverlayActions: Boolean = false,
    val showFloatingButton: Boolean = true,
    val dailyEarningsGoalBrl: Double = 250.0,
    val showDailyGoalBar: Boolean = true,
    val isShiftPaused: Boolean = false
) {
    val fuelCostPerKm: Double
        get() = if (kmPerLiter > 0.0) (fuelPricePerLiter.coerceAtLeast(0.0) / kmPerLiter) else 0.0

    val totalMonthlyFixedExpenses: Double
        get() = monthlyCarInstallment.coerceAtLeast(0.0) +
            monthlyInsurance.coerceAtLeast(0.0) +
            monthlyMaintenance.coerceAtLeast(0.0) +
            monthlyOtherFixed.coerceAtLeast(0.0)

    val dailyFixedExpense: Double
        get() = if (workDaysPerMonth > 0) totalMonthlyFixedExpenses / workDaysPerMonth else 0.0

    val fixedCostPerKm: Double
        get() {
            val monthlyKm = workDaysPerMonth.coerceAtLeast(1) * avgKmPerDay.coerceAtLeast(1.0)
            return totalMonthlyFixedExpenses / monthlyKm
        }

    val effectiveCostPerKm: Double
        get() = if (useDetailedExpenseCalc) {
            (fuelCostPerKm + fixedCostPerKm).coerceAtLeast(0.0)
        } else {
            costPerKm.coerceAtLeast(0.0)
        }
}

data class ParsedRide(
    val id: Long = 0L,
    val rawText: String,
    val platform: RidePlatform,
    val fareBrl: Double,
    val bonusBrl: Double = 0.0,
    val pickupKm: Double = 0.0,
    val tripKm: Double,
    val pickupMinutes: Int = 0,
    val tripMinutes: Int,
    val totalKm: Double,
    val totalMinutes: Int,
    val rsPerKm: Double,
    val rsPerHour: Double,
    val rsPerMin: Double,
    val estimatedCost: Double,
    val netProfit: Double,
    val netRsPerKm: Double,
    val netRsPerHour: Double,
    val verdict: RideVerdict,
    val source: ReadSource,
    val originAddress: String = "",
    val destinationAddress: String = "",
    val passengerRating: Double? = null,
    val decisionStatus: RideDecisionStatus = RideDecisionStatus.PENDING,
    val isFareUncertain: Boolean = false,
    val hasIncompleteData: Boolean = false,
    /**
     * Verdadeiro quando a corrida foi marcada CONCLUÍDA sozinha pelo
     * detector de fim de viagem (tela de avaliação/resumo). A escolha
     * manual sempre vence: qualquer mudança de status feita na mão limpa
     * este campo. Serve para mostrar na tela "concluída automaticamente"
     * e deixar o motorista corrigir se estiver errado.
     */
    val completedAutomatically: Boolean = false,
    /**
     * Verdadeiro quando a corrida foi concluída sem que o valor final
     * aparecesse na tela (só a tela de avaliação, sem "Você ganhou").
     * O valor da oferta é mantido, mas a receita NÃO é confirmada na
     * exportação até o usuário confirmar o valor na mão (marcar a
     * corrida como concluída manualmente limpa este campo).
     */
    val finalFareUnconfirmed: Boolean = false,
    /**
     * Região onde a corrida foi aceita, vinda do GPS no momento do aceite
     * (botão "Aceitei", Rodada 6): bairro/cidade do Geocoder. Vazio quando
     * não havia localização. Tem prioridade sobre o bairro do endereço da
     * oferta na hora de exportar a região para o GIRO.
     */
    val regionName: String = "",
    /** Coordenadas do aceite (0,0 = sem localização). */
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val timestampMillis: Long = System.currentTimeMillis()
) {
    val totalFare: Double get() = if (isFareUncertain) 0.0 else fareBrl + bonusBrl
    val hasRouteAddresses: Boolean get() = originAddress.isNotBlank() || destinationAddress.isNotBlank()
    val hasGpsLocation: Boolean get() = latitude != 0.0 || longitude != 0.0
    /**
     * Registro mínimo do botão "Aceitei": sem leitura da oferta, sem
     * valor/km/tempo — nunca inventa nada.
     */
    val isMinimalManualRecord: Boolean
        get() = source == ReadSource.MANUAL_ACCEPT && fareBrl == 0.0 && totalKm == 0.0
}

data class OfferDiagnosticRecord(
    val timestampMillis: Long = System.currentTimeMillis(),
    val packageName: String = "",
    val source: ReadSource = ReadSource.ACCESSIBILITY,
    val platform: RidePlatform = RidePlatform.GENERIC,
    val rawText: String,
    val parsedRide: ParsedRide? = null
)

data class HourlyEarningsStat(
    val hourOfDay: Int,
    val rideCount: Int,
    val avgRsPerKm: Double,
    val avgRsPerHour: Double,
    val avgNetProfit: Double,
    val topPlatform: RidePlatform,
    val topPlatformAvgRsPerHour: Double
) {
    val hourWindowLabel: String
        get() = String.format(java.util.Locale.US, "%02dh–%02dh", hourOfDay, (hourOfDay + 1) % 24)
}

data class PlatformComparisonStat(
    val platform: RidePlatform,
    val rideCount: Int,
    val avgRsPerKm: Double,
    val avgRsPerHour: Double,
    val avgFare: Double,
    val bestHourOfDay: Int?
)

data class RegionEarningsStat(
    val regionName: String,
    val rideCount: Int,
    val avgRsPerKm: Double,
    val avgRsPerHour: Double,
    val avgNetProfit: Double,
    val topPlatform: RidePlatform,
    val bestHourOfDay: Int?
)

data class ExpenseEntry(
    val id: Long = 0L,
    val category: ExpenseCategory,
    val amountBrl: Double,
    val note: String = "",
    val timestampMillis: Long = System.currentTimeMillis()
)

data class FinanceCashflowSummary(
    val todayAcceptedGross: Double = 0.0,
    val todayEstimatedRideCosts: Double = 0.0,
    val todayLoggedExpenses: Double = 0.0,
    val todayNetProfit: Double = 0.0,
    val monthAcceptedGross: Double = 0.0,
    val monthEstimatedRideCosts: Double = 0.0,
    val monthLoggedExpenses: Double = 0.0,
    val monthNetProfit: Double = 0.0
)
