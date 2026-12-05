package app.irremote.core

import app.irremote.core.codes.BrandDatabase
import app.irremote.core.ir.IrEncoder
import app.irremote.core.ir.IrProtocol
import app.irremote.core.model.Confidence
import app.irremote.core.model.DeviceType
import app.irremote.core.model.StdKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrandDatabaseTest {
    private val profiles = BrandDatabase.all.flatMap { it.profiles }

    @Test
    fun profileIdsUnique() {
        assertEquals(profiles.size, profiles.map { it.id }.toSet().size)
    }

    @Test
    fun everyCommandEncodes() {
        for (p in profiles) {
            assertTrue(p.commands.isNotEmpty(), p.id)
            for ((key, cmd) in p.commands) {
                val sig = IrEncoder.encode(p.protocol, p.address, cmd, p.extra)
                assertTrue(sig.frame.isNotEmpty(), "${p.id}/${key.id}")
                assertNull(p.actionFor(key)!!.validate(), "${p.id}/${key.id}")
            }
        }
    }

    @Test
    fun everyProfileHasAnInteractiveTestKey() {
        for (p in profiles) assertNotNull(p.testKey, p.id)
    }

    @Test
    fun noDuplicateCommandsWithinProfile() {
        for (p in profiles) {
            val distinct = p.commands.values.toSet().size
            assertEquals(p.commands.size, distinct, "${p.id} has two keys with the same command")
        }
    }

    @Test
    fun noAirConditionerProfilesAreShippedUnverified() {
        assertTrue(BrandDatabase.all.none { it.type == DeviceType.AC })
    }

    @Test
    fun toButtonsHasUniqueIdsAndOneButtonPerCommand() {
        for (p in profiles) {
            val buttons = p.toButtons()
            assertEquals(p.commands.size, buttons.size)
            assertEquals(buttons.size, buttons.map { it.id }.toSet().size)
            assertEquals(p.commands.keys, buttons.mapNotNull { it.key }.toSet())
        }
    }

    // --- spot checks against published tables (LIRC MSB-first values) ---

    private fun lircNec(msbHex: Long): Pair<Int, Int> {
        // 0xAABBCCDD: AA = reversed addr, CC = reversed cmd
        fun rev(v: Int) = Integer.reverse(v and 0xFF) ushr 24
        val addr = rev(((msbHex shr 24) and 0xFF).toInt())
        val cmd = rev(((msbHex shr 8) and 0xFF).toInt())
        return addr to cmd
    }

    @Test
    fun lgMatchesLirc() {
        val lg = BrandDatabase.profileById("lg_tv_nec_04")!!
        val table = mapOf(
            StdKey.POWER to 0x20DF10EFL, StdKey.VOL_UP to 0x20DF40BFL, StdKey.VOL_DOWN to 0x20DFC03FL,
            StdKey.MUTE to 0x20DF906FL, StdKey.CH_UP to 0x20DF00FFL, StdKey.CH_DOWN to 0x20DF807FL,
            StdKey.NUM_1 to 0x20DF8877L, StdKey.OK to 0x20DF22DDL, StdKey.UP to 0x20DF02FDL,
        )
        for ((k, v) in table) {
            val (a, c) = lircNec(v)
            assertEquals(a, lg.address)
            assertEquals(c, lg.commands[k], k.id)
        }
        // values stated in the project brief
        assertEquals(0x04, lg.address)
        assertEquals(0x08, lg.commands[StdKey.POWER])
        assertEquals(0x02, lg.commands[StdKey.VOL_UP])
        assertEquals(0x03, lg.commands[StdKey.VOL_DOWN])
        assertEquals(0x09, lg.commands[StdKey.MUTE])
        assertEquals(0x00, lg.commands[StdKey.CH_UP])
        assertEquals(0x01, lg.commands[StdKey.CH_DOWN])
    }

    @Test
    fun samsungMatchesLirc() {
        val s = BrandDatabase.profileById("samsung_tv_s32_07")!!
        val table = mapOf(
            StdKey.POWER to 0xE0E040BFL, StdKey.VOL_UP to 0xE0E0E01FL, StdKey.VOL_DOWN to 0xE0E0D02FL,
            StdKey.MUTE to 0xE0E0F00FL, StdKey.CH_UP to 0xE0E048B7L, StdKey.CH_DOWN to 0xE0E008F7L,
            StdKey.NUM_5 to 0xE0E0906FL, StdKey.OK to 0xE0E016E9L, StdKey.MENU to 0xE0E058A7L,
        )
        for ((k, v) in table) {
            val (a, c) = lircNec(v)
            assertEquals(a, s.address)
            assertEquals(c, s.commands[k], k.id)
        }
        assertEquals(IrProtocol.SAMSUNG32, s.protocol)
    }

    @Test
    fun sonyBriefValues() {
        val s = BrandDatabase.profileById("sony_tv_sirc12_1")!!
        assertEquals(1, s.address)
        assertEquals(21, s.commands[StdKey.POWER])
        assertEquals(18, s.commands[StdKey.VOL_UP])
        assertEquals(19, s.commands[StdKey.VOL_DOWN])
        assertEquals(20, s.commands[StdKey.MUTE])
        assertEquals(16, s.commands[StdKey.CH_UP])
        assertEquals(17, s.commands[StdKey.CH_DOWN])
        assertEquals(Confidence.HIGH, s.confidence)
    }

    @Test
    fun confidencePolicy() {
        // Only well documented sets may be HIGH; anything alternative/discrete/partial must not be.
        val high = profiles.filter { it.confidence == Confidence.HIGH }.map { it.id }.toSet()
        assertEquals(setOf("samsung_tv_s32_07", "lg_tv_nec_04", "sony_tv_sirc12_1", "philips_tv_rc5_0"), high)
        assertTrue(profiles.any { it.confidence == Confidence.MEDIUM })
        assertTrue(profiles.any { it.confidence == Confidence.LOW })
        for (p in profiles) assertTrue(p.notes.isNotBlank(), "${p.id} must document its provenance")
    }

    @Test
    fun lookups() {
        assertNotNull(BrandDatabase.entry("sony", DeviceType.TV))
        assertNotNull(BrandDatabase.entry("Sony", DeviceType.AUDIO))
        assertNull(BrandDatabase.entry("Sony", DeviceType.PROJECTOR))
        assertNull(BrandDatabase.profileById("nope"))
        assertTrue(DeviceType.TV in BrandDatabase.supportedTypes())
        assertEquals(Confidence.HIGH, BrandDatabase.entry("LG", DeviceType.TV)!!.bestConfidence)
        assertEquals(Confidence.MEDIUM, BrandDatabase.entry("Toshiba", DeviceType.TV)!!.bestConfidence)
        assertTrue(BrandDatabase.entriesFor(DeviceType.TV).size >= 5)
    }
}
