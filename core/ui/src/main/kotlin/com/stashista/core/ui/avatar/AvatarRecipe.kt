package com.stashista.core.ui.avatar

import org.json.JSONObject

/** One drawn avatar: an index per part. Stored as JSON in `AppSettings.avatar`; no picture file is involved. */
data class AvatarRecipe(
    val face: Int = 0,
    val skin: Int = 2,
    val hair: Int = 0,
    val hairColor: Int = 0,
    val accessory: Int = 0,
    val background: Int = 0,
)

/** `{"v":1,"face":0,"skin":2,"hair":0,"hairColor":0,"acc":0,"bg":0}` */
fun AvatarRecipe.toJson(): String = JSONObject()
    .put("v", VERSION).put("face", face).put("skin", skin).put("hair", hair)
    .put("hairColor", hairColor).put("acc", accessory).put("bg", background)
    .toString()

/** Null for null, bad JSON or a version other than 1. An index out of range becomes that part's default. */
fun avatarRecipeOf(json: String?): AvatarRecipe? {
    if (json.isNullOrBlank()) return null
    val o = try { JSONObject(json) } catch (_: org.json.JSONException) { return null }
    if (o.optInt("v", -1) != VERSION) return null
    val d = AvatarRecipe()
    fun pick(key: String, count: Int, default: Int): Int = o.optInt(key, default).takeIf { it in 0 until count } ?: default
    return AvatarRecipe(
        face = pick("face", AvatarParts.FACES, d.face),
        skin = pick("skin", AvatarParts.SKINS, d.skin),
        hair = pick("hair", AvatarParts.HAIRS, d.hair),
        hairColor = pick("hairColor", AvatarParts.HAIR_COLORS, d.hairColor),
        accessory = pick("acc", AvatarParts.ACCESSORIES, d.accessory),
        background = pick("bg", AvatarParts.BACKGROUNDS, d.background),
    )
}

private const val VERSION = 1
