package de.local.bareosapp.data

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import de.local.bareos.core.api.FilesApi
import de.local.bareos.core.api.JobsApi
import de.local.bareos.core.api.ResourcesApi
import de.local.bareos.core.api.RestoreApi
import de.local.bareos.core.protocol.DirectorConnection
import de.local.bareos.core.session.DirectorSession
import de.local.bareos.core.session.ServerConfig

object AppGraph {
    lateinit var store: SecureConfigStore
        private set
    @Volatile private var current: DirectorSession? = null
    var config: ServerConfig? = null
        private set

    fun init(app: Application) {
        store = SecureConfigStore(app)
        // Netzwechsel (WLAN/VPN/Mobilfunk): alte Verbindung nicht weiterverwenden.
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    private var last: Network? = null
                    override fun onAvailable(network: Network) {
                        // Der erste Aufruf meldet nur das schon bestehende Netz.
                        if (last != null && last != network) current?.abort() else invalidate()
                        last = network
                    }
                    override fun onLost(network: Network) {
                        current?.abort()
                    }
                })
        }
    }

    fun use(newConfig: ServerConfig?) {
        current?.close()
        config = newConfig
        current = newConfig?.let { c -> newSession(c) }
    }

    fun newSession(c: ServerConfig = config!!) = DirectorSession { DirectorConnection.open(c) }

    fun invalidate() {
        current?.invalidate()
    }

    fun session(): DirectorSession = current ?: error("nicht eingerichtet")
    fun jobs() = JobsApi(session())
    fun restore() = RestoreApi(session())
    fun resources() = ResourcesApi(session())
    fun files() = FilesApi(session())
}
