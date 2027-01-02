package com.fatiguelab.app.ui

import com.fatiguelab.app.data.update.UpdateInfo
import java.io.File

/** Uygulama içi güncelleyici durumu; indirme Activity kapsamlı ViewModel'de sürer. */
sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Available(val info: UpdateInfo) : UpdateUiState
    data class Downloading(
        val info: UpdateInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateUiState

    /** İndirme tamamlandı; kurulum izni/ekranı bekleniyor. */
    data class ReadyToInstall(
        val info: UpdateInfo,
        val apkFile: File,
        val autoInstall: Boolean = false,
    ) : UpdateUiState

    /** Kurulum ekranı açıldı; kullanıcı kurulumdan dönünce [ReadyToInstall]'a düşer. */
    data class Installing(
        val info: UpdateInfo,
        val apkFile: File,
    ) : UpdateUiState

    data class Failed(
        val message: String,
        val info: UpdateInfo? = null,
    ) : UpdateUiState
}

/** Activity/UI katmanının Android paket yükleyici intentini başlatması için istek. */
data class InstallRequest(
    val id: Long,
    val info: UpdateInfo,
    val apkFile: File,
)
