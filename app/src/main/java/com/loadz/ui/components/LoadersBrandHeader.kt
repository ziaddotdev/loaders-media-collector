package com.loadz.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loadz.R
import com.loadz.domain.model.ThemeMode
import com.loadz.ui.theme.BrandDisplayFont
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent

/**
 * The LOADERS mark on its own, no name beside it: what the top bar of the home screen shows.
 * The app name stays as the content description so the mark is still announced.
 */
/**
 * The LOADERS lockup: the mark with the name beside it, centred as one piece. The name stays
 * LOADERS in every language, the way a brand name does.
 */
@Composable
fun LoadersBrandLockup(
  modifier: Modifier = Modifier,
  markSize: Dp = 36.dp,
) {
  // The lockup is a fixed piece of branding: the mark on the left and the name to its right, in
  // every language. Only the top bar around it follows the screen direction.
  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Row(
      modifier = modifier.testTag("loaders_brand_lockup"),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      LoadersBrandMark(size = markSize, tint = MaterialTheme.accentContent)
      Text(
        text = stringResource(R.string.brand_lockup_name),
        fontFamily = BrandDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        letterSpacing = 1.2.sp,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.testTag("loaders_brand_name"),
      )
    }
  }
}

@Composable
fun LoadersBrandMark(
  modifier: Modifier = Modifier,
  size: Dp = 32.dp,
  tint: Color = MaterialTheme.colorScheme.onSurface,
) {
  Icon(
    painter = painterResource(R.drawable.ic_loaders_symbol),
    contentDescription = stringResource(R.string.app_name),
    tint = tint,
    modifier = modifier
      .size(size)
      .testTag("loaders_brand_mark"),
  )
}

@Composable
fun LoadersWordmark(
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier.testTag("loaders_wordmark"),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = stringResource(R.string.brand_wordmark),
      fontFamily = BrandDisplayFont,
      fontWeight = FontWeight.Bold,
      fontSize = 22.sp,
      letterSpacing = 1.2.sp,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      softWrap = false,
    )

    // Small separate yellow accent badge
    Surface(
      color = MaterialTheme.accentContent,
      shape = PillShape,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
    ) {
      Text(
        text = stringResource(R.string.brand_tagline),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSecondary,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
      )
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun LoadersWordmarkLightPreview() {
  LoadersTheme(themeMode = ThemeMode.LIGHT) {
    LoadersWordmark(modifier = Modifier.padding(16.dp))
  }
}

@Preview(showBackground = true)
@Composable
private fun LoadersWordmarkDarkPreview() {
  LoadersTheme(themeMode = ThemeMode.DARK) {
    Surface(color = MaterialTheme.colorScheme.background) {
      LoadersWordmark(modifier = Modifier.padding(16.dp))
    }
  }
}
