package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.domain.RideDecisionStatus
import com.example.domain.RideShareFormatter
import com.example.ui.components.DailyGoalProgressStrip
import com.example.ui.components.EngineToggleCard
import com.example.ui.components.LatestRideTelemetryCard
import com.example.ui.viewmodel.ReaderUiState
import com.example.ui.viewmodel.RotaLucroViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    uiState: ReaderUiState,
    viewModel: RotaLucroViewModel,
    onOpenHtmlBridge: () -> Unit,
    onOpenSettingsTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showPasteSheet by remember { mutableStateOf(false) }
    var showEditGoalDialog by remember { mutableStateOf(false) }

    val notificationOnlyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    // Localização aproximada (botão "Aceitei" grava a região da corrida).
    // Opcional: sem ela o botão funciona mesmo assim, só sem região.
    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.analyzePhotoUri(uri)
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
                .testTag("reader_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Hero Cockpit Banner
            item {
                HeroCockpitBanner(
                    isReadingActive = !uiState.targets.isShiftPaused && uiState.isAccessibilityConnected,
                    isShiftPaused = uiState.targets.isShiftPaused,
                    hasHtmlApp = uiState.targets.htmlAppUrl.isNotBlank(),
                    onOpenHtmlApp = {
                        if (uiState.targets.htmlAppUrl.isNotBlank()) {
                            onOpenHtmlBridge()
                        } else {
                            onOpenSettingsTab()
                        }
                    }
                )
            }

            // Live Daily Goal + Battery Saver Pause Strip
            item {
                DailyGoalAndBatteryCard(
                    earnedToday = uiState.cashflowSummary.todayAcceptedGross,
                    dailyGoalBrl = uiState.targets.dailyEarningsGoalBrl,
                    showDailyGoalBar = uiState.targets.showDailyGoalBar,
                    isShiftPaused = uiState.targets.isShiftPaused,
                    onToggleShiftPause = { viewModel.setShiftPaused(!uiState.targets.isShiftPaused) },
                    onEditGoalClick = { showEditGoalDialog = true }
                )
            }

            // Prominent Overlay Permission Banner when not granted
            if (!uiState.isOverlayGranted) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                        ),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Ative 'Sobrepor a outros apps'",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Obrigatório para mostrar o card por cima da Uber, 99 e inDrive. Se aparecer 'Configuração restrita' (APK do GitHub), toque em Info do App → 3 pontinhos (⋮) no topo → Permitir configurações restritas.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { openAppInfoSettings(context) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("open_app_info_overlay_button")
                                ) {
                                    Text("Info do App (⋮)")
                                }
                                Button(
                                    onClick = { openOverlaySettings(context) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("grant_overlay_button")
                                ) {
                                    Text("Permitir")
                                }
                            }
                        }
                    }
                }
            }

            // Prominent Accessibility Banner for Moto G35 / Android 14+ Restricted Settings
            if (!uiState.isAccessibilityEnabled) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        ),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Ative 'Giro Leitor Automático' (Acessibilidade)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Necessário para ler corridas de Uber, 99 e inDrive no Moto G35. Se a chave estiver bloqueada/cinza, toque em Info do App (⋮) → 3 pontinhos no topo → Permitir configurações restritas.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { openAppInfoSettings(context) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("open_app_info_a11y_button")
                                ) {
                                    Text("Info do App (⋮)")
                                }
                                Button(
                                    onClick = { openAccessibilitySettings(context) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("grant_accessibility_button")
                                ) {
                                    Text("Ativar")
                                }
                            }
                        }
                    }
                }
            }

            // Notification Permission Banner for all-ride alerts (Android 13+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !uiState.isNotificationsGranted) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
                        ),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
                        shape = MaterialTheme.shapes.large,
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
                                    text = "Ative as notificações das corridas",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Mostra alerta de todas as corridas lidas com endereço e botão Ver no Maps.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Button(
                                onClick = {
                                    notificationOnlyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("grant_notifications_button")
                            ) {
                                Text("Ativar")
                            }
                        }
                    }
                }
            }

            // Localização para a região do aceite (botão "Aceitei")
            if (!uiState.isLocationGranted) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
                        ),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
                        shape = MaterialTheme.shapes.large,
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
                                    text = "Ative a localização para saber a região",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Quando você toca em \"Aceitei\", o app guarda o bairro da corrida para mostrar as melhores regiões no GIRO. Só usa a localização nesse momento, não rastreia você.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Button(
                                onClick = {
                                    locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("grant_location_button")
                            ) {
                                Text("Ativar")
                            }
                        }
                    }
                }
            }

            // Latest Telemetry Card or Empty State
            item {
                val latest = uiState.latestRide
                if (latest != null) {
                    LatestRideTelemetryCard(
                        ride = latest,
                        targets = uiState.targets,
                        onShareClick = {
                            viewModel.shareText(
                                context = context,
                                title = "Compartilhar leitura",
                                text = RideShareFormatter.toShareSummary(latest)
                            )
                        },
                        onCopyJsonClick = {
                            viewModel.copyToClipboard(
                                label = "Giro Leitor JSON",
                                content = RideShareFormatter.toJson(latest),
                                feedback = "JSON copiado para seu app HTML!"
                            )
                        },
                        onAcceptClick = {
                            viewModel.setRideDecision(latest.id, RideDecisionStatus.ACCEPTED)
                        },
                        onCompleteClick = {
                            viewModel.setRideDecision(latest.id, RideDecisionStatus.COMPLETED)
                        },
                        onRejectClick = {
                            viewModel.setRideDecision(latest.id, RideDecisionStatus.REJECTED)
                        }
                    )
                } else {
                    EmptyTelemetryCard(
                        onTestClick = { showPasteSheet = true }
                    )
                }
            }

            // Quick Actions: Analyze Photo & Paste / Simulate
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !uiState.isScanningImage,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("analyze_photo_button")
                    ) {
                        if (uiState.isScanningImage) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.ImageSearch,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Ler Print")
                    }

                    Button(
                        onClick = { showPasteSheet = true },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("paste_offer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Colar / Testar")
                    }
                }
            }

            // Screen Reading Engines Header
            item {
                Text(
                    text = "AUTOMÁTICO E BOTÕES",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            // 1. Accessibility Service
            item {
                EngineToggleCard(
                    title = "Conclusão automática (Acessibilidade)",
                    subtitle = if (uiState.isAccessibilityEnabled) {
                        "Ativo — conclui sozinha a corrida que você marcou como aceita, quando aparece a tela de avaliação"
                    } else {
                        "Toque para ativar 'Giro Leitor Automático' nas configurações"
                    },
                    active = uiState.isAccessibilityEnabled,
                    icon = Icons.Filled.AccessibilityNew,
                    testTag = "toggle_accessibility_card",
                    onClick = { openAccessibilitySettings(context) }
                )
            }

            // 2. Floating Button & Overlay HUD
            item {
                EngineToggleCard(
                    title = "Botão e Card Flutuante por cima dos apps",
                    subtitle = if (uiState.isOverlayGranted) {
                        "Ativo — bolinha de 40dp com a % da meta (toque para expandir) + card automático quando tocar corrida"
                    } else {
                        "Permita sobrepor a outros apps para mostrar a bolinha da meta e o card em Uber/99/inDrive"
                    },
                    active = uiState.isOverlayGranted,
                    icon = Icons.Filled.Layers,
                    testTag = "toggle_overlay_card",
                    onClick = {
                        if (uiState.isOverlayGranted) {
                            viewModel.testOverlayPreview()
                        } else {
                            openOverlaySettings(context)
                        }
                    }
                )
            }

            // 4. Samsung Tablet & Xiaomi (Poco M3 Pro) Setup Guide
            item {
                DeviceCompatibilityCard(
                    onOpenAppInfo = { openAppInfoSettings(context) }
                )
            }

            // Driver active targets footer chip
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Metas: mín ${RideShareFormatter.formatBrl(uiState.targets.minRsPerKm)}/km • ${RideShareFormatter.formatBrl(uiState.targets.minRsPerHour)}/h",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onOpenSettingsTab,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Ajustar")
                        }
                    }
                }
            }
        }
    }

    if (showPasteSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPasteSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            PasteOrSimulateSheetContent(
                onAnalyze = { sampleText ->
                    viewModel.analyzeManualText(sampleText)
                    showPasteSheet = false
                }
            )
        }
    }

    if (showEditGoalDialog) {
        var goalInput by remember(uiState.targets.dailyEarningsGoalBrl) {
            mutableStateOf(uiState.targets.dailyEarningsGoalBrl.toInt().toString())
        }
        val parsedGoal = goalInput.trim().replace(",", ".").toDoubleOrNull()
        AlertDialog(
            onDismissRequest = { showEditGoalDialog = false },
            title = { Text("Meta do Dia (R$)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Defina sua meta diária para acompanhar quanto falta na barra e no botão flutuante.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = goalInput,
                        onValueChange = { goalInput = it },
                        label = { Text("Valor da meta (R$)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quick_daily_goal_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = parsedGoal != null && parsedGoal >= 10.0,
                    onClick = {
                        val validGoal = (parsedGoal ?: uiState.targets.dailyEarningsGoalBrl).coerceAtLeast(10.0)
                        viewModel.saveTargets(
                            uiState.targets.copy(
                                dailyEarningsGoalBrl = validGoal,
                                showDailyGoalBar = true
                            )
                        )
                        showEditGoalDialog = false
                    },
                    modifier = Modifier.testTag("confirm_quick_goal_button")
                ) {
                    Text("Salvar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditGoalDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun HeroCockpitBanner(
    isReadingActive: Boolean,
    isShiftPaused: Boolean,
    hasHtmlApp: Boolean,
    onOpenHtmlApp: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(122.dp)
            .clip(MaterialTheme.shapes.large)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_cockpit_hero),
            contentDescription = stringResource(id = R.string.hero_banner_desc),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xE80B0F14),
                            Color(0xB80B0F14),
                            Color(0x440B0F14)
                        )
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val badgeBg = when {
                    isShiftPaused -> Color(0xFF332600)
                    isReadingActive -> Color(0xFF063822)
                    else -> Color(0xFF1E293B)
                }
                val badgeBorder = when {
                    isShiftPaused -> Color(0xFFFFD600)
                    isReadingActive -> Color(0xFF00E676)
                    else -> Color(0xFF475569)
                }
                val badgeText = when {
                    isShiftPaused -> "⏸ MODO ECONOMIA"
                    isReadingActive -> "● LEITURA ATIVA"
                    else -> "● MODO PRONTO"
                }
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, badgeBorder)
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isShiftPaused || isReadingActive) badgeBorder else Color(0xFFCBD5E1),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = Color(0xCC0F172A),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.7f))
                ) {
                    Text(
                        text = "v${com.example.BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF38BDF8),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Giro Leitor",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = "Ganho real por km e por hora em segundos",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onOpenHtmlApp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("hero_html_bridge_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Code,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (hasHtmlApp) "App HTML" else "Conectar HTML")
                }
            }
        }
    }
}

@Composable
private fun DailyGoalAndBatteryCard(
    earnedToday: Double,
    dailyGoalBrl: Double,
    showDailyGoalBar: Boolean,
    isShiftPaused: Boolean,
    onToggleShiftPause: () -> Unit,
    onEditGoalClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isShiftPaused) {
                Color(0xFF282008)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            1.dp,
            if (isShiftPaused) Color(0xFFFFD600) else MaterialTheme.colorScheme.outline
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("daily_goal_battery_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showDailyGoalBar && dailyGoalBrl > 0.0) {
                DailyGoalProgressStrip(
                    earnedToday = earnedToday,
                    goalBrl = dailyGoalBrl
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isShiftPaused) Icons.Filled.PauseCircle else Icons.Filled.BatterySaver,
                        contentDescription = null,
                        tint = if (isShiftPaused) Color(0xFFFFD600) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = if (isShiftPaused) "Modo Economia ativo (em pausa)" else "Economia de bateria",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isShiftPaused) {
                                "Leitura pausada sem perder permissões"
                            } else {
                                "Pause quando parar para almoço ou fim de turno"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onEditGoalClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_daily_goal_button")
                    ) {
                        Text("Meta")
                    }
                    FilledTonalButton(
                        onClick = onToggleShiftPause,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("shift_pause_toggle_button")
                    ) {
                        Text(if (isShiftPaused) "Retomar" else "Pausar")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyTelemetryCard(onTestClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.Speed,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Aguardando primeira oferta",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Ative o Leitor Automático. Você também pode colar um texto ou print para testar agora.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedButton(
                onClick = onTestClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("empty_simulate_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Simular leitura agora")
            }
        }
    }
}

@Composable
private fun PasteOrSimulateSheetContent(
    onAnalyze: (String) -> Unit
) {
    var inputText by remember { mutableStateOf("") }

    val presets = listOf(
        "UberX Boa" to "UberX\nR$ 26,80\n★ 4,92\n1,4 km (4 min) até embarque\nAv. Paulista, 1000 - Bela Vista\n8,2 km (18 min) viagem\nRua dos Pinheiros, 450 - Pinheiros",
        "99Pop Ruim" to "99Pop\nR$ 11,20\n★ 4,58\n2,3 km (7 min)\nRua Vergueiro, 2100 - Vila Mariana\n7,9 km (21 min)\nAv. Cupecê, 3800 - Cidade Ademar",
        "inDrive Longa" to "inDrive\nR$ 54,00\n4,85 (84)\n1,8 km (5 min)\nAv. Brigadeiro Faria Lima, 1800\n19,5 km (34 min)\nAeroporto de Guarulhos - Terminal 2",
        "Uber Comfort" to "Uber Comfort\nR$ 34,50 + R$ 4,00\n★ 4,96\n1,2 km (4 min)\nRua Augusta, 1500 - Consolação\n10,5 km (21 min)\nAv. Berrini, 900 - Brooklin"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Analisar texto de corrida",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Toque em um modelo real ou cole o texto copiado da tela da corrida:",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.take(2).forEach { (label, sample) ->
                AssistChip(
                    onClick = { inputText = sample },
                    label = { Text(label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.drop(2).forEach { (label, sample) ->
                AssistChip(
                    onClick = { inputText = sample },
                    label = { Text(label) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        OutlinedTextField(
            value = inputText,
            onValueChange = { inputText = it },
            label = { Text("Texto da oferta (ex: R$ 24,50 • 1,5 km • 18 min)") },
            minLines = 3,
            maxLines = 5,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("manual_offer_input")
        )

        AnimatedVisibility(visible = inputText.isNotBlank()) {
            Button(
                onClick = { onAnalyze(inputText) },
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("calculate_manual_offer_button")
            ) {
                Text("Calcular R$/km e R$/hora")
            }
        }
    }
}

private fun openAppInfoSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
        .onFailure {
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
}

private fun openOverlaySettings(context: Context) {
    val packageIntent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(packageIntent) }
        .onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure { openAppInfoSettings(context) }
        }
}

private fun openAccessibilitySettings(context: Context) {
    runCatching {
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { openAppInfoSettings(context) }
}

@Composable
private fun DeviceCompatibilityCard(
    onOpenAppInfo: () -> Unit
) {
    val isXiaomi = remember {
        Build.MANUFACTURER.contains("xiaomi", ignoreCase = true) ||
            Build.BRAND.contains("poco", ignoreCase = true) ||
            Build.BRAND.contains("redmi", ignoreCase = true)
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("device_compatibility_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isXiaomi) {
                    "Configuração Xiaomi / Poco (Obrigatório)"
                } else {
                    "Guia Rápido: Moto G35, Xiaomi Poco e Tablet"
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "• Moto G35 / Android 14+: chave de Acessibilidade cinza/bloqueada? Info do App → 3 pontinhos (⋮) → Permitir configurações restritas, depois volte e ative 'Giro Leitor Automático'.\n• Sem aparecer botão '● GIRO'? Ative 'Sobrepor a outros apps'.\n• Xiaomi / Poco: Info do App → Outras permissões → 'Exibir janelas pop-up em 2º plano' e Bateria 'Sem restrições'.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onOpenAppInfo,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("device_open_app_info_button")
            ) {
                Text("Abrir Info do App (Configurações Restritas / Xiaomi)")
            }
        }
    }
}
