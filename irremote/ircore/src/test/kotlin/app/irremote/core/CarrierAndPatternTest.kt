package app.irremote.core

import app.irremote.core.ir.CarrierFrequencies
import app.irremote.core.ir.CarrierRange
import app.irremote.core.ir.IrEncoder
import app.irremote.core.ir.IrPatterns
import app.irremote.core.ir.IrProtocol
import app.irremote.core.ir.IrSignal
import app.irremote.core.ir.ToggleTracker
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CarrierAndPatternTest {
    private val typical = listOf(CarrierRange(30_000, 30_000), CarrierRange(33_000, 60_000))

    @Test
    fun chooseKeepsSupportedFrequency() {
        assertEquals(38_000, CarrierFrequencies.choose(38_000, typical))
        assertEquals(30_000, CarrierFrequencies.choose(30_000, typical))
        assertEquals(56_000, CarrierFrequencies.choose(56_000, typical))
    }

    @Test
    fun chooseSnapsToNearestEdge() {
        assertEquals(33_000, CarrierFrequencies.choose(32_000, typical))
        assertEquals(30_000, CarrierFrequencies.choose(29_000, typical))
        assertEquals(60_000, CarrierFrequencies.choose(66_000, typical))
        // 31.5 kHz: 1.5 kHz from 30k and 1.5 from 33k -> either is valid but must be a range edge
        val c = CarrierFrequencies.choose(31_500, typical)
        assertTrue(c == 30_000 || c == 33_000)
    }

    @Test
    fun emptyRangesMeansUnchanged() {
        assertEquals(36_000, CarrierFrequencies.choose(36_000, emptyList()))
        assertTrue(CarrierFrequencies.isSupported(36_000, emptyList()))
    }

    @Test
    fun supportedAndDeviation() {
        assertTrue(CarrierFrequencies.isSupported(38_000, typical))
        assertFalse(CarrierFrequencies.isSupported(20_000, typical))
        assertEquals(0.0, CarrierFrequencies.deviationPercent(38_000, typical), 1e-9)
        assertEquals(50.0, CarrierFrequencies.deviationPercent(20_000, listOf(CarrierRange(30_000, 60_000))), 1e-9)
    }

    @Test
    fun invalidRangeRejected() {
        assertFailsWith<IllegalArgumentException> { CarrierRange(40_000, 30_000) }
    }

    @Test
    fun allProtocolCarriersAreUsableOnTypicalHardware() {
        for (p in IrProtocol.values()) {
            assertTrue(CarrierFrequencies.isSupported(p.carrierHz, typical), p.id)
        }
    }

    @Test
    fun rawValidation() {
        assertNull(IrPatterns.validate(intArrayOf(9000, 4500, 560)))
        assertNotNull(IrPatterns.validate(intArrayOf()))
        assertNotNull(IrPatterns.validate(intArrayOf(100, 0)))
        assertNotNull(IrPatterns.validate(intArrayOf(100, -5)))
        assertNotNull(IrPatterns.validate(IntArray(IrPatterns.MAX_ENTRIES + 1) { 100 }))
        assertNotNull(IrPatterns.validate(intArrayOf(2_000_000)))
    }

    @Test
    fun rawParsing() {
        assertContentEquals(intArrayOf(9000, 4500, 560), IrPatterns.parseRaw("9000 4500 560"))
        assertContentEquals(intArrayOf(9000, 4500, 560), IrPatterns.parseRaw("9000, 4500;\n+560"))
        assertFailsWith<IllegalArgumentException> { IrPatterns.parseRaw("") }
        assertFailsWith<IllegalArgumentException> { IrPatterns.parseRaw("9000 abc") }
        assertEquals("1 2 3", IrPatterns.formatRaw(intArrayOf(1, 2, 3)))
    }

    @Test
    fun signalIsDefensivelyCopiedAndComparable() {
        val src = intArrayOf(100, 200)
        val s = IrSignal(38_000, src)
        src[0] = 1
        assertEquals(100, s.frame[0])
        assertEquals(s, IrSignal(38_000, intArrayOf(100, 200)))
        assertEquals(s.hashCode(), IrSignal(38_000, intArrayOf(100, 200)).hashCode())
        assertFailsWith<IllegalArgumentException> { IrSignal(5, intArrayOf(1, 2)) }
        assertFailsWith<IllegalArgumentException> { IrSignal(38_000, intArrayOf()) }
        assertFailsWith<IllegalArgumentException> { IrSignal(38_000, intArrayOf(1, 2), null, 0) }
    }

    @Test
    fun toggleTrackerAlternates() {
        val t = ToggleTracker()
        val a = t.nextFor("d1")
        val b = t.nextFor("d1")
        val c = t.nextFor("d1")
        assertTrue(a != b && b != c && a == c)
        // independent per device
        assertEquals(a, ToggleTracker().nextFor("zzz"))
    }

    @Test
    fun necTapPatternIsSingleFrame() {
        val s = IrEncoder.encode(IrProtocol.NEC, 4, 8)
        assertContentEquals(s.frame, s.tapPattern())
    }
}

class NumberParserTest {
    @Test
    fun parsesDecimalAndHex() {
        assertEquals(8, app.irremote.core.ir.NumberParser.parse("8"))
        assertEquals(8, app.irremote.core.ir.NumberParser.parse(" 0x08 "))
        assertEquals(255, app.irremote.core.ir.NumberParser.parse("0XFF"))
        assertEquals(0x2002, app.irremote.core.ir.NumberParser.parse("0x2002"))
    }

    @Test
    fun rejectsInvalid() {
        assertNull(app.irremote.core.ir.NumberParser.parse(""))
        assertNull(app.irremote.core.ir.NumberParser.parse("0x"))
        assertNull(app.irremote.core.ir.NumberParser.parse("0xZZ"))
        assertNull(app.irremote.core.ir.NumberParser.parse("-5"))
        assertNull(app.irremote.core.ir.NumberParser.parse("abc"))
        assertNull(app.irremote.core.ir.NumberParser.parse("0x1FFFFFFFF"))
    }
}
