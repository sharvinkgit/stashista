package com.stashista.core.share

import com.stashista.core.model.AppSettings
import com.stashista.core.model.Creator
import com.stashista.core.model.LinkItem
import com.stashista.core.model.LinkTag
import com.stashista.core.model.MyProfile
import com.stashista.core.model.SavedProfile
import com.stashista.core.model.SharedCreator
import com.stashista.core.model.SharedLink
import com.stashista.core.model.SharedPrice
import com.stashista.core.model.SharedProfile
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

/** A new property fails here until someone decides whether it may leave the phone. */
class NewFieldMustBeClassifiedTest {

    private val shared = mapOf(
        LinkItem::class.java to "url title description imageUrl domain category folderPath tags creatorId price originalPrice priceApprox soldOut",
        LinkTag::class.java to "folderPath",
        MyProfile::class.java to "name about photoFile shareId", // photoFile: the picture, and only when switched on
        SavedProfile::class.java to "ownerName photoFile shareId library name about",
        AppSettings::class.java to "username",
        Creator::class.java to "", // only the ID in LinkItem.creatorId
        SharedLink::class.java to "url title description category folders siteName price creator imageUrl",
        SharedProfile::class.java to "library id owner name about date photoJpeg",
        SharedPrice::class.java to "now was currency sold approx",
        SharedCreator::class.java to "site handle",
    )

    private val neverShared = mapOf(
        LinkItem::class.java to "id canonicalKey faviconUrl socialApp isImage inCart isOrder orderedAt categoryLocked titleLocked userSorted " +
            "aiSortedAt createdAt updatedAt kind detail favourite seenAt durationSec brand creatorName",
        LinkTag::class.java to "source createdAt",
        MyProfile::class.java to "id linkCount",
        SavedProfile::class.java to "id title sharedOn linkCount",
        AppSettings::class.java to "photoFile avatar themeMode style paletteId accent textScale gridDensity reduceMotion aiOn aiAutoSort aiSortReels " +
            "aiProvider aiDailyLimit aiModels openLinksInApps appLock hideInRecents itemsPerRow startTab askBeforeRemoving videoApps videoSort " +
            "language aiCompanies lastBackupAt",
        Creator::class.java to "id platform handle displayName profileUrl avatarUrl followers bioLinks personId updatedAt",
    )

    @Test
    fun everyPropertyIsSharedOrNeverShared() {
        for ((type, names) in shared) {
            val known = (names.words() + neverShared[type].orEmpty().words()).sorted()
            val real = type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) || it.isSynthetic }.map { it.name }.sorted()
            assertEquals(type.simpleName, known, real)
        }
    }

    private fun String.words() = split(' ').filter { it.isNotEmpty() }
}
