package app.irremote.core

import app.irremote.core.codes.BrandDatabase
import app.irremote.core.explore.AssignTarget
import app.irremote.core.explore.CommandExplorer
import app.irremote.core.explore.SweepMode
import app.irremote.core.explore.SweepSpec
import app.irremote.core.explore.SweepState
import app.irremote.core.ir.IrProtocol
import app.irremote.core.model.AppData
import app.irremote.core.model.BackupCodec
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.Device
import app.irremote.core.model.DeviceType
import app.irremote.core.model.RemoteButton
import app.irremote.core.model.StdKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommandExplorerTest {
    private val nec = SweepSpec(IrProtocol.NEC, fixed = 0xB3)

    private fun device(vararg b: RemoteButton) = Device("d1", "STB", "Sala", DeviceType.STB, "X", b.toList())
    private fun act(c: Int, a: Int = 0xB3, p: IrProtocol = IrProtocol.NEC) = ButtonAction.Protocol(p, a, c)

    @Test
    fun sweepWalksWholeRangeAndClampsAtEnds() {
        var s = SweepState.start(nec)
        assertEquals(1, s.position); assertEquals(256, s.total)
        assertFalse(s.hasPrevious); assertEquals(s, s.previous())
        var steps = 0
        while (s.hasNext) { s = s.next(); steps++ }
        assertEquals(255, steps); assertEquals(256, s.position); assertEquals(1f, s.fraction)
        assertEquals(s, s.next())
        assertEquals(act(255), s.action)
        assertEquals(act(0), s.jumpTo(-5).action)
        assertEquals(act(255), s.jumpTo(9999).action)
        assertEquals(act(0x40), s.jumpTo(0x40).action)
        assertEquals(0x40, s.jumpTo(0x40).next().previous().value)
    }

    @Test
    fun customRangeAndPosition() {
        val s = SweepState.start(nec.copy(from = 0x10, to = 0x13))
        assertEquals(4, s.total)
        assertEquals(act(0x10), s.action)
        assertEquals(act(0x11), s.next().action)
        assertEquals(act(0x13), s.jumpTo(200).action)
        assertEquals(4, s.jumpTo(200).position)
    }

    @Test
    fun invalidRangesAreRejected() {
        assertNull(nec.validate())
        assertNotNull(nec.copy(from = 10, to = 5).validate())
        assertNotNull(nec.copy(from = -1).validate())
        assertNotNull(nec.copy(to = 256).validate())
        assertNotNull(nec.copy(fixed = 256).validate())
        assertNotNull(nec.copy(fixed = -1).validate())
        assertNotNull(nec.copy(intervalMs = 399).validate())
        assertNotNull(nec.copy(intervalMs = 3001).validate())
        assertNull(nec.copy(intervalMs = 400).validate())
        assertNull(nec.copy(intervalMs = 3000).validate())
        assertNotNull(nec.copy(protocol = IrProtocol.PANASONIC).validate())
        assertFailsWith<IllegalArgumentException> { SweepState(nec, 300) }
        assertFailsWith<IllegalArgumentException> { SweepState(nec.copy(from = 5, to = 1), 3) }
        assertFailsWith<IllegalArgumentException> { nec.actionAt(256) }
        assertEquals(400, SweepSpec.clampInterval(1)); assertEquals(3000, SweepSpec.clampInterval(99999))
    }

    @Test
    fun protocolsWithDifferentBitCounts() {
        // RC5: 6-bit command, 5-bit address.
        val rc5 = CommandExplorer.withProtocol(nec, IrProtocol.RC5)
        assertEquals(63, rc5.to); assertEquals(31, rc5.fixed); assertNull(rc5.validate())
        assertNotNull(rc5.copy(to = 64).validate())
        val s = SweepState.start(rc5).jumpTo(63)
        assertEquals(64, s.total)
        assertEquals(ButtonAction.Protocol(IrProtocol.RC5, 31, 63), s.action)
        assertNull(s.action.validate())
        // Sony12: 7-bit command / 5-bit address; NEC_EXT: 16-bit address kept.
        assertEquals(127, CommandExplorer.withProtocol(nec, IrProtocol.SONY12).to)
        assertEquals(0xB3, CommandExplorer.withProtocol(nec, IrProtocol.NEC_EXT).fixed)
        assertEquals(65535, CommandExplorer.withProtocol(nec, IrProtocol.NEC_EXT).maxFixed)
        // Every supported protocol: all values of the default sweep encode.
        for (p in app.irremote.core.explore.ExplorerProtocols.supported) {
            val spec = CommandExplorer.withProtocol(SweepSpec(p, fixed = 1), p)
            assertNull(spec.validate(), p.id)
            var st = SweepState.start(spec)
            while (true) { assertNull(st.action.validate(), "${p.id} ${st.value}"); if (!st.hasNext) break; st = st.next() }
            val addr = spec.copy(mode = SweepMode.ADDRESSES, from = 0, to = 0)
            assertNull(addr.validate(), p.id)
        }
    }

    @Test
    fun addressSweepKeepsCommandFixed() {
        val spec = SweepSpec(IrProtocol.NEC, SweepMode.ADDRESSES, fixed = 0x88, from = 0, to = 255)
        val s = SweepState.start(spec).jumpTo(0xB3)
        assertEquals(act(0x88, 0xB3), s.action)
        val rc5 = CommandExplorer.withProtocol(spec, IrProtocol.RC5)
        assertEquals(31, rc5.to)
        assertEquals(63, rc5.maxFixed)
    }

    @Test
    fun assignStdKeyAddsThenReplacesKeepingIdAndLabel() {
        val d0 = device()
        val r1 = CommandExplorer.assign(d0, AssignTarget.Std(StdKey.POWER), act(0x40), newId = { "n1" })
        assertFalse(r1.replaced)
        assertEquals("n1", r1.button.id); assertEquals(StdKey.POWER, r1.button.key)
        assertEquals(1, r1.device.buttons.size)
        // Replace with a different code on a button that was renamed by the user.
        val renamed = r1.device.copy(buttons = r1.device.buttons.map { it.copy(label = "Encender TV") })
        val r2 = CommandExplorer.assign(renamed, AssignTarget.Std(StdKey.POWER), act(0x41), newId = { "other" })
        assertTrue(r2.replaced)
        assertEquals(1, r2.device.buttons.size)
        assertEquals("n1", r2.device.buttons[0].id); assertEquals("Encender TV", r2.device.buttons[0].label)
        assertEquals(act(0x41), r2.device.buttons[0].action)
    }

    @Test
    fun assignCustomByLabelWithoutDuplicates() {
        val d = device(RemoteButton("m", StdKey.MUTE, "Mute", act(0x88)))
        val a = CommandExplorer.assign(d, AssignTarget.Custom("  Guía  "), act(5), newId = { "c1" })
        assertEquals("Guía", a.button.label); assertNull(a.button.key)
        val b = CommandExplorer.assign(a.device, AssignTarget.Custom("guía"), act(6), newId = { "c2" })
        assertTrue(b.replaced)
        assertEquals(2, b.device.buttons.size)
        assertEquals("c1", b.device.customButtons.single().id)
        assertEquals(act(6), b.device.customButtons.single().action)
        // Another label adds a second custom button; the MUTE key button is untouched.
        val c = CommandExplorer.assign(b.device, AssignTarget.Custom("Otra"), act(7), newId = { "c3" })
        assertEquals(3, c.device.buttons.size)
        assertEquals(act(0x88), c.device.buttonForKey(StdKey.MUTE)!!.action)
        assertFailsWith<IllegalArgumentException> { CommandExplorer.assign(d, AssignTarget.Custom("  "), act(1)) }
        assertFailsWith<IllegalArgumentException> { CommandExplorer.assign(d, AssignTarget.Std(StdKey.OK), act(999)) }
    }

    @Test
    fun repeatedAssignmentsInOneSessionNeverDuplicateKeys() {
        var d = device()
        val keys = listOf(StdKey.POWER, StdKey.MENU, StdKey.POWER, StdKey.GUIDE, StdKey.MENU, StdKey.POWER)
        for ((i, k) in keys.withIndex()) d = CommandExplorer.assign(d, AssignTarget.Std(k), act(i)).device
        assertEquals(3, d.buttons.size)
        assertEquals(d.buttons.mapNotNull { it.key }.toSet().size, d.buttons.size)
        assertEquals(act(5), d.buttonForKey(StdKey.POWER)!!.action)
        assertEquals(act(4), d.buttonForKey(StdKey.MENU)!!.action)
    }

    @Test
    fun keysFilteredByDeviceType() {
        val tv = CommandExplorer.keysFor(DeviceType.TV)
        assertTrue(StdKey.POWER in tv && StdKey.GUIDE in tv && StdKey.TEMP_UP !in tv)
        assertEquals(StdKey.POWER, tv.first())
        assertEquals(tv.size, tv.toSet().size)
        val ac = CommandExplorer.keysFor(DeviceType.AC)
        assertTrue(StdKey.TEMP_UP in ac && StdKey.POWER in ac)
        assertEquals(StdKey.values().size, ac.size)
    }

    @Test
    fun defaultsComeFromDeviceThenProfileThenNec() {
        val own = device(RemoteButton("a", StdKey.OK, "OK", ButtonAction.Protocol(IrProtocol.SAMSUNG32, 7, 1)))
        val s = CommandExplorer.defaultSpec(own)
        assertEquals(IrProtocol.SAMSUNG32, s.protocol); assertEquals(7, s.fixed); assertEquals(255, s.to)
        val p = BrandDatabase.entry("Huawei EC2108V5 (ETB)", DeviceType.STB)!!.profiles.single()
        val fromProfile = Device("x", "STB", "Sala", DeviceType.STB, "Huawei EC2108V5 (ETB)", emptyList())
        assertEquals(IrProtocol.NEC, CommandExplorer.defaultSpec(fromProfile).protocol)
        assertEquals(0, CommandExplorer.defaultSpec(fromProfile).fixed) // empty device: no match, NEC 0
        val prof = fromProfile.copy(buttons = p.toButtons())
        assertEquals(p.address, CommandExplorer.defaultSpec(prof).fixed)
        val rc5 = device(RemoteButton("a", StdKey.OK, "OK", ButtonAction.Protocol(IrProtocol.RC5, 5, 1)))
        val r = CommandExplorer.defaultSpec(rc5)
        assertNull(r.validate()); assertEquals(63, r.to)
    }

    @Test
    fun assignedDeviceSurvivesBackupRoundTrip() {
        var d = Device("d1", "STB", "Sala", DeviceType.STB, "Huawei EC2108V5 (ETB)",
            BrandDatabase.entry("Huawei EC2108V5 (ETB)", DeviceType.STB)!!.profiles.single().toButtons())
        d = CommandExplorer.assign(d, AssignTarget.Std(StdKey.POWER), act(0x0C)).device
        d = CommandExplorer.assign(d, AssignTarget.Custom("Guía ETB"), act(0x2A)).device
        val data = AppData(devices = listOf(d))
        val back = BackupCodec.decode(BackupCodec.encode(data))
        assertEquals(data, back)
        assertEquals(act(0x0C), back.devices[0].buttonForKey(StdKey.POWER)!!.action)
        assertEquals(act(0x2A), back.devices[0].customButtons.single().action)
    }
}
