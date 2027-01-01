package com.example.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.provider.Settings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Whether a VPN hides where the phone is. */
class Vpn(private val context: Context) {
    private val networks = context.getSystemService(ConnectivityManager::class.java)

    val isOn: Boolean
        get() = networks.activeNetwork?.let(networks::getNetworkCapabilities)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

    /** True if Proton's app is on this phone. */
    val hasProton: Boolean
        get() = context.packageManager.getLaunchIntentForPackage(PROTON) != null

    /** Starts with what is true now. */
    val changes: Flow<Boolean> = callbackFlow {
        val open = mutableSetOf<Network>()
        val listener = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                open += network
                trySend(true)
            }

            override fun onLost(network: Network) {
                open -= network
                trySend(open.isNotEmpty())
            }
        }
        trySend(isOn)
        // Android leaves VPNs out unless somebody asks for them.
        val tunnels = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_VPN).removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        networks.registerNetworkCallback(tunnels, listener)
        awaitClose { networks.unregisterNetworkCallback(listener) }
    }.distinctUntilChanged()

    /** Opens Proton VPN, or Android's own list of VPNs. */
    fun open() {
        val screen = context.packageManager.getLaunchIntentForPackage(PROTON) ?: Intent(Settings.ACTION_VPN_SETTINGS)
        try {
            context.startActivity(screen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object {
        const val PROTON = "ch.protonvpn.android"
    }
}
