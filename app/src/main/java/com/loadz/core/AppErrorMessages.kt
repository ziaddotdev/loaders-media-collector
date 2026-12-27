package com.loadz.core

import android.content.Context
import com.loadz.R

/**
 * The app-side half of [AppError]: turning an error code into the localized sentence a screen
 * shows. It lives with the app because it needs resources; the error model itself stays pure so
 * the engine layer can be built and tested without Android.
 */

fun AppError.userMessage(context: Context): String {
  val resId = when (code) {
    ErrorCode.INVALID_URL -> R.string.error_invalid_url
    ErrorCode.UNSUPPORTED_SOURCE -> R.string.error_unsupported_source
    ErrorCode.ADULT_CONTENT_BLOCKED -> R.string.error_adult_content_blocked
    ErrorCode.PRIVATE_OR_RESTRICTED -> R.string.error_private_or_restricted
    ErrorCode.EXTRACT_FAILED -> R.string.error_extract_failed
    ErrorCode.NO_SUITABLE_FORMAT -> R.string.error_no_suitable_format
    ErrorCode.URL_EXPIRED -> R.string.error_url_expired
    ErrorCode.LOGIN_REQUIRED -> R.string.error_login_required
    ErrorCode.INSUFFICIENT_STORAGE -> R.string.error_insufficient_storage
    ErrorCode.STORAGE_SAVE_FAILED -> R.string.error_storage_save_failed
    ErrorCode.NETWORK_LOST -> R.string.error_network_lost
    ErrorCode.WIFI_REQUIRED -> R.string.error_wifi_required
    ErrorCode.MERGE_FAILED -> R.string.error_merge_failed
    ErrorCode.VERIFY_FAILED -> R.string.error_verify_failed
    ErrorCode.RESUME_UNSUPPORTED -> R.string.error_resume_unsupported
    ErrorCode.ENGINE_INCOMPATIBLE -> R.string.error_engine_incompatible
    ErrorCode.UPDATE_CHECK_FAILED -> R.string.error_update_check_failed
    ErrorCode.CHECKSUM_MISMATCH -> R.string.error_checksum_mismatch
    ErrorCode.SOURCE_NO_AUDIO -> R.string.error_source_no_audio
    ErrorCode.MP3_ENCODING_FAILED -> R.string.error_mp3_encoding_failed
    ErrorCode.RATE_LIMITED -> R.string.error_rate_limited
    ErrorCode.PINTEREST_PAUSED -> R.string.error_pinterest_paused
  }
  return context.getString(resId)
}

/**
 * A throwable's own words, mapped to the app's localized sentence. Nothing raw ever reaches a
 * screen: an unknown failure reads as the app's own extract-failed line.
 */
fun AppError.Companion.localizedMessage(context: Context, throwable: Throwable?): String {
  (throwable as? AppError)?.let { return it.userMessage(context) }
  return fromEngineThrowable(throwable ?: Exception("unknown failure")).userMessage(context)
}
