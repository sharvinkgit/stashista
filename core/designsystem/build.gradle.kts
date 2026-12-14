plugins {
    id("stashista.android-library")
    id("org.jetbrains.kotlin.plugin.compose")
}

dependencies {
    implementation(project(":core:model"))

    // `api`, so every module with screens gets the same Compose version from here.
    api(platform(libs.compose.bom))
    api(libs.compose.material3)
}
