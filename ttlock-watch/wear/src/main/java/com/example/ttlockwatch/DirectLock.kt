package com.example.ttlockwatch

import android.content.Context
import com.ttlock.bl.sdk.api.TTLockClient
import com.ttlock.bl.sdk.callback.ControlLockCallback
import com.ttlock.bl.sdk.constant.ControlAction
import com.ttlock.bl.sdk.entity.ControlLockResult
import com.ttlock.bl.sdk.entity.LockError
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** EXPERIMENTO: abre la cerradura por Bluetooth directamente desde el reloj, sin el móvil. */
object DirectLock {
    private var ready = false
    private val mutex = Mutex()   // una sola orden a la vez hacia la cerradura
    private const val PREFS = "lock"

    fun save(ctx: Context, lockData: String) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lockData", lockData).apply()

    private fun lockData(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lockData", "").orEmpty()

    fun hasLockData(ctx: Context) = lockData(ctx).isNotEmpty()

    /** Devuelve null si abrió, o un texto con el motivo del fallo. */
    suspend fun unlock(ctx: Context): String? {
        val data = lockData(ctx)
        if (data.isEmpty()) return "sin lockData en el reloj"
        return try {
            if (!ready) { TTLockClient.getDefault().prepareBTService(ctx.applicationContext); ready = true }
            mutex.withLock { withTimeoutOrNull(10_000) {
                suspendCancellableCoroutine<String?> { cont ->
                    TTLockClient.getDefault().controlLock(ControlAction.UNLOCK, data, object : ControlLockCallback {
                        override fun onControlLockSuccess(result: ControlLockResult) { if (cont.isActive) cont.resume(null) }
                        override fun onFail(error: LockError) { if (cont.isActive) cont.resume(error.description) }
                    })
                }
            } ?: "tiempo agotado" }
        } catch (e: Throwable) {
            "excepción: ${e.javaClass.simpleName} ${e.message}"
        }
    }
}
