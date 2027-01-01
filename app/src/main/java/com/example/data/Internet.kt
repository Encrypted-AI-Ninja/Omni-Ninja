package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Whether the phone gets through to the internet. A Wi-Fi that leads nowhere does not count. */
class Internet(context: Context) {
    private val networks = context.getSystemService(ConnectivityManager::class.java)

    val isReachable: Boolean
        get() = networks.activeNetwork?.let(networks::getNetworkCapabilities).leadsOut()

    /** Starts with what is true now. */
    val changes: Flow<Boolean> = callbackFlow {
        val listener = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, abilities: NetworkCapabilities) {
                trySend(abilities.leadsOut())
            }

            override fun onLost(network: Network) {
                trySend(false)
            }
        }
        trySend(isReachable)
        networks.registerDefaultNetworkCallback(listener)
        awaitClose { networks.unregisterNetworkCallback(listener) }
    }.distinctUntilChanged()

    private fun NetworkCapabilities?.leadsOut() =
        this != null && hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
