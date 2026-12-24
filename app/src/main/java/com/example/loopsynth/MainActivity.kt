package com.example.loopsynth

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.loopsynth.audio.AudioFocus
import com.example.loopsynth.audio.SampleStore
import com.example.loopsynth.data.LoopRepository
import com.example.loopsynth.data.PreferencesStore
import com.example.loopsynth.ui.LoopSynthApp
import com.example.loopsynth.ui.theme.LoopSynthTheme

class MainActivity : ComponentActivity() {
    private val viewModel: LoopViewModel by viewModels {
        viewModelFactory {
            initializer {
                LoopViewModel(
                    repository = LoopRepository(
                        PreferencesStore(application.getSharedPreferences(LoopRepository.PREFERENCES, MODE_PRIVATE))
                    ),
                    samples = SampleStore(application.filesDir),
                    audioFocus = AudioFocus(application)
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val transparent = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = transparent, navigationBarStyle = transparent)
        setContent {
            LoopSynthTheme {
                LoopSynthApp(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.startAudio()
    }

    override fun onPause() {
        viewModel.pauseAudio()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
