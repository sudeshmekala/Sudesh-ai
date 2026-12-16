package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.security.configureAppCheck
import com.example.ui.TabPilotApp
import com.example.ui.TabPilotViewModel
import com.example.ui.theme.TabPilotTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        val viewModel =
            ViewModelProvider(this, TabPilotViewModel.Factory(application))[
                TabPilotViewModel::class.java
            ]

        setContent {
            TabPilotTheme {
                TabPilotApp(viewModel = viewModel)
            }
        }
    }
}
