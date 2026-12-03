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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class RideReaderAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lastScanByPkg = ConcurrentHashMap<String, Long>()
    private val lastAnalyzedByPlatform = ConcurrentHashMap<RidePlatform, Pair<String, Long>>()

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
        OverlayHudManager.syncFloatingButtonFromState(this, isReadingActive = true, isScreenShareRunning = app?.rideRepository?.isScreenShareRunning?.value == true, targets = app?.rideRepository?.cachedTargets)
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

        // Collect all visible application windows & driver offer overlays (supports tablet split-screen + Maps foreground!)
        val candidateRoots = collectVisibleAppRoots()
        if (candidateRoots.isEmpty()) return

        val eventNow = System.currentTimeMillis()
        val debounceMs = if (eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) 100L else 350L
        val windowPayloads = mutableListOf<Pair<String, String>>()

        for (root in candidateRoots) {
            val windowPkg = root.packageName?.toString() ?: eventPkg
            if (windowPkg.isBlank() || windowPkg == packageName) continue
            if (!targets.readAllApps && !isMonitoredDriverPackage(windowPkg)) continue

            // Per-package debounce so split-screen apps never block each other while avoiding GPS tick spam
            val prevScan = lastScanByPkg[windowPkg] ?: 0L
            if (eventNow - prevScan < debounceMs) continue
            lastScanByPkg[windowPkg] = eventNow

            val text = extractNodeText(root)
            if (text.length >= 8) {
                windowPayloads.add(windowPkg to text)
            }
        }

        if (windowPayloads.isEmpty()) return

        serviceScope.launch {
            val freshTargets = app.rideRepository.getCurrentTargets()
            for ((windowPkg, extractedText) in windowPayloads) {
                val parsed = RideOfferParser.parse(
                    rawText = extractedText,
                    targets = freshTargets,
                    source = ReadSource.ACCESSIBILITY,
                    packageName = windowPkg
                ) ?: continue

                val signature = OverlayHudManager.buildRideSignature(parsed)
                if (OverlayHudManager.shouldSkipForDismissedOffer(parsed.platform, signature)) {
                    continue
                }

                val now = System.currentTimeMillis()
                val prev = lastAnalyzedByPlatform[parsed.platform]
                if (prev != null && prev.first == signature && (now - prev.second) < 90_000L) {
                    continue
                }
                if (!OverlayHudManager.tryClaimOfferIfFresh(parsed.platform, signature, now)) {
                    continue
                }
                lastAnalyzedByPlatform[parsed.platform] = signature to now

                val saved = app.rideRepository.recordRide(parsed)
                if (freshTargets.autoOverlayEnabled && OverlayHudManager.canDrawOverlays(this@RideReaderAccessibilityService)) {
                    OverlayHudManager.showRide(
                        context = this@RideReaderAccessibilityService,
                        ride = saved,
                        targets = freshTargets
                    )
                }
                RideNotificationHelper.showRideAlertNotification(this@RideReaderAccessibilityService, saved)
            }
        }
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        super.onDestroy()
        val app = application as? RotaLucroApp
        app?.rideRepository?.setAccessibilityRunning(false)
        val screenShareActive = app?.rideRepository?.isScreenShareRunning?.value == true
        OverlayHudManager.syncFloatingButtonFromState(this, isReadingActive = screenShareActive, isScreenShareRunning = screenShareActive, targets = app?.rideRepository?.cachedTargets)
        serviceScope.cancel()
    }

    private fun collectVisibleAppRoots(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        val seenWindowIds = HashSet<Int>()

        val windowList = try {
            windows
        } catch (_: Exception) {
            emptyList()
        }

        for (window in windowList) {
            val root = window.root ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            val isRelevantWindow = window.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                isMonitoredDriverPackage(pkg)
            if (!isRelevantWindow) continue
            if (seenWindowIds.add(root.windowId)) {
                roots.add(root)
            }
        }

        val activeRoot = rootInActiveWindow
        if (activeRoot != null && seenWindowIds.add(activeRoot.windowId)) {
            roots.add(activeRoot)
        }
        return roots
    }

    private fun isMonitoredDriverPackage(pkg: String): Boolean {
        return RidePlatform.coreRideSharePlatforms.any { platform ->
            platform.packageHints.any { hint -> pkg.contains(hint, ignoreCase = true) }
        }
    }

    private fun extractNodeText(root: AccessibilityNodeInfo): String {
        val builder = StringBuilder(384)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)

        while (queue.isNotEmpty() && builder.length < 2800) {
            val (node, depth) = queue.removeFirst()
            if (depth > 30) continue
            if (depth > 0 && !node.isVisibleToUser) continue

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
