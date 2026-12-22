package io.github.chandrilan.syncline.state

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Network and charger, only watched while somebody looks. */
fun conditions(context: Context): Flow<Conditions> = combine(network(context), charging(context)) { (online, unmetered), charging ->
    Conditions(online, unmetered, charging)
}.distinctUntilChanged()

private fun network(context: Context): Flow<Pair<Boolean, Boolean>> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            trySend(true to capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
        }

        override fun onLost(network: Network) {
            trySend(false to false)
        }
    }
    // At once: nothing is shown before the first answer, and Android may take its time with the callback.
    val now = manager.getNetworkCapabilities(manager.activeNetwork)
    trySend((now != null) to (now?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true))
    manager.registerDefaultNetworkCallback(callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}

private fun charging(context: Context): Flow<Boolean> = callbackFlow {
    val battery = context.getSystemService(BatteryManager::class.java)
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trySend(battery.isCharging)
        }
    }
    trySend(battery.isCharging)
    context.registerReceiver(
        receiver,
        IntentFilter().apply {
            addAction(BatteryManager.ACTION_CHARGING)
            addAction(BatteryManager.ACTION_DISCHARGING)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        },
        Context.RECEIVER_NOT_EXPORTED,
    )
    awaitClose { context.unregisterReceiver(receiver) }
}
