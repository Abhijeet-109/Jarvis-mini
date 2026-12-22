package com.jarvis.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jarvis.assistant.feature.home.HomeScreen
import com.jarvis.assistant.feature.home.HomeViewModel

/**
 * Single launcher Activity hosting the Jetpack Compose UI.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as JarvisApp).appContainer

        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) {
                val viewModel: HomeViewModel = viewModel(
                    factory = HomeViewModel.provideFactory(appContainer),
                )
                HomeScreen(viewModel = viewModel)
            }
        }
    }
}
