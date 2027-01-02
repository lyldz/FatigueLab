package com.fatiguelab.app.ui

import com.fatiguelab.app.data.update.DownloadResult
import com.fatiguelab.app.data.update.UpdateCheckError
import com.fatiguelab.app.data.update.UpdateCheckResult
import com.fatiguelab.app.data.update.UpdateInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val tempFiles = mutableListOf<File>()

    private fun info(version: String = "v0.1.1") = UpdateInfo(
        version = version,
        downloadUrl = "https://github.com/lyldz/FatigueLab/releases/download/$version/FatigueLab-$version.apk",
        notes = "• Düzeltme",
        sizeBytes = 1024L,
        sha256Url = "https://github.com/lyldz/FatigueLab/releases/download/$version/FatigueLab-$version.apk.sha256",
    )

    private fun tempApk(): File {
        val dir = Files.createTempDirectory("fatiguelab-vm-test").toFile()
        val file = File(dir, "FatigueLab.apk").apply { writeText("fake-apk") }
        tempFiles.add(dir)
        return file
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        tempFiles.forEach { it.deleteRecursively() }
    }

    private fun viewModel(
        fetch: suspend () -> UpdateCheckResult = { UpdateCheckResult.Failed(UpdateCheckError.NETWORK) },
        download: suspend (UpdateInfo, (Long, Long) -> Unit) -> DownloadResult = { _, _ -> DownloadResult.Failed },
        canInstall: () -> Boolean = { false },
        currentVersion: String = "0.1.0",
    ) = UpdateViewModel(
        currentVersion = currentVersion,
        currentVersionCode = 1L,
        fetchLatest = fetch,
        downloadUpdate = download,
        canRequestPackageInstalls = canInstall,
    )

    @Test
    fun checkForUpdates_showsAvailableOnlyForNewerStableVersion() = runTest(dispatcher) {
        val available = info("v0.1.1")
        val vm = viewModel(fetch = { UpdateCheckResult.Available(available) })
        vm.checkForUpdates()
        assertEquals(UpdateUiState.Checking, vm.uiState.value)
        advanceUntilIdle()
        assertEquals(UpdateUiState.Available(available), vm.uiState.value)

        val same = viewModel(fetch = { UpdateCheckResult.Available(info("v0.1.0")) })
        same.checkForUpdates()
        advanceUntilIdle()
        assertEquals(UpdateUiState.UpToDate, same.uiState.value)

        val older = viewModel(fetch = { UpdateCheckResult.Available(info("v0.0.9")) })
        older.checkForUpdates()
        advanceUntilIdle()
        assertEquals(UpdateUiState.UpToDate, older.uiState.value)
    }

    @Test
    fun checkForUpdates_mapsEveryErrorToPlainTurkishMessage() = runTest(dispatcher) {
        for (error in UpdateCheckError.entries) {
            val vm = viewModel(fetch = { UpdateCheckResult.Failed(error) })
            vm.checkForUpdates()
            advanceUntilIdle()
            val state = vm.uiState.value
            assertTrue("Beklenen Failed, gelen $state", state is UpdateUiState.Failed)
            val message = (state as UpdateUiState.Failed).message
            assertEquals(UpdateViewModel.updateCheckErrorMessage(error), message)
            assertTrue(message.isNotBlank())
            assertFalse(message.contains("Exception"))
        }
        assertTrue(UpdateViewModel.UPDATE_ERROR_RATE_LIMIT.contains("istek sınırı"))
        assertTrue(UpdateViewModel.UPDATE_ERROR_NO_STABLE_RELEASE.contains("kararlı bir sürüm yok"))
        assertTrue(UpdateViewModel.UPDATE_ERROR_NETWORK.contains("Ağ hatası"))
    }

    @Test
    fun checkForUpdates_unexpectedExceptionMapsToNetworkError() = runTest(dispatcher) {
        val vm = viewModel(fetch = { throw IllegalStateException("boom") })
        vm.checkForUpdates()
        advanceUntilIdle()
        assertEquals(
            UpdateUiState.Failed(UpdateViewModel.UPDATE_ERROR_NETWORK),
            vm.uiState.value,
        )
    }

    @Test
    fun download_successWithoutInstallPermission_goesReadyToInstall() = runTest(dispatcher) {
        val apk = tempApk()
        val update = info()
        val progress = mutableListOf<Pair<Long, Long>>()
        val vm = viewModel(
            download = { _, onProgress ->
                onProgress(512L, 1024L)
                progress.add(512L to 1024L)
                DownloadResult.Ok(apk)
            },
            canInstall = { false },
        )
        vm.startUpdateDownload(update)
        assertEquals(UpdateUiState.Downloading(update, 0L, 1024L), vm.uiState.value)
        advanceUntilIdle()
        assertEquals(UpdateUiState.ReadyToInstall(update, apk), vm.uiState.value)
        assertNull(vm.installRequest.value)
        assertEquals(listOf(512L to 1024L), progress)
    }

    @Test
    fun download_successWithInstallPermission_requestsInstallAndResumeResetsToReady() = runTest(dispatcher) {
        val apk = tempApk()
        val update = info()
        val vm = viewModel(
            download = { _, _ -> DownloadResult.Ok(apk) },
            canInstall = { true },
        )
        vm.startUpdateDownload(update)
        advanceUntilIdle()
        assertEquals(UpdateUiState.Installing(update, apk), vm.uiState.value)
        val request = vm.installRequest.value
        assertNotNull(request)
        assertEquals(apk, request!!.apkFile)
        assertEquals(update, request.info)

        vm.onInstallLaunched(request.id)
        assertNull(vm.installRequest.value)
        assertEquals(UpdateUiState.Installing(update, apk), vm.uiState.value)

        vm.onResume()
        assertEquals(1, vm.resumeTick.value)
        assertEquals(UpdateUiState.ReadyToInstall(update, apk), vm.uiState.value)
    }

    @Test
    fun download_failuresProduceSpecificFailedStates() = runTest(dispatcher) {
        val update = info()
        val cases = listOf(
            DownloadResult.HashMismatch to UpdateViewModel.UPDATE_ERROR_HASH_MISMATCH,
            DownloadResult.NetworkError to UpdateViewModel.UPDATE_ERROR_DOWNLOAD_NETWORK,
            DownloadResult.IncompatibleApk to UpdateViewModel.UPDATE_ERROR_INCOMPATIBLE_APK,
            DownloadResult.Failed to UpdateViewModel.UPDATE_ERROR_DOWNLOAD_FAILED,
        )
        for ((result, expectedMessage) in cases) {
            val vm = viewModel(download = { _, _ -> result })
            vm.startUpdateDownload(update)
            advanceUntilIdle()
            assertEquals(UpdateUiState.Failed(expectedMessage, update), vm.uiState.value)
        }
    }

    @Test
    fun download_unexpectedExceptionMapsToDownloadFailedWithoutCrash() = runTest(dispatcher) {
        val update = info()
        val vm = viewModel(download = { _, _ -> throw IllegalStateException("boom") })
        vm.startUpdateDownload(update)
        advanceUntilIdle()
        assertEquals(
            UpdateUiState.Failed(UpdateViewModel.UPDATE_ERROR_DOWNLOAD_FAILED, update),
            vm.uiState.value,
        )
    }

    @Test
    fun download_missingDownloadedFileFailsSafely() = runTest(dispatcher) {
        val missing = File(Files.createTempDirectory("fatiguelab-missing").toFile(), "gone.apk")
        tempFiles.add(missing.parentFile!!)
        val vm = viewModel(download = { _, _ -> DownloadResult.Ok(missing) }, canInstall = { true })
        vm.startUpdateDownload(info())
        advanceUntilIdle()
        assertEquals(
            UpdateUiState.Failed(UpdateViewModel.UPDATE_ERROR_FILE_MISSING, info()),
            vm.uiState.value,
        )
    }

    @Test
    fun cancelDownload_returnsAvailableAndIgnoresCancellationOverwrite() = runTest(dispatcher) {
        val gate = CompletableDeferred<DownloadResult>()
        val update = info()
        val vm = viewModel(download = { _, _ -> gate.await() })
        vm.startUpdateDownload(update)
        runCurrent()
        assertEquals(UpdateUiState.Downloading(update, 0L, 1024L), vm.uiState.value)

        vm.cancelUpdateDownload()
        assertEquals(UpdateUiState.Available(update), vm.uiState.value)
        advanceUntilIdle()
        assertEquals(UpdateUiState.Available(update), vm.uiState.value)
    }

    @Test
    fun installReadyUpdate_handlesMissingPermissionMissingFileAndLaunchFailure() = runTest(dispatcher) {
        var canInstall = false
        val apk = tempApk()
        val update = info()
        val vm = viewModel(
            download = { _, _ -> DownloadResult.Ok(apk) },
            canInstall = { canInstall },
        )
        vm.startUpdateDownload(update)
        advanceUntilIdle()
        assertEquals(UpdateUiState.ReadyToInstall(update, apk), vm.uiState.value)

        // İzin yoksa kurulum isteği yayınlanmaz.
        vm.installReadyUpdate()
        assertNull(vm.installRequest.value)
        assertEquals(UpdateUiState.ReadyToInstall(update, apk), vm.uiState.value)

        // İzin verilip yeniden denendiğinde istek yayınlanır.
        canInstall = true
        vm.installReadyUpdate()
        val request = vm.installRequest.value
        assertNotNull(request)
        assertEquals(UpdateUiState.Installing(update, apk), vm.uiState.value)

        vm.onInstallLaunchFailed(request!!.id)
        assertNull(vm.installRequest.value)
        assertEquals(UpdateUiState.Failed(UpdateViewModel.UPDATE_ERROR_INSTALL_LAUNCH, update), vm.uiState.value)

        // Dosya kaybolursa güvenli hata.
        apk.delete()
        val missingVm = viewModel(
            download = { _, _ -> DownloadResult.Ok(apk) },
            canInstall = { true },
        )
        missingVm.startUpdateDownload(update)
        advanceUntilIdle()
        assertEquals(
            UpdateUiState.Failed(UpdateViewModel.UPDATE_ERROR_FILE_MISSING, update),
            missingVm.uiState.value,
        )
    }
}
