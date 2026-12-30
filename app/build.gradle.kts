plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.acegears.drifter.app"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.acegears.drifter"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-preview"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // Signing is configured outside the repository; see documentation/build-and-release.md.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    lint {
        // One report for the whole app, every module included. Its text form is what CI
        // prints (AGP always writes it).
        checkDependencies = true
        explainIssues = false
        // Media3's APIs are marked unstable throughout; using them is a deliberate,
        // version-pinned choice (see the media modules).
        disable += "UnsafeOptInUsageError"
        // Versions are chosen in gradle/libs.versions.toml and upgraded as a task of its own
        // (CLAUDE.md §6), not by a reminder on every build. targetSdk stays at 36 until the
        // tests also run on an Android 17 emulator.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
        // Lint reads the app's own manifest, not the merged one. The media browser service
        // and its intent filter are in :media:playback; tools/check-manifest.py checks that
        // they reach the merged manifest.
        disable += "MissingMediaBrowserServiceIntentFilter"
        // Voice search ("play … on Drifter") is not built; see known-limitations.md.
        // Declaring the intent filter without handling it would be a button that does nothing.
        disable += "MissingIntentFilterForMediaSearch"
        // A free-space check that ignores clearable caches refuses a little early instead of
        // failing halfway through an export. That is the side to err on.
        disable += "UsableSpace"
        // Style suggestions with no effect on behaviour.
        disable += "UseKtx"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:datastore"))
    implementation(project(":core:database"))
    implementation(project(":media:library"))
    implementation(project(":media:playback"))
    implementation(project(":media:export"))
    implementation(project(":media:capture"))
    implementation(project(":feature:musicplayer"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:widgets"))
    implementation(project(":feature:videoplayer"))
    implementation(project(":feature:export"))
    implementation(project(":feature:musiceditor"))
    implementation(project(":feature:videoeditor"))
    implementation(project(":feature:capture"))
    implementation(project(":feature:visualizer"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.coroutines.android)

    // Instrumentation tests: run on an emulator in CI (tools/run-emulator-tests.sh). They
    // start the real application, not a Hilt test application, so that what is tested is
    // what is installed.
    androidTestImplementation(project(":core:testing"))
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.coroutines.guava)
    // The loudness test plays through the player's own sound path in a player of its own.
    androidTestImplementation(libs.media3.exoplayer)
}
