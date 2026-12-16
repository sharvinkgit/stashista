package com.stashista.feature.browser

import com.stashista.core.model.FieldType
import com.stashista.core.model.PersonalField
import java.util.Locale

/** One proposed fill: the page [field] gets [value], taken from the user's [detail]. */
internal data class FieldMatch(val field: PageField, val detail: PersonalField, val value: String)

/**
 * Decides which personal detail goes into which page field (PARITY K11). A port of the scoring in v1.2's
 * `FormFiller.kt` script, moved to Kotlin so the page never sees the details while they are matched
 * (SECURITY_PLAN 8 step 3). Scores: a known autocomplete token 100, `type=email` or `tel` 95, a synonym 40 plus its
 * length, the user's own label 60 to 90. A field needs at least [MIN_SCORE]. The caller passes only fields that
 * [FieldRules.fillable] accepted.
 */
internal object FieldMatcher {
    const val MIN_SCORE = 40

    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val CAMEL = Regex("""([a-z])([A-Z])""")
    private val SPACES = Regex("""\s+""")
    private val LINE_BREAKS = Regex("""\s*[\r\n]+\s*""")
    private val NOT_NUMBER = Regex("""[^0-9.\-]""")
    private val NOT_DIGIT = Regex("""[^0-9]""")

    fun norm(s: String?): String {
        if (s.isNullOrEmpty()) return ""
        return CAMEL.replace(s, "$1 $2").lowercase(Locale.ROOT).replace(NON_WORD, " ").replace(SPACES, " ").trim()
    }

    private fun compactOf(s: String) = s.replace(" ", "")

    private val SYN = mapOf(
        FieldType.NAME to listOf(
            "full name", "fullname", "your name", "name", "customer name", "contact name", "recipient name",
            "recipient", "display name", "cardholder name", "name on card", "contact person", "addressee",
        ),
        FieldType.FIRST_NAME to listOf("first name", "firstname", "given name", "givenname", "fname", "forename", "first nm"),
        FieldType.LAST_NAME to listOf("last name", "lastname", "family name", "familyname", "surname", "lname", "last nm"),
        FieldType.EMAIL to listOf("email", "e mail", "mail", "email address", "emailaddress", "mail address"),
        FieldType.PHONE to listOf(
            "phone", "telephone", "tel", "mobile", "cell", "cellphone", "contact number", "phone number",
            "mobile number", "mobileno", "phoneno", "phone no", "mobile no", "contact no", "whatsapp",
        ),
        FieldType.ADDRESS to listOf(
            "street address", "address", "street", "address1", "address 1", "address line 1", "addr",
            "addr1", "address line", "line1", "line 1", "house", "flat", "building", "street line 1",
        ),
        FieldType.CITY to listOf("city", "town", "locality", "district", "suburb", "municipality", "village"),
        FieldType.STATE to listOf("state", "region", "province", "county", "prefecture", "territory"),
        FieldType.ZIP to listOf(
            "zip", "zipcode", "zip code", "postal", "postal code", "postcode", "post code", "pincode", "pin code", "pin",
        ),
        FieldType.COUNTRY to listOf("country", "nation", "country name"),
        FieldType.COMPANY to listOf(
            "company", "company name", "organization", "organisation", "business", "business name", "employer", "firm", "org",
        ),
    )
    private val NEG = mapOf(
        FieldType.NAME to listOf(
            "first", "last", "given", "family", "surname", "middle", "fname", "lname", "user", "username",
            "login", "company", "business", "organization", "organisation", "org", "file", "product",
            "coupon", "promo", "nick", "nickname", "domain", "street", "city", "country", "state", "town",
            "account", "bank", "event", "team", "project", "school", "group", "pet", "search", "email",
            "mail", "phone", "mobile", "address",
        ),
        FieldType.FIRST_NAME to listOf("last", "family", "surname", "lname"),
        FieldType.LAST_NAME to listOf("first", "given", "fname"),
        FieldType.EMAIL to emptyList(),
        FieldType.PHONE to listOf("country code", "dial code", "ext", "extension", "otp", "verification"),
        FieldType.ADDRESS to listOf(
            "email", "mail", "ip", "web", "url", "website", "line2", "line 2", "address2", "address 2",
            "apt", "apartment", "suite", "unit", "city", "state", "zip", "postal", "postcode", "pincode",
            "country", "town", "region", "province",
        ),
        FieldType.CITY to listOf("country", "state"),
        FieldType.STATE to listOf("country", "city"),
        FieldType.ZIP to listOf("country", "city"),
        FieldType.COUNTRY to listOf("code", "dial", "phone", "tel", "calling"),
        FieldType.COMPANY to listOf("email", "phone", "address", "website", "size", "type"),
    )
    private val AUTO = mapOf(
        FieldType.NAME to listOf("name", "cc-name"),
        FieldType.FIRST_NAME to listOf("given-name"),
        FieldType.LAST_NAME to listOf("family-name"),
        FieldType.EMAIL to listOf("email"),
        FieldType.PHONE to listOf("tel", "tel-national", "tel-local"),
        FieldType.ADDRESS to listOf("street-address", "address-line1"),
        FieldType.CITY to listOf("address-level2"),
        FieldType.STATE to listOf("address-level1"),
        FieldType.ZIP to listOf("postal-code"),
        FieldType.COUNTRY to listOf("country", "country-name"),
        FieldType.COMPANY to listOf("organization"),
    )
    private val KNOWN_AC: Set<String> = AUTO.values.flatten().toSet() + setOf(
        "address-line2", "address-line3", "additional-name", "username", "nickname",
        "tel-country-code", "tel-area-code", "tel-extension", "bday", "sex", "url", "honorific-prefix",
        "honorific-suffix", "organization-title", "address-level3", "address-level4",
    )
    private val STOP = setOf("your", "the", "enter", "please", "and", "for", "with", "here", "type", "optional", "required")

    /** Short words that hide inside others ("fullname" holds "lname", "destination" holds "nation"): whole words only. */
    private val WORD_ONLY = setOf("lname", "fname", "house", "nation", "state", "first", "given")

    private data class Kw(val w: String, val c: String)

    private fun prep(list: List<String>) = list.map { k -> norm(k).let { n -> Kw(n, if (n in WORD_ONLY) "" else compactOf(n)) } }
    private val SYN_N = SYN.mapValues { prep(it.value) }
    private val NEG_N = NEG.mapValues { prep(it.value) }

    private data class Info(val hint: String, val compact: String, val ac: List<String>, val acKnown: Boolean, val inputType: String)

    private class Detail(val field: PersonalField) {
        val nlabel = norm(field.label)
        val tokens = if (nlabel.isEmpty()) emptyList() else nlabel.split(' ').filter { it.length >= 3 && it !in STOP }
    }

    fun match(fields: List<PageField>, details: List<PersonalField>): List<FieldMatch> {
        val usable = withDerivedFields(details.filter { it.value.isNotBlank() }).map(::Detail)
        if (usable.isEmpty()) return emptyList()
        return fields.mapNotNull { field ->
            val info = describe(field) ?: return@mapNotNull null
            var best: Detail? = null
            var bestScore = 0
            for (d in usable) {
                val s = score(d, info)
                if (s > bestScore) {
                    bestScore = s
                    best = d
                }
            }
            val chosen = best ?: return@mapNotNull null
            if (bestScore < MIN_SCORE) return@mapNotNull null
            val value = if (field.tag == "select") pickOption(field.options, chosen.field.value) else prepareValue(field, chosen.field, info)
            value?.takeIf { it.isNotEmpty() }?.let { FieldMatch(field, chosen.field, it) }
        }
    }

    private fun has(info: Info, kw: Kw): Boolean {
        if (kw.w.isEmpty()) return false
        if (" ${info.hint} ".contains(" ${kw.w} ")) return true
        return kw.c.length >= 5 && info.compact.contains(kw.c)
    }

    private fun negated(type: FieldType, info: Info) = NEG_N[type].orEmpty().any { has(info, it) }

    private fun labelScore(d: Detail, info: Info): Int {
        if (d.nlabel.length < 2) return 0
        if (has(info, Kw(d.nlabel, compactOf(d.nlabel)))) return 70 + minOf(d.nlabel.length, 20)
        if (d.tokens.isEmpty()) return 0
        val hit = d.tokens.count { t -> " ${info.hint} ".contains(" $t ") || (t.length >= 5 && info.compact.contains(t)) }
        if (hit == d.tokens.size) return 60 + hit
        if (d.tokens.size >= 2 && hit.toDouble() / d.tokens.size >= 0.6) return 45
        return 0
    }

    private fun typeScore(type: FieldType, info: Info): Int {
        if (AUTO[type].orEmpty().any { it in info.ac }) return 100
        if (type == FieldType.EMAIL && info.inputType == "email") return 95
        if (type == FieldType.PHONE && info.inputType == "tel") return 95
        return SYN_N[type].orEmpty().filter { has(info, it) }.maxOfOrNull { 40 + it.w.length } ?: 0
    }

    private fun score(d: Detail, info: Info): Int {
        val type = d.field.type
        if (type == FieldType.TEXT) return labelScore(d, info)
        // A known autocomplete token for another type decides.
        if (info.acKnown) return if (AUTO[type].orEmpty().any { it in info.ac }) 100 else 0
        if (type == FieldType.EMAIL && info.inputType == "tel") return 0
        if (type == FieldType.PHONE && info.inputType == "email") return 0
        if (info.inputType == "email" && type != FieldType.EMAIL) return 0
        if (negated(type, info)) return 0
        return maxOf(typeScore(type, info), labelScore(d, info))
    }

    private fun describe(f: PageField): Info? {
        val type = f.type.ifEmpty { if (f.tag == "input") "text" else f.tag }
        if (f.tag == "input" && type in FieldRules.SKIP_TYPES) return null
        val ac = f.autocomplete.split(SPACES).filter { it.isNotEmpty() }
        val acKnown = ac.any { it in KNOWN_AC }
        val raw = listOf(f.name, f.id, f.placeholder, f.ariaLabel, f.title, f.dataName, f.formControlName, f.label)
            .filter { it.isNotEmpty() }.joinToString(" ")
        val hint = norm(raw)
        if (hint.isEmpty() && !acKnown && type != "email" && type != "tel") return null
        return Info(hint, compactOf(hint), ac, acKnown, type)
    }

    private fun prepareValue(field: PageField, detail: PersonalField, info: Info): String {
        var v = detail.value
        if (field.tag != "textarea") v = v.replace(LINE_BREAKS, ", ")
        if (info.inputType == "number") v = v.replace(NOT_NUMBER, "")
        val max = field.maxLength
        if (max > 0 && v.length > max) {
            v = if (detail.type == FieldType.PHONE) v.replace(NOT_DIGIT, "").let { if (it.length > max) it.takeLast(max) else it } else v.take(max)
        }
        return v
    }

    /** The option whose text or value equals the detail, else the first that starts with it, else one that holds it. */
    private fun pickOption(options: List<SelectOption>, value: String): String? {
        val v = norm(value)
        if (v.isEmpty()) return null
        var starts: SelectOption? = null
        var contains: SelectOption? = null
        for (o in options) {
            val t = norm(o.text)
            if (t == v || norm(o.value) == v) return o.value
            if (starts == null && v.length >= 2 && t.startsWith(v)) starts = o
            if (contains == null && v.length >= 3 && t.contains(v)) contains = o
        }
        return (starts ?: contains)?.value
    }

    /** First and last name from a full name, or the full name from both. The user's own fields come first and win ties. */
    fun withDerivedFields(fields: List<PersonalField>): List<PersonalField> {
        val types = fields.map { it.type }.toSet()
        val derived = mutableListOf<PersonalField>()
        val fullName = fields.firstOrNull { it.type == FieldType.NAME }?.value?.trim()
        if (!fullName.isNullOrBlank()) {
            val parts = fullName.split(SPACES).filter { it.isNotBlank() }
            if (FieldType.FIRST_NAME !in types && parts.isNotEmpty()) {
                derived += PersonalField(label = FieldType.FIRST_NAME.label, value = parts.first(), type = FieldType.FIRST_NAME)
            }
            if (FieldType.LAST_NAME !in types && parts.size >= 2) {
                derived += PersonalField(label = FieldType.LAST_NAME.label, value = parts.drop(1).joinToString(" "), type = FieldType.LAST_NAME)
            }
        } else {
            val first = fields.firstOrNull { it.type == FieldType.FIRST_NAME }?.value?.trim().orEmpty()
            val last = fields.firstOrNull { it.type == FieldType.LAST_NAME }?.value?.trim().orEmpty()
            val combined = listOf(first, last).filter { it.isNotEmpty() }.joinToString(" ")
            if (combined.isNotEmpty()) derived += PersonalField(label = FieldType.NAME.label, value = combined, type = FieldType.NAME)
        }
        return fields + derived
    }
}
