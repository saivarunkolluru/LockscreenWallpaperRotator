package com.cyclelock.wallpapers

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cyclelock.wallpapers.ui.MainViewModel
import com.cyclelock.wallpapers.ui.navigation.CycleLockAppScaffold
import com.cyclelock.wallpapers.ui.theme.CycleLockTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            CycleLockTheme(
                themeMode = uiState.settings.themeMode,
                dynamicColors = uiState.settings.dynamicColors
            ) {
                CycleLockAppScaffold(
                    uiState = uiState,
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }
}
