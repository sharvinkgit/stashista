package com.stashista.core.share

import android.util.JsonWriter
import com.stashista.core.model.LinkPrivacyScanner
import com.stashista.core.model.PriceText
import com.stashista.core.model.SharedLink
import com.stashista.core.model.SharedPrice
import com.stashista.core.model.SharedProfile
import com.stashista.core.model.StashistaFileWriter
import com.stashista.core.model.TextSafety
import com.stashista.core.model.UrlSafety
import java.io.DataOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Base64
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** More than the reader on the other phone would accept. */
internal class TooLargeToShare : IOException()

/**
 * Writes a `.stashista` file. It takes only the share types, so nothing else of the library can get in (SECURITY_PLAN 3.4).
 * The file is readable by anyone who has it. Everything written passes the rules of [DefaultStashistaFileReader]. Closes `out`.
 */
class DefaultStashistaFileWriter : StashistaFileWriter {

    /** Folders in file order, parents first. */
    private class Folders {
        val rows = ArrayList<Pair<String, Int>>() // name, place of the parent
        private val places = HashMap<String, Int>()

        private fun names(path: String) =
            path.split('/').map { TextSafety.clean(it, StashistaFormat.MAX_NAME) }.filter { it.isNotEmpty() }.take(StashistaFormat.MAX_LEVELS)

        fun add(path: String) {
            var key = ""
            var parent = -1
            for (name in names(path)) {
                key += "/" + name.lowercase()
                parent = places.getOrPut(key) { rows += name to parent; rows.lastIndex }
            }
        }

        fun placeOf(path: String): Int? = places[names(path).joinToString("") { "/" + it.lowercase() }]
    }

    override suspend fun write(profile: SharedProfile, folders: List<String>, links: Flow<SharedLink>, out: OutputStream) =
        withContext(Dispatchers.IO) {
            out.use {
                out.write(StashistaFormat.MAGIC)
                out.write(byteArrayOf(0, StashistaFormat.VERSION.toByte(), 0, 0))
                DataOutputStream(GZIPOutputStream(out)).use { counted ->
                    val json = JsonWriter(counted.bufferedWriter())
                    json.beginObject()
                    json.header(profile)
                    val tree = Folders().apply { folders.forEach(::add) }
                    if (tree.rows.size > StashistaFormat.MAX_FOLDERS) throw TooLargeToShare()
                    json.name("folders").beginArray()
                    tree.rows.forEach { (name, parent) -> json.beginObject().name("n").value(name).name("p").value(parent.toLong()).endObject() }
                    json.endArray().name("links").beginArray()
                    var count = 0
                    var pathText = 0L
                    links.collect { link ->
                        val url = UrlSafety.withoutUserInfo(LinkPrivacyScanner.cleanForSharing(link.url))?.url ?: return@collect
                        pathText += link.folders.sumOf { it.length }
                        if (++count > StashistaFormat.MAX_LINKS || pathText > StashistaFormat.MAX_PATH_TEXT) throw TooLargeToShare()
                        json.link(url, link, tree)
                    }
                    json.endArray().endObject().flush()
                    if (counted.size() > StashistaFormat.MAX_EXPANDED) throw TooLargeToShare()
                }
            }
        }

    private fun JsonWriter.header(profile: SharedProfile) {
        name("kind").value(if (profile.library) "library" else "profile")
        name("id").value(profile.id)
        name("owner").value(TextSafety.clean(profile.owner, StashistaFormat.MAX_OWNER))
        if (!profile.library) {
            text("name", profile.name, StashistaFormat.MAX_NAME)
            text("about", profile.about, StashistaFormat.MAX_ABOUT)
        }
        name("date").value(profile.date)
        val photo = profile.photoJpeg?.takeIf { !profile.library && it.size <= StashistaFormat.MAX_PHOTO }
        if (photo != null) name("photo").value(Base64.getEncoder().encodeToString(photo))
    }

    private fun JsonWriter.link(url: String, link: SharedLink, tree: Folders) {
        beginObject()
        name("u").value(url)
        name("k").value(StashistaFormat.TYPES.getValue(link.category))
        text("t", link.title, StashistaFormat.MAX_TITLE)
        text("d", link.description, StashistaFormat.MAX_DESCRIPTION)
        val places = link.folders.mapNotNull(tree::placeOf).distinct().take(StashistaFormat.MAX_FOLDERS_PER_LINK)
        if (places.isNotEmpty()) {
            name("f").beginArray()
            places.forEach { value(it.toLong()) }
            endArray()
        }
        text("s", link.siteName, StashistaFormat.MAX_NAME)
        link.price?.let { price(it) }
        link.creator?.let { creator ->
            val site = creator.site.lowercase()
            if (site in StashistaFormat.CREATOR_SITES && StashistaFormat.HANDLE.matches(creator.handle)) {
                name("by").beginObject().name("site").value(site).name("handle").value(creator.handle).endObject()
            }
        }
        link.imageUrl?.let(UrlSafety::parse)?.let { name("img").value(it.url) }
        endObject()
    }

    private fun JsonWriter.price(price: SharedPrice) {
        val now = price.now?.takeIf(StashistaFormat::isAmount) ?: return
        name("price").beginObject().name("now").value(now)
        price.was?.takeIf(StashistaFormat::isAmount)?.let { name("was").value(it) }
        PriceText.codeOf(price.currency)?.let { name("cur").value(it) }
        name("sold").value(price.sold).name("approx").value(price.approx).endObject()
    }

    private fun JsonWriter.text(key: String, text: String?, max: Int) {
        val clean = TextSafety.clean(text, max)
        if (clean.isNotEmpty()) name(key).value(clean)
    }
}
