package app.irremote.core.ir

/**
 * Encodes (protocol, address, command[, extra]) tuples into [IrSignal]s.
 *
 * All timings are integer microseconds. Frame patterns end with the silence required to
 * honour the protocol's frame period (start-to-start), so sending them back to back yields
 * a spec-conformant repetition.
 *
 * Parameter conventions (see docs/CODEBASE.md):
 *  - address / command are the *logical* values (as in IRremote / "address 0x04 command 0x08").
 *  - bit order on the wire is handled here (NEC/Samsung/Sony/JVC/Sharp/Panasonic: LSB first;
 *    RC5/RC6/RCA: MSB first).
 *  - [extra] is only used by PANASONIC (vendor id, 0 = default 0x2002).
 *  - [toggle] is only used by RC5 / RC5X / RC6.
 */
object IrEncoder {
    // NEC family
    const val NEC_HEADER_MARK = 9000
    const val NEC_HEADER_SPACE = 4500
    const val NEC_REPEAT_SPACE = 2250
    const val NEC_BIT_MARK = 562
    const val NEC_ZERO_SPACE = 562
    const val NEC_ONE_SPACE = 1687
    const val NEC_PERIOD = 108_000

    // Samsung32
    const val SAMSUNG_HEADER = 4500
    const val SAMSUNG_BIT_MARK = 560
    const val SAMSUNG_ZERO_SPACE = 560
    const val SAMSUNG_ONE_SPACE = 1690
    const val SAMSUNG_PERIOD = 108_000

    // Sony SIRC
    const val SONY_HEADER_MARK = 2400
    const val SONY_SPACE = 600
    const val SONY_ZERO_MARK = 600
    const val SONY_ONE_MARK = 1200
    const val SONY_PERIOD = 45_000
    const val SONY_FRAMES_PER_PRESS = 3

    // RC5
    const val RC5_HALF_BIT = 889
    const val RC5_PERIOD = 113_792

    // RC6
    const val RC6_T = 444
    const val RC6_LEADER_MARK = 2666
    const val RC6_LEADER_SPACE = 889
    const val RC6_PERIOD = 107_000

    // Kaseikyo / Panasonic
    const val KASEIKYO_TE = 432
    const val KASEIKYO_PERIOD = 130_000
    const val PANASONIC_DEFAULT_VENDOR = 0x2002

    // JVC
    const val JVC_HEADER_MARK = 8400
    const val JVC_HEADER_SPACE = 4200
    const val JVC_BIT_MARK = 525
    const val JVC_ZERO_SPACE = 525
    const val JVC_ONE_SPACE = 1575
    const val JVC_PERIOD = 60_000

    // Sharp
    const val SHARP_BIT_MARK = 320
    const val SHARP_ZERO_SPACE = 680
    const val SHARP_ONE_SPACE = 1680
    const val SHARP_FIRST_PERIOD = 40_000
    const val SHARP_SECOND_PERIOD = 85_000

    // RCA
    const val RCA_HEADER_MARK = 4000
    const val RCA_HEADER_SPACE = 4000
    const val RCA_BIT_MARK = 500
    const val RCA_ZERO_SPACE = 1000
    const val RCA_ONE_SPACE = 2000
    const val RCA_PERIOD = 64_000

    fun encode(
        protocol: IrProtocol,
        address: Int,
        command: Int,
        extra: Int = 0,
        toggle: Boolean = false,
    ): IrSignal {
        checkRange("address", address, protocol.addressBits)
        checkRange("command", command, protocol.commandBits)
        return when (protocol) {
            IrProtocol.NEC -> nec(address, command, extended = false, nec2 = false)
            IrProtocol.NEC_EXT -> nec(address, command, extended = true, nec2 = false)
            IrProtocol.NEC2 -> nec(address, command, extended = false, nec2 = true)
            IrProtocol.SAMSUNG32 -> samsung32(address, command)
            IrProtocol.SONY12 -> sony(address, command, 5)
            IrProtocol.SONY15 -> sony(address, command, 8)
            IrProtocol.SONY20 -> sony(address, command, 13)
            IrProtocol.RC5 -> rc5(address, command, toggle, extended = false)
            IrProtocol.RC5X -> rc5(address, command, toggle, extended = true)
            IrProtocol.RC6 -> rc6(address, command, toggle)
            IrProtocol.PANASONIC -> panasonic(address, command, extra)
            IrProtocol.JVC -> jvc(address, command)
            IrProtocol.SHARP -> sharp(address, command)
            IrProtocol.RCA -> rca(address, command)
        }
    }

    private fun checkRange(name: String, value: Int, bits: Int) {
        val max = (1L shl bits) - 1
        require(value >= 0 && value <= max) { "$name $value out of range 0..$max" }
    }

    // ---- helpers -------------------------------------------------------------------------

    /** Pulse-distance data, least significant bit first. */
    private fun PulseBuilder.dataLsb(value: Long, bits: Int, mark: Int, zeroSpace: Int, oneSpace: Int) {
        for (i in 0 until bits) {
            mark(mark)
            space(if ((value shr i) and 1L == 1L) oneSpace else zeroSpace)
        }
    }

    /** Pulse-distance data, most significant bit first. */
    private fun PulseBuilder.dataMsb(value: Long, bits: Int, mark: Int, zeroSpace: Int, oneSpace: Int) {
        for (i in bits - 1 downTo 0) {
            mark(mark)
            space(if ((value shr i) and 1L == 1L) oneSpace else zeroSpace)
        }
    }

    /** Packs bytes so that byte 0 is transmitted first when sent LSB first. */
    private fun packBytesLsbFirst(vararg bytes: Int): Long {
        var v = 0L
        for (i in bytes.indices) v = v or ((bytes[i].toLong() and 0xFF) shl (8 * i))
        return v
    }

    // ---- NEC ----------------------------------------------------------------------------

    private fun nec(address: Int, command: Int, extended: Boolean, nec2: Boolean): IrSignal {
        val b0 = address and 0xFF
        val b1 = if (extended) (address shr 8) and 0xFF else b0.inv() and 0xFF
        val b2 = command and 0xFF
        val b3 = b2.inv() and 0xFF
        val frame = PulseBuilder()
            .mark(NEC_HEADER_MARK).space(NEC_HEADER_SPACE)
            .also { it.dataLsb(packBytesLsbFirst(b0, b1, b2, b3), 32, NEC_BIT_MARK, NEC_ZERO_SPACE, NEC_ONE_SPACE) }
            .mark(NEC_BIT_MARK)
            .padTo(NEC_PERIOD)
            .build()
        if (nec2) return IrSignal(38_000, frame, null, 1)
        val repeat = PulseBuilder()
            .mark(NEC_HEADER_MARK).space(NEC_REPEAT_SPACE).mark(NEC_BIT_MARK)
            .padTo(NEC_PERIOD)
            .build()
        return IrSignal(38_000, frame, repeat, 1)
    }

    // ---- Samsung32 ----------------------------------------------------------------------

    private fun samsung32(address: Int, command: Int): IrSignal {
        val data = packBytesLsbFirst(address, address, command, command.inv() and 0xFF)
        val frame = PulseBuilder()
            .mark(SAMSUNG_HEADER).space(SAMSUNG_HEADER)
            .also { it.dataLsb(data, 32, SAMSUNG_BIT_MARK, SAMSUNG_ZERO_SPACE, SAMSUNG_ONE_SPACE) }
            .mark(SAMSUNG_BIT_MARK)
            .padTo(SAMSUNG_PERIOD)
            .build()
        return IrSignal(38_000, frame, null, 1)
    }

    // ---- Sony SIRC ----------------------------------------------------------------------

    private fun sony(address: Int, command: Int, addressBits: Int): IrSignal {
        val value = (command.toLong() and 0x7F) or (address.toLong() shl 7)
        val totalBits = 7 + addressBits
        val b = PulseBuilder().mark(SONY_HEADER_MARK).space(SONY_SPACE)
        for (i in 0 until totalBits) {
            b.mark(if ((value shr i) and 1L == 1L) SONY_ONE_MARK else SONY_ZERO_MARK)
            b.space(SONY_SPACE)
        }
        val frame = b.padTo(SONY_PERIOD).build()
        return IrSignal(40_000, frame, null, SONY_FRAMES_PER_PRESS)
    }

    // ---- RC5 / RC5X ---------------------------------------------------------------------

    private fun rc5(address: Int, command: Int, toggle: Boolean, extended: Boolean): IrSignal {
        val bits = ArrayList<Boolean>(14)
        bits.add(true) // S1
        bits.add(if (extended) command < 64 else true) // S2 (RC5X: inverted command bit 6)
        bits.add(toggle)
        for (i in 4 downTo 0) bits.add((address shr i) and 1 == 1)
        for (i in 5 downTo 0) bits.add((command shr i) and 1 == 1)
        val b = PulseBuilder()
        for (bit in bits) {
            if (bit) {
                b.space(RC5_HALF_BIT).mark(RC5_HALF_BIT)
            } else {
                b.mark(RC5_HALF_BIT).space(RC5_HALF_BIT)
            }
        }
        val frame = b.padTo(RC5_PERIOD).build()
        return IrSignal(36_000, frame, null, 1)
    }

    // ---- RC6 mode 0 ---------------------------------------------------------------------

    private fun rc6(address: Int, command: Int, toggle: Boolean): IrSignal {
        val t = RC6_T
        val b = PulseBuilder().mark(RC6_LEADER_MARK).space(RC6_LEADER_SPACE)
        fun bit(value: Boolean, unit: Int) {
            // RC6: 1 = mark then space, 0 = space then mark.
            if (value) b.mark(unit).space(unit) else b.space(unit).mark(unit)
        }
        bit(true, t) // start bit
        for (i in 0 until 3) bit(false, t) // mode 0
        bit(toggle, RC6_LEADER_SPACE) // trailer bit, double length
        for (i in 7 downTo 0) bit((address shr i) and 1 == 1, t)
        for (i in 7 downTo 0) bit((command shr i) and 1 == 1, t)
        val frame = b.padTo(RC6_PERIOD).build()
        return IrSignal(36_000, frame, null, 1)
    }

    // ---- Panasonic / Kaseikyo -----------------------------------------------------------

    /**
     * 48-bit Kaseikyo frame: bytes [vendor lo, vendor hi, address lo, address hi, command,
     * address lo xor address hi xor command], each sent LSB first.
     * Panasonic's vendor id is 0x2002 (bytes 02 20); the same frame is written as 0x4004 in
     * old MSB-first notations.
     */
    private fun panasonic(address: Int, command: Int, extra: Int): IrSignal {
        require(extra in 0..0xFFFF) { "vendor $extra out of range" }
        val vendor = if (extra == 0) PANASONIC_DEFAULT_VENDOR else extra
        val a0 = address and 0xFF
        val a1 = (address shr 8) and 0xFF
        val parity = (a0 xor a1 xor command) and 0xFF
        val data = packBytesLsbFirst(vendor and 0xFF, (vendor shr 8) and 0xFF, a0, a1, command, parity)
        val te = KASEIKYO_TE
        val frame = PulseBuilder()
            .mark(te * 8).space(te * 4)
            .also { it.dataLsb(data, 48, te, te, te * 3) }
            .mark(te)
            .padTo(KASEIKYO_PERIOD)
            .build()
        return IrSignal(37_000, frame, null, 1)
    }

    // ---- JVC ----------------------------------------------------------------------------

    private fun jvc(address: Int, command: Int): IrSignal {
        val data = packBytesLsbFirst(address, command)
        val frame = PulseBuilder()
            .mark(JVC_HEADER_MARK).space(JVC_HEADER_SPACE)
            .also { it.dataLsb(data, 16, JVC_BIT_MARK, JVC_ZERO_SPACE, JVC_ONE_SPACE) }
            .mark(JVC_BIT_MARK)
            .padTo(JVC_PERIOD)
            .build()
        // Repeat frames omit the header.
        val repeat = PulseBuilder()
            .also { it.dataLsb(data, 16, JVC_BIT_MARK, JVC_ZERO_SPACE, JVC_ONE_SPACE) }
            .mark(JVC_BIT_MARK)
            .padTo(JVC_PERIOD)
            .build()
        return IrSignal(38_000, frame, repeat, 1)
    }

    // ---- Sharp --------------------------------------------------------------------------

    /**
     * 15 bits LSB first: address(5) command(8) expansion(1) check(1). The first frame carries
     * expansion=1, check=0; the second frame has the command bits inverted, expansion=0 and
     * check=1. Both frames form one "press" and are repeated together.
     */
    private fun sharp(address: Int, command: Int): IrSignal {
        val first = address.toLong() or (command.toLong() shl 5) or (1L shl 13)
        val second = address.toLong() or ((command.inv() and 0xFF).toLong() shl 5) or (1L shl 14)
        val b = PulseBuilder()
        b.dataLsb(first, 15, SHARP_BIT_MARK, SHARP_ZERO_SPACE, SHARP_ONE_SPACE)
        b.mark(SHARP_BIT_MARK).padTo(SHARP_FIRST_PERIOD)
        b.dataLsb(second, 15, SHARP_BIT_MARK, SHARP_ZERO_SPACE, SHARP_ONE_SPACE)
        b.mark(SHARP_BIT_MARK).padTo(SHARP_FIRST_PERIOD + SHARP_SECOND_PERIOD)
        return IrSignal(38_000, b.build(), null, 1)
    }

    // ---- RCA ----------------------------------------------------------------------------

    private fun rca(address: Int, command: Int): IrSignal {
        val v = ((address.toLong() and 0xF) shl 8) or (command.toLong() and 0xFF)
        val inv = v.inv() and 0xFFF
        val frame = PulseBuilder()
            .mark(RCA_HEADER_MARK).space(RCA_HEADER_SPACE)
            .also {
                it.dataMsb(v, 12, RCA_BIT_MARK, RCA_ZERO_SPACE, RCA_ONE_SPACE)
                it.dataMsb(inv, 12, RCA_BIT_MARK, RCA_ZERO_SPACE, RCA_ONE_SPACE)
            }
            .mark(RCA_BIT_MARK)
            .padTo(RCA_PERIOD)
            .build()
        return IrSignal(56_000, frame, null, 1)
    }
}
