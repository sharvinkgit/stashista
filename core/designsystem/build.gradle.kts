plugins {
    id("stashista.android-library")
    id("org.jetbrains.kotlin.plugin.compose")
    alias(libs.plugins.roborazzi)
}

// Screenshot baselines live next to the tests, so they are reviewed with the code that changes them.
roborazzi {
    outputDir.set(file("src/test/screenshots"))
}

dependencies {
    implementation(project(":core:model"))
    // `api`, so every module with screens gets the same Compose version from here.
    api(platform(libs.compose.bom))
    api(libs.compose.material3)

    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    // The empty activity that the screenshot tests draw into.
    debugImplementation(libs.compose.ui.test.manifest)
}
