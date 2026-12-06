package app.irremote.core.codes

import app.irremote.core.model.Confidence
import app.irremote.core.model.Device
import app.irremote.core.model.Ids
import app.irremote.core.model.RemoteButton
import app.irremote.core.model.StdKey

/**
 * Devices keep a snapshot of the buttons they were created with, so new keys added to a built-in
 * profile in a later app version do not reach existing devices by themselves. This helper finds the
 * profile a device came from (by brand + type, confirmed by matching codes) and adds the missing keys.
 * Existing buttons are never modified or removed.
 */
object ProfileSync {

    /**
     * The profile [device] was most likely created from: same brand/type entry and at least one
     * standard-key button whose action equals the profile's action for that key.
     */
    fun matchingProfile(device: Device): CodeProfile? {
        val entry = BrandDatabase.entry(device.brand, device.type) ?: return null
        return entry.profiles.firstOrNull { p ->
            device.buttons.any { b ->
                val k = b.key
                k != null && p.actionFor(k) == b.action
            }
        }
    }

    /** Keys the matching profile has that [device] lacks (in StdKey order). */
    fun missingKeys(device: Device): List<StdKey> {
        val p = matchingProfile(device) ?: return emptyList()
        return StdKey.values().filter { it in p.commands && device.buttonForKey(it) == null }
    }

    /** [device] plus the buttons for [missingKeys]. Returns the same device when nothing is missing. */
    fun update(device: Device): Device {
        val p = matchingProfile(device) ?: return device
        val add = missingKeys(device).map { key ->
            RemoteButton(Ids.newId(), key, key.defaultLabel, p.actionFor(key)!!, key.repeatable)
        }
        return if (add.isEmpty()) device else device.copy(buttons = device.buttons + add)
    }

    /**
     * Confidence of [key] on [device]: the profile's per-key confidence when the button still carries the
     * profile's code, otherwise null (custom/edited codes are not judged).
     */
    fun keyConfidence(device: Device, key: StdKey): Confidence? {
        val p = matchingProfile(device) ?: return null
        val b = device.buttonForKey(key) ?: return null
        if (p.actionFor(key) != b.action) return null
        return p.keyConfidence(key)
    }

    /** True when [key] on [device] still carries a profile code that the profile flags as less certain than the rest. */
    fun isUnverified(device: Device, key: StdKey): Boolean {
        val p = matchingProfile(device) ?: return false
        val c = keyConfidence(device, key) ?: return false
        return c.ordinal > p.confidence.ordinal
    }
}
