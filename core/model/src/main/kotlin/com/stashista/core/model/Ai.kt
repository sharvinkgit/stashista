package com.stashista.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Provider: the only thing to add for a new AI service. Lives in :core:ai. */
data class AiRequest(
    val model: String,
    val system: String,
    val user: String,
    val maxTokens: Int,
    val json: Boolean,
    val temperature: Double,
)

data class AiText(val text: String, val tokens: Int)

/** Read from the headers of every answer. */
data class AiLimits(val requestsLeft: Int? = null, val tokensLeft: Int? = null, val resetAt: Long? = null)

sealed interface AiReply<out T> {
    data class Ok<out T>(val value: T, val limits: AiLimits) : AiReply<T>
    data class RateLimited(val until: Long) : AiReply<Nothing> // 429: header time, else 60 s
    data object KeyRejected : AiReply<Nothing> // 401, and 403 that is not about the model
    data object ModelUnavailable : AiReply<Nothing> // 404, or 403/400 with a model error code
    data object ServerError : AiReply<Nothing> // 5xx
    data object Offline : AiReply<Nothing>
    data object BadAnswer : AiReply<Nothing>
}

/** One AI service. Only [AiJobs] calls it. */
interface AiProvider {
    val id: String // "groq"
    val keyPageUrl: String
    suspend fun listModels(key: String): AiReply<List<String>>
    /** [mayRepeat] is asked right before a second request (a parameter was refused); false = return the first reply. */
    suspend fun complete(key: String, request: AiRequest, mayRepeat: suspend () -> Boolean = { true }): AiReply<AiText>
}

/** Jobs: what the rest of the app uses. */
enum class AiJob { SORT, PRICE, TEST }

data class AiItem(
    val linkId: Long,
    val canonicalKey: String,
    val url: String, // url without query and fragment
    val title: String,
    val description: String,
    val text: String,
    val category: LinkCategory,
    val folders: List<String>,
    val isReel: Boolean = false,
    val wantsShopRange: Boolean = false,
    val wantsCreator: Boolean = false,
    val userTitle: Boolean = false, // the title came from the user's share, so the AI title never replaces it (v1.2 LinkProcessor.kt:350)
)

data class AiAnswer(
    val title: String? = null,
    val description: String? = null,
    val folders: List<String> = emptyList(),
    val isProduct: Boolean? = null,
    val price: String? = null,
    val originalPrice: String? = null,
    val soldOut: Boolean? = null,
    val priceApprox: Boolean = false,
    val shopMin: Double? = null,
    val shopMax: Double? = null,
    val shopCurrency: String? = null,
    val creatorHandle: String? = null,
    val creatorName: String? = null,
)

sealed interface AiStop {
    data object SwitchedOff : AiStop
    data object NoKey : AiStop
    data object DailyLimit : AiStop
    data class Resting(val until: Long) : AiStop
    data object Offline : AiStop
    data object ProviderProblem : AiStop
}

data class AiBatch(val answers: Map<Long, AiAnswer>, val stop: AiStop? = null) // links without an answer stay queued

interface AiJobs {
    val ready: Flow<Boolean> // switched on and at least one usable key
    /** At most 20 items = at most one answered request. [fresh] skips the cache: Reprocess and "Send to AI" only. */
    suspend fun run(job: AiJob, items: List<AiItem>, knownFolders: List<String>, fresh: Boolean = false): AiBatch
    /** Tests a saved key. Ignores the AI on/off switch. */
    suspend fun testKey(keyId: Long): KeyTest

    /**
     * Tests a key the user has typed but not saved (v1.2 "Test" on the key field, PARITY J15). Refreshes the model list and saves
     * it first, then sends one tiny request. Never stores the key, never caches, never marks a saved key not working, never logs
     * it, and ignores the AI on/off switch. [secret] is already trimmed and has no spaces.
     */
    suspend fun testSecret(secret: String): KeyTest

    /** Refreshes and saves the model list. [secret] (typed, unsaved) is tried first; null uses the saved keys. Same rules as [testSecret]. */
    suspend fun refreshModels(secret: String? = null): Outcome<List<String>>
}

sealed interface KeyTest {
    /** [unavailable] = the first model that was refused before [model] answered (v1.2 note "Model X not available - using Y"). */
    data class Works(val model: String, val reply: String, val unavailable: String? = null) : KeyTest
    data class Failed(val stop: AiStop?) : KeyTest // null = the key was rejected
}

data class OrganizeState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val usedAi: Boolean = false,
    val placed: Int = 0,
    val stop: AiStop? = null,
)

interface LinkOrganizer { // implemented in :core:domain; rules when AI is not ready
    val state: StateFlow<OrganizeState>
    fun organizeNew(folderPath: String? = null): Boolean // never-sorted links only; false = already running
    fun sendToAi(linkIds: Collection<Long>): Boolean // also sorted links; batches of 20
}

/** The day the daily request counter uses (`AiStore.tryUseRequest`, `observeRequests`): ISO `yyyy-MM-dd` in the phone's zone. Use this everywhere. */
fun aiDay(now: java.time.Instant, zone: java.time.ZoneId): String = java.time.LocalDate.ofInstant(now, zone).toString()
