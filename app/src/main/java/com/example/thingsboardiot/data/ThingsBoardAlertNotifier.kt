package com.example.thingsboardiot.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.thingsboardiot.MainActivity
import com.example.thingsboardiot.R
import com.example.thingsboardiot.model.AlertEvent

class ThingsBoardAlertNotifier(private val context: Context) {
    fun showAlertNotification(alert: AlertEvent) {
        if (!canPostNotifications()) return
        ensureChannel()

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Нова тривога: ${alert.title}")
            .setContentText("${alert.sourceName}: ${alert.description}")
            .setStyle(NotificationCompat.BigTextStyle().bigText(alert.description))
            .setPriority(priorityOf(alert))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(mainPendingIntent())
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(alert.id.hashCode(), notification)
    }

    fun showActiveAlertsSummary(alerts: List<AlertEvent>) {
        if (!canPostNotifications() || alerts.isEmpty()) return
        ensureChannel()

        val criticalCount = alerts.count { it.severity.name == "Critical" }
        val summaryText = buildString {
            append("Активних тривог: ${alerts.size}")
            if (criticalCount > 0) {
                append(". Критичних: $criticalCount")
            }
        }

        val style = NotificationCompat.InboxStyle().also { inbox ->
            alerts.take(5).forEach { alert ->
                inbox.addLine("${alert.sourceName}: ${alert.title}")
            }
            inbox.setSummaryText(summaryText)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ThingsBoard: активні тривоги")
            .setContentText(summaryText)
            .setStyle(style)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(mainPendingIntent())
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(SUMMARY_ID, notification)
    }

    private fun mainPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "Тривоги ThingsBoard",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Критичні та активні тривоги з ThingsBoard"
        }
        manager.createNotificationChannel(channel)
    }

    private fun canPostNotifications(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun priorityOf(alert: AlertEvent): Int {
        return when (alert.severity) {
            com.example.thingsboardiot.model.AlertSeverity.Critical -> NotificationCompat.PRIORITY_MAX
            com.example.thingsboardiot.model.AlertSeverity.Warning -> NotificationCompat.PRIORITY_HIGH
            com.example.thingsboardiot.model.AlertSeverity.Info -> NotificationCompat.PRIORITY_DEFAULT
        }
    }

    companion object {
        private const val CHANNEL_ID = "thingsboard_alerts"
        private const val SUMMARY_ID = 70_001
    }
}