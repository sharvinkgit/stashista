package com.stashista.feature.you

import com.stashista.core.model.Usernames
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsernameTest {
    @Test fun threeToTwentyLettersNumbersDotUnderline() {
        listOf("abc", "A.b_9", "a".repeat(20)).forEach { assertTrue(it, Usernames.isValid(it)) }
        listOf("", "ab", "a".repeat(21), "a b", "a-b", "a@b", "abc\n").forEach { assertFalse(it, Usernames.isValid(it)) }
        assertTrue(Usernames.isValid(Usernames.clean("  tester  ")))
    }
}
