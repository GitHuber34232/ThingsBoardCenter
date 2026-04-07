package com.example.thingsboardiot.data

import android.content.Context
import com.example.thingsboardiot.model.RecentServerProfile
import com.example.thingsboardiot.model.ServerSettings
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class ThingsBoardSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    fun load(): ServerSettings {
        return ServerSettings(
            serverUrl = preferences.getString(KEY_SERVER_URL, "").orEmpty(),
            username = preferences.getString(KEY_USERNAME, "").orEmpty(),
            password = preferences.getString(KEY_PASSWORD, "").orEmpty(),
            refreshIntervalSec = preferences.getFloat(KEY_REFRESH_INTERVAL, 30f),
            notificationsEnabled = preferences.getBoolean(KEY_NOTIFICATIONS, true),
            autoReconnect = preferences.getBoolean(KEY_AUTO_RECONNECT, true)
        )
    }

    fun save(settings: ServerSettings) {
        preferences.edit()
            .putString(KEY_SERVER_URL, settings.serverUrl)
            .putString(KEY_USERNAME, settings.username)
            .putString(KEY_PASSWORD, settings.password)
            .putFloat(KEY_REFRESH_INTERVAL, settings.refreshIntervalSec)
            .putBoolean(KEY_NOTIFICATIONS, settings.notificationsEnabled)
            .putBoolean(KEY_AUTO_RECONNECT, settings.autoReconnect)
            .apply()
    }

    fun loadRecentProfiles(): List<RecentServerProfile> {
        val raw = preferences.getString(KEY_RECENT_PROFILES, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        val type = object : TypeToken<List<RecentServerProfile>>() {}.type
        return runCatching { gson.fromJson<List<RecentServerProfile>>(raw, type) }.getOrDefault(emptyList())
    }

    fun recordSuccessfulProfile(settings: ServerSettings): List<RecentServerProfile> {
        val title = runCatching { android.net.Uri.parse(settings.serverUrl).host }.getOrNull().orEmpty().ifBlank { settings.serverUrl }
        val profile = RecentServerProfile(
            id = UUID.nameUUIDFromBytes("${settings.serverUrl}|${settings.username}".toByteArray()).toString(),
            title = title,
            serverUrl = settings.serverUrl,
            username = settings.username,
            password = settings.password,
            refreshIntervalSec = settings.refreshIntervalSec,
            notificationsEnabled = settings.notificationsEnabled,
            autoReconnect = settings.autoReconnect,
            lastUsed = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.forLanguageTag("uk-UA")).format(Date())
        )
        val updated = listOf(profile) + loadRecentProfiles().filterNot { it.id == profile.id }
        val trimmed = updated.take(MAX_RECENT_PROFILES)
        preferences.edit().putString(KEY_RECENT_PROFILES, gson.toJson(trimmed)).apply()
        return trimmed
    }

    fun removeRecentProfile(profileId: String): List<RecentServerProfile> {
        val updated = loadRecentProfiles().filterNot { it.id == profileId }
        preferences.edit().putString(KEY_RECENT_PROFILES, gson.toJson(updated)).apply()
        return updated
    }

    companion object {
        private const val PREFS_NAME = "thingsboard_settings"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_USERNAME = "username"
        private const val KEY_PASSWORD = "password"
        private const val KEY_REFRESH_INTERVAL = "refresh_interval"
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
        private const val KEY_AUTO_RECONNECT = "auto_reconnect"
        private const val KEY_RECENT_PROFILES = "recent_profiles"
        private const val MAX_RECENT_PROFILES = 6
    }
}