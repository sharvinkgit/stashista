import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModuleRulesTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `core modules use only the model`() {
        val others = listOf("security", "data", "domain", "ai", "share", "designsystem").map { ":core:$it" }
        for (from in others) {
            assertTrue(ModuleRules.isAllowed(from, ":core:model"))
            for (to in others - from + ":core:ui" + ":feature:home" + ":app") {
                assertFalse("$from -> $to", ModuleRules.isAllowed(from, to))
            }
            assertFalse(ModuleRules.isAllowed(":core:model", from))
        }
    }

    @Test
    fun `benchmark module may use only the app`() {
        assertTrue(ModuleRules.isAllowed(":benchmark", ":app"))
        assertFalse(ModuleRules.isAllowed(":benchmark", ":core:data"))
    }

    @Test
    fun `ui may also use the design system`() {
        assertTrue(ModuleRules.isAllowed(":core:ui", ":core:model"))
        assertTrue(ModuleRules.isAllowed(":core:ui", ":core:designsystem"))
        assertFalse(ModuleRules.isAllowed(":core:ui", ":core:data"))
    }

    @Test
    fun `features use model, design system and ui only`() {
        for (to in listOf(":core:model", ":core:designsystem", ":core:ui")) {
            assertTrue(ModuleRules.isAllowed(":feature:home", to))
        }
        for (to in listOf("data", "domain", "ai", "share", "security").map { ":core:$it" } + ":feature:folders" + ":app") {
            assertFalse(to, ModuleRules.isAllowed(":feature:home", to))
        }
    }

    @Test
    fun `an unknown module may use nothing`() {
        assertFalse(ModuleRules.isAllowed(":core:new", ":core:model"))
    }

    @Test
    fun `build fails when a feature uses another feature`() {
        val result = sample("implementation(project(\":feature:folders\"))").buildAndFail()

        assertTrue(result.output, result.output.contains("`:feature:home` may not use `:feature:folders`"))
        assertEquals(TaskOutcome.FAILED, result.task(":feature:home:checkModuleRules")?.outcome)
    }

    @Test
    fun `build fails when only a test uses a forbidden module`() {
        val result = sample("testImplementation(project(\":feature:folders\"))").buildAndFail()

        assertTrue(result.output, result.output.contains("`:feature:home` may not use `:feature:folders`"))
    }

    @Test
    fun `build fails when fakes would ship, and not when a test uses them`() {
        val fakes = "(testFixtures(project(\":core:model\")))"
        val result = sample("implementation$fakes").buildAndFail()

        assertTrue(result.output, result.output.contains("`:feature:home` ships the test fixtures"))
        assertEquals(TaskOutcome.SUCCESS, sample("testImplementation$fakes").build().task(":feature:home:checkModuleRules")?.outcome)
    }

    @Test
    fun `build passes when a feature uses the model`() {
        val result = sample("implementation(project(\":core:model\"))").build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":feature:home:checkModuleRules")?.outcome)
    }

    /** A small real build that runs `check` in `:feature:home` with the given dependency line. */
    private fun sample(dependency: String): GradleRunner {
        fun write(path: String, text: String) =
            folder.root.resolve(path).apply { parentFile.mkdirs() }.writeText(text)

        write("settings.gradle.kts", """include(":core:model", ":feature:home", ":feature:folders")""")
        write("build.gradle.kts", """plugins { id("stashista.module-rules") }""")
        write("core/model/build.gradle.kts", "plugins { `java-library`; `java-test-fixtures` }")
        write("feature/folders/build.gradle.kts", "plugins { `java-library` }")
        write("feature/home/build.gradle.kts", "plugins { `java-library` }\ndependencies { $dependency }")
        return GradleRunner.create()
            .withProjectDir(folder.root)
            .withPluginClasspath()
            .withArguments(":feature:home:check", "--configuration-cache")
    }
}
