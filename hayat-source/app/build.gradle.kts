plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Optional build-time keys. Set them as GitHub Actions secrets (GROQ_KEY, GEMINI_KEY, OPENROUTER_KEY)
// or as environment variables. They are NEVER stored in the repo.
fun envKey(name: String): String = (System.getenv(name) ?: "").replace("\"", "")

android {
    namespace = "com.romeo.hayat"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.romeo.hayat"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "3.2"
        buildConfigField("String", "GROQ_KEY", "\"${envKey("GROQ_KEY")}\"")
        buildConfigField("String", "GEMINI_KEY", "\"${envKey("GEMINI_KEY")}\"")
        buildConfigField("String", "OPENROUTER_KEY", "\"${envKey("OPENROUTER_KEY")}\"")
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
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
