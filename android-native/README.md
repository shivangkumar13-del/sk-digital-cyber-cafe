# SK Digital Native Android

यह Kotlin + Jetpack Compose में बना अलग Native Android app है; वेबसाइट का WebView wrapper नहीं है। यह `native-android` branch में रहता है। Live website और उसकी `main` branch इससे अलग हैं।

## Build
- JDK 17, Android SDK Platform 35 और Gradle 8.9
- `android-native` directory से `gradle assembleDebug`
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- GitHub Actions workflow: `.github/workflows/build-native-android-apk.yml`

## Backend और सुरक्षा
- मौजूदा Supabase project का URL और केवल public anon/publishable key उपयोग होती है।
- Build environment में `SK_SUPABASE_URL` और `SK_SUPABASE_ANON_KEY` सेट किए जा सकते हैं।
- Service-role/secret key Android app में कभी न डालें।
- Login के बाद चुनी हुई भूमिका का active profile server-side RLS/API permissions के साथ जाँचा जाता है।
- Session encrypted Android preferences में रखी जाती है।
- Customer Login ID फिलहाल वही 10 अंकों का मोबाइल नंबर है जो Customer account बनाते समय दिया गया था।

## अभी मौजूद Native सुविधाएँ
- Customer, Staff, Special Staff और Admin के अलग role login
- Guest work request / complaint submission
- Customer application submission, scheme listing, notifications listing और सहायता chat
- Staff assignments, work list, customer chat और team inbox
- Special Staff के श्रमिक आवेदन और document requests
- Admin application/guest request views, customer approvals और Staff/Special Staff account creation
- Customer document upload: PDF/JPG/PNG, अधिकतम 5 MB; camera capture
- पहली login पर temporary password बदलना
- Royal Blue + White + Green light UI और Android launcher icon

## अभी बाकी / परीक्षण आवश्यक
- वास्तविक accounts से प्रत्येक role का end-to-end login और permission testing
- सभी dashboard tabs की live-data/RLS जाँच और error handling
- Staff profile/photo management के पूर्ण Native controls
- Push notifications (अभी केवल ऐप में notifications list)
- Release signing, Play Store / direct-install release APK और व्यापक device testing

Debug APK सफलतापूर्वक बनना केवल compile/build की पुष्टि है; इसे production-ready घोषित करने से पहले ऊपर के परीक्षण पूरे करने होंगे।
