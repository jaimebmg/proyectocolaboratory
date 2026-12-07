package app.irremote.universal.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.irremote.core.model.AppData
import app.irremote.core.model.AppSettings
import app.irremote.core.model.BackupCodec
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.Device
import app.irremote.core.codes.ProfileSync
import app.irremote.core.model.Macro
import app.irremote.core.model.MacroRecorder
import app.irremote.core.model.MacroStep
import app.irremote.core.model.MacroPlanner
import app.irremote.core.model.PlannedStep
import app.irremote.core.model.RemoteButton
import app.irremote.universal.AppContainer
import app.irremote.universal.R
import app.irremote.universal.domain.SendResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Steps (and optional suggested name) that the macro editor loads when creating a new macro. */
class MacroDraft(val name: String, val steps: List<MacroStep>)

class MainViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository
    private val sender = container.sender

    val data: StateFlow<AppData> = repository.data
    val loaded: StateFlow<Boolean> = repository.loaded
    val hasEmitter: Boolean = container.transmitter.hasEmitter
    val carrierRanges = container.transmitter.carrierRanges

    private val eventFlow = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = eventFlow.asSharedFlow()

    private val runningMacro = MutableStateFlow<String?>(null)
    val runningMacroId: StateFlow<String?> = runningMacro.asStateFlow()

    /** Pre-filled content for the next new macro (templates, recorder). Cleared by the editor on save/leave. */
    var macroDraft: MacroDraft? = null
        private set

    private var recorder: MacroRecorder? = null
    private val recordingState = MutableStateFlow<Int?>(null)

    /** Number of presses recorded so far, or null when not recording. */
    val recordingCount: StateFlow<Int?> = recordingState.asStateFlow()

    private var pressJob: Job? = null
    private var macroJob: Job? = null

    init {
        viewModelScope.launch { repository.load() }
    }

    private fun emit(res: Int, vararg args: String) {
        eventFlow.tryEmit(UiEvent(res, args.toList()))
    }

    private fun report(result: SendResult) {
        when (result) {
            is SendResult.Ok -> Unit
            is SendResult.NoEmitter -> emit(R.string.msg_no_emitter)
            is SendResult.Invalid -> emit(R.string.msg_invalid_code, result.reason)
            is SendResult.Failed -> emit(R.string.msg_send_failed, result.reason)
        }
    }

    // ---- transmission ------------------------------------------------------------------

    /** Button pressed down: sends immediately and keeps repeating while held (repeatable keys). */
    fun pressStart(device: Device, button: RemoteButton) {
        recorder?.let {
            it.record(device.id, button.id)
            recordingState.value = it.pressCount
        }
        pressJob?.cancel()
        val interval = data.value.settings.repeatIntervalMs.toLong()
        pressJob = viewModelScope.launch {
            sender.hold(device.id, button, interval) { report(it) }
        }
    }

    /** Button released (or the gesture was cancelled). */
    fun pressEnd() {
        pressJob?.cancel()
        pressJob = null
    }

    /** Sends an arbitrary action once (editor "test" button). */
    fun testAction(action: ButtonAction) {
        viewModelScope.launch { report(sender.tap("editor-test", action)) }
    }

    // ---- devices -----------------------------------------------------------------------

    fun addDevice(device: Device) = repository.update { it.copy(devices = it.devices + device) }

    fun updateDevice(device: Device) = repository.update { d ->
        d.copy(devices = d.devices.map { if (it.id == device.id) device else it })
    }

    fun deleteDevice(deviceId: String) = repository.update { d ->
        d.copy(
            devices = d.devices.filterNot { it.id == deviceId },
            // macros keep working; steps of the removed device are reported as skipped when run
        )
    }

    fun toggleDeviceFavorite(deviceId: String) = repository.update { d ->
        d.copy(devices = d.devices.map { if (it.id == deviceId) it.copy(favorite = !it.favorite) else it })
    }

    fun upsertButton(deviceId: String, button: RemoteButton) = repository.update { d ->
        d.copy(
            devices = d.devices.map { dev ->
                if (dev.id != deviceId) {
                    dev
                } else if (dev.buttons.any { it.id == button.id }) {
                    dev.copy(buttons = dev.buttons.map { if (it.id == button.id) button else it })
                } else {
                    dev.copy(buttons = dev.buttons + button)
                }
            },
        )
    }

    fun deleteButton(deviceId: String, buttonId: String) = repository.update { d ->
        d.copy(
            devices = d.devices.map { dev ->
                if (dev.id == deviceId) dev.copy(buttons = dev.buttons.filterNot { it.id == buttonId }) else dev
            },
        )
    }

    /** Adds to [deviceId] the keys its built-in profile has and the device lacks. */
    fun syncDeviceWithProfile(deviceId: String) {
        val device = data.value.devices.firstOrNull { it.id == deviceId } ?: return
        val updated = ProfileSync.update(device)
        val added = updated.buttons.size - device.buttons.size
        if (added > 0) {
            updateDevice(updated)
            emit(R.string.msg_sync_done, added.toString())
        } else {
            emit(R.string.msg_sync_none)
        }
    }

    fun showMessage(res: Int) = emit(res)

    // ---- macros ------------------------------------------------------------------------

    fun setMacroDraft(name: String, steps: List<MacroStep>) {
        macroDraft = MacroDraft(name, steps)
    }

    fun clearMacroDraft() {
        macroDraft = null
    }

    fun startRecording() {
        recorder = MacroRecorder(data.value.settings.defaultMacroDelayMs)
        recordingState.value = 0
        emit(R.string.msg_recording_started)
    }

    /** Stops recording and stores the result as the macro draft. Returns false when nothing was recorded. */
    fun finishRecording(): Boolean {
        val steps = recorder?.steps.orEmpty()
        recorder = null
        recordingState.value = null
        if (steps.isEmpty()) {
            emit(R.string.msg_recording_empty)
            return false
        }
        macroDraft = MacroDraft("", steps)
        return true
    }

    fun cancelRecording() {
        recorder = null
        recordingState.value = null
    }

    fun upsertMacro(macro: Macro) = repository.update { d ->
        if (d.macros.any { it.id == macro.id }) {
            d.copy(macros = d.macros.map { if (it.id == macro.id) macro else it })
        } else {
            d.copy(macros = d.macros + macro)
        }
    }

    fun deleteMacro(macroId: String) = repository.update { d ->
        d.copy(macros = d.macros.filterNot { it.id == macroId })
    }

    fun toggleMacroFavorite(macroId: String) = repository.update { d ->
        d.copy(macros = d.macros.map { if (it.id == macroId) it.copy(favorite = !it.favorite) else it })
    }

    fun runMacro(macro: Macro) {
        if (macroJob?.isActive == true) {
            emit(R.string.msg_macro_busy)
            return
        }
        val plan = MacroPlanner.plan(macro, data.value.devices)
        if (plan.skipped > 0) emit(R.string.msg_macro_skipped, plan.skipped.toString())
        runningMacro.value = macro.id
        macroJob = viewModelScope.launch {
            try {
                var firstSend = true
                for (step in plan.steps) {
                    when (step) {
                        is PlannedStep.Delay -> delay(step.millis.toLong())
                        is PlannedStep.Send -> {
                            if (!firstSend) delay(MIN_GAP_BETWEEN_SENDS_MS)
                            firstSend = false
                            val r = sender.tapButton(step.device, step.button)
                            report(r)
                            if (r is SendResult.NoEmitter || r is SendResult.Failed) return@launch
                        }
                    }
                }
                emit(R.string.msg_macro_done, macro.name)
            } catch (e: CancellationException) {
                throw e
            } finally {
                runningMacro.value = null
            }
        }
    }

    fun cancelMacro() {
        macroJob?.cancel()
    }

    // ---- settings / backup -------------------------------------------------------------

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        repository.update { it.copy(settings = transform(it.settings).sanitized()) }
    }

    fun exportTo(uri: Uri) {
        viewModelScope.launch {
            val json = BackupCodec.encode(data.value)
            val ok = withContext(Dispatchers.IO) {
                try {
                    val out = container.appContext.contentResolver.openOutputStream(uri, "wt")
                    if (out == null) {
                        false
                    } else {
                        out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                        true
                    }
                } catch (e: Exception) {
                    false
                }
            }
            emit(if (ok) R.string.msg_export_ok else R.string.msg_export_failed)
        }
    }

    fun importFrom(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    container.appContext.contentResolver.openInputStream(uri)?.use { input ->
                        // Cap the size so picking a huge unrelated file cannot exhaust memory.
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        var tooBig = false
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_IMPORT_BYTES) { tooBig = true; break }
                            out.write(buf, 0, n)
                        }
                        if (tooBig) null else String(out.toByteArray(), Charsets.UTF_8)
                    }
                } catch (e: Exception) {
                    null
                }
            }
            if (text == null) {
                emit(R.string.msg_import_failed, "I/O")
                return@launch
            }
            try {
                val imported = BackupCodec.decode(text)
                repository.replace(imported)
                emit(R.string.msg_import_ok, imported.devices.size.toString(), imported.macros.size.toString())
            } catch (e: BackupCodec.BackupException) {
                emit(R.string.msg_import_failed, e.message ?: "")
            }
        }
    }

    override fun onCleared() {
        pressJob?.cancel()
        macroJob?.cancel()
    }

    companion object {
        const val MIN_GAP_BETWEEN_SENDS_MS = 150L
        const val MAX_IMPORT_BYTES = 8 * 1024 * 1024
    }
}

class AppViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(MainViewModel::class.java) -> MainViewModel(container) as T
            modelClass.isAssignableFrom(WizardViewModel::class.java) -> WizardViewModel(container) as T
            modelClass.isAssignableFrom(ExplorerViewModel::class.java) -> ExplorerViewModel(container) as T
            modelClass.isAssignableFrom(CodesViewModel::class.java) -> CodesViewModel(container) as T
            modelClass.isAssignableFrom(UpdateViewModel::class.java) -> UpdateViewModel(container) as T
            else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
        }
    }
}
