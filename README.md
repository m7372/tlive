# تطبيق مشغل الصفحات والوسائط

تطبيق أندرويد لجلب الصفحات وتشغيل الوسائط (فيديو/صوت) من أي رابط.

## الميزات
- جلب صفحة ويب مع دعم Basic Auth وكلمة مرور
- عرض الصفحة داخل WebView
- استخراج روابط الوسائط تلقائياً (mp4, m3u8, mp3, mkv, avi, webm)
- تشغيل الوسائط عبر ExoPlayer متوافق مع جميع أجهزة أندرويد
- دعم CleartextTraffic للنطاق المستهدف عبر network_security_config

## البناء
```
./gradlew assembleDebug
```

## الملفات
- `build.gradle` / `settings.gradle`: إعدادات المشروع
- `app/build.gradle`: إعدادات الوحدة والاعتماديات
- `app/src/main/AndroidManifest.xml`: صلاحيات التطبيق
- `app/src/main/res/`: الواجهات والنصوص والألوان وإعدادات الشبكة
- `app/src/main/java/com/example/streamfetcher/MainActivity.kt`: منطق التطبيق
