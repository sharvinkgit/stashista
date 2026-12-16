package com.stashista.feature.browser

import com.stashista.core.model.FieldType
import com.stashista.core.model.PersonalField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The v1.2 Fill scoring, now in Kotlin (PARITY K11). Plain JVM: no page, no WebView. */
class FieldMatcherTest {

    private fun field(
        type: String = "text", name: String = "", label: String = "", ac: String = "", tag: String = "input",
        max: Int = 0, options: List<SelectOption> = emptyList(), placeholder: String = "",
    ) = PageField(0, tag, type, rawName = name, label = label, autocomplete = ac, maxLength = max, options = options, placeholder = placeholder)

    private fun matchOne(f: PageField, with: List<PersonalField> = details): FieldMatch? = FieldMatcher.match(listOf(f), with).singleOrNull()
    private fun typeFor(f: PageField, with: List<PersonalField> = details) = matchOne(f, with)?.detail?.type

    @Test fun autocompleteDecides_k11() {
        assertEquals(FieldType.FIRST_NAME, typeFor(field(ac = "given-name", name = "x1")))
        assertEquals(FieldType.LAST_NAME, typeFor(field(ac = "family-name", name = "x2")))
        assertEquals(FieldType.ZIP, typeFor(field(ac = "shipping postal-code", name = "zip")))
        assertEquals(FieldType.CITY, typeFor(field(ac = "address-level2", name = "email"))) // a known token beats the name
        assertNull(typeFor(field(ac = "username", name = "name"))) // known token for no detail: nothing
    }

    @Test fun inputTypeEmailAndTelScoreHigh_k11() {
        assertEquals(FieldType.EMAIL, typeFor(field(type = "email", name = "q")))
        assertEquals(FieldType.PHONE, typeFor(field(type = "tel", name = "q")))
        // An email field never takes another detail, even when its label says "Company".
        assertEquals(FieldType.EMAIL, typeFor(field(type = "email", label = "Company")))
    }

    @Test fun namesAndLabelsMatchSynonyms_k11() {
        assertEquals(FieldType.NAME, typeFor(field(label = "Your full name")))
        assertEquals(FieldType.PHONE, typeFor(field(name = "mobileNumber")))
        assertEquals(FieldType.ZIP, typeFor(field(label = "PIN code")))
        assertEquals(FieldType.COMPANY, typeFor(field(placeholder = "Organisation")))
        assertEquals(FieldType.COUNTRY, typeFor(field(name = "country")))
    }

    @Test fun shortWordsMatchOnlyAsWholeWords_k11() {
        assertEquals(FieldType.NAME, typeFor(field(name = "fullname"))) // holds "lname", but that is whole-word only
        assertNull(typeFor(field(name = "destination"))) // holds "nation"
    }

    @Test fun negativeWordsBlockAType_k11() {
        assertEquals(FieldType.FIRST_NAME, typeFor(field(label = "First name")))
        assertEquals(FieldType.LAST_NAME, typeFor(field(label = "Last name")))
        assertNull(typeFor(field(label = "Username")))
        assertFalse(typeFor(field(label = "Address line 2")) == FieldType.ADDRESS)
        assertNull(typeFor(field(label = "Country code"), details.filter { it.type == FieldType.COUNTRY }))
    }

    @Test fun theUsersOwnLabelMatchesFreeTextFields_k11() {
        assertEquals("ABCDE1234F", matchOne(field(label = "PAN number"))?.value)
        assertEquals("ABCDE1234F", matchOne(field(name = "pan_number_field"))?.value)
        assertNull(matchOne(field(label = "Number of guests")))
    }

    @Test fun belowFortyNothingIsFilled_k11() {
        assertNull(matchOne(field(label = "Favourite colour")))
        assertNull(matchOne(field()))
        assertEquals(40, FieldMatcher.MIN_SCORE)
    }

    @Test fun firstAndLastNameAreDerivedFromTheFullName_andTheOtherWayRound_k11() {
        val derived = FieldMatcher.withDerivedFields(listOf(PersonalField(1, "Name", "Asha Devi Rao", FieldType.NAME)))
        assertEquals("Asha", derived.first { it.type == FieldType.FIRST_NAME }.value)
        assertEquals("Devi Rao", derived.first { it.type == FieldType.LAST_NAME }.value)
        val joined = FieldMatcher.withDerivedFields(
            listOf(PersonalField(1, "First", "Asha", FieldType.FIRST_NAME), PersonalField(2, "Last", "Rao", FieldType.LAST_NAME)),
        )
        assertEquals("Asha Rao", joined.first { it.type == FieldType.NAME }.value)
        // The user's own fields win.
        val own = FieldMatcher.withDerivedFields(listOf(PersonalField(1, "Name", "Asha Rao", FieldType.NAME), PersonalField(2, "F", "Ash", FieldType.FIRST_NAME)))
        assertEquals(listOf("Ash"), own.filter { it.type == FieldType.FIRST_NAME }.map { it.value })
    }

    @Test fun valuesAreShapedForTheField_k11() {
        assertEquals("12 Lake Road, Flat 4", matchOne(field(label = "Street address"))?.value)
        assertEquals("12 Lake Road\nFlat 4", matchOne(field(tag = "textarea", type = "textarea", label = "Address"))?.value)
        assertEquals("9876543210", matchOne(field(type = "tel", max = 10))?.value) // last digits of the phone
        assertEquals("Benga", matchOne(field(label = "City", max = 5))?.value)
        assertEquals("560001", matchOne(field(type = "number", label = "Postal code"))?.value)
    }

    @Test fun selectsPickTheMatchingOption_k11() {
        val countries = listOf(SelectOption("Choose", ""), SelectOption("Indonesia", "ID"), SelectOption("India", "IN"))
        assertEquals("IN", matchOne(field(tag = "select", type = "select", name = "country", options = countries))?.value)
        val states = listOf(SelectOption("Karnataka", "KA"))
        assertNull(matchOne(field(tag = "select", type = "select", name = "country", options = states)))
    }

    @Test fun blankDetailsAreIgnored_andNoDetailsMeansNoMatch_k11() {
        assertTrue(FieldMatcher.match(listOf(field(type = "email")), listOf(PersonalField(1, "Email", "  ", FieldType.EMAIL))).isEmpty())
        assertTrue(FieldMatcher.match(listOf(field(type = "email")), emptyList()).isEmpty())
    }

    @Test fun skipTypesAreNeverMatched_k11() {
        listOf("hidden", "password", "checkbox", "radio", "file", "date", "search", "submit").forEach {
            assertNull(it, matchOne(field(type = it, name = "email")))
        }
    }

    @Test fun secretFieldsAreNotFillable_whateverTheirName_k11() {
        val doc = FieldScan("https://a.example", "https://a.example/", 1000.0, 1000.0, emptyList())
        listOf(
            field(name = "email", ac = "cc-number"), field(label = "Card number"), field(label = "CVV"), field(name = "otp"),
            field(name = "x", ac = "one-time-code"), field(label = "New password"),
        ).forEach { assertFalse(it.toString(), FieldRules.fillable(it, doc)) }
        // Name on card stays fillable, as in v1.2.
        assertTrue(FieldRules.fillable(field(ac = "cc-name", label = "Name on card"), doc))
        assertEquals(FieldType.NAME, typeFor(field(ac = "cc-name", label = "Name on card")))
    }
}
