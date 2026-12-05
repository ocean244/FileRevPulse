package com.ocean244.filerevpulse

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ocean244.filerevpulse.ui.MainScreen

class MainActivity : ComponentActivity() {
    private var lastOauthUri by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lastOauthUri = intent?.dataString
        setContent {
            MaterialTheme {
                MainScreen(
                    variantTitle = BuildConfig.VARIANT_TITLE,
                    oauthCallbackUri = lastOauthUri
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.dataString?.let { uriStr ->
            lastOauthUri = uriStr
        }
    }
}
