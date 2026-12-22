import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.SetProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.w3c.dom.Element
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/** SECURITY_PLAN 6.3 and 11: what a release APK may hold. A new permission or way into the app has to be added here by hand. */
object ReleaseApk {
    private const val APP = "com.stashista.app"
    private const val ANDROID = "http://schemas.android.com/apk/res/android"

    private val permissions = setOf(
        "android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE",
        // WorkManager, for the save queue
        "android.permission.WAKE_LOCK", "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.FOREGROUND_SERVICE",
        "$APP.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION", // our own, for nobody else
    )

    /** Exported parts and the permission a caller needs. The last three belong to libraries. */
    private val waysIn = mapOf(
        "$APP.MainActivity" to "",
        "$APP.ShareCardActivity" to "",
        "androidx.work.impl.background.systemjob.SystemJobService" to "android.permission.BIND_JOB_SERVICE",
        "androidx.work.impl.diagnostics.DiagnosticsReceiver" to "android.permission.DUMP",
        "androidx.profileinstaller.ProfileInstallReceiver" to "android.permission.DUMP",
    )

    private val secrets = mapOf(
        "a Groq key" to Regex("gsk_[A-Za-z0-9]{20,}"),
        "an OpenRouter key" to Regex("sk-or-v1-[A-Za-z0-9]{20,}"),
        "a Google key" to Regex("""\bAIza[0-9A-Za-z_-]{30,}|\bAQ\.[0-9A-Za-z_-]{20,}"""),
        "a private key" to Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----"),
    )
    private val leftovers = listOf("GROQ_TEST_KEY", "ai-keys.properties", "keystore.properties", "BenchmarkSeed")
    private val testCode = listOf(
        "com.stashista.core.model.fake.", "androidx.compose.ui.test.", "androidx.test.", "org.junit.", "org.robolectric.", "mockwebserver3.", "app.cash.turbine.",
    )
    private val keyFile = Regex("""\.(jks|keystore|p12|pem|env)$""", RegexOption.IGNORE_CASE)

    fun manifestProblems(xml: File): List<String> = buildList {
        val root = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(xml).documentElement
        fun all(tag: String) = root.getElementsByTagName(tag).let { found -> (0 until found.length).map { found.item(it) as Element } }
        fun Element.of(name: String) = getAttributeNS(ANDROID, name)

        (all("uses-permission") + all("uses-permission-sdk-23")).map { it.of("name") }.filter { it !in permissions }.forEach { add("asks for $it") }
        if (root.getAttribute("package") != APP) add("has another application id")
        val app = all("application").single()
        listOf("debuggable", "testOnly").filter { app.of(it) == "true" }.forEach { add("is $it") }
        if (all("profileable").isNotEmpty()) add("is profileable")
        if (app.of("allowBackup") != "false") add("allows backup")
        listOf("dataExtractionRules", "fullBackupContent", "networkSecurityConfig").filter { app.of(it).isEmpty() }.forEach { add("has no $it") }
        listOf("activity", "activity-alias", "service", "receiver", "provider").flatMap(::all).filter { it.of("exported") == "true" }.forEach {
            val name = it.of("name")
            if (name !in waysIn) add("$name is open to other apps") else if (it.of("permission") != waysIn[name]) add("$name has another permission")
        }
    }

    /** Never says the secret itself. [known]: the AI keys this build was given; everybody knows that these can be read from the APK. */
    fun contentProblems(apk: File, known: Set<String>): List<String> = buildList {
        ZipFile(apk).use { zip ->
            for (entry in zip.entries()) {
                if (keyFile.containsMatchIn(entry.name)) add("holds ${entry.name}")
                val text = zip.getInputStream(entry).use { String(it.readBytes(), Charsets.ISO_8859_1) } // one character for each byte
                secrets.forEach { (what, shape) -> if (shape.findAll(text).any { it.value !in known }) add("holds $what in ${entry.name}") }
                leftovers.filter { it in text }.forEach { add("mentions $it in ${entry.name}") }
            }
        }
        // The certificate lies outside the entries. The debug key is on every developer's PC.
        if ("Android Debug" in String(apk.readBytes(), Charsets.ISO_8859_1)) add("is signed with the debug key")
    }

    /** [mapping] is R8's list of the classes it kept, with their real names. */
    fun codeProblems(mapping: File): List<String> = mapping.useLines { lines ->
        lines.filter { !it.startsWith(" ") && !it.startsWith("#") }.map { it.substringBefore(" -> ") }
            .filter { name -> testCode.any(name::startsWith) }.take(5).map { "holds test code: $it" }.toList()
    }
}

@DisableCachingByDefault(because = "quick, and its input can hold keys")
abstract class CheckReleaseApk : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkFolder: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mapping: RegularFileProperty

    @get:Internal
    abstract val knownSecrets: SetProperty<String>

    @TaskAction
    fun check() {
        val apks = apkFolder.get().asFile.listFiles { file -> file.extension == "apk" }.orEmpty()
        val found = ReleaseApk.manifestProblems(manifest.get().asFile) + ReleaseApk.codeProblems(mapping.get().asFile) +
            apks.flatMap { ReleaseApk.contentProblems(it, knownSecrets.get()) } + if (apks.isEmpty()) listOf("is missing") else emptyList()
        if (found.isNotEmpty()) throw GradleException(found.joinToString("\n", "The release APK is not fit to give away:\n") { "- it $it" })
    }
}
