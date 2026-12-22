package com.stashista.core.share

import com.stashista.core.model.Decoded
import com.stashista.core.model.ImportError
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SharedCreator
import com.stashista.core.model.SharedLink
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import kotlin.random.Random

/** Builds and opens payloads without the codec, the way a stranger would. */
internal fun payloadOf(json: String): String = payloadOf(json.toByteArray())

internal fun payloadOf(json: ByteArray): String = wrap(zlib(json))

internal fun zlib(bytes: ByteArray): ByteArray =
    ByteArrayOutputStream().also { out -> DeflaterOutputStream(out).use { it.write(bytes) } }.toByteArray()

internal fun wrap(zlib: ByteArray): String = "1" + Base64.getUrlEncoder().withoutPadding().encodeToString(zlib) + "z"

internal fun jsonOf(payload: String): String =
    InflaterInputStream(Base64.getUrlDecoder().decode(payload.drop(1).dropLast(1)).inputStream()).readBytes().decodeToString()

internal fun failed(error: ImportError) = Decoded.Failed(error)

internal fun link(
    url: String = "https://example.com/a",
    title: String = "",
    description: String = "",
    category: LinkCategory = LinkCategory.WEBSITE,
    folders: List<String> = emptyList(),
    siteName: String? = null,
    creator: SharedCreator? = null,
) = SharedLink(url, title, description, category, folders, siteName, price = null, creator = creator, imageUrl = null)

private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

/** Text that zlib can hardly shrink. */
internal fun Random.letters(length: Int): String = buildString { repeat(length) { append(LETTERS[nextInt(LETTERS.length)]) } }
