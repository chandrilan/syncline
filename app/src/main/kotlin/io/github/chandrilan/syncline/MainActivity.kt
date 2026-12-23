package io.github.chandrilan.syncline

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chandrilan.syncline.ui.App
import io.github.chandrilan.syncline.ui.Arrival
import io.github.chandrilan.syncline.ui.theme.SynclineTheme

/** The only screen Android knows. Everything on it is drawn by [App]. */
class MainActivity : ComponentActivity() {
    private var arrival by mutableStateOf<Arrival?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Not again after Android restored the app.
        if (savedInstanceState == null) arrive(intent)
        val app = application as SynclineApp
        setContent {
            val settings by app.settings.settings.collectAsStateWithLifecycle()
            SynclineTheme(settings.brightness, settings.systemColors, settings.still) { App(app, arrival) { arrival = null } }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as SynclineApp).logins.visible.value = true
    }

    override fun onStop() {
        (application as SynclineApp).logins.visible.value = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        arrive(intent)
    }

    private fun arrive(intent: Intent) {
        arrival = intent.getLongExtra(FOLDER, 0).takeIf { it > 0 }?.let(::Arrival)
    }

    companion object {
        private const val FOLDER = "folder"

        /** Opens the app, at the page of a folder if there is one. */
        fun intent(context: Context, folder: Long? = null): Intent =
            Intent(context, MainActivity::class.java).putExtra(FOLDER, folder ?: 0).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
