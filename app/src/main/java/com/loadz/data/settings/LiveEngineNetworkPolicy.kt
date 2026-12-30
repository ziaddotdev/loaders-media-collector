package com.loadz.data.settings

import com.loadz.engine.network.EngineNetworkPolicy
import com.loadz.engine.network.EngineNetworkPolicyProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Keeps the engine's copy of the proxy and speed settings up to date.
 *
 * The engine asks for the policy while it builds a command line, which is not a suspend point, so
 * the value is a snapshot that a collector keeps fresh. One app-lifetime collector is cheaper than
 * a DataStore read per request, and a change still lands on the next download.
 */
class LiveEngineNetworkPolicy(
  private val settingsDataStore: SettingsDataStore,
) : EngineNetworkPolicyProvider {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  @Volatile
  private var snapshot: EngineNetworkPolicy = EngineNetworkPolicy.OFF

  init {
    scope.launch {
      settingsDataStore.settingsFlow.collect { settings ->
        snapshot = EngineNetworkPolicy(
          proxyUrl = settings.proxyUrl,
          limitRateKbps = settings.speedLimitKbps,
        )
      }
    }
  }

  override fun current(): EngineNetworkPolicy = snapshot
}
