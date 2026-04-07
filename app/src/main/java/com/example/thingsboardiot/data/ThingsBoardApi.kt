package com.example.thingsboardiot.data

import com.example.thingsboardiot.model.DeviceAttribute
import com.example.thingsboardiot.model.DeviceInsights
import com.example.thingsboardiot.model.AlertEvent
import com.example.thingsboardiot.model.AlertSeverity
import com.example.thingsboardiot.model.DashboardSnapshot
import com.example.thingsboardiot.model.DeviceStatus
import com.example.thingsboardiot.model.IoTDevice
import com.example.thingsboardiot.model.TelemetryPoint
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlin.math.roundToInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ThingsBoardApi {
    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequestDto): LoginResponseDto

    @GET("api/tenant/deviceInfos")
    suspend fun getDeviceInfos(
        @Header("X-Authorization") authToken: String,
        @Query("pageSize") pageSize: Int,
        @Query("page") page: Int,
        @Query("sortProperty") sortProperty: String = "name",
        @Query("sortOrder") sortOrder: String = "ASC"
    ): PageResponseDto<DeviceInfoDto>

    @GET("api/plugins/telemetry/DEVICE/{deviceId}/values/timeseries")
    suspend fun getLatestTelemetry(
        @Header("X-Authorization") authToken: String,
        @Path("deviceId") deviceId: String,
        @Query("keys") keys: String,
        @Query("useStrictDataTypes") useStrictDataTypes: Boolean = true
    ): Map<String, List<TelemetryValueDto>>

    @GET("api/plugins/telemetry/DEVICE/{deviceId}/values/timeseries")
    suspend fun getTelemetryHistory(
        @Header("X-Authorization") authToken: String,
        @Path("deviceId") deviceId: String,
        @Query("keys") keys: String,
        @Query("startTs") startTs: Long,
        @Query("endTs") endTs: Long,
        @Query("limit") limit: Int,
        @Query("agg") aggregation: String = "NONE",
        @Query("useStrictDataTypes") useStrictDataTypes: Boolean = true
    ): Map<String, List<TelemetryValueDto>>

    @GET("api/plugins/telemetry/DEVICE/{deviceId}/values/attributes")
    suspend fun getAttributes(
        @Header("X-Authorization") authToken: String,
        @Path("deviceId") deviceId: String,
        @Query("keys") keys: String? = null
    ): List<AttributeValueDto>

    @GET("api/alarm/DEVICE/{deviceId}")
    suspend fun getDeviceAlarms(
        @Header("X-Authorization") authToken: String,
        @Path("deviceId") deviceId: String,
        @Query("pageSize") pageSize: Int,
        @Query("page") page: Int,
        @Query("sortProperty") sortProperty: String = "createdTime",
        @Query("sortOrder") sortOrder: String = "DESC"
    ): PageResponseDto<AlarmDto>

    @POST("api/alarm/{alarmId}/ack")
    suspend fun acknowledgeAlarm(
        @Header("X-Authorization") authToken: String,
        @Path("alarmId") alarmId: String
    )

    @POST("api/plugins/telemetry/DEVICE/{deviceId}/{scope}")
    suspend fun saveAttributes(
        @Header("X-Authorization") authToken: String,
        @Path("deviceId") deviceId: String,
        @Path("scope") scope: String,
        @Body payload: JsonObject
    )

    @POST("api/plugins/rpc/twoway/{deviceId}")
    suspend fun sendTwoWayRpc(
        @Header("X-Authorization") authToken: String,
        @Path("deviceId") deviceId: String,
        @Body request: RpcRequestDto
    ): JsonElement
}

data class LoginRequestDto(
    val username: String,
    val password: String
)

data class LoginResponseDto(
    val token: String,
    val refreshToken: String? = null
)

data class EntityIdDto(
    val id: String,
    val entityType: String? = null
)

data class PageResponseDto<T>(
    val data: List<T> = emptyList(),
    val totalPages: Int = 0,
    val totalElements: Int = 0,
    val hasNext: Boolean = false
)

data class DeviceInfoDto(
    val id: EntityIdDto,
    val name: String? = null,
    val type: String? = null,
    val label: String? = null,
    val active: Boolean? = true,
    val customerTitle: String? = null
)

data class TelemetryValueDto(
    val ts: Long,
    val value: String
)

data class AttributeValueDto(
    val key: String,
    val value: Any? = null,
    val lastUpdateTs: Long? = null
)

data class AlarmDto(
    val id: EntityIdDto,
    val type: String? = null,
    val severity: String? = null,
    val createdTime: Long? = null,
    val ackTs: Long? = null,
    val details: Map<String, Any>? = null,
    val originatorName: String? = null
)

data class AuthSession(
    val authHeader: String,
    val username: String,
    val serverUrl: String
)

data class RpcRequestDto(
    val method: String,
    val params: JsonElement,
    val timeout: Long = 20_000,
    val persistent: Boolean = false
)

class ThingsBoardRepository private constructor(
    private val api: ThingsBoardApi,
    private val baseUrl: String,
    private val gson: Gson
) {
    suspend fun login(username: String, password: String): AuthSession {
        val response = api.login(LoginRequestDto(username = username, password = password))
        return AuthSession(
            authHeader = "Bearer ${response.token}",
            username = username,
            serverUrl = baseUrl
        )
    }

    suspend fun fetchDashboard(session: AuthSession): DashboardSnapshot {
        val deviceInfos = fetchAllDeviceInfos(session)
        val alerts = mutableListOf<AlertEvent>()
        val devices = deviceInfos.map { deviceInfo ->
            val telemetry = runCatching {
                api.getLatestTelemetry(
                    authToken = session.authHeader,
                    deviceId = deviceInfo.id.id,
                    keys = "temperature,humidity,battery,rssi,signal"
                )
            }.getOrDefault(emptyMap())

            val deviceAlarms = runCatching {
                api.getDeviceAlarms(
                    authToken = session.authHeader,
                    deviceId = deviceInfo.id.id,
                    pageSize = 10,
                    page = 0
                )
            }.getOrNull()?.data.orEmpty()

            alerts += deviceAlarms.map { it.toDomain(deviceName = deviceInfo.name.orEmpty()) }

            deviceInfo.toDomain(telemetry)
        }

        return DashboardSnapshot(
            devices = devices,
            alerts = alerts
                .distinctBy { it.id }
                .sortedByDescending { it.timestampMillis }
                .take(30),
            fetchedAt = formatTimestamp(System.currentTimeMillis())
        )
    }

    suspend fun fetchDeviceInsights(session: AuthSession, deviceId: String): DeviceInsights {
        val endTs = System.currentTimeMillis()
        val startTs = endTs - HISTORY_WINDOW_MS

        val history = runCatching {
            api.getTelemetryHistory(
                authToken = session.authHeader,
                deviceId = deviceId,
                keys = "temperature,humidity,battery,signal,rssi",
                startTs = startTs,
                endTs = endTs,
                limit = 48
            )
        }.getOrDefault(emptyMap())

        val attributes = runCatching {
            api.getAttributes(
                authToken = session.authHeader,
                deviceId = deviceId
            )
        }.getOrDefault(emptyList())

        return DeviceInsights(
            history = history.mapValues { (key, values) -> values.toTelemetryPoints(key) },
            attributes = attributes.map { it.toDomainAttribute() }.sortedBy { it.key.lowercase(Locale.ROOT) },
            lastLoaded = formatTimestamp(System.currentTimeMillis())
        )
    }

    suspend fun acknowledgeAlarm(session: AuthSession, alarmId: String) {
        api.acknowledgeAlarm(authToken = session.authHeader, alarmId = alarmId)
    }

    suspend fun saveAttribute(
        session: AuthSession,
        deviceId: String,
        key: String,
        value: String,
        scope: String
    ) {
        val payload = JsonObject().apply {
            add(key, parseAttributeValue(value))
        }
        api.saveAttributes(
            authToken = session.authHeader,
            deviceId = deviceId,
            scope = scope,
            payload = payload
        )
    }

    suspend fun sendRpc(session: AuthSession, deviceId: String, method: String, paramsText: String): String {
        val result = api.sendTwoWayRpc(
            authToken = session.authHeader,
            deviceId = deviceId,
            request = RpcRequestDto(
                method = method,
                params = parseRpcParams(paramsText)
            )
        )
        return gson.toJson(result)
    }

    private suspend fun fetchAllDeviceInfos(session: AuthSession): List<DeviceInfoDto> {
        val result = mutableListOf<DeviceInfoDto>()
        var page = 0
        var hasNext = false
        do {
            val response = api.getDeviceInfos(
                authToken = session.authHeader,
                pageSize = 100,
                page = page
            )
            result += response.data
            hasNext = response.hasNext
            page += 1
        } while (hasNext)
        return result
    }

    private fun parseRpcParams(text: String): JsonElement {
        val trimmed = text.trim()
        if (trimmed.isBlank()) {
            return JsonObject()
        }
        return runCatching { JsonParser.parseString(trimmed) }
            .getOrElse { gson.toJsonTree(trimmed) }
    }

    private fun parseAttributeValue(text: String): JsonElement {
        val trimmed = text.trim()
        if (trimmed.isBlank()) {
            return gson.toJsonTree("")
        }
        return runCatching { JsonParser.parseString(trimmed) }
            .getOrElse { gson.toJsonTree(text) }
    }

    companion object {
        private const val HISTORY_WINDOW_MS = 24 * 60 * 60 * 1000L

        fun create(serverUrl: String): ThingsBoardRepository {
            val normalizedUrl = serverUrl.trim().let {
                if (it.endsWith('/')) it else "$it/"
            }
            val gson = Gson()
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            val client = OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .build()

            val retrofit = Retrofit.Builder()
                .baseUrl(normalizedUrl)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()

            return ThingsBoardRepository(
                api = retrofit.create(ThingsBoardApi::class.java),
                baseUrl = normalizedUrl.removeSuffix("/"),
                gson = gson
            )
        }
    }
}

private fun DeviceInfoDto.toDomain(telemetry: Map<String, List<TelemetryValueDto>>): IoTDevice {
    val temperature = telemetry.latestNumericOf("temperature")
    val humidity = telemetry.latestNumericOf("humidity")
    val battery = telemetry.latestNumericOf("battery")
    val signal = telemetry.latestNumericOf("rssi") ?: telemetry.latestNumericOf("signal")
    val lastSync = telemetry.values
        .flatten()
        .maxByOrNull { it.ts }
        ?.ts
        ?.let(::formatTimestamp)
        ?: "Немає телеметрії"

    val status = when {
        active != true -> DeviceStatus.Offline
        battery != null && battery <= 20 -> DeviceStatus.Warning
        temperature != null && temperature >= 30 -> DeviceStatus.Warning
        else -> DeviceStatus.Online
    }

    return IoTDevice(
        id = id.id,
        entityId = id.id,
        name = name ?: "Без назви",
        type = type ?: "Невідомий тип",
        room = label ?: customerTitle ?: "Не вказано",
        status = status,
        temperature = temperature,
        humidity = humidity,
        battery = battery,
        signal = signal,
        lastSync = lastSync,
        isActive = active == true
    )
}

private fun AlarmDto.toDomain(deviceName: String): AlertEvent {
    val description = details
        ?.entries
        ?.joinToString { "${it.key}: ${it.value}" }
        ?.takeIf { it.isNotBlank() }
        ?: "Подробиці тривоги не надані сервером."

    return AlertEvent(
        id = id.id,
        sourceName = originatorName ?: deviceName.ifBlank { "Невідомий пристрій" },
        title = type ?: "Тривога",
        description = description,
        severity = severity.toAlertSeverity(),
        timestamp = formatTimestamp(createdTime ?: System.currentTimeMillis()),
        timestampMillis = createdTime ?: System.currentTimeMillis(),
        isAcknowledged = (ackTs ?: 0L) > 0L
    )
}

private fun AttributeValueDto.toDomainAttribute(): DeviceAttribute {
    return DeviceAttribute(
        key = key,
        value = value?.toString() ?: "null",
        scope = "SERVER_SCOPE",
        lastUpdated = lastUpdateTs?.let(::formatTimestamp) ?: "Невідомо"
    )
}

private fun List<TelemetryValueDto>.toTelemetryPoints(key: String): List<TelemetryPoint> {
    return sortedBy { it.ts }
        .mapNotNull { item ->
            val numeric = item.value.toFloatOrNull() ?: return@mapNotNull null
            TelemetryPoint(
                timestampMillis = item.ts,
                label = shortTime(item.ts),
                value = numeric
            )
        }
}

private fun String?.toAlertSeverity(): AlertSeverity = when (this?.uppercase(Locale.ROOT)) {
    "CRITICAL", "MAJOR" -> AlertSeverity.Critical
    "WARNING", "MINOR" -> AlertSeverity.Warning
    else -> AlertSeverity.Info
}

private fun Map<String, List<TelemetryValueDto>>.latestNumericOf(key: String): Int? {
    return get(key)
        ?.maxByOrNull { it.ts }
        ?.value
        ?.toDoubleOrNull()
        ?.roundToInt()
}

private fun formatTimestamp(value: Long): String {
    val formatter = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.forLanguageTag("uk-UA"))
    return formatter.format(Date(value))
}

private fun shortTime(value: Long): String {
    val formatter = SimpleDateFormat("HH:mm", Locale.forLanguageTag("uk-UA"))
    return formatter.format(Date(value))
}