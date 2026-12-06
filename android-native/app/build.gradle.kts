plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
 namespace = "in.skdigitalcybercafe.nativeapp"
 compileSdk = 35
 defaultConfig { applicationId = "in.skdigitalcybercafe.member"; minSdk = 26; targetSdk = 35; versionCode = 300; versionName = "3.0.0" }
 flavorDimensions += "role"
 productFlavors {
  create("member") { dimension="role"; applicationId="in.skdigitalcybercafe.member"; resValue("string","app_name","SK Digital Customer"); buildConfigField("String","APP_ROLE","\"member\"") }
  create("staff") { dimension="role"; applicationId="in.skdigitalcybercafe.staff"; resValue("string","app_name","SK Digital Staff"); buildConfigField("String","APP_ROLE","\"staff\"") }
  create("specialStaff") { dimension="role"; applicationId="in.skdigitalcybercafe.specialstaff"; resValue("string","app_name","SK Digital Special Staff"); buildConfigField("String","APP_ROLE","\"special_staff\"") }
  create("admin") { dimension="role"; applicationId="in.skdigitalcybercafe.admin"; resValue("string","app_name","SK Digital Admin"); buildConfigField("String","APP_ROLE","\"admin\"") }
 }
 buildFeatures { compose=true; buildConfig=true }
 defaultConfig {
  buildConfigField("String", "SUPABASE_URL", "\"https://vbanawzfmubiezizuntg.supabase.co\"")
  buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"sb_publishable_MB4tOykr7to-2joVAgiiEg_WhZjI0B9\"")
 }
 compileOptions { sourceCompatibility=JavaVersion.VERSION_17; targetCompatibility=JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget="17" }
}
dependencies {
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.activity:activity-compose:1.10.0")
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.animation:animation")
 implementation("androidx.compose.ui:ui-tooling-preview")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-extended")
 debugImplementation("androidx.compose.ui:ui-tooling")
}
