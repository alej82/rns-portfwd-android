package io.areche.portfwd

import android.app.Application

class PortfwdApplication : Application() {
    lateinit var host: EngineHost
        private set

    override fun onCreate() {
        super.onCreate()
        host = EngineHost(this)
        host.start()
    }
}
