package com.example.service

import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.WindowManager
import com.example.RotaLucroApp
import com.example.domain.ReadSource
import com.example.domain.RideOfferParser
import com.example.domain.RidePlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class ScreenCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var scanLoopJob: Job? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var lastFrameHash: Long = 0L
    private var lastOcrAt: Long = 0L
    @Volatile
    private var lastRecognizedPanels: List<String> = emptyList()
    private val lastAnalyzedByPlatform = ConcurrentHashMap<RidePlatform, Pair<String, Long>>()

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopSelfCleanly()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelfCleanly()
                return START_NOT_STICKY
            }
            ACTION_SCAN_NOW -> {
                if (imageReader == null || mediaProjection == null) {
                    startForegroundWithType()
                    showMainToast("Compartilhe a tela novamente para ler.")
                    stopSelfCleanly()
                    return START_NOT_STICKY
                }
                serviceScope.launch { captureAndAnalyzeFrame(force = true) }
                return START_STICKY
            }
            ACTION_START -> {
                startForegroundWithType()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_DATA)
                }
                if (resultCode == Activity.RESULT_OK && data != null) {
                    setupProjection(resultCode, data)
                } else {
                    stopSelfCleanly()
                }
            }
        }
        return START_STICKY
    }

    private fun startForegroundWithType() {
        val notification = RideNotificationHelper.buildCaptureNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                RideNotificationHelper.NOTIFICATION_ID_CAPTURE,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(RideNotificationHelper.NOTIFICATION_ID_CAPTURE, notification)
        }
    }

    private fun setupProjection(resultCode: Int, data: Intent) {
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        val projection = mgr?.getMediaProjection(resultCode, data)
        if (projection == null) {
            stopSelfCleanly()
            return
        }

        releaseProjectionResources()
        mediaProjection = projection
        projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))

        // Sharp OCR scaling while staying light on 4GB RAM devices (only converts to Bitmap on changed frames)
        val (width, height, densityDpi) = getCaptureMetrics()
        val aspect = height.toFloat() / width.coerceAtLeast(1).toFloat()
        val scaledWidth = (width * 2 / 3).coerceIn(600, 900)
        val scaledHeight = kotlin.math.round(scaledWidth * aspect).toInt().coerceAtLeast(360)

        val reader = ImageReader.newInstance(scaledWidth, scaledHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        virtualDisplay = projection.createVirtualDisplay(
            "GiroLeitorScreenShare",
            scaledWidth,
            scaledHeight,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            null
        )

        val app = application as? RotaLucroApp
        app?.rideRepository?.setScreenShareRunning(true)
        val paused = app?.rideRepository?.cachedTargets?.isShiftPaused == true
        OverlayHudManager.syncFloatingButtonFromState(
            context = this,
            isReadingActive = !paused,
            isScreenShareRunning = true,
            targets = app?.rideRepository?.cachedTargets,
            todayAcceptedGross = app?.rideRepository?.cachedTodayAcceptedGross
        )

        scanLoopJob?.cancel()
        scanLoopJob = serviceScope.launch {
            app?.rideRepository?.refreshTodayAcceptedGross()
            val refreshedTargets = app?.rideRepository?.getCurrentTargets()
            OverlayHudManager.syncFloatingButtonFromState(
                context = this@ScreenCaptureService,
                isReadingActive = refreshedTargets?.isShiftPaused != true,
                isScreenShareRunning = true,
                targets = refreshedTargets,
                todayAcceptedGross = app?.rideRepository?.cachedTodayAcceptedGross
            )
            while (isActive) {
                captureAndAnalyzeFrame(force = false)
                delay(750L)
            }
        }
    }

    private suspend fun captureAndAnalyzeFrame(force: Boolean) {
        val app = application as? RotaLucroApp
        if (!force && app?.rideRepository?.cachedTargets?.isShiftPaused == true) {
            return
        }
        val reader = imageReader ?: return
        val image = try {
            reader.acquireLatestImage()
        } catch (_: Exception) {
            null
        }

        if (image == null) {
            if (force) {
                val cachedPanels = lastRecognizedPanels
                if (cachedPanels.isNotEmpty()) {
                    processOcrPanels(cachedPanels, force = true, now = System.currentTimeMillis())
                } else {
                    showMainToast("Aguardando tela mudar para ler...")
                }
            }
            return
        }

        val now = System.currentTimeMillis()
        var preHash = 0L
        var frameChanged = true

        val bitmap: Bitmap? = try {
            val plane = image.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            preHash = computeQuickBufferHash(buffer, image.width, image.height, pixelStride, rowStride)
            frameChanged = preHash != lastFrameHash
            if (!force && !frameChanged && (now - lastOcrAt) < 12_000L) {
                return
            }
            buffer.rewind()
            val rowPadding = rowStride - pixelStride * image.width
            val rawBitmap = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            rawBitmap.copyPixelsFromBuffer(buffer)
            if (rowPadding == 0) {
                rawBitmap
            } else {
                Bitmap.createBitmap(rawBitmap, 0, 0, image.width, image.height).also {
                    rawBitmap.recycle()
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            image.close()
        }

        if (bitmap == null) return

        try {
            lastFrameHash = preHash
            lastOcrAt = now

            // Split-screen spatial clustering keeps left/right or top/bottom apps strictly isolated
            val panels = OcrHelper.recognizeBitmapPanels(bitmap)
            if (panels.isEmpty()) {
                if (force) showMainToast("Nenhum texto reconhecido na tela.")
                return
            }
            lastRecognizedPanels = panels
            processOcrPanels(panels, force = force, now = now)
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun processOcrPanels(panels: List<String>, force: Boolean, now: Long) {
        val app = application as? RotaLucroApp ?: return
        val targets = app.rideRepository.getCurrentTargets()
        val parsedRides = mutableListOf<com.example.domain.ParsedRide>()

        for (panelText in panels) {
            if (panelText.length < 8) continue
            val detectedPlatform = RidePlatform.fromPackageOrText(null, panelText)
            val hasMoneyCue = panelText.contains("R$", ignoreCase = true) ||
                panelText.contains("BRL", ignoreCase = true) ||
                Regex("""\b\d{1,3},\d{2}\b""").containsMatchIn(panelText)
            val hasRouteOrAction = panelText.contains("km", ignoreCase = true) ||
                panelText.contains("min", ignoreCase = true) ||
                panelText.contains("aceitar", ignoreCase = true) ||
                panelText.contains("ofere", ignoreCase = true)
            if ((detectedPlatform != RidePlatform.GENERIC || targets.readAllApps) && hasMoneyCue && hasRouteOrAction) {
                app.rideRepository.recordRawOfferDiagnostic(
                    com.example.domain.OfferDiagnosticRecord(
                        timestampMillis = now,
                        packageName = "ocr_screen_share",
                        source = ReadSource.SCREEN_SHARE,
                        platform = detectedPlatform,
                        rawText = panelText.trim().take(4000),
                        parsedRide = null
                    )
                )
            }
            val parsed = RideOfferParser.parse(
                rawText = panelText,
                targets = targets,
                source = ReadSource.SCREEN_SHARE
            ) ?: continue
            parsedRides.add(parsed)
        }

        // If portrait split-screen heuristic separated top fare from bottom km/min on a single full-screen phone app,
        // retry the combined full screen only when zero independent panels parsed cleanly.
        if (panels.size > 1 && parsedRides.isEmpty()) {
            val combinedText = panels.joinToString("\n").trim()
            if (combinedText.length >= 8) {
                val detectedPlatform = RidePlatform.fromPackageOrText(null, combinedText)
                if ((detectedPlatform != RidePlatform.GENERIC || targets.readAllApps) &&
                    (combinedText.contains("R$", ignoreCase = true) || combinedText.contains("km", ignoreCase = true))
                ) {
                    app.rideRepository.recordRawOfferDiagnostic(
                        com.example.domain.OfferDiagnosticRecord(
                            timestampMillis = now,
                            packageName = "ocr_screen_share",
                            source = ReadSource.SCREEN_SHARE,
                            platform = detectedPlatform,
                            rawText = combinedText.take(4000),
                            parsedRide = null
                        )
                    )
                }
                val combinedParsed = RideOfferParser.parse(
                    rawText = combinedText,
                    targets = targets,
                    source = ReadSource.SCREEN_SHARE
                )
                if (combinedParsed != null && parsedRides.none { it.platform == combinedParsed.platform }) {
                    parsedRides.add(combinedParsed)
                }
            }
        }

        for (parsed in parsedRides) {
            val signature = OverlayHudManager.buildRideSignature(parsed)
            if (!force && OverlayHudManager.shouldSkipForDismissedOffer(parsed.platform, signature)) {
                continue
            }

            val prev = lastAnalyzedByPlatform[parsed.platform]
            if (!force && prev != null && prev.first == signature && (now - prev.second) < 90_000L) {
                continue
            }
            if (!force && !OverlayHudManager.tryClaimOfferIfFresh(parsed.platform, signature, now)) {
                continue
            }
            lastAnalyzedByPlatform[parsed.platform] = signature to now

            val saved = app.rideRepository.recordRide(parsed, packageName = "ocr_screen_share")
            if (targets.autoOverlayEnabled && OverlayHudManager.canDrawOverlays(this)) {
                OverlayHudManager.showRide(
                    context = this,
                    ride = saved,
                    targets = targets,
                    forceShow = force
                )
            }
            RideNotificationHelper.showRideAlertNotification(this, saved)
        }

        if (force && parsedRides.isEmpty()) {
            showMainToast("Nenhuma oferta de corrida (Uber/99/inDrive com R$ e km) na tela.")
        }
    }

    private fun showMainToast(message: String) {
        Handler(Looper.getMainLooper()).post {
            android.widget.Toast.makeText(applicationContext, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Zero-allocation 24-point grid fingerprint computed directly on the ImageReader ByteBuffer
     * so unchanged frames avoid both Bitmap allocation and ML Kit OCR on 4GB RAM devices.
     */
    private fun computeQuickBufferHash(
        buffer: java.nio.ByteBuffer,
        width: Int,
        height: Int,
        pixelStride: Int,
        rowStride: Int
    ): Long {
        if (width <= 0 || height <= 0 || pixelStride <= 0 || rowStride <= 0) return 0L
        val limit = buffer.limit()
        var hash = 1125899906842597L
        for (gx in 1..6) {
            val x = (width * gx / 7).coerceIn(0, width - 1)
            for (gy in 1..4) {
                val y = (height * gy / 5).coerceIn(0, height - 1)
                val offset = y * rowStride + x * pixelStride
                if (offset + 2 < limit) {
                    val r = buffer.get(offset).toInt() and 0xF0
                    val g = buffer.get(offset + 1).toInt() and 0xF0
                    val b = buffer.get(offset + 2).toInt() and 0xF0
                    val quantized = (r shl 16) or (g shl 8) or b
                    hash = hash * 31L + quantized.toLong()
                }
            }
        }
        return hash
    }

    private fun getCaptureMetrics(): Triple<Int, Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val densityDpi = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            Triple(bounds.width(), bounds.height(), densityDpi)
        } else {
            val dm = resources.displayMetrics
            Triple(dm.widthPixels, dm.heightPixels, densityDpi)
        }
    }

    private fun releaseProjectionResources() {
        scanLoopJob?.cancel()
        scanLoopJob = null
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null
        try {
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null
        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
    }

    private fun stopSelfCleanly() {
        releaseProjectionResources()
        val app = application as? RotaLucroApp
        app?.rideRepository?.setScreenShareRunning(false)
        val accActive = app?.rideRepository?.isAccessibilityRunning?.value == true
        val paused = app?.rideRepository?.cachedTargets?.isShiftPaused == true
        OverlayHudManager.syncFloatingButtonFromState(
            context = this,
            isReadingActive = !paused && accActive,
            isScreenShareRunning = false,
            targets = app?.rideRepository?.cachedTargets
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        releaseProjectionResources()
        val app = application as? RotaLucroApp
        app?.rideRepository?.setScreenShareRunning(false)
        val accActive = app?.rideRepository?.isAccessibilityRunning?.value == true
        val paused = app?.rideRepository?.cachedTargets?.isShiftPaused == true
        OverlayHudManager.syncFloatingButtonFromState(
            context = this,
            isReadingActive = !paused && accActive,
            isScreenShareRunning = false,
            targets = app?.rideRepository?.cachedTargets
        )
        serviceScope.cancel()
    }

    companion object {
        const val ACTION_START = "com.example.action.SCREEN_SHARE_START"
        const val ACTION_STOP = "com.example.action.SCREEN_SHARE_STOP"
        const val ACTION_SCAN_NOW = "com.example.action.SCREEN_SHARE_SCAN_NOW"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_DATA = "extra_data"

        fun createStartIntent(context: Context, resultCode: Int, data: Intent): Intent {
            return Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
            }
        }

        fun createStopIntent(context: Context): Intent {
            return Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_STOP
            }
        }
    }
}
