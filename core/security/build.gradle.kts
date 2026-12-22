plugins {
    id("stashista.android-library")
}

// The photo tests run twice: on the PC (Robolectric) and on an emulator or phone.
android.sourceSets {
    getByName("test").kotlin.directories.add("src/sharedTest/kotlin")
    getByName("androidTest").kotlin.directories.add("src/sharedTest/kotlin")
}

// Real decoding and drawing on the PC. Robolectric's default only pretends to read a picture.
android.testOptions.unitTests.all { it.systemProperty("robolectric.graphicsMode", "NATIVE") }

dependencies {
    implementation(project(":core:model"))
    implementation(libs.coroutines.core)

    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.junit)

    // SecretStoreTest needs the real Android Keystore, so it runs on an emulator or phone.
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.coroutines.android)
}
