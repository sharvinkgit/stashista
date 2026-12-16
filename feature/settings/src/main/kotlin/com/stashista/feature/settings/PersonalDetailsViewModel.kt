package com.stashista.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stashista.core.model.AppServices
import com.stashista.core.model.Failure
import com.stashista.core.model.Load
import com.stashista.core.model.Outcome
import com.stashista.core.model.PersonalDetails
import com.stashista.core.model.PersonalField
import com.stashista.core.ui.asLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch

internal interface PersonalDetailsActions {
    fun save(field: PersonalField, onSaved: () -> Unit = {})
    fun delete(id: Long)
    fun retry()
    fun problemShown()
}

/**
 * Personal details over [AppServices]. They are encrypted by the repository (SECURITY_PLAN); here they are never
 * logged and never put in saved state, so a draft is lost when the app is killed. That is on purpose.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class PersonalDetailsViewModel(private val services: AppServices) : ViewModel(), PersonalDetailsActions {
    private val reload = MutableStateFlow(0)
    val problem = MutableStateFlow<Failure?>(null)

    val details: StateFlow<Load<PersonalDetails>> = reload
        .flatMapLatest { services.personalDetails.observe().asLoad() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Load.Loading)

    override fun retry() { reload.update { it + 1 } }
    override fun problemShown() { problem.value = null }

    /** Only a field that passes [problemsOf] is stored. [onSaved] runs after the repository said yes. */
    override fun save(field: PersonalField, onSaved: () -> Unit) {
        if (problemsOf(field.label, field.value).isNotEmpty()) return
        launchSafely {
            when (val r = services.personalDetails.save(cleanField(field))) {
                is Outcome.Ok -> onSaved()
                is Outcome.Failed -> problem.value = r.reason
            }
        }
    }

    override fun delete(id: Long) = launchSafely { services.personalDetails.delete(id) }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem.value = Failure.STORAGE // never e.message: it could carry a value
            }
        }
    }
}
