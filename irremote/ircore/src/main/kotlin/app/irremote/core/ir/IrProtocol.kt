package app.irremote.core.ir

/**
 * Supported IR protocols.
 *
 * @property id stable identifier used in JSON (never change).
 * @property carrierHz nominal carrier frequency.
 * @property addressBits / commandBits number of significant bits accepted by [IrEncoder].
 * @property usesToggle true when the protocol has a toggle bit (RC5/RC5X/RC6).
 */
enum class IrProtocol(
    val id: String,
    val displayName: String,
    val carrierHz: Int,
    val addressBits: Int,
    val commandBits: Int,
    val usesToggle: Boolean = false,
) {
    NEC("nec", "NEC", 38_000, 8, 8),
    NEC_EXT("nec_ext", "NEC extendido (dir. 16 bits)", 38_000, 16, 8),
    NEC2("nec2", "NEC2 (repite el frame completo)", 38_000, 8, 8),
    SAMSUNG32("samsung32", "Samsung32", 38_000, 8, 8),
    SONY12("sony12", "Sony SIRC 12 bits", 40_000, 5, 7),
    SONY15("sony15", "Sony SIRC 15 bits", 40_000, 8, 7),
    SONY20("sony20", "Sony SIRC 20 bits", 40_000, 13, 7),
    RC5("rc5", "Philips RC-5", 36_000, 5, 6, true),
    RC5X("rc5x", "Philips RC-5X", 36_000, 5, 7, true),
    RC6("rc6", "Philips RC-6 (modo 0)", 36_000, 8, 8, true),
    PANASONIC("panasonic", "Panasonic / Kaseikyo (48 bits)", 37_000, 16, 8),
    JVC("jvc", "JVC", 38_000, 8, 8),
    SHARP("sharp", "Sharp", 38_000, 5, 8),
    RCA("rca", "RCA", 56_000, 4, 8);

    companion object {
        fun fromId(id: String): IrProtocol? = values().firstOrNull { it.id == id }
    }
}
