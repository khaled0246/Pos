# إعداد Firebase وتسجيل الدخول بحساب Google

## سبب الرسالة

تظهر رسالة «ملف إعدادات Firebase غير مرفق» عند غياب مورد
`default_web_client_id` من التطبيق. قد يكون ملف `google-services.json` مفقوداً
بالكامل، أو موجوداً لكنه لا يحتوي على **Web OAuth client** اللازم لتسجيل الدخول.
كانت إعدادات Gradle السابقة تسمح ببناء APK رغم غياب الملف؛ الآن يتوقف البناء
بدلاً من نشر نسخة غير قابلة لتسجيل الدخول.

لا يمكن استخراج بيانات مشروع Firebase الصحيحة من اسم التطبيق أو اسم قاعدة
Firestore، ولا يجوز استخدام بيانات وهمية بدلاً منها.

## 1. إعداد المشروع في Firebase

1. افتح مشروع Firebase الذي يحتوي على بيانات المتجر وقاعدة Firestore الحالية.
   لا تنشئ مشروعاً آخر عشوائياً لأن التطبيق سيشير عندها إلى بيانات مختلفة.
2. من **Project settings → General → Your apps** اختر تطبيق Android، أو سجّله
   باسم الحزمة المطابق تماماً:

   ```text
   com.aistudio.smartpos.eg7k2m
   ```

   قيمة `namespace` في Gradle ليست اسم الحزمة المطلوب هنا؛ المرجع هو `applicationId`.
3. من **Authentication → Sign-in method** فعّل **Google** وحدّد بريد دعم المشروع.
4. أضف بصمتي **SHA-1** و**SHA-256** لشهادة توقيع النسخة التي ستثبّتها، من إعدادات
   تطبيق Android. يمكن عرضهما باستخدام:

   ```bash
   ./gradlew :app:signingReport
   ```

   حالياً يستخدم بناء GitHub ملف `debug.keystore` في جذر المستودع. إن لم يوجد
   هو أو `debug.keystore.base64` فسيُنشئ workflow شهادة جديدة في كل تشغيل؛ ولذلك
   لا تكفي بصمة من جهازك المحلي أو من تشغيل سابق. استخدم شهادة توقيع ثابتة
   وآمنة قبل الاعتماد على Google Sign-In، وسجّل بصمتها في Firebase. لا تنشر
   مفاتيح توقيع الإنتاج أو كلمات مرورها في المستودع.
5. نزّل **google-services.json** مجدداً بعد تفعيل Google وإضافة البصمات.
   يجب أن يحتوي عميل Android المطابق على `oauth_client` يتضمن عنصراً
   بقيمة `client_type: 3` ومعرّف ينتهي بـ `.apps.googleusercontent.com`.
   لا تضع معرّف عميل Android محل معرّف عميل الويب، ولا تختلق هذه القيم يدوياً.

## 2. إضافة الملف إلى GitHub Actions

في المستودع `khaled0246/Pos`:

1. افتح **Settings → Secrets and variables → Actions → New repository secret**.
2. استخدم الاسم التالي حرفياً:

   ```text
   GOOGLE_SERVICES_JSON
   ```

3. ألصق **المحتوى الكامل للملف الأصلي** كقيمة السر، ثم احفظه.
   المطلوب JSON خام، وليس Base64 أو مسار الملف أو مفتاح service account.
4. شغّل **Actions → Build Smart POS APK → Run workflow** واختر الفرع الذي
   يتضمن تحديث التحقق، أو أعد تشغيل البناء بعد دمج التحديث.
5. تأكد من نجاح خطوة **Restore and validate Firebase configuration (required)**،
   ثم نزّل وثبّت `app-debug.apk` من artifact المسمّى `SmartPOS-APK` في التشغيل الجديد.
   تعديل السر لا يصلح APK المثبّت سابقاً؛ يلزم بناء جديد وتثبيته.

ملف الإعدادات مستبعد من Git، ولا يطبع سكربت التحقق محتوياته في السجلات.
صلاحيات تعديل ملفات المستودع لا تعني وجود صلاحية لإدارة Actions Secrets؛ إذا
رفض GitHub العملية فيجب أن يضيف السر مسؤول لديه الصلاحية المطلوبة.

## 3. البناء المحلي والتحقق

ضع الملف الأصلي في `app/google-services.json` ثم نفّذ:

```bash
python3 scripts/prepare_google_services.py
./gradlew :app:assembleDebug
```

لتشغيل اختبارات التحقق (لا تحتاج إلى بيانات Firebase أو Android SDK):

```bash
python3 -m unittest discover -s scripts/tests -v
```

يتحقق السكربت من بنية الملف، ومطابقة الحزمة، ووجود إعدادات Firebase الأساسية
وعميل الويب. لا يستطيع اختبار تفعيل مزوّد Google على الخادم أو صلاحية API key
أو بصمات شهادة التوقيع؛ يجب ضبطها من Firebase واختبار الدخول على الجهاز.

قاعدة Firestore المحدّدة حالياً في التطبيق هي:

```text
ai-studio-android-smartpos-8661ca14-a5d1-41df-8264-859e03c2b70d
```

إصلاح تسجيل الدخول وحده لا ينشئ هذه القاعدة ولا ينشر قواعد الأمان عليها؛ تأكد
أنها موجودة في نفس مشروع Firebase وأن قواعد `firestore.rules` منشورة عليها.
