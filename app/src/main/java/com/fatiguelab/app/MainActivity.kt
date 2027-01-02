package com.fatiguelab.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.fatiguelab.app.data.FatigueLabContainer
import com.fatiguelab.app.data.update.Updater
import com.fatiguelab.app.ui.FatigueLabApp
import com.fatiguelab.app.ui.UpdateViewModel
import com.fatiguelab.app.ui.theme.FatigueLabTheme
import com.fatiguelab.app.worker.FatigueWorkScheduler
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val updateViewModel: UpdateViewModel by viewModels {
        UpdateViewModel.factory(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        val container = FatigueLabContainer.getInstance(this)
        lifecycleScope.launch {
            // Aşama 2 takibi: ilk açılışta openGym kataloğunu Room'a seed et.
            runCatching { container.ensureCatalogSeeded() }
            // Aşama 3 takibi: aktif veri kaynağı moduna göre işi zamanla.
            FatigueWorkScheduler.scheduleForCurrentMode(
                context = this@MainActivity,
                appPreferencesStore = container.appPreferencesStore,
                periodic = true,
            )
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                updateViewModel.installRequest.collect { request ->
                    if (request == null) return@collect
                    val launched = runCatching {
                        Updater.install(this@MainActivity, request.apkFile)
                    }.getOrDefault(false)
                    if (launched) {
                        updateViewModel.onInstallLaunched(request.id)
                    } else {
                        updateViewModel.onInstallLaunchFailed(request.id)
                    }
                }
            }
        }

        setContent {
            FatigueLabTheme {
                FatigueLabApp(updateViewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Kurulum/izin ayarlarından dönüşte izin durumunu ve kurulum ekranı durumunu tazele.
        updateViewModel.onResume()
    }
}
