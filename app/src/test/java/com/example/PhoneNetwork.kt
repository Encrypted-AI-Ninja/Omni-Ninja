package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import android.net.NetworkInfo.DetailedState
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

/** Switches the test phone's network on and off. */
object PhoneNetwork {
  private val networks
    get() = ApplicationProvider.getApplicationContext<Context>().getSystemService(ConnectivityManager::class.java)

  /** @param leadsOut false for a Wi-Fi without internet */
  fun connect(leadsOut: Boolean = true) {
    val abilities = ShadowNetworkCapabilities.newInstance()
    shadowOf(abilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    if (leadsOut) shadowOf(abilities).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    shadowOf(networks).setActiveNetworkInfo(mobile())
    val network = networks.activeNetwork!!
    shadowOf(networks).setNetworkCapabilities(network, abilities)
    for (listener in shadowOf(networks).networkCallbacks) listener.onCapabilitiesChanged(network, abilities)
    shadowOf(Looper.getMainLooper()).idle()
  }

  private fun mobile() =
    ShadowNetworkInfo.newInstance(DetailedState.CONNECTED, ConnectivityManager.TYPE_MOBILE, 0, true, NetworkInfo.State.CONNECTED)

  fun cut() {
    val network = networks.activeNetwork
    shadowOf(networks).setActiveNetworkInfo(null)
    if (network != null) for (listener in shadowOf(networks).networkCallbacks) listener.onLost(network)
    shadowOf(Looper.getMainLooper()).idle()
  }
}
