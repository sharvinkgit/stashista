plugins {
    id("stashista.android-app")
}

android {
    defaultConfig {
        applicationId = "com.stashista.app"
        versionCode = 1
        versionName = "1.0.0"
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
    implementation(project(":feature:onboarding"))

    implementation(libs.activity.compose)
}
