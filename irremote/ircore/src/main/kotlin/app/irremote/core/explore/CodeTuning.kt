package app.irremote.core.explore

import app.irremote.core.codes.ProfileSync
import app.irremote.core.ir.IrProtocol
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.ButtonOrigin
import app.irremote.core.model.Confidence
import app.irremote.core.model.Device

// ---- explorer: history and reaction candidates ---------------------------------------------

/** One command the explorer transmitted, with the monotonic time it was sent at. */
data class SentCommand(val action: ButtonAction.Protocol, val sentAtMs: Long)

/**
 * The last commands the explorer transmitted (oldest first, at most [capacity]). Immutable: [add] returns a new
 * history. Device lag means that when the user reacts, the command that caused it is usually one of the previous
 * ones, so the assignment dialog is built from this.
 */
data class SendHistory(val entries: List<SentCommand> = emptyList(), val capacity: Int = DEFAULT_CAPACITY) {
    fun add(action: ButtonAction.Protocol, atMs: Long): SendHistory =
        copy(entries = (entries + SentCommand(action, atMs)).takeLast(capacity.coerceAtLeast(1)))

    companion object {
        const val DEFAULT_CAPACITY = 8
    }
}

/** A command that may be the one the device reacted to. [stepsBack] 0 is the last one sent. */
data class ReactionCandidate(val stepsBack: Int, val action: ButtonAction.Protocol, val ageMs: Long)

object ReactionCandidates {
    const val DEFAULT_COUNT = 4

    /**
     * Candidates newest first: the last sent command is "0", then "-1", "-2"... Repeats of an already listed
     * command (e.g. "repeat this" presses) are skipped so every step back is a different command. Never more than
     * [count]. When [history] is empty the [fallback] (the sweep's current command), if any, is the only candidate.
     * [nowMs] is used for the age; ages never go negative.
     */
    fun build(
        history: SendHistory,
        nowMs: Long,
        fallback: ButtonAction.Protocol? = null,
        count: Int = DEFAULT_COUNT,
    ): List<ReactionCandidate> {
        val out = ArrayList<ReactionCandidate>()
        val seen = HashSet<ButtonAction.Protocol>()
        for (e in history.entries.asReversed()) {
            if (out.size >= count) break
            if (!seen.add(e.action)) continue
            out.add(ReactionCandidate(out.size, e.action, (nowMs - e.sentAtMs).coerceAtLeast(0)))
        }
        if (out.isEmpty() && fallback != null && count > 0) out.add(ReactionCandidate(0, fallback, 0))
        return out
    }

    /** Index of the candidate to preselect for a device that lags [latencySteps] commands (clamped into the list). */
    fun defaultIndex(candidates: List<ReactionCandidate>, latencySteps: Int): Int =
        if (candidates.isEmpty()) 0 else latencySteps.coerceIn(0, candidates.lastIndex)
}

// ---- assigned codes: fine tuning -----------------------------------------------------------

/** What a button looked like before the session touched it, so it can be restored. */
data class ButtonSnapshot(val action: ButtonAction, val origin: ButtonOrigin)

/** Remembers the first state of every button changed during one visit to the assigned-codes screen. */
data class TuneSession(val originals: Map<String, ButtonSnapshot> = emptyMap()) {
    /** Records the button's state the first time it is changed; later calls keep the first one. */
    fun remember(buttonId: String, action: ButtonAction, origin: ButtonOrigin): TuneSession =
        if (buttonId in originals) this else copy(originals = originals + (buttonId to ButtonSnapshot(action, origin)))

    fun original(buttonId: String): ButtonSnapshot? = originals[buttonId]

    /** True when [buttonId] was changed and its current [action] differs from the original. */
    fun isChanged(buttonId: String, current: ButtonAction): Boolean =
        originals[buttonId]?.let { it.action != current } ?: false
}

object CodeTuner {
    fun maxCommand(p: IrProtocol): Int = ((1L shl p.commandBits) - 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    fun maxAddress(p: IrProtocol): Int = ((1L shl p.addressBits) - 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /** Command moved by [delta] and saturated into 0..max for the protocol (never wraps). */
    fun adjustCommand(a: ButtonAction.Protocol, delta: Int): ButtonAction.Protocol {
        val v = (a.command.toLong() + delta).coerceIn(0L, maxCommand(a.protocol).toLong()).toInt()
        return a.copy(command = v)
    }

    /** Same with the address. */
    fun adjustAddress(a: ButtonAction.Protocol, delta: Int): ButtonAction.Protocol {
        val v = (a.address.toLong() + delta).coerceIn(0L, maxAddress(a.protocol).toLong()).toInt()
        return a.copy(address = v)
    }

    /** Null when [command] is outside the protocol's range. */
    fun withCommand(a: ButtonAction.Protocol, command: Int): ButtonAction.Protocol? =
        if (command in 0..maxCommand(a.protocol)) a.copy(command = command) else null

    fun withAddress(a: ButtonAction.Protocol, address: Int): ButtonAction.Protocol? =
        if (address in 0..maxAddress(a.protocol)) a.copy(address = address) else null

    /**
     * [device] with only the button [buttonId] changed to [action] and marked with [origin]. All other buttons, the
     * button's id, label, key and repeat flag are untouched. Unknown id: the same device.
     */
    fun replaceAction(device: Device, buttonId: String, action: ButtonAction, origin: ButtonOrigin): Device {
        if (device.button(buttonId) == null) return device
        return device.copy(
            buttons = device.buttons.map { if (it.id == buttonId) it.copy(action = action, origin = origin) else it },
        )
    }
}

// ---- assigned codes: listing and export ----------------------------------------------------

/** Where a button's code is believed to come from, for display. */
enum class CodeSource { PROFILE, EXPLORER, EDITED, UNKNOWN }

enum class CodeKind { PROTOCOL, PRONTO, RAW }

/** One line of the assigned-codes list. [protocol], [address], [command] are set only for [CodeKind.PROTOCOL]. */
data class CodeRow(
    val buttonId: String,
    val keyId: String?,
    val label: String,
    val kind: CodeKind,
    val protocol: IrProtocol?,
    val address: Int,
    val command: Int,
    val extra: Int,
    val source: CodeSource,
    /** Confidence of the profile code, only when [source] is [CodeSource.PROFILE]. */
    val confidence: Confidence?,
)

object CodeRows {
    fun hex(v: Int): String = "0x" + Integer.toHexString(v).uppercase().padStart(2, '0')

    /** One row per button of [device], in the device's order. */
    fun build(device: Device): List<CodeRow> = device.buttons.map { b ->
        val profileConf = b.key?.let { ProfileSync.keyConfidence(device, it) }
        val source = when {
            b.origin == ButtonOrigin.EXPLORER -> CodeSource.EXPLORER
            b.origin == ButtonOrigin.EDITED -> CodeSource.EDITED
            profileConf != null -> CodeSource.PROFILE
            else -> CodeSource.UNKNOWN
        }
        val conf = if (source == CodeSource.PROFILE) profileConf else null
        when (val a = b.action) {
            is ButtonAction.Protocol ->
                CodeRow(b.id, b.key?.id, b.label, CodeKind.PROTOCOL, a.protocol, a.address, a.command, a.extra, source, conf)
            is ButtonAction.ProntoHex ->
                CodeRow(b.id, b.key?.id, b.label, CodeKind.PRONTO, null, 0, 0, 0, source, conf)
            is ButtonAction.Raw ->
                CodeRow(b.id, b.key?.id, b.label, CodeKind.RAW, null, 0, 0, 0, source, conf)
        }
    }

    /**
     * Rows matching [query] (blank = all): case-insensitive substring of the label, key id or protocol name, or of
     * the address/command in decimal or hexadecimal ("0x1c", "28").
     */
    fun filter(rows: List<CodeRow>, query: String): List<CodeRow> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return rows
        return rows.filter { r ->
            r.label.lowercase().contains(q) ||
                (r.keyId?.lowercase()?.contains(q) == true) ||
                (r.protocol?.displayName?.lowercase()?.contains(q) == true) ||
                (r.kind == CodeKind.PROTOCOL && listOf(
                    r.address.toString(), r.command.toString(), hex(r.address).lowercase(), hex(r.command).lowercase(),
                ).any { it.contains(q) })
        }
    }
}

/** Plain-text export of a device's codes, meant to be pasted into a bug report. Language-neutral on purpose. */
object CodeListFormatter {
    private fun q(s: String) = "\"" + s.replace("\"", "'") + "\""

    fun format(device: Device, rows: List<CodeRow> = CodeRows.build(device)): String {
        val sb = StringBuilder()
        sb.append("IR Remote Universal - assigned codes\n")
        sb.append("Device: ").append(device.name)
            .append(" (type ").append(device.type.id)
            .append(", brand ").append(device.brand.ifBlank { "-" }).append(")\n")
        sb.append("Buttons: ").append(rows.size).append('\n')
        for (r in rows) {
            sb.append(r.keyId ?: "custom").append(" ").append(q(r.label)).append(": ")
            when (r.kind) {
                CodeKind.PROTOCOL -> {
                    sb.append(r.protocol!!.displayName)
                        .append(" addr=").append(CodeRows.hex(r.address)).append(" (").append(r.address).append(')')
                        .append(" cmd=").append(CodeRows.hex(r.command)).append(" (").append(r.command).append(')')
                    if (r.extra != 0) sb.append(" extra=").append(r.extra)
                }
                CodeKind.PRONTO -> sb.append("Pronto")
                CodeKind.RAW -> sb.append("Raw")
            }
            sb.append(" [").append(r.source.name.lowercase()).append("]\n")
        }
        return sb.toString()
    }
}
