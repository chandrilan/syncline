package io.github.chandrilan.syncline.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri
import io.github.chandrilan.syncline.engine.storage.insist
import io.github.chandrilan.syncline.ui.more.Permission
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** What Android allows right now. The user can change it at any time. */
fun granted(context: Context): Set<Permission> = setOfNotNull(
    Permission.Files.takeIf { Environment.isExternalStorageManager() },
    Permission.Notifications.takeIf { context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() },
    Permission.Battery.takeIf { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) },
)

/** The page of Android where [permission] is given or taken back. */
// Meant for Google Play, which this app is not made for. A backup tool that Android stops halfway is of no use.
@SuppressLint("BatteryLife")
fun Context.openPermission(permission: Permission, isGranted: Boolean) {
    val self = "package:$packageName".toUri()
    val page = when (permission) {
        Permission.Files -> Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, self)
        Permission.Notifications -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        Permission.Battery -> if (isGranted) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) else Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, self)
    }
    try {
        startActivity(page)
    } catch (_: ActivityNotFoundException) {
        // Some phones leave these pages out.
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, self))
    }
}

/** Whether Android has to be asked before the app may reach [host], which is so for the home network from Android 17 on. */
suspend fun Context.needsLocalNetwork(host: String?): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN && host != null &&
        checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED && isAtHome(host, isNear = ::isNear)

/**
 * Whether [address] is in the same network as the phone, with no router in between. With IPv6 a server at home has a public
 * address, which does not look like home. Android blocks the way there nevertheless, and does not say so.
 */
private fun Context.isNear(address: InetAddress): Boolean {
    val manager = getSystemService(ConnectivityManager::class.java)
    return manager.getLinkProperties(manager.activeNetwork)?.routes.orEmpty().any { !it.hasGateway() && !it.isDefaultRoute && it.matches(address) }
}

/** Gives up when the name cannot be found soon. Whoever asked then goes on and finds out what is wrong. */
suspend fun isAtHome(
    host: String, patience: Duration = 3.seconds, isNear: (InetAddress) -> Boolean = { false }, lookup: (String) -> Array<InetAddress> = InetAddress::getAllByName,
): Boolean {
    val name = host.trim('[', ']')
    if (name.endsWith(".local", ignoreCase = true) || '.' !in name && ':' !in name) return true
    return try {
        withTimeoutOrNull(patience * 4) { insist(patience) { lookup(name) } }.orEmpty().any { address ->
            val unique = address is Inet6Address && (address.address[0].toInt() and 0xfe) == 0xfc
            address.isSiteLocalAddress || address.isLinkLocalAddress || unique || isNear(address)
        }
    } catch (_: UnknownHostException) {
        false
    }
}
