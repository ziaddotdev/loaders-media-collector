package com.loadz.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

class NetworkMonitor(context: Context) {
  private val connectivityManager =
    context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

  fun isOnline(): Boolean {
    val network = connectivityManager.activeNetwork ?: return false
    val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
    val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    val hasValidatedOrActiveTransport = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
      caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
      caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
      caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
      caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    return hasInternet && hasValidatedOrActiveTransport
  }

  fun isUnmeteredWifi(): Boolean {
    val network = connectivityManager.activeNetwork ?: return false
    val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
    val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    val notMetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    val isWifiOrEthernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
      caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    return hasInternet && (notMetered || isWifiOrEthernet)
  }

  /**
   * Waits until a usable connection is back, or [timeoutMs] passes. Returns whether the device is
   * online at that point.
   *
   * A dropped connection used to be answered with a 1.5s and then a 3.5s retry, so a download died
   * five seconds into a tunnel or a lift. This waits on the platform's own callback instead, and
   * the .part files stay on disk the whole time, so the download continues where it stopped.
   */
  suspend fun awaitOnline(timeoutMs: Long): Boolean {
    if (isOnline()) return true
    val signals = Channel<Unit>(Channel.CONFLATED)
    val callback = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        signals.trySend(Unit)
      }

      override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
        signals.trySend(Unit)
      }
    }
    val registered = runCatching {
      connectivityManager.registerDefaultNetworkCallback(callback)
    }.isSuccess
    if (!registered) return pollUntilOnline(timeoutMs)
    return try {
      withTimeoutOrNull(timeoutMs) {
        while (!isOnline()) {
          signals.receive()
        }
        true
      } ?: false
    } finally {
      runCatching { connectivityManager.unregisterNetworkCallback(callback) }
    }
  }

  /**
   * Reports every time a connection becomes usable again, for work that should start on its own
   * when the network returns rather than wait for the user to press something.
   *
   * Returns a handle that stops the watch, or null when the platform would not register it.
   */
  fun watchAvailability(onAvailable: () -> Unit): AutoCloseable? {
    val callback = object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        onAvailable()
      }

      override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
        if (isOnline()) onAvailable()
      }
    }
    val registered = runCatching {
      connectivityManager.registerDefaultNetworkCallback(callback)
    }.isSuccess
    if (!registered) return null
    return AutoCloseable { runCatching { connectivityManager.unregisterNetworkCallback(callback) } }
  }

  private suspend fun pollUntilOnline(timeoutMs: Long): Boolean {
    val deadline = SystemClock.elapsedRealtime() + timeoutMs
    while (SystemClock.elapsedRealtime() < deadline) {
      if (isOnline()) return true
      delay(POLL_INTERVAL_MS)
    }
    return isOnline()
  }

  private companion object {
    const val POLL_INTERVAL_MS = 2_000L
  }
}
