package com.zouhu.speedlimit.ui.nav

import com.zouhu.speedlimit.data.nav.BaiduNavSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavHudFormatTest {

    @Test
    fun navRecenterButtonShowsOnlyWhenDetachedOutsideOverview() {
        assertFalse(shouldShowNavRecenter(navDetached = false, fullView = false))
        assertTrue(shouldShowNavRecenter(navDetached = true, fullView = false))
        assertFalse(shouldShowNavRecenter(navDetached = false, fullView = true))
        assertFalse(shouldShowNavRecenter(navDetached = true, fullView = true))
    }

    @Test
    fun turnDistanceUsesMetersBelowOneKilometerAndKilometersAbove() {
        assertEquals("0" to " 米", formatNavTurnDistance(-10))
        assertEquals("315" to " 米", formatNavTurnDistance(315))
        assertEquals("999" to " 米", formatNavTurnDistance(999))
        assertEquals("1.0" to " 公里", formatNavTurnDistance(1_000))
        assertEquals("12.5" to " 公里", formatNavTurnDistance(12_500))
    }

    @Test
    fun etaDurationFormatsSubMinuteMinutesAndHoursConcisely() {
        assertEquals("0 分钟", formatNavEtaDuration(0))
        assertEquals("0 分钟", formatNavEtaDuration(-5))
        assertEquals("<1 分钟", formatNavEtaDuration(45))
        assertEquals("40 分钟", formatNavEtaDuration(40 * 60))
        assertEquals("1 小时", formatNavEtaDuration(60 * 60))
        assertEquals("1 小时 25 分钟", formatNavEtaDuration(85 * 60))
    }

    @Test
    fun etaDistanceFormatsMetersAndKilometers() {
        assertEquals("0 米", formatNavEtaDistance(-1))
        assertEquals("450 米", formatNavEtaDistance(450))
        assertEquals("1.0 公里", formatNavEtaDistance(1_000))
        assertEquals("50.9 公里", formatNavEtaDistance(50_900))
    }

    @Test
    fun routeTollShowsOnlyPositiveYuanAndDefaultsToZero() {
        assertEquals("", formatRouteToll(0))
        assertEquals("", formatRouteToll(-10))
        assertEquals("¥1", formatRouteToll(1))
        assertEquals("¥105", formatRouteToll(105))
        assertEquals(0, BaiduNavSource.RouteTab("推荐", 12_000, 900, 5).tollYuan)
    }

    @Test
    fun routeTabCardWidthFitsTwoCardsPlusThirdPeekAcrossScreenSizes() {
        // 360dp narrow phone (available 328dp): hits min 148dp -> 2*148 + 16 = 312dp (16dp peek).
        assertEquals(148f, resolveRouteTabCardWidthDp(328f), 0.01f)
        // 392dp standard phone (available 360dp): (360 - 16 - 22) / 2 = 161dp (22dp peek).
        assertEquals(161f, resolveRouteTabCardWidthDp(360f), 0.01f)
        // 412dp large phone (available 380dp): (380 - 16 - 22) / 2 = 171dp (22dp peek).
        assertEquals(171f, resolveRouteTabCardWidthDp(380f), 0.01f)
        // Wide tablet/landscape: capped at 196dp so cards stay balanced.
        assertEquals(196f, resolveRouteTabCardWidthDp(700f), 0.01f)
    }

    @Test
    fun compactTurnRowUsesRegularDensityForNormalDistanceAndRoad() {
        val m = resolveNavTurnRowMetrics(
            cardWidthDp = 336f,
            distanceValue = "12",
            distanceUnit = " 米",
            roadName = "江浦南路",
        )
        assertEquals(NavTurnRowDensity.REGULAR, m.density)
        assertEquals(56f, m.minHeightDp, 0.01f)
        assertEquals(38f, m.iconSizeDp, 0.01f)
        assertEquals(32f, m.distanceValueSp, 0.01f)
        assertEquals(14f, m.distanceUnitSp, 0.01f)
        assertEquals(17f, m.roadNameSp, 0.01f)
    }

    @Test
    fun compactTurnRowPreservesDistancePriorityAndTrimsRoadSizeForLongRoadNames() {
        val m = resolveNavTurnRowMetrics(
            cardWidthDp = 368f,
            distanceValue = "1.2",
            distanceUnit = " 公里",
            roadName = "苏州市工业园区现代大道辅路",
        )
        assertEquals(NavTurnRowDensity.REGULAR, m.density)
        assertEquals(56f, m.minHeightDp, 0.01f)
        assertEquals(32f, m.distanceValueSp, 0.01f)
        assertEquals(15.5f, m.roadNameSp, 0.01f)
    }

    @Test
    fun compactTurnRowSwitchesToCompactDensityOnNarrowOrLongDistanceCombosWithoutGrowingHeight() {
        // 360dp phone (card 336dp) with long km distance + multi-char road name -> COMPACT.
        val longKm = resolveNavTurnRowMetrics(
            cardWidthDp = 336f,
            distanceValue = "12.5",
            distanceUnit = " 公里",
            roadName = "京沪高速苏州工业园区",
        )
        assertEquals(NavTurnRowDensity.COMPACT, longKm.density)
        assertEquals(56f, longKm.minHeightDp, 0.01f)
        assertEquals(28f, longKm.distanceValueSp, 0.01f)
        assertEquals(15f, longKm.roadNameSp, 0.01f)
        assertTrue(longKm.distanceUnitSp >= 11f)

        // 320dp narrow screen (card 296dp) or scaled accessibility font -> COMPACT.
        val narrow = resolveNavTurnRowMetrics(
            cardWidthDp = 296f,
            distanceValue = "435",
            distanceUnit = " 米",
            roadName = "青阳中路",
        )
        assertEquals(NavTurnRowDensity.COMPACT, narrow.density)
        assertEquals(56f, narrow.minHeightDp, 0.01f)

        val largeFont = resolveNavTurnRowMetrics(
            cardWidthDp = 336f,
            distanceValue = "435",
            distanceUnit = " 米",
            roadName = "青阳中路",
            fontScale = 1.2f,
        )
        assertEquals(NavTurnRowDensity.COMPACT, largeFont.density)
        assertEquals(56f, largeFont.minHeightDp, 0.01f)

        // Blank road name keeps identical row height so turn switches never jump vertically.
        val noRoad = resolveNavTurnRowMetrics(
            cardWidthDp = 336f,
            distanceValue = "80",
            distanceUnit = " 米",
            roadName = "   ",
        )
        assertEquals(NavTurnRowDensity.REGULAR, noRoad.density)
        assertEquals(56f, noRoad.minHeightDp, 0.01f)
    }

    @Test
    fun topCardHeightCombinationsStayCompactAndConsistent() {
        assertEquals(0f, estimateNavTopCardHeightDp(hasTurn = false, hasLanes = false, hasAlert = false), 0.01f)
        assertEquals(56f, estimateNavTopCardHeightDp(hasTurn = true, hasLanes = false, hasAlert = false), 0.01f)
        assertEquals(56f, estimateNavTopCardHeightDp(hasTurn = false, hasLanes = true, hasAlert = false), 0.01f)
        assertEquals(48f, estimateNavTopCardHeightDp(hasTurn = false, hasLanes = false, hasAlert = true), 0.01f)
        assertEquals(112.5f, estimateNavTopCardHeightDp(hasTurn = true, hasLanes = true, hasAlert = false), 0.01f)
        assertEquals(104.5f, estimateNavTopCardHeightDp(hasTurn = true, hasLanes = false, hasAlert = true), 0.01f)
        assertEquals(104.5f, estimateNavTopCardHeightDp(hasTurn = false, hasLanes = true, hasAlert = true), 0.01f)
        assertEquals(161f, estimateNavTopCardHeightDp(hasTurn = true, hasLanes = true, hasAlert = true), 0.01f)
    }
}
