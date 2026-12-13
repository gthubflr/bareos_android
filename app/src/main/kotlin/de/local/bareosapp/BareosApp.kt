package de.local.bareosapp

import android.app.Application
import de.local.bareosapp.data.AppGraph

class BareosApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppGraph.init(this)
    }
}
