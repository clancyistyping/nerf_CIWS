package com.example.nerf_ciws

import android.content.Context
import android.net.wifi.WifiManager
import android.os.SystemClock
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.core.content.getSystemService
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

// 4:3 for both preview and analysis, so overlay maths is simple later
private val resolution4x3 = ResolutionSelector.Builder()
    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()

data class TrackerUiState(
    val parts: Parts? = null,
    val logs: List<String> = emptyList(),
    val part: Part = Part.UPPER,
    val armed: Boolean = false,
    val locked: Boolean = false,
    val espIp: String = "192.168.4.1",
    val wifiRssi: Int = -100,
    val cameraOk: Boolean = false,
    val espOk: Boolean = false,
)

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss")

class TrackerViewModel : ViewModel() {
//    camera feed
    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    private val preview = Preview.Builder()
        .setResolutionSelector(resolution4x3)
        .build()
        .apply { setSurfaceProvider { request -> _surfaceRequest.value = request } }

    suspend fun bindToCamera(appContext: Context, lifecycleOwner: LifecycleOwner) {
        val provider = ProcessCameraProvider.awaitInstance(appContext)
        provider.bindToLifecycle(
            lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
        )
        log("Camera started")        // Stay here until the caller is canceled, then release the camera
        try {
            awaitCancellation() } finally {
                provider.unbindAll()
            }
    }

//    UI
    private val _ui = MutableStateFlow(TrackerUiState())
    val ui: StateFlow<TrackerUiState> = _ui.asStateFlow()

    fun log(message: String) {
        val line = "${LocalTime.now().format(timeFormat)}   $message"
        _ui.update { it.copy(logs = (it.logs + line).takeLast(300))}
    }

    init { log("App started") }

//    Live Status for wifi and camera
    @Volatile private var lastFrameMs = 0L

    suspend fun monitorStatus(appContext: Context) {
        val wifi = appContext.getSystemService<WifiManager>()
        while (true) {
            @Suppress("DEPRECATION")
            val rssi = wifi?.connectionInfo?.rssi ?: -100
            val cameraOk = SystemClock.elapsedRealtime() - lastFrameMs < 1000
            _ui.update { it.copy(wifiRssi = rssi, cameraOk = cameraOk, espOk = esp.isConnected)}
            delay(500.milliseconds)
        }
    }

//    tracking using camera + ML Kit
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val poseAnalyzer = PoseAnalyzer(onParts = ::onParts, onError = ::log)

    private val analysis = ImageAnalysis.Builder()
        .setResolutionSelector(resolution4x3)
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .build()
        .apply { setAnalyzer(analysisExecutor, poseAnalyzer) }

//    Communication with ESP board
    private val esp = EspLink(viewModelScope, ::log)

    fun setEspIp(ip: String) = _ui.update { it.copy(espIp = ip) }
    fun connect() = esp.connect(_ui.value.espIp.trim())
    fun selectPart(part: Part) = _ui.update { it.copy(part = part)}
    fun setArmed(armed: Boolean) {
        _ui.update { it.copy(armed = armed) }
        log(if (armed) "ARMED" else "SAFE")
    }

    // temporary: Step 9 turns this into the real tracking logic

    private companion object {
        const val KP = 1.0f        // gain: command = KP * normalized error
        const val DEADZONE = 0.08f // "locked" when within +-8% of frame centre
    }

    private var lastFire = false

    private fun onParts(parts: Parts) {
        lastFrameMs = SystemClock.elapsedRealtime()
        val current = _ui.value
        val target = parts[current.part]

        if (target == null) { // lost the target: stop everything
            _ui.update { it.copy(parts = parts, locked = false) }
            esp.sendTrack(0f, 0f, false)
            setFire(false)
            return
        }
        // how far the target is from the centre, from -1 to +1
        val ex = (target.centerX - parts.width / 2f) / (parts.width / 2f)   // + means target is right
        val ey = (target.centerY - parts.height / 2f) / (parts.height / 2f) // + means target is below

        val pan = (KP * ex).coerceIn(-1f, 1f)
        val tilt = (-KP * ey).coerceIn(-1f, 1f) // flipped so + means up
        val locked = abs(ex) < DEADZONE && abs(ey) < DEADZONE

        // Safety: never fire in HEAD mode, and only when ARMED and centred
        val fire = current.armed && locked && current.part != Part.HEAD
        esp.sendTrack(pan, tilt, fire)
        _ui.update { it.copy(parts = parts, locked = locked) }
        setFire(fire)
    }

    private fun setFire(fire: Boolean) {
        if (fire != lastFire) {
            lastFire = fire
            log(if (fire) "FIRE signal -> ESP32" else "FIRE released")
        }
    }

    override fun onCleared() {
        esp.disconnect()
        poseAnalyzer.close()
        analysisExecutor.shutdown()
    }
}