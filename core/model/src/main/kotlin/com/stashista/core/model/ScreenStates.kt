package com.stashista.core.model

/** Held next to the state of every list: Home, Products, Websites, folder, creator. */
data class SelectionState(val selectedIds: Set<Long> = emptySet())

enum class LinkSort { NEWEST, OLDEST, TITLE, DOMAIN, PRICE_LOW, PRICE_HIGH }

enum class StockFilter { ALL, IN_STOCK, SOLD_OUT, NO_PRICE }

/** One row of the list button at the top right. */
data class CategoryOption(
    val key: String,
    val label: String,
    val count: Int,
    val folderPath: String? = null,
    val indent: Int = 0,
)

data class CategoryMenu(val options: List<CategoryOption>, val selectedKey: String = "all")

data class RangeFilter(val scale: StepRange, val currency: String? = null, val currencies: List<String> = emptyList())

data class HomeState(
    val links: Load<List<LinkItem>> = Load.Loading,
    val totalLinks: Int = 0,
    val query: String = "",
    val sort: LinkSort = LinkSort.NEWEST,
    val menu: CategoryMenu = CategoryMenu(emptyList()),
    val waiting: Int = 0,
    val processing: ProcessingState = ProcessingState(),
)

data class ProductsState(
    val products: Load<List<LinkItem>> = Load.Loading,
    val totalProducts: Int = 0,
    val query: String = "",
    val sort: LinkSort = LinkSort.NEWEST,
    val stock: StockFilter = StockFilter.ALL,
    val menu: CategoryMenu = CategoryMenu(emptyList()),
    val price: RangeFilter? = null, // null = no prices yet
    val cartCount: Int = 0,
    val refresh: RefreshState = RefreshState(),
)

data class WebsitesState(
    val sites: Load<List<LinkItem>> = Load.Loading,
    val query: String = "",
    val sort: LinkSort = LinkSort.NEWEST,
    val menu: CategoryMenu = CategoryMenu(emptyList()),
    val ranges: Map<String, SitePriceRange> = emptyMap(),
    val price: RangeFilter? = null,
)

data class FolderTreeState(
    val info: SourceInfo? = null,
    val tree: Load<FolderTree> = Load.Loading,
    val expanded: Set<String> = emptySet(),
    val query: String = "",
    val showEmpty: Boolean = false,
    val organize: OrganizeState = OrganizeState(),
    val aiReady: Boolean = false,
)

data class FolderPageState(
    val path: String,
    val links: Load<List<LinkItem>> = Load.Loading,
    val totalLinks: Int = 0,
    val sort: LinkSort = LinkSort.NEWEST,
    val menu: CategoryMenu = CategoryMenu(emptyList()),
    val price: RangeFilter? = null,
)

data class CreatorRow(val creator: Creator, val saved: Int)

enum class CreatorSort { FOLLOWERS, SAVED, NAME }

data class CreatorsState(
    val platform: String,
    val rows: Load<List<CreatorRow>> = Load.Loading,
    val query: String = "",
    val sort: CreatorSort = CreatorSort.FOLLOWERS,
    val followers: RangeFilter? = null,
)

data class CreatorState(
    val creator: Load<Creator> = Load.Loading,
    val samePerson: List<Creator> = emptyList(),
    val posts: Load<List<LinkItem>> = Load.Loading,
    val sites: List<CreatorSite> = emptyList(),
    val question: CreatorMatch? = null,
)

data class CartState(
    val items: Load<List<LinkItem>> = Load.Loading,
    val pricedCount: Int = 0,
    val total: String? = null,
    val mixedCurrencies: Boolean = false,
)

data class ProfilesState(
    val mine: Load<List<MyProfile>> = Load.Loading,
    val saved: Load<List<SavedProfile>> = Load.Loading,
    val canCreate: Boolean = true,
)

sealed interface ImportState {
    data object Reading : ImportState
    data class Failed(val error: ImportError) : ImportState
    data class LinkReady(val link: SharedLink, val realHost: String, val folderMissing: String?) : ImportState
    data class FileReady(
        val token: String,
        val profile: SharedProfile,
        val links: Int,
        val folders: Int,
        val skipped: Int,
    ) : ImportState
}

data class AiSettingsState(
    val settings: AppSettings = AppSettings(),
    val keys: List<AiKeyInfo> = emptyList(),
    val usedToday: Int = 0,
    val models: ModelList? = null,
    val modelsOpen: Boolean = false,
    val testingKey: Long? = null,
    val testResult: KeyTest? = null,
)
