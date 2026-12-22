import org.gradle.api.artifacts.ProjectDependency

// Applied to the root project, so a new module cannot forget these checks.
subprojects {
    val checkModuleRules = tasks.register<CheckModuleRules>("checkModuleRules") {
        group = "verification"
        description = "Fails if this module uses a module it may not use."
        module = project.path
        // Read late, after every build file has added its dependencies.
        usedModules = project.provider {
            project.configurations
                .flatMap { it.dependencies.withType<ProjectDependency>() }
                .map { it.path }
                .toSet()
        }
        shippedFixtures = project.provider {
            project.configurations.filterNot { it.name.contains("test", ignoreCase = true) }
                .flatMap { it.dependencies.withType<ProjectDependency>() }
                .filter { it.capabilitySelectors.any { c -> c.displayName.contains("test-fixtures") } }
                .map { it.path }
                .toSet()
        }
    }
    val checkUnsafeCalls = tasks.register<CheckUnsafeCalls>("checkUnsafeCalls") {
        group = "verification"
        description = "Fails on android.util.Log, println or printStackTrace outside SafeLog's sink and tests, and on addJavascriptInterface."
        sources.from(project.fileTree("src") { include("**/*.kt", "**/*.java") })
        logSinks.add(UnsafeCalls.ANDROID_LOG_SINK)
    }
    tasks.matching { it.name == "check" }.configureEach { dependsOn(checkModuleRules, checkUnsafeCalls) }
}
