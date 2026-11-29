package com.example.ttlockwatch

import android.content.Context
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import android.content.Intent
import androidx.compose.runtime.*
import androidx.lifecycle.lifecycleScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Text
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

enum class Estado(val titulo: String, val color: Long) {
    REPOSO("Abrir", 0xFF1E88E5),
    ESPERANDO("Abriendo…", 0xFFF9A825),
    ABIERTO("¡Abierto!", 0xFF2E7D32),
    ERROR("Error", 0xFFC62828),
}

/** true: al lanzar la app (botón físico, esfera) abre directamente, sin tocar la pantalla. */
private const val AUTO_ABRIR = true

class MainActivity : ComponentActivity(), MessageClient.OnMessageReceivedListener {
    private var estado by mutableStateOf(Estado.REPOSO)
    private var detalle by mutableStateOf("")

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != "/result") return
        val msg = String(event.data)
        if (msg == "ok") { estado = Estado.ABIERTO; detalle = "" }
        else { estado = Estado.ERROR; detalle = msg.removePrefix("error:").trim() }
        vibrar(if (estado == Estado.ABIERTO) 150 else 400)
    }

    private fun vibrar(ms: Long) {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    /** Envía la orden al móvil. Solo actúa si el botón está en reposo. */
    private fun abrir() {
        if (estado != Estado.REPOSO) return
        lifecycleScope.launch {
            try {
                val nodes = Wearable.getNodeClient(this@MainActivity).connectedNodes.await()
                if (nodes.isEmpty()) { estado = Estado.ERROR; detalle = "Sin móvil"; return@launch }
                estado = Estado.ESPERANDO
                nodes.forEach {
                    Wearable.getMessageClient(this@MainActivity).sendMessage(it.id, "/unlock", ByteArray(0)).await()
                }
            } catch (e: Exception) { estado = Estado.ERROR; detalle = "Fallo envío" }
        }
    }

    // Si la app ya estaba abierta y se vuelve a lanzar (botón físico / esfera), abrir de nuevo.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (AUTO_ABRIR) abrir()
    }

    override fun onResume() { super.onResume(); Wearable.getMessageClient(this).addListener(this) }
    override fun onPause() { super.onPause(); Wearable.getMessageClient(this).removeListener(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && AUTO_ABRIR) abrir()   // lanzar la app = abrir la puerta
        setContent {

            // Si el móvil no responde en 12 s, mostrar error.
            LaunchedEffect(estado) {
                when (estado) {
                    Estado.ESPERANDO -> { delay(12_000); if (estado == Estado.ESPERANDO) { estado = Estado.ERROR; detalle = "Sin respuesta" } }
                    Estado.ABIERTO, Estado.ERROR -> { delay(3_000); estado = Estado.REPOSO; detalle = "" }
                    else -> {}
                }
            }

            Button(
                onClick = { abrir() },
                modifier = Modifier.fillMaxSize().padding(6.dp),
                colors = ButtonDefaults.buttonColors(backgroundColor = Color(estado.color), contentColor = Color.White),
            ) {
                androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(estado.titulo, fontSize = 28.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    if (detalle.isNotEmpty()) Text(detalle, fontSize = 14.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
