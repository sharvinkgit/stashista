plugins {
    id("stashista.android-library")
}

// Reads the real size of a picture. Robolectric's default only pretends to.
android.testOptions.unitTests.all { it.systemProperty("robolectric.graphicsMode", "NATIVE") }

dependencies {
    implementation(project(":core:model"))

    testImplementation(testFixtures(project(":core:model")))
    testImplementation(libs.robolectric) // the real android.util.JsonReader and org.json
    testImplementation(libs.coroutines.test)
}
