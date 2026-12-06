package com.example.domain

/**
 * Antirrepetição das leituras (Rodada 5, 06/12/2026).
 *
 * O problema: o card e a notificação disparavam sem parar. O serviço de
 * acessibilidade escaneia a tela a cada mudança de conteúdo — e a tela da
 * Uber muda o tempo todo (o mapa se move, o tempo estimado muda) — então a
 * mesma oferta era lida de novo e de novo. O Luciano tocava no card para
 * dispensar e ele voltava; a notificação enchia a barra sem parar.
 *
 * A regra agora é a mesma dos outros apps de alerta e do "Notification
 * Cooldown" do Android 15/16: só avisa quando o conteúdo muda, e com um
 * intervalo mínimo entre um aviso e outro. Em resumo:
 *
 * 1. Oferta realmente nova (valor ou km diferentes) aparece na hora —
 *    o card da corrida passa rápido, não dá para esperar.
 * 2. Oferta igual à última mostrada não volta: no máximo uma vez a cada
 *    2 minutos (é o tempo de uma oferta expirar e a mesma corrida ser
 *    oferecida de novo — aí vale mostrar outra vez).
 * 3. Mesmo sendo oferta diferente, não aparece outro card da mesma
 *    plataforma antes de 5 segundos do anterior: isso segura o "pisca"
 *    do card quando o texto da tela varia um pouquinho entre uma leitura
 *    e outra, sem esconder oferta de verdade (oferta fica na tela 15 s
 *    ou mais, e a revarredura a cada 2 s lê de novo depois do intervalo).
 *
 * A identidade da oferta é valor + km (a assinatura de
 * [com.example.service.OverlayHudManager.buildRideSignature]): os minutos
 * não entram porque eles variam sozinhos na tela (contagem do embarque)
 * e não fazem da mesma oferta uma oferta nova.
 *
 * Só o caminho automático (acessibilidade) passa por aqui. Leitura manual
 * (foto/print) não tem cooldown: o motorista pediu para ler.
 */
class OfferCooldown(
    private val minIntervalBetweenCardsMillis: Long = MIN_INTERVAL_BETWEEN_CARDS_MILLIS,
    private val sameOfferReshowMillis: Long = SAME_OFFER_RESHOW_MILLIS,
) {
    companion object {
        /**
         * Intervalo mínimo entre dois cards da mesma plataforma, mesmo com
         * conteúdo diferente: 5 segundos. Segura o pisca do card quando o
         * texto varia entre leituras, sem atrasar oferta de verdade.
         */
        const val MIN_INTERVAL_BETWEEN_CARDS_MILLIS = 5_000L

        /**
         * A mesma oferta (mesmo valor e km) só pode voltar depois de
         * 2 minutos. Antes disso é a leitura velha se repetindo.
         */
        const val SAME_OFFER_RESHOW_MILLIS = 120_000L
    }

    private data class Shown(val signature: String, val atMillis: Long)

    private val lastShownByPlatform =
        java.util.concurrent.ConcurrentHashMap<RidePlatform, Shown>()

    /**
     * Pode mostrar (e notificar) esta oferta agora? Não muda nada — só
     * pergunta. Quem mostra chama [recordShown] depois.
     */
    fun shouldShow(platform: RidePlatform, signature: String, nowMillis: Long): Boolean {
        if (signature.isEmpty()) return true
        val last = lastShownByPlatform[platform] ?: return true
        if (last.signature == signature) {
            // Mesma oferta de antes: só depois de 2 minutos (nova
            // ocorrência). Antes disso é repetição da leitura velha.
            return nowMillis - last.atMillis >= sameOfferReshowMillis
        }
        // Oferta diferente, mas o card anterior acabou de aparecer:
        // espera 5 s para não piscar o card a cada variação do texto.
        return nowMillis - last.atMillis >= minIntervalBetweenCardsMillis
    }

    /** Marca que esta oferta foi mostrada agora (card e/ou notificação). */
    fun recordShown(platform: RidePlatform, signature: String, nowMillis: Long) {
        lastShownByPlatform[platform] = Shown(signature, nowMillis)
    }
}
