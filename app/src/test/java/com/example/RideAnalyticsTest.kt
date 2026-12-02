package com.example

import com.example.domain.ParsedRide
import com.example.domain.ReadSource
import com.example.domain.RideAnalytics
import com.example.domain.RidePlatform
import com.example.domain.RideVerdict
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class RideAnalyticsTest {

    private fun makeRide(
        hour: Int,
        platform: RidePlatform,
        rsPerKm: Double,
        rsPerHour: Double,
        fare: Double = 25.0,
        originAddress: String = "",
        verdict: RideVerdict = RideVerdict.OTIMA
    ): ParsedRide {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 15)
        }
        return ParsedRide(
            rawText = "test",
            platform = platform,
            fareBrl = fare,
            tripKm = 10.0,
            tripMinutes = 20,
            totalKm = 10.0,
            totalMinutes = 20,
            rsPerKm = rsPerKm,
            rsPerHour = rsPerHour,
            rsPerMin = rsPerHour / 60.0,
            estimatedCost = 6.5,
            netProfit = fare - 6.5,
            netRsPerKm = (fare - 6.5) / 10.0,
            netRsPerHour = rsPerHour * 0.75,
            verdict = verdict,
            source = ReadSource.ACCESSIBILITY,
            originAddress = originAddress,
            timestampMillis = cal.timeInMillis
        )
    }

    @Test
    fun ranksBestPayingHoursAndTopPlatformCorrectly() {
        val rides = listOf(
            makeRide(hour = 18, platform = RidePlatform.UBER, rsPerKm = 3.2, rsPerHour = 92.0),
            makeRide(hour = 18, platform = RidePlatform.NINE_NINE, rsPerKm = 2.4, rsPerHour = 68.0),
            makeRide(hour = 14, platform = RidePlatform.INDRIVE, rsPerKm = 1.9, rsPerHour = 48.0),
            makeRide(hour = 8, platform = RidePlatform.UBER, rsPerKm = 2.7, rsPerHour = 74.0)
        )

        val hourly = RideAnalytics.computeHourlyStats(rides)
        val best = RideAnalytics.computeBestHours(hourly)
        val platforms = RideAnalytics.computePlatformComparison(rides)

        assertEquals(3, hourly.size)
        assertEquals(18, best.first().hourOfDay)
        assertEquals(RidePlatform.UBER, best.first().topPlatform)
        assertEquals(RidePlatform.UBER, platforms.first().platform)
    }

    @Test
    fun computesTopPayingRegionsAndSplitScreenBestOffer() {
        val rides = listOf(
            makeRide(
                hour = 19,
                platform = RidePlatform.UBER,
                rsPerKm = 3.1,
                rsPerHour = 88.0,
                originAddress = "Av. Paulista, 1000 - Bela Vista"
            ),
            makeRide(
                hour = 14,
                platform = RidePlatform.INDRIVE,
                rsPerKm = 1.6,
                rsPerHour = 44.0,
                originAddress = "Rua Vergueiro, 2100 - Vila Mariana",
                verdict = RideVerdict.ATENCAO
            )
        )

        val regions = RideAnalytics.computeRegionStats(rides)
        assertEquals(2, regions.size)
        assertEquals("Bela Vista", regions.first().regionName)
        assertEquals(RidePlatform.UBER, regions.first().topPlatform)

        val bestPlatform = RideAnalytics.pickBestOfferPlatform(rides)
        assertEquals(RidePlatform.UBER, bestPlatform)
    }

    @Test
    fun calculatesFuelPlusFixedVehicleCostPerKmAndCashflow() {
        val targets = com.example.domain.DriverTargets(
            useDetailedExpenseCalc = true,
            fuelPricePerLiter = 6.00,
            kmPerLiter = 10.0, // R$ 0,60/km
            monthlyCarInstallment = 1200.0,
            monthlyInsurance = 300.0,
            monthlyMaintenance = 500.0,
            monthlyOtherFixed = 0.0, // R$ 2000/mês
            workDaysPerMonth = 20,
            avgKmPerDay = 200.0 // 4000 km/mês -> R$ 0,50/km
        )
        assertEquals(0.60, targets.fuelCostPerKm, 0.001)
        assertEquals(0.50, targets.fixedCostPerKm, 0.001)
        assertEquals(1.10, targets.effectiveCostPerKm, 0.001)

        val now = System.currentTimeMillis()
        val acceptedRide = makeRide(
            hour = 10,
            platform = RidePlatform.UBER,
            rsPerKm = 3.0,
            rsPerHour = 80.0,
            fare = 30.0
        ).copy(
            decisionStatus = com.example.domain.RideDecisionStatus.ACCEPTED,
            estimatedCost = 11.0,
            netProfit = 19.0,
            timestampMillis = now
        )
        val foodExpense = com.example.domain.ExpenseEntry(
            category = com.example.domain.ExpenseCategory.FOOD,
            amountBrl = 5.0,
            timestampMillis = now
        )
        val fuelExpense = com.example.domain.ExpenseEntry(
            category = com.example.domain.ExpenseCategory.FUEL,
            amountBrl = 100.0,
            timestampMillis = now
        )

        val summary = RideAnalytics.computeCashflowSummary(
            rides = listOf(acceptedRide),
            expenses = listOf(foodExpense, fuelExpense),
            nowMillis = now
        )
        assertEquals(30.0, summary.todayAcceptedGross, 0.01)
        assertEquals(11.0, summary.todayEstimatedRideCosts, 0.01)
        assertEquals(105.0, summary.todayLoggedExpenses, 0.01)
        // Net avoids double-counting logged fuel against automatic fuel/km cost: 30 - 11 - 5 = 14
        assertEquals(14.0, summary.todayNetProfit, 0.01)
    }
}
