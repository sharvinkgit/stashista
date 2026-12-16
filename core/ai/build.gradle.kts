plugins {
    id("stashista.android-library")
}

dependencies {
    implementation(project(":core:model"))
    implementation(libs.coroutines.core)
    implementation(libs.okhttp) // Call.Factory comes from :app (the pinned AI client); this module never builds its own

    testImplementation(testFixtures(project(":core:model"))) // fake stores
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(kotlin("test"))
    testImplementation(libs.orgjson) // the Android jar's org.json is empty in plain unit tests
}
