package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.DriverTargets
import com.example.domain.OverlayPosition
import com.example.domain.RideShareFormatter
import com.example.ui.viewmodel.ReaderUiState
import com.example.ui.viewmodel.RotaLucroViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsAndHtmlScreen(
    uiState: ReaderUiState,
    viewModel: RotaLucroViewModel,
    onOpenHtmlBridge: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val targets = uiState.targets

    var minKmText by remember { mutableStateOf(targets.minRsPerKm.toString()) }
    var idealKmText by remember { mutableStateOf(targets.idealRsPerKm.toString()) }
    var minHourText by remember { mutableStateOf(targets.minRsPerHour.toString()) }
    var idealHourText by remember { mutableStateOf(targets.idealRsPerHour.toString()) }
    var costKmText by remember { mutableStateOf(targets.costPerKm.toString()) }
    var useDetailedExpenses by remember { mutableStateOf(targets.useDetailedExpenseCalc) }
    var fuelPriceText by remember { mutableStateOf(targets.fuelPricePerLiter.toString()) }
    var kmPerLiterText by remember { mutableStateOf(targets.kmPerLiter.toString()) }
    var monthlyInstallmentText by remember { mutableStateOf(targets.monthlyCarInstallment.toString()) }
    var monthlyInsuranceText by remember { mutableStateOf(targets.monthlyInsurance.toString()) }
    var monthlyMaintenanceText by remember { mutableStateOf(targets.monthlyMaintenance.toString()) }
    var monthlyOtherText by remember { mutableStateOf(targets.monthlyOtherFixed.toString()) }
    var workDaysText by remember { mutableStateOf(targets.workDaysPerMonth.toString()) }
    var avgKmDayText by remember { mutableStateOf(targets.avgKmPerDay.toString()) }
    var minRatingText by remember { mutableStateOf(targets.minPassengerRating.toString()) }
    var idealRatingText by remember { mutableStateOf(targets.idealPassengerRating.toString()) }
    var includePickup by remember { mutableStateOf(targets.includePickupInCalc) }
    var autoOverlay by remember { mutableStateOf(targets.autoOverlayEnabled) }
    var readAllApps by remember { mutableStateOf(targets.readAllApps) }
    var htmlUrlText by remember { mutableStateOf(targets.htmlAppUrl) }

    // Editable Floating Card states
    var overlayScale by remember { mutableFloatStateOf(targets.overlayScale) }
    var overlayAlpha by remember { mutableFloatStateOf(targets.overlayAlpha) }
    var overlayPosition by remember { mutableStateOf(targets.overlayPosition) }
    var showPlatformFare by remember { mutableStateOf(targets.showOverlayPlatformFare) }
    var showPassengerRating by remember { mutableStateOf(targets.showOverlayPassengerRating) }
    var showRsPerKm by remember { mutableStateOf(targets.showOverlayRsPerKm) }
    var showRsPerHour by remember { mutableStateOf(targets.showOverlayRsPerHour) }
    var showNetProfit by remember { mutableStateOf(targets.showOverlayNetProfit) }
    var showDistanceTime by remember { mutableStateOf(targets.showOverlayDistanceTime) }
    var showActions by remember { mutableStateOf(targets.showOverlayActions) }
    var showFloatingButton by remember { mutableStateOf(targets.showFloatingButton) }
    var dailyGoalText by remember { mutableStateOf(targets.dailyEarningsGoalBrl.toString()) }
    var showDailyGoalBar by remember { mutableStateOf(targets.showDailyGoalBar) }

    LaunchedEffect(targets) {
        minKmText = targets.minRsPerKm.toString()
        idealKmText = targets.idealRsPerKm.toString()
        minHourText = targets.minRsPerHour.toString()
        idealHourText = targets.idealRsPerHour.toString()
        costKmText = targets.costPerKm.toString()
        useDetailedExpenses = targets.useDetailedExpenseCalc
        fuelPriceText = targets.fuelPricePerLiter.toString()
        kmPerLiterText = targets.kmPerLiter.toString()
        monthlyInstallmentText = targets.monthlyCarInstallment.toString()
        monthlyInsuranceText = targets.monthlyInsurance.toString()
        monthlyMaintenanceText = targets.monthlyMaintenance.toString()
        monthlyOtherText = targets.monthlyOtherFixed.toString()
        workDaysText = targets.workDaysPerMonth.toString()
        avgKmDayText = targets.avgKmPerDay.toString()
        minRatingText = targets.minPassengerRating.toString()
        idealRatingText = targets.idealPassengerRating.toString()
        includePickup = targets.includePickupInCalc
        autoOverlay = targets.autoOverlayEnabled
        readAllApps = targets.readAllApps
        htmlUrlText = targets.htmlAppUrl
        overlayScale = targets.overlayScale
        overlayAlpha = targets.overlayAlpha
        overlayPosition = targets.overlayPosition
        showPlatformFare = targets.showOverlayPlatformFare
        showPassengerRating = targets.showOverlayPassengerRating
        showRsPerKm = targets.showOverlayRsPerKm
        showRsPerHour = targets.showOverlayRsPerHour
        showNetProfit = targets.showOverlayNetProfit
        showDistanceTime = targets.showOverlayDistanceTime
        showActions = targets.showOverlayActions
        showFloatingButton = targets.showFloatingButton
        dailyGoalText = targets.dailyEarningsGoalBrl.toString()
        showDailyGoalBar = targets.showDailyGoalBar
    }

    fun buildCurrentTargets(): DriverTargets {
        return DriverTargets(
            minRsPerKm = parsePositive(minKmText, targets.minRsPerKm),
            idealRsPerKm = parsePositive(idealKmText, targets.idealRsPerKm),
            minRsPerHour = parsePositive(minHourText, targets.minRsPerHour),
            idealRsPerHour = parsePositive(idealHourText, targets.idealRsPerHour),
            costPerKm = parseNonNegative(costKmText, targets.costPerKm),
            useDetailedExpenseCalc = useDetailedExpenses,
            fuelPricePerLiter = parseNonNegative(fuelPriceText, targets.fuelPricePerLiter),
            kmPerLiter = parsePositive(kmPerLiterText, targets.kmPerLiter),
            monthlyCarInstallment = parseNonNegative(monthlyInstallmentText, targets.monthlyCarInstallment),
            monthlyInsurance = parseNonNegative(monthlyInsuranceText, targets.monthlyInsurance),
            monthlyMaintenance = parseNonNegative(monthlyMaintenanceText, targets.monthlyMaintenance),
            monthlyOtherFixed = parseNonNegative(monthlyOtherText, targets.monthlyOtherFixed),
            workDaysPerMonth = workDaysText.trim().toIntOrNull()?.coerceIn(1, 31) ?: targets.workDaysPerMonth,
            avgKmPerDay = parsePositive(avgKmDayText, targets.avgKmPerDay),
            minPassengerRating = parsePositive(minRatingText, targets.minPassengerRating).coerceIn(1.0, 5.0),
            idealPassengerRating = parsePositive(idealRatingText, targets.idealPassengerRating).coerceIn(1.0, 5.0),
            includePickupInCalc = includePickup,
            autoOverlayEnabled = autoOverlay,
            readAllApps = readAllApps,
            htmlAppUrl = htmlUrlText.trim(),
            overlayScale = overlayScale,
            overlayAlpha = overlayAlpha,
            overlayPosition = overlayPosition,
            overlayCustomX = targets.overlayCustomX,
            overlayCustomY = targets.overlayCustomY,
            showOverlayPlatformFare = showPlatformFare,
            showOverlayPassengerRating = showPassengerRating,
            showOverlayRsPerKm = showRsPerKm,
            showOverlayRsPerHour = showRsPerHour,
            showOverlayNetProfit = showNetProfit,
            showOverlayDistanceTime = showDistanceTime,
            showOverlayActions = showActions,
            showFloatingButton = showFloatingButton,
            dailyEarningsGoalBrl = parsePositive(dailyGoalText, targets.dailyEarningsGoalBrl).coerceAtLeast(10.0),
            showDailyGoalBar = showDailyGoalBar,
            isShiftPaused = targets.isShiftPaused
        )
    }

    val htmlFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            htmlUrlText = uri.toString()
            viewModel.updateHtmlAppUrl(uri.toString())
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
                .testTag("settings_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = "Ajustes, Card & App HTML",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            // 0. Diagnostic copy button for raw text + extracted calculation
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Diagnóstico da Leitura",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val diagPlatform = uiState.lastDiagnostic?.platform?.displayName
                            ?: uiState.latestRide?.platform?.displayName
                        Text(
                            text = if (diagPlatform != null) {
                                "Última captura: $diagPlatform • Copia o texto cru exato lido da tela + cálculo extraído."
                            } else {
                                "Copia o texto cru exato da última oferta lida junto com o app e os números calculados."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = { viewModel.copyLastOfferDiagnostic() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("copy_last_raw_offer_button")
                        ) {
                            Text("Copiar texto lido da última oferta")
                        }
                    }
                }
            }

            // 1. Editable Floating Card Customization + Position + Live Preview
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Card Flutuante Editável",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Edite onde o card fica na tela, o tamanho e as informações. Você também pode arrastar o card na tela e ele salva o lugar sozinho!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Live Preview Box
                        FloatingCardLivePreview(
                            scale = overlayScale,
                            alpha = overlayAlpha,
                            showPlatformFare = showPlatformFare,
                            showPassengerRating = showPassengerRating,
                            showRsPerKm = showRsPerKm,
                            showRsPerHour = showRsPerHour,
                            showNetProfit = showNetProfit,
                            showDistanceTime = showDistanceTime,
                            showActions = showActions
                        )

                        // Position Selector + Visual Mini Screen Map
                        Text(
                            text = "Onde o card fica na tela: ${overlayPosition.label}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        ScreenPositionMiniMap(position = overlayPosition)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OverlayPosition.entries
                                .filter { it != OverlayPosition.CUSTOM }
                                .forEach { pos ->
                                    FilterChip(
                                        selected = overlayPosition == pos,
                                        onClick = { overlayPosition = pos },
                                        label = { Text(pos.label) }
                                    )
                                }
                        }

                        // Quick Size Presets + Slider
                        Text(
                            text = "Tamanho do card: ${(overlayScale * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = { overlayScale = 0.80f },
                                label = { Text("Compacto") },
                                modifier = Modifier.weight(1f)
                            )
                            AssistChip(
                                onClick = { overlayScale = 1.00f },
                                label = { Text("Médio") },
                                modifier = Modifier.weight(1f)
                            )
                            AssistChip(
                                onClick = { overlayScale = 1.25f },
                                label = { Text("Grande") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Slider(
                            value = overlayScale,
                            onValueChange = { overlayScale = it },
                            valueRange = 0.75f..1.35f,
                            modifier = Modifier.testTag("overlay_size_slider")
                        )

                        Text(
                            text = "Opacidade do card: ${(overlayAlpha * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = { overlayAlpha = 0.30f },
                                label = { Text("Translúcido") },
                                modifier = Modifier.weight(1f)
                            )
                            AssistChip(
                                onClick = { overlayAlpha = 0.65f },
                                label = { Text("Médio") },
                                modifier = Modifier.weight(1f)
                            )
                            AssistChip(
                                onClick = { overlayAlpha = 0.95f },
                                label = { Text("Sólido") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Slider(
                            value = overlayAlpha,
                            onValueChange = { overlayAlpha = it },
                            valueRange = 0.20f..1.0f,
                            modifier = Modifier.testTag("overlay_alpha_slider")
                        )

                        // Field Visibility Toggles
                        ToggleRow(
                            title = "Mostrar App, Valor e Veredito",
                            subtitle = "Ex: Uber • R$ 26,80 • BOA",
                            checked = showPlatformFare,
                            onCheckedChange = { showPlatformFare = it }
                        )
                        ToggleRow(
                            title = "Mostrar Nota do Passageiro (★)",
                            subtitle = "Cor verde/amarela/vermelha conforme sua nota mínima e ideal",
                            checked = showPassengerRating,
                            onCheckedChange = { showPassengerRating = it }
                        )
                        ToggleRow(
                            title = "Mostrar R$/km",
                            subtitle = "Ganho bruto por quilômetro rodado",
                            checked = showRsPerKm,
                            onCheckedChange = { showRsPerKm = it }
                        )
                        ToggleRow(
                            title = "Mostrar R$/hora",
                            subtitle = "Projeção de ganho por hora da corrida",
                            checked = showRsPerHour,
                            onCheckedChange = { showRsPerHour = it }
                        )
                        ToggleRow(
                            title = "Mostrar Distância e Tempo",
                            subtitle = "Ex: 9,6 km • 22 min",
                            checked = showDistanceTime,
                            onCheckedChange = { showDistanceTime = it }
                        )
                        ToggleRow(
                            title = "Mostrar Lucro Líquido",
                            subtitle = "Valor descontando seu custo por km",
                            checked = showNetProfit,
                            onCheckedChange = { showNetProfit = it }
                        )
                        ToggleRow(
                            title = "Botões JSON e Enviar no Card",
                            subtitle = "Atalhos extras no card flutuante",
                            checked = showActions,
                            onCheckedChange = { showActions = it }
                        )
                        ToggleRow(
                            title = "Mostrar bolinha flutuante da meta (%)",
                            subtitle = "Bolinha de 40dp com a % da meta; toque para expandir o valor ou oculte aqui",
                            checked = showFloatingButton,
                            onCheckedChange = { showFloatingButton = it }
                        )
                        Text(
                            text = "Origem, destino e o botão Ver no Maps ficam somente nas Notificações e no Histórico para manter o card limpo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.testOverlayPreview(buildCurrentTargets()) },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("test_custom_overlay_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Layers,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Testar Card")
                            }

                            Button(
                                onClick = { viewModel.saveTargets(buildCurrentTargets()) },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("save_card_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Salvar Card")
                            }
                        }
                    }
                }
            }

            // 2. Reference Values Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Valores de Referência (Metas)",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = minKmText,
                                onValueChange = { minKmText = it },
                                label = { Text("Mínimo R$/km") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = idealKmText,
                                onValueChange = { idealKmText = it },
                                label = { Text("Ideal R$/km") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = minHourText,
                                onValueChange = { minHourText = it },
                                label = { Text("Mínimo R$/hora") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = idealHourText,
                                onValueChange = { idealHourText = it },
                                label = { Text("Ideal R$/hora") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val previewTargets = buildCurrentTargets()

                        ToggleRow(
                            title = "Cálculo automático: Combustível + Carro",
                            subtitle = "Calcula o custo por km sem precisar lançar gasto todo dia",
                            checked = useDetailedExpenses,
                            onCheckedChange = { useDetailedExpenses = it }
                        )

                        if (useDetailedExpenses) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = fuelPriceText,
                                    onValueChange = { fuelPriceText = it },
                                    label = { Text("Combustível (R$/L)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("fuel_price_input")
                                )
                                OutlinedTextField(
                                    value = kmPerLiterText,
                                    onValueChange = { kmPerLiterText = it },
                                    label = { Text("Consumo (km/L)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("km_per_liter_input")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = monthlyInstallmentText,
                                    onValueChange = { monthlyInstallmentText = it },
                                    label = { Text("Parcela / Aluguel (R$/mês)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("monthly_installment_input")
                                )
                                OutlinedTextField(
                                    value = monthlyInsuranceText,
                                    onValueChange = { monthlyInsuranceText = it },
                                    label = { Text("Seguro (R$/mês)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = monthlyMaintenanceText,
                                    onValueChange = { monthlyMaintenanceText = it },
                                    label = { Text("Manutenção / Óleo (mês)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = monthlyOtherText,
                                    onValueChange = { monthlyOtherText = it },
                                    label = { Text("IPVA / Outros (mês)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedTextField(
                                    value = workDaysText,
                                    onValueChange = { workDaysText = it },
                                    label = { Text("Dias trab./mês") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = avgKmDayText,
                                    onValueChange = { avgKmDayText = it },
                                    label = { Text("Média km/dia") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                                shape = MaterialTheme.shapes.small,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("effective_cost_summary_box")
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "Despesa automática descontada no card: ${RideShareFormatter.formatBrl(previewTargets.effectiveCostPerKm)}/km",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Combustível ${RideShareFormatter.formatBrl(previewTargets.fuelCostPerKm)}/km + Carro/fixos ${RideShareFormatter.formatBrl(previewTargets.fixedCostPerKm)}/km (${RideShareFormatter.formatBrl(previewTargets.dailyFixedExpense)}/dia)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = costKmText,
                                onValueChange = { costKmText = it },
                                label = { Text("Custo médio único por km (R$)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = minRatingText,
                                onValueChange = { minRatingText = it },
                                label = { Text("Nota mín. passageiro") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("min_rating_input")
                            )
                            OutlinedTextField(
                                value = idealRatingText,
                                onValueChange = { idealRatingText = it },
                                label = { Text("Nota ideal passageiro") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ideal_rating_input")
                            )
                        }

                        ToggleRow(
                            title = "Somar deslocamento até embarque",
                            subtitle = "Considera km e minutos até o passageiro no cálculo real",
                            checked = includePickup,
                            onCheckedChange = { includePickup = it }
                        )

                        ToggleRow(
                            title = "Exibir card flutuante automático",
                            subtitle = "Mostra card por cima de Uber, 99 e inDrive",
                            checked = autoOverlay,
                            onCheckedChange = { autoOverlay = it }
                        )

                        ToggleRow(
                            title = "Ler outros apps além de Uber, 99 e inDrive",
                            subtitle = "Inclui iFood, Lalamove e apps regionais",
                            checked = readAllApps,
                            onCheckedChange = { readAllApps = it }
                        )

                        OutlinedTextField(
                            value = dailyGoalText,
                            onValueChange = { dailyGoalText = it },
                            label = { Text("Meta diária ao vivo (R$)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("daily_goal_input")
                        )

                        ToggleRow(
                            title = "Mostrar barra Meta do Dia",
                            subtitle = "Exibe quanto falta para bater sua meta no Leitor e no Histórico",
                            checked = showDailyGoalBar,
                            onCheckedChange = { showDailyGoalBar = it }
                        )

                        Button(
                            onClick = { viewModel.saveTargets(buildCurrentTargets()) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("save_targets_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Save,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Salvar Metas e Referências")
                        }
                    }
                }
            }

            // 3. HTML Financial App Integration Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Conectar App Financeiro HTML",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Abra seu arquivo .html local ou link web aqui dentro. O Giro Leitor injeta automaticamente cada corrida lida na ponte window.GiroLeitor e dispara o evento 'giroleitor:ride'.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = htmlUrlText,
                            onValueChange = { htmlUrlText = it },
                            label = { Text("URL (https://...) ou arquivo .html selecionado") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("html_url_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    htmlFilePickerLauncher.launch(arrayOf("text/html", "application/xhtml+xml"))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("pick_html_file_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Arquivo .html")
                            }

                            FilledTonalButton(
                                onClick = {
                                    viewModel.updateHtmlAppUrl(htmlUrlText)
                                    onOpenHtmlBridge()
                                },
                                enabled = htmlUrlText.isNotBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("open_html_app_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.OpenInBrowser,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Abrir HTML")
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val snippet = """
                                    window.addEventListener('giroleitor:ride', (e) => {
                                      const corrida = e.detail;
                                      // Campos: corrida.valorBruto, corrida.kmTotal, corrida.minutosTotal, corrida.rsPorKm, corrida.rsPorHora, corrida.app, corrida.situacao
                                      console.log('Nova corrida lida:', corrida);
                                    });
                                    window.addEventListener('giroleitor:accepted_rides', (e) => {
                                      const aceitas = e.detail; // Lista apenas das corridas marcadas como Aceita/Concluída
                                      console.log('Corridas aceitas:', aceitas);
                                    });
                                    // Leitura sob demanda: JSON.parse(window.GiroLeitor.getFinancialBundleJson(0))
                                """.trimIndent()
                                viewModel.copyToClipboard(
                                    label = "Giro Leitor JS Bridge",
                                    content = snippet,
                                    feedback = "Snippet JS copiado! Cole no seu HTML."
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("copy_js_snippet_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Copiar código JS para seu HTML")
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun ScreenPositionMiniMap(position: OverlayPosition) {
    val alignment = when (position) {
        OverlayPosition.TOP_LEFT -> Alignment.TopStart
        OverlayPosition.TOP_CENTER -> Alignment.TopCenter
        OverlayPosition.TOP_RIGHT -> Alignment.TopEnd
        OverlayPosition.CENTER, OverlayPosition.CUSTOM -> Alignment.Center
        OverlayPosition.BOTTOM_LEFT -> Alignment.BottomStart
        OverlayPosition.BOTTOM_CENTER -> Alignment.BottomCenter
        OverlayPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .width(140.dp)
                .height(82.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                contentAlignment = alignment
            ) {
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(20.dp)
                        .background(
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(5.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (position == OverlayPosition.CUSTOM) "CUSTOM" else "CARD",
                        color = Color(0xFF0B0F14),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingCardLivePreview(
    scale: Float,
    alpha: Float,
    showPlatformFare: Boolean,
    showPassengerRating: Boolean,
    showRsPerKm: Boolean,
    showRsPerHour: Boolean,
    showNetProfit: Boolean,
    showDistanceTime: Boolean,
    showActions: Boolean
) {
    var previewMode by remember { mutableStateOf(0) }

    val sample = when (previewMode) {
        1 -> PreviewSample(Color(0xFFFFD600), Color(0xFF332600), "MAIS OU MENOS", "R$ 1,68/km", "R$ 42,00/h", "R$ 18,50", "R$ 11,35", "★ 4,74", Color(0xFFFFD600))
        2 -> PreviewSample(Color(0xFFFF5252), Color(0xFF3A0E13), "RUIM", "R$ 1,10/km", "R$ 24,00/h", "R$ 11,20", "R$ 4,57", "★ 4,48", Color(0xFFFF5252))
        else -> PreviewSample(Color(0xFF00E676), Color(0xFF0B2E1B), "BOA", "R$ 2,79/km", "R$ 73,09/h", "R$ 26,80", "R$ 20,56", "★ 4,92", Color(0xFF00E676))
    }
    val (accent, bgBase, badgeLabel, sampleKm, sampleHour, sampleFare, sampleNet, sampleRating, ratingColor) = sample
    val overlayAlphaSafe = alpha.coerceIn(0.20f, 1.0f)
    val previewWidth = (270 * scale).dp.coerceAtMost(360.dp)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AssistChip(
                onClick = { previewMode = 0 },
                label = { Text("Boa (Verde)") },
                modifier = Modifier.weight(1f)
            )
            AssistChip(
                onClick = { previewMode = 1 },
                label = { Text("Média (Amarelo)") },
                modifier = Modifier.weight(1f)
            )
            AssistChip(
                onClick = { previewMode = 2 },
                label = { Text("Ruim (Vermelho)") },
                modifier = Modifier.weight(1f)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFFDBEAFE))
                .padding(vertical = 12.dp, horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val roadColor = Color(0xFFFFFFFF)
                val parkColor = Color(0xFFBBF7D0)
                val routeColor = Color(0xFF2563EB)
                drawRect(
                    color = parkColor,
                    topLeft = Offset(size.width * 0.08f, size.height * 0.12f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.28f, size.height * 0.36f)
                )
                drawRect(
                    color = parkColor,
                    topLeft = Offset(size.width * 0.68f, size.height * 0.55f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.24f, size.height * 0.34f)
                )
                drawLine(roadColor, Offset(0f, size.height * 0.30f), Offset(size.width, size.height * 0.22f), strokeWidth = 14f)
                drawLine(roadColor, Offset(0f, size.height * 0.72f), Offset(size.width, size.height * 0.78f), strokeWidth = 14f)
                drawLine(roadColor, Offset(size.width * 0.25f, 0f), Offset(size.width * 0.32f, size.height), strokeWidth = 12f)
                drawLine(roadColor, Offset(size.width * 0.72f, 0f), Offset(size.width * 0.65f, size.height), strokeWidth = 12f)
                drawLine(
                    color = routeColor,
                    start = Offset(size.width * 0.15f, size.height * 0.85f),
                    end = Offset(size.width * 0.85f, size.height * 0.18f),
                    strokeWidth = 8f,
                    cap = StrokeCap.Round
                )
            }

            Surface(
                modifier = Modifier.width(previewWidth),
                color = bgBase.copy(alpha = overlayAlphaSafe),
                shape = RoundedCornerShape((16 * scale).dp),
                border = BorderStroke(2.dp, accent.copy(alpha = overlayAlphaSafe.coerceAtLeast(0.50f)))
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = (14 * scale).dp,
                        vertical = (11 * scale).dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                if (showPlatformFare) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Uber • $sampleFare",
                            color = Color(0xFFF1F5F9),
                            fontWeight = FontWeight.Bold,
                            fontSize = (13.5f * scale).sp,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (showPassengerRating) {
                                Surface(
                                    color = Color(0xCC0F172A),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, ratingColor)
                                ) {
                                    Text(
                                        text = sampleRating,
                                        color = ratingColor,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = (10f * scale).sp,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Surface(
                                color = accent,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = badgeLabel,
                                    color = Color(0xFF0B0F14),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (10f * scale).sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                } else if (showPassengerRating) {
                    Text(
                        text = "Passageiro: $sampleRating",
                        color = ratingColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = (11.5f * scale).sp
                    )
                }

                if (showRsPerKm || showRsPerHour) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (showRsPerKm) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "GANHO / KM",
                                    color = Color(0xFF94A3B8),
                                    fontSize = (9.5f * scale).sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = sampleKm,
                                    color = accent,
                                    fontSize = (18f * scale).sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (showRsPerHour) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "GANHO / HORA",
                                    color = Color(0xFF94A3B8),
                                    fontSize = (9.5f * scale).sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = sampleHour,
                                    color = accent,
                                    fontSize = (18f * scale).sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                val details = buildList {
                    if (showDistanceTime) add("9,6 km • 22 min")
                    if (showNetProfit) add("Líq: $sampleNet (-R$ 6,24 desp)")
                }
                if (details.isNotEmpty()) {
                    Text(
                        text = details.joinToString(" • "),
                        color = Color(0xFFCBD5E1),
                        fontSize = (11.5f * scale).sp
                    )
                }

                if (showActions) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            modifier = Modifier.weight(1.1f),
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color(0xFF00E676))
                        ) {
                            Text(
                                text = "Aceita ✓",
                                color = Color(0xFF00E676),
                                fontSize = (10.5f * scale).sp,
                                modifier = Modifier.padding(vertical = 5.dp, horizontal = 6.dp)
                            )
                        }
                        Surface(
                            modifier = Modifier.weight(0.9f),
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color(0xFF334155))
                        ) {
                            Text(
                                text = "JSON",
                                color = Color(0xFFF1F5F9),
                                fontSize = (10.5f * scale).sp,
                                modifier = Modifier.padding(vertical = 5.dp, horizontal = 6.dp)
                            )
                        }
                        Surface(
                            modifier = Modifier.weight(0.9f),
                            color = Color(0xFF1E293B),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color(0xFF334155))
                        ) {
                            Text(
                                text = "Enviar",
                                color = Color(0xFFF1F5F9),
                                fontSize = (10.5f * scale).sp,
                                modifier = Modifier.padding(vertical = 5.dp, horizontal = 6.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "Arraste para mover • Toque para fechar",
                    color = Color(0xFFCBD5E1),
                    fontSize = (9.5f * scale).sp
                )
            }
        }
        }
    }
}

private data class PreviewSample(
    val accent: Color,
    val bgBase: Color,
    val badgeLabel: String,
    val sampleKm: String,
    val sampleHour: String,
    val sampleFare: String,
    val sampleNet: String,
    val sampleRating: String,
    val ratingColor: Color
)

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

private fun parsePositive(raw: String, fallback: Double): Double {
    val parsed = raw.trim().replace(",", ".").toDoubleOrNull()
    return if (parsed != null && parsed > 0.0) parsed else fallback
}

private fun parseNonNegative(raw: String, fallback: Double): Double {
    val parsed = raw.trim().replace(",", ".").toDoubleOrNull()
    return if (parsed != null && parsed >= 0.0) parsed else fallback
}
