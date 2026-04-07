package com.example.thingsboardiot.model

enum class DeviceStatus(val label: String) {
    Online("Онлайн"),
    Warning("Увага"),
    Offline("Офлайн")
}

enum class AlertSeverity(val label: String) {
    Critical("Критично"),
    Warning("Попередження"),
    Info("Інформація")
}

data class IoTDevice(
    val id: String,
    val entityId: String,
    val name: String,
    val type: String,
    val room: String,
    val status: DeviceStatus,
    val temperature: Int?,
    val humidity: Int?,
    val battery: Int?,
    val signal: Int?,
    val lastSync: String,
    val isActive: Boolean
)

data class AlertEvent(
    val id: String,
    val sourceName: String,
    val title: String,
    val description: String,
    val severity: AlertSeverity,
    val timestamp: String,
    val timestampMillis: Long,
    val isAcknowledged: Boolean = false
)

data class TelemetryPoint(
    val timestampMillis: Long,
    val label: String,
    val value: Float
)

data class DeviceAttribute(
    val key: String,
    val value: String,
    val scope: String,
    val lastUpdated: String
)

data class RpcLogEntry(
    val id: String,
    val method: String,
    val payload: String,
    val result: String,
    val timestamp: String,
    val isSuccess: Boolean
)

data class DeviceInsights(
    val history: Map<String, List<TelemetryPoint>> = emptyMap(),
    val attributes: List<DeviceAttribute> = emptyList(),
    val lastLoaded: String = "Ще не завантажено"
)

data class SettingsValidationErrors(
    val serverUrl: String? = null,
    val username: String? = null,
    val password: String? = null,
    val qrCode: String? = null
)

data class QrLoginPayload(
    val serverUrl: String,
    val username: String,
    val password: String,
    val refreshIntervalSec: Float? = null,
    val notificationsEnabled: Boolean? = null,
    val autoReconnect: Boolean? = null
)

data class RecentServerProfile(
    val id: String,
    val title: String,
    val serverUrl: String,
    val username: String,
    val password: String,
    val refreshIntervalSec: Float,
    val notificationsEnabled: Boolean,
    val autoReconnect: Boolean,
    val lastUsed: String
)

data class ServerSettings(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val refreshIntervalSec: Float = 30f,
    val notificationsEnabled: Boolean = true,
    val autoReconnect: Boolean = true
)

data class DashboardSnapshot(
    val devices: List<IoTDevice>,
    val alerts: List<AlertEvent>,
    val fetchedAt: String
)
