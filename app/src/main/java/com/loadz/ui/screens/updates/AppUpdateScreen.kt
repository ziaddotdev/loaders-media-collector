package com.loadz.ui.screens.updates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextDirection
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loadz.R
import com.loadz.appupdate.ReleaseNotes
import com.loadz.appupdate.AppUpdateFailure
import com.loadz.appupdate.AppUpdateState
import com.loadz.core.AndroidFormatters
import com.loadz.core.Formatters
import com.loadz.ui.components.LoadersSpacing
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.theme.PillShape
import com.loadz.ui.theme.accentContent

/**
 * The app-update screen: finds the newest published release, downloads it, checks it, and hands it
 * to Android's installer. The last tap is always the user's, because Android does not allow a
 * silent install outside an app store.
 */
@Composable
fun AppUpdateScreen(
  viewModel: AppUpdateViewModel,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val partialBytes by viewModel.partialBytes.collectAsStateWithLifecycle()

  LaunchedEffect(Unit) {
    // Always ask again when the screen opens: a release published while the app was already
    // running used to be invisible here, because a successful check left the screen on its old
    // answer until the next process start.
    viewModel.check()
  }
  LifecycleResumeEffect(Unit) {
    viewModel.refreshInstallPermission()
    onPauseOrDispose {}
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.background,
    topBar = {
      LoadersTopBar(
        title = stringResource(R.string.app_update_title),
        onNavigateBack = onNavigateBack,
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .verticalScroll(rememberScrollState())
        .padding(LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
    ) {
      when (val current = state) {
        is AppUpdateState.Idle, is AppUpdateState.Checking -> CheckingCard()

        is AppUpdateState.UpToDate -> StatusCard(
          icon = Icons.Default.CheckCircle,
          title = stringResource(R.string.app_update_uptodate, viewModel.installedVersion),
          body = stringResource(R.string.app_update_installed_label, viewModel.installedVersion),
          testTag = "app_update_uptodate",
        )

        is AppUpdateState.Available -> ReleaseCard(
          versionName = current.release.versionName,
          installedVersion = viewModel.installedVersion,
          sizeBytes = current.release.apkSizeBytes,
          notes = ReleaseNotes.display(
            context = androidx.compose.ui.platform.LocalContext.current,
            versionName = current.release.versionName,
            rawNotes = current.release.notes,
            language = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language,
          ),
          primaryLabel = if (partialBytes > 0L) {
            stringResource(R.string.app_update_resume_cta)
          } else {
            stringResource(R.string.app_update_download_cta)
          },
          primaryTag = "app_update_download_button",
          onPrimary = viewModel::resumeOrDownload,
          secondaryLabel = stringResource(R.string.app_update_recheck),
          onSecondary = viewModel::check,
        )

        is AppUpdateState.Downloading -> DownloadingCard(
          versionName = current.release.versionName,
          progressPercent = current.progressPercent,
          downloadedBytes = current.downloadedBytes,
          totalBytes = current.totalBytes,
        )

        is AppUpdateState.Retrying -> RetryingCard(
          attempt = current.attempt,
          maxAttempts = current.maxAttempts,
          downloadedBytes = current.downloadedBytes,
          totalBytes = current.totalBytes,
        )

        is AppUpdateState.ReadyToInstall -> ReadyCard(
          versionName = current.release.versionName,
          sha256 = current.sha256,
          primaryLabel = stringResource(R.string.app_update_install_cta),
          primaryTag = "app_update_install_button",
          onPrimary = viewModel::openInstaller,
        )

        is AppUpdateState.NeedsInstallPermission -> PermissionCard(
          sha256 = current.sha256,
          onOpenSettings = viewModel::openInstallPermissionSettings,
          onRecheck = viewModel::refreshInstallPermission,
          onInstall = viewModel::openInstaller,
        )

        is AppUpdateState.Failed -> FailureCard(
          failure = current.failure,
          detail = current.detail,
          canResume = partialBytes > 0L,
          onRetry = {
            if (current.release != null || partialBytes > 0L) {
              viewModel.resumeOrDownload()
            } else {
              viewModel.check()
            }
          },
        )
      }

      Text(
        text = stringResource(R.string.app_update_no_silent_install),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
          .padding(top = LoadersSpacing.xs)
          .testTag("app_update_silent_install_note"),
      )
    }
  }
}

@Composable
private fun CheckingCard() {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("app_update_checking"),
  ) {
    Row(
      modifier = Modifier.padding(LoadersSpacing.md),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
    ) {
      CircularProgressIndicator(
        color = MaterialTheme.accentContent,
        modifier = Modifier.size(24.dp),
      )
      Text(
        text = stringResource(R.string.app_update_checking),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
private fun StatusCard(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  body: String,
  testTag: String,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag(testTag),
  ) {
    Column(
      modifier = Modifier.padding(LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xxs),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.accentContent,
        modifier = Modifier.size(28.dp),
      )
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = body,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun ReleaseCard(
  versionName: String,
  installedVersion: String,
  sizeBytes: Long?,
  notes: String,
  primaryLabel: String,
  primaryTag: String,
  onPrimary: () -> Unit,
  secondaryLabel: String,
  onSecondary: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    tonalElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("app_update_available"),
  ) {
    Column(
      modifier = Modifier.padding(LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
      ) {
        Icon(
          imageVector = Icons.Default.Download,
          contentDescription = null,
          tint = MaterialTheme.accentContent,
          modifier = Modifier.size(24.dp),
        )
        Text(
          text = stringResource(R.string.app_update_available_title, versionName),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.testTag("app_update_version"),
        )
      }
      Text(
        text = stringResource(R.string.app_update_installed_label, installedVersion),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (sizeBytes != null && sizeBytes > 0L) {
        Text(
          text = stringResource(
            R.string.app_update_size,
            AndroidFormatters.formatBytes(androidx.compose.ui.platform.LocalContext.current, sizeBytes),
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (notes.isNotBlank()) {
        Text(
          text = stringResource(R.string.app_update_notes_title),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = notes,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag("app_update_notes"),
        )
      }
      Row(
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FilledTonalButton(
          onClick = onPrimary,
          shape = PillShape,
          colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
          ),
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(primaryTag),
        ) {
          Text(primaryLabel)
        }
        OutlinedButton(
          onClick = onSecondary,
          shape = PillShape,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("app_update_recheck_button"),
        ) {
          Text(secondaryLabel)
        }
      }
    }
  }
}

@Composable
private fun DownloadingCard(
  versionName: String,
  progressPercent: Float,
  downloadedBytes: Long,
  totalBytes: Long?,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("app_update_downloading"),
  ) {
    Column(
      modifier = Modifier.padding(LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Text(
        text = stringResource(R.string.app_update_downloading, progressPercent.toInt()),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      LinearProgressIndicator(
        progress = { (progressPercent / 100f).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.accentContent,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
      )
      Text(
        text = if (totalBytes != null && totalBytes > 0L) {
          "${AndroidFormatters.formatBytes(context, downloadedBytes)} / ${AndroidFormatters.formatBytes(context, totalBytes)}"
        } else {
          AndroidFormatters.formatBytes(context, downloadedBytes)
        },
        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = versionName,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun RetryingCard(
  attempt: Int,
  maxAttempts: Int,
  downloadedBytes: Long,
  totalBytes: Long?,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("app_update_retrying"),
  ) {
    Column(
      modifier = Modifier.padding(LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
      ) {
        CircularProgressIndicator(
          color = MaterialTheme.accentContent,
          modifier = Modifier.size(24.dp),
        )
        Text(
          text = stringResource(R.string.app_update_retrying, attempt, maxAttempts),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.testTag("app_update_retrying_text"),
        )
      }
      Text(
        text = if (totalBytes != null && totalBytes > 0L) {
          "${AndroidFormatters.formatBytes(context, downloadedBytes)} / ${AndroidFormatters.formatBytes(context, totalBytes)}"
        } else {
          AndroidFormatters.formatBytes(context, downloadedBytes)
        },
        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun ReadyCard(
  versionName: String,
  sha256: String,
  primaryLabel: String,
  primaryTag: String,
  onPrimary: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
    tonalElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("app_update_ready"),
  ) {
    Column(
      modifier = Modifier.padding(LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Icon(
        imageVector = Icons.Default.CheckCircle,
        contentDescription = null,
        tint = MaterialTheme.accentContent,
        modifier = Modifier.size(28.dp),
      )
      Text(
        text = stringResource(R.string.app_update_ready_title, versionName),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = stringResource(R.string.app_update_ready_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = stringResource(R.string.app_update_sha, sha256.take(16)),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("app_update_sha"),
      )
      FilledTonalButton(
        onClick = onPrimary,
        shape = PillShape,
        colors = ButtonDefaults.filledTonalButtonColors(
          containerColor = MaterialTheme.colorScheme.secondary,
          contentColor = MaterialTheme.colorScheme.onSecondary,
        ),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag(primaryTag),
      ) {
        Text(primaryLabel)
      }
    }
  }
}

@Composable
private fun PermissionCard(
  sha256: String,
  onOpenSettings: () -> Unit,
  onRecheck: () -> Unit,
  onInstall: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
    tonalElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("app_update_permission"),
  ) {
    Column(
      modifier = Modifier.padding(LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Text(
        text = stringResource(R.string.app_update_permission_title),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onErrorContainer,
      )
      Text(
        text = stringResource(R.string.app_update_permission_body),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onErrorContainer,
      )
      Text(
        text = stringResource(R.string.app_update_sha, sha256.take(16)),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onErrorContainer,
      )
      Row(
        horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        FilledTonalButton(
          onClick = onOpenSettings,
          shape = PillShape,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("app_update_permission_settings_button"),
        ) {
          Text(stringResource(R.string.app_update_open_settings))
        }
        OutlinedButton(
          onClick = onRecheck,
          shape = PillShape,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("app_update_permission_recheck_button"),
        ) {
          Text(stringResource(R.string.app_update_recheck))
        }
        OutlinedButton(
          onClick = onInstall,
          shape = PillShape,
          modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag("app_update_permission_install_button"),
        ) {
          Text(stringResource(R.string.app_update_install_cta))
        }
      }
    }
  }
}

@Composable
private fun FailureCard(
  failure: AppUpdateFailure,
  detail: String?,
  canResume: Boolean,
  onRetry: () -> Unit,
) {
  val messageRes = when (failure) {
    AppUpdateFailure.NETWORK -> R.string.app_update_failed_network
    AppUpdateFailure.PARTIAL_FILE -> R.string.app_update_failed_partial_kept
    AppUpdateFailure.VERIFICATION -> R.string.app_update_failed_verify
    AppUpdateFailure.VERIFICATION_UNREADABLE -> R.string.app_update_failed_verify_unreadable
    AppUpdateFailure.VERIFICATION_PACKAGE -> R.string.app_update_failed_verify_package
    AppUpdateFailure.VERIFICATION_VERSION_CODE -> R.string.app_update_failed_verify_version_code
    AppUpdateFailure.VERIFICATION_VERSION_NAME -> R.string.app_update_failed_verify_version_name
    AppUpdateFailure.VERIFICATION_SIGNATURE -> R.string.app_update_failed_verify_signature
    AppUpdateFailure.VERIFICATION_NOT_RELEASE_SIGNED -> R.string.app_update_failed_verify_not_release
    AppUpdateFailure.DOWNLOAD_FAILED -> R.string.app_update_failed_partial
    AppUpdateFailure.NO_RELEASE, AppUpdateFailure.NO_APK -> R.string.app_update_failed_generic
  }
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("app_update_failed"),
  ) {
    Column(
      modifier = Modifier.padding(LoadersSpacing.md),
      verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
    ) {
      Icon(
        imageVector = Icons.Default.ErrorOutline,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.error,
        modifier = Modifier.size(28.dp),
      )
      Text(
        text = stringResource(messageRes),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      if (!detail.isNullOrBlank()) {
        Text(
          text = detail,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag("app_update_failed_detail"),
        )
      }
      OutlinedButton(
        onClick = onRetry,
        shape = PillShape,
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("app_update_retry_button"),
      ) {
        Text(
          stringResource(
            if (canResume) R.string.app_update_resume_cta else R.string.app_update_recheck,
          ),
        )
      }
    }
  }
}
