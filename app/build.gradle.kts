plugins {
    id("com.android.application")
    kotlin("plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.truestep.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.truestep.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 5
        versionName = "0.5"
    }
    // shortcut: shared copies use the debug key, so they can replace a test build without losing steps.
    // An app store needs a key of its own; move to it with key rotation (apksigner rotate) before publishing there.
    buildTypes { release { signingConfig = signingConfigs.getByName("debug") } }
}

kotlin { jvmToolchain(17) }

// Saved table layouts, so later versions can upgrade the database without losing steps.
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation(project(":core"))
    // 2026.11 and newer need Android platform 37.1.
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.room:room-runtime:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.work:work-runtime:2.12.0")
    // Only for LocalRecordingClient (source B). No Google Fit APIs.
    implementation("com.google.android.gms:play-services-fitness:21.3.0")
}
