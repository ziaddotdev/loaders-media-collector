package com.loadz.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface LoadersRoute {
  @Serializable data object Home : LoadersRoute
  @Serializable data object Downloads : LoadersRoute
  @Serializable data object Settings : LoadersRoute
  @Serializable data object SettingsAppearance : LoadersRoute
  @Serializable data object SettingsDownloads : LoadersRoute
  @Serializable data object SettingsUpdates : LoadersRoute
  @Serializable data object SettingsComponents : LoadersRoute
  @Serializable data object SettingsAdvanced : LoadersRoute
  @Serializable data object SettingsBrowser : LoadersRoute
  @Serializable data object SettingsAbout : LoadersRoute
  @Serializable data object AppUpdate : LoadersRoute
  @Serializable data object Diagnostics : LoadersRoute
  @Serializable data object Licenses : LoadersRoute
  @Serializable data object Support : LoadersRoute
  @Serializable data object Browser : LoadersRoute
  @Serializable data object BrowserHistory : LoadersRoute
  @Serializable data object BrowserBookmarks : LoadersRoute

  /** In-app player for one downloaded file, resolved from its download record. */
  @Serializable data class Player(val taskId: String) : LoadersRoute
}
