plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.acegears.drifter.media.export"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    testOptions {
        // This module's tests run as an app of their own, and must behave as Drifter does.
        // Left alone, the build gives them the newest target (Android 17), and on an Android
        // 17 emulator every video export then failed to decode (codec error 14) while the
        // same export inside Drifter, which targets Android 16, worked.
        targetSdk = 36
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        // Media3's Transformer APIs used here are marked unstable. That is a deliberate
        // dependency of this module, pinned by version in the catalog.
        disable += "UnsafeOptInUsageError"
    }
}

dependencies {
    api(project(":core:model"))
    api(project(":core:common"))
    implementation(project(":core:database"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.media3.common)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.coroutines.android)

    // Instrumentation tests of the real decoder, encoders and Transformer; see tools/run-emulator-tests.sh.
    androidTestImplementation(project(":core:testing"))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
}
