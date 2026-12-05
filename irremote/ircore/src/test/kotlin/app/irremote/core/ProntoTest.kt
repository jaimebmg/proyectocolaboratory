package app.irremote.core

import app.irremote.core.ir.IrEncoder
import app.irremote.core.ir.IrProtocol
import app.irremote.core.ir.Pronto
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProntoTest {
    @Test
    fun frequencyCodes() {
        assertTrue(abs(Pronto.frequencyFromCode(0x6D) - 38_000) < 100)
        assertTrue(abs(Pronto.frequencyFromCode(0x73) - 36_000) < 100)
        assertEquals(0x6D, Pronto.codeFromFrequency(38_000))
        assertEquals(0x73, Pronto.codeFromFrequency(36_000))
        assertTrue(Pronto.codeFromFrequency(40_000) < Pronto.codeFromFrequency(38_000))
    }

    @Test
    fun parsesHandMadeCode() {
        // 36 kHz, once-sequence of 2 pairs: 16/32 and 48/64 cycles
        val s = Pronto.parse("0000 0073 0002 0000 0010 0020 0030 0040")
        assertTrue(abs(s.frequencyHz - 36_043) < 50)
        assertEquals(4, s.frame.size)
        val unit = 0x73 * 0.241246
        assertTrue(abs(s.frame[0] - 16 * unit) < 1.0)
        assertTrue(abs(s.frame[3] - 64 * unit) < 1.0)
        assertFalse(s.hasDistinctRepeat)
    }

    @Test
    fun repeatSequenceBecomesRepeatPattern() {
        val s = Pronto.parse("0000 006D 0001 0001 0010 0020 0030 0040")
        assertEquals(2, s.frame.size)
        assertEquals(2, s.repeat.size)
        assertTrue(s.hasDistinctRepeat)
        val onlyRepeat = Pronto.parse("0000 006D 0000 0001 0010 0020")
        assertEquals(2, onlyRepeat.frame.size)
        assertEquals(onlyRepeat.frame.toList(), onlyRepeat.repeat.toList())
    }

    @Test
    fun acceptsLowercaseAndSeparators() {
        val s = Pronto.parse("0000,006d,0001,0000\n0010\t0020")
        assertEquals(2, s.frame.size)
    }

    @Test
    fun rejectsInvalid() {
        assertFailsWith<Pronto.ProntoException> { Pronto.parse("") }
        assertFailsWith<Pronto.ProntoException> { Pronto.parse("0000 006D 0001") }
        assertFailsWith<Pronto.ProntoException> { Pronto.parse("0100 006D 0001 0000 0010 0020") }
        assertFailsWith<Pronto.ProntoException> { Pronto.parse("0000 006D 0002 0000 0010 0020") } // length mismatch
        assertFailsWith<Pronto.ProntoException> { Pronto.parse("0000 006D 0001 0000 00ZZ 0020") }
        assertFailsWith<Pronto.ProntoException> { Pronto.parse("0000 0000 0001 0000 0010 0020") }
        assertFailsWith<Pronto.ProntoException> { Pronto.parse("0000 006D 0000 0000") }
        assertFailsWith<Pronto.ProntoException> { Pronto.parse("0000 006D 0001 0000 12345 0020") }
        assertFalse(Pronto.isValid("hello"))
        assertTrue(Pronto.isValid("0000 006D 0001 0000 0010 0020"))
    }

    @Test
    fun roundTripOfEncodedProtocols() {
        for (p in listOf(IrProtocol.NEC, IrProtocol.SAMSUNG32, IrProtocol.SONY12, IrProtocol.RC5, IrProtocol.RC6, IrProtocol.PANASONIC)) {
            val sig = IrEncoder.encode(p, 1, 2)
            val hex = Pronto.toPronto(sig)
            val back = Pronto.parse(hex)
            assertTrue(abs(back.frequencyHz - sig.frequencyHz) < sig.frequencyHz / 50, "${p.id} freq")
            assertEquals(sig.frame.size, back.frame.size, "${p.id} size")
            val unit = Pronto.codeFromFrequency(sig.frequencyHz) * 0.241246
            for (i in sig.frame.indices) {
                assertTrue(abs(sig.frame[i] - back.frame[i]) <= unit, "${p.id}[$i] ${sig.frame[i]} vs ${back.frame[i]}")
            }
        }
    }

    @Test
    fun oddPatternGetsTrailingGap() {
        val hex = Pronto.toPronto(38_000, intArrayOf(9000, 4500, 562))
        val s = Pronto.parse(hex)
        assertEquals(4, s.frame.size)
        assertTrue(s.frame[3] > 30_000)
    }

    @Test
    fun hexIsFourDigitUppercaseWords() {
        val hex = Pronto.toPronto(38_000, intArrayOf(560, 560))
        assertTrue(hex.split(' ').all { it.length == 4 && it == it.uppercase() })
        assertEquals("0000 006D 0001 0000", hex.substringBeforeLast(' ').substringBeforeLast(' '))
    }
}
