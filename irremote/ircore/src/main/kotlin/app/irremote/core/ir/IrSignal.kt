package app.irremote.core.ir

/**
 * A fully encoded IR transmission, expressed the way Android's
 * `ConsumerIrManager.transmit(carrierFrequency, pattern)` wants it:
 * alternating ON/OFF durations in microseconds, starting with ON (mark).
 *
 * @property frequencyHz carrier frequency in Hz.
 * @property frame pattern sent when the button is first pressed (one frame, including
 *   the trailing gap needed to honour the protocol's frame period).
 * @property repeat pattern sent repeatedly while the button is held. For protocols with
 *   a dedicated repeat code (NEC) this is that short code; for the others it equals [frame].
 * @property framesPerPress how many times [frame] must be sent for a single tap (Sony
 *   SIRC requires at least 3 identical frames).
 */
class IrSignal(
    val frequencyHz: Int,
    frame: IntArray,
    repeat: IntArray? = null,
    val framesPerPress: Int = 1,
) {
    val frame: IntArray = frame.copyOf()
    val repeat: IntArray = (repeat ?: frame).copyOf()

    init {
        require(frequencyHz in 10_000..500_000) { "Carrier frequency out of range: $frequencyHz" }
        require(frame.isNotEmpty()) { "Empty frame" }
        require(framesPerPress >= 1) { "framesPerPress must be >= 1" }
    }

    /** True when the repeat code is different from the first frame (e.g. NEC, JVC). */
    val hasDistinctRepeat: Boolean get() = !this.repeat.contentEquals(this.frame)

    /** Pattern to transmit for a simple tap: [frame] concatenated [framesPerPress] times. */
    fun tapPattern(): IntArray {
        if (framesPerPress == 1) return frame.copyOf()
        val out = IntArray(frame.size * framesPerPress)
        for (i in 0 until framesPerPress) frame.copyInto(out, i * frame.size)
        return out
    }

    /** Pattern to send on each repetition while held. */
    fun repeatPattern(): IntArray = repeat.copyOf()

    /** Duration of one [frame] in microseconds. */
    fun frameDurationUs(): Long = IrPatterns.totalDurationUs(frame)

    override fun equals(other: Any?): Boolean =
        other is IrSignal && frequencyHz == other.frequencyHz &&
            frame.contentEquals(other.frame) && repeat.contentEquals(other.repeat) &&
            framesPerPress == other.framesPerPress

    override fun hashCode(): Int {
        var h = frequencyHz
        h = 31 * h + frame.contentHashCode()
        h = 31 * h + repeat.contentHashCode()
        h = 31 * h + framesPerPress
        return h
    }

    override fun toString(): String =
        "IrSignal(${frequencyHz}Hz, frame=${frame.size} entries, repeat=${repeat.size} entries, x$framesPerPress)"
}

/** Helpers over raw on/off patterns. */
object IrPatterns {
    /** Hard cap we apply to a user supplied raw pattern (entries). */
    const val MAX_ENTRIES = 2048

    fun totalDurationUs(pattern: IntArray): Long {
        var sum = 0L
        for (v in pattern) sum += v
        return sum
    }

    /**
     * Validates a raw pattern: non-empty, at most [MAX_ENTRIES] entries, every duration > 0.
     * Returns a human readable problem or null when valid.
     */
    fun validate(pattern: IntArray): String? {
        if (pattern.isEmpty()) return "empty pattern"
        if (pattern.size > MAX_ENTRIES) return "pattern too long (${pattern.size} > $MAX_ENTRIES)"
        for (i in pattern.indices) {
            if (pattern[i] <= 0) return "non-positive duration at index $i"
            if (pattern[i] > 1_000_000) return "duration too large at index $i"
        }
        return null
    }

    /** Parses "9000 4500 560 ..." (separators: space, comma, semicolon) into an IntArray. */
    fun parseRaw(text: String): IntArray {
        val tokens = text.split(' ', ',', ';', '\n', '\r', '\t').filter { it.isNotBlank() }
        require(tokens.isNotEmpty()) { "empty raw pattern" }
        return IntArray(tokens.size) { i ->
            val t = tokens[i].trim().trimStart('+')
            t.toIntOrNull() ?: throw IllegalArgumentException("invalid number: '${tokens[i]}'")
        }
    }

    /**
     * Pattern as handed to ConsumerIrManager.transmit: alternating on/off, starting with ON and
     * ending with ON (odd length). The trailing silence that [IrSignal] frames carry (needed
     * only to concatenate frames) is dropped; inter-frame timing is the caller's job.
     */
    fun forTransmit(pattern: IntArray): IntArray =
        if (pattern.size > 1 && pattern.size % 2 == 0) pattern.copyOf(pattern.size - 1) else pattern.copyOf()

    fun formatRaw(pattern: IntArray): String = pattern.joinToString(" ")
}

/** Accumulates mark/space durations merging adjacent entries of the same level. */
internal class PulseBuilder {
    private val items = ArrayList<Int>()
    private var lastIsMark = false

    /** Adds [us] microseconds of carrier ON. */
    fun mark(us: Int): PulseBuilder {
        if (us <= 0) return this
        if (items.isNotEmpty() && lastIsMark) {
            items[items.size - 1] = items[items.size - 1] + us
        } else {
            items.add(us)
            lastIsMark = true
        }
        return this
    }

    /** Adds [us] microseconds of silence. A leading space is dropped (it is just idle time). */
    fun space(us: Int): PulseBuilder {
        if (us <= 0 || items.isEmpty()) return this
        if (!lastIsMark) {
            items[items.size - 1] = items[items.size - 1] + us
        } else {
            items.add(us)
            lastIsMark = false
        }
        return this
    }

    fun level(on: Boolean, us: Int): PulseBuilder = if (on) mark(us) else space(us)

    fun totalUs(): Int {
        var s = 0
        for (v in items) s += v
        return s
    }

    /** Extends trailing silence so the whole pattern lasts [periodUs]. No-op if already longer. */
    fun padTo(periodUs: Int): PulseBuilder {
        val missing = periodUs - totalUs()
        if (missing > 0) space(missing)
        return this
    }

    fun build(): IntArray = items.toIntArray()
}
