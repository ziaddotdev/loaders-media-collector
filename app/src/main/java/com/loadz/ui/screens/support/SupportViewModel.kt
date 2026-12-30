package com.loadz.ui.screens.support

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.loadz.BuildConfig
import com.loadz.data.repository.DownloadRepository
import com.loadz.domain.model.DownloadStatus
import com.loadz.domain.model.technicalErrorMessage
import com.loadz.support.ReportScreenshot
import com.loadz.support.SupportFormClient
import com.loadz.support.SupportReport
import com.loadz.support.SupportReportBuilder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SupportSendState {
  EDITING,
  SENDING,
  SENT,
  FAILED,

  /** The report was handed to the mail app; the person sends it from there. */
  HANDED_OFF,
}

data class SupportUiState(
  val description: String = "",
  val contactEmail: String = "",
  val emailInvalid: Boolean = false,
  val appVersion: String = "",
  val deviceInfo: String = "",
  val errorCodeName: String? = null,
  val errorHttpStatus: Int? = null,
  val sendState: SupportSendState = SupportSendState.EDITING,
  /** The screen the phone was on when it was shaken, attached to this report. */
  val screenshotPath: String? = null,
  /** A shake opened this screen but the screenshot could not be taken. */
  val screenshotCaptureFailed: Boolean = false,
) {
  val errorSummary: String?
    get() = SupportReportBuilder.errorSummary(errorCodeName, errorHttpStatus)

  val canSend: Boolean
    get() = description.isNotBlank() && sendState != SupportSendState.SENDING
}

class SupportViewModel(
  private val downloadRepository: DownloadRepository,
  private val formClient: SupportFormClient,
  screenshotPath: String? = null,
  screenshotCaptureFailed: Boolean = false,
) : ViewModel() {

  private val _uiState = MutableStateFlow(
    SupportUiState(
      appVersion = SupportReportBuilder.appVersionLabel(
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
      ),
      deviceInfo = SupportReportBuilder.deviceLabel(
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        androidRelease = Build.VERSION.RELEASE,
        sdkInt = Build.VERSION.SDK_INT,
      ),
      screenshotPath = screenshotPath?.takeIf { path -> java.io.File(path).isFile },
      screenshotCaptureFailed = screenshotCaptureFailed,
    ),
  )
  val uiState: StateFlow<SupportUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      runCatching {
        val lastFailure = downloadRepository.allTasks.first()
          .filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.RESUME_UNSUPPORTED }
          .maxByOrNull { it.updatedAt }
        if (lastFailure != null) {
          _uiState.update {
            it.copy(
              errorCodeName = lastFailure.lastErrorCode,
              errorHttpStatus = SupportReportBuilder.httpStatusFrom(
                lastFailure.technicalErrorMessage ?: lastFailure.lastErrorMessage,
              ),
            )
          }
        }
      }
    }
  }

  fun setDescription(value: String) {
    _uiState.update {
      it.copy(
        description = value.take(SupportReportBuilder.MAX_DESCRIPTION_LENGTH),
        emailInvalid = false,
        sendState = it.sendState.afterEditing(),
      )
    }
  }

  fun setContactEmail(value: String) {
    _uiState.update {
      it.copy(
        contactEmail = value.take(MAX_EMAIL_LENGTH),
        emailInvalid = false,
        sendState = it.sendState.afterEditing(),
      )
    }
  }

  /**
   * The report as it stands, or null when the form is not ready (nothing written, or an email that
   * is not an email). Marks the email field when that is what stopped it.
   */
  fun currentReport(): SupportReport? {
    val state = _uiState.value
    if (!state.canSend) return null

    val description = state.description.trim()
    if (description.isEmpty()) return null

    val email = state.contactEmail.trim()
    if (email.isNotEmpty() && !SupportReportBuilder.isValidEmail(email)) {
      _uiState.update { it.copy(emailInvalid = true) }
      return null
    }

    return SupportReportBuilder.build(
      description = description,
      appVersionName = BuildConfig.VERSION_NAME,
      appVersionCode = BuildConfig.VERSION_CODE,
      manufacturer = Build.MANUFACTURER,
      model = Build.MODEL,
      androidRelease = Build.VERSION.RELEASE,
      sdkInt = Build.VERSION.SDK_INT,
      errorCodeName = state.errorCodeName,
      httpStatus = state.errorHttpStatus,
      contactEmail = email,
    )
  }

  /** The mail app has the report: it leaves the phone when the person sends it there. */
  fun markHandedToMail() {
    _uiState.update { it.copy(emailInvalid = false, sendState = SupportSendState.HANDED_OFF) }
  }

  fun send() {
    val report = currentReport() ?: return
    _uiState.update { it.copy(emailInvalid = false, sendState = SupportSendState.SENDING) }
    viewModelScope.launch {
      val result = formClient.submit(report)
      _uiState.update {
        it.copy(
          sendState = if (result.isSuccess) SupportSendState.SENT else SupportSendState.FAILED,
        )
      }
    }
  }

  /** Drops the attached screenshot: the file is deleted, so nothing is left to share. */
  fun removeScreenshot() {
    val path = _uiState.value.screenshotPath
    ReportScreenshot.delete(path)
    _uiState.update { it.copy(screenshotPath = null, screenshotCaptureFailed = false) }
  }

  fun startNewReport() {
    ReportScreenshot.delete(_uiState.value.screenshotPath)
    _uiState.update {
      it.copy(
        description = "",
        contactEmail = "",
        emailInvalid = false,
        sendState = SupportSendState.EDITING,
        screenshotPath = null,
        screenshotCaptureFailed = false,
      )
    }
  }

  private fun SupportSendState.afterEditing(): SupportSendState =
    if (this == SupportSendState.SENT || this == SupportSendState.FAILED) {
      SupportSendState.EDITING
    } else {
      this
    }

  class Factory(
    private val downloadRepository: DownloadRepository,
    private val formClient: SupportFormClient,
    private val screenshotPath: String? = null,
    private val screenshotCaptureFailed: Boolean = false,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return SupportViewModel(
        downloadRepository = downloadRepository,
        formClient = formClient,
        screenshotPath = screenshotPath,
        screenshotCaptureFailed = screenshotCaptureFailed,
      ) as T
    }
  }

  private companion object {
    const val MAX_EMAIL_LENGTH = 120
  }
}
