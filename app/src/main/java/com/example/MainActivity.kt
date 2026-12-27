package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.AstraPulseRoot
import com.example.ui.AstraPulseViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: AstraPulseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF0B0F14.toInt()),
            navigationBarStyle = SystemBarStyle.dark(0xFF131A22.toInt())
        )
        viewModel.lockMaxRefreshRate(window)
        setContent {
            AstraPulseRoot(
                viewModel = viewModel,
                activity = this
            )
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-assert high refresh rate because gaming OS skins may reset it after backgrounding
        viewModel.lockMaxRefreshRate(window)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            viewModel.lockMaxRefreshRate(window)
        }
    }
}
