import org.gradle.api.artifacts.ProjectDependency

// Applied to the root project, so a new module cannot forget it.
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
    }
    tasks.matching { it.name == "check" }.configureEach { dependsOn(checkModuleRules) }
}
