package app.irremote.core.ir

/** Parsing helpers for user typed numbers. */
object NumberParser {
    /**
     * Parses "0x1F" / "0X1f" as hexadecimal and anything else as decimal.
     * Returns null for blank, malformed, negative or larger-than-Int values.
     */
    fun parse(text: String): Int? {
        val t = text.trim()
        if (t.isEmpty()) return null
        return if (t.startsWith("0x", ignoreCase = true)) {
            t.substring(2).toLongOrNull(16)?.takeIf { it in 0..Int.MAX_VALUE.toLong() }?.toInt()
        } else {
            t.toIntOrNull()?.takeIf { it >= 0 }
        }
    }
}
