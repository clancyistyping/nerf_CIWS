package com.example.nerf_ciws

import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Camera
@Composable
fun CiwsScreen(
    state: TrackerUiState,
    cameraContent: @Composable BoxScope.() -> Unit,
    onIpChange: (String) -> Unit,
    onConnect: () -> Unit,
    onArmedChange: (Boolean) -> Unit,
    onPartSelected: (Part) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(Color.Black).safeDrawingPadding())
    {
        // TOP HALF: camera
        Box(Modifier.weight(1f).fillMaxWidth(), content = cameraContent)
        // BOTTOM HALF: logs (big, left) + status (small, right)
        Row(Modifier.weight(1f).fillMaxWidth()) {
            LogPanel(state.logs, Modifier.weight(0.62f).fillMaxHeight())
            StatusPanel(
                state, onIpChange, onConnect, onArmedChange, onPartSelected,
                Modifier.weight(0.38f).fillMaxHeight(),
            )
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
private fun StatusPanel(
    state: TrackerUiState,
    onIpChange: (String) -> Unit,
    onConnect: () -> Unit,
    onArmedChange: (Boolean) -> Unit,
    onPartSelected: (Part) -> Unit,
    modifier: Modifier = Modifier,
) {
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
        HorizontalDivider()
        OutlinedTextField(
            value = state.espIp,
            onValueChange = onIpChange,
            singleLine = true,
            label = { Text("ESP32 IP", fontSize = 10.sp) },
            textStyle = TextStyle(fontSize = 12.sp),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
            Text("Connect", fontSize = 11.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = state.armed, onCheckedChange = onArmedChange)
            Spacer(Modifier.width(6.dp))
            Text(
                if (state.armed) "ARMED" else "SAFE",
                fontSize = 12.sp,
                color = if (state.armed) Color.Red else Color.Green,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Part.entries.forEach { part ->
                FilterChip(
                    selected = state.part == part,
                    onClick = { onPartSelected(part) },
                    label = { Text(part.name.take(1), fontSize = 10.sp) },
                )
            }
        }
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

@Composable
fun Overlay(state: TrackerUiState, modifier: Modifier = Modifier) {
    val parts = state.parts ?: return
    Canvas(modifier.fillMaxSize()) {
        // frame pixels -> screen pixels (ContentScale.Fit letterboxing)
        val scale = minOf(size.width / parts.width, size.height / parts.height)
        val origin = Offset(
            (size.width - parts.width * scale) / 2f,
            (size.height - parts.height * scale) / 2f
        )

        fun drawBox(box: Box?, color: Color, selected: Boolean) {
            if (box == null) return
            drawRect(
                color = color,
                topLeft = origin + Offset(box.left, box.top) * scale,
                size = Size((box.right - box.left) * scale, (box.bottom) - box.top * scale),
                style = Stroke(if (selected) 8f else 3f)
            )
        }
        drawBox(parts.head, Color.Red, state.part == Part.HEAD)
        drawBox(parts.upper, Color.Green, state.part == Part.UPPER)
        drawBox(parts.lower, Color.Cyan, state.part == Part.LOWER)

        // crosshair at the frame center, red once the target is locked.
        val center = origin + Offset(parts.width.toFloat(),
        parts.height.toFloat()) * (scale / 2f)
        val crosshair = if (state.locked) Color.Red else Color.White
        drawLine(crosshair, center - Offset(30f, 0f) , center +Offset(30f, 0f), 3f)
        drawLine(crosshair, center - Offset(0f, 30f), center + Offset(0f, 30f), 3f)
    }
}