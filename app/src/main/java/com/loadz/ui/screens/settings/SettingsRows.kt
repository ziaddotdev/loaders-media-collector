package com.loadz.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.loadz.ui.components.LoadersSpacing

@Composable
internal fun transparentSettingsListItemColors() = ListItemDefaults.colors(
  containerColor = Color.Transparent,
)

@Composable
fun SettingsNavRow(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  supportingText: String? = null,
) {
  ListItem(
    headlineContent = { Text(label) },
    supportingContent = supportingText?.let { text -> { Text(text) } },
    leadingContent = { Icon(icon, contentDescription = null) },
    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
    colors = transparentSettingsListItemColors(),
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onClick),
  )
}

/**
 * The title of one settings group and the one line that says what the group is for, so a screen of
 * settings can be read in a glance instead of scrolled through.
 */
@Composable
fun SettingsGroupHeader(
  title: String,
  description: String,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.sm),
    verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
      text = description,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/**
 * A setting that opens a dialog and shows its current value on the right, so the screen says what
 * is in force without opening anything.
 */
@Composable
fun SettingsValueRow(
  icon: ImageVector,
  label: String,
  value: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  supportingText: String? = null,
) {
  ListItem(
    headlineContent = { Text(label) },
    supportingContent = supportingText?.let { text -> { Text(text) } },
    leadingContent = { Icon(icon, contentDescription = null) },
    trailingContent = {
      Text(
        text = value,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    },
    colors = transparentSettingsListItemColors(),
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onClick),
  )
}

@Composable
fun SettingsSwitchRow(
  titleRes: Int,
  checked: Boolean,
  onChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  supportingRes: Int? = null,
  leadingIcon: ImageVector? = null,
  enabled: Boolean = true,
) {
  ListItem(
    headlineContent = {
      Text(
        text = stringResource(titleRes),
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
      )
    },
    supportingContent = supportingRes?.let { res ->
      {
        Text(
          text = stringResource(res),
          color = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
      }
    },
    leadingContent = leadingIcon?.let { icon ->
      {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        )
      }
    },
    trailingContent = {
      Switch(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        modifier = Modifier.clearAndSetSemantics {},
      )
    },
    colors = transparentSettingsListItemColors(),
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 56.dp)
      .toggleable(
        value = checked,
        enabled = enabled,
        role = Role.Switch,
        onValueChange = onChange,
      ),
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SettingsSegmentedRow(
  titleRes: Int,
  options: List<Pair<T, String>>,
  selected: T,
  onSelect: (T) -> Unit,
  modifier: Modifier = Modifier,
  leadingIcon: ImageVector? = null,
  optionTagPrefix: String? = null,
) {
  val colors = SegmentedButtonDefaults.colors(
    activeContainerColor = MaterialTheme.colorScheme.secondary,
    activeContentColor = MaterialTheme.colorScheme.onSecondary,
    inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    inactiveContentColor = MaterialTheme.colorScheme.onSurface,
  )
  Column(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.sm),
    verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
  ) {
    ListItem(
      headlineContent = { Text(stringResource(titleRes), style = MaterialTheme.typography.bodyLarge) },
      leadingContent = leadingIcon?.let { icon -> { Icon(icon, contentDescription = null) } },
      colors = transparentSettingsListItemColors(),
      modifier = Modifier.fillMaxWidth(),
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
      options.forEachIndexed { index, (value, label) ->
        SegmentedButton(
          selected = value == selected,
          onClick = { onSelect(value) },
          shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
          colors = colors,
          label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          modifier = Modifier
            .heightIn(min = 48.dp)
            .then(
              (value as? Enum<*>)?.let { enumValue ->
                optionTagPrefix?.let { prefix ->
                  Modifier.testTag("${prefix}_${enumValue.name.lowercase()}")
                }
              } ?: Modifier,
            ),
        )
      }
    }
  }
}

@Composable
fun SettingsPickerRow(
  titleRes: Int,
  currentLabel: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  leadingIcon: ImageVector? = null,
) {
  ListItem(
    headlineContent = { Text(stringResource(titleRes)) },
    supportingContent = { Text(currentLabel) },
    leadingContent = leadingIcon?.let { icon -> { Icon(icon, contentDescription = null) } },
    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
    colors = transparentSettingsListItemColors(),
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onClick),
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> SettingsChoiceSheet(
  title: String,
  options: List<Pair<T, String>>,
  selected: T,
  onSelect: (T) -> Unit,
  onDismiss: () -> Unit,
  footerActionLabel: String? = null,
  onFooterAction: (() -> Unit)? = null,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    shape = MaterialTheme.shapes.large,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(bottom = LoadersSpacing.lg),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.sm),
      )
      options.forEach { (value, label) ->
        ListItem(
          headlineContent = { Text(label) },
          leadingContent = {
            RadioButton(
              selected = selected == value,
              onClick = null,
              modifier = Modifier.clearAndSetSemantics {},
            )
          },
          colors = transparentSettingsListItemColors(),
          modifier = Modifier
            .fillMaxWidth()
            .selectable(
              selected = selected == value,
              role = Role.RadioButton,
              onClick = {
                onSelect(value)
                onDismiss()
              },
            ),
        )
      }
      if (footerActionLabel != null && onFooterAction != null) {
        TextButton(
          onClick = {
            onDismiss()
            onFooterAction()
          },
          modifier = Modifier
            .padding(horizontal = LoadersSpacing.md, vertical = LoadersSpacing.xs)
            .heightIn(min = 48.dp),
        ) {
          Text(footerActionLabel)
        }
      }
    }
  }
}
