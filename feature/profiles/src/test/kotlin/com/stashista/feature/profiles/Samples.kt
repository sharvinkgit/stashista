package com.stashista.feature.profiles

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.SharedLink
import com.stashista.core.model.SharedProfile
import com.stashista.core.model.fake.FakeStagedImport

internal fun shared(folder: String = "Cooking", image: String? = null) = SharedLink(
    url = "https://shop.example.com/pot", title = "Steel pot", description = "", category = LinkCategory.PRODUCT,
    folders = listOf(folder), siteName = "Trusted Shop", price = null, creator = null, imageUrl = image,
)

internal fun staged(photo: ByteArray? = null) = FakeStagedImport(
    SharedProfile(false, "0".repeat(32), "sana", "Cooking", "Things I cook with", "2026-12-22", photo),
    listOf(shared(image = "https://track.example.net/pot.jpg")),
    skipped = 3,
)
