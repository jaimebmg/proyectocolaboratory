package app.irremote.core

import app.irremote.core.codes.BrandDatabase
import app.irremote.core.explore.CodeKind
import app.irremote.core.explore.CodeListFormatter
import app.irremote.core.explore.CodeRows
import app.irremote.core.explore.CodeSource
import app.irremote.core.explore.CodeTuner
import app.irremote.core.explore.CommandExplorer
import app.irremote.core.explore.AssignTarget
import app.irremote.core.explore.ReactionCandidates
import app.irremote.core.explore.SendHistory
import app.irremote.core.explore.SweepSpec
import app.irremote.core.explore.TuneSession
import app.irremote.core.ir.IrProtocol
import app.irremote.core.model.AppData
import app.irremote.core.model.AppSettings
import app.irremote.core.model.BackupCodec
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.ButtonOrigin
import app.irremote.core.model.Device
import app.irremote.core.model.DeviceType
import app.irremote.core.model.RemoteButton
import app.irremote.core.model.StdKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CodeTuningTest {
    private fun nec(c: Int, a: Int = 0xB3) = ButtonAction.Protocol(IrProtocol.NEC, a, c)
    private fun hist(vararg cmds: Int): SendHistory {
        var h = SendHistory()
        cmds.forEachIndexed { i, c -> h = h.add(nec(c), 1000L * i) }
        return h
    }

    // ---- candidates ----

    @Test
    fun candidatesAreNewestFirstWithAges() {
        val c = ReactionCandidates.build(hist(10, 11, 12, 13), nowMs = 3500)
        assertEquals(listOf(13, 12, 11, 10), c.map { it.action.command })
        assertEquals(listOf(0, 1, 2, 3), c.map { it.stepsBack })
        assertEquals(listOf(500L, 1500L, 2500L, 3500L), c.map { it.ageMs })
    }

    @Test
    fun candidatesStopAtZeroAndShortHistory() {
        val c = ReactionCandidates.build(hist(0, 1), nowMs = 2000)
        assertEquals(listOf(1, 0), c.map { it.action.command }) // nothing below 0 is invented
        assertEquals(1, ReactionCandidates.build(hist(0), 5).size)
    }

    @Test
    fun candidatesAtProtocolMaximumAndCountLimit() {
        val c = ReactionCandidates.build(hist(250, 251, 252, 253, 254, 255), 9000, count = 3)
        assertEquals(listOf(255, 254, 253), c.map { it.action.command })
    }

    @Test
    fun candidatesSkipDuplicatesAndUseFallbackWhenEmpty() {
        val c = ReactionCandidates.build(hist(5, 6, 6, 6, 7, 7), 9000)
        assertEquals(listOf(7, 6, 5), c.map { it.action.command })
        assertEquals(listOf(0, 1, 2), c.map { it.stepsBack })
        val f = ReactionCandidates.build(SendHistory(), 0, fallback = nec(9))
        assertEquals(listOf(9), f.map { it.action.command })
        assertTrue(ReactionCandidates.build(SendHistory(), 0).isEmpty())
        assertEquals(0L, ReactionCandidates.build(hist(1), nowMs = -50).single().ageMs)
    }

    @Test
    fun historyKeepsOnlyCapacity() {
        val h = hist(*IntArray(20) { it })
        assertEquals(SendHistory.DEFAULT_CAPACITY, h.entries.size)
        assertEquals(19, h.entries.last().action.command)
        assertEquals(12, h.entries.first().action.command)
    }

    @Test
    fun defaultIndexFollowsLatencyAndIsClamped() {
        val c = ReactionCandidates.build(hist(1, 2, 3), 0)
        assertEquals(0, ReactionCandidates.defaultIndex(c, 0))
        assertEquals(1, ReactionCandidates.defaultIndex(c, 1))
        assertEquals(2, ReactionCandidates.defaultIndex(c, 3))
        assertEquals(0, ReactionCandidates.defaultIndex(emptyList(), 2))
        assertEquals(0, ReactionCandidates.defaultIndex(c, -4))
    }

    // ---- tuning ----

    @Test
    fun adjustSaturatesAtLimits() {
        assertEquals(nec(0x1D), CodeTuner.adjustCommand(nec(0x1C), 1))
        assertEquals(nec(0x12), CodeTuner.adjustCommand(nec(0x1C), -10))
        assertEquals(nec(0), CodeTuner.adjustCommand(nec(3), -10))
        assertEquals(nec(255), CodeTuner.adjustCommand(nec(250), 10))
        assertEquals(nec(255), CodeTuner.adjustCommand(nec(255), 1))
        assertEquals(nec(0), CodeTuner.adjustCommand(nec(0), -1))
        val sony = ButtonAction.Protocol(IrProtocol.SONY12, 1, 126)
        assertEquals(127, CodeTuner.adjustCommand(sony, 10).command) // 7 bits
        assertEquals(255, CodeTuner.maxCommand(IrProtocol.NEC))
        assertEquals(127, CodeTuner.maxCommand(IrProtocol.SONY12))
        assertEquals(0xB4, CodeTuner.adjustAddress(nec(1), 1).address)
        assertEquals(255, CodeTuner.adjustAddress(nec(1, 255), 1).address)
        assertEquals(0xB3, CodeTuner.adjustCommand(nec(1), 1).address) // address untouched
    }

    @Test
    fun directEditIsRangeChecked() {
        assertEquals(nec(255), CodeTuner.withCommand(nec(1), 255))
        assertNull(CodeTuner.withCommand(nec(1), 256))
        assertNull(CodeTuner.withCommand(nec(1), -1))
        assertNull(CodeTuner.withAddress(nec(1), 256))
        assertEquals(nec(1, 0), CodeTuner.withAddress(nec(1), 0))
        assertNull(CodeTuner.withCommand(ButtonAction.Protocol(IrProtocol.SONY12, 1, 1), 128))
    }

    private fun device() = Device(
        "d", "STB ETB", "Sala", DeviceType.STB, "Huawei EC2108V5 (ETB)",
        listOf(
            RemoteButton("b1", StdKey.POWER, "Power", nec(0x1C)),
            RemoteButton("b2", StdKey.OK, "OK", nec(0x20), origin = ButtonOrigin.EXPLORER),
            RemoteButton("b3", null, "Mi tecla", nec(0x30)),
        ),
    )

    @Test
    fun mergeChangesOnlyTheTargetButton() {
        val d = device()
        val out = CodeTuner.replaceAction(d, "b2", nec(0x21), ButtonOrigin.EDITED)
        assertEquals(d.buttons[0], out.buttons[0])
        assertEquals(d.buttons[2], out.buttons[2])
        val b = out.buttons[1]
        assertEquals(RemoteButton("b2", StdKey.OK, "OK", nec(0x21), origin = ButtonOrigin.EDITED), b)
        assertSame(d, CodeTuner.replaceAction(d, "nope", nec(1), ButtonOrigin.EDITED))
    }

    @Test
    fun undoRestoresFirstStateOfTheSession() {
        var d = device()
        var s = TuneSession()
        val orig = d.button("b2")!!
        // three nudges; only the first state is remembered
        repeat(3) {
            val cur = d.button("b2")!!
            s = s.remember(cur.id, cur.action, cur.origin)
            d = CodeTuner.replaceAction(d, "b2", CodeTuner.adjustCommand(cur.action as ButtonAction.Protocol, 1), ButtonOrigin.EDITED)
        }
        assertEquals(nec(0x23), d.button("b2")!!.action)
        assertTrue(s.isChanged("b2", d.button("b2")!!.action))
        val snap = s.original("b2")!!
        d = CodeTuner.replaceAction(d, "b2", snap.action, snap.origin)
        assertEquals(orig, d.button("b2"))
        assertFalse(s.isChanged("b2", d.button("b2")!!.action))
        assertFalse(s.isChanged("b1", d.button("b1")!!.action))
    }

    // ---- rows, filter, export ----

    @Test
    fun rowsCarryOriginAndKind() {
        val prof = BrandDatabase.entry("Huawei EC2108V5 (ETB)", DeviceType.STB)!!.profiles.single()
        val key = StdKey.MUTE
        val d = Device(
            "d", "STB", "", DeviceType.STB, "Huawei EC2108V5 (ETB)",
            listOf(
                RemoteButton("m", key, "Mute", prof.actionFor(key)!!),
                RemoteButton("p", null, "Pro", ButtonAction.ProntoHex("0000 0001")),
                RemoteButton("r", null, "Raw", ButtonAction.Raw(38000, intArrayOf(500, 500))),
                RemoteButton("x", StdKey.OK, "OK", nec(1), origin = ButtonOrigin.EDITED),
            ),
        )
        val rows = CodeRows.build(d)
        assertEquals(CodeSource.PROFILE, rows[0].source)
        assertEquals(prof.keyConfidence(key), rows[0].confidence)
        assertEquals(listOf(CodeKind.PROTOCOL, CodeKind.PRONTO, CodeKind.RAW, CodeKind.PROTOCOL), rows.map { it.kind })
        assertEquals(CodeSource.UNKNOWN, rows[1].source)
        assertEquals(CodeSource.EDITED, rows[3].source)
        assertEquals(CodeSource.EXPLORER, CodeRows.build(device())[1].source)
    }

    @Test
    fun filterMatchesLabelKeyAndNumbers() {
        val rows = CodeRows.build(device())
        assertEquals(3, CodeRows.filter(rows, "  ").size)
        assertEquals(listOf("b3"), CodeRows.filter(rows, "MI TEC").map { it.buttonId })
        assertEquals(listOf("b1"), CodeRows.filter(rows, "0x1c").map { it.buttonId })
        assertEquals(listOf("b1"), CodeRows.filter(rows, "28").map { it.buttonId })
        assertEquals(listOf("b2"), CodeRows.filter(rows, "ok").map { it.buttonId })
        assertTrue(CodeRows.filter(rows, "zzz").isEmpty())
    }

    @Test
    fun exportTextGolden() {
        val d = Device(
            "d", "Deco ETB", "Sala", DeviceType.STB, "Acme",
            listOf(
                RemoteButton("a", StdKey.POWER, "Power", nec(0x1C)),
                RemoteButton("b", StdKey.MUTE, "Mute", nec(0x88), origin = ButtonOrigin.EXPLORER),
                RemoteButton("c", null, "Mi \"tecla\"", ButtonAction.Protocol(IrProtocol.SONY12, 1, 21), origin = ButtonOrigin.EDITED),
                RemoteButton("d", null, "Pro", ButtonAction.ProntoHex("0000 0001")),
                RemoteButton("e", null, "Cru", ButtonAction.Raw(38000, intArrayOf(500, 500))),
            ),
        )
        val expected = """
            IR Remote Universal - assigned codes
            Device: Deco ETB (type stb, brand Acme)
            Buttons: 5
            power "Power": NEC addr=0xB3 (179) cmd=0x1C (28) [unknown]
            mute "Mute": NEC addr=0xB3 (179) cmd=0x88 (136) [explorer]
            custom "Mi 'tecla'": Sony SIRC 12 bits addr=0x01 (1) cmd=0x15 (21) [edited]
            custom "Pro": Pronto [unknown]
            custom "Cru": Raw [unknown]
        """.trimIndent() + "\n"
        assertEquals(expected, CodeListFormatter.format(d))
    }

    // ---- explorer / backup ----

    @Test
    fun explorerAssignMarksOriginAndKeepsOthers() {
        val d = device()
        val r = CommandExplorer.assign(d, AssignTarget.Std(StdKey.POWER), nec(0x1D))
        assertEquals(ButtonOrigin.EXPLORER, r.button.origin)
        assertEquals(d.buttons[1], r.device.buttons[1])
        val n = CommandExplorer.assign(d, AssignTarget.Std(StdKey.MUTE), nec(0x88))
        assertEquals(ButtonOrigin.EXPLORER, n.button.origin)
    }

    @Test
    fun defaultIntervalIsSlowButInRange() {
        assertEquals(1500, SweepSpec.DEFAULT_INTERVAL_MS)
        assertEquals(400, SweepSpec.clampInterval(10))
        assertEquals(3000, SweepSpec.clampInterval(99999))
    }

    @Test
    fun backupRoundTripKeepsOriginAndReactionSteps() {
        val data = AppData(listOf(device()), emptyList(), AppSettings(explorerReactionSteps = 2))
        val text = BackupCodec.encode(data)
        val back = BackupCodec.decode(text)
        assertEquals(data.devices, back.devices)
        assertEquals(2, back.settings.explorerReactionSteps)
        assertEquals(ButtonOrigin.EXPLORER, back.devices[0].button("b2")!!.origin)
    }

    @Test
    fun oldBackupsWithoutNewFieldsStillLoad() {
        val old = """{"format":"irremote-backup","version":1,"settings":{"haptics":true,"repeatIntervalMs":110,"theme":"system","defaultMacroDelayMs":500},
            "devices":[{"id":"d","name":"n","room":"","type":"tv","brand":"","favorite":false,"buttons":[
            {"id":"b","key":"power","label":"Power","repeatable":false,"action":{"kind":"protocol","protocol":"nec","address":1,"command":2,"extra":0}}]}],"macros":[]}"""
        val data = BackupCodec.decode(old)
        assertEquals(AppSettings.DEFAULT_REACTION_STEPS, data.settings.explorerReactionSteps)
        assertEquals(ButtonOrigin.UNKNOWN, data.devices[0].buttons[0].origin)
        // unmarked buttons are written without an "origin" key
        assertFalse(BackupCodec.encode(data).contains("origin"))
    }

    @Test
    fun reactionStepsAreSanitized() {
        assertEquals(3, AppSettings(explorerReactionSteps = 9).sanitized().explorerReactionSteps)
        assertEquals(0, AppSettings(explorerReactionSteps = -1).sanitized().explorerReactionSteps)
    }
}
