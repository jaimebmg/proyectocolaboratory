package app.irremote.core.ir

import kotlin.math.abs

/** Inclusive carrier frequency range as reported by ConsumerIrManager.getCarrierFrequencies(). */
data class CarrierRange(val minHz: Int, val maxHz: Int) {
    init {
        require(minHz <= maxHz) { "min > max" }
    }

    operator fun contains(hz: Int): Boolean = hz in minHz..maxHz
}

/** Chooses a carrier frequency that the hardware accepts. */
object CarrierFrequencies {
    /**
     * Returns the frequency to use for [desiredHz] given the hardware [ranges].
     * - no ranges known (empty): [desiredHz] is returned unchanged.
     * - desired inside a range: unchanged.
     * - otherwise the closest value (to a range edge) is returned.
     */
    fun choose(desiredHz: Int, ranges: List<CarrierRange>): Int {
        if (ranges.isEmpty()) return desiredHz
        if (ranges.any { desiredHz in it }) return desiredHz
        var best = desiredHz
        var bestDist = Int.MAX_VALUE
        for (r in ranges) {
            val candidate = if (desiredHz < r.minHz) r.minHz else r.maxHz
            val dist = abs(candidate - desiredHz)
            if (dist < bestDist) {
                bestDist = dist
                best = candidate
            }
        }
        return best
    }

    /** True when [hz] is inside one of the [ranges] (or the ranges are unknown). */
    fun isSupported(hz: Int, ranges: List<CarrierRange>): Boolean =
        ranges.isEmpty() || ranges.any { hz in it }

    /** Maximum relative deviation, in percent, introduced by [choose] for [desiredHz]. */
    fun deviationPercent(desiredHz: Int, ranges: List<CarrierRange>): Double {
        val chosen = choose(desiredHz, ranges)
        return abs(chosen - desiredHz) * 100.0 / desiredHz
    }
}
