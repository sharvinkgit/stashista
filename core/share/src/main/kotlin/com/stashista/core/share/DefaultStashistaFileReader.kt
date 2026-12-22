package com.stashista.core.share

import android.graphics.BitmapFactory
import android.util.JsonReader
import android.util.JsonToken
import com.stashista.core.model.FolderNormalizer
import com.stashista.core.model.Decoded
import com.stashista.core.model.ImportError
import com.stashista.core.model.SharedCreator
import com.stashista.core.model.SharedLink
import com.stashista.core.model.SharedPrice
import com.stashista.core.model.SharedProfile
import com.stashista.core.model.StagedImport
import com.stashista.core.model.StashistaFileReader
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.time.LocalDate
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Reads a `.stashista` file of a stranger into a staging database in [stagingDir] (SECURITY_PLAN 3.3). A link that is not a web
 * link is skipped and counted; anything wrong in the structure refuses the whole file and leaves nothing behind.
 */
class DefaultStashistaFileReader(private val stagingDir: () -> File) : StashistaFileReader {

    override suspend fun read(input: InputStream): Decoded<StagedImport> = withContext(Dispatchers.IO) {
        var staging: StagingDatabase? = null
        var kept = false
        try {
            headerError(input)?.let { return@withContext Decoded.Failed(it) }
            val guarded = JsonGuardInputStream(SingleGzipInputStream(input), alive = { ensureActive() })
            guarded.use {
                val token = UUID.randomUUID().toString()
                val database = StagingDatabase(File(stagingDir().apply { mkdirs() }, "$token.db")).also { staging = it }
                val staged = parse(guarded, token, database)
                kept = staged != null
                if (staged == null) Decoded.Failed(ImportError.NOTHING_USABLE) else Decoded.Ok(staged)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GuardTripped) {
            Decoded.Failed(e.error)
        } catch (_: Exception) { // broken gzip, UTF-8 or JSON, or a rule below; nothing is logged, the text is a stranger's
            Decoded.Failed(ImportError.DAMAGED)
        } finally {
            if (!kept) staging?.delete()
        }
    }

    private fun headerError(input: InputStream): ImportError? {
        val head = ByteArray(12)
        try {
            DataInputStream(input).readFully(head)
        } catch (_: EOFException) {
            return ImportError.NOT_OURS
        }
        val magic = head.copyOf(8)
        val version = (head[8].toInt() and 0xFF shl 8) or (head[9].toInt() and 0xFF)
        return when {
            magic.contentEquals(StashistaFormat.BACKUP_MAGIC) -> ImportError.IS_A_BACKUP
            !magic.contentEquals(StashistaFormat.MAGIC) -> ImportError.NOT_OURS
            version > StashistaFormat.VERSION -> ImportError.NEWER_VERSION
            version < StashistaFormat.VERSION || head[10].toInt() != 0 || head[11].toInt() != 0 -> ImportError.DAMAGED
            else -> null
        }
    }

    /** Null = nothing usable. Anything broken throws. */
    private fun parse(input: InputStream, token: String, database: StagingDatabase): SqliteStagedImport? {
        var kind: String? = null
        var id: String? = null
        var owner: String? = null
        var name: String? = null
        var about: String? = null
        var date: String? = null
        var photo: String? = null
        var folders: List<String>? = null
        var added = 0
        var skipped = 0

        val json = JsonReader(InputStreamReader(input, Charsets.UTF_8.newDecoder())) // both strict: they throw on bad input
        json.eachField(StashistaFormat.MAX_NAMES) { field ->
            when (field) {
                "kind" -> kind = json.string()
                "id" -> id = json.string()
                "owner" -> owner = json.string()
                "name" -> name = json.string()
                "about" -> about = json.string()
                "date" -> date = json.string()
                "photo" -> photo = json.string()
                "folders" -> folders = json.folders()
                "links" -> {
                    val paths = checkNotNull(folders) // they come first
                    var pathText = 0L
                    database.fill { add ->
                        json.beginArray()
                        while (json.hasNext()) {
                            if (added + skipped == StashistaFormat.MAX_LINKS) throw GuardTripped(ImportError.TOO_LARGE)
                            val link = json.link(paths) { places ->
                                pathText += places.sumOf { paths[it].length }
                                if (pathText > StashistaFormat.MAX_PATH_TEXT) throw GuardTripped(ImportError.TOO_LARGE)
                            }
                            if (link == null) skipped++ else { add(link.first, link.second); added++ }
                        }
                        json.endArray()
                    }
                }
                else -> json.skipValue() // written by a later app
            }
        }
        check(json.peek() == JsonToken.END_DOCUMENT && input.read() == -1)

        val library = when (kind) { "library" -> true; "profile" -> false; else -> error("kind") }
        val profile = SharedProfile(
            library = library,
            id = checkNotNull(id).also { check(StashistaFormat.ID.matches(it)) },
            owner = TextSafety.clean(owner, StashistaFormat.MAX_OWNER).also { check(it.isNotEmpty()) },
            name = if (library) null else TextSafety.clean(name, StashistaFormat.MAX_NAME).also { check(it.isNotEmpty()) },
            about = if (library) null else TextSafety.clean(about, StashistaFormat.MAX_ABOUT).ifEmpty { null },
            date = checkNotNull(date).also { check(StashistaFormat.DATE.matches(it)); LocalDate.parse(it) },
            photoJpeg = if (library) null else photo?.let(::photoOf),
        )
        val paths = folders.orEmpty()
        if (added == 0 && paths.isEmpty()) return null
        return SqliteStagedImport(token, profile, added, skipped, paths, database)
    }

    /** Full paths. A parent must come before its child, so loops cannot exist. */
    private fun JsonReader.folders(): List<String> {
        val paths = ArrayList<String>()
        val seen = HashSet<String>()
        beginArray()
        while (hasNext()) {
            if (paths.size == StashistaFormat.MAX_FOLDERS) throw GuardTripped(ImportError.TOO_LARGE)
            var n: String? = null
            var p: Int? = null
            eachField(StashistaFormat.MAX_NAMES) { field ->
                when (field) {
                    "n" -> n = string()
                    "p" -> p = int()
                    else -> skipValue()
                }
            }
            val name = TextSafety.clean(n, StashistaFormat.MAX_NAME)
            val parent = checkNotNull(p)
            check(name.isNotEmpty() && '/' !in name && parent in -1 until paths.size)
            fun under(folder: String) = if (parent < 0) folder else "${paths[parent]}/$folder"
            val path = under(FolderNormalizer.stripHidden(name).ifBlank { name })
            // Twins are judged as written: two names that differ by a hidden character do not refuse the file.
            check(path.count { it == '/' } < StashistaFormat.MAX_LEVELS && seen.add(under(name).lowercase()))
            paths += path
        }
        endArray()
        return paths
    }

    /** The link and the numbers of its folders; null = not a link we open. [onPlaces] may refuse the file. */
    private inline fun JsonReader.link(paths: List<String>, onPlaces: (List<Int>) -> Unit): Pair<SharedLink, List<Int>>? {
        var u: String? = null
        var k: String? = null
        var t: String? = null
        var d: String? = null
        var places = emptyList<Int>()
        var s: String? = null
        var price: SharedPrice? = null
        var by: SharedCreator? = null
        var img: String? = null
        eachField(StashistaFormat.MAX_NAMES) { field ->
            when (field) {
                "u" -> u = string()
                "k" -> k = string()
                "t" -> t = string()
                "d" -> d = string()
                "f" -> places = places(paths.size)
                "s" -> s = string()
                "price" -> price = price()
                "by" -> by = creator()
                "img" -> img = string()
                else -> skipValue()
            }
        }
        onPlaces(places)
        val url = u?.let(UrlSafety::parse)?.url ?: return null
        val category = StashistaFormat.TYPES.entries.firstOrNull { it.value == k }?.key ?: return null
        val link = SharedLink(
            url = url,
            title = TextSafety.clean(t, StashistaFormat.MAX_TITLE),
            description = TextSafety.clean(d, StashistaFormat.MAX_DESCRIPTION),
            category = category,
            folders = places.map(paths::get),
            siteName = TextSafety.clean(s, StashistaFormat.MAX_NAME).ifEmpty { null },
            price = price,
            creator = by,
            imageUrl = img?.let(UrlSafety::parse)?.url,
        )
        return link to places
    }

    private fun JsonReader.places(folders: Int): List<Int> {
        val places = LinkedHashSet<Int>()
        var count = 0
        beginArray()
        while (hasNext()) {
            val place = int()
            check(++count <= StashistaFormat.MAX_FOLDERS_PER_LINK && place in 0 until folders)
            places += place
        }
        endArray()
        return places.toList()
    }

    private fun JsonReader.price(): SharedPrice? {
        var now: String? = null
        var was: String? = null
        var currency: String? = null
        var sold = false
        var approx = false
        eachField(StashistaFormat.MAX_NAMES) { field ->
            when (field) {
                "now" -> now = string()
                "was" -> was = string()
                "cur" -> currency = string()
                "sold" -> sold = nextBoolean()
                "approx" -> approx = nextBoolean()
                else -> skipValue()
            }
        }
        val good = now?.let(StashistaFormat::isAmount) == true && was?.let(StashistaFormat::isAmount) != false &&
            currency?.let(StashistaFormat.CURRENCY::matches) != false
        return if (good) SharedPrice(now, was, currency, sold, approx) else null
    }

    private fun JsonReader.creator(): SharedCreator? {
        var site: String? = null
        var handle: String? = null
        eachField(StashistaFormat.MAX_NAMES) { field ->
            when (field) {
                "site" -> site = string()
                "handle" -> handle = string()
                else -> skipValue()
            }
        }
        val goodSite = site?.takeIf { it in StashistaFormat.CREATOR_SITES } ?: return null
        return handle?.takeIf(StashistaFormat.HANDLE::matches)?.let { SharedCreator(goodSite, it) }
    }

    /** Only its size is looked at here. PhotoSanitizer must redraw the picture before it is shown or kept. */
    private fun photoOf(base64: String): ByteArray? {
        val bytes = try {
            Base64.getDecoder().decode(base64)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (bytes.size > StashistaFormat.MAX_PHOTO || !StashistaFormat.isJpeg(bytes)) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sides = 1..StashistaFormat.MAX_PHOTO_SIDE
        return bytes.takeIf { bounds.outWidth in sides && bounds.outHeight in sides }
    }
}
