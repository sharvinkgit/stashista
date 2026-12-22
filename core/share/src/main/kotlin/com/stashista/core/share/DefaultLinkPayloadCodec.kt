package com.stashista.core.share

import android.util.JsonReader
import android.util.JsonToken
import com.stashista.core.model.Decoded
import com.stashista.core.model.ImportError
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkPayloadCodec
import com.stashista.core.model.LinkPrivacyScanner
import com.stashista.core.model.SharedCreator
import com.stashista.core.model.SharedLink
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import com.stashista.core.model.UrlUtils
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/**
 * One link as text after `https://<site>/l#`, version 1 (SECURITY_PLAN 2.2, PHASE4_DESIGN 5):
 * `"1" + base64url(zlib(JSON)) + "z"`. Links already sent must open for ever, so version 1 never changes; the examples in
 * `payload-golden.json` are shared with the web page. A payload is readable by anyone who has the link: it is not encrypted.
 */
class DefaultLinkPayloadCodec : LinkPayloadCodec {

    /** The only things that are ever written. A price, a picture and the extra folders of a [SharedLink] stay behind. */
    private data class Fields(
        val u: String,
        val k: Char,
        val t: String,
        val d: String,
        val f: List<String>,
        val s: String,
        val c: String,
    )

    override fun encode(link: SharedLink): String? {
        val url = UrlSafety.parse(LinkPrivacyScanner.cleanForSharing(link.url))?.url?.takeIf(::isAscii) ?: return null
        val full = Fields(
            u = url,
            k = TYPES.getValue(link.category),
            t = TextSafety.clean(link.title, MAX_TITLE),
            d = TextSafety.clean(link.description, MAX_DESCRIPTION),
            f = folderNames(link.folders.firstOrNull().orEmpty().split('/')),
            s = TextSafety.clean(link.siteName, MAX_NAME),
            // The reader takes the site from the address, so a handle of another site would name the wrong person.
            c = link.creator?.takeIf { it.site == siteOf(url) && HANDLE.matches(it.handle) }?.handle.orEmpty(),
        )
        return CUTS.asSequence().runningFold(full) { fields, cut -> cut(fields) }
            .map { pack(json(it)) }
            .firstOrNull { it.length <= MAX_PAYLOAD }
    }

    override fun decode(payload: String): Decoded<SharedLink> = try {
        when {
            payload.length !in MIN_PAYLOAD..MAX_PAYLOAD -> DAMAGED
            payload[0] != VERSION -> if (isAsciiLetterOrDigit(payload[0])) Decoded.Failed(ImportError.NEWER_VERSION) else DAMAGED
            payload.last() != END -> DAMAGED
            else -> unpack(payload.substring(1, payload.length - 1))?.let(::read) ?: DAMAGED
        }
    } catch (_: Exception) { // broken base64, zlib, UTF-8 or JSON; nothing is logged, the text is a stranger's
        DAMAGED
    }

    private fun json(fields: Fields): String = buildString {
        append("{\"u\":").quoted(fields.u)
        append(",\"k\":").quoted(fields.k.toString())
        if (fields.t.isNotEmpty()) append(",\"t\":").quoted(fields.t)
        if (fields.d.isNotEmpty()) append(",\"d\":").quoted(fields.d)
        if (fields.f.isNotEmpty()) {
            append(",\"f\":[")
            fields.f.forEachIndexed { i, name ->
                if (i > 0) append(',')
                quoted(name)
            }
            append(']')
        }
        if (fields.s.isNotEmpty()) append(",\"s\":").quoted(fields.s)
        if (fields.c.isNotEmpty()) append(",\"c\":").quoted(fields.c)
        append('}')
    }

    private fun StringBuilder.quoted(text: String) {
        append('"')
        for (ch in text) when {
            ch == '"' || ch == '\\' -> append('\\').append(ch)
            ch < ' ' -> append("\\u00").append(ch.code.toString(16).padStart(2, '0'))
            else -> append(ch)
        }
        append('"')
    }

    private fun pack(json: String): String {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        val zlib = ByteArrayOutputStream()
        try {
            DeflaterOutputStream(zlib, deflater).use { it.write(json.toByteArray()) }
        } finally {
            deflater.end()
        }
        return VERSION + Base64.getUrlEncoder().withoutPadding().encodeToString(zlib.toByteArray()) + END
    }

    /** The JSON text, or null. Broken input may also throw. */
    private fun unpack(middle: String): String? {
        if (!SAFE_ALPHABET.matches(middle)) return null // also refuses "=" padding, which the decoder would accept
        val json = inflateCapped(Base64.getUrlDecoder().decode(middle), MAX_JSON_BYTES) ?: return null
        return Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(json))
            .toString()
    }

    /** Broken JSON throws. */
    private fun read(json: String): Decoded<SharedLink> {
        var u: String? = null
        var k: String? = null
        var t: String? = null
        var d: String? = null
        var f = emptyList<String>()
        var s: String? = null
        var c: String? = null
        val reader = JsonReader(StringReader(json)) // strict unless told otherwise
        reader.eachField { name ->
            when (name) {
                "u" -> u = reader.string()
                "k" -> k = reader.string()
                "t" -> t = reader.string()
                "d" -> d = reader.string()
                "f" -> f = reader.strings()
                "s" -> s = reader.string()
                "c" -> c = reader.string()
                else -> reader.skip(depth = 2) // written by a later app
            }
        }
        check(reader.peek() == JsonToken.END_DOCUMENT)

        val category = TYPES.entries.firstOrNull { it.value.toString() == k }?.key ?: return DAMAGED
        val address = u ?: return DAMAGED
        val url = address.takeIf(::isAscii)?.let(UrlSafety::parse)?.url ?: return Decoded.Failed(ImportError.BAD_ADDRESS)
        return Decoded.Ok(
            SharedLink(
                url = url,
                title = TextSafety.clean(t, MAX_TITLE),
                description = TextSafety.clean(d, MAX_DESCRIPTION),
                category = category,
                folders = listOfNotNull(folderNames(f).joinToString("/").ifEmpty { null }),
                siteName = TextSafety.clean(s, MAX_NAME).ifEmpty { null },
                price = null,
                creator = c?.takeIf(HANDLE::matches)?.let { handle -> siteOf(url)?.let { SharedCreator(it, handle) } },
                imageUrl = null,
            ),
        )
    }

    /** One object. A repeated name throws: two readers could otherwise see two different links. */
    private inline fun JsonReader.eachField(onValue: (String) -> Unit) {
        val seen = HashSet<String>()
        beginObject()
        while (hasNext()) {
            val name = nextName()
            check(seen.add(name))
            onValue(name)
        }
        endObject()
    }

    private fun JsonReader.string(): String {
        check(peek() == JsonToken.STRING) // nextString() would also accept a number
        return nextString()
    }

    private fun JsonReader.strings(): List<String> = buildList {
        beginArray()
        while (hasNext()) add(string())
        endArray()
    }

    /** [depth] counts this value too; the whole text is 1. */
    private fun JsonReader.skip(depth: Int) {
        when (peek()) {
            JsonToken.BEGIN_OBJECT -> {
                check(depth <= MAX_DEPTH)
                eachField { skip(depth + 1) }
            }
            JsonToken.BEGIN_ARRAY -> {
                check(depth <= MAX_DEPTH)
                beginArray()
                while (hasNext()) skip(depth + 1)
                endArray()
            }
            else -> skipValue()
        }
    }

    private fun folderNames(raw: List<String>): List<String> =
        raw.take(MAX_LEVELS).map { TextSafety.clean(it.replace('/', ' '), MAX_NAME) }.filter { it.isNotEmpty() }

    /** The first part of a creator ID ("instagram"), or null for a site without creators. */
    private fun siteOf(url: String): String? = UrlUtils.socialAppFor(url)?.lowercase()

    private fun isAscii(text: String) = text.all { it in '!'..'~' }

    private fun isAsciiLetterOrDigit(ch: Char) = ch in '0'..'9' || ch in 'A'..'Z' || ch in 'a'..'z'

    private companion object {
        const val VERSION = '1'
        const val END = 'z' // chat apps cut "-" and "_" from the end of a link; also shows a cut link
        const val MIN_PAYLOAD = 3
        const val MAX_PAYLOAD = 1_500
        const val MAX_JSON_BYTES = 8_192
        const val MAX_DEPTH = 3
        const val MAX_TITLE = 200
        const val SHORT_TITLE = 80
        const val MAX_DESCRIPTION = 300
        const val MAX_NAME = 60
        const val MAX_LEVELS = 10

        val DAMAGED = Decoded.Failed(ImportError.DAMAGED)
        val SAFE_ALPHABET = Regex("[A-Za-z0-9_-]+")
        val HANDLE = Regex("[A-Za-z0-9._-]{1,60}")
        val TYPES = mapOf(LinkCategory.PRODUCT to 'p', LinkCategory.WEBSITE to 'w', LinkCategory.SOCIAL to 's')

        /** What is given up, one after the other, until the link fits. */
        val CUTS = listOf<(Fields) -> Fields>(
            { it.copy(d = "") },
            { it.copy(f = emptyList()) },
            { it.copy(c = "") },
            { it.copy(s = "") },
            { it.copy(t = TextSafety.clean(it.t, SHORT_TITLE)) },
            { it.copy(t = "") },
        )
    }
}

/**
 * Unpacks one whole zlib stream. Null when it holds more than [max] bytes (it never unpacks more than one byte past that),
 * is cut off, needs a dictionary, or has bytes after its end. A wrong checksum throws. Ends [inflater].
 */
internal fun inflateCapped(zlib: ByteArray, max: Int, inflater: Inflater = Inflater()): ByteArray? = try {
    val out = ByteArray(max + 1)
    var size = 0
    inflater.setInput(zlib)
    while (!inflater.finished() && size <= max) {
        val read = inflater.inflate(out, size, out.size - size)
        if (read == 0 && !inflater.finished()) break // wants more input or a dictionary
        size += read
    }
    if (inflater.finished() && inflater.remaining == 0 && size <= max) out.copyOf(size) else null
} finally {
    inflater.end()
}
