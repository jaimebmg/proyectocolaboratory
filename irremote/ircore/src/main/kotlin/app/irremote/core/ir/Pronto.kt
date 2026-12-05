package app.irremote.core.ir

import kotlin.math.roundToInt

/** Parser / generator for Pronto Hex ("0000 006D 0022 0002 ...") codes. */
object Pronto {
    /** Pronto clock: one unit = 0.241246 microseconds * frequency code. */
    private const val CLOCK = 0.241246

    class ProntoException(message: String) : IllegalArgumentException(message)

    /** Carrier frequency (Hz) for a Pronto frequency code. */
    fun frequencyFromCode(code: Int): Int {
        if (code <= 0) throw ProntoException("invalid frequency code")
        return (1_000_000.0 / (code * CLOCK)).roundToInt()
    }

    /** Pronto frequency code for a carrier frequency (Hz). */
    fun codeFromFrequency(hz: Int): Int {
        require(hz > 0) { "invalid frequency" }
        return (1_000_000.0 / (hz * CLOCK)).roundToInt().coerceAtLeast(1)
    }

    /** Splits a pronto string into 16 bit words; accepts any whitespace/comma separators. */
    fun parseWords(text: String): IntArray {
        val tokens = text.trim().split(Regex("[\\s,;]+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) throw ProntoException("empty Pronto code")
        return IntArray(tokens.size) { i ->
            val t = tokens[i]
            if (t.length > 4) throw ProntoException("word '${t}' is longer than 4 hex digits")
            t.takeIf { w -> w.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } }?.toIntOrNull(16) ?: throw ProntoException("invalid hex word '$t'")
        }
    }

    /**
     * Parses a "learned" (0000) Pronto code into an [IrSignal].
     * - The once-sequence becomes [IrSignal.frame]; the repeat-sequence becomes
     *   [IrSignal.repeat]. When the once-sequence is empty the repeat sequence is the frame.
     * - Only type 0000 (modulated) is supported; 0100 (unmodulated) is rejected.
     */
    fun parse(text: String): IrSignal {
        val w = parseWords(text)
        if (w.size < 4) throw ProntoException("Pronto code too short")
        if (w[0] != 0) throw ProntoException("unsupported Pronto type %04X (only 0000)".format(w[0]))
        val freq = frequencyFromCode(w[1])
        val once = w[2]
        val rep = w[3]
        val expected = 4 + 2 * (once + rep)
        if (w.size != expected) {
            throw ProntoException("expected $expected words but found ${w.size}")
        }
        if (once + rep == 0) throw ProntoException("Pronto code has no burst pairs")
        if (once * 2 > IrPatterns.MAX_ENTRIES || rep * 2 > IrPatterns.MAX_ENTRIES) {
            throw ProntoException("Pronto sequence too long (max ${IrPatterns.MAX_ENTRIES / 2} burst pairs)")
        }
        val unitUs = w[1] * CLOCK
        fun seq(from: Int, pairs: Int): IntArray =
            IntArray(pairs * 2) { i -> (w[from + i] * unitUs).roundToInt().coerceAtLeast(1) }
        val onceSeq = seq(4, once)
        val repSeq = seq(4 + 2 * once, rep)
        return when {
            once == 0 -> IrSignal(freq, repSeq, repSeq, 1)
            rep == 0 -> IrSignal(freq, onceSeq, null, 1)
            else -> IrSignal(freq, onceSeq, repSeq, 1)
        }
    }

    /** True when [text] parses as a supported Pronto code. */
    fun isValid(text: String): Boolean = try { parse(text); true } catch (e: IllegalArgumentException) { false }

    /**
     * Converts a pattern to Pronto Hex. If the pattern has odd length a trailing 40 ms gap is
     * appended so the sequence is made of complete burst pairs. The result is a once-sequence
     * (no repeat sequence).
     */
    fun toPronto(frequencyHz: Int, pattern: IntArray): String {
        val p = if (pattern.size % 2 == 1) pattern + 40_000 else pattern
        require(p.isNotEmpty()) { "empty pattern" }
        val code = codeFromFrequency(frequencyHz)
        val unitUs = code * CLOCK
        val words = ArrayList<Int>(4 + p.size)
        words.add(0)
        words.add(code)
        words.add(p.size / 2)
        words.add(0)
        for (d in p) words.add((d / unitUs).roundToInt().coerceIn(1, 0xFFFF))
        return words.joinToString(" ") { "%04X".format(it) }
    }

    fun toPronto(signal: IrSignal): String = toPronto(signal.frequencyHz, signal.frame)
}
