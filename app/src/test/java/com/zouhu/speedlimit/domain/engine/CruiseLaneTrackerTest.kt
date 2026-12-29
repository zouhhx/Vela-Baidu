package com.zouhu.speedlimit.domain.engine

import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.Lane
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.LocationSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

class CruiseLaneTrackerTest {
    private val baseLat = 31.2665
    private val baseLng = 120.8640
    private val dLng1m = 1.0 / (111_320.0 * cos(Math.toRadians(baseLat)))
    private val dLat1m = 1.0 / 111_320.0

    private val firstIntersectionLanes = listOf(
        Lane(setOf(LaneDirection.LEFT)),
        Lane(setOf(LaneDirection.STRAIGHT)),
    )
    private val secondIntersectionLanes = listOf(
        Lane(setOf(LaneDirection.STRAIGHT)),
        Lane(setOf(LaneDirection.STRAIGHT, LaneDirection.RIGHT)),
    )

    private fun movingGps(
        eastM: Double,
        northM: Double = 0.0,
        bearingDeg: Double = 90.0,
        speedMps: Double = 8.0,
        ts: Long = 1_000_000L,
    ) = GpsSample(
        latitude = baseLat + northM * dLat1m,
        longitude = baseLng + eastM * dLng1m,
        speedMps = speedMps,
        bearingDeg = bearingDeg,
        accuracyM = 5f,
        timestampMs = ts,
        hasFix = true,
        hasAccuracy = true,
        hasSpeed = true,
        hasBearing = true,
        source = LocationSource.GPS,
    )

    private fun eastSegment(
        lanes: List<Lane>,
        showEastM: Double,
        hideEastM: Double,
        approachBearingDeg: Double? = 90.0,
    ) = CruiseLaneSegment(
        lanes = lanes,
        showLatGcj02 = baseLat,
        showLngGcj02 = baseLng + showEastM * dLng1m,
        hideLatGcj02 = baseLat,
        hideLngGcj02 = baseLng + hideEastM * dLng1m,
        approachBearingDeg = approachBearingDeg,
    )

    @Test
    fun `shows far upcoming lanes beyond 500m continuously and crosses 500m without flicker`() {
        val tracker = CruiseLaneTracker()
        val segments = listOf(
            eastSegment(firstIntersectionLanes, showEastM = 1_200.0, hideEastM = 1_500.0),
            eastSegment(secondIntersectionLanes, showEastM = 2_600.0, hideEastM = 3_000.0),
        )

        // 1,500 m from stop-line (1,200 m from show anchor): already visible immediately.
        val at1500m = tracker.onRefresh(
            newSegments = segments,
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng,
            gps = movingGps(eastM = 0.0, speedMps = 20.0, ts = 1_000_000L),
            nowMs = 1_000_000L,
        )
        assertEquals(firstIntersectionLanes, at1500m)

        // Drive continuously across 800m -> 520m -> 500m -> 480m -> 100m from stop-line:
        // lanes stay strictly identical with zero blank gap or flicker at the 500m boundary.
        val checkpointsEastM = listOf(700.0, 980.0, 1_000.0, 1_020.0, 1_400.0)
        checkpointsEastM.forEachIndexed { idx, eastM ->
            val ts = 1_000_000L + (idx + 1) * 10_000L
            val lanes = tracker.recompute(
                carLatGcj02 = baseLat,
                carLngGcj02 = baseLng + eastM * dLng1m,
                gps = movingGps(eastM = eastM, speedMps = 20.0, ts = ts),
                nowMs = ts,
            )
            assertEquals("lanes must stay steady at eastM=$eastM", firstIntersectionLanes, lanes)
        }

        // Once 35 m past first stop-line (1,535 m east), immediately advances to second segment
        // even though the second intersection is still ~1,465 m ahead (> 500 m).
        val afterFirst = tracker.recompute(
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng + 1_535.0 * dLng1m,
            gps = movingGps(eastM = 1_535.0, speedMps = 20.0, ts = 1_075_000L),
            nowMs = 1_075_000L,
        )
        assertEquals(secondIntersectionLanes, afterFirst)
    }

    @Test
    fun `advances locally at 1Hz across consecutive intersections and hides after final stop-line`() {
        val tracker = CruiseLaneTracker()
        val segments = listOf(
            eastSegment(firstIntersectionLanes, showEastM = 20.0, hideEastM = 80.0),
            eastSegment(secondIntersectionLanes, showEastM = 120.0, hideEastM = 240.0),
        )

        // At 0 m east: approaching first intersection (80 m ahead).
        val initial = tracker.onRefresh(
            newSegments = segments,
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng,
            gps = movingGps(eastM = 0.0),
            nowMs = 1_000_000L,
        )
        assertEquals(firstIntersectionLanes, initial)

        // At 110 m east (30 m past first stop-line): first is dismissed, second immediately active.
        val afterFirst = tracker.recompute(
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng + 110.0 * dLng1m,
            gps = movingGps(eastM = 110.0, ts = 1_012_000L),
        )
        assertEquals(secondIntersectionLanes, afterFirst)

        // At 275 m east (35 m past final stop-line): lanes hide cleanly.
        val afterSecond = tracker.recompute(
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng + 275.0 * dLng1m,
            gps = movingGps(eastM = 275.0, ts = 1_025_000L),
        )
        assertTrue(afterSecond.isEmpty())
    }

    @Test
    fun `dismisses old road lanes immediately after turning onto a cross street`() {
        val tracker = CruiseLaneTracker()
        val segments = listOf(
            eastSegment(firstIntersectionLanes, showEastM = 0.0, hideEastM = 60.0),
        )
        val initial = tracker.onRefresh(
            newSegments = segments,
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng,
            gps = movingGps(eastM = 0.0, bearingDeg = 90.0),
            nowMs = 1_000_000L,
        )
        assertEquals(firstIntersectionLanes, initial)

        // Turned left heading north (5 deg) and moved 35 m north of the old eastbound intersection.
        val afterTurn = tracker.recompute(
            carLatGcj02 = baseLat + 35.0 * dLat1m,
            carLngGcj02 = baseLng + 60.0 * dLng1m,
            gps = movingGps(eastM = 60.0, northM = 35.0, bearingDeg = 5.0),
        )
        assertTrue(afterTurn.isEmpty())
    }

    @Test
    fun `turning off road clears far upcoming lanes even when approachBearingDeg is absent`() {
        val tracker = CruiseLaneTracker()
        val segments = listOf(
            eastSegment(
                firstIntersectionLanes,
                showEastM = 900.0,
                hideEastM = 1_100.0,
                approachBearingDeg = null,
            ),
        )
        val initial = tracker.onRefresh(
            newSegments = segments,
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng,
            gps = movingGps(eastM = 0.0, bearingDeg = 90.0, ts = 1_000_000L),
            nowMs = 1_000_000L,
        )
        assertEquals(firstIntersectionLanes, initial)

        // Turn onto a north-bound side street well before reaching the 1,100 m east intersection.
        val afterTurn = tracker.recompute(
            carLatGcj02 = baseLat + 40.0 * dLat1m,
            carLngGcj02 = baseLng + 100.0 * dLng1m,
            gps = movingGps(eastM = 100.0, northM = 40.0, bearingDeg = 0.0, ts = 1_015_000L),
            nowMs = 1_015_000L,
        )
        assertTrue(afterTurn.isEmpty())
    }

    @Test
    fun `keeps showing intersection lanes while stopped at red light with zero speed and bearing`() {
        val tracker = CruiseLaneTracker()
        val segments = listOf(
            eastSegment(firstIntersectionLanes, showEastM = 0.0, hideEastM = 35.0),
        )
        val stopped = movingGps(eastM = 30.0, bearingDeg = 0.0, speedMps = 0.0)
        val active = tracker.onRefresh(
            newSegments = segments,
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng + 30.0 * dLng1m,
            gps = stopped,
            nowMs = 1_000_000L,
        )
        assertEquals(firstIntersectionLanes, active)
    }

    @Test
    fun `holds ahead lanes across transient empty refresh on same straight road but clears after turn or expiry`() {
        val tracker = CruiseLaneTracker()
        val segments = listOf(
            eastSegment(firstIntersectionLanes, showEastM = 700.0, hideEastM = 900.0),
        )
        assertEquals(
            firstIntersectionLanes,
            tracker.onRefresh(
                newSegments = segments,
                carLatGcj02 = baseLat,
                carLngGcj02 = baseLng,
                gps = movingGps(eastM = 0.0, bearingDeg = 90.0),
                nowMs = 1_000_000L,
            ),
        )

        // 30 s later, still heading east approaching the same stop-line, empty refresh holds smoothly.
        val held = tracker.onRefresh(
            newSegments = emptyList(),
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng + 120.0 * dLng1m,
            gps = movingGps(eastM = 120.0, bearingDeg = 88.0),
            nowMs = 1_030_000L,
        )
        assertEquals(firstIntersectionLanes, held)

        // Empty refresh beyond the 45 s transient hold window clears instead of showing stale data.
        val expiredEmpty = tracker.onRefresh(
            newSegments = emptyList(),
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng + 200.0 * dLng1m,
            gps = movingGps(eastM = 200.0, bearingDeg = 90.0),
            nowMs = 1_050_000L,
        )
        assertTrue(expiredEmpty.isEmpty())
        assertFalse(tracker.hasSegments)
    }

    @Test
    fun `hides when upstream initially has no data, on explicit reset, or when cached segments expire`() {
        val tracker = CruiseLaneTracker()

        // Upstream returns no segments -> empty.
        assertTrue(
            tracker.onRefresh(
                newSegments = emptyList(),
                carLatGcj02 = baseLat,
                carLngGcj02 = baseLng,
                gps = movingGps(eastM = 0.0, ts = 1_000_000L),
                nowMs = 1_000_000L,
            ).isEmpty(),
        )

        val segments = listOf(
            eastSegment(firstIntersectionLanes, showEastM = 1_000.0, hideEastM = 1_200.0),
        )
        assertEquals(
            firstIntersectionLanes,
            tracker.onRefresh(
                newSegments = segments,
                carLatGcj02 = baseLat,
                carLngGcj02 = baseLng,
                gps = movingGps(eastM = 0.0, ts = 1_000_000L),
                nowMs = 1_000_000L,
            ),
        )

        // Within max age (120 s < 150 s) -> still valid.
        assertEquals(
            firstIntersectionLanes,
            tracker.recompute(
                carLatGcj02 = baseLat,
                carLngGcj02 = baseLng + 300.0 * dLng1m,
                gps = movingGps(eastM = 300.0, ts = 1_120_000L),
                nowMs = 1_120_000L,
            ),
        )

        // Beyond SEGMENT_MAX_AGE_MS without refresh -> expires and clears cache cleanly.
        val expired = tracker.recompute(
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng + 400.0 * dLng1m,
            gps = movingGps(eastM = 400.0, ts = 1_000_000L + CruiseLaneTracker.SEGMENT_MAX_AGE_MS + 1_000L),
            nowMs = 1_000_000L + CruiseLaneTracker.SEGMENT_MAX_AGE_MS + 1_000L,
        )
        assertTrue(expired.isEmpty())
        assertFalse(tracker.hasSegments)

        // Explicit reset hides immediately.
        assertEquals(
            firstIntersectionLanes,
            tracker.onRefresh(
                newSegments = segments,
                carLatGcj02 = baseLat,
                carLngGcj02 = baseLng,
                gps = movingGps(eastM = 0.0, ts = 2_000_000L),
                nowMs = 2_000_000L,
            ),
        )
        tracker.reset()
        assertFalse(tracker.hasSegments)
        assertTrue(
            tracker.recompute(
                carLatGcj02 = baseLat,
                carLngGcj02 = baseLng,
                gps = movingGps(eastM = 0.0, ts = 2_001_000L),
                nowMs = 2_001_000L,
            ).isEmpty(),
        )
    }

    @Test
    fun `empty refresh after turn clears instead of holding stale eastbound lanes`() {
        val tracker = CruiseLaneTracker()
        val segments = listOf(
            eastSegment(firstIntersectionLanes, showEastM = 100.0, hideEastM = 250.0),
        )
        assertEquals(
            firstIntersectionLanes,
            tracker.onRefresh(
                newSegments = segments,
                carLatGcj02 = baseLat,
                carLngGcj02 = baseLng,
                gps = movingGps(eastM = 0.0, bearingDeg = 90.0),
                nowMs = 1_000_000L,
            ),
        )

        val afterTurnEmpty = tracker.onRefresh(
            newSegments = emptyList(),
            carLatGcj02 = baseLat + 30.0 * dLat1m,
            carLngGcj02 = baseLng + 140.0 * dLng1m,
            gps = movingGps(eastM = 140.0, northM = 30.0, bearingDeg = 10.0),
            nowMs = 1_035_000L,
        )
        assertTrue(afterTurnEmpty.isEmpty())
        assertFalse(tracker.hasSegments)
    }
}
