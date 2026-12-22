package com.stashista.core.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class CreatorIdTest {
    @Test fun platformAndHandleInLowerCase_i01() {
        listOf("Instagram", "YouTube", "TikTok", "X", "Threads", "Pinterest").forEach {
            assertEquals("${it.lowercase()}:chef.ana", CreatorResolver.idOf(it, "@Chef.Ana"))
        }
    }
}
