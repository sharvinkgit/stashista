package com.stashista.core.model

/** Primary folder + every tag folder, de-duplicated without case (v1.2 `LinkItem.allFolderPaths`). */
val LinkItem.allFolderPaths: List<String>
    get() = (listOf(folderPath) + tags.map { it.folderPath })
        .filter { it.isNotBlank() }
        .distinctBy { it.lowercase() }
