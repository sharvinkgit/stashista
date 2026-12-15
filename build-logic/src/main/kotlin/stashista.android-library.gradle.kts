plugins {
    id("com.android.library")
}

androidDefaults(android)

dependencies {
    testImplementation(versionCatalogs.named("libs").findLibrary("junit").get())
}
