package com.stashista.feature.settings

import com.stashista.core.model.FieldType
import com.stashista.core.model.Folder
import com.stashista.core.model.FolderOrigin
import com.stashista.core.model.LinkCategory
import com.stashista.core.model.LinkItem
import com.stashista.core.model.PersonalField

internal fun link(
    id: Long,
    category: LinkCategory,
    price: String? = null,
    inCart: Boolean = false,
    isOrder: Boolean = false,
) = LinkItem(
    id = id, url = "https://shop.example/p/$id", canonicalKey = "k$id", title = "Item $id", domain = "shop.example",
    category = category, folderPath = "Shopping", price = price, inCart = inCart, isOrder = isOrder, createdAt = id, updatedAt = id,
)

internal val sampleLinks = listOf(
    link(1, LinkCategory.PRODUCT, "₹100", inCart = true),
    link(2, LinkCategory.PRODUCT),
    link(3, LinkCategory.PRODUCT, "₹300", isOrder = true),
    link(4, LinkCategory.WEBSITE),
    link(5, LinkCategory.SOCIAL),
    link(6, LinkCategory.SOCIAL),
)

internal val sampleFolders = listOf("Shopping", "Social").mapIndexed { i, p -> Folder(i + 1L, p, FolderOrigin.USER, 0) }

/** Obviously fake values, never anything that looks like a real person. */
internal const val FAKE_EMAIL = "sample.person@example.invalid"
internal val sampleFields = listOf(
    PersonalField(1, "Email", FAKE_EMAIL, FieldType.EMAIL),
    PersonalField(2, "Phone", "000-0000", FieldType.PHONE),
)
