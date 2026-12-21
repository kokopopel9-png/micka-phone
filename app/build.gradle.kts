plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.mickplus.phone"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.mickplus.phone"
        minSdk = 26
        targetSdk = 35
        versionCode = 300 + (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "2.10.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
        buildConfigField("String", "RELAY_BASE", "\"https://familiar-relay-indol.vercel.app\"")
    }
    val keystore = System.getenv("FAMILIAR_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = keystore
            storePassword = System.getenv("FAMILIAR_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("FAMILIAR_KEY_ALIAS") ?: "familiar"
            keyPassword = System.getenv("FAMILIAR_KEYSTORE_PASSWORD")
        }
    }
    buildTypes { getByName("release") {
        isMinifyEnabled = false
        signingConfig = if (keystore != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
    } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
    lint { abortOnError = false; checkReleaseBuilds = false }
}
dependencies { implementation(project(":core")) }
