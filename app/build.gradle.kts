plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.samsung.music.qs.lagfix"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        // Unchanged across versions/branches so existing installs update in place.
        applicationId = "com.samsung.music.qs.lagfix"
        // One UI 4 (Android 12) and later; the S23 Ultra shipped with One UI 5.1 (Android 13).
        minSdk = 31
        targetSdk = 36
        versionCode = 4
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isDebuggable = false
            isJniDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    buildFeatures {
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    lint {
        // Framework-only UI (no AndroidX); labels are composed in code.
        disable += setOf("SetTextI18n", "HardcodedText")
    }
}

dependencies {
    // Provided by the Xposed framework at runtime inside SystemUI. Never bundle it.
    compileOnly(libs.xposed.api)
    // App-side service binder: scope, running targets, writable remote preferences.
    implementation(libs.xposed.service)
    testImplementation(libs.junit)
}
