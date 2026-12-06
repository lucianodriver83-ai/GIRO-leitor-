package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.RotaLucroApp
import com.example.domain.ReadSource
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import com.example.domain.TripEndDetector
import com.example.domain.TripEndEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class RideReaderAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lastScanByPkg = ConcurrentHashMap<String, Long>()
    private val pendingRetryJobs = ConcurrentHashMap<String, Job>()
    // Telas de fim de viagem disparam vários eventos seguidos (a tela de
    // avaliação muda enquanto o motorista toca nas estrelas): sem essa
    // trava, cada evento leria o banco de novo. A marcação em si já é
    // idempotente — depois de concluída/recusada, a corrida não está mais
    // ACEITA e o detector não acha mais nada para marcar.
    private val lastTripEndHandledAt = ConcurrentHashMap<Pair<RidePlatform, com.example.domain.TripEndEventKind>, Long>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo?.apply {
            flags = flags or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            notificationTimeout = 100
        }
        val app = application as? RotaLucroApp
        app?.rideRepository?.setAccessibilityRunning(true)
        if (app != null) {
            serviceScope.launch {
                app.rideRepository.refreshTodayAcceptedGross()
                combine(
                    app.rideRepository.targetsFlow,
                    app.rideRepository.recentRidesFlow
                ) { targets, rides ->
                    targets to com.example.domain.RideAnalytics.computeTodayAcceptedGross(rides)
                }.collect { (targets, todayGross) ->
                    OverlayHudManager.syncFloatingButtonFromState(
                        context = this@RideReaderAccessibilityService,
                        isReadingActive = !targets.isShiftPaused,
                        targets = targets,
                        todayAcceptedGross = todayGross
                    )
                }
            }
        }
        val initialTargets = app?.rideRepository?.cachedTargets
        OverlayHudManager.syncFloatingButtonFromState(
            context = this,
            isReadingActive = initialTargets?.isShiftPaused != true,
            targets = initialTargets,
            todayAcceptedGross = app?.rideRepository?.cachedTodayAcceptedGross
        )
        if (app != null) startPeriodicRescan(app)
    }

    /**
     * Revarredura periódica (Rodada 5, 06/12/2026): no Tab A9 em tela
     * dividida, a janela secundária nem sempre gera
     * TYPE_WINDOW_CONTENT_CHANGED — o app em segundo plano pode ficar
     * pausado e o sistema não entrega os eventos. Sem eventos, o serviço
     * nunca escaneava e a bolha ficava presa na última leitura (foi o que
     * aconteceu com o inDrive R$ 10,18: o app nem estava ligado). A cada
     * 2 s, se houver janela de app de corrida visível e o turno não estiver
     * pausado, re-escaneia as janelas. A deduplicação por assinatura (90 s
     * por plataforma) já impede cartão e registro duplicados, e o intervalo
     * mínimo de 1 s por pacote evita dobrar o trabalho do caminho por
     * eventos. Só extrai texto quando há janela de corrida visível, para
     * não gastar bateria à toa. O laço morre com o serviço (serviceScope
     * é cancelado no onDestroy).
     */
    private fun startPeriodicRescan(app: RotaLucroApp) {
        serviceScope.launch {
            while (isActive) {
                delay(2000L)
                val freshTargets = try {
                    app.rideRepository.getCurrentTargets()
                } catch (_: Exception) {
                    continue
                }
                if (freshTargets.isShiftPaused) continue
                val now = System.currentTimeMillis()
                val roots = collectVisibleAppRoots(null)
                val payloads = roots.mapNotNull { root ->
                    val pkg = root.packageName?.toString()?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    if (pkg == packageName) return@mapNotNull null
                    if (!freshTargets.readAllApps && !isMonitoredDriverPackage(pkg)) return@mapNotNull null
                    if (now - (lastScanByPkg[pkg] ?: 0L) < 1000L) return@mapNotNull null
                    lastScanByPkg[pkg] = now
                    val visibleText = extractNodeText(root, includeInvisible = false)
                    val fullText = if (isMonitoredDriverPackage(pkg)) {
                        extractNodeText(root, includeInvisible = true)
                    } else {
                        visibleText
                    }
                    val bestText = if (visibleText.length >= 8) visibleText else fullText
                    if (bestText.length < 8) null else Triple(pkg, visibleText, fullText)
                }
                if (payloads.isNotEmpty()) {
                    analyzeWindowTextPayloads(app, freshTargets, payloads)
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val eventType = event.eventType
        if (eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }
        val eventPkg = event.packageName?.toString() ?: ""
        if (eventPkg == packageName) return

        val app = application as? RotaLucroApp ?: return
        val targets = app.rideRepository.cachedTargets
        if (targets.isShiftPaused) return

        // Collect all visible application windows & driver offer overlays (supports tablet split-screen + Maps foreground!)
        val candidateRoots = collectVisibleAppRoots(event)
        if (candidateRoots.isEmpty()) return

        val eventNow = System.currentTimeMillis()
        val debounceMs = if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) 100L else 300L
        val windowPayloads = mutableListOf<Pair<String, AccessibilityNodeInfo>>()
        val packagesToRetry = HashSet<String>()

        for (root in candidateRoots) {
            val windowPkg = root.packageName?.toString()?.takeIf { it.isNotBlank() } ?: eventPkg
            if (windowPkg.isBlank() || windowPkg == packageName) continue
            if (!targets.readAllApps && !isMonitoredDriverPackage(windowPkg)) continue

            // Per-package debounce with trailing-edge retry so UI render bursts never drop the final offer text
            val prevScan = lastScanByPkg[windowPkg] ?: 0L
            if (eventNow - prevScan < debounceMs) {
                packagesToRetry.add(windowPkg)
                continue
            }
            lastScanByPkg[windowPkg] = eventNow
            pendingRetryJobs.remove(windowPkg)?.cancel()
            windowPayloads.add(windowPkg to root)
        }

        fun scheduleTrailingRetry(retryPkg: String, delayMs: Long) {
            if (pendingRetryJobs[retryPkg]?.isActive == true) return
            pendingRetryJobs[retryPkg] = serviceScope.launch {
                delay(delayMs)
                val freshTargets = app.rideRepository.getCurrentTargets()
                if (freshTargets.isShiftPaused) return@launch
                val delayedRoots = collectVisibleAppRoots(null)
                    .filter { (it.packageName?.toString()?.takeIf { p -> p.isNotBlank() } ?: retryPkg) == retryPkg }
                val delayedTexts = delayedRoots.mapNotNull { root ->
                    val visibleText = extractNodeText(root, includeInvisible = false)
                    val fullText = if (visibleText.length >= 8) visibleText else extractNodeText(root, includeInvisible = true)
                    if (fullText.length >= 8) Triple(retryPkg, visibleText, fullText) else null
                }
                if (delayedTexts.isNotEmpty()) {
                    lastScanByPkg[retryPkg] = System.currentTimeMillis()
                    analyzeWindowTextPayloads(app, freshTargets, delayedTexts)
                }
            }
        }

        for (retryPkg in packagesToRetry) {
            scheduleTrailingRetry(retryPkg, debounceMs + 40L)
        }

        if (windowPayloads.isEmpty()) return

        val extractedPayloads = windowPayloads.mapNotNull { (windowPkg, root) ->
            val visibleText = extractNodeText(root, includeInvisible = false)
            val fullText = if (isMonitoredDriverPackage(windowPkg)) {
                extractNodeText(root, includeInvisible = true)
            } else {
                visibleText
            }
            val bestText = if (visibleText.length >= 8) visibleText else fullText
            if (bestText.length < 8) {
                if (isMonitoredDriverPackage(windowPkg)) {
                    packagesToRetry.add(windowPkg)
                }
                null
            } else {
                Triple(windowPkg, visibleText, fullText)
            }
        }

        for (retryPkg in packagesToRetry) {
            scheduleTrailingRetry(retryPkg, debounceMs + 40L)
        }

        if (extractedPayloads.isEmpty()) return

        serviceScope.launch {
            val freshTargets = app.rideRepository.getCurrentTargets()
            if (freshTargets.isShiftPaused) return@launch
            val matchedAny = analyzeWindowTextPayloads(app, freshTargets, extractedPayloads)
            if (!matchedAny) {
                extractedPayloads.map { it.first }
                    .distinct()
                    .filter { isMonitoredDriverPackage(it) }
                    .forEach { pkg -> scheduleTrailingRetry(pkg, 380L) }
            }
        }
    }

    private suspend fun analyzeWindowTextPayloads(
        app: RotaLucroApp,
        freshTargets: com.example.domain.DriverTargets,
        windowPayloads: List<Triple<String, String, String>>
    ): Boolean {
        var matchedAny = false
        for ((windowPkg, visibleText, fullText) in windowPayloads) {
            // Primeiro: fim de viagem. A tela de avaliação ("Avalie o
            // passageiro"), o resumo ("Você ganhou R$ X") e o cancelamento
            // nunca são ofertas — e a oferta sozinha nunca conclui nada.
            // Só depois disso o texto vai para o parser de ofertas.
            val screenText = if (visibleText.length >= 8) visibleText else fullText
            val tripEnd = TripEndDetector.detect(screenText, windowPkg)
                ?: if (fullText != visibleText && fullText.length >= 8) {
                    TripEndDetector.detect(fullText, windowPkg)
                } else {
                    null
                }
            if (tripEnd != null) {
                handleTripEndEvent(app, freshTargets, tripEnd)
                matchedAny = true
                continue
            }

            val parsed = RideOfferParser.parse(
                rawText = visibleText,
                targets = freshTargets,
                source = ReadSource.ACCESSIBILITY,
                packageName = windowPkg
            ) ?: if (fullText != visibleText && fullText.length >= 8) {
                RideOfferParser.parse(
                    rawText = fullText,
                    targets = freshTargets,
                    source = ReadSource.ACCESSIBILITY,
                    packageName = windowPkg
                )
            } else {
                null
            }

            if (parsed == null) {
                val diagnosticCandidate = if (visibleText.length >= 15) visibleText else fullText
                if ((isMonitoredDriverPackage(windowPkg) || freshTargets.readAllApps) &&
                    looksWorthRecordingForDiagnostic(diagnosticCandidate)
                ) {
                    app.rideRepository.recordRawOfferDiagnostic(
                        com.example.domain.OfferDiagnosticRecord(
                            timestampMillis = System.currentTimeMillis(),
                            packageName = windowPkg,
                            source = ReadSource.ACCESSIBILITY,
                            platform = RidePlatform.fromPackageOrText(windowPkg, diagnosticCandidate),
                            rawText = diagnosticCandidate.trim().take(4000),
                            parsedRide = null
                        )
                    )
                }
                continue
            }

            matchedAny = true
            val signature = OverlayHudManager.buildRideSignature(parsed)
            if (OverlayHudManager.shouldSkipForDismissedOffer(parsed.platform, signature)) {
                continue
            }

            val now = System.currentTimeMillis()
            // Antirrepetição (Rodada 5): só mostra e notifica oferta nova
            // (valor/km diferentes) e com no mínimo 5 s desde o card
            // anterior da plataforma; a mesma oferta só volta depois de
            // 2 min. Sem isso, cada mudança da tela da Uber republicava a
            // leitura velha e a notificação enchia a barra. A revarredura
            // a cada 2 s lê a oferta de novo depois do intervalo, então
            // oferta de verdade não se perde.
            if (!OverlayHudManager.offerCooldown.shouldShow(parsed.platform, signature, now)) {
                continue
            }
            if (!OverlayHudManager.tryClaimOfferIfFresh(parsed.platform, signature, now)) {
                continue
            }
            OverlayHudManager.offerCooldown.recordShown(parsed.platform, signature, now)

            val saved = app.rideRepository.recordRide(parsed, packageName = windowPkg)
            if (freshTargets.autoOverlayEnabled && OverlayHudManager.canDrawOverlays(this@RideReaderAccessibilityService)) {
                OverlayHudManager.showRide(
                    context = this@RideReaderAccessibilityService,
                    ride = saved,
                    targets = freshTargets
                )
            }
            RideNotificationHelper.showRideAlertNotification(this@RideReaderAccessibilityService, saved)
        }
        return matchedAny
    }

    /**
     * Age sobre uma tela de fim de viagem (avaliação, resumo ou
     * cancelamento) detectada pelo [TripEndDetector]:
     * - Avaliação/resumo: marca a corrida ACEITA mais recente da mesma
     *   plataforma como CONCLUÍDA (com o valor final do resumo quando ele
     *   aparece e é plausível; sem valor, mantém o valor da oferta e deixa
     *   a receita sem confirmar).
     * - Cancelamento: marca a corrida ACEITA mais recente como RECUSADA.
     * - Sem corrida aceita correspondente: não faz nada, só registra no
     *   diagnóstico para conferir no aparelho.
     * Nunca toca em corrida vista, recusada ou já concluída — a escolha
     * manual sempre vence a automática.
     */
    private suspend fun handleTripEndEvent(
        app: RotaLucroApp,
        targets: com.example.domain.DriverTargets,
        event: TripEndEvent
    ) {
        val now = System.currentTimeMillis()
        val throttleKey = event.platform to event.kind
        val lastHandled = lastTripEndHandledAt[throttleKey] ?: 0L
        if (now - lastHandled < 60_000L) return
        lastTripEndHandledAt[throttleKey] = now

        val ride = app.rideRepository.findAcceptedRideForTripEnd(event.platform, now)
        if (ride == null) {
            app.rideRepository.recordRawOfferDiagnostic(
                com.example.domain.OfferDiagnosticRecord(
                    timestampMillis = now,
                    packageName = "",
                    source = ReadSource.ACCESSIBILITY,
                    platform = event.platform,
                    rawText = event.rawText.trim().take(4000),
                    parsedRide = null
                )
            )
            return
        }

        val marked = when (event.kind) {
            com.example.domain.TripEndEventKind.CANCELLATION -> {
                app.rideRepository.markRideRefusedAutomatically(ride.id)?.let { updated ->
                    RideNotificationHelper.showTripEndNotification(this, updated, wasCancelled = true)
                }
            }
            com.example.domain.TripEndEventKind.RATING_SCREEN -> {
                app.rideRepository.markRideCompletedAutomatically(ride.id, null, targets)?.let { updated ->
                    RideNotificationHelper.showTripEndNotification(this, updated, wasCancelled = false)
                }
            }
            com.example.domain.TripEndEventKind.TRIP_SUMMARY -> {
                app.rideRepository.markRideCompletedAutomatically(ride.id, event.finalFareBrl, targets)?.let { updated ->
                    RideNotificationHelper.showTripEndNotification(this, updated, wasCancelled = false)
                }
            }
        }
        if (marked != null) {
            // A viagem acabou (ou foi cancelada): a oferta não existe mais.
            // Tira o card e a notificação dessa plataforma na hora, em vez
            // de esperar os 25 s do sumiço automático.
            OverlayHudManager.hidePlatform(event.platform)
        }
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        super.onDestroy()
        val app = application as? RotaLucroApp
        app?.rideRepository?.setAccessibilityRunning(false)
        val paused = app?.rideRepository?.cachedTargets?.isShiftPaused == true
        OverlayHudManager.syncFloatingButtonFromState(
            context = this,
            isReadingActive = !paused,
            targets = app?.rideRepository?.cachedTargets
        )
        serviceScope.cancel()
    }

    private fun collectVisibleAppRoots(event: AccessibilityEvent?): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        val seenWindowIds = HashSet<Int>()

        val windowList = try {
            windows
        } catch (_: Exception) {
            emptyList()
        }

        val eventPkg = event?.packageName?.toString().orEmpty()
        for (window in windowList) {
            val root = window.root ?: continue
            val pkg = root.packageName?.toString()?.takeIf { it.isNotBlank() } ?: eventPkg
            if (pkg == packageName) continue
            val isRelevantWindow = window.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                isMonitoredDriverPackage(pkg) ||
                (window.type == AccessibilityWindowInfo.TYPE_SYSTEM &&
                    (isMonitoredDriverPackage(pkg) || isMonitoredDriverPackage(eventPkg)))
            if (!isRelevantWindow) continue
            if (root.windowId < 0 || seenWindowIds.add(root.windowId)) {
                roots.add(root)
            }
        }

        val activeRoot = rootInActiveWindow
        if (activeRoot != null && (activeRoot.windowId < 0 || seenWindowIds.add(activeRoot.windowId))) {
            roots.add(activeRoot)
        }

        val sourceNode = event?.source
        if (sourceNode != null) {
            var top: AccessibilityNodeInfo = sourceNode
            var steps = 0
            while (steps < 40) {
                val parent = top.parent ?: break
                top = parent
                steps++
            }
            if (top.windowId < 0 || seenWindowIds.add(top.windowId)) {
                roots.add(top)
            }
        }
        return roots
    }

    private fun isMonitoredDriverPackage(pkg: String): Boolean {
        return RidePlatform.entries.any { platform ->
            platform.packageHints.any { hint -> pkg.contains(hint, ignoreCase = true) }
        }
    }

    private fun looksWorthRecordingForDiagnostic(text: String): Boolean {
        if (text.length < 15) return false
        val hasMoneyCue = text.contains("R$", ignoreCase = true) ||
            text.contains("BRL", ignoreCase = true) ||
            Regex("""\b\d{1,3},\d{2}\b""").containsMatchIn(text)
        val hasRouteOrActionCue = text.contains("km", ignoreCase = true) ||
            text.contains("min", ignoreCase = true) ||
            text.contains("aceitar", ignoreCase = true) ||
            text.contains("ofere", ignoreCase = true) ||
            text.contains("tarifa", ignoreCase = true)
        return hasMoneyCue && hasRouteOrActionCue
    }

    private fun extractNodeText(
        root: AccessibilityNodeInfo,
        includeInvisible: Boolean = false
    ): String {
        val builder = StringBuilder(512)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)

        while (queue.isNotEmpty() && builder.length < 6000) {
            val (node, depth) = queue.removeFirst()
            if (depth > 45) continue

            // Traverse container nodes even if a Compose/Flutter wrapper reports !isVisibleToUser,
            // while filtering off-screen leaf text unless invisible fallback is requested.
            val canReadNodeText = includeInvisible || depth == 0 || node.isVisibleToUser
            if (canReadNodeText) {
                val text = node.text?.toString()?.trim()
                if (!text.isNullOrEmpty()) {
                    builder.append(text).append('\n')
                }
                val desc = node.contentDescription?.toString()?.trim()
                if (!desc.isNullOrEmpty() && desc != text) {
                    builder.append(desc).append('\n')
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    val stateDesc = node.stateDescription?.toString()?.trim()
                    if (!stateDesc.isNullOrEmpty() && stateDesc != text && stateDesc != desc) {
                        builder.append(stateDesc).append('\n')
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    val hint = node.hintText?.toString()?.trim()
                    if (!hint.isNullOrEmpty() && hint != text && hint != desc) {
                        builder.append(hint).append('\n')
                    }
                }
            }
            val count = node.childCount
            for (i in 0 until count) {
                val child = node.getChild(i) ?: continue
                queue.add(child to (depth + 1))
            }
        }
        return builder.toString()
    }

    companion object {
        fun isEnabledInSettings(context: Context): Boolean {
            val expected = ComponentName(context, RideReaderAccessibilityService::class.java).flattenToString()
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
        }
    }
}
