package com.loadz.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.loadz.R
import com.loadz.core.AppLicenseInfo
import com.loadz.core.AppLicenseVariant
import com.loadz.domain.model.LanguagePreference
import com.loadz.ui.theme.LocalIsDarkTheme
import com.loadz.ui.theme.PillShape
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppLicenseDialog(
  isMandatoryApproval: Boolean,
  isAccepted: Boolean,
  initialLanguage: LanguagePreference,
  onAccept: () -> Unit,
  onDeclineOrClose: () -> Unit,
  modifier: Modifier = Modifier,
  fetchLicenseText: suspend (AppLicenseVariant) -> Result<String> = { variant ->
    AppLicenseInfo.fetchLicenseText(variant)
  },
) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  val isDark = LocalIsDarkTheme.current
  val openFailedMsg = stringResource(R.string.licenses_open_failed)

  var selectedVariant by remember(initialLanguage) {
    mutableStateOf(AppLicenseInfo.defaultVariantFor(initialLanguage))
  }

  // Load the bundled licence texts off the main thread: reading two asset files inside
  // composition stalled the first frame of a dialog that shows on a cold start.
  val displayedTexts = remember(context) { mutableStateMapOf<AppLicenseVariant, String>() }
  var bundledTextsLoading by remember { mutableStateOf(true) }

  LaunchedEffect(context) {
    val loaded = withContext(Dispatchers.IO) {
      AppLicenseVariant.entries.mapNotNull { variant ->
        val text = AppLicenseInfo.loadBundledLicenseText(context, variant)
        if (text.isEmpty()) null else variant to text
      }.toMap()
    }
    loaded.forEach { (variant, text) ->
      if (displayedTexts[variant] == null) displayedTexts[variant] = text
    }
    bundledTextsLoading = false
  }

  // Optional silent background refresh: updates displayed text only if remote differs and is non-empty
  LaunchedEffect(selectedVariant) {
    runCatching { fetchLicenseText(selectedVariant) }
      .getOrNull()
      ?.onSuccess { remoteText ->
        val trimmed = remoteText.trim()
        val current = displayedTexts[selectedVariant]
        if (trimmed.isNotEmpty() && trimmed != current) {
          displayedTexts[selectedVariant] = trimmed
        }
      }
  }

  val dialogPaneTitle = stringResource(R.string.license_dialog_title)
  val primaryBtnBg = if (isDark) {
    MaterialTheme.colorScheme.secondary
  } else {
    MaterialTheme.colorScheme.primary
  }
  val primaryBtnFg = if (isDark) {
    MaterialTheme.colorScheme.onSecondary
  } else {
    MaterialTheme.colorScheme.onPrimary
  }

  Dialog(
    onDismissRequest = {
      if (!isMandatoryApproval) onDeclineOrClose()
    },
    properties = DialogProperties(
      dismissOnBackPress = !isMandatoryApproval,
      dismissOnClickOutside = !isMandatoryApproval,
      usePlatformDefaultWidth = false,
    ),
  ) {
    Box(
      modifier = modifier
        .fillMaxWidth()
        .systemBarsPadding()
        .imePadding()
        .padding(horizontal = 16.dp, vertical = 20.dp),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.70f)),
        modifier = Modifier
          .widthIn(max = 520.dp)
          .heightIn(max = 700.dp)
          .fillMaxWidth()
          .semantics { paneTitle = dialogPaneTitle }
          .testTag("app_license_dialog"),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = stringResource(R.string.license_dialog_title),
                  style = MaterialTheme.typography.titleLarge,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = stringResource(R.string.license_dialog_subtitle),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Box(
                modifier = Modifier
                  .size(44.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Default.VerifiedUser,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.size(22.dp),
                )
              }
            }

            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              LicencePill(
                text = bidiIsolateLtr("GPL-3.0"),
                tone = LicencePillTone.ACCENT_GPL,
              )
              LicencePill(
                text = stringResource(R.string.license_chip_date),
                tone = LicencePillTone.NEUTRAL,
              )
              LicencePill(
                text = stringResource(R.string.license_chip_bundled),
                tone = LicencePillTone.SUCCESS,
              )
            }

            SingleChoiceSegmentedButtonRow(
              modifier = Modifier.fillMaxWidth(),
            ) {
              val variants = listOf(
                AppLicenseVariant.ARABIC to R.string.license_tab_arabic,
                AppLicenseVariant.ENGLISH to R.string.license_tab_english,
              )
              variants.forEachIndexed { index, (variant, labelRes) ->
                SegmentedButton(
                  selected = selectedVariant == variant,
                  onClick = { selectedVariant = variant },
                  shape = SegmentedButtonDefaults.itemShape(index = index, count = variants.size),
                  colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                  ),
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(
                      if (variant == AppLicenseVariant.ARABIC) "license_tab_arabic" else "license_tab_english",
                    ),
                ) {
                  Text(
                    text = stringResource(labelRes),
                    fontWeight = if (selectedVariant == variant) FontWeight.SemiBold else FontWeight.Medium,
                  )
                }
              }
            }

            Surface(
              color = MaterialTheme.colorScheme.surfaceContainerLowest,
              shape = MaterialTheme.shapes.medium,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 160.dp, max = 300.dp),
            ) {
              val currentText = displayedTexts[selectedVariant].orEmpty()
              val contentDirection = if (selectedVariant == AppLicenseVariant.ARABIC) {
                LayoutDirection.Rtl
              } else {
                LayoutDirection.Ltr
              }
              val scrollState = rememberScrollState(initial = 0)

              CompositionLocalProvider(LocalLayoutDirection provides contentDirection) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(14.dp),
                ) {
                  if (currentText.isEmpty() && bundledTextsLoading) {
                    CircularProgressIndicator(
                      modifier = Modifier
                        .align(Alignment.Center)
                        .size(22.dp),
                      strokeWidth = 2.dp,
                    )
                  } else {
                    SelectionContainer {
                      Text(
                        text = currentText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("app_license_text_content"),
                      )
                    }
                  }
                }
              }
            }

            Text(
              text = stringResource(R.string.license_bundled_note),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.outline,
            )

            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              TextButton(
                onClick = {
                  if (!AppLicenseInfo.openSafeExternalUrl(context, AppLicenseInfo.LICENSE_EN_RAW_URL)) {
                    Toast.makeText(context, openFailedMsg, Toast.LENGTH_SHORT).show()
                  }
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("license_open_en_raw"),
              ) {
                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.license_open_english_link))
              }
              TextButton(
                onClick = {
                  if (!AppLicenseInfo.openSafeExternalUrl(context, AppLicenseInfo.LICENSE_AR_RAW_URL)) {
                    Toast.makeText(context, openFailedMsg, Toast.LENGTH_SHORT).show()
                  }
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("license_open_ar_raw"),
              ) {
                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.license_open_arabic_link))
              }
              TextButton(
                onClick = {
                  if (!AppLicenseInfo.openSafeExternalUrl(context, AppLicenseInfo.REPO_URL)) {
                    Toast.makeText(context, openFailedMsg, Toast.LENGTH_SHORT).show()
                  }
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("license_open_repo"),
              ) {
                Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.license_open_repo_link))
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
              }
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (isMandatoryApproval || !isAccepted) {
              OutlinedButton(
                onClick = onDeclineOrClose,
                shape = PillShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                  .heightIn(min = 48.dp)
                  .testTag("license_decline_button"),
              ) {
                Text(
                  text = stringResource(
                    if (isMandatoryApproval) R.string.license_decline_exit else R.string.format_close,
                  ),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
              Button(
                onClick = {
                  haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                  onAccept()
                },
                shape = PillShape,
                colors = ButtonDefaults.buttonColors(
                  containerColor = primaryBtnBg,
                  contentColor = primaryBtnFg,
                ),
                elevation = ButtonDefaults.buttonElevation(
                  defaultElevation = 0.dp,
                  pressedElevation = 0.dp,
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("license_accept_button"),
              ) {
                Icon(
                  imageVector = Icons.Default.Check,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = stringResource(R.string.license_accept_action),
                  fontWeight = FontWeight.Bold,
                )
              }
            } else {
              Button(
                onClick = onDeclineOrClose,
                shape = PillShape,
                colors = ButtonDefaults.buttonColors(
                  containerColor = primaryBtnBg,
                  contentColor = primaryBtnFg,
                ),
                elevation = ButtonDefaults.buttonElevation(
                  defaultElevation = 0.dp,
                  pressedElevation = 0.dp,
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 48.dp)
                  .testTag("license_close_button"),
              ) {
                Icon(
                  imageVector = Icons.Default.Check,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = stringResource(R.string.format_close),
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }
        }
      }
    }
  }
}
