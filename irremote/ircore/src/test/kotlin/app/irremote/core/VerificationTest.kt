package app.irremote.core

import app.irremote.core.codes.BrandDatabase
import app.irremote.core.ir.IrEncoder
import app.irremote.core.ir.IrPatterns
import app.irremote.core.ir.IrProtocol
import app.irremote.core.ir.Pronto
import app.irremote.core.model.Confidence
import app.irremote.core.model.DeviceType
import app.irremote.core.model.StdKey
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Added by the verification stage (docs/agents/02-verification.md). */
class VerificationTest {
    @Test
    fun forTransmitIsOddStartsAndEndsWithMark() {
        for (p in IrProtocol.values()) {
            val s = IrEncoder.encode(p, 1, 1)
            for (pat in listOf(s.tapPattern(), s.repeatPattern())) {
                val t = IrPatterns.forTransmit(pat)
                assertEquals(1, t.size % 2, "${p.id} must be odd")
                assertTrue(t.all { it > 0 })
                assertEquals(pat.size - 1, t.size)
            }
        }
        assertContentEquals(intArrayOf(5), IrPatterns.forTransmit(intArrayOf(5)))
        assertContentEquals(intArrayOf(5, 6, 7), IrPatterns.forTransmit(intArrayOf(5, 6, 7)))
    }

    @Test
    fun necReferenceFrameFromSpec() {
        // NEC address 0x04 command 0x08: bytes 04 FB 08 F7, LSB first.
        val f = IrEncoder.encode(IrProtocol.NEC, 0x04, 0x08).frame
        assertEquals(9000, f[0]); assertEquals(4500, f[1])
        val bytes = (0 until 4).map { b ->
            (0 until 8).sumOf { i -> (if (f[2 + (b * 8 + i) * 2 + 1] > 1000) 1 else 0) shl i }
        }
        assertEquals(listOf(0x04, 0xFB, 0x08, 0xF7), bytes)
        assertEquals(562, f[66])
    }

    @Test
    fun prontoRejectsNegativeHexAndHugeSequences() {
        assertFailsWith<IllegalArgumentException> { Pronto.parse("0000 006D 0001 0000 -001 0010") }
        val pairs = IrPatterns.MAX_ENTRIES / 2 + 1
        val words = "0000 006D %04X 0000 ".format(pairs) + (1..pairs * 2).joinToString(" ") { "0010" }
        assertFalse(Pronto.isValid(words))
        assertTrue(Pronto.isValid("0000 006D 0001 0000 0010 0010"))
    }

    @Test
    fun prontoFrequencyAndUnits() {
        assertEquals(38029, Pronto.frequencyFromCode(0x6D))
        val s = Pronto.parse("0000 006D 0001 0000 0010 0010")
        assertEquals(listOf(421, 421), s.frame.toList()) // 16 * 109 * 0.241246 = 420.7 -> 421
    }

    @Test
    fun toshibaOnlyVerifiedKeys() {
        val t = BrandDatabase.profileById("toshiba_tv_nec_40")!!
        assertEquals(setOf(StdKey.POWER, StdKey.VOL_UP, StdKey.VOL_DOWN, StdKey.MUTE), t.commands.keys)
        assertEquals(Confidence.MEDIUM, BrandDatabase.entry("Toshiba", DeviceType.TV)!!.bestConfidence)
    }
}
