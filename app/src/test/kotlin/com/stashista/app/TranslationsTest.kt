package com.stashista.app

import com.stashista.core.ai.AiService
import com.stashista.core.ui.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** T6-15: every language has the same texts with the same placeholders. A module without a language folder is skipped. */
class TranslationsTest {
    private val root = File("..")
    private val others = AppLanguage.TAGS - "en"

    /** Name to kind and placeholders, of the texts that are to be translated. A plural counts as all its forms together. */
    private fun texts(folder: File): Map<String, String> = folder.listFiles { f -> f.name.startsWith("strings") }.orEmpty().flatMap { file ->
        val children = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.childNodes
        (0 until children.length).mapNotNull { children.item(it) as? Element }.filter { it.getAttribute("translatable") != "false" }.map { e ->
            val found = PLACEHOLDER.findAll(e.textContent).map { it.value }.toList()
            val holes = if (e.tagName == "plurals") found.toSortedSet().toList() else found.sorted()
            e.getAttribute("name") to "${e.tagName} $holes"
        }
    }.toMap()

    @Test fun everyLanguageHasTheSameTextsAndPlaceholders() {
        val modules = listOf(File(root, "app")) + listOf("core", "feature").flatMap { File(root, it).listFiles().orEmpty().toList() }
        val problems = mutableListOf<String>()
        var checked = 0
        for (module in modules) {
            val english = texts(File(module, "src/main/res/values"))
            for (tag in others) {
                val folder = File(module, "src/main/res/values-$tag")
                if (!folder.isDirectory) continue
                checked++
                val there = texts(folder)
                (english.keys + there.keys).filter { english[it] != there[it] }
                    .forEach { problems += "${module.name} values-$tag $it: ${english[it]} / ${there[it]}" }
            }
        }
        assertTrue("no translations found from ${root.absolutePath}", checked > 0)
        assertEquals(emptyList<String>(), problems)
    }

    @Test fun thePhonesLanguagePageOffersTheSameLanguages() {
        val listed = Regex("android:name=\"(\\w+)\"").findAll(File("src/main/res/xml/locales_config.xml").readText()).map { it.groupValues[1] }
        assertEquals(AppLanguage.TAGS, listed.toList())
    }

    /** A new company with a consent line needs a translation in `consentNoteRes`. */
    @Test fun everyConsentLineIsTranslated() =
        assertEquals(listOf("gemini"), AiService.entries.filter { it.consentNote != null }.map { it.id })

    private companion object {
        val PLACEHOLDER = Regex("%(\\d+\\\$)?[sd]|\\\\n")
    }
}
