package app.irremote.core

import app.irremote.core.ir.IrEncoder
import app.irremote.core.ir.IrProtocol
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class SonyTest {
    /** Decodes a SIRC frame -> list of bits in transmission order. */
    private fun bits(pattern: IntArray, count: Int): List<Int> {
        assertEquals(2400, pattern[0])
        assertEquals(600, pattern[1])
        val out = ArrayList<Int>()
        for (i in 0 until count) {
            val mark = pattern[2 + 2 * i]
            out.add(
                when (mark) {
                    1200 -> 1
                    600 -> 0
                    else -> error("bad mark $mark")
                },
            )
            if (i < count - 1) assertEquals(600, pattern[3 + 2 * i])
        }
        return out
    }

    private fun value(bits: List<Int>): Int = bits.withIndex().sumOf { (i, b) -> b shl i }

    @Test
    fun sirc12PowerFrame() {
        val s = IrEncoder.encode(IrProtocol.SONY12, 1, 21)
        assertEquals(40_000, s.frequencyHz)
        val b = bits(s.frame, 12)
        assertEquals(21, value(b.subList(0, 7)))
        assertEquals(1, value(b.subList(7, 12)))
        // 1 header pair + 12 pairs, last space merged with gap
        assertEquals(26, s.frame.size)
        assertEquals(45_000L, s.frameDurationUs())
    }

    @Test
    fun sirc12RequiresThreeFramesPerPress() {
        val s = IrEncoder.encode(IrProtocol.SONY12, 1, 21)
        assertEquals(3, s.framesPerPress)
        val tap = s.tapPattern()
        assertEquals(s.frame.size * 3, tap.size)
        assertEquals(135_000L, tap.sum().toLong())
        assertFalse(s.hasDistinctRepeat) // repeat = identical frame, 45 ms period
        assertEquals(45_000L, s.repeat.sum().toLong())
    }

    @Test
    fun sirc15AndSirc20() {
        val s15 = IrEncoder.encode(IrProtocol.SONY15, 0x5A, 0x11)
        val b15 = bits(s15.frame, 15)
        assertEquals(0x11, value(b15.subList(0, 7)))
        assertEquals(0x5A, value(b15.subList(7, 15)))

        val s20 = IrEncoder.encode(IrProtocol.SONY20, 0x1AB5, 0x7F)
        val b20 = bits(s20.frame, 20)
        assertEquals(0x7F, value(b20.subList(0, 7)))
        assertEquals(0x1AB5, value(b20.subList(7, 20)))
        assertEquals(45_000L, s20.frameDurationUs())
    }

    @Test
    fun allSirc12CommandsRoundTrip() {
        for (addr in 0..31) for (cmd in 0..127) {
            val s = IrEncoder.encode(IrProtocol.SONY12, addr, cmd)
            val b = bits(s.frame, 12)
            assertEquals(cmd, value(b.subList(0, 7)))
            assertEquals(addr, value(b.subList(7, 12)))
        }
    }

    @Test
    fun rangeChecks() {
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.SONY12, 32, 0) }
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.SONY12, 0, 128) }
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.SONY15, 256, 0) }
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.SONY20, 8192, 0) }
    }
}
