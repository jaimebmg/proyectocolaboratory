package app.irremote.core

import app.irremote.core.codes.BrandDatabase
import app.irremote.core.ir.IrEncoder
import app.irremote.core.model.Confidence
import app.irremote.core.model.DeviceType
import app.irremote.core.model.StdKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HuaweiStbTest {
    private val profile = BrandDatabase.entry("Huawei EC2108V5 (ETB)", DeviceType.STB)!!.profiles.single()

    /** Raw 32-bit values as published (IRremoteESP8266 sendNEC: sent MSB first). */
    private val raw = mapOf(
        StdKey.CH_UP to 0xCD32A15EL, StdKey.CH_DOWN to 0xCD32619EL, StdKey.NUM_1 to 0xCD3249B6L,
        StdKey.NUM_2 to 0xCD32C936L, StdKey.NUM_3 to 0xCD3233CCL, StdKey.NUM_4 to 0xCD32718EL,
        StdKey.NUM_5 to 0xCD32F10EL, StdKey.NUM_6 to 0xCD3213ECL, StdKey.NUM_7 to 0xCD3251AEL,
        StdKey.NUM_8 to 0xCD32D12EL, StdKey.NUM_9 to 0xCD3223DCL, StdKey.NUM_0 to 0xCD32E11EL,
        StdKey.POWER to 0xCD32817EL, StdKey.OK to 0xCD32738CL, StdKey.DOWN to 0xCD324BB4L,
        StdKey.LEFT to 0xCD329966L, StdKey.RIGHT to 0xCD32837CL, StdKey.INFO to 0xCD32C33CL,
        StdKey.BACK to 0xCD32A35CL, StdKey.MUTE to 0xCD3211EEL, StdKey.VOL_UP to 0xCD3201FEL,
    )

    @Test
    fun everyKeyReproducesThePublishedBitStreamMsbFirst() {
        for ((key, value) in raw) {
            val expected = ArrayList<Int>()
            expected += IrEncoder.NEC_HEADER_MARK; expected += IrEncoder.NEC_HEADER_SPACE
            for (bit in 31 downTo 0) {
                expected += IrEncoder.NEC_BIT_MARK
                expected += if ((value shr bit) and 1L == 1L) IrEncoder.NEC_ONE_SPACE else IrEncoder.NEC_ZERO_SPACE
            }
            expected += IrEncoder.NEC_BIT_MARK
            val got = IrEncoder.encode(profile.protocol, profile.address, profile.commands.getValue(key)).frame
            assertEquals(expected, got.take(expected.size), key.id)
        }
        assertEquals(raw.keys, profile.commands.keys)
    }

    /** Confirmed on a real ETB EC2108V5 by the user. */
    private val confirmed = StdKey.digits.toSet() + setOf(StdKey.DOWN, StdKey.LEFT, StdKey.RIGHT, StdKey.MUTE)

    @Test
    fun confirmedOnDeviceVersusUnconfirmedKeys() {
        assertEquals(0xB3, profile.address)
        assertEquals(0x88, profile.commands[StdKey.MUTE])
        assertNull(profile.commands[StdKey.HOME]) // 0x88 was published as HOME but is MUTE on ETB
        assertEquals(Confidence.MEDIUM, profile.confidence)
        for (k in confirmed) {
            assertTrue(k in profile.commands, k.id)
            assertEquals(profile.confidence, profile.keyConfidence(k), k.id)
        }
        val unconfirmed = profile.commands.keys - confirmed
        assertEquals(setOf(StdKey.POWER, StdKey.CH_UP, StdKey.CH_DOWN, StdKey.VOL_UP, StdKey.OK, StdKey.INFO, StdKey.BACK), unconfirmed)
        for (k in unconfirmed) assertEquals(Confidence.LOW, profile.keyConfidence(k), k.id)
        assertEquals(StdKey.MUTE, profile.testKey) // the wizard test sends a key known to work
    }

    @Test
    fun ambiguousKeysAreOmitted() {
        assertNull(profile.commands[StdKey.UP])
        assertNull(profile.commands[StdKey.VOL_DOWN])
        assertTrue(DeviceType.STB in BrandDatabase.supportedTypes())
    }
}
