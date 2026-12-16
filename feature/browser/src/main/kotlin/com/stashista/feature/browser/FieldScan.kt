package com.stashista.feature.browser

import android.util.JsonReader
import android.util.JsonToken
import com.stashista.core.model.TextSafety
import java.io.IOException
import java.io.StringReader
import java.util.Locale

/** One `<option>` of a page's `<select>`: what it shows and the value it sends. */
internal data class SelectOption(val text: String, val value: String)

/**
 * One form field as the first Fill script measured it (SECURITY_PLAN 8 step 2). Everything here comes from the page and is
 * untrusted. Text is already cut to [FieldScanReader.MAX_TEXT] characters. [rawName], [rawId], [tag] and [type] are kept
 * as the page wrote them (cut only), because the second script compares them byte for byte; the other text is cleaned
 * with [TextSafety] and is what matching and the preview use.
 */
internal data class PageField(
    val index: Int,
    val tag: String,
    val type: String,
    val rawName: String = "",
    val rawId: String = "",
    val placeholder: String = "",
    val ariaLabel: String = "",
    val title: String = "",
    val dataName: String = "",
    val formControlName: String = "",
    val label: String = "",
    val autocomplete: String = "",
    val maxLength: Int = 0,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val width: Double = 200.0,
    val height: Double = 40.0,
    val opacity: Double = 1.0,
    val shown: Boolean = true,
    val disabled: Boolean = false,
    val readOnly: Boolean = false,
    val hasValue: Boolean = false,
    val inFrame: Boolean = false,
    val options: List<SelectOption> = emptyList(),
) {
    /** What the second script checks before it touches the element: same tag, type, name and id. */
    val signature: String get() = "$tag|$type|$rawName|$rawId"
    val name: String get() = TextSafety.clean(rawName, FieldScanReader.MAX_TEXT)
    val id: String get() = TextSafety.clean(rawId, FieldScanReader.MAX_TEXT)
}

/** The page's answer to the first script: where it says it is, its size, and its fields. */
internal data class FieldScan(
    val origin: String,
    val href: String,
    val docWidth: Double,
    val docHeight: Double,
    val fields: List<PageField>,
)

internal sealed interface ScanRead {
    data class Ok(val scan: FieldScan) : ScanRead
    /** More text than any honest answer can have. Nothing was parsed. */
    data object TooLarge : ScanRead
    /** Not the shape we asked for: not JSON, a wrong type, repeated keys, data after the end, `null`. */
    data object Broken : ScanRead
}

/**
 * Reads the first script's answer. The page can replace any of its own functions, so the answer may be anything
 * (SECURITY_PLAN 8 step 3). Limits are applied while reading: the length first, then at most [MAX_FIELDS] fields with
 * [MAX_OPTIONS] options each, every text cut to [MAX_TEXT]. It is only ever parsed as JSON data, never run.
 */
internal object FieldScanReader {
    const val MAX_CHARS = 200_000
    const val MAX_FIELDS = 100
    const val MAX_TEXT = 200
    const val MAX_OPTIONS = 50
    private const val MAX_INDEX = 100_000

    fun read(raw: String?): ScanRead {
        if (raw == null) return ScanRead.Broken
        if (raw.length > MAX_CHARS) return ScanRead.TooLarge
        return try {
            JsonReader(StringReader(raw)).use { reader ->
                reader.isLenient = false
                val scan = readScan(reader)
                if (reader.peek() != JsonToken.END_DOCUMENT) ScanRead.Broken else ScanRead.Ok(scan)
            }
        } catch (e: IOException) {
            ScanRead.Broken
        } catch (e: IllegalStateException) {
            ScanRead.Broken
        } catch (e: NumberFormatException) {
            ScanRead.Broken
        } catch (e: IllegalArgumentException) {
            ScanRead.Broken
        }
    }

    private fun readScan(reader: JsonReader): FieldScan {
        var origin = ""
        var href = ""
        var width = 0.0
        var height = 0.0
        var fields = emptyList<PageField>()
        val seen = HashSet<String>()
        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName()
            require(seen.add(key))
            when (key) {
                "o" -> origin = reader.nextString().take(MAX_LONG_TEXT)
                "h" -> href = reader.nextString().take(MAX_LONG_TEXT)
                "dw" -> width = number(reader)
                "dh" -> height = number(reader)
                "f" -> fields = readFields(reader)
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return FieldScan(origin, href, width, height, fields)
    }

    /** The address can be longer than other text; the second script compares it whole, so it is not cut short. */
    private const val MAX_LONG_TEXT = 4_096

    private fun readFields(reader: JsonReader): List<PageField> {
        val out = ArrayList<PageField>()
        val indexes = HashSet<Int>()
        reader.beginArray()
        while (reader.hasNext()) {
            if (out.size >= MAX_FIELDS) {
                reader.skipValue()
                continue
            }
            val field = readField(reader)
            if (indexes.add(field.index)) out += field
        }
        reader.endArray()
        return out
    }

    private fun readField(reader: JsonReader): PageField {
        var f = PageField(index = -1, tag = "", type = "")
        val seen = HashSet<String>()
        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName()
            require(seen.add(key))
            f = when (key) {
                "i" -> f.copy(index = reader.nextInt().also { require(it in 0..MAX_INDEX) })
                "tag" -> f.copy(tag = raw(reader).lowercase(Locale.ROOT))
                "type" -> f.copy(type = raw(reader).lowercase(Locale.ROOT))
                "name" -> f.copy(rawName = raw(reader))
                "id" -> f.copy(rawId = raw(reader))
                "ph" -> f.copy(placeholder = text(reader))
                "aria" -> f.copy(ariaLabel = text(reader))
                "title" -> f.copy(title = text(reader))
                "dn" -> f.copy(dataName = text(reader))
                "fcn" -> f.copy(formControlName = text(reader))
                "label" -> f.copy(label = text(reader))
                "ac" -> f.copy(autocomplete = text(reader).lowercase(Locale.ROOT))
                "max" -> f.copy(maxLength = number(reader).coerceIn(0.0, 1_000_000.0).toInt())
                "x" -> f.copy(x = number(reader))
                "y" -> f.copy(y = number(reader))
                "w" -> f.copy(width = number(reader))
                "h" -> f.copy(height = number(reader))
                "op" -> f.copy(opacity = number(reader))
                "vis" -> f.copy(shown = reader.nextBoolean())
                "dis" -> f.copy(disabled = reader.nextBoolean())
                "ro" -> f.copy(readOnly = reader.nextBoolean())
                "val" -> f.copy(hasValue = reader.nextBoolean())
                "fr" -> f.copy(inFrame = reader.nextBoolean())
                "opt" -> f.copy(options = readOptions(reader))
                else -> f.also { reader.skipValue() }
            }
        }
        reader.endObject()
        require(f.index >= 0 && f.tag.isNotEmpty())
        return f
    }

    private fun readOptions(reader: JsonReader): List<SelectOption> {
        val out = ArrayList<SelectOption>()
        reader.beginArray()
        while (reader.hasNext()) {
            if (out.size >= MAX_OPTIONS) {
                reader.skipValue()
                continue
            }
            reader.beginArray()
            val text = text(reader)
            val value = raw(reader)
            while (reader.hasNext()) reader.skipValue()
            reader.endArray()
            out += SelectOption(text, value)
        }
        reader.endArray()
        return out
    }

    private fun raw(reader: JsonReader): String = reader.nextString().take(MAX_TEXT)
    private fun text(reader: JsonReader): String = TextSafety.clean(reader.nextString().take(MAX_TEXT), MAX_TEXT)
    private fun number(reader: JsonReader): Double = reader.nextDouble().also { require(it.isFinite()) }
}

/**
 * Which measured fields may be filled (SECURITY_PLAN 8 step 6). The first script applies the same rules, but it runs
 * inside the page, so they are checked again here, where the page cannot change them.
 */
internal object FieldRules {
    const val MIN_SIZE = 8.0
    const val MIN_OPACITY = 0.1

    private val FILL_TAGS = setOf("input", "textarea", "select")
    val SKIP_TYPES = setOf(
        "hidden", "password", "file", "submit", "button", "reset", "image", "checkbox", "radio",
        "range", "color", "date", "datetime-local", "month", "week", "time", "search",
    )
    private val SECRET_AUTOCOMPLETE = Regex("""cc-number|cc-csc|cc-exp|cc-type|one-time-code|password|webauthn""")

    /** Words that mark a password, a card number or a one-time code, whatever the field claims to be. */
    private val SECRET_WORDS = setOf("password", "passwd", "passcode", "otp", "cvv", "cvc", "csc", "pwd")
    private val SECRET_JOINED = listOf(
        "password", "passcode", "cardnumber", "cardno", "ccnumber", "ccnum",
        "securitycode", "verificationcode", "onetimecode", "onetimepassword", "expirydate", "expdate", "cvv", "cvc",
    )

    fun fillable(f: PageField, scan: FieldScan): Boolean {
        if (f.tag !in FILL_TAGS || f.inFrame) return false
        if (f.tag == "input" && f.type in SKIP_TYPES) return false
        if (f.disabled || f.readOnly || f.hasValue || !f.shown) return false
        if (f.opacity < MIN_OPACITY) return false
        if (f.width < MIN_SIZE || f.height < MIN_SIZE) return false
        if (f.x + f.width <= 0 || f.y + f.height <= 0) return false
        if (f.x >= scan.docWidth || f.y >= scan.docHeight) return false
        return !isSecret(f)
    }

    fun isSecret(f: PageField): Boolean {
        if (f.type == "password" || SECRET_AUTOCOMPLETE.containsMatchIn(f.autocomplete)) return true
        val hint = FieldMatcher.norm(listOf(f.name, f.id, f.placeholder, f.ariaLabel, f.title, f.dataName, f.formControlName, f.label).joinToString(" "))
        if (hint.split(' ').any { it in SECRET_WORDS }) return true
        val joined = hint.replace(" ", "")
        return SECRET_JOINED.any { it in joined }
    }
}
