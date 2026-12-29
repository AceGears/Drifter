plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    api(project(":core:model"))
    // The equalizer chain an edited sound is put through.
    api(project(":media:dsp"))
    testImplementation(libs.junit)
}
