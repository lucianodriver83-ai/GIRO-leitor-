package com.example.data.repository

import com.example.data.local.ExpenseDao
import com.example.data.local.ExpenseEntity
import com.example.data.local.RideScanDao
import com.example.data.local.RideScanEntity
import com.example.data.preferences.DriverSettingsStore
import com.example.domain.DriverTargets
import com.example.domain.ExpenseEntry
import com.example.domain.ParsedRide
import com.example.domain.RideAnalytics
import com.example.domain.RideDecisionStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class RideRepository(
    private val dao: RideScanDao,
    private val expenseDao: ExpenseDao,
    private val settingsStore: DriverSettingsStore
) {
    @Volatile
    var cachedTargets: DriverTargets = DriverTargets()
        private set

    @Volatile
    var cachedTodayAcceptedGross: Double = 0.0
        private set

    val targetsFlow: Flow<DriverTargets> = settingsStore.targetsFlow.map { targets ->
        cachedTargets = targets
        targets
    }

    val recentRidesFlow: Flow<List<ParsedRide>> = dao.observeRecentScans().map { list ->
        val domainList = list.map { it.toDomain() }
        cachedTodayAcceptedGross = RideAnalytics.computeTodayAcceptedGross(domainList)
        domainList
    }

    val recentExpensesFlow: Flow<List<ExpenseEntry>> = expenseDao.observeRecentExpenses().map { list ->
        list.map { it.toDomain() }
    }

    private val _latestRide = MutableStateFlow<ParsedRide?>(null)
    val latestRide: StateFlow<ParsedRide?> = _latestRide.asStateFlow()

    private val _lastDiagnostic = MutableStateFlow<com.example.domain.OfferDiagnosticRecord?>(null)
    val lastDiagnostic: StateFlow<com.example.domain.OfferDiagnosticRecord?> = _lastDiagnostic.asStateFlow()

    private val _isAccessibilityRunning = MutableStateFlow(false)
    val isAccessibilityRunning: StateFlow<Boolean> = _isAccessibilityRunning.asStateFlow()

    private val _isScreenShareRunning = MutableStateFlow(false)
    val isScreenShareRunning: StateFlow<Boolean> = _isScreenShareRunning.asStateFlow()

    suspend fun getCurrentTargets(): DriverTargets = settingsStore.targetsFlow.first().also {
        cachedTargets = it
    }

    suspend fun refreshTodayAcceptedGross(): Double {
        val list = dao.observeRecentScans().first().map { it.toDomain() }
        return RideAnalytics.computeTodayAcceptedGross(list).also {
            cachedTodayAcceptedGross = it
        }
    }

    suspend fun saveTargets(targets: DriverTargets) {
        cachedTargets = targets
        settingsStore.updateTargets(targets)
    }

    suspend fun saveCustomOverlayPosition(x: Int, y: Int) {
        settingsStore.saveCustomOverlayPosition(x, y)
    }

    suspend fun recordRide(ride: ParsedRide, packageName: String = ""): ParsedRide {
        val insertedId = dao.insertScan(RideScanEntity.fromDomain(ride))
        val saved = ride.copy(id = insertedId)
        _latestRide.value = saved
        _lastDiagnostic.value = com.example.domain.OfferDiagnosticRecord(
            timestampMillis = saved.timestampMillis,
            packageName = packageName,
            source = saved.source,
            platform = saved.platform,
            rawText = saved.rawText,
            parsedRide = saved
        )
        refreshTodayAcceptedGross()
        return saved
    }

    fun recordRawOfferDiagnostic(record: com.example.domain.OfferDiagnosticRecord) {
        _lastDiagnostic.value = record
    }

    suspend fun updateRideDecision(id: Long, status: RideDecisionStatus) {
        dao.updateDecisionStatus(id, status.name)
        val currentLatest = _latestRide.value
        if (currentLatest != null && currentLatest.id == id) {
            _latestRide.value = currentLatest.copy(decisionStatus = status)
        }
        refreshTodayAcceptedGross()
    }

    suspend fun deleteRide(id: Long) {
        dao.deleteById(id)
        if (_latestRide.value?.id == id) {
            _latestRide.value = null
        }
        refreshTodayAcceptedGross()
    }

    suspend fun clearHistory() {
        dao.clearAll()
        _latestRide.value = null
        cachedTodayAcceptedGross = 0.0
    }

    suspend fun recordExpense(entry: ExpenseEntry): Long {
        return expenseDao.insertExpense(ExpenseEntity.fromDomain(entry))
    }

    suspend fun deleteExpense(id: Long) {
        expenseDao.deleteById(id)
    }

    suspend fun clearExpenses() {
        expenseDao.clearAll()
    }

    fun setAccessibilityRunning(running: Boolean) {
        _isAccessibilityRunning.value = running
    }

    fun setScreenShareRunning(running: Boolean) {
        _isScreenShareRunning.value = running
    }

    fun setLatestRidePreview(ride: ParsedRide?) {
        _latestRide.value = ride
    }
}
