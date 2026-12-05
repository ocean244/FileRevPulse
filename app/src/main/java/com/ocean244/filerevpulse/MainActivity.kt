package com.ocean244.filerevpulse

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ocean244.filerevpulse.ui.MainScreen

class MainActivity : ComponentActivity() {
    private var latestCallbackUri by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        latestCallbackUri = intent?.data?.toString()
        setContent {
            MainScreen(
                variantTitle = BuildConfig.VARIANT_TITLE,
                oauthCallbackUri = latestCallbackUri
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.toString()?.let { uri ->
            latestCallbackUri = uri
        }
    }
}
