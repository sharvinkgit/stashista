import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project

/** Settings that every Android module shares. */
internal fun Project.androidDefaults(android: CommonExtension) {
    android.apply {
        // `:core:data` becomes `com.stashista.core.data`.
        namespace = "com.stashista" + path.replace(':', '.')
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        defaultConfig.apply {
            minSdk = 26
            testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
        compileOptions.apply {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        // Robolectric and screenshot tests need the real resources.
        testOptions.unitTests.isIncludeAndroidResources = true
        sourceSets.getByName("test").resources.directories.add("${rootDir}/gradle/test-resources")
    }
}
