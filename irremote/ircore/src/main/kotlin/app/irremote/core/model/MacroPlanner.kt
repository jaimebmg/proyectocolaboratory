package app.irremote.core.model

/** A resolved macro step ready to be executed by the app. */
sealed class PlannedStep {
    data class Send(val device: Device, val button: RemoteButton) : PlannedStep()
    data class Delay(val millis: Int) : PlannedStep()
}

object MacroPlanner {
    /**
     * Resolves [macro] against [devices]. Steps whose device/button no longer exist are skipped
     * (reported in [Plan.skipped]); delays are clamped to 0..[Macro.MAX_WAIT_MS].
     */
    fun plan(macro: Macro, devices: List<Device>): Plan {
        val steps = ArrayList<PlannedStep>()
        var skipped = 0
        for (s in macro.steps) {
            when (s) {
                is MacroStep.Wait -> steps.add(PlannedStep.Delay(s.millis.coerceIn(0, Macro.MAX_WAIT_MS)))
                is MacroStep.Press -> {
                    val d = devices.firstOrNull { it.id == s.deviceId }
                    val b = d?.button(s.buttonId)
                    if (d != null && b != null) steps.add(PlannedStep.Send(d, b)) else skipped++
                }
            }
        }
        return Plan(steps, skipped)
    }

    data class Plan(val steps: List<PlannedStep>, val skipped: Int)
}
