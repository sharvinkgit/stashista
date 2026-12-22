package com.stashista.core.ui.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.stashista.core.designsystem.StashistaTheme
import com.stashista.core.model.LinkCategory
import com.stashista.core.ui.sampleLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h900dp-mdpi")
class MediaCardTest {
    @get:Rule val rule = createComposeRule()

    private val did = mutableListOf<String>()
    private val video = sampleLink(title = "Soft idli").copy(durationSec = 68, favourite = true, socialApp = "YouTube")
    private val tags = listOf("Food", "Snack", "Breakfast", "Easy")

    private fun show() = rule.setContent {
        StashistaTheme {
            MediaCard(
                video, tags, { did += "open" }, { did += "options" }, { did += "favourite" }, { did += it },
                Modifier.width(120.dp).testTag("card"),
            )
        }
    }

    @Test fun oneStopWithEveryAction() {
        show()
        val config = rule.onNodeWithTag("card").fetchSemanticsNode().config
        assertEquals(
            listOf("Soft idli, YouTube, 1 minute 8 seconds, tags Food, Snack, Breakfast and Easy, favourite"),
            config[SemanticsProperties.ContentDescription],
        )
        assertEquals(0, rule.onNodeWithTag("card").fetchSemanticsNode().children.size)
        val actions = config[SemanticsActions.CustomActions]
        assertEquals(
            listOf("Open", "Options", "Remove from favourites") + tags.map { "Show everything tagged $it" },
            actions.map { it.label },
        )
        rule.runOnIdle { actions.forEach { it.action() } }
        assertEquals(listOf("open", "options", "favourite") + tags, did)
    }

    @Test fun cornersAreTheDotsAndTheHeart() {
        show()
        rule.onNodeWithTag("card").performTouchInput { click(topRight.copy(x = right - 10, y = 10f)) }
        rule.onNodeWithTag("card").performTouchInput { click(bottomRight.copy(x = right - 10, y = bottom - 10)) }
        rule.onNodeWithTag("card").performTouchInput { click(center.copy(y = 40f)) }
        assertEquals(listOf("options", "favourite", "open"), did)
    }

    @Test fun aNewItemsGlowEndsOnce() {
        var ended = 0
        rule.mainClock.autoAdvance = false
        rule.setContent { StashistaTheme { Box(Modifier.width(10.dp).newItemGlow(true) { ended++ }) } }
        rule.mainClock.advanceTimeBy(2000)
        assertEquals(0, ended)
        rule.mainClock.advanceTimeBy(600)
        assertEquals(1, ended)
    }

    @Test fun badgeTexts() {
        val p = sampleLink(category = LinkCategory.PRODUCT, price = "₹385", originalPrice = "₹500")
        assertEquals("₹385 −23%", priceBadge(p, "Sold out"))
        assertEquals("₹385", priceBadge(p, "Sold out", wide = true))
        assertEquals("~₹385", priceBadge(p.copy(originalPrice = null, priceApprox = true), "Sold out"))
        assertEquals("Sold out", priceBadge(p.copy(soldOut = true), "Sold out"))
        assertNull(priceBadge(p.copy(price = null, originalPrice = null), "Sold out"))
        assertEquals("1:08", durationText(68))
        assertEquals("20:57", durationText(1257))
        assertEquals("1:02:03", durationText(3723))
    }

    @Test fun thePhonesOwnFontSizeAlsoWidensTheCards() {
        var normal = 0
        var large = 0
        rule.setContent {
            StashistaTheme { normal = cardColumns(412.dp) }
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2f)) {
                StashistaTheme { large = cardColumns(412.dp) }
            }
        }
        rule.runOnIdle { assertEquals(listOf(3, 2), listOf(normal, large)) }
    }

    @Test fun cardsInARowAreEquallyHigh() {
        val links = listOf(
            sampleLink(1, "Short") to emptyList(),
            sampleLink(2, "A very long title that goes on and on until it has to be cut off") to
                listOf("Breakfast", "Vegetarian", "Weekend"),
        )
        rule.setContent {
            StashistaTheme(textScale = 1.36f) {
                Box(Modifier.width(300.dp)) {
                    LazyColumn {
                        cardRows(links, columns = 2, itemKey = { it.first.id }) { (link, t) ->
                            MediaCard(link, t, {}, {}, {}, {}, Modifier.testTag("c${link.id}"))
                        }
                    }
                }
            }
        }
        val a = rule.onNodeWithTag("c1").getBoundsInRoot()
        val b = rule.onNodeWithTag("c2").getBoundsInRoot()
        assertEquals((b.bottom - b.top).value, (a.bottom - a.top).value, 0.5f)
    }
}
