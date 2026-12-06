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

    // Matches: R$ 24,50 | R $ 24,50 | R$24.50 | + R$ 4,00 | BRL 24,50 | R$ 15 | OCR RS 24,50 (excludes rate strings like R$ 2,10/km or R$ 45/h)
    private val currencyRegex = Regex(
        """(\+\s*)?(?:R\s*[${'$'}S]|\bR[S\$]|\bBRL)\s*(\d{1,4}(?:[.,]\d{1,2})?)(?!\s*(?:/|por\s+)\s*(?:km|h|hora|min|m)\b)""",
        RegexOption.IGNORE_CASE
    )

    // Fallback currency without R$ if near ride context
    private val standaloneDecimalBrlRegex = Regex(
        """\b(\d{1,3},\d{2})\b(?!\s*(?:/|por\s+)\s*(?:km|h|hora|min|m)\b)"""
    )

    // Taxa por km declarada no próprio cartão ("R$ 2,20 por km", "R$2,40/km",
    // "R$ 1,9/km"): usada só para checar se os trechos batem com o valor.
    private val statedRatePerKmRegex = Regex(
        """(?:R\s*\$|BRL)\s*(\d{1,4}(?:[.,]\d{1,2})?)\s*(?:/\s*km|por\s+km)""",
        RegexOption.IGNORE_CASE
    )

    // Matches: 1,8 km | 12.4 km | 850 m | 450 metros (excludes speed like 60 km/h)
    private val distanceRegex = Regex(
        """(\d{1,4}(?:[.,]\d{1,2})?)\s*(km|m|metros?)\b(?!\s*/\s*h\b)""",
        RegexOption.IGNORE_CASE
    )

    // Single left-to-right regex for durations so pickup & trip minutes always preserve text order
    private val combinedDurationRegex = Regex(
        """(?<!/)(?:(\d{1,2})\s*h(?:(oras?)\s*(?:(\d{1,2})\s*(?:min|m)?)?|\s*(\d{1,2})\s*(?:min|m)?)|(\d{1,3})\s*(?:min(?:uto)?s?)\b)""",
        RegexOption.IGNORE_CASE
    )

    private val walletOrSummaryNoiseRegex = Regex(
        """(?<!\p{L})(?:hoje|saldo(?:\s+do\s+dia)?|ganhos?\s+(?:de\s+hoje|do\s+dia|da\s+semana|semanais|mensais|totais)|meus\s+ganhos|ver\s+ganhos|carteira|faturado|meta\s+(?:di[áa]ria|semanal|de\s+hoje)|semanal|repasse|total\s+do\s+dia|[úu]ltima\s+(?:viagem|corrida)|estimativa\s+de\s+ganhos)(?!\p{L})""",
        RegexOption.IGNORE_CASE
    )

    // 99 / Uber promo banners, bonus challenges, goals, and "ganhe extra / indique" banners
    private val promoBannerNoiseRegex = Regex(
        """\b(promo[çc][ãa]o|promo[çc][õo]es|extra|extras|desafio|campanha|alcance|incentivo|indique|meta|metas|garantido|pr[êe]mio|recompensa|complete\s+\d+|fa[çc]a\s+\d+|em\s+\d+\s+(?:corridas|viagens)|por\s+\d+\s+(?:corridas|viagens)|b[ôo]nus\s+(?:de\s+hoje|do\s+dia|semanal|da\s+semana|progressivo|meta|campanha))\b|at[ée]\s+R\s*[${'$'}S]|\bganhe\b(?=.*\b(?:extra|b[ôo]nus|desafio|campanha|promo|meta|indique|semanal|hoje|corridas|viagens)\b|.*(?:at[ée]\s*R|\+\s*R))""",
        RegexOption.IGNORE_CASE
    )

    // Ride-specific bonus cues that indicate a "+ R$ X" belongs to THIS specific ride
    private val rideSpecificBonusCueRegex = Regex(
        """\b(din[âa]mico|adicional|tarifa|pico|multiplicador|desta\s+corrida|nesta\s+corrida|da\s+corrida|corrida|viagem|entrega|coleta)\b""",
        RegexOption.IGNORE_CASE
    )

    // inDrive counter-offer section headers and button labels
    private val inDriveCounterOfferHeaderRegex = Regex(
        """\b(ofere[çc]a(?:\s+(?:sua\s+tarifa|outro|um\s+valor|mais))?|sua\s+tarifa|outras?\s+tarifas?|contraproposta|propor(?:\s+(?:valor|tarifa))?|fazer\s+oferta|enviar\s+oferta|enviar\s+proposta|sugerir(?:\s+valor)?|alterar\s+(?:valor|pre[çc]o))\b""",
        RegexOption.IGNORE_CASE
    )
    private val inDriveCounterOfferLinePrefixRegex = Regex(
        """^\s*(?:ofere[çc]a|ofertar|propor|sugerir)\b""",
        RegexOption.IGNORE_CASE
    )
    private val explicitMainOfferLineRegex = Regex(
        """\b(aceitar(?:\s+por)?|oferta\s+do\s+passageiro|valor\s+da\s+(?:corrida|oferta)|tarifa\s+(?:do\s+passageiro|oferecida)|pre[çc]o\s+oferecido|ganho\s+estimado)\b""",
        RegexOption.IGNORE_CASE
    )
    private val standaloneCurrencyOnlyLineRegex = Regex(
        """^\s*(?:R\s*[${'$'}S]|\bR[S\$]|\bBRL)\s*\d{1,4}(?:[.,]\d{1,2})?\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val navNoiseRegex = Regex(
        """\b(km/h|velocidade|vire à|rotatória|radar|bateria)\b""",
        RegexOption.IGNORE_CASE
    )

    private val explicitOriginRegex = Regex("""^(?:origem|embarque|coleta|retirada|de)\s*[:\-]\s*(.+)$""", RegexOption.IGNORE_CASE)
    private val explicitDestRegex = Regex("""^(?:destino|desembarque|entrega|para)\s*[:\-]\s*(.+)$""", RegexOption.IGNORE_CASE)

    // Passenger rating patterns: ★ 4,88 | ⭐ 4.92 | Nota: 4,85 | 4,90 ★ | 4,82 (120) | standalone 4,92
    private val ratingBeforeRegex = Regex("""(?:★|⭐|nota|avalia[çc][ãa]o)\s*[:\-]?\s*([1-5][.,]\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val ratingAfterRegex = Regex("""\b([1-5][.,]\d{1,2})\s*(?:★|⭐|\(\d{1,5}\))""")
    private val standaloneRatingRegex = Regex("""^[★⭐]?\s*([2-5][.,]\d{2})\s*[★⭐]?$""")

    private val streetPrefixRegex = Regex(
        """\b(rua|r\.|r|av\.|av|avenida|alameda|al\.|travessa|trav\.|estrada|estr\.|rodovia|rod\.|praça|pça|largo|vila|jardim|jd\.|parque|pq\.|bairro|setor|quadra|bloco|loteamento|conjunto|marginal|viaduto|ponte|shopping|aeroporto|terminal|rodovi[áa]ria|esta[çc][ãa]o|metr[ôo]|hospital|condom[íi]nio|cond\.|residencial)\b""",
        RegexOption.IGNORE_CASE
    )

    private val uiNoiseRegex = Regex(
        """^(uber|uberx|uber comfort|uber black|uber bag|uber flash|uber promo|uber priority|uber vip|99pop|99moto|99plus|99negocia|99entrega|99comfort|99|indrive|ifood|ifood entrega|lalamove|aceitar|recusar|ofertar|ofereça|viagem|corrida|entrega|coleta|retirada|embarque|desembarque|até embarque|local de partida|ponto de partida|ponto de encontro|local de embarque|local de destino|dinheiro|pagamento em dinheiro|pagamento no app|pagamento|app|dinheiro ou pix|pix ou dinheiro|dinheiro/pix|pix/dinheiro|cartão|cartão de crédito|cartão ou pix|crédito|débito|voucher|pix|maquininha|prioridade|prioritário|preferencial|conforto|econômico|economico|exclusiva|exclusivo|nova corrida|corrida rápida|viagem rápida|corrida exclusiva|radar|turbo|promo|flash|bag|vip|bônus|dinâmico|preço dinâmico|online|offline|verificado|adolescente|motorista verificado|passageiro verificado|viagem com parada|viagem com 1 parada|com parada|parada adicionada|alta demanda|tocar para aceitar|toque para aceitar|deslize para aceitar|mais detalhes|ver detalhes|\d+[.,]\d+\s*[x×])$""",
        RegexOption.IGNORE_CASE
    )

    private val selfAppNoiseRegex = Regex(
        """(giro\s+leitor|giro\s+pr[óo]|ganho\s*/\s*km|ganho\s*/\s*hora|arraste\s+para\s+mover|toque\s+para\s+fechar|melhor\s+oferta\s+na\s+tela\s+dividida|modo\s+autom[áa]tico|simular\s+leitura|ver\s+no\s+maps|exportar\s+para\s+giro\s+financeiro|leitor\s+autom[áa]tico|conclu[íi]da\s*✓|aceita\s*✓|recusada\s*✕)""",
        RegexOption.IGNORE_CASE
    )

    private val completedOrSummaryNoiseRegex = Regex(
        """(viagem\s+conclu[íi]da|corrida\s+finalizada|entrega\s+conclu[íi]da|voc[êe]\s+ganhou|ganhos\s+da\s+viagem|resumo\s+de\s+ganhos|relat[óo]rio\s+de\s+ganhos|hist[óo]rico\s+de\s+viagens|detalhes\s+da\s+viagem|ajuda\s+com\s+esta\s+viagem|avaliar\s+passageiro|recibo\s+da\s+viagem|seu\s+ganho\s+total)""",
        RegexOption.IGNORE_CASE
    )

    private val activeTripOrNavigationNoiseRegex = Regex(
        """(finalizar\s+(?:corrida|viagem|entrega)|iniciar\s+(?:corrida|viagem)|passageiro\s+a\s+bordo|cheguei\s+ao\s+local|aguardando\s+passageiro|viagem\s+em\s+andamento|navegar\s+com\s+|siga\s+em\s+frente|vire\s+[àa]\s+(?:direita|esquerda)|em\s+\d+\s+(?:metros|m),?\s+vire)""",
        RegexOption.IGNORE_CASE
    )

    private val idleMapNoiseRegex = Regex(
        """(voc[êe]\s+est[áa]\s+(?:online|offline)|[áa]rea\s+de\s+(?:alta\s+demanda|din[âa]mica)|procurando\s+(?:corridas|viagens|passageiros)|ficar\s+offline)""",
        RegexOption.IGNORE_CASE
    )

    private val explicitOfferTriggerRegex = Regex(
        """\b(aceitar(?:\s+(?:corrida|viagem|entrega|oferta|por|tudo))?|aceite|recusar|ofere[çc]a|oferecer|ofertar|fazer\s+(?:oferta|contraproposta)|enviar\s+(?:proposta|oferta)|propor|negociar|confirmar|corresponder|match|selecionar(?:\s+viagem)?|pegar(?:\s+(?:corrida|viagem))?|deslize(?:\s+para\s+aceitar)?|to(?:car|que)\s+para\s+aceitar|tenho\s+interesse|radar\s+de\s+viagens|corrida\s+exclusiva|viagem\s+exclusiva|nova\s+corrida|oferta\s+de\s+corrida|ganho\s+estimado|pre[çc]o\s+din[âa]mico|tarifa\s+din[âa]mica|chamado|solicita[çc][ãa]o|at[ée]\s+(?:embarque|o\s+local\s+de\s+partida|o\s+passageiro)|coleta)\b""",
        RegexOption.IGNORE_CASE
    )

    private val standaloneWalletOrPromoLabelRegex = Regex(
        """^(hoje|saldo(?:\s+do\s+dia)?|ganhos|meus\s+ganhos|carteira|total\s+do\s+dia|faturado|promo[çc][ãa]o|b[ôo]nus|meta|desafio|ganhe(?:\s+at[ée])?|extra)\s*:?$""",
        RegexOption.IGNORE_CASE
    )

    private data class FareCandidate(
        val value: Double,
        val lineIndex: Int,
        val lineText: String,
        val isExplicitMainOffer: Boolean
    )

    fun parse(
        rawText: String,
        targets: DriverTargets,
        source: ReadSource,
        packageName: String? = null
    ): ParsedRide? {
        val cleaned = rawText.trim()
        if (cleaned.length < 4) return null

        val hasExplicitOfferAction = explicitOfferTriggerRegex.containsMatchIn(cleaned)
        val platform = RidePlatform.fromPackageOrText(packageName, cleaned)
        // A leitura automática agora é só por acessibilidade (Rodada 5:
        // o compartilhamento de tela foi removido). Fonte automática tem
        // portões mais rígidos: só dispara com oferta de verdade.
        val isAutomaticSource = source == ReadSource.ACCESSIBILITY
        if (isAutomaticSource) {
            if (platform == RidePlatform.GENERIC && !targets.readAllApps) return null
            if (selfAppNoiseRegex.containsMatchIn(cleaned)) return null
            if (completedOrSummaryNoiseRegex.containsMatchIn(cleaned) && !hasExplicitOfferAction) return null
        }

        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }

        // Strip wallet summaries, 99 promo/bonus/goal banners, and 2-line banner labels
        val cleanNonNoiseLines = mutableListOf<String>()
        var skipNextNoiseAmount = false
        for (line in lines) {
            if (standaloneWalletOrPromoLabelRegex.matches(line)) {
                skipNextNoiseAmount = true
                continue
            }
            val isAddressLine = streetPrefixRegex.containsMatchIn(line) && !currencyRegex.containsMatchIn(line)
            if (!isAddressLine && (
                    walletOrSummaryNoiseRegex.containsMatchIn(line) ||
                        promoBannerNoiseRegex.containsMatchIn(line) ||
                        completedOrSummaryNoiseRegex.containsMatchIn(line)
                    )
            ) {
                skipNextNoiseAmount = false
                continue
            }
            // Standalone "Bônus R$ 40,00" (without + sign tied to ride fare) is promo noise
            val hasBonusWord = Regex("""\bb[ôo]nus\b""", RegexOption.IGNORE_CASE).containsMatchIn(line)
            if (hasBonusWord && !line.contains("+")) {
                skipNextNoiseAmount = false
                continue
            }
            if (skipNextNoiseAmount && (currencyRegex.matches(line) || standaloneDecimalBrlRegex.matches(line))) {
                skipNextNoiseAmount = false
                continue
            }
            skipNextNoiseAmount = false
            cleanNonNoiseLines.add(line)
        }

        // Merge split "R$\n25,80" accessibility nodes in preserved line list so line-by-line analysis is accurate
        val mergedFareLines = mutableListOf<String>()
        var i = 0
        while (i < cleanNonNoiseLines.size) {
            val current = cleanNonNoiseLines[i]
            val isBareCurrencySymbol = current.matches(Regex("""^(?:\+\s*)?(?:R\s*[${'$'}S]|R[S\$])$""", RegexOption.IGNORE_CASE))
            val next = cleanNonNoiseLines.getOrNull(i + 1)
            if (isBareCurrencySymbol && next != null && next.matches(Regex("""^\d{1,4}(?:[.,]\d{1,2})?$"""))) {
                mergedFareLines.add("$current $next")
                i += 2
            } else {
                mergedFareLines.add(current)
                i++
            }
        }

        // Filter out inDrive counter-offer sections/chip rows while keeping explicit "Aceitar por R$ X" anchors
        val fareLinesForExtraction = filterCounterOfferLines(mergedFareLines, platform)

        // Mesma lista filtrada em forma de linhas (para emparelhar trechos) e em texto (para os regex).
        val distanceLines = lines
            .filterNot {
                val isStreet = streetPrefixRegex.containsMatchIn(it) && !currencyRegex.containsMatchIn(it)
                !isStreet && (
                    walletOrSummaryNoiseRegex.containsMatchIn(it) ||
                        promoBannerNoiseRegex.containsMatchIn(it) ||
                        navNoiseRegex.containsMatchIn(it)
                    )
            }
        val distanceSourceText = distanceLines
            .joinToString("\n")
            .ifBlank { cleaned }

        // 1. Extract monetary amounts
        val regularCandidates = mutableListOf<FareCandidate>()
        val bonusAmounts = mutableListOf<Double>()

        fareLinesForExtraction.forEachIndexed { idx, line ->
            val matches = currencyRegex.findAll(line).toList()
            val regularOnLine = mutableListOf<Double>()
            val bonusOnLine = mutableListOf<Double>()
            val isExplicitLine = explicitMainOfferLineRegex.containsMatchIn(line)

            for (m in matches) {
                val isBonus = m.groupValues[1].contains("+")
                val value = parsePtNumber(m.groupValues[2]) ?: continue
                if (value <= 0.0 || value > 5000.0) continue
                if (isBonus) {
                    bonusOnLine.add(value)
                } else {
                    regularOnLine.add(value)
                }
            }

            for (valReg in regularOnLine) {
                regularCandidates.add(
                    FareCandidate(
                        value = valReg,
                        lineIndex = idx,
                        lineText = line,
                        isExplicitMainOffer = isExplicitLine
                    )
                )
            }

            if (bonusOnLine.isNotEmpty()) {
                val bonusTiedToThisRide = regularOnLine.isNotEmpty() || rideSpecificBonusCueRegex.containsMatchIn(line)
                if (bonusTiedToThisRide) {
                    bonusAmounts.addAll(bonusOnLine)
                }
            }
        }

        val hasExplicitCurrency = regularCandidates.isNotEmpty() || bonusAmounts.isNotEmpty()
        var mainFare = 0.0
        var bonusFare = 0.0
        var isFareUncertain = false
        // "Aceitar por R$ X" é a tarifa com certeza — a correção da tarifa
        // para a tela dividida nunca troca uma tarifa explícita.
        var fareCameFromExplicit = false

        if (hasExplicitCurrency) {
            val explicitMainCandidates = regularCandidates.filter { it.isExplicitMainOffer }
            val distinctExplicit = explicitMainCandidates.map { round2(it.value) }.distinct()
            val distinctRegular = regularCandidates.map { round2(it.value) }.distinct()

            when {
                distinctExplicit.size == 1 -> {
                    mainFare = explicitMainCandidates.first().value
                    bonusFare = bonusAmounts.sum()
                    fareCameFromExplicit = true
                }
                distinctExplicit.size > 1 -> {
                    isFareUncertain = true
                }
                distinctRegular.size == 1 -> {
                    mainFare = regularCandidates.first().value
                    bonusFare = bonusAmounts.sum()
                }
                distinctRegular.size > 1 -> {
                    if (platform == RidePlatform.INDRIVE) {
                        // Multiple unlabelled values in the primary area -> do not guess a wrong fare
                        isFareUncertain = true
                    } else {
                        // Use topmost regular value rather than blindly taking maxOrNull()
                        mainFare = regularCandidates.first().value
                        bonusFare = bonusAmounts.sum()
                    }
                }
                else -> {
                    // Only ride-specific + bonus remained without a base fare
                    mainFare = bonusAmounts.firstOrNull() ?: 0.0
                }
            }
        } else if (!isAutomaticSource || hasExplicitOfferAction) {
            val fareSourceText = fareLinesForExtraction.joinToString("\n")
            val minFallback = if (isAutomaticSource) 6.0 else 4.0
            val fallbackValues = standaloneDecimalBrlRegex.findAll(fareSourceText)
                .mapNotNull { parsePtNumber(it.groupValues[1]) }
                .filter { it in minFallback..2000.0 }
                .toList()
            val distinctFallback = fallbackValues.map { round2(it) }.distinct()
            if (distinctFallback.size > 1 && platform == RidePlatform.INDRIVE) {
                isFareUncertain = true
            } else if (fallbackValues.isNotEmpty()) {
                mainFare = fallbackValues.first()
            }
        }

        if (!isFareUncertain && mainFare <= 0.0) return null

        // 2. Extract distances in km (first pair = pickup, second pair = trip)
        val rawDistancesKm = distanceRegex.findAll(distanceSourceText).mapNotNull { match ->
            parseDistanceMatch(match)
        }.toList()
        // A oferta exclusiva da Uber começa com uma linha-resumo ("31 min • 12.5 km")
        // que é o TOTAL da corrida, e não o embarque. Sem tirar essa linha, o
        // primeiro par vira o "embarque" e todas as contas saem erradas.
        val distancesKm = dropSummaryPair(rawDistancesKm, tolerance = 0.6)

        if (distancesKm.isEmpty()) return null

        var pickupKm: Double
        var tripKm: Double
        if (distancesKm.size >= 2) {
            pickupKm = distancesKm[0]
            tripKm = distancesKm[1]
        } else {
            pickupKm = 0.0
            tripKm = distancesKm[0]
        }

        var effectiveKm = if (targets.includePickupInCalc) {
            (pickupKm + tripKm).coerceAtLeast(0.1)
        } else {
            tripKm.coerceAtLeast(0.1)
        }

        // 3. Extract durations in minutes in strict text order (first = pickup, second = trip)
        val rawDurationsMin = mutableListOf<Int>()
        combinedDurationRegex.findAll(distanceSourceText).forEach { match ->
            parseDurationMatch(match)?.let { rawDurationsMin.add(it) }
        }
        // Mesma linha-resumo do item 2, agora nos minutos ("31 min" = 4 + 27).
        val durationsMin = dropSummaryPair(rawDurationsMin, tolerance = 2)

        // If only 1 pair (distance or duration) appears, mark "dados incompletos" rather than silently assuming 0 pickup
        var hasIncompleteData = distancesKm.size < 2 || durationsMin.size < 2

        var pickupMinutes: Int
        var tripMinutes: Int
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

        var effectiveMinutes = if (targets.includePickupInCalc) {
            (pickupMinutes + tripMinutes).coerceAtLeast(1)
        } else {
            tripMinutes.coerceAtLeast(1)
        }

        // inDrive: os rótulos do mapa chegam na ordem de leitura do OCR
        // (trecho da viagem antes do embarque), então a ordem da lista não
        // diz qual trecho é qual. O cartão mostra "R$ 1,9/km ~1,9 km" — o
        // valor depois de "~" é a distância até o passageiro. Emparelha
        // duração+distância de linhas vizinhas e usa o "~" para dizer qual
        // par é o embarque e qual é a viagem.
        if (platform == RidePlatform.INDRIVE && distancesKm.size >= 2 && durationsMin.size >= 2) {
            resolveInDriveLegsByAnchor(distanceLines)?.let { (pickupLeg, tripLeg) ->
                pickupKm = pickupLeg.km
                tripKm = tripLeg.km
                pickupMinutes = pickupLeg.minutes
                tripMinutes = tripLeg.minutes
                effectiveKm = if (targets.includePickupInCalc) {
                    (pickupKm + tripKm).coerceAtLeast(0.1)
                } else {
                    tripKm.coerceAtLeast(0.1)
                }
                effectiveMinutes = if (targets.includePickupInCalc) {
                    (pickupMinutes + tripMinutes).coerceAtLeast(1)
                } else {
                    tripMinutes.coerceAtLeast(1)
                }
            }
        }

        // Janela do tablet em paisagem: a Uber mostra o mapa à esquerda e
        // o card da oferta à direita, então a mesma janela traz outros
        // valores em R$ que não são a tarifa — a pílula de ganhos do dia
        // ("R$ 86,88") e o banner do plano de proteção ("cobertura de até
        // R$ 4000"). Sem tarifa explícita ("Aceitar por R$ X"), a primeira
        // candidata vira a tarifa — e a pílula vem primeiro na tela. Quando
        // a tarifa escolhida não bate com taxa declarada × trechos, mas
        // outra candidata na tela bate, usa a candidata consistente. Não
        // inventa valor: só escolhe entre os que já estavam na tela. (A
        // tarifa explícita nunca é trocada: "Aceitar por R$ X" é a tarifa.)
        val statedRate = statedRatePerKmRegex.find(cleaned)
            ?.groupValues?.get(1)?.let { parsePtNumber(it) }
        if (!fareCameFromExplicit && !isFareUncertain && mainFare > 0.0 &&
            statedRate != null && statedRate > 0.0 && distancesKm.size >= 2
        ) {
            val legsKm = pickupKm + tripKm
            if (legsKm > 0.0) {
                val currentRatio = (mainFare + bonusFare) / statedRate / legsKm
                if (currentRatio !in 0.7..1.4) {
                    val consistent = regularCandidates
                        .map { round2(it.value) }
                        .distinct()
                        .filter { it != round2(mainFare) }
                        .map { it to ((it + bonusFare) / statedRate / legsKm) }
                        // A candidata de reposição tem que bater QUASE exato
                        // com taxa × trechos (a taxa é arredondada em 2 casas
                        // e os trechos em 1, então ~15% de folga basta). Com
                        // a faixa larga do guarda (0,7–1,4), o valor incluído
                        // da corrida longa da 99 (R$ 15,50 ÷ 2,20 = 7,05 km
                        // contra 8,8 km, razão 0,80) seria "corrigido" para
                        // R$ 15,50 — errado: aquele cartão tem que ficar
                        // incompleto, porque a taxa é a base antes do
                        // multiplicador.
                        .filter { (_, ratio) -> ratio in 0.85..1.18 }
                        .minByOrNull { (_, ratio) -> kotlin.math.abs(ratio - 1.0) }
                    if (consistent != null) {
                        mainFare = consistent.first
                    }
                }
            }
        }

        // A 99 mostra "R$ 2,20 por km" no cartão de corrida longa, mas esse é
        // o valor BASE, antes do multiplicador (x2,0) e do valor incluído
        // (R$ 15,50): valor ÷ taxa NÃO bate com os trechos (R$ 54,89 ÷ 2,20
        // daria ~25 km, mas os trechos somam 8,8 km). Quando a taxa declarada
        // no cartão e os trechos discordam muito, não dá para saber qual
        // número está certo — marca incompleto em vez de mostrar um veredito
        // que pode estar errado. Nunca inventa uma distância total.
        if (!isFareUncertain && distancesKm.size >= 2 && durationsMin.size >= 2) {
            if (statedRate != null && statedRate > 0.0) {
                val legsKm = pickupKm + tripKm
                val impliedKm = (mainFare + bonusFare) / statedRate
                if (legsKm > 0.0 && (impliedKm / legsKm !in 0.7..1.4)) {
                    hasIncompleteData = true
                }
            }
        }

        // 4. Extract Origin & Destination addresses/neighborhoods (for notifications & history)
        val (originAddress, destinationAddress) = extractRouteAddresses(cleaned)

        // 5. Extract Passenger Rating (1.00..5.00)
        val passengerRating = extractPassengerRating(lines)

        // 6. For automatic background readers, only trigger on genuine incoming offers
        if (isAutomaticSource) {
            val looksLikeActiveTripOrNav = activeTripOrNavigationNoiseRegex.containsMatchIn(cleaned)
            if (looksLikeActiveTripOrNav && !hasExplicitOfferAction) {
                return null
            }
            val hasBothAddresses = originAddress.isNotBlank() &&
                destinationAddress.isNotBlank() &&
                (!originAddress.equals(destinationAddress, ignoreCase = true) || distancesKm.size >= 2)
            val looksLikeIdleMap = idleMapNoiseRegex.containsMatchIn(cleaned)
            if (looksLikeIdleMap && !hasExplicitOfferAction && !(hasBothAddresses && distancesKm.size >= 2)) {
                return null
            }
            val hasOfferCardWithRouteOrStages = hasExplicitOfferAction &&
                (originAddress.isNotBlank() || destinationAddress.isNotBlank() || distancesKm.size >= 2 || durationsMin.isNotEmpty())
            if (!hasBothAddresses && !hasOfferCardWithRouteOrStages) {
                return null
            }
        }

        // Dados incompletos (só 1 trecho) NÃO geram R$/km, R$/h, lucro nem
        // veredito: qualquer número calculado de um trecho só é mentiroso
        // (ex.: R$ 540,00/h e "ÓTIMA" de "1,9 km • 3 min" numa oferta de
        // R$ 27). Zera as taxas como no valor incerto; a bolha mostra
        // "aguardando o outro trecho" e o valor da oferta, que é conhecido.
        // O veredito fica no neutro (MAIS OU MENOS) só para não exibir
        // "RUIM" por causa dos zeros — a tela esconde o selo quando os
        // dados estão incompletos.
        val ratesBlocked = isFareUncertain || hasIncompleteData
        val totalFare = if (isFareUncertain) 0.0 else (mainFare + bonusFare)
        val rsPerKm = if (ratesBlocked) 0.0 else (totalFare / effectiveKm)
        val rsPerHour = if (ratesBlocked) 0.0 else (totalFare / (effectiveMinutes / 60.0))
        val rsPerMin = if (ratesBlocked) 0.0 else (totalFare / effectiveMinutes)
        val estimatedCost = if (ratesBlocked) 0.0 else (effectiveKm * targets.effectiveCostPerKm)
        val netProfit = if (ratesBlocked) 0.0 else (totalFare - estimatedCost)
        val netRsPerKm = if (ratesBlocked) 0.0 else (netProfit / effectiveKm)
        val netRsPerHour = if (ratesBlocked) 0.0 else (netProfit / (effectiveMinutes / 60.0))

        val verdict = if (ratesBlocked) {
            RideVerdict.ATENCAO
        } else {
            evaluateVerdict(rsPerKm, rsPerHour, targets, passengerRating)
        }

        return ParsedRide(
            rawText = cleaned.take(4000),
            platform = platform,
            fareBrl = if (isFareUncertain) 0.0 else mainFare,
            bonusBrl = if (isFareUncertain) 0.0 else bonusFare,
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
            passengerRating = passengerRating,
            isFareUncertain = isFareUncertain,
            hasIncompleteData = hasIncompleteData
        )
    }

    private fun filterCounterOfferLines(
        lines: List<String>,
        platform: RidePlatform
    ): List<String> {
        // Pre-identify trailing currency-only counter-offer chips after distances on inDrive
        val firstDistanceIdx = lines.indexOfFirst { distanceRegex.containsMatchIn(it) }
        var inCounterOfferZone = false
        val prelimKept = mutableListOf<Pair<Int, String>>()

        for ((idx, line) in lines.withIndex()) {
            val isExplicitAcceptLine = explicitMainOfferLineRegex.containsMatchIn(line)
            val regularMatchesOnLine = currencyRegex.findAll(line).count { !it.groupValues[1].contains("+") }

            // Any single line containing 2+ regular currency values (e.g. "R$ 24  R$ 26  R$ 28") is a counter-offer pill row
            if (regularMatchesOnLine >= 2 && !isExplicitAcceptLine) {
                if (platform == RidePlatform.INDRIVE) {
                    inCounterOfferZone = true
                }
                continue
            }

            if (platform == RidePlatform.INDRIVE) {
                if (inDriveCounterOfferHeaderRegex.containsMatchIn(line) ||
                    inDriveCounterOfferLinePrefixRegex.containsMatchIn(line)
                ) {
                    inCounterOfferZone = true
                    if (!isExplicitAcceptLine) continue
                }
                if (inCounterOfferZone && !isExplicitAcceptLine) {
                    continue
                }
            }
            prelimKept.add(idx to line)
        }

        if (platform == RidePlatform.INDRIVE) {
            val anchorIndices = buildList {
                if (firstDistanceIdx >= 0) add(firstDistanceIdx)
                prelimKept.forEach { (idx, text) ->
                    if (text.equals("Aceitar", ignoreCase = true) ||
                        text.startsWith("Aceitar ", ignoreCase = true)
                    ) {
                        add(idx)
                    }
                }
            }
            for (anchorIdx in anchorIndices) {
                val hasFareBeforeAnchor = prelimKept.any { (idx, text) ->
                    idx <= anchorIdx && currencyRegex.containsMatchIn(text)
                }
                val trailingCurrencyOnlyLines = prelimKept.filter { (idx, text) ->
                    idx > anchorIdx &&
                        !explicitMainOfferLineRegex.containsMatchIn(text) &&
                        standaloneCurrencyOnlyLineRegex.matches(text)
                }
                if (hasFareBeforeAnchor && trailingCurrencyOnlyLines.size >= 2) {
                    val dropIndices = trailingCurrencyOnlyLines.map { it.first }.toHashSet()
                    return prelimKept.filterNot { it.first in dropIndices }.map { it.second }
                }
            }
        }

        return prelimKept.map { it.second }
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
        var prevWasMetricLine = false
        var justCapturedOriginFromMetric = false

        for (line in lines) {
            val originMatch = explicitOriginRegex.matchEntire(line)
            if (originMatch != null) {
                explicitOrigin = originMatch.groupValues[1].trim()
                prevWasMetricLine = false
                justCapturedOriginFromMetric = false
                continue
            }
            val destMatch = explicitDestRegex.matchEntire(line)
            if (destMatch != null) {
                explicitDest = destMatch.groupValues[1].trim()
                prevWasMetricLine = false
                justCapturedOriginFromMetric = false
                continue
            }

            if (currencyRegex.containsMatchIn(line)) {
                prevWasMetricLine = false
                justCapturedOriginFromMetric = false
                continue
            }
            // Skip pure distance/time lines like "1,4 km (4 min) até embarque"
            val isPureMetricLine = (distanceRegex.containsMatchIn(line) || combinedDurationRegex.containsMatchIn(line)) &&
                !streetPrefixRegex.containsMatchIn(line) &&
                !line.contains(" - ")
            if (isPureMetricLine) {
                prevWasMetricLine = true
                justCapturedOriginFromMetric = false
                continue
            }
            // Skip pure rating lines like "4,92" or "★ 4.95"
            if (line.matches(Regex("""^[★⭐]?\s*\d[.,]\d{1,2}(\s*\(\d+\))?$"""))) {
                continue
            }
            // Neutral UI badges like "Dinheiro" or "UberX" between a km line and the address must NOT wipe prevWasMetricLine
            if (uiNoiseRegex.matches(line)) {
                continue
            }
            if (navNoiseRegex.containsMatchIn(line) ||
                walletOrSummaryNoiseRegex.containsMatchIn(line) ||
                promoBannerNoiseRegex.containsMatchIn(line) ||
                inDriveCounterOfferHeaderRegex.containsMatchIn(line) ||
                activeTripOrNavigationNoiseRegex.containsMatchIn(line) ||
                idleMapNoiseRegex.containsMatchIn(line) ||
                completedOrSummaryNoiseRegex.containsMatchIn(line)
            ) {
                prevWasMetricLine = false
                justCapturedOriginFromMetric = false
                continue
            }
            // "x2,0" é o multiplicador de tarifa dinâmica da 99, e "Área de
            // risco" é o selo de segurança do cartão — nenhum dos dois é
            // endereço (o "x2,0" ainda seria lido como endereço por causa
            // da vírgula).
            if (line.matches(Regex("""(?i)^\s*x\s*\d{1,2}[.,]\d{0,2}\s*$""")) ||
                line.contains("área de risco", ignoreCase = true)
            ) {
                prevWasMetricLine = false
                justCapturedOriginFromMetric = false
                continue
            }
            // "4,94 · 367 corridas · Perfil Premium" é a nota do passageiro
            // com o total de corridas — a vírgula decimal não faz dela um
            // endereço.
            if (line.matches(Regex("""(?i)^\s*\d[.,]\d{1,2}\b.*\bcorridas\b.*$"""))) {
                prevWasMetricLine = false
                justCapturedOriginFromMetric = false
                continue
            }

            val hasLetters = line.any { it.isLetter() }
            val isActionOnlyLine = explicitOfferTriggerRegex.matches(line)
            val isStackedDestCandidate = justCapturedOriginFromMetric &&
                addressCandidates.size == 1 &&
                hasLetters &&
                !isActionOnlyLine &&
                !line.matches(Regex("""^[\d\s.,:%+-]+$"""))
            val hasStreetNumberSuffix = line.matches(Regex(""".*[A-Za-zÀ-ÿ]{3,}.*\s+\d{1,5}$"""))
            val looksLikeAddress = streetPrefixRegex.containsMatchIn(line) ||
                line.contains(",") ||
                line.contains(" - ") ||
                hasStreetNumberSuffix ||
                (prevWasMetricLine && hasLetters && !isActionOnlyLine) ||
                isStackedDestCandidate
            if (looksLikeAddress && hasLetters && line.length in 4..120) {
                val capturedViaMetric = prevWasMetricLine && addressCandidates.isEmpty()
                addressCandidates.add(line)
                prevWasMetricLine = false
                justCapturedOriginFromMetric = capturedViaMetric
            } else {
                prevWasMetricLine = false
                justCapturedOriginFromMetric = false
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
        if (ride.isFareUncertain || ride.hasIncompleteData) {
            return ride.copy(
                totalKm = effectiveKm,
                totalMinutes = effectiveMinutes,
                rsPerKm = 0.0,
                rsPerHour = 0.0,
                rsPerMin = 0.0,
                estimatedCost = 0.0,
                netProfit = 0.0,
                netRsPerKm = 0.0,
                netRsPerHour = 0.0,
                verdict = RideVerdict.ATENCAO
            )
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

    private fun parseDistanceMatch(match: MatchResult): Double? {
        val rawNum = parsePtNumber(match.groupValues[1]) ?: return null
        val unit = match.groupValues[2].lowercase()
        val km = if (unit.startsWith("m")) rawNum / 1000.0 else rawNum
        return if (km in 0.05..999.0) km else null
    }

    private fun parseDurationMatch(match: MatchResult): Int? {
        val hoursStr = match.groupValues[1]
        val minsOnlyStr = match.groupValues[5]
        val total = if (hoursStr.isNotEmpty()) {
            val hours = hoursStr.toIntOrNull() ?: 0
            val mins = match.groupValues[3].ifEmpty { match.groupValues[4] }.toIntOrNull() ?: 0
            hours * 60 + mins
        } else {
            minsOnlyStr.toIntOrNull() ?: 0
        }
        return if (total in 1..600) total else null
    }

    private data class LegPair(val minutes: Int, val km: Double)

    // Emparelha (minutos, km) de linhas vizinhas: o rótulo do mapa do
    // inDrive tem "38 min" numa linha e "12,4 km" na seguinte, e o cartão
    // da Uber tem "7 minutos (3.0 km)" na mesma linha. Linhas sem vizinho
    // com a outra medida (ex.: "3 min." do passageiro) não formam par e
    // são ignoradas aqui.
    private fun extractAdjacentLegs(lines: List<String>): List<LegPair> {
        val perLine = lines.map { line ->
            val dur = combinedDurationRegex.find(line)?.let { parseDurationMatch(it) }
            val dist = distanceRegex.find(line)?.let { parseDistanceMatch(it) }
            dur to dist
        }
        val legs = mutableListOf<LegPair>()
        val usedDur = BooleanArray(lines.size)
        val usedDist = BooleanArray(lines.size)
        for (i in lines.indices) {
            val (dur, dist) = perLine[i]
            if (dur != null && dist != null) {
                legs.add(LegPair(dur, dist))
                usedDur[i] = true
                usedDist[i] = true
            }
        }
        for (i in lines.indices) {
            if (i + 1 >= lines.size) continue
            val (durA, distA) = perLine[i]
            val (durB, distB) = perLine[i + 1]
            if (durA != null && distB != null && !usedDur[i] && !usedDist[i + 1]) {
                legs.add(LegPair(durA, distB))
                usedDur[i] = true
                usedDist[i + 1] = true
            } else if (distA != null && durB != null && !usedDist[i] && !usedDur[i + 1]) {
                legs.add(LegPair(durB, distA))
                usedDist[i] = true
                usedDur[i + 1] = true
            }
        }
        return legs
    }

    // inDrive: o "~X km" do cartão ("R$ 1,9/km ~1,9 km") é a distância até
    // o passageiro. Com os 2 pares do mapa, devolve (embarque, viagem).
    // Sem "~", sem 2 pares, ou sem par com a distância do "~", não mexe
    // em nada (mantém a ordem da lista).
    private fun resolveInDriveLegsByAnchor(
        distanceLines: List<String>
    ): Pair<LegPair, LegPair>? {
        val anchorKm = Regex(
            """~\s*(\d{1,4}(?:[.,]\d{1,2})?)\s*(km|m|metros?)""",
            RegexOption.IGNORE_CASE
        ).find(distanceLines.joinToString("\n"))?.let { m ->
            val raw = parsePtNumber(m.groupValues[1]) ?: return null
            if (m.groupValues[2].lowercase().startsWith("m")) raw / 1000.0 else raw
        } ?: return null
        val legs = extractAdjacentLegs(distanceLines)
        if (legs.size != 2) return null
        val pickup = legs.firstOrNull { abs(it.km - anchorKm) <= 0.05 } ?: return null
        val trip = legs.firstOrNull { it != pickup } ?: return null
        return pickup to trip
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0

    // A oferta exclusiva da Uber traz primeiro uma linha-resumo com o TOTAL
    // ("31 min • 12.5 km") e só depois os trechos de embarque e viagem
    // ("4 min • 1.1 km" e "27 minutos • 11.4 km"). O total é, por definição,
    // maior que cada trecho e (quase) igual à soma dos dois. Quando isso
    // acontece, o primeiro valor é o resumo e sai da lista — os dois
    // seguintes passam a ser embarque e viagem, na ordem certa. Com menos
    // de 3 valores não há resumo para tirar e nada muda.
    private fun dropSummaryPair(values: List<Double>, tolerance: Double): List<Double> {
        if (values.size < 3) return values
        val first = values[0]
        val sumNextTwo = values[1] + values[2]
        return if (first > values[1] && first > values[2] && abs(first - sumNextTwo) <= tolerance) {
            values.drop(1)
        } else {
            values
        }
    }

    private fun dropSummaryPair(values: List<Int>, tolerance: Int): List<Int> {
        if (values.size < 3) return values
        val first = values[0]
        val sumNextTwo = values[1] + values[2]
        return if (first > values[1] && first > values[2] && abs(first - sumNextTwo) <= tolerance) {
            values.drop(1)
        } else {
            values
        }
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

    fun buildDiagnosticText(
        diagnostic: OfferDiagnosticRecord?,
        fallbackRide: ParsedRide?
    ): String? {
        val resolvedRaw = diagnostic?.rawText?.takeIf { it.isNotBlank() }
            ?: fallbackRide?.rawText?.takeIf { it.isNotBlank() }
            ?: return null
        val ride = diagnostic?.parsedRide ?: fallbackRide
        val appName = diagnostic?.platform?.displayName ?: ride?.platform?.displayName ?: "Desconhecido"
        val sourceLabel = diagnostic?.source?.label ?: ride?.source?.label ?: "Desconhecida"
        val pkg = diagnostic?.packageName?.takeIf { it.isNotBlank() } ?: "N/A"
        val timeText = timeFormat.format(Date(diagnostic?.timestampMillis ?: ride?.timestampMillis ?: System.currentTimeMillis()))

        return buildString {
            appendLine("=== DIAGNÓSTICO GIRO LEITOR ===")
            appendLine("Data/Hora: $timeText")
            appendLine("Aplicativo: $appName (pacote: $pkg)")
            appendLine("Origem da leitura: $sourceLabel")
            if (ride != null) {
                val statusFlags = buildList {
                    if (ride.isFareUncertain) add("VALOR INCERTO")
                    if (ride.hasIncompleteData) add("DADOS INCOMPLETOS")
                    if (isEmpty()) add("COMPLETO (${ride.verdict.label})")
                }.joinToString(" | ")
                appendLine("Status leitura: $statusFlags")
                appendLine()
                appendLine("--- O QUE FOI CALCULADO ---")
                if (ride.isFareUncertain) {
                    appendLine("Valor: VALOR INCERTO (não calculado)")
                } else {
                    appendLine("Valor oferta: ${formatBrl(ride.fareBrl)} | Bônus: ${formatBrl(ride.bonusBrl)} | Total: ${formatBrl(ride.totalFare)}")
                }
                appendLine("Km embarque: ${formatDecimal(ride.pickupKm, 2)} km")
                appendLine("Km viagem: ${formatDecimal(ride.tripKm, 2)} km")
                appendLine("Km total considerado: ${formatDecimal(ride.totalKm, 2)} km")
                appendLine("Minutos embarque: ${ride.pickupMinutes} min")
                appendLine("Minutos viagem: ${ride.tripMinutes} min")
                appendLine("Minutos totais: ${ride.totalMinutes} min")
                if (ride.hasIncompleteData) {
                    appendLine("R$/km: — (dados incompletos — aguardando o outro trecho)")
                    appendLine("R$/hora: — (dados incompletos — aguardando o outro trecho)")
                } else if (!ride.isFareUncertain) {
                    appendLine("R$/km: ${formatBrl(ride.rsPerKm)}/km")
                    appendLine("R$/hora: ${formatBrl(ride.rsPerHour)}/h")
                    appendLine("Líquido: ${formatBrl(ride.netProfit)} (-${formatBrl(ride.estimatedCost)} desp)")
                }
                if (ride.originAddress.isNotBlank()) appendLine("Origem detectada: ${ride.originAddress}")
                if (ride.destinationAddress.isNotBlank()) appendLine("Destino detectado: ${ride.destinationAddress}")
            } else {
                appendLine("Status leitura: NÃO CALCULADO (faltou valor ou distância clara)")
            }
            appendLine()
            appendLine("--- TEXTO CRU LIDO DA TELA (NA ORDEM) ---")
            append(resolvedRaw)
        }
    }

    fun toShareSummary(ride: ParsedRide): String {
        return buildString {
            val decisionSuffix = if (ride.decisionStatus != RideDecisionStatus.PENDING) {
                " • ${ride.decisionStatus.label}"
            } else {
                ""
            }
            appendLine("Giro Leitor • ${ride.platform.displayName} [${ride.verdict.label}$decisionSuffix]")
            if (ride.isFareUncertain) {
                appendLine("Valor: Valor incerto (cálculo bloqueado)")
            } else if (ride.hasIncompleteData) {
                appendLine("Valor: ${formatBrl(ride.totalFare)} (aguardando o outro trecho)")
            } else {
                appendLine("Valor: ${formatBrl(ride.totalFare)} | Líq: ${formatBrl(ride.netProfit)}")
                appendLine("Ganho/km: ${formatBrl(ride.rsPerKm)}/km")
                appendLine("Ganho/hora: ${formatBrl(ride.rsPerHour)}/h (${formatBrl(ride.rsPerMin)}/min)")
            }
            if (ride.hasIncompleteData) {
                appendLine("Aviso: Dados incompletos (somente 1 trecho km/tempo — aguardando o outro trecho)")
            }
            if (ride.completedAutomatically) {
                appendLine("Concluída automaticamente pela tela de avaliação — toque para corrigir se estiver errado")
            }
            if (ride.finalFareUnconfirmed) {
                appendLine("Valor final não confirmado — confira o valor da corrida")
            }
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
        // Região do GPS no momento do aceite tem prioridade (Rodada 6);
        // sem ela, cai para o bairro do endereço da oferta.
        val regionName = RideAnalytics.resolveRegionName(ride)

        return JSONObject().apply {
            put("idUnico", buildStableRideId(ride))
            put("situacao", ride.decisionStatus.exportSituacao)
            // Receita só é confirmada quando a corrida está CONCLUÍDA com
            // valor maior que zero E o valor final foi confirmado: corrida
            // concluída sozinha pela tela de avaliação (sem "Você ganhou"
            // na tela) mantém o valor da oferta com
            // finalFareUnconfirmed = true, e a receita fica NÃO confirmada
            // até o motorista confirmar o valor na mão.
            put("receitaConfirmada", isCompleted && ride.totalFare > 0.0 && !ride.finalFareUnconfirmed)
            put("concluidaAutomaticamente", ride.completedAutomatically)
            put("valorFinalNaoConfirmado", ride.finalFareUnconfirmed)
            put("dataHora", isoLocalFormat.format(Date(ride.timestampMillis)))
            put("dataHoraIso", formatLocalIsoWithOffset(ride.timestampMillis))
            put("app", ride.platform.displayName)
            put("valorBruto", round2(ride.totalFare))
            put("kmTotal", round2(ride.totalKm))
            put("minutosTotal", ride.totalMinutes)
            put("regiao", regionName)
            // Coordenadas do aceite (só quando o GPS entregou alguma):
            // o GIRO pode usar para a região quando o nome não veio.
            if (ride.hasGpsLocation) {
                put("latitude", round2(ride.latitude))
                put("longitude", round2(ride.longitude))
            }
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
            put("dadosIncompletos", ride.hasIncompleteData)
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
