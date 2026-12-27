package com.loadz.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.loadz.R

/**
 * The engine's wordmark, drawn from the vector so the letterforms are the same everywhere and no
 * font is loaded at runtime. The night variant is a separate resource with the same name, so the
 * ink follows the theme without a tint.
 *
 * The vector's viewport is the exact ink box (1060.28 x 94), so the height follows from the width
 * and there is no padding to compensate for.
 */
@Composable
fun RockyEngineWordmark(
  modifier: Modifier = Modifier,
  width: Dp = 120.dp,
) {
  Image(
    painter = painterResource(R.drawable.ic_rocky_engine_wordmark),
    contentDescription = "Rocky Engine",
    modifier = modifier
      .width(width)
      .height(width * (94f / 1060.28f)),
  )
}
