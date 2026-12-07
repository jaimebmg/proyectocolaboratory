package app.irremote.core.model

import app.irremote.core.ir.IrEncoder
import app.irremote.core.ir.IrPatterns
import app.irremote.core.ir.IrProtocol
import app.irremote.core.ir.IrSignal
import app.irremote.core.ir.Pronto
import java.util.UUID

object Ids {
    fun newId(): String = UUID.randomUUID().toString()
}

/** What a button transmits. */
sealed class ButtonAction {
    /** Encodes this action; [toggle] is only used by RC5/RC6. Throws IllegalArgumentException when invalid. */
    abstract fun toSignal(toggle: Boolean = false): IrSignal

    /** Returns null if valid, otherwise a short problem description. */
    fun validate(): String? = try {
        toSignal(false)
        null
    } catch (e: IllegalArgumentException) {
        e.message ?: "invalid"
    }

    /** Logical protocol code. */
    data class Protocol(
        val protocol: IrProtocol,
        val address: Int,
        val command: Int,
        val extra: Int = 0,
    ) : ButtonAction() {
        override fun toSignal(toggle: Boolean): IrSignal =
            IrEncoder.encode(protocol, address, command, extra, toggle)
    }

    /** Pronto Hex text pasted by the user. */
    data class ProntoHex(val hex: String) : ButtonAction() {
        override fun toSignal(toggle: Boolean): IrSignal = Pronto.parse(hex)
    }

    /** Raw on/off durations (microseconds, starting with ON). */
    class Raw(val frequencyHz: Int, pattern: IntArray) : ButtonAction() {
        val pattern: IntArray = pattern.copyOf()

        override fun toSignal(toggle: Boolean): IrSignal {
            IrPatterns.validate(pattern)?.let { throw IllegalArgumentException(it) }
            return IrSignal(frequencyHz, pattern, null, 1)
        }

        override fun equals(other: Any?): Boolean =
            other is Raw && other.frequencyHz == frequencyHz && other.pattern.contentEquals(pattern)

        override fun hashCode(): Int = 31 * frequencyHz + pattern.contentHashCode()
    }
}

/** How a button's code got there, when known. Old data and profile-created buttons are [UNKNOWN]. */
enum class ButtonOrigin(val id: String) {
    UNKNOWN("unknown"),

    /** Assigned with the command explorer (a sweep; the code may be off by latency, so it is worth verifying). */
    EXPLORER("explorer"),

    /** Changed by hand in the editor or fine-tuned in the assigned-codes screen. */
    EDITED("edited");

    companion object {
        fun fromId(id: String?): ButtonOrigin = values().firstOrNull { it.id == id } ?: UNKNOWN
    }
}

data class RemoteButton(
    val id: String,
    /** Standard key this button represents, or null for a custom button. */
    val key: StdKey?,
    val label: String,
    val action: ButtonAction,
    /** Auto-repeat while held. */
    val repeatable: Boolean = key?.repeatable ?: false,
    val origin: ButtonOrigin = ButtonOrigin.UNKNOWN,
)

data class Device(
    val id: String,
    val name: String,
    val room: String,
    val type: DeviceType,
    val brand: String = "",
    val buttons: List<RemoteButton> = emptyList(),
    val favorite: Boolean = false,
) {
    fun buttonForKey(key: StdKey): RemoteButton? = buttons.firstOrNull { it.key == key }
    fun button(id: String): RemoteButton? = buttons.firstOrNull { it.id == id }
    val customButtons: List<RemoteButton> get() = buttons.filter { it.key == null }
}

sealed class MacroStep {
    /** Press a button of a device. */
    data class Press(val deviceId: String, val buttonId: String) : MacroStep()

    /** Wait [millis] ms. */
    data class Wait(val millis: Int) : MacroStep()
}

data class Macro(
    val id: String,
    val name: String,
    val steps: List<MacroStep>,
    val favorite: Boolean = false,
) {
    /** Total waiting time declared in the macro, in ms (excludes transmission time). */
    fun totalDelayMs(): Long = steps.filterIsInstance<MacroStep.Wait>().sumOf { it.millis.toLong() }

    /** Problems found when resolving the macro against [devices] (empty = OK). */
    fun validate(devices: List<Device>): List<String> {
        val problems = ArrayList<String>()
        if (steps.isEmpty()) problems.add("macro has no steps")
        for ((i, s) in steps.withIndex()) {
            when (s) {
                is MacroStep.Wait ->
                    if (s.millis < 0 || s.millis > MAX_WAIT_MS) problems.add("step ${i + 1}: delay out of range")
                is MacroStep.Press -> {
                    val d = devices.firstOrNull { it.id == s.deviceId }
                    if (d == null) problems.add("step ${i + 1}: unknown device")
                    else if (d.button(s.buttonId) == null) problems.add("step ${i + 1}: unknown button")
                }
            }
        }
        return problems
    }

    companion object {
        const val MAX_WAIT_MS = 60_000
        const val DEFAULT_WAIT_MS = 500
    }
}

data class AppSettings(
    val haptics: Boolean = true,
    /** Minimum time between repeated frames while a button is held. */
    val repeatIntervalMs: Int = 110,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** Default delay inserted between macro steps when the user adds a press. */
    val defaultMacroDelayMs: Int = Macro.DEFAULT_WAIT_MS,
    /** Explorer: how many commands the device usually lags behind (0..3); preselects the assign candidate. */
    val explorerReactionSteps: Int = DEFAULT_REACTION_STEPS,
) {
    fun sanitized(): AppSettings = copy(
        repeatIntervalMs = repeatIntervalMs.coerceIn(MIN_REPEAT_MS, MAX_REPEAT_MS),
        defaultMacroDelayMs = defaultMacroDelayMs.coerceIn(0, Macro.MAX_WAIT_MS),
        explorerReactionSteps = explorerReactionSteps.coerceIn(0, MAX_REACTION_STEPS),
    )

    companion object {
        const val MIN_REPEAT_MS = 40
        const val MAX_REPEAT_MS = 500
        const val MAX_REACTION_STEPS = 3
        const val DEFAULT_REACTION_STEPS = 1
    }
}

/** Whole persisted/backed-up application state. */
data class AppData(
    val devices: List<Device> = emptyList(),
    val macros: List<Macro> = emptyList(),
    val settings: AppSettings = AppSettings(),
)
