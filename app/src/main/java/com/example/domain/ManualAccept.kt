package com.example.domain

/**
 * Aceite manual pelo botão "Aceitei" (Rodada 6, 06/12/2026) — plano B para
 * quando a leitura de tela falha (ex.: tela dividida no Tab A9).
 *
 * O Luciano dirige com Uber e 99 tocando ao mesmo tempo e já sabe, olhando
 * a oferta, se ela vale a pena — o cálculo na bolha não é o principal para
 * ele. O que ele precisa é registrar QUAL corrida ele aceitou: quando
 * aceita uma corrida na Uber ou na 99, ele toca no botãozinho "Aceitei
 * Uber" ou "Aceitei 99" e o app marca aquela corrida como aceita. Com a
 * corrida marcada, a detecção de fim de viagem (tela de avaliação) pode
 * concluí-la depois, e a região do aceite (GPS) alimenta os dados de
 * melhor região no GIRO.
 *
 * Regras (puro Kotlin, sem Android — tudo testável aqui):
 * 1. Se a oferta mais recente daquela plataforma foi lida há no máximo 10
 *    minutos e ainda está só "visualizada", ela é a corrida que ele acabou
 *    de aceitar: marca ela como ACEITA. Oferta mais velha que isso pode ser
 *    de outra corrida — não marca.
 * 2. Se já existe uma corrida ACEITA daquela plataforma há no máximo 10
 *    minutos e não há oferta nova na tela, o toque é um segundo toque no
 *    mesmo botão (ou na mesma corrida): não cria outro registro.
 * 3. Sem oferta lida e sem corrida aceita recente, cria um registro
 *    mínimo: só plataforma + hora (+ região do GPS, se houver). NUNCA
 *    inventa valor, km ou tempo — o registro mínimo nasce com tudo zerado
 *    e marcado como dados incompletos, então não entra nas médias de
 *    R$/km e R$/h e não soma como faturamento até o valor ser confirmado.
 * 4. Uber e 99 são independentes: o aceite de uma nunca toca na outra.
 */
object ManualAccept {

    /** Uma oferta lida há mais de 10 minutos não é mais a corrida atual. */
    const val MAX_RECENT_MILLIS: Long = 10 * 60 * 1000L

    sealed interface Resolution {
        /** Marcar a oferta lida como ACEITA (registro já existe). */
        data class MarkExisting(val ride: ParsedRide) : Resolution

        /** Segundo toque na mesma corrida aceita: não criar outro registro. */
        data class AlreadyAccepted(val ride: ParsedRide) : Resolution

        /** Criar um registro mínimo (só plataforma + hora + região). */
        data object CreateMinimal : Resolution
    }

    /**
     * Região onde a corrida foi aceita, vinda do GPS no momento do toque.
     * Nome é o bairro/cidade do Geocoder (pode vir vazio quando o Geocoder
     * não resolve); latitude/longitude ficam guardadas mesmo sem nome.
     */
    data class AcceptRegion(
        val name: String = "",
        val latitude: Double = 0.0,
        val longitude: Double = 0.0
    )

    fun resolve(
        platform: RidePlatform,
        rides: List<ParsedRide>,
        nowMillis: Long
    ): Resolution {
        val platformRides = rides.filter {
            it.platform == platform && it.timestampMillis <= nowMillis
        }

        // 1. Oferta lida há pouco e ainda só visualizada: é a corrida
        // que ele acabou de aceitar na tela do app.
        val freshPending = platformRides
            .filter {
                it.decisionStatus == RideDecisionStatus.PENDING &&
                    (nowMillis - it.timestampMillis) <= MAX_RECENT_MILLIS
            }
            .maxByOrNull { it.timestampMillis }
        if (freshPending != null) return Resolution.MarkExisting(freshPending)

        // 2. Corrida aceita há pouco e nenhuma oferta nova na tela: o
        // toque é o segundo toque no mesmo botão / mesma corrida.
        val freshAccepted = platformRides
            .filter {
                it.decisionStatus == RideDecisionStatus.ACCEPTED &&
                    (nowMillis - it.timestampMillis) <= MAX_RECENT_MILLIS
            }
            .maxByOrNull { it.timestampMillis }
        if (freshAccepted != null) return Resolution.AlreadyAccepted(freshAccepted)

        // 3. Nada recente: registro mínimo.
        return Resolution.CreateMinimal
    }

    /**
     * Registro mínimo de corrida aceita: só plataforma + hora (+ região).
     * Valor, km e tempo ficam zerados e [ParsedRide.hasIncompleteData] fica
     * true — nada é inventado e as médias do app ignoram esse registro.
     */
    fun buildMinimalRide(
        platform: RidePlatform,
        region: AcceptRegion?,
        nowMillis: Long
    ): ParsedRide {
        return ParsedRide(
            rawText = "Aceite manual no botão — sem leitura da oferta",
            platform = platform,
            fareBrl = 0.0,
            tripKm = 0.0,
            tripMinutes = 0,
            totalKm = 0.0,
            totalMinutes = 0,
            rsPerKm = 0.0,
            rsPerHour = 0.0,
            rsPerMin = 0.0,
            estimatedCost = 0.0,
            netProfit = 0.0,
            netRsPerKm = 0.0,
            netRsPerHour = 0.0,
            verdict = RideVerdict.ATENCAO,
            source = ReadSource.MANUAL_ACCEPT,
            decisionStatus = RideDecisionStatus.ACCEPTED,
            hasIncompleteData = true,
            regionName = region?.name.orEmpty(),
            latitude = region?.latitude ?: 0.0,
            longitude = region?.longitude ?: 0.0,
            timestampMillis = nowMillis
        )
    }
}
