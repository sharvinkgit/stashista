import java.util.Properties

plugins {
    id("stashista.android-app")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.baselineprofile)
}

// Release signing. The key lives outside the repository; see docs/SIGNING.md. Never print these values.
val signingFile: File = file(
    providers.gradleProperty("stashista.keystore")
        .orElse(providers.environmentVariable("STASHISTA_KEYSTORE_PROPERTIES"))
        .orElse(providers.systemProperty("user.home").map { "$it/.stashista/keystore.properties" })
        .get(),
)
val signingProps = Properties()
if (signingFile.isFile) {
    providers.fileContents(layout.projectDirectory.file(signingFile.absolutePath)).asText.get().reader().use { signingProps.load(it) }
}
val hasSigningKey = listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all { !signingProps.getProperty(it).isNullOrBlank() }
val allowUnsignedRelease = providers.gradleProperty("stashista.unsignedRelease").map { it == "true" }.orElse(false).get()

// AI keys that ship inside the app. The file lives outside the repository; see docs/AI_PROVIDERS.md. Never print these values.
// A missing file or an empty value is fine: AI then needs the person's own key.
val aiKeysFile: File = file(
    providers.gradleProperty("stashista.aiKeys")
        .orElse(providers.systemProperty("user.home").map { "$it/.stashista/ai-keys.properties" })
        .get(),
)
val aiKeyNames = listOf("GROQ", "CLOUDFLARE", "CLOUDFLARE_ACCOUNT", "OPENROUTER")
val aiKeys = Properties()
if (aiKeysFile.isFile) {
    // Notepad may put a mark in front of the first name.
    val text = providers.fileContents(layout.projectDirectory.file(aiKeysFile.absolutePath)).asText.get().removePrefix("\uFEFF")
    text.reader().use { aiKeys.load(it) }
    // One key per company: a repeated name keeps its last value. Only these fixed names are ever printed, because a key pasted
    // without its name would be read as a name.
    aiKeyNames.filter { name -> Regex("(?m)^\\s*$name\\s*[=:]").findAll(text).count() > 1 }
        .forEach { logger.warn("$it appears more than once; the last one is used") }
}

/** The value as a Kotlin/Java string literal. Only characters a key can have are let through, so nothing can break out of it. */
fun aiKey(name: String): String {
    val value = aiKeys.getProperty(name).orEmpty().trim().trim('"')
    if (!value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "-_." }) {
        throw GradleException("$name in the AI keys file has a character that no key has. Paste only the key.")
    }
    return "\"$value\""
}

android {
    buildFeatures.buildConfig = true
    defaultConfig {
        aiKeyNames.forEach { buildConfigField("String", "AI_$it", aiKey(it)) }
        applicationId = "com.stashista.app"
        versionCode = 3
        versionName = "1.1.0"
    }
    signingConfigs {
        if (hasSigningKey) {
            create("release") {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        // Only the real release build is signed with the release key. The speed-test builds are forced to the debug key below.
        release {
            if (hasSigningKey) signingConfig = signingConfigs.getByName("release")
        }
    }
}

// A release APK or bundle without the key must fail, unless CI says -Pstashista.unsignedRelease=true.
if (!hasSigningKey && !allowUnsignedRelease) {
    tasks.matching { it.name == "packageRelease" || it.name == "bundleRelease" }.configureEach {
        doFirst {
            throw GradleException(
                "Release signing key not found. Put keystore.properties in ~/.stashista/ (or set -Pstashista.keystore=<path> " +
                    "or env STASHISTA_KEYSTORE_PROPERTIES), see docs/SIGNING.md. For an unsigned build pass -Pstashista.unsignedRelease=true.",
            )
        }
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:domain"))
    implementation(project(":core:ai"))
    implementation(project(":core:share"))
    implementation(project(":core:security"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:ui"))
    implementation(project(":feature:home"))
    implementation(project(":feature:products"))
    implementation(project(":feature:websites"))
    implementation(project(":feature:folders"))
    implementation(project(":feature:profiles"))
    implementation(project(":feature:browser"))
    implementation(project(":feature:cart"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:videos"))
    implementation(project(":feature:add"))
    implementation(project(":feature:you"))

    // shortcut: services without a real version yet are the in-memory fakes, so they ship in the APK. Each one is replaced in its own task; delete this line with the last one.
    implementation(testFixtures(project(":core:model")))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.serialization.core)
    implementation(libs.coroutines.android)
    implementation(libs.work.runtime)
    implementation(libs.okhttp)
    implementation(libs.coil.network.okhttp)
    implementation(libs.profileinstaller)
    "baselineProfile"(project(":benchmark"))

    testImplementation(libs.robolectric)
    testImplementation(libs.orgjson) // the Android jar's org.json is empty in plain unit tests
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.coroutines.test)
    // Test host activity for Compose tests. It is exported, so ManifestSecurityTest names it as the one debug-only extra.
    debugImplementation(libs.compose.ui.test.manifest)
}

androidComponents {
    // The speed-test builds copy `release` but share its id, so they must never carry the release key. finalizeDsl runs after the baseline-profile plugin has set them up.
    finalizeDsl { ext ->
        ext.buildTypes.filter { it.name == "benchmarkRelease" || it.name == "nonMinifiedRelease" }.forEach {
            it.signingConfig = ext.signingConfigs.getByName("debug")
        }
    }
    onVariants { variant ->
        // The seeding code (P2-18) exists in the two speed-test builds only; debug and release never compile it.
        if (variant.buildType == "benchmarkRelease" || variant.buildType == "nonMinifiedRelease") {
            variant.sources.manifests?.addStaticManifestFile("src/benchmarkSeed/AndroidManifest.xml")
            variant.sources.kotlin?.addStaticSourceDirectory("src/benchmarkSeed/kotlin")
        }
    }
}
