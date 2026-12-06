package com.example.ui.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RotaLucroApp
import com.example.domain.DriverTargets
import com.example.domain.ExpenseCategory
import com.example.domain.ExpenseEntry
import com.example.domain.FinanceCashflowSummary
import com.example.domain.HourlyEarningsStat
import com.example.domain.ParsedRide
import com.example.domain.PlatformComparisonStat
import com.example.domain.ReadSource
import com.example.domain.RegionEarningsStat
import com.example.domain.RideAnalytics
import com.example.domain.RideDecisionStatus
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import com.example.domain.RideShareFormatter
import com.example.domain.LeitorNexusExport
import com.example.domain.RideVerdict
import com.example.service.OcrHelper
import com.example.service.OverlayHudManager
import com.example.service.RideNotificationHelper
import com.example.service.RideReaderAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class HistoryFilter(val label: String) {
    ALL("Todas"),
    COMPLETED("Concluídas"),
    ACCEPTED("Aceitas"),
    GOOD("Boas"),
    REJECT("Ruins")
}

enum class PlatformFilter(val label: String, val platform: RidePlatform?) {
    ALL("Todos", null),
    UBER("Uber", RidePlatform.UBER),
    NINE_NINE("99", RidePlatform.NINE_NINE),
    INDRIVE("inDrive", RidePlatform.INDRIVE)
}

data class ReaderUiState(
    val targets: DriverTargets = DriverTargets(),
    val latestRide: ParsedRide? = null,
    val recentRides: List<ParsedRide> = emptyList(),
    val isAccessibilityEnabled: Boolean = false,
    val isAccessibilityConnected: Boolean = false,
    val isScreenShareRunning: Boolean = false,
    val isOverlayGranted: Boolean = false,
    val isNotificationsGranted: Boolean = true,
    val isScanningImage: Boolean = false,
    val historyFilter: HistoryFilter = HistoryFilter.ALL,
    val platformFilter: PlatformFilter = PlatformFilter.ALL,
    val hourlyStats: List<HourlyEarningsStat> = emptyList(),
    val bestHours: List<HourlyEarningsStat> = emptyList(),
    val platformStats: List<PlatformComparisonStat> = emptyList(),
    val regionStats: List<RegionEarningsStat> = emptyList(),
    val recentExpenses: List<ExpenseEntry> = emptyList(),
    val cashflowSummary: FinanceCashflowSummary = FinanceCashflowSummary(),
    val lastDiagnostic: com.example.domain.OfferDiagnosticRecord? = null
) {
    val filteredRides: List<ParsedRide>
        get() {
            val byPlatform = if (platformFilter.platform == null) {
                recentRides
            } else {
                recentRides.filter { it.platform == platformFilter.platform }
            }
            return when (historyFilter) {
                HistoryFilter.ALL -> byPlatform
                HistoryFilter.COMPLETED -> byPlatform.filter {
                    it.decisionStatus == RideDecisionStatus.COMPLETED
                }
                HistoryFilter.ACCEPTED -> byPlatform.filter {
                    it.decisionStatus == RideDecisionStatus.ACCEPTED ||
                        it.decisionStatus == RideDecisionStatus.COMPLETED
                }
                HistoryFilter.GOOD -> byPlatform.filter {
                    it.verdict == RideVerdict.OTIMA || it.verdict == RideVerdict.BOA
                }
                HistoryFilter.REJECT -> byPlatform.filter { it.verdict == RideVerdict.RECUSAR }
            }
        }

    val acceptedRides: List<ParsedRide>
        get() = recentRides.filter {
            it.decisionStatus == RideDecisionStatus.ACCEPTED ||
                it.decisionStatus == RideDecisionStatus.COMPLETED
        }

    val completedRides: List<ParsedRide>
        get() = recentRides.filter { it.decisionStatus == RideDecisionStatus.COMPLETED }

    val rejectedCount: Int
        get() = recentRides.count { it.decisionStatus == RideDecisionStatus.REJECTED }

    val acceptedTotalFare: Double
        get() = acceptedRides.sumOf { it.totalFare }

    val acceptedNetProfit: Double
        get() = acceptedRides.sumOf { it.netProfit }

    val acceptanceRatePercent: Double?
        get() {
            val decided = acceptedRides.size + rejectedCount
            return if (decided == 0) null else (acceptedRides.size * 100.0) / decided
        }

    val averageRsPerKm: Double
        get() = if (recentRides.isEmpty()) 0.0 else recentRides.map { it.rsPerKm }.average()

    val averageRsPerHour: Double
        get() = if (recentRides.isEmpty()) 0.0 else recentRides.map { it.rsPerHour }.average()
}

class RotaLucroViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = (application as RotaLucroApp).rideRepository

    private val _isAccessibilitySettingsOn = MutableStateFlow(false)
    private val _isOverlayGranted = MutableStateFlow(false)
    private val _isNotificationsGranted = MutableStateFlow(true)
    private val _isScanningImage = MutableStateFlow(false)
    private val _historyFilter = MutableStateFlow(HistoryFilter.ALL)
    private val _platformFilter = MutableStateFlow(PlatformFilter.ALL)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val permissionsTuple = combine(
        _isAccessibilitySettingsOn,
        repository.isAccessibilityRunning,
        repository.isScreenShareRunning,
        _isOverlayGranted,
        _isNotificationsGranted
    ) { a11ySetting, a11yConnected, screenShare, overlay, notifications ->
        Quintuple(a11ySetting, a11yConnected, screenShare, overlay, notifications)
    }

    private val filterTuple = combine(
        _isScanningImage,
        _historyFilter,
        _platformFilter,
        repository.lastDiagnostic
    ) { scanning, histFilter, platFilter, diagnostic ->
        Quintuple(scanning, histFilter, platFilter, diagnostic, Unit)
    }

    private data class AnalyticsBundle(
        val hourly: List<HourlyEarningsStat>,
        val best: List<HourlyEarningsStat>,
        val platforms: List<PlatformComparisonStat>,
        val regions: List<RegionEarningsStat>,
        val cashflow: FinanceCashflowSummary
    )

    private val dataTuple = combine(
        repository.targetsFlow,
        repository.latestRide,
        repository.recentRidesFlow,
        repository.recentExpensesFlow
    ) { targets, latest, history, expenses ->
        val hourly = RideAnalytics.computeHourlyStats(history)
        val best = RideAnalytics.computeBestHours(hourly)
        val platforms = RideAnalytics.computePlatformComparison(history)
        val regions = RideAnalytics.computeRegionStats(history)
        val cashflow = RideAnalytics.computeCashflowSummary(history, expenses)
        Quintuple(
            targets,
            latest,
            history,
            expenses,
            AnalyticsBundle(hourly, best, platforms, regions, cashflow)
        )
    }.flowOn(Dispatchers.Default)

    val uiState: StateFlow<ReaderUiState> = combine(
        dataTuple,
        permissionsTuple,
        filterTuple
    ) { data, perms, uiFlags ->
        val targets = data.first
        val latest = data.second
        val history = data.third
        val expenses = data.fourth
        val analytics = data.fifth
        val resolvedLatest = latest ?: history.firstOrNull()
        ReaderUiState(
            targets = targets,
            latestRide = resolvedLatest,
            recentRides = history,
            isAccessibilityEnabled = perms.first,
            isAccessibilityConnected = perms.second,
            isScreenShareRunning = perms.third,
            isOverlayGranted = perms.fourth,
            isNotificationsGranted = perms.fifth,
            isScanningImage = uiFlags.first,
            historyFilter = uiFlags.second,
            platformFilter = uiFlags.third,
            hourlyStats = analytics.hourly,
            bestHours = analytics.best,
            platformStats = analytics.platforms,
            regionStats = analytics.regions,
            recentExpenses = expenses,
            cashflowSummary = analytics.cashflow,
            lastDiagnostic = uiFlags.fourth
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ReaderUiState()
    )

    init {
        refreshPermissions()
        viewModelScope.launch {
            dataTuple.collect { data ->
                val targets = data.first
                val todayGross = data.fifth.cashflow.todayAcceptedGross
                val ctx = getApplication<Application>()
                val accOn = RideReaderAccessibilityService.isEnabledInSettings(ctx)
                val screenShareOn = repository.isScreenShareRunning.value
                val readingActive = !targets.isShiftPaused && (accOn || repository.isAccessibilityRunning.value || screenShareOn)
                OverlayHudManager.syncFloatingButtonFromState(
                    context = ctx,
                    isReadingActive = readingActive,
                    isScreenShareRunning = screenShareOn,
                    targets = targets,
                    todayAcceptedGross = todayGross
                )
            }
        }
    }

    fun refreshPermissions() {
        val ctx = getApplication<Application>()
        val accOn = RideReaderAccessibilityService.isEnabledInSettings(ctx)
        val overlayOn = OverlayHudManager.canDrawOverlays(ctx)
        _isAccessibilitySettingsOn.value = accOn
        _isOverlayGranted.value = overlayOn
        _isNotificationsGranted.value = RideNotificationHelper.areNotificationsAllowed(ctx)
        val screenShareOn = repository.isScreenShareRunning.value
        val cached = repository.cachedTargets
        val readingActive = !cached.isShiftPaused && (accOn || repository.isAccessibilityRunning.value || screenShareOn)
        OverlayHudManager.syncFloatingButtonFromState(
            context = ctx,
            isReadingActive = readingActive,
            isScreenShareRunning = screenShareOn,
            targets = cached,
            todayAcceptedGross = repository.cachedTodayAcceptedGross
        )
    }

    fun analyzeManualText(rawText: String, showOverlayIfPossible: Boolean = true) {
        viewModelScope.launch {
            val targets = repository.getCurrentTargets()
            val parsed = withContext(Dispatchers.Default) {
                RideOfferParser.parse(
                    rawText = rawText,
                    targets = targets,
                    source = ReadSource.MANUAL_PASTE
                )
            }
            if (parsed == null) {
                repository.recordRawOfferDiagnostic(
                    com.example.domain.OfferDiagnosticRecord(
                        packageName = "manual_paste",
                        source = ReadSource.MANUAL_PASTE,
                        platform = RidePlatform.fromPackageOrText(null, rawText),
                        rawText = rawText.trim().take(4000),
                        parsedRide = null
                    )
                )
                _messages.emit("Não encontrei valor (R$) e distância (km/m) válidos no texto.")
                return@launch
            }
            val saved = repository.recordRide(parsed, packageName = "manual_paste")
            RideNotificationHelper.showRideAlertNotification(getApplication(), saved)
            if (showOverlayIfPossible && OverlayHudManager.canDrawOverlays(getApplication())) {
                OverlayHudManager.showRide(
                    context = getApplication(),
                    ride = saved,
                    targets = targets,
                    forceShow = true
                )
            }
            val summaryMsg = if (saved.isFareUncertain) {
                "${saved.platform.displayName}: Valor incerto na tela"
            } else {
                "${saved.platform.displayName}: ${RideShareFormatter.formatBrl(saved.rsPerKm)}/km • ${RideShareFormatter.formatBrl(saved.rsPerHour)}/h"
            }
            _messages.emit(summaryMsg)
        }
    }

    fun analyzePhotoUri(uri: Uri) {
        viewModelScope.launch {
            _isScanningImage.value = true
            try {
                val ocrText = withContext(Dispatchers.IO) {
                    OcrHelper.recognizeUri(getApplication(), uri)
                }
                if (ocrText.isBlank()) {
                    _messages.emit("Nenhum texto reconhecido na imagem selecionada.")
                    return@launch
                }
                val targets = repository.getCurrentTargets()
                val parsed = withContext(Dispatchers.Default) {
                    RideOfferParser.parse(
                        rawText = ocrText,
                        targets = targets,
                        source = ReadSource.PHOTO_OCR
                    )
                }
                if (parsed == null) {
                    repository.recordRawOfferDiagnostic(
                        com.example.domain.OfferDiagnosticRecord(
                            packageName = "photo_ocr",
                            source = ReadSource.PHOTO_OCR,
                            platform = RidePlatform.fromPackageOrText(null, ocrText),
                            rawText = ocrText.trim().take(4000),
                            parsedRide = null
                        )
                    )
                    _messages.emit("OCR leu o print, mas faltou R$ ou km/m da oferta.")
                    return@launch
                }
                val saved = repository.recordRide(parsed, packageName = "photo_ocr")
                RideNotificationHelper.showRideAlertNotification(getApplication(), saved)
                if (targets.autoOverlayEnabled && OverlayHudManager.canDrawOverlays(getApplication())) {
                    OverlayHudManager.showRide(
                        context = getApplication(),
                        ride = saved,
                        targets = targets,
                        forceShow = true
                    )
                }
                val photoMsg = if (saved.isFareUncertain) {
                    "Print lido: Valor incerto na tela"
                } else {
                    "Print lido: ${RideShareFormatter.formatBrl(saved.rsPerKm)}/km (${saved.verdict.label})"
                }
                _messages.emit(photoMsg)
            } finally {
                _isScanningImage.value = false
            }
        }
    }

    fun testOverlayPreview(customTargets: DriverTargets? = null) {
        val ctx = getApplication<Application>()
        if (!Settings.canDrawOverlays(ctx)) {
            _messages.tryEmit("Ative 'Sobrepor a outros apps' para testar o card flutuante.")
            return
        }
        val activeTargets = customTargets ?: uiState.value.targets
        val current = uiState.value.latestRide ?: RideOfferParser.parse(
            rawText = "UberX\nR$ 28,40\n★ 4,89\n1,6 km (4 min) até embarque\n9,4 km (19 min) viagem",
            targets = activeTargets,
            source = ReadSource.MANUAL_PASTE
        )
        if (current != null) {
            OverlayHudManager.showRide(
                context = ctx,
                ride = current,
                targets = activeTargets,
                forceShow = true
            )
        }
    }

    fun saveTargets(newTargets: DriverTargets) {
        viewModelScope.launch {
            repository.saveTargets(newTargets)
            uiState.value.latestRide?.let { current ->
                repository.setLatestRidePreview(RideOfferParser.recalculate(current, newTargets))
            }
            val readingActive = !newTargets.isShiftPaused &&
                (_isAccessibilitySettingsOn.value || repository.isAccessibilityRunning.value || repository.isScreenShareRunning.value)
            OverlayHudManager.syncFloatingButtonFromState(
                context = getApplication(),
                isReadingActive = readingActive,
                isScreenShareRunning = repository.isScreenShareRunning.value,
                targets = newTargets,
                todayAcceptedGross = repository.cachedTodayAcceptedGross
            )
            _messages.emit("Metas e card salvos!")
        }
    }

    fun setShiftPaused(paused: Boolean) {
        viewModelScope.launch {
            val current = repository.getCurrentTargets()
            val updated = current.copy(isShiftPaused = paused)
            repository.saveTargets(updated)
            val ctx = getApplication<Application>()
            if (paused && repository.isScreenShareRunning.value) {
                runCatching {
                    ctx.startService(com.example.service.ScreenCaptureService.createStopIntent(ctx))
                }
            }
            val readingActive = !paused &&
                (_isAccessibilitySettingsOn.value || repository.isAccessibilityRunning.value || repository.isScreenShareRunning.value)
            OverlayHudManager.syncFloatingButtonFromState(
                context = ctx,
                isReadingActive = readingActive,
                isScreenShareRunning = repository.isScreenShareRunning.value && !paused,
                targets = updated,
                todayAcceptedGross = repository.cachedTodayAcceptedGross
            )
            _messages.emit(
                if (paused) {
                    "Modo Economia ativado: leitura em pausa."
                } else {
                    "Leitura retomada! Bom turno."
                }
            )
        }
    }

    fun updateHtmlAppUrl(urlOrUri: String) {
        viewModelScope.launch {
            val current = repository.getCurrentTargets()
            repository.saveTargets(current.copy(htmlAppUrl = urlOrUri.trim()))
            _messages.emit("App HTML vinculado com sucesso!")
        }
    }

    fun setHistoryFilter(filter: HistoryFilter) {
        _historyFilter.value = filter
    }

    fun setPlatformFilter(filter: PlatformFilter) {
        _platformFilter.value = filter
    }

    fun setRideDecision(id: Long, status: RideDecisionStatus) {
        if (id <= 0L) return
        viewModelScope.launch {
            repository.updateRideDecision(id, status)
            val feedback = when (status) {
                RideDecisionStatus.ACCEPTED -> "Corrida marcada como Aceita!"
                RideDecisionStatus.COMPLETED -> "Corrida marcada como Concluída (receita confirmada)!"
                RideDecisionStatus.REJECTED -> "Corrida marcada como Recusada."
                RideDecisionStatus.PENDING -> "Status da corrida atualizado."
            }
            _messages.emit(feedback)
        }
    }

    fun deleteRide(id: Long) {
        viewModelScope.launch {
            repository.deleteRide(id)
        }
    }

    fun addExpense(category: ExpenseCategory, amountBrl: Double, note: String) {
        if (amountBrl <= 0.0) return
        viewModelScope.launch {
            repository.recordExpense(
                ExpenseEntry(
                    category = category,
                    amountBrl = amountBrl,
                    note = note.trim()
                )
            )
            _messages.emit("${category.label}: ${RideShareFormatter.formatBrl(amountBrl)} registrado!")
        }
    }

    fun deleteExpense(id: Long) {
        viewModelScope.launch {
            repository.deleteExpense(id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _messages.emit("Histórico de leituras limpo.")
        }
    }

    fun copyToClipboard(label: String, content: String, feedback: String) {
        val ctx = getApplication<Application>()
        val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, content))
        viewModelScope.launch {
            _messages.emit(feedback)
        }
    }

    fun copyLastOfferDiagnostic() {
        val state = uiState.value
        val diagnosticText = RideShareFormatter.buildDiagnosticText(
            diagnostic = state.lastDiagnostic,
            fallbackRide = state.latestRide
        )
        if (diagnosticText == null) {
            viewModelScope.launch {
                _messages.emit("Nenhuma oferta lida ainda para copiar.")
            }
            return
        }
        copyToClipboard(
            label = "Giro Leitor Diagnóstico",
            content = diagnosticText,
            feedback = "Texto cru e cálculo da última oferta copiados!"
        )
    }

    fun shareText(context: Context, title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun saveExportBundleToUri(
        uri: Uri,
        period: RideShareFormatter.ExportPeriod
    ) {
        val state = uiState.value
        val json = LeitorNexusExport.toNexusBundleJson(
            rides = state.recentRides,
            expenses = state.recentExpenses,
            targets = state.targets,
            period = period
        )
        viewModelScope.launch {
            val savedOk = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("OutputStream null")
                }.isSuccess
            }
            if (savedOk) {
                _messages.emit("Arquivo .json (${period.label}) salvo! Importe no seu Giro Financeiro.")
            } else {
                _messages.emit("Não foi possível salvar o arquivo .json.")
            }
        }
    }

    private data class Quintuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )
}
