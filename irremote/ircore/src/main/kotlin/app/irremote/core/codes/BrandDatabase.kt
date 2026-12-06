package app.irremote.core.codes

import app.irremote.core.ir.IrProtocol
import app.irremote.core.model.Confidence
import app.irremote.core.model.DeviceType
import app.irremote.core.model.StdKey
import app.irremote.core.model.StdKey.*

/**
 * Built-in code database.
 *
 * POLICY: only codes the author knows from widely published sources (manufacturer docs,
 * LIRC / IRremote tables, well known protocol references) are listed. Nothing here was
 * measured on real hardware by this project. Sets are labelled HIGH / MEDIUM / LOW; the
 * wizard's interactive test is mandatory for MEDIUM and LOW and recommended for HIGH, because
 * the same brand ships many incompatible models.
 *
 * Known gaps (deliberately NOT included because they could not be recalled reliably):
 * Xiaomi Mi Box / Mi TV, Roku, Apple TV, Amazon Fire TV, A/C units of any brand,
 * soundbars other than Sony, projectors, fans, set-top boxes. Users can add them with the
 * custom button editor (protocol + address + command, Pronto or raw).
 */
object BrandDatabase {

    // ---- Samsung TV: Samsung32, address 0x07 (E0E0xxxx in LIRC MSB notation) -------------
    private val samsungTv = CodeProfile(
        id = "samsung_tv_s32_07",
        name = "Samsung TV (Samsung32, dir. 0x07)",
        protocol = IrProtocol.SAMSUNG32,
        address = 0x07,
        commands = mapOf(
            POWER to 0x02, VOL_UP to 0x07, VOL_DOWN to 0x0B, MUTE to 0x0F,
            CH_UP to 0x12, CH_DOWN to 0x10, INPUT to 0x01, MENU to 0x1A, INFO to 0x1F,
            UP to 0x60, DOWN to 0x61, LEFT to 0x65, RIGHT to 0x62, OK to 0x68,
            BACK to 0x58, EXIT to 0x2D, HOME to 0x79,
            NUM_0 to 0x11, NUM_1 to 0x04, NUM_2 to 0x05, NUM_3 to 0x06, NUM_4 to 0x08,
            NUM_5 to 0x09, NUM_6 to 0x0A, NUM_7 to 0x0C, NUM_8 to 0x0D, NUM_9 to 0x0E,
        ),
        confidence = Confidence.HIGH,
        notes = "Equals LIRC E0E040BF (power), E0E0E01F (vol+), etc. Most Samsung TVs since ~2008.",
    )

    private val samsungTvDiscrete = CodeProfile(
        id = "samsung_tv_s32_07_discrete",
        name = "Samsung TV (encendido/apagado discretos)",
        protocol = IrProtocol.SAMSUNG32,
        address = 0x07,
        commands = mapOf(POWER_OFF to 0x98, POWER_ON to 0x99),
        confidence = Confidence.MEDIUM,
        notes = "Discrete off/on (LIRC E0E019E6 / E0E09966). Not honoured by every model; useful in macros.",
    )

    // ---- LG TV: NEC, address 0x04 (20DFxxxx in LIRC MSB notation) -----------------------
    private val lgTv = CodeProfile(
        id = "lg_tv_nec_04",
        name = "LG TV (NEC, dir. 0x04)",
        protocol = IrProtocol.NEC,
        address = 0x04,
        commands = mapOf(
            POWER to 0x08, VOL_UP to 0x02, VOL_DOWN to 0x03, MUTE to 0x09,
            CH_UP to 0x00, CH_DOWN to 0x01, INPUT to 0x0B, MENU to 0x43, HOME to 0x7C,
            UP to 0x40, DOWN to 0x41, LEFT to 0x07, RIGHT to 0x06, OK to 0x44,
            BACK to 0x28, EXIT to 0x5B,
            NUM_0 to 0x10, NUM_1 to 0x11, NUM_2 to 0x12, NUM_3 to 0x13, NUM_4 to 0x14,
            NUM_5 to 0x15, NUM_6 to 0x16, NUM_7 to 0x17, NUM_8 to 0x18, NUM_9 to 0x19,
            // Iteration 2: extra keys of LG (webOS era) remotes, address 0x04. LIRC MSB values in comments.
            INFO to 0xAA, GUIDE to 0xAB,                               // 20DF55AA, 20DFD52A
            PLAY to 0xB0, PAUSE to 0xBA, STOP to 0xB1,                 // 20DF0DF2, 20DF5DA2, 20DF8D72
            FORWARD to 0x8E, REWIND to 0x8F,                           // 20DF718E, 20DFF10E
            RED to 0x72, GREEN to 0x71, YELLOW to 0x63, BLUE to 0x61,  // 20DF4EB1, 20DF8E71, 20DFC639, 20DF8679
            Q_MENU to 0x45, ASPECT to 0x79, SUBTITLE to 0x39, TEXT to 0x20, // 20DFA25D, 20DF9E61, 20DF9C63, 20DF04FB
            FAVORITES to 0x1E, CH_LIST to 0x53, SLEEP to 0x0E,         // 20DF7887, 20DFCA35, 20DF708F
            NETFLIX to 0x56, PRIME_VIDEO to 0x5C,                      // 20DF6A95, 20DF3AC5
        ),
        confidence = Confidence.HIGH,
        // HIGH: basic keys, transport, colours and info (cross-checked against IRDB LG/TV 4,-1). MEDIUM: code present in
        // IRDB (or well known) but the function depends on the model, or Guide (not found in IRDB). LOW: Netflix/Prime
        // (no independent source found) until a user confirmed on a real LG TV that Netflix, Prime Video, Q.Menu, Aspect and Sleep
        // respond; those five are now HIGH (see LG_DEVICE_VERIFIED in tests). See docs/agents/06-iter2-verification-qa.md.
        mediumKeys = setOf(GUIDE, SUBTITLE, TEXT, FAVORITES, CH_LIST),
        lowKeys = emptySet(),
        notes = "Equals LIRC 20DF10EF (power), 20DF40BF (vol+). Most LG TVs since ~2008. MENU (0x43) is the Settings key on webOS remotes.",
    )

    private val lgTvDiscrete = CodeProfile(
        id = "lg_tv_nec_04_discrete",
        name = "LG TV (encendido/apagado discretos)",
        protocol = IrProtocol.NEC,
        address = 0x04,
        commands = mapOf(POWER_ON to 0xC4, POWER_OFF to 0xC5),
        confidence = Confidence.MEDIUM,
        notes = "Discrete on/off (LIRC 20DF23DC / 20DFA35C). Not honoured by every model; useful in macros.",
    )

    // ---- Sony TV: SIRC, address 1 -------------------------------------------------------
    private val sonyCommands = mapOf(
        POWER to 21, VOL_UP to 18, VOL_DOWN to 19, MUTE to 20, CH_UP to 16, CH_DOWN to 17,
        INPUT to 37,
        NUM_1 to 0, NUM_2 to 1, NUM_3 to 2, NUM_4 to 3, NUM_5 to 4,
        NUM_6 to 5, NUM_7 to 6, NUM_8 to 7, NUM_9 to 8, NUM_0 to 9,
    )

    private val sonyTv12 = CodeProfile(
        id = "sony_tv_sirc12_1",
        name = "Sony TV (SIRC 12 bits, dir. 1)",
        protocol = IrProtocol.SONY12,
        address = 1,
        commands = sonyCommands,
        confidence = Confidence.HIGH,
        notes = "Basic keys of the Sony TV device (address 1). Navigation keys omitted: not verified.",
    )

    private val sonyTv15 = CodeProfile(
        id = "sony_tv_sirc15_1",
        name = "Sony TV (SIRC 15 bits, dir. 1)",
        protocol = IrProtocol.SONY15,
        address = 1,
        commands = sonyCommands,
        confidence = Confidence.MEDIUM,
        notes = "Some newer Sony sets expect the 15-bit variant with the same address/commands.",
    )

    private val sonyTv20 = CodeProfile(
        id = "sony_tv_sirc20_1",
        name = "Sony TV (SIRC 20 bits, dir. 1)",
        protocol = IrProtocol.SONY20,
        address = 1,
        commands = sonyCommands,
        confidence = Confidence.LOW,
        notes = "Fallback attempt only: 20-bit frame with extended byte 0. Not documented for TVs.",
    )

    // ---- Sony audio (amplifier / soundbar), SIRC address 16 ------------------------------
    private val sonyAudio = CodeProfile(
        id = "sony_audio_sirc12_16",
        name = "Sony audio/soundbar (SIRC 12 bits, dir. 16)",
        protocol = IrProtocol.SONY12,
        address = 16,
        commands = mapOf(POWER to 21, VOL_UP to 18, VOL_DOWN to 19, MUTE to 20),
        confidence = Confidence.MEDIUM,
        notes = "Sony amplifiers commonly use device 16 with the same basic keys; many soundbars differ (use the test).",
    )

    // ---- Philips TV: RC-5 system 0 (and RC-6) ---------------------------------------------
    private val philipsCommands = mapOf(
        POWER to 12, MUTE to 13, VOL_UP to 16, VOL_DOWN to 17, CH_UP to 32, CH_DOWN to 33,
        NUM_0 to 0, NUM_1 to 1, NUM_2 to 2, NUM_3 to 3, NUM_4 to 4,
        NUM_5 to 5, NUM_6 to 6, NUM_7 to 7, NUM_8 to 8, NUM_9 to 9,
    )

    private val philipsRc5 = CodeProfile(
        id = "philips_tv_rc5_0",
        name = "Philips TV (RC-5, sistema 0)",
        protocol = IrProtocol.RC5,
        address = 0,
        commands = philipsCommands,
        confidence = Confidence.HIGH,
        notes = "RC-5 system 0 = TV. Toggle bit is alternated automatically at every key press.",
    )

    private val philipsRc6 = CodeProfile(
        id = "philips_tv_rc6_0",
        name = "Philips TV (RC-6 modo 0, sistema 0)",
        protocol = IrProtocol.RC6,
        address = 0,
        commands = philipsCommands,
        confidence = Confidence.MEDIUM,
        notes = "Newer Philips sets listen to RC-6 with the same system/command numbers.",
    )

    // ---- Panasonic TV: Kaseikyo vendor 0x2002 (power only) --------------------------------
    private val panasonicTv = CodeProfile(
        id = "panasonic_tv_kaseikyo",
        name = "Panasonic TV (Kaseikyo 0x2002)",
        protocol = IrProtocol.PANASONIC,
        address = 0x0080,
        extra = 0x2002,
        commands = mapOf(POWER to 0x3D),
        confidence = Confidence.MEDIUM,
        notes = "Only power (the LIRC/Pronto sample 4004 0100 BCBD). Other keys not included: not verified.",
    )

    // ---- Toshiba TV: NEC address 0x40 ----------------------------------------------------
    private val toshibaTv = CodeProfile(
        id = "toshiba_tv_nec_40",
        name = "Toshiba TV (NEC, dir. 0x40)",
        protocol = IrProtocol.NEC,
        address = 0x40,
        commands = mapOf(
            POWER to 0x12, VOL_UP to 0x1A, VOL_DOWN to 0x1E, MUTE to 0x10,
        ),
        confidence = Confidence.MEDIUM,
        notes = "Toshiba CT-9xxx style remotes (NEC 0x40; power 0x12 = widely published 02FD48B7). Only power/volume/mute kept; channel and digit codes were removed in verification because they could not be confirmed. Use the test.",
    )

    // ---- Huawei EC2108V5 IPTV set-top box (ETB Colombia, also MTS/PTCL/Telekom units) ----------
    // Source: a published ESP8266 bridge (IRremoteESP8266 sendNEC, 32-bit values sent MSB first, each pair of bytes
    // complementary). To get the usual LSB-first NEC address/command each byte is bit-reversed: 0xCD -> 0xB3.
    // The source reuses 0xCD32738C for OK and UP, and 0xCD32817E for POWER and VOL-, so UP and VOL- are omitted and
    // POWER/OK are kept: if "power" lowers the volume (or "OK" moves up) the two are swapped; edit the button.
    // Tested on a real ETB (Colombia) EC2108V5 by the user: the address 0xB3 is right; digits 0-9, DOWN, LEFT and RIGHT
    // work, and the command 0x88 (rev8(0x11), published as HOME) is MUTE on the ETB box/TV. Every other key is a
    // copy from another operator's remote and is flagged LOW per key (POWER in particular does not work there).
    // The Command Explorer lets the user find the real ETB codes.
    private fun rev8(b: Int): Int = Integer.reverse(b and 0xFF) ushr 24

    private val huaweiStb = CodeProfile(
        id = "huawei_ec2108v5_nec_b3",
        name = "Huawei EC2108V5 (IPTV, ETB/MTS, NEC dir. 0xB3)",
        protocol = IrProtocol.NEC,
        address = rev8(0xCD),
        commands = mapOf(
            POWER to rev8(0x81), CH_UP to rev8(0xA1), CH_DOWN to rev8(0x61), VOL_UP to rev8(0x01),
            OK to rev8(0x73), DOWN to rev8(0x4B), LEFT to rev8(0x99), RIGHT to rev8(0x83),
            INFO to rev8(0xC3), BACK to rev8(0xA3), MUTE to rev8(0x11),
            NUM_1 to rev8(0x49), NUM_2 to rev8(0xC9), NUM_3 to rev8(0x33), NUM_4 to rev8(0x71),
            NUM_5 to rev8(0xF1), NUM_6 to rev8(0x13), NUM_7 to rev8(0x51), NUM_8 to rev8(0xD1),
            NUM_9 to rev8(0x23), NUM_0 to rev8(0xE1),
        ),
        // Profile level MEDIUM = address confirmed on a real device; only the confirmed keys carry that level.
        confidence = Confidence.MEDIUM,
        lowKeys = setOf(POWER, CH_UP, CH_DOWN, VOL_UP, OK, INFO, BACK),
        preferredTestKey = MUTE,
        notes = "Address 0xB3 and digits 0-9, DOWN, LEFT, RIGHT, MUTE (0x88) confirmed on a real ETB EC2108V5. " +
            "Rest (POWER, CH+/-, VOL+, OK, INFO, BACK) copied from another operator's bridge (UP and VOL- missing: " +
            "duplicate codes in the source) and NOT confirmed: POWER is known not to work. Use the Command Explorer.",
    )

    val all: List<BrandEntry> = listOf(
        BrandEntry("Samsung", DeviceType.TV, listOf(samsungTv, samsungTvDiscrete)),
        BrandEntry("LG", DeviceType.TV, listOf(lgTv, lgTvDiscrete)),
        BrandEntry("Sony", DeviceType.TV, listOf(sonyTv12, sonyTv15, sonyTv20)),
        BrandEntry("Philips", DeviceType.TV, listOf(philipsRc5, philipsRc6)),
        BrandEntry("Panasonic", DeviceType.TV, listOf(panasonicTv)),
        BrandEntry("Toshiba", DeviceType.TV, listOf(toshibaTv)),
        BrandEntry("Sony", DeviceType.AUDIO, listOf(sonyAudio)),
        BrandEntry("Huawei EC2108V5 (ETB)", DeviceType.STB, listOf(huaweiStb)),
    )

    fun entriesFor(type: DeviceType): List<BrandEntry> = all.filter { it.type == type }

    fun entry(brand: String, type: DeviceType): BrandEntry? =
        all.firstOrNull { it.brand.equals(brand, ignoreCase = true) && it.type == type }

    fun profileById(id: String): CodeProfile? = all.flatMap { it.profiles }.firstOrNull { it.id == id }

    /** Device types for which at least one profile exists. */
    fun supportedTypes(): List<DeviceType> = DeviceType.values().filter { t -> all.any { it.type == t } }

    /** Keys available in [key] across the profile; helper for UI. */
    fun hasKey(profile: CodeProfile, key: StdKey): Boolean = key in profile.commands
}
