package app.irremote.core.ir

/** Small helper to toggle RC5/RC6 toggle bits per device. */
class ToggleTracker {
    private val state = HashMap<String, Boolean>()

    /** Returns the toggle value to use for a *new* key press of [deviceId] and flips it. */
    fun nextFor(deviceId: String): Boolean {
        val next = !(state[deviceId] ?: true)
        state[deviceId] = next
        return next
    }
}
