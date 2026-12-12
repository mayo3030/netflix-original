# MinaFlix Plus لأندرويد

[تنزيل الإصدار 1.2.0](https://raw.githubusercontent.com/mayo3030/netflix-original/minaflix-plus/android-plus/updates/MinaFlix-Plus-120.apk) · [بيانات آخر إصدار موقّع](updates/latest.json)

تطبيق مستقل لإدارة قوائم الأفلام ومتابعة اللي شفته. تقدر تضيف فيلم من البحث أو من مشاركة رابط Netflix، وتستخدم مؤقت النوم. مشغّل Netflix الرسمي هو اللي بيتولى عرض الفيلم. التطبيق ما بيطلبش بيانات حسابك أو ملفات الجلسة. القوائم بتفضل على جهازك. يتطلب أندرويد 8 أو أحدث.

## فتح فيلم بضغطة واحدة

- اضغط على صورة الفيلم من الصفحة الرئيسية أو البحث أو قوائمك. زر **+** مخصص للحفظ. فتح الفيلم ما بيغيّرش علامة «شفته».
- لو بتختار مسلسل من المسلسلات المعروفة في المكتبة، هتفتح صفحة الحلقات. لو معاك رابط حلقة بعينها، الصقه في البحث وافتحه.
- في **التطبيق ← فتح الأفلام** تقدر تختار بين **تطبيق Netflix** و**تبويب في Plus**. التطبيق بيحفظ اختيارك على الجهاز. التبويب بيستخدم متصفح الجهاز لو بيدعم التبويبات المخصصة. Netflix ممكن يطلب تسجيل الدخول أو التحويل للتطبيق أو الضغط على تشغيل.
- لو الضغط على الغلاف فتح Netflix على الصفحة الرئيسية، اضغط مطولًا على الغلاف في Plus واختار **فتح صفحة الفيلم**. تقدر كمان تنسخ الرابط أو تفتح الموقع في تبويب مرة واحدة.
- للمشاهدة فوق القوائم على جهاز متوافق، راجع **التطبيق ← صورة في صورة**. شغّل الفيديو في Netflix وروح للشاشة الرئيسية وافتح Plus تاني. [دليل Netflix للنافذة العائمة](https://help.netflix.com/ar/node/588724338955364).

التطبيق بيرسل طلب مشاهدة على رابط Netflix الرسمي. نجاح إرسال الطلب ما يضمنش التشغيل التلقائي أو توافر العنوان في بلدك. التطبيق ما بيستضيفش فيديوهات، ومش بيقرأ بيانات المتصفح.

## أول تثبيت

نزّل ملف APK من الرابط فوق وافتحه. لو أندرويد طلب السماح بالتثبيت من المتصفح، راجع اسم المصدر واختار السماح عشان تكمّل التثبيت.

لو عندك الإصدار التجريبي 1.0، احتفظ بيه مؤقتًا. النسخة بتوقيع ثابت بتتثبت جنبه باسم **MinaFlix Plus 1.2**. افتح القائمة المطلوبة في الجديدة أو أنشئ قائمة بنفس الاسم. من القديمة اختار **⋯ ← مشاركة القائمة ← MinaFlix Plus 1.2**، وراجع العناوين واضغط **إضافة**. كرر ده لكل قائمة. المشاركة بتنقل روابط الأفلام فقط، وبتحتاج تعلّم اللي شفته من جديد. تأكد إن قوائمك موجودة قبل ما تحذف النسخة القديمة.

لو كنت ثبّت 1.1.0 وجهازك رفض التحقق من التحديث، نزّل 1.2.0 من الرابط فوق وثبّته فوق 1.1.0 مباشرة من غير ما تحذفه.

## التحديثات التالية

1. افتح **التطبيق ← التحقق من التحديثات** أو اضغط السهم الدائري أعلى صفحة قوائمي.
2. لو نزل إصدار أحدث، راجع التغييرات واضغط **تنزيل التحديث**.
3. لو ظهرت **موافقة التثبيت**، اضغط **فتح إعدادات التثبيت** واسمح بالتثبيت من MinaFlix Plus. ارجع ووافق على التحديث في شاشة أندرويد. تقدر تلغي الإذن بعد التثبيت.

عند ظهور **نسختك محدّثة**، مفيش إصدار أعلى منشور. تعديل الكود بمفرده مش بيوصل للموبايل. زر التحديث بيقرأ آخر إصدار موقّع على فرع `minaflix-plus`، ويتحقق من الشهادة وبصمة الملف وحجمه واسم الحزمة ورقم الإصدار. مش محتاج تسجّل دخول على GitHub.

## Building and publishing

Work in `android-plus/` on the `minaflix-plus` branch. The update feed and the client use this exact public location. The app ID is `com.minaflix.updatable`. The expected signer SHA-256 is `dc7d3f8090934bb189e785f7c224152da804bded0571bac3dfeecae54fe2e8f4`.

Use a trusted Linux checkout with Bash, JDK 21, Android SDK platform 35, Build Tools 35.0.0, zip, Python 3.10+ and cryptography. Set ANDROID_HOME or the absolute paths BUILD_TOOLS_DIR and ANDROID_JAR. ECJ_JAR optionally selects Eclipse's Java compiler. QA uses Robolectric 4.16. Its pinned dependencies are downloaded on the first run.

Keep the original PKCS12 file with alias `minaflix` and the password file outside the repository. Supply absolute paths through MINA_KEYSTORE and MINA_KEYPASS_FILE. Never commit signing inputs or expose them to untrusted builds. Never regenerate the key for an update. The release scripts do not upload these files.

From this directory, run a development build and tests with the private signing inputs configured.

```sh
./build.sh
python3 qa/deps.py
./qa/run.sh
```

For a release, increase both AndroidManifest.xml versionCode and versionName, then run the following with a short Arabic release note.

```sh
./release.sh "تحسينات في قوائم الأفلام"
```

The script builds, tests, verifies the signing key and previous feed, and stages the new APK with a signed latest.json. It checks the result using the same signature reader as the app. It never pushes. Review and commit the source, new numbered APK and updated feed atomically on `minaflix-plus`. Keep old numbered files immutable. Update the download link in this README to the newly published version. Check both live GitHub endpoints after pushing.

```sh
./qa/run.sh --online
```

Use an Android test device for the OS permission and installation prompts. Add a title, mark it watched, approve the update, reopen the app and verify the list and watched status. See [the optional local archive audit](tools/README-AR.md) for the separate REA utility.
