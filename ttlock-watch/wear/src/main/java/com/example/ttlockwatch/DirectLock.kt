package com.example.ttlockwatch

import android.content.Context
import android.util.Log
import android.os.SystemClock
import com.ttlock.bl.sdk.api.TTLockClient
import com.ttlock.bl.sdk.callback.ControlLockCallback
import com.ttlock.bl.sdk.callback.GetBatteryLevelCallback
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
    const val TIMEOUT = "tiempo agotado"
    private const val OK = ""   // éxito (distinto de null, que significa "se acabó el tiempo")
    private const val TAG = "TTLockWatch"

    fun save(ctx: Context, lockData: String) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lockData", lockData).apply()

    private fun lockData(ctx: Context) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lockData", "").orEmpty()

    /** Prepara el servicio Bluetooth del SDK (se llama al arrancar el proceso para no perder tiempo al abrir). */
    fun prepare(ctx: Context) {
        if (ready) return
        try { TTLockClient.getDefault().prepareBTService(ctx.applicationContext); ready = true }
        catch (e: Throwable) { Log.d(TAG, "prepare falló: ${e.message}") }
    }

    /** Libera el SDK tras una orden colgada, para que la siguiente no choque. */
    private fun reset() {
        try { TTLockClient.getDefault().stopBTService() } catch (_: Throwable) {}
        ready = false
    }

    fun hasLockData(ctx: Context) = lockData(ctx).isNotEmpty()

    /** Devuelve null si abrió, o un texto con el motivo del fallo. */
    suspend fun unlock(ctx: Context): String? {
        val data = lockData(ctx)
        if (data.isEmpty()) return "sin lockData en el reloj"
        return try {
            prepare(ctx)
            mutex.withLock {
              val t0 = SystemClock.elapsedRealtime()
              withTimeoutOrNull(12_000) {
                suspendCancellableCoroutine<String> { cont ->
                    TTLockClient.getDefault().controlLock(ControlAction.UNLOCK, data, object : ControlLockCallback {
                        override fun onControlLockSuccess(result: ControlLockResult) {
                            Log.d(TAG, "Directo: confirmación OK a los ${SystemClock.elapsedRealtime() - t0} ms (activa=${cont.isActive})")
                            if (cont.isActive) cont.resume(OK)
                        }
                        override fun onFail(error: LockError) {
                            Log.d(TAG, "Directo: onFail ${error.description} a los ${SystemClock.elapsedRealtime() - t0} ms")
                            if (cont.isActive) cont.resume(error.description)
                        }
                    })
                }
            } ?: TIMEOUT.also { Log.d(TAG, "Directo: sin confirmación tras 12 s; reiniciando SDK"); reset() }
            }.let { if (it == OK) null else it }
        } catch (e: Throwable) {
            "excepción: ${e.javaClass.simpleName} ${e.message}"
        }
    }

    /** Lee el porcentaje de batería de la cerradura (null si no se pudo). Debe llamarse DESPUÉS de abrir. */
    suspend fun battery(ctx: Context): Int? {
        val data = lockData(ctx)
        if (data.isEmpty()) return null
        return try {
            mutex.withLock {
                val r = withTimeoutOrNull(6_000) {
                    suspendCancellableCoroutine<Int> { cont ->
                        TTLockClient.getDefault().getBatteryLevel(data, object : GetBatteryLevelCallback {
                            override fun onGetBatteryLevelSuccess(electricQuantity: Int) {
                                Log.d(TAG, "Batería de la cerradura: $electricQuantity%")
                                if (cont.isActive) cont.resume(electricQuantity)
                            }
                            override fun onFail(error: LockError) {
                                Log.d(TAG, "Batería: onFail ${error.description}")
                                if (cont.isActive) cont.resume(-1)
                            }
                        })
                    }
                }
                if (r == null) { Log.d(TAG, "Batería: sin respuesta; reiniciando SDK"); reset() }
                r?.takeIf { it >= 0 }
            }
        } catch (e: Throwable) { null }
    }
}
