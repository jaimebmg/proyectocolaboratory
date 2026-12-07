package app.irremote.universal.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.irremote.core.explore.CodeTuner
import app.irremote.core.explore.TuneSession
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.ButtonOrigin
import app.irremote.universal.AppContainer
import app.irremote.universal.R
import app.irremote.universal.domain.SendResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/**
 * State of the "assigned codes" screen: fine-tuning of the code of each button. Every change is written to the
 * device immediately (auto-save) and, for nudges, transmitted so the user can see whether the code is right.
 * Lives in a ViewModel so rotation keeps the session's "undo" information.
 */
class CodesViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository
    private val sender = container.sender

    val hasEmitter: Boolean get() = container.transmitter.hasEmitter

    var deviceId by mutableStateOf("")
        private set

    /** Original state of every button changed since the screen was opened. */
    var session by mutableStateOf(TuneSession())
        private set

    val events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)

    /** Feedback for the clipboard button. */
    fun notifyCopied() = emit(R.string.codes_copied)

    fun init(id: String) {
        if (deviceId.isEmpty()) deviceId = id
    }

    private fun button(buttonId: String) =
        repository.data.value.devices.firstOrNull { it.id == deviceId }?.button(buttonId)

    /** Transmits the button's current code once. */
    fun test(buttonId: String) {
        val b = button(buttonId) ?: return
        send(b.action)
    }

    /** Moves the command by [delta] (saturating at the protocol's limits), saves it and transmits it. */
    fun nudge(buttonId: String, delta: Int) {
        val b = button(buttonId) ?: return
        val a = b.action as? ButtonAction.Protocol ?: return
        val n = CodeTuner.adjustCommand(a, delta)
        if (n == a) {
            emit(R.string.codes_limit_reached)
        } else {
            apply(buttonId, n)
        }
        send(n)
    }

    /**
     * Sets address/command typed by the user. Returns false (nothing saved) when a field is not a number or is out
     * of range for the protocol.
     */
    fun setCode(buttonId: String, address: Int?, command: Int?): Boolean {
        val b = button(buttonId) ?: return false
        val a = b.action as? ButtonAction.Protocol ?: return false
        val withAddress = if (address == null) null else CodeTuner.withAddress(a, address)
        val withCommand = if (command == null) null else CodeTuner.withCommand(a, command)
        if (withAddress == null || withCommand == null) return false
        apply(buttonId, a.copy(address = withAddress.address, command = withCommand.command))
        return true
    }

    /** Restores the code (and origin mark) the button had when the screen was opened. */
    fun undo(buttonId: String) {
        val snap = session.original(buttonId) ?: return
        write(buttonId, snap.action, snap.origin)
        emit(R.string.codes_undone)
    }

    private fun apply(buttonId: String, action: ButtonAction.Protocol) {
        val b = button(buttonId) ?: return
        session = session.remember(buttonId, b.action, b.origin)
        write(buttonId, action, ButtonOrigin.EDITED)
    }

    private fun write(buttonId: String, action: ButtonAction, origin: ButtonOrigin) {
        repository.update { data ->
            data.copy(
                devices = data.devices.map { d ->
                    if (d.id == deviceId) CodeTuner.replaceAction(d, buttonId, action, origin) else d
                },
            )
        }
    }

    private fun send(action: ButtonAction) {
        if (!hasEmitter) { emit(R.string.msg_no_emitter); return }
        viewModelScope.launch {
            when (val r = sender.tap(deviceId, action)) {
                is SendResult.Ok -> Unit
                is SendResult.NoEmitter -> emit(R.string.msg_no_emitter)
                is SendResult.Invalid -> emit(R.string.msg_invalid_code, r.reason)
                is SendResult.Failed -> emit(R.string.msg_send_failed, r.reason)
            }
        }
    }

    private fun emit(res: Int, vararg args: String) {
        events.tryEmit(UiEvent(res, args.toList()))
    }
}
