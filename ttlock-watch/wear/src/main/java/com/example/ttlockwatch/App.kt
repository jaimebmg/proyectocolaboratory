package com.example.ttlockwatch

import android.app.Application

/** Arranca el SDK de TTLock en cuanto empieza el proceso, en paralelo a la creación de la pantalla. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        if (DirectLock.hasLockData(this)) DirectLock.prepare(this)
    }
}
