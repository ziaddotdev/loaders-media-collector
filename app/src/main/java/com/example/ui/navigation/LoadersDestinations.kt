package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface LoadersRoute {
  @Serializable data object Home : LoadersRoute
  @Serializable data object Downloads : LoadersRoute
  @Serializable data object Settings : LoadersRoute
  @Serializable data object Licenses : LoadersRoute
  @Serializable data object Diagnostics : LoadersRoute
  @Serializable data object Browser : LoadersRoute
  @Serializable data object BrowserHistory : LoadersRoute
  @Serializable data object BrowserBookmarks : LoadersRoute
}
