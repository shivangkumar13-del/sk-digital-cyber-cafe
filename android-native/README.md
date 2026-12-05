# SK Digital Native Android — 3.0 Phase 1

यह Kotlin + Jetpack Compose का Native Android ऐप है; WebView wrapper नहीं। यह `sk-digital-3.0-phase1` branch पर isolated beta है। Production website और stable APK अलग रहेंगे।

## Build और release
- JDK 17, Android SDK Platform 35, Gradle 8.9
- Application ID: `com.skdigitalcybercafe.nativeapp`
- Current beta: 3.0.0-beta.7 (versionCode 12)
- Beta release signed APK है; stable production release नहीं।
- GitHub Actions: `.github/workflows/build-native-android-phase1.yml`
- Stable production APK: v2.3.2; beta को install करने से पहले production APK का backup रखें।

## सुरक्षा
- केवल Supabase public anon key; service-role/secret key APK में नहीं।
- Login के बाद role-specific active profile check।
- Session encrypted Android preferences में।
- Customer documents private buckets और signed access से।
- Admin-only mutations में Admin role check; ₹50 service fee setting Admin-only है और सरकारी शुल्क अलग हैं।

## Phase 1 में मौजूद
- Customer, Staff, Special Staff और Admin role login
- Customer schemes search, applications, document locker, family profiles, chat और notifications list
- Staff assignments, work list, customer chat, team inbox, scheme proposal
- Special Staff Shram applications, document requests और uploaded files
- Admin Control Room, applications, digital register, team tasks, documents, customer/staff controls
- Services और schemes CRUD, publish/unpublish, staff scheme proposal approval
- Admin settings और configurable application service fee (default ₹50)
- Customer document upload और camera capture; Staff final document upload
- PDF/print export for application records
- Light Royal Blue + White + Green theme and Android launcher icon
- Beta updater checks signed GitHub releases and validates package/version before Android installer

## Production से पहले बाकी सत्यापन
- प्रत्येक role के वास्तविक खाते से login और RLS/end-to-end tests
- सभी dashboard actions का live data, empty/error/loading और refresh tests
- Admin profile/photo, payment capture/QR verification, receipts और full digital register parity
- Push notifications; अभी केवल in-app notifications list
- अलग-अलग Android फोन पर install/update/device testing
- Supabase backup/restore rehearsal और security warnings का अंतिम review

Beta build सफल होना compile/signature की पुष्टि है; इसे stable production घोषित करने से पहले बाकी tests पूरे करने होंगे।
