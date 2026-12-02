plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.mobienhancer"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mobienhancer"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        // Committed debug keystore so every build (local + each CI run) signs with the SAME key.
        // Without this, CI generates a fresh random debug key per run and updates fail with
        // INSTALL_FAILED_UPDATE_INCOMPATIBLE, forcing an uninstall (which wipes the module's settings).
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            // Keep names stable: the Xposed entry class and feature classes are referenced by
            // string (assets/xposed_init) and must not be renamed/stripped.
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    // Xposed API is provided by the LSPosed framework at runtime, never bundled.
    compileOnly("de.robv.android.xposed:api:82")

    // Module's own one-page settings UI (Compose). These load only in our app process, not in
    // the hooked host process.
    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
}
