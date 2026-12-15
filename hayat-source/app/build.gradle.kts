plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Keys come from GitHub Actions secrets (environment variables) at build time.
// Nothing is stored in the repository. If a variable is missing, the key is simply empty.
fun envKey(name: String): String = "\"" + (System.getenv(name) ?: "").trim() + "\""

android {
    namespace = "com.romeo.hayat"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.romeo.hayat"
        minSdk = 24
        targetSdk = 34
        versionCode = 10
        versionName = "4.0"

        buildConfigField("String", "GROQ_KEY", envKey("GROQ_KEY"))
        buildConfigField("String", "GEMINI_KEY", envKey("GEMINI_KEY"))
        buildConfigField("String", "OPENROUTER_KEY", envKey("OPENROUTER_KEY"))
        buildConfigField("String", "ELEVENLABS_KEY", envKey("ELEVENLABS_KEY"))
        buildConfigField("String", "SUNNAH_KEY", envKey("SUNNAH_KEY"))
        buildConfigField("String", "MARKETSTACK_KEY", envKey("MARKETSTACK_KEY"))
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.1")
    // Newer fragment: the old one pulled in by biometric crashes permission requests (16-bit requestCode).
    implementation("androidx.fragment:fragment-ktx:1.8.2")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    testImplementation("junit:junit:4.13.2")
}
