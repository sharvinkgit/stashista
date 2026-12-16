plugins {
    id("stashista.android-app")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.baselineprofile)
}

android {
    defaultConfig {
        applicationId = "com.stashista.app"
        versionCode = 1
        versionName = "1.0.0"
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:domain"))
    implementation(project(":core:ai"))
    implementation(project(":core:share"))
    implementation(project(":core:security"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:ui"))
    implementation(project(":feature:home"))
    implementation(project(":feature:products"))
    implementation(project(":feature:websites"))
    implementation(project(":feature:folders"))
    implementation(project(":feature:profiles"))
    implementation(project(":feature:browser"))
    implementation(project(":feature:cart"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:onboarding"))

    // shortcut: services without a real version yet are the in-memory fakes, so they ship in the APK. Each one is replaced in its own task; delete this line with the last one.
    implementation(testFixtures(project(":core:model")))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.serialization.core)
    implementation(libs.coroutines.android)
    implementation(libs.work.runtime)
    implementation(libs.coil.network.okhttp)
    implementation(libs.profileinstaller)
    "baselineProfile"(project(":benchmark"))

    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.coroutines.test)
    // Test host activity for Compose tests. It is exported, so ManifestSecurityTest names it as the one debug-only extra.
    debugImplementation(libs.compose.ui.test.manifest)
}

androidComponents {
    onVariants { variant ->
        // The seeding code (P2-18) exists in the two speed-test builds only; debug and release never compile it.
        if (variant.buildType == "benchmarkRelease" || variant.buildType == "nonMinifiedRelease") {
            variant.sources.manifests?.addStaticManifestFile("src/${variant.name}/AndroidManifest.xml")
            variant.sources.kotlin?.addStaticSourceDirectory("src/benchmarkSeed/kotlin")
        }
    }
}
