plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Keys are read from hayat-source/keys.properties (private repo only) or, if missing,
// from environment variables / GitHub secrets.
val keyProps = java.util.Properties().apply {
    val f = rootProject.file("keys.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun envKey(name: String): String =
    (keyProps.getProperty(name) ?: System.getenv(name) ?: "").trim().replace("\"", "")

android {
    namespace = "com.romeo.hayat"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.romeo.hayat"
        minSdk = 24
        targetSdk = 34
        versionCode = 5
        versionName = "3.5"
        buildConfigField("String", "GROQ_KEY", "\"${envKey("GROQ_KEY")}\"")
        buildConfigField("String", "GEMINI_KEY", "\"${envKey("GEMINI_KEY")}\"")
        buildConfigField("String", "OPENROUTER_KEY", "\"${envKey("OPENROUTER_KEY")}\"")
        buildConfigField("String", "SUNNAH_KEY", "\"${envKey("SUNNAH_KEY")}\"")
        buildConfigField("String", "MARKETSTACK_KEY", "\"${envKey("MARKETSTACK_KEY")}\"")
        buildConfigField("String", "ELEVENLABS_KEY", "\"${envKey("ELEVENLABS_KEY")}\"")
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
