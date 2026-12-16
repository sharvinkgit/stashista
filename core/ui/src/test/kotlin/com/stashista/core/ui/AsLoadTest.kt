package com.stashista.core.ui

import com.stashista.core.model.Failure
import com.stashista.core.model.Load
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AsLoadTest {
    @Test fun loadingThenReady() = runTest {
        assertEquals(listOf(Load.Loading, Load.Ready(1), Load.Ready(2)), flowOf(1, 2).asLoad().toList())
    }

    @Test fun storageErrorBecomesFailedAndEndsOnlyThisFlow() = runTest {
        val f = flow<Int> { emit(1); error("disk") }.asLoad().toList()
        assertEquals(listOf(Load.Loading, Load.Ready(1), Load.Failed(Failure.STORAGE)), f)
    }
}
