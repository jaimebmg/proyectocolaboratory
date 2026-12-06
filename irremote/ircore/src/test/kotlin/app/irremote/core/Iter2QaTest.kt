package app.irremote.core

import app.irremote.core.codes.BrandDatabase
import app.irremote.core.codes.ProfileSync
import app.irremote.core.ir.IrProtocol
import app.irremote.core.model.BackupCodec
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.Confidence
import app.irremote.core.model.Device
import app.irremote.core.model.DeviceType
import app.irremote.core.model.Ids
import app.irremote.core.model.Macro
import app.irremote.core.model.MacroTools
import app.irremote.core.model.RemoteButton
import app.irremote.core.model.StdKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Iteration 2 QA: independent checks (not derived from the values in BrandDatabase). */
class Iter2QaTest {
    private val lg = BrandDatabase.profileById("lg_tv_nec_04")!!

    /**
     * Command numbers (decimal, as listed in the IRDB file codes/LG/TV/4,-1.csv: NEC1, device 4) copied from that
     * independent source with their IRDB function names. Only keys found there may be HIGH.
     */
    private val irdb = mapOf(
        StdKey.INFO to (170 to "INFO"), StdKey.PLAY to (176 to "PLAY"), StdKey.PAUSE to (186 to "PAUSE"),
        StdKey.STOP to (177 to "STOP"), StdKey.FORWARD to (142 to "FF"), StdKey.REWIND to (143 to "REWIND"),
        StdKey.RED to (114 to "COLOR 4 RED"), StdKey.GREEN to (113 to "COLOR 3 GREEN"),
        StdKey.YELLOW to (99 to "COLOR 2 YELLOW"), StdKey.BLUE to (97 to "COLOR 1 BLUE"),
        StdKey.Q_MENU to (69 to "Q.MENU"), StdKey.ASPECT to (121 to "ASPECT RATIO"),
        StdKey.SUBTITLE to (57 to "CAPTION"), StdKey.TEXT to (32 to "TEXT"), StdKey.FAVORITES to (30 to "FAV"),
        StdKey.CH_LIST to (83 to "LIST"), StdKey.SLEEP to (14 to "SLEEP"),
    )

    @Test
    fun lgKeysMatchIndependentIrdbTable() {
        for ((k, v) in irdb) assertEquals(v.first, lg.commands[k], "${k.id} (${v.second})")
    }

    @Test
    fun noKeyWithoutIndependentSourceIsHigh() {
        val notInIrdb = listOf(StdKey.GUIDE)
        for (k in notInIrdb) assertTrue(lg.keyConfidence(k).ordinal > Confidence.HIGH.ordinal, k.id)
        // HIGH extended keys must be in the independent table
        val basic = setOf(
            StdKey.POWER, StdKey.VOL_UP, StdKey.VOL_DOWN, StdKey.MUTE, StdKey.CH_UP, StdKey.CH_DOWN, StdKey.INPUT,
            StdKey.MENU, StdKey.HOME, StdKey.UP, StdKey.DOWN, StdKey.LEFT, StdKey.RIGHT, StdKey.OK, StdKey.BACK, StdKey.EXIT,
        ) + StdKey.digits
        // Confirmed by the owner on a real LG TV (physical test, 2026-12): these respond.
        val deviceVerified = setOf(StdKey.NETFLIX, StdKey.PRIME_VIDEO, StdKey.Q_MENU, StdKey.ASPECT, StdKey.SLEEP)
        for (k in lg.commands.keys) {
            if (lg.keyConfidence(k) == Confidence.HIGH) {
                assertTrue(k in basic || k in irdb || k in deviceVerified, "HIGH without source: ${k.id}")
            }
        }
        for (k in deviceVerified) assertEquals(Confidence.HIGH, lg.keyConfidence(k), k.id)
        assertEquals(Confidence.MEDIUM, lg.keyConfidence(StdKey.GUIDE))
    }

    @Test
    fun everyProfileKeyEncodesToAValidPattern() {
        for (p in BrandDatabase.all.flatMap { it.profiles }) {
            for (k in p.commands.keys) {
                val sig = p.actionFor(k)!!.toSignal(false)
                assertTrue(sig.frame.size >= 2 && sig.frame.all { it > 0 }, "${p.id}/${k.id}")
                assertTrue(sig.frequencyHz in 30_000..60_000, "${p.id}/${k.id}")
            }
        }
        // every LG key has a distinct command (no accidental duplicates)
        assertEquals(lg.commands.size, lg.commands.values.toSet().size)
    }

    // ---- ProfileSync edge cases ----

    private fun lgDevice(brand: String = "LG", type: DeviceType = DeviceType.TV, keep: (StdKey) -> Boolean): Device =
        Device(Ids.newId(), "TV", "", type, brand, lg.toButtons().filter { it.key != null && keep(it.key!!) })

    @Test
    fun syncOnFullDeviceIsNoOpAndIdempotent() {
        val full = lgDevice { true }
        assertTrue(ProfileSync.missingKeys(full).isEmpty())
        assertEquals(full, ProfileSync.update(full))
        val partial = lgDevice { it in StdKey.digits || it == StdKey.POWER }
        val once = ProfileSync.update(partial)
        assertEquals(once.buttons.map { it.key }.toSet(), lg.commands.keys)
        assertEquals(once, ProfileSync.update(once))
        assertEquals(lg.commands.size, once.buttons.size) // no duplicates
    }

    @Test
    fun syncNeverOverwritesEditedCodesOrDuplicates() {
        val base = lgDevice { it != StdKey.NETFLIX }
        val edited = base.copy(
            buttons = base.buttons.map {
                if (it.key == StdKey.MUTE) it.copy(action = ButtonAction.Protocol(IrProtocol.NEC, 4, 0x77)) else it
            } + RemoteButton("n", StdKey.NETFLIX, "Netflix", ButtonAction.Protocol(IrProtocol.NEC, 4, 0x01)),
        )
        val u = ProfileSync.update(edited)
        assertEquals(edited, u) // nothing missing, edited NETFLIX/MUTE untouched
        assertEquals(ButtonAction.Protocol(IrProtocol.NEC, 4, 0x77), u.buttonForKey(StdKey.MUTE)!!.action)
        // edited code is not judged as unverified/verified
        assertNull(ProfileSync.keyConfidence(u, StdKey.NETFLIX))
        assertTrue(!ProfileSync.isUnverified(u, StdKey.NETFLIX))
    }

    @Test
    fun deletedButtonReappearsOnlyOnExplicitSync() {
        val d = lgDevice { it != StdKey.SLEEP }
        // Decision (docs/agents/06): a deleted profile key counts as missing; update() is only run by the user.
        assertEquals(listOf(StdKey.SLEEP), ProfileSync.missingKeys(d))
        assertNotNull(ProfileSync.update(d).buttonForKey(StdKey.SLEEP))
    }

    @Test
    fun syncMatchingByBrandAndType() {
        // custom device named LG but of another type / no matching codes / no buttons: untouched
        assertTrue(ProfileSync.missingKeys(lgDevice(type = DeviceType.AUDIO) { true }).isEmpty())
        assertTrue(ProfileSync.missingKeys(Device("z", "LG", "", DeviceType.TV, "LG", emptyList())).isEmpty())
        val onlyCustom = Device(
            "c", "LG", "", DeviceType.TV, "lg",
            listOf(RemoteButton("c1", null, "X", ButtonAction.Protocol(IrProtocol.NEC, 4, 0x08))),
        )
        assertTrue(ProfileSync.missingKeys(onlyCustom).isEmpty(), "custom (key = null) buttons do not identify a profile")
        // brand match is case-insensitive
        assertTrue(ProfileSync.missingKeys(lgDevice(brand = "lg") { it == StdKey.POWER }).isNotEmpty())
        // other brands with a profile are not touched by LG data
        val sony = Device("s", "S", "", DeviceType.TV, "Sony", listOf(RemoteButton("p", StdKey.POWER, "P", lg.actionFor(StdKey.POWER)!!)))
        assertTrue(ProfileSync.missingKeys(sony).none { it == StdKey.NETFLIX })
    }

    @Test
    fun discreteProfileDeviceDoesNotGetLgKeys() {
        val d = Device("d", "LG", "", DeviceType.TV, "LG", BrandDatabase.profileById("lg_tv_nec_04_discrete")!!.toButtons())
        assertTrue(ProfileSync.missingKeys(d).isEmpty())
    }

    // ---- templates with devices lacking POWER_ON ----

    @Test
    fun templatesWithDevicesWithoutPowerOn() {
        val tv = lgDevice { it == StdKey.POWER || it == StdKey.INPUT }
        val noPower = Device("n", "Fan", "", DeviceType.FAN, "", emptyList())
        val devices = listOf(tv, noPower)
        val on = MacroTools.powerOnAll(devices, 200)
        assertEquals(1, on.size)
        assertEquals(emptyList(), Macro("m", "on", on).validate(devices))
        assertTrue(MacroTools.powerOffAll(listOf(noPower), 200).isEmpty())
        val watch = MacroTools.watchTv(devices)
        assertEquals(3, watch.size)
        // TV without INPUT: just power
        val tvNoInput = lgDevice { it == StdKey.POWER }
        assertEquals(1, MacroTools.watchTv(listOf(tvNoInput)).size)
        // non-TV with power is never used by watchTv
        assertTrue(MacroTools.watchTv(listOf(lgDevice(type = DeviceType.AUDIO) { it == StdKey.POWER })).isEmpty())
    }

    // ---- backward compatibility of backups ----

    @Test
    fun backupFromPreviousVersionStillOpensAndSyncs() {
        // Shape written by the previous release (no extended keys, no unknown fields).
        val json = """
        {"format":"irremote-backup","version":1,
         "settings":{"repeatIntervalMs":150,"defaultMacroDelayMs":500},
         "devices":[{"id":"d1","name":"TV sala","room":"Sala","type":"tv","brand":"LG","favorite":true,
           "buttons":[
            {"id":"b1","key":"power","label":"Power","action":{"kind":"protocol","protocol":"nec","address":4,"command":8}},
            {"id":"b2","key":"vol_up","label":"Vol +","action":{"kind":"protocol","protocol":"nec","address":4,"command":2},"repeatable":true},
            {"id":"b3","key":"some_future_key","label":"Raro","action":{"kind":"protocol","protocol":"nec","address":4,"command":99}}
           ]}],
         "macros":[{"id":"m1","name":"Cine","favorite":false,"steps":[
            {"type":"press","deviceId":"d1","buttonId":"b1"},{"type":"wait","millis":300}]}]}
        """.trimIndent()
        val data = BackupCodec.decode(json)
        assertEquals(1, data.devices.size)
        assertEquals(1, data.macros.size)
        val d = data.devices[0]
        assertEquals(3, d.buttons.size)
        assertNull(d.buttons[2].key) // unknown key id degrades to a custom button, not a failure
        assertTrue(ProfileSync.missingKeys(d).contains(StdKey.NETFLIX))
        val u = ProfileSync.update(d)
        // the unknown/custom button is preserved, new keys appended
        assertEquals(d.buttons, u.buttons.take(3))
        // and the result still round-trips through the (unchanged) backup format
        assertEquals(data.copy(devices = listOf(u)), BackupCodec.decode(BackupCodec.encode(data.copy(devices = listOf(u)))))
    }
}
