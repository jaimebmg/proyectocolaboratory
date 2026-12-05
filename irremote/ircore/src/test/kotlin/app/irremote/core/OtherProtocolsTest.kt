package app.irremote.core

import app.irremote.core.ir.IrEncoder
import app.irremote.core.ir.IrProtocol
import app.irremote.core.ir.IrSignal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OtherProtocolsTest {
    private fun rev8(v: Int): Int = Integer.reverse(v and 0xFF) ushr 24

    private fun kaseikyoBytes(s: IrSignal): List<Int> {
        val f = s.frame
        assertEquals(3456, f[0])
        assertEquals(1728, f[1])
        return TestDecoders.lsbBytes(TestDecoders.distanceBits(f, 2, 48, 432, 432, 1296))
    }

    @Test
    fun panasonicPowerMatchesPublishedPronto() {
        // Published sample: 4004 0100 BCBD (MSB-first notation). Bit-reverse each byte -> wire bytes.
        val published = listOf(0x40, 0x04, 0x01, 0x00, 0xBC, 0xBD).map { rev8(it) }
        assertEquals(listOf(0x02, 0x20, 0x80, 0x00, 0x3D, 0xBD), published)
        val s = IrEncoder.encode(IrProtocol.PANASONIC, 0x0080, 0x3D, extra = 0x2002)
        assertEquals(published, kaseikyoBytes(s))
        assertEquals(37_000, s.frequencyHz)
        assertEquals(1 + 1 + 96 + 1 + 1, s.frame.size)
        assertEquals(130_000L, s.frameDurationUs())
    }

    @Test
    fun panasonicDefaultVendorAndParity() {
        for (cmd in listOf(0, 1, 0x55, 0xFF)) for (addr in listOf(0, 0x0080, 0xFFFF, 0x1234)) {
            val b = kaseikyoBytes(IrEncoder.encode(IrProtocol.PANASONIC, addr, cmd))
            assertEquals(0x02, b[0])
            assertEquals(0x20, b[1])
            assertEquals(addr and 0xFF, b[2])
            assertEquals(addr shr 8, b[3])
            assertEquals(cmd, b[4])
            assertEquals(b[2] xor b[3] xor b[4], b[5])
        }
        val custom = kaseikyoBytes(IrEncoder.encode(IrProtocol.PANASONIC, 0, 0, extra = 0xA1B2))
        assertEquals(listOf(0xB2, 0xA1), custom.subList(0, 2))
    }

    @Test
    fun jvcFrameAndHeaderlessRepeat() {
        val s = IrEncoder.encode(IrProtocol.JVC, 0x03, 0x17)
        val f = s.frame
        assertEquals(8400, f[0])
        assertEquals(4200, f[1])
        val bytes = TestDecoders.lsbBytes(TestDecoders.distanceBits(f, 2, 16, 525, 525, 1575))
        assertEquals(listOf(0x03, 0x17), bytes)
        assertEquals(60_000L, s.frameDurationUs())
        assertTrue(s.hasDistinctRepeat)
        val r = s.repeat
        assertEquals(525, r[0], "repeat has no header")
        assertEquals(listOf(0x03, 0x17), TestDecoders.lsbBytes(TestDecoders.distanceBits(r, 0, 16, 525, 525, 1575)))
        assertEquals(60_000L, r.sum().toLong())
    }

    @Test
    fun sharpTwoFramesSecondInverted() {
        val s = IrEncoder.encode(IrProtocol.SHARP, 0x05, 0x5A)
        assertEquals(38_000, s.frequencyHz)
        val p = s.frame
        fun value(bits: List<Int>) = bits.withIndex().sumOf { (i, b) -> b shl i }
        val b1 = TestDecoders.distanceBits(p, 0, 15, 320, 680, 1680)
        assertEquals(0x05, value(b1.subList(0, 5)))
        assertEquals(0x5A, value(b1.subList(5, 13)))
        assertEquals(1, b1[13])
        assertEquals(0, b1[14])
        assertEquals(320, p[30])
        // second frame begins after stop mark + gap
        val b2 = TestDecoders.distanceBits(p, 32, 15, 320, 680, 1680)
        assertEquals(0x05, value(b2.subList(0, 5)))
        assertEquals(0x5A xor 0xFF, value(b2.subList(5, 13)))
        assertEquals(1, b2[13] xor 1, "expansion bit flipped")
        assertEquals(1, b2[14])
        // first frame start to second frame start is 40 ms
        assertEquals(40_000L, p.copyOfRange(0, 32).sum().toLong())
        assertEquals(125_000L, s.frameDurationUs())
    }

    @Test
    fun rcaFrameWithInvertedHalf() {
        val s = IrEncoder.encode(IrProtocol.RCA, 0x0A, 0x35)
        assertEquals(56_000, s.frequencyHz)
        val f = s.frame
        assertEquals(4000, f[0])
        assertEquals(4000, f[1])
        val bits = TestDecoders.distanceBits(f, 2, 24, 500, 1000, 2000)
        assertEquals(0xA35, TestDecoders.msbValue(bits.subList(0, 12)))
        assertEquals(0xA35 xor 0xFFF, TestDecoders.msbValue(bits.subList(12, 24)))
        assertEquals(64_000L, s.frameDurationUs())
    }

    @Test
    fun everyProtocolEncodesExtremesWithoutError() {
        for (p in IrProtocol.values()) {
            val maxAddr = ((1L shl p.addressBits) - 1).toInt()
            val maxCmd = ((1L shl p.commandBits) - 1).toInt()
            for (a in listOf(0, maxAddr)) for (c in listOf(0, maxCmd)) for (t in listOf(false, true)) {
                val s = IrEncoder.encode(p, a, c, 0, t)
                assertTrue(s.frame.size >= 4, "${p.id}")
                assertTrue(s.frame.all { it in 1..200_000 }, "${p.id} durations")
                assertEquals(0, s.frame.size % 2, "${p.id}: pattern must end with a gap (even length)")
                assertTrue(s.frequencyHz == p.carrierHz, "${p.id} carrier")
                assertFalse(s.tapPattern().isEmpty())
            }
            assertFailsWith<IllegalArgumentException> { IrEncoder.encode(p, maxAddr + 1, 0) }
            assertFailsWith<IllegalArgumentException> { IrEncoder.encode(p, 0, maxCmd + 1) }
        }
    }

    @Test
    fun protocolIdsAreUniqueAndResolvable() {
        val ids = IrProtocol.values().map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (p in IrProtocol.values()) assertEquals(p, IrProtocol.fromId(p.id))
        assertEquals(null, IrProtocol.fromId("nope"))
    }
}
