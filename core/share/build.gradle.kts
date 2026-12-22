plugins {
    id("stashista.android-library")
}

dependencies {
    implementation(project(":core:model"))

    testImplementation(libs.robolectric) // the real android.util.JsonReader and org.json
}
