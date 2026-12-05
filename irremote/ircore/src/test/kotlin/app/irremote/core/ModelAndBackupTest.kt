package app.irremote.core

import app.irremote.core.codes.BrandDatabase
import app.irremote.core.ir.IrProtocol
import app.irremote.core.json.Json
import app.irremote.core.model.AppData
import app.irremote.core.model.AppSettings
import app.irremote.core.model.BackupCodec
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.Device
import app.irremote.core.model.DeviceType
import app.irremote.core.model.Macro
import app.irremote.core.model.MacroPlanner
import app.irremote.core.model.MacroStep
import app.irremote.core.model.PlannedStep
import app.irremote.core.model.RemoteButton
import app.irremote.core.model.StdKey
import app.irremote.core.model.ThemeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModelAndBackupTest {
    private fun sampleData(): AppData {
        val tv = Device(
            id = "tv1", name = "TV \"Sala\" ñ", room = "Sala", type = DeviceType.TV, brand = "LG", favorite = true,
            buttons = listOf(
                RemoteButton("b1", StdKey.POWER, "Power", ButtonAction.Protocol(IrProtocol.NEC, 4, 8)),
                RemoteButton("b2", null, "Pronto", ButtonAction.ProntoHex("0000 006D 0001 0000 0010 0020"), repeatable = true),
                RemoteButton("b3", null, "Raw", ButtonAction.Raw(38_000, intArrayOf(9000, 4500, 560, 560))),
                RemoteButton("b4", StdKey.VOL_UP, "Vol", ButtonAction.Protocol(IrProtocol.PANASONIC, 0x80, 0x3D, 0x2002)),
            ),
        )
        val stb = Device("stb1", "Deco", "Sala", DeviceType.STB)
        val macro = Macro(
            "m1", "Ver película",
            listOf(MacroStep.Press("tv1", "b1"), MacroStep.Wait(1500), MacroStep.Press("tv1", "b4")),
            favorite = true,
        )
        return AppData(listOf(tv, stb), listOf(macro), AppSettings(false, 150, ThemeMode.DYNAMIC, 700))
    }

    @Test
    fun backupRoundTrip() {
        val data = sampleData()
        for (pretty in listOf(true, false)) {
            val back = BackupCodec.decode(BackupCodec.encode(data, pretty))
            assertEquals(data, back)
        }
    }

    @Test
    fun backupHasFormatAndVersion() {
        val m = Json.parse(BackupCodec.encode(sampleData())) as Map<*, *>
        assertEquals("irremote-backup", m["format"])
        assertEquals(1L, m["version"])
    }

    @Test
    fun decodeToleratesMissingOptionalFields() {
        val d = BackupCodec.decode("""{"version":1,"devices":[{"id":"x","name":"N","type":"weird","buttons":[]}]}""")
        assertEquals(DeviceType.CUSTOM, d.devices[0].type)
        assertEquals("", d.devices[0].room)
        assertEquals(AppSettings(), d.settings)
        assertEquals(emptyList(), d.macros)
        assertEquals(AppData(), BackupCodec.decode("{}"))
    }

    @Test
    fun decodeSanitizesSettings() {
        val d = BackupCodec.decode("""{"settings":{"repeatIntervalMs":1,"defaultMacroDelayMs":99999999}}""")
        assertEquals(AppSettings.MIN_REPEAT_MS, d.settings.repeatIntervalMs)
        assertEquals(Macro.MAX_WAIT_MS, d.settings.defaultMacroDelayMs)
    }

    @Test
    fun decodeRejectsBadInput() {
        assertFailsWith<BackupCodec.BackupException> { BackupCodec.decode("not json") }
        assertFailsWith<BackupCodec.BackupException> { BackupCodec.decode("[1,2]") }
        assertFailsWith<BackupCodec.BackupException> { BackupCodec.decode("""{"version":99}""") }
        assertFailsWith<BackupCodec.BackupException> { BackupCodec.decode("""{"format":"other"}""") }
        assertFailsWith<BackupCodec.BackupException> {
            BackupCodec.decode("""{"devices":[{"id":"a","name":"b","buttons":[{"id":"1","action":{"kind":"protocol","protocol":"zzz","address":1,"command":1}}]}]}""")
        }
        assertFailsWith<BackupCodec.BackupException> {
            BackupCodec.decode("""{"devices":[{"id":"a","name":"b","buttons":[{"id":"1","action":{"kind":"magic"}}]}]}""")
        }
        assertFailsWith<BackupCodec.BackupException> { BackupCodec.decode("""{"macros":[{"id":"m","name":"n","steps":[{"type":"jump"}]}]}""") }
        assertFailsWith<BackupCodec.BackupException> { BackupCodec.decode("""{"devices":[{"name":"b"}]}""") }
    }

    @Test
    fun jsonParserAndWriter() {
        val v = Json.parse("""{"a":[1,2.5,-3.5e0,true,false,null,"x\né\\"],"b":{}}""") as Map<*, *>
        val a = v["a"] as List<*>
        assertEquals(1L, a[0])
        assertEquals(2.5, a[1])
        assertEquals(-3.5, a[2])
        assertEquals(true, a[3])
        assertNull(a[5])
        assertEquals("x\né\\", a[6])
        assertEquals(v, Json.parse(Json.write(v)))
        assertEquals("""{"k":"a\"b\u0001"}""", Json.write(mapOf("k" to "a\"b\u0001")))
        assertFailsWith<Json.JsonException> { Json.parse("{") }
        assertFailsWith<Json.JsonException> { Json.parse("[1,]") }
        assertFailsWith<Json.JsonException> { Json.parse("{} x") }
        assertFailsWith<Json.JsonException> { Json.parse("\"abc") }
        assertFailsWith<Json.JsonException> { Json.parse("-") }
        assertFailsWith<Json.JsonException> { Json.parse("[".repeat(500)) }
    }

    @Test
    fun actionValidation() {
        assertNull(ButtonAction.Protocol(IrProtocol.NEC, 4, 8).validate())
        assertNotNull(ButtonAction.Protocol(IrProtocol.NEC, 400, 8).validate())
        assertNull(ButtonAction.ProntoHex("0000 006D 0001 0000 0010 0020").validate())
        assertNotNull(ButtonAction.ProntoHex("zzz").validate())
        assertNull(ButtonAction.Raw(38_000, intArrayOf(500, 500)).validate())
        assertNotNull(ButtonAction.Raw(38_000, intArrayOf(500, 0)).validate())
        assertNotNull(ButtonAction.Raw(5, intArrayOf(500, 500)).validate())
    }

    @Test
    fun macroValidationAndPlanning() {
        val data = sampleData()
        val m = data.macros[0]
        assertEquals(emptyList(), m.validate(data.devices))
        assertEquals(1500L, m.totalDelayMs())
        val plan = MacroPlanner.plan(m, data.devices)
        assertEquals(3, plan.steps.size)
        assertEquals(0, plan.skipped)
        assertTrue(plan.steps[1] is PlannedStep.Delay)
        assertEquals("b1", (plan.steps[0] as PlannedStep.Send).button.id)

        val broken = Macro("x", "x", listOf(MacroStep.Press("nope", "b1"), MacroStep.Press("tv1", "zz"), MacroStep.Wait(-5), MacroStep.Wait(999_999)))
        assertEquals(4, broken.validate(data.devices).size)
        assertEquals(listOf("macro has no steps"), Macro("e", "e", emptyList()).validate(data.devices))
        val p2 = MacroPlanner.plan(broken, data.devices)
        assertEquals(2, p2.skipped)
        assertEquals(listOf(0, Macro.MAX_WAIT_MS), p2.steps.map { (it as PlannedStep.Delay).millis })
    }

    @Test
    fun deviceLookups() {
        val d = sampleData().devices[0]
        assertNotNull(d.buttonForKey(StdKey.POWER))
        assertNull(d.buttonForKey(StdKey.MUTE))
        assertEquals(2, d.customButtons.size)
        assertEquals("b2", d.button("b2")?.id)
    }

    @Test
    fun stdKeyAndTypeIdsStable() {
        val ids = StdKey.values().map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (k in StdKey.values()) assertEquals(k, StdKey.fromId(k.id))
        assertNull(StdKey.fromId("nonexistent"))
        assertNull(StdKey.fromId(null))
        assertEquals(10, StdKey.digits.size)
        assertEquals(DeviceType.AC, DeviceType.fromId("ac"))
        assertTrue(DeviceType.AC.experimental)
        assertEquals(DeviceType.CUSTOM, DeviceType.fromId(null))
        assertEquals(ThemeMode.DARK, ThemeMode.fromId("dark"))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromId("???"))
    }

    @Test
    fun deviceFromProfileSurvivesBackup() {
        val profile = BrandDatabase.profileById("lg_tv_nec_04")!!
        val dev = Device("d", "LG", "Sala", DeviceType.TV, "LG", profile.toButtons())
        val back = BackupCodec.decode(BackupCodec.encode(AppData(listOf(dev))))
        assertEquals(dev, back.devices[0])
    }
}
