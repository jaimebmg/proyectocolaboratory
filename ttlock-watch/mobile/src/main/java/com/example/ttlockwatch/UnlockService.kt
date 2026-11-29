package com.example.ttlockwatch

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService

/** Recibe "/unlock" desde el reloj, abre la cerradura y responde "/result" al reloj. */
class UnlockService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != "/unlock") return
        val ctx = applicationContext
        val node = event.sourceNodeId
        TtlockController.unlock(ctx) { msg ->
            val payload = if (msg == "Abierto") "ok" else "error: $msg"
            Wearable.getMessageClient(ctx).sendMessage(node, "/result", payload.toByteArray())
        }
    }
}
