package app.irremote.core.explore

import app.irremote.core.codes.ProfileSync
import app.irremote.core.ir.IrProtocol
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.ButtonOrigin
import app.irremote.core.model.Device
import app.irremote.core.model.DeviceType
import app.irremote.core.model.Ids
import app.irremote.core.model.RemoteButton
import app.irremote.core.model.StdKey

/** What a sweep walks through. */
enum class SweepMode {
    /** Fixed address, command goes from..to. The normal case. */
    COMMANDS,

    /** Fixed command, address goes from..to (for users who do not know the device's address). */
    ADDRESSES,
}

/**
 * Parameters of one sweep. [fixed] is the address in [SweepMode.COMMANDS] and the command in
 * [SweepMode.ADDRESSES]; [from]..[to] is the swept range (inclusive).
 */
data class SweepSpec(
    val protocol: IrProtocol,
    val mode: SweepMode = SweepMode.COMMANDS,
    val fixed: Int,
    val from: Int = 0,
    val to: Int = MAX_SWEEP_VALUE,
    val intervalMs: Int = DEFAULT_INTERVAL_MS,
    /** Vendor/extra field for protocols that need it (Panasonic); 0 otherwise. */
    val extra: Int = 0,
) {
    /** Bits of the swept field for [protocol]. */
    val sweptBits: Int get() = if (mode == SweepMode.COMMANDS) protocol.commandBits else protocol.addressBits
    private val fixedBits: Int get() = if (mode == SweepMode.COMMANDS) protocol.addressBits else protocol.commandBits

    /** Largest value the sweep may reach: the protocol's field capacity, capped at 255. */
    val maxValue: Int get() = minOf(MAX_SWEEP_VALUE.toLong(), (1L shl sweptBits) - 1).toInt()
    val maxFixed: Int get() = ((1L shl fixedBits) - 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    val count: Int get() = to - from + 1

    /** Null when valid, otherwise a short English problem description. */
    fun validate(): String? = when {
        protocol !in ExplorerProtocols.supported -> "unsupported protocol ${protocol.id}"
        fixed < 0 || fixed > maxFixed -> "fixed value out of range 0..$maxFixed"
        from < 0 || from > maxValue -> "start out of range 0..$maxValue"
        to < 0 || to > maxValue -> "end out of range 0..$maxValue"
        from > to -> "start is greater than end"
        intervalMs < MIN_INTERVAL_MS || intervalMs > MAX_INTERVAL_MS ->
            "interval out of range $MIN_INTERVAL_MS..$MAX_INTERVAL_MS ms"
        else -> null
    }

    /** The action sent for swept value [v]. Throws IllegalArgumentException when the spec/value is invalid. */
    fun actionAt(v: Int): ButtonAction.Protocol {
        require(validate() == null) { validate()!! }
        require(v in from..to) { "value $v outside $from..$to" }
        return if (mode == SweepMode.COMMANDS) {
            ButtonAction.Protocol(protocol, fixed, v, extra)
        } else {
            ButtonAction.Protocol(protocol, v, fixed, extra)
        }
    }

    companion object {
        const val MAX_SWEEP_VALUE = 255
        /** Slow enough for set-top boxes that animate menus before reacting. */
        const val DEFAULT_INTERVAL_MS = 1500
        const val MIN_INTERVAL_MS = 400
        const val MAX_INTERVAL_MS = 3000

        fun clampInterval(ms: Int): Int = ms.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)
    }
}

/** Protocols the explorer offers (simple address+command ones; Panasonic needs a vendor so it is left out). */
object ExplorerProtocols {
    val supported: List<IrProtocol> = listOf(
        IrProtocol.NEC, IrProtocol.NEC_EXT, IrProtocol.NEC2, IrProtocol.SAMSUNG32,
        IrProtocol.SONY12, IrProtocol.SONY15, IrProtocol.SONY20,
        IrProtocol.RC5, IrProtocol.RC5X, IrProtocol.RC6, IrProtocol.JVC,
    )
}

/**
 * Immutable position inside a sweep. All moves are clamped to the range, never throw and never wrap, so the UI
 * can call them freely. [value] is the swept value currently selected.
 */
data class SweepState(val spec: SweepSpec, val value: Int) {
    init {
        require(spec.validate() == null) { spec.validate()!! }
        require(value in spec.from..spec.to) { "value outside range" }
    }

    /** 1-based position and total, for "N / 256". */
    val position: Int get() = value - spec.from + 1
    val total: Int get() = spec.count
    val fraction: Float get() = position.toFloat() / total
    val hasNext: Boolean get() = value < spec.to
    val hasPrevious: Boolean get() = value > spec.from
    val action: ButtonAction.Protocol get() = spec.actionAt(value)

    fun next(): SweepState = if (hasNext) copy(value = value + 1) else this
    fun previous(): SweepState = if (hasPrevious) copy(value = value - 1) else this

    /** Jumps to [v] clamped into the range. */
    fun jumpTo(v: Int): SweepState = copy(value = v.coerceIn(spec.from, spec.to))

    companion object {
        fun start(spec: SweepSpec): SweepState = SweepState(spec, spec.from)
    }
}

/** Target of an assignment: a standard key or a named custom button. */
sealed interface AssignTarget {
    data class Std(val key: StdKey) : AssignTarget
    data class Custom(val label: String) : AssignTarget
}

data class AssignResult(val device: Device, val button: RemoteButton, val replaced: Boolean)

object CommandExplorer {
    const val MAX_LABEL = 40

    private val acOnly = setOf(
        StdKey.TEMP_UP, StdKey.TEMP_DOWN, StdKey.MODE, StdKey.FAN_SPEED, StdKey.SWING, StdKey.TIMER,
    )
    private val power = listOf(StdKey.POWER, StdKey.POWER_ON, StdKey.POWER_OFF)

    /** Standard keys offered when assigning on a device of [type] (power first, A/C keys only for A/C and fans). */
    fun keysFor(type: DeviceType): List<StdKey> = when (type) {
        DeviceType.AC, DeviceType.FAN ->
            power + StdKey.values().filter { it in acOnly } + StdKey.values().filter { it !in acOnly && it !in power }
        else -> power + StdKey.values().filter { it !in acOnly && it !in power }
    }

    /** Protocol, address pair used by most Protocol buttons of [device] (ties: first seen), or null. */
    fun deviceCodeBase(device: Device): Pair<IrProtocol, Int>? =
        device.buttons.mapNotNull { it.action as? ButtonAction.Protocol }
            .filter { it.protocol in ExplorerProtocols.supported }
            .groupingBy { it.protocol to it.address }.eachCount()
            .maxByOrNull { it.value }?.key

    /** Default parameters for [device]: its own protocol/address, else its profile's, else NEC address 0. */
    fun defaultSpec(device: Device): SweepSpec {
        val base = deviceCodeBase(device)
            ?: ProfileSync.matchingProfile(device)?.takeIf { it.protocol in ExplorerProtocols.supported }
                ?.let { it.protocol to it.address }
            ?: (IrProtocol.NEC to 0)
        return withProtocol(SweepSpec(protocol = base.first, fixed = base.second), base.first)
    }

    /** Normalizes a spec when the user changes protocol: keeps [spec] but clamps fixed and range into the new bits. */
    fun withProtocol(spec: SweepSpec, protocol: IrProtocol): SweepSpec {
        val s = spec.copy(protocol = protocol)
        val to = s.to.coerceIn(0, s.maxValue)
        val from = s.from.coerceIn(0, to)
        return s.copy(fixed = s.fixed.coerceIn(0, s.maxFixed), from = from, to = to)
    }

    /**
     * Merges [action] into [device]. For [AssignTarget.Std] the (single) button with that key is replaced keeping its
     * id, label and repeatable flag; otherwise a new button is added. For [AssignTarget.Custom] a custom button with
     * the same label (case-insensitive) is replaced keeping its id; otherwise a new one is added. Never creates two
     * buttons for one key. Throws IllegalArgumentException for a blank label or an invalid action.
     */
    fun assign(
        device: Device,
        target: AssignTarget,
        action: ButtonAction.Protocol,
        newId: () -> String = Ids::newId,
    ): AssignResult {
        action.validate()?.let { throw IllegalArgumentException(it) }
        return when (target) {
            is AssignTarget.Std -> {
                val existing = device.buttonForKey(target.key)
                if (existing != null) {
                    val updated = existing.copy(action = action, origin = ButtonOrigin.EXPLORER)
                    AssignResult(replaceButton(device, updated), updated, true)
                } else {
                    val b = RemoteButton(newId(), target.key, target.key.defaultLabel, action, target.key.repeatable, ButtonOrigin.EXPLORER)
                    AssignResult(device.copy(buttons = device.buttons + b), b, false)
                }
            }
            is AssignTarget.Custom -> {
                val label = target.label.trim().take(MAX_LABEL)
                require(label.isNotEmpty()) { "label is blank" }
                val existing = device.customButtons.firstOrNull { it.label.equals(label, ignoreCase = true) }
                if (existing != null) {
                    val updated = existing.copy(action = action, origin = ButtonOrigin.EXPLORER)
                    AssignResult(replaceButton(device, updated), updated, true)
                } else {
                    val b = RemoteButton(newId(), null, label, action, false, ButtonOrigin.EXPLORER)
                    AssignResult(device.copy(buttons = device.buttons + b), b, false)
                }
            }
        }
    }

    private fun replaceButton(device: Device, b: RemoteButton): Device =
        device.copy(buttons = device.buttons.map { if (it.id == b.id) b else it })
}
