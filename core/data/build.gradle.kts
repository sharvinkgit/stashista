plugins {
    id("stashista.android-library")
}

dependencies {
    implementation(project(":core:model"))
    implementation(libs.coroutines.core)
    implementation(libs.core.ktx) // FileProvider

    testImplementation(testFixtures(project(":core:model")))
    testImplementation(libs.robolectric)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.turbine)
}

// Version 1 needs one stored file, version 2 two, and so on (PLAN section 5, Upgrades).
// A schema change that forgets to commit the file of the version before it fails here.
val checkStoredDatabases = tasks.register("checkStoredDatabases") {
    group = "verification"
    description = "Fails if the database version is higher than the number of stored database files."
    val source = layout.projectDirectory.file("src/main/kotlin/com/stashista/core/data/StashistaDatabase.kt")
    val stored = layout.projectDirectory.dir("src/test/resources/db")
    doLast {
        val version = Regex("""const val VERSION = (\d+)""").find(source.asFile.readText())
            ?.groupValues?.get(1)?.toInt() ?: error("VERSION not found in ${source.asFile}")
        val files = stored.asFile.listFiles { f -> Regex("""v\d+\.db""").matches(f.name) }?.size ?: 0
        check(version <= files) {
            "Database version is $version but only $files stored file(s) exist in src/test/resources/db. " +
                "Commit the file of the version before it and add a migration."
        }
    }
}
tasks.matching { it.name == "check" }.configureEach { dependsOn(checkStoredDatabases) }
