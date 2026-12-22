import org.gradle.api.GradleException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class AiKeyFileTest {
    private val warnings = mutableListOf<String>()
    private fun read(vararg lines: String) = AiKeyFile(lines.joinToString("\r\n")) { warnings += it }.values

    // Built here so that no text in the repository looks like a key.
    private fun fake(letter: Char) = "gsk_" + letter.toString().repeat(30)

    @Test
    fun `every groq line counts, without empty, repeated and odd ones`() {
        val odd = "odd-" + "z".repeat(30)
        val values = read(
            "\uFEFFGROQ=${fake('a')}", "GROQ=", "# GROQ=${fake('x')}", "GROQ = \"${fake('b')}\"", "GROQ=$odd", "GROQ=${fake('a')}", "GROQ_2: ${fake('c')}",
            "GEMINI=made.up-value_1", "MISTRAL=ignored", odd,
        )
        assertEquals(listOf('a', 'b', 'c').joinToString(",") { fake(it) }, values["GROQ"])
        assertEquals("made.up-value_1", values["GEMINI"])
        assertEquals("", values["OPENROUTER"])
        assertFalse("MISTRAL" in values)
        assertEquals(listOf("AI keys file, line 5: not the shape of a Groq key, skipped"), warnings)
    }

    @Test
    fun `a value that could break out of the string stops the build without being shown`() {
        val e = assertThrows(GradleException::class.java) { read("GEMINI=bad\"+value") }
        assertFalse("bad" in e.message!!)
        assertEquals(setOf(""), read("").values.toSet())
    }
}
