# Store listing copy

Two languages, English first, then Arabic. Everything here describes what the app actually does. Nothing claims a speed, a ranking or a feature the app does not have.

## English

### App name

LOADERS

### Short description (80 characters)

Save video and audio from links, in the formats the source really offers.

### Full description

LOADERS saves video and audio from a link and keeps the file on your phone.

Paste a link, or share one to the app from any other app. LOADERS reads the source and shows you the formats it actually returned: the resolution, the frame rate, the codec, the container and the approximate size. You pick from that list, not from a fixed menu of qualities that may not exist.

When the best quality arrives as separate video and audio streams, LOADERS merges them into one file with FFmpeg, then checks the finished file for a video and an audio track before calling the download complete. If a merge fails, the temporary files are kept so a retry does not start over.

Downloads run in the background with a notification you can pause, resume or cancel from. Partial downloads resume where they stopped when the source allows it. A failed task can be retried without losing what was already downloaded.

There is a browser inside the app as well. Open a page and one button sends it to the same format list, so a video you found while browsing is a tap away from a download, and a direct link to a file downloads without leaving the page. Tabs, bookmarks and history are there, with a private tab that keeps nothing.

The extraction engine is yt-dlp, the same tool used on desktop, running on a Python runtime built into the app. Sites change constantly, so the engine updates itself from the official yt-dlp releases, checks each update against a published SHA-256, and rolls back if a new version fails its health check. You do not have to wait for an app update when a site changes.

Other things it does:

- Library with search, sort by date, name or size, open, share and save a copy
- Warning when a file has been removed from storage outside the app
- In-app browser with tabs, bookmarks, history, a private tab, and a button that turns the page you are on into a download
- Save to Downloads, to the gallery, or to any folder you choose
- Wi-Fi only downloads and updates, a limit on concurrent downloads, automatic cleanup of temporary files
- Full Arabic interface with RTL layout, and English, following the system language unless you pick one
- Light, dark or system theme
- Diagnostics log you can read and clear

No account. No ads. No analytics. Nothing you paste or download is sent to any server belonging to the app.

LOADERS is a general purpose tool for media you have the right to access or obtain. It is not affiliated with, endorsed by or sponsored by any platform, and it does not bypass DRM, paywalls or access controls. Whether a download is allowed depends on the law where you are and on the terms of the site you use.

LOADERS is free software under the GNU General Public License v3. The full source is public, and every third party library it uses is listed with its licence.

Built by Ziad Yahya Zakaria.

### What is new in 1.0.0

First release.

### Category and tags

Category: Video Players and Editors
Tags: downloader, video, audio, media, yt-dlp, offline

## العربية

### اسم التطبيق

لودرز

### الوصف المختصر

احفظ الفيديو والصوت من الروابط بالصيغ التي يوفّرها المصدر فعلًا.

### الوصف الكامل

لودرز تطبيق يحفظ الفيديو والصوت من رابط، ويحتفظ بالملف على هاتفك.

الصق رابطًا، أو شارك رابطًا إلى التطبيق من أي تطبيق آخر. يقرأ لودرز المصدر ويعرض الصيغ التي أعادها فعلًا: الدقة، ومعدل الإطارات، والترميز، وامتداد الملف، والحجم التقريبي. تختار من تلك القائمة، لا من قائمة جودات ثابتة قد لا تكون موجودة أصلًا.

حين تصل أفضل جودة كمسارَي فيديو وصوت منفصلين، يدمجهما لودرز في ملف واحد باستخدام FFmpeg، ثم يفحص الملف الناتج للتأكد من وجود مسار الفيديو ومسار الصوت قبل اعتبار التنزيل مكتملًا. وإذا فشل الدمج، تُحفظ الملفات المؤقتة حتى لا تبدأ إعادة المحاولة من الصفر.

تعمل التنزيلات في الخلفية مع إشعار يمكنك الإيقاف المؤقت أو الاستكمال أو الإلغاء منه. ويستكمل التنزيل الجزئي من حيث توقف عندما يسمح المصدر بذلك. ويمكن إعادة محاولة المهمة التي فشلت دون فقدان ما نُزّل منها.

وفي التطبيق متصفح أيضًا. افتح صفحة، وزر واحد يرسلها إلى قائمة الصيغ نفسها، فالفيديو الذي وجدته أثناء التصفح يبعد عن التنزيل بضغطة، والرابط المباشر للملف يُنزّل دون مغادرة الصفحة. وفي المتصفح تبويبات وعلامات مرجعية وسجل، مع تبويب خاص لا يحتفظ بشيء.

محرك الاستخراج هو yt-dlp نفسه المستخدم على الحاسوب، ويعمل على بيئة Python مدمجة في التطبيق. تتغير المواقع باستمرار، لذلك يحدّث المحرك نفسه من إصدارات yt-dlp الرسمية، ويتحقق من كل تحديث عبر SHA-256 المنشور معه، ويرجع إلى النسخة السابقة إذا فشل التحديث في الفحص. لن تنتظر تحديث التطبيق عند كل تغيير في موقع.

وأيضًا:

- مكتبة فيها بحث وترتيب حسب التاريخ أو الاسم أو الحجم، وفتح ومشاركة وحفظ نسخة
- تنبيه عند حذف ملف من خارج التطبيق
- متصفح داخل التطبيق بتبويبات وعلامات مرجعية وسجل، وتبويب خاص لا يحتفظ بشيء، وزر يحوّل الصفحة التي أنت عليها إلى تنزيل
- حفظ في مجلد التنزيلات، أو في معرض الصور، أو في أي مجلد تختاره
- تنزيلات وتحديثات عبر Wi-Fi فقط، وحد لعدد التنزيلات المتزامنة، وتنظيف تلقائي للملفات المؤقتة
- واجهة عربية كاملة مع اتجاه صحيح من اليمين إلى اليسار، وإنجليزية، تتبع لغة النظام ما لم تختر غير ذلك
- مظهر فاتح أو داكن أو حسب النظام
- سجل تشخيص يمكنك قراءته ومسحه

لا حساب، ولا إعلانات، ولا تحليلات. لا يُرسل أي رابط تلصقه أو ملف تنزّله إلى أي خادم يخص التطبيق.

لودرز أداة عامة للوسائط التي تملك حق الوصول إليها أو الحصول عليها. غير مرتبط بأي منصة ولا معتمد أو مدعوم من أي منها، ولا يتجاوز الحماية الرقمية أو أنظمة الدفع أو ضوابط الوصول. أما السماح بتنزيل معين فيعتمد على القانون في مكانك وعلى شروط الموقع الذي تستخدمه.

لودرز برنامج حر بموجب رخصة GNU General Public License الإصدار الثالث. الشيفرة المصدرية كاملة ومتاحة، وكل مكتبة خارجية مستخدمة مذكورة مع رخصتها.

صُنع بواسطة Ziad Yahya Zakaria.

### ما الجديد في 1.0.0

الإصدار الأول.

## Notes for the person publishing this

- The short description is the one that appears under the icon in search results. The version above is 73 characters in English, inside the usual 80 character limit.
- Platform names are deliberately absent from the store copy. Naming other companies in a listing invites a trademark complaint, and the app works with any link yt-dlp can read, so naming twelve of them buys nothing and costs something.
- The last paragraph before the credits is the one that matters for takedown risk. Keep it. It states the tool's nature, the absence of affiliation, and that the app does not bypass protections.
- The screenshots are the one thing missing. Three or four are enough: home with a link, the format sheet, an active download, the library.
