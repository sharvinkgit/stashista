plugins {
    id("stashista.jvm-library")
    `java-test-fixtures`
}

dependencies {
    api(libs.coroutines.core)
    implementation(libs.okhttp) // HttpUrl for UrlUtils; JVM only, no Android

    testImplementation(libs.coroutines.test)
    testImplementation(kotlin("test")) // assertEquals(expected, actual, message) with JUnit 4 underneath
}
