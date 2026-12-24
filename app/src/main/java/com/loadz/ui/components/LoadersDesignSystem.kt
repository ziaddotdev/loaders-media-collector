package com.loadz.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.loadz.R
import com.loadz.domain.model.ThemeMode
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.PillShape

object LoadersSpacing {
  val xxs = 4.dp
  val xs = 8.dp
  val sm = 12.dp
  val md = 16.dp
  val lg = 24.dp
  val xl = 32.dp
}

/** Unified flat outlined card replacing raw Surface containers (zero elevation). */
@Composable
fun LoadersCard(
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val shape = MaterialTheme.shapes.large
  val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
  val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
  val elevation = CardDefaults.cardElevation(
    defaultElevation = 0.dp,
    pressedElevation = 0.dp,
    focusedElevation = 0.dp,
    hoveredElevation = 0.dp,
    draggedElevation = 0.dp,
    disabledElevation = 0.dp,
  )
  if (onClick != null) {
    Card(
      onClick = onClick,
      shape = shape,
      colors = colors,
      elevation = elevation,
      border = border,
      modifier = modifier,
      content = content,
    )
  } else {
    Card(
      shape = shape,
      colors = colors,
      elevation = elevation,
      border = border,
      modifier = modifier,
      content = content,
    )
  }
}

enum class LoadersWindowSizeClass {
  COMPACT,
  MEDIUM,
  EXPANDED,
}

object LoadersAdaptiveSpecs {
  const val COMPACT_MAX_WIDTH_DP = 600f
  const val MEDIUM_MAX_WIDTH_DP = 840f
  val ContentMaxWidth = 720.dp
  val DialogMaxWidth = 520.dp

  fun classifyWidthDp(widthDp: Float): LoadersWindowSizeClass {
    return when {
      widthDp < COMPACT_MAX_WIDTH_DP -> LoadersWindowSizeClass.COMPACT
      widthDp < MEDIUM_MAX_WIDTH_DP -> LoadersWindowSizeClass.MEDIUM
      else -> LoadersWindowSizeClass.EXPANDED
    }
  }
}

enum class LoadersTopBarVariant { Small, Centered, Large }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoadersTopBar(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  onNavigateBack: (() -> Unit)? = null,
  actions: @Composable RowScope.() -> Unit = {},
  scrollBehavior: TopAppBarScrollBehavior? = null,
  variant: LoadersTopBarVariant = LoadersTopBarVariant.Small,
) {
  val colors = TopAppBarDefaults.topAppBarColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  val navigationIcon: @Composable () -> Unit = {
    if (onNavigateBack != null) {
      IconButton(onClick = onNavigateBack) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = stringResource(R.string.action_back),
        )
      }
    }
  }

  Column(modifier = modifier.fillMaxWidth()) {
    when (variant) {
      LoadersTopBarVariant.Small -> TopAppBar(
        title = { LoadersTopBarTitle(title, subtitle) },
        navigationIcon = navigationIcon,
        actions = actions,
        colors = colors,
        scrollBehavior = scrollBehavior,
      )
      LoadersTopBarVariant.Centered -> CenterAlignedTopAppBar(
        title = { LoadersTopBarTitle(title, subtitle) },
        navigationIcon = navigationIcon,
        actions = actions,
        colors = colors,
        scrollBehavior = scrollBehavior,
      )
      LoadersTopBarVariant.Large -> LargeTopAppBar(
        title = { LoadersTopBarTitle(title, subtitle) },
        navigationIcon = navigationIcon,
        actions = actions,
        colors = colors,
        scrollBehavior = scrollBehavior,
      )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
  }
}

@Composable
private fun LoadersTopBarTitle(title: String, subtitle: String?) {
  Column {
    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Bold,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    if (subtitle != null) {
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun LoadersSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  action: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 4.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
    action?.invoke()
  }
}

/**
 * Primary Material 3 Expressive pill CTA supporting smooth Idle -> Loading -> Completed transitions
 * at stable dimensions so surrounding layouts never jump.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadersPrimaryButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  phase: AnalyzerPhase = AnalyzerPhase.Idle,
  loadingText: String = text,
  completedText: String = text,
  leadingIcon: ImageVector = Icons.Default.Search,
  useAccentHighlight: Boolean = false,
  reduceMotion: Boolean = rememberReduceMotion(),
) {
  val interactionSource = remember { MutableInteractionSource() }
  val isBusy = phase == AnalyzerPhase.Analyzing || phase == AnalyzerPhase.ResolvingFormats
  val isCompleted = phase == AnalyzerPhase.Ready || phase == AnalyzerPhase.Completed

  val containerColor = if (useAccentHighlight) {
    MaterialTheme.colorScheme.secondary
  } else {
    MaterialTheme.colorScheme.primary
  }
  val contentColor = if (useAccentHighlight) {
    MaterialTheme.colorScheme.onSecondary
  } else {
    MaterialTheme.colorScheme.onPrimary
  }

  Button(
    onClick = onClick,
    enabled = enabled && !isBusy,
    interactionSource = interactionSource,
    shape = PillShape,
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    colors = ButtonDefaults.buttonColors(
      containerColor = containerColor,
      contentColor = contentColor,
      disabledContainerColor = if (isBusy) containerColor.copy(alpha = 0.88f) else MaterialTheme.colorScheme.surfaceVariant,
      disabledContentColor = if (isBusy) contentColor else MaterialTheme.colorScheme.onSurfaceVariant,
    ),
    modifier = modifier
      .heightIn(min = 52.dp)
      .semantics {
        if (isBusy) {
          stateDescription = loadingText
        }
      }
      .expressivePressFeedback(interactionSource, enabled = enabled && !isBusy, reduceMotion = reduceMotion),
  ) {
    AnimatedContent(
      targetState = phase,
      transitionSpec = {
        if (reduceMotion) {
          fadeIn(tween(0)) togetherWith fadeOut(tween(0))
        } else {
          fadeIn(tween(LoadersMotionSpecs.DURATION_FAST)) togetherWith
            fadeOut(tween(LoadersMotionSpecs.DURATION_FAST))
        }
      },
      label = "primaryBtnState",
    ) { state ->
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        when {
          state == AnalyzerPhase.Analyzing || state == AnalyzerPhase.ResolvingFormats -> {
            if (reduceMotion) {
              LoadingIndicator(
                progress = { 0.5f },
                modifier = Modifier.size(20.dp),
                color = contentColor,
              )
            } else {
              LoadingIndicator(
                modifier = Modifier.size(20.dp),
                color = contentColor,
              )
            }
            Text(
              text = loadingText,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          state == AnalyzerPhase.Ready || state == AnalyzerPhase.Completed -> {
            AnimatedStateCheckmark(
              color = contentColor,
              reduceMotion = reduceMotion,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = completedText,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          else -> {
            Icon(
              imageVector = leadingIcon,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = text,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

@Composable
fun LoadersLinkInput(
  value: String,
  onValueChange: (String) -> Unit,
  onClear: () -> Unit,
  onSubmit: () -> Unit,
  errorMessage: String?,
  isPasteHighlighted: Boolean,
  modifier: Modifier = Modifier,
  isLinkInput: Boolean = false,
  reduceMotion: Boolean = rememberReduceMotion(),
) {
  // Subtle micro-nudge ONLY on the link input box when an error appears (never shakes the screen)
  val nudgeOffset = remember { Animatable(0f) }
  LaunchedEffect(errorMessage, reduceMotion) {
    if (errorMessage != null && !reduceMotion) {
      nudgeOffset.animateTo(8f, tween(55))
      nudgeOffset.animateTo(-7f, tween(55))
      nudgeOffset.animateTo(4f, tween(55))
      nudgeOffset.animateTo(0f, tween(65))
    } else {
      nudgeOffset.snapTo(0f)
    }
  }

  val containerColor = if (isPasteHighlighted) {
    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
  } else {
    MaterialTheme.colorScheme.surfaceContainerLowest
  }

  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier
      .fillMaxWidth()
      .graphicsLayer { translationX = nudgeOffset.value }
      .semantics {
        if (errorMessage != null) {
          error(errorMessage)
        }
      }
      .testTag("url_input"),
    label = { Text(stringResource(R.string.home_url_label)) },
    placeholder = { Text(stringResource(R.string.home_url_placeholder)) },
    leadingIcon = {
      Icon(
        imageVector = if (isLinkInput) Icons.Default.Link else Icons.Default.Search,
        contentDescription = null,
        tint = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
      )
    },
    trailingIcon = {
      if (value.isNotEmpty()) {
        IconButton(
          onClick = onClear,
          modifier = Modifier.testTag("clear_url_button"),
        ) {
          Icon(
            Icons.Default.Clear,
            contentDescription = stringResource(R.string.home_clear_button),
          )
        }
      }
    },
    singleLine = true,
    isError = errorMessage != null,
    keyboardOptions = KeyboardOptions(
      keyboardType = KeyboardType.Uri,
      imeAction = ImeAction.Search,
    ),
    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
    shape = MaterialTheme.shapes.medium,
    colors = OutlinedTextFieldDefaults.colors(
      focusedContainerColor = containerColor,
      unfocusedContainerColor = containerColor,
      focusedBorderColor = MaterialTheme.colorScheme.secondary,
      unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    ),
  )
}

@Composable
fun LoadersEmptyState(
  icon: ImageVector,
  title: String,
  body: String,
  modifier: Modifier = Modifier,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = MaterialTheme.shapes.large,
    border = BorderStroke(
      width = 1.dp,
      color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    ),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(
        modifier = Modifier
          .size(58.dp)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier = Modifier.size(26.dp),
        )
      }
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
      Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      if (actionLabel != null && onAction != null) {
        OutlinedButton(
          onClick = onAction,
          shape = PillShape,
          modifier = Modifier.heightIn(min = 48.dp),
        ) {
          Text(actionLabel)
        }
      }
    }
  }
}

@Composable
fun LoadersErrorState(
  message: String,
  modifier: Modifier = Modifier,
  onRetry: (() -> Unit)? = null,
  retryTestTag: String = "error_retry_button",
) {
  Surface(
    color = MaterialTheme.colorScheme.errorContainer,
    shape = MaterialTheme.shapes.medium,
    modifier = modifier
      .fillMaxWidth()
      .semantics { liveRegion = LiveRegionMode.Polite },
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = Icons.Default.ErrorOutline,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.size(20.dp),
      )
      Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.weight(1f),
      )
      if (onRetry != null) {
        IconButton(
          onClick = onRetry,
          modifier = Modifier
            .size(48.dp)
            .testTag(retryTestTag),
        ) {
          Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = stringResource(R.string.action_retry),
            tint = MaterialTheme.colorScheme.onErrorContainer,
          )
        }
      }
    }
  }
}

/**
 * Unified Material 3 pill search field with clear button (48dp touch target) and ImeAction.Search.
 */
@Composable
fun LoadersSearchField(
  value: String,
  onValueChange: (String) -> Unit,
  placeholderText: String,
  modifier: Modifier = Modifier,
  onSubmit: (() -> Unit)? = null,
  clearButtonTestTag: String? = null,
  trailingContent: (@Composable () -> Unit)? = null,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    singleLine = true,
    placeholder = { Text(placeholderText) },
    leadingIcon = {
      Icon(
        imageVector = Icons.Default.Search,
        contentDescription = null,
      )
    },
    trailingIcon = trailingContent ?: {
      if (value.isNotEmpty()) {
        IconButton(
          onClick = { onValueChange("") },
          modifier = Modifier.then(
            if (clearButtonTestTag != null) Modifier.testTag(clearButtonTestTag) else Modifier,
          ),
        ) {
          Icon(
            imageVector = Icons.Default.Clear,
            contentDescription = stringResource(R.string.home_clear_button),
          )
        }
      }
    },
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { onSubmit?.invoke() }),
    shape = PillShape,
    colors = OutlinedTextFieldDefaults.colors(
      focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
      unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
      focusedBorderColor = MaterialTheme.colorScheme.secondary,
      unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
    ),
    modifier = modifier.fillMaxWidth(),
  )
}

/**
 * Single-focus-stop accessible Radio selection row (48dp minimum touch target, Role.RadioButton).
 */
@Composable
fun LoadersSelectableOptionRow(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  showCardChrome: Boolean = false,
) {
  if (showCardChrome) {
    Surface(
      shape = MaterialTheme.shapes.small,
      color = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
      } else {
        MaterialTheme.colorScheme.surfaceContainerLowest
      },
      border = BorderStroke(
        width = if (selected) 1.5.dp else 1.dp,
        color = if (selected) {
          MaterialTheme.colorScheme.secondary
        } else {
          MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        },
      ),
      modifier = modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .selectable(
          selected = selected,
          role = Role.RadioButton,
          onClick = onClick,
        ),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        RadioButton(selected = selected, onClick = null)
        Text(
          text = label,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        if (selected) {
          Icon(
            imageVector = Icons.Default.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  } else {
    Row(
      modifier = modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(MaterialTheme.shapes.small)
        .selectable(
          selected = selected,
          role = Role.RadioButton,
          onClick = onClick,
        )
        .padding(horizontal = 4.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      RadioButton(selected = selected, onClick = null)
      Text(
        text = label,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

/**
 * Accessible full-row Switch ListItem with Role.Switch and non-redundant focus semantics.
 */
@Composable
fun LoadersSwitchListRow(
  headline: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
  supportingText: String? = null,
  leadingIcon: ImageVector? = null,
  enabled: Boolean = true,
) {
  ListItem(
    headlineContent = { Text(headline) },
    supportingContent = supportingText?.let { text -> { Text(text) } },
    leadingContent = leadingIcon?.let { icon ->
      { Icon(icon, contentDescription = null) }
    },
    trailingContent = {
      Switch(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        modifier = Modifier.clearAndSetSemantics {},
      )
    },
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 56.dp)
      .toggleable(
        value = checked,
        enabled = enabled,
        role = Role.Switch,
        onValueChange = onCheckedChange,
      ),
  )
}

/**
 * 48dp minimum touch target IconButton paired with a Material 3 PlainTooltip for hover/long-press guidance.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoadersTooltipIconButton(
  tooltipText: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  content: @Composable () -> Unit,
) {
  TooltipBox(
    positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
    tooltip = { PlainTooltip { Text(tooltipText) } },
    state = rememberTooltipState(),
  ) {
    IconButton(
      onClick = onClick,
      enabled = enabled,
      modifier = modifier,
      content = content,
    )
  }
}

@Preview(showBackground = true)
@Composable
private fun LoadersDesignSystemPreview() {
  LoadersTheme(themeMode = ThemeMode.DARK) {
    Surface(color = MaterialTheme.colorScheme.background) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        LoadersPrimaryButton(
          text = "Analyze link",
          onClick = {},
          phase = AnalyzerPhase.Idle,
          useAccentHighlight = true,
          modifier = Modifier.fillMaxWidth(),
        )
        LoadersErrorState(message = "Invalid link provided", onRetry = {})
      }
    }
  }
}
