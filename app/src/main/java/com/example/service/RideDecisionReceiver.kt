package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.example.RotaLucroApp
import com.example.domain.RideDecisionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class RideDecisionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val rideId = intent.getLongExtra(EXTRA_RIDE_ID, -1L)
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, -1)
        val statusName = intent.getStringExtra(EXTRA_DECISION) ?: return
        val decision = runCatching { RideDecisionStatus.valueOf(statusName) }.getOrNull() ?: return

        if (notifId > 0) {
            NotificationManagerCompat.from(context).cancel(notifId)
        }

        if (rideId <= 0L) return

        val app = context.applicationContext as? RotaLucroApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.rideRepository.updateRideDecision(rideId, decision)
                val latestTargets = app.rideRepository.getCurrentTargets()
                val readingActive = !latestTargets.isShiftPaused && (
                    app.rideRepository.isAccessibilityRunning.value ||
                        RideReaderAccessibilityService.isEnabledInSettings(context) ||
                        app.rideRepository.isScreenShareRunning.value
                    )
                OverlayHudManager.syncFloatingButtonFromState(
                    context = context,
                    isReadingActive = readingActive,
                    isScreenShareRunning = app.rideRepository.isScreenShareRunning.value,
                    targets = latestTargets,
                    todayAcceptedGross = app.rideRepository.cachedTodayAcceptedGross
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_DECIDE_RIDE = "com.example.action.DECIDE_RIDE"
        const val EXTRA_RIDE_ID = "extra_ride_id"
        const val EXTRA_NOTIF_ID = "extra_notif_id"
        const val EXTRA_DECISION = "extra_decision"

        fun createIntent(
            context: Context,
            rideId: Long,
            notifId: Int,
            decision: RideDecisionStatus
        ): Intent {
            return Intent(context, RideDecisionReceiver::class.java).apply {
                action = ACTION_DECIDE_RIDE
                putExtra(EXTRA_RIDE_ID, rideId)
                putExtra(EXTRA_NOTIF_ID, notifId)
                putExtra(EXTRA_DECISION, decision.name)
            }
        }
    }
}
