package com.stashista.core.model.shelf

import com.stashista.core.model.LinkKind
import org.junit.Test
import kotlin.test.assertEquals

class SmartInputTest {
    private fun show(d: Detected) = when (d) {
        is Detected.Link -> "${d.shelf} ${d.kind} ${d.url} | ${d.name}"
        is Detected.Item -> "${d.draft.kind} ${d.draft.title} | ${d.draft.detail}"
        is Detected.Unknown -> "? ${d.text}"
    }

    @Test
    fun detect() {
        listOf(
            "  " to emptyList(),
            "Anne-Marie <am@example.co.in>" to listOf("EMAIL Anne-Marie | am@example.co.in"),
            "रमेश काका +91 98765-43210" to listOf("PHONE रमेश काका | +91 98765-43210"),
            "Electrician: (022) 2612 3456" to listOf("PHONE Electrician | (022) 2612 3456"),
            "order 123456789012345678" to listOf("? order 123456789012345678"),
            "Aga Khan Palace, Nagar Road, Pune" to listOf("MAP Aga Khan Palace | Nagar Road, Pune"),
            "शनिवार पेठ पुणे" to listOf("MAP शनिवार पेठ पुणे | शनिवार पेठ पुणे"),
            "Dr.Smith file.txt javascript:alert(1)" to listOf("? Dr.Smith file.txt javascript:alert(1)"),
            "see https://youtu.be/dQw4w9WgXcQ?si=abc and www.flipkart.com/blue-cotton-kurta/p/itm12, https://google.com@example.org/x" to listOf(
                "VIDEOS LINK https://youtu.be/dQw4w9WgXcQ | ",
                "SHOPPING LINK https://www.flipkart.com/blue-cotton-kurta/p/itm12 | Blue cotton kurta",
                "OTHERS LINK https://example.org/x | Example",
            ),
            "https://www.google.com/maps/place/Shaniwar+Wada/@18.5,73.8" to
                listOf("OTHERS MAP https://www.google.com/maps/place/Shaniwar+Wada/@18.5,73.8 | Shaniwar Wada"),
        ).forEach { (text, expected) -> assertEquals(expected, SmartInput.detect(text).map(::show), text) }
        assertEquals(50, SmartInput.detect((1..60).joinToString(" ") { "example.com/$it" }).size)
    }

    @Test
    fun namesAndHints() {
        assertEquals("पनीर मसाला", SmartInput.nameFrom("https://example.com/recipes/पनीर-मसाला.html"))
        assertEquals(listOf("Kurta", "Party"), TagHints.forText(Shelf.SHOPPING, "Party kurtas"))
        assertEquals(listOf("Fashion"), TagHints.forText(Shelf.OTHERS, "Party kurtas and sneakers"))
    }
}
