package com.stashista.core.model.shelf

/** General words, written by us, that suggest at most 2 tags for a text. */
object TagHints {
    private fun table(vararg rows: Pair<String, String>) = rows.map { (tag, words) -> tag to words.split(' ').toSet() }

    private val TYPE_WORDS = table(
        "Saree" to "saree sari",
        "Kurta" to "kurta kurti",
        "Set" to "coord",
        "Shoes" to "shoe sneaker footwear sandal heel boot",
        "T-shirt" to "tshirt",
        "Makeup" to "makeup lipstick mascara foundation kajal eyeliner",
        "Skincare" to "skincare serum moisturizer sunscreen facewash",
        "Lamp" to "lamp lantern",
        "Decor" to "decor curtain cushion vase",
        "Audio" to "headphone earbud earphone speaker soundbar",
        "Tech" to "phone smartphone laptop tablet smartwatch charger keyboard gadget tech",
        "Kitchen" to "kitchen cookware pan cooker mixer",
        "Storage" to "storage organizer organiser rack shelf",
        "Study" to "study notebook stationery",
        "Bottle" to "bottle flask",
        "Bedroom" to "bedroom bedsheet pillow mattress",
        "Bathroom" to "bathroom towel shower",
        "Fitness" to "workout gym fitness dumbbell exercise",
        "Yoga" to "yoga",
    )

    private val OCCASION_WORDS = table(
        "Party" to "party",
        "Festive" to "festive festival diwali navratri",
        "Daily" to "daily everyday",
        "Gift" to "gift gifting",
        "Winter" to "winter woollen sweater",
        "Travel" to "travel trip luggage",
        "Office" to "office formal",
        "Puja" to "puja pooja",
        "Gym" to "gym",
    )

    /** The topics of the domain's rule tagger; used on every shelf. */
    private val TOPIC_WORDS = table(
        "Recipes" to "recipe cooking cook pasta cake curry biryani baking dessert food snack breakfast dinner",
        "Fitness" to "workout gym fitness yoga exercise abs cardio pilate squat",
        "Travel" to "travel trip hotel flight itinerary beach trek tourism vacation",
        "Fashion" to "dress shirt tshirt kurta saree sari jean fashion outfit jacket skirt lehenga hoodie top",
        "Beauty" to "lipstick makeup serum skincare beauty foundation mascara moisturizer sunscreen perfume",
        "Tech" to "phone smartphone laptop headphone earbud earphone tech gadget smartwatch tablet charger keyboard",
        "Finance" to "invest investing stock finance money crypto mutual fund tax budget saving",
        "Music" to "song music album lyric playlist guitar piano",
        "Education" to "tutorial course learn lesson exam study lecture",
        "Programming" to "programming coding code developer kotlin python javascript android api github",
        "Home" to "decor furniture sofa interior kitchen bedroom lamp curtain",
        "Shoes" to "shoe sneaker footwear sandal heel boot",
        "Comedy" to "funny comedy meme prank joke",
        "Pets" to "dog cat puppy kitten pet",
    )

    /** Every tag the app can suggest; each needs its words in :core:ui. */
    val all: Set<String> = (TYPE_WORDS + OCCASION_WORDS + TOPIC_WORDS).map { it.first }.toSet()
    val types: Set<String> = TYPE_WORDS.map { it.first }.toSet()
    val occasions: Set<String> = OCCASION_WORDS.map { it.first }.toSet()

    private val SHOPPING_WORDS = (TYPE_WORDS + OCCASION_WORDS + TOPIC_WORDS).distinctBy { it.first }
    private val OTHER_WORDS = TOPIC_WORDS.filter { it.first != "Shoes" }

    private val SEPARATORS = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private val TSHIRT = Regex("""\bt[- ]shirt""")

    fun forText(shelf: Shelf, text: String): List<String> {
        val words = text.take(5_000).lowercase().replace(TSHIRT, "tshirt").split(SEPARATORS).toSet()
        return (if (shelf == Shelf.SHOPPING) SHOPPING_WORDS else OTHER_WORDS)
            .map { (tag, keys) -> tag to keys.count { it in words || "${it}s" in words || "${it}es" in words } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second } // stable: table order decides ties
            .take(2)
            .map { it.first }
    }
}
