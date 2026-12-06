package app.irremote.core

import app.irremote.core.codes.BrandDatabase
import app.irremote.core.codes.ProfileSync
import app.irremote.core.ir.IrProtocol
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.Confidence
import app.irremote.core.model.Device
import app.irremote.core.model.DeviceType
import app.irremote.core.model.Ids
import app.irremote.core.model.Macro
import app.irremote.core.model.MacroRecorder
import app.irremote.core.model.MacroStep
import app.irremote.core.model.MacroTools
import app.irremote.core.model.RemoteButton
import app.irremote.core.model.StdKey
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Iter2Test {
    private val lg = BrandDatabase.profileById("lg_tv_nec_04")!!

    private fun lircNec(msbHex: Long): Pair<Int, Int> {
        fun rev(v: Int) = Integer.reverse(v and 0xFF) ushr 24
        return rev(((msbHex shr 24) and 0xFF).toInt()) to rev(((msbHex shr 8) and 0xFF).toInt())
    }

    @Test
    fun lgExtendedKeysMatchLircNotation() {
        val table = mapOf(
            StdKey.INFO to 0x20DF55AAL, StdKey.GUIDE to 0x20DFD52AL, StdKey.PLAY to 0x20DF0DF2L,
            StdKey.PAUSE to 0x20DF5DA2L, StdKey.STOP to 0x20DF8D72L, StdKey.FORWARD to 0x20DF718EL,
            StdKey.REWIND to 0x20DFF10EL, StdKey.RED to 0x20DF4EB1L, StdKey.GREEN to 0x20DF8E71L,
            StdKey.YELLOW to 0x20DFC639L, StdKey.BLUE to 0x20DF8679L, StdKey.Q_MENU to 0x20DFA25DL,
            StdKey.NETFLIX to 0x20DF6A95L, StdKey.ASPECT to 0x20DF9E61L, StdKey.SUBTITLE to 0x20DF9C63L,
            StdKey.TEXT to 0x20DF04FBL, StdKey.FAVORITES to 0x20DF7887L, StdKey.SLEEP to 0x20DF708FL,
            StdKey.PRIME_VIDEO to 0x20DF3AC5L, StdKey.CH_LIST to 0x20DFCA35L,
        )
        for ((k, v) in table) {
            val (a, c) = lircNec(v)
            assertEquals(4, a)
            assertEquals(c, lg.commands[k], k.id)
        }
    }

    @Test
    fun lgKeyConfidenceFlags() {
        assertEquals(Confidence.HIGH, lg.keyConfidence(StdKey.PLAY))
        assertEquals(Confidence.MEDIUM, lg.keyConfidence(StdKey.NETFLIX))
        assertEquals(Confidence.LOW, lg.keyConfidence(StdKey.PRIME_VIDEO))
        assertNull(lg.commands[StdKey.YOUTUBE]) // not confirmed: deliberately omitted
        assertNull(lg.commands[StdKey.DISNEY_PLUS])
    }

    @Test
    fun keyConfidenceSetsAreSubsetsAndNeverRaiseProfileConfidence() {
        for (p in BrandDatabase.all.flatMap { it.profiles }) {
            assertTrue(p.commands.keys.containsAll(p.mediumKeys), p.id)
            assertTrue(p.commands.keys.containsAll(p.lowKeys), p.id)
            assertTrue((p.mediumKeys intersect p.lowKeys).isEmpty(), p.id)
            for (k in p.commands.keys) assertTrue(p.keyConfidence(k).ordinal >= p.confidence.ordinal, "${p.id}/${k.id}")
            for (k in StdKey.values()) if (k in p.commands) {
                assertNull(p.actionFor(k)!!.validate(), "${p.id}/${k.id}")
            }
        }
    }

    @Test
    fun stdKeyIdsUnique() {
        assertEquals(StdKey.values().size, StdKey.values().map { it.id }.toSet().size)
    }

    // ---- profile sync ----

    private fun oldLgDevice(): Device {
        val old = setOf(
            StdKey.POWER, StdKey.VOL_UP, StdKey.VOL_DOWN, StdKey.MUTE, StdKey.CH_UP, StdKey.CH_DOWN, StdKey.INPUT,
            StdKey.MENU, StdKey.HOME, StdKey.UP, StdKey.DOWN, StdKey.LEFT, StdKey.RIGHT, StdKey.OK, StdKey.BACK, StdKey.EXIT,
        ) + StdKey.digits
        val buttons = lg.toButtons().filter { it.key in old }
        return Device(Ids.newId(), "LG", "Sala", DeviceType.TV, "LG", buttons)
    }

    @Test
    fun syncAddsMissingKeysWithoutTouchingExisting() {
        val d = oldLgDevice()
        val missing = ProfileSync.missingKeys(d)
        assertTrue(StdKey.PLAY in missing && StdKey.NETFLIX in missing && StdKey.INFO in missing)
        assertTrue(StdKey.POWER !in missing)
        val u = ProfileSync.update(d)
        assertEquals(lg.commands.size, u.buttons.size)
        assertEquals(d.buttons, u.buttons.take(d.buttons.size))
        assertEquals(u.buttons.size, u.buttons.map { it.id }.toSet().size)
        assertTrue(ProfileSync.missingKeys(u).isEmpty())
        assertEquals(u, ProfileSync.update(u))
        assertEquals(Confidence.MEDIUM, ProfileSync.keyConfidence(u, StdKey.NETFLIX))
    }

    @Test
    fun syncIgnoresUnrelatedDevices() {
        val custom = Device("x", "Mi TV", "", DeviceType.TV, "Xiaomi", emptyList())
        assertTrue(ProfileSync.missingKeys(custom).isEmpty())
        val fakeLg = Device(
            "y", "LG raro", "", DeviceType.TV, "LG",
            listOf(RemoteButton("b", StdKey.POWER, "Power", ButtonAction.Protocol(IrProtocol.NEC, 0x10, 0x08))),
        )
        assertTrue(ProfileSync.missingKeys(fakeLg).isEmpty(), "different address: not an LG profile device")
        assertNull(ProfileSync.keyConfidence(fakeLg, StdKey.POWER))
    }

    // ---- macro tools ----

    private fun dev(name: String, type: DeviceType, vararg keys: StdKey): Device =
        Device(
            "d-$name", name, "", type, "",
            keys.map { RemoteButton("b-$name-${it.id}", it, it.defaultLabel, ButtonAction.Protocol(IrProtocol.NEC, 4, it.ordinal)) },
        )

    @Test
    fun templatesPreferDiscretePowerAndAreValid() {
        val tv = dev("tv", DeviceType.TV, StdKey.POWER, StdKey.POWER_ON, StdKey.POWER_OFF, StdKey.INPUT)
        val amp = dev("amp", DeviceType.AUDIO, StdKey.POWER)
        val none = dev("fan", DeviceType.FAN, StdKey.MODE)
        val devices = listOf(tv, amp, none)

        val on = MacroTools.powerOnAll(devices, 300)
        assertEquals(
            listOf(MacroStep.Press("d-tv", "b-tv-power_on"), MacroStep.Wait(300), MacroStep.Press("d-amp", "b-amp-power")),
            on,
        )
        val off = MacroTools.powerOffAll(devices, 300)
        assertEquals(MacroStep.Press("d-tv", "b-tv-power_off"), off.first())
        assertEquals(3, off.size)
        assertTrue(MacroTools.powerOnAll(emptyList(), 300).isEmpty())

        val watch = MacroTools.watchTv(devices)
        assertEquals(3, watch.size)
        assertEquals(MacroStep.Wait(4000), watch[1])
        assertEquals(MacroStep.Press("d-tv", "b-tv-input"), watch[2])
        assertTrue(MacroTools.watchTv(listOf(amp)).isEmpty())

        for (steps in listOf(on, off, watch)) {
            assertEquals(emptyList(), Macro("m", "t", steps).validate(devices))
        }
    }

    @Test
    fun moveAndRepeatAndDuplicate() {
        val a = MacroStep.Press("d", "a")
        val w = MacroStep.Wait(100)
        val b = MacroStep.Press("d", "b")
        val steps = listOf(a, w, b)
        assertEquals(listOf(w, a, b), MacroTools.move(steps, 1, -1))
        assertEquals(steps, MacroTools.move(steps, 0, -1))
        assertEquals(steps, MacroTools.move(steps, 2, 1))
        assertEquals(listOf(a, w, a, w, a, w, b), MacroTools.repeat(steps, 0, 3, 100))
        assertEquals(steps, MacroTools.repeat(steps, 0, 1, 100))
        assertEquals(steps, MacroTools.repeat(steps, 9, 3, 100))
        assertEquals(3 + 19 * 2, MacroTools.repeat(steps, 0, 500, 0).size) // clamped to MAX_REPEAT
        val big = List(MacroTools.MAX_STEPS - 1) { MacroStep.Wait(1) }
        assertEquals(MacroTools.MAX_STEPS, MacroTools.repeat(big, 0, 5, 0).size) // never exceeds MAX_STEPS
        val m = Macro("1", "Peli", steps, favorite = true)
        val c = MacroTools.duplicate(m, "2", "Peli (copia)")
        assertEquals("2", c.id)
        assertEquals(steps, c.steps)
        assertEquals(false, c.favorite)
    }

    @Test
    fun recorderInsertsDelaysBetweenPresses() {
        val r = MacroRecorder(700)
        assertTrue(r.steps.isEmpty())
        r.record("d", "a")
        r.record("d", "b")
        r.record("e", "c")
        assertEquals(
            listOf(
                MacroStep.Press("d", "a"), MacroStep.Wait(700), MacroStep.Press("d", "b"),
                MacroStep.Wait(700), MacroStep.Press("e", "c"),
            ),
            r.steps,
        )
        assertEquals(3, r.pressCount)
        r.clear()
        assertTrue(r.steps.isEmpty())
        val capped = MacroRecorder(10)
        repeat(1000) { capped.record("d", "a") }
        assertTrue(capped.steps.size <= MacroTools.MAX_STEPS)
    }

    // ---- strings parity (es / en) ----

    @Test
    fun androidStringsHaveEsEnParity() {
        fun names(path: String): Set<String>? {
            val f = listOf(File(path), File("../$path")).firstOrNull { it.exists() } ?: return null
            return Regex("""<(?:string|plurals|string-array)\s+name="([^"]+)"""").findAll(f.readText()).map { it.groupValues[1] }.toSet()
        }
        val es = names("app/src/main/res/values/strings.xml")
        val en = names("app/src/main/res/values-en/strings.xml")
        assertNotNull(es)
        assertNotNull(en)
        assertEquals(es, en)
        // every standard key has a localized label
        for (k in StdKey.values()) {
            if (k in StdKey.digits) continue
            assertTrue("key_${k.id}" in es, "missing string key_${k.id}")
        }
    }
}
