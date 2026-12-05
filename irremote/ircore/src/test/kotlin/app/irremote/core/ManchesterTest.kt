package app.irremote.core

import app.irremote.core.ir.IrEncoder
import app.irremote.core.ir.IrProtocol
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ManchesterTest {
    /** Decodes RC5 -> 14 bits (S1 S2 T A4..A0 C5..C0). */
    private fun rc5Bits(pattern: IntArray): List<Int> {
        val samples = listOf(false) + TestDecoders.levels(pattern, 889, 27)
        assertEquals(28, samples.size)
        return (0 until 14).map { k ->
            val a = samples[2 * k]
            val b = samples[2 * k + 1]
            when {
                !a && b -> 1
                a && !b -> 0
                else -> error("invalid manchester pair at $k")
            }
        }
    }

    @Test
    fun rc5PhilipsPower() {
        val s = IrEncoder.encode(IrProtocol.RC5, 0, 12, toggle = false)
        assertEquals(36_000, s.frequencyHz)
        val bits = rc5Bits(s.frame)
        // S1=1 S2=1 T=0 addr=00000 cmd=001100
        assertEquals(listOf(1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 0, 0), bits)
        assertEquals(113_792L, s.frameDurationUs())
        assertEquals(889, s.frame[0], "frame must start with a mark of one half bit")
    }

    @Test
    fun rc5ToggleBitDiffers() {
        val a = IrEncoder.encode(IrProtocol.RC5, 5, 35, toggle = false)
        val b = IrEncoder.encode(IrProtocol.RC5, 5, 35, toggle = true)
        assertNotEquals(a, b)
        val ba = rc5Bits(a.frame)
        val bb = rc5Bits(b.frame)
        assertEquals(0, ba[2])
        assertEquals(1, bb[2])
        assertEquals(ba.filterIndexed { i, _ -> i != 2 }, bb.filterIndexed { i, _ -> i != 2 })
        // address 5 = 00101, cmd 35 = 100011
        assertEquals(listOf(0, 0, 1, 0, 1), ba.subList(3, 8))
        assertEquals(listOf(1, 0, 0, 0, 1, 1), ba.subList(8, 14))
    }

    @Test
    fun rc5AllCommandsRoundTrip() {
        for (addr in 0..31) for (cmd in 0..63) {
            val bits = rc5Bits(IrEncoder.encode(IrProtocol.RC5, addr, cmd, toggle = (addr + cmd) % 2 == 0).frame)
            assertEquals(addr, TestDecoders.msbValue(bits.subList(3, 8)))
            assertEquals(cmd, TestDecoders.msbValue(bits.subList(8, 14)))
        }
    }

    @Test
    fun rc5xExtendedCommandUsesInvertedS2() {
        val low = rc5Bits(IrEncoder.encode(IrProtocol.RC5X, 3, 12).frame)
        assertEquals(1, low[1])
        val high = rc5Bits(IrEncoder.encode(IrProtocol.RC5X, 3, 70).frame)
        assertEquals(0, high[1])
        assertEquals(70 - 64, TestDecoders.msbValue(high.subList(8, 14)))
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.RC5, 0, 64) }
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.RC5X, 0, 128) }
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.RC5, 32, 0) }
    }

    /** Decodes RC6 mode 0 -> (start, mode, trailer, addr, cmd). */
    private data class Rc6(val start: Int, val mode: Int, val toggle: Int, val addr: Int, val cmd: Int)

    private fun rc6Decode(pattern: IntArray): Rc6 {
        assertEquals(2666, pattern[0])
        assertEquals(889, pattern[1])
        val s = TestDecoders.levels(pattern, 444, 8 + 2 + 6 + 4 + 32 - 1 + 1)
        assertEquals(52, s.size)
        // leader: 6 on, 2 off
        assertEquals(List(6) { true } + List(2) { false }, s.subList(0, 6 + 2))
        var pos = 8
        fun bit(): Int {
            val a = s[pos]
            val b = s[pos + 1]
            pos += 2
            return when {
                a && !b -> 1
                !a && b -> 0
                else -> error("invalid RC6 pair at ${pos - 2}")
            }
        }
        val start = bit()
        val mode = (0 until 3).fold(0) { acc, _ -> (acc shl 1) or bit() }
        val t = when {
            s[pos] && s[pos + 1] && !s[pos + 2] && !s[pos + 3] -> 1
            !s[pos] && !s[pos + 1] && s[pos + 2] && s[pos + 3] -> 0
            else -> error("invalid trailer")
        }
        pos += 4
        val addr = (0 until 8).fold(0) { acc, _ -> (acc shl 1) or bit() }
        val cmd = (0 until 8).fold(0) { acc, _ -> (acc shl 1) or bit() }
        return Rc6(start, mode, t, addr, cmd)
    }

    @Test
    fun rc6Mode0Frame() {
        val s = IrEncoder.encode(IrProtocol.RC6, 0x00, 0x0C, toggle = false)
        assertEquals(36_000, s.frequencyHz)
        assertEquals(Rc6(1, 0, 0, 0x00, 0x0C), rc6Decode(s.frame))
        val t = IrEncoder.encode(IrProtocol.RC6, 0x12, 0xA5, toggle = true)
        assertEquals(Rc6(1, 0, 1, 0x12, 0xA5), rc6Decode(t.frame))
        assertEquals(107_000L, t.frameDurationUs())
    }

    @Test
    fun rc6RoundTripSample() {
        for (addr in listOf(0, 1, 0x80, 0xFF)) for (cmd in listOf(0, 1, 0x7F, 0x80, 0xFF)) {
            for (tg in listOf(false, true)) {
                val d = rc6Decode(IrEncoder.encode(IrProtocol.RC6, addr, cmd, toggle = tg).frame)
                assertEquals(addr, d.addr)
                assertEquals(cmd, d.cmd)
                assertEquals(if (tg) 1 else 0, d.toggle)
            }
        }
    }

    @Test
    fun patternsStartWithMarkAndNeverHaveZeroDurations() {
        for (p in listOf(IrProtocol.RC5, IrProtocol.RC5X, IrProtocol.RC6)) {
            val s = IrEncoder.encode(p, 1, 1)
            assertTrue(s.frame.all { it > 0 })
            assertContentEquals(s.frame, s.repeat)
        }
    }
}
