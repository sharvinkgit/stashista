package com.stashista.core.model

/** [FolderSourceRef] as a navigation key: "lib", "my:<id>", "saved:<id>", "preview:<token>". */
object FolderSourceRefs {
    fun encode(ref: FolderSourceRef): String = when (ref) {
        FolderSourceRef.Library -> "lib"
        is FolderSourceRef.MyProfile -> "my:${ref.id}"
        is FolderSourceRef.SavedProfile -> "saved:${ref.id}"
        is FolderSourceRef.ImportPreview -> "preview:${ref.token}"
    }

    /** Null for anything [encode] does not make. */
    fun decode(key: String): FolderSourceRef? {
        if (key == "lib") return FolderSourceRef.Library
        val kind = key.substringBefore(':', "")
        val rest = key.substringAfter(':', "")
        return when (kind) {
            "my" -> rest.toLongStrictOrNull()?.let { FolderSourceRef.MyProfile(it) }
            "saved" -> rest.toLongStrictOrNull()?.let { FolderSourceRef.SavedProfile(it) }
            "preview" -> rest.takeIf { it.isNotEmpty() }?.let { FolderSourceRef.ImportPreview(it) }
            else -> null
        }
    }

    // "+5" and "05" are not keys encode makes.
    private fun String.toLongStrictOrNull(): Long? = toLongOrNull()?.takeIf { it.toString() == this }
}
