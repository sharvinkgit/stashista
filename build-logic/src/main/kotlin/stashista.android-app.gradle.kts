plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

androidDefaults(android)

android {
    defaultConfig {
        // 36 is what Google Play asks for; 37 changes behaviour that we cannot test yet.
        targetSdk = 36
    }
    buildTypes {
        debug {
            // Lets the debug app sit next to the real one.
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Signing is set in app/build.gradle.kts from a key outside the repo. Never use the debug key for release.
        }
    }
}

dependencies {
    testImplementation(versionCatalogs.named("libs").findLibrary("junit").get())
}
