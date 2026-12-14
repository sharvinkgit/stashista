plugins {
    id("stashista.android-library")
    id("org.jetbrains.kotlin.plugin.compose")
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:designsystem"))
}
