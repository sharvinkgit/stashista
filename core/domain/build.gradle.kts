plugins {
    id("stashista.android-library")
}

dependencies {
    implementation(project(":core:model"))
    implementation(libs.coroutines.core)
    api(libs.okhttp) // GuardedHttp hands an OkHttp Call.Factory to Coil in :app

    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    testImplementation(kotlin("test"))
}
