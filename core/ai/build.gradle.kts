plugins {
    id("stashista.android-library")
}

dependencies {
    implementation(project(":core:model"))
    implementation(libs.coroutines.core)
    implementation(libs.okhttp) // Call.Factory comes from :app (a GuardedHttp client); this module never builds its own

    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(kotlin("test"))
    testImplementation(libs.orgjson) // the Android jar's org.json is empty in plain unit tests
}
