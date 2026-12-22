package com.stashista.core.ui

import androidx.compose.ui.graphics.vector.ImageVector
import com.stashista.core.designsystem.StashistaIcons

/** Words that pick a folder's icon. Whole words only, case ignored; English, plus common Hindi and Marathi words in Latin letters. */
private val folderIconGroups: List<Pair<ImageVector, List<String>>> = listOf(
    StashistaIcons.Food to listOf("food", "foods", "recipe", "recipes", "cook", "cooking", "pasta", "bake", "baking", "dessert", "snack", "snacks", "meal", "meals", "kitchen", "khana", "bhojan", "rasoi", "jevan"),
    StashistaIcons.Cup to listOf("drink", "drinks", "coffee", "tea", "chai", "cocktail", "juice", "lassi"),
    StashistaIcons.Plane to listOf("travel", "trip", "trips", "vacation", "holiday", "holidays", "beach", "hotel", "flight", "tour", "yatra", "safar", "pravas"),
    StashistaIcons.Music to listOf("music", "song", "songs", "playlist", "dance", "gaana", "gaane", "sangeet", "geet"),
    StashistaIcons.Shirt to listOf("fashion", "outfit", "outfits", "cloth", "clothes", "dress", "style", "shoe", "shoes", "kapde", "kapda", "saree", "kurta"),
    StashistaIcons.Flower to listOf("beauty", "makeup", "skincare", "skin", "hair", "nail", "nails", "salon"),
    StashistaIcons.Dumbbell to listOf("fitness", "workout", "gym", "yoga", "sport", "sports", "exercise", "health", "vyayam"),
    StashistaIcons.Code to listOf("tech", "technology", "code", "coding", "programming", "software", "gadget", "gadgets", "computer", "laptop", "app", "apps"),
    StashistaIcons.Book to listOf("book", "books", "read", "reading", "novel", "novels", "library", "kitab", "pustak"),
    StashistaIcons.Home to listOf("home", "homes", "decor", "interior", "furniture", "garden", "diy", "craft", "crafts", "ghar", "makan"),
    StashistaIcons.Paw to listOf("pet", "pets", "dog", "dogs", "cat", "cats", "animal", "animals", "puppy", "kutta", "billi"),
    StashistaIcons.Newspaper to listOf("news", "article", "articles", "blog", "blogs", "press", "akhbar", "batmya"),
    StashistaIcons.Palette to listOf("art", "design", "drawing", "paint", "painting", "photo", "photos", "photography", "chitra", "kala"),
    StashistaIcons.Film to listOf("movie", "movies", "film", "films", "tv", "series", "anime"),
    StashistaIcons.Graduation to listOf("study", "studies", "learn", "learning", "course", "courses", "school", "education", "tutorial", "tutorials", "college", "exam", "exams", "padhai", "abhyas"),
    StashistaIcons.Person to listOf("baby", "babies", "kid", "kids", "parent", "parents", "mummy", "papa", "bachche"),
    StashistaIcons.Gift to listOf("gift", "gifts", "wishlist", "birthday", "wedding", "party", "shaadi", "bhet"),
    StashistaIcons.Coin to listOf("money", "finance", "invest", "investment", "budget", "bank", "paisa", "paise", "bachat", "rupees", "loan"),
    StashistaIcons.Controller to listOf("game", "games", "gaming", "gamer", "khel"),
    StashistaIcons.Smile to listOf("funny", "meme", "memes", "humor", "humour", "comedy", "joke", "jokes", "mazaak"),
    StashistaIcons.Heart to listOf("love", "date", "dating", "relationship", "romance", "pyaar", "prem"),
    StashistaIcons.Briefcase to listOf("job", "jobs", "work", "career", "careers", "office", "naukri", "kaam", "business"),
)

private val folderIconByWord: Map<String, ImageVector> =
    folderIconGroups.flatMap { (icon, words) -> words.map { it to icon } }.toMap()

private val notWordChars = Regex("[^\\p{L}\\p{N}]+")

/** The line icon for a folder name: the first known word wins; a name with no known word gets the plain folder icon. */
internal fun folderIcon(name: String): ImageVector =
    name.lowercase().split(notWordChars).firstNotNullOfOrNull { folderIconByWord[it] } ?: StashistaIcons.Folder
