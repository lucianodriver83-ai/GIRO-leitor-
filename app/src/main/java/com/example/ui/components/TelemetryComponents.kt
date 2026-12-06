package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.DriverTargets
import com.example.domain.ParsedRide
import com.example.domain.RatingStatus
import com.example.domain.RideDecisionStatus
import com.example.domain.RideOfferParser
import com.example.domain.RideShareFormatter
import com.example.domain.RideVerdict
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun verdictColor(verdict: RideVerdict): Color {
    return when (verdict) {
        RideVerdict.OTIMA, RideVerdict.BOA -> Color(0xFF00E676) // Verde
        RideVerdict.ATENCAO -> Color(0xFFFFD600) // Amarelo
        RideVerdict.RECUSAR -> Color(0xFFFF5252) // Vermelho
    }
}

@Composable
fun verdictContainerColor(verdict: RideVerdict): Color {
    return when (verdict) {
        RideVerdict.OTIMA, RideVerdict.BOA -> Color(0xFF0B2E1B) // Card verde escuro
        RideVerdict.ATENCAO -> Color(0xFF332600) // Card amarelo escuro
        RideVerdict.RECUSAR -> Color(0xFF3A0E13) // Card vermelho escuro
    }
}

@Composable
fun ratingStatusColor(status: RatingStatus): Color {
    return when (status) {
        RatingStatus.GOOD -> Color(0xFF00E676)
        RatingStatus.MEDIUM -> Color(0xFFFFD600)
        RatingStatus.LOW -> Color(0xFFFF5252)
        RatingStatus.UNKNOWN -> Color(0xFFCBD5E1)
    }
}

@Composable
fun VerdictBadge(verdict: RideVerdict, modifier: Modifier = Modifier) {
    val accent = verdictColor(verdict)
    Surface(
        modifier = modifier,
        color = accent,
        shape = RoundedCornerShape(999.dp)
    ) {
        Text(
            text = verdict.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF0B0F14),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun PassengerRatingBadge(
    rating: Double,
    targets: DriverTargets,
    modifier: Modifier = Modifier
) {
    val status = RideOfferParser.evaluateRatingStatus(rating, targets)
    val accent = ratingStatusColor(status)
    Surface(
        modifier = modifier,
        color = Color(0xBB0F172A),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, accent)
    ) {
        Text(
            text = "★ ${RideShareFormatter.formatDecimal(rating, 2)}",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = accent,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun EngineToggleCard(
    title: String,
    subtitle: String,
    active: Boolean,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize(),
        colors = CardDefaults.cardColors(
            containerColor = if (active) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(1.dp, accent.copy(alpha = if (active) 0.7f else 0.5f)),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .background(
                        color = if (active) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = if (active) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = if (active) "Ativo" else "Inativo",
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun LatestRideTelemetryCard(
    ride: ParsedRide,
    targets: DriverTargets,
    onShareClick: () -> Unit,
    onCopyJsonClick: () -> Unit,
    onAcceptClick: () -> Unit = {},
    onCompleteClick: () -> Unit = {},
    onRejectClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accent = verdictColor(ride.verdict)
    val cardBg = verdictContainerColor(ride.verdict)
    val timeText = SimpleDateFormat("HH:mm", Locale("pt", "BR")).format(Date(ride.timestampMillis))

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(2.dp, accent),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${ride.platform.displayName} • ${ride.source.label} • $timeText",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFFCBD5E1)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (ride.isFareUncertain) {
                            "Valor incerto"
                        } else {
                            "Bruto ${RideShareFormatter.formatBrl(ride.totalFare)}"
                        },
                        style = MaterialTheme.typography.displaySmall,
                        color = if (ride.isFareUncertain) Color(0xFFFFD600) else Color.White
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ride.passengerRating?.let { rating ->
                        PassengerRatingBadge(
                            rating = rating,
                            targets = targets,
                            modifier = Modifier.testTag("passenger_rating_badge")
                        )
                    }
                    if (!ride.isFareUncertain && !ride.hasIncompleteData) {
                        VerdictBadge(verdict = ride.verdict)
                    }
                }
            }

            if (ride.isFareUncertain || ride.hasIncompleteData) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = Color(0x33FFD600),
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, Color(0xFFFFD600)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ride_warning_banner")
                ) {
                    Text(
                        text = when {
                            ride.isFareUncertain -> "⚠ Valor incerto: vários valores de oferta na tela. Cálculo bloqueado para evitar erro."
                            else -> "⚠ Dados incompletos: apenas 1 trecho de distância/tempo apareceu na tela."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFFE57F),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TelemetryMetricTile(
                    label = "GANHO / KM",
                    value = when {
                        ride.isFareUncertain -> "Valor incerto"
                        ride.hasIncompleteData -> "—"
                        else -> "${RideShareFormatter.formatBrl(ride.rsPerKm)}/km"
                    },
                    subtext = if (ride.isFareUncertain || ride.hasIncompleteData) "Sem cálculo" else "Líq: ${RideShareFormatter.formatBrl(ride.netRsPerKm)}/km",
                    accent = accent,
                    modifier = Modifier.weight(1f)
                )
                TelemetryMetricTile(
                    label = "GANHO / HORA",
                    value = if (ride.isFareUncertain || ride.hasIncompleteData) "—" else "${RideShareFormatter.formatBrl(ride.rsPerHour)}/h",
                    subtext = if (ride.isFareUncertain || ride.hasIncompleteData) "Sem cálculo" else "${RideShareFormatter.formatBrl(ride.rsPerMin)}/min",
                    accent = accent,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Surface(
                color = Color(0x660B0F14),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = if (ride.hasIncompleteData) "Distância / Tempo (dados incompletos)" else "Distância / Tempo",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (ride.hasIncompleteData) Color(0xFFFFD600) else Color(0xFF94A3B8)
                        )
                        Text(
                            text = "${RideShareFormatter.formatDecimal(ride.totalKm, 1)} km • ${ride.totalMinutes} min",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (ride.isFareUncertain) "Líquido" else "Líquido (-${RideShareFormatter.formatBrl(ride.estimatedCost)} desp)",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                        Text(
                            text = if (ride.isFareUncertain) "Valor incerto" else RideShareFormatter.formatBrl(ride.netProfit),
                            style = MaterialTheme.typography.titleMedium,
                            color = accent
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val isAccepted = ride.decisionStatus == RideDecisionStatus.ACCEPTED
            val isCompleted = ride.decisionStatus == RideDecisionStatus.COMPLETED
            val isRejected = ride.decisionStatus == RideDecisionStatus.REJECTED

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onAcceptClick,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("accept_ride_button"),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isAccepted) Color(0xFF00E676) else Color(0x660B0F14),
                        contentColor = if (isAccepted) Color(0xFF0B0F14) else Color(0xFF00E676)
                    ),
                    border = BorderStroke(1.5.dp, Color(0xFF00E676))
                ) {
                    Text(
                        text = if (isAccepted) "Aceita ✓" else "Aceita",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onCompleteClick,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(1.15f)
                        .minimumInteractiveComponentSize()
                        .testTag("complete_ride_button"),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isCompleted) Color(0xFF38BDF8) else Color(0x660B0F14),
                        contentColor = if (isCompleted) Color(0xFF0B0F14) else Color(0xFF38BDF8)
                    ),
                    border = BorderStroke(1.5.dp, Color(0xFF38BDF8))
                ) {
                    Text(
                        text = if (isCompleted) "Concluída ✓" else "Concluída",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = onRejectClick,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("reject_ride_button"),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isRejected) Color(0xFFFF5252) else Color(0x660B0F14),
                        contentColor = if (isRejected) Color(0xFF0B0F14) else Color(0xFFFF5252)
                    ),
                    border = BorderStroke(1.5.dp, Color(0xFFFF5252))
                ) {
                    Text(
                        text = if (isRejected) "Recusada ✕" else "Recusar",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onShareClick,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("share_ride_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Compartilhar")
                }

                OutlinedButton(
                    onClick = onCopyJsonClick,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("copy_json_button"),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Copiar JSON")
                }
            }
        }
    }
}

@Composable
fun TelemetryMetricTile(
    label: String,
    value: String,
    subtext: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Color(0x880B0F14),
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtext,
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFCBD5E1)
            )
        }
    }
}
