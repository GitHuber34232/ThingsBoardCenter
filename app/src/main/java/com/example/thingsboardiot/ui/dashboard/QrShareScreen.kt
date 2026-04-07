package com.example.thingsboardiot.ui.dashboard

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.example.thingsboardiot.model.ServerSettings
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import org.json.JSONObject

@Composable
internal fun QrShareScreen(settings: ServerSettings) {
    val qrBitmap = remember(settings) { generateQrBitmap(settings) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("QR-код для швидкого входу", style = MaterialTheme.typography.titleLarge)
        Text(
            "Цей код містить усі актуальні параметри входу. Відскануйте його на іншому пристрої для швидкого заповнення форми.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Image(
                bitmap = qrBitmap.asImageBitmap(),
                contentDescription = "QR-код для входу",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            )
        }
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Що закодовано", style = MaterialTheme.typography.titleMedium)
                Text("Сервер: ${settings.serverUrl}")
                Text("Логін: ${settings.username}")
                Text("Інтервал: ${settings.refreshIntervalSec.toInt()} с")
                Text("Сповіщення: ${if (settings.notificationsEnabled) "увімкнено" else "вимкнено"}")
            }
        }
    }
}

private fun generateQrBitmap(settings: ServerSettings): Bitmap {
    val payload = JSONObject()
        .put("serverUrl", settings.serverUrl)
        .put("username", settings.username)
        .put("password", settings.password)
        .put("refreshIntervalSec", settings.refreshIntervalSec)
        .put("notificationsEnabled", settings.notificationsEnabled)
        .put("autoReconnect", settings.autoReconnect)
        .toString()

    val matrix = MultiFormatWriter().encode(
        payload,
        BarcodeFormat.QR_CODE,
        900,
        900,
        mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M
        )
    )
    val width = matrix.width
    val height = matrix.height
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
        for (x in 0 until width) {
            pixels[y * width + x] = if (matrix[x, y]) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()
        }
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}