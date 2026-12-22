package com.stashista.core.model

import kotlinx.coroutines.flow.StateFlow

/** A bookmarks file (HTML) or a table (CSV). Neither is protected. */
enum class PlainFormat { HTML, CSV }

/** What an export would hold. [privateNames] are the links whose address may hold a private code. */
data class PlainExport(val links: Int, val leftOut: Int, val privateNames: List<String>)

enum class PlainError { TOO_LARGE, DAMAGED, NOTHING_FOUND, STORAGE }

sealed interface PlainImport {
    data object Idle : PlainImport
    data object Reading : PlainImport
    /** Nothing is written yet. */
    data class Preview(val new: Int, val alreadySaved: Int, val refused: Int) : PlainImport
    data class Adding(val done: Int, val total: Int) : PlainImport
    data class Done(val added: Int, val alreadySaved: Int, val failed: Int) : PlainImport
    data class Failed(val error: PlainError) : PlainImport
}

/** Links out to, and in from, a plain file. One per process: an import goes on when its page is left. */
interface PlainLinks {
    val state: StateFlow<PlainImport>
    suspend fun exportPlan(): PlainExport
    /** Writes to the content:// address [target]; returns how many links. */
    suspend fun export(target: String, format: PlainFormat): Outcome<Int>
    /** Reads the content:// address [source] and leaves a [PlainImport.Preview]. */
    fun read(source: String)
    /** Saves what the preview showed. */
    fun add()
    /** Forgets a preview or a result. Does nothing while links are being added. */
    fun clear()
}
