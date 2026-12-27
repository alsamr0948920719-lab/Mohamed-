package com.example

import android.app.Application
import com.example.core.TelemetryHub

class AstraPulseApp : Application() {
    lateinit var telemetryHub: TelemetryHub
        private set

    override fun onCreate() {
        super.onCreate()
        telemetryHub = TelemetryHub(this)
    }
}
