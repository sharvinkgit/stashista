plugins {
    id("stashista.jvm-library")
    `java-test-fixtures`
}

dependencies {
    api(libs.coroutines.core)

    testImplementation(libs.coroutines.test)
}
