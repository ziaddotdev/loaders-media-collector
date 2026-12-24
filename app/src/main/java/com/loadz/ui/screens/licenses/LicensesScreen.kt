package com.loadz.ui.screens.licenses

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loadz.R
import com.loadz.core.AppLicenseInfo
import com.loadz.core.LicenseCatalog
import com.loadz.core.LicenseItem
import com.loadz.domain.model.LanguagePreference
import com.loadz.ui.components.AppLicenseDialog
import com.loadz.ui.components.LicencePill
import com.loadz.ui.components.LicencePillTone
import com.loadz.ui.components.LicenseRow
import com.loadz.ui.components.LicenseSectionHeader
import com.loadz.ui.components.LoadersAdaptiveSpecs
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.components.bidiIsolateLtr
import com.loadz.ui.components.rememberReduceMotion
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.LocalIsDarkTheme
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.TechnicalMonoFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun LicensesScreen(
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
  isLicenseAccepted: Boolean = true,
  languagePreference: LanguagePreference = LanguagePreference.SYSTEM,
  onAcceptLicense: () -> Unit = {},
) {
  val context = LocalContext.current
  val reduceMotion = rememberReduceMotion()
  // Reading and parsing licenses.json is file IO plus JSON decoding, so it happens off the main
  // thread instead of inside composition on the frame that opens this screen.
  val catalogState by produceState<LicenseCatalog?>(initialValue = null, context) {
    value = withContext(Dispatchers.IO) { AppLicenseInfo.loadLicenseCatalog(context) }
  }
  val catalog = catalogState ?: LicenseCatalog()

  val engineItems = remember(catalog) {
    catalog.sections.firstOrNull { it.id == "engine" }?.items.orEmpty()
  }
  val appItems = remember(catalog) {
    catalog.sections.firstOrNull { it.id == "app" }?.items.orEmpty()
  }
  val fontItems = remember(catalog) {
    catalog.sections.firstOrNull { it.id == "fonts" }?.items.orEmpty()
  }

  val androidxItems = remember(appItems) { appItems.filter { it.group == "androidx" } }
  val standaloneAppItems = remember(appItems) { appItems.filter { it.group != "androidx" } }

  var androidxExpanded by rememberSaveable { mutableStateOf(false) }
  var showLicenseDialog by rememberSaveable { mutableStateOf(false) }

  val openFailedMsg = stringResource(R.string.licenses_open_failed)
  val copiedMsg = stringResource(R.string.licenses_copy_link_toast)
  val updatedLabel = remember(catalog.updated, context) {
    formatCatalogUpdatedDate(catalog.updated, context)
  }

  val openUrl: (String) -> Unit = { url ->
    if (!AppLicenseInfo.openSafeExternalUrl(context, url)) {
      Toast.makeText(context, openFailedMsg, Toast.LENGTH_SHORT).show()
    }
  }
  val copyUrl: (String, String) -> Unit = { label, url ->
    AppLicenseInfo.copyUrlToClipboard(context, label, url)
    Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    LoadersTopBar(
      title = stringResource(R.string.licenses_title),
      onNavigateBack = onNavigateBack,
    )

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      val isWide = maxWidth >= 760.dp
      val containerMaxWidth = if (isWide) 1040.dp else LoadersAdaptiveSpecs.ContentMaxWidth

      LazyColumn(
        modifier = Modifier
          .widthIn(max = containerMaxWidth)
          .fillMaxSize()
          .align(Alignment.TopCenter),
        contentPadding = PaddingValues(
          start = 16.dp,
          top = 12.dp,
          end = 16.dp,
          bottom = 24.dp + navBarBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        if (catalogState == null) {
          item(key = "catalog_loading") {
            Box(
              modifier = Modifier.fillMaxWidth(),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(
                modifier = Modifier
                  .size(24.dp)
                  .testTag("licenses_loading"),
                strokeWidth = 2.dp,
              )
            }
          }
        }

        if (isWide && updatedLabel.isNotBlank()) {
          item(key = "updated_chip") {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.End,
            ) {
              LicencePill(
                text = stringResource(R.string.licenses_updated, updatedLabel),
                tone = LicencePillTone.NEUTRAL,
              )
            }
          }
        }

        item(key = "hero_licence_card") {
          HeroAppLicenceCard(
            showExtraTermsChip = isWide,
            onReadLicence = { showLicenseDialog = true },
            onOpenRepo = { openUrl(AppLicenseInfo.REPO_URL) },
          )
        }

        if (isWide) {
          item(key = "wide_two_column_sections") {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(16.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                EngineSectionContent(
                  items = engineItems,
                  onOpenUrl = openUrl,
                  onCopyUrl = copyUrl,
                )
                SourceNoteCard()
              }

              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                AppLibrariesSectionContent(
                  androidxItems = androidxItems,
                  standaloneItems = standaloneAppItems,
                  androidxExpanded = androidxExpanded,
                  onToggleAndroidx = { androidxExpanded = !androidxExpanded },
                  reduceMotion = reduceMotion,
                  onOpenUrl = openUrl,
                  onCopyUrl = copyUrl,
                )
                FontsSectionContent(
                  items = fontItems,
                  onOpenUrl = openUrl,
                  onCopyUrl = copyUrl,
                )
                BuildToolsFootnote()
              }
            }
          }
        } else {
          item(key = "engine_section") {
            EngineSectionContent(
              items = engineItems,
              onOpenUrl = openUrl,
              onCopyUrl = copyUrl,
            )
          }

          item(key = "app_libraries_section") {
            AppLibrariesSectionContent(
              androidxItems = androidxItems,
              standaloneItems = standaloneAppItems,
              androidxExpanded = androidxExpanded,
              onToggleAndroidx = { androidxExpanded = !androidxExpanded },
              reduceMotion = reduceMotion,
              onOpenUrl = openUrl,
              onCopyUrl = copyUrl,
            )
          }

          item(key = "fonts_section") {
            FontsSectionContent(
              items = fontItems,
              onOpenUrl = openUrl,
              onCopyUrl = copyUrl,
            )
          }

          item(key = "source_note_card") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              SourceNoteCard()
              BuildToolsFootnote()
            }
          }
        }
      }
    }
  }

  if (showLicenseDialog) {
    AppLicenseDialog(
      isMandatoryApproval = false,
      isAccepted = isLicenseAccepted,
      initialLanguage = languagePreference,
      onAccept = {
        onAcceptLicense()
        showLicenseDialog = false
      },
      onDeclineOrClose = { showLicenseDialog = false },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroAppLicenceCard(
  showExtraTermsChip: Boolean,
  onReadLicence: () -> Unit,
  onOpenRepo: () -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val badgeBg = if (isDark) {
    MaterialTheme.colorScheme.secondary
  } else {
    MaterialTheme.colorScheme.primary
  }
  val badgeFg = if (isDark) {
    MaterialTheme.colorScheme.onSecondary
  } else {
    MaterialTheme.colorScheme.secondary
  }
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

  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("licenses_hero_card"),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(badgeBg),
        ) {
          Text(
            text = bidiIsolateLtr("GPL"),
            fontFamily = TechnicalMonoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = badgeFg,
          )
        }
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Text(
            text = stringResource(R.string.licenses_hero_eyebrow),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (isDark) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
          )
          Text(
            text = stringResource(R.string.licenses_hero_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      Text(
        text = stringResource(R.string.licenses_hero_body),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        LicencePill(
          text = bidiIsolateLtr("GPL-3.0"),
          tone = LicencePillTone.ACCENT_GPL,
        )
        LicencePill(
          text = stringResource(R.string.licenses_chip_bundled),
          tone = LicencePillTone.NEUTRAL,
        )
        if (showExtraTermsChip) {
          LicencePill(
            text = stringResource(R.string.license_no_extra_terms_short),
            tone = LicencePillTone.SUCCESS,
          )
        }
      }

      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onReadLicence,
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
            .heightIn(min = 48.dp)
            .testTag("licenses_read_licence_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Description,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.licenses_read_licence),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
          )
        }

        OutlinedButton(
          onClick = onOpenRepo,
          shape = PillShape,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("licenses_hero_repo_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.licenses_open_repo),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun EngineSectionContent(
  items: List<LicenseItem>,
  onOpenUrl: (String) -> Unit,
  onCopyUrl: (String, String) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    LicenseSectionHeader(
      title = stringResource(R.string.licenses_section_engine),
      note = stringResource(R.string.licenses_section_engine_note),
    )
    items.forEach { item ->
      CatalogLicenseRow(
        item = item,
        onOpenUrl = onOpenUrl,
        onCopyUrl = onCopyUrl,
      )
    }
  }
}

@Composable
private fun AppLibrariesSectionContent(
  androidxItems: List<LicenseItem>,
  standaloneItems: List<LicenseItem>,
  androidxExpanded: Boolean,
  onToggleAndroidx: () -> Unit,
  reduceMotion: Boolean,
  onOpenUrl: (String) -> Unit,
  onCopyUrl: (String, String) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    LicenseSectionHeader(
      title = stringResource(R.string.licenses_section_app),
      note = stringResource(R.string.licenses_section_app_note),
    )

    if (androidxItems.isNotEmpty()) {
      AndroidxCollapsibleGroup(
        items = androidxItems,
        expanded = androidxExpanded,
        onToggle = onToggleAndroidx,
        reduceMotion = reduceMotion,
        onOpenUrl = onOpenUrl,
        onCopyUrl = onCopyUrl,
      )
    }

    standaloneItems.forEach { item ->
      CatalogLicenseRow(
        item = item,
        onOpenUrl = onOpenUrl,
        onCopyUrl = onCopyUrl,
      )
    }
  }
}

@Composable
private fun AndroidxCollapsibleGroup(
  items: List<LicenseItem>,
  expanded: Boolean,
  onToggle: () -> Unit,
  reduceMotion: Boolean,
  onOpenUrl: (String) -> Unit,
  onCopyUrl: (String, String) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .animateContentSize(
        animationSpec = if (reduceMotion) tween(0) else tween(durationMillis = 180),
      ),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Surface(
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      tonalElevation = 0.dp,
      shadowElevation = 0.dp,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.70f)),
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(MaterialTheme.shapes.medium)
        .clickable(role = Role.Button, onClick = onToggle)
        .testTag("licenses_androidx_group_toggle"),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
          Text(
            text = bidiIsolateLtr("AX"),
            fontFamily = TechnicalMonoFont,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.licenses_group_androidx),
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            Text(
              text = stringResource(R.string.licenses_group_androidx_count, items.size),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.outline,
              maxLines = 1,
            )
          }
          Text(
            text = stringResource(R.string.licenses_group_androidx_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }

        Icon(
          imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.outline,
          modifier = Modifier.size(20.dp),
        )
      }
    }

    AnimatedVisibility(
      visible = expanded,
      enter = if (reduceMotion) fadeIn(tween(0)) else expandVertically(tween(180)) + fadeIn(tween(140)),
      exit = if (reduceMotion) fadeOut(tween(0)) else shrinkVertically(tween(180)) + fadeOut(tween(120)),
    ) {
      Column(
        modifier = Modifier.padding(start = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items.forEach { item ->
          CatalogLicenseRow(
            item = item,
            onOpenUrl = onOpenUrl,
            onCopyUrl = onCopyUrl,
          )
        }
      }
    }
  }
}

@Composable
private fun FontsSectionContent(
  items: List<LicenseItem>,
  onOpenUrl: (String) -> Unit,
  onCopyUrl: (String, String) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    LicenseSectionHeader(
      title = stringResource(R.string.licenses_section_fonts),
      note = bidiIsolateLtr("OFL-1.1"),
    )
    items.forEach { item ->
      CatalogLicenseRow(
        item = item,
        onOpenUrl = onOpenUrl,
        onCopyUrl = onCopyUrl,
      )
    }
  }
}

@Composable
private fun SourceNoteCard() {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLowest,
    tonalElevation = 0.dp,
    shadowElevation = 0.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("licenses_source_note_card"),
  ) {
    Text(
      text = stringResource(R.string.licenses_note_source),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(14.dp),
    )
  }
}

@Composable
private fun BuildToolsFootnote() {
  Text(
    text = stringResource(R.string.licenses_build_tools_note),
    style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.outline,
    modifier = Modifier.padding(horizontal = 4.dp),
  )
}

@Composable
private fun CatalogLicenseRow(
  item: LicenseItem,
  onOpenUrl: (String) -> Unit,
  onCopyUrl: (String, String) -> Unit,
) {
  val context = LocalContext.current
  val purposeText = remember(item.purpose, context) {
    resolveStringByKey(context, item.purpose, item.purpose)
  }
  val versionLabel = remember(item.versionLabelKey, item.version, context) {
    val key = item.versionLabelKey
    if (!key.isNullOrBlank()) {
      resolveStringByKey(context, key, item.version)
    } else {
      item.version
    }
  }

  LicenseRow(
    badge = item.badge,
    name = item.name,
    version = versionLabel,
    purpose = purposeText,
    licence = item.licence,
    versionIsLocalizedLabel = !item.versionLabelKey.isNullOrBlank(),
    onClick = { onOpenUrl(item.url) },
    onLongClick = { onCopyUrl(item.name, item.url) },
    modifier = Modifier.testTag("license_row_${item.id}"),
  )
}

private fun resolveStringByKey(context: Context, key: String, fallback: String): String {
  val resId = context.resources.getIdentifier(key, "string", context.packageName)
  return if (resId != 0) context.getString(resId) else fallback
}

private fun formatCatalogUpdatedDate(raw: String, context: Context): String {
  val parts = raw.split("-")
  if (parts.size != 2) return raw
  val year = parts[0].toIntOrNull() ?: return raw
  val month = parts[1].toIntOrNull() ?: return raw
  if (month !in 1..12) return raw
  val locale = context.resources.configuration.locales.get(0) ?: Locale.getDefault()
  val isArabic = locale.language.startsWith("ar", ignoreCase = true)
  val months = if (isArabic) {
    arrayOf(
      "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
      "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
    )
  } else {
    arrayOf(
      "January", "February", "March", "April", "May", "June",
      "July", "August", "September", "October", "November", "December",
    )
  }
  return "${months[month - 1]} $year"
}

@Preview(showBackground = true)
@Composable
private fun LicensesScreenPreview() {
  LoadersTheme {
    LicensesScreen(onNavigateBack = {})
  }
}
