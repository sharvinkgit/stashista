import com.android.build.api.artifact.SingleArtifact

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

// Every release APK is checked right after it is built, here and on CI.
androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    val check = tasks.register<CheckReleaseApk>("checkReleaseApk") {
        group = "verification"
        description = "Fails if the release APK holds a secret, test code, a debug setting or a permission or way in that is not expected."
        apkFolder = variant.artifacts.get(SingleArtifact.APK)
        manifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
        mapping = variant.artifacts.get(SingleArtifact.OBFUSCATION_MAPPING_FILE)
    }
    tasks.matching { it.name == "assembleRelease" }.configureEach { dependsOn(check) }
}

dependencies {
    testImplementation(versionCatalogs.named("libs").findLibrary("junit").get())
}
