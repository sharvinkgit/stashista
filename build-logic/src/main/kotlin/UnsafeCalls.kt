import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File

/**
 * SECURITY_PLAN 6.3 and 8. Logging goes through `SafeLog` only: `android.util.Log`, `println`, `print`, `System.out`,
 * `System.err` and `printStackTrace` are banned outside tests and the one Android sink. `addJavascriptInterface` is
 * banned everywhere: the browser has no JavaScript bridge. `addWebMessageListener` is one too, except in the one file that keeps it
 * in a JavaScript world pages cannot reach. Comment lines are skipped.
 */
object UnsafeCalls {
    /** The only file allowed to call `android.util.Log`, wired in `:app`. */
    const val ANDROID_LOG_SINK = "app/src/main/kotlin/com/stashista/app/AndroidLogSink.kt"

    /** The only file allowed to call `addWebMessageListener`. */
    const val FILL_WORLD = "feature/browser/src/main/kotlin/com/stashista/feature/browser/WebViewFillPage.kt"

    private val logging = listOf(
        Regex("""\bandroid\.util\.(Log\b|\*)""") to "android.util.Log",
        Regex("""\bprintln\s*\(""") to "println",
        Regex("""\bprint\s*\(""") to "print",
        Regex("""\bSystem\s*\.\s*(out|err)\b""") to "System.out/err",
        Regex("""\bprintStackTrace\b""") to "printStackTrace",
    )
    private val bridge = Regex("""\baddJavascriptInterface\b""")
    private val listener = Regex("""\baddWebMessageListener\b""")
    private val testSource = Regex("""/src/(test|androidTest)[^/]*/""")

    /** "path:line: uses X" for each banned call in [text]. [path] uses `/`. */
    fun problems(path: String, text: String, logSinks: Set<String>): List<String> {
        val loggingAllowed = testSource.containsMatchIn(path) || logSinks.any { path.endsWith("/$it") || path == it }
        return text.lines().flatMapIndexed { index, line ->
            val code = line.trim()
            if (code.startsWith("//") || code.startsWith("*") || code.startsWith("/*")) return@flatMapIndexed emptyList()
            val found = buildList {
                if (bridge.containsMatchIn(line)) add("addJavascriptInterface (no JavaScript bridge, SECURITY_PLAN 8)")
                if (listener.containsMatchIn(line) && !path.endsWith(FILL_WORLD)) add("addWebMessageListener (no JavaScript bridge, SECURITY_PLAN 8)")
                if (!loggingAllowed) logging.filter { it.first.containsMatchIn(line) }.forEach { add("${it.second} (use SafeLog)") }
            }
            found.map { "$path:${index + 1}: uses $it" }
        }
    }
}

abstract class CheckUnsafeCalls : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Input
    abstract val logSinks: SetProperty<String>

    @TaskAction
    fun check() {
        val found = sources.files.sorted().flatMap { file: File ->
            UnsafeCalls.problems(file.invariantSeparatorsPath, file.readText(), logSinks.get())
        }
        if (found.isNotEmpty()) throw GradleException(found.joinToString("\n"))
    }
}
