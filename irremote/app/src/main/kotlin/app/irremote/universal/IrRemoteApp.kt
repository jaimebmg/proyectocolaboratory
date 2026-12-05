package app.irremote.universal

import android.app.Application

class IrRemoteApp : Application() {
    /** Manual dependency injection: a single container created lazily. */
    val container: AppContainer by lazy { AppContainer(this) }
}
