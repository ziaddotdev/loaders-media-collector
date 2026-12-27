package com.loadz.ui.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.loadz.domain.model.ThemeMode


/** The colour for accent text and icons, as opposed to the yellow that fills a button. */
val LocalAccentContent = staticCompositionLocalOf { AccentContentLight }

/** `MaterialTheme.accentContent` reads the accent that stays readable on the current surface. */
val MaterialTheme.accentContent: Color
  @Composable
  @ReadOnlyComposable
  get() = LocalAccentContent.current

val LoadersDarkColorScheme = darkColorScheme(
  primary = PrimaryDark,
  onPrimary = OnPrimaryDark,
  primaryContainer = PrimaryContainerDark,
  onPrimaryContainer = OnPrimaryContainerDark,
  secondary = SecondaryDark,
  onSecondary = OnSecondaryDark,
  secondaryContainer = SecondaryContainerDark,
  onSecondaryContainer = OnSecondaryContainerDark,
  tertiary = TertiaryDark,
  onTertiary = OnTertiaryDark,
  tertiaryContainer = TertiaryContainerDark,
  onTertiaryContainer = OnTertiaryContainerDark,
  background = BackgroundDark,
  onBackground = OnBackgroundDark,
  surface = SurfaceDark,
  onSurface = OnSurfaceDark,
  surfaceVariant = SurfaceVariantDark,
  onSurfaceVariant = OnSurfaceVariantDark,
  surfaceContainerLowest = SurfaceContainerLowestDark,
  surfaceContainerLow = SurfaceContainerLowDark,
  surfaceContainer = SurfaceContainerDark,
  surfaceContainerHigh = SurfaceContainerHighDark,
  surfaceContainerHighest = SurfaceContainerHighestDark,
  outline = OutlineDark,
  outlineVariant = OutlineVariantDark,
  error = ErrorDark,
  onError = OnErrorDark,
  errorContainer = ErrorContainerDark,
  onErrorContainer = OnErrorContainerDark,
)

val LoadersLightColorScheme = lightColorScheme(
  primary = PrimaryLight,
  onPrimary = OnPrimaryLight,
  primaryContainer = PrimaryContainerLight,
  onPrimaryContainer = OnPrimaryContainerLight,
  secondary = SecondaryLight,
  onSecondary = OnSecondaryLight,
  secondaryContainer = SecondaryContainerLight,
  onSecondaryContainer = OnSecondaryContainerLight,
  tertiary = TertiaryLight,
  onTertiary = OnTertiaryLight,
  tertiaryContainer = TertiaryContainerLight,
  onTertiaryContainer = OnTertiaryContainerLight,
  background = BackgroundLight,
  onBackground = OnBackgroundLight,
  surface = SurfaceLight,
  onSurface = OnSurfaceLight,
  surfaceVariant = SurfaceVariantLight,
  onSurfaceVariant = OnSurfaceVariantLight,
  surfaceContainerLowest = SurfaceContainerLowestLight,
  surfaceContainerLow = SurfaceContainerLowLight,
  surfaceContainer = SurfaceContainerLight,
  surfaceContainerHigh = SurfaceContainerHighLight,
  surfaceContainerHighest = SurfaceContainerHighestLight,
  outline = OutlineLight,
  outlineVariant = OutlineVariantLight,
  error = ErrorLight,
  onError = OnErrorLight,
  errorContainer = ErrorContainerLight,
  onErrorContainer = OnErrorContainerLight,
)

val LoadersShapes = Shapes(
  extraSmall = RoundedCornerShape(10.dp),
  small = RoundedCornerShape(16.dp),
  medium = RoundedCornerShape(22.dp),
  large = RoundedCornerShape(28.dp),
  extraLarge = RoundedCornerShape(34.dp),
)

/** Pill shape for M3 buttons, chips, and status badges. */
val PillShape = RoundedCornerShape(50)

val LocalIsDarkTheme = staticCompositionLocalOf { false }

@Composable
fun LoadersTheme(
  themeMode: ThemeMode = ThemeMode.SYSTEM,
  dynamicColor: Boolean = false,
  animateThemeSwitch: Boolean = false,
  content: @Composable () -> Unit,
) {
  val useDark = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
  }

  val targetScheme = when {
    dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
      val context = LocalContext.current
      if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    useDark -> LoadersDarkColorScheme
    else -> LoadersLightColorScheme
  }

  val colorScheme = if (animateThemeSwitch) {
    animatedColorScheme(targetScheme)
  } else {
    targetScheme
  }

  val accentContent = if (useDark) AccentContentDark else AccentContentLight

  CompositionLocalProvider(
    LocalIsDarkTheme provides useDark,
    LocalAccentContent provides accentContent,
  ) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = LoadersTypography,
      shapes = LoadersShapes,
      content = content,
    )
  }
}

@Composable
private fun animatedColorScheme(target: ColorScheme): ColorScheme {
  val spec = tween<Color>(durationMillis = 220)
  val primary by animateColorAsState(target.primary, spec, label = "primary")
  val onPrimary by animateColorAsState(target.onPrimary, spec, label = "onPrimary")
  val secondary by animateColorAsState(target.secondary, spec, label = "secondary")
  val onSecondary by animateColorAsState(target.onSecondary, spec, label = "onSecondary")
  val tertiary by animateColorAsState(target.tertiary, spec, label = "tertiary")
  val outline by animateColorAsState(target.outline, spec, label = "outline")
  val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "outlineVariant")
  val error by animateColorAsState(target.error, spec, label = "error")
  val background by animateColorAsState(target.background, spec, label = "background")
  val onBackground by animateColorAsState(target.onBackground, spec, label = "onBackground")
  val surface by animateColorAsState(target.surface, spec, label = "surface")
  val onSurface by animateColorAsState(target.onSurface, spec, label = "onSurface")
  val surfaceContainerLowest by animateColorAsState(target.surfaceContainerLowest, spec, label = "surfaceLowest")
  val surfaceContainerLow by animateColorAsState(target.surfaceContainerLow, spec, label = "surfaceLow")
  val surfaceContainer by animateColorAsState(target.surfaceContainer, spec, label = "surfaceMed")
  val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "surfaceHigh")
  val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, spec, label = "surfaceHighest")
  return target.copy(
    primary = primary,
    onPrimary = onPrimary,
    secondary = secondary,
    onSecondary = onSecondary,
    tertiary = tertiary,
    outline = outline,
    outlineVariant = outlineVariant,
    error = error,
    background = background,
    onBackground = onBackground,
    surface = surface,
    onSurface = onSurface,
    surfaceContainerLowest = surfaceContainerLowest,
    surfaceContainerLow = surfaceContainerLow,
    surfaceContainer = surfaceContainer,
    surfaceContainerHigh = surfaceContainerHigh,
    surfaceContainerHighest = surfaceContainerHighest,
  )
}
