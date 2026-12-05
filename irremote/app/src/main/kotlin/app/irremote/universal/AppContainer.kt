package app.irremote.universal

import android.content.Context
import app.irremote.universal.data.AppRepository
import app.irremote.universal.data.ConsumerIrTransmitter
import app.irremote.universal.data.IrTransmitter
import app.irremote.universal.data.JsonFileStore
import app.irremote.universal.domain.IrSender
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Hand-written service locator holding the app-wide singletons. */
class AppContainer(application: Context) {
    val appContext: Context = application.applicationContext

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val transmitter: IrTransmitter = ConsumerIrTransmitter(appContext)

    val repository: AppRepository =
        AppRepository(JsonFileStore(File(appContext.filesDir, "irremote-data.json")), appScope)

    val sender: IrSender = IrSender(transmitter)
}
