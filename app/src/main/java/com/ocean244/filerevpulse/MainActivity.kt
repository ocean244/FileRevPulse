package com.ocean244.filerevpulse
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import com.ocean244.filerevpulse.ui.MainScreen
class MainActivity : ComponentActivity() {
    private var pendingCallbackUri by mutableStateOf<Uri?>(null)
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); pendingCallbackUri = intent?.data; setContent { MaterialTheme { Surface { MainScreen(pendingCallbackUri) { pendingCallbackUri = null } } } } }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); pendingCallbackUri = intent.data }
}
