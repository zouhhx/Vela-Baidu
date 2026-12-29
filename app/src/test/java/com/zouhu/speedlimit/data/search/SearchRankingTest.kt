package com.zouhu.speedlimit.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Search ranking tests: hub/landmark priority, auxiliary demotion, and nearby category ordering. */
class SearchRankingTest {

    private fun place(
        name: String,
        distance: Int,
        uid: String = name,
        city: String = "南京",
        tag: String = "",
        address: String = "",
        naviLat: Double? = null,
        naviLng: Double? = null,
        children: List<SearchChildPlace> = emptyList(),
    ) = SearchPlace(
        name = name,
        uid = uid,
        lat = 31.35,
        lng = 120.95,
        address = address,
        city = city,
        distanceM = distance,
        tag = tag,
        naviLat = naviLat,
        naviLng = naviLng,
        children = children,
    )

    @Test
    fun `exact cross-city destination beats a nearer partial match`() {
        val primary = listOf(place("上海外滩", 8_000, city = "上海"))
        val secondary = listOf(place("上海外滩公园", 500))

        val ranked = SearchRanking.rank("上海外滩", primary, secondary)
        assertEquals("上海外滩", ranked.first().name)
    }

    @Test
    fun `category results are ordered by distance`() {
        val places = listOf(
            place("A健身房", 2_300),
            place("B健身房", 1_100),
        )
        val ranked = SearchRanking.rank("健身房", places, emptyList())
        assertEquals(listOf("B健身房", "A健身房"), ranked.map { it.name })
    }

    @Test
    fun `full-query match sorts before category match even if farther`() {
        val places = listOf(
            place("新能源服务站", 200),
            place("特来电充电站", 2_300),
        )
        val ranked = SearchRanking.rank("充电", places, emptyList())
        assertEquals("特来电充电站", ranked.first().name)
    }

    @Test
    fun `unknown distance sorts last within its tier`() {
        val places = listOf(
            place("A充电站", -1),
            place("B充电站", 3_000),
        )
        val ranked = SearchRanking.rank("充电", places, emptyList())
        assertEquals("B充电站", ranked.first().name)
    }

    @Test
    fun `local and remote duplicates collapse by uid and enrich missing metadata`() {
        val sug = listOf(
            place(
                name = "昆山南站",
                distance = 12_400,
                uid = "same",
                children = listOf(SearchChildPlace(name = "昆山南站-南广场停车场", showName = "南广场停车场", uid = "c1")),
            ),
        )
        val poi = listOf(
            place(
                name = "昆山南站",
                distance = 12_400,
                uid = "same",
                address = "创业路",
                tag = "交通设施;火车站",
                naviLat = 31.351,
                naviLng = 120.952,
                children = listOf(
                    SearchChildPlace(
                        name = "昆山南站-南广场停车场",
                        showName = "南广场停车场",
                        uid = "c1",
                        lat = 31.349,
                        lng = 120.950,
                    ),
                ),
            ),
        )
        val ranked = SearchRanking.rank("昆山南", sug, poi)
        assertEquals(1, ranked.size)
        val merged = ranked.first()
        assertEquals("创业路", merged.address)
        assertEquals("交通设施;火车站", merged.tag)
        assertEquals(31.351, merged.navLat, 1e-6)
        assertTrue(merged.children.first().hasLocation)
    }

    @Test
    fun `limit is applied after ranking`() {
        val places = (1..40).map { place("充电站$it", it * 10) }
        val ranked = SearchRanking.rank("充电", places, emptyList())
        assertEquals(SearchRanking.LIMIT, ranked.size)
        assertTrue(ranked.first().distanceM <= ranked.last().distanceM)
    }

    @Test
    fun `kunshan south abbreviation ranks main station ahead of nearer parking lots and gates`() {
        // Real-world failure case: driver searches "昆山南" and peripheral parking lots / gates
        // on the approach side are 150-300 m closer than the station center.
        val candidates = listOf(
            place("昆山南站-北广场地面停车场", 12_100, tag = "汽车服务;停车场"),
            place("昆山南站-P2地下停车场", 12_200, tag = "汽车服务;停车场"),
            place("昆山南站-西进站口", 12_250, tag = "交通设施;出入口"),
            place("昆山南站城市广场", 12_300),
            place("昆山南站", 12_400, tag = "交通设施;火车站"),
        )
        val ranked = SearchRanking.rank("昆山南", candidates, emptyList())
        assertEquals("昆山南站", ranked[0].name)
        assertEquals("昆山南站城市广场", ranked[1].name)
        // All three auxiliary parking/gate hits must sit after primary venues.
        assertTrue(ranked.drop(2).all { it.name.contains("停车场") || it.name.contains("进站口") })
    }

    @Test
    fun `explicit parking query does not demote parking lots`() {
        val candidates = listOf(
            place("昆山南站-P2地下停车场", 12_200, tag = "汽车服务;停车场"),
            place("昆山南站-北广场地面停车场", 12_100, tag = "汽车服务;停车场"),
        )
        val ranked = SearchRanking.rank("昆山南站停车场", candidates, emptyList())
        assertFalse(SearchRanking.isAuxiliarySubPlace("昆山南站-P2地下停车场", "汽车服务;停车场", "昆山南站停车场"))
        assertEquals("昆山南站-P2地下停车场", ranked.first().name)
    }

    @Test
    fun `specific landmark query preserves baidu server order within same tightness group`() {
        // Baidu puts the flagship landmark first even if a minor similarly-named venue is closer.
        val fromBaidu = listOf(
            place("南京禄口国际机场", 38_000, tag = "交通设施;飞机场"),
            place("南京禄口国际机场物流园", 36_000),
        )
        val ranked = SearchRanking.rank("南京禄口", fromBaidu, emptyList())
        assertEquals("南京禄口国际机场", ranked.first().name)
    }

    @Test
    fun `landmark ending in gate character is not falsely demoted`() {
        assertFalse(SearchRanking.isAuxiliarySubPlace("中山门", "旅游景点;文物古迹", "中山"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("天安门", "旅游景点", "天安"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("中山陵-东门", "出入口", "中山"))
    }

    @Test
    fun `query containing gate character in place name still demotes peripheral parking lots`() {
        val candidates = listOf(
            place("厦门北站-南广场停车场", 5_100, tag = "汽车服务;停车场"),
            place("厦门北站-东进站口", 5_150, tag = "交通设施;出入口"),
            place("厦门北站", 5_300, tag = "交通设施;火车站"),
        )
        assertTrue(SearchRanking.isAuxiliarySubPlace("厦门北站-南广场停车场", "汽车服务;停车场", "厦门北站"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("澳门国际机场-地下停车场", "汽车服务;停车场", "澳门"))
        val ranked = SearchRanking.rank("厦门北站", candidates, emptyList())
        assertEquals("厦门北站", ranked.first().name)
    }

    @Test
    fun `explicit directional or numbered gate query keeps gate candidates un-demoted`() {
        assertFalse(SearchRanking.isAuxiliarySubPlace("南京大学-东门", "出入口", "南京大学东门"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("某医院-1号门", "出入口", "某医院1号门"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("会展中心(东2门)", "出入口", "会展中心东2门"))
    }

    @Test
    fun `category query detection separates generic services from specific places`() {
        assertTrue(SearchRanking.isCategoryQuery("健身房"))
        assertTrue(SearchRanking.isCategoryQuery("充电"))
        assertTrue(SearchRanking.isCategoryQuery("附近加油站"))
        assertTrue(SearchRanking.isCategoryQuery("最近的停车场"))
        assertFalse(SearchRanking.isCategoryQuery("昆山南"))
        assertFalse(SearchRanking.isCategoryQuery("上海外滩"))
        assertFalse(SearchRanking.isCategoryQuery("昆山南站停车场"))
    }

    @Test
    fun `punctuation differences do not hide main place from compact matching`() {
        val candidates = listOf(
            place("羊山公园公交站", 300, tag = "交通设施;公交站"),
            place("羊山公园", 800),
            place("中医药大学·羊山公园(地铁站)", 1_200, tag = "交通设施;地铁站"),
        )
        val ranked = SearchRanking.rank("羊山公园地铁站", candidates, emptyList())
        assertEquals("中医药大学·羊山公园(地铁站)", ranked.first().name)
        assertTrue(ranked.drop(1).any { it.name == "羊山公园" })
    }

    @Test
    fun `bus stops and numbered exits are demoted unless explicitly requested`() {
        assertTrue(SearchRanking.isAuxiliarySubPlace("羊山公园公交站", "交通设施;公交站", "羊山公园地铁站"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("羊山公园地铁站-1号口", "交通设施;出入口", "羊山公园地铁站"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("羊山公园地铁站(2口)", "", "羊山公园地铁站"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("羊山公园地铁站-A口", "", "羊山公园地铁站"))
        assertTrue(SearchRanking.isAuxiliarySubPlace("羊山公园地铁站-1号出入口", "", "羊山公园地铁站"))

        // Explicit entrance / bus-station intent keeps the candidate un-demoted.
        assertFalse(SearchRanking.isAuxiliarySubPlace("羊山公园地铁站-1号口", "交通设施;出入口", "羊山公园地铁站1号口"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("羊山公园地铁站-A口", "", "羊山公园地铁站A口"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("羊山公园地铁站-B1口", "", "羊山公园地铁站B1口"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("羊山公园公交站", "交通设施;公交站", "羊山公园公交站"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("机场巴士站", "交通设施;巴士", "机场巴士"))

        // City / landmark / normal venue names containing 门/口 must not be caught by the entrance regex.
        assertFalse(SearchRanking.isAuxiliarySubPlace("厦门北站", "交通设施;火车站", "厦门"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("汉口站", "交通设施;火车站", "汉口"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("3M口腔诊所", "医疗;诊所", "3M口腔"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("360口腔医院", "医疗;医院", "360口腔"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("Nike口碑店", "购物", "Nike"))
        assertFalse(SearchRanking.isAuxiliarySubPlace("e口岸大厦", "写字楼", "e口岸"))
        // Pure punctuation query must not demote hyphenated venues via empty compact(query).
        assertFalse(SearchRanking.isAuxiliarySubPlace("昆山南站-南广场", "", "—"))
    }

    @Test
    fun `transit mode mismatch is demoted in specific and category ranking`() {
        val specific = listOf(
            place("羊山公园公交站", 200, tag = "交通设施;公交站"),
            place("羊山公园地铁站", 800, tag = "交通设施;地铁站"),
        )
        val rankedSpecific = SearchRanking.rank("羊山公园地铁站", specific, emptyList())
        assertEquals("羊山公园地铁站", rankedSpecific.first().name)

        val category = listOf(
            place("人民广场公交站", 100, tag = "交通设施;公交站"),
            place("人民广场地铁站", 900, tag = "交通设施;地铁站"),
        )
        val rankedSubway = SearchRanking.rank("地铁站", category, emptyList())
        assertEquals("人民广场地铁站", rankedSubway.first().name)

        val rankedBus = SearchRanking.rank("公交站", category, emptyList())
        assertEquals("人民广场公交站", rankedBus.first().name)
    }

    @Test
    fun `transit mode mismatch still demotes when query carries auxiliary intent tokens`() {
        // Explicit "公交" or "1号口" exempts auxiliary demotion, but must NOT mask transit-mode mismatch.
        val busQueryCandidates = listOf(
            place("羊山公园地铁站", 150, tag = "交通设施;地铁站"),
            place("羊山公园公交站", 600, tag = "交通设施;公交站"),
        )
        val rankedBus = SearchRanking.rank("羊山公园公交站", busQueryCandidates, emptyList())
        assertEquals("羊山公园公交站", rankedBus.first().name)

        val exitQueryCandidates = listOf(
            place("羊山公园公交站", 100, tag = "交通设施;公交站"),
            place("羊山公园地铁站-1号口", 400, tag = "交通设施;出入口"),
        )
        val rankedExit = SearchRanking.rank("羊山公园地铁站1号口", exitQueryCandidates, emptyList())
        assertEquals("羊山公园地铁站-1号口", rankedExit.first().name)
    }

    @Test
    fun `subway category search demotes numbered exits including trailing status without hurting chargers`() {
        val subwayCandidates = listOf(
            place("羊山公园地铁站-1号口", 80, tag = "交通设施;出入口"),
            place("羊山公园地铁站1号口(暂未开放)", 100, tag = ""),
            place("羊山公园地铁站(A口)", 120, tag = ""),
            place("羊山公园公交站", 60, tag = "交通设施;公交站"),
            place("中医药大学·羊山公园(地铁站)", 450, tag = "交通设施;地铁站"),
            place("新街口地铁站", 900, tag = "交通设施;地铁站"),
        )
        val rankedSubway = SearchRanking.rank("地铁站", subwayCandidates, emptyList())
        assertEquals("中医药大学·羊山公园(地铁站)", rankedSubway[0].name)
        assertEquals("新街口地铁站", rankedSubway[1].name)
        assertEquals("羊山公园公交站", rankedSubway.last().name)

        val nearbySubway = SearchRanking.rank("附近地铁站", subwayCandidates, emptyList())
        assertEquals("中医药大学·羊山公园(地铁站)", nearbySubway[0].name)
        assertEquals("新街口地铁站", nearbySubway[1].name)

        // Non-subway category searches must not demote underground-parking chargers.
        val chargerCandidates = listOf(
            place("万达地下停车场充电站", 300, tag = "汽车服务;停车场"),
            place("路边快充充电站", 1_200, tag = "汽车服务;充电站"),
        )
        val rankedChargers = SearchRanking.rank("充电", chargerCandidates, emptyList())
        assertEquals("万达地下停车场充电站", rankedChargers.first().name)
        assertEquals(50_000, SearchRanking.NEARBY_CATEGORY_RADIUS_M)
    }

    @Test
    fun `short brand-only poi does not outrank baidu top alias match for multi-part store query`() {
        val cityPoi = listOf(
            place("超盒算NB(昆山招商花园里店)", 16_000, city = "苏州市", tag = "购物;超市"),
            place("盒马旗下平价社区超市(璀璨招商花园里店)", 16_000, city = "苏州市", tag = "购物;超市"),
            place("盒马", 38_800, city = "苏州市", tag = "购物"),
        )
        val suggestions = listOf(
            place("盒马NB(中创商业中心店)", 9_800, city = "苏州市", tag = "购物;超市"),
            place("璀璨招商花园里", 15_900, city = "苏州市", tag = "购物"),
        )

        assertFalse(SearchRanking.isSubstantialQuerySubmatch("盒马", "盒马nb招商花园里"))
        assertTrue(SearchRanking.isSubstantialQuerySubmatch("羊山公园", "羊山公园地铁站"))

        val ranked = SearchRanking.rank("盒马nb招商花园里", primary = cityPoi, secondary = suggestions)
        assertEquals("超盒算NB(昆山招商花园里店)", ranked[0].name)
        assertEquals("盒马旗下平价社区超市(璀璨招商花园里店)", ranked[1].name)
    }
}
