package app.irremote.core

import app.irremote.core.codes.BrandDatabase
import app.irremote.core.ir.IrEncoder
import app.irremote.core.ir.IrPatterns
import app.irremote.core.ir.IrProtocol
import app.irremote.core.ir.IrSignal
import app.irremote.core.ir.Pronto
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
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** QA stage: property / fuzz tests with fixed seeds (deterministic). */
class QaFuzzTest {

    private fun checkTransmitPattern(label: String, p: IntArray) {
        val t = IrPatterns.forTransmit(p)
        assertTrue(t.size % 2 == 1, "$label: transmit pattern must have odd length, was ${t.size}")
        assertTrue(t.size <= IrPatterns.MAX_ENTRIES, "$label: too long ${t.size}")
        assertNull(IrPatterns.validate(t), "$label: validate failed")
        for (v in t) assertTrue(v > 0, "$label: non positive duration")
        assertTrue(IrPatterns.totalDurationUs(t) <= 1_000_000, "$label: longer than 1 s")
    }

    @Test
    fun everyProtocolFuzz2000Combinations() {
        for (proto in IrProtocol.values()) {
            val rnd = Random(0x1234L + proto.id.hashCode())
            repeat(2000) { i ->
                val addr = rnd.nextLong(1L shl proto.addressBits).toInt()
                val cmd = rnd.nextLong(1L shl proto.commandBits).toInt()
                val extra = if (proto == IrProtocol.PANASONIC) rnd.nextInt(0, 0x10000) else 0
                val toggle = rnd.nextBoolean()
                val label = "${proto.id}#$i a=$addr c=$cmd x=$extra t=$toggle"
                val s = IrEncoder.encode(proto, addr, cmd, extra, toggle)
                assertTrue(s.frequencyHz in 30_000..60_000, "$label: freq ${s.frequencyHz}")
                assertTrue(s.framesPerPress >= 1)
                checkTransmitPattern("$label frame", s.frame)
                checkTransmitPattern("$label repeat", s.repeat)
                checkTransmitPattern("$label tap", s.tapPattern())
                assertTrue(s.frameDurationUs() in 5_000..500_000, "$label: frame duration ${s.frameDurationUs()}")
            }
        }
    }

    @Test
    fun encoderRejectsOutOfRangeWithIllegalArgumentOnly() {
        val rnd = Random(99)
        for (proto in IrProtocol.values()) {
            repeat(300) {
                val a = rnd.nextInt()
                val c = rnd.nextInt()
                val inRange = a >= 0 && a < (1L shl proto.addressBits) && c >= 0 && c < (1L shl proto.commandBits)
                if (!inRange) assertFailsWith<IllegalArgumentException>("${proto.id} $a $c") { IrEncoder.encode(proto, a, c) }
            }
            for (bad in listOf(-1, Int.MIN_VALUE, Int.MAX_VALUE)) {
                assertFailsWith<IllegalArgumentException> { IrEncoder.encode(proto, bad, 0) }
                assertFailsWith<IllegalArgumentException> { IrEncoder.encode(proto, 0, bad) }
            }
        }
    }

    @Test
    fun differentCommandsGiveDifferentFrames() {
        for (proto in IrProtocol.values()) {
            val a = IrEncoder.encode(proto, 1, 1)
            val b = IrEncoder.encode(proto, 1, 2)
            assertTrue(!a.frame.contentEquals(b.frame), proto.id)
        }
    }

    // ---- Pronto -------------------------------------------------------------------------

    @Test
    fun prontoMalformedNeverThrowsUncontrolled() {
        val inputs = listOf(
            "", "   ", "\n", ",;", "zzzz", "0000", "0000 006D", "0000 006D 0000 0000", "0000 006D 0001 0000",
            "0000 006D 0001 0000 0010", "0000 006D 0001 0000 0010 0020 0030", "0100 006D 0001 0000 0010 0020",
            "FFFF FFFF FFFF FFFF", "0000 FFFF FFFF FFFF", "0000 0000 0001 0000 0010 0020", "0000 0001 0001 0000 0010 0020",
            "0000 006D 0001 0000 0000 0000", "0000 006D 0000 0000", "0000 006D 7FFF 7FFF 0010 0020",
            "0000 006D 0001 0000 00000010 0020", "0x0000 0x006D 0x0001 0x0000 0x10 0x20", "-1 -2 -3 -4",
            "0000 006D 0001 0000 +010 0020", "0000 006D 0001 0000 00G0 0020", "99999999999999999999 1 2 3",
            "0000 006D 0001 0000 0010 0020".repeat(1), "\u0000\u0001", "😀 😀 😀 😀",
            "0000 006D 0800 0000 " + "0010 ".repeat(100),
        )
        for (s in inputs) {
            try {
                Pronto.parse(s)
            } catch (e: IllegalArgumentException) {
                // controlled
            }
            Pronto.isValid(s) // must not throw
        }
    }

    @Test
    fun prontoRandomGarbageFuzz() {
        val rnd = Random(4242)
        val alphabet = "0123456789ABCDEFabcdefxX -,;\n\tzZ+"
        repeat(3000) {
            val len = rnd.nextInt(0, 80)
            val s = String(CharArray(len) { alphabet[rnd.nextInt(alphabet.length)] })
            try {
                Pronto.parse(s)
            } catch (e: IllegalArgumentException) {
                // controlled
            }
        }
    }

    @Test
    fun prontoStructuredFuzzEitherParsesOrControlledError() {
        val rnd = Random(777)
        repeat(3000) {
            val once = rnd.nextInt(0, 6)
            val rep = rnd.nextInt(0, 6)
            val words = ArrayList<Int>()
            words.add(if (rnd.nextInt(10) == 0) 0x0100 else 0)
            words.add(if (rnd.nextInt(5) == 0) rnd.nextInt(0, 0x10000) else rnd.nextInt(0x40, 0x80))
            words.add(once); words.add(rep)
            val n = 2 * (once + rep) + if (rnd.nextInt(8) == 0) rnd.nextInt(-2, 3) else 0
            repeat(maxOf(n, 0)) { words.add(rnd.nextInt(0, 0x400)) }
            val text = words.joinToString(" ") { "%04X".format(it) }
            try {
                val sig = Pronto.parse(text)
                checkTransmitPattern("pronto", sig.frame)
            } catch (e: IllegalArgumentException) {
                // controlled
            }
        }
    }

    @Test
    fun prontoRoundTripFuzz() {
        val rnd = Random(31337)
        repeat(500) {
            val size = rnd.nextInt(1, 40) * 2
            val pat = IntArray(size) { rnd.nextInt(200, 20_000) }
            val hz = rnd.nextInt(30_000, 60_001)
            val sig = Pronto.parse(Pronto.toPronto(hz, pat))
            assertEquals(size, sig.frame.size)
            assertTrue(kotlin.math.abs(sig.frequencyHz - hz) * 100.0 / hz < 3.0)
            for (i in pat.indices) {
                assertTrue(kotlin.math.abs(sig.frame[i] - pat[i]) <= 30 + pat[i] / 40, "entry $i ${sig.frame[i]} vs ${pat[i]}")
            }
        }
    }

    // ---- Raw ----------------------------------------------------------------------------

    @Test
    fun rawActionFuzzNoUncontrolledExceptions() {
        val rnd = Random(55)
        repeat(1000) {
            val n = rnd.nextInt(0, 30)
            val pat = IntArray(n) { rnd.nextInt(-100, 2_000_000) }
            val freq = rnd.nextInt(-5, 600_000)
            ButtonAction.Raw(freq, pat).validate() // never throws
        }
        for (text in listOf("", "1 2 3", "99999999999 1", "-5 3", "1,2;3\n4", "+1 +2", "1e3", "0x10")) {
            try { IrPatterns.parseRaw(text) } catch (e: IllegalArgumentException) { /* ok */ }
        }
    }

    // ---- Backup -------------------------------------------------------------------------

    private fun extremeData(): AppData {
        val long = "x".repeat(100_000)
        val tv = Device(
            "a/b", "", "", DeviceType.TV, "",
            buttons = listOf(
                RemoteButton("x/y?z", StdKey.POWER, "", ButtonAction.Protocol(IrProtocol.NEC, 4, 8)),
                RemoteButton("new", null, "😀 emoji ‮رمز\u0000\u001F \"q\" \\ \n\t", ButtonAction.ProntoHex("0000 006D 0001 0000 0010 0020")),
                RemoteButton("", null, long, ButtonAction.Raw(38_000, intArrayOf(9000, 4500, 560))),
            ),
        )
        val tv2 = Device("a/b", "dup", "日本語", DeviceType.AUDIO, "ñandú", favorite = true)
        val macro = Macro(
            "new", long,
            listOf(MacroStep.Press("a/b", "x/y?z"), MacroStep.Wait(60_000), MacroStep.Press("a/b", "new"), MacroStep.Press("a/b", "")),
        )
        return AppData(listOf(tv, tv2), listOf(macro, Macro("m", "", emptyList())), AppSettings())
    }

    @Test
    fun extremeBackupRoundTripAndIdSanitizing() {
        val data = extremeData()
        val back = BackupCodec.decode(BackupCodec.encode(data, pretty = false))
        // texts survive exactly (unicode, control chars, empty, 100k chars)
        assertEquals(data.devices[0].buttons[1].label, back.devices[0].buttons[1].label)
        assertEquals(100_000, back.devices[0].buttons[2].label.length)
        assertEquals("日本語", back.devices[1].room)
        assertEquals("", back.devices[0].name)
        // ids are safe for navigation routes, unique, never "new" or empty
        val safe = Regex("[A-Za-z0-9_.-]{1,64}")
        assertEquals(back.devices.map { it.id }.toSet().size, back.devices.size)
        for (d in back.devices) {
            assertTrue(safe.matches(d.id), "device id ${d.id}")
            assertEquals(d.buttons.map { it.id }.toSet().size, d.buttons.size)
            for (b in d.buttons) assertTrue(safe.matches(b.id) && b.id != "new", "button id ${b.id}")
        }
        for (m in back.macros) assertTrue(safe.matches(m.id) && m.id != "new", "macro id ${m.id}")
        // macro references were remapped consistently: the macro still resolves
        val plan = MacroPlanner.plan(back.macros[0], back.devices)
        assertEquals(0, plan.skipped)
        assertEquals(4, plan.steps.size)
        assertTrue(back.macros[0].validate(back.devices).isEmpty())
        // idempotent: re-importing the sanitized backup changes nothing
        assertEquals(back, BackupCodec.decode(BackupCodec.encode(back)))
    }

    @Test
    fun normalUuidIdsAreUntouched() {
        val d = Device("123e4567-e89b-12d3-a456-426614174000", "n", "r", DeviceType.TV)
        val data = AppData(listOf(d))
        assertEquals(data, BackupCodec.decode(BackupCodec.encode(data)))
    }

    @Test
    fun truncatedAndMutatedBackupsFailInControlledWay() {
        val text = BackupCodec.encode(extremeData().copy(devices = extremeData().devices.map { it.copy(buttons = it.buttons.take(2)) }, macros = emptyList()), pretty = false)
        // every prefix
        for (n in 0 until text.length step 7) {
            try { BackupCodec.decode(text.substring(0, n)) } catch (e: BackupCodec.BackupException) { /* ok */ }
        }
        val rnd = Random(2024)
        repeat(1500) {
            val sb = StringBuilder(text)
            repeat(rnd.nextInt(1, 4)) {
                val pos = rnd.nextInt(sb.length)
                when (rnd.nextInt(3)) {
                    0 -> sb.setCharAt(pos, "{}[]\",:0-9tfn\\ ".random(rnd))
                    1 -> sb.deleteCharAt(pos)
                    else -> sb.insert(pos, "\u0000\"\\{[".random(rnd))
                }
            }
            try {
                val d = BackupCodec.decode(sb.toString())
                for (dev in d.devices) for (b in dev.buttons) b.action.validate() // never throws
            } catch (e: BackupCodec.BackupException) { /* controlled */ }
        }
    }

    @Test
    fun garbageBackupFilesAreRejectedCleanly() {
        val bad = listOf(
            "", " ", "null", "[]", "42", "\"str\"", "{", "}", "{\"devices\":5}", "{\"devices\":[1]}", "{\"devices\":[{}]}",
            "{\"devices\":[{\"id\":1,\"name\":\"n\"}]}", "{\"version\":99}", "{\"format\":\"other\"}",
            "[".repeat(5000), "{\"a\":".repeat(5000), "\u0000\u0000", "﻿{}x", "PK\u0003\u0004binary",
            "{\"devices\":[{\"id\":\"a\",\"name\":\"n\",\"buttons\":[{\"id\":\"b\",\"action\":{\"kind\":\"protocol\",\"protocol\":\"zzz\"}}]}]}",
            "{\"devices\":[{\"id\":\"a\",\"name\":\"n\",\"buttons\":[{\"id\":\"b\",\"action\":{\"kind\":\"raw\",\"frequency\":1,\"pattern\":[\"x\"]}}]}]}",
            "{\"macros\":[{\"id\":\"m\",\"name\":\"n\",\"steps\":[{\"type\":\"jump\"}]}]}",
            "{\"settings\":{\"haptics\":\"yes\"}}",
        )
        for (s in bad) {
            try {
                BackupCodec.decode(s) // a few are legitimately valid/empty
            } catch (e: BackupCodec.BackupException) {
                // controlled
            }
        }
        assertFailsWith<BackupCodec.BackupException> { BackupCodec.decode("{") }
        assertFailsWith<BackupCodec.BackupException> { BackupCodec.decode("[".repeat(5000)) }
        assertFailsWith<BackupCodec.BackupException> { BackupCodec.decode("") }
    }

    @Test
    fun backupWithUtf8BomIsAccepted() {
        assertEquals(AppData(), BackupCodec.decode("\uFEFF{}"))
    }

    @Test
    fun hugeNumbersInBackupDoNotCrash() {
        val d = BackupCodec.decode(
            """{"settings":{"repeatIntervalMs":9223372036854775807,"defaultMacroDelayMs":-9223372036854775808},
               "macros":[{"id":"m","name":"n","steps":[{"type":"wait","millis":9223372036854775807},{"type":"wait","millis":-5}]}]}""",
        )
        for (s in d.macros[0].steps) assertTrue((s as MacroStep.Wait).millis in 0..Macro.MAX_WAIT_MS)
        assertTrue(d.settings.repeatIntervalMs in AppSettings.MIN_REPEAT_MS..AppSettings.MAX_REPEAT_MS)
    }

    @Test
    fun numberBeyondLongRangeRejectsBackupInControlledWay() {
        assertFailsWith<BackupCodec.BackupException> { BackupCodec.decode("""{"settings":{"repeatIntervalMs":99999999999999999999}}""") }
    }

    // ---- Macros -------------------------------------------------------------------------

    @Test
    fun macroPlannerHandlesNegativeHugeAndManySteps() {
        val dev = Device("d", "D", "R", DeviceType.TV, buttons = listOf(RemoteButton("b", StdKey.POWER, "P", ButtonAction.Protocol(IrProtocol.NEC, 1, 1))))
        val steps = ArrayList<MacroStep>()
        steps.add(MacroStep.Wait(-1)); steps.add(MacroStep.Wait(Int.MIN_VALUE)); steps.add(MacroStep.Wait(Int.MAX_VALUE)); steps.add(MacroStep.Wait(Int.MAX_VALUE))
        repeat(10_000) { steps.add(MacroStep.Press("d", "b")); steps.add(MacroStep.Wait(60_000)) }
        steps.add(MacroStep.Press("ghost", "b")); steps.add(MacroStep.Press("d", "ghost"))
        val m = Macro("m", "m", steps)
        val plan = MacroPlanner.plan(m, listOf(dev))
        assertEquals(2, plan.skipped)
        for (s in plan.steps) if (s is PlannedStep.Delay) assertTrue(s.millis in 0..Macro.MAX_WAIT_MS)
        assertTrue(m.totalDelayMs() > Int.MAX_VALUE) // Long arithmetic: no overflow
        assertTrue(m.validate(listOf(dev)).size >= 6)
        assertTrue(Macro("e", "e", emptyList()).validate(listOf(dev)).isNotEmpty())
        assertEquals(0, MacroPlanner.plan(Macro("e", "e", emptyList()), emptyList()).steps.size)
    }

    @Test
    fun macroSelfReferenceIsImpossibleByModel() {
        // Macros can only press device buttons or wait; a macro id used as a device id is just "unknown device".
        val m = Macro("loop", "loop", listOf(MacroStep.Press("loop", "loop")))
        val plan = MacroPlanner.plan(m, emptyList())
        assertEquals(1, plan.skipped)
        assertTrue(plan.steps.isEmpty())
    }

    // ---- BrandDatabase ------------------------------------------------------------------

    @Test
    fun everyBrandProfileGeneratesValidPatternsForAllButtons() {
        val profileIds = HashSet<String>()
        var buttons = 0
        for (entry in BrandDatabase.all) {
            assertTrue(entry.profiles.isNotEmpty(), entry.brand)
            for (p in entry.profiles) {
                assertTrue(profileIds.add(p.id), "duplicate profile id ${p.id}")
                assertTrue(p.commands.isNotEmpty(), p.id)
                assertNotNull(p.testKey, "${p.id} has no test key")
                val btns = p.toButtons()
                assertEquals(p.commands.size, btns.size, p.id)
                assertEquals(btns.map { it.id }.toSet().size, btns.size)
                for (b in btns) {
                    buttons++
                    for (toggle in listOf(false, true)) {
                        val s: IrSignal = b.action.toSignal(toggle)
                        val label = "${p.id}/${b.key}"
                        assertTrue(s.frequencyHz in 30_000..60_000, "$label freq")
                        checkTransmitPattern("$label frame", s.frame)
                        checkTransmitPattern("$label repeat", s.repeat)
                        checkTransmitPattern("$label tap", s.tapPattern())
                    }
                    assertNull(b.action.validate(), "${p.id}/${b.key}")
                }
            }
        }
        assertTrue(buttons > 100, "expected a substantial number of buttons, got $buttons")
    }
}
