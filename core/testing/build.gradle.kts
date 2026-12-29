plugins {
    alias(libs.plugins.android.library)
}

// Media made on the spot for instrumentation tests. Only ever an androidTestImplementation
// dependency: nothing here is in the app.
android {
    namespace = "com.acegears.drifter.core.testing"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    api(project(":core:common"))
}
