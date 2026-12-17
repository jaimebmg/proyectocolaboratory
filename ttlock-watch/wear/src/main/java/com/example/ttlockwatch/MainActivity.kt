package com.example.ttlockwatch

import android.content.Context
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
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
    SIN_CONFIRMAR("¿Abrió?", 0xFF6A1B9A),
    ERROR("Error", 0xFFC62828),
}

/** true: al lanzar la app (botón físico, esfera) abre directamente, sin tocar la pantalla. */
private const val AUTO_ABRIR = true

/** Por debajo de este porcentaje el reloj avisa de batería baja. */
private const val BATERIA_BAJA = 20

class MainActivity : ComponentActivity(), MessageClient.OnMessageReceivedListener {
    private var estado by mutableStateOf(Estado.REPOSO)
    private var detalle by mutableStateOf("")
    private var errorDirecto = ""
    private val tActividad = SystemClock.elapsedRealtime()

    /** Registra cuánto ha pasado desde que se lanzó la app (diagnóstico de latencia). */
    private fun marca(texto: String) {
        val ahora = SystemClock.elapsedRealtime()
        Log.d("TTLockWatch", "$texto: ${ahora - tActividad} ms desde la pantalla, ${ahora - Process.getStartElapsedRealtime()} ms desde el inicio del proceso")
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != "/result") return
        val msg = String(event.data)
        if (msg == "ok") { estado = Estado.ABIERTO; detalle = "vía móvil" }
        else {
            estado = Estado.ERROR
            detalle = "móvil: " + msg.removePrefix("error:").trim() +
                if (errorDirecto.isNotEmpty()) " | directo: $errorDirecto" else ""
        }
        vibrar(if (estado == Estado.ABIERTO) 150 else 400)
    }

    private fun vibrar(ms: Long) {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    /** Intenta abrir directo desde el reloj; si falla (o no hay lockData), lo pide al móvil. */
    private fun abrir() {
        if (estado != Estado.REPOSO) return
        lifecycleScope.launch {
            estado = Estado.ESPERANDO
            detalle = ""
            errorDirecto = ""
            if (DirectLock.hasLockData(this@MainActivity)) {
                val err = DirectLock.unlock(this@MainActivity)
                if (err == null) {
                    estado = Estado.ABIERTO; detalle = "directo"; vibrar(150)
                    marca("Abierto")
                    // Con la puerta ya abierta, consultar la batería de la cerradura (solo en la app).
                    val bateria = DirectLock.battery(this@MainActivity)
                    if (bateria != null && estado == Estado.ABIERTO) {
                        if (bateria < BATERIA_BAJA) { detalle = "⚠ batería baja: $bateria%"; vibrar(500) }
                        else detalle = "directo · batería $bateria%"
                    }
                    return@launch
                }
                if (err == DirectLock.TIMEOUT) {
                    // La orden se envió pero la cerradura no confirmó: no reintentar (evita órdenes duplicadas).
                    estado = Estado.SIN_CONFIRMAR; detalle = "sin confirmación"; vibrar(250); return@launch
                }
                Log.d("TTLockWatch", "Directo falló ($err); probando vía móvil")
                errorDirecto = err
                delay(2_000)   // dar tiempo a que termine cualquier orden pendiente con la cerradura
            }
            try {
                val nodes = Wearable.getNodeClient(this@MainActivity).connectedNodes.await()
                if (nodes.isEmpty()) { estado = Estado.ERROR; detalle = "Sin móvil"; return@launch }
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

    private fun pedirPermisos() {
        val faltan = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.ACCESS_FINE_LOCATION)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (faltan.isNotEmpty()) requestPermissions(faltan.toTypedArray(), 1)
    }

    /** Recupera el lockData que el móvil haya enviado antes (por si el reloj no estaba conectado). */
    private fun sincronizarLockData() {
        Wearable.getDataClient(this).dataItems.addOnSuccessListener { items ->
            for (item in items) {
                if (item.uri.path == "/lock") {
                    com.google.android.gms.wearable.DataMapItem.fromDataItem(item).dataMap
                        .getString("lockData")?.takeIf { it.isNotEmpty() }?.let { DirectLock.save(this, it) }
                }
            }
            items.release()
        }
    }

    override fun onResume() { super.onResume(); Wearable.getMessageClient(this).addListener(this) }
    override fun onPause() { super.onPause(); Wearable.getMessageClient(this).removeListener(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pedirPermisos()
        if (!DirectLock.hasLockData(this)) sincronizarLockData()   // solo si aún no hay lockData; las actualizaciones llegan por LockDataService
        if (savedInstanceState == null && AUTO_ABRIR) abrir()   // lanzar la app = abrir la puerta
        setContent {

            // Si el móvil no responde en 12 s, mostrar error.
            LaunchedEffect(estado) {
                when (estado) {
                    Estado.ESPERANDO -> { delay(25_000); if (estado == Estado.ESPERANDO) { estado = Estado.ERROR; detalle = "Sin respuesta" } }
                    Estado.ABIERTO -> { delay(5_000); estado = Estado.REPOSO; detalle = "" }   // más tiempo para ver la batería
                    Estado.ERROR, Estado.SIN_CONFIRMAR -> { delay(3_000); estado = Estado.REPOSO; detalle = "" }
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
