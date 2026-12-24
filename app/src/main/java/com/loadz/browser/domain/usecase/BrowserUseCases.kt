package com.loadz.browser.domain.usecase

import com.loadz.browser.domain.BrowserRepository
import com.loadz.browser.domain.BrowserUrlPolicy

class RecordVisitUseCase(
  private val browserRepository: BrowserRepository,
) {
  suspend operator fun invoke(url: String?, title: String?, isIncognito: Boolean) {
    if (isIncognito) return
    val raw = url?.trim() ?: return
    if (!BrowserUrlPolicy.isHttpOrHttps(raw)) return
    browserRepository.recordVisit(raw, title)
  }
}

class AddBookmarkUseCase(
  private val browserRepository: BrowserRepository,
) {
  suspend operator fun invoke(url: String?, title: String?): Boolean {
    val raw = url?.trim() ?: return false
    if (!BrowserUrlPolicy.isHttpOrHttps(raw)) return false
    return browserRepository.addOrUpdateBookmark(raw, title.orEmpty())
  }
}
