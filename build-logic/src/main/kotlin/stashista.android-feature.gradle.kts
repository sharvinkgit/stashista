plugins {
    id("stashista.android-library")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Everything a feature may use (docs/PLAN.md section 2).
dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:ui"))
}
