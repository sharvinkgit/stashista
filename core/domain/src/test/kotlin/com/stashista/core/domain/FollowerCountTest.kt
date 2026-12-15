package com.stashista.core.domain

import com.stashista.core.domain.CreatorResolver.Companion.followersIn
import com.stashista.core.domain.CreatorResolver.Companion.parseCount
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** PARITY I03: follower counts in the forms profiles show them. Unknown stays unknown. */
class FollowerCountTest {

    @Test
    fun suffixesAndWords() {
        assertEquals(1_200_000L, parseCount("1.2M"))
        assertEquals(15_300L, parseCount("15.3K"))
        assertEquals(3_000_000L, parseCount("3M"))
        assertEquals(2_500_000_000L, parseCount("2.5B"))
        assertEquals(120_000L, parseCount("1.2 lakh"))
        assertEquals(30_000_000L, parseCount("3 crore"))
        assertEquals(12_300_000L, parseCount("12,3 Mio."))
        assertEquals(4_000L, parseCount("4 thousand"))
    }

    @Test
    fun plainNumbersWithSeparators() {
        assertEquals(1_234L, parseCount("1,234"))
        assertEquals(1_234_567L, parseCount("1.234.567"))
        assertEquals(87L, parseCount("87"))
    }

    @Test
    fun noNumberIsUnknown() {
        assertNull(parseCount(null))
        assertNull(parseCount(""))
        assertNull(parseCount("many followers"))
        assertNull(followersIn("Photos and videos"))
    }

    @Test
    fun aNumberBeyondAnyRealAccountIsUnknownNotWrapped() {
        assertNull(parseCount("99999999999999999999999"))
        assertNull(parseCount("9999999 crore"))
    }

    @Test
    fun countsAreFoundInProfileText() {
        assertEquals(1_200_000L, followersIn("1.2M Followers, 300 Following, 45 Posts - See Instagram photos"))
        assertEquals(5_400L, followersIn("5,4K subscribers"))
        assertEquals(250_000L, followersIn("2.5 lakh followers"))
        assertNull(followersIn("300 Following, 45 Posts"))
    }
}
