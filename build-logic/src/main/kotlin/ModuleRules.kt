import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.provider.Property
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction

/** Which module may use which. The same table as docs/PLAN.md section 2; change both together. */
object ModuleRules {
    private val model = setOf(":core:model")

    private val core = mapOf(
        ":core:model" to emptySet(),
        ":core:security" to model,
        ":core:data" to model,
        ":core:domain" to model,
        ":core:ai" to model,
        ":core:share" to model,
        ":core:designsystem" to model,
        ":core:ui" to model + ":core:designsystem",
    )

    private val feature = model + ":core:designsystem" + ":core:ui"

    fun isAllowed(from: String, to: String): Boolean = when {
        from == to -> true // Tests use their own module.
        from == ":app" -> true
        from == ":benchmark" -> to == ":app" // speed tests drive the installed app and share no code with it
        from.startsWith(":feature:") -> to in feature
        else -> to in core[from].orEmpty() // A module missing from the table may use nothing.
    }
}

abstract class CheckModuleRules : DefaultTask() {
    @get:Input
    abstract val module: Property<String>

    @get:Input
    abstract val usedModules: SetProperty<String>

    /** Modules whose test fixtures (the fakes) are used outside tests, and so would ship. */
    @get:Input
    abstract val shippedFixtures: SetProperty<String>

    @TaskAction
    fun check() {
        if (shippedFixtures.get().isNotEmpty()) {
            throw GradleException("`${module.get()}` ships the test fixtures of ${shippedFixtures.get()}. Fakes are for tests only.")
        }
        val forbidden = usedModules.get().sorted().filterNot { ModuleRules.isAllowed(module.get(), it) }
        if (forbidden.isNotEmpty()) {
            throw GradleException(
                forbidden.joinToString("\n") { "`${module.get()}` may not use `$it`" } +
                    "\nThe allowed modules are in docs/PLAN.md section 2.",
            )
        }
    }
}
