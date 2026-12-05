package app.irremote.universal.data

import android.content.Context
import android.hardware.ConsumerIrManager
import app.irremote.core.ir.CarrierRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Abstraction over the IR hardware so logic can be tested/faked. */
interface IrTransmitter {
    /** True when the device reports an IR emitter. */
    val hasEmitter: Boolean

    /** Carrier ranges reported by the hardware (empty when unknown). */
    val carrierRanges: List<CarrierRange>

    /** Transmits [pattern] (on/off microseconds, starting with ON) at [frequencyHz]. */
    suspend fun transmit(frequencyHz: Int, pattern: IntArray): Result<Unit>
}

class ConsumerIrTransmitter(context: Context) : IrTransmitter {
    private val manager: ConsumerIrManager? =
        context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

    override val hasEmitter: Boolean = try {
        manager?.hasIrEmitter() == true
    } catch (e: Exception) {
        false
    }

    override val carrierRanges: List<CarrierRange> = readRanges()

    private fun readRanges(): List<CarrierRange> {
        val m = manager
        if (m == null || !hasEmitter) return emptyList()
        return try {
            val raw = m.carrierFrequencies
            if (raw == null) {
                emptyList()
            } else {
                raw.filter { it.minFrequency <= it.maxFrequency }
                    .map { CarrierRange(it.minFrequency, it.maxFrequency) }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    override suspend fun transmit(frequencyHz: Int, pattern: IntArray): Result<Unit> {
        val m = manager
        if (m == null || !hasEmitter) {
            return Result.failure(IllegalStateException("No IR emitter"))
        }
        // NonCancellable: a very short tap must still send the frame that was started.
        return withContext(NonCancellable + Dispatchers.IO) {
            try {
                m.transmit(frequencyHz, pattern)
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}
