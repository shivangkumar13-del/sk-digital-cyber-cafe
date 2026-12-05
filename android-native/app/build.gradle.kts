plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val skSupabaseUrl = providers.environmentVariable("SK_SUPABASE_URL").map { it.takeIf(String::isNotBlank) ?: "https://vbanawzfmubiezizuntg.supabase.co" }.orElse("https://vbanawzfmubiezizuntg.supabase.co").get()
val skSupabaseAnonKey = providers.environmentVariable("SK_SUPABASE_ANON_KEY").map { it.takeIf(String::isNotBlank) ?: "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InZiYW5hd3pmbXViaWV6aXp1bnRnIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTU3OTgzNzUsImV4cCI6MjExMTM3NDM3NX0.53BbdqW6rEteoO61L3FAu-buOl8GQK1jidM8ORbEh9I" }.orElse("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InZiYW5hd3pmbXViaWV6aXp1bnRnIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTU3OTgzNzUsImV4cCI6MjExMTM3NDM3NX0.53BbdqW6rEteoO61L3FAu-buOl8GQK1jidM8ORbEh9I").get()

android {
    namespace = "com.skdigitalcybercafe.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.skdigitalcybercafe.nativeapp"
        minSdk = 26
        targetSdk = 35
        versionCode = 8
        versionName = "2.3.2"
        buildConfigField("String", "SUPABASE_URL", "\"$skSupabaseUrl\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"$skSupabaseAnonKey\"")
    }
    signingConfigs {
        create("release") {
            storeFile = file("sk-release.jks")
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
            enableV4Signing = false
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.core:core-ktx:1.15.0")
}
