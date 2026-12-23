package com.zouhu.speedlimit.ui.screen

import androidx.compose.ui.unit.dp
import com.zouhu.speedlimit.ui.component.SPEED_GAUGE_MAX_KMH
import com.zouhu.speedlimit.ui.component.speedGaugeAngleDeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CruiseLayoutMetricsTest {

    @Test
    fun `speed gauge uses 160 full scale with 80 at exact mid-left 180 degrees`() {
        assertEquals(160f, SPEED_GAUGE_MAX_KMH, 0.001f)
        assertEquals(45f, speedGaugeAngleDeg(0f), 0.01f)
        assertEquals(112.5f, speedGaugeAngleDeg(40f), 0.01f)
        assertEquals(180f, speedGaugeAngleDeg(80f), 0.01f)
        assertEquals(247.5f, speedGaugeAngleDeg(120f), 0.01f)
        assertEquals(315f, speedGaugeAngleDeg(160f), 0.01f)
        // Clamps above full scale rather than wrapping past 315°.
        assertEquals(315f, speedGaugeAngleDeg(200f), 0.01f)
    }

    @Test
    fun `lower metrics enlarge when space is abundant and enforce readability floors under concurrency`() {
        // Single camera capsule on standard phone -> SPACIOUS
        val singleCam = resolveCruiseLowerMetrics(
            belowHeight = 265.dp,
            showAvg = false,
            hasLanes = false,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.SPACIOUS, singleCam.tier)
        assertTrue(singleCam.spaciousCapsules)
        assertFalse(singleCam.compactCapsules)

        // Interval avg + camera -> BALANCED
        val avgAndCam = resolveCruiseLowerMetrics(
            belowHeight = 265.dp,
            showAvg = true,
            hasLanes = false,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.BALANCED, avgAndCam.tier)
        assertEquals(116.dp, avgAndCam.avgDiameter)
        assertFalse(avgAndCam.compactCapsules)

        // Realistic max (avg + lanes + camera) -> COMPACT with floors respected
        val realisticMax = resolveCruiseLowerMetrics(
            belowHeight = 265.dp,
            showAvg = true,
            hasLanes = true,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.COMPACT, realisticMax.tier)
        assertFalse(realisticMax.pairAvgAndLight)
        assertTrue(realisticMax.avgDiameter >= 84.dp)
        assertTrue(realisticMax.laneCellHeight >= 40.dp)
        assertTrue(realisticMax.laneCellMinWidth >= 36.dp)

        // Extreme concurrency on short screen -> pairs avg & light and still respects floors
        val extremeShort = resolveCruiseLowerMetrics(
            belowHeight = 200.dp,
            showAvg = true,
            hasLanes = true,
            hasCamera = true,
            hasTrafficLight = true,
            multiDirLight = true,
        )
        assertEquals(CruiseLowerTier.COMPACT, extremeShort.tier)
        assertTrue(extremeShort.pairAvgAndLight)
        assertTrue(extremeShort.avgDiameter >= 84.dp)
        assertTrue(extremeShort.laneCellHeight >= 40.dp)
        assertTrue(extremeShort.laneCellMinWidth >= 36.dp)
    }

    @Test
    fun `standard 360x780 phone gives spacious enlarged lanes when space below gauge is uncrowded`() {
        // Galaxy S24-class portrait lower region (~205dp below centered gauge) with lanes only.
        val lanesOnly = resolveCruiseLowerMetrics(
            belowHeight = 205.dp,
            showAvg = false,
            hasLanes = true,
            hasCamera = false,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.SPACIOUS, lanesOnly.tier)
        assertEquals(68.dp, lanesOnly.laneCellHeight)
        assertEquals(58.dp, lanesOnly.laneCellMinWidth)

        // Same screen with lanes + single camera capsule still fits spaciously without crowding.
        val lanesAndCam = resolveCruiseLowerMetrics(
            belowHeight = 205.dp,
            showAvg = false,
            hasLanes = true,
            hasCamera = true,
            hasTrafficLight = false,
            multiDirLight = false,
        )
        assertEquals(CruiseLowerTier.SPACIOUS, lanesAndCam.tier)
        assertEquals(68.dp, lanesAndCam.laneCellHeight)
    }
}
