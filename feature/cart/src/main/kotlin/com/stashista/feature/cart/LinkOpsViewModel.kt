package com.stashista.feature.cart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.OpenWith
import com.stashista.core.model.Outcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** What the rows ask for, shared by Cart and Orders; the menu and the selection bar do the rest themselves. */
internal interface LinkOps {
    fun retry()
    fun open(url: String)
    fun problemShown()
}

/** Opening a link and the message to show. */
internal abstract class LinkOpsViewModel(protected val services: AppServices) : ViewModel(), LinkOps {
    val problem = MutableStateFlow<Failure?>(null)

    override fun problemShown() { problem.value = null }

    /** Only the existing opener opens anything; it refuses unsafe addresses (PARITY H04). */
    override fun open(url: String) {
        val outcome = services.opener.open(url, OpenWith.AUTO)
        if (outcome is Outcome.Failed) problem.value = outcome.reason
    }

    /** Runs [block] off the screen's call; a storage error becomes a message, a cancel stays a cancel. */
    protected fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem.value = Failure.STORAGE
            }
        }
    }
}
