package com.loadz.ui.screens.support

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.loadz.ui.components.LoadersSpacing
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.loadz.BuildConfig
import com.loadz.R
import com.loadz.support.ReportScreenshot
import com.loadz.support.SupportReportBuilder
import com.loadz.support.SupportMail
import com.loadz.ui.components.LoadersTopBar
import com.loadz.ui.theme.LoadersTheme
import com.loadz.ui.theme.accentContent
import java.io.File

@Composable
fun SupportScreen(
  viewModel: SupportViewModel,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current

  val shareScreenshot: () -> Unit = {
    val path = uiState.screenshotPath
    if (path != null) {
      val shared = ReportScreenshot.share(
        context = context,
        file = File(path),
        subject = context.getString(
          R.string.support_screenshot_share_subject,
          BuildConfig.VERSION_NAME,
          BuildConfig.VERSION_CODE,
        ),
        chooserTitle = context.getString(R.string.support_screenshot_share_chooser),
      )
      if (!shared) {
        Toast.makeText(context, R.string.support_screenshot_share_failed, Toast.LENGTH_SHORT).show()
      }
    }
  }

  // The report leaves through the phone's mail app, with the screenshot attached. A phone with no
  // mail app, or one that will not take the message, falls back to the support form.
  val send: () -> Unit = {
    val report = viewModel.currentReport()
    if (report != null) {
      val screenshot = uiState.screenshotPath?.let { File(it) }
      if (SupportMail.launch(context, report, screenshot)) {
        viewModel.markHandedToMail()
      } else {
        viewModel.send()
      }
    }
  }

  SupportScreenContent(
    uiState = uiState,
    onDescriptionChange = viewModel::setDescription,
    onContactEmailChange = viewModel::setContactEmail,
    onSend = send,
    onStartNewReport = viewModel::startNewReport,
    onNavigateBack = onNavigateBack,
    onRemoveScreenshot = viewModel::removeScreenshot,
    onShareScreenshot = shareScreenshot,
    modifier = modifier,
  )
}

@Composable
fun SupportScreenContent(
  uiState: SupportUiState,
  onDescriptionChange: (String) -> Unit,
  onContactEmailChange: (String) -> Unit,
  onSend: () -> Unit,
  onStartNewReport: () -> Unit,
  onNavigateBack: () -> Unit,
  onRemoveScreenshot: () -> Unit = {},
  onShareScreenshot: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    LoadersTopBar(
      title = stringResource(R.string.support_title),
      onNavigateBack = onNavigateBack,
    )

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
      modifier = Modifier
        .widthIn(max = 720.dp)
        .fillMaxSize(),
      contentPadding = PaddingValues(
        start = 16.dp,
        top = 16.dp,
        end = 16.dp,
        bottom = 24.dp + navBarBottom,
      ),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        WhatWillBeSentCard(uiState)
      }

      val screenshotPath = uiState.screenshotPath
      if (screenshotPath != null) {
        item {
          AttachedScreenshotCard(
            path = screenshotPath,
            onShare = onShareScreenshot,
            onRemove = onRemoveScreenshot,
          )
        }
      } else if (uiState.screenshotCaptureFailed) {
        item {
          Text(
            text = stringResource(R.string.support_screenshot_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("support_screenshot_failed"),
          )
        }
      }

      if (uiState.sendState == SupportSendState.HANDED_OFF) {
        item {
          StatusCard(
            isSuccess = true,
            title = stringResource(R.string.support_mail_handoff_title),
            body = stringResource(R.string.support_mail_handoff_body),
            testTag = "support_mail_handoff_card",
          )
        }
        item {
          TextButton(
            onClick = onStartNewReport,
            modifier = Modifier.testTag("support_send_another"),
          ) {
            Text(stringResource(R.string.support_send_another))
          }
        }
      } else if (uiState.sendState == SupportSendState.SENT) {
        item {
          StatusCard(
            isSuccess = true,
            title = stringResource(R.string.support_sent_title),
            body = stringResource(R.string.support_sent_body),
            testTag = "support_sent_card",
          )
        }
        item {
          TextButton(
            onClick = onStartNewReport,
            modifier = Modifier.testTag("support_send_another"),
          ) {
            Text(stringResource(R.string.support_send_another))
          }
        }
      } else {
        item {
          OutlinedTextField(
            value = uiState.description,
            onValueChange = onDescriptionChange,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("support_description"),
            label = { Text(stringResource(R.string.support_description_label)) },
            placeholder = { Text(stringResource(R.string.support_description_placeholder)) },
            supportingText = { Text(stringResource(R.string.support_description_helper)) },
            minLines = 6,
            maxLines = 12,
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
              focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
              unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
              focusedBorderColor = MaterialTheme.colorScheme.secondary,
              unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
          )
        }

        item {
          Column(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
              value = uiState.contactEmail,
              onValueChange = onContactEmailChange,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("support_email"),
              label = { Text(stringResource(R.string.support_email_label)) },
              placeholder = { Text(stringResource(R.string.support_email_placeholder)) },
              leadingIcon = {
                Icon(
                  imageVector = Icons.Default.Email,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
              },
              singleLine = true,
              isError = uiState.emailInvalid,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
              shape = MaterialTheme.shapes.medium,
              colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                focusedBorderColor = MaterialTheme.colorScheme.secondary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
              ),
            )
            if (uiState.emailInvalid) {
              Text(
                text = stringResource(R.string.support_email_invalid),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp),
              )
            }
          }
        }

        item {
          Button(
            onClick = onSend,
            enabled = uiState.canSend,
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            colors = ButtonDefaults.buttonColors(
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 52.dp)
              .testTag("support_send"),
          ) {
            if (uiState.sendState == SupportSendState.SENDING) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.support_sending),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
              )
            } else {
              Icon(
                imageVector = Icons.Default.Send,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.support_send_button),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }

        if (uiState.sendState == SupportSendState.FAILED) {
          item {
            StatusCard(
              isSuccess = false,
              title = stringResource(R.string.support_failed_title),
              body = stringResource(R.string.support_failed_body),
              testTag = "support_failed_card",
            )
          }
        }

        item {
          Text(
            text = stringResource(R.string.support_no_auto_send),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        // The mail route needs an address that is not published yet. GitHub works today, and the
        // form there cannot take a file on its own, so the button hands the user the two pieces it
        // needs before the form opens: the report text on the clipboard, and the screenshot shared
        // out to somewhere the browser's file picker can reach.
        item {
          val context = LocalContext.current
          val clipboard = LocalClipboardManager.current
          var openFormAfterShare by remember { mutableStateOf(false) }
          val reportCopiedMessage = stringResource(R.string.support_github_copied)
          val shareLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult(),
          ) {
            if (openFormAfterShare) {
              openFormAfterShare = false
              runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ISSUES_URL)))
              }
            }
          }
          val openForm: () -> Unit = {
            runCatching {
              context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ISSUES_URL)))
            }
          }

          Column(verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs)) {
            OutlinedButton(
              onClick = {
                clipboard.setText(
                  AnnotatedString(
                    SupportReportBuilder.clipboardBlock(
                      appVersion = uiState.appVersion,
                      device = uiState.deviceInfo,
                      errorSummary = uiState.errorSummary,
                      description = uiState.description,
                    ),
                  ),
                )
                Toast.makeText(context, reportCopiedMessage, Toast.LENGTH_SHORT).show()

                val path = uiState.screenshotPath
                val chooser = path?.let { filePath ->
                  ReportScreenshot.shareChooserIntent(
                    context = context,
                    file = File(filePath),
                    subject = context.getString(
                      R.string.support_screenshot_share_subject,
                      BuildConfig.VERSION_NAME,
                      BuildConfig.VERSION_CODE,
                    ),
                    chooserTitle = context.getString(R.string.support_screenshot_share_chooser),
                  )
                }
                if (chooser != null) {
                  openFormAfterShare = true
                  runCatching { shareLauncher.launch(chooser) }
                    .onFailure {
                      openFormAfterShare = false
                      openForm()
                    }
                } else {
                  openForm()
                }
              },
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("support_github_button"),
            ) {
              Text(stringResource(R.string.support_github_action))
            }
            Text(
              text = stringResource(R.string.support_github_helper),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun WhatWillBeSentCard(uiState: SupportUiState) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = stringResource(R.string.support_intro_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      IntroLine(stringResource(R.string.support_intro_description))
      IntroLine(stringResource(R.string.support_intro_app_version, uiState.appVersion))
      IntroLine(stringResource(R.string.support_intro_device, uiState.deviceInfo))
      val summary = uiState.errorSummary
      if (summary == null) {
        IntroLine(stringResource(R.string.support_intro_error_none))
      } else {
        IntroLine(stringResource(R.string.support_intro_error, summary))
      }
      if (uiState.screenshotPath != null) {
        IntroLine(stringResource(R.string.support_intro_screenshot))
      }
      val email = uiState.contactEmail.trim()
      if (email.isEmpty()) {
        IntroLine(stringResource(R.string.support_intro_email_none))
      } else {
        IntroLine(stringResource(R.string.support_intro_email, email))
      }
      Text(
        text = stringResource(R.string.support_intro_privacy),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun AttachedScreenshotCard(
  path: String,
  onShare: () -> Unit,
  onRemove: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("support_screenshot_card"),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = stringResource(R.string.support_screenshot_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
      )
      AsyncImage(
        model = File(path),
        contentDescription = stringResource(R.string.support_screenshot_title),
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
        modifier = Modifier
          .fillMaxWidth()
          .height(220.dp)
          .clip(MaterialTheme.shapes.medium)
          .background(MaterialTheme.colorScheme.surfaceContainerLowest)
          .testTag("support_screenshot_image"),
      )
      Text(
        text = stringResource(R.string.support_screenshot_desc),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(
          onClick = onShare,
          modifier = Modifier.testTag("support_screenshot_share"),
        ) {
          Text(stringResource(R.string.support_screenshot_share))
        }
        TextButton(
          onClick = onRemove,
          modifier = Modifier.testTag("support_screenshot_remove"),
        ) {
          Text(stringResource(R.string.support_screenshot_remove))
        }
      }
    }
  }
}

@Composable
private fun IntroLine(text: String) {
  Row(verticalAlignment = Alignment.Top) {
    Text(
      text = "•",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.accentContent,
    )
    Spacer(Modifier.width(8.dp))
    Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
private fun StatusCard(
  isSuccess: Boolean,
  title: String,
  body: String,
  testTag: String,
) {
  val container = if (isSuccess) {
    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
  } else {
    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
  }
  val content = if (isSuccess) {
    MaterialTheme.colorScheme.onSecondaryContainer
  } else {
    MaterialTheme.colorScheme.onErrorContainer
  }

  Surface(
    shape = MaterialTheme.shapes.large,
    color = container,
    modifier = Modifier
      .fillMaxWidth()
      .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(16.dp),
      verticalAlignment = Alignment.Top,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(
        imageVector = if (isSuccess) Icons.Default.CheckCircle else Icons.Default.Warning,
        contentDescription = null,
        tint = content,
        modifier = Modifier.size(20.dp),
      )
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = content,
        )
        Text(
          text = body,
          style = MaterialTheme.typography.bodyMedium,
          color = content,
        )
      }
    }
  }
}

@Preview(showBackground = true)
@Composable
private fun SupportScreenPreview() {
  LoadersTheme {
    SupportScreenContent(
      uiState = SupportUiState(
        description = "",
        appVersion = "1.0.0 (1)",
        deviceInfo = "samsung SM-A525F, Android 14 (API 34)",
        errorCodeName = "URL_EXPIRED",
        errorHttpStatus = 403,
      ),
      onDescriptionChange = {},
      onContactEmailChange = {},
      onSend = {},
      onStartNewReport = {},
      onNavigateBack = {},
    )
  }
}

/** The public issue tracker. The forms there ask for everything a usable report needs. */
private const val ISSUES_URL = "https://github.com/ziaddotdev/loaders-media-collector/issues/new/choose"
