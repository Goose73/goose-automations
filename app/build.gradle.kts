plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "uk.goose.automations"
    compileSdk = 35
    defaultConfig { applicationId = "uk.goose.automations"; minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "0.1.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("com.google.re2j:re2j:1.7"); testImplementation("junit:junit:4.13.2"); testImplementation("org.json:json:20240303") }
