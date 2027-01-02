package com.fatiguelab.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fatiguelab.app.data.update.DownloadResult
import com.fatiguelab.app.data.update.UpdateCheckError
import com.fatiguelab.app.data.update.UpdateCheckResult
import com.fatiguelab.app.data.update.UpdateInfo
import com.fatiguelab.app.data.update.Updater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * GitHub Releases tabanlı uygulama içi güncelleyici durum tutucusu.
 *
 * Durum Activity kapsamlı ViewModel'de tutulduğu için ekran değişimi/kaydırma
 * indirmeyi veya denetim sonucunu sıfırlamaz; yalnızca açık "İptal" veya
 * ViewModel temizliği indirmeyi durdurur.
 */
class UpdateViewModel(
    val currentVersion: String,
    val currentVersionCode: Long = 0L,
    private val fetchLatest: suspend () -> UpdateCheckResult = { Updater.fetchLatest() },
    private val downloadUpdate: suspend (UpdateInfo, (Long, Long) -> Unit) -> DownloadResult = { _, _ ->
        DownloadResult.Failed
    },
    private val canRequestPackageInstalls: () -> Boolean = { false },
) : ViewModel() {

    private val _uiState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    private val _installRequest = MutableStateFlow<InstallRequest?>(null)
    val installRequest: StateFlow<InstallRequest?> = _installRequest.asStateFlow()

    private val _resumeTick = MutableStateFlow(0)
    val resumeTick: StateFlow<Int> = _resumeTick.asStateFlow()

    private var updateJob: Job? = null
    private val attempt = AtomicLong(0)
    private var nextInstallRequestId = 0L

    /** Güncellemeleri denetler; yeni kararlı sürüm varsa [UpdateUiState.Available] yapar. */
    fun checkForUpdates() {
        when (_uiState.value) {
            is UpdateUiState.Checking,
            is UpdateUiState.Downloading,
            is UpdateUiState.ReadyToInstall,
            is UpdateUiState.Installing,
            -> return
            else -> Unit
        }
        updateJob?.cancel()
        val currentAttempt = attempt.incrementAndGet()
        _uiState.value = UpdateUiState.Checking
        updateJob = viewModelScope.launch {
            try {
                val result = fetchLatest()
                if (attempt.get() != currentAttempt) return@launch
                _uiState.value = when (result) {
                    is UpdateCheckResult.Available -> if (Updater.isNewer(result.info.version, currentVersion)) {
                        UpdateUiState.Available(result.info)
                    } else {
                        UpdateUiState.UpToDate
                    }
                    is UpdateCheckResult.Failed -> UpdateUiState.Failed(updateCheckErrorMessage(result.error))
                }
            } catch (e: CancellationException) {
                if (attempt.get() == currentAttempt && _uiState.value is UpdateUiState.Checking) {
                    _uiState.value = UpdateUiState.Idle
                }
                throw e
            } catch (_: Exception) {
                if (attempt.get() == currentAttempt) {
                    _uiState.value = UpdateUiState.Failed(updateCheckErrorMessage(UpdateCheckError.NETWORK))
                }
            } finally {
                if (attempt.get() == currentAttempt) updateJob = null
            }
        }
    }

    /**
     * Güncellemeyi indirir. Başarıda kurulum izni varsa yükleyici isteği yayınlanır;
     * yoksa [UpdateUiState.ReadyToInstall] durumunda izin beklenir.
     */
    fun startUpdateDownload(info: UpdateInfo) {
        when (_uiState.value) {
            is UpdateUiState.Downloading,
            is UpdateUiState.Installing,
            -> return
            else -> Unit
        }
        updateJob?.cancel()
        _installRequest.value = null
        val currentAttempt = attempt.incrementAndGet()
        _uiState.value = UpdateUiState.Downloading(info, 0L, info.sizeBytes.coerceAtLeast(0L))
        updateJob = viewModelScope.launch {
            try {
                val result = downloadUpdate(info) { done, total ->
                    _uiState.update { state ->
                        if (attempt.get() == currentAttempt &&
                            state is UpdateUiState.Downloading &&
                            state.info.downloadUrl == info.downloadUrl
                        ) {
                            state.copy(
                                downloadedBytes = done.coerceAtLeast(0L),
                                totalBytes = if (total > 0L) total else state.totalBytes,
                            )
                        } else {
                            state
                        }
                    }
                }
                if (attempt.get() != currentAttempt) return@launch
                when (result) {
                    is DownloadResult.Ok -> {
                        if (!result.file.exists()) {
                            _uiState.value = UpdateUiState.Failed(UPDATE_ERROR_FILE_MISSING, info)
                        } else if (canRequestPackageInstalls()) {
                            launchInstall(info, result.file)
                        } else {
                            _uiState.value = UpdateUiState.ReadyToInstall(info, result.file)
                        }
                    }
                    DownloadResult.HashMismatch -> _uiState.value =
                        UpdateUiState.Failed(UPDATE_ERROR_HASH_MISMATCH, info)
                    DownloadResult.NetworkError -> _uiState.value =
                        UpdateUiState.Failed(UPDATE_ERROR_DOWNLOAD_NETWORK, info)
                    DownloadResult.IncompatibleApk -> _uiState.value =
                        UpdateUiState.Failed(UPDATE_ERROR_INCOMPATIBLE_APK, info)
                    DownloadResult.Failed -> _uiState.value =
                        UpdateUiState.Failed(UPDATE_ERROR_DOWNLOAD_FAILED, info)
                }
            } catch (e: CancellationException) {
                if (attempt.get() == currentAttempt) {
                    val state = _uiState.value
                    if (state is UpdateUiState.Downloading) {
                        _uiState.value = UpdateUiState.Available(state.info)
                    }
                }
                throw e
            } catch (_: Exception) {
                if (attempt.get() == currentAttempt) {
                    _uiState.value = UpdateUiState.Failed(UPDATE_ERROR_DOWNLOAD_FAILED, info)
                }
            } finally {
                if (attempt.get() == currentAttempt) updateJob = null
            }
        }
    }

    /** İndirilmiş APK'yı yeniden indirmeden kurulum ekranına verir. */
    fun installReadyUpdate() {
        val current = _uiState.value
        val info: UpdateInfo
        val apkFile: File
        when (current) {
            is UpdateUiState.ReadyToInstall -> {
                info = current.info
                apkFile = current.apkFile
            }
            is UpdateUiState.Installing -> {
                info = current.info
                apkFile = current.apkFile
            }
            else -> return
        }
        if (!apkFile.exists()) {
            _uiState.value = UpdateUiState.Failed(UPDATE_ERROR_FILE_MISSING, info)
            return
        }
        if (!canRequestPackageInstalls()) {
            if (current is UpdateUiState.Installing) {
                _uiState.value = UpdateUiState.ReadyToInstall(info, apkFile)
            }
            return
        }
        launchInstall(info, apkFile)
    }

    /** Yalnızca açık "İndirmeyi iptal et" eylemi indirmeyi durdurur. */
    fun cancelUpdateDownload() {
        val current = _uiState.value
        if (current is UpdateUiState.Downloading) {
            attempt.incrementAndGet()
            updateJob?.cancel()
            updateJob = null
            _uiState.value = UpdateUiState.Available(current.info)
        }
    }

    /** Activity/UI kurulum intentini başarıyla başlattığında çağırır. */
    fun onInstallLaunched(requestId: Long) {
        if (_installRequest.value?.id == requestId) {
            _installRequest.value = null
        }
    }

    /** Activity/UI kurulum intentini başlatamadığında çağırır. */
    fun onInstallLaunchFailed(requestId: Long) {
        val request = _installRequest.value
        if (request?.id != requestId) return
        _installRequest.value = null
        _uiState.value = UpdateUiState.Failed(UPDATE_ERROR_INSTALL_LAUNCH, request.info)
    }

    /**
     * Her `ON_RESUME` olayında çağrılır: kurulum ekranından dönüşte [Installing]
     * durumunu [ReadyToInstall]'a düşürür ve izin durumunun UI'da tazelenmesi için
     * [resumeTick] değerini artırır.
     */
    fun onResume() {
        _resumeTick.update { it + 1 }
        when (val current = _uiState.value) {
            is UpdateUiState.Installing -> {
                _installRequest.value = null
                _uiState.value = UpdateUiState.ReadyToInstall(current.info, current.apkFile)
            }
            else -> Unit
        }
    }

    private fun launchInstall(info: UpdateInfo, apkFile: File) {
        if (!apkFile.exists()) {
            _uiState.value = UpdateUiState.Failed(UPDATE_ERROR_FILE_MISSING, info)
            return
        }
        val id = ++nextInstallRequestId
        _installRequest.value = InstallRequest(id, info, apkFile)
        _uiState.value = UpdateUiState.Installing(info, apkFile)
    }

    companion object {
        internal const val UPDATE_ERROR_NETWORK =
            "Ağ hatası: güncelleme bilgisi alınamadı. İnterneti kontrol edip tekrar deneyin."
        internal const val UPDATE_ERROR_RATE_LIMIT =
            "GitHub istek sınırına ulaşıldı. Lütfen bir süre sonra tekrar deneyin."
        internal const val UPDATE_ERROR_NO_STABLE_RELEASE =
            "Henüz yayımlanmış kararlı bir sürüm yok. Kararlı sürüm yayımlandığında buradan güncelleyebilirsiniz."
        internal const val UPDATE_ERROR_HTTP =
            "Sunucu hatası: güncelleme bilgisi alınamadı. Lütfen daha sonra tekrar deneyin."
        internal const val UPDATE_ERROR_INVALID_RESPONSE =
            "Güncelleme bilgisi okunamadı. Lütfen daha sonra tekrar deneyin."
        internal const val UPDATE_ERROR_MISSING_APK =
            "Bu sürüm için indirilebilir bir APK bulunamadı."
        internal const val UPDATE_ERROR_UNTRUSTED_URL =
            "Güncelleme bağlantısı güvenilir değil; güvenlik için işlem durduruldu."
        internal const val UPDATE_ERROR_HASH_MISMATCH =
            "İndirilen dosya bütünlük kontrolünden geçmedi; güvenlik için iptal edildi."
        internal const val UPDATE_ERROR_INCOMPATIBLE_APK =
            "İndirilen APK bu uygulamayla uyumlu değil (paket adı, sürüm veya imza farklı). " +
                "Güncellemeyi GitHub sürümlerinden el ile yükleyin."
        internal const val UPDATE_ERROR_DOWNLOAD_NETWORK =
            "Ağ hatası: güncelleme indirilemedi. İnterneti kontrol edip tekrar deneyin."
        internal const val UPDATE_ERROR_DOWNLOAD_FAILED =
            "Güncelleme indirilemedi. Tekrar deneyin."
        internal const val UPDATE_ERROR_FILE_MISSING =
            "İndirilen güncelleme dosyası bulunamadı. Güncellemeyi yeniden indirin."
        internal const val UPDATE_ERROR_INSTALL_LAUNCH = "Kurulum ekranı açılamadı."

        internal fun updateCheckErrorMessage(error: UpdateCheckError): String = when (error) {
            UpdateCheckError.NETWORK -> UPDATE_ERROR_NETWORK
            UpdateCheckError.RATE_LIMITED -> UPDATE_ERROR_RATE_LIMIT
            UpdateCheckError.NO_STABLE_RELEASE -> UPDATE_ERROR_NO_STABLE_RELEASE
            UpdateCheckError.HTTP_ERROR -> UPDATE_ERROR_HTTP
            UpdateCheckError.INVALID_RESPONSE -> UPDATE_ERROR_INVALID_RESPONSE
            UpdateCheckError.MISSING_APK -> UPDATE_ERROR_MISSING_APK
            UpdateCheckError.UNTRUSTED_URL -> UPDATE_ERROR_UNTRUSTED_URL
        }

        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return UpdateViewModel(
                        currentVersion = Updater.currentVersion(appContext),
                        currentVersionCode = Updater.currentVersionCode(appContext),
                        fetchLatest = { Updater.fetchLatest() },
                        downloadUpdate = { info, onProgress ->
                            Updater.download(appContext, info, onProgress)
                        },
                        canRequestPackageInstalls = {
                            runCatching {
                                appContext.packageManager.canRequestPackageInstalls()
                            }.getOrDefault(false)
                        },
                    ) as T
                }
            }
        }
    }
}
