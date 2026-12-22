package com.loadz.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.ui.theme.PillShape

/** Skeleton placeholder block using theme surfaceContainerHighest alpha pulse (flat, no hardcoded colors). */
@Composable
fun LoadersSkeletonBlock(
  modifier: Modifier = Modifier,
  shape: Shape = MaterialTheme.shapes.small,
  reduceMotion: Boolean = rememberReduceMotion(),
) {
  val base = MaterialTheme.colorScheme.surfaceContainerHighest
  val alpha = if (reduceMotion) {
    0.6f
  } else {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val animated by transition.animateFloat(
      initialValue = 0.35f,
      targetValue = 0.75f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "skeletonAlpha",
    )
    animated
  }
  Box(
    modifier = modifier
      .clip(shape)
      .background(base.copy(alpha = alpha)),
  )
}

@Composable
fun LoadersSkeletonTaskCard(
  modifier: Modifier = Modifier,
  reduceMotion: Boolean = rememberReduceMotion(),
) {
  LoadersCard(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.padding(LoadersSpacing.sm),
      horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      LoadersSkeletonBlock(
        modifier = Modifier.size(56.dp),
        shape = MaterialTheme.shapes.medium,
        reduceMotion = reduceMotion,
      )
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
      ) {
        LoadersSkeletonBlock(
          modifier = Modifier
            .fillMaxWidth(0.7f)
            .height(14.dp),
          reduceMotion = reduceMotion,
        )
        LoadersSkeletonBlock(
          modifier = Modifier
            .fillMaxWidth(0.4f)
            .height(11.dp),
          reduceMotion = reduceMotion,
        )
        LoadersSkeletonBlock(
          modifier = Modifier
            .fillMaxWidth()
            .height(6.dp),
          shape = PillShape,
          reduceMotion = reduceMotion,
        )
      }
    }
  }
}

/** Unified status pill badge: icon + text using theme colors with zero elevation. */
@Composable
fun LoadersStatusPill(
  text: String,
  icon: ImageVector,
  modifier: Modifier = Modifier,
  container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
  content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
  Surface(
    color = container,
    shape = PillShape,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = modifier,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = LoadersSpacing.xs, vertical = LoadersSpacing.xxs),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xxs),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = content,
        modifier = Modifier.size(14.dp),
      )
      Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** Failure summary card showing human-readable reason + Retry and optional Details action. */
@Composable
fun LoadersFailureCard(
  reason: String,
  onRetry: () -> Unit,
  modifier: Modifier = Modifier,
  onDetails: (() -> Unit)? = null,
) {
  Surface(
    color = MaterialTheme.colorScheme.errorContainer,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(LoadersSpacing.sm),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Text(
        text = reason,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onErrorContainer,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs)) {
        FilledTonalButton(
          onClick = onRetry,
          shape = PillShape,
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(stringResource(R.string.action_retry))
        }
        if (onDetails != null) {
          TextButton(
            onClick = onDetails,
            modifier = Modifier.heightIn(min = 48.dp),
          ) {
            Text(stringResource(R.string.task_details))
          }
        }
      }
    }
  }
}
