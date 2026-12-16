package com.stashista.feature.browser

import com.stashista.core.model.FieldType
import com.stashista.core.model.PersonalField

/** The user's details. Every value is unusual enough to be searched for in scripts and logs. */
internal val details = listOf(
    PersonalField(1, "Full name", "Asha Rao", FieldType.NAME),
    PersonalField(2, "Email", "asha.rao@example.in", FieldType.EMAIL),
    PersonalField(3, "Phone", "+91 98765 43210", FieldType.PHONE),
    PersonalField(4, "Street address", "12 Lake Road\nFlat 4", FieldType.ADDRESS),
    PersonalField(5, "City", "Bengaluru", FieldType.CITY),
    PersonalField(6, "Postal code", "560001", FieldType.ZIP),
    PersonalField(7, "Country", "India", FieldType.COUNTRY),
    PersonalField(8, "Company", "Rao Foods", FieldType.COMPANY),
    PersonalField(9, "PAN number", "ABCDE1234F", FieldType.TEXT),
)

/** A field object as the scan script writes it; [over] replaces any default. */
internal fun f(i: Int, vararg over: Pair<String, Any>): String {
    val values = linkedMapOf<String, Any>(
        "i" to i, "tag" to "input", "type" to "text", "name" to "", "id" to "", "ph" to "", "aria" to "", "title" to "",
        "dn" to "", "fcn" to "", "label" to "", "ac" to "", "max" to 0, "x" to 16, "y" to 100.0 + i * 60, "w" to 300, "h" to 44,
        "op" to 1, "vis" to true, "dis" to false, "ro" to false, "val" to false, "fr" to false, "opt" to emptyList<List<String>>(),
    )
    over.forEach { (k, v) -> values[k] = v }
    return values.entries.joinToString(",", "{", "}") { (k, v) -> "${json(k)}:${json(v)}" }
}

internal fun scan(fields: List<String>, origin: String = "https://shop.example", href: String = "https://shop.example/checkout", dw: Int = 1080, dh: Int = 4000): String =
    """{"o":${json(origin)},"h":${json(href)},"dw":$dw,"dh":$dh,"f":${fields.joinToString(",", "[", "]")}}"""

internal fun json(v: Any?): String = when (v) {
    null -> "null"
    is String -> buildString {
        append('"')
        v.forEach { c ->
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c < ' ' -> append("\\u%04x".format(c.code))
                else -> append(c)
            }
        }
        append('"')
    }
    is List<*> -> v.joinToString(",", "[", "]") { json(it) }
    else -> v.toString()
}

/** A page that answers the scan and fill scripts however a test wants, and records every script it was given. */
internal class HostilePage(
    override var url: String? = "https://shop.example/checkout",
    var scanAnswer: String? = null,
    var fillAnswer: String? = "1",
) : FillPage {
    override var generation = 7L
    val scripts = mutableListOf<String>()

    /** Runs before the answer is returned: a page that moves on while a script runs. */
    var whileRunning: (String) -> Unit = {}

    override suspend fun run(script: String): String? {
        scripts += script
        whileRunning(script)
        return if (script == FillScripts.SCAN) scanAnswer else fillAnswer
    }
}

/** The usual checkout form: name, email, phone, address, city, postal code. */
internal val checkout = listOf(
    f(0, "name" to "fullName", "label" to "Full name", "ac" to "name"),
    f(1, "type" to "email", "name" to "email", "label" to "Email"),
    f(2, "type" to "tel", "name" to "phone", "label" to "Mobile number"),
    f(3, "tag" to "textarea", "type" to "textarea", "name" to "address", "label" to "Address"),
    f(4, "name" to "city", "label" to "City"),
    f(5, "name" to "pincode", "label" to "PIN code", "max" to 6),
)
