# TASK-11 — ترقية المكتبات (5 مراحل، كل مرحلة والبناء أخضر)

> **مهمة مستقلة.** مفيش اعتماديات (بس الأفضل بعد TASK-03 لأن الظلال بتتشال).
> **القاعدة الحاكمة:** كل مرحلة commit لوحده. لو مرحلة كسرت البناء، ارجعها هي بس — متسحبش اللي قبلها.
> **مفيش لمس للمحركات:** CPython، FFmpeg، QuickJS، `python`، `yt-dlp`، `youtubedl-android`. الترقية دي بتاعة AndroidX/Compose بس.

---

## 1) العَرَض

المشروع على Compose BOM `2024.09.00` و material3 `1.3.0`. النتيجة: **مفيش** `MotionScheme`، **مفيش** المؤشرات الموجية (`Wavy`)، **مفيش** `LoadingIndicator`، **مفيش** `PredictiveBackHandler`، و`SharedTransitionScope` ناقص. يعني الحركة وحالات التحميل في المهمتين 12 و13 مش ممكن تتعمل على الإصدار الحالي.

**الأرقام دي متحققة من المصدر (18 ديسمبر 2026)، مش من الذاكرة:** `maven-metadata.xml` على `dl.google.com` و`repo1.maven.org`، و`META-INF/com/android/build/gradle/aar-metadata.properties` جوه الـ AARs نفسها.

---

## 2) اختبارات القبول

1. `./gradlew :app:assembleDebug` و`:app:testDebugUnitTest` أخضر بعد **كل** مرحلة.
2. التطبيق بيفتح ويعمل تحميل حقيقي (مش بس شاشة).
3. التحديث الذاتي للمحرك لسه شغال (فحص → تنزيل → تحقق → تثبيت).
4. أندرويد 10 (API 29) لسه مدعوم: `minSdk = 24` ما اتغيرش، والتطبيق بيفتح على جهاز/محاكي API 29.
5. `aapt dump badging app-release.apk | grep sdkVersion` → `sdkVersion:'24'`.

---

## 3) الحقائق اللي بتحدد الخطة

| المكوّن | الحالي | أحدث مستقر |
|---|---|---|
| Compose BOM | 2024.09.00 | **2026.12.00** (ui/animation 1.13.1، material3 1.5.0) |
| material3 | 1.3.0 | **1.5.0** |
| activity-compose | 1.10.1 | **1.13.1** |
| lifecycle | 2.8.7 | **2.11.1** |
| navigation-compose | 2.8.9 | **2.10.2** |
| room | 2.7.0 | **2.8.5** |
| work | 2.10.0 | **2.12.0** |
| core-ktx | 1.18.0 | **1.20.0** |
| datastore-preferences | 1.1.7 | **1.3.0** |
| webkit | 1.14.0 | **1.18.0** |
| kotlinx-serialization-json | 1.8.0 | **1.13.0** |
| kotlinx-coroutines | 1.10.2 | **1.11.0** |
| AGP | 9.1.1 | **9.5.3** |
| Kotlin | 2.4.21 | **2.5.0** |
| KSP | 2.3.14 | **2.3.16** |
| material-icons-* | 1.7.0 | 1.7.8 (المجموعة متجمدة، البوم بيجيبها) |
| okhttp | 4.10.0 | **4.12.1** (آخر 4.x — شوف المرحلة 5) |
| coil | 2.7.0 | 2.7.0 (coil3 في group تاني — سيبها) |

### minSdk: **مش هيتغير**

أرضية AndroidX بقت **23** (Compose UI، lifecycle، navigation، room، work كلهم رفعوا من 21 لـ 23). التطبيق على **24**. يعني أندرويد 10 (29) لسه مدعوم بالكامل، ومفيش أي حاجة بتطلب 29.

### القيد الحقيقي: `compileSdk`

من `aar-metadata.properties` جوه الـ AARs:

| الـ AAR | `minCompileSdk` | `minAndroidGradlePluginVersion` |
|---|---|---|
| `material3-android-1.5.0` | **37** | 9.1.0 |
| `ui-android-1.13.1` | **37** | 9.1.0 |
| `core-ktx-1.20.0` | **37** | 9.1.0 |
| `activity-compose-1.13.1` | 36 | 8.9.1 |
| `work-runtime-ktx-2.12.0` | 35 | 8.6.0 |

المشروع على `compileSdk 36` (سطر 14 في `app/build.gradle.kts`) → لازم 37. `targetSdk` يقدر يفضل 36.

---

## 4) المراحل

### المرحلة 1 — تجهيز البيئة (بدون أي تغيير كود)

1. Android Studio → SDK Manager → ثبّت **Android SDK Platform 37** + Build-Tools المطابقة.
2. `./gradlew :app:assembleDebug` — لازم يفضل أخضر **قبل** أي تعديل.
3. `./gradlew :app:testDebugUnitTest` — سجّل النتيجة عشان تقارن بعدين.

**commit:** مفيش (مفيش تغيير كود).

---

### المرحلة 2 — `compileSdk 37` + AGP

`app/build.gradle.kts` سطر 14:

```kotlin
  compileSdk { version = release(37) { minorApiLevel = 1 } }
```

> سيب `minSdk = 24` و`targetSdk = 36` زي ما هما (سطور 18-19).

`gradle/libs.versions.toml` سطر 2:

```toml
agp = "9.5.3"
```

لو Gradle اشتكى من الإصدار: `gradle/wrapper/gradle-wrapper.properties` → `distributionUrl` لآخر 9.x.

**تحقق:** `assembleDebug` + `testDebugUnitTest` + فتح التطبيق.

**commit:** `chore: compileSdk 37 + AGP 9.5.3`

> لو حصل خطأ في الـ DSL بعد AGP: اقرأ رسالة الـ migration، أغلبها `buildFeatures` و`namespace` (موجودين صح بالفعل) و`packaging`.

---

### المرحلة 3 — Compose BOM + material3 + activity + lifecycle + navigation

`gradle/libs.versions.toml`:

```toml
composeBom = "2026.12.00"
activityCompose = "1.13.1"
lifecycle = "2.11.1"           # lifecycleRuntimeKtx + lifecycleViewmodelCompose
navigationCompose = "2.10.2"
```

الأيقونات: البوم بيحدد 1.7.8 تلقائيًا — متلمسش `material-icons-*`.

**تحقق:** `assembleDebug` + فتح الإعدادات والتنزيلات والمتصفح. راجع قسم "Behavior Changes" في صفحة إصدار material3 1.5.0 على `developer.android.com/jetpack/androidx/releases/compose-material3` قبل الدمج.

**commit:** `chore: Compose BOM 2026.12.00`

---

### المرحلة 4 — Room + Work + core + datastore + webkit

```toml
room = "2.8.5"                 # runtime + ktx + compiler مع بعض
workRuntimeKtx = "2.12.0"
coreKtx = "1.20.0"
datastorePreferences = "1.3.0"
webkit = "1.18.0"
```

**تحقق:** `testDebugUnitTest` (13 كلاس تست، فيهم Room وWorkManager) + فتح التطبيق + تحميل واحد.

**commit:** `chore: Room 2.8.5, Work 2.12.0, core 1.20.0`

---

### المرحلة 5 — Kotlin + KSP + serialization + coroutines + okhttp + robolectric

```toml
kotlin = "2.5.0"               # بيجرّ معاه compose compiler plugin
ksp = "2.3.16"
kotlinxSerializationJson = "1.13.0"
kotlinxCoroutines = "1.11.0"
okhttp = "4.12.1"
robolectric = "4.18.1"
```

> **OkHttp 5.x مش في الخطة.** المشروع بيستخدم `Response`/`body.string()`/`body.contentLength()` في `OfficialComponentUpdateManager` و`AppLicenseInfo` و`SafeNetworkGuard`. 4.12.1 كفاية أمنيًا، والترقية لـ 5.x بند منفصل بمراجعة API.

**تحقق:** `assembleRelease` (R8 هو اللي بيتأثر بتغييرات Kotlin) + `testDebugUnitTest`.

**commit:** `chore: Kotlin 2.5.0 + KSP 2.3.16`

---

## 5) تحذيرات عملية (من القراءة، مش من الذاكرة)

1. **`@ExperimentalMaterial3ExpressiveApi`:** كل الـ APIs الجديدة (MotionScheme، Wavy، LoadingIndicator) عليها الأنوتيشن ده. كل استخدام محتاج `@OptIn(ExperimentalMaterial3ExpressiveApi::class)`. الكلاس نفسه موجود في 1.5.0 (متحقق من `classes.jar`).
2. **Compose Compiler plugin:** المشروع بيستخدم `org.jetbrains.kotlin.plugin.compose` بنفس إصدار Kotlin. ترقية Kotlin بترقّيه تلقائيًا — مفيش إصدار منفصل.
3. **KSP:** مستخدم لـ Room بس (`ksp(libs.androidx.room.compiler)`)، مفيش kapt. مفيش تعارض.
4. **Room:** `room.compiler` و`room.runtime` و`room.ktx` لازم نفس الإصدار (أسماء منفصلة في الكتالوج — حدّثهم مع بعض).
5. **وقت البناء:** أول build بعد الترقية بارد بالكامل، والتقدير +10-25% على dex/R8 (91 ملف Kotlin، 26,205 سطر، 11,105 كلاس أيقونات).
6. **material3 1.5.0 فيها تغييرات سلوك** في مكونات موجودة (`AlertDialog`، `ModalBottomSheet`، `TopAppBar`). اقرأ القسم قبل الدمج، وبعد المرحلة 3 لف على الشاشات دي بالعين.

---

## 6) متلمسش

- `youtubedl-android` وأي حاجة جواها (المحركات).
- `coil` (2.7.0 كفاية، والترقية لـ coil3 تغيير group).
- `core-splashscreen` (مفيش أحدث).
- `targetSdk` (36 كفاية، مفيش داعي لـ 37).
- `minSdk` (24 — أندرويد 10 مدعوم).

## 7) لو مرحلة كسرت البناء

| العرض | السبب المحتمل | الحل |
|---|---|---|
| `Dependency requires compileSdk 37` | المرحلة 2 ما اتنفذتش | نفّذها الأول |
| `minCompileSdk` في رسالة الخطأ | نفس السبب | نفس الحل |
| `Unresolved reference` في Compose | BOM اتغير وواحد من `compose-*` بإصدار صريح | شيل الإصدار الصريح وسيبه للبوم |
| `Room schema changed` | `room.compiler` مش متزامن مع runtime | وحّد الإصدارات |
| خطأ في `ksp` | KSP مش متوافق مع Kotlin | KSP 2.3.16 + Kotlin 2.5.0 مع بعض |
| Gradle رافض AGP | Gradle قديم | wrapper لأحدث 9.x |
