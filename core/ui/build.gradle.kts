plugins {
    id("stashista.android-library")
    id("org.jetbrains.kotlin.plugin.compose")
    alias(libs.plugins.roborazzi)
}

// Screenshot baselines live next to the tests, as in :core:designsystem.
roborazzi {
    outputDir.set(file("src/test/screenshots"))
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:designsystem"))
    // `api`: LinkImage takes a Coil ImageLoader, which :app builds on GuardedHttp (P1-11).
    api(libs.coil.compose)
    api(libs.lifecycle.viewmodel.compose) // ShelfHolder takes a SavedStateHandle
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose) // the result of the phone's own PIN screen

    testImplementation(testFixtures(project(":core:model")))
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.coroutines.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
