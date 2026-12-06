package app.irremote.core.codes

import app.irremote.core.ir.IrProtocol
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.Confidence
import app.irremote.core.model.DeviceType
import app.irremote.core.model.Ids
import app.irremote.core.model.RemoteButton
import app.irremote.core.model.StdKey

/**
 * A set of codes for one brand/device type: every key shares the same protocol, address and
 * extra field, only the command differs.
 *
 * [confidence] is how sure the author is that this set matches typical models of the brand;
 * MEDIUM and LOW sets must always be confirmed with the interactive test in the wizard.
 */
data class CodeProfile(
    val id: String,
    val name: String,
    val protocol: IrProtocol,
    val address: Int,
    val extra: Int = 0,
    val commands: Map<StdKey, Int>,
    val confidence: Confidence,
    val notes: String = "",
    /** Keys of [commands] that are less certain than the profile as a whole (still sent, flagged in the UI). */
    val mediumKeys: Set<StdKey> = emptySet(),
    /** Keys of [commands] that are only a best guess; the user is told to test them. */
    val lowKeys: Set<StdKey> = emptySet(),
    /** Key the wizard's interactive test sends instead of the default choice (e.g. a key confirmed on hardware). */
    val preferredTestKey: StdKey? = null,
) {
    /** Confidence of one key: the profile's, lowered by [mediumKeys] / [lowKeys]. */
    fun keyConfidence(key: StdKey): Confidence {
        val own = when (key) {
            in lowKeys -> Confidence.LOW
            in mediumKeys -> Confidence.MEDIUM
            else -> Confidence.HIGH
        }
        return if (own.ordinal > confidence.ordinal) own else confidence
    }

    /** The key sent by the wizard's interactive test (first of POWER, POWER_OFF, POWER_ON, MUTE). */
    val testKey: StdKey?
        get() = preferredTestKey?.takeIf { it in commands }
            ?: listOf(StdKey.POWER, StdKey.POWER_OFF, StdKey.POWER_ON, StdKey.MUTE).firstOrNull { it in commands }

    fun actionFor(key: StdKey): ButtonAction.Protocol? =
        commands[key]?.let { ButtonAction.Protocol(protocol, address, it, extra) }

    /** Buttons for a new device created from this profile (in StdKey declaration order). */
    fun toButtons(): List<RemoteButton> =
        StdKey.values().filter { it in commands }.map { key ->
            RemoteButton(Ids.newId(), key, key.defaultLabel, actionFor(key)!!, key.repeatable)
        }
}

/** All profiles known for one brand and device type. The first is the most likely to work. */
data class BrandEntry(
    val brand: String,
    val type: DeviceType,
    val profiles: List<CodeProfile>,
) {
    val bestConfidence: Confidence get() = profiles.minOf { it.confidence.ordinal }.let { Confidence.values()[it] }
}
