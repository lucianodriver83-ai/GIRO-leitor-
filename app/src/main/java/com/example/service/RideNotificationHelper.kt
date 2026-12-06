package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.ParsedRide
import com.example.domain.RideShareFormatter
import java.util.concurrent.atomic.AtomicInteger

object RideNotificationHelper {
    const val CHANNEL_CAPTURE = "rotalucro_capture"
    const val CHANNEL_ALERT_LEGACY = "rotalucro_ride_alert"
    const val CHANNEL_ALERT = "ride_alert_v2"
    const val NOTIFICATION_ID_CAPTURE = 1001
    private const val GROUP_KEY_RIDES = "giro_leitor_rides"
    private val notificationSeq = AtomicInteger(2000)

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.deleteNotificationChannel(CHANNEL_ALERT_LEGACY)

            val captureChannel = NotificationChannel(
                CHANNEL_CAPTURE,
                context.getString(R.string.notification_channel_capture_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_capture_desc)
                setShowBadge(false)
            }

            val alertChannel = NotificationChannel(
                CHANNEL_ALERT,
                context.getString(R.string.notification_channel_alert_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_alert_desc)
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(false)
            }

            manager.createNotificationChannel(captureChannel)
            manager.createNotificationChannel(alertChannel)
        }
    }

    fun areNotificationsAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun buildCaptureNotification(context: Context): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            context,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val scanNowIntent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_SCAN_NOW
        }
        val scanNowPending = PendingIntent.getService(
            context,
            2,
            scanNowIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_CAPTURE)
            .setSmallIcon(R.drawable.ic_stat_giro)
            .setContentTitle("Giro Leitor • Compartilhamento ativo")
            .setContentText("Lendo ofertas de corrida na tela em tempo real.")
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "Ler agora", scanNowPending)
            .addAction(0, "Encerrar", stopPending)
            .build()
    }

    /**
     * Aviso quando o detector de fim de viagem marca uma corrida sozinho
     * (tela de avaliação ou de resumo): concluída automaticamente, ou
     * recusada quando a tela é de cancelamento. O texto deixa claro que
     * foi automático e que o motorista pode corrigir na mão no app.
     */
    fun showTripEndNotification(context: Context, ride: ParsedRide, wasCancelled: Boolean) {
        createNotificationChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val notifId = if (ride.id > 0L) {
            (3000 + (ride.id % 100000L)).toInt()
        } else {
            notificationSeq.incrementAndGet()
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId * 10 + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (wasCancelled) {
            "${ride.platform.displayName} • Corrida cancelada"
        } else if (ride.finalFareUnconfirmed) {
            "${ride.platform.displayName} • Concluída automaticamente — confirme o valor"
        } else {
            "${ride.platform.displayName} • Concluída automaticamente: ${RideShareFormatter.formatBrl(ride.totalFare)}"
        }
        val body = buildString {
            if (wasCancelled) {
                append("A corrida aceita foi marcada como recusada. ")
            } else {
                append("Marcada como concluída pela tela de fim de viagem. ")
                if (ride.finalFareUnconfirmed) {
                    append("O valor final não apareceu na tela — confira o valor. ")
                }
            }
            append("Toque para corrigir no app se estiver errado.")
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_giro)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setSound(null)
            .setVibrate(null)
            .setDefaults(0)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP_KEY_RIDES)
            .setAutoCancel(true)
            .setContentIntent(openPending)

        try {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun showRideAlertNotification(context: Context, ride: ParsedRide) {
        createNotificationChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val notifId = if (ride.id > 0L) {
            (2000 + (ride.id % 100000L)).toInt()
        } else {
            notificationSeq.incrementAndGet()
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId * 10 + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, RideShareFormatter.toShareSummary(ride))
        }
        val chooserIntent = Intent.createChooser(shareIntent, "Compartilhar corrida").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val sharePending = PendingIntent.getActivity(
            context,
            notifId * 10 + 2,
            chooserIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ratingSuffix = ride.passengerRating?.let {
            " • ★ ${RideShareFormatter.formatDecimal(it, 2)}"
        }.orEmpty()

        val title = when {
            ride.isFareUncertain -> "${ride.platform.displayName} • Valor incerto$ratingSuffix"
            ride.hasIncompleteData -> "${ride.platform.displayName} • Dados incompletos — aguardando o outro trecho$ratingSuffix"
            else -> "${ride.platform.displayName} • ${ride.verdict.label}: ${RideShareFormatter.formatBrl(ride.rsPerKm)}/km • ${RideShareFormatter.formatBrl(ride.rsPerHour)}/h$ratingSuffix"
        }
        val compactBody = when {
            ride.isFareUncertain -> "Não foi possível confirmar o valor principal • ${RideShareFormatter.formatDecimal(ride.totalKm, 1)} km • ${ride.totalMinutes} min"
            ride.hasIncompleteData -> "Bruto ${RideShareFormatter.formatBrl(ride.totalFare)} • ${RideShareFormatter.formatDecimal(ride.totalKm, 1)} km • ${ride.totalMinutes} min (dados incompletos)"
            else -> "Bruto ${RideShareFormatter.formatBrl(ride.totalFare)} • Líq ${RideShareFormatter.formatBrl(ride.netProfit)} • ${RideShareFormatter.formatDecimal(ride.totalKm, 1)} km • ${ride.totalMinutes} min"
        }

        val expandedBody = buildString {
            append(compactBody)
            if (ride.originAddress.isNotBlank()) {
                appendLine()
                append("Origem: ${ride.originAddress}")
            }
            if (ride.destinationAddress.isNotBlank()) {
                appendLine()
                append("Destino: ${ride.destinationAddress}")
            }
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_giro)
            .setContentTitle(title)
            .setContentText(
                when {
                    ride.destinationAddress.isNotBlank() && ride.originAddress.isNotBlank() ->
                        "${ride.originAddress} → ${ride.destinationAddress}"
                    ride.destinationAddress.isNotBlank() -> "Destino: ${ride.destinationAddress}"
                    ride.originAddress.isNotBlank() -> "Origem: ${ride.originAddress}"
                    else -> compactBody
                }
            )
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedBody))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setSound(null)
            .setVibrate(null)
            .setDefaults(0)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP_KEY_RIDES)
            .setAutoCancel(true)
            .setContentIntent(openPending)

        if (ride.id > 0L) {
            val acceptPending = PendingIntent.getBroadcast(
                context,
                notifId * 10 + 4,
                RideDecisionReceiver.createIntent(
                    context = context,
                    rideId = ride.id,
                    notifId = notifId,
                    decision = com.example.domain.RideDecisionStatus.ACCEPTED
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val rejectPending = PendingIntent.getBroadcast(
                context,
                notifId * 10 + 5,
                RideDecisionReceiver.createIntent(
                    context = context,
                    rideId = ride.id,
                    notifId = notifId,
                    decision = com.example.domain.RideDecisionStatus.REJECTED
                ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Aceitar", acceptPending)
            builder.addAction(0, "Recusar", rejectPending)
        }

        val mapsUrl = RideShareFormatter.buildGoogleMapsUrl(ride.originAddress, ride.destinationAddress)
        if (mapsUrl != null) {
            val mapsIntent = Intent(Intent.ACTION_VIEW, Uri.parse(mapsUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val mapsPending = PendingIntent.getActivity(
                context,
                notifId * 10 + 3,
                mapsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Ver no Maps", mapsPending)
        } else {
            builder.addAction(0, "Compartilhar", sharePending)
        }

        try {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        } catch (_: SecurityException) {
        }
    }
}
