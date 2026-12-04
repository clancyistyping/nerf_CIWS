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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors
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
            _ui.update { it.copy(wifiRssi = rssi, cameraOk = cameraOk) }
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

    // temporary: Step 9 turns this into the real tracking logic
    private fun onParts(parts: Parts) {
        lastFrameMs = SystemClock.elapsedRealtime()
        _ui.update { it.copy(parts = parts) }
    }

    override fun onCleared() {
        poseAnalyzer.close()
        analysisExecutor.shutdown()
    }
}