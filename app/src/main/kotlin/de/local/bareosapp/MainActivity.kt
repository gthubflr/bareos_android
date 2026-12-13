package de.local.bareosapp

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.local.bareosapp.data.AppGraph
import de.local.bareosapp.ui.AppNav
import de.local.bareosapp.ui.AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Android 17+: Zugriff aufs Heimnetz muss erlaubt werden.
        val permission = "android.permission.ACCESS_LOCAL_NETWORK"
        if (Build.VERSION.SDK_INT >= 37 && checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(permission), 1)
        }
        setContent {
            AppTheme {
                Surface(Modifier.fillMaxSize()) {
                    var ready by remember { mutableStateOf(AppGraph.config != null) }
                    LaunchedEffect(Unit) {
                        if (!ready) {
                            AppGraph.store.load()?.let(AppGraph::use)
                            ready = true
                        }
                    }
                    if (ready) AppNav() else Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Nach laengerer Pause ist die Verbindung meist tot.
        AppGraph.invalidate()
    }
}
