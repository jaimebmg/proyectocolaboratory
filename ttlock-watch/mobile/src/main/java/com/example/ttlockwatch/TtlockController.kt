package com.example.ttlockwatch

import android.content.Context
import com.ttlock.bl.sdk.api.TTLockClient
import com.ttlock.bl.sdk.callback.ControlLockCallback
import com.ttlock.bl.sdk.constant.ControlAction
import com.ttlock.bl.sdk.entity.ControlLockResult
import com.ttlock.bl.sdk.entity.LockError

/** Llamadas tomadas de ttlock/Android_SDK_Demo (UnlockActivity). El lockData ya incluye la MAC. */
object TtlockController {
    private var ready = false

    /** Libera el SDK si una orden se quedó colgada (si no, responde "only one command at a time"). */
    fun reset() {
        try { TTLockClient.getDefault().stopBTService() } catch (_: Throwable) {}
        ready = false
    }

    fun unlock(ctx: Context, report: (String) -> Unit) {
        val prefs = ctx.getSharedPreferences("lock", Context.MODE_PRIVATE)
        val lockData = prefs.getString("lockData", "").orEmpty()
        if (lockData.isEmpty()) { report("Falta lockData"); return }
        if (!ready) { TTLockClient.getDefault().prepareBTService(ctx.applicationContext); ready = true }
        TTLockClient.getDefault().controlLock(ControlAction.UNLOCK, lockData, object : ControlLockCallback {
            override fun onControlLockSuccess(result: ControlLockResult) = report("Abierto")
            override fun onFail(error: LockError) = report("Error: ${error.description}")
        })
    }
}
