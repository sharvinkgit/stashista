import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** SECURITY_PLAN 6.3 and 8: no logging around SafeLog, no JavaScript bridge. */
class NoUnsafeLogOrBridgeCheckTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val sinks = setOf(UnsafeCalls.ANDROID_LOG_SINK)
    private val main = "x/feature/home/src/main/kotlin/A.kt"

    private fun found(path: String, code: String) = UnsafeCalls.problems(path, code, sinks)

    @Test
    fun `logging outside SafeLog is found`() {
        listOf(
            "import android.util.Log", "android.util.Log.d(\"t\", url)", "import android.util.*", "println(url)",
            "print(key)", "System.out.println(x)", "System.err.write(1)", "e.printStackTrace()", "  it.printStackTrace(System.err)",
        ).forEach { assertTrue(it, found(main, it).isNotEmpty()) }
        assertEquals(listOf("$main:2: uses println (use SafeLog)"), found(main, "val a = 1\nprintln(a)"))
    }

    @Test
    fun `tests, comments and the Android sink may mention logging`() {
        assertEquals(emptyList<String>(), found("x/core/model/src/test/kotlin/T.kt", "println(x)"))
        assertEquals(emptyList<String>(), found("x/app/src/androidTest/kotlin/T.kt", "e.printStackTrace()"))
        assertEquals(emptyList<String>(), found("x/core/model/src/testFixtures/kotlin/F.kt", "println(x)"))
        assertEquals(emptyList<String>(), found("x/${UnsafeCalls.ANDROID_LOG_SINK}", "android.util.Log.w(tag, message)"))
        assertEquals(emptyList<String>(), found(main, "// never println(url)\n * bans android.util.Log\n/* printStackTrace */"))
        assertEquals(emptyList<String>(), found(main, "val printer = blueprint(x)\nfun reprint() = Unit\nval logLine = \"Log\""))
        assertEquals(1, found("x/feature/home/src/main/kotlin/AndroidLogSink.kt", "android.util.Log.w(t, m)").size) // only the :app file
    }

    @Test
    fun `a JavaScript bridge is found everywhere, also in tests`() {
        assertEquals(1, found(main, "webView.addJavascriptInterface(bridge, \"app\")").size)
        assertEquals(1, found("x/feature/browser/src/test/kotlin/T.kt", "view.addJavascriptInterface(o, \"n\")").size)
        assertEquals(1, found("x/${UnsafeCalls.ANDROID_LOG_SINK}", "addJavascriptInterface").size)
        assertEquals(1, found(main, "WebViewCompat.addWebMessageListener(view, \"app\", all, l)").size)
        assertEquals(0, found("x/${UnsafeCalls.FILL_WORLD}", "WebViewCompat.addWebMessageListener(view, \"app\", all, world, l)").size)
    }

    @Test
    fun `check fails the build on unsafe calls`() {
        write("feature/home/src/main/kotlin/Bad.kt", "// println is fine here\nfun a(e: Exception) {\n    e.printStackTrace()\n}\n")
        write("feature/home/src/main/java/Bad.java", "class Bad { void a() { android.util.Log.d(\"t\", \"m\"); } }\n")
        write("feature/home/src/test/kotlin/BridgeTest.kt", "fun b(w: Any) = w.addJavascriptInterface(Any(), \"x\")\n")

        val result = runner().buildAndFail()

        assertEquals(TaskOutcome.FAILED, result.task(":feature:home:checkUnsafeCalls")?.outcome)
        assertTrue(result.output, result.output.contains("Bad.kt:3: uses printStackTrace"))
        assertTrue(result.output, result.output.contains("Bad.java:1: uses android.util.Log"))
        assertTrue(result.output, result.output.contains("BridgeTest.kt:1: uses addJavascriptInterface"))
        assertTrue(result.output, !result.output.contains("Bad.kt:1:"))
    }

    @Test
    fun `check passes on clean code, tests and the Android sink`() {
        write("feature/home/src/main/kotlin/Good.kt", "fun a() = SafeLog.w(\"Tag\", \"fixed text\")\n")
        write("feature/home/src/test/kotlin/GoodTest.kt", "fun t() = println(\"test output\")\n")
        write(UnsafeCalls.ANDROID_LOG_SINK, "fun w(t: String, m: String) = android.util.Log.w(t, m)\n")

        val result = runner().build()

        assertEquals(TaskOutcome.SUCCESS, result.task(":feature:home:checkUnsafeCalls")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":app:checkUnsafeCalls")?.outcome)
    }

    private fun write(path: String, text: String) = folder.root.resolve(path).apply { parentFile.mkdirs() }.writeText(text)

    /** A small real build: `check` must run the new task in every module. */
    private fun runner(): GradleRunner {
        write("settings.gradle.kts", """include(":app", ":feature:home")""")
        write("build.gradle.kts", """plugins { id("stashista.module-rules") }""")
        write("app/build.gradle.kts", "plugins { base }")
        write("feature/home/build.gradle.kts", "plugins { base }")
        return GradleRunner.create()
            .withProjectDir(folder.root)
            .withPluginClasspath()
            .withArguments("check", "--continue", "--configuration-cache")
    }
}
