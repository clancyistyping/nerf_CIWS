package com.example.nerf_ciws

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Camera
@Composable
fun CiwsScreen(
    state: TrackerUiState,
    cameraContent: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxSize().background(Color.Black).safeDrawingPadding())
    {
        // TOP HALF: camera
        Box(Modifier.weight(1f).fillMaxWidth(), content = cameraContent)
        // BOTTOM HALF: logs (big, left) + status (small, right)
        Row(Modifier.weight(1f).fillMaxSize()) {
            LogPanel(state.logs, Modifier.weight(0.62f).fillMaxHeight())
            StatusPanel(state, Modifier.weight(0.38f).fillMaxHeight())
        }
    }
}

// Log
@Composable
private fun LogPanel(logs: List<String>, modifier:  Modifier = Modifier) {
    val listState = rememberLazyListState()
    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) listState.scrollToItem(logs.lastIndex)
    }
    LazyColumn(modifier.background(Color(0xFF101010)).padding(6.dp), state = listState) {
        items(logs) {
            line -> Text(
                line,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = when {
                    "ERR" in line -> Color(0xFFFF6B6B)
                    "FIRE" in line -> Color(0XFFFFB74D)
                    else -> Color(0xFFB0FFB0)
                }
            )
        }
    }
}

// Connection status
@Composable
private fun StatusPanel(state: TrackerUiState, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Color(0xFF1A1A1A))
            .padding(8.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val bars = ((state.wifiRssi + 100) / 12).coerceIn(0, 4)
        StatusRow("WiFi", "${"▂▄▆█".take(bars)} ${state.wifiRssi} dBm", state.wifiRssi > -90)
        StatusRow("Camera", if (state.cameraOk) "active" else "inactive", state.cameraOk)
        StatusRow("ESP32", if (state.espOk) "connected" else "no reply", state.espOk)
    }
}

@Composable
private fun StatusRow(label: String, value: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(if (ok) Color.Green else Color.Red))
        Spacer(Modifier.width(6.dp))
        Column {
            Text(label, fontSize = 10.sp, color = Color.Gray)
            Text(value, fontSize = 11.sp)
        }
    }
}