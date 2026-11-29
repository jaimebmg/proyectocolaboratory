package com.example.ttlockwatch

import android.os.Looper
import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Recibe "/unlock" desde el reloj, abre la cerradura y responde "/result" al reloj.
 * Espera a que la cerradura conteste (máx. 15 s) para que Android no cierre el servicio antes.
 */
class UnlockService : WearableListenerService() {

    private fun responder(node: String, payload: String) {
        Log.d("TTLockWatch", "Respondiendo al reloj: $payload")
        Wearable.getMessageClient(applicationContext).sendMessage(node, "/result", payload.toByteArray())
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != "/unlock") return
        val node = event.sourceNodeId
        Log.d("TTLockWatch", "Orden recibida del reloj")

        // Esperar solo si no estamos en el hilo principal (si no, se bloquearía la app).
        val puedeEsperar = Looper.myLooper() != Looper.getMainLooper()
        val latch = CountDownLatch(1)
        var payload = "error: la cerradura no respondió"

        TtlockController.unlock(applicationContext) { msg ->
            payload = if (msg == "Abierto") "ok" else "error: $msg"
            if (puedeEsperar) latch.countDown() else responder(node, payload)
        }

        if (puedeEsperar) {
            if (!latch.await(15, TimeUnit.SECONDS)) {
                Log.d("TTLockWatch", "Sin confirmación de la cerradura; reiniciando el SDK")
                TtlockController.reset()
            }
            responder(node, payload)
        }
    }
}
