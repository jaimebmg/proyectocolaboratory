package app.irremote.universal

import app.irremote.universal.domain.RepeatTiming
import kotlin.test.Test
import kotlin.test.assertEquals

class RepeatTimingTest {
    @Test
    fun waitsRemainingTimeOfInterval() {
        assertEquals(60L, RepeatTiming.delayUntilNext(lastStartMs = 1000, nowMs = 1050, intervalMs = 110))
    }

    @Test
    fun neverNegativeWhenTransmitTookLonger() {
        // A blocking transmit() of a 108 ms NEC frame already consumed the interval.
        assertEquals(0L, RepeatTiming.delayUntilNext(lastStartMs = 1000, nowMs = 1108, intervalMs = 110 - 10))
        assertEquals(0L, RepeatTiming.delayUntilNext(lastStartMs = 0, nowMs = 5000, intervalMs = 110))
    }

    @Test
    fun fullIntervalWhenTransmitReturnedImmediately() {
        assertEquals(110L, RepeatTiming.delayUntilNext(lastStartMs = 2000, nowMs = 2000, intervalMs = 110))
    }
}
