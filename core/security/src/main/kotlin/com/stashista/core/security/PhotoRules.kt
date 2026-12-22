package com.stashista.core.security

import android.os.Build

/** What a photo may cost before and after decoding (SECURITY_PLAN 10). */
internal object PhotoLimits {
    const val MAX_BYTES = 20L * 1024 * 1024
    const val MAX_PIXELS = 50_000_000L

    /**
     * Long side at most 10 times the short side. The size is reduced by the short side only, so a 512 x 97,000 strip
     * is under [MAX_PIXELS] but would need 200 MB. With this rule the decoded bitmap stays under about 42 MB.
     * Android's decoders may briefly need more of their own for progressive JPEG, lossless WebP and HEIC.
     */
    const val MAX_RATIO = 10L

    const val SIDE = 512

    /** A `.stashista` file drops a photo above 300 KB (SECURITY_PLAN 3.3). */
    const val MAX_OUTPUT_BYTES = 300_000

    fun allows(width: Int, height: Int): Boolean =
        width.toLong() * height <= MAX_PIXELS && maxOf(width, height) <= MAX_RATIO * minOf(width, height)

    /** The largest power of two that keeps the short side at [SIDE] or more. */
    fun sampleSize(width: Int, height: Int): Int {
        var size = 1
        while (minOf(width, height) / (size * 2) >= SIDE) size *= 2
        return size
    }
}

/** The formats we decode, told by the first bytes. File names and the type an app claims are never used. */
internal enum class PhotoType(val mime: String) {
    JPEG("image/jpeg"), PNG("image/png"), WEBP("image/webp"), HEIC("image/heif");

    companion object {
        const val HEAD_BYTES = 12
        private val heicBrands = setOf("ftypheic", "ftypheix", "ftypmif1")

        fun of(head: ByteArray, sdk: Int): PhotoType? {
            val text = String(head, Charsets.ISO_8859_1) // one character per byte
            return when {
                text.startsWith("\u00FF\u00D8\u00FF") -> JPEG
                text.startsWith("\u0089PNG\r\n\u001A\n") -> PNG
                text.startsWith("RIFF") && text.startsWith("WEBP", 8) -> WEBP
                sdk >= Build.VERSION_CODES.P && text.length >= HEAD_BYTES && text.substring(4, 12) in heicBrands -> HEIC
                else -> null
            }
        }
    }
}
