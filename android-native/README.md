# SK Digital Native Android

यह अलग Kotlin + Jetpack Compose Android app है; वेबसाइट का WebView wrapper नहीं है। Live website और उसका deploy workflow इससे अलग रहेंगे।

## Build
JDK 17, Android SDK Platform 35 और Gradle 8.9 चाहिए।
इस directory से `gradle assembleDebug` चलाएँ।
APK: `app/build/outputs/apk/debug/app-debug.apk`

## Supabase
Build environment में `SK_SUPABASE_URL` और `SK_SUPABASE_ANON_KEY` दिए जा सकते हैं। URL मौजूदा project URL पर default है। Android client में केवल public anon/publishable key इस्तेमाल होगी; service-role/secret key कभी नहीं।

## स्थिति
- Native Kotlin/Compose project foundation
- Light Royal Blue + White + Green login shell
- Customer, Staff, Special Staff और Admin role entry selection
- Adaptive launcher icon resources
- GitHub Actions APK build + artifact workflow

अभी वास्तविक Supabase login, role authorization, database-backed dashboards, private document upload, camera capture और push notifications लागू/परीक्षित नहीं हैं। इन्हें पूरा और test किए बिना APK को production-ready नहीं माना जाएगा।
