import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

// Kotlin for the Android modules is built into the Android Gradle plugin (AGP 9). The
// Kotlin plugins named here (for the pure modules and for Compose) are what decide the
// Kotlin version: AGP uses the newest Kotlin Gradle plugin on the build's classpath.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

subprojects {
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    // Opt-ins are added only where the marker is on the classpath, so the compiler has
    // nothing unresolved to warn about.
    pluginManager.withPlugin("org.jetbrains.kotlin.plugin.compose") {
        tasks.withType<KotlinCompile>().configureEach {
            compilerOptions.optIn.addAll(
                "androidx.compose.material3.ExperimentalMaterial3Api",
                "androidx.compose.foundation.ExperimentalFoundationApi",
            )
        }
    }
    // Every module that uses coroutines also uses Hilt.
    pluginManager.withPlugin("com.google.dagger.hilt.android") {
        tasks.withType<KotlinCompile>().configureEach {
            compilerOptions.optIn.addAll(
                "kotlinx.coroutines.ExperimentalCoroutinesApi",
                "kotlinx.coroutines.FlowPreview",
            )
        }
    }

    // Print each test's outcome so a CI log shows how many ran.
    tasks.withType<Test>().configureEach {
        testLogging {
            events("passed", "failed", "skipped")
        }
    }
}
