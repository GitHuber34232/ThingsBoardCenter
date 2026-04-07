package com.example.thingsboardiot.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.thingsboardiot.model.AlertEvent
import com.example.thingsboardiot.model.AlertSeverity
import com.example.thingsboardiot.model.DeviceAttribute
import com.example.thingsboardiot.model.DeviceInsights
import com.example.thingsboardiot.model.DeviceStatus
import com.example.thingsboardiot.model.IoTDevice
import com.example.thingsboardiot.model.RpcLogEntry
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class DeviceMetricSummary(
    val title: String,
    val current: String,
    val average: String,
    val min: String,
    val max: String,
    val trend: String
)

internal data class DeviceActivityAnalysis(
    val headline: String,
    val highlights: List<String>,
    val metrics: List<DeviceMetricSummary>
)

@Composable
internal fun DashboardStatisticsSection(
    devices: List<IoTDevice>,
    alerts: List<AlertEvent>,
    onOpenDevices: () -> Unit,
    onOpenAlerts: () -> Unit
) {
    val activeAlerts = alerts.count { !it.isAcknowledged }
    val avgHumidity = devices.mapNotNull { it.humidity }.average().takeIf { !it.isNaN() }?.roundToInt() ?: 0
    val avgSignal = devices.mapNotNull { it.signal }.average().takeIf { !it.isNaN() }?.roundToInt() ?: 0
    val lowBattery = devices.count { (it.battery ?: 100) <= 20 }
    val offline = devices.count { it.status == DeviceStatus.Offline }
    val onlineShare = if (devices.isEmpty()) 0 else ((devices.count { it.status == DeviceStatus.Online } * 100f) / devices.size).roundToInt()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Загальна та середня статистика", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatisticCard(modifier = Modifier.weight(1f), title = "Онлайн покриття", value = "$onlineShare%", description = "Частка стабільно доступних вузлів", color = Color(0xFF2E7D32))
            StatisticCard(modifier = Modifier.weight(1f), title = "Сер. вологість", value = "$avgHumidity%", description = "Середнє по доступній телеметрії", color = Color(0xFF1565C0))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatisticCard(modifier = Modifier.weight(1f), title = "Сер. сигнал", value = "$avgSignal%", description = "Якість каналу зв'язку", color = Color(0xFF6A1B9A))
            StatisticCard(modifier = Modifier.weight(1f), title = "Активні тривоги", value = activeAlerts.toString(), description = "$offline офлайн, $lowBattery з низьким зарядом", color = Color(0xFFC62828))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onOpenDevices, modifier = Modifier.weight(1f)) {
                Text("Перейти до діагностики")
            }
            OutlinedButton(onClick = onOpenAlerts, modifier = Modifier.weight(1f)) {
                Text("Відкрити тривоги")
            }
        }
    }
}

@Composable
internal fun DetailedDiagnosticsScreen(
    device: IoTDevice,
    insights: DeviceInsights,
    alerts: List<AlertEvent>,
    rpcMethod: String,
    rpcParams: String,
    rpcResult: String,
    rpcLogs: List<RpcLogEntry>,
    attributeKey: String,
    attributeValue: String,
    attributeScope: String,
    isInsightsLoading: Boolean,
    isSendingRpc: Boolean,
    isSavingAttribute: Boolean,
    onRpcMethodChange: (String) -> Unit,
    onRpcParamsChange: (String) -> Unit,
    onAttributeKeyChange: (String) -> Unit,
    onAttributeValueChange: (String) -> Unit,
    onAttributeScopeChange: (String) -> Unit,
    onAttributePick: (DeviceAttribute) -> Unit,
    onSaveAttribute: () -> Unit,
    onSendRpc: () -> Unit,
    onOpenAlert: (String) -> Unit
) {
    val relatedAlerts = remember(device.id, device.name, alerts) {
        alerts.filter { alert ->
            alert.sourceName.equals(device.name, ignoreCase = true) || alert.sourceName.contains(device.name, ignoreCase = true)
        }
    }
    val analysis = remember(device.id, insights.history, alerts) {
        buildDeviceActivityAnalysis(device = device, insights = insights, alerts = relatedAlerts)
    }

    LazyColumn(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DiagnosticsSummaryCard(device = device, alerts = relatedAlerts)
        }
        item {
            RecentActivityCard(analysis = analysis)
        }
        item {
            Text("Детальна статистика за останній період", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        items(analysis.metrics, key = { it.title }) { metric ->
            MetricDetailCard(metric = metric)
        }
        item {
            if (relatedAlerts.isEmpty()) {
                EmptyStateCard(
                    title = "Немає пов'язаних тривог",
                    description = "За останню синхронізацію сервер не повернув тривоги саме для цього пристрою."
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Окремий екран тривог для пристрою", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    relatedAlerts.take(5).forEach { alert ->
                        AlertRow(alert = alert, onAcknowledge = null, onOpen = { onOpenAlert(alert.id) })
                    }
                }
            }
        }
        item {
            if (isInsightsLoading) {
                Text("Завантаження діагностики...", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TelemetryHistorySection(insights = insights)
        }
        item {
            AttributesSection(
                attributes = insights.attributes,
                compact = false,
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
        }
        item {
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

@Composable
internal fun DetailedAlertScreen(
    alert: AlertEvent,
    relatedDevice: IoTDevice?,
    onAcknowledge: () -> Unit,
    onOpenDiagnostics: ((String) -> Unit)?
) {
    LazyColumn(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AlertRow(alert = alert, onAcknowledge = if (alert.isAcknowledged) null else onAcknowledge)
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Контекст тривоги", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Рівень: ${alert.severity.label}")
                    Text("Час виникнення: ${alert.timestamp}")
                    Text("Стан: ${if (alert.isAcknowledged) "Підтверджено оператором" else "Потребує реакції"}")
                    Text("Деталі: ${alert.description}")
                }
            }
        }
        item {
            if (relatedDevice != null && onOpenDiagnostics != null) {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Пов'язаний пристрій", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${relatedDevice.name} • ${relatedDevice.type}")
                        Text("Зона: ${relatedDevice.room}")
                        Button(onClick = { onOpenDiagnostics(relatedDevice.id) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Відкрити детальну діагностику")
                        }
                    }
                }
            } else {
                EmptyStateCard(
                    title = "Пристрій не зіставлено",
                    description = "Тривога доступна, але застосунок не зміг однозначно визначити відповідний пристрій у поточному списку."
                )
            }
        }
    }
}

@Composable
private fun DiagnosticsSummaryCard(device: IoTDevice, alerts: List<AlertEvent>) {
    val statusColor = when (device.status) {
        DeviceStatus.Online -> Color(0xFF2E7D32)
        DeviceStatus.Warning -> Color(0xFFEF6C00)
        DeviceStatus.Offline -> Color(0xFFC62828)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = statusColor.copy(alpha = 0.12f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusBadge(text = device.status.label, color = statusColor)
                AssistChip(onClick = {}, label = { Text(device.lastSync) })
            }
            Text(device.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("${device.type} • ${device.room}")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = {}, label = { Text(device.temperature?.let { "$it°C" } ?: "Темп: --") })
                AssistChip(onClick = {}, label = { Text(device.humidity?.let { "$it%" } ?: "Вологість: --") })
                AssistChip(onClick = {}, label = { Text(device.signal?.let { "Сигнал $it%" } ?: "Сигнал: --") })
            }
            Text("Активних тривог по пристрою: ${alerts.count { !it.isAcknowledged }}")
        }
    }
}

@Composable
private fun RecentActivityCard(analysis: DeviceActivityAnalysis) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Окремий аналіз останньої активності", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(analysis.headline)
            analysis.highlights.forEach { item ->
                Text("• $item", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MetricDetailCard(metric: DeviceMetricSummary) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(metric.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Поточне значення: ${metric.current}")
            Text("Середнє: ${metric.average}")
            Text("Мін/Макс: ${metric.min} / ${metric.max}")
            Text(metric.trend, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StatisticCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    description: String,
    color: Color
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.12f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(value, style = MaterialTheme.typography.headlineSmall, color = color, fontWeight = FontWeight.Bold)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun buildDeviceActivityAnalysis(
    device: IoTDevice,
    insights: DeviceInsights,
    alerts: List<AlertEvent>
): DeviceActivityAnalysis {
    val metrics = listOfNotNull(
        insights.history["temperature"].toMetricSummary("Температура", suffix = "°C"),
        insights.history["humidity"].toMetricSummary("Вологість", suffix = "%"),
        insights.history["battery"].toMetricSummary("Батарея", suffix = "%"),
        insights.history["signal"].toMetricSummary("Сигнал", suffix = "%"),
        insights.history["rssi"].toMetricSummary("RSSI", suffix = "")
    )

    val highlights = mutableListOf<String>()
    val batteryPoints = insights.history["battery"].orEmpty()
    val temperaturePoints = insights.history["temperature"].orEmpty()
    val signalPoints = insights.history["signal"].orEmpty().ifEmpty { insights.history["rssi"].orEmpty() }

    if (batteryPoints.size >= 2) {
        val drop = batteryPoints.last().value - batteryPoints.first().value
        if (drop <= -10f) {
            highlights += "Заряд батареї знизився на ${abs(drop).roundToInt()}% за останній період."
        }
    }
    if (temperaturePoints.isNotEmpty()) {
        val range = temperaturePoints.maxOf { it.value } - temperaturePoints.minOf { it.value }
        if (range >= 5f) {
            highlights += "Температура змінювалась у широкому діапазоні ${range.roundToInt()}°C, варто перевірити умови експлуатації."
        }
    }
    if (signalPoints.isNotEmpty()) {
        val range = signalPoints.maxOf { it.value } - signalPoints.minOf { it.value }
        if (range >= 20f) {
            highlights += "Канал зв'язку був нестабільним: розкид сигналу склав ${range.roundToInt()}%."
        }
    }
    if (alerts.any { !it.isAcknowledged }) {
        highlights += "Є активні непідтверджені тривоги, які напряму стосуються цього пристрою."
    }
    if (device.status == DeviceStatus.Offline) {
        highlights += "Пристрій зараз офлайн, тому частина телеметрії може бути застарілою."
    }
    if (highlights.isEmpty()) {
        highlights += "За останній проміжок телеметрія виглядає стабільною, без різких відхилень по ключових метриках."
    }

    return DeviceActivityAnalysis(
        headline = "Аналіз побудовано за історією телеметрії, останніми тривогами і поточним статусом вузла.",
        highlights = highlights,
        metrics = metrics
    )
}

private fun List<com.example.thingsboardiot.model.TelemetryPoint>?.toMetricSummary(
    title: String,
    suffix: String
): DeviceMetricSummary? {
    val points = this.orEmpty()
    if (points.isEmpty()) return null

    val current = points.last().value
    val average = points.map { it.value }.average().toFloat()
    val min = points.minOf { it.value }
    val max = points.maxOf { it.value }
    val delta = current - points.first().value
    val trend = when {
        delta > 2f -> "Тренд: зростання приблизно на ${delta.roundToInt()}$suffix"
        delta < -2f -> "Тренд: зниження приблизно на ${abs(delta).roundToInt()}$suffix"
        else -> "Тренд: без різких коливань"
    }

    return DeviceMetricSummary(
        title = title,
        current = "${current.roundToInt()}$suffix",
        average = "${average.roundToInt()}$suffix",
        min = "${min.roundToInt()}$suffix",
        max = "${max.roundToInt()}$suffix",
        trend = trend
    )
}