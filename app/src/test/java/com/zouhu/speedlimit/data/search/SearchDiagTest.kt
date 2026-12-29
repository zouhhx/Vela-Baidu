package com.zouhu.speedlimit.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchDiagTest {

    @Test
    fun `formatSuggestLog captures raw counts, no-pt drops, city fallback, timeout, and names`() {
        val line = SearchDiag.formatSuggestLog(
            query = "盒马",
            inCity = "",
            isCategory = false,
            timedOut = false,
            sugError = "NO_ERROR",
            rawSug = 10,
            keptSug = 3,
            droppedSugNoPt = 7,
            cityPoiError = "NO_ERROR",
            rawCityPoi = 20,
            keptCityPoi = 20,
            droppedCityPoiNoLoc = 0,
            nearbyError = null,
            rawNearby = 0,
            keptNearby = 0,
            droppedNearbyNoLoc = 0,
            outCount = 21,
            droppedSugNames = listOf("盒马鲜生", "盒马NB", "超盒算NB"),
            topNames = listOf("盒马鲜生(昆山万象汇店)", "盒马鲜生会员店(昆城店)"),
        )

        assertTrue(line.contains("suggest q=盒马"))
        assertTrue(line.contains("city=(empty->全国)"))
        assertTrue(line.contains("timedOut=false"))
        assertTrue(line.contains("poiErr=NO_ERROR rawPoi=20 poi=20 dropPoiNoLoc=0"))
        assertTrue(line.contains("sugErr=NO_ERROR rawSug=10 sug=3 dropNoPt=7"))
        assertFalse(line.contains("nearbyErr="))
        assertTrue(line.contains("out=21"))
        assertTrue(line.contains("dropNames=[盒马鲜生,盒马NB,超盒算NB]"))
        assertTrue(line.contains("top=[盒马鲜生(昆山万象汇店),盒马鲜生会员店(昆城店)]"))
    }

    @Test
    fun `shouldPairCityPoiInSuggest pairs city poi only for non-category queries of 2+ chars`() {
        assertFalse(com.zouhu.speedlimit.ui.nav.shouldPairCityPoiInSuggest("", isCategory = false))
        assertFalse(com.zouhu.speedlimit.ui.nav.shouldPairCityPoiInSuggest("盒", isCategory = false))
        assertFalse(com.zouhu.speedlimit.ui.nav.shouldPairCityPoiInSuggest(" 盒 ", isCategory = false))
        assertFalse(com.zouhu.speedlimit.ui.nav.shouldPairCityPoiInSuggest("地铁站", isCategory = true))
        assertTrue(com.zouhu.speedlimit.ui.nav.shouldPairCityPoiInSuggest("盒马", isCategory = false))
        assertTrue(com.zouhu.speedlimit.ui.nav.shouldPairCityPoiInSuggest("盒马nb", isCategory = false))
        assertTrue(com.zouhu.speedlimit.ui.nav.shouldPairCityPoiInSuggest("盒马nb招商花园里", isCategory = false))
    }

    @Test
    fun `formatSubmitLog captures primary poi and secondary suggestion diagnostics`() {
        val line = SearchDiag.formatSubmitLog(
            query = "盒马nb招商花园里",
            inCity = "苏州市",
            isCategory = false,
            timedOut = true,
            primaryError = "PENDING",
            rawPrimary = 0,
            keptPrimary = 0,
            droppedPrimaryNoLoc = 0,
            sugError = "NO_ERROR",
            rawSug = 8,
            keptSug = 5,
            droppedSugNoPt = 3,
            outCount = 5,
            droppedSugNames = listOf("盒马nb招商花园里"),
            topNames = listOf("盒马NB(中创商业中心店)"),
        )

        assertTrue(line.contains("submit q=盒马nb招商花园里"))
        assertTrue(line.contains("city=苏州市"))
        assertTrue(line.contains("timedOut=true"))
        assertTrue(line.contains("primaryErr=PENDING rawPrimary=0 primary=0 dropPrimaryNoLoc=0"))
        assertTrue(line.contains("sugErr=NO_ERROR rawSug=8 sug=5 dropSugNoPt=3"))
        assertTrue(line.contains("dropSugNames=[盒马nb招商花园里]"))
    }

    @Test
    fun `formatCityFallbackLog and formatNames sanitize punctuation and cap length`() {
        val longName = "超盒算NB[昆山招商花园里店],\n超长测试名称超过二十四个字符"
        val names = SearchDiag.formatNames(
            names = listOf(longName, "第二家", "第三家", "第四家", "第五家", "第六家", "第七家"),
            maxItems = 3,
            maxItemChars = 12,
        )
        assertEquals("[超盒算NB(昆山招商花园…,第二家,第三家]", names)

        val fallback = SearchDiag.formatCityFallbackLog(
            query = "盒马nb",
            region = "苏州市",
            poiError = "NO_ERROR",
            rawPoi = 20,
            keptPoi = 19,
            droppedNoLoc = 1,
            outCount = 19,
            topNames = listOf("超盒算NB(昆山招商花园里店)"),
        )
        assertTrue(fallback.contains("cityFallback q=盒马nb region=苏州市 poiErr=NO_ERROR rawPoi=20 poi=19 dropNoLoc=1 out=19"))
        assertTrue(fallback.contains("top=[超盒算NB(昆山招商花园里店)]"))
    }
}
