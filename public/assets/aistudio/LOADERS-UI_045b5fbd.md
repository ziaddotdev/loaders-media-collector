# LOADERS-UI — تحديث الواجهة الكامل (TASK-10 → TASK-18)

> **إيه ده:** مستند واحد مدموج من 8 ملفات مهام (TASK-10، 12، 13، 14، 15، 16، 17، 18)، بترتيب التنفيذ، من غير تكرار. كل الكود والتغييرات وأرقام السطور زي ما هي.
> **الريبو:** `ziad-developer-test/loaders-media-collector` عند `4730262` (شجرة النسخة المنشورة v1.0.0).
> **التاريخ:** 19 ديسمبر 2026. **تحليل وقراءة كود بس — مفيش أي تعديل في الريبو.**

---

## القواعد الإلزامية (تتطبق على كل بند)

1. **كل لون من الثيم.** ممنوع `Color(0xFF…)` أو `Color.Black` أو `Color.White` أو `Color.Transparent` في أي شاشة أو مكوّن. اللون من `MaterialTheme.colorScheme.*` بس. (الاستثناء الوحيد: `ui/theme/Color.kt`.)
2. **مفيش ظل ولا elevation خالص.** كل الواجهة مسطحة. الهرمية بحدود `1.dp` بـ `outlineVariant` + `surfaceContainer*`. أي مكوّن M3 ليه elevation افتراضي لازم يتصفّر صراحةً: `AlertDialog(tonalElevation = 0.dp)`، `ModalBottomSheet(tonalElevation = 0.dp)`، `DropdownMenu(tonalElevation = 0.dp, shadowElevation = 0.dp)`، `Card(elevation = CardDefaults.cardElevation(0.dp))`.
3. **مفيش مكتبة طرف تالت جديدة.** أي حل بـ AndroidX/Kotlin الموجودين في المشروع.
4. **مفيش لمس للمحركات.** CPython، FFmpeg، QuickJS، ملف `python`، محرّك yt-dlp، مكتبة `youtubedl-android`. المسموح حواليهم: فحوصات وجود، نسخة، checksum، مهل، رسائل خطأ.
5. **مفيش ميزة بتتشال.** أي إعادة تصميم بتحافظ على كل وظيفة موجودة.
6. **كل مهمة تنتهي ببناء أخضر** (`./gradlew :app:assembleDebug`) + اختبارات القبول بتاعتها.

---

## ترتيب التنفيذ والاعتماديات

| الترتيب | المهمة | بتعمل إيه | الاعتماديات |
|---|---|---|---|
| 1 | **TASK-10** | Material 3 tokens: الأشكال من الثيم، مقياس مسافات واحد، التايب الناقص، كارت موحّد بدل 53 `Surface`، الأيقونات | مفيش (يفضل بعد TASK-03) |
| 2 | **TASK-12** | الحركة: `MotionScheme` من الثيم، `animateContentSize`، انتقالات المحتوى، predictive back، المؤشرات الموجية | TASK-11 |
| 3 | **TASK-13** | حالات التحميل: `LoadersLoadingStates.kt` (شارة، skeleton، كارت فشل) وربطها في `TaskCard` والهوم | TASK-11 |
| 4 | **TASK-14** | الهيكل: `Scaffold` لكل شاشة + `LoadersTopBar` غلاف حول `TopAppBar` + إعادة بناء Home | TASK-10، TASK-11 |
| 5 | **TASK-15** | `TaskCard` بإجراء واحد، تفاصيل المهمة على الموبايل كشيت، شرائح الفلتر، زرار ثابت في شيت الجودات | TASK-13، TASK-14 |
| 6 | **TASK-16** | المكتبة شبكة مع تحديد متعدد، والمكونات `ListItem` + شيت تفاصيل وسجل | TASK-14 |
| 7 | **TASK-17** | الإعدادات: شاشة جذر + 5 شاشات فرعية + قاعدة اختيار موحدة | TASK-04، TASK-14 |
| 8 | **TASK-18** | المتصفح: شريط سفلي، شريط عنوان مخفّف، حالة خطأ للصفحة، السجل والمفضلة والتابات | TASK-09، TASK-14 |

**مهم:** TASK-11 (ترقية المكتبات) وTASK-03 (تنضيف الألوان والظلال) وTASK-04 (الرخصة) وTASK-09 (افتح في المتصفح) ملفات منفصلة — مش جوه المستند ده، بس كلهم لازم يكونوا خلصوا قبل المهمة اللي بتعتمد عليهم.

## إزاي تنفّذ المستند

مهمة واحدة في الجلسة. خلّص → ابنِ → نفّذ اختبارات القبول → commit → اللي بعدها. لو الكوتا خلصت في نص مهمة، اللي بعدها مستقلة (مفيش اعتماد غير اللي في الجدول).

---


# TASK-10 — Material 3 tokens (أشكال، مسافات، تايب، كروت، أيقونات)

**الاعتماديات:** مفيش. يفضل بعد تنضيف الألوان والظلال (TASK-03 — مش في المستند ده).


## المشكلة الحالية

| البند | الحقيقة من الكود |
|---|---|
| الأشكال | الثيم معرّف 5 أشكال (`Theme.kt` سطور 88-94)، بس الكود بيستخدم `MaterialTheme.shapes` **40 مرة** مقابل **62** `RoundedCornerShape(...)` صريح و**56** `RoundedCornerShape(50)` |
| المسافات | مقياسين متداخلين: `16` 81 مرة، `48` 73، `8` 66، `10` 60، `18` 49، `12` 49، `6` 47، `4` 33، `14` 31، `20` 27 |
| التايب | 12 دور من 15. الناقص: `displayLarge`، `displayMedium`، `headlineLarge`. وفيه `titleSmall = 14.5sp` (مش على شبكة الـ sp) |
| الكروت | `Card` **صفر** مرة، `ElevatedCard` مرة (`ComponentsScreen.kt` 247)، `Surface(` **53 مرة** |
| الأيقونات | 68 `Icons.Default` مقابل 4 `Icons.Outlined` وصفر `Icons.Rounded` |

---


## اختبارات القبول

1. غيّر `LoadersShapes.large` لـ `RoundedCornerShape(4.dp)` مؤقتًا وأعد البناء: **كل** الكروت والحوارات والشيتات لازم تتأثر. لو فيه حاجة ما اتأثرتش، يعني فيها شكل صريح لسه.
2. `rg -c "RoundedCornerShape\(50\)" app/src/main/java` → صفر (أو قيم مبرَّرة بتعليق).
3. المظهر العام ما اتغيرش: نفس الألوان، نفس التخطيط، صفر ظل.
4. `./gradlew assembleDebug` أخضر.

---


## الخطوات

### 3-أ) الأشكال من الثيم

`ui/theme/Theme.kt` سطور 88-94:

```kotlin
val LoadersShapes = Shapes(
  extraSmall = RoundedCornerShape(10.dp),
  small = RoundedCornerShape(16.dp),
  medium = RoundedCornerShape(22.dp),
  large = RoundedCornerShape(28.dp),
  extraLarge = RoundedCornerShape(34.dp),
)
/** الحبة (pill): الشكل الافتراضي لأزرار M3 والشارات. */
val PillShape = RoundedCornerShape(50)
```

**الاستبدال الميكانيكي** (بالترتيب ده):

| من | إلى |
|---|---|
| `RoundedCornerShape(50)` | `PillShape` |
| `RoundedCornerShape(28.dp)` | `MaterialTheme.shapes.large` |
| `RoundedCornerShape(22.dp)` | `MaterialTheme.shapes.medium` |
| `RoundedCornerShape(16.dp)` | `MaterialTheme.shapes.small` |
| `RoundedCornerShape(10.dp)` | `MaterialTheme.shapes.extraSmall` |
| `RoundedCornerShape(34.dp)` | `MaterialTheme.shapes.extraLarge` |

أكتر الملفات: `DownloadsScreen.kt` (9)، `SettingsScreen.kt` (8)، `FormatSelectionSheet.kt` (8)، `ExternalShareActivity.kt` (7)، `HomeScreen.kt` (6).

> **استثناءات مسموحة** (علّق عليها `// intentional shape: …`): الأشكال اللي مش على السكيل ومقصودة، زي شريحة الجودة في `FormatSelectionSheet.kt` سطور 700-760.

### 3-ب) مقياس المسافات

`ui/components/LoadersDesignSystem.kt` — أضف:

```kotlin
object LoadersSpacing {
  val xxs = 4.dp
  val xs = 8.dp
  val sm = 12.dp
  val md = 16.dp
  val lg = 24.dp
  val xl = 32.dp
}
```

**التحويل:** `6 → xxs` أو `xs` · `10 → xs` أو `sm` · `14 → sm` · `18 → md` · `22 → lg` · `26 → lg`.

**متلمسش:** `48.dp` (مساحة لمس، مش مسافة تخطيط)، `1.dp`/`2.dp` (حدود)، `720.dp`/`520.dp`/`360.dp` (أبعاد تخطيط — انقلها لـ `LoadersAdaptiveSpecs` لو حابب).

> **مهم:** طبّق التحويل على `Arrangement.spacedBy(...)` و`padding(...)` بس. أي `size(...)` أو `heightIn(...)` مساحة عنصر مش مسافة.

### 3-ج) التايب

`ui/theme/Type.kt` سطور 35-125 — أضف الأدوار الناقصة:

```kotlin
displayLarge = TextStyle(fontFamily = BrandDisplayFont, fontWeight = FontWeight.Bold, fontSize = 57.sp, lineHeight = 64.sp),
displayMedium = TextStyle(fontFamily = BrandDisplayFont, fontWeight = FontWeight.Bold, fontSize = 45.sp, lineHeight = 52.sp),
headlineLarge = TextStyle(fontFamily = BodyUiFont, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp),
```

وغيّر `titleSmall` من `14.5.sp` لـ `14.sp`.

> **تحذير من الكود:** `BrandDisplayFont` (Space Grotesk) مكتوب في تعليق سطر 12 إنه "never used for Arabic copy"، و`displaySmall` معرّف بيه. النص العربي على `displaySmall`/`displayLarge`/`displayMedium` هيقع على خط بديل. الحل: خلي `display*` على `BodyUiFont` (خط عربي)، وسيب `BrandDisplayFont` للـ wordmark بس. **ده الأصح طالما التطبيق عربي أولًا.**

### 3-د) كارت موحّد بدل 53 `Surface`

`ui/components/LoadersDesignSystem.kt` — أضف:

```kotlin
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
    defaultElevation = 0.dp, pressedElevation = 0.dp, focusedElevation = 0.dp,
    hoveredElevation = 0.dp, draggedElevation = 0.dp, disabledElevation = 0.dp,
  )
  if (onClick != null) {
    Card(onClick = onClick, shape = shape, colors = colors, elevation = elevation, border = border, modifier = modifier, content = content)
  } else {
    Card(shape = shape, colors = colors, elevation = elevation, border = border, modifier = modifier, content = content)
  }
}
```

**القاعدة:** كل `Surface(shape = …, border = …, color = surfaceContainer*)` بيشتغل ككارت → `LoadersCard`. الكروت القابلة للضغط تبقى `LoadersCard(onClick = …)` بدل `Modifier.clickable` جوه `Surface` (بتاخد ripple و semantics صح).

**سيب `Surface`** للحالات اللي فعلاً صندوق بحدود مخصصة (صندوق نص الرخصة، أزرار مخصصة) — بس بـ `tonalElevation = 0.dp`.

### 3-هـ) الأيقونات

قاعدة واحدة، مش استبدال شامل:

- `Icons.Outlined` لعناصر التنقل **غير النشطة** (`NavigationBar`/`NavigationRail`).
- `Icons.Filled` للنشطة وللأكشن الأساسي.
- `Icons.Outlined` للأكشنات الثانوية في الشرائط.

طبّقها على `MainActivity.kt` سطور 492-556 (شريط التنقل) و`HomeScreen.kt` سطر 840 (زرار المتصفح) و`SettingsScreen.kt`.

> `material-icons-extended` مستخدم بـ 82 أيقونة من 11,105 كلاس — R8 بيشيل الباقي، فمفيش مشكلة أداء.

### 3-و) الثيم المتحرك (اختياري، 10 دقايق)

`Theme.kt` سطور 137-159 — `animatedColorScheme` بيحرّك 9 أدوار بس. أضف:

```kotlin
val secondary by animateColorAsState(target.secondary, spec, label = "secondary")
val onSecondary by animateColorAsState(target.onSecondary, spec, label = "onSecondary")
val tertiary by animateColorAsState(target.tertiary, spec, label = "tertiary")
val outline by animateColorAsState(target.outline, spec, label = "outline")
val outlineVariant by animateColorAsState(target.outlineVariant, spec, label = "outlineVariant")
val error by animateColorAsState(target.error, spec, label = "error")
val surfaceContainerLowest by animateColorAsState(target.surfaceContainerLowest, spec, label = "surfaceLowest")
val surfaceContainerHighest by animateColorAsState(target.surfaceContainerHighest, spec, label = "surfaceHighest")
```

وزوّدهم في `target.copy(...)`. البديل الأرخص: شيل `animateThemeSwitch` خالص (تبديل فوري، كود أقل).

---


## ملاحظات من الكود (صح بالفعل، متصلحهاش)

- المكونات المخصصة كلها بتلف مكونات M3 وتاخد ألوانها من `colorScheme`.
- مفيش عنصر قابل للضغط أصغر من 48dp.
- صفر `padding(left=/right=)`، و6 أيقونات `AutoMirrored`.
- `rememberReduceMotion` محترم في كل المكونات.


## التحقق النهائي

```bash
rg -c "RoundedCornerShape\(50\)" app/src/main/java          # صفر
rg -c "MaterialTheme.shapes\." app/src/main/java            # رقم أكبر من 40 بكتير
rg -n "14\.5\.sp" app/src/main/java                         # فاضي
rg -n "CardDefaults.cardElevation\(defaultElevation = 0\.dp" app/src/main/java | wc -l
```

وبعد البناء، شوف الشاشات الخمسة (الإعدادات، التحميلات، المكتبة، المكوّنات، الهوم) في الفاتح والداكن.

---


---


# TASK-12 — الحركة الحديثة

**الاعتماديات:** TASK-11 ترقية المكتبات (مش في المستند ده) — الحركة الجديدة مش موجودة في الإصدار القديم.


## المشكلة الحالية

**الموجود فعلًا (متلمسوش، ده صح):**
- `LoadersMotionSpecs` (`ui/components/LoadersMotion.kt` سطور 64-78): `DURATION_FAST=160`، `STANDARD=240`، `EMPHASIZED=320`، وسبرنجات (`expressiveSpring` 0.78/MediumLow، `snappySpring`).
- `rememberReduceMotion()` (سطور 97-100) بيقرأ `Settings.Global.ANIMATOR_DURATION_SCALE`.
- 17 `AnimatedVisibility` + 25 `animate*AsState`/`AnimatedContent` + انتقالات `NavHost` (`MainActivity.kt` سطر 556).

**الناقص:**
1. المدد مكتوبة يدويًا ومش من `MaterialTheme.motionScheme` (مستحيل على 1.3.0).
2. `PredictiveBackHandler` صفر استخدام، و`enableOnBackInvokedCallback` مش في المانيفست.
3. مفيش shared transitions.
4. المؤشرات `LinearProgressIndicator`/`CircularProgressIndicator` عادية، مش Wavy/LoadingIndicator.

---


## اختبارات القبول

1. تبديل الوضع فاتح/داكن: نفس إحساس الحركة الحالي (مفيش قفزة جديدة).
2. رجوع من المتصفح بالـ back gesture: التطبيق بيقفل بسلاسة (predictive back)، مش بيقفز.
3. `reduce motion` مفعّل في إعدادات النظام: **صفر** حركة (tween(0) / None) في كل الحالات الجديدة.
4. شريط التقدم في `TaskCard` بقى موجي (wavy) والنسبة بتتحرك بسلاسة.
5. `./gradlew assembleDebug` أخضر وكل الاختبارات الوحدة ناجحة.

---


## الخطوات

### الخطوة 1 — الحركة من الـ `MotionScheme`

`ui/components/LoadersMotion.kt` سطور 64-78 — **سيب الثوابت** (لسه مستخدمة في أماكن غير composable) وأضف النسخ الجديدة جنبها:

```kotlin
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
object LoadersMotionSpecs {
  const val DURATION_FAST = 160
  const val DURATION_STANDARD = 240
  const val DURATION_EMPHASIZED = 320

  // الافتراضي: من الثيم، ومتزامن مع M3 Expressive
  @Composable
  fun <T> expressiveSpring(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultSpatialSpec()

  @Composable
  fun <T> snappySpring(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.fastSpatialSpec()

  @Composable
  fun <T> effectsSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.defaultEffectsSpec()

  @Composable
  fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = MaterialTheme.motionScheme.slowEffectsSpec()
}
```

**الترحيل:** كل استخدام داخل composable يتحول للنسخة الجديدة. الاستخدامات في كود غير composable (زي `animatable` جوه ViewModel) تفضل على `tween(DURATION_*)`.

> لو الدالة الحالية بنفس الاسم وبتتنادى من 30 مكان، الحل الأقل مخاطرة: سمّي الجديدة `expressiveSpringFromTheme()` وسيب القديمة، وبدّل تدريجيًا.

### الخطوة 2 — `animateContentSize` على `TaskCard`

`ui/components/TaskCard.kt` — على الـ container الخارجي (الكارت/`Surface`):

```kotlin
Modifier.animateContentSize(animationSpec = LoadersMotionSpecs.expressiveSpring())
```

**ليه:** الكارت بيطول ويقصر لما يظهر شريط التقدم أو رسالة الفشل. دلوقتي بيقفز.

### الخطوة 3 — انتقالات المحتوى اللي بتتبدل فجأة

**(أ) بانر التحديث — `HomeScreen.kt` سطور 815-850:**

```kotlin
AnimatedContent(
  targetState = updates.status,
  transitionSpec = {
    (fadeIn(tween(if (reduceMotion) 0 else 160)) + scaleIn(initialScale = 0.96f)) togetherWith
      fadeOut(tween(if (reduceMotion) 0 else 120))
  },
  label = "updateBanner",
) { status -> /* نفس المحتوى الحالي */ }
```

**(ب) لوحة تفاصيل المهمة — `DownloadsScreen.kt` سطور 345-400:**

```kotlin
AnimatedContent(
  targetState = selectedTaskId,
  transitionSpec = {
    (slideInHorizontally { it / 12 } + fadeIn()) togetherWith fadeOut()
  },
  label = "taskDetails",
) { id -> /* نفس المحتوى */ }
```

**(ج) `LibraryScreen.kt` سطر 328 — shared transition (آخر حاجة، اختيارية):**

```kotlin
sharedTransitionLayout {
  // في القائمة
  Modifier.sharedElement(rememberSharedContentState(key = "thumb-${task.id}"), animatedVisibilityScope)
  // في شاشة العرض
  Modifier.sharedBounds(rememberSharedContentState(key = "thumb-${task.id}"), animatedVisibilityScope)
}
```

> محتاجة `androidx.compose.animation` 1.13.1 (`SharedTransitionScope` موجود). التكلفة: تعديل شاشتين + تمرير `AnimatedVisibilityScope`. الفايدة جمالية بحتة — اعملها آخر حاجة، ولو الوقت ضيق سيبها.

### الخطوة 4 — Predictive back

**(أ) `app/src/main/AndroidManifest.xml`** جوه `<application>`:

```xml
    android:enableOnBackInvokedCallback="true"
```

**(ب) `BrowserScreen.kt`** — الرجوع من التصفح:

```kotlin
val backProgress = remember { Animatable(0f) }
PredictiveBackHandler(enabled = canGoBack) { progress ->
  backProgress.snapTo(progress.progress)
}
```

واستخدم `backProgress.value` في أي تأثير بصري (تحريك الشاشة ناحية اليمين/الشمال بمقدار `backProgress.value * 40.dp`).

**(ج) `DownloadsScreen.kt`** — إغلاق لوحة التفاصيل بنفس الطريقة.

> `PredictiveBackHandler` موجود في activity-compose 1.13.1. لو الكومبايلر مش لاقيه، اتأكد إن `activityCompose` اتحدث في TASK-11.

### الخطوة 5 — المؤشرات الموجية

`ui/components/LoadersMotion.kt` سطور 137-180 (`LoadersExpressiveProgressBar`) — بدّل `LinearProgressIndicator` بـ:

```kotlin
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
LinearWavyProgressIndicator(
  progress = { if (reduceMotion) clamped else animatedProgress },
  modifier = semanticsMod,
  color = indicatorColor,
  trackColor = trackColor,
)
```

الـ API العام للمكوّن ما بيتغيرش، فكل استخداماته (TaskCard، Downloads، Settings) هتكسب الشكل الجديد من غير تعديل.

**الـ 8 `CircularProgressIndicator`:** في الحالات اللي **مفيهاش نسبة** (checking، syncing، loading) بدّلها بـ `LoadingIndicator()`:

| الملف | السطر |
|---|---|
| `DownloadsScreen.kt` | 238 |
| `ComponentsScreen.kt` | 141، 223 |
| `BrowserScreen.kt` | 701 |
| `HomeScreen.kt` | 835 |
| `AppLicenseDialog.kt` | 279 |

**سيب** `CircularProgressIndicator` جوه زرار التحديث في `SettingsScreen.kt` سطر 790 — المكان ضيق لـ `LoadingIndicator`.

---


## قواعد الحركة (إلزامية لأي حركة جديدة)

1. **حركة واحدة في المرة.** لو الحالة بتغيّر شريط تقدم وزرار، حرّك الاتنين بتسلسل (`delay(40)`) أو خلّي الزرار يتبدل فورًا.
2. **المدة 120-320 مللي.** أقل من 100 = وميض، أكتر من 400 = تقيل. `FAST` للتبديلات الصغيرة، `STANDARD` للحوارات والأسطح، `EMPHASIZED` للانتقالات بين الشاشات.
3. **`rememberReduceMotion()` في كل حركة جديدة** — `tween(0)` أو `EnterTransition.None` لما يكون مفعّل.
4. **مفيش حركة على أول رسم.** `AnimatedVisibility` جديد يبدأ `initiallyVisible = true` لو العنصر موجود من أول تركيب.
5. **مفيش `animateContentSize` على عناصر `LazyColumn` أثناء السكرول.** خليه للعنصر اللي بيتغير بس (الكارت النشط).
6. **الحركة مش بديل عن حالة.** مع reduce motion، كل حالة لازم تفضل مفهومة من النص والأيقونة لوحدهم.

---


## التحقق النهائي

```bash
rg -n "motionScheme" app/src/main/java
rg -n "PredictiveBackHandler" app/src/main/java
rg -n "LinearWavyProgressIndicator|LoadingIndicator\(" app/src/main/java
rg -n "enableOnBackInvokedCallback" app/src/main/AndroidManifest.xml
```

وبعد البناء، جرّب: reduce motion مفعّل → كل حاجة فورية ومفهومة. reduce motion مقفول → الحركات سلسة ومش أطول من 320 مللي.

---


---


# TASK-13 — حالات التحميل (9 حالات + LoadersLoadingStates.kt)

**الاعتماديات:** TASK-11 ترقية المكتبات (مش في المستند ده) — لـ LoadingIndicator والموجات.


## المشكلة الحالية

| # | الحالة | دلوقتي | الموضع |
|---|---|---|---|
| 1 | **Idle** (جاهز) | زرار أساسي شغال، مفيش مؤشر | `HomeScreen.kt` 300-420 |
| 2 | **Queued** (في الانتظار) | شريط غير محدد، بدون ترتيب | `TaskCard.kt` 169-183 |
| 3 | **Downloading** | شريط محدد + سرعة + ETA | `TaskCard.kt` 208-230 |
| 4 | **Paused** | شريط + زرار استكمال | `TaskCard.kt` 345-425 |
| 5 | **Extracting / Verifying / Merging** | نفس الـ spinner الصغير للكل | `TaskCard.kt` 169-183 |
| 6 | **Saving** | نص بس | `TaskCard.kt` |
| 7 | **Done** | شارة نصية + أزرار | `TaskCard.kt` |
| 8 | **Failed** | نص فيه كود الخطأ، مفيش "التفاصيل" | `TaskCard.kt` 402-425 |
| 9 | **Empty / Loading** | نفس الشكل للحالتين في كل الشاشات | `strings.xml` 82-85، 133-136 |

**الفجوات الحقيقية:**
1. مفيش تمييز بصري بين "قائمة فاضية" و"لسه بتحمّل" في أي شاشة.
2. مفيش نسبة في بانر تحديث المكوّن في الهوم (`HomeScreen.kt` 815-850).
3. رسالة الفشل بتعرض كود/نص تقني + مفيش زرار "التفاصيل".
4. الحالات غير المحددة كلها نفس الـ spinner.
5. شريط التقدم بيقفز بين الحالات بدل ما يتحرك.

---


## اختبارات القبول

1. نزّل ملف كبير: الحالة بتعدي Queued → Downloading → Merging → Done، وكل مرحلة ليها شكل ونص مختلفين.
2. أوقف التحميل: الشكل بيبان "متوقف" بلون مختلف، والزرار الأساسي بيبقى "استكمال".
3. خلّي مهمة تفشل (رابط منتهي): بيظهر سبب مفهوم بلغة التطبيق + زرارين (إعادة المحاولة / التفاصيل).
4. شاشة التحميلات فاضية: نص + أيقونة + زرار، **مش** spinner.
5. تحليل رابط: skeleton أو مؤشر واضح، مش شاشة فاضية.
6. reduce motion مفعّل: كل المؤشرات ساكنة والنسبة ظاهرة نصيًا.

---


## الخطوات

### الخطوة 1 — الملف الجديد

**`app/src/main/java/com/example/ui/components/LoadersLoadingStates.kt`**

```kotlin
package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R

/** بلوك skeleton: نبضة شفافية على surfaceContainerHighest. مفيش لون ثابت ومفيش ظل. */
@Composable
fun LoadersSkeletonBlock(
  modifier: Modifier = Modifier,
  shape: Shape = MaterialTheme.shapes.small,
  reduceMotion: Boolean = rememberReduceMotion(),
) {
  val base = MaterialTheme.colorScheme.surfaceContainerHighest
  val alpha = if (reduceMotion) {
    0.6f
  } else {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val animated by transition.animateFloat(
      initialValue = 0.35f,
      targetValue = 0.75f,
      animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
      label = "skeletonAlpha",
    )
    animated
  }
  Box(modifier = modifier.clip(shape).background(base.copy(alpha = alpha)))
}

@Composable
fun LoadersSkeletonTaskCard(modifier: Modifier = Modifier) {
  val border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape = MaterialTheme.shapes.large,
    border = border,
    modifier = modifier.fillMaxWidth(),
  ) {
    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      LoadersSkeletonBlock(Modifier.size(56.dp), MaterialTheme.shapes.medium)
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LoadersSkeletonBlock(Modifier.fillMaxWidth(0.7f).height(14.dp))
        LoadersSkeletonBlock(Modifier.fillMaxWidth(0.4f).height(11.dp))
        LoadersSkeletonBlock(Modifier.fillMaxWidth().height(6.dp), RoundedCornerShape(50))
      }
    }
  }
}

/** شارة حالة موحّدة: أيقونة + نص. الألوان من الثيم، بدون elevation. */
@Composable
fun LoadersStatusPill(
  text: String,
  icon: ImageVector,
  container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
  content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  modifier: Modifier = Modifier,
) {
  Surface(color = container, shape = RoundedCornerShape(50), modifier = modifier) {
    Row(
      Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
      Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/** كارت فشل: سبب مفهوم + إعادة محاولة + تفاصيل. */
@Composable
fun LoadersFailureCard(
  reason: String,
  onRetry: () -> Unit,
  onDetails: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = MaterialTheme.colorScheme.errorContainer,
    shape = MaterialTheme.shapes.medium,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        if (onDetails != null) {
          TextButton(onClick = onDetails) { Text(stringResource(R.string.task_details)) }
        }
      }
    }
  }
}
```

**النصوص المطلوبة** (`values/` و`values-ar/`):

```xml
    <string name="task_details">Details</string>
    <string name="home_update_progress_short">%1$d%%</string>
```

```xml
    <string name="task_details">التفاصيل</string>
    <string name="home_update_progress_short">%1$d%%</string>
```

> باقي النصوص موجودة: `status_queued`، `status_extracting`، `status_downloading`، `status_paused`، `status_merging`، `status_verifying`، `status_completed`، `status_failed`، `status_retry_waiting` (سطور 87-98)، و`action_retry` (103).

### الخطوة 2 — التصميم البديل لكل حالة

| الحالة | الشكل | المكوّن |
|---|---|---|
| Idle | مفيش مؤشر، زرار أساسي | الحالي |
| Queued | `LoadersStatusPill` (ساعة) + "في الانتظار" | جديد |
| Downloading | شريط wavy بنسبة + سرعة + ETA | `LoadersExpressiveProgressBar` (بعد TASK-12) |
| Paused | شريط بلون `outline` + "متوقف" + زرار استكمال | موجود |
| Extracting / Verifying / Merging | `LoadingIndicator()` + نص المرحلة | جديد |
| Saving | `LoadingIndicator()` + "بيتحفظ" | جديد |
| Done | `LoadersStatusPill` بلون `tertiary` + الحجم + تشغيل/مشاركة | جديد |
| Failed | `LoadersFailureCard` | جديد |
| Empty (حقيقي) | `LoadersEmptyState` (موجود) | موجود |
| Loading (شبكة) | `LoadersSkeletonTaskCard` | جديد |

> **قاعدة:** قوائم Room (التحميلات، المكتبة، المكونات) بترجع في أول إطار تقريبًا، فمش محتاجة skeleton. الـ skeleton للشبكة بس: نص الرخصة، فحص التحديث، تحليل الرابط. أي skeleton لقائمة محلية هيزود وميض بلا فايدة.

### الخطوة 3 — `TaskCard`

`ui/components/TaskCard.kt`:

**(أ) سطور 169-183** — بدل الشريط غير المحدد لكل المراحل، اعرض مرحلة واحدة في المرة بـ `LoadersStatusPill` + `LoadersExpressiveProgressBar` للتنزيل.

**(ب) سطور 402-425** — حالة الفشل:

```kotlin
LoadersFailureCard(
  reason = task.errorCode
    ?.let { code -> runCatching { ErrorCode.valueOf(code) }.getOrNull() }
    ?.let { code -> AppError(code).userMessage(context) }
    ?: task.errorMessage.orEmpty(),
  onRetry = { onRetryTask(task.id) },
  onDetails = { onOpenDetails(task.id) },
)
```

> ده بيفترض إن `TASK-05` اتنفذت (تخزين `errorCode`). لو لأ، استخدم `task.errorMessage` زي ما هو وضيف `errorCode` بعدين.

### الخطوة 4 — الهوم: نسبة في بانر التحديث

`HomeScreen.kt` سطور 815-850 — جنب الـ spinner:

```kotlin
val pct = updateProgress.percent
if (pct != null) {
  Text(
    text = stringResource(R.string.home_update_progress_short, pct),
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}
```

### الخطوة 5 — الـ spinners (بعد TASK-11)

| الملف | السطر | من | إلى |
|---|---|---|---|
| `ComponentsScreen.kt` | 141، 223 | `CircularProgressIndicator` | `LoadingIndicator()` |
| `DownloadsScreen.kt` | 238 | نفس | نفس |
| `BrowserScreen.kt` | 701 | نفس | نفس |
| `AppLicenseDialog.kt` | 270-285 | spinner + نص | 4 أسطر `LoadersSkeletonBlock` (100% / 85% / 92% / 70%) |
| `SettingsScreen.kt` | 790 | `CircularProgressIndicator` | **سيبه** (جوه زرار ضيق) |

### الخطوة 6 — الحالة الفاضية مقابل التحميل

في `DownloadsScreen.kt` و`LibraryScreen.kt`: لو القائمة فاضية **و** فيه طلب شبكة شغال → skeleton؛ لو فاضية ومفيش طلب → `LoadersEmptyState`. المفتاح: راقب `isChecking`/`isSyncing` من الـ ViewModel مش طول `items.isEmpty()`.

---


## التحقق النهائي

```bash
rg -n "LoadersStatusPill|LoadersFailureCard|LoadersSkeletonBlock" app/src/main/java
rg -n "task_details|home_update_progress_short" app/src/main/res/values*/strings.xml
```

ونفّذ اختبارات القبول الستة.

---


---


# TASK-14 — الهيكل العام (Scaffold + شريط علوي موحّد) + Home

**الاعتماديات:** TASK-10، TASK-11.


## المشكلة الحالية

1. **مفيش `Scaffold` لكل شاشة.** فيه `Scaffold` واحد بس في المشروع كله (`MainActivity.kt` سطر 486). كل شاشة بتعمل `Column` + `statusBarsPadding` + `navigationBarsPadding` يدوي. النتيجة: الـ insets وترتيب الطبقات (snackbar، bottom sheet، FAB) بيتظبطوا يدويًا في كل مكان، وأي خطأ في واحد منهم بيظهر كتداخل.
2. **شريطين علويين مختلفين.** `LoadersTopBar` مخصص (`LoadersDesignSystem.kt` سطور 115-160) مستخدم في 6 شاشات: Library (209)، Downloads (292)، Licenses (137)، Settings (267)، BrowserHistory (68)، BrowserBookmarks (72). وشاشة Components وحدها بتستخدم `TopAppBar` من M3 (124). نفس المستوى الهرمي بشكلين.
3. **الهوم بياكل مساحة.** الهيدر الثابت (`HomeScreen.kt` 815-850) بياخد ~60dp دايمًا، وفيه زرارين (تحديث + متصفح) بينافسوا الإجراء الأساسي (تحليل لينك).

**القاعدة:** كل شاشة تبقى `Scaffold(topBar = { LoadersTopBar(...) })`، و`LoadersTopBar` يتحول من `Surface` مخصص لـ **غلاف حول `TopAppBar`** من M3. الشكل يفضل زي ما هو، والسلوك (insets، السكرول، الـ actions، predictive back) يبقى من M3.

---


## اختبارات القبول

1. كل الشاشات السبعة (Home, Downloads, Library, Components, Settings, History, Bookmarks) ليها نفس الشريط العلوي: نفس الارتفاع، نفس الخلفية، نفس محاذاة العنوان، ونفس سلوك الـ insets على جهاز بـ notch.
2. على شاشة بـ gesture navigation، مفيش محتوى بيتغطى بالشريط السفلي.
3. الشريط بيختفي مع السكرول في الهوم، ويفضل ثابت في الإعدادات.
4. RTL: أيقونة الرجوع على اليمين، والعنوان محاذاته صح.
5. `./gradlew assembleDebug` أخضر، ومفيش شاشة بتتغطى بالـ status bar.

---


## الخطوات

### الخطوة 1 — `LoadersTopBar` يبقى غلاف حول `TopAppBar`

`ui/components/LoadersDesignSystem.kt` سطور 115-160 — استبدل التنفيذ (مش الـ API العام):

```kotlin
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
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    navigationIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  val navigationIcon: @Composable () -> Unit = {
    if (onNavigateBack != null) {
      IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
      }
    }
  }

  when (variant) {
    LoadersTopBarVariant.Small -> TopAppBar(
      title = { LoadersTopBarTitle(title, subtitle) },
      modifier = modifier,
      navigationIcon = navigationIcon,
      actions = actions,
      colors = colors,
      scrollBehavior = scrollBehavior,
    )
    LoadersTopBarVariant.Centered -> CenterAlignedTopAppBar(
      title = { LoadersTopBarTitle(title, subtitle) },
      modifier = modifier,
      navigationIcon = navigationIcon,
      actions = actions,
      colors = colors,
      scrollBehavior = scrollBehavior,
    )
    LoadersTopBarVariant.Large -> LargeTopAppBar(
      title = { LoadersTopBarTitle(title, subtitle) },
      modifier = modifier,
      navigationIcon = navigationIcon,
      actions = actions,
      colors = colors,
      scrollBehavior = scrollBehavior,
    )
  }
}

enum class LoadersTopBarVariant { Small, Centered, Large }

@Composable
private fun LoadersTopBarTitle(title: String, subtitle: String?) {
  Column {
    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (subtitle != null) {
      Text(
        subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
```

> **مهم:** الـ API القديم (`title` + `actions` + `onNavigateBack`) لازم يفضل شغال، عشان الست شاشات الحالية تتبني من غير تعديل. أي parameter جديد يبقى بـ default.

### الخطوة 2 — كل شاشة جوه `Scaffold`

**الترتيب المقترح:** Home (الخطوة 3) → Downloads (TASK-15) → Library و Components (TASK-16) → Settings (TASK-17) → Browser (TASK-18).

النمط الموحد لكل شاشة:

```kotlin
Scaffold(
  topBar = { LoadersTopBar(title = …, onNavigateBack = …, actions = { … }) },
  snackbarHost = { SnackbarHost(snackbarHostState) },
  containerColor = MaterialTheme.colorScheme.background,
) { padding ->
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = padding,           // بياخد insets + ارتفاع الشريط
    verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm),
  ) { … }
}
```

**قواعد:**
- `contentPadding = padding` (مش `Modifier.padding(padding)`) للقوائم، عشان المحتوى يفضل يتحرك تحت الشريط.
- شيل أي `statusBarsPadding()`/`navigationBarsPadding()` من الشاشة — الـ `Scaffold` بيعملها.
- أي `ModalBottomSheet` يفضل جوه نفس الـ composable، بعد الـ `Scaffold`.

### الخطوة 3 — الهوم

`HomeScreen.kt`:

**(أ) سطور 255-267** — `Column` → `Scaffold`:

```kotlin
val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

Scaffold(
  topBar = {
    LoadersTopBar(
      title = stringResource(R.string.app_name),
      actions = {
        IconButton(onClick = onOpenBrowser) { Icon(Icons.Outlined.Public, …) }
        IconButton(onClick = onCheckUpdates) { Icon(Icons.Outlined.Refresh, …) }
      },
      scrollBehavior = scrollBehavior,
    )
  },
) { padding -> … }
```

**(ب) سطور 815-850** — الهيدر الثابت يتشال، وبانر التحديث يبقى `Card` بسطر واحد + `TextButton`، ويظهر بس لما فيه تحديث، وينزل تحت الشريط كأول عنصر في القائمة.

**(ج) سطور 383-420** — شريط الكليبورد يتحول `AssistChip`:

```kotlin
AssistChip(
  onClick = onPasteFromClipboard,
  label = { Text(clipboardPreview, maxLines = 1, overflow = TextOverflow.Ellipsis) },
  leadingIcon = { Icon(Icons.Outlined.ContentPaste, contentDescription = null) },
)
```

**(د) جديد: `ui/components/LoadersHeroCard.kt`** — كارت الإدخال (حقل الرابط + أزرار اللصق/التحليل/المسح) يتنقل لملف لوحده. الهدف: `HomeScreen.kt` ينزل من 895 سطر لحوالي 500.

**(هـ) المهام النشطة** — حد أقصى 3 مع `TextButton` "عرض الكل" يفتح التحميلات.

---


## التحقق النهائي

```bash
rg -n "statusBarsPadding|navigationBarsPadding" app/src/main/java   # لازم يقل لصفر في الشاشات
rg -n "Scaffold\(" app/src/main/java                                 # 7 شاشات على الأقل
rg -n "TopAppBar\(" app/src/main/java | grep -v LoadersDesignSystem  # صفر
```

وبعد البناء: لف على الشاشات السبعة، جرّب على جهاز/محاكي بـ notch وgesture nav، وشوف RTL.

---


---


# TASK-15 — TaskCard + Downloads + FormatSelectionSheet

**الاعتماديات:** TASK-13، TASK-14.


## المشكلة الحالية

### `TaskCard` — `ui/components/TaskCard.kt` (سطور 65-500 من إجمالي 588)

**المشاكل:**
1. حتى **4 أزرار في صف واحد** (إيقاف/استكمال/إلغاء/مشاركة) — كلها نفس الوزن البصري.
2. كثافة عالية: العنوان + الحالة + النسبة + السرعة + ETA + الحجم في نفس العمود، فالمستخدم مش عارف يقرأ إيه الأول.
3. مفيش تمييز بصري قوي بين الحالات — شارة نصية صغيرة بس.
4. الكارت بياخد مساحة كبيرة في القوائم، فبيبان 2-3 كروت بس في الشاشة.

### Downloads — `ui/screens/downloads/DownloadsScreen.kt` (سطور 265-460)

**المشاكل:**
1. **مفيش تحكم ظاهر في الفلتر:** `DownloadFilter.ALL/ACTIVE/COMPLETED/FAILED` بيتحدد من برة الشاشة (`setFilter` من Home/MainActivity)، فالمستخدم مش عارف هو في أنهي تبويب ولا يقدر يغيّره.
2. الترتيب مخفي جوه أيقونة (سطور 292-335).
3. **على الموبايل (COMPACT) لوحة التفاصيل مش موجودة خالص** — الصيغة والحجم والمسار والأخطاء غير متاحة. **ده فرق وظيفي بين الشاشتين، مش تصميم.**
4. `LaunchedEffect` سطور 348-353 بيختار أول مهمة تلقائيًا كل ما القائمة تتغير، فبيعاند اختيار المستخدم.
5. البحث (`OutlinedTextField` سطر 471) بعيد عن الشريط وبياخد صف كامل دايمًا.

### FormatSelectionSheet — `ui/components/FormatSelectionSheet.kt` (سطور 136-1010)

**المشاكل:** 1,010 سطر في ملف واحد؛ الصفوف بتعرض حقول تقنية خام (كوديك، bitrate) قبل الجودة والحجم؛ مفيش "مقترح" واضح؛ زرار التنزيل مش ثابت وبيضيع مع السكرول.

---


## اختبارات القبول

1. `TaskCard` على الموبايل: إجراء أساسي واحد ظاهر + قائمة تجميع (⋮) للباقي. كل الإجراءات القديمة لسه موجودة.
2. الضغط على مهمة في التحميلات (موبايل) يفتح شيت تفاصيل فيه: الصيغة، الحجم، المسار، سبب الفشل، وقت الإنشاء — **نفس محتوى لوحة الوضع الموسّع**.
3. شرائح الفلتر ظاهرة فوق القائمة، والفلتر بيتغير من الشاشة، وبيفضل متزامن مع اللي جاي من الهوم.
4. الاختيار التلقائي في الوضع الموسّع اتشال: مفيش مهمة بتتحدد لوحدها.
5. في `FormatSelectionSheet`: زرار التنزيل ثابت في الأسفل، وملخص الاختيار ظاهر جانبه.
6. `./gradlew assembleDebug` أخضر، ومفيش وظيفة اختفت.

---


## الخطوات

### الخطوة 1 — `TaskCard` ببنية `ListItem` موسّعة

`TaskCard.kt` سطور 169-260 (بنية الكارت):

```
leading   = صورة مصغّرة 56dp (MaterialTheme.shapes.medium)
headline  = العنوان (سطرين كحد أقصى)
supporting= LoadersStatusPill + سطر إحصائي واحد (نسبة · سرعة · متبقي)
trailing  = إجراء أساسي واحد (استكمال/إيقاف/فتح) + IconButton ⋮
progress  = شريط رفيع أسفل الكارت (مش صف كامل)
```

**سطور 327-400 (صف الأزرار):** استبدله بإجراء واحد + `DropdownMenu`:

```kotlin
IconButton(onClick = { menuExpanded = true }) {
  Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more))
}
DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, tonalElevation = 0.dp, shadowElevation = 0.dp) {
  if (canPause) DropdownMenuItem(text = { Text(stringResource(R.string.action_pause)) }, onClick = { … })
  if (canResume) DropdownMenuItem(text = { Text(stringResource(R.string.action_resume)) }, onClick = { … })
  DropdownMenuItem(text = { Text(stringResource(R.string.action_share)) }, onClick = { … })
  DropdownMenuItem(text = { Text(stringResource(R.string.action_cancel)) }, onClick = { … })
  DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { … })
}
```

> **مهم:** `AnimatedContent` الموجود في سطر 327 بيلف الأزرار. لو راح، سيب `animateContentSize` (من TASK-12) على الكارت عشان التبديل يفضل سلس.

### الخطوة 2 — تفاصيل المهمة: composable مشترك

`DownloadsScreen.kt` سطور 345-400 — المحتوى اللي جوه لوحة التفاصيل يتنقل لـ composable مستقل في نفس الملف:

```kotlin
@Composable
fun TaskDetailContent(task: DownloadTaskRecord, modifier: Modifier = Modifier) { … }
```

وبعدين:

- **EXPANDED:** `Row { list; TaskDetailContent(selected) }` (زي ما هو).
- **COMPACT:** الضغط على كارت → `ModalBottomSheet(tonalElevation = 0.dp)` جواه `TaskDetailContent(task)`.

**نفس الـ composable، صفر تكرار.** ده اللي بيقفل الفجوة الوظيفية.

### الخطوة 3 — الفلتر ظاهر + البحث في الشريط

`DownloadsScreen.kt`:

**(أ) سطور 292-335** — الترتيب ينقل لـ `TopAppBar.actions`، والبحث يبقى أيقونة تفتح `SearchBar` مطوي (بدل الصف الدايم في سطر 471).

**(ب) بعد الشريط** — صف شرائح:

```kotlin
Row(
  Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = LoadersSpacing.md),
  horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
) {
  DownloadFilter.entries.forEach { filter ->
    FilterChip(
      selected = uiState.filter == filter,
      onClick = { onSetFilter(filter) },
      label = { Text(stringResource(filter.labelRes())) },
    )
  }
}
```

> `DownloadFilter` موجود في `DownloadModels`. ضيف دالة `labelRes()` بترجع `R.string.downloads_filter_all/active/completed/failed` (لو مش موجودة، ضيف 4 نصوص).

**(ج) سطور 348-353** — احذف `LaunchedEffect` اللي بيختار أول مهمة. في الوضع الموسّع، اعرض "اختر مهمة" لو مفيش اختيار.

### الخطوة 4 — `FormatSelectionSheet`: زرار ثابت

`FormatSelectionSheet.kt`:

**(أ) الصفوف (270-330)** — `ListItem`:

```
headline  = الجودة ("1080p60" أو "صوت 128kbps")
supporting= الحجم + الصيغة + الكوديك (مضغوط في سطر)
trailing  = RadioButton
```

**(ب) شارة "الأفضل"** — `AssistChip` صغيرة على أول صف مقترح (الجودة الأعلى بحجم معقول).

**(ج) شريط سفلي ثابت** جوه الشيت:

```kotlin
Column {
  LazyColumn(Modifier.weight(1f)) { … }
  Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
    Row(Modifier.fillMaxWidth().padding(LoadersSpacing.md), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text(selectedFormat?.qualityLabel ?: "", style = MaterialTheme.typography.titleSmall)
        Text(selectedFormat?.sizeLabel ?: "", style = MaterialTheme.typography.bodySmall)
      }
      LoadersPrimaryButton(text = stringResource(R.string.action_download), onClick = onConfirm)
    }
  }
}
```

**(د) تقسيم الملف** (اختياري بس مفيد): `FormatSelectionSheet.kt` (الغلاف + الشريط السفلي) + `FormatRow.kt` (الصف) + `FormatFilters.kt` (الشرائح). الهدف: كل ملف تحت 400 سطر.

---


## التحقق النهائي

```bash
rg -n "TaskDetailContent" app/src/main/java/com/example/ui/screens/downloads/DownloadsScreen.kt   # تعريف + استخدامين
rg -n "FilterChip" app/src/main/java/com/example/ui/screens/downloads/DownloadsScreen.kt
rg -n "DropdownMenu" app/src/main/java/com/example/ui/components/TaskCard.kt
wc -l app/src/main/java/com/example/ui/components/TaskCard.kt app/src/main/java/com/example/ui/components/FormatSelectionSheet.kt
```

وبعد البناء، جرّب على محاكي موبايل (COMPACT) وتابلت/وضع أفقي (EXPANDED).

---


---


# TASK-16 — Library + Components

**الاعتماديات:** TASK-14.


## المشكلة الحالية

### Library — `ui/screens/library/LibraryScreen.kt` (سطور 187-360، إجمالي 377)

1. **المكتبة قائمة مش شبكة.** دي مكتبة وسائط، والشكل الطبيعي ليها grid بصور مصغّرة، مش صفوف نصية.
2. **تكرار مع Downloads:** نفس العناصر (COMPLETED) بتظهر في الشاشتين بنفس الشكل، فالمستخدم مش فاهم الفرق.
3. الإجراءات الأساسية (تشغيل، مشاركة) مدفونة في `DropdownMenu` لكل عنصر.
4. مفيش تحديد متعدد (multi-select) لحذف أو مشاركة مجموعة.

### Components — `ui/screens/components/ComponentsScreen.kt` (سطور 107-300، إجمالي 465)

1. الشريط العلوي مختلف عن باقي الشاشات (M3 `TopAppBar` سطر 124 مقابل `LoadersTopBar`).
2. كل مكوّن في كارت كبير، والمعلومات التقنية (المصدر، الـ checksum، آخر فحص) مش ظاهرة، والتفاصيل في حوار بنص خام (سطر 429).
3. سجل التحديثات قائمة خام في آخر الشاشة بدون تجميع أو وقت نسبي.
4. إجراءات "فحص الكل" و"مزامنة" مش واضحة الأولوية.

**القرار:** المكتبة وDownloads **مش بيتدموا**. المكتبة = وسائط محفوظة (شبكة، تشغيل)، Downloads = مهام (قائمة، إدارة). بس بيتشاركوا نفس المكونات الداخلية.

---


## اختبارات القبول

1. المكتبة شبكة: على موبايل 2 أعمدة، على تابلت 3-4 (adaptive)، وكل خلية فيها صورة مصغّرة + مدة + حجم.
2. الضغط = تشغيل، الضغط الطويل = تحديد، والتحديد المتعدد بيبان في الشريط العلوي (عدد + حذف/مشاركة).
3. `ComponentsScreen` بقى بنفس الشريط الموحّد، وكل مكوّن `ListItem` بسطر واحد، والتفاصيل في شيت.
4. سجل التحديثات في الشيت تحت تاب، مش في آخر الصفحة.
5. `./gradlew assembleDebug` أخضر، وكل الوظائف موجودة (فحص، مزامنة، رول باك، حذف، مشاركة).

---


## الخطوات

### الجزء أ — Library

#### الخطوة 1 — شبكة

`LibraryScreen.kt`:

**(أ) سطور 203-260** — `Column` → `Scaffold` (نمط TASK-14).

**(ب) سطور 328-360** — `LazyColumn` → `LazyVerticalGrid`:

```kotlin
LazyVerticalGrid(
  columns = GridCells.Adaptive(minSize = 160.dp),
  contentPadding = padding,
  horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
  verticalArrangement = Arrangement.spacedBy(LoadersSpacing.xs),
) {
  items(uiState.items, key = { it.id }) { task ->
    LibraryGridCard(
      task = task,
      selected = task.id in selectedIds,
      onClick = { if (selectionMode) toggle(task.id) else onPlay(task) },
      onLongClick = { enterSelection(task.id) },
    )
  }
}
```

**(ج) `LibraryGridCard`** — جديد في نفس الملف:

```kotlin
@Composable
private fun LibraryGridCard(
  task: DownloadTaskRecord,
  selected: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val border = if (selected) {
    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
  } else {
    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
  }
  Card(
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    elevation = CardDefaults.cardElevation(0.dp),
    border = border,
    modifier = modifier
      .aspectRatio(0.78f)
      .combinedClickable(onClick = onClick, onLongClick = onLongClick),
  ) {
    Column {
      Box(Modifier.fillMaxWidth().weight(1f)) {
        AsyncImage(
          model = task.thumbnailUrl,
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        if (task.durationSeconds != null) {
          Text(
            text = Formatters.formatDurationSeconds(task.durationSeconds),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(6.dp)
              .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f), MaterialTheme.shapes.extraSmall)
              .padding(horizontal = 4.dp, vertical = 2.dp),
          )
        }
      }
      Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(task.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
          Formatters.formatBytes(task.fileSizeBytes ?: 0L),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
```

> `combinedClickable` من `androidx.compose.foundation` — موجود. `AsyncImage` من Coil 2.7 — موجود.

#### الخطوة 2 — وضع التحديد

```kotlin
var selectedIds by remember { mutableStateOf(emptySet<String>()) }
val selectionMode = selectedIds.isNotEmpty()
```

والشريط العلوي يتبدل:

```kotlin
if (selectionMode) {
  LoadersTopBar(
    title = stringResource(R.string.library_selected_count, selectedIds.size),
    onNavigateBack = { selectedIds = emptySet() },
    actions = {
      IconButton(onClick = { onShare(selectedIds) }) { Icon(Icons.Default.Share, null) }
      IconButton(onClick = { onDelete(selectedIds); selectedIds = emptySet() }) { Icon(Icons.Default.Delete, null) }
    },
  )
} else {
  LoadersTopBar(title = stringResource(R.string.nav_library), actions = { /* بحث + ترتيب */ })
}
```

نص جديد:

```xml
    <string name="library_selected_count">%1$d selected</string>
```

```xml
    <string name="library_selected_count">%1$d محدد</string>
```

#### الخطوة 3 — التمييز عن Downloads

أضف سطر توضيحي صغير تحت الشريط في المكتبة (مرة واحدة، مش لكل عنصر):

> "الملفات المحفوظة. لإدارة التنزيلات الجارية، افتح التحميلات."

نص: `library_subtitle` في اللغتين.

---

### الجزء ب — Components

#### الخطوة 4 — الشريط الموحّد

`ComponentsScreen.kt` سطور 120-130 — استبدل `TopAppBar` بـ `LoadersTopBar` جوه `Scaffold` (زي TASK-14)، والأكشنات (فحص الكل، مزامنة) تنقل لـ `actions`.

#### الخطوة 5 — كل مكوّن `ListItem`

سطور 181-240:

```kotlin
ListItem(
  headlineContent = { Text(component.displayName) },
  supportingContent = {
    Text(
      text = if (component.installedVersion == component.latestKnownVersion) {
        component.installedVersion
      } else {
        stringResource(R.string.components_version_arrow, component.installedVersion, component.latestKnownVersion ?: "—")
      },
      style = MaterialTheme.typography.bodySmall,
    )
  },
  leadingContent = { Icon(component.componentType.icon(), contentDescription = null) },
  trailingContent = {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LoadersSpacing.xs)) {
      ComponentStatusBadge(component.updateStatus)   // موجود في StatusBadge.kt
      if (component.updateStatus == ComponentUpdateStatus.UPDATE_AVAILABLE) {
        IconButton(onClick = { onUpdate(component.componentId) }) { Icon(Icons.Default.SystemUpdate, null) }
      }
    }
  },
  modifier = Modifier
    .clickable { onOpenDetails(component.componentId) }
    .testTag("component_row_${component.componentId}"),
)
```

#### الخطوة 6 — شيت التفاصيل

**ملف جديد:** `ui/components/ComponentDetailsSheet.kt`

```kotlin
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComponentDetailsSheet(
  component: ComponentRecord,
  history: List<UpdateHistoryRecord>,
  onDismiss: () -> Unit,
  onRollback: () -> Unit,
  onUpdate: () -> Unit,
) {
  ModalBottomSheet(onDismissRequest = onDismiss, tonalElevation = 0.dp) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.padding(LoadersSpacing.md), verticalArrangement = Arrangement.spacedBy(LoadersSpacing.sm)) {
      Text(component.displayName, style = MaterialTheme.typography.titleLarge)
      SecondaryTabRow(selectedTabIndex = tab) {
        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.components_tab_info)) })
        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.components_tab_history)) })
      }
      if (tab == 0) {
        // صفوف: النسخة الحالية، المتاحة، المصدر، الـ checksum (أول 12 حرف)، آخر فحص، آخر تحديث
      } else {
        // سجل التحديثات: ListItem لكل صف، وقت نسبي
      }
    }
  }
}
```

نصوص جديدة: `components_tab_info`، `components_tab_history`، `components_version_arrow` (`%1$s → %2$s`).

> **الـ checksum:** اعرض أول 12 حرف بس + زر نسخ. مفيش داعي لعرض 64 حرف.

#### الخطوة 7 — السجل

شيل قائمة السجل من آخر الشاشة (سطور 395-430) — بقت في الشيت تحت تاب "السجل".

---


## التحقق النهائي

```bash
rg -n "LazyVerticalGrid|combinedClickable" app/src/main/java/com/example/ui/screens/library/LibraryScreen.kt
rg -n "ComponentDetailsSheet" app/src/main/java
rg -n "TopAppBar\(" app/src/main/java/com/example/ui/screens/components/ComponentsScreen.kt   # صفر
wc -l app/src/main/java/com/example/ui/screens/library/LibraryScreen.kt
```

وبعد البناء: جرّب المكتبة على موبايل وتابلت، وجرّب تحديد 3 عناصر وحذفهم، وافتح شيت مكوّن ولف بين التابين.

---


---


# TASK-17 — Settings: التقسيم لشاشة جذر + 5 شاشات فرعية

**الاعتماديات:** TASK-04 الرخصة (مش في المستند ده)، TASK-14.


## المشكلة الحالية

`ui/screens/settings/SettingsScreen.kt` — 1,476 سطر.

1. **شاشة واحدة لكل حاجة:** المظهر، اللغة، التنزيلات، التحديثات، المتصفح، الرخصة، حول — في تمريرة سكرول واحدة طويلة.
2. **7 حوارات inline** (سطور 1069، 1130، 1218، 1265، 1341، 1364، 1420) + 15 `ListItem` + `ExpressiveSettingsCard` (سطر 1388).
3. **`ExpressiveSettingsCard` + 15 `Color.Transparent` على `ListItem` جواه** = طبقتين أسطح فوق بعض بمظهر واحد، والـ override مكرر وملوش لازمة.
4. **واجهة اختيار واحدة بأربع أشكال:** `Switch` للبولياني، `SingleChoiceSegmentedButtonRow` لبعض الخيارات، `FilterChip` في حالات، `DropdownMenu` في غيرها — نفس نوع القرار.
5. وصف الرخصة بلغة مطوّرين ("Accepted · English (LICENSE) & Arabic (LICENSE-ar.md)").

---


## اختبارات القبول

1. الإعدادات بقت قائمة جذر بستة صفوف (المظهر واللغة / التنزيلات / التحديثات / المتصفح / الرخصة / حول)، كل صف بيفتح شاشة فرعية.
2. كل شاشة فرعية ليها شريط علوي فيه رجوع، والرجوع بيرجع للجذر.
3. **كل إعداد موجود لسه موجود** — نفس العدد، نفس السلوك. مفيش إعداد ضاع.
4. قاعدة الاختيار موحدة: بولياني = `Switch`، 2-3 خيارات = `SegmentedButton`، أكتر = صف يفتح شيت فيه `RadioButton`.
5. صفر `Color.Transparent` وصفر `ExpressiveSettingsCard`.
6. `./gradlew assembleDebug` أخضر.

---


## الخطوات

### الخطوة 1 — المسارات

`ui/navigation/LoadersDestinations.kt` (أو المكان اللي فيه `LoadersRoute`) — أضف:

```kotlin
@Serializable data object SettingsAppearance : LoadersRoute
@Serializable data object SettingsDownloads : LoadersRoute
@Serializable data object SettingsUpdates : LoadersRoute
@Serializable data object SettingsBrowser : LoadersRoute
@Serializable data object SettingsAbout : LoadersRoute
```

وفي `MainActivity.kt` (الـ `NavHost`، حوالي سطر 556) أضف `composable<SettingsAppearance> { … }` لكل واحدة، بنفس طريقة `composable<LoadersRoute.Settings>` الموجودة (سطر 626-643).

> **مهم:** كل شاشة فرعية تاخد نفس `SettingsViewModel` — الأفضل تمرر الـ ViewModel instance من الجذر (أو `hiltViewModel` لو المشروع بيستخدم Hilt، وده مش الحال). الطريقة الحالية: الـ ViewModel بيتعمل جوه `composable<Settings>` — فالأسهل تعمل `viewModel()` في كل شاشة فرعية بنفس الـ `Factory` (بيقرا نفس الـ DataStore، فالحالة متزامنة).

### الخطوة 2 — الشاشة الجذر

**`ui/screens/settings/SettingsRootScreen.kt`** (جديد) — بتحل محل `SettingsScreen.kt`:

```kotlin
@Composable
fun SettingsRootScreen(
  viewModel: SettingsViewModel,
  onNavigate: (LoadersRoute) -> Unit,
  reduceMotion: Boolean,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  Scaffold(
    topBar = { LoadersTopBar(title = stringResource(R.string.nav_settings)) },
    containerColor = MaterialTheme.colorScheme.background,
  ) { padding ->
    LazyColumn(contentPadding = padding) {
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_general))
        SettingsNavRow(Icons.Outlined.Palette, R.string.settings_section_appearance) { onNavigate(LoadersRoute.SettingsAppearance) }
        SettingsNavRow(Icons.Outlined.Download, R.string.settings_section_downloads) { onNavigate(LoadersRoute.SettingsDownloads) }
        SettingsNavRow(Icons.Outlined.SystemUpdate, R.string.settings_section_engines) { onNavigate(LoadersRoute.SettingsUpdates) }
      }
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_browser))
        SettingsNavRow(Icons.Outlined.Public, R.string.settings_section_browser) { onNavigate(LoadersRoute.SettingsBrowser) }
      }
      item {
        LoadersSectionHeader(stringResource(R.string.settings_section_about))
        SettingsNavRow(Icons.Outlined.VerifiedUser, R.string.settings_app_license_title) { onNavigate(LoadersRoute.SettingsAbout) }
        SettingsNavRow(Icons.Outlined.Info, R.string.settings_section_about) { onNavigate(LoadersRoute.SettingsAbout) }
      }
    }
  }
}

@Composable
private fun SettingsNavRow(icon: ImageVector, labelRes: Int, onClick: () -> Unit) {
  ListItem(
    headlineContent = { Text(stringResource(labelRes)) },
    leadingContent = { Icon(icon, contentDescription = null) },
    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
    modifier = Modifier.clickable(onClick = onClick),
  )
}
```

> **لاحظ:** مفيش `ExpressiveSettingsCard`، ومفيش `ListItemDefaults.colors(...)`. السطح واحد: الخلفية.

### الخطوة 3 — الخمس شاشات الفرعية

كل واحدة بنفس الهيكل: `Scaffold` + `LoadersTopBar(onNavigateBack)` + `LazyColumn` من `ListItem` مباشرة.

| الشاشة | المحتوى (من الملف الحالي) | السطور الأصلية |
|---|---|---|
| `AppearanceSettingsScreen.kt` | الوضع (فاتح/داكن/النظام)، اللغة، dynamic color لو ظهر | 285-326 |
| `DownloadsSettingsScreen.kt` | مكان الحفظ، الحفظ التلقائي، واي فاي فقط، حد التنزيلات، مسح المؤقتات، الإشعارات | 327-592 |
| `UpdatesSettingsScreen.kt` | بلوك التحديث كامل (الحالة + الزرار + التقدم + الرول باك) + فحص تلقائي + واي فاي فقط للتحديثات + المكونات | 593-855 |
| `BrowserSettingsScreen.kt` | محرك البحث، الصفحة الرئيسية، JS، الكوكيز، Safe Browsing، سياسة الروابط، مسح السجل/البيانات | 856-965 |
| `AboutSettingsScreen.kt` | صف الرخصة (مع تاريخ الموافقة من TASK-04) + المستودع + الترخيصات + الإصدار + خصوصية | 966-1050 |

### الخطوة 4 — قاعدة الاختيار الموحدة

```kotlin
/** بولياني → Switch */
@Composable fun SettingsSwitchRow(titleRes: Int, checked: Boolean, onChange: (Boolean) -> Unit)

/** 2-3 خيارات → SegmentedButton */
@Composable fun SettingsSegmentedRow(titleRes: Int, options: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit)

/** أكثر من 3 → صف يفتح شيت فيه RadioButton */
@Composable fun SettingsPickerRow(titleRes: Int, currentLabel: String, onClick: () -> Unit)
```

حطهم في `ui/screens/settings/SettingsRows.kt`. **كل** إعداد في الشاشات الخمسة يتحول لواحد من التلاتة — مفيش `FilterChip` ولا `DropdownMenu` في الإعدادات بعد كده.

### الخطوة 5 — الحوارات السبعة

| الحوار | مكانه الجديد |
|---|---|
| مسح السجل / مسح بيانات الموقع | `BrowserSettingsScreen` |
| حذف ملفات مؤقتة | `DownloadsSettingsScreen` |
| رول باك | `UpdatesSettingsScreen` |
| حوار الرخصة | `AboutSettingsScreen` (يفتح الحوار) |
| الباقي (تأكيدات) | نفس الشاشة اللي بتستدعيه |

كلهم `AlertDialog(tonalElevation = 0.dp)`.

### الخطوة 6 — حذف القديم

- `SettingsScreen.kt` يتشال (أو يبقى `SettingsRootScreen` بس).
- `ExpressiveSettingsCard` يتشال من `LoadersDesignSystem.kt` لو مش مستخدم في مكان تاني (`rg -n "ExpressiveSettingsCard"`).
- الـ 15 `Color.Transparent` تروح معاهم.

---


## التحقق النهائي

```bash
ls app/src/main/java/com/example/ui/screens/settings/
rg -n "ExpressiveSettingsCard|ListItemDefaults.colors" app/src/main/java   # صفر
rg -n "FilterChip|DropdownMenu" app/src/main/java/com/example/ui/screens/settings   # صفر
wc -l app/src/main/java/com/example/ui/screens/settings/*.kt                # كل ملف < 500
```

**جرد الإعدادات قبل وبعد:** اعمل لستة بكل `Switch`/`SegmentedButton`/`Picker` في القديم، وتأكد إن كل واحد موجود في الجديد. ده أهم تحقق — أي إعداد ضايع = ميزة ضايعة.

---


---


# TASK-18 — المتصفح وشاشاته

**الاعتماديات:** TASK-09 افتح في المتصفح (مش في المستند ده)، TASK-14.


## المشكلة الحالية

### `BrowserScreen.kt` (809 سطر)

1. **كل الإجراءات في شريط العنوان:** رجوع، إعادة تحميل، تابات، جديدة، خاصة، علامات، سجل، تنزيلات — 12 إجراء في صف واحد، وأغلبها مخفي في قائمة (`BrowserAddressBar.kt` سطر 346).
2. **مفيش شريط سفلي** للتنقل الأساسي (رجوع/تقدم/هوم/تابات) — المتوقع في أي متصفح موبايل.
3. **مفيش حالة خطأ للصفحة:** لو التحميل فشل، مفيش `LoadersErrorState`، بس شريط تقدم بيقف.
4. **وضع التصفح الخاص بيظهر بحوار بس** — مفيش مؤشر دائم.

### `BrowserAddressBar.kt` (425 سطر)

شريط واحد بيحمل: حقل العنوان + قفل/معلومات + تقدم + 8 أزرار. الوظائف كلها صح، المشكلة في التوزيع.

### `BrowserHistoryScreen.kt` (184) و`BrowserBookmarksScreen.kt` (239)

`Row` بدل `ListItem` (مفيش leading/trailing صح ولا accessibility)، مفيش تجميع بالتاريخ، الحذف عنصر عنصر أو مسح الكل بس، ومفيش تعديل اسم العلامة من الواجهة (المنطق موجود في الـ ViewModel).

### `BrowserTabSwitcher.kt` (235) و`DirectDownloadsSheet.kt` (219)

التابات قائمة نصية مش شبكة كروت، مفيش إغلاق جماعي. التنزيلات المباشرة صفوف نصية بدون نسبة أو إجراء إيقاف.

---


## اختبارات القبول

1. شريط العنوان فيه 4 إجراءات كحد أقصى، والباقي في قائمة واحدة.
2. شريط سفلي فيه: رجوع، تقدم، هوم، تابات (مع عدد)، قائمة. الرجوع بيفضل متزامن مع back gesture.
3. صفحة مش بتفتح (دومين غلط): بيظهر `LoadersErrorState` مع "إعادة المحاولة" و"افتح في المتصفح".
4. الوضع الخاص بيبان كشارة صغيرة دائمة في الشريط، مش حوار.
5. السجل مجمّع بالنهاردة/أمس/أقدم، بـ `ListItem`، والحذف بالسحب.
6. التابات شبكة كروت مع إغلاق جماعي.
7. `./gradlew assembleDebug` أخضر، وكل وظيفة موجودة (تبويبات، مفضلة، سجل، خاص، تنزيلات مباشرة، تحكم JS/كوكيز).

---


## الخطوات

### الجزء أ — `BrowserScreen` + شريط العنوان

#### الخطوة 1 — `Scaffold` بشريطين

`BrowserScreen.kt` سطور 211-230 — `Column` → `Scaffold`:

```kotlin
Scaffold(
  topBar = {
    BrowserAddressBar(
      url = uiState.currentUrl,
      isLoading = uiState.isLoading,
      progress = uiState.progress,
      isIncognito = uiState.isIncognito,
      onNavigate = viewModel::onNavigate,
      onReload = viewModel::onReload,
      onOpenMenu = { menuExpanded = true },
      onOpenInExternalBrowser = { url -> openInExternalBrowser(context, url) },
    )
  },
  bottomBar = {
    BrowserBottomBar(
      canGoBack = uiState.canGoBack,
      canGoForward = uiState.canGoForward,
      tabCount = uiState.tabs.size,
      onBack = viewModel::onBack,
      onForward = viewModel::onForward,
      onHome = viewModel::onGoHome,
      onTabs = { showTabSwitcher = true },
      onMenu = { menuExpanded = true },
    )
  },
  containerColor = MaterialTheme.colorScheme.background,
) { padding -> /* WebView أو BrowserHomeContent */ }
```

#### الخطوة 2 — `BrowserBottomBar`

**ملف جديد:** `browser/ui/BrowserBottomBar.kt`

```kotlin
@Composable
fun BrowserBottomBar(
  canGoBack: Boolean,
  canGoForward: Boolean,
  tabCount: Int,
  onBack: () -> Unit,
  onForward: () -> Unit,
  onHome: () -> Unit,
  onTabs: () -> Unit,
  onMenu: () -> Unit,
) {
  BottomAppBar(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 0.dp,
  ) {
    IconButton(onClick = onBack, enabled = canGoBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
    IconButton(onClick = onForward, enabled = canGoForward) { Icon(Icons.AutoMirrored.Filled.ArrowForward, null) }
    IconButton(onClick = onHome) { Icon(Icons.Outlined.Home, null) }
    IconButton(onClick = onTabs) {
      BadgedBox(badge = { if (tabCount > 1) Badge { Text(tabCount.toString()) } }) {
        Icon(Icons.Outlined.Tab, null)
      }
    }
    IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, null) }
  }
}
```

#### الخطوة 3 — شريط العنوان يخفّ

`BrowserAddressBar.kt` سطور 73-200 — قلّل الإجراءات لـ: قفل/معلومات، إعادة تحميل، قائمة (⋮). الباقي (جديدة، خاصة، مفضلة، سجل، تنزيلات، مشاركة، افتح في المتصفح) ينقل لـ `DropdownMenu` واحد في سطر 346.

**مؤشر الوضع الخاص:** بدل الحوار، `AssistChip` صغيرة في الشريط:

```kotlin
if (isIncognito) {
  AssistChip(
    onClick = { /* شرح الوضع الخاص */ },
    label = { Text(stringResource(R.string.browser_private_chip)) },
    leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null) },
  )
}
```

#### الخطوة 4 — حالة خطأ الصفحة

`BrowserScreen.kt` سطور 690-720 — بدل الشريط اللي بيقف:

```kotlin
if (uiState.pageError != null) {
  LoadersErrorState(
    message = uiState.pageError!!.userMessage(context),
    onRetry = viewModel::onReload,
  )
  // تحته
  TextButton(onClick = { openInExternalBrowser(context, uiState.currentUrl) }) {
    Text(stringResource(R.string.browser_open_in_external))
  }
}
```

> لو `BrowserUiState` مش فيه `pageError`، خدها من `BrowserWebViewClient.onReceivedError` (سطر 60-100) وضيف حقل في الحالة.

---

### الجزء ب — السجل والمفضلة

#### الخطوة 5 — `BrowserHistoryScreen`: `ListItem` + تجميع

`BrowserHistoryScreen.kt` سطور 62-130:

```kotlin
LazyColumn(contentPadding = padding) {
  grouped.forEach { (label, items) ->
    stickyHeader { LoadersSectionHeader(label) }   // "النهاردة" / "أمس" / "أقدم"
    items(items, key = { it.id }) { item ->
      SwipeToDismissBox(
        state = rememberSwipeToDismissBoxState(),
        backgroundContent = { /* أيقونة حذف */ },
      ) {
        ListItem(
          headlineContent = { Text(item.title ?: item.url, maxLines = 1, overflow = TextOverflow.Ellipsis) },
          supportingContent = { Text("${item.host} · ${relativeTime(item.visitedAt)}", style = MaterialTheme.typography.bodySmall) },
          leadingContent = { Icon(Icons.Outlined.Public, null) },
          modifier = Modifier.clickable { onOpen(item.url) },
        )
      }
    }
  }
}
```

**التجميع:** دالة صغيرة `groupByDay(items)` بترجع `LinkedHashMap<String, List<…>>` بمفاتيح "النهاردة"/"أمس"/تاريخ. **البحث:** حقل بحث في الشريط العلوي يفلتر بالـ `LIKE` في الـ DAO (مش في الذاكرة).

#### الخطوة 6 — `BrowserBookmarksScreen`: نفس النمط + تعديل الاسم

`BrowserBookmarksScreen.kt` سطور 66-140:

- `ListItem` زي السجل.
- `DropdownMenu` لكل عنصر: فتح / تعديل الاسم / نسخ اللينك / حذف.
- **تعديل الاسم:** `AlertDialog` فيه `OutlinedTextField` — الـ ViewModel عنده الدالة أصلًا، الواجهة كانت ناقصة.

---

### الجزء ج — الشيتات

#### الخطوة 7 — `BrowserTabSwitcher`: شبكة

`BrowserTabSwitcher.kt` سطور 46-130:

```kotlin
LazyVerticalGrid(columns = GridCells.Fixed(2), contentPadding = …, horizontalArrangement = …, verticalArrangement = …) {
  items(tabs, key = { it.id }) { tab ->
    Card(
      shape = MaterialTheme.shapes.medium,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
      elevation = CardDefaults.cardElevation(0.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
      modifier = Modifier.clickable { onSelect(tab.id) },
    ) {
      Column(Modifier.padding(LoadersSpacing.sm)) {
        Text(tab.title ?: tab.url, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        Text(tab.host, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
          IconButton(onClick = { onClose(tab.id) }) { Icon(Icons.Default.Close, null) }
        }
      }
    }
  }
}
```

وزرار "إغلاق الكل" في رأس الشيت + `FilterChip` للتبديل بين العادي والخاص.

> **المعاينة:** WebView مش بيتصور بسهولة (لازم `draw` على bitmap). **متضيفهاش** — تكلفتها عالية والفايدة صغيرة.

#### الخطوة 8 — `DirectDownloadsSheet`: `ListItem` بحالة

`DirectDownloadsSheet.kt` سطور 47-100:

```kotlin
ListItem(
  headlineContent = { Text(task.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
  supportingContent = { Text(task.progressLabel(), style = MaterialTheme.typography.bodySmall) },
  trailingContent = {
    when (task.state) {
      Running -> IconButton(onClick = { onCancel(task.id) }) { Icon(Icons.Default.Close, null) }
      Failed -> IconButton(onClick = { onRetry(task.id) }) { Icon(Icons.Default.Refresh, null) }
      Done -> Icon(Icons.Default.CheckCircle, null)
    }
  },
)
```

---


## التحقق النهائي

```bash
rg -n "BottomAppBar|BrowserBottomBar" app/src/main/java/com/example/browser
rg -n "LazyVerticalGrid" app/src/main/java/com/example/browser/ui/BrowserTabSwitcher.kt
rg -n "SwipeToDismissBox" app/src/main/java/com/example/browser/ui/BrowserHistoryScreen.kt
rg -n "ListItem" app/src/main/java/com/example/browser/ui/BrowserHistoryScreen.kt
```

وبعد البناء: افتح 3 مواقع، لف بين التابات، اقفل واحدة، احفظ علامة، عدّل اسمها، امسح عنصر من السجل بالسحب، افتح صفحة غلط وشوف حالة الخطأ.

---


---


# متلمسش (موحّد)

قايمة واحدة لكل حاجة ممنوع تتغير في المستند كله. أي بند هنا بيسبق أي تعليم في الأقسام اللي فوق.


## TASK-10

- `Color.kt` (الألوان) — مهمة تانية.
- أي elevation — القاعدة: صفر.
- `LoadersPrimaryButton` و`LoadersTooltipIconButton` — دول M3 صح بالفعل.
- أحجام اللمس (`48.dp` فما فوق) وRTL.


## TASK-12

- `rememberReduceMotion` — منطقها صح.
- انتقالات `NavHost` الموجودة في `MainActivity` سطر 556.
- الـ 17 `AnimatedVisibility` الموجودة — بتشتغل صح.
- مفيش مكتبة جديدة (مفيش Accompanist — مهجورة).


## TASK-13

- منطق `DownloadStatus` نفسه — 12 حالة موجودة، بتعرض بس.
- `LoadersEmptyState` (موجود وشغال).
- أي لون ثابت أو ظل في المكونات الجديدة.
- `SettingsScreen` سطر 790 (الـ spinner جوه الزرار).


## TASK-14

- `LoadersTopBar` القديم API — يفضل شغال.
- ألوان الشريط — من `surfaceContainerLowest` (مش لون جديد).
- منطق الهوم (`HomeViewModel`).
- أي وظيفة موجودة (كل الأزرار تفضل).


## TASK-15

- منطق `DownloadQueueManager` ولا `DownloadStatus`.
- الإجراءات نفسها (إيقاف/استكمال/إلغاء/مشاركة/حذف) — كلها تفضل موجودة، بس في قائمة.
- `TaskCard` بتفضل مكوّن واحد مستخدم في الهوم والتحميلات والمكتبة.
- `setFilter` من الهوم — يفضل شغال.


## TASK-16

- `ComponentStatusBadge` — موجود وشغال.
- منطق الفحص/المزامنة/الرول باك في `ComponentsViewModel`.
- منطق التشغيل والمشاركة في المكتبة.
- شبكة المكتبة مش بتستخدم `LazyColumn` مختلطة (grid بس).


## TASK-17

- `SettingsViewModel` ومنطق الـ DataStore.
- بلوك التحديث (منطق) — بيتنقل زي ما هو.
- `LocaleHelper` وآلية تغيير اللغة.
- أي إعداد أو قيمته الافتراضية.


## TASK-18

- `BrowserWebViewFactory` — إعدادات الأمان (سطور 74-108) صح ومتقفلش.
- `BrowserWebViewClient` / `BrowserChromeClient` / `BrowserDownloadListener` — المنطق.
- `BrowserTabManager` — إدارة الـ pool.
- سياسة الروابط الخارجية.
- مفيش مكتبة جديدة، ومفيش معاينة مصغّرة للتابات.


## ممنوع إضافي (TASK-13)

- skeleton لقوائم Room.
- spinner ملء الشاشة.
- shimmer بتدرّج ألوان ثابت (لازم `surfaceContainerHighest` من الثيم).
- أي حركة أطول من 320 مللي.


# لو حصل خطأ (موحّد)

الأعراض مرتبة بالمهمة. لو العرض مش هنا، شوف قسم التحقق في المهمة نفسها.


## TASK-12

- **`motionScheme` مش موجود:** material3 لسه 1.3.0 — ارجع لـ TASK-11.
- **`ExperimentalMaterial3ExpressiveApi` مش موجود:** نفس السبب.
- **`PredictiveBackHandler` مش لاقيها:** activity-compose قديم.
- **الحركة بقت بطيئة:** استخدم `fastSpatialSpec()` بدل `defaultSpatialSpec()` في العناصر الصغيرة.


## TASK-14

- **محتوى بيتغطى بالشريط:** استخدم `contentPadding = padding` مش `Modifier.padding`.
- **المحتوى بيعدي تحت الشريط السفلي:** الشاشة مش جوه `Scaffold`، أو الـ `navigationBars` اتشال من غير بديل.
- **الشريط بيرتجف مع السكرول:** `scrollBehavior` لازم يبقى `remember` واحد بره الـ `Scaffold`.


## TASK-15

- **الشيت بيفتح ومقفول على طول:** `rememberModalBottomSheetState` لازم يبقى `remember` بره الـ `if`.
- **الفلتر مش متزامن:** الفلتر مصدره واحد (الـ ViewModel) — متعملش state محلي في الشاشة.
- **`TaskDetailContent` بيرمي `NullPointerException`:** اتأكد إنه بياخد مهمة مش `null` (في COMPACT بيفتح بمهمة محددة بس).


## TASK-16

- **الصور مش بتحمّل:** `AsyncImage` محتاجة `coil-compose` (موجود في المشروع).
- **`combinedClickable` مش معروفة:** استيراد `androidx.compose.foundation.combinedClickable` + `@OptIn(ExperimentalFoundationApi::class)`.
- **الشبكة بتقفز مع السكرول:** حدّد `aspectRatio` ثابت للخلية (زي ما في الكود).


## TASK-17

- **الإعدادات مش بتتحدث بعد الرجوع:** كل شاشة فرعية بتعمل `viewModel()` جديد — بيقرا نفس الـ DataStore فالحالة صح، بس لو فيه state محلي في الـ ViewModel (زي `messageState`) هيتصفّر. مقبول.
- **الرجوع بيقفل التطبيق:** المسار مش متسجل في الـ `NavHost` — راجع الخطوة 1.
- **الحوار بيختفي بعد الرجوع:** الحوار جوه الشاشة الفرعية الصح؟


## TASK-18

- **الشريط السفلي بيغطي الصفحة:** المحتوى محتاج `Modifier.padding(padding)` من الـ `Scaffold` (مش `contentPadding` — ده لـ `LazyColumn` بس).
- **الرجوع بقى بيفتح قائمة بدل ما يرجع:** `BackHandler` موجود في المتصفح — سيب أولوية `canGoBack` زي ما هي.
- **`BadgedBox` مش موجودة:** استيراد `androidx.compose.material3.BadgedBox` + `Badge`.


---

## ملاحظة أخيرة

المستند ده بيغطي 8 مهام واجهة بس. اللي براه:
- **TASK-03** تنضيف الألوان الثابتة والظلال (18 موضع لون + 25 ظل) — يفضل قبل TASK-10.
- **TASK-11** ترقية المكتبات (BOM 2026.12، material3 1.5.0، compileSdk 37) — لازم قبل TASK-12 وTASK-13.
- **TASK-04** الرخصة والموافقة، **TASK-09** افتح في المتصفح.
- **TASK-19** الأداء و**TASK-20** فهارس Room — بعد ما الشاشات تستقر.
