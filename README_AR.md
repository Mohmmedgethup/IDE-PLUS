# AIDE PLUS — الإصدار الأولي

**اسم الحزمة:** `com.aideplus.amd`  
**اللغة:** Java  
**الواجهات:** Android XML  
**الحد الأدنى:** Android 5.0 (API 21)

## فتح المشروع في AIDE
1. فك ضغط `AIDE_PLUS.zip` في ذاكرة الهاتف.
2. افتح AIDE.
3. اختر Open Existing Project.
4. اختر المجلد `AIDE_PLUS` أو مجلد المشروع الذي يحتوي `settings.gradle`.
5. انتظر مزامنة Gradle ثم نفّذ Run.

## ملاحظات التوافق
- هذا مشروع Android أصلي بسيط، بلا مكتبات خارجية.
- يستخدم Android Gradle Plugin 7.4.2 و compileSdk 33.
- دعم إصدارات AIDE المجانية يختلف حسب الإصدار. إذا لم يقبل AIDE مشروع Gradle الحديث، أرسل رسالة الخطأ وإصدار AIDE وسنحوّله إلى صيغة متوافقة مع بيئتك.
- لا يحتوي هذا الإصدار على محرر ملفات فعلي أو حفظ ملفات بعد؛ شاشة المحرر واجهة أولية فقط. هذه الوظائف ستُبنى في المراحل التالية.

## هيكل المشروع
- `app/src/main/java/com/aideplus/amd/` — كود Java
- `app/src/main/res/layout/` — الواجهات
- `app/src/main/res/values/` — الألوان والثيم
- `app/src/main/AndroidManifest.xml` — تعريف التطبيق
