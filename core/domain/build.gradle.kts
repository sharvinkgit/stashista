plugins {
    id("stashista.android-library")
}

dependencies {
    implementation(project(":core:model"))
    implementation(libs.coroutines.core)
    implementation(libs.jsoup)
    api(libs.okhttp) // GuardedHttp hands an OkHttp Call.Factory to Coil in :app

    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    testImplementation(kotlin("test"))
    testImplementation("org.json:json:20250107") // the Android jar's org.json is empty in plain unit tests
}
