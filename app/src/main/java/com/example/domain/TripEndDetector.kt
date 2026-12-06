package com.example.domain

/**
 * Detecção automática de fim de corrida a partir das telas da Uber, 99 e
 * inDrive — sem depender só da confirmação manual do motorista.
 *
 * Por que isso existe: ver a oferta não prova que a corrida aconteceu (o
 * motorista ou o passageiro podem cancelar depois do aceite). Por isso a
 * oferta sozinha NUNCA marca uma corrida como concluída. Só estas telas
 * de fim de viagem marcam:
 *
 * 1. Tela de avaliação do passageiro (gatilho principal): aparece quando
 *    a viagem termina e o app pede para avaliar o passageiro de 1 a 5
 *    estrelas.
 *    - Uber: "Assim que o passageiro chega ao destino e a viagem se
 *      encerra, o motorista pode avaliá-lo de 1 a 5 estrelas"
 *      (uber.com/br/pt/blog/veja-como-funciona-e-para-que-serve-a-avaliacao-da-uber/).
 *      Textos da tela: "Como foi a viagem com [nome]?", "Avalie [nome]",
 *      estrelas, "Enviar avaliação".
 *    - 99: "ao final de cada corrida você avalie o passageiro"
 *      (motoristas.99app.com). Textos: "Avalie o passageiro",
 *      "Como foi a viagem?", estrelas de 1 a 5, "Enviar".
 *    - inDrive: "No final da corrida, tanto motoristas parceiros quanto
 *      passageiros podem deixar uma avaliação... de 1 estrela a 5
 *      estrelas" (indrive.com/pt-br/safety/passengers). Textos:
 *      "Avaliar corrida", estrelas, "Enviar".
 * 2. Tela de resumo da corrida (gatilho secundário, traz o valor final):
 *    - Uber e 99 mostram "Detalhes da corrida" com "Você ganhou R$ X"
 *      no topo e o detalhamento em "Seus ganhos" / "Pago pelo passageiro"
 *      (prints reais de motoristas no Facebook/Instagram, ex.: 99
 *      "Você ganhou R$ 261,46", Uber "Você ganhou R$ 76,62").
 *    - O valor final só substitui o valor da oferta quando é plausível
 *      (entre 40% e 130% do valor ofertado): o "Você ganhou" é o líquido
 *      do motorista, normalmente um pouco menor que a oferta. Fora dessa
 *      faixa, mantém o valor da oferta e marca [finalFareUnconfirmed].
 * 3. Tela de cancelamento: "Viagem cancelada", "Corrida cancelada",
 *    "O passageiro cancelou a viagem" — marca a corrida aceita como
 *    RECUSADA, nunca como concluída.
 *
 * Regras de segurança (nunca quebradas):
 * - A tela de oferta sozinha nunca conclui nada.
 * - Só a corrida ACEITA mais recente da mesma plataforma (aceita há no
 *   máximo 8 horas) é marcada. Sem corrida aceita correspondente, o
 *   detector não faz nada (só registra no diagnóstico).
 * - Corrida marcada RECUSADA pelo usuário nunca é concluída
 *   automaticamente. A escolha manual sempre vence a automática.
 * - A tela de avaliação não traz valor: nesse caso a corrida é marcada
 *   CONCLUÍDA com o valor da oferta e [finalFareUnconfirmed] = true, para
 *   o usuário confirmar o valor na mão.
 *
 * Limitação conhecida: os textos acima são os atuais (dez/2026). Se a
 * Uber ou a 99 mudarem o texto ou o layout dessas telas, o detector pode
 * parar de disparar — nesse caso ele simplesmente não marca nada (nunca
 * inventa uma conclusão). O teste no aparelho de verdade precisa
 * confirmar cada texto com um print da tela real.
 */
enum class TripEndEventKind {
    RATING_SCREEN,
    TRIP_SUMMARY,
    CANCELLATION
}

data class TripEndEvent(
    val kind: TripEndEventKind,
    val platform: RidePlatform,
    val finalFareBrl: Double?,
    val passengerName: String?,
    val rawText: String
)

object TripEndDetector {

    /** Uma corrida aceita há mais de 8 horas não é mais a corrida atual. */
    const val MAX_ACCEPTED_AGE_MILLIS: Long = 8 * 60 * 60 * 1000L

    /**
     * Faixa plausível do valor final ("Você ganhou") em relação ao valor da
     * oferta. O líquido costuma ficar abaixo da oferta (taxa do app), mas
     * nunca some nem dobra: fora de 40%–130%, o número não é confiável e o
     * valor da oferta é mantido com [ParsedRide.finalFareUnconfirmed].
     */
    const val MIN_FARE_RATIO: Double = 0.4
    const val MAX_FARE_RATIO: Double = 1.3

    private val cancellationRegex = Regex(
        """(viagem|corrida|entrega)\s+(foi\s+)?cancelad[ao]|passageiro\s+cancelou|usu[áa]rio\s+cancelou|cancelamento\s+da\s+(viagem|corrida)|cancelad[ao]\s+pelo\s+passageiro""",
        RegexOption.IGNORE_CASE
    )

    private val rateVerbRegex = Regex(
        """\b(avalie|avaliar|como\s+foi|avalia[çc][ãa]o)\b""",
        RegexOption.IGNORE_CASE
    )

    private val tripContextRegex = Regex(
        """\b(viagem|corrida|passageiro|usu[áa]rio|motorista)\b""",
        RegexOption.IGNORE_CASE
    )

    private val starsOrSubmitRegex = Regex(
        """estrela|★|⭐|enviar\s+avalia[çc][ãa]o|como\s+foi""",
        RegexOption.IGNORE_CASE
    )

    /** Textos que só existem na tela de oferta — se aparecem, não é fim de viagem. */
    private val offerOnlyRegex = Regex(
        """aceitar\s+por\s+r\$|nova\s+corrida|radar\s+de\s+viagens|toque\s+para\s+aceitar|deslize\s+para\s+aceitar|ofere[çc]a\s+sua\s+tarifa""",
        RegexOption.IGNORE_CASE
    )

    private val earnedFareRegex = Regex(
        """voc[êe]\s+ganhou\s*(?:\+)?\s*r\$\s*(\d{1,4}(?:[.,]\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private val tripDetailsAnchorRegex = Regex(
        """detalhes\s+da\s+(corrida|viagem)|resumo\s+da\s+viagem""",
        RegexOption.IGNORE_CASE
    )

    private val paidByPassengerRegex = Regex(
        """pago\s+pelo\s+passageiro""",
        RegexOption.IGNORE_CASE
    )

    private val passengerNameRegex = Regex(
        """como\s+foi\s+(?:a\s+)?viagem\s+com\s+([A-ZÀ-Ú][a-zà-ú]+)|avalie\s+([A-ZÀ-Ú][a-zà-ú]+)""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Analisa o texto lido da tela e devolve o evento de fim de viagem, ou
     * null quando a tela não é nenhuma das telas de fim de viagem
     * (oferta, mapa, navegação, histórico etc.).
     */
    fun detect(rawText: String, packageName: String?): TripEndEvent? {
        val cleaned = rawText.trim()
        if (cleaned.length < 8) return null
        val lower = cleaned.lowercase()
        val platform = RidePlatform.fromPackageOrText(packageName, cleaned)
        if (platform == RidePlatform.GENERIC) return null
        // Tela de oferta nunca é fim de viagem, mesmo que contenha a palavra
        // "avaliar" (ex.: nota do passageiro na oferta).
        if (offerOnlyRegex.containsMatchIn(lower)) return null

        if (cancellationRegex.containsMatchIn(lower)) {
            return TripEndEvent(
                kind = TripEndEventKind.CANCELLATION,
                platform = platform,
                finalFareBrl = null,
                passengerName = null,
                rawText = cleaned
            )
        }

        if (isRatingScreen(lower)) {
            return TripEndEvent(
                kind = TripEndEventKind.RATING_SCREEN,
                platform = platform,
                finalFareBrl = null,
                passengerName = extractPassengerName(cleaned),
                rawText = cleaned
            )
        }

        val summaryFare = extractEarnedFare(cleaned)
        if (summaryFare != null && isTripSummaryScreen(lower)) {
            return TripEndEvent(
                kind = TripEndEventKind.TRIP_SUMMARY,
                platform = platform,
                finalFareBrl = summaryFare,
                passengerName = extractPassengerName(cleaned),
                rawText = cleaned
            )
        }
        return null
    }

    private fun isRatingScreen(lower: String): Boolean {
        return rateVerbRegex.containsMatchIn(lower) &&
            tripContextRegex.containsMatchIn(lower) &&
            starsOrSubmitRegex.containsMatchIn(lower)
    }

    /**
     * A tela de resumo precisa do valor "Você ganhou" MAIS um dos
     * identificadores da tela de detalhes da viagem. Só "Seus ganhos"
     * não basta: a lista de ganhos/histórico também mostra esse texto e
     * abrir um resumo antigo não pode concluir a corrida atual.
     */
    private fun isTripSummaryScreen(lower: String): Boolean {
        if (tripDetailsAnchorRegex.containsMatchIn(lower)) return true
        return lower.contains("seus ganhos") && paidByPassengerRegex.containsMatchIn(lower)
    }

    private fun extractEarnedFare(text: String): Double? {
        val match = earnedFareRegex.find(text) ?: return null
        val value = parseBrNumber(match.groupValues[1]) ?: return null
        return value.takeIf { it > 0.0 && it <= 5000.0 }
    }

    private fun extractPassengerName(text: String): String? {
        val match = passengerNameRegex.find(text) ?: return null
        val name = match.groupValues[1].ifBlank { match.groupValues[2] }.trim()
        return name.takeIf { it.length in 2..30 }
    }

    /** Mesmo "número brasileiro" do parser de ofertas: vírgula decimal, ponto de milhar. */
    private fun parseBrNumber(raw: String): Double? {
        val cleaned = raw.trim()
        val normalized = when {
            cleaned.contains(',') -> cleaned.replace(".", "").replace(',', '.')
            else -> cleaned
        }
        return normalized.toDoubleOrNull()
    }

    /**
     * Encontra a corrida que acabou de terminar: a ACEITA mais recente da
     * mesma plataforma, aceita há no máximo 8 horas. Qualquer outro estado
     * (vista, recusada, já concluída) nunca é tocado — a escolha manual
     * sempre vence a automática.
     */
    fun findMatchingAcceptedRide(
        event: TripEndEvent,
        rides: List<ParsedRide>,
        nowMillis: Long
    ): ParsedRide? = findMatchingAcceptedRide(event.platform, rides, nowMillis)

    fun findMatchingAcceptedRide(
        platform: RidePlatform,
        rides: List<ParsedRide>,
        nowMillis: Long
    ): ParsedRide? {
        return rides
            .filter { ride ->
                ride.decisionStatus == RideDecisionStatus.ACCEPTED &&
                    ride.platform == platform &&
                    ride.timestampMillis <= nowMillis &&
                    (nowMillis - ride.timestampMillis) <= MAX_ACCEPTED_AGE_MILLIS
            }
            .maxByOrNull { it.timestampMillis }
    }

    /**
     * Decide o valor final da corrida: (valor a usar, valor confirmado?).
     * Sem valor final na tela, mantém o valor da oferta sem confirmar.
     * Com valor final plausível (40%–130% da oferta), usa o valor final.
     * Fora da faixa, mantém a oferta e deixa sem confirmar — o número
     * pode ser de outra tela ou de um reajuste estranho.
     */
    fun resolveFinalFare(offerFareBrl: Double, summaryFareBrl: Double?): Pair<Double, Boolean> {
        if (summaryFareBrl == null || summaryFareBrl <= 0.0) {
            return offerFareBrl to false
        }
        val ratio = summaryFareBrl / offerFareBrl.coerceAtLeast(0.01)
        return if (ratio in MIN_FARE_RATIO..MAX_FARE_RATIO) {
            summaryFareBrl to true
        } else {
            offerFareBrl to false
        }
    }
}
