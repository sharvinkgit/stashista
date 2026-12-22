// Stashista. Created by Kandregula Sharvin. Authorship fingerprint: sha256:b1263f346d2a398bf9fb0d81ecd0af46b9d85a3f4798d5665896ff5ee4ab2ba2
package com.stashista.core.share

import com.stashista.core.model.PlainError
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** One link of a plain file, as written there: nothing is checked yet. */
internal data class PlainEntry(val address: String, val name: String, val tags: List<String>)

internal class PlainReadException(val error: PlainError) : Exception()

/** Bookmarks HTML (the Netscape format) and CSV. Both readers go once through the text, whatever is in it. */
internal object PlainFormats {
    const val MAX_BYTES = 5 * 1024 * 1024
    const val MAX_LINKS = 5_000
    private const val MAX_TEXT = 10_000 // of one name, address or cell; the rest is dropped
    private const val MAX_DEPTH = 100
    private const val MAX_CELLS = 50

    fun writeHtml(entries: List<PlainEntry>, out: Appendable) {
        out.append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        out.append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
        out.append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
        for (e in entries) {
            out.append("    <DT><A HREF=\"").append(escape(e.address)).append('"')
            // Commas separate tags here (Firefox reads them; Chrome skips the attribute).
            if (e.tags.isNotEmpty()) out.append(" TAGS=\"").append(escape(e.tags.joinToString(",") { it.replace(',', ' ') })).append('"')
            out.append('>').append(escape(e.name)).append("</A>\n")
        }
        out.append("</DL><p>\n")
    }

    fun writeCsv(entries: List<PlainEntry>, out: Appendable) {
        out.append('\uFEFF').append("\"name\",\"address\",\"tags\"\r\n")
        for (e in entries) {
            val tags = e.tags.joinToString("; ") { it.replace(';', ' ').replace(',', ' ') }
            out.append(cell(e.name)).append(',').append(cell(e.address)).append(',').append(cell(tags)).append("\r\n")
        }
    }

    /** A spreadsheet runs a cell that starts like a formula; an apostrophe in front makes it plain text. */
    private fun cell(text: String): String {
        val safe = if (text.isNotEmpty() && text[0] in FORMULA) "'$text" else text
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }

    private const val FORMULA = "=+-@\t\r"

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace('\r', ' ').replace('\n', ' ')

    fun read(bytes: ByteArray): List<PlainEntry> {
        if (bytes.size > MAX_BYTES) throw PlainReadException(PlainError.TOO_LARGE)
        val text = decode(bytes)
        return if (text.trimStart().startsWith("<")) readHtml(text) else readCsv(text)
    }

    /** UTF-8, UTF-16 with its mark, else the old Western code page that some spreadsheets still write. */
    private fun decode(bytes: ByteArray): String {
        fun starts(a: Int, b: Int) = bytes.size >= 2 && bytes[0] == a.toByte() && bytes[1] == b.toByte()
        if (starts(0xFF, 0xFE) || starts(0xFE, 0xFF)) return String(bytes, Charsets.UTF_16)
        val text = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString() // strict: bad bytes throw
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
        return text.removePrefix("\uFEFF")
    }

    private fun List<String>.trimmed() = map { it.trim() }.filter { it.isNotEmpty() }

    private fun MutableList<PlainEntry>.addLink(entry: PlainEntry) {
        if (size >= MAX_LINKS) throw PlainReadException(PlainError.TOO_LARGE)
        add(entry)
    }

    private class Tag(val name: String, val attributes: Map<String, String>)

    /** The folders a browser makes itself: they say nothing about a link. */
    private val BROWSER_FOLDERS = setOf(
        "bookmarks", "bookmarks bar", "other bookmarks", "mobile bookmarks", "bookmarks toolbar", "bookmarks menu",
        "favorites", "favorites bar", "favourites", "favourites bar", "imported",
    )

    private fun readHtml(text: String): List<PlainEntry> {
        val links = ArrayList<PlainEntry>()
        val folders = ArrayList<String?>() // one per open <DL>
        var tooDeep = 0
        var heading: String? = null // the last <H3>, which names the next <DL>
        var open: Tag? = null // the <A> or <H3> whose words are being read
        val words = StringBuilder()

        fun close() {
            val tag = open ?: return
            open = null
            val said = unescape(words.toString()).trim()
            words.setLength(0)
            if (tag.name == "h3") {
                val generic = said.lowercase() in BROWSER_FOLDERS || "personal_toolbar_folder" in tag.attributes ||
                    "unfiled_bookmarks_folder" in tag.attributes
                heading = said.takeUnless { generic }
                return
            }
            val own = tag.attributes["tags"]?.let { unescape(it).split(',') }.orEmpty()
            links.addLink(PlainEntry(unescape(tag.attributes["href"] ?: return), said, folders.filterNotNull() + own.trimmed()))
        }

        var i = 0
        while (i < text.length) {
            val lt = text.indexOf('<', i).let { if (it < 0) text.length else it }
            if (open != null) words.append(text, i, minOf(lt, i + maxOf(0, MAX_TEXT - words.length)))
            if (lt >= text.length) break
            if (text.startsWith("<!--", lt)) {
                val end = text.indexOf("-->", lt + 4)
                i = if (end < 0) text.length else end + 3
                continue
            }
            var p = lt + 1
            val closing = p < text.length && text[p] == '/'
            if (closing) p++
            val nameStart = p
            while (p < text.length && text[p].isLetterOrDigit()) p++
            val name = text.substring(nameStart, minOf(p, nameStart + 16)).lowercase()
            val attributes = HashMap<String, String>()
            i = readAttributes(text, p, if (name == "a" || name == "h3") attributes else null)
            when {
                name == "a" || name == "h3" -> {
                    close()
                    if (!closing) open = Tag(name, attributes)
                }
                name == "dl" -> {
                    close()
                    if (!closing) {
                        if (folders.size < MAX_DEPTH) folders.add(heading) else tooDeep++
                        heading = null
                    } else if (tooDeep > 0) {
                        tooDeep--
                    } else {
                        folders.removeLastOrNull()
                    }
                }
                name == "dt" || name == "dd" -> close()
            }
        }
        close()
        return links
    }

    private val WANTED = setOf("href", "tags", "personal_toolbar_folder", "unfiled_bookmarks_folder")

    /**
     * From [from] to after the tag's '>'. A broken tag ends at the next '<', and a quote ends with its line, so one missing
     * quote cannot swallow the file.
     */
    private fun readAttributes(text: String, from: Int, into: MutableMap<String, String>?): Int {
        var p = from
        while (p < text.length) {
            val c = text[p]
            if (c == '>') return p + 1
            if (c == '<') return p
            if (c.isWhitespace() || c == '/' || c == '=' || c == '"' || c == '\'') {
                p++
                continue
            }
            val nameStart = p
            while (p < text.length && !text[p].isWhitespace() && text[p] !in "=<>/\"'") p++
            val name = if (p - nameStart <= 32) text.substring(nameStart, p).lowercase() else ""
            while (p < text.length && text[p].isWhitespace()) p++
            var start = p
            var end = p
            if (p < text.length && text[p] == '=') {
                p++
                while (p < text.length && text[p].isWhitespace()) p++
                val quote = if (p < text.length && (text[p] == '"' || text[p] == '\'')) text[p] else null
                if (quote != null) {
                    start = ++p
                    while (p < text.length && text[p] != quote && text[p] != '\n') p++
                    end = p
                    if (p < text.length) p++
                } else {
                    start = p
                    while (p < text.length && !text[p].isWhitespace() && text[p] != '>' && text[p] != '<') p++
                    end = p
                }
            }
            if (into != null && name in WANTED) into[name] = text.substring(start, minOf(end, start + MAX_TEXT))
        }
        return p
    }

    private val ENTITY = Regex("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,6});")
    private val NAMED = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ")

    private fun unescape(text: String): String = ENTITY.replace(text) { m ->
        val body = m.groupValues[1]
        if (!body.startsWith("#")) return@replace NAMED[body] ?: m.value
        val code = if (body[1] == 'x' || body[1] == 'X') body.substring(2).toInt(16) else body.substring(1).toInt()
        if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else m.value
    }

    private val ADDRESS_HEADS = setOf("address", "url", "link", "href")
    private val NAME_HEADS = setOf("name", "title")
    private val TAG_HEADS = setOf("tags", "labels", "folder", "folders")

    private fun isAddress(text: String) = text.trimStart().let {
        it.startsWith("http://", true) || it.startsWith("https://", true) || it.startsWith("www.", true)
    }

    private fun readCsv(text: String): List<PlainEntry> {
        val first = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()
        // A plain list, one address a line: nothing is split, because an address may hold a comma.
        if (isAddress(first) && '\t' !in first && ",\"" !in first && ";\"" !in first) {
            val links = ArrayList<PlainEntry>()
            text.lineSequence().filter { it.isNotBlank() }.forEach { links.addLink(PlainEntry(it.take(MAX_TEXT).trim(), "", emptyList())) }
            return links
        }
        val delimiter = listOf(',', ';', '\t').maxBy { d -> first.count { it == d } }
        val links = ArrayList<PlainEntry>()
        var columns: Triple<Int, Int, List<Int>>? = null // address, name, tags
        var headerChecked = false
        forEachRow(text, delimiter) { cells ->
            if (!headerChecked) {
                headerChecked = true
                val heads = cells.map { it.trim().lowercase() }
                val address = heads.indexOfFirst { it in ADDRESS_HEADS }
                if (address >= 0) {
                    columns = Triple(address, heads.indexOfFirst { it in NAME_HEADS }, heads.indices.filter { heads[it] in TAG_HEADS })
                    return@forEachRow
                }
            }
            val found = columns
            if (found != null) {
                val (address, name, tags) = found
                links.addLink(
                    PlainEntry(
                        cells.getOrElse(address) { "" }, cells.getOrElse(name) { "" },
                        tags.flatMap { cells.getOrElse(it) { "" }.split(';', ',', '/') }.trimmed(),
                    ),
                )
            } else {
                val address = cells.firstOrNull(::isAddress) ?: cells.first { it.isNotBlank() }
                links.addLink(PlainEntry(address, cells.firstOrNull { it.isNotBlank() && it != address }.orEmpty(), emptyList()))
            }
        }
        return links
    }

    /** Rows with at least one word in them. Quoted cells may hold the delimiter, quotes ("") and line breaks. */
    private fun forEachRow(text: String, delimiter: Char, row: (List<String>) -> Unit) {
        var cells = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0

        fun endCell() {
            // Takes back the apostrophe that [cell] puts before a formula.
            val value = if (cell.length > 1 && cell[0] == '\'' && cell[1] in FORMULA) cell.substring(1) else cell.toString()
            if (cells.size < MAX_CELLS) cells.add(value)
            cell.setLength(0)
        }

        fun endRow() {
            endCell()
            if (cells.any { it.isNotBlank() }) row(cells)
            cells = ArrayList()
        }

        while (i < text.length) {
            val c = text[i++]
            if (quoted && c == '"' && i < text.length && text[i] == '"') i++ // "" is one quote
            else if (c == '"' && (quoted || cell.isEmpty())) {
                quoted = !quoted
                continue
            } else if (!quoted && c == delimiter) {
                endCell()
                continue
            } else if (!quoted && (c == '\n' || c == '\r')) {
                endRow()
                continue
            }
            if (cell.length < MAX_TEXT) cell.append(c)
        }
        if (quoted) throw PlainReadException(PlainError.DAMAGED) // the rest of the file would be lost without a word
        endRow()
    }
}
