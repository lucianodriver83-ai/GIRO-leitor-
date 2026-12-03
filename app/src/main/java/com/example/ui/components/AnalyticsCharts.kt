package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.HourlyEarningsStat
import com.example.domain.PlatformComparisonStat
import com.example.domain.RegionEarningsStat
import com.example.domain.RidePlatform
import com.example.domain.RideShareFormatter

private fun platformAccentColor(platform: RidePlatform): Color {
    return when (platform) {
        RidePlatform.UBER -> Color(0xFF00E676)
        RidePlatform.NINE_NINE -> Color(0xFFFFD600)
        RidePlatform.INDRIVE -> Color(0xFF38BDF8)
        RidePlatform.IFOOD -> Color(0xFFFF5252)
        RidePlatform.LALAMOVE -> Color(0xFFFB923C)
        RidePlatform.GENERIC -> Color(0xFFA78BFA)
    }
}

@Composable
fun PlatformComparisonChartCard(
    platformStats: List<PlatformComparisonStat>,
    modifier: Modifier = Modifier
) {
    val maxHour = (platformStats.maxOfOrNull { it.avgRsPerHour } ?: 1.0).coerceAtLeast(1.0)
    val maxKm = (platformStats.maxOfOrNull { it.avgRsPerKm } ?: 1.0).coerceAtLeast(1.0)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val champion = platformStats.firstOrNull()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .testTag("platform_comparison_chart_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Qual App Paga Mais (Gráfico)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Comparativo de ganho médio por hora (barra cima) e por km (barra baixo)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (champion != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = Color(0xFF00E676),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "★ ${champion.platform.displayName}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0B0F14),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            platformStats.forEachIndexed { index, stat ->
                val accent = platformAccentColor(stat.platform)
                val hourRatio = (stat.avgRsPerHour / maxHour).toFloat().coerceIn(0.08f, 1f)
                val kmRatio = (stat.avgRsPerKm / maxKm).toFloat().coerceIn(0.08f, 1f)
                val peakLabel = stat.bestHourOfDay?.let { String.format(java.util.Locale.US, " • Pico %02dh", it) } ?: ""

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (index < platformStats.lastIndex) 12.dp else 0.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${index + 1}. ${stat.platform.displayName} (${stat.rideCount})$peakLabel",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${RideShareFormatter.formatBrl(stat.avgRsPerHour)}/h • ${RideShareFormatter.formatBrl(stat.avgRsPerKm)}/km",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                    ) {
                        val barHeight = 9.dp.toPx()
                        val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                        // Top bar: R$/hora
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(0f, 0f),
                            size = Size(size.width, barHeight),
                            cornerRadius = radius
                        )
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(0f, 0f),
                            size = Size(size.width * hourRatio, barHeight),
                            cornerRadius = radius
                        )
                        // Bottom bar: R$/km
                        val y2 = barHeight + 4.dp.toPx()
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(0f, y2),
                            size = Size(size.width, barHeight),
                            cornerRadius = radius
                        )
                        drawRoundRect(
                            color = accent.copy(alpha = 0.65f),
                            topLeft = Offset(0f, y2),
                            size = Size(size.width * kmRatio, barHeight),
                            cornerRadius = radius
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RegionEarningsChartCard(
    regionStats: List<RegionEarningsStat>,
    modifier: Modifier = Modifier
) {
    val maxHour = (regionStats.maxOfOrNull { it.avgRsPerHour } ?: 1.0).coerceAtLeast(1.0)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val topRegion = regionStats.firstOrNull()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .testTag("region_earnings_chart_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Regiões que Pagam Mais",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Ranking por bairro/região de origem com melhor R$/hora",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (topRegion != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = Color(0xFF063822),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, Color(0xFF00E676))
                    ) {
                        Text(
                            text = "Top: ${topRegion.regionName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF00E676),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (regionStats.isEmpty()) {
                Text(
                    text = "Ainda não há endereços detectados nas ofertas lidas. Quando Uber, 99 ou inDrive exibirem bairro ou rua na oferta, as regiões mais lucrativas aparecerão aqui.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                regionStats.take(6).forEachIndexed { index, stat ->
                    val ratio = (stat.avgRsPerHour / maxHour).toFloat().coerceIn(0.10f, 1f)
                    val barColor = if (index == 0 || ratio >= 0.85f) primaryColor else secondaryColor
                    val peakText = stat.bestHourOfDay?.let { String.format(java.util.Locale.US, " • %02dh", it) } ?: ""

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = if (index < minOf(regionStats.size, 6) - 1) 11.dp else 0.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${index + 1}. ${stat.regionName} (${stat.rideCount}x • ${stat.topPlatform.displayName}$peakText)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${RideShareFormatter.formatBrl(stat.avgRsPerHour)}/h • ${RideShareFormatter.formatBrl(stat.avgRsPerKm)}/km",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = barColor
                            )
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                        ) {
                            val radius = CornerRadius(5.dp.toPx(), 5.dp.toPx())
                            drawRoundRect(
                                color = trackColor,
                                topLeft = Offset.Zero,
                                size = size,
                                cornerRadius = radius
                            )
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset.Zero,
                                size = Size(size.width * ratio, size.height),
                                cornerRadius = radius
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HourlyEarningsChartCard(
    hourlyStats: List<HourlyEarningsStat>,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val maxPerHour = (hourlyStats.maxOfOrNull { it.avgRsPerHour } ?: 1.0).coerceAtLeast(1.0)
    val byHourMap = hourlyStats.associateBy { it.hourOfDay }
    val bestStat = hourlyStats.maxByOrNull { it.avgRsPerHour }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .testTag("hourly_earnings_chart_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mapa de Ganho por Hora (00h–23h)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Barras verdes destacam os horários de maior R$/hora nas ofertas lidas",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (bestStat != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = Color(0xFF063822),
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, Color(0xFF00E676))
                    ) {
                        Text(
                            text = String.format(java.util.Locale.US, "Pico %02dh • %s/h", bestStat.hourOfDay, RideShareFormatter.formatBrl(bestStat.avgRsPerHour)),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF00E676),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
            ) {
                val barCount = 24
                val gap = 4.dp.toPx()
                val barWidth = (size.width - gap * (barCount - 1)) / barCount
                val maxBarHeight = size.height

                for (h in 0 until barCount) {
                    val x = h * (barWidth + gap)
                    val stat = byHourMap[h]
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(x, 0f),
                        size = Size(barWidth, maxBarHeight),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                    if (stat != null) {
                        val ratio = (stat.avgRsPerHour / maxPerHour).toFloat().coerceIn(0.12f, 1f)
                        val hPx = maxBarHeight * ratio
                        val color = if (h == bestStat?.hourOfDay || ratio >= 0.8f) primaryColor else secondaryColor
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(x, maxBarHeight - hPx),
                            size = Size(barWidth, hPx),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("00h", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("06h", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("12h", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("18h", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("23h", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
