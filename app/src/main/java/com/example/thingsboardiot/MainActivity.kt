package com.example.thingsboardiot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.thingsboardiot.ui.dashboard.ThingsBoardApp
import com.example.thingsboardiot.ui.theme.ThingsBoardIoTTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ThingsBoardIoTTheme {
                ThingsBoardApp()
            }
        }
    }
}