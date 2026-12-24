package com.loadz.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loadz.ui.theme.LocalIsDarkTheme
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.TechnicalMonoFont

enum class LicencePillTone {
  ACCENT_GPL,
  SUCCESS,
  NEUTRAL,
}

internal fun bidiIsolateLtr(text: String): String = "\u2066$text\u2069"

@Composable
fun LicencePill(
  text: String,
  tone: LicencePillTone = LicencePillTone.NEUTRAL,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val containerColor: Color
  val contentColor: Color
  val borderColor: Color

  when (tone) {
    LicencePillTone.ACCENT_GPL -> {
      containerColor = MaterialTheme.colorScheme.secondaryContainer
      contentColor = MaterialTheme.colorScheme.onSecondaryContainer
      borderColor = if (isDark) {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
      } else {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.70f)
      }
    }
    LicencePillTone.SUCCESS -> {
      containerColor = if (isDark) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
      } else {
        MaterialTheme.colorScheme.tertiaryContainer
      }
      contentColor = if (isDark) {
        MaterialTheme.colorScheme.tertiary
      } else {
        MaterialTheme.colorScheme.onTertiaryContainer
      }
      borderColor = MaterialTheme.colorScheme.tertiary.copy(alpha = if (isDark) 0.45f else 0.35f)
    }
    LicencePillTone.NEUTRAL -> {
      containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
      contentColor = MaterialTheme.colorScheme.onSurfaceVariant
      borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
    }
  }

  Surface(
    shape = PillShape,
    color = containerColor,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    border = BorderStroke(1.dp, borderColor),
    modifier = modifier,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = if (tone == LicencePillTone.NEUTRAL) FontWeight.Medium else FontWeight.SemiBold,
      ),
      color = contentColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}

@Composable
fun LicenseSectionHeader(
  title: String,
  note: String? = null,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 4.dp, vertical = 2.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1f, fill = false),
    )
    if (!note.isNullOrBlank()) {
      Text(
        text = note,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.outline,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 8.dp),
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun LicenseRow(
  badge: String,
  name: String,
  version: String,
  purpose: String,
  licence: String,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
  versionIsLocalizedLabel: Boolean = false,
) {
  val pillTone = when {
    licence.startsWith("GPL", ignoreCase = true) -> LicencePillTone.ACCENT_GPL
    else -> LicencePillTone.NEUTRAL
  }
  val mergedDescription = "$name, $version, $licence. $purpose"

  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.70f)),
    modifier = modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .combinedClickable(
        role = Role.Button,
        onClick = onClick,
        onLongClick = onLongClick,
      )
      .semantics(mergeDescendants = true) {
        contentDescription = mergedDescription
      },
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 14.dp, vertical = 13.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(44.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(MaterialTheme.colorScheme.surfaceContainerHigh),
      ) {
        Text(
          text = bidiIsolateLtr(badge),
          fontFamily = TechnicalMonoFont,
          fontWeight = FontWeight.Medium,
          fontSize = when {
            badge.length >= 4 -> 10.5.sp
            badge.length == 3 -> 11.5.sp
            else -> 13.sp
          },
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Text(
            text = bidiIsolateLtr(name),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = if (versionIsLocalizedLabel) version else bidiIsolateLtr(version),
            style = if (versionIsLocalizedLabel) {
              MaterialTheme.typography.labelSmall
            } else {
              MaterialTheme.typography.labelSmall.copy(fontFamily = TechnicalMonoFont)
            },
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.align(Alignment.CenterVertically),
          )
        }

        Text(
          text = purpose,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          LicencePill(
            text = bidiIsolateLtr(licence),
            tone = pillTone,
          )
          Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(14.dp),
          )
        }
      }
    }
  }
}
