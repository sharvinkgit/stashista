package com.stashista.core.model.fake

import com.stashista.core.model.Outcome
import com.stashista.core.model.PlainExport
import com.stashista.core.model.PlainFormat
import com.stashista.core.model.PlainImport
import com.stashista.core.model.PlainLinks
import kotlinx.coroutines.flow.MutableStateFlow

/** Records what was asked. [read] answers with [preview]. */
class FakePlainLinks : PlainLinks {
    override val state = MutableStateFlow<PlainImport>(PlainImport.Idle)
    var plan = PlainExport(0, 0, emptyList())
    var preview: PlainImport = PlainImport.Preview(0, 0, 0)
    val calls = mutableListOf<String>()

    override suspend fun exportPlan() = plan

    override suspend fun export(target: String, format: PlainFormat): Outcome<Int> {
        calls += "export $target $format"
        return Outcome.Ok(plan.links)
    }

    override fun read(source: String) {
        calls += "read $source"
        state.value = preview
    }

    override fun add() {
        calls += "add"
    }

    override fun clear() {
        state.value = PlainImport.Idle
    }
}
