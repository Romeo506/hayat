plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Sirf APNI nijee APK ke liye (private repo): GitHub secrets GROQ_KEY / GEMINI_KEY lagayein to key APK mein shamil ho jati hai.
// Aisi APK kisi aur ko na dein, kyunki key nikaali ja sakti hai.
val bakedGroq: String = System.getenv("GROQ_KEY") ?: ""
val bakedGemini: String = System.getenv("GEMINI_KEY") ?: ""

android {
    namespace = "com.hayat.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.hayat.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 29
        versionName = "2.9"
        buildConfigField("String", "GROQ_KEY", "\"$bakedGroq\"")
        buildConfigField("String", "GEMINI_KEY", "\"$bakedGemini\"")
    }
    // Signed release APK: sirf tab jab GitHub secrets (KEYSTORE_B64, KEYSTORE_PASSWORD) lage hon.
    val ksPath: String? = System.getenv("KEYSTORE_FILE")
    val ksPass: String? = System.getenv("KEYSTORE_PASSWORD")
    if (!ksPath.isNullOrBlank() && !ksPass.isNullOrBlank() && file(ksPath).exists()) {
        signingConfigs {
            create("release") {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = "hayat"
                keyPassword = ksPass
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
}
