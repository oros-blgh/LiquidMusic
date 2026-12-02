plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.liquidmusic.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.liquidmusic.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 29
        versionName = "2.9"
    }

    buildTypes {
        release {
            // NewPipeExtractor (Rhino, jsoup) needs keep rules before R8 can be enabled safely.
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    lint {
        // Media3 marks several APIs we rely on (cache, data sources) as @UnstableApi.
        disable += "UnsafeOptInUsageError"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.palette:palette-ktx:1.0.0")

    // Media3: player, session (notification, lockscreen, Bluetooth, resumption), cache
    val media3 = "1.4.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-datasource:$media3")
    implementation("androidx.media3:media3-database:$media3")
    implementation("androidx.media3:media3-session:$media3")

    // NewPipe Extractor — YouTube changes often, keep this up to date
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.0.4")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}

// Stub tasks so Android Studio's "Build" action does not fail
// when it requests unit/android test classes that this project does not use.
tasks.register("unitTestClasses") {
    group = "verification"
    description = "Stub for IDE compatibility"
}
tasks.register("androidTestClasses") {
    group = "verification"
    description = "Stub for IDE compatibility"
}
