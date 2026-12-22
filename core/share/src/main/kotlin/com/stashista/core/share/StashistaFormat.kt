package com.stashista.core.share

import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.LinkCategory

/** `.stashista` files, version 1 (SECURITY_PLAN 3, PHASE4_DESIGN 6): magic, version, two zero bytes, one gzip member of JSON. */
internal object StashistaFormat {
    val MAGIC = byteArrayOf(0x89.toByte(), 0x53, 0x54, 0x53, 0x48, 0x0D, 0x0A, 0x1A)
    val BACKUP_MAGIC = byteArrayOf(0x89.toByte(), 0x53, 0x54, 0x42, 0x4B, 0x0D, 0x0A, 0x1A)
    const val VERSION = 1

    const val MAX_FILE = 25L * 1024 * 1024
    const val MAX_EXPANDED = 100L * 1024 * 1024
    const val MAX_STRING = 400_000
    const val MAX_DEPTH = 8
    const val MAX_NAMES = 32 // in one JSON object

    const val MAX_LINKS = 20_000
    const val MAX_FOLDERS = 5_000
    const val MAX_LEVELS = 10
    const val MAX_FOLDERS_PER_LINK = 20

    /** Letters in the folder paths of all links together. A 2 MB file could otherwise become 1 GB when it is saved. */
    const val MAX_PATH_TEXT = 20_000_000

    const val MAX_OWNER = 20
    const val MAX_NAME = 60
    const val MAX_ABOUT = 300
    const val MAX_TITLE = 300
    const val MAX_DESCRIPTION = 1_000
    const val MAX_PHOTO = 300_000 // bytes; as base64 exactly MAX_STRING
    const val MAX_PHOTO_SIDE = 1_024

    val ID = Regex("[0-9a-f]{32}")
    val DATE = Regex("""\d{4}-\d{2}-\d{2}""")
    val AMOUNT = Regex("""(0|[1-9][0-9]{0,9})(\.[0-9]{1,4})?""")
    val CURRENCY = Regex("[A-Z]{3}")
    val HANDLE = Regex("[A-Za-z0-9._-]{1,60}")
    val CREATOR_SITES = FolderNormalizer.CREATOR_PLATFORMS.map { it.lowercase() }
    val TYPES = mapOf(LinkCategory.PRODUCT to "p", LinkCategory.WEBSITE to "w", LinkCategory.SOCIAL to "s")

    fun isAmount(text: String) = AMOUNT.matches(text) && text.toBigDecimal() <= 1_000_000_000.toBigDecimal()

    fun isJpeg(bytes: ByteArray) =
        bytes.size > 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()
}
