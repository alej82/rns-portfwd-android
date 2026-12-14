package io.areche.portfwd

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.areche.portfwd.ui.PortfwdRoot

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val host = (application as PortfwdApplication).host
        setContent {
            PortfwdTheme {
                val connectVm: ConnectViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            ConnectViewModel(host, createSavedStateHandle())
                        }
                    }
                )
                val sessionVm: SessionViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer { SessionViewModel(host) }
                    }
                )
                PortfwdRoot(
                    host = host,
                    connectVm = connectVm,
                    sessionVm = sessionVm,
                    onExit = { finish() },
                )
            }
        }
    }
}
