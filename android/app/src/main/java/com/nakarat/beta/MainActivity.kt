package com.nakarat.beta

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import com.nakarat.beta.ui.NakaratApp
import com.nakarat.beta.ui.theme.NakaratTheme

class MainActivity : ComponentActivity() {
    private val viewModel: NakaratViewModel by viewModels()
    private val latestIntent = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        latestIntent.value = intent
        viewModel.handleAuthRedirect(intent?.data)
        setContent {
            NakaratTheme {
                NakaratApp(
                    viewModel = viewModel,
                    incomingIntent = latestIntent.value,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        latestIntent.value = intent
        viewModel.handleAuthRedirect(intent.data)
    }
}
