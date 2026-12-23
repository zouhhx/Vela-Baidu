package com.zouhu.speedlimit.domain.engine

import com.zouhu.speedlimit.domain.model.GpsSample
import com.zouhu.speedlimit.domain.model.Lane
import com.zouhu.speedlimit.domain.model.LaneDirection
import com.zouhu.speedlimit.domain.model.LocationSource
import org.junit.Assert.assertEquals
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
    ) = CruiseLaneSegment(
        lanes = lanes,
        showLatGcj02 = baseLat,
        showLngGcj02 = baseLng + showEastM * dLng1m,
        hideLatGcj02 = baseLat,
        hideLngGcj02 = baseLng + hideEastM * dLng1m,
        approachBearingDeg = 90.0,
    )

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
    fun `holds ahead lanes across transient empty refresh on same straight road but clears after turn`() {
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

        // 30 s later, still heading east approaching the same stop-line, empty refresh holds smoothly.
        val held = tracker.onRefresh(
            newSegments = emptyList(),
            carLatGcj02 = baseLat,
            carLngGcj02 = baseLng + 120.0 * dLng1m,
            gps = movingGps(eastM = 120.0, bearingDeg = 88.0),
            nowMs = 1_030_000L,
        )
        assertEquals(firstIntersectionLanes, held)

        // Empty refresh after turning north clears instead of holding stale eastbound lanes.
        val afterTurnEmpty = tracker.onRefresh(
            newSegments = emptyList(),
            carLatGcj02 = baseLat + 30.0 * dLat1m,
            carLngGcj02 = baseLng + 140.0 * dLng1m,
            gps = movingGps(eastM = 140.0, northM = 30.0, bearingDeg = 10.0),
            nowMs = 1_035_000L,
        )
        assertTrue(afterTurnEmpty.isEmpty())
    }
}
