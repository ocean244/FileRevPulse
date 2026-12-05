package com.ocean244.filerevpulse.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ocean244.filerevpulse.BuildConfig
import com.ocean244.filerevpulse.cloud.CloudDeviceScanResult
import com.ocean244.filerevpulse.cloud.CloudScanner

@Composable
fun MainScreen(variantTitle: String = BuildConfig.VARIANT_TITLE, oauthCallbackUri: String? = null) {
    val context = LocalContext.current
    var scanResult by remember { mutableStateOf<CloudDeviceScanResult?>(null) }
    var statusLine by remember(oauthCallbackUri) {
        mutableStateOf(
            if (!oauthCallbackUri.isNullOrBlank()) {
                "Odebrano zwrot OAuth: $oauthCallbackUri"
            } else {
                "Gotowy do skanowania"
            }
        )
    }

    fun runScan() {
        val res = CloudScanner.scanDevice(
            context = context,
            gdriveClientId = BuildConfig.GDRIVE_CLIENT_ID,
            onedriveClientId = BuildConfig.ONEDRIVE_CLIENT_ID,
            dropboxClientId = BuildConfig.DROPBOX_CLIENT_ID
        )
        scanResult = res
        statusLine = "${res.note}: ${res.mediaCount} plików (${res.localBytes} B)"
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        runScan()
    }

    val singlePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        runScan()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "FileRevPulse $variantTitle",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(text = statusLine)
        scanResult?.let { s ->
            Text(text = "Pliki: ${s.mediaCount} | Rozmiar: ${s.localBytes} B | OAuth: ${s.oauthConfigured}")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    multiPermLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_MEDIA_IMAGES,
                            Manifest.permission.READ_MEDIA_VIDEO,
                            Manifest.permission.READ_MEDIA_AUDIO
                        )
                    )
                } else {
                    singlePermLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
            }) {
                Text(text = "Skanuj")
            }
            Button(onClick = { runScan() }) {
                Text(text = "Odśwież")
            }
        }
    }
}
