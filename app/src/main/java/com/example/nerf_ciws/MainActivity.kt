package com.example.nerf_ciws

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CiwsApp()
            }
        }
    }
}

@Composable
fun CiwsApp(viewModel: TrackerViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val surfaceRequest by
            viewModel.surfaceRequest.collectAsStateWithLifecycle()
    val state by viewModel.ui.collectAsStateWithLifecycle()

    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }

    LaunchedEffect(Unit) { if (!granted)
        launcher.launch(Manifest.permission.CAMERA)
    }
    LaunchedEffect(granted, lifecycleOwner) {
        if (granted) viewModel.bindToCamera(context.applicationContext, lifecycleOwner)
    }

    LaunchedEffect(Unit) { viewModel.monitorStatus(context.applicationContext) }

    CiwsScreen(
        state = state,
        cameraContent = {
            if (granted) {
                surfaceRequest?.let { request ->
                    CameraXViewfinder(
                        surfaceRequest = request,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }
                Overlay(state)
            } else {
                Text("Camera permission needed", Modifier.align(Alignment.Center))
            }
        },
        onIpChange = viewModel::setEspIp,
        onConnect = viewModel::connect,
        onArmedChange = viewModel::setArmed,
        onPartSelected = viewModel::selectPart,
    )
}