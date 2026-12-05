package app.irremote.core

import kotlin.math.abs

/** Test-side decoders: independent from the encoder implementation. */
object TestDecoders {
    fun near(actual: Int, expected: Int, tol: Int = 0): Boolean = abs(actual - expected) <= tol

    /**
     * Decodes pulse-distance data starting at [start] (index of first mark): returns bit list.
     * Each bit = mark (must equal [mark]) + space classified by [zero]/[one]. The final stop
     * mark is not consumed (stops when fewer than 2 entries remain after [count] bits).
     */
    fun distanceBits(p: IntArray, start: Int, count: Int, mark: Int, zero: Int, one: Int): List<Int> {
        val bits = ArrayList<Int>()
        var i = start
        repeat(count) {
            check(near(p[i], mark)) { "mark at $i is ${p[i]}, expected $mark" }
            val s = p[i + 1]
            bits.add(
                when {
                    near(s, zero) -> 0
                    near(s, one) -> 1
                    else -> error("space at ${i + 1} is $s, expected $zero or $one")
                },
            )
            i += 2
        }
        return bits
    }

    fun lsbBytes(bits: List<Int>): List<Int> =
        bits.chunked(8).map { chunk -> chunk.withIndex().sumOf { (i, b) -> b shl i } }

    fun msbValue(bits: List<Int>): Int = bits.fold(0) { acc, b -> (acc shl 1) or b }

    /**
     * Expands an on/off pattern (starting with a mark) into samples of [unit] us, up to [limit]
     * samples. true = mark. Entries fully inside the limit must be multiples of unit.
     */
    fun levels(p: IntArray, unit: Int, limit: Int, tol: Int = 20): List<Boolean> {
        val out = ArrayList<Boolean>()
        var on = true
        for (i in p.indices) {
            if (out.size >= limit) break
            val n = Math.round(p[i].toDouble() / unit).toInt()
            if (out.size + n > limit) {
                while (out.size < limit) out.add(on)
                break
            }
            check(near(p[i], n * unit, tol * maxOf(n, 1))) { "duration ${p[i]} at $i not a multiple of $unit" }
            repeat(n) { out.add(on) }
            on = !on
        }
        return out
    }
}
