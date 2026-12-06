package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.DriverTargets
import com.example.domain.HourlyEarningsStat
import com.example.domain.ParsedRide
import com.example.domain.PlatformComparisonStat
import com.example.domain.RegionEarningsStat
import com.example.domain.RideDecisionStatus
import com.example.domain.RideShareFormatter
import com.example.domain.LeitorNexusExport
import com.example.ui.components.AddExpenseSheetContent
import com.example.ui.components.CashflowSummaryCard
import com.example.ui.components.ExpenseRowCard
import com.example.ui.components.FinancialExportSheetContent
import com.example.ui.components.HourlyEarningsChartCard
import com.example.ui.components.PassengerRatingBadge
import com.example.ui.components.PlatformComparisonChartCard
import com.example.ui.components.RegionEarningsChartCard
import com.example.ui.components.VerdictBadge
import com.example.ui.components.verdictColor
import com.example.ui.components.verdictContainerColor
import com.example.ui.viewmodel.HistoryFilter
import com.example.ui.viewmodel.PlatformFilter
import com.example.ui.viewmodel.ReaderUiState
import com.example.ui.viewmodel.RotaLucroViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    uiState: ReaderUiState,
    viewModel: RotaLucroViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }
    var showExpenseSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var pendingExportPeriod by remember { mutableStateOf(RideShareFormatter.ExportPeriod.WEEK) }

    val createJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.saveExportBundleToUri(uri, pendingExportPeriod)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .testTag("history_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Histórico & Gráficos",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (uiState.recentRides.isNotEmpty()) {
                        TextButton(
                            onClick = { viewModel.clearHistory() },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Limpar tudo")
                        }
                    }
                }
            }

            // Section Toggle: Corridas Lidas vs Gráficos & Análises
            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = selectedSection == 0,
                        onClick = { selectedSection = 0 },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("history_rides_tab")
                    ) {
                        Text("Corridas (${uiState.recentRides.size})")
                    }
                    SegmentedButton(
                        selected = selectedSection == 1,
                        onClick = { selectedSection = 1 },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("history_best_hours_tab")
                    ) {
                        Text("Gráficos & Análises")
                    }
                }
            }

            // Summary telemetry header
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            SummaryStat(
                                label = "MÉDIA R$/KM",
                                value = "${RideShareFormatter.formatBrl(uiState.averageRsPerKm)}/km"
                            )
                            SummaryStat(
                                label = "MÉDIA R$/H",
                                value = "${RideShareFormatter.formatBrl(uiState.averageRsPerHour)}/h"
                            )
                            SummaryStat(
                                label = "ACEITAS",
                                value = "${uiState.acceptedRides.size}/${uiState.recentRides.size}"
                            )
                        }

                        if (uiState.acceptedRides.isNotEmpty() || uiState.acceptanceRatePercent != null) {
                            val rateText = uiState.acceptanceRatePercent?.let {
                                " • Taxa ${it.roundToInt()}%"
                            }.orEmpty()
                            Text(
                                text = "Faturamento real aceito: ${RideShareFormatter.formatBrl(uiState.acceptedTotalFare)} (Líq ${RideShareFormatter.formatBrl(uiState.acceptedNetProfit)})$rateText",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color(0xFF00E676)
                            )
                        }
                        if (uiState.recentRides.isNotEmpty()) {
                            Text(
                                text = "Concluídas p/ Giro Financeiro: ${uiState.completedRides.size} (só Concluída conta como receita confirmada)",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF38BDF8)
                            )
                        }
                    }
                }
            }

            item {
                CashflowSummaryCard(
                    summary = uiState.cashflowSummary,
                    targets = uiState.targets,
                    onAddExpenseClick = { showExpenseSheet = true },
                    onExportBundleClick = { showExportSheet = true }
                )
            }

            if (selectedSection == 0) {
                // Export buttons for HTML app
                if (uiState.recentRides.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        val json = RideShareFormatter.toJsonArray(uiState.recentRides)
                                        viewModel.copyToClipboard(
                                            label = "Giro Leitor JSON",
                                            content = json,
                                            feedback = "${uiState.recentRides.size} corridas copiadas em JSON!"
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("export_json_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copiar JSON")
                                }

                                OutlinedButton(
                                    onClick = {
                                        val csv = RideShareFormatter.toCsv(uiState.recentRides)
                                        viewModel.shareText(
                                            context = context,
                                            title = "Exportar CSV para App Financeiro",
                                            text = csv
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("export_csv_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.FileDownload,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Compartilhar CSV")
                                }
                            }

                            if (uiState.acceptedRides.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = {
                                        val json = RideShareFormatter.toJsonArray(uiState.acceptedRides)
                                        viewModel.copyToClipboard(
                                            label = "Giro Leitor Aceitas JSON",
                                            content = json,
                                            feedback = "${uiState.acceptedRides.size} corrida(s) aceita(s) copiada(s) para seu app HTML!"
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("export_accepted_json_button"),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = Color(0xFF00E676)
                                    ),
                                    border = BorderStroke(1.dp, Color(0xFF00E676).copy(alpha = 0.7f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Copiar Somente Aceitas (${uiState.acceptedRides.size}) em JSON")
                                }
                            }
                        }
                    }
                }

                // App Platform Filter Chips (Uber, 99, inDrive)
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlatformFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = uiState.platformFilter == filter,
                                onClick = { viewModel.setPlatformFilter(filter) },
                                label = { Text(filter.label) }
                            )
                        }
                    }
                }

                // Verdict & Decision Filter Chips
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HistoryFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = uiState.historyFilter == filter,
                                onClick = { viewModel.setHistoryFilter(filter) },
                                label = { Text(filter.label) }
                            )
                        }
                    }
                }

                if (uiState.filteredRides.isEmpty()) {
                    item {
                        EmptyHistoryPlaceholder(
                            icon = Icons.Filled.History,
                            title = "Nenhuma leitura nesta lista",
                            body = "As corridas lidas na tela de Uber, 99 e inDrive aparecerão aqui com todos os cálculos."
                        )
                    }
                } else {
                    items(uiState.filteredRides, key = { it.id }) { ride ->
                        RideHistoryRowCard(
                            ride = ride,
                            targets = uiState.targets,
                            onAccept = { viewModel.setRideDecision(ride.id, RideDecisionStatus.ACCEPTED) },
                            onComplete = { viewModel.setRideDecision(ride.id, RideDecisionStatus.COMPLETED) },
                            onReject = { viewModel.setRideDecision(ride.id, RideDecisionStatus.REJECTED) },
                            onShare = {
                                viewModel.shareText(
                                    context = context,
                                    title = "Compartilhar corrida",
                                    text = RideShareFormatter.toShareSummary(ride)
                                )
                            },
                            onCopyJson = {
                                viewModel.copyToClipboard(
                                    label = "Corrida JSON",
                                    content = RideShareFormatter.toJson(ride),
                                    feedback = "JSON da corrida copiado!"
                                )
                            },
                            onDelete = { viewModel.deleteRide(ride.id) }
                        )
                    }
                }

                if (uiState.recentExpenses.isNotEmpty()) {
                    item {
                        Text(
                            text = "GASTOS E ABASTECIMENTOS LANÇADOS",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(uiState.recentExpenses, key = { "exp_${it.id}" }) { exp ->
                        ExpenseRowCard(
                            entry = exp,
                            onDelete = { viewModel.deleteExpense(exp.id) }
                        )
                    }
                }
            } else {
                // GRÁFICOS & ANÁLISES SECTION
                if (uiState.hourlyStats.isEmpty()) {
                    item {
                        EmptyHistoryPlaceholder(
                            icon = Icons.Filled.Schedule,
                            title = "Sem dados para os gráficos ainda",
                            body = "Conforme você lê ofertas de Uber, 99 e inDrive, o Giro Leitor monta gráficos de qual app paga mais, regiões mais lucrativas e melhores horários."
                        )
                    }
                } else {
                    if (uiState.platformStats.isNotEmpty()) {
                        item {
                            PlatformComparisonChartCard(platformStats = uiState.platformStats)
                        }
                    }

                    item {
                        RegionEarningsChartCard(regionStats = uiState.regionStats)
                    }

                    item {
                        HourlyEarningsChartCard(hourlyStats = uiState.hourlyStats)
                    }

                    item {
                        Text(
                            text = "HORÁRIOS QUE PAGAM MAIS",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    items(uiState.bestHours, key = { "hour_${it.hourOfDay}" }) { stat ->
                        BestHourRankCard(stat = stat)
                    }

                    if (uiState.regionStats.isNotEmpty()) {
                        item {
                            Text(
                                text = "DETALHE POR REGIÃO",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        items(uiState.regionStats, key = { "region_${it.regionName}" }) { rStat ->
                            RegionStatRankCard(stat = rStat)
                        }
                    }

                    if (uiState.platformStats.isNotEmpty()) {
                        item {
                            Text(
                                text = "DETALHE POR APP",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }

                        items(uiState.platformStats, key = { "plat_${it.platform.name}" }) { pStat ->
                            PlatformStatCard(stat = pStat)
                        }
                    }
                }
            }
        }
    }

    if (showExpenseSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showExpenseSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            AddExpenseSheetContent(
                onSave = { category, amount, note ->
                    viewModel.addExpense(category, amount, note)
                    showExpenseSheet = false
                }
            )
        }
    }

    if (showExportSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showExportSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            FinancialExportSheetContent(
                onCopyBundle = { period ->
                    val json = LeitorNexusExport.toNexusBundleJson(
                        rides = uiState.recentRides,
                        expenses = uiState.recentExpenses,
                        targets = uiState.targets,
                        period = period
                    )
                    viewModel.copyToClipboard(
                        label = "Giro Leitor Pacote Financeiro",
                        content = json,
                        feedback = "Pacote (${period.label}) copiado! Cole no seu Giro Financeiro."
                    )
                    showExportSheet = false
                },
                onShareBundle = { period ->
                    val json = LeitorNexusExport.toNexusBundleJson(
                        rides = uiState.recentRides,
                        expenses = uiState.recentExpenses,
                        targets = uiState.targets,
                        period = period
                    )
                    viewModel.shareText(
                        context = context,
                        title = "Exportar para Giro Financeiro (${period.label})",
                        text = json
                    )
                    showExportSheet = false
                },
                onSaveFileBundle = { period ->
                    pendingExportPeriod = period
                    val fileName = "giro-leitor-${period.name.lowercase()}.json"
                    createJsonLauncher.launch(fileName)
                    showExportSheet = false
                }
            )
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun BestHourRankCard(stat: HourlyEarningsStat) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${stat.hourWindowLabel} • Melhor app: ${stat.topPlatform.displayName}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${stat.rideCount} oferta(s) • Média ${RideShareFormatter.formatBrl(stat.avgRsPerKm)}/km • Líq médio ${RideShareFormatter.formatBrl(stat.avgNetProfit)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "${RideShareFormatter.formatBrl(stat.avgRsPerHour)}/h",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun RegionStatRankCard(stat: RegionEarningsStat) {
    val peakText = stat.bestHourOfDay?.let { String.format(Locale.US, " • Pico: %02dh", it) } ?: ""
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${stat.regionName} (${stat.rideCount}x)$peakText",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "App líder: ${stat.topPlatform.displayName} • Líq médio ${RideShareFormatter.formatBrl(stat.avgNetProfit)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${RideShareFormatter.formatBrl(stat.avgRsPerHour)}/h",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "${RideShareFormatter.formatBrl(stat.avgRsPerKm)}/km",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun PlatformStatCard(stat: PlatformComparisonStat) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val bestWindow = stat.bestHourOfDay?.let { String.format(Locale.US, " • Pico: %02dh", it) } ?: ""
                Text(
                    text = "${stat.platform.displayName} (${stat.rideCount} lidas)$bestWindow",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Ticket médio ${RideShareFormatter.formatBrl(stat.avgFare)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${RideShareFormatter.formatBrl(stat.avgRsPerKm)}/km",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "${RideShareFormatter.formatBrl(stat.avgRsPerHour)}/h",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun EmptyHistoryPlaceholder(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RideHistoryRowCard(
    ride: ParsedRide,
    targets: DriverTargets,
    onAccept: () -> Unit,
    onComplete: () -> Unit,
    onReject: () -> Unit,
    onShare: () -> Unit,
    onCopyJson: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val accent = verdictColor(ride.verdict)
    val cardBg = verdictContainerColor(ride.verdict)
    val timeText = SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")).format(Date(ride.timestampMillis))
    val mapsUrl = RideShareFormatter.buildGoogleMapsUrl(ride.originAddress, ride.destinationAddress)
    val isAccepted = ride.decisionStatus == RideDecisionStatus.ACCEPTED
    val isCompleted = ride.decisionStatus == RideDecisionStatus.COMPLETED
    val isRejected = ride.decisionStatus == RideDecisionStatus.REJECTED

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(1.5.dp, accent),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${ride.platform.displayName} • $timeText • ${ride.source.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (ride.isFareUncertain) {
                            "Valor incerto  (${RideShareFormatter.formatDecimal(ride.totalKm, 1)} km • ${ride.totalMinutes} min)"
                        } else {
                            "${RideShareFormatter.formatBrl(ride.totalFare)}  (${RideShareFormatter.formatDecimal(ride.totalKm, 1)} km • ${ride.totalMinutes} min)"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (ride.isFareUncertain) Color(0xFFFFD600) else MaterialTheme.colorScheme.onSurface
                    )
                    if (ride.hasIncompleteData || ride.isFareUncertain) {
                        Text(
                            text = if (ride.isFareUncertain) "Valor incerto (não calculado)" else "Dados incompletos",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFFD600)
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ride.passengerRating?.let { rating ->
                        PassengerRatingBadge(rating = rating, targets = targets)
                    }
                    if (!ride.isFareUncertain && !ride.hasIncompleteData) {
                        VerdictBadge(verdict = ride.verdict)
                    }
                }
            }

            if (ride.hasRouteAddresses) {
                Spacer(modifier = Modifier.height(6.dp))
                if (ride.originAddress.isNotBlank()) {
                    Text(
                        text = "Origem: ${ride.originAddress}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (ride.destinationAddress.isNotBlank()) {
                    Text(
                        text = "Destino: ${ride.destinationAddress}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Aceita / Concluída / Recusada decision chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = isAccepted,
                    onClick = onAccept,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(if (isAccepted) "Aceita" else "Aceitar") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF00E676),
                        selectedLabelColor = Color(0xFF0B0F14),
                        selectedLeadingIconColor = Color(0xFF0B0F14)
                    )
                )
                FilterChip(
                    selected = isCompleted,
                    onClick = onComplete,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(if (isCompleted) "Concluída ✓" else "Concluída") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF38BDF8),
                        selectedLabelColor = Color(0xFF0B0F14),
                        selectedLeadingIconColor = Color(0xFF0B0F14)
                    )
                )
                FilterChip(
                    selected = isRejected,
                    onClick = onReject,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(if (isRejected) "Recusada" else "Recusar") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFFFF5252),
                        selectedLabelColor = Color(0xFF0B0F14),
                        selectedLeadingIconColor = Color(0xFF0B0F14)
                    )
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (ride.isFareUncertain) {
                        Text(
                            text = "Valor incerto",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFFFFD600)
                        )
                    } else {
                        Text(
                            text = "${RideShareFormatter.formatBrl(ride.rsPerKm)}/km",
                            style = MaterialTheme.typography.titleMedium,
                            color = accent
                        )
                        Text(
                            text = "${RideShareFormatter.formatBrl(ride.rsPerHour)}/h",
                            style = MaterialTheme.typography.titleMedium,
                            color = accent
                        )
                        Text(
                            text = "Líq ${RideShareFormatter.formatBrl(ride.netProfit)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row {
                    if (mapsUrl != null) {
                        IconButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(mapsUrl))
                                try {
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Nenhum app de mapas encontrado.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("history_maps_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Map,
                                contentDescription = "Ver rota no Maps",
                                tint = accent
                            )
                        }
                    }
                    IconButton(onClick = onCopyJson) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copiar JSON da corrida",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onShare) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Compartilhar corrida",
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Remover corrida",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}
