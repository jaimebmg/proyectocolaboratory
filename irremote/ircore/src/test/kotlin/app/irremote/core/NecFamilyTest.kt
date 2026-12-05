package app.irremote.core

import app.irremote.core.ir.IrEncoder
import app.irremote.core.ir.IrProtocol
import app.irremote.core.ir.IrSignal
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NecFamilyTest {
    private fun necBytes(s: IrSignal): List<Int> {
        val f = s.frame
        assertEquals(9000, f[0])
        assertEquals(4500, f[1])
        val bits = TestDecoders.distanceBits(f, 2, 32, 562, 562, 1687)
        return TestDecoders.lsbBytes(bits)
    }

    @Test
    fun necAddr0Cmd8HandVector() {
        val s = IrEncoder.encode(IrProtocol.NEC, 0x00, 0x08)
        assertEquals(38_000, s.frequencyHz)
        // addr 0x00, ~addr 0xFF, cmd 0x08, ~cmd 0xF7 (each LSB first)
        assertEquals(listOf(0x00, 0xFF, 0x08, 0xF7), necBytes(s))
        // cmd 0x08 LSB-first = 0,0,0,1,0,0,0,0 -> spaces of bit index 19 (4th cmd bit) long
        val bits = TestDecoders.distanceBits(s.frame, 2, 32, 562, 562, 1687)
        assertEquals(listOf(0, 0, 0, 1, 0, 0, 0, 0), bits.subList(16, 24))
    }

    @Test
    fun necStructureAndLengths() {
        val s = IrEncoder.encode(IrProtocol.NEC, 0x04, 0x08)
        // leader (2) + 32 bits * 2 + stop mark (1) + trailing gap (1) = 68
        assertEquals(68, s.frame.size)
        assertEquals(0, s.frame.size % 2, "pattern must end with a gap")
        assertEquals(562, s.frame[66])
        assertTrue(s.frame[67] > 0)
        // frame period start-to-start is 108 ms
        assertEquals(108_000L, s.frameDurationUs())
        // markers are all 562
        for (i in 2 until 66 step 2) assertEquals(562, s.frame[i])
    }

    @Test
    fun lgPowerMatchesLircValue() {
        // LIRC 0x20DF10EF in MSB-first notation = bytes 04 FB 08 F7 sent LSB first
        val s = IrEncoder.encode(IrProtocol.NEC, 0x04, 0x08)
        assertEquals(listOf(0x04, 0xFB, 0x08, 0xF7), necBytes(s))
    }

    @Test
    fun necInvertedBytesAreComplementsForAllCommands() {
        for (addr in listOf(0, 1, 0x55, 0xAA, 0xFF)) {
            for (cmd in 0..255) {
                val b = necBytes(IrEncoder.encode(IrProtocol.NEC, addr, cmd))
                assertEquals(addr, b[0])
                assertEquals(addr xor 0xFF, b[1])
                assertEquals(cmd, b[2])
                assertEquals(cmd xor 0xFF, b[3])
            }
        }
    }

    @Test
    fun necRepeatCode() {
        val s = IrEncoder.encode(IrProtocol.NEC, 0x04, 0x08)
        assertTrue(s.hasDistinctRepeat)
        val r = s.repeat
        assertEquals(9000, r[0])
        assertEquals(2250, r[1])
        assertEquals(562, r[2])
        assertEquals(4, r.size)
        assertEquals(108_000L, r.sum().toLong())
    }

    @Test
    fun necExtendedUses16BitAddress() {
        val s = IrEncoder.encode(IrProtocol.NEC_EXT, 0xEE87, 0x4C)
        val b = necBytes(s)
        assertEquals(listOf(0x87, 0xEE, 0x4C, 0x4C xor 0xFF), b)
        assertTrue(s.hasDistinctRepeat)
    }

    @Test
    fun nec2RepeatsFullFrame() {
        val s = IrEncoder.encode(IrProtocol.NEC2, 0x10, 0x20)
        assertFalse(s.hasDistinctRepeat)
        assertContentEquals(s.frame, s.repeat)
        assertEquals(listOf(0x10, 0xEF, 0x20, 0xDF), necBytes(s))
    }

    @Test
    fun necRejectsOutOfRange() {
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.NEC, 256, 0) }
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.NEC, 0, 256) }
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.NEC, -1, 0) }
        assertFailsWith<IllegalArgumentException> { IrEncoder.encode(IrProtocol.NEC_EXT, 0x10000, 0) }
    }

    @Test
    fun samsung32Structure() {
        val s = IrEncoder.encode(IrProtocol.SAMSUNG32, 0x07, 0x02)
        val f = s.frame
        assertEquals(4500, f[0])
        assertEquals(4500, f[1])
        val bits = TestDecoders.distanceBits(f, 2, 32, 560, 560, 1690)
        // LIRC E0E040BF -> address twice then command and its complement
        assertEquals(listOf(0x07, 0x07, 0x02, 0xFD), TestDecoders.lsbBytes(bits))
        assertEquals(68, f.size)
        assertEquals(560, f[66])
        assertFalse(s.hasDistinctRepeat)
        assertEquals(108_000L, s.frameDurationUs())
        assertEquals(1, s.framesPerPress)
    }

    @Test
    fun samsungVolumeUpMatchesLirc() {
        // LIRC E0E0E01F: addr 07 07, cmd 0x07, ~cmd 0xF8
        val bits = TestDecoders.distanceBits(
            IrEncoder.encode(IrProtocol.SAMSUNG32, 0x07, 0x07).frame, 2, 32, 560, 560, 1690,
        )
        assertEquals(listOf(0x07, 0x07, 0x07, 0xF8), TestDecoders.lsbBytes(bits))
    }
}
