# TASK-01a — التحديث العالق: ملكية الحالة والـ sweep

> **مهمة واحدة مستقلة.** ابعتها لأداة الكود لوحدها، من غير أي ملف تاني.
> **متشغّلش TASK-01b قبل ما دي تخلص والبناء يبقى أخضر.**
> كل أرقام السطور من الريبو `loaders-media-collector` عند `4730262`.

---

## 1) العَرَض

المستخدم يضغط "تحديث المحرك"، التحميل يوصل 100%، وبعدها الشاشة تفضل "بيحدّث…" للأبد. لو قفل التطبيق وفتحه تاني، الزرار يبقى مقفول والحالة لسه "بيحدّث…" ومفيش طريقة يخرج منها.

السبب في سطر واحد: الحالة `UPDATING` بتتكتب في قاعدة البيانات قبل الشغل، ومفيش أي حاجة بتضمن إنها تترجع لحالة نهائية. المسار الوحيد اللي بيحوّلها لـ `UP_TO_DATE` هو نجاح `applyUpdate` عند سطر 791.

---

## 2) إزاي تتأكد إن الإصلاح اشتغل

اعمل التلاتة دول بعد البناء، قبل ما تقول إن المهمة خلصت:

1. **قتل في نص التحميل:** ابدأ تحديث، وبعد ثانيتين `adb shell am force-stop com.ziadev.loaders`. افتح التطبيق: الحالة لازم تبقى `FAILED` (أو `UPDATE_AVAILABLE`)، مش `UPDATING`، والزرار شغال.
2. **قتل بعد التحميل:** ابدأ تحديث، استنى لحد 100%، وبعدها على طول `force-stop`. افتح التطبيق: الزرار شغال والحالة مش عالقة.
3. **الخروج من الشاشة:** ابدأ تحديث وارجع من شاشة الإعدادات (Back) قبل ما يخلص. الشغل لازم يكمّل، ولما ترجع الحالة تبقى `UP_TO_DATE` أو `FAILED`.

---

## 3) برة النطاق

- مفيش لمس للمحركات: CPython، FFmpeg، QuickJS، ملف `python`، محرّك yt-dlp، مكتبة `youtubedl-android`.
- مفيش مكتبة جديدة. كل اللي تحت AndroidX/Kotlin الموجودين.
- مفيش شغل واجهة أو تصميم في الملف ده. الشاشات بتتغير في مهمة تانية.
- مفيش تغيير في شكل التحديث نفسه (نفس الرابط، نفس التحقق، نفس النسخ).

---

## 4) الخطوات

### الخطوة 1 — عمود `updateAttemptStartedAt` (قاعدة البيانات تبقى إصدار 5)

**ليه:** من غير علامة "المحاولة بدأت إمتى" مفيش حاجة تقدر تفرّق بين محاولة شغالة ومحاولة ماتت مع العملية.

**الملفات والسطور:**

| الملف | السطر | التغيير |
|---|---|---|
| `data/db/Entities.kt` | 48-66 (`ComponentInfoEntity`) | عمود جديد |
| `domain/model/ComponentModels.kt` | 28-45 (`ComponentRecord`) | حقل جديد |
| `data/repository/ComponentRepository.kt` | 32-68 (`toDomain`/`toEntity`) | تمرير الحقل |
| `data/db/LoadersDatabase.kt` | 44، 71-103، 114 | `version = 5` + `MIGRATION_4_5` |
| `data/db/ComponentDao.kt` | كامل (31 سطر) | 4 استعلامات |
| `data/repository/ComponentRepository.kt` | 29 | 4 wrappers |

**الكود:**

`data/db/Entities.kt` — جوه `ComponentInfoEntity`، بعد `canRollback` (سطر 66):

```kotlin
  val updateAttemptStartedAt: Long? = null,
```

`domain/model/ComponentModels.kt` — جوه `ComponentRecord`، بعد `canRollback` (سطر 44):

```kotlin
  val updateAttemptStartedAt: Long? = null,
```

`data/repository/ComponentRepository.kt` — في `toDomain()` بعد `canRollback = canRollback,` (سطر 48)، وفي `toEntity()` بعد `canRollback = canRollback,` (سطر 67):

```kotlin
  updateAttemptStartedAt = updateAttemptStartedAt,
```

`data/db/LoadersDatabase.kt`:

```kotlin
// سطر 44
  version = 5,

// جوه companion object، بعد MIGRATION_3_4 (سطر 103)
    val MIGRATION_4_5 = object : Migration(4, 5) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE component_info ADD COLUMN updateAttemptStartedAt INTEGER")
      }
    }

// سطر 114
          .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
```

`data/db/ComponentDao.kt` — جوه الواجهة، قبل `observeHistory` (سطر 26):

```kotlin
  @Query("UPDATE component_info SET updateStatus = 'FAILED', updateAttemptStartedAt = NULL WHERE componentId = :id")
  suspend fun markFailed(id: String)

  @Query("UPDATE component_info SET updateAttemptStartedAt = :ts WHERE componentId = :id")
  suspend fun markAttemptStarted(id: String, ts: Long)

  @Query(
    "UPDATE component_info SET updateStatus = 'FAILED', updateAttemptStartedAt = NULL " +
      "WHERE componentId = :id AND updateStatus = 'UPDATING' AND updateAttemptStartedAt = :ts",
  )
  suspend fun clearAttemptIfStuck(id: String, ts: Long)

  @Query(
    "UPDATE component_info SET updateStatus = 'FAILED', updateAttemptStartedAt = NULL " +
      "WHERE updateStatus = 'UPDATING' AND (updateAttemptStartedAt IS NULL OR updateAttemptStartedAt < :olderThan)",
  )
  suspend fun sweepStaleUpdating(olderThan: Long): Int
```

> ملاحظة: الحالة متخزنة كنص عبر `LoadersTypeConverters` (سطر 27-29 في `LoadersDatabase.kt`)، فـ `'FAILED'` و`'UPDATING'` صح.

`data/repository/ComponentRepository.kt` — بعد `addHistory` (سطر 29):

```kotlin
  suspend fun markFailed(id: String) = dao.markFailed(id)

  suspend fun markAttemptStarted(id: String, ts: Long) = dao.markAttemptStarted(id, ts)

  suspend fun clearAttemptIfStuck(id: String, ts: Long) = dao.clearAttemptIfStuck(id, ts)

  suspend fun sweepStaleUpdating(olderThan: Long): Int = dao.sweepStaleUpdating(olderThan)
```

**اختبار الخطوة:** بعد البناء، التطبيق يفتح على نسخة قديمة من غير مسح البيانات، وبيانات المكونات تفضل موجودة (يعني الـ migration اشتغل).

---

### الخطوة 2 — كل خروج مبكر يقفل الحالة

**المشكلة:** فيه مسارات بترجع `failure` وبتسيب الحالة `UPDATING`.

**الملف:** `updates/OfficialComponentUpdateManager.kt`

**(أ) `verifyUpdate` — سطر 642-645** (الملف المؤقت مش موجود): أضف سطر قبل `return@withContext`:

```kotlin
    val stagedFile = File(stagingDir(componentId), "staged_update.bin")
    if (!stagedFile.exists() || stagedFile.length() == 0L) {
      _updateProgress.value = UpdateProgressState()
      componentRepository.markFailed(componentId)          // ← سطر جديد
      return@withContext Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, "Staged update missing"))
    }
```

**(ب) `applyUpdate` — سطر 704-708:** احذف فحص التنزيلات النشطة من هنا بالكامل (هو اتنقل لـ `runUpdate` في الخطوة 3)، وخلي `applyUpdate` تبدأ بـ:

```kotlin
  override suspend fun applyUpdate(componentId: String): Result<Unit> = withContext(Dispatchers.IO) {
    var comp = componentRepository.getById(componentId)
      ?: return@withContext Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED))
```

**(ج) `applyUpdate` — سطر 716-720** (الملف المؤقت مش موجود): متعملش تنزيل جوه `applyUpdate`، اقفل الحالة وارجع:

```kotlin
    val stagedFile = File(stagingDir(componentId), "staged_update.bin")
    if (!stagedFile.exists()) {
      componentRepository.markFailed(componentId)          // ← بدل الاستدعاء المتداخل
      return@withContext Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, "Staged update missing"))
    }
```

> السبب: الاستدعاء المتداخل ده بيعمل تنزيل كامل جوه دالة بتكتب حالة، وملكية الحالة بتتلخبط.

**(د) `applyUpdate` — الـ catch عند سطر 811:** غلّفه كده:

```kotlin
    } catch (t: Throwable) {
      if (t is CancellationException) {
        withContext(NonCancellable) { componentRepository.markFailed(componentId) }
        throw t
      }
      diagnosticsLog.log("Updates", "Apply failed for $componentId: ${t.message}")
      componentRepository.markFailed(componentId)
      componentRepository.addHistory(
        UpdateHistoryRecord(
          componentId = comp.componentId,
          componentName = comp.displayName,
          fromVersion = previousVersion,
          toVersion = targetVersion,
          sourceUrl = comp.releasePageUrl,
          succeeded = false,
          message = t.message ?: "Apply failed",
          timestamp = System.currentTimeMillis(),
        ),
      )
      Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, t.message))
    } finally {
      _updateProgress.value = UpdateProgressState()
    }
```

**(هـ) `downloadUpdate` — الـ catch عند سطر 522:** نفس المعالجة، أول سطرين جوه الـ catch:

```kotlin
    } catch (t: Throwable) {
      if (t is CancellationException) {
        withContext(NonCancellable) { componentRepository.markFailed(componentId) }
        throw t
      }
      _updateProgress.value = UpdateProgressState()
      componentRepository.markFailed(componentId)
      Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, t.message))
    }
```

**(و) `rollback` — الـ catch عند سطر 905-907:** أضف:

```kotlin
      } catch (t: Throwable) {
        diagnosticsLog.log("Updates", "Rollback failed for $componentId: ${t.message}")
        componentRepository.markFailed(componentId)          // ← سطر جديد
        Result.failure(AppError(ErrorCode.UPDATE_CHECK_FAILED, t.message))
      }
```

**(ز) نجاح `applyUpdate` — سطر 786-791:** صفّر علامة المحاولة مع الحالة النهائية:

```kotlin
      componentRepository.upsert(
        comp.copy(
          installedVersion = verifiedVersion,
          latestKnownVersion = verifiedVersion,
          lastUpdatedAt = now,
          updateStatus = ComponentUpdateStatus.UP_TO_DATE,
          updateAttemptStartedAt = null,                    // ← سطر جديد
          canRollback = backupValid,
          downloadAssetUrl = null,
          checksum = null,
          updateSizeBytes = null,
        ),
      )
```

**(ح) `syncNeededUpdates` — سطر 849-856:** استبدل التلاتة المتفرقة باستدعاء واحد:

```kotlin
    var updatedCount = 0
    for (comp in needed) {
      val res = runUpdate(comp.componentId)
      if (res.isFailure) return@withContext Result.failure(res.exceptionOrNull()!!)
      updatedCount++
    }
    Result.success(updatedCount)
```

---

### الخطوة 3 — `runUpdate`: مالك واحد للسلسلة

**الملف:** `updates/OfficialComponentUpdateManager.kt`

**الاستيرادات** (بعد سطر 24 `import kotlinx.coroutines.withContext`):

```kotlin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
```

**داخل الكلاس، بعد `_updateProgress` (سطر 62):**

```kotlin
  private val updateScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  /** ينفّذ السلسلة كاملة في scope مستقل عن أي شاشة، ويرجّع النتيجة للي عايز يستناها. */
  fun startUpdateInBackground(componentId: String): Deferred<Result<Unit>> =
    updateScope.async { runUpdate(componentId) }

  /** يرجّع المكوّن لحالة قابلة لإعادة المحاولة مهما كانت عالقة. */
  suspend fun resetUpdateState(componentId: String) {
    componentRepository.markFailed(componentId)
    _updateProgress.value = UpdateProgressState()
  }

  suspend fun runUpdate(componentId: String): Result<Unit> = withContext(Dispatchers.IO) {
    val activeDownloads = downloadRepository.allTasks.first().any { it.status.isActiveWork }
    if (activeDownloads) {
      return@withContext Result.failure(IllegalStateException("Active downloads in progress"))
    }

    val startedAt = System.currentTimeMillis()
    componentRepository.markAttemptStarted(componentId, startedAt)
    try {
      val dl = downloadUpdate(componentId)
      if (dl.isFailure) return@withContext failUpdate(componentId, dl.exceptionOrNull())

      val verify = verifyUpdate(componentId)
      if (verify.isFailure) return@withContext failUpdate(componentId, verify.exceptionOrNull())

      applyUpdate(componentId)
    } finally {
      withContext(NonCancellable) {
        componentRepository.clearAttemptIfStuck(componentId, startedAt)
        _updateProgress.value = UpdateProgressState()
      }
    }
  }

  private suspend fun failUpdate(componentId: String, error: Throwable?): Result<Unit> {
    withContext(NonCancellable) { componentRepository.markFailed(componentId) }
    return Result.failure(error ?: AppError(ErrorCode.UPDATE_CHECK_FAILED))
  }
```

> `clearAttemptIfStuck` في الـ `finally` هو شبكة الأمان: بيقفل الحالة بس لو لسه `UPDATING` وبنفس علامة المحاولة. لو `applyUpdate` نجح (بقت `UP_TO_DATE`) أو فشل (بقت `FAILED`)، مش بيلمسها.

**في الواجهة `domain/updates/ComponentUpdateManager.kt`** — أضف بعد سطر 42:

```kotlin
  fun startUpdateInBackground(componentId: String): Deferred<Result<Unit>>
  suspend fun resetUpdateState(componentId: String)
```

مع استيراد:

```kotlin
import kotlinx.coroutines.Deferred
```

---

### الخطوة 4 — الشغل يخرج من `viewModelScope`

**المشكلة:** `applyAvailableUpdate` و`startUpdate` بيشتغلوا في `viewModelScope`، ولما المستخدم يسيب الشاشة الـ scope بيتلغي. حلقة التحميل blocking ومفيهاش نقطة إلغاء، فبتكمّل لـ 100%، وأول نقطة إلغاء هي حدود `withContext`، فبترمي `CancellationException` قبل `verifyUpdate` و`applyUpdate`. النتيجة: تقدم 100% وحالة `UPDATING` للأبد.

**`ui/screens/settings/SettingsViewModel.kt` — استبدل `applyAvailableUpdate` (سطر 274-300) بالكامل:**

```kotlin
  private fun applyAvailableUpdate() = viewModelScope.launch {
    val hasActive = downloadRepository.allTasks.first().any { it.status.isActiveWork }
    if (hasActive) {
      messageState.value = appContext.getString(R.string.update_blocked_active_download)
      return@launch
    }

    val targetId = OfficialComponentUpdateManager.ID_YT_DLP
    // الشغل نفسه في updateScope. الـ await هنا بيتلغي مع الشاشة، الشغل لأ.
    val result = updateManager.startUpdateInBackground(targetId).await()

    if (result.isSuccess) {
      val updated = updateManager.getInstalledComponents()
        .firstOrNull { it.componentId == targetId }
      val ver = updated?.installedVersion ?: uiState.value.updates.latestVersion.orEmpty()
      messageState.value = appContext.getString(R.string.settings_update_success, ver)
    } else if (!uiState.value.updates.autoRollbackNotice) {
      messageState.value = formatUpdateError(result.exceptionOrNull())
    }
  }
```

**وبعدين احذف كل تعيين لـ `updatingState`** في الملف (سطر 281 `updatingState.value = true`، وسطر 283 و288 و292 `updatingState.value = false`). **سيب الـ `MutableStateFlow` نفسه في الـ tuple** عشان ترتيب فهارس الـ `combine` (سطر 96-104) ما يتبدّلش.

**`ui/screens/home/HomeViewModel.kt` — استبدل `startUpdate` (سطر 452-467):**

```kotlin
  fun startUpdate() = viewModelScope.launch {
    updateManager.startUpdateInBackground(OfficialComponentUpdateManager.ID_YT_DLP).await()
  }
```

واحذف `updatingState.value = true/false` من الملف (سطر 454، 458، 463، 466)، وسيب الـ flow في الـ tuple.

**الاستيراد في الملفين:** `import kotlinx.coroutines.await` غير مطلوب (`await` extension على `Deferred`، متاح مباشرة).

---

### الخطوة 5 — sweep عند بدء التطبيق

**ليه:** أي صف `UPDATING` موجود لحظة بدء العملية هو بالتعريف ميت، لأن مفيش تحديث بيعيش بعد قتل العملية.

**الملف:** `LoadersApplication.kt` — جوه `appScope.launch`، **بعد** `seedInitialComponentsIfNeeded` (سطر 30) وقبل `restoreInterruptedTasksOnStartup`:

```kotlin
      runCatching {
        // أي UPDATING عند بدء العملية محاولة ميتة: مفيش تحديث بيكمّل بعد قتل العملية.
        container.componentRepository.sweepStaleUpdating(Long.MAX_VALUE)
      }
```

> `Long.MAX_VALUE` مقصودة: بتصفّر كل الصفوف الـ `UPDATING` بغض النظر عن وقت المحاولة.

---

### الخطوة 6 — الواجهة: الحالة العالقة ما تقفلش الزرار

**`SettingsViewModel.kt` — داخل `uiState` (سطر 106-119):**

```kotlin
    val ytDlp = components.firstOrNull { it.componentId == OfficialComponentUpdateManager.ID_YT_DLP }
    val hasVerifiedAvailable = ytDlp != null &&
      ytDlp.updateStatus == ComponentUpdateStatus.UPDATE_AVAILABLE &&
      !ytDlp.downloadAssetUrl.isNullOrBlank() &&
      OfficialComponentUpdateManager.isValidSha256Hex(ytDlp.checksum)

    // محاولة أحدث من 10 دقايق = شغالة فعلًا. أقدم = سايبة ومحتاجة إعادة محاولة.
    val attemptFresh = ytDlp?.updateAttemptStartedAt
      ?.let { System.currentTimeMillis() - it < STALE_ATTEMPT_MS } == true

    val status = when {
      ytDlp?.updateStatus == ComponentUpdateStatus.UPDATING && attemptFresh ->
        SimpleUpdateStatus.UPDATING
      checking || ytDlp?.updateStatus == ComponentUpdateStatus.CHECKING ->
        SimpleUpdateStatus.CHECKING
      hasVerifiedAvailable -> SimpleUpdateStatus.UPDATE_AVAILABLE
      ytDlp?.updateStatus == ComponentUpdateStatus.UNAVAILABLE ||
        ytDlp?.updateStatus == ComponentUpdateStatus.FAILED -> SimpleUpdateStatus.UNAVAILABLE
      else -> SimpleUpdateStatus.UP_TO_DATE
    }
```

مع ثابت في نفس الملف (جوه `companion object` أو فوق الكلاس):

```kotlin
private const val STALE_ATTEMPT_MS = 10 * 60_000L
```

**`HomeViewModel.kt` — نفس المنطق عند سطر 179-184:**

```kotlin
    val attemptFresh = ytDlp?.updateAttemptStartedAt
      ?.let { System.currentTimeMillis() - it < 10 * 60_000L } == true

    val updateStatus = when {
      ytDlp?.updateStatus == ComponentUpdateStatus.UPDATING && attemptFresh ->
        SimpleUpdateStatus.UPDATING
      hasVerifiedAvailable -> SimpleUpdateStatus.UPDATE_AVAILABLE
      else -> SimpleUpdateStatus.UP_TO_DATE
    }
```

**`SettingsViewModel.onPrimaryUpdateAction` (سطر 259-267):** سيبها زي ما هي. لما المحاولة تبقى قديمة، الحالة بتبقى مش `UPDATING` فالزرار بيشتغل.

---

## 5) التحقق النهائي

بعد البناء، نفّذ التلات اختبارات اللي في القسم 2. وكمان:

```bash
# لازم يرجع فاضي: مفيش كتابة UPDATING من غير markAttemptStarted قبلها
rg -n "ComponentUpdateStatus.UPDATING" app/src/main/java/com/example/updates/OfficialComponentUpdateManager.kt

# لازم يرجع 4 نتايج (الاستعلامات الجديدة)
rg -n "markFailed|markAttemptStarted|clearAttemptIfStuck|sweepStaleUpdating" app/src/main/java/com/example/data
```

وفي اللوج (`DiagnosticsLog`، تاج `Updates`): مفيش "Apply failed" متكرر كل مرة يفتح التطبيق.

---

## 6) متلمسش

- `app/src/main/java/com/example/media/FfmpegMediaMerger.kt` — محرك.
- أي ملف تحت `youtubedl-android` أو مكتبة `python` أو الـ FFmpeg.
- `libs.versions.toml` — مفيش ترقية مكتبات في المهمة دي.
- أي شاشة أو لون أو تصميم.
- `isMinifyEnabled` / `proguard-rules.pro`.

## 7) لو حصل خطأ

- **`Cannot find setter for field updateAttemptStartedAt`** أو خطأ Room في الـ schema: تأكد إن `version = 5` و`MIGRATION_4_5` متسجلين في `addMigrations`، وإن العمود في الـ entity اسمه بالظبط `updateAttemptStartedAt`.
- **`Deferred` مش معروف في الواجهة:** تأكد من `import kotlinx.coroutines.Deferred` في `ComponentUpdateManager.kt`.
- **الحالة بتفضل `UPDATING` بعد القتل:** الـ sweep مش متسجل. تأكد إنه جوه `appScope.launch` بعد `seedInitialComponentsIfNeeded`.
