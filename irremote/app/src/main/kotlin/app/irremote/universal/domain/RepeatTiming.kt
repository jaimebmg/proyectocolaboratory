package app.irremote.universal.domain

/** Pure timing helpers for hold-to-repeat. */
object RepeatTiming {
    /** Time a key must be held before auto-repeat starts. */
    const val HOLD_START_DELAY_MS = 300L

    /** Upper bound for one continuous hold. */
    const val HOLD_MAX_MS = 30_000L

    /**
     * Milliseconds to wait before starting the next repeated frame so that consecutive frame
     * starts are at least [intervalMs] apart. Never negative.
     */
    fun delayUntilNext(lastStartMs: Long, nowMs: Long, intervalMs: Long): Long {
        val remaining = lastStartMs + intervalMs - nowMs
        return if (remaining > 0) remaining else 0L
    }
}
