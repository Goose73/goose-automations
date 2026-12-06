plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
val releaseNumber = providers.environmentVariable("GOOSE_VERSION_CODE").orNull?.toIntOrNull() ?: 1
val releaseName = providers.environmentVariable("GOOSE_VERSION_NAME").orNull ?: "0.1.0-dev"
val signingFile = providers.environmentVariable("GOOSE_KEYSTORE_FILE").orNull
val signingPassword = providers.environmentVariable("GOOSE_KEYSTORE_PASSWORD").orNull
android {
    namespace = "uk.goose.automations"
    compileSdk = 35
    defaultConfig { applicationId = "uk.goose.automations"; minSdk = 26; targetSdk = 35; versionCode = releaseNumber; versionName = releaseName }
    if (signingFile != null && signingPassword != null) {
        signingConfigs.create("gooseRelease") {
            storeFile = file(signingFile)
            storePassword = signingPassword
            keyAlias = "goose"
            keyPassword = signingPassword
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("gooseRelease")
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("com.google.re2j:re2j:1.7"); testImplementation("junit:junit:4.13.2"); testImplementation("org.json:json:20240303") }
