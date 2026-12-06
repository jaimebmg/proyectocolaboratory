package app.irremote.universal.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.irremote.core.update.ReleaseInfo
import app.irremote.core.update.UpdateCheck
import app.irremote.core.update.UpdateChecker
import app.irremote.core.update.UpdateError
import app.irremote.universal.AppContainer
import app.irremote.universal.BuildConfig
import app.irremote.universal.data.UpdateException
import app.irremote.universal.data.UpdateNetwork
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object Checking : UpdateUi
    data class UpToDate(val latestVersionCode: Int?) : UpdateUi
    data class Available(val release: ReleaseInfo) : UpdateUi
    data class Downloading(val release: ReleaseInfo, val done: Long, val total: Long) : UpdateUi
    data class ReadyToInstall(val release: ReleaseInfo, val file: File) : UpdateUi

    /** [retry] is the release to download again, or null when the failure was in the check itself. */
    data class Failed(val error: UpdateError, val retry: ReleaseInfo? = null) : UpdateUi
}

/** Manual-only updater: nothing runs until the user taps a button. */
class UpdateViewModel(container: AppContainer) : ViewModel() {
    private val updatesDir = File(container.appContext.cacheDir, "updates")
    private val mutableState = MutableStateFlow<UpdateUi>(UpdateUi.Idle)
    val state: StateFlow<UpdateUi> = mutableState.asStateFlow()
    private var job: Job? = null

    val installedVersionCode: Int = BuildConfig.VERSION_CODE
    val installedVersionName: String = BuildConfig.VERSION_NAME
    val enabled: Boolean = BuildConfig.UPDATES_ENABLED

    init {
        // Remove leftovers of earlier downloads (already installed or abandoned).
        viewModelScope.launch(Dispatchers.IO) { cleanup() }
    }

    private fun cleanup() {
        updatesDir.listFiles()?.forEach { it.delete() }
    }

    fun check() {
        if (!enabled || job?.isActive == true) return
        mutableState.value = UpdateUi.Checking
        job = viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    UpdateChecker.check(UpdateNetwork.fetchReleasesJson(), installedVersionCode)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                UpdateCheck.Failed(errorOf(e), e.message ?: "")
            }
            mutableState.value = when (result) {
                is UpdateCheck.Available -> UpdateUi.Available(result.release)
                is UpdateCheck.UpToDate -> UpdateUi.UpToDate(result.latestVersionCode)
                is UpdateCheck.Failed -> UpdateUi.Failed(result.error)
            }
        }
    }

    fun download(release: ReleaseInfo) {
        if (!enabled || job?.isActive == true) return
        mutableState.value = UpdateUi.Downloading(release, 0, release.sizeBytes)
        job = viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    cleanup()
                    updatesDir.mkdirs()
                    val expected = release.sha256 ?: release.sha256Url?.let {
                        UpdateChecker.parseSha256File(UpdateNetwork.fetchSmallText(it))
                    } ?: throw UpdateException(UpdateError.NO_SHA)
                    val dest = File(updatesDir, UpdateChecker.APK_ASSET_NAME)
                    val actual = UpdateNetwork.download(release.apkUrl, dest, UpdateChecker.MAX_APK_BYTES) { done, total ->
                        mutableState.value = UpdateUi.Downloading(release, done, if (total > 0) total else release.sizeBytes)
                    }
                    if (!actual.equals(expected, ignoreCase = true)) {
                        dest.delete()
                        throw UpdateException(UpdateError.HASH_MISMATCH)
                    }
                    dest
                }
                mutableState.value = UpdateUi.ReadyToInstall(release, file)
            } catch (e: CancellationException) {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { cleanup() }
                mutableState.value = UpdateUi.Available(release)
                throw e
            } catch (e: Throwable) {
                mutableState.value = UpdateUi.Failed(errorOf(e), release)
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    private fun errorOf(e: Throwable): UpdateError = when (e) {
        is UpdateException -> e.error
        is UnknownHostException, is SocketTimeoutException, is ConnectException, is SSLException -> UpdateError.NO_NETWORK
        is IOException -> UpdateError.IO_ERROR
        else -> UpdateError.IO_ERROR
    }
}
