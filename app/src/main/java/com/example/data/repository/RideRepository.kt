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
        // Guarda contra releitura da mesma oferta: o serviço de acessibilidade
        // dispara várias vezes enquanto o cartão está na tela (o tempo da
        // oferta muda, a árvore muda), e cada leitura geraria um registro novo
        // com outro idUnico — o que viraria corrida duplicada na exportação e
        // na importação do Nexus. Mesma plataforma, mesmo valor e mesmo km,
        // lidos com menos de 5 minutos de diferença, são a mesma oferta.
        val recent = dao.observeRecentScans().first()
        val duplicate = recent.firstOrNull { e ->
            e.platformName == ride.platform.name &&
                kotlin.math.abs(e.fareBrl - ride.fareBrl) < 0.01 &&
                kotlin.math.abs(e.totalKm - ride.totalKm) < 0.01 &&
                kotlin.math.abs(e.timestampMillis - ride.timestampMillis) <= 5 * 60 * 1000L
        }
        if (duplicate != null) return duplicate.toDomain()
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
        // Mudança manual: limpa os marcadores de conclusão automática junto
        // com o status — a escolha do motorista sempre vence a automática.
        dao.updateDecisionManual(id, status.name)
        val currentLatest = _latestRide.value
        if (currentLatest != null && currentLatest.id == id) {
            _latestRide.value = currentLatest.copy(
                decisionStatus = status,
                completedAutomatically = false,
                finalFareUnconfirmed = false
            )
        }
        refreshTodayAcceptedGross()
    }

    /**
     * Botão "Aceitei" (Rodada 6, plano B para quando a leitura falha):
     * marca a corrida da plataforma como ACEITA, sem abrir tela nem pedir
     * confirmação. A decisão do que marcar é de
     * [com.example.domain.ManualAccept.resolve]: oferta lida há pouco é
     * marcada; sem oferta lida, cria um registro mínimo (só plataforma +
     * hora + região do GPS — nunca inventa valor, km ou tempo); segundo
     * toque na mesma corrida não cria outro registro.
     *
     * A região do GPS (quando houver) é gravada junto: na oferta marcada,
     * atualiza as colunas de região; no registro mínimo, já nasce com ela.
     * Sem localização, a corrida é registrada mesmo assim, sem região.
     *
     * O resto do fluxo não muda: a corrida ACEITA pode ser concluída
     * depois pela detecção de fim de viagem (tela de avaliação/resumo) e
     * só soma como faturamento na exportação quando estiver CONCLUÍDA com
     * receita confirmada. Registro mínimo tem valor zerado, então mesmo
     * concluído não soma — o valor entra no GIRO quando ele fecha o turno
     * com os valores oficiais.
     */
    suspend fun markRideAcceptedManually(
        platform: com.example.domain.RidePlatform,
        region: com.example.domain.ManualAccept.AcceptRegion?,
        nowMillis: Long = System.currentTimeMillis()
    ): ParsedRide? {
        val rides = dao.observeRecentScans().first().map { it.toDomain() }
        return when (val resolution = com.example.domain.ManualAccept.resolve(platform, rides, nowMillis)) {
            is com.example.domain.ManualAccept.Resolution.MarkExisting -> {
                val ride = resolution.ride
                updateRideDecision(ride.id, RideDecisionStatus.ACCEPTED)
                if (region != null) {
                    dao.updateRegion(ride.id, region.name, region.latitude, region.longitude)
                }
                ride.copy(
                    decisionStatus = RideDecisionStatus.ACCEPTED,
                    regionName = region?.name ?: ride.regionName,
                    latitude = region?.latitude ?: ride.latitude,
                    longitude = region?.longitude ?: ride.longitude
                )
            }
            is com.example.domain.ManualAccept.Resolution.AlreadyAccepted -> resolution.ride
            com.example.domain.ManualAccept.Resolution.CreateMinimal -> {
                val minimal = com.example.domain.ManualAccept.buildMinimalRide(platform, region, nowMillis)
                // Gravação direta, sem o guarda de duplicata do recordRide:
                // dois aceites de verdade em menos de 5 min (uma corrida
                // cancelada e outra aceita logo depois) não podem virar um
                // registro só. O toque duplo no mesmo botão já foi filtrado
                // em ManualAccept.resolve (AlreadyAccepted).
                val insertedId = dao.insertScan(RideScanEntity.fromDomain(minimal))
                val saved = minimal.copy(id = insertedId)
                _latestRide.value = saved
                refreshTodayAcceptedGross()
                saved
            }
        }
    }

    /**
     * Encontra a corrida que acabou de terminar para um evento de fim de
     * viagem: a ACEITA mais recente da mesma plataforma (ver
     * [com.example.domain.TripEndDetector.findMatchingAcceptedRide]).
     * Devolve null quando não há nenhuma — nesse caso o serviço não faz
     * nada (só registra no diagnóstico).
     */
    suspend fun findAcceptedRideForTripEnd(
        platform: com.example.domain.RidePlatform,
        nowMillis: Long
    ): ParsedRide? {
        val rides = dao.observeRecentScans().first().map { it.toDomain() }
        return com.example.domain.TripEndDetector.findMatchingAcceptedRide(
            platform = platform,
            rides = rides,
            nowMillis = nowMillis
        )
    }

    /**
     * Marca a corrida aceita como CONCLUÍDA sozinha, a partir da tela de
     * avaliação (sem valor final) ou da tela de resumo (com "Você ganhou").
     * Só age quando a corrida ainda está ACEITA: corrida recusada,
     * concluída na mão ou só vista nunca é tocada aqui.
     *
     * O valor final só substitui o valor da oferta quando é plausível
     * (ver [com.example.domain.TripEndDetector.resolveFinalFare]); sem
     * valor final na tela, o valor da oferta é mantido e
     * [ParsedRide.finalFareUnconfirmed] fica true — a receita só é
     * confirmada na exportação quando o usuário confirma o valor na mão.
     * O [ParsedRide.idUnico] é calculado a partir do valor final, por
     * isso ele só é gerado na exportação, depois da conclusão: a
     * importação do Nexus nunca vê a corrida antes dela estar concluída.
     */
    suspend fun markRideCompletedAutomatically(
        rideId: Long,
        finalFareBrl: Double?,
        targets: DriverTargets
    ): ParsedRide? {
        val ride = dao.observeRecentScans().first()
            .firstOrNull { it.id == rideId }?.toDomain() ?: return null
        if (ride.decisionStatus != RideDecisionStatus.ACCEPTED) return null
        val (fareToUse, fareConfirmed) =
            com.example.domain.TripEndDetector.resolveFinalFare(ride.totalFare, finalFareBrl)
        val updated = com.example.domain.RideOfferParser.recalculate(
            ride.copy(
                fareBrl = fareToUse,
                // O "Você ganhou" já inclui tudo (inclusive bônus): quando o
                // valor final é confirmado, o bônus da oferta não soma de novo.
                bonusBrl = if (fareConfirmed) 0.0 else ride.bonusBrl,
                decisionStatus = RideDecisionStatus.COMPLETED,
                completedAutomatically = true,
                finalFareUnconfirmed = !fareConfirmed
            ),
            targets
        )
        dao.insertScan(com.example.data.local.RideScanEntity.fromDomain(updated))
        if (_latestRide.value?.id == rideId) _latestRide.value = updated
        refreshTodayAcceptedGross()
        return updated
    }

    /**
     * Marca a corrida aceita como RECUSADA sozinha, a partir da tela de
     * cancelamento ("Viagem cancelada", "O passageiro cancelou...").
     * Só age quando a corrida ainda está ACEITA.
     */
    suspend fun markRideRefusedAutomatically(rideId: Long): ParsedRide? {
        val ride = dao.observeRecentScans().first()
            .firstOrNull { it.id == rideId }?.toDomain() ?: return null
        if (ride.decisionStatus != RideDecisionStatus.ACCEPTED) return null
        val updated = ride.copy(
            decisionStatus = RideDecisionStatus.REJECTED,
            completedAutomatically = false,
            finalFareUnconfirmed = false
        )
        dao.insertScan(com.example.data.local.RideScanEntity.fromDomain(updated))
        if (_latestRide.value?.id == rideId) _latestRide.value = updated
        refreshTodayAcceptedGross()
        return updated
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

    fun setLatestRidePreview(ride: ParsedRide?) {
        _latestRide.value = ride
    }
}
