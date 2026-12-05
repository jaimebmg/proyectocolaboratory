package app.irremote.universal.domain

import app.irremote.core.ir.CarrierFrequencies
import app.irremote.core.ir.IrPatterns
import app.irremote.core.ir.IrSignal
import app.irremote.core.ir.ToggleTracker
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.Device
import app.irremote.core.model.RemoteButton
import app.irremote.universal.data.IrTransmitter
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface SendResult {
    object Ok : SendResult
    object NoEmitter : SendResult
    data class Invalid(val reason: String) : SendResult
    data class Failed(val reason: String) : SendResult
}

/**
 * Turns button presses into IR transmissions. All transmissions are serialized with a mutex
 * and executed off the main thread by the [IrTransmitter].
 */
class IrSender(private val transmitter: IrTransmitter) {
    private val mutex = Mutex()
    private val toggles = ToggleTracker()

    val hasEmitter: Boolean get() = transmitter.hasEmitter

    private fun nowMs(): Long = System.nanoTime() / 1_000_000L

    /** Builds the signal for a *new* key press (flips the RC5/RC6 toggle bit when relevant). */
    fun buildSignal(deviceId: String, action: ButtonAction): Result<IrSignal> {
        return try {
            val usesToggle = action is ButtonAction.Protocol && action.protocol.usesToggle
            val toggle = if (usesToggle) toggles.nextFor(deviceId) else false
            Result.success(action.toSignal(toggle))
        } catch (e: IllegalArgumentException) {
            Result.failure(e)
        }
    }

    private suspend fun send(signal: IrSignal, pattern: IntArray): SendResult {
        if (!transmitter.hasEmitter) return SendResult.NoEmitter
        val freq = CarrierFrequencies.choose(signal.frequencyHz, transmitter.carrierRanges)
        return mutex.withLock {
            val r = transmitter.transmit(freq, IrPatterns.forTransmit(pattern))
            if (r.isSuccess) SendResult.Ok else SendResult.Failed(r.exceptionOrNull()?.message ?: "error")
        }
    }

    /** One tap: sends the first frame(s) once. */
    suspend fun tap(deviceId: String, action: ButtonAction): SendResult {
        val signal = buildSignal(deviceId, action).getOrElse {
            return SendResult.Invalid(it.message ?: "invalid")
        }
        return send(signal, signal.tapPattern())
    }

    /**
     * Press-and-hold: sends the first frame immediately, then (when [repeatable]) keeps sending the
     * protocol's repeat frame every [intervalMs] until the calling coroutine is cancelled.
     * [onResult] receives the result of the first transmission only.
     */
    suspend fun hold(
        deviceId: String,
        button: RemoteButton,
        intervalMs: Long,
        onResult: (SendResult) -> Unit,
    ) {
        val signal = buildSignal(deviceId, button.action).getOrElse {
            onResult(SendResult.Invalid(it.message ?: "invalid"))
            return
        }
        var lastStart = nowMs()
        val first = send(signal, signal.tapPattern())
        onResult(first)
        if (first !is SendResult.Ok || !button.repeatable) return
        val holdStart = lastStart
        // Hold-start delay: a tap shorter than this sends exactly one frame (no NEC repeat code,
        // so no extra volume/channel step). After it, the full frame is re-sent once and then
        // the protocol's repeat code follows every interval.
        val startWait = RepeatTiming.delayUntilNext(holdStart, nowMs(), RepeatTiming.HOLD_START_DELAY_MS)
        if (startWait > 0) delay(startWait)
        currentCoroutineContext().ensureActive()
        lastStart = nowMs()
        if (send(signal, signal.frame) !is SendResult.Ok) return
        val repeat = signal.repeatPattern()
        while (true) {
            currentCoroutineContext().ensureActive()
            // Safety cap: never emit forever if the release event was lost.
            if (nowMs() - holdStart > RepeatTiming.HOLD_MAX_MS) return
            val wait = RepeatTiming.delayUntilNext(lastStart, nowMs(), intervalMs)
            if (wait > 0) delay(wait)
            currentCoroutineContext().ensureActive()
            lastStart = nowMs()
            if (send(signal, repeat) !is SendResult.Ok) return
        }
    }

    /** Convenience for the wizard and the editor: sends a button once. */
    suspend fun tapButton(device: Device, button: RemoteButton): SendResult = tap(device.id, button.action)
}
