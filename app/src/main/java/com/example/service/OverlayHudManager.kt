package com.example.service

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.RotaLucroApp
import com.example.domain.DriverTargets
import com.example.domain.OfferCooldown
import com.example.domain.OverlayPosition
import com.example.domain.ParsedRide
import com.example.domain.RatingStatus
import com.example.domain.RideAnalytics
import com.example.domain.RideDecisionStatus
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import com.example.domain.RideShareFormatter
import com.example.domain.RideVerdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

object OverlayHudManager {

    private data class OverlaySlot(
        val platform: RidePlatform,
        val ride: ParsedRide,
        val signature: String,
        val view: View,
        val bestOfferBadge: TextView,
        val params: WindowManager.LayoutParams,
        val autoDismissRunnable: Runnable,
        val createdAt: Long
    )

    private const val MAX_SIMULTANEOUS_CARDS = 2

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var windowManager: WindowManager? = null
    private val activeSlots = linkedMapOf<RidePlatform, OverlaySlot>()
    // Oferta dispensada (toque no card ou sumiu sozinha): guarda a
    // assinatura E a hora. A dispensa dura 2 minutos — depois disso a
    // mesma oferta pode voltar, porque aí é uma nova ocorrência (a corrida
    // foi oferecida de novo), não a leitura velha se repetindo.
    private val dismissedSignaturesByPlatform = ConcurrentHashMap<RidePlatform, Pair<String, Long>>()

    private var floatingBtnView: TextView? = null
    private var floatingBtnParams: WindowManager.LayoutParams? = null
    private var floatingBtnX: Int? = null
    private var floatingBtnY: Int? = null
    private var floatingPillExpanded: Boolean = false
    private var floatingReadingActive: Boolean = false
    private var floatingShiftPaused: Boolean = false
    private var floatingTodayAcceptedGross: Double = 0.0
    private var floatingDailyGoalBrl: Double = 250.0
    private var floatingShowDailyGoal: Boolean = true

    // Botões "Aceitei" (Rodada 6, plano B): dois botõezinhos flutuantes,
    // um por app (Uber e 99), na borda inferior — longe do card da oferta,
    // que fica à esquerda em paisagem. Um toque marca a corrida como
    // aceita, sem abrir tela nem pedir confirmação. A posição é arrastável
    // (só nesta sessão): se tapar algum botão da Uber/99, arraste para
    // outro canto. A faixa some quando o turno pausa.
    private var acceptStripView: View? = null
    private var acceptStripParams: WindowManager.LayoutParams? = null
    private var acceptStripX: Int? = null
    private var acceptStripY: Int? = null

    fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun buildRideSignature(ride: ParsedRide): String {
        val fareRounded = (ride.totalFare * 100.0).roundToInt() / 100.0
        val kmRounded = (ride.totalKm * 10.0).roundToInt() / 10.0
        // Valor + km definem a oferta. Os minutos não entram: eles variam
        // sozinhos na tela (contagem do embarque) e não fazem da mesma
        // oferta uma oferta nova.
        return "${ride.platform.name}|$fareRounded|$kmRounded"
    }

    fun shouldSkipForDismissedOffer(signature: String): Boolean {
        if (signature.isEmpty()) return false
        val now = System.currentTimeMillis()
        return dismissedSignaturesByPlatform.values.any { (dismissed, atMillis) ->
            dismissed == signature && now - atMillis < OfferCooldown.SAME_OFFER_RESHOW_MILLIS
        }
    }

    fun shouldSkipForDismissedOffer(platform: RidePlatform, signature: String): Boolean {
        if (signature.isEmpty()) return true
        val dismissed = dismissedSignaturesByPlatform[platform] ?: return false
        if (dismissed.first != signature) return false
        // Dispensada há mais de 2 min: é nova ocorrência, pode voltar.
        if (System.currentTimeMillis() - dismissed.second >= OfferCooldown.SAME_OFFER_RESHOW_MILLIS) {
            dismissedSignaturesByPlatform.remove(platform)
            return false
        }
        return true
    }

    fun showRide(
        context: Context,
        ride: ParsedRide,
        targets: DriverTargets = DriverTargets(),
        forceShow: Boolean = false,
        autoDismissMillis: Long = 25000L
    ) {
        if (!canDrawOverlays(context)) return
        val signature = buildRideSignature(ride)
        if (!forceShow && shouldSkipForDismissedOffer(ride.platform, signature)) return

        if (forceShow) {
            dismissedSignaturesByPlatform.remove(ride.platform)
        } else {
            // A genuinely new offer arrived on this platform; clear prior dismissed signature
            val prevDismissed = dismissedSignaturesByPlatform[ride.platform]
            if (prevDismissed != null && prevDismissed.first != signature) {
                dismissedSignaturesByPlatform.remove(ride.platform)
            }
        }

        val appContext = context.applicationContext
        mainHandler.post {
            if (!forceShow && activeSlots[ride.platform]?.signature == signature) {
                return@post
            }
            val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            windowManager = wm

            // Replace existing card for the same platform only; keep other platform visible for split-screen!
            removeSlotImmediate(ride.platform, markDismissed = false)

            // Cap simultaneous cards at 2 so split-screen comparisons stay clean
            while (activeSlots.size >= MAX_SIMULTANEOUS_CARDS) {
                val oldestKey = activeSlots.keys.firstOrNull() ?: break
                removeSlotImmediate(oldestKey, markDismissed = false)
                // O card despejado some: a notificação dele some junto,
                // senão a barra fica com oferta que já não está na tela.
                RideNotificationHelper.cancelRideAlertNotification(appContext, oldestKey)
            }

            val scale = targets.overlayScale.coerceIn(0.75f, 1.35f)
            val existingOtherSlot = activeSlots.values.firstOrNull()
            val params = createLayoutParams(appContext, scale, targets, existingOtherSlot)

            val (card, bestOfferBadge) = buildRideOverlayCard(appContext, ride, targets, wm, params)
            val dismissTask = Runnable { hidePlatform(ride.platform, markDismissed = true) }

            try {
                wm.addView(card, params)
                activeSlots[ride.platform] = OverlaySlot(
                    platform = ride.platform,
                    ride = ride,
                    signature = signature,
                    view = card,
                    bestOfferBadge = bestOfferBadge,
                    params = params,
                    autoDismissRunnable = dismissTask,
                    createdAt = System.currentTimeMillis()
                )
                refreshBestOfferBadges()
                syncFloatingBubbleVisibilityForCards()
                mainHandler.postDelayed(dismissTask, autoDismissMillis)
            } catch (_: Exception) {
                if (forceShow) {
                    Toast.makeText(
                        appContext,
                        "Card bloqueado pelo sistema. No Xiaomi/Poco ative 'Exibir pop-ups em 2º plano' em Info do App.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun hidePlatform(platform: RidePlatform, markDismissed: Boolean = true) {
        mainHandler.post {
            removeSlotImmediate(platform, markDismissed = markDismissed)
            refreshBestOfferBadges()
        }
    }

    fun hide(markDismissed: Boolean = true) {
        mainHandler.post {
            val keys = activeSlots.keys.toList()
            keys.forEach { platform ->
                removeSlotImmediate(platform, markDismissed = markDismissed)
            }
        }
    }

    fun syncFloatingButtonFromState(
        context: Context,
        isReadingActive: Boolean,
        targets: DriverTargets? = null,
        todayAcceptedGross: Double? = null
    ) {
        val repo = (context.applicationContext as? RotaLucroApp)?.rideRepository
        val resolvedTargets = targets ?: repo?.cachedTargets
        val paused = resolvedTargets?.isShiftPaused == true
        val showGoal = resolvedTargets?.showDailyGoalBar ?: floatingShowDailyGoal
        val goalBrl = resolvedTargets?.dailyEarningsGoalBrl ?: floatingDailyGoalBrl
        val earnedToday = todayAcceptedGross ?: repo?.cachedTodayAcceptedGross ?: floatingTodayAcceptedGross
        val shouldShow = (resolvedTargets?.showFloatingButton ?: true) && canDrawOverlays(context)
        if (!shouldShow) {
            hideFloatingButton()
            hideAcceptButtons()
            return
        }
        showFloatingButton(
            context = context,
            isReadingActive = isReadingActive,
            isShiftPaused = paused,
            showDailyGoal = showGoal,
            dailyGoalBrl = goalBrl,
            todayAcceptedGross = earnedToday
        )
        // Botões "Aceitei" (Rodada 6): só durante o turno ativo. Diferente
        // da bolha, eles NÃO somem quando o card da oferta aparece — é
        // justamente com a oferta na tela que ele precisa tocar "Aceitei".
        syncAcceptButtons(context, isReadingActive = isReadingActive, isShiftPaused = paused)
    }

    /**
     * Mostra ou esconde a faixa "Aceitei Uber / Aceitei 99" conforme o
     * turno: visível só com leitura ativa e turno rodando (não pausado).
     */
    fun syncAcceptButtons(context: Context, isReadingActive: Boolean, isShiftPaused: Boolean) {
        if (!canDrawOverlays(context) || !isReadingActive || isShiftPaused) {
            hideAcceptButtons()
            return
        }
        showAcceptButtons(context)
    }

    fun showAcceptButtons(context: Context) {
        if (!canDrawOverlays(context)) return
        val appContext = context.applicationContext
        mainHandler.post {
            val wm = (windowManager ?: appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                ?: return@post
            windowManager = wm
            val existing = acceptStripView
            val existingParams = acceptStripParams
            if (existing != null && existing.isAttachedToWindow && existingParams != null) {
                return@post
            } else if (existing != null) {
                acceptStripView = null
                acceptStripParams = null
                try {
                    wm.removeViewImmediate(existing)
                } catch (_: Exception) {
                }
            }

            val strip = buildAcceptStrip(appContext, wm)
            val screenWidth = appContext.resources.displayMetrics.widthPixels
            val screenHeight = appContext.resources.displayMetrics.heightPixels
            strip.measure(
                View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(screenHeight, View.MeasureSpec.AT_MOST)
            )
            val stripW = strip.measuredWidth.coerceAtLeast(dp(appContext, 150))
            val stripH = strip.measuredHeight.coerceAtLeast(dp(appContext, 40))
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                // Canto inferior direito por padrão: longe do card da
                // oferta (esquerda em paisagem) e do botão da bolha.
                x = (acceptStripX ?: (screenWidth - stripW - dp(appContext, 12)).coerceAtLeast(dp(appContext, 8)))
                    .coerceIn(0, (screenWidth - stripW).coerceAtLeast(0))
                y = (acceptStripY ?: (screenHeight - stripH - dp(appContext, 16)).coerceAtLeast(dp(appContext, 28)))
                    .coerceIn(dp(appContext, 28), (screenHeight - stripH).coerceAtLeast(dp(appContext, 28)))
            }
            try {
                acceptStripView = strip
                acceptStripParams = params
                wm.addView(strip, params)
            } catch (_: Exception) {
                acceptStripView = null
                acceptStripParams = null
            }
        }
    }

    fun hideAcceptButtons() {
        mainHandler.post {
            val view = acceptStripView ?: return@post
            acceptStripView = null
            acceptStripParams = null
            val wm = windowManager
            if (wm != null) {
                try {
                    wm.removeViewImmediate(view)
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Faixa com os dois botões "Aceitei Uber" e "Aceitei 99".
     * Toque simples marca a corrida (sem abrir tela); arrastar move a
     * faixa — mesmo padrão de toque da bolha flutuante.
     */
    private fun buildAcceptStrip(context: Context, wm: WindowManager): LinearLayout {
        val strip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4))
            background = GradientDrawable().apply {
                setColor(Color.argb(235, 15, 23, 42))
                cornerRadius = dp(context, 20).toFloat()
                setStroke(dp(context, 1), Color.rgb(71, 85, 105))
            }
            elevation = dp(context, 6).toFloat()
        }

        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        // Estado do arrastar, compartilhado pelos dois botões: arrastar
        // qualquer um dos dois move a faixa inteira.
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        fun dragTouchListener(onTap: () -> Unit): View.OnTouchListener {
            return View.OnTouchListener { v, event ->
                val params = acceptStripParams ?: return@OnTouchListener false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - initialTouchX
                        val dy = event.rawY - initialTouchY
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            moved = true
                            val curWidth = strip.width.coerceAtLeast(dp(context, 150))
                            val curHeight = strip.height.coerceAtLeast(dp(context, 40))
                            val maxX = (context.resources.displayMetrics.widthPixels - curWidth).coerceAtLeast(0)
                            val maxY = (context.resources.displayMetrics.heightPixels - curHeight).coerceAtLeast(dp(context, 24))
                            params.x = (initialX + dx.roundToInt()).coerceIn(0, maxX)
                            params.y = (initialY + dy.roundToInt()).coerceIn(dp(context, 24), maxY)
                            acceptStripX = params.x
                            acceptStripY = params.y
                            try {
                                wm.updateViewLayout(strip, params)
                            } catch (_: Exception) {
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            v.performClick()
                            onTap()
                        }
                        true
                    }
                    else -> false
                }
            }
        }

        fun acceptChip(platform: RidePlatform, label: String, accentHex: Int): TextView {
            return TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(accentHex)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8))
                background = GradientDrawable().apply {
                    setColor(Color.argb(200, 30, 41, 59))
                    cornerRadius = dp(context, 16).toFloat()
                    setStroke(dp(context, 1), accentHex)
                }
                setOnTouchListener(dragTouchListener { onAcceptTapped(context, platform) })
            }
        }

        val uberChip = acceptChip(RidePlatform.UBER, "✓ Aceitei Uber", Color.parseColor("#00E676"))
        val nineNineChip = acceptChip(RidePlatform.NINE_NINE, "✓ Aceitei 99", Color.parseColor("#FFD600"))
        strip.addView(
            uberChip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(context, 4) }
        )
        strip.addView(
            nineNineChip,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(context, 4) }
        )
        return strip
    }

    /**
     * Toque no "Aceitei Uber" / "Aceitei 99": grava a região do GPS e
     * marca a corrida como aceita, sem abrir tela. O GPS é lido em
     * segundo plano (pode demorar um pouco) e, se não houver localização,
     * a corrida é registrada mesmo assim, sem região.
     */
    private fun onAcceptTapped(context: Context, platform: RidePlatform) {
        val appContext = context.applicationContext
        ioScope.launch {
            val repo = (appContext as? RotaLucroApp)?.rideRepository
            val region = AcceptLocation.lastKnownRegion(appContext)
            val accepted = repo?.markRideAcceptedManually(platform, region)
            val latestTargets = repo?.cachedTargets
            if (latestTargets != null) {
                val activeNow = !latestTargets.isShiftPaused && (
                    repo.isAccessibilityRunning.value ||
                        RideReaderAccessibilityService.isEnabledInSettings(appContext)
                    )
                syncFloatingButtonFromState(
                    context = appContext,
                    isReadingActive = activeNow,
                    targets = latestTargets,
                    todayAcceptedGross = repo.cachedTodayAcceptedGross
                )
            }
            mainHandler.post {
                val place = region?.name?.takeIf { it.isNotBlank() }
                val msg = if (accepted == null) {
                    "Não consegui registrar o aceite. Tenta de novo."
                } else if (place != null) {
                    "${platform.displayName} marcada como aceita • $place"
                } else {
                    "${platform.displayName} marcada como aceita!"
                }
                Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun showFloatingButton(
        context: Context,
        isReadingActive: Boolean,
        isShiftPaused: Boolean = false,
        showDailyGoal: Boolean = floatingShowDailyGoal,
        dailyGoalBrl: Double = floatingDailyGoalBrl,
        todayAcceptedGross: Double = floatingTodayAcceptedGross
    ) {
        if (!canDrawOverlays(context)) return
        val appContext = context.applicationContext
        mainHandler.post {
            floatingReadingActive = isReadingActive
            floatingShiftPaused = isShiftPaused
            floatingShowDailyGoal = showDailyGoal
            floatingDailyGoalBrl = dailyGoalBrl
            floatingTodayAcceptedGross = todayAcceptedGross
            val wm = (windowManager ?: appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
                ?: return@post
            windowManager = wm

            val existing = floatingBtnView
            val existingParams = floatingBtnParams
            if (existing != null && existing.isAttachedToWindow && existingParams != null) {
                applyFloatingButtonAppearance(appContext, wm, existing, existingParams)
                return@post
            } else if (existing != null) {
                floatingBtnView = null
                floatingBtnParams = null
                try {
                    wm.removeViewImmediate(existing)
                } catch (_: Exception) {
                }
            }

            val screenWidth = appContext.resources.displayMetrics.widthPixels
            val screenHeight = appContext.resources.displayMetrics.heightPixels
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val bubbleSizePx = dp(appContext, 40)
            val defaultStartX = (screenWidth - bubbleSizePx - dp(appContext, 12)).coerceAtLeast(dp(appContext, 8))
            val params = WindowManager.LayoutParams(
                bubbleSizePx,
                bubbleSizePx,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (floatingBtnX ?: defaultStartX).coerceIn(0, (screenWidth - bubbleSizePx).coerceAtLeast(0))
                y = (floatingBtnY ?: dp(appContext, 140)).coerceIn(dp(appContext, 28), (screenHeight - dp(appContext, 72)).coerceAtLeast(dp(appContext, 28)))
            }

            val pill = TextView(appContext).apply {
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                elevation = dp(appContext, 6).toFloat()
            }

            val touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop
            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f
            var moved = false
            var downAt = 0L

            pill.setOnTouchListener { v, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        moved = false
                        downAt = System.currentTimeMillis()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - initialTouchX
                        val dy = event.rawY - initialTouchY
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            moved = true
                            val curWidth = pill.width.coerceAtLeast(dp(appContext, 40))
                            val curHeight = pill.height.coerceAtLeast(dp(appContext, 40))
                            val maxX = (appContext.resources.displayMetrics.widthPixels - curWidth).coerceAtLeast(0)
                            val maxY = (appContext.resources.displayMetrics.heightPixels - curHeight).coerceAtLeast(dp(appContext, 24))
                            params.x = (initialX + dx.roundToInt()).coerceIn(0, maxX)
                            params.y = (initialY + dy.roundToInt()).coerceIn(dp(appContext, 24), maxY)
                            floatingBtnX = params.x
                            floatingBtnY = params.y
                            try {
                                wm.updateViewLayout(pill, params)
                            } catch (_: Exception) {
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            v.performClick()
                            val heldMs = System.currentTimeMillis() - downAt
                            if (heldMs >= 550L) {
                                val openIntent = Intent(appContext, com.example.MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                                runCatching { appContext.startActivity(openIntent) }
                            } else {
                                floatingPillExpanded = !floatingPillExpanded
                                applyFloatingButtonAppearance(appContext, wm, pill, params)
                            }
                        }
                        true
                    }
                    else -> false
                }
            }

            try {
                floatingBtnView = pill
                floatingBtnParams = params
                applyFloatingButtonAppearance(appContext, wm, pill, params, attached = false)
                wm.addView(pill, params)
                syncFloatingBubbleVisibilityForCards()
            } catch (_: Exception) {
                floatingBtnView = null
                floatingBtnParams = null
            }
        }
    }

    fun hideFloatingButton() {
        mainHandler.post {
            val view = floatingBtnView ?: return@post
            floatingBtnView = null
            floatingBtnParams = null
            val wm = windowManager
            if (wm != null) {
                try {
                    wm.removeViewImmediate(view)
                } catch (_: Exception) {
                }
            }
        }
    }

    fun buildFloatingBubbleText(
        isReadingActive: Boolean,
        isShiftPaused: Boolean,
        showDailyGoal: Boolean,
        dailyGoalBrl: Double,
        todayAcceptedGross: Double
    ): String {
        if (isShiftPaused) return "⏸"
        if (!showDailyGoal || dailyGoalBrl <= 0.0) {
            return if (isReadingActive) "●" else "!"
        }
        val pct = ((todayAcceptedGross.coerceAtLeast(0.0) / dailyGoalBrl) * 100.0)
            .roundToInt()
            .coerceIn(0, 999)
        return "$pct%"
    }

    fun buildFloatingPillText(
        isReadingActive: Boolean,
        isShiftPaused: Boolean,
        showDailyGoal: Boolean,
        dailyGoalBrl: Double,
        todayAcceptedGross: Double
    ): String {
        val statusPrefix = when {
            isShiftPaused -> "⏸ PAUSA"
            isReadingActive -> "● GIRO"
            else -> "● ATIVAR"
        }
        if (!showDailyGoal || dailyGoalBrl <= 0.0) return statusPrefix
        val remaining = (dailyGoalBrl - todayAcceptedGross).coerceAtLeast(0.0)
        val goalSuffix = if (remaining <= 0.0) {
            "Meta ✓"
        } else {
            val formatted = if ((remaining * 100.0).roundToInt() % 100 == 0) {
                "R$ ${remaining.roundToInt()}"
            } else {
                String.format(Locale("pt", "BR"), "R$ %.2f", remaining)
            }
            "Falta $formatted"
        }
        return "$statusPrefix • $goalSuffix"
    }

    private fun applyFloatingButtonAppearance(
        context: Context,
        wm: WindowManager,
        pill: TextView,
        params: WindowManager.LayoutParams,
        attached: Boolean = true
    ) {
        val goalHit = floatingShowDailyGoal && floatingDailyGoalBrl > 0.0 && floatingTodayAcceptedGross >= floatingDailyGoalBrl
        val accentHex = when {
            floatingShiftPaused -> Color.parseColor("#FFD600")
            goalHit -> Color.parseColor("#00E676")
            floatingReadingActive -> Color.parseColor("#00E676")
            else -> Color.parseColor("#FFD600")
        }

        val screenWidth = context.resources.displayMetrics.widthPixels
        val bubblePx = dp(context, 40)

        if (floatingPillExpanded) {
            val expandedText = buildFloatingPillText(
                isReadingActive = floatingReadingActive,
                isShiftPaused = floatingShiftPaused,
                showDailyGoal = floatingShowDailyGoal,
                dailyGoalBrl = floatingDailyGoalBrl,
                todayAcceptedGross = floatingTodayAcceptedGross
            )
            pill.text = expandedText
            pill.gravity = Gravity.CENTER_VERTICAL
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            pill.setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6))
            pill.measure(
                View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(bubblePx, View.MeasureSpec.EXACTLY)
            )
            val targetW = pill.measuredWidth.coerceAtLeast(dp(context, 110))
            params.width = WindowManager.LayoutParams.WRAP_CONTENT
            params.height = bubblePx
            val baseX = floatingBtnX ?: params.x
            params.x = baseX.coerceIn(0, (screenWidth - targetW).coerceAtLeast(0))
        } else {
            val bubbleText = buildFloatingBubbleText(
                isReadingActive = floatingReadingActive,
                isShiftPaused = floatingShiftPaused,
                showDailyGoal = floatingShowDailyGoal,
                dailyGoalBrl = floatingDailyGoalBrl,
                todayAcceptedGross = floatingTodayAcceptedGross
            )
            pill.text = bubbleText
            pill.gravity = Gravity.CENTER
            pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (bubbleText.length >= 4) 10f else 11.5f)
            pill.setPadding(0, 0, 0, 0)
            params.width = bubblePx
            params.height = bubblePx
            val savedX = floatingBtnX ?: (screenWidth - bubblePx - dp(context, 12)).coerceAtLeast(dp(context, 8))
            params.x = savedX.coerceIn(0, (screenWidth - bubblePx).coerceAtLeast(0))
        }

        pill.setTextColor(accentHex)
        pill.background = GradientDrawable().apply {
            setColor(Color.argb(235, 15, 23, 42))
            cornerRadius = dp(context, 999).toFloat()
            setStroke(dp(context, 2), accentHex)
        }
        pill.visibility = if (activeSlots.isEmpty()) View.VISIBLE else View.GONE

        if (attached && pill.isAttachedToWindow) {
            try {
                wm.updateViewLayout(pill, params)
            } catch (_: Exception) {
            }
        }
    }

    private fun syncFloatingBubbleVisibilityForCards() {
        val pill = floatingBtnView ?: return
        pill.visibility = if (activeSlots.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun refreshBestOfferBadges() {
        if (activeSlots.size < 2) {
            activeSlots.values.forEach { it.bestOfferBadge.visibility = View.GONE }
            return
        }
        val winner = RideAnalytics.pickBestOfferPlatform(activeSlots.values.map { it.ride })
        activeSlots.values.forEach { slot ->
            slot.bestOfferBadge.visibility = if (slot.platform == winner) View.VISIBLE else View.GONE
        }
    }

    private fun removeSlotImmediate(platform: RidePlatform, markDismissed: Boolean) {
        val slot = activeSlots.remove(platform) ?: return
        if (markDismissed && slot.signature.isNotEmpty()) {
            dismissedSignaturesByPlatform[platform] = slot.signature to System.currentTimeMillis()
            // O card sumiu (toque ou sozinho): a notificação dessa
            // plataforma some junto. Sem isso, a notificação velha ficava
            // na barra e o motorista achava que a oferta ainda estava lá.
            RideNotificationHelper.cancelRideAlertNotification(slot.view.context, platform)
        }
        mainHandler.removeCallbacks(slot.autoDismissRunnable)
        val wm = windowManager
        if (wm != null) {
            try {
                wm.removeViewImmediate(slot.view)
            } catch (_: Exception) {
            }
        }
        syncFloatingBubbleVisibilityForCards()
    }

    private fun createLayoutParams(
        context: Context,
        scale: Float,
        targets: DriverTargets,
        existingOtherSlot: OverlaySlot?
    ): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val screenWidth = context.resources.displayMetrics.widthPixels
        val screenHeight = context.resources.displayMetrics.heightPixels
        val baseWidth = dp(context, (285 * scale).roundToInt())
        val widthPx = baseWidth.coerceAtMost((screenWidth * 0.92f).roundToInt())
        val marginH = dp(context, 12)
        val marginV = dp(context, 48)
        val estCardHeight = dp(context, (185 * scale).roundToInt())

        var (startX, startY) = when (targets.overlayPosition) {
            OverlayPosition.TOP_LEFT -> marginH to marginV
            OverlayPosition.TOP_CENTER -> ((screenWidth - widthPx) / 2).coerceAtLeast(0) to marginV
            OverlayPosition.TOP_RIGHT -> (screenWidth - widthPx - marginH).coerceAtLeast(0) to marginV
            OverlayPosition.CENTER -> ((screenWidth - widthPx) / 2).coerceAtLeast(0) to ((screenHeight - estCardHeight) / 2).coerceAtLeast(marginV)
            OverlayPosition.BOTTOM_LEFT -> marginH to (screenHeight - estCardHeight - marginV).coerceAtLeast(marginV)
            OverlayPosition.BOTTOM_CENTER -> ((screenWidth - widthPx) / 2).coerceAtLeast(0) to (screenHeight - estCardHeight - marginV).coerceAtLeast(marginV)
            OverlayPosition.BOTTOM_RIGHT -> (screenWidth - widthPx - marginH).coerceAtLeast(0) to (screenHeight - estCardHeight - marginV).coerceAtLeast(marginV)
            OverlayPosition.CUSTOM -> targets.overlayCustomX.coerceIn(0, (screenWidth - widthPx).coerceAtLeast(0)) to
                targets.overlayCustomY.coerceIn(dp(context, 24), (screenHeight - dp(context, 100)).coerceAtLeast(dp(context, 24)))
        }

        // Tablet em paisagem (Rodada 5, 06/12/2026): a Uber mostra o mapa à
        // esquerda e o card da oferta à direita — um card no centro-cima
        // cobre o valor da oferta (nas fotos do Luciano, a bolha tapava o
        // "R$ 25,07" e o "R$ 41,01") e ainda atrapalha o OCR do valor. Em
        // tela bem mais larga que alta, o card novo começa à esquerda,
        // sobre o mapa, sem tapar a oferta. Só vale para a posição padrão
        // (TOP_CENTER): quem escolheu outra posição ou arrastou o card
        // (CUSTOM) não é mexido.
        if (targets.overlayPosition == OverlayPosition.TOP_CENTER &&
            screenWidth > (screenHeight * 1.15f).roundToInt()
        ) {
            startX = marginH
        }

        // If another platform card is already on screen (simultaneous split-screen rides),
        // place the 2nd card adjacent without overlapping the 1st card!
        if (existingOtherSlot != null) {
            val otherY = existingOtherSlot.params.y
            val otherHeight = existingOtherSlot.view.height.takeIf { it > 0 } ?: estCardHeight
            val gap = dp(context, 10)
            val candidateBelow = otherY + otherHeight + gap
            val candidateAbove = otherY - estCardHeight - gap

            startY = if (candidateBelow + estCardHeight <= screenHeight - dp(context, 24)) {
                candidateBelow
            } else if (candidateAbove >= dp(context, 24)) {
                candidateAbove
            } else {
                // Wide tablet fallback: offset horizontally beside the first card if vertical space is tight
                val altX = if (existingOtherSlot.params.x + widthPx + gap + widthPx <= screenWidth) {
                    existingOtherSlot.params.x + widthPx + gap
                } else {
                    (existingOtherSlot.params.x - widthPx - gap).coerceAtLeast(marginH)
                }
                startX = altX
                otherY
            }
        }

        return WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }
    }

    private fun buildRideOverlayCard(
        context: Context,
        ride: ParsedRide,
        targets: DriverTargets,
        wm: WindowManager,
        params: WindowManager.LayoutParams
    ): Pair<View, TextView> {
        val scale = targets.overlayScale.coerceIn(0.75f, 1.35f)
        val clampedAlpha = targets.overlayAlpha.coerceIn(0.20f, 1.0f)
        val alphaByte = (clampedAlpha * 255).roundToInt()

        val accentHex = when (ride.verdict) {
            RideVerdict.OTIMA, RideVerdict.BOA -> Color.parseColor("#00E676") // Verde
            RideVerdict.ATENCAO -> Color.parseColor("#FFD600") // Amarelo
            RideVerdict.RECUSAR -> Color.parseColor("#FF5252") // Vermelho
        }

        val (bgR, bgG, bgB) = when (ride.verdict) {
            RideVerdict.OTIMA, RideVerdict.BOA -> Triple(11, 46, 27)
            RideVerdict.ATENCAO -> Triple(51, 38, 0)
            RideVerdict.RECUSAR -> Triple(58, 14, 19)
        }

        val borderAlpha = ((clampedAlpha.coerceAtLeast(0.50f)) * 255).roundToInt()
        val borderColor = Color.argb(
            borderAlpha,
            Color.red(accentHex),
            Color.green(accentHex),
            Color.blue(accentHex)
        )

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val padH = dp(context, (14 * scale).roundToInt())
            val padV = dp(context, (11 * scale).roundToInt())
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(Color.argb(alphaByte, bgR, bgG, bgB))
                cornerRadius = dp(context, (16 * scale).roundToInt()).toFloat()
                setStroke(dp(context, 2), borderColor)
            }
            elevation = if (clampedAlpha >= 0.95f) dp(context, 8).toFloat() else 0f
        }

        // Tap anywhere on card to dismiss this platform's card; drag to reposition & remember spot
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        root.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        moved = true
                        params.x = initialX + dx.roundToInt()
                        params.y = initialY + dy.roundToInt()
                        try {
                            wm.updateViewLayout(root, params)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        v.performClick()
                        hidePlatform(ride.platform, markDismissed = true)
                    } else {
                        val savedX = params.x
                        val savedY = params.y
                        ioScope.launch {
                            (context.applicationContext as? RotaLucroApp)
                                ?.rideRepository
                                ?.saveCustomOverlayPosition(savedX, savedY)
                        }
                    }
                    true
                }
                else -> false
            }
        }

        val bestOfferBadge = TextView(context).apply {
            text = "★ MELHOR OFERTA NA TELA DIVIDIDA"
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#0B0F14"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f * scale)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(
                dp(context, (8 * scale).roundToInt()),
                dp(context, (3 * scale).roundToInt()),
                dp(context, (8 * scale).roundToInt()),
                dp(context, (3 * scale).roundToInt())
            )
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#38BDF8"))
                cornerRadius = dp(context, 8).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(context, (6 * scale).roundToInt())
            }
            visibility = View.GONE
        }
        root.addView(bestOfferBadge)

        if (targets.showOverlayPlatformFare) {
            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val titleView = TextView(context).apply {
                text = if (ride.isFareUncertain) {
                    "${ride.platform.displayName} • Valor incerto"
                } else {
                    "${ride.platform.displayName} • ${RideShareFormatter.formatBrl(ride.totalFare)}"
                }
                setTextColor(if (ride.isFareUncertain) Color.parseColor("#FFD600") else Color.parseColor("#F1F5F9"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f * scale)
                setTypeface(typeface, Typeface.BOLD)
                if (clampedAlpha < 0.75f) setShadowLayer(3f, 0f, 1f, Color.BLACK)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            topRow.addView(titleView)

            val rating = ride.passengerRating
            if (targets.showOverlayPassengerRating && rating != null) {
                val ratingStatus = RideOfferParser.evaluateRatingStatus(rating, targets)
                val ratingHex = when (ratingStatus) {
                    RatingStatus.GOOD -> Color.parseColor("#00E676")
                    RatingStatus.MEDIUM -> Color.parseColor("#FFD600")
                    RatingStatus.LOW -> Color.parseColor("#FF5252")
                    RatingStatus.UNKNOWN -> Color.parseColor("#CBD5E1")
                }
                val ratingBadge = TextView(context).apply {
                    text = "★ ${RideShareFormatter.formatDecimal(rating, 2)}"
                    setTextColor(ratingHex)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f * scale)
                    setTypeface(typeface, Typeface.BOLD)
                    setPadding(
                        dp(context, (7 * scale).roundToInt()),
                        dp(context, (3 * scale).roundToInt()),
                        dp(context, (7 * scale).roundToInt()),
                        dp(context, (3 * scale).roundToInt())
                    )
                    background = GradientDrawable().apply {
                        setColor(Color.argb(200, 15, 23, 42))
                        cornerRadius = dp(context, 10).toFloat()
                        setStroke(dp(context, 1), ratingHex)
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        marginEnd = dp(context, 6)
                    }
                }
                topRow.addView(ratingBadge)
            }

            if (!ride.isFareUncertain && !ride.hasIncompleteData) {
                val badgeView = TextView(context).apply {
                    text = ride.verdict.label
                    setTextColor(Color.parseColor("#0B0F14"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f * scale)
                    setTypeface(typeface, Typeface.BOLD)
                    setPadding(
                        dp(context, (8 * scale).roundToInt()),
                        dp(context, (3 * scale).roundToInt()),
                        dp(context, (8 * scale).roundToInt()),
                        dp(context, (3 * scale).roundToInt())
                    )
                    background = GradientDrawable().apply {
                        setColor(accentHex)
                        cornerRadius = dp(context, 10).toFloat()
                    }
                }
                topRow.addView(badgeView)
            }
            root.addView(topRow)
        } else if (targets.showOverlayPassengerRating && ride.passengerRating != null) {
            val rating = ride.passengerRating
            val ratingStatus = RideOfferParser.evaluateRatingStatus(rating, targets)
            val ratingHex = when (ratingStatus) {
                RatingStatus.GOOD -> Color.parseColor("#00E676")
                RatingStatus.MEDIUM -> Color.parseColor("#FFD600")
                RatingStatus.LOW -> Color.parseColor("#FF5252")
                RatingStatus.UNKNOWN -> Color.parseColor("#CBD5E1")
            }
            val ratingLine = TextView(context).apply {
                text = "Passageiro: ★ ${RideShareFormatter.formatDecimal(rating, 2)}"
                setTextColor(ratingHex)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f * scale)
                setTypeface(typeface, Typeface.BOLD)
                if (clampedAlpha < 0.75f) setShadowLayer(3f, 0f, 1f, Color.BLACK)
            }
            root.addView(ratingLine)
        }

        if (ride.isFareUncertain || ride.hasIncompleteData) {
            val warnView = TextView(context).apply {
                text = if (ride.isFareUncertain) {
                    "⚠ Valor incerto na tela — não calculado"
                } else {
                    "⚠ Dados incompletos — aguardando o outro trecho"
                }
                setTextColor(Color.parseColor("#FFD600"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f * scale)
                setTypeface(typeface, Typeface.BOLD)
                setPadding(0, dp(context, 3), 0, dp(context, 2))
                if (clampedAlpha < 0.75f) setShadowLayer(3f, 0f, 1f, Color.BLACK)
            }
            root.addView(warnView)
        }

        if (targets.showOverlayRsPerKm || targets.showOverlayRsPerHour) {
            val metricsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(context, (7 * scale).roundToInt()), 0, dp(context, (4 * scale).roundToInt()))
            }

            if (targets.showOverlayRsPerKm) {
                metricsRow.addView(
                    buildMetricColumn(
                        context = context,
                        label = "GANHO / KM",
                        value = when {
                            ride.isFareUncertain -> "Valor incerto"
                            ride.hasIncompleteData -> "—"
                            else -> "${RideShareFormatter.formatBrl(ride.rsPerKm)}/km"
                        },
                        valueColor = accentHex,
                        scale = scale
                    ),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
            }

            if (targets.showOverlayRsPerHour) {
                metricsRow.addView(
                    buildMetricColumn(
                        context = context,
                        label = "GANHO / HORA",
                        value = if (ride.isFareUncertain || ride.hasIncompleteData) "—" else "${RideShareFormatter.formatBrl(ride.rsPerHour)}/h",
                        valueColor = accentHex,
                        scale = scale
                    ),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                )
            }

            root.addView(metricsRow)
        }

        val detailsParts = buildList {
            if (targets.showOverlayDistanceTime) {
                val incSuffix = if (ride.hasIncompleteData) " (incompleto)" else ""
                add("${RideShareFormatter.formatDecimal(ride.totalKm, 1)} km • ${ride.totalMinutes} min$incSuffix")
            }
            if (targets.showOverlayNetProfit && !ride.isFareUncertain && !ride.hasIncompleteData) {
                add("Líq: ${RideShareFormatter.formatBrl(ride.netProfit)} (-${RideShareFormatter.formatBrl(ride.estimatedCost)} desp)")
            }
        }
        if (detailsParts.isNotEmpty()) {
            val detailsView = TextView(context).apply {
                text = detailsParts.joinToString(" • ")
                setTextColor(Color.parseColor("#E2E8F0"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f * scale)
                if (clampedAlpha < 0.75f) setShadowLayer(3f, 0f, 1f, Color.BLACK)
            }
            root.addView(detailsView)
        }

        if (targets.showOverlayActions) {
            val actionsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(context, (8 * scale).roundToInt()), 0, 0)
            }

            val acceptBtn = buildChipButton(
                context = context,
                label = "Aceita ✓",
                scale = scale,
                bgAlpha = clampedAlpha,
                textColor = Color.parseColor("#00E676"),
                borderColor = Color.parseColor("#00E676")
            ) {
                ioScope.launch {
                    val repo = (context.applicationContext as? RotaLucroApp)?.rideRepository
                    if (repo != null) {
                        if (ride.id > 0L) {
                            repo.updateRideDecision(ride.id, RideDecisionStatus.ACCEPTED)
                        } else {
                            repo.recordRide(ride.copy(decisionStatus = RideDecisionStatus.ACCEPTED))
                        }
                        val updatedEarned = repo.cachedTodayAcceptedGross
                        val latestTargets = repo.cachedTargets
                        val remaining = (latestTargets.dailyEarningsGoalBrl - updatedEarned).coerceAtLeast(0.0)
                        val activeNow = !latestTargets.isShiftPaused && (
                            repo.isAccessibilityRunning.value ||
                                RideReaderAccessibilityService.isEnabledInSettings(context)
                            )
                        syncFloatingButtonFromState(
                            context = context,
                            isReadingActive = activeNow,
                            targets = latestTargets,
                            todayAcceptedGross = updatedEarned
                        )
                        mainHandler.post {
                            val msg = if (latestTargets.showDailyGoalBar && remaining <= 0.0) {
                                "Aceita! Meta do dia batida!"
                            } else if (latestTargets.showDailyGoalBar) {
                                "Aceita! Faltam ${RideShareFormatter.formatBrl(remaining)} da meta"
                            } else {
                                "Corrida marcada como Aceita!"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                hidePlatform(ride.platform, markDismissed = true)
            }

            val copyBtn = buildChipButton(context, "JSON", scale, clampedAlpha) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Giro Leitor JSON", RideShareFormatter.toJson(ride)))
                Toast.makeText(context, "JSON copiado para seu app HTML!", Toast.LENGTH_SHORT).show()
                hidePlatform(ride.platform, markDismissed = true)
            }

            val shareBtn = buildChipButton(context, "Enviar", scale, clampedAlpha) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, RideShareFormatter.toShareSummary(ride))
                }
                val chooser = Intent.createChooser(shareIntent, "Compartilhar leitura").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                hidePlatform(ride.platform, markDismissed = true)
            }

            actionsRow.addView(
                acceptBtn,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f).apply {
                    marginEnd = dp(context, 4)
                }
            )
            actionsRow.addView(
                copyBtn,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f).apply {
                    marginStart = dp(context, 2)
                    marginEnd = dp(context, 2)
                }
            )
            actionsRow.addView(
                shareBtn,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f).apply {
                    marginStart = dp(context, 4)
                }
            )
            root.addView(actionsRow)
        }

        val hintView = TextView(context).apply {
            text = "Arraste para mover • Toque para fechar"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f * scale)
            setPadding(0, dp(context, 4), 0, 0)
            if (clampedAlpha < 0.75f) setShadowLayer(3f, 0f, 1f, Color.BLACK)
        }
        root.addView(hintView)

        return root to bestOfferBadge
    }

    private fun buildMetricColumn(
        context: Context,
        label: String,
        value: String,
        valueColor: Int,
        scale: Float
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = label
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f * scale)
                setTypeface(typeface, Typeface.BOLD)
                setShadowLayer(3f, 0f, 1f, Color.BLACK)
            })
            addView(TextView(context).apply {
                text = value
                setTextColor(valueColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f * scale)
                setTypeface(typeface, Typeface.BOLD)
                setShadowLayer(4f, 0f, 1f, Color.BLACK)
            })
        }
    }

    private fun buildChipButton(
        context: Context,
        label: String,
        scale: Float,
        bgAlpha: Float,
        textColor: Int = Color.parseColor("#F1F5F9"),
        borderColor: Int = Color.rgb(71, 85, 105),
        onClick: () -> Unit
    ): TextView {
        val chipAlpha = (bgAlpha.coerceIn(0.35f, 1.0f) * 255).roundToInt()
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f * scale)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(context, 6), dp(context, 6), dp(context, 6), dp(context, 6))
            background = GradientDrawable().apply {
                setColor(Color.argb(chipAlpha, 30, 41, 59))
                cornerRadius = dp(context, 10).toFloat()
                setStroke(
                    dp(context, 1),
                    Color.argb(chipAlpha, Color.red(borderColor), Color.green(borderColor), Color.blue(borderColor))
                )
            }
            setOnClickListener { onClick() }
        }
    }

    private fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density).roundToInt()
    }
}
