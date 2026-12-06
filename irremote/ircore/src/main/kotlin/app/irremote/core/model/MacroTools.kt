package app.irremote.core.model

/** Pure helpers behind the macro editor, templates and the macro recorder. */
object MacroTools {
    const val MAX_STEPS = 200
    const val MAX_REPEAT = 20

    /** Moves the step at [index] by [delta] (-1 up, +1 down); returns the same list if impossible. */
    fun move(steps: List<MacroStep>, index: Int, delta: Int): List<MacroStep> {
        val to = index + delta
        if (index !in steps.indices || to !in steps.indices) return steps
        val out = steps.toMutableList()
        out.add(to, out.removeAt(index))
        return out
    }

    /**
     * Repeats the step at [index] so it occurs [times] times in total. Repeated presses are separated by
     * [gapMs] waits. A Wait step is simply repeated. [times] is clamped to 1..[MAX_REPEAT] and the macro
     * never grows beyond [MAX_STEPS].
     */
    fun repeat(steps: List<MacroStep>, index: Int, times: Int, gapMs: Int): List<MacroStep> {
        if (index !in steps.indices) return steps
        val step = steps[index]
        val extra = ArrayList<MacroStep>()
        for (i in 1 until times.coerceIn(1, MAX_REPEAT)) {
            if (step is MacroStep.Press) extra.add(MacroStep.Wait(gapMs.coerceIn(0, Macro.MAX_WAIT_MS)))
            extra.add(step)
        }
        val room = (MAX_STEPS - steps.size).coerceAtLeast(0)
        val out = steps.toMutableList()
        out.addAll(index + 1, extra.take(room))
        return out
    }

    /** Copy of [macro] with a new id and [name]; favourite is not copied. */
    fun duplicate(macro: Macro, newId: String, name: String): Macro =
        macro.copy(id = newId, name = name, favorite = false)

    // ---- templates ---------------------------------------------------------------------------

    private fun join(parts: List<MacroStep.Press>, gapMs: Int): List<MacroStep> {
        val out = ArrayList<MacroStep>()
        for (p in parts) {
            if (out.isNotEmpty()) out.add(MacroStep.Wait(gapMs))
            out.add(p)
        }
        return out
    }

    /**
     * "Turn everything on": for every device with a discrete POWER_ON (preferred) or POWER button, in the
     * order of [devices]. Empty when no device has any.
     */
    fun powerOnAll(devices: List<Device>, gapMs: Int): List<MacroStep> = join(
        devices.mapNotNull { d ->
            (d.buttonForKey(StdKey.POWER_ON) ?: d.buttonForKey(StdKey.POWER))?.let { MacroStep.Press(d.id, it.id) }
        },
        gapMs,
    )

    /** "Turn everything off": discrete POWER_OFF (preferred) or POWER. */
    fun powerOffAll(devices: List<Device>, gapMs: Int): List<MacroStep> = join(
        devices.mapNotNull { d ->
            (d.buttonForKey(StdKey.POWER_OFF) ?: d.buttonForKey(StdKey.POWER))?.let { MacroStep.Press(d.id, it.id) }
        },
        gapMs,
    )

    /**
     * "Watch TV": power on the first TV, wait [bootMs] for it to boot, then press INPUT if it has one.
     * Empty when there is no TV with a power key.
     */
    fun watchTv(devices: List<Device>, bootMs: Int = 4000): List<MacroStep> {
        val tv = devices.firstOrNull { d ->
            d.type == DeviceType.TV && (d.buttonForKey(StdKey.POWER_ON) ?: d.buttonForKey(StdKey.POWER)) != null
        } ?: return emptyList()
        val on = (tv.buttonForKey(StdKey.POWER_ON) ?: tv.buttonForKey(StdKey.POWER))!!
        val out = ArrayList<MacroStep>()
        out.add(MacroStep.Press(tv.id, on.id))
        val input = tv.buttonForKey(StdKey.INPUT)
        if (input != null) {
            out.add(MacroStep.Wait(bootMs.coerceIn(0, Macro.MAX_WAIT_MS)))
            out.add(MacroStep.Press(tv.id, input.id))
        }
        return out
    }
}

/**
 * Records button presses into macro steps. A Wait of [delayMs] is inserted between consecutive
 * presses (the user can edit the delays afterwards in the editor).
 */
class MacroRecorder(private val delayMs: Int) {
    private val list = ArrayList<MacroStep>()

    val steps: List<MacroStep> get() = list.toList()
    val pressCount: Int get() = list.count { it is MacroStep.Press }

    fun record(deviceId: String, buttonId: String) {
        if (pressCount >= MacroTools.MAX_STEPS / 2) return
        if (list.isNotEmpty()) list.add(MacroStep.Wait(delayMs.coerceIn(0, Macro.MAX_WAIT_MS)))
        list.add(MacroStep.Press(deviceId, buttonId))
    }

    fun clear() = list.clear()
}
