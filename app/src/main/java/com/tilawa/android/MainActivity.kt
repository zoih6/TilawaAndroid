package com.tilawa.android

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tilawa.android.ui.screens.TilawaAppShell
import com.tilawa.android.ui.theme.TilawaTheme
import com.tilawa.android.ui.viewmodel.TilawaViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as TilawaApplication

        setContent {
            val vm: TilawaViewModel = viewModel(
                factory = TilawaViewModel.Factory(
                    appContext = applicationContext,
                    quranRepo = app.quranRepository,
                    settingsRepo = app.settingsRepository,
                    assetManager = app.modelAssetManager
                )
            )
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            // Keep screen awake during active recitation
            LaunchedEffect(uiState.isListening) {
                if (uiState.isListening) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            val permissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    vm.startRecitation()
                } else {
                    vm.onMicrophonePermissionDenied()
                }
            }

            val requestMicAndStart: () -> Unit = {
                val hasMic = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    vm.startRecitation()
                } else {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            TilawaTheme(readingTheme = uiState.settings.readingTheme) {
                TilawaAppShell(
                    uiState = uiState,
                    viewModel = vm,
                    onStartRecitationRequested = requestMicAndStart
                )
            }
        }
    }
}
