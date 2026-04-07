package com.example.thingsboardiot.ui.dashboard

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.thingsboardiot.model.AlertEvent
import com.example.thingsboardiot.model.AlertSeverity
import com.example.thingsboardiot.model.DeviceAttribute
import com.example.thingsboardiot.model.DeviceInsights
import com.example.thingsboardiot.model.DeviceStatus
import com.example.thingsboardiot.model.IoTDevice
import com.example.thingsboardiot.model.RpcLogEntry
import com.example.thingsboardiot.model.ServerSettings
import com.example.thingsboardiot.model.TelemetryPoint
import kotlin.math.roundToInt

private data class NavItem(val label: String, val emoji: String)
private enum class DetailScreen { Diagnostics, Alert, QrScanner, QrShare }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThingsBoardApp(viewModel: ThingsBoardViewModel = viewModel()) {
    val state = viewModel.uiState
    var currentTab by rememberSaveable { mutableStateOf(0) }
    var detailScreen by rememberSaveable { mutableStateOf<DetailScreen?>(null) }
    var detailDeviceId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailAlertId by rememberSaveable { mutableStateOf<String?>(null) }
    val navItems = remember {
        listOf(
            NavItem("Огляд", "🏠"),
            NavItem("Пристрої", "🖥️"),
            NavItem("Тривоги", "🚨"),
            NavItem("Підключення", "⚙️")
        )
    }
    val selectedDevice = state.devices.firstOrNull { it.id == state.selectedDeviceId }
    val diagnosticsDevice = state.devices.firstOrNull { it.id == detailDeviceId } ?: selectedDevice
    val selectedAlert = state.alerts.firstOrNull { it.id == detailAlertId }
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(state.settings.notificationsEnabled) {
        val shouldRequest = state.settings.notificationsEnabled &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (shouldRequest) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val topBarTitle = when (detailScreen) {
        DetailScreen.Diagnostics -> diagnosticsDevice?.name ?: "Діагностика пристрою"
        DetailScreen.Alert -> selectedAlert?.title ?: "Тривога"
        DetailScreen.QrScanner -> "QR-вхід"
        DetailScreen.QrShare -> "QR для входу"
        null -> "Центр керування ThingsBoard"
    }
    val topBarSubtitle = when (detailScreen) {
        DetailScreen.Diagnostics -> "Окремий екран детальної діагностики та аналізу"
        DetailScreen.Alert -> "Окремий екран тривоги з повним контекстом"
        DetailScreen.QrScanner -> "Сканування QR-коду з даними для входу"
        DetailScreen.QrShare -> "Покажіть цей QR-код для швидкого входу на іншому телефоні"
        null -> state.statusMessage
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(topBarTitle)
                        Text(
                            text = topBarSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    if (detailScreen != null) {
                        OutlinedButton(onClick = {
                            detailScreen = null
                            detailDeviceId = null
                            detailAlertId = null
                        }) {
                            Text("Назад")
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (detailScreen == null) {
                NavigationBar {
                    navItems.forEachIndexed { index, item ->
                        NavigationBarItem(
                            selected = currentTab == index,
                            onClick = { currentTab = index },
                            icon = { Text(item.emoji) },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        when (detailScreen) {
            DetailScreen.Diagnostics -> {
                if (diagnosticsDevice != null) {
                    Column(modifier = Modifier.padding(innerPadding)) {
                        DetailedDiagnosticsScreen(
                            device = diagnosticsDevice,
                            insights = state.deviceInsights,
                            alerts = state.alerts,
                            rpcMethod = state.rpcMethod,
                            rpcParams = state.rpcParams,
                            rpcResult = state.rpcResult,
                            rpcLogs = state.rpcLogs,
                            attributeKey = state.attributeKey,
                            attributeValue = state.attributeValue,
                            attributeScope = state.attributeScope,
                            isInsightsLoading = state.isInsightsLoading,
                            isSendingRpc = state.isSendingRpc,
                            isSavingAttribute = state.isSavingAttribute,
                            onRpcMethodChange = viewModel::setRpcMethod,
                            onRpcParamsChange = viewModel::setRpcParams,
                            onAttributeKeyChange = viewModel::setAttributeKey,
                            onAttributeValueChange = viewModel::setAttributeValue,
                            onAttributeScopeChange = viewModel::setAttributeScope,
                            onAttributePick = viewModel::loadAttributeIntoEditor,
                            onSaveAttribute = viewModel::saveAttributeForSelectedDevice,
                            onSendRpc = viewModel::sendRpcToSelectedDevice,
                            onOpenAlert = { alertId ->
                                detailScreen = DetailScreen.Alert
                                detailAlertId = alertId
                            }
                        )
                    }
                } else {
                    Column(modifier = Modifier.padding(innerPadding).padding(16.dp)) {
                        EmptyStateCard(
                            title = "Пристрій недоступний",
                            description = "Не вдалося завантажити дані для окремого екрана діагностики."
                        )
                    }
                }
            }

            DetailScreen.Alert -> {
                if (selectedAlert != null) {
                    Column(modifier = Modifier.padding(innerPadding)) {
                        DetailedAlertScreen(
                            alert = selectedAlert,
                            relatedDevice = state.devices.firstOrNull {
                                selectedAlert.sourceName.equals(it.name, ignoreCase = true) ||
                                    selectedAlert.sourceName.contains(it.name, ignoreCase = true)
                            },
                            onAcknowledge = { viewModel.acknowledgeAlert(selectedAlert.id) },
                            onOpenDiagnostics = { deviceId ->
                                viewModel.selectDevice(deviceId)
                                detailScreen = DetailScreen.Diagnostics
                                detailDeviceId = deviceId
                            }
                        )
                    }
                } else {
                    Column(modifier = Modifier.padding(innerPadding).padding(16.dp)) {
                        EmptyStateCard(
                            title = "Тривогу не знайдено",
                            description = "Можливо, вона вже зникла після останньої синхронізації."
                        )
                    }
                }
            }

            DetailScreen.QrScanner -> {
                Column(modifier = Modifier.padding(innerPadding)) {
                    QrScannerScreen(
                        scanError = state.validationErrors.qrCode,
                        onQrDetected = { rawValue ->
                            val success = viewModel.applyQrLoginPayload(rawValue)
                            if (success) {
                                viewModel.connect()
                                detailScreen = null
                            }
                            success
                        }
                    )
                }
            }

            DetailScreen.QrShare -> {
                Column(modifier = Modifier.padding(innerPadding)) {
                    QrShareScreen(settings = state.settings)
                }
            }

            null -> when (currentTab) {
            0 -> DashboardScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                state = state,
                selectedDevice = selectedDevice,
                onRefresh = viewModel::refresh,
                onReconnect = viewModel::reconnect,
                onOpenDiagnostics = {
                    selectedDevice?.let {
                        viewModel.selectDevice(it.id)
                        detailDeviceId = it.id
                        detailScreen = DetailScreen.Diagnostics
                    }
                },
                onOpenAlerts = {
                    currentTab = 2
                }
            )

            1 -> DevicesScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                state = state,
                selectedDevice = selectedDevice,
                onSearchChange = viewModel::setSearchQuery,
                onFilterChange = viewModel::setStatusFilter,
                onSelectDevice = viewModel::selectDevice,
                onRefresh = viewModel::refresh,
                onRpcMethodChange = viewModel::setRpcMethod,
                onRpcParamsChange = viewModel::setRpcParams,
                onSendRpc = viewModel::sendRpcToSelectedDevice,
                onAttributeKeyChange = viewModel::setAttributeKey,
                onAttributeValueChange = viewModel::setAttributeValue,
                onAttributeScopeChange = viewModel::setAttributeScope,
                onAttributePick = viewModel::loadAttributeIntoEditor,
                onSaveAttribute = viewModel::saveAttributeForSelectedDevice,
                onOpenDiagnostics = { deviceId ->
                    viewModel.selectDevice(deviceId)
                    detailDeviceId = deviceId
                    detailScreen = DetailScreen.Diagnostics
                }
            )

            2 -> AlertsScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                state = state,
                onSearchChange = viewModel::setAlertSearchQuery,
                onFilterChange = viewModel::setAlertFilter,
                onAcknowledge = viewModel::acknowledgeAlert,
                onOpenAlert = { alertId ->
                    detailAlertId = alertId
                    detailScreen = DetailScreen.Alert
                }
            )

            else -> SettingsScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                settings = state.settings,
                recentProfiles = state.recentProfiles,
                isConnected = state.isConnected,
                isLoading = state.isLoading,
                lastUpdated = state.lastUpdated,
                validationErrors = state.validationErrors,
                onSettingsChange = viewModel::updateSettings,
                onApplyRecentProfile = viewModel::applyRecentProfile,
                onRemoveRecentProfile = viewModel::removeRecentProfile,
                onConnect = viewModel::connect,
                onDisconnect = viewModel::disconnect,
                onRefresh = viewModel::refresh,
                onOpenQrScanner = { detailScreen = DetailScreen.QrScanner },
                onOpenQrShare = { detailScreen = DetailScreen.QrShare }
            )
            }
        }
    }
}

@Composable
private fun DashboardScreen(
    modifier: Modifier = Modifier,
    state: ThingsBoardUiState,
    selectedDevice: IoTDevice?,
    onRefresh: () -> Unit,
    onReconnect: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenAlerts: () -> Unit
) {
    val devices = state.devices
    val alerts = state.filteredAlerts()
    val onlineCount = devices.count { it.status == DeviceStatus.Online }
    val offlineCount = devices.count { it.status == DeviceStatus.Offline }
    val warningCount = devices.count { it.status == DeviceStatus.Warning }
    val averageTemperature = devices.mapNotNull { it.temperature }.average().takeIf { !it.isNaN() }?.roundToInt() ?: 0
    val averageBattery = devices.mapNotNull { it.battery }.average().takeIf { !it.isNaN() }?.roundToInt() ?: 0
    val criticalAlerts = state.alerts.count { it.severity == AlertSeverity.Critical && !it.isAcknowledged }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ConnectionCard(
            settings = state.settings,
            isConnected = state.isConnected,
            isLoading = state.isLoading,
            onlineCount = onlineCount,
            totalCount = devices.size,
            lastUpdated = state.lastUpdated
        )

        Text("Оперативний зріз", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(
                modifier = Modifier.weight(1f),
                title = "Активні пристрої",
                value = "$onlineCount/${devices.size}",
                note = "Доступні вузли мережі",
                color = Color(0xFF2E7D32)
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                title = "Критичні тривоги",
                value = criticalAlerts.toString(),
                note = "Потрібна реакція оператора",
                color = Color(0xFFC62828)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(
                modifier = Modifier.weight(1f),
                title = "Сер. температура",
                value = "$averageTemperature°C",
                note = "По всіх зонах",
                color = Color(0xFF1565C0)
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                title = "Сер. заряд",
                value = "$averageBattery%",
                note = "$warningCount вузлів потребують уваги",
                color = Color(0xFF6A1B9A)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(
                modifier = Modifier.weight(1f),
                title = "Офлайн",
                value = offlineCount.toString(),
                note = "Пристрої без зв'язку",
                color = Color(0xFF5D4037)
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                title = "Аналітика",
                value = state.deviceInsights.lastLoaded,
                note = "Останні дані вибраного пристрою",
                color = Color(0xFF00897B)
            )
        }

        Text("Швидкі дії", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FilledTonalButton(onClick = onRefresh, modifier = Modifier.weight(1f), enabled = state.isConnected && !state.isLoading) {
                Text("Оновити зараз")
            }
            FilledTonalButton(onClick = onReconnect, modifier = Modifier.weight(1f), enabled = !state.isLoading) {
                Text("Перепідключити")
            }
        }

        DashboardStatisticsSection(
            devices = state.devices,
            alerts = state.alerts,
            onOpenDevices = onOpenDiagnostics,
            onOpenAlerts = onOpenAlerts
        )

        if (selectedDevice != null) {
            OutlinedButton(onClick = onOpenDiagnostics, modifier = Modifier.fillMaxWidth()) {
                Text("Відкрити окремий екран діагностики")
            }
            DeviceDetailPanel(
                device = selectedDevice,
                insights = state.deviceInsights,
                isInsightsLoading = state.isInsightsLoading,
                rpcMethod = state.rpcMethod,
                rpcParams = state.rpcParams,
                rpcResult = state.rpcResult,
                rpcLogs = state.rpcLogs,
                attributeKey = state.attributeKey,
                attributeValue = state.attributeValue,
                attributeScope = state.attributeScope,
                isSendingRpc = state.isSendingRpc,
                isSavingAttribute = state.isSavingAttribute,
                onRpcMethodChange = {},
                onRpcParamsChange = {},
                onAttributeKeyChange = {},
                onAttributeValueChange = {},
                onAttributeScopeChange = {},
                onAttributePick = {},
                onSaveAttribute = null,
                onSendRpc = null,
                compact = true
            )
        } else {
            EmptyStateCard(
                title = "Дані ще не завантажені",
                description = "Після авторизації тут з'явиться діагностика вибраного пристрою."
            )
        }

        Text("Останні події", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (alerts.isEmpty()) {
            EmptyStateCard(
                title = "Немає подій для показу",
                description = "Після синхронізації тут з'являться тривоги та службові повідомлення з сервера ThingsBoard."
            )
        } else {
            alerts.take(3).forEach { alert ->
                AlertRow(alert = alert)
            }
        }
    }
}

@Composable
private fun DevicesScreen(
    modifier: Modifier = Modifier,
    state: ThingsBoardUiState,
    selectedDevice: IoTDevice?,
    onSearchChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onSelectDevice: (String) -> Unit,
    onRefresh: () -> Unit,
    onRpcMethodChange: (String) -> Unit,
    onRpcParamsChange: (String) -> Unit,
    onSendRpc: () -> Unit,
    onAttributeKeyChange: (String) -> Unit,
    onAttributeValueChange: (String) -> Unit,
    onAttributeScopeChange: (String) -> Unit,
    onAttributePick: (DeviceAttribute) -> Unit,
    onSaveAttribute: () -> Unit,
    onOpenDiagnostics: (String) -> Unit
) {
    val filteredDevices = state.filteredDevices()

    LazyColumn(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Пристрої", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Пошук, аналітика, атрибути та RPC-команди для реальних пристроїв ThingsBoard.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Пошук за назвою, типом або зоною") },
                singleLine = true
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = state.statusFilter == "ALL", onClick = { onFilterChange("ALL") }, label = { Text("Усі") })
                FilterChip(selected = state.statusFilter == "ONLINE", onClick = { onFilterChange("ONLINE") }, label = { Text("Онлайн") })
                FilterChip(selected = state.statusFilter == "WARNING", onClick = { onFilterChange("WARNING") }, label = { Text("Увага") })
                FilterChip(selected = state.statusFilter == "OFFLINE", onClick = { onFilterChange("OFFLINE") }, label = { Text("Офлайн") })
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(onClick = onRefresh, enabled = state.isConnected && !state.isLoading) {
                Text("Оновити список із сервера")
            }
        }

        items(filteredDevices, key = { it.id }) { device ->
            DeviceRow(
                device = device,
                isSelected = device.id == state.selectedDeviceId,
                onSelect = { onSelectDevice(device.id) },
                onOpenDiagnostics = { onOpenDiagnostics(device.id) }
            )
        }

        item {
            if (selectedDevice != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Розширена картка пристрою", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                DeviceDetailPanel(
                    device = selectedDevice,
                    insights = state.deviceInsights,
                    isInsightsLoading = state.isInsightsLoading,
                    rpcMethod = state.rpcMethod,
                    rpcParams = state.rpcParams,
                    rpcResult = state.rpcResult,
                    rpcLogs = state.rpcLogs,
                    attributeKey = state.attributeKey,
                    attributeValue = state.attributeValue,
                    attributeScope = state.attributeScope,
                    isSendingRpc = state.isSendingRpc,
                    isSavingAttribute = state.isSavingAttribute,
                    onRpcMethodChange = onRpcMethodChange,
                    onRpcParamsChange = onRpcParamsChange,
                    onAttributeKeyChange = onAttributeKeyChange,
                    onAttributeValueChange = onAttributeValueChange,
                    onAttributeScopeChange = onAttributeScopeChange,
                    onAttributePick = onAttributePick,
                    onSaveAttribute = onSaveAttribute,
                    onSendRpc = onSendRpc,
                    compact = false
                )
            } else {
                Spacer(modifier = Modifier.height(8.dp))
                EmptyStateCard(
                    title = "Пристрої відсутні",
                    description = "Після успішної авторизації тут відобразяться реальні пристрої з ThingsBoard."
                )
            }
        }
    }
}

@Composable
private fun AlertsScreen(
    modifier: Modifier = Modifier,
    state: ThingsBoardUiState,
    onSearchChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onAcknowledge: (String) -> Unit,
    onOpenAlert: (String) -> Unit
) {
    val alerts = state.filteredAlerts()
    val critical = state.alerts.count { it.severity == AlertSeverity.Critical && !it.isAcknowledged }
    val warning = state.alerts.count { it.severity == AlertSeverity.Warning && !it.isAcknowledged }
    val info = state.alerts.count { it.severity == AlertSeverity.Info }

    LazyColumn(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Тривоги та журнал подій", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard(modifier = Modifier.weight(1f), title = "Критично", value = critical.toString(), note = "Потрібно реагувати", color = Color(0xFFC62828))
                MetricCard(modifier = Modifier.weight(1f), title = "Попередження", value = warning.toString(), note = "Планова перевірка", color = Color(0xFFEF6C00))
                MetricCard(modifier = Modifier.weight(1f), title = "Інфо", value = info.toString(), note = "Службові події", color = Color(0xFF1565C0))
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = state.alertSearchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Пошук по тривогах") },
                singleLine = true
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = state.alertFilter == "ACTIVE", onClick = { onFilterChange("ACTIVE") }, label = { Text("Активні") })
                FilterChip(selected = state.alertFilter == "ACK", onClick = { onFilterChange("ACK") }, label = { Text("Підтверджені") })
                FilterChip(selected = state.alertFilter == "CRITICAL", onClick = { onFilterChange("CRITICAL") }, label = { Text("Критичні") })
                FilterChip(selected = state.alertFilter == "ALL", onClick = { onFilterChange("ALL") }, label = { Text("Усі") })
            }
            if (state.isLoading) {
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        items(alerts, key = { it.id }) { alert ->
            AlertRow(alert = alert, onAcknowledge = { onAcknowledge(alert.id) }, onOpen = { onOpenAlert(alert.id) })
        }

        if (alerts.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Тривоги не знайдені",
                    description = "Спробуйте змінити фільтр або оновити дані із сервера ThingsBoard."
                )
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier = Modifier,
    settings: ServerSettings,
    recentProfiles: List<com.example.thingsboardiot.model.RecentServerProfile>,
    isConnected: Boolean,
    isLoading: Boolean,
    lastUpdated: String,
    validationErrors: com.example.thingsboardiot.model.SettingsValidationErrors,
    onSettingsChange: ((ServerSettings) -> ServerSettings) -> Unit,
    onApplyRecentProfile: (com.example.thingsboardiot.model.RecentServerProfile) -> Unit,
    onRemoveRecentProfile: (String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenQrShare: () -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Параметри підключення", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            text = "Профіль сервера зберігається локально, а тема застосунку автоматично підлаштовується під тему пристрою.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        AssistChip(onClick = {}, label = { Text("Автотема: світла або темна за системою") })
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onOpenQrScanner, modifier = Modifier.weight(1f)) {
                Text("Увійти через QR-код")
            }
            OutlinedButton(onClick = onOpenQrShare, modifier = Modifier.weight(1f)) {
                Text("Показати свій QR")
            }
        }

        validationErrors.qrCode?.let { qrError ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Text(
                    text = qrError,
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }

        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = settings.serverUrl,
                    onValueChange = { newValue -> onSettingsChange { current -> current.copy(serverUrl = newValue) } },
                    modifier = Modifier.fillMaxWidth(),
                    isError = validationErrors.serverUrl != null,
                    label = { Text("URL сервера") },
                    placeholder = { Text("https://your-thingsboard.example.com") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    supportingText = {
                        validationErrors.serverUrl?.let { Text(it) }
                    }
                )
                OutlinedTextField(
                    value = settings.username,
                    onValueChange = { newValue -> onSettingsChange { current -> current.copy(username = newValue) } },
                    modifier = Modifier.fillMaxWidth(),
                    isError = validationErrors.username != null,
                    label = { Text("Логін") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    supportingText = {
                        validationErrors.username?.let { Text(it) }
                    }
                )
                OutlinedTextField(
                    value = settings.password,
                    onValueChange = { newValue -> onSettingsChange { current -> current.copy(password = newValue) } },
                    modifier = Modifier.fillMaxWidth(),
                    isError = validationErrors.password != null,
                    label = { Text("Пароль") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        capitalization = KeyboardCapitalization.None
                    ),
                    supportingText = {
                        validationErrors.password?.let { Text(it) }
                    }
                )

                Text("Інтервал оновлення: ${settings.refreshIntervalSec.roundToInt()} с")
                LinearProgressIndicator(
                    progress = { settings.refreshIntervalSec / 120f },
                    modifier = Modifier.fillMaxWidth()
                )
                androidx.compose.material3.Slider(
                    value = settings.refreshIntervalSec,
                    onValueChange = { newValue -> onSettingsChange { current -> current.copy(refreshIntervalSec = newValue) } },
                    valueRange = 10f..120f
                )

                SettingSwitch(
                    title = "Сповіщення",
                    subtitle = "Показувати критичні події у вкладках огляду та тривог",
                    checked = settings.notificationsEnabled,
                    onCheckedChange = { checkedValue ->
                        onSettingsChange { current -> current.copy(notificationsEnabled = checkedValue) }
                    }
                )
                SettingSwitch(
                    title = "Автоперепідключення",
                    subtitle = "Повторювати авторизацію, якщо сервер тимчасово недоступний",
                    checked = settings.autoReconnect,
                    onCheckedChange = { checkedValue ->
                        onSettingsChange { current -> current.copy(autoReconnect = checkedValue) }
                    }
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Розширений режим", fontWeight = FontWeight.SemiBold)
                Text("Доступні історія телеметрії, редагування атрибутів, RPC-команди та журнал виконання RPC.")
                Text("Останнє успішне оновлення: $lastUpdated")
            }
        }

        if (recentProfiles.isNotEmpty()) {
            Text("Останні успішні профілі", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            recentProfiles.forEach { profile ->
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(profile.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${profile.username} • ${profile.serverUrl}")
                        Text("Останній вхід: ${profile.lastUsed}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { onApplyRecentProfile(profile) }, modifier = Modifier.weight(1f)) {
                                Text("Використати")
                            }
                            OutlinedButton(onClick = { onRemoveRecentProfile(profile.id) }, modifier = Modifier.weight(1f)) {
                                Text("Забути")
                            }
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onConnect, modifier = Modifier.weight(1f), enabled = !isLoading) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(if (isConnected) "Підключити знову" else "Підключитися")
            }
            OutlinedButton(onClick = if (isConnected) onDisconnect else onRefresh, modifier = Modifier.weight(1f), enabled = !isLoading) {
                Text(if (isConnected) "Відключитися" else "Оновити")
            }
        }
    }
}

@Composable
private fun ConnectionCard(
    settings: ServerSettings,
    isConnected: Boolean,
    isLoading: Boolean,
    onlineCount: Int,
    totalCount: Int,
    lastUpdated: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(
                            color = when {
                                isLoading -> Color(0xFFEF6C00)
                                isConnected -> Color(0xFF2E7D32)
                                else -> Color(0xFFC62828)
                            },
                            shape = CircleShape
                        )
                )
                Text(
                    text = when {
                        isLoading -> "Виконується обмін із сервером"
                        isConnected -> "Реальне підключення активне"
                        else -> "Сервер не підключено"
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text("Сервер: ${settings.serverUrl.ifBlank { "не вказано" }}", style = MaterialTheme.typography.bodyMedium)
            Text("Користувач: ${settings.username.ifBlank { "не вказано" }}", style = MaterialTheme.typography.bodyMedium)
            Text("Доступно пристроїв: $onlineCount з $totalCount", style = MaterialTheme.typography.bodyMedium)
            AssistChip(onClick = {}, label = { Text("Оновлення кожні ${settings.refreshIntervalSec.roundToInt()} с") })
            Text("Останнє оновлення: $lastUpdated", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MetricCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    note: String,
    color: Color
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(value, style = MaterialTheme.typography.headlineSmall, color = color, fontWeight = FontWeight.Bold)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DeviceRow(
    device: IoTDevice,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    val accentColor = when (device.status) {
        DeviceStatus.Online -> Color(0xFF2E7D32)
        DeviceStatus.Warning -> Color(0xFFEF6C00)
        DeviceStatus.Offline -> Color(0xFFC62828)
    }

    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        border = CardDefaults.outlinedCardBorder(enabled = true).copy(width = if (isSelected) 2.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(device.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("${device.type} • ${device.room}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusBadge(text = device.status.label, color = accentColor)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = {}, label = { Text(device.temperature?.let { "$it°C" } ?: "T: --") })
                AssistChip(onClick = {}, label = { Text(device.humidity?.let { "$it% RH" } ?: "H: --") })
                AssistChip(onClick = {}, label = { Text(device.battery?.let { "Батарея $it%" } ?: "Батарея: --") })
            }

            OutlinedButton(onClick = onOpenDiagnostics, modifier = Modifier.fillMaxWidth()) {
                Text("Повна діагностика")
            }

            Text("Остання синхронізація: ${device.lastSync}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun DeviceDetailPanel(
    device: IoTDevice,
    insights: DeviceInsights,
    isInsightsLoading: Boolean,
    rpcMethod: String,
    rpcParams: String,
    rpcResult: String,
    rpcLogs: List<RpcLogEntry>,
    attributeKey: String,
    attributeValue: String,
    attributeScope: String,
    isSendingRpc: Boolean,
    isSavingAttribute: Boolean,
    onRpcMethodChange: (String) -> Unit,
    onRpcParamsChange: (String) -> Unit,
    onAttributeKeyChange: (String) -> Unit,
    onAttributeValueChange: (String) -> Unit,
    onAttributeScopeChange: (String) -> Unit,
    onAttributePick: (DeviceAttribute) -> Unit,
    onSaveAttribute: (() -> Unit)?,
    onSendRpc: (() -> Unit)?,
    compact: Boolean
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Діагностика: ${device.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            HorizontalDivider()
            DetailProgress(label = "Заряд батареї", value = (device.battery ?: 0) / 100f, caption = device.battery?.let { "$it%" } ?: "--")
            DetailProgress(label = "Якість сигналу", value = (device.signal ?: 0) / 100f, caption = device.signal?.let { "$it%" } ?: "--")
            DetailProgress(label = "Вологість", value = (device.humidity ?: 0) / 100f, caption = device.humidity?.let { "$it%" } ?: "--")
            Text(
                text = when (device.status) {
                    DeviceStatus.Online -> "Стан стабільний. Канал зв'язку з пристроєм працює нормально."
                    DeviceStatus.Warning -> "Є відхилення параметрів. Перевірте телеметрію та порогові значення."
                    DeviceStatus.Offline -> "Зв'язок втрачено. Перевірте живлення, шлюз та доступ до мережі."
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isInsightsLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            TelemetryHistorySection(insights = insights)
            AttributesSection(
                attributes = insights.attributes,
                compact = compact,
                attributeKey = attributeKey,
                attributeValue = attributeValue,
                attributeScope = attributeScope,
                isSavingAttribute = isSavingAttribute,
                onAttributeKeyChange = onAttributeKeyChange,
                onAttributeValueChange = onAttributeValueChange,
                onAttributeScopeChange = onAttributeScopeChange,
                onAttributePick = onAttributePick,
                onSaveAttribute = onSaveAttribute
            )

            if (!compact && onSendRpc != null) {
                RpcCommandSection(
                    rpcMethod = rpcMethod,
                    rpcParams = rpcParams,
                    rpcResult = rpcResult,
                    rpcLogs = rpcLogs,
                    isSendingRpc = isSendingRpc,
                    onRpcMethodChange = onRpcMethodChange,
                    onRpcParamsChange = onRpcParamsChange,
                    onSendRpc = onSendRpc
                )
            }
        }
    }
}

@Composable
internal fun TelemetryHistorySection(insights: DeviceInsights) {
    Text("Історія телеметрії", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    if (insights.history.isEmpty()) {
        EmptyStateCard(
            title = "Немає історії",
            description = "Сервер ще не повернув історичні точки телеметрії для цього пристрою."
        )
        return
    }

    val entries = listOf(
        "temperature" to "Температура",
        "humidity" to "Вологість",
        "battery" to "Батарея",
        "signal" to "Сигнал",
        "rssi" to "RSSI"
    )

    entries.forEach { (key, label) ->
        val points = insights.history[key].orEmpty()
        if (points.isNotEmpty()) {
            HistoryChartCard(title = label, points = points)
        }
    }
}

@Composable
private fun HistoryChartCard(title: String, points: List<TelemetryPoint>) {
    val maxValue = points.maxOfOrNull { it.value }?.coerceAtLeast(1f) ?: 1f

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text(points.lastOrNull()?.let { String.format("%.1f", it.value) } ?: "--")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                points.takeLast(12).forEach { point ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((72f * (point.value / maxValue).coerceIn(0.08f, 1f)).dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(points.firstOrNull()?.label ?: "--", style = MaterialTheme.typography.bodySmall)
                Text(points.lastOrNull()?.label ?: "--", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun AttributesSection(
    attributes: List<DeviceAttribute>,
    compact: Boolean,
    attributeKey: String,
    attributeValue: String,
    attributeScope: String,
    isSavingAttribute: Boolean,
    onAttributeKeyChange: (String) -> Unit,
    onAttributeValueChange: (String) -> Unit,
    onAttributeScopeChange: (String) -> Unit,
    onAttributePick: (DeviceAttribute) -> Unit,
    onSaveAttribute: (() -> Unit)?
) {
    Text("Атрибути пристрою", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    if (attributes.isEmpty() && compact) {
        EmptyStateCard(
            title = "Атрибути не знайдені",
            description = "Сервер не повернув атрибути для вибраного пристрою."
        )
        return
    }

    if (!compact && onSaveAttribute != null) {
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Редактор атрибутів", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = attributeKey,
                    onValueChange = onAttributeKeyChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Ключ атрибута") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = attributeValue,
                    onValueChange = onAttributeValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Значення") }
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(selected = attributeScope == "SERVER_SCOPE", onClick = { onAttributeScopeChange("SERVER_SCOPE") }, label = { Text("SERVER_SCOPE") })
                    FilterChip(selected = attributeScope == "SHARED_SCOPE", onClick = { onAttributeScopeChange("SHARED_SCOPE") }, label = { Text("SHARED_SCOPE") })
                }
                Button(onClick = onSaveAttribute, enabled = !isSavingAttribute, modifier = Modifier.fillMaxWidth()) {
                    if (isSavingAttribute) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text("Зберегти атрибут на сервері")
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        attributes.take(if (compact) 4 else 10).forEach { attribute ->
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onAttributePick(attribute) }
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(attribute.key, fontWeight = FontWeight.SemiBold)
                    Text(attribute.value, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Scope: ${attribute.scope}", style = MaterialTheme.typography.bodySmall)
                    Text("Оновлено: ${attribute.lastUpdated}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
internal fun RpcCommandSection(
    rpcMethod: String,
    rpcParams: String,
    rpcResult: String,
    rpcLogs: List<RpcLogEntry>,
    isSendingRpc: Boolean,
    onRpcMethodChange: (String) -> Unit,
    onRpcParamsChange: (String) -> Unit,
    onSendRpc: () -> Unit
) {
    Text("RPC-команди", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = rpcMethod,
                onValueChange = onRpcMethodChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("RPC метод") },
                placeholder = { Text("reboot або setValue") },
                singleLine = true
            )
            OutlinedTextField(
                value = rpcParams,
                onValueChange = onRpcParamsChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Параметри JSON") },
                minLines = 4
            )
            Button(onClick = onSendRpc, enabled = !isSendingRpc, modifier = Modifier.fillMaxWidth()) {
                if (isSendingRpc) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Надіслати RPC")
            }
            if (rpcResult.isNotBlank()) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Відповідь сервера", fontWeight = FontWeight.SemiBold)
                        Text(rpcResult, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (rpcLogs.isNotEmpty()) {
                Text("Журнал RPC", fontWeight = FontWeight.SemiBold)
                rpcLogs.forEach { log ->
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(log.method, fontWeight = FontWeight.SemiBold)
                            Text(log.timestamp, style = MaterialTheme.typography.bodySmall)
                            Text(log.payload, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = log.result,
                                color = if (log.isSuccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailProgress(label: String, value: Float, caption: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f))
            Text(caption, fontWeight = FontWeight.SemiBold)
        }
        LinearProgressIndicator(progress = { value.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun AlertRow(alert: AlertEvent, onAcknowledge: (() -> Unit)? = null, onOpen: (() -> Unit)? = null) {
    val accentColor = when (alert.severity) {
        AlertSeverity.Critical -> Color(0xFFC62828)
        AlertSeverity.Warning -> Color(0xFFEF6C00)
        AlertSeverity.Info -> Color(0xFF1565C0)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onOpen != null) Modifier.clickable(onClick = onOpen) else Modifier),
        colors = CardDefaults.cardColors(containerColor = accentColor.copy(alpha = 0.10f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = alert.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                StatusBadge(
                    text = if (alert.isAcknowledged) "Підтверджено" else alert.severity.label,
                    color = if (alert.isAcknowledged) Color(0xFF2E7D32) else accentColor
                )
            }
            Text("Джерело: ${alert.sourceName}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(alert.description)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Час: ${alert.timestamp}",
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!alert.isAcknowledged && onAcknowledge != null) {
                    OutlinedButton(onClick = onAcknowledge) {
                        Text("Підтвердити")
                    }
                }
            }
        }
    }
}

@Composable
internal fun StatusBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.15f)
    ) {
        Text(
            text = text,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun EmptyStateCard(title: String, description: String) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
