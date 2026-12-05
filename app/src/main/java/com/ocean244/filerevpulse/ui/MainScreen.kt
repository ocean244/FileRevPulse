package com.ocean244.filerevpulse.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.ocean244.filerevpulse.BuildConfig

@Composable
fun MainScreen(variantTitle: String = "Core") {
    val context = LocalContext.current
    var statusText by remember { mutableStateOf("FileRevPulse [$variantTitle] gotowy") }

    val authLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        statusText = if (result.resultCode == Activity.RESULT_OK) {
            "Autoryzacja zakończona sukcesem"
        } else {
            "Autoryzacja anulowana lub nieukończona"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "FileRevPulse — $variantTitle",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(text = statusText)
        Button(onClick = {
            val clientId = BuildConfig.GDRIVE_CLIENT_ID
            if (clientId.isBlank()) {
                statusText = "Tryb lokalny (brak GDRIVE_CLIENT_ID)"
            } else {
                val request = AuthorizationRequest.builder()
                    .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.readonly")))
                    .requestOfflineAccess(clientId)
                    .build()
                Identity.getAuthorizationClient(context)
                    .authorize(request)
                    .addOnSuccessListener { authResult ->
                        val pendingIntent = authResult.pendingIntent
                        if (pendingIntent != null) {
                            authLauncher.launch(
                                androidx.activity.result.IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                            )
                        } else {
                            statusText = "Token uzyskany bezpośrednio"
                        }
                    }
                    .addOnFailureListener { err ->
                        statusText = "Błąd autoryzacji: ${err.localizedMessage ?: "nieznany"}"
                    }
            }
        }) {
            Text(text = "Sprawdź autoryzację")
        }
    }
}
