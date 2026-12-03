package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.DriverTargets
import com.example.domain.OverlayPosition
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.driverSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "driver_targets_prefs"
)

class DriverSettingsStore(private val context: Context) {

    private object Keys {
        val MIN_RS_KM = doublePreferencesKey("min_rs_km")
        val IDEAL_RS_KM = doublePreferencesKey("ideal_rs_km")
        val MIN_RS_HOUR = doublePreferencesKey("min_rs_hour")
        val IDEAL_RS_HOUR = doublePreferencesKey("ideal_rs_hour")
        val COST_PER_KM = doublePreferencesKey("cost_per_km")
        val USE_DETAILED_EXPENSES = booleanPreferencesKey("use_detailed_expenses")
        val FUEL_PRICE = doublePreferencesKey("fuel_price")
        val KM_PER_LITER = doublePreferencesKey("km_per_liter")
        val MONTHLY_CAR_INSTALLMENT = doublePreferencesKey("monthly_car_installment")
        val MONTHLY_INSURANCE = doublePreferencesKey("monthly_insurance")
        val MONTHLY_MAINTENANCE = doublePreferencesKey("monthly_maintenance")
        val MONTHLY_OTHER_FIXED = doublePreferencesKey("monthly_other_fixed")
        val WORK_DAYS_MONTH = intPreferencesKey("work_days_month")
        val AVG_KM_DAY = doublePreferencesKey("avg_km_day")
        val MIN_PASSENGER_RATING = doublePreferencesKey("min_passenger_rating")
        val IDEAL_PASSENGER_RATING = doublePreferencesKey("ideal_passenger_rating")
        val INCLUDE_PICKUP = booleanPreferencesKey("include_pickup")
        val AUTO_OVERLAY = booleanPreferencesKey("auto_overlay")
        val READ_ALL_APPS = booleanPreferencesKey("read_all_apps")
        val HTML_APP_URL = stringPreferencesKey("html_app_url")

        val OVERLAY_SCALE = floatPreferencesKey("overlay_scale")
        val OVERLAY_ALPHA = floatPreferencesKey("overlay_alpha")
        val OVERLAY_POSITION = stringPreferencesKey("overlay_position")
        val OVERLAY_CUSTOM_X = intPreferencesKey("overlay_custom_x")
        val OVERLAY_CUSTOM_Y = intPreferencesKey("overlay_custom_y")
        val SHOW_OVERLAY_PLATFORM_FARE = booleanPreferencesKey("show_overlay_platform_fare")
        val SHOW_OVERLAY_PASSENGER_RATING = booleanPreferencesKey("show_overlay_passenger_rating")
        val SHOW_OVERLAY_RS_KM = booleanPreferencesKey("show_overlay_rs_km")
        val SHOW_OVERLAY_RS_HOUR = booleanPreferencesKey("show_overlay_rs_hour")
        val SHOW_OVERLAY_NET_PROFIT = booleanPreferencesKey("show_overlay_net_profit")
        val SHOW_OVERLAY_DIST_TIME = booleanPreferencesKey("show_overlay_dist_time")
        val SHOW_OVERLAY_ACTIONS = booleanPreferencesKey("show_overlay_actions")
        val SHOW_FLOATING_BUTTON = booleanPreferencesKey("show_floating_button")
        val DAILY_EARNINGS_GOAL_BRL = doublePreferencesKey("daily_earnings_goal_brl")
        val SHOW_DAILY_GOAL_BAR = booleanPreferencesKey("show_daily_goal_bar")
        val IS_SHIFT_PAUSED = booleanPreferencesKey("is_shift_paused")
    }

    val targetsFlow: Flow<DriverTargets> = context.driverSettingsDataStore.data.map { prefs ->
        val posName = prefs[Keys.OVERLAY_POSITION]
        val position = OverlayPosition.entries.firstOrNull { it.name == posName }
            ?: OverlayPosition.TOP_CENTER

        DriverTargets(
            minRsPerKm = prefs[Keys.MIN_RS_KM] ?: 1.80,
            idealRsPerKm = prefs[Keys.IDEAL_RS_KM] ?: 2.50,
            minRsPerHour = prefs[Keys.MIN_RS_HOUR] ?: 45.0,
            idealRsPerHour = prefs[Keys.IDEAL_RS_HOUR] ?: 65.0,
            costPerKm = prefs[Keys.COST_PER_KM] ?: 0.65,
            useDetailedExpenseCalc = prefs[Keys.USE_DETAILED_EXPENSES] ?: true,
            fuelPricePerLiter = prefs[Keys.FUEL_PRICE] ?: 5.90,
            kmPerLiter = prefs[Keys.KM_PER_LITER] ?: 10.5,
            monthlyCarInstallment = prefs[Keys.MONTHLY_CAR_INSTALLMENT] ?: 0.0,
            monthlyInsurance = prefs[Keys.MONTHLY_INSURANCE] ?: 0.0,
            monthlyMaintenance = prefs[Keys.MONTHLY_MAINTENANCE] ?: 350.0,
            monthlyOtherFixed = prefs[Keys.MONTHLY_OTHER_FIXED] ?: 0.0,
            workDaysPerMonth = prefs[Keys.WORK_DAYS_MONTH] ?: 22,
            avgKmPerDay = prefs[Keys.AVG_KM_DAY] ?: 180.0,
            minPassengerRating = (prefs[Keys.MIN_PASSENGER_RATING] ?: 4.70).coerceIn(1.0, 5.0),
            idealPassengerRating = (prefs[Keys.IDEAL_PASSENGER_RATING] ?: 4.85).coerceIn(1.0, 5.0),
            includePickupInCalc = prefs[Keys.INCLUDE_PICKUP] ?: true,
            autoOverlayEnabled = prefs[Keys.AUTO_OVERLAY] ?: true,
            readAllApps = prefs[Keys.READ_ALL_APPS] ?: false,
            htmlAppUrl = prefs[Keys.HTML_APP_URL] ?: "",
            overlayScale = (prefs[Keys.OVERLAY_SCALE] ?: 1.0f).coerceIn(0.75f, 1.35f),
            overlayAlpha = (prefs[Keys.OVERLAY_ALPHA] ?: 0.90f).coerceIn(0.20f, 1.0f),
            overlayPosition = position,
            overlayCustomX = prefs[Keys.OVERLAY_CUSTOM_X] ?: 0,
            overlayCustomY = prefs[Keys.OVERLAY_CUSTOM_Y] ?: 120,
            showOverlayPlatformFare = prefs[Keys.SHOW_OVERLAY_PLATFORM_FARE] ?: true,
            showOverlayPassengerRating = prefs[Keys.SHOW_OVERLAY_PASSENGER_RATING] ?: true,
            showOverlayRsPerKm = prefs[Keys.SHOW_OVERLAY_RS_KM] ?: true,
            showOverlayRsPerHour = prefs[Keys.SHOW_OVERLAY_RS_HOUR] ?: true,
            showOverlayNetProfit = prefs[Keys.SHOW_OVERLAY_NET_PROFIT] ?: true,
            showOverlayDistanceTime = prefs[Keys.SHOW_OVERLAY_DIST_TIME] ?: true,
            showOverlayActions = prefs[Keys.SHOW_OVERLAY_ACTIONS] ?: false,
            showFloatingButton = prefs[Keys.SHOW_FLOATING_BUTTON] ?: true,
            dailyEarningsGoalBrl = (prefs[Keys.DAILY_EARNINGS_GOAL_BRL] ?: 250.0).coerceAtLeast(10.0),
            showDailyGoalBar = prefs[Keys.SHOW_DAILY_GOAL_BAR] ?: true,
            isShiftPaused = prefs[Keys.IS_SHIFT_PAUSED] ?: false
        )
    }

    suspend fun updateTargets(targets: DriverTargets) {
        context.driverSettingsDataStore.edit { prefs ->
            prefs[Keys.MIN_RS_KM] = targets.minRsPerKm
            prefs[Keys.IDEAL_RS_KM] = targets.idealRsPerKm
            prefs[Keys.MIN_RS_HOUR] = targets.minRsPerHour
            prefs[Keys.IDEAL_RS_HOUR] = targets.idealRsPerHour
            prefs[Keys.COST_PER_KM] = targets.costPerKm
            prefs[Keys.USE_DETAILED_EXPENSES] = targets.useDetailedExpenseCalc
            prefs[Keys.FUEL_PRICE] = targets.fuelPricePerLiter
            prefs[Keys.KM_PER_LITER] = targets.kmPerLiter
            prefs[Keys.MONTHLY_CAR_INSTALLMENT] = targets.monthlyCarInstallment
            prefs[Keys.MONTHLY_INSURANCE] = targets.monthlyInsurance
            prefs[Keys.MONTHLY_MAINTENANCE] = targets.monthlyMaintenance
            prefs[Keys.MONTHLY_OTHER_FIXED] = targets.monthlyOtherFixed
            prefs[Keys.WORK_DAYS_MONTH] = targets.workDaysPerMonth
            prefs[Keys.AVG_KM_DAY] = targets.avgKmPerDay
            prefs[Keys.MIN_PASSENGER_RATING] = targets.minPassengerRating.coerceIn(1.0, 5.0)
            prefs[Keys.IDEAL_PASSENGER_RATING] = targets.idealPassengerRating.coerceIn(1.0, 5.0)
            prefs[Keys.INCLUDE_PICKUP] = targets.includePickupInCalc
            prefs[Keys.AUTO_OVERLAY] = targets.autoOverlayEnabled
            prefs[Keys.READ_ALL_APPS] = targets.readAllApps
            prefs[Keys.HTML_APP_URL] = targets.htmlAppUrl

            prefs[Keys.OVERLAY_SCALE] = targets.overlayScale.coerceIn(0.75f, 1.35f)
            prefs[Keys.OVERLAY_ALPHA] = targets.overlayAlpha.coerceIn(0.20f, 1.0f)
            prefs[Keys.OVERLAY_POSITION] = targets.overlayPosition.name
            prefs[Keys.OVERLAY_CUSTOM_X] = targets.overlayCustomX
            prefs[Keys.OVERLAY_CUSTOM_Y] = targets.overlayCustomY
            prefs[Keys.SHOW_OVERLAY_PLATFORM_FARE] = targets.showOverlayPlatformFare
            prefs[Keys.SHOW_OVERLAY_PASSENGER_RATING] = targets.showOverlayPassengerRating
            prefs[Keys.SHOW_OVERLAY_RS_KM] = targets.showOverlayRsPerKm
            prefs[Keys.SHOW_OVERLAY_RS_HOUR] = targets.showOverlayRsPerHour
            prefs[Keys.SHOW_OVERLAY_NET_PROFIT] = targets.showOverlayNetProfit
            prefs[Keys.SHOW_OVERLAY_DIST_TIME] = targets.showOverlayDistanceTime
            prefs[Keys.SHOW_OVERLAY_ACTIONS] = targets.showOverlayActions
            prefs[Keys.SHOW_FLOATING_BUTTON] = targets.showFloatingButton
            prefs[Keys.DAILY_EARNINGS_GOAL_BRL] = targets.dailyEarningsGoalBrl.coerceAtLeast(10.0)
            prefs[Keys.SHOW_DAILY_GOAL_BAR] = targets.showDailyGoalBar
            prefs[Keys.IS_SHIFT_PAUSED] = targets.isShiftPaused
        }
    }

    suspend fun saveCustomOverlayPosition(x: Int, y: Int) {
        context.driverSettingsDataStore.edit { prefs ->
            prefs[Keys.OVERLAY_POSITION] = OverlayPosition.CUSTOM.name
            prefs[Keys.OVERLAY_CUSTOM_X] = x
            prefs[Keys.OVERLAY_CUSTOM_Y] = y
        }
    }
}
