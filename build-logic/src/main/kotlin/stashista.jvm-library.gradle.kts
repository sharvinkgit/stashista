plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation(versionCatalogs.named("libs").findLibrary("junit").get())
}
