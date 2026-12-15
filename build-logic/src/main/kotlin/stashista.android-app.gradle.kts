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
            // No signing here: the APK stays unsigned until P2-00 adds the release key. Never use the debug key.
        }
    }
}

dependencies {
    testImplementation(versionCatalogs.named("libs").findLibrary("junit").get())
}
