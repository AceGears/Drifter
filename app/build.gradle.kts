plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.acegears.drifter.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.acegears.drifter"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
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
        // One report for the whole app, every module included, written as text so that it
        // can be read in the CI log.
        checkDependencies = true
        textReport = true
        explainIssues = false
        // Media3's APIs are marked unstable throughout; using them is a deliberate,
        // version-pinned choice (see the media modules).
        disable += "UnsafeOptInUsageError"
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
}
