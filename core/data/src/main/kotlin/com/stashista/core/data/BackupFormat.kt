package com.stashista.core.data

import com.stashista.core.model.BackupContentException
import com.stashista.core.model.BackupError
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/**
 * The plain content of a backup: one JSON object per line. The first is the header, the last `{"t":"end"}`, every other
 * names its table in `t`. Secrets come first, so they are sealed before the one transaction starts.
 *
 * Reading checks every limit while it reads, and the types of every known field. Unknown fields and record types are
 * ignored; a higher [SCHEMA] is refused.
 */
internal object BackupFormat {
    const val SCHEMA = 1
    private const val NAME = "linknest"
    private const val MAX_LINE = 4 * 1024 * 1024
    private const val MAX_BYTES = 1L shl 30
    private const val MAX_DEPTH = 6

    const val LINK = "link"
    private const val END = "end"

    /** Field name and type: s text, i whole number, d number, b true/false, a list, o object; `?` = may be missing. */
    fun spec(text: String): Map<String, String> = text.split(' ').associate { it.substringBefore(':') to it.substringAfter(':') }

    /** One record per table row; the names are the column names. Links have their own two shapes, see [LINK_FIELDS]. */
    val TABLES: Map<String, Map<String, String>> = mapOf(
        "personal_details" to spec("label:s value:s type:s sort_order:i"),
        "api_keys" to spec("provider:s nickname:s secret:s enabled:i sort_order:i state:s created_at:i"),
        "settings" to spec("name:s value:s photo:s?"),
        "folders" to spec("path:s origin:s created_at:i"),
        "creators" to spec(
            "id:s platform:s handle:s display_name:s? profile_url:s avatar_url:s? followers:i? bio_links:s person_id:i? updated_at:i",
        ),
        "creator_matches" to spec("a_id:s b_id:s strength:s answer:s? updated_at:i"),
        "creator_sites" to spec("creator_id:s url:s domain:s kind:s added_by_user:i checked_at:i"),
        "site_prices" to spec("domain:s min_price:d max_price:d currency:s? source:s approximate:i updated_at:i"),
        "my_profiles" to spec("id:i share_id:s name:s about:s created_at:i photo:s?"),
        "my_profile_links" to spec("profile_id:i link_id:i added_at:i"),
        "removed_links" to spec("link:o removed_at:i profiles:a"),
        "saved_profiles" to spec("id:i kind:s share_id:s owner_name:s name:s? about:s? title:s shared_on:s received_at:i photo:s?"),
        "saved_folders" to spec("profile_id:i path:s"),
        "saved_links" to spec(
            "profile_id:i url:s title:s description:s category:s folders:s site_name:s? price_now:s? price_was:s? " +
                "price_currency:s? sold_out:i price_approx:i creator_site:s? creator_handle:s? image_url:s?",
        ),
        "history" to spec("url:s title:s visited_at:i"),
        "pending" to spec("url:s title:s? folder_path:s? added_at:i attempts:i last_error:s? extras:s?"),
    )

    /** The fields of [RemovedSql.encode], for a saved link and for a removed one. */
    val LINK_FIELDS = spec(
        "id:i url:s canonicalKey:s title:s description:s imageUrl:s? faviconUrl:s? domain:s category:s folderPath:s " +
            "socialApp:s? creatorId:s? isImage:b price:s? originalPrice:s? priceApprox:b soldOut:b inCart:b isOrder:b " +
            "orderedAt:i? categoryLocked:b titleLocked:b userSorted:b aiSortedAt:i? createdAt:i updatedAt:i kind:s detail:s " +
            "favourite:b seenAt:i? durationSec:i? brand:s? creatorName:s? tags:a",
    )
    private val TAG_FIELDS = spec("path:s source:s at:i")

    /** Most records of one kind. */
    private val MAX_ROWS = mapOf(
        "personal_details" to 500, "api_keys" to 100, "settings" to 200, "folders" to 50_000, LINK to 100_000,
        "removed_links" to 100_000, "my_profiles" to 100, "saved_profiles" to 1_000, "history" to 10_000, "pending" to 20_000,
    )
    private const val MAX_OTHER = 200_000

    private class Counter {
        private val rows = HashMap<String, Int>()
        private var bytes = 0L

        fun add(type: String, size: Int) {
            bytes += size
            val n = (rows[type] ?: 0) + 1
            rows[type] = n
            // A type this version does not know still counts, under one name, so made-up names cannot fill the map.
            if (bytes > MAX_BYTES || size > MAX_LINE || n > (MAX_ROWS[type] ?: MAX_OTHER)) fail(BackupError.TOO_LARGE)
        }
    }

    /** Applies the read limits while writing, so the app never makes a backup it cannot read. */
    class Writer(private val out: OutputStream) {
        private val counter = Counter()

        fun header() = write(JSONObject().put("t", "backup").put("format", NAME).put("schema", SCHEMA), "backup")
        fun row(type: String, row: JSONObject) = write(row.put("t", type), type)
        fun end() {
            write(JSONObject().put("t", END), END)
            out.flush()
        }

        private fun write(o: JSONObject, type: String) {
            val line = o.toString().toByteArray(Charsets.UTF_8)
            counter.add(type, line.size)
            out.write(line)
            out.write('\n'.code)
        }
    }

    class Record(val type: String, val o: JSONObject)

    class Reader(private val input: InputStream) {
        private val counter = Counter()
        private val buffer = ByteArray(64 * 1024)
        private var from = 0
        private var to = 0
        private val line = ByteArrayOutputStream()
        private var ended = false

        /** Reads the header. Call once, first. */
        fun header() {
            val o = parse() ?: fail(BackupError.NOT_A_BACKUP)
            if (o.opt("t") != "backup" || o.opt("format") != NAME) fail(BackupError.NOT_A_BACKUP)
            val schema = o.opt("schema") as? Int ?: fail(BackupError.DAMAGED)
            if (schema > SCHEMA) fail(BackupError.NEWER_VERSION)
        }

        /** The next checked record of a known type. Null after the end mark, and only if nothing follows it. */
        fun next(): Record? {
            while (!ended) {
                val o = parse() ?: fail(BackupError.DAMAGED) // cut off before the end mark
                val type = o.opt("t") as? String ?: fail(BackupError.DAMAGED)
                if (type == END) {
                    if (read() >= 0) fail(BackupError.DAMAGED)
                    ended = true
                } else if (type == LINK) {
                    checkLink(o)
                    return Record(type, o)
                } else {
                    val spec = TABLES[type] ?: continue
                    check(o, spec)
                    if (type == "removed_links") checkLink(o.getJSONObject("link"))
                    return Record(type, o)
                }
            }
            return null
        }

        private fun checkLink(o: JSONObject) {
            check(o, LINK_FIELDS)
            val tags = o.getJSONArray("tags")
            if (tags.length() > 500) fail(BackupError.TOO_LARGE)
            for (i in 0 until tags.length()) check(tags.getJSONObject(i), TAG_FIELDS)
        }

        private fun check(o: JSONObject, spec: Map<String, String>) {
            for ((name, type) in spec) {
                val value = o.opt(name)
                if (value == null) {
                    if (type.endsWith('?')) continue
                    fail(BackupError.DAMAGED)
                }
                val right = when (type[0]) {
                    's' -> value is String
                    'i' -> value is Int || value is Long
                    'd' -> value is Number
                    'b' -> value is Boolean
                    'a' -> value is JSONArray
                    else -> value is JSONObject
                }
                if (!right) fail(BackupError.DAMAGED)
            }
        }

        private fun read(): Int {
            if (from == to) {
                var n = 0
                while (n == 0) n = input.read(buffer)
                if (n < 0) return -1
                from = 0
                to = n
            }
            return buffer[from++].toInt() and 0xFF
        }

        private fun parse(): JSONObject? {
            line.reset()
            var depth = 0
            var quoted = false
            var escaped = false
            while (true) {
                val b = read()
                if (b < 0) return null // every line ends with a line break
                if (b == '\n'.code) break
                if (line.size() >= MAX_LINE) fail(BackupError.TOO_LARGE)
                line.write(b)
                // The parser calls itself for each level, so the depth is checked before it runs.
                if (quoted) {
                    if (escaped) escaped = false else if (b == '\\'.code) escaped = true else if (b == '"'.code) quoted = false
                } else if (b == '"'.code) {
                    quoted = true
                } else if (b == '\''.code || b == '/'.code || b == '#'.code) {
                    fail(BackupError.DAMAGED) // the parser's other quotes and comments could hide brackets from this count
                } else if (b == '{'.code || b == '['.code) {
                    if (++depth > MAX_DEPTH) fail(BackupError.DAMAGED)
                } else if (b == '}'.code || b == ']'.code) {
                    depth--
                }
            }
            return try {
                val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(line.toByteArray())).toString()
                JSONObject(text).also { counter.add((it.opt("t") as? String)?.takeIf { t -> t == LINK || t in TABLES } ?: "?", line.size()) }
            } catch (e: CharacterCodingException) {
                fail(BackupError.DAMAGED)
            } catch (e: JSONException) {
                fail(BackupError.DAMAGED)
            }
        }
    }

    fun fail(error: BackupError): Nothing = throw BackupContentException(error)
}
