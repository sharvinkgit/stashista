package com.stashista.core.domain

import com.stashista.core.model.LinkCategory
import com.stashista.core.model.Outcome
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** PARITY C09: the six repair rules of the "Re-check classification" tool. */
class ReclassifierTest {
    private val env = SortEnv()
    private val tool = Reclassifier(env.links, env.folders, env.now)

    private val reel = "https://www.instagram.com/reel/ABC123/"
    private val video = "https://www.youtube.com/watch?v=abc"
    private val image = "https://cdn.example/pic.jpg"

    private suspend fun recheck() = (tool.recheckCategories() as Outcome.Ok).value

    @Test
    fun socialLinksBecomeSocialUnderTheirApp() = runTest {
        val id = env.add(reel, folder = "Shopping/Products", category = LinkCategory.PRODUCT) {
            it.copy(price = "₹10", inCart = true, soldOut = true, categoryLocked = true)
        }
        assertEquals(1, recheck())
        val link = env.row(id)
        assertEquals(LinkCategory.SOCIAL, link.category)
        assertEquals("Instagram", link.socialApp)
        assertEquals("Social/Instagram/Reels", link.folderPath)
        assertNull(link.price)
        assertTrue(!link.inCart && !link.soldOut)
        assertTrue(!link.categoryLocked) // the lock was on a wrong category
    }

    @Test
    fun aSocialLinkInAFolderOfTheWrongAppMoves() = runTest {
        val id = env.add(video, folder = "Social/Instagram", category = LinkCategory.SOCIAL) { it.copy(socialApp = "YouTube") }
        assertEquals(1, recheck())
        assertEquals("Social/YouTube", env.row(id).folderPath)
    }

    @Test
    fun aCustomFolderOfASocialLinkIsKeptWhenTheCategoryWasRight() = runTest {
        val id = env.add(video, folder = "My Videos", category = LinkCategory.SOCIAL) { it.copy(socialApp = "YouTube") }
        assertEquals(0, recheck())
        assertEquals("My Videos", env.row(id).folderPath)
    }

    @Test
    fun aUserPlacedSocialLinkInAShopFolderIsKept() = runTest {
        val id = env.add(video, folder = "Websites/Saved", category = LinkCategory.SOCIAL) {
            it.copy(socialApp = "YouTube", userSorted = true)
        }
        assertEquals(0, recheck())
        assertEquals("Websites/Saved", env.row(id).folderPath)
    }

    @Test
    fun directImagesAreNeverProducts() = runTest {
        val id = env.add(image, folder = "Shopping/Products", category = LinkCategory.PRODUCT) { it.copy(price = "5", inCart = true) }
        assertEquals(1, recheck())
        val link = env.row(id)
        assertEquals(LinkCategory.WEBSITE, link.category)
        assertEquals("Websites/cdn.example", link.folderPath)
        assertTrue(link.isImage)
        assertNull(link.price)
        assertTrue(!link.inCart)
    }

    @Test
    fun aNonSocialLinkStoredAsSocialBecomesAWebsite() = runTest {
        val auto = env.add("https://a.example/1", folder = "Social/Instagram", category = LinkCategory.SOCIAL) { it.copy(socialApp = "Instagram") }
        val chosen = env.add("https://a.example/2", folder = "Social/Instagram", category = LinkCategory.SOCIAL) {
            it.copy(socialApp = "Instagram", userSorted = true)
        }
        assertEquals(2, recheck())
        assertEquals("Websites/a.example", env.row(auto).folderPath)
        assertEquals(LinkCategory.WEBSITE, env.row(auto).category)
        assertNull(env.row(auto).socialApp)
        assertEquals("Social/Instagram", env.row(chosen).folderPath)
    }

    @Test
    fun productsFiledUnderSocialGoToShopping() = runTest {
        val id = env.add("https://shop.example/p", folder = "Social/Instagram", category = LinkCategory.PRODUCT)
        val kept = env.add("https://shop.example/q", folder = "Social/Instagram", category = LinkCategory.PRODUCT) { it.copy(userSorted = true) }
        assertEquals(1, recheck())
        assertEquals("Shopping/Products", env.row(id).folderPath)
        assertEquals("Social/Instagram", env.row(kept).folderPath)
    }

    @Test
    fun websitesUnderShoppingGoBackUnlessLockedOrPlacedByTheUser() = runTest {
        val id = env.add("https://a.example/1", folder = "Shopping/Products") { it.copy(inCart = true) }
        val locked = env.add("https://a.example/2", folder = "Shopping/Products") { it.copy(categoryLocked = true) }
        val placed = env.add("https://a.example/3", folder = "Shopping/Products") { it.copy(userSorted = true) }
        assertEquals(1, recheck())
        assertEquals("Websites/a.example", env.row(id).folderPath)
        assertTrue(!env.row(id).inCart)
        assertEquals("Shopping/Products", env.row(locked).folderPath)
        assertEquals("Shopping/Products", env.row(placed).folderPath)
    }

    @Test
    fun onlyProductsCanBeInTheCart() = runTest {
        val site = env.add("https://a.example/1", folder = "Websites/a.example") { it.copy(inCart = true) }
        val product = env.add("https://shop.example/p", folder = "Shopping/Products", category = LinkCategory.PRODUCT) { it.copy(inCart = true) }
        assertEquals(1, recheck())
        assertTrue(!env.row(site).inCart)
        assertTrue(env.row(product).inCart)
    }

    @Test
    fun correctLibraryChangesNothingAndASecondRunFindsNothing() = runTest {
        env.add("https://a.example/1", folder = "Websites/a.example")
        env.add("https://shop.example/p", folder = "Shopping/Products", category = LinkCategory.PRODUCT)
        env.add(reel, folder = "Shopping/Products", category = LinkCategory.PRODUCT)
        assertEquals(1, recheck())
        assertEquals(0, recheck())
    }

    @Test
    fun anEditMadeBeforeTheWriteIsNotUndone() = runTest {
        val id = env.add(reel, folder = "Shopping/Products", category = LinkCategory.PRODUCT) { it.copy(title = "Old") }
        env.links.setTitle(id, "Edited")
        assertEquals(1, recheck())
        assertEquals("Edited", env.row(id).title)
    }
}
