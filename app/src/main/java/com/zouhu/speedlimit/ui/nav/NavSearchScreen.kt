package com.zouhu.speedlimit.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baidu.mapapi.model.LatLng
import com.baidu.mapapi.search.core.PoiChildrenInfo
import com.baidu.mapapi.search.core.PoiInfo
import com.baidu.mapapi.search.geocode.GeoCoder
import com.baidu.mapapi.search.geocode.OnGetGeoCoderResultListener
import com.baidu.mapapi.search.geocode.ReverseGeoCodeOption
import com.baidu.mapapi.search.geocode.ReverseGeoCodeResult
import com.baidu.mapapi.search.poi.OnGetPoiSearchResultListener
import com.baidu.mapapi.search.poi.PoiCitySearchOption
import com.baidu.mapapi.search.poi.PoiDetailResult
import com.baidu.mapapi.search.poi.PoiDetailSearchOption
import com.baidu.mapapi.search.poi.PoiDetailSearchResult
import com.baidu.mapapi.search.poi.PoiIndoorResult
import com.baidu.mapapi.search.poi.PoiNearbySearchOption
import com.baidu.mapapi.search.poi.PoiResult
import com.baidu.mapapi.search.poi.PoiSearch
import com.baidu.mapapi.search.sug.OnGetSuggestionResultListener
import com.baidu.mapapi.search.sug.SuggestionResult
import com.baidu.mapapi.search.sug.SuggestionSearch
import com.baidu.mapapi.search.sug.SuggestionSearchOption
import com.zouhu.speedlimit.data.map.baidu.CoordUtil
import com.zouhu.speedlimit.data.nav.BaiduNavSource
import com.zouhu.speedlimit.data.nav.NavTrace
import com.zouhu.speedlimit.data.search.SearchChildPlace
import com.zouhu.speedlimit.data.search.SearchDiag
import com.zouhu.speedlimit.data.search.SearchHistoryStore
import com.zouhu.speedlimit.data.search.SearchPlace
import com.zouhu.speedlimit.data.search.SearchRanking
import com.zouhu.speedlimit.data.search.distanceMeters
import com.zouhu.speedlimit.data.search.formatDistance
import com.zouhu.speedlimit.data.search.searchPlaceKey
import com.zouhu.speedlimit.domain.model.NavPoint
import com.zouhu.speedlimit.ui.CruiseUiState
import com.zouhu.speedlimit.ui.component.SlmBackButton
import com.zouhu.speedlimit.ui.screen.MapLayer
import com.zouhu.speedlimit.ui.theme.LocalSlmColors
import com.zouhu.speedlimit.ui.theme.SlmMotion
import com.zouhu.speedlimit.ui.theme.SlmShapes
import com.zouhu.speedlimit.ui.theme.SlmSpace
import com.zouhu.speedlimit.ui.theme.SlmTypeTokens
import com.zouhu.speedlimit.ui.theme.SlmTypography
import com.zouhu.speedlimit.ui.theme.rememberReducedMotion
import com.zouhu.speedlimit.ui.theme.slmPressable
import kotlinx.coroutines.delay
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicBoolean

private enum class SearchPhase { IDLE, SEARCHING, EMPTY }
private enum class PlanPhase { IDLE, NO_POSITION, PLANNING, FAILED }

private sealed interface SearchBanner {
    data object None : SearchBanner
    data class Error(val message: String) : SearchBanner
    data class Progress(val message: String) : SearchBanner
    data class Info(val message: String) : SearchBanner
}

private val SearchJson = Json { ignoreUnknownKeys = true }

/**
 * `SearchPlace` is not `Parcelable`, so it is serialized to JSON for `rememberSaveable`.
 * This preserves all fields (including `tag`, `naviLat`/`naviLng`, and `children`) across
 * process/state restoration without fragile positional lists.
 */
private val SearchPlaceSaver: Saver<SearchPlace?, String> = Saver(
    save = { place -> place?.let { SearchJson.encodeToString(it) } ?: "" },
    restore = { raw ->
        if (raw.isBlank()) null
        else runCatching { SearchJson.decodeFromString<SearchPlace>(raw) }.getOrNull()
    },
)

/** One page is 20 POIs; scope = 2 returns `naviLocation`, tags, and child POIs. */
private const val POI_PAGE_SIZE = 20
private const val POI_DETAIL_SCOPE = 2
private const val MAX_CHILDREN_CHIPS = 4
private const val SUGGEST_DEBOUNCE_MS = 350L
/** Safety net: publish whatever arrived if one API never calls back. */
private const val SEARCH_TIMEOUT_MS = 2_500L
/** Cap on-demand child coordinate lookup so routing never stalls on a slow detail call. */
private const val CHILD_DETAIL_TIMEOUT_MS = 1_800L

/**
 * Pair `PoiCitySearch` (`place/v2/search`) alongside `SuggestionSearch` during typing for
 * non-category queries of 2+ characters so brand aliases (e.g. "盒马nb" -> "超盒算NB") and
 * full store lists appear without forcing the user to tap IME Search, while keeping 1-char
 * input lightweight and category queries on their existing `PoiNearbySearch` path.
 */
internal fun shouldPairCityPoiInSuggest(query: String, isCategory: Boolean): Boolean =
    !isCategory && query.trim().length >= 2

/** Phase 1: search -> pick POI (or sub-POI) -> multi-route preview on our map -> start navigation. */
@Composable
fun NavSearchScreen(
    source: BaiduNavSource,
    cruise: CruiseUiState,
    onStartNav: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val inputFocusRequester = remember { FocusRequester() }

    // Saveable so a font-scale / locale change (now declared in configChanges, so the
    // Activity is no longer recreated) does not discard what the user typed or picked.
    var query by rememberSaveable { mutableStateOf("") }
    // Keep resolved city outside Compose state keys so late reverseGeoCode completion never
    // triggers a redundant re-search flicker while the user is reading results.
    val cityRef = remember { arrayOf("") }
    var results by remember { mutableStateOf<List<SearchPlace>>(emptyList()) }
    val resultsListState = rememberLazyListState()
    var searchPhase by remember { mutableStateOf(SearchPhase.IDLE) }
    var planPhase by remember { mutableStateOf(PlanPhase.IDLE) }
    var selected by rememberSaveable(stateSaver = SearchPlaceSaver) {
        mutableStateOf<SearchPlace?>(null)
    }
    // Parent hub holding sibling child POIs so the route-preview screen can switch between
    // the main entrance and parking lots / gates without leaving preview.
    var selectedAnchor by rememberSaveable(stateSaver = SearchPlaceSaver) {
        mutableStateOf<SearchPlace?>(null)
    }
    var searchSeq by remember { mutableStateOf(0) }
    var detailSeq by remember { mutableStateOf(0) }
    var pendingFocus by remember { mutableStateOf(true) }
    val disposed = remember { AtomicBoolean(false) }

    val history = remember { SearchHistoryStore(context) }
    val searchHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val detailHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    var recent by remember { mutableStateOf(history.load()) }

    val navState by source.state.collectAsStateWithLifecycle()
    val tabs by source.routeTabs.collectAsStateWithLifecycle()
    val selectedTab by source.selectedRouteIndex.collectAsStateWithLifecycle()
    val navStatus by source.status.collectAsStateWithLifecycle()

    val geo = remember { GeoCoder.newInstance() }
    val poiPrimaryHolder = remember { arrayOfNulls<PoiSearch>(1) }
    val poiSecondaryHolder = remember { arrayOfNulls<PoiSearch>(1) }
    val detailPoiHolder = remember { arrayOfNulls<PoiSearch>(1) }
    val suggestionHolder = remember { arrayOfNulls<SuggestionSearch>(1) }

    fun freshPoi(holder: Array<PoiSearch?>): PoiSearch {
        holder[0]?.let { runCatching { it.destroy() } }
        return PoiSearch.newInstance().also { holder[0] = it }
    }

    fun freshSuggestion(): SuggestionSearch {
        suggestionHolder[0]?.let { runCatching { it.destroy() } }
        return SuggestionSearch.newInstance().also { suggestionHolder[0] = it }
    }

    fun returnToList(focusInput: Boolean = false) {
        detailSeq += 1
        detailHandler.removeCallbacksAndMessages(null)
        selected = null
        selectedAnchor = null
        planPhase = PlanPhase.IDLE
        if (focusInput) {
            pendingFocus = true
        }
    }

    // System back returns from route preview to the search list first (preserving query & results),
    // and exits the search overlay from the list view (VA-F09).
    BackHandler {
        if (selected != null) {
            returnToList(focusInput = false)
        } else {
            onBack()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            NavTrace.log("MAP", "search preview dispose")
            // Invalidate every async exit before destroying the SDK objects: a pending
            // timeout or late result must not touch a destroyed searcher (VA-S01).
            disposed.set(true)
            searchSeq += 1
            detailSeq += 1
            searchHandler.removeCallbacksAndMessages(null)
            detailHandler.removeCallbacksAndMessages(null)
            runCatching { geo.destroy() }
            listOf(poiPrimaryHolder, poiSecondaryHolder, detailPoiHolder).forEach { h ->
                h[0]?.let { runCatching { it.destroy() } }
                h[0] = null
            }
            suggestionHolder[0]?.let { runCatching { it.destroy() } }
            suggestionHolder[0] = null
        }
    }

    fun currentCenterBd09(): LatLng? {
        if (!cruise.hasPosition) return null
        val (bdLat, bdLng) = CoordUtil.wgs84ToBd09(cruise.latitude, cruise.longitude)
        return LatLng(bdLat, bdLng)
    }

    fun mapChildren(raw: List<PoiChildrenInfo>?): List<SearchChildPlace> {
        if (raw.isNullOrEmpty()) return emptyList()
        return raw.mapNotNull { c ->
            val name = c.name.orEmpty().trim()
            val show = c.showName.orEmpty().trim()
            if (name.isEmpty() && show.isEmpty()) return@mapNotNull null
            val loc = c.location
            SearchChildPlace(
                name = name.ifEmpty { show },
                showName = show,
                uid = c.uid.orEmpty(),
                lat = loc?.latitude,
                lng = loc?.longitude,
                tag = c.tag.orEmpty(),
                address = c.address.orEmpty(),
            )
        }.distinctBy { it.uid.ifBlank { it.displayLabel } }.take(MAX_CHILDREN_CHIPS)
    }

    fun toPlace(p: PoiInfo, center: LatLng?): SearchPlace? {
        val loc = p.location ?: return null
        val detail = p.poiDetailInfo
        val naviLoc = detail?.naviLocation
        val distance = when {
            p.distance > 0 -> p.distance
            (detail?.distance ?: 0) > 0 -> detail!!.distance
            center != null -> distanceMeters(center.latitude, center.longitude, loc.latitude, loc.longitude)
            else -> -1
        }
        return SearchPlace(
            name = p.name.orEmpty(),
            uid = p.uid.orEmpty(),
            lat = loc.latitude,
            lng = loc.longitude,
            address = p.address.orEmpty(),
            city = p.city.orEmpty(),
            area = p.area.orEmpty(),
            distanceM = distance,
            tag = detail?.tag.orEmpty().ifBlank { p.tag.orEmpty() },
            naviLat = naviLoc?.latitude,
            naviLng = naviLoc?.longitude,
            children = mapChildren(detail?.poiChildrenInfoList),
        )
    }

    fun toPlace(item: SuggestionResult.SuggestionInfo, center: LatLng?): SearchPlace? {
        val point = item.pt ?: return null
        val key = item.key.orEmpty().trim()
        if (key.isEmpty()) return null
        return SearchPlace(
            name = key,
            uid = item.uid.orEmpty(),
            lat = point.latitude,
            lng = point.longitude,
            address = item.address.orEmpty(),
            city = item.city.orEmpty(),
            area = item.district.orEmpty(),
            distanceM = center?.let {
                distanceMeters(it.latitude, it.longitude, point.latitude, point.longitude)
            } ?: -1,
            tag = item.tag.orEmpty(),
            children = mapChildren(item.poiChildrenInfoList),
        )
    }

    fun publish(seq: Int, places: List<SearchPlace>) {
        if (disposed.get() || seq != searchSeq) return
        results = places
        // Clear LazyListState's lastKnownFirstItemKey and pin the viewport to index 0 before
        // the next measure pass: when new top matches insert above the old #1 POI (same stable
        // key shifted from 0 -> N), Compose key-anchoring would otherwise auto-scroll down to N
        // and hide the new top results above the viewport.
        resultsListState.requestScrollToItem(0)
        searchPhase = if (places.isEmpty()) SearchPhase.EMPTY else SearchPhase.IDLE
    }

    /**
     * City-scoped POI search (`scope = 2`, `center` biased, `cityLimit = false`).
     * Used directly when the user submits a search, and as a fallback if suggestions return empty.
     */
    fun runCityPoi(q: String, inCity: String, center: LatLng?, seq: Int) {
        if (disposed.get() || seq != searchSeq) return
        val region = inCity.ifBlank { "全国" }
        val poi = freshPoi(poiPrimaryHolder)
        poi.setOnGetPoiSearchResultListener(object : OnGetPoiSearchResultListener {
            override fun onGetPoiResult(result: PoiResult?) {
                if (disposed.get() || seq != searchSeq) return
                val rawAll = result?.allPoi.orEmpty()
                val droppedNoLoc = rawAll.count { it.location == null }
                val places = rawAll.mapNotNull { toPlace(it, center) }
                val ranked = SearchRanking.rank(q, places, emptyList())
                NavTrace.log(
                    "SEARCH",
                    SearchDiag.formatCityFallbackLog(
                        query = q,
                        region = region,
                        poiError = result?.error?.name ?: "null",
                        rawPoi = rawAll.size,
                        keptPoi = places.size,
                        droppedNoLoc = droppedNoLoc,
                        outCount = ranked.size,
                        topNames = ranked.map { it.name },
                    ),
                )
                publish(seq, ranked)
            }

            override fun onGetPoiDetailResult(result: PoiDetailResult?) = Unit
            override fun onGetPoiDetailResult(result: PoiDetailSearchResult?) = Unit
            override fun onGetPoiIndoorResult(result: PoiIndoorResult?) = Unit
        })
        val opt = PoiCitySearchOption()
            .city(region)
            .keyword(q)
            .pageNum(0)
            .pageCapacity(POI_PAGE_SIZE)
            .scope(POI_DETAIL_SCOPE)
            .setExtendChildPoi(true)
            .cityLimit(false)
            .apply { if (center != null) setCenter(center) }
        val started = runCatching { poi.searchInCity(opt) }.getOrDefault(false)
        if (!started) publish(seq, emptyList())
    }

    /**
     * Typing-time suggestion pass (debounced):
     * - Always runs `SuggestionSearch` with current `city` + `location` (`citylimit = false`) for
     *   fast prefix/abbreviation & cross-city landmark recall.
     * - For non-category queries of 2+ characters, pairs `PoiCitySearch` (`scope = 2`,
     *   `pageCapacity = 20`, `extendChildPoi = true`) in parallel as the primary source so
     *   brand-rename aliases (e.g. "盒马nb" -> "超盒算NB") and full concrete POI lists surface
     *   directly while typing, without losing slots to coordinate-less suggestion keywords.
     * - For explicit nearby category queries (e.g. "充电", "地铁站"), pairs `PoiNearbySearch`
     *   within 50 km instead so nearest services stay on top.
     */
    fun runSuggest(q: String, center: LatLng?, inCity: String, seq: Int) {
        if (disposed.get() || seq != searchSeq) return
        val isCategory = SearchRanking.isCategoryQuery(q)
        val nearbyCenter = if (isCategory) center else null
        val pairCityPoi = shouldPairCityPoiInSuggest(q, isCategory)
        val cityPoiList = mutableListOf<SearchPlace>()
        val sugList = mutableListOf<SearchPlace>()
        val nearbyList = mutableListOf<SearchPlace>()
        val droppedSugNames = mutableListOf<String>()
        var rawCityPoiCount = 0
        var droppedCityPoiNoLoc = 0
        var cityPoiError: String? = if (pairCityPoi) "PENDING" else null
        var rawSugCount = 0
        var droppedSugNoPt = 0
        var sugError = "PENDING"
        var rawNearbyCount = 0
        var droppedNearbyNoLoc = 0
        var nearbyError: String? = if (nearbyCenter != null) "PENDING" else null
        var pending = 1 + (if (pairCityPoi) 1 else 0) + (if (nearbyCenter != null) 1 else 0)
        var settled = false

        fun finish(timedOut: Boolean) {
            if (disposed.get() || settled || seq != searchSeq) return
            settled = true
            val places = if (pairCityPoi) {
                SearchRanking.rank(q, cityPoiList, sugList)
            } else {
                SearchRanking.rank(q, sugList, nearbyList)
            }
            NavTrace.log(
                "SEARCH",
                SearchDiag.formatSuggestLog(
                    query = q,
                    inCity = inCity,
                    isCategory = isCategory,
                    timedOut = timedOut,
                    sugError = sugError,
                    rawSug = rawSugCount,
                    keptSug = sugList.size,
                    droppedSugNoPt = droppedSugNoPt,
                    cityPoiError = cityPoiError,
                    rawCityPoi = rawCityPoiCount,
                    keptCityPoi = cityPoiList.size,
                    droppedCityPoiNoLoc = droppedCityPoiNoLoc,
                    nearbyError = nearbyError,
                    rawNearby = rawNearbyCount,
                    keptNearby = nearbyList.size,
                    droppedNearbyNoLoc = droppedNearbyNoLoc,
                    outCount = places.size,
                    droppedSugNames = droppedSugNames,
                    topNames = places.map { it.name },
                ),
            )
            if (places.isNotEmpty() || pairCityPoi) {
                publish(seq, places)
            } else {
                runCityPoi(q, inCity, center, seq)
            }
        }

        fun done() {
            if (disposed.get()) return
            pending -= 1
            if (pending <= 0) finish(timedOut = false)
        }

        if (pairCityPoi) {
            val cityPoi = freshPoi(poiPrimaryHolder)
            cityPoi.setOnGetPoiSearchResultListener(object : OnGetPoiSearchResultListener {
                override fun onGetPoiResult(result: PoiResult?) {
                    if (disposed.get() || seq != searchSeq) return
                    cityPoiError = result?.error?.name ?: "null"
                    val rawAll = result?.allPoi.orEmpty()
                    rawCityPoiCount = rawAll.size
                    droppedCityPoiNoLoc = rawAll.count { it.location == null }
                    cityPoiList += rawAll.mapNotNull { toPlace(it, center) }
                    done()
                }

                override fun onGetPoiDetailResult(result: PoiDetailResult?) = Unit
                override fun onGetPoiDetailResult(result: PoiDetailSearchResult?) = Unit
                override fun onGetPoiIndoorResult(result: PoiIndoorResult?) = Unit
            })
            val cityOpt = PoiCitySearchOption()
                .city(inCity.ifBlank { "全国" })
                .keyword(q)
                .cityLimit(false)
                .scope(POI_DETAIL_SCOPE)
                .setExtendChildPoi(true)
                .pageNum(0)
                .pageCapacity(POI_PAGE_SIZE)
                .apply { if (center != null) setCenter(center) }
            if (!runCatching { cityPoi.searchInCity(cityOpt) }.getOrDefault(false)) {
                cityPoiError = "REJECTED"
                NavTrace.log("SEARCH", "suggest cityPoi rejected q=$q")
                done()
            }
        }

        val suggestion = freshSuggestion()
        suggestion.setOnGetSuggestionResultListener(object : OnGetSuggestionResultListener {
            override fun onGetSuggestionResult(result: SuggestionResult?) {
                if (disposed.get() || seq != searchSeq) return
                sugError = result?.error?.name ?: "null"
                val rawAll = result?.allSuggestions.orEmpty()
                rawSugCount = rawAll.size
                rawAll.forEach { item ->
                    if (item.pt == null) {
                        droppedSugNoPt += 1
                        item.key?.trim()?.takeIf { it.isNotEmpty() }?.let { droppedSugNames += it }
                    } else {
                        toPlace(item, center)?.let { sugList += it }
                    }
                }
                done()
            }
        })
        val sugOpt = SuggestionSearchOption()
            .keyword(q)
            .city(inCity.ifBlank { "全国" })
            .citylimit(false)
            .apply { if (center != null) location(center) }
        if (!runCatching { suggestion.requestSuggestion(sugOpt) }.getOrDefault(false)) {
            sugError = "REJECTED"
            NavTrace.log("SEARCH", "suggest rejected q=$q")
            done()
        }

        if (nearbyCenter != null) {
            val poi = freshPoi(poiSecondaryHolder)
            poi.setOnGetPoiSearchResultListener(object : OnGetPoiSearchResultListener {
                override fun onGetPoiResult(result: PoiResult?) {
                    if (disposed.get() || seq != searchSeq) return
                    nearbyError = result?.error?.name ?: "null"
                    val rawAll = result?.allPoi.orEmpty()
                    rawNearbyCount = rawAll.size
                    droppedNearbyNoLoc = rawAll.count { it.location == null }
                    nearbyList += rawAll.mapNotNull { toPlace(it, nearbyCenter) }
                    done()
                }

                override fun onGetPoiDetailResult(result: PoiDetailResult?) = Unit
                override fun onGetPoiDetailResult(result: PoiDetailSearchResult?) = Unit
                override fun onGetPoiIndoorResult(result: PoiIndoorResult?) = Unit
            })
            val nearbyOpt = PoiNearbySearchOption()
                .keyword(q)
                .location(nearbyCenter)
                .radius(SearchRanking.NEARBY_CATEGORY_RADIUS_M)
                .scope(POI_DETAIL_SCOPE)
                .setExtendChildPoi(true)
                .pageNum(0)
                .pageCapacity(POI_PAGE_SIZE)
            if (!runCatching { poi.searchNearby(nearbyOpt) }.getOrDefault(false)) {
                nearbyError = "REJECTED"
                NavTrace.log("SEARCH", "nearby rejected q=$q")
                done()
            }
        }

        searchHandler.postDelayed({ if (seq == searchSeq) finish(timedOut = true) }, SEARCH_TIMEOUT_MS)
    }

    /**
     * Explicit submit pass (IME Search action):
     * Queries full `scope = 2` POIs (`PoiCitySearch` with `center` + `extendChildPoi(true)`) so
     * results carry street addresses, `naviLocation` guide points, and exact-coordinate child POIs,
     * paired with `SuggestionSearch` (or `PoiNearbySearch` for category queries) for recall.
     */
    fun runFullSearch(q: String, center: LatLng?, inCity: String, seq: Int) {
        if (disposed.get() || seq != searchSeq) return
        val isCategory = SearchRanking.isCategoryQuery(q)
        val primaryList = mutableListOf<SearchPlace>()
        val secondaryList = mutableListOf<SearchPlace>()
        val droppedSugNames = mutableListOf<String>()
        var rawPrimaryCount = 0
        var droppedPrimaryNoLoc = 0
        var primaryError = "PENDING"
        var rawSugCount = 0
        var droppedSugNoPt = 0
        var sugError = "PENDING"
        var pending = 2
        var settled = false

        fun finish(timedOut: Boolean) {
            if (disposed.get() || settled || seq != searchSeq) return
            settled = true
            val places = SearchRanking.rank(q, primaryList, secondaryList)
            NavTrace.log(
                "SEARCH",
                SearchDiag.formatSubmitLog(
                    query = q,
                    inCity = inCity,
                    isCategory = isCategory,
                    timedOut = timedOut,
                    primaryError = primaryError,
                    rawPrimary = rawPrimaryCount,
                    keptPrimary = primaryList.size,
                    droppedPrimaryNoLoc = droppedPrimaryNoLoc,
                    sugError = sugError,
                    rawSug = rawSugCount,
                    keptSug = secondaryList.size,
                    droppedSugNoPt = droppedSugNoPt,
                    outCount = places.size,
                    droppedSugNames = droppedSugNames,
                    topNames = places.map { it.name },
                ),
            )
            publish(seq, places)
        }

        fun done() {
            if (disposed.get()) return
            pending -= 1
            if (pending <= 0) finish(timedOut = false)
        }

        // Primary: City POI search with scope=2 + center bias + child POIs (or Nearby for category).
        val primaryPoi = freshPoi(poiPrimaryHolder)
        primaryPoi.setOnGetPoiSearchResultListener(object : OnGetPoiSearchResultListener {
            override fun onGetPoiResult(result: PoiResult?) {
                if (disposed.get() || seq != searchSeq) return
                primaryError = result?.error?.name ?: "null"
                val rawAll = result?.allPoi.orEmpty()
                rawPrimaryCount = rawAll.size
                droppedPrimaryNoLoc = rawAll.count { it.location == null }
                primaryList += rawAll.mapNotNull { toPlace(it, center) }
                done()
            }

            override fun onGetPoiDetailResult(result: PoiDetailResult?) = Unit
            override fun onGetPoiDetailResult(result: PoiDetailSearchResult?) = Unit
            override fun onGetPoiIndoorResult(result: PoiIndoorResult?) = Unit
        })
        val primaryStarted = if (isCategory && center != null) {
            runCatching {
                primaryPoi.searchNearby(
                    PoiNearbySearchOption()
                        .keyword(q)
                        .location(center)
                        .radius(SearchRanking.NEARBY_CATEGORY_RADIUS_M)
                        .scope(POI_DETAIL_SCOPE)
                        .setExtendChildPoi(true)
                        .pageNum(0)
                        .pageCapacity(POI_PAGE_SIZE),
                )
            }.getOrDefault(false)
        } else {
            runCatching {
                primaryPoi.searchInCity(
                    PoiCitySearchOption()
                        .city(inCity.ifBlank { "全国" })
                        .keyword(q)
                        .cityLimit(false)
                        .scope(POI_DETAIL_SCOPE)
                        .setExtendChildPoi(true)
                        .pageNum(0)
                        .pageCapacity(POI_PAGE_SIZE)
                        .apply { if (center != null) setCenter(center) },
                )
            }.getOrDefault(false)
        }
        if (!primaryStarted) {
            primaryError = "REJECTED"
            done()
        }

        // Secondary: SuggestionSearch with city + location for alias/cross-city recall.
        val suggestion = freshSuggestion()
        suggestion.setOnGetSuggestionResultListener(object : OnGetSuggestionResultListener {
            override fun onGetSuggestionResult(result: SuggestionResult?) {
                if (disposed.get() || seq != searchSeq) return
                sugError = result?.error?.name ?: "null"
                val rawAll = result?.allSuggestions.orEmpty()
                rawSugCount = rawAll.size
                rawAll.forEach { item ->
                    if (item.pt == null) {
                        droppedSugNoPt += 1
                        item.key?.trim()?.takeIf { it.isNotEmpty() }?.let { droppedSugNames += it }
                    } else {
                        toPlace(item, center)?.let { secondaryList += it }
                    }
                }
                done()
            }
        })
        val sugStarted = runCatching {
            suggestion.requestSuggestion(
                SuggestionSearchOption()
                    .keyword(q)
                    .city(inCity.ifBlank { "全国" })
                    .citylimit(false)
                    .apply { if (center != null) location(center) },
            )
        }.getOrDefault(false)
        if (!sugStarted) {
            sugError = "REJECTED"
            done()
        }

        searchHandler.postDelayed({ if (seq == searchSeq) finish(timedOut = true) }, SEARCH_TIMEOUT_MS)
    }

    fun startRoutePlan(place: SearchPlace) {
        recent = history.remember(place)
        planPhase = PlanPhase.PLANNING
        NavTrace.log("MAP", "search preview open uid=${place.uid} naviLoc=${place.naviLat != null}")
        source.plan(
            start = NavPoint(cruise.latitude, cruise.longitude),
            end = NavPoint(place.navLat, place.navLng),
            endUid = place.uid,
            endName = place.name,
        ) { ok ->
            if (!disposed.get()) {
                planPhase = if (ok) PlanPhase.IDLE else PlanPhase.FAILED
            }
        }
    }

    fun pick(place: SearchPlace, anchor: SearchPlace? = null) {
        keyboardController?.hide()
        focusManager.clearFocus()
        if (!cruise.hasPosition) {
            planPhase = PlanPhase.NO_POSITION
            return
        }
        detailSeq += 1
        detailHandler.removeCallbacksAndMessages(null)
        selected = place
        selectedAnchor = anchor ?: place.takeIf { it.children.isNotEmpty() }
        startRoutePlan(place)
    }

    /**
     * Pick a child POI chip (e.g. "南广场停车场").
     * When the child came from `PoiSearch` it already has exact coordinates; when it came from
     * `SuggestionSearch`, its `location` is null, so we resolve `naviLocation`/`location` via
     * `searchPoiDetail(uid)` with a bounded timeout fallback to the parent coordinates + child uid.
     */
    fun pickChild(parent: SearchPlace, child: SearchChildPlace) {
        keyboardController?.hide()
        focusManager.clearFocus()
        if (!cruise.hasPosition) {
            planPhase = PlanPhase.NO_POSITION
            return
        }
        val center = currentCenterBd09()
        if (child.hasLocation) {
            val dist = center?.let {
                distanceMeters(it.latitude, it.longitude, child.lat!!, child.lng!!)
            } ?: parent.distanceM
            pick(child.toSearchPlace(parent, dist), anchor = parent)
            return
        }
        val fallbackPlace = child.toSearchPlace(parent, parent.distanceM)
        if (child.uid.isBlank()) {
            pick(fallbackPlace, anchor = parent)
            return
        }

        val dSeq = detailSeq + 1
        detailSeq = dSeq
        detailHandler.removeCallbacksAndMessages(null)
        selected = fallbackPlace
        selectedAnchor = parent
        planPhase = PlanPhase.PLANNING

        var resolved = false
        fun finishChild(target: SearchPlace) {
            if (disposed.get() || resolved || dSeq != detailSeq) return
            resolved = true
            detailHandler.removeCallbacksAndMessages(null)
            selected = target
            startRoutePlan(target)
        }

        val detailPoi = freshPoi(detailPoiHolder)
        detailPoi.setOnGetPoiSearchResultListener(object : OnGetPoiSearchResultListener {
            override fun onGetPoiResult(result: PoiResult?) = Unit
            override fun onGetPoiDetailResult(result: PoiDetailResult?) = Unit
            override fun onGetPoiIndoorResult(result: PoiIndoorResult?) = Unit

            override fun onGetPoiDetailResult(result: PoiDetailSearchResult?) {
                if (disposed.get() || dSeq != detailSeq) return
                val info = result?.poiDetailInfoList?.firstOrNull()
                val loc = info?.location
                val navi = info?.naviLocation
                val resolvedPlace = if (loc != null) {
                    val dist = center?.let {
                        distanceMeters(it.latitude, it.longitude, loc.latitude, loc.longitude)
                    } ?: parent.distanceM
                    fallbackPlace.copy(
                        name = info.name.orEmpty().ifBlank { fallbackPlace.name },
                        lat = loc.latitude,
                        lng = loc.longitude,
                        address = info.address.orEmpty().ifBlank { fallbackPlace.address },
                        tag = info.tag.orEmpty().ifBlank { fallbackPlace.tag },
                        distanceM = dist,
                        naviLat = navi?.latitude,
                        naviLng = navi?.longitude,
                    )
                } else {
                    fallbackPlace
                }
                NavTrace.log("SEARCH", "child detail uid=${child.uid} exact=${loc != null} navi=${navi != null}")
                finishChild(resolvedPlace)
            }
        })

        val started = runCatching {
            detailPoi.searchPoiDetail(PoiDetailSearchOption().poiUids(child.uid))
        }.getOrDefault(false)
        if (!started) {
            finishChild(fallbackPlace)
        } else {
            detailHandler.postDelayed({ finishChild(fallbackPlace) }, CHILD_DETAIL_TIMEOUT_MS)
        }
    }

    fun submitSearch() {
        keyboardController?.hide()
        focusManager.clearFocus()
        val q = query.trim()
        if (q.isBlank()) return
        detailSeq += 1
        detailHandler.removeCallbacksAndMessages(null)
        selected = null
        selectedAnchor = null
        planPhase = PlanPhase.IDLE
        val seq = searchSeq + 1
        searchSeq = seq
        searchHandler.removeCallbacksAndMessages(null)
        searchPhase = SearchPhase.SEARCHING
        runFullSearch(q, currentCenterBd09(), cityRef[0], seq)
    }

    // Auto-focus search input on initial open and when tapping the preview destination header,
    // without popping the keyboard unexpectedly when backing out of preview to browse results.
    LaunchedEffect(pendingFocus, selected) {
        if (pendingFocus && selected == null) {
            delay(80)
            if (!disposed.get() && selected == null) {
                runCatching { inputFocusRequester.requestFocus() }
                keyboardController?.show()
            }
            pendingFocus = false
        }
    }

    // Derive current city once per search session for city-biased suggestions & POI search.
    // Stored in `cityRef` so late completion does not cause a mid-typing re-search flash.
    LaunchedEffect(cruise.hasPosition) {
        if (!cruise.hasPosition) return@LaunchedEffect
        if (planPhase == PlanPhase.NO_POSITION) planPhase = PlanPhase.IDLE
        if (cityRef[0].isNotBlank()) return@LaunchedEffect
        geo.setOnGetGeoCodeResultListener(object : OnGetGeoCoderResultListener {
            override fun onGetGeoCodeResult(result: com.baidu.mapapi.search.geocode.GeoCodeResult?) = Unit

            override fun onGetReverseGeoCodeResult(result: ReverseGeoCodeResult?) {
                if (disposed.get()) return
                val resolved = result?.addressDetail?.city.orEmpty()
                if (resolved.isNotBlank()) cityRef[0] = resolved
                NavTrace.log(
                    "SEARCH",
                    "revGeo err=${result?.error?.name ?: "null"} city=${resolved.ifBlank { "(empty)" }}",
                )
            }
        })
        val center = currentCenterBd09() ?: return@LaunchedEffect
        runCatching { geo.reverseGeoCode(ReverseGeoCodeOption().location(center)) }
    }

    // Debounced suggestion pass keyed strictly on `query` so location/city updates never flicker.
    LaunchedEffect(query) {
        if (selected != null) return@LaunchedEffect
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            // Clearing the box is an async exit too: invalidate the previous query so
            // its in-flight callbacks cannot refill the list (VA-S01).
            searchSeq += 1
            searchHandler.removeCallbacksAndMessages(null)
            results = emptyList()
            resultsListState.requestScrollToItem(0)
            searchPhase = SearchPhase.IDLE
            return@LaunchedEffect
        }
        // Invalidate immediately, not after debounce, so typing cannot be clobbered by stale hits.
        val seq = searchSeq + 1
        searchSeq = seq
        searchHandler.removeCallbacksAndMessages(null)
        delay(SUGGEST_DEBOUNCE_MS)
        if (disposed.get() || seq != searchSeq) return@LaunchedEffect
        searchPhase = SearchPhase.SEARCHING
        runSuggest(trimmed, currentCenterBd09(), cityRef[0], seq)
    }

    val navFailureHint = remember(navStatus) {
        when {
            navStatus.startsWith("导航启动失败") -> "导航启动失败，请重试"
            navStatus.startsWith("切换路线失败") -> "切换路线失败，请重试"
            navStatus.startsWith("导航初始化失败") || navStatus.startsWith("导航初始化异常") ->
                "导航服务初始化失败，请稍后重试"
            navStatus.startsWith("导航授权失败") -> "导航授权失败，请检查密钥配置"
            navStatus == "导航组件不可用" || navStatus == "导航 SDK 未就绪" ->
                "导航服务暂不可用，请稍后重试"
            else -> ""
        }
    }
    // Priority-ordered banner resolution prevents concurrent async callbacks from clobbering errors.
    val banner: SearchBanner = when {
        planPhase == PlanPhase.FAILED -> SearchBanner.Error("算路失败，请重试")
        planPhase == PlanPhase.NO_POSITION -> SearchBanner.Error("等待定位后再规划路线")
        navFailureHint.isNotBlank() -> SearchBanner.Error(navFailureHint)
        planPhase == PlanPhase.PLANNING -> SearchBanner.Progress("规划路线中…")
        searchPhase == SearchPhase.SEARCHING && results.isEmpty() -> SearchBanner.Progress("搜索中…")
        searchPhase == SearchPhase.EMPTY && selected == null -> SearchBanner.Info("无结果，换个关键词")
        !cruise.hasPosition && selected == null && query.isBlank() ->
            SearchBanner.Info("未定位：仍可搜索全国目的地，规划路线需等待定位")
        else -> SearchBanner.None
    }

    // Recompute live distances for recent history entries when a position is available.
    val liveCenter = remember(cruise.hasPosition, cruise.latitude, cruise.longitude) {
        if (!cruise.hasPosition) null
        else {
            val (bdLat, bdLng) = CoordUtil.wgs84ToBd09(cruise.latitude, cruise.longitude)
            LatLng(bdLat, bdLng)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = SlmSpace.screenH, vertical = SlmSpace.xs),
    ) {
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
                val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
                fadeIn(enterFade) togetherWith fadeOut(exitFade)
            },
            label = "searchTopBar",
        ) { pickedHeader ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (pickedHeader == null) {
                    SlmBackButton(onClick = onBack)
                    SearchInputField(
                        value = query,
                        onValueChange = {
                            query = it
                            selected = null
                            selectedAnchor = null
                            planPhase = PlanPhase.IDLE
                        },
                        onClear = {
                            query = ""
                            selected = null
                            selectedAnchor = null
                            planPhase = PlanPhase.IDLE
                            searchPhase = SearchPhase.IDLE
                        },
                        onSearch = { submitSearch() },
                        focusRequester = inputFocusRequester,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    SlmBackButton(
                        onClick = { returnToList(focusInput = false) },
                        contentDescription = "返回搜索结果",
                    )
                    SelectedDestinationHeader(
                        place = pickedHeader,
                        onClick = {
                            if (query.isBlank()) query = pickedHeader.name
                            returnToList(focusInput = true)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        when (banner) {
            SearchBanner.None -> Unit
            is SearchBanner.Error -> Text(
                text = banner.message,
                color = colors.amber,
                style = SlmTypography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
            is SearchBanner.Progress -> Text(
                text = banner.message,
                color = colors.muted,
                style = SlmTypography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
            is SearchBanner.Info -> Text(
                text = banner.message,
                color = colors.muted,
                style = SlmTypography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
        }

        AnimatedContent(
            targetState = selected != null,
            transitionSpec = {
                val enterFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeInSpec)
                val exitFade = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.FadeOutSpec)
                fadeIn(enterFade) togetherWith fadeOut(exitFade)
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "searchListOrPreview",
        ) { inPreview ->
            if (!inPreview) {
                if (query.isBlank() && recent.isNotEmpty()) {
                    LazyColumn(Modifier.fillMaxSize().padding(top = 10.dp)) {
                        item(key = "recent_header") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("最近搜索", color = colors.muted, style = SlmTypography.bodySmall)
                                Text(
                                    text = "清空",
                                    color = colors.muted,
                                    style = SlmTypography.bodySmall,
                                    modifier = Modifier
                                        .clip(SlmShapes.sm)
                                        .slmPressable(
                                            onClickLabel = "清空最近搜索",
                                            onClick = { recent = history.clear() },
                                        )
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                        items(recent, key = { "r:" + searchPlaceKey(it) }) { savedPlace ->
                            val liveDistance = liveCenter?.let {
                                distanceMeters(it.latitude, it.longitude, savedPlace.navLat, savedPlace.navLng)
                            } ?: savedPlace.distanceM
                            PlaceRow(
                                place = savedPlace.copy(distanceM = liveDistance),
                                modifier = Modifier.animateItem(),
                                onClick = { pick(savedPlace) },
                                onChildClick = null,
                                onRemove = { recent = history.remove(savedPlace) },
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = colors.hairline)
                        }
                    }
                } else {
                    LazyColumn(
                        state = resultsListState,
                        modifier = Modifier.fillMaxSize().padding(top = 10.dp),
                    ) {
                        items(results, key = { "s:" + searchPlaceKey(it) }) { place ->
                            PlaceRow(
                                place = place,
                                modifier = Modifier.animateItem(),
                                onClick = { pick(place) },
                                onChildClick = { child -> pickChild(place, child) },
                                onRemove = null,
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = colors.hairline)
                        }
                    }
                }
            } else {
                val activePlace = selected
                val anchorHub = selectedAnchor
                Column(Modifier.fillMaxSize()) {
                    if (anchorHub != null && anchorHub.children.isNotEmpty() && activePlace != null) {
                        PreviewChildChipBar(
                            anchor = anchorHub,
                            active = activePlace,
                            onSelectMain = { pick(anchorHub, anchor = anchorHub) },
                            onSelectChild = { child -> pickChild(anchorHub, child) },
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(SlmShapes.lg)
                            .border(0.5.dp, colors.hairline, SlmShapes.lg),
                    ) {
                        MapLayer(
                            ak = cruise.mapAk,
                            latitude = cruise.latitude,
                            longitude = cruise.longitude,
                            hasPosition = cruise.hasPosition,
                            showStatic = true,
                            loadStatic = true,
                            route = navState.route,
                            fitRoute = navState.route.isNotEmpty(),
                            preview = true,
                            mapStyle = cruise.mapStyle,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (tabs.isNotEmpty()) {
                        RouteTabBar(
                            tabs = tabs,
                            selectedIndex = selectedTab,
                            reducedMotion = reducedMotion,
                            onSelect = { source.selectRoute(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp),
                        )
                    }
                    val routeReady = navState.route.isNotEmpty()
                    val ctaBg by animateColorAsState(
                        targetValue = if (routeReady) colors.accent else colors.accent.copy(alpha = 0.38f),
                        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
                        label = "startNavCtaBg",
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 4.dp)
                            .height(48.dp)
                            .clip(SlmShapes.pill)
                            .background(ctaBg)
                            .slmPressable(
                                enabled = routeReady,
                                onClickLabel = "开始导航",
                                onClick = onStartNav,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (routeReady) "开始导航" else "规划路线中…",
                            color = Color.White.copy(alpha = if (routeReady) 1f else 0.85f),
                            style = SlmTypography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchInputField(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    onSearch: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        targetValue = if (focused) colors.accent else colors.hairlineStrong,
        animationSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec),
        label = "searchInputBorder",
    )

    Row(
        modifier = modifier
            .height(SlmSpace.touchMin)
            .clip(SlmShapes.md)
            .background(colors.surface)
            .border(if (focused) 1.dp else 0.5.dp, borderColor, SlmShapes.md)
            .padding(start = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Spacer(
            modifier = Modifier
                .size(16.dp)
                .drawWithCache {
                    val r = size.minDimension * 0.34f
                    val cx = size.width * 0.44f
                    val cy = size.height * 0.44f
                    val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                    val start = Offset(cx + r * 0.72f, cy + r * 0.72f)
                    val end = Offset(size.width * 0.88f, size.height * 0.88f)
                    onDrawBehind {
                        drawCircle(colors.muted, radius = r, center = Offset(cx, cy), style = stroke)
                        drawLine(colors.muted, start = start, end = end, strokeWidth = stroke.width, cap = StrokeCap.Round)
                    }
                },
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = "搜索目的地（全国）",
                    color = colors.muted,
                    style = SlmTypography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = SlmTypography.bodyLarge.copy(color = colors.text),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .semantics { contentDescription = "清除搜索内容" }
                    .slmPressable(
                        onClickLabel = "清除",
                        onClick = onClear,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(colors.surface3),
                    contentAlignment = Alignment.Center,
                ) {
                    CloseGlyph(color = colors.muted, sizeDp = 8.dp)
                }
            }
        }
    }
}

/**
 * Compact destination summary header shown in route-preview state.
 * Tapping returns to the editable search bar while keeping the previous query ready.
 */
@Composable
private fun SelectedDestinationHeader(
    place: SearchPlace,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val subtitle = formatPlaceSubtitle(place)
    Row(
        modifier = modifier
            .height(SlmSpace.touchMin)
            .clip(SlmShapes.md)
            .background(colors.surface)
            .border(0.5.dp, colors.hairlineStrong, SlmShapes.md)
            .slmPressable(
                pressedScale = 0.985f,
                pressedAlpha = 0.84f,
                role = Role.Button,
                onClickLabel = "修改目的地",
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = place.name,
                color = colors.text,
                style = SlmTypography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = colors.muted,
                    style = SlmTypography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = "修改",
            color = colors.accent,
            style = SlmTypography.labelLarge,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/**
 * Horizontal sub-POI chip bar inside route preview, allowing one-tap switching between the
 * main venue and its entrances / parking lots (matching the route-tab active token style).
 */
@Composable
private fun PreviewChildChipBar(
    anchor: SearchPlace,
    active: SearchPlace,
    onSelectMain: () -> Unit,
    onSelectChild: (SearchChildPlace) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val reducedMotion = rememberReducedMotion()
    val colorSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)
    val activeKey = searchPlaceKey(active)
    val mainSelected = activeKey == searchPlaceKey(anchor)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SubPoiChip(
            label = anchor.name,
            selected = mainSelected,
            colorSpec = colorSpec,
            onClick = onSelectMain,
        )
        anchor.children.forEach { child ->
            val childSelected = (child.uid.isNotBlank() && child.uid == active.uid) ||
                (!mainSelected && active.name == child.name)
            SubPoiChip(
                label = child.displayLabel,
                selected = childSelected,
                colorSpec = colorSpec,
                onClick = { onSelectChild(child) },
            )
        }
    }
}

@Composable
private fun SubPoiChip(
    label: String,
    selected: Boolean,
    colorSpec: androidx.compose.animation.core.FiniteAnimationSpec<Color>,
    onClick: () -> Unit,
) {
    val colors = LocalSlmColors.current
    val bg by animateColorAsState(
        targetValue = if (selected) colors.accentDim else colors.surface,
        animationSpec = colorSpec,
        label = "subPoiChipBg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.hairlineStrong,
        animationSpec = colorSpec,
        label = "subPoiChipBorder",
    )
    Box(
        modifier = Modifier
            .clip(SlmShapes.sm)
            .background(bg)
            .border(if (selected) 1.dp else 0.5.dp, border, SlmShapes.sm)
            .slmPressable(
                pressedScale = 0.96f,
                pressedAlpha = 0.80f,
                onClickLabel = "选择$label",
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) colors.accent else colors.text,
            style = SlmTypography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 148.dp),
        )
    }
}

/**
 * One search result or history row:
 * - Main row: POI name + right-aligned tabular distance (+ optional single-item delete for history)
 * - Subtitle: compact region + street address
 * - Optional child POI chips (parking lots, entrances, drop-off zones) for major venues
 */
@Composable
private fun PlaceRow(
    place: SearchPlace,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onChildClick: ((SearchChildPlace) -> Unit)?,
    onRemove: (() -> Unit)?,
) {
    val colors = LocalSlmColors.current
    val distText = formatDistance(place.distanceM)
    val subtitle = formatPlaceSubtitle(place)

    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = SlmSpace.rowV, horizontal = 2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(SlmShapes.sm)
                    .slmPressable(
                        pressedScale = 0.99f,
                        pressedAlpha = 0.78f,
                        haptic = false,
                        role = null,
                        onClick = onClick,
                    ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = place.name,
                        color = colors.text,
                        style = SlmTypography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (distText.isNotBlank()) {
                        Text(
                            text = distText,
                            color = colors.muted,
                            style = SlmTypeTokens.tabular.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        color = colors.muted,
                        style = SlmTypography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
            if (onRemove != null) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = "删除历史记录" }
                        .slmPressable(
                            pressedScale = 0.92f,
                            pressedAlpha = 0.75f,
                            onClickLabel = "删除${place.name}",
                            onClick = onRemove,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    CloseGlyph(color = colors.dim, sizeDp = 9.dp)
                }
            }
        }

        if (onChildClick != null && place.children.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                place.children.forEach { child ->
                    Box(
                        modifier = Modifier
                            .clip(SlmShapes.sm)
                            .background(colors.surface2)
                            .border(0.5.dp, colors.hairline, SlmShapes.sm)
                            .slmPressable(
                                pressedScale = 0.96f,
                                pressedAlpha = 0.80f,
                                onClickLabel = "导航到${child.displayLabel}",
                                onClick = { onChildClick(child) },
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = child.displayLabel,
                            color = colors.text,
                            style = SlmTypography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 148.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CloseGlyph(
    color: Color,
    sizeDp: androidx.compose.ui.unit.Dp,
) {
    Spacer(
        modifier = Modifier
            .size(sizeDp)
            .drawWithCache {
                val sw = 1.6.dp.toPx()
                onDrawBehind {
                    drawLine(
                        color = color,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height),
                        strokeWidth = sw,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = color,
                        start = Offset(size.width, 0f),
                        end = Offset(0f, size.height),
                        strokeWidth = sw,
                        cap = StrokeCap.Round,
                    )
                }
            },
    )
}

private const val ROUTE_TAB_GAP_DP = 8f
private const val ROUTE_TAB_PEEK_DP = 22f
private const val ROUTE_TAB_MIN_WIDTH_DP = 148f
private const val ROUTE_TAB_MAX_WIDTH_DP = 196f

/** Minimalist toll badge text: only shown when Baidu reports an estimated toll > 0 yuan. */
internal fun formatRouteToll(tollYuan: Int): String =
    if (tollYuan > 0) "¥$tollYuan" else ""

/**
 * Width for each card in a 3+ route horizontal strip so 2 full cards fit comfortably while
 * revealing a subtle slice of the 3rd card as a scroll affordance across phone widths.
 */
internal fun resolveRouteTabCardWidthDp(availableWidthDp: Float): Float =
    ((availableWidthDp - ROUTE_TAB_GAP_DP * 2f - ROUTE_TAB_PEEK_DP) / 2f)
        .coerceIn(ROUTE_TAB_MIN_WIDTH_DP, ROUTE_TAB_MAX_WIDTH_DP)

@Composable
private fun RouteTabBar(
    tabs: List<BaiduNavSource.RouteTab>,
    selectedIndex: Int,
    reducedMotion: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (tabs.size <= 2) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(ROUTE_TAB_GAP_DP.dp),
        ) {
            tabs.forEachIndexed { index, tab ->
                RouteTabCard(
                    tab = tab,
                    selectedRoute = index == selectedIndex,
                    reducedMotion = reducedMotion,
                    onClick = { onSelect(index) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        return
    }

    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex, tabs.size) {
        if (selectedIndex !in tabs.indices) return@LaunchedEffect
        val info = listState.layoutInfo
        val target = info.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
        val fullyVisible = target != null &&
            target.offset >= info.viewportStartOffset &&
            target.offset + target.size <= info.viewportEndOffset
        if (!fullyVisible) {
            if (reducedMotion) {
                listState.scrollToItem(selectedIndex)
            } else {
                listState.animateScrollToItem(selectedIndex)
            }
        }
    }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val availableWidthDp = (screenWidthDp - SlmSpace.screenH.value * 2f).coerceAtLeast(0f)
    val cardWidth = resolveRouteTabCardWidthDp(availableWidthDp).dp

    LazyRow(
        state = listState,
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ROUTE_TAB_GAP_DP.dp),
    ) {
        itemsIndexed(tabs) { index, tab ->
            RouteTabCard(
                tab = tab,
                selectedRoute = index == selectedIndex,
                reducedMotion = reducedMotion,
                onClick = { onSelect(index) },
                modifier = Modifier.width(cardWidth),
            )
        }
    }
}

@Composable
private fun RouteTabCard(
    tab: BaiduNavSource.RouteTab,
    selectedRoute: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSlmColors.current
    val colorSpec = SlmMotion.motionOrSnap(reducedMotion, SlmMotion.ThemeColorSpec)
    val cardBg by animateColorAsState(
        targetValue = if (selectedRoute) colors.accentDim else colors.surface,
        animationSpec = colorSpec,
        label = "routeTabBg",
    )
    val cardBorder by animateColorAsState(
        targetValue = if (selectedRoute) colors.accent else colors.hairlineStrong,
        animationSpec = colorSpec,
        label = "routeTabBorder",
    )
    val tollText = formatRouteToll(tab.tollYuan)
    Column(
        modifier
            .clip(SlmShapes.md)
            .background(cardBg)
            .border(
                width = if (selectedRoute) 1.dp else 0.5.dp,
                color = cardBorder,
                shape = SlmShapes.md,
            )
            .slmPressable(
                onClickLabel = "选择${tab.label}路线",
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = tab.label,
                color = if (selectedRoute) colors.accent else colors.muted,
                style = SlmTypography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (tollText.isNotEmpty()) {
                Text(
                    text = tollText,
                    color = if (selectedRoute) colors.accent else colors.muted,
                    style = SlmTypeTokens.tabular.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Text(
            text = formatNavEtaDuration(tab.timeSec),
            color = colors.text,
            style = SlmTypeTokens.tabular.copy(
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${formatNavEtaDistance(tab.lengthM)} · ${tab.lights}灯",
            color = colors.muted,
            style = SlmTypeTokens.tabular.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Combine region ("南京市·栖霞区") and street address without duplicating identical tokens. */
internal fun formatPlaceSubtitle(place: SearchPlace): String {
    val region = place.region
    val addr = place.address.trim()
    val useAddr = addr.isNotBlank() && addr != place.name && addr != region
    return when {
        region.isNotBlank() && useAddr -> {
            val cityPrefix = place.city.isNotBlank() && addr.startsWith(place.city)
            if (cityPrefix) addr else "$region · $addr"
        }
        useAddr -> addr
        else -> region
    }
}
