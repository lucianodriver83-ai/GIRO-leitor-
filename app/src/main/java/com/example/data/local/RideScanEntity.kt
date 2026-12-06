package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.ParsedRide
import com.example.domain.ReadSource
import com.example.domain.RideDecisionStatus
import com.example.domain.RidePlatform
import com.example.domain.RideVerdict

@Entity(tableName = "ride_scans")
data class RideScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val rawText: String,
    val platformName: String,
    val fareBrl: Double,
    val bonusBrl: Double,
    val pickupKm: Double,
    val tripKm: Double,
    val pickupMinutes: Int,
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
    val verdictName: String,
    val sourceName: String,
    val originAddress: String = "",
    val destinationAddress: String = "",
    val passengerRating: Double = 0.0,
    val decisionStatusName: String = RideDecisionStatus.PENDING.name,
    val isFareUncertain: Boolean = false,
    val hasIncompleteData: Boolean = false,
    val completedAutomatically: Boolean = false,
    val finalFareUnconfirmed: Boolean = false,
    // Região do aceite pelo GPS (botão "Aceitei", Rodada 6): nome do
    // bairro/cidade + coordenadas. '' / 0,0 = sem localização.
    val regionName: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val timestampMillis: Long
) {
    fun toDomain(): ParsedRide {
        val platform = RidePlatform.entries.firstOrNull { it.name == platformName } ?: RidePlatform.GENERIC
        val verdict = RideVerdict.entries.firstOrNull { it.name == verdictName } ?: RideVerdict.ATENCAO
        val source = ReadSource.entries.firstOrNull { it.name == sourceName } ?: ReadSource.MANUAL_PASTE
        val decision = RideDecisionStatus.entries.firstOrNull { it.name == decisionStatusName } ?: RideDecisionStatus.PENDING
        return ParsedRide(
            id = id,
            rawText = rawText,
            platform = platform,
            fareBrl = fareBrl,
            bonusBrl = bonusBrl,
            pickupKm = pickupKm,
            tripKm = tripKm,
            pickupMinutes = pickupMinutes,
            tripMinutes = tripMinutes,
            totalKm = totalKm,
            totalMinutes = totalMinutes,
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
            passengerRating = passengerRating.takeIf { it > 0.0 },
            decisionStatus = decision,
            isFareUncertain = isFareUncertain,
            hasIncompleteData = hasIncompleteData,
            completedAutomatically = completedAutomatically,
            finalFareUnconfirmed = finalFareUnconfirmed,
            regionName = regionName,
            latitude = latitude,
            longitude = longitude,
            timestampMillis = timestampMillis
        )
    }

    companion object {
        fun fromDomain(ride: ParsedRide): RideScanEntity = RideScanEntity(
            id = ride.id,
            rawText = ride.rawText,
            platformName = ride.platform.name,
            fareBrl = ride.fareBrl,
            bonusBrl = ride.bonusBrl,
            pickupKm = ride.pickupKm,
            tripKm = ride.tripKm,
            pickupMinutes = ride.pickupMinutes,
            tripMinutes = ride.tripMinutes,
            totalKm = ride.totalKm,
            totalMinutes = ride.totalMinutes,
            rsPerKm = ride.rsPerKm,
            rsPerHour = ride.rsPerHour,
            rsPerMin = ride.rsPerMin,
            estimatedCost = ride.estimatedCost,
            netProfit = ride.netProfit,
            netRsPerKm = ride.netRsPerKm,
            netRsPerHour = ride.netRsPerHour,
            verdictName = ride.verdict.name,
            sourceName = ride.source.name,
            originAddress = ride.originAddress,
            destinationAddress = ride.destinationAddress,
            passengerRating = ride.passengerRating ?: 0.0,
            decisionStatusName = ride.decisionStatus.name,
            isFareUncertain = ride.isFareUncertain,
            hasIncompleteData = ride.hasIncompleteData,
            completedAutomatically = ride.completedAutomatically,
            finalFareUnconfirmed = ride.finalFareUnconfirmed,
            regionName = ride.regionName,
            latitude = ride.latitude,
            longitude = ride.longitude,
            timestampMillis = ride.timestampMillis
        )
    }
}
