package com.example.thingsboardiot.ui.dashboard

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.thingsboardiot.data.AuthSession
import com.example.thingsboardiot.data.ThingsBoardAlertNotifier
import com.example.thingsboardiot.data.ThingsBoardRepository
import com.example.thingsboardiot.data.ThingsBoardSettingsStore
import com.example.thingsboardiot.model.AlertEvent
import com.example.thingsboardiot.model.DeviceAttribute
import com.example.thingsboardiot.model.DeviceInsights
import com.example.thingsboardiot.model.DeviceStatus
import com.example.thingsboardiot.model.IoTDevice
import com.example.thingsboardiot.model.QrLoginPayload
import com.example.thingsboardiot.model.RecentServerProfile
import com.example.thingsboardiot.model.RpcLogEntry
import com.example.thingsboardiot.model.ServerSettings
import com.example.thingsboardiot.model.SettingsValidationErrors
import com.google.gson.JsonParser
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ThingsBoardUiState(
    val settings: ServerSettings = ServerSettings(),
    val recentProfiles: List<RecentServerProfile> = emptyList(),
    val devices: List<IoTDevice> = emptyList(),
    val alerts: List<AlertEvent> = emptyList(),
    val deviceInsights: DeviceInsights = DeviceInsights(),
    val selectedDeviceId: String? = null,
    val searchQuery: String = "",
    val statusFilter: String = "ALL",
    val alertSearchQuery: String = "",
    val alertFilter: String = "ACTIVE",
    val attributeKey: String = "",
    val attributeValue: String = "",
    val attributeScope: String = "SERVER_SCOPE",
    val rpcMethod: String = "reboot",
    val rpcParams: String = "{}",
    val rpcResult: String = "",
    val rpcLogs: List<RpcLogEntry> = emptyList(),
    val isLoading: Boolean = false,
    val isInsightsLoading: Boolean = false,
    val isSavingAttribute: Boolean = false,
    val isSendingRpc: Boolean = false,
    val isConnected: Boolean = false,
    val validationErrors: SettingsValidationErrors = SettingsValidationErrors(),
    val statusMessage: String = "Введіть адресу сервера, логін і пароль для реального підключення до ThingsBoard.",
    val lastUpdated: String = "Ще не оновлено"
)

class ThingsBoardViewModel(application: Application) : AndroidViewModel(application) {
    private val settingsStore = ThingsBoardSettingsStore(application.applicationContext)
    private val alertNotifier = ThingsBoardAlertNotifier(application.applicationContext)

    var uiState by mutableStateOf(
        ThingsBoardUiState(
            settings = settingsStore.load(),
            recentProfiles = settingsStore.loadRecentProfiles()
        )
    )
        private set

    private var repository: ThingsBoardRepository? = null
    private var session: AuthSession? = null
    private var pollingJob: Job? = null
    private val knownActiveAlertIds = mutableSetOf<String>()
    private var hasCompletedInitialSync = false

    fun updateSettings(transform: (ServerSettings) -> ServerSettings) {
        val updatedSettings = transform(uiState.settings)
        settingsStore.save(updatedSettings)
        val nextErrors = if (uiState.validationErrors.hasAny()) {
            validateSettings(updatedSettings, strict = false)
        } else {
            SettingsValidationErrors()
        }
        uiState = uiState.copy(settings = updatedSettings, validationErrors = nextErrors)
    }

    fun applyQrLoginPayload(rawValue: String): Boolean {
        val parsedPayload = parseQrLoginPayload(rawValue).getOrElse { error ->
            uiState = uiState.copy(
                validationErrors = uiState.validationErrors.copy(qrCode = error.message ?: "Не вдалося розпізнати QR-код."),
                statusMessage = error.message ?: "Не вдалося розпізнати QR-код."
            )
            return false
        }

        val mergedSettings = uiState.settings.copy(
            serverUrl = parsedPayload.serverUrl.trim(),
            username = parsedPayload.username.trim(),
            password = parsedPayload.password,
            refreshIntervalSec = parsedPayload.refreshIntervalSec?.coerceIn(10f, 120f) ?: uiState.settings.refreshIntervalSec,
            notificationsEnabled = parsedPayload.notificationsEnabled ?: uiState.settings.notificationsEnabled,
            autoReconnect = parsedPayload.autoReconnect ?: uiState.settings.autoReconnect
        )
        val validationErrors = validateSettings(mergedSettings, strict = true)
        if (validationErrors.hasAny()) {
            uiState = uiState.copy(
                settings = mergedSettings,
                validationErrors = validationErrors.copy(qrCode = validationErrors.qrCode ?: "QR-код зчитано, але дані в ньому некоректні."),
                statusMessage = validationErrors.firstMessage() ?: "QR-код містить некоректні дані."
            )
            return false
        }

        settingsStore.save(mergedSettings)
        uiState = uiState.copy(
            settings = mergedSettings,
            validationErrors = SettingsValidationErrors(),
            statusMessage = "Дані для входу успішно зчитано з QR-коду. Перевірте їх і підключайтесь."
        )
        return true
    }

    fun setSearchQuery(value: String) {
        uiState = uiState.copy(searchQuery = value)
    }

    fun setStatusFilter(value: String) {
        uiState = uiState.copy(statusFilter = value)
    }

    fun setAlertSearchQuery(value: String) {
        uiState = uiState.copy(alertSearchQuery = value)
    }

    fun setAlertFilter(value: String) {
        uiState = uiState.copy(alertFilter = value)
    }

    fun setAttributeKey(value: String) {
        uiState = uiState.copy(attributeKey = value)
    }

    fun setAttributeValue(value: String) {
        uiState = uiState.copy(attributeValue = value)
    }

    fun setAttributeScope(value: String) {
        uiState = uiState.copy(attributeScope = value)
    }

    fun loadAttributeIntoEditor(attribute: DeviceAttribute) {
        uiState = uiState.copy(
            attributeKey = attribute.key,
            attributeValue = attribute.value,
            attributeScope = attribute.scope
        )
    }

    fun setRpcMethod(value: String) {
        uiState = uiState.copy(rpcMethod = value)
    }

    fun setRpcParams(value: String) {
        uiState = uiState.copy(rpcParams = value)
    }

    fun applyRecentProfile(profile: RecentServerProfile) {
        val settings = ServerSettings(
            serverUrl = profile.serverUrl,
            username = profile.username,
            password = profile.password,
            refreshIntervalSec = profile.refreshIntervalSec,
            notificationsEnabled = profile.notificationsEnabled,
            autoReconnect = profile.autoReconnect
        )
        settingsStore.save(settings)
        uiState = uiState.copy(
            settings = settings,
            validationErrors = SettingsValidationErrors(),
            statusMessage = "Профіль ${profile.title} застосовано. Можна підключатися."
        )
    }

    fun removeRecentProfile(profileId: String) {
        uiState = uiState.copy(recentProfiles = settingsStore.removeRecentProfile(profileId))
    }

    fun selectDevice(deviceId: String) {
        uiState = uiState.copy(selectedDeviceId = deviceId)
        loadSelectedDeviceInsights(deviceId)
    }

    fun connect() {
        val settings = uiState.settings
        val validationErrors = validateSettings(settings, strict = true)
        if (validationErrors.hasAny()) {
            uiState = uiState.copy(
                validationErrors = validationErrors,
                statusMessage = validationErrors.firstMessage() ?: "Перевірте правильність введених даних."
            )
            return
        }

        viewModelScope.launch {
            uiState = uiState.copy(
                isLoading = true,
                validationErrors = SettingsValidationErrors(),
                statusMessage = "Підключення до ThingsBoard..."
            )
            try {
                repository = ThingsBoardRepository.create(settings.serverUrl)
                session = repository?.login(settings.username, settings.password)
                val recentProfiles = settingsStore.recordSuccessfulProfile(settings)
                uiState = uiState.copy(recentProfiles = recentProfiles)
                refreshInternal(showLoading = false)
                startPolling()
            } catch (error: Exception) {
                repository = null
                session = null
                uiState = uiState.copy(
                    isLoading = false,
                    isConnected = false,
                    devices = emptyList(),
                    alerts = emptyList(),
                    deviceInsights = DeviceInsights(),
                    selectedDeviceId = null,
                    statusMessage = error.toUserMessage()
                )
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            refreshInternal(showLoading = true)
        }
    }

    fun reconnect() {
        disconnect(clearSettings = false)
        connect()
    }

    fun disconnect(clearSettings: Boolean = false) {
        pollingJob?.cancel()
        pollingJob = null
        repository = null
        session = null
        knownActiveAlertIds.clear()
        hasCompletedInitialSync = false
        uiState = uiState.copy(
            devices = emptyList(),
            alerts = emptyList(),
            deviceInsights = DeviceInsights(),
            selectedDeviceId = null,
            isLoading = false,
            isInsightsLoading = false,
            isSavingAttribute = false,
            isSendingRpc = false,
            isConnected = false,
            attributeKey = "",
            attributeValue = "",
            attributeScope = "SERVER_SCOPE",
            validationErrors = SettingsValidationErrors(),
            rpcResult = "",
            rpcLogs = emptyList(),
            statusMessage = "Підключення розірвано.",
            lastUpdated = "Ще не оновлено",
            settings = if (clearSettings) ServerSettings() else uiState.settings
        )
    }

    fun acknowledgeAlert(alertId: String) {
        val currentRepository = repository ?: return
        val currentSession = session ?: return
        viewModelScope.launch {
            try {
                currentRepository.acknowledgeAlarm(currentSession, alertId)
                uiState = uiState.copy(statusMessage = "Тривогу підтверджено на сервері.")
                refreshInternal(showLoading = false)
            } catch (error: Exception) {
                uiState = uiState.copy(statusMessage = error.toUserMessage())
            }
        }
    }

    fun sendRpcToSelectedDevice() {
        val currentRepository = repository ?: return
        val currentSession = session ?: return
        val deviceId = uiState.selectedDeviceId ?: run {
            uiState = uiState.copy(statusMessage = "Спершу виберіть пристрій для надсилання RPC-команди.")
            return
        }
        if (uiState.rpcMethod.isBlank()) {
            uiState = uiState.copy(statusMessage = "Вкажіть назву RPC-методу.")
            return
        }

        viewModelScope.launch {
            uiState = uiState.copy(isSendingRpc = true, statusMessage = "Надсилання RPC-команди...")
            try {
                val result = currentRepository.sendRpc(
                    session = currentSession,
                    deviceId = deviceId,
                    method = uiState.rpcMethod,
                    paramsText = uiState.rpcParams
                )
                uiState = uiState.copy(
                    isSendingRpc = false,
                    rpcResult = result,
                    rpcLogs = listOf(
                        RpcLogEntry(
                            id = UUID.randomUUID().toString(),
                            method = uiState.rpcMethod,
                            payload = uiState.rpcParams,
                            result = result,
                            timestamp = currentTimestamp(),
                            isSuccess = true
                        )
                    ) + uiState.rpcLogs.take(19),
                    statusMessage = "RPC-команду виконано успішно."
                )
                loadSelectedDeviceInsights(deviceId)
            } catch (error: Exception) {
                uiState = uiState.copy(
                    isSendingRpc = false,
                    rpcLogs = listOf(
                        RpcLogEntry(
                            id = UUID.randomUUID().toString(),
                            method = uiState.rpcMethod,
                            payload = uiState.rpcParams,
                            result = error.toUserMessage(),
                            timestamp = currentTimestamp(),
                            isSuccess = false
                        )
                    ) + uiState.rpcLogs.take(19),
                    statusMessage = error.toUserMessage()
                )
            }
        }
    }

    fun saveAttributeForSelectedDevice() {
        val currentRepository = repository ?: return
        val currentSession = session ?: return
        val deviceId = uiState.selectedDeviceId ?: run {
            uiState = uiState.copy(statusMessage = "Спершу виберіть пристрій для зміни атрибутів.")
            return
        }
        if (uiState.attributeKey.isBlank()) {
            uiState = uiState.copy(statusMessage = "Вкажіть ключ атрибута.")
            return
        }

        viewModelScope.launch {
            uiState = uiState.copy(isSavingAttribute = true, statusMessage = "Збереження атрибута на сервері...")
            try {
                currentRepository.saveAttribute(
                    session = currentSession,
                    deviceId = deviceId,
                    key = uiState.attributeKey,
                    value = uiState.attributeValue,
                    scope = uiState.attributeScope
                )
                uiState = uiState.copy(
                    isSavingAttribute = false,
                    statusMessage = "Атрибут успішно збережено.",
                    attributeValue = ""
                )
                loadSelectedDeviceInsights(deviceId)
            } catch (error: Exception) {
                uiState = uiState.copy(
                    isSavingAttribute = false,
                    statusMessage = error.toUserMessage()
                )
            }
        }
    }

    private suspend fun refreshInternal(showLoading: Boolean) {
        val currentRepository = repository ?: run {
            uiState = uiState.copy(statusMessage = "Спершу виконайте реальне підключення до сервера.")
            return
        }
        val currentSession = session ?: run {
            uiState = uiState.copy(statusMessage = "Сесія авторизації відсутня. Повторіть вхід.")
            return
        }

        if (showLoading) {
            uiState = uiState.copy(isLoading = true, statusMessage = "Оновлення даних із сервера...")
        }

        try {
            val snapshot = currentRepository.fetchDashboard(currentSession)
            val selectedId = when {
                uiState.selectedDeviceId != null && snapshot.devices.any { it.id == uiState.selectedDeviceId } -> uiState.selectedDeviceId
                else -> snapshot.devices.firstOrNull()?.id
            }
            uiState = uiState.copy(
                isLoading = false,
                isConnected = true,
                devices = snapshot.devices,
                alerts = snapshot.alerts,
                deviceInsights = if (snapshot.devices.any { it.id == uiState.selectedDeviceId }) uiState.deviceInsights else DeviceInsights(),
                selectedDeviceId = selectedId,
                statusMessage = "Підключено до ${currentSession.serverUrl}",
                lastUpdated = snapshot.fetchedAt
            )
            notifyAboutAlerts(snapshot.alerts)
            selectedId?.let(::loadSelectedDeviceInsights)
        } catch (error: Exception) {
            val shouldRetry = uiState.settings.autoReconnect && error.shouldRetryConnection()
            uiState = uiState.copy(
                isLoading = false,
                isConnected = false,
                statusMessage = error.toUserMessage()
            )
            if (shouldRetry) {
                reAuthenticateAndRetry(currentRepository)
            } else {
                pollingJob?.cancel()
                pollingJob = null
                if (error is HttpException && error.code() in setOf(400, 403, 404)) {
                    repository = null
                    session = null
                }
            }
        }
    }

    private fun loadSelectedDeviceInsights(deviceId: String) {
        val currentRepository = repository ?: return
        val currentSession = session ?: return

        viewModelScope.launch {
            uiState = uiState.copy(isInsightsLoading = true)
            try {
                val insights = currentRepository.fetchDeviceInsights(currentSession, deviceId)
                uiState = uiState.copy(
                    isInsightsLoading = false,
                    deviceInsights = insights,
                    attributeScope = insights.attributes.firstOrNull()?.scope ?: uiState.attributeScope
                )
            } catch (error: Exception) {
                uiState = uiState.copy(
                    isInsightsLoading = false,
                    statusMessage = error.toUserMessage()
                )
            }
        }
    }

    private fun startPolling() {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            while (true) {
                delay((uiState.settings.refreshIntervalSec * 1000).toLong())
                if (session == null || repository == null) continue
                refreshInternal(showLoading = false)
            }
        }
    }

    private fun reAuthenticateAndRetry(currentRepository: ThingsBoardRepository) {
        viewModelScope.launch {
            try {
                session = currentRepository.login(
                    username = uiState.settings.username,
                    password = uiState.settings.password
                )
                refreshInternal(showLoading = false)
            } catch (error: Exception) {
                uiState = uiState.copy(
                    isConnected = false,
                    statusMessage = "Автоперепідключення не вдалося: ${error.toUserMessage()}"
                )
            }
        }
    }

    override fun onCleared() {
        pollingJob?.cancel()
        super.onCleared()
    }

    private fun notifyAboutAlerts(alerts: List<AlertEvent>) {
        if (!uiState.settings.notificationsEnabled) {
            knownActiveAlertIds.clear()
            knownActiveAlertIds += alerts.filter { !it.isAcknowledged }.map { it.id }
            hasCompletedInitialSync = true
            return
        }

        val activeAlerts = alerts.filter { !it.isAcknowledged }
        val currentIds = activeAlerts.map { it.id }.toSet()
        if (!hasCompletedInitialSync) {
            if (activeAlerts.isNotEmpty()) {
                alertNotifier.showActiveAlertsSummary(activeAlerts)
            }
        } else {
            activeAlerts
                .filter { it.id !in knownActiveAlertIds }
                .sortedByDescending { it.timestampMillis }
                .forEach(alertNotifier::showAlertNotification)
        }

        knownActiveAlertIds.clear()
        knownActiveAlertIds += currentIds
        hasCompletedInitialSync = true
    }
}

private fun validateSettings(settings: ServerSettings, strict: Boolean): SettingsValidationErrors {
    val normalizedServerUrl = settings.serverUrl.trim()
    val normalizedUsername = settings.username.trim()

    val serverError = when {
        normalizedServerUrl.isBlank() && strict -> "Вкажіть адресу сервера ThingsBoard."
        normalizedServerUrl.isNotBlank() && !normalizedServerUrl.isValidServerUrl() -> "Адреса сервера має бути у форматі http:// або https:// з коректним доменом."
        else -> null
    }
    val usernameError = when {
        normalizedUsername.isBlank() && strict -> "Вкажіть логін користувача."
        normalizedUsername.contains(' ') -> "Логін не повинен містити пробіли."
        else -> null
    }
    val passwordError = when {
        settings.password.isBlank() && strict -> "Вкажіть пароль."
        settings.password.isNotBlank() && settings.password.length < 3 -> "Пароль має містити щонайменше 3 символи."
        else -> null
    }
    val qrError = when {
        settings.refreshIntervalSec < 10f || settings.refreshIntervalSec > 120f -> "Інтервал оновлення має бути в межах від 10 до 120 секунд."
        else -> null
    }

    return SettingsValidationErrors(
        serverUrl = serverError,
        username = usernameError,
        password = passwordError,
        qrCode = qrError
    )
}

private fun parseQrLoginPayload(rawValue: String): Result<QrLoginPayload> {
    val trimmed = rawValue.trim()
    if (trimmed.isBlank()) {
        return Result.failure(IllegalArgumentException("QR-код порожній або не містить даних для входу."))
    }

    return runCatching {
        if (trimmed.startsWith("{")) {
            val json = JsonParser.parseString(trimmed).asJsonObject
            QrLoginPayload(
                serverUrl = json.getString("serverUrl", "url", "server", "host"),
                username = json.getString("username", "user", "login", "email"),
                password = json.getString("password", "pass", "token"),
                refreshIntervalSec = json.getOptionalFloat("refreshIntervalSec", "refreshInterval", "refresh"),
                notificationsEnabled = json.getOptionalBoolean("notificationsEnabled", "notifications"),
                autoReconnect = json.getOptionalBoolean("autoReconnect", "reconnect")
            )
        } else {
            val uri = Uri.parse(trimmed)
            val serverUrl = uri.getQueryParameter("serverUrl")
                ?: uri.getQueryParameter("url")
                ?: uri.getQueryParameter("server")
                ?: trimmed.takeIf { trimmed.startsWith("http://") || trimmed.startsWith("https://") }
                ?: throw IllegalArgumentException("QR-код не містить адреси сервера.")
            val username = uri.getQueryParameter("username")
                ?: uri.getQueryParameter("user")
                ?: uri.getQueryParameter("login")
                ?: throw IllegalArgumentException("QR-код не містить логіна.")
            val password = uri.getQueryParameter("password")
                ?: uri.getQueryParameter("pass")
                ?: uri.getQueryParameter("token")
                ?: throw IllegalArgumentException("QR-код не містить пароля.")
            QrLoginPayload(
                serverUrl = serverUrl,
                username = username,
                password = password,
                refreshIntervalSec = uri.getQueryParameter("refreshIntervalSec")?.toFloatOrNull()
                    ?: uri.getQueryParameter("refresh")?.toFloatOrNull(),
                notificationsEnabled = uri.getQueryParameter("notifications")?.toBooleanStrictOrNull(),
                autoReconnect = uri.getQueryParameter("autoReconnect")?.toBooleanStrictOrNull()
                    ?: uri.getQueryParameter("reconnect")?.toBooleanStrictOrNull()
            )
        }
    }.recoverCatching { error ->
        throw IllegalArgumentException(error.message ?: "Не вдалося зчитати QR-код із параметрами входу.")
    }
}

private fun com.google.gson.JsonObject.getString(vararg names: String): String {
    names.forEach { name ->
        val value = get(name)?.takeIf { !it.isJsonNull }?.asString?.trim()
        if (!value.isNullOrBlank()) return value
    }
    throw IllegalArgumentException("QR-код не містить обов'язкового поля: ${names.first()}.")
}

private fun com.google.gson.JsonObject.getOptionalFloat(vararg names: String): Float? {
    names.forEach { name ->
        val candidate = get(name)?.takeIf { !it.isJsonNull }?.asString?.toFloatOrNull()
        if (candidate != null) return candidate
    }
    return null
}

private fun com.google.gson.JsonObject.getOptionalBoolean(vararg names: String): Boolean? {
    names.forEach { name ->
        val element = get(name)?.takeIf { !it.isJsonNull } ?: return@forEach
        when {
            element.isJsonPrimitive && element.asJsonPrimitive.isBoolean -> return element.asBoolean
            element.isJsonPrimitive && element.asJsonPrimitive.isString -> {
                element.asString.toBooleanStrictOrNull()?.let { return it }
            }
        }
    }
    return null
}

private fun String.isValidServerUrl(): Boolean {
    val parsed = runCatching { Uri.parse(this) }.getOrNull() ?: return false
    return parsed.scheme in setOf("http", "https") && !parsed.host.isNullOrBlank()
}

private fun SettingsValidationErrors.hasAny(): Boolean {
    return serverUrl != null || username != null || password != null || qrCode != null
}

private fun SettingsValidationErrors.firstMessage(): String? {
    return serverUrl ?: username ?: password ?: qrCode
}

fun ThingsBoardUiState.filteredDevices(): List<IoTDevice> {
    return devices.filter { device ->
        val matchesQuery = searchQuery.isBlank() || listOf(device.name, device.type, device.room)
            .any { field -> field.contains(searchQuery, ignoreCase = true) }
        val matchesStatus = when (statusFilter) {
            "ONLINE" -> device.status == DeviceStatus.Online
            "WARNING" -> device.status == DeviceStatus.Warning
            "OFFLINE" -> device.status == DeviceStatus.Offline
            else -> true
        }
        matchesQuery && matchesStatus
    }
}

private fun Exception.toUserMessage(): String = when (this) {
    is HttpException -> when (code()) {
        401 -> "Сервер відхилив авторизацію. Перевірте логін і пароль."
        400 -> "Сервер прийняв логін, але endpoint для отримання пристроїв повернув HTTP 400. Ймовірно, цей обліковий запис або редакція ThingsBoard не підтримує поточний шлях /api/tenant/deviceInfos."
        403 -> "Сервер заборонив доступ до списку пристроїв. Імовірно, токен валідний, але роль користувача не має доступу до /api/tenant/deviceInfos."
        404 -> "Вказаний сервер або API ThingsBoard недоступні."
        else -> "Помилка сервера ThingsBoard: HTTP ${code()}."
    }
    is IOException -> "Не вдалося встановити мережеве з'єднання із сервером."
    else -> message ?: "Сталася невідома помилка підключення."
}

private fun Exception.shouldRetryConnection(): Boolean {
    return when (this) {
        is IOException -> true
        is HttpException -> code() == 401 || code() >= 500
        else -> false
    }
}

fun ThingsBoardUiState.filteredAlerts(): List<AlertEvent> {
    return alerts.filter { alert ->
        val matchesQuery = alertSearchQuery.isBlank() || listOf(alert.title, alert.description, alert.sourceName)
            .any { field -> field.contains(alertSearchQuery, ignoreCase = true) }
        val matchesFilter = when (alertFilter) {
            "ACTIVE" -> !alert.isAcknowledged
            "ACK" -> alert.isAcknowledged
            "CRITICAL" -> alert.severity == com.example.thingsboardiot.model.AlertSeverity.Critical
            else -> true
        }
        matchesQuery && matchesFilter
    }
}

private fun currentTimestamp(): String {
    return SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.forLanguageTag("uk-UA")).format(Date())
}