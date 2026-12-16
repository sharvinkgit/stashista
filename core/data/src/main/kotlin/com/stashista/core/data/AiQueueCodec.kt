package com.stashista.core.data

import com.stashista.core.model.AiItem
import com.stashista.core.model.LinkCategory
import org.json.JSONArray
import org.json.JSONObject

/** The `input` column of `ai_queue`: one [AiItem] as JSON. */
internal object AiQueueCodec {
    fun encode(item: AiItem): String = JSONObject()
        .put("linkId", item.linkId)
        .put("key", item.canonicalKey)
        .put("url", item.url)
        .put("title", item.title)
        .put("description", item.description)
        .put("text", item.text)
        .put("category", item.category.name)
        .put("folders", JSONArray(item.folders))
        .put("isReel", item.isReel)
        .put("wantsShopRange", item.wantsShopRange)
        .put("wantsCreator", item.wantsCreator)
        .put("userTitle", item.userTitle)
        .toString()

    fun decode(json: String): AiItem {
        val o = JSONObject(json)
        val folders = o.getJSONArray("folders")
        return AiItem(
            linkId = o.getLong("linkId"),
            canonicalKey = o.getString("key"),
            url = o.getString("url"),
            title = o.getString("title"),
            description = o.getString("description"),
            text = o.getString("text"),
            category = LinkCategory.fromName(o.getString("category")),
            folders = List(folders.length()) { folders.getString(it) },
            isReel = o.optBoolean("isReel"),
            wantsShopRange = o.optBoolean("wantsShopRange"),
            wantsCreator = o.optBoolean("wantsCreator"),
            userTitle = o.optBoolean("userTitle"),
        )
    }
}
